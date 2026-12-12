package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.google.gson.Gson;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BinaryOperator;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.gameval.ItemID;

/**
 * Plans fights on one background thread: searches each target with the engine, as Best Gear Setup searches a single
 * target (each result tab on its own), keeps the searches in memory and plans from them. Targets with the same stats
 * share one search, and a plan that only changes switch limits or style picks reuses them all. A newer plan cancels
 * the running one through a generation counter; nothing is interrupted.
 */
@Slf4j
public class FightSearch
{
	public static final List<String> SPELLBOOKS = Arrays.asList("standard", "ancient", "arceuus");
	private static final String[] BOOST_SKILLS = {"attack", "strength", "ranged", "magic"};
	/** Searched targets kept: a few fights' and raids' worth, each a handful of setups. */
	private static final int CACHE_SIZE = 128;

	@Value
	@Builder
	public static class Job
	{
		Game data;
		Account account;
		Fights.Fight fight;
		@Builder.Default
		int party = 1;
		@Builder.Default
		int switchSlots = FightPlanner.DEFAULT_SWITCH_SLOTS;
		@Builder.Default
		int maxSwitches = FightPlanner.DEFAULT_MAX_SWITCHES;
		@Builder.Default
		FightChoices choices = FightChoices.NONE;
		/** Tombs of Amascut raid and path levels, and Chambers of Xeric's Challenge Mode. */
		int raidLevel;
		int pathLevel;
		boolean challengeMode;
		/** On a Slayer task, for fights that aren't fought only on one. */
		boolean onTask;
		/** The spellbooks beyond the standard one, and whether the prayers a quest or scroll unlocks may be prayed. */
		@Builder.Default
		boolean ancientMagicks = true;
		@Builder.Default
		boolean arceuusSpells = true;
		@Builder.Default
		boolean unlockedPrayers = true;
		/** Most expensive items a Wilderness fight's plan may risk; 0 for no limit, unless limited anyway. */
		int wildernessItems;
		boolean wildernessLimited;
		/** GP from which an item is expensive, and the most the items beyond those may lose on death; 0 for no cap. */
		@Builder.Default
		long wildernessThreshold = 1_000_000;
		long wildernessMaxRisk;
	}

	/** Told on the search thread, and only while its plan is the current one. */
	public interface Listener
	{
		void progress(double fraction);

		/** The search under way, from 1, of the searches the plan needs. */
		default void searching(int search, int searches)
		{
		}

		/** The layout now being planned, from 1, and the fraction of searches and layouts completed. */
		default void planning(int layout, int layouts, double fraction)
		{
		}

		void done(FightPlanner.Result result, FightChoices layout);

		/** An {@link Error} too, e.g. out of memory. */
		void failed(Throwable e);
	}

	/** Searches one target for its allowed combat classes; tests count the calls. */
	interface Engine
	{
		FightPlanner.Searched search(Game data, Monster scaled, Set<Combat> styles, Account account, Limits limits,
			boolean onTask, boolean unlockedPrayers, boolean raidPotions, BooleanSupplier cancelled, DoubleConsumer progress);
	}

	/** Prayers a quest or prayer scroll unlocks, which levels alone don't give. */
	public static final Set<String> UNLOCKED_PRAYERS = new HashSet<>(Arrays.asList("chivalry", "piety", "rigour", "augury",
		"deadeye", "mystic vigour", "zeal"));

	private final Gson gson;
	private final Engine engine;
	private final ExecutorService executor;
	private final AtomicInteger generation = new AtomicInteger();
	private final Map<List<Object>, FightPlanner.Searched> cache = new LinkedHashMap<List<Object>, FightPlanner.Searched>(16, 0.75f, true)
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<List<Object>, FightPlanner.Searched> eldest)
		{
			return size() > CACHE_SIZE;
		}
	};

	public FightSearch(Gson gson)
	{
		this(gson, FightSearch::searchTarget);
	}

	FightSearch(Gson gson, Engine engine)
	{
		this.gson = gson;
		this.engine = engine;
		executor = Executors.newSingleThreadExecutor(r ->
		{
			Thread t = new Thread(r, "best-gear-setup-fights");
			t.setDaemon(true);
			// The game's threads win on machines with few cores: planning takes longer instead of the client stuttering.
			t.setPriority(Thread.MIN_PRIORITY);
			return t;
		});
	}

	/** Start a plan, cancelling the running one; its listener is made for its generation. */
	public void start(Job job, IntFunction<Listener> listener)
	{
		int gen = generation.incrementAndGet();
		Listener told = listener.apply(gen);
		submit(() -> run(gen, job, told));
	}

	/** Run work on the search thread, after any plan queued before it; none once stopped. */
	public void submit(Runnable work)
	{
		try
		{
			executor.submit(work);
		}
		catch (RejectedExecutionException e)
		{
			log.debug("Fight search stopped", e);
		}
	}

	public boolean isCurrent(int gen)
	{
		return gen == generation.get();
	}

	public void cancel()
	{
		generation.incrementAndGet();
	}

	/** Forget every search, e.g. when the account changes profile. */
	public void clear()
	{
		synchronized (cache)
		{
			cache.clear();
		}
	}

	/** Running work stops itself on the bumped generation. */
	public void stop()
	{
		cancel();
		executor.shutdown();
		clear();
	}

	private void run(int gen, Job job, Listener listener)
	{
		BooleanSupplier cancelled = () -> gen != generation.get();
		try
		{
			Account account = job.account;
			Limits normal = limits(job);
			// A plan stays on one book. Compare a full Arceuus plan with the unrestricted search without thralls.
			boolean summon = account.isThrall() && normal.getSpellbooks().contains("arceuus")
				&& !normal.getExcluded().contains(ItemID.BOOK_OF_THE_DEAD)
				&& (normal.getMode() == SearchMode.UNLIMITED || account.getOwned().getIds().contains(ItemID.BOOK_OF_THE_DEAD))
				&& Thrall.forLevel(account.getLevels().getMagic()) != null;
			Limits arceuus = summon ? normal.toBuilder().spellbooks(Set.of("arceuus")).build() : null;
			boolean onTask = job.fight.isTask() || job.onTask;
			FightChoices baseChoices = job.choices.in(job.fight);
			List<FightChoices> layouts = baseChoices.automatic(job.fight)
				? job.fight.getLayout().alternatives(job.fight, baseChoices) : List.of(baseChoices);
			int firstThrall = summon && normal.getSpellbooks().size() == 1 ? 0 : layouts.size();
			if (summon && firstThrall > 0)
			{
				List<FightChoices> both = new ArrayList<>(layouts);
				both.addAll(layouts);
				layouts = both;
			}
			// Keep one catalog-indexed block per layout. The search keys below deduplicate across blocks.
			List<Fights.Target> targets = new ArrayList<>();
			List<Integer> earlier = new ArrayList<>();
			List<Boolean> potions = new ArrayList<>();
			for (FightChoices choices : layouts)
			{
				List<Integer> order = choices.order(job.fight);
				for (int g = 0; g < job.fight.getGroups().size(); g++)
				{
					boolean handed = choices.raidPotions(job.fight, g);
					boolean in = !job.fight.isRaid() ? g == 0 : !choices.getExcluded().contains(g);
					int paths = "toa".equals(job.fight.getRaid()) && in ? job.fight.getLayout().place(order, g, choices.getExcluded()) : 0;
					job.fight.getGroups().get(g).getTargets().forEach(t ->
					{
						targets.add(in ? t : null);
						earlier.add(paths);
						potions.add(handed);
					});
				}
			}
			int count = targets.size() / layouts.size();
			Scaling.Settings scaling = Scaling.Settings.builder().partySize(job.party).toaRaidLevel(job.raidLevel)
				.toaPathLevel(job.pathLevel).coxChallengeMode(job.challengeMode)
				.partyMaxCombat(account.getLevels().combatLevel()).partyMaxHitpoints(account.getLevels().getHitpoints()).build();
			List<List<Object>> keys = new ArrayList<>();
			List<Monster> monsters = new ArrayList<>();
			Map<List<Object>, FightPlanner.Searched> found = new HashMap<>();
			Map<List<Object>, Integer> todo = new LinkedHashMap<>();
			for (int i = 0; i < targets.size(); i++)
			{
				boolean withThrall = i >= firstThrall * count;
				Limits limits = withThrall ? arceuus : normal;
				Fights.Target target = targets.get(i);
				Monster base = target == null ? null : base(target);
				// A path's bosses gain a level for each path completed before it.
				Scaling.Settings own = base == null || earlier.get(i) == 0 || !Scaling.toaPath(base) ? scaling
					: scaling.toBuilder().toaPathLevel(pathLevel(job.pathLevel, earlier.get(i))).build();
				Monster scaled = target == null ? null : scaled(base, target, own);
				// One search per catalogue for the fight's targets with these stats, in every combat class any of them allows; raid
				// scaling only changes raid targets' stats; prices only matter to a budget or a Wilderness risk limit;
				// the raid's potions also boost against raid targets its scaling leaves alone.
				List<Object> key = target == null ? null : Arrays.asList(job.data, target.getMonster(), target.getPhase(),
					classes(job.fight, target), Scaling.raid(scaled) == Scaling.Raid.NONE ? 0 : own, account.getLevels(),
					limits, account.getOwned(), priced(limits) ? account.getPrices() : null, account.getExcludedPrayers(), account.getLockedPrayers(), onTask,
					job.unlockedPrayers, potions.get(i), withThrall);
				keys.add(key);
				monsters.add(scaled);
				FightPlanner.Searched cached;
				synchronized (cache)
				{
					cached = key == null ? null : cache.get(key);
				}
				if (cached != null)
				{
					// Its costs show at the prices read now, which its search didn't read unless they are in the key.
					cached.getEngine().prices(account.getPrices());
					found.put(key, cached);
				}
				else if (key != null)
				{
					todo.putIfAbsent(key, i);
				}
			}
			Account plain = account.isThrall() ? account.toBuilder().thrall(false).build() : account;
			List<List<Object>> pending = new ArrayList<>(todo.keySet());
			int steps = pending.size() + layouts.size();
			for (int n = 0; n < pending.size() && !cancelled.getAsBoolean(); n++)
			{
				List<Object> key = pending.get(n);
				int i = todo.get(key);
				boolean withThrall = i >= firstThrall * count;
				double step = n;
				listener.searching(n + 1, pending.size());
				FightPlanner.Searched searched = engine.search(job.data, monsters.get(i), classes(job.fight, targets.get(i)),
					withThrall ? account : plain, withThrall ? arceuus : normal, onTask, job.unlockedPrayers, potions.get(i), cancelled, f ->
					{
						if (!cancelled.getAsBoolean())
						{
							listener.progress((step + f) / steps);
						}
					});
				if (cancelled.getAsBoolean())
				{
					return;
				}
				found.put(key, searched);
				synchronized (cache)
				{
					cache.put(key, searched);
				}
			}
			if (cancelled.getAsBoolean())
			{
				return;
			}
			Map<FightChoices, FightPlanner.Result> plans = new LinkedHashMap<>();
			for (int n = 0; n < layouts.size() && !cancelled.getAsBoolean(); n++)
			{
				listener.planning(n + 1, layouts.size(), (pending.size() + n) / (double) steps);
				FightChoices choices = layouts.get(n);
				List<FightPlanner.Searched> searched = new ArrayList<>();
				for (int i = n * count; i < (n + 1) * count; i++)
				{
					FightPlanner.Searched target = found.get(keys.get(i));
					if (target != null && firstThrall > 0 && n >= firstThrall)
					{
						// The second block repeats the same layouts with thralls. Keep the cache entries independent.
						target = target.withAlternative(found.get(keys.get(i - firstThrall * count)));
					}
					searched.add(target);
				}
				FightPlanner.Result result = FightPlanner.plan(FightPlanner.Request.builder().fight(job.fight).targets(searched)
					.limits(n >= firstThrall ? arceuus : normal).party(job.party).switchSlots(job.switchSlots).maxSwitches(job.maxSwitches)
					.bossMaxSwitches(choices.getBoss()).targetMaxSwitches(choices.getMaxSwitches()).styles(choices.getStyles())
					.groupMaxSwitches(choices.getGroupMax()).excluded(choices.getExcluded()).order(choices.order(job.fight)).build(), cancelled);
				if (result != null)
				{
					plans.merge(choices, result, BinaryOperator.minBy(BY_STYLE));
				}
			}
			if (!cancelled.getAsBoolean())
			{
				plans.entrySet().stream().min(Map.Entry.comparingByValue(BY_TIME))
					.ifPresent(best -> listener.done(best.getValue(), best.getKey().in(job.fight)));
			}
		}
		catch (Throwable e)
		{
			// An Error too (out of memory, a stack overflow), or the panel would say it is searching forever.
			if (!cancelled.getAsBoolean())
			{
				log.warn("Fight plan failed", e);
				listener.failed(e);
			}
		}
	}

	private static Stream<FightPlanner.Row> rows(FightPlanner.Result plan)
	{
		return plan.getGroups().isEmpty() ? plan.getRows().stream()
			: plan.getGroups().stream().flatMap(group -> group.getRows().stream());
	}

	// Total seconds omits impossible targets. Compare spellbooks for the same route by the picks they honour,
	// then compare different routes by time alone once they cover the same number of impossible targets.
	private static final Comparator<FightPlanner.Result> COVERAGE = Comparator.comparingLong(plan ->
		rows(plan).filter(row -> !Double.isFinite(row.getSeconds())).count());
	static final Comparator<FightPlanner.Result> BY_TIME = COVERAGE.thenComparingDouble(FightPlanner.Result::getTotalSeconds);
	private static final Comparator<FightPlanner.Result> BY_STYLE = COVERAGE
		.thenComparingLong(plan -> -rows(plan).filter(row -> row.getPicked() != null && row.getPicked() == row.getTab()).count())
		.thenComparingDouble(FightPlanner.Result::getTotalSeconds);

	/** The combat classes any of the fight's targets with this one's monster and phase allows; empty for all. */
	private static Set<Combat> classes(Fights.Fight fight, Fights.Target target)
	{
		Set<Combat> classes = EnumSet.noneOf(Combat.class);
		for (Fights.Group group : fight.getGroups())
		{
			for (Fights.Target t : group.getTargets())
			{
				if (t.getMonster().equals(target.getMonster()) && t.getPhase() == target.getPhase())
				{
					classes.addAll(t.getStyles().isEmpty() ? EnumSet.allOf(Combat.class) : t.getStyles());
				}
			}
		}
		return classes.size() == Combat.values().length ? Collections.emptySet() : classes;
	}

	public static Limits limits(Account account)
	{
		return limits(Job.builder().account(account).build());
	}

	/** The job's settings as the engine reads them; the Wilderness limit only for a Wilderness fight. */
	public static Limits limits(Job job)
	{
		Account account = job.account;
		Set<String> books = new HashSet<>(SPELLBOOKS);
		books.removeAll(account.getExcludedSpellbooks());
		books.removeAll(Arrays.asList(job.ancientMagicks ? "" : "ancient", job.arceuusSpells ? "" : "arceuus"));
		boolean risked = job.fight != null && job.fight.isWilderness() && (job.wildernessLimited || job.wildernessItems > 0);
		return Limits.builder().mode(account.getMode()).budget(account.getBudget()).spellbooks(books).killSpecials(true)
			.wildernessRiskLimited(risked).maxExpensiveItems(risked ? job.wildernessItems : 3)
			.expensiveItemThreshold(risked ? job.wildernessThreshold : 1_000_000).maxTotalRisk(risked ? job.wildernessMaxRisk : 0)
			.locks(account.getLocks())
			.excluded(account.getExcluded()).spellFilter(account.getSpells()).build();
	}

	/** Whether a search reads prices: for a budget, or for which items a Wilderness limit counts as expensive. */
	public static boolean priced(Limits limits)
	{
		return limits.getMode() == SearchMode.BUDGET || limits.isWildernessRiskLimited();
	}

	/** The level of a Tombs of Amascut path with this many completed before it: one more for each, up to 6. */
	public static int pathLevel(int first, int earlier)
	{
		return Math.min(6, Math.max(0, first) + earlier);
	}

	private Monster base(Fights.Target target) throws java.io.IOException
	{
		Monster base = Monsters.get(gson).monster(target.getMonster());
		if (base == null)
		{
			throw new IllegalStateException("No bundled data for " + target.getMonster());
		}
		return base;
	}

	/** The target's monster in Best Gear Setup's order: raid scaling, then the phase and its stats. */
	private static Monster scaled(Monster base, Fights.Target target, Scaling.Settings scaling)
	{
		Monster scaled = Scaling.apply(base, scaling);
		scaled.setPhase(target.getPhase());
		EncounterPhases.applyStats(scaled);
		return scaled;
	}

	/**
	 * Each class's strongest prayer the levels allow, bar those the account excludes or hasn't unlocked; those a quest
	 * or scroll unlocks only if {@code unlocked}.
	 */
	static Map<Combat, OffensivePrayer> prayers(Game data, Account account, boolean unlocked)
	{
		Levels levels = account.getLevels();
		Map<Combat, OffensivePrayer> prayers = new EnumMap<>(Combat.class);
		for (Combat cls : Combat.values())
		{
			double bestScore = 1;
			for (OffensivePrayer p : data.getPrayers(cls))
			{
				double score = (1 + p.getAccuracyPercent() / 100) * (1 + p.getDamagePercent() / 100);
				String name = p.getName().toLowerCase(Locale.ROOT);
				if (p.getPrayerLevel() <= levels.getPrayer() && p.getDefenceLevel() <= levels.getDefence() && score > bestScore
					&& !account.getExcludedPrayers().contains(name) && !account.getLockedPrayers().contains(name)
					&& (unlocked || !UNLOCKED_PRAYERS.contains(name)))
				{
					bestScore = score;
					prayers.put(cls, p);
				}
			}
		}
		return prayers;
	}

	/** Off task, with every prayer the levels allow. */
	static FightPlanner.Searched searchTarget(Game data, Monster scaled, Set<Combat> styles, Account account, Limits limits,
		BooleanSupplier cancelled, DoubleConsumer progress)
	{
		return searchTarget(data, scaled, styles, account, limits, false, true, true, cancelled, progress);
	}

	/**
	 * The engine's search of one target, with the strongest prayers the levels allow (those a quest or scroll unlocks
	 * only if {@code unlockedPrayers}) and the boosts the mode allows: one search per result tab, as Best Gear Setup
	 * makes them, and each class's best setups over its tabs.
	 */
	static FightPlanner.Searched searchTarget(Game data, Monster scaled, Set<Combat> styles, Account account, Limits limits,
		boolean onTask, boolean unlockedPrayers, boolean raidPotions, BooleanSupplier cancelled, DoubleConsumer progress)
	{
		Levels levels = account.getLevels();
		Monster monster = MonsterStates.atHealth(scaled, 0);
		Set<Integer> owned = account.getOwned().getIds();
		Map<Integer, Long> quantities = account.getOwned().getQuantities();
		Predicate<Potion> boosts = boosts(account, limits, raidPotions);
		int[] boosted = {levels.getAttack(), levels.getStrength(), levels.getRanged(), levels.getMagic()};
		for (int i = 0; i < boosted.length; i++)
		{
			boosted[i] = PotionChoice.boostedLevel(data, BOOST_SKILLS[i], boosted[i], boosts, monster);
		}
		Context ctx = new Context(monster, levels, onTask, boosted[0], boosted[1], boosted[2], boosted[3],
			prayers(data, account, unlockedPrayers), account.isThrall() && limits.getSpellbooks().contains("arceuus")).withHealthStates(hp -> MonsterStates.atHealth(scaled, hp));
		// What the fight hands out is had in every mode. The kept engine starts afresh: a search's optimizer holds every
		// special attack it scored, too much to keep for a raid's targets.
		IntPredicate had = id -> owned.contains(id) || FightPlan.given(data.findItem(id));
		EngineAccess engine = EngineAccess.of(data, ctx, limits, had, id -> quantities.getOrDefault(id, 0L), account.getPrices());
		Function<Limits, Optimizer> made = engine::optimizer;
		List<Style.Type> types = new ArrayList<>();
		for (Style.Type type : Style.Type.values())
		{
			if (styles.isEmpty() || styles.contains(EngineAccess.classOf(type)))
			{
				types.add(type);
			}
		}
		Map<Style.Type, List<Setup>> typed = new EnumMap<>(Style.Type.class);
		Map<Combat, List<Setup>> setups = new EnumMap<>(Combat.class);
		for (int i = 0; i < types.size() && !cancelled.getAsBoolean(); i++)
		{
			double step = i;
			Style.Type type = types.get(i);
			Combat cls = EngineAccess.classOf(type);
			List<Setup> found = made.apply(limits.toBuilder().styles(EnumSet.of(type)).build())
				.optimize(cls, cancelled, f -> progress.accept((step + f) / types.size()));
			List<Setup> all = setups.computeIfAbsent(cls, c -> new ArrayList<>());
			if (!found.isEmpty())
			{
				typed.put(type, found);
				// A class keeps as many setups as one tab's search finds: its best over its tabs.
				int most = Math.max(found.size(), all.size());
				found.stream().filter(s -> all.stream().noneMatch(a -> a.getLoadout().equals(s.getLoadout()))).forEach(all::add);
				all.sort(Comparator.comparingDouble((Setup s) -> -s.getDps().getDps()));
				all.subList(Math.min(most, all.size()), all.size()).clear();
			}
		}
		return new FightPlanner.Searched(engine, setups, typed, raidPotions);
	}

	/** The stat boosts a plan of this account may assume, as its searches do. */
	public static Predicate<Potion> boosts(Account account, Limits limits, boolean raidPotions)
	{
		Set<Integer> owned = account.getOwned().getIds();
		return p -> !limits.getExcluded().contains(p.getId()) && (raidPotions || !p.isRaidSupply())
			&& (!account.getMode().isHeldOnly() || p.isRaidSupply() || owned.contains(p.getId()));
	}
}

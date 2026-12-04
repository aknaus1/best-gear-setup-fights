package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.google.gson.Gson;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;

/**
 * Plans fights on one background thread: searches each target with the engine, as Best Gear Setup searches a single
 * target, keeps the searches in memory and plans from them. Targets with the same stats share one search, and a
 * plan that only changes switch limits or style picks reuses them all. A newer plan cancels the running one through
 * a generation counter; nothing is interrupted.
 */
@Slf4j
public class FightSearch
{
	public static final List<String> SPELLBOOKS = Arrays.asList("standard", "ancient", "arceuus");
	private static final String[] BOOST_SKILLS = {"attack", "strength", "ranged", "magic"};
	/** Searched targets kept: a few fights' worth, each a handful of setups. */
	private static final int CACHE_SIZE = 48;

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
	}

	/** Told on the search thread, and only while its plan is the current one. */
	public interface Listener
	{
		void progress(double fraction);

		void done(FightPlanner.Result result);

		void failed(Exception e);
	}

	/** Searches one target for its allowed combat classes; tests count the calls. */
	interface Engine
	{
		FightPlanner.Searched search(Game data, Monster scaled, Set<Combat> styles, Account account, Limits limits,
			BooleanSupplier cancelled, DoubleConsumer progress);
	}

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
		executor.submit(() -> run(gen, job, told));
	}

	/** Run work on the search thread, after any plan queued before it. */
	public void submit(Runnable work)
	{
		executor.submit(work);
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
			Limits limits = limits(account);
			List<Fights.Target> targets = job.fight.getGroups().get(0).getTargets();
			List<List<Object>> keys = new ArrayList<>();
			List<Monster> monsters = new ArrayList<>();
			Map<List<Object>, FightPlanner.Searched> found = new HashMap<>();
			List<Integer> todo = new ArrayList<>();
			for (int i = 0; i < targets.size(); i++)
			{
				Fights.Target target = targets.get(i);
				Monster scaled = monster(target, job.party, account.getLevels());
				// Party size only changes raid targets' stats; prices only matter to a budget.
				List<Object> key = Arrays.asList(target.getMonster(), target.getPhase(), target.getStyles(),
					Scaling.raid(scaled) == Scaling.Raid.NONE ? 0 : job.party, account.getLevels(), limits,
					account.getOwned(), account.getMode() == SearchMode.BUDGET ? account.getPrices() : null);
				keys.add(key);
				monsters.add(scaled);
				FightPlanner.Searched cached;
				synchronized (cache)
				{
					cached = cache.get(key);
				}
				if (cached != null)
				{
					found.put(key, cached);
				}
				else if (!keys.subList(0, i).contains(key))
				{
					todo.add(i);
				}
			}
			for (int n = 0; n < todo.size() && !cancelled.getAsBoolean(); n++)
			{
				int i = todo.get(n);
				double step = n;
				FightPlanner.Searched searched = engine.search(job.data, monsters.get(i), targets.get(i).getStyles(), account,
					limits, cancelled, f ->
					{
						if (!cancelled.getAsBoolean())
						{
							listener.progress((step + f) / todo.size());
						}
					});
				if (cancelled.getAsBoolean())
				{
					return;
				}
				found.put(keys.get(i), searched);
				synchronized (cache)
				{
					cache.put(keys.get(i), searched);
				}
			}
			if (cancelled.getAsBoolean())
			{
				return;
			}
			List<FightPlanner.Searched> searched = new ArrayList<>();
			keys.forEach(key -> searched.add(found.get(key)));
			FightChoices choices = job.choices;
			FightPlanner.Result result = FightPlanner.plan(FightPlanner.Request.builder().fight(job.fight).targets(searched)
				.limits(limits).party(job.party).switchSlots(job.switchSlots).maxSwitches(job.maxSwitches)
				.bossMaxSwitches(choices.getBoss()).targetMaxSwitches(choices.getMaxSwitches()).styles(choices.getStyles())
				.build(), cancelled);
			if (result != null && !cancelled.getAsBoolean())
			{
				listener.done(result);
			}
		}
		catch (Exception e)
		{
			if (!cancelled.getAsBoolean())
			{
				log.warn("Fight plan failed", e);
				listener.failed(e);
			}
		}
	}

	static Limits limits(Account account)
	{
		return Limits.builder().mode(account.getMode()).budget(account.getBudget()).spellbooks(new HashSet<>(SPELLBOOKS))
			.killSpecials(true).locks(account.getLocks()).excluded(account.getExcluded()).build();
	}

	/** The target's monster in Best Gear Setup's order: party scaling, then the phase and its stats. */
	private Monster monster(Fights.Target target, int party, Levels levels) throws java.io.IOException
	{
		Monster base = Monsters.get(gson).monster(target.getMonster());
		if (base == null)
		{
			throw new IllegalStateException("No bundled data for " + target.getMonster());
		}
		Monster scaled = Scaling.apply(base, Scaling.Settings.builder().partySize(party)
			.partyMaxCombat(levels.combatLevel()).partyMaxHitpoints(levels.getHitpoints()).build());
		scaled.setPhase(target.getPhase());
		EncounterPhases.applyStats(scaled);
		return scaled;
	}

	/** The engine's search of one target, with the strongest prayers the levels allow and the boosts the mode allows. */
	static FightPlanner.Searched searchTarget(Game data, Monster scaled, Set<Combat> styles, Account account, Limits limits,
		BooleanSupplier cancelled, DoubleConsumer progress)
	{
		Levels levels = account.getLevels();
		Monster monster = MonsterStates.atHealth(scaled, 0);
		Set<Integer> owned = account.getOwned().getIds();
		Map<Integer, Long> quantities = account.getOwned().getQuantities();
		Predicate<Potion> boosts = p -> !limits.getExcluded().contains(p.getId())
			&& (!account.getMode().isHeldOnly() || p.isRaidSupply() || owned.contains(p.getId()));
		int[] boosted = {levels.getAttack(), levels.getStrength(), levels.getRanged(), levels.getMagic()};
		for (int i = 0; i < boosted.length; i++)
		{
			boosted[i] = PotionChoice.boostedLevel(data, BOOST_SKILLS[i], boosted[i], boosts, monster);
		}
		Map<Combat, OffensivePrayer> prayers = new EnumMap<>(Combat.class);
		for (Combat cls : Combat.values())
		{
			OffensivePrayer best = null;
			double bestScore = 1;
			for (OffensivePrayer p : data.getPrayers(cls))
			{
				double score = (1 + p.getAccuracyPercent() / 100) * (1 + p.getDamagePercent() / 100);
				if (p.getPrayerLevel() <= levels.getPrayer() && p.getDefenceLevel() <= levels.getDefence() && score > bestScore)
				{
					bestScore = score;
					best = p;
				}
			}
			if (best != null)
			{
				prayers.put(cls, best);
			}
		}
		Context ctx = new Context(monster, levels, false, boosted[0], boosted[1], boosted[2], boosted[3], prayers, false)
			.withHealthStates(hp -> MonsterStates.atHealth(scaled, hp));
		Map<Integer, Long> prices = account.getPrices();
		Optimizer optimizer = new Optimizer(data, ctx, limits, owned::contains, id -> quantities.getOrDefault(id, 0L),
			item -> prices.getOrDefault(item.getId(), ItemCosts.UNKNOWN));
		List<Combat> classes = new ArrayList<>();
		for (Combat cls : Combat.values())
		{
			if (styles.isEmpty() || styles.contains(cls))
			{
				classes.add(cls);
			}
		}
		Map<Combat, List<Setup>> setups = new EnumMap<>(Combat.class);
		for (int i = 0; i < classes.size() && !cancelled.getAsBoolean(); i++)
		{
			double step = i;
			setups.put(classes.get(i), optimizer.optimize(classes.get(i), cancelled, f -> progress.accept((step + f) / classes.size())));
		}
		return new FightPlanner.Searched(new EngineAccess(data, ctx, limits, optimizer), setups);
	}
}

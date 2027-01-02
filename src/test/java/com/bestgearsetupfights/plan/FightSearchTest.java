package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Levels;
import com.bestgearsetupfights.calc.Limits;
import com.bestgearsetupfights.calc.Scaling;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.Specials;
import com.bestgearsetupfights.calc.SpellFilter;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.supplies.RaidPrayer;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.api.gameval.ItemID;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

/** Searches are shared by targets with the same stats and kept for plans that only change switch limits or styles. */
public class FightSearchTest
{
	private static Game data;
	private static Fights.Fight queen;
	private final AtomicInteger searches = new AtomicInteger();
	private boolean failOwned;
	private Runnable duringOwned;
	private final BlockingQueue<List<String>> purchases = new LinkedBlockingQueue<>();
	private int searchesAtDelivery;
	private final AtomicInteger copies = new AtomicInteger();
	/** Holds the engine until released, for the cancellation test; null lets it run. */
	private volatile CountDownLatch hold;
	private final CountDownLatch entered = new CountDownLatch(1);
	/** The last search's on-task and unlocked-prayers flags. */
	private volatile List<Boolean> flags;
	/** The hitpoints each monster was last searched with, by name. */
	private final Map<String, Integer> health = new ConcurrentHashMap<>();
	/** Whether each monster was last searched without the raid's potions, by name. */
	private final Map<String, Boolean> plain = new ConcurrentHashMap<>();
	private final FightSearch search = new FightSearch(RuneLiteAPI.GSON, (game, scaled, styles, account, limits, onTask,
		prayers, raidPotions, cluster, cancelled, progress) ->
	{
		if (duringOwned != null && account.getMode() == SearchMode.OWNED_ONLY)
		{
			duringOwned.run();
			duringOwned = null;
		}
		if (failOwned && account.getMode() == SearchMode.OWNED_ONLY)
			throw new IllegalStateException("Trial search unavailable");
		plain.put(scaled.getName(), !raidPotions);
		searches.incrementAndGet();
		flags = Arrays.asList(onTask, prayers);
		health.put(scaled.getName(), scaled.getHitpoints());
		entered.countDown();
		CountDownLatch latch = hold;
		if (latch != null)
		{
			try
			{
				latch.await(10, TimeUnit.SECONDS);
			}
			catch (InterruptedException e)
			{
				throw new IllegalStateException(e);
			}
		}
		return FightSearch.searchTarget(game, scaled, styles, account, limits, onTask, prayers, raidPotions, cluster, cancelled, progress);
	})
	{
		@Override
		Monster scaled(Monster base, Fights.Target target, Scaling.Settings settings)
		{
			copies.incrementAndGet();
			return super.scaled(base, target, settings);
		}
	};

	@BeforeClass
	public static void load() throws Exception
	{
		data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		queen = Fights.get("kalphite queen");
	}

	@Test
	public void zulrahUsesTheSameRancourRequirementsAsTheHost() throws Exception
	{
		Monster serpent = Monsters.get(RuneLiteAPI.GSON).monster("zulrah (serpentine)");
		for (int hp : new int[]{89, 90})
		{
			Levels levels = new Levels(99, 99, 99, 99, 99, 99, hp, 99);
			assertEquals(hp >= 90, levels.canEquip(data.findItem(29804)));
			for (boolean tradeable : new boolean[]{false, true})
			{
				Account account = Account.builder().mode(SearchMode.UNLIMITED).levels(levels).levelsKnown(true)
					.tradeableOnly(tradeable).build();
				FightPlanner.Searched found = FightSearch.searchTarget(data, serpent, Set.of(Combat.MELEE), account,
					FightSearch.limits(account), false, true, false, 1, () -> false, progress -> { });
				for (Style.Type type : List.of(Style.Type.STAB, Style.Type.SLASH))
				{
					Gear neck = found.getTyped().get(type).get(0).getLoadout().get(Slot.NECK);
					assertEquals(type + " at " + hp + " HP, Tradeable only " + tradeable, hp >= 90 ? 29801 : 19553, neck.getId());
				}
			}
		}
	}

	@Test
	public void suppliedItemsFollowTheFirstMatchInEachCatalog()
	{
		Set<Integer> given = FightSearch.givenItems(data);
		assertFalse(given.isEmpty());
		for (Gear gear : data.allItems())
			assertEquals(FightPlan.given(data.findItem(gear.getId())), given.contains(gear.getId()));
		assertSame(given, FightSearch.givenItems(data));
		assertThrows(UnsupportedOperationException.class, given::clear);

		Gear first = new Gear();
		first.setId(123);
		first.setName("ordinary weapon");
		Gear second = new Gear();
		second.setId(123);
		second.setName("Dawnbringer");
		Game other = new Game(List.of(), Map.of(), List.of(first, second), List.of(), Map.of(), Map.of());
		assertSame(first, other.findItem(123));
		assertTrue(FightSearch.givenItems(other).isEmpty());
	}

	@After
	public void stop()
	{
		search.stop();
	}

	private static Account owning(int... ids)
	{
		Map<Integer, Long> held = new HashMap<>();
		for (int id : ids)
		{
			held.put(id, 1L);
		}
		return Account.builder().mode(SearchMode.OWNED_ONLY).owned(OwnedItems.Snapshot.of(held)).build();
	}

	static
	{
		// Before FEW, whose owned items are expanded by the ownership rules, whichever test class ran first.
		OwnershipRules.init(RuneLiteAPI.GSON);
	}

	/** Whip, dragon defender, rune crossbow and runite bolts. */
	private static final Account FEW = owning(4151, 12954, 9185, 9144);

	private FightPlanner.Result plan(FightSearch.Job job) throws Exception
	{
		CompletableFuture<FightPlanner.Result> done = new CompletableFuture<>();
		search.start(job, gen -> listener(done));
		return done.get(60, TimeUnit.SECONDS);
	}

	private FightChoices selected;
	private int lastLayout;
	private final Map<FightChoices, Map<String, FightPlanner.Result>> candidates = new HashMap<>();

	private FightSearch.Listener listener(CompletableFuture<FightPlanner.Result> done)
	{
		return new FightSearch.Listener()
		{
			@Override
			public void progress(double fraction)
			{
				assertTrue(fraction >= 0 && fraction < 1);
			}

			@Override
			public void planning(int layout, int layouts, double fraction)
			{
				assertTrue(fraction >= 0 && fraction < 1);
				lastLayout = layout;
				if (layout == 1) candidates.clear();
			}

			@Override
			public void evaluated(FightChoices choices, Set<String> books, FightPlanner.Result result)
			{
				if (books.size() == 1 && choices.cox("Books") > 0)
					candidates.computeIfAbsent(choices, key -> new HashMap<>()).put(books.iterator().next(), result);
			}

			@Override
			public void done(FightPlanner.Result result, FightChoices resolved)
			{
				searchesAtDelivery = searches.get();
				selected = resolved;
				done.complete(result);
			}

			@Override
			public void upgrades(FightPlanner.Result result, List<String> tips)
			{
				assertSame(result, done.getNow(null));
				purchases.add(tips);
			}

			@Override
			public void failed(Throwable e)
			{
				done.completeExceptionally(e);
			}
		};
	}

	private static FightSearch.Job.JobBuilder job(Fights.Fight fight, Account account)
	{
		return FightSearch.Job.builder().data(data).fight(fight).account(account);
	}

	@Test
	public void rankingIsOptionalAndDoesNotPopulateTheSharedCache() throws Exception
	{
		var raid = Fights.get("tombs of amascut");
		var choices = FightChoices.NONE.withManual(true);
		var owned = owning(4151, 12954, 9185, 9144, 11907).toBuilder()
			.filters(Limits.builder().killSpecials(false).build()).bankKnown(true).build();
		var budget = owned.toBuilder().mode(SearchMode.BUDGET).budget(50_000_000L).prices(Map.of(26219, 50_000_000L)).build();
		var ranked = job(raid, budget).choices(choices.option(Toa.UPGRADES, true)).build();
		// Simulate a gear swap queued while the owned baseline is being computed.
		var swap = new CompletableFuture<Integer>();
		duringOwned = () -> search.submit(() -> swap.complete(searches.get()));
		var main = plan(ranked);
		assertNotNull(main.getWorn());
		var tips = purchases.poll(60, TimeUnit.SECONDS);
		assertNotNull(tips);
		assertFalse(tips.contains("Upgrade comparison unavailable."));
		assertTrue("plan delivered before purchase searches", searchesAtDelivery < searches.get());
		assertTrue(Collections.disjoint(main.getTips(), tips));
		assertTrue("queued work runs before purchase searches", swap.get(5, TimeUnit.SECONDS) < searches.get());
		int count = searches.get();
		lastLayout = 0;
		assertSame(main, plan(ranked));
		assertEquals(tips, purchases.poll(5, TimeUnit.SECONDS));
		assertEquals("no new layouts or upgrade trials", 0, lastLayout);
		plan(job(raid, budget).choices(choices).build());
		assertEquals("main kit stays cached", count, searches.get());
		failOwned = true;
		var fallback = plan(ranked);
		assertEquals(List.of("Upgrade comparison unavailable."), purchases.poll(60, TimeUnit.SECONDS));
		assertFalse(fallback.getTips().contains("Upgrade comparison unavailable."));
		assertEquals(main.getTotalSeconds(), fallback.getTotalSeconds(), 1e-6);
		failOwned = false;
		assertSame(fallback, plan(ranked));
		assertEquals("retry failed rankings", tips, purchases.poll(60, TimeUnit.SECONDS));
		plan(job(raid, owned).choices(choices).build());
		assertTrue("trial results are private", searches.get() > count);
	}

	@Test
	public void thrallsImproveEligiblePlansAndRespectExclusions() throws Exception
	{
		Account plain = owning(4151, 12954, 9185, 9144, ItemID.BOOK_OF_THE_DEAD);
		Account enabled = plain.toBuilder().thrall(true).build();
		FightPlanner.Result plainPlan = plan(job(queen, plain).build());
		FightPlanner.Result boosted = plan(job(queen, enabled).build());
		assertTrue(boosted.getTotalSeconds() < plainPlan.getTotalSeconds());
		assertNotNull(boosted.getRows().get(0).getSearched().getEngine().thrall());
		assertEquals(plainPlan.getTotalSeconds(), plan(job(queen, enabled).arceuusSpells(false).build()).getTotalSeconds(), 1e-8);
		for (Set<String> excluded : List.of(Set.of("arceuus"), Set.copyOf(FightSearch.SPELLBOOKS)))
		{
			FightPlanner.Result blocked = plan(job(queen, enabled.toBuilder().excludedSpellbooks(excluded).build()).build());
			assertNull(blocked.getRows().get(0).getSearched().getEngine().thrall());
		}
		assertEquals(plainPlan.getTotalSeconds(), plan(job(queen, plain).build()).getTotalSeconds(), 1e-8);
		for (SearchMode mode : List.of(SearchMode.OWNED_ONLY, SearchMode.INVENTORY_ONLY, SearchMode.BUDGET))
		{
			Account missing = FEW.toBuilder().thrall(true).mode(mode).build();
			Account excluded = enabled.toBuilder().mode(mode).excluded(Set.of(ItemID.BOOK_OF_THE_DEAD)).build();
			for (Account blocked : List.of(missing, excluded))
			{
				FightPlanner.Result result = plan(job(queen, blocked).build());
				assertNull(mode.toString(), result.getRows().get(0).getSearched().getEngine().thrall());
			}
		}
	}

	@Test
	public void pickingStandardMagicReplansWithoutThralls() throws Exception
	{
		Account account = owning(4151, 12954, 9185, 9144, 1387, ItemID.BOOK_OF_THE_DEAD).toBuilder()
			.thrall(true).spells(SpellFilter.parse("", "fire strike")).build();
		assertNotNull(plan(job(queen, account).build()).getRows().get(0).getSearched().getEngine().thrall());
		FightPlanner.Result result = plan(job(queen, account).choices(FightChoices.NONE.withStyle(0, Style.Type.MAGIC)).build());
		FightPlanner.Row row = result.getRows().get(0);
		assertEquals(Style.Type.MAGIC, row.getPicked());
		assertEquals(Style.Type.MAGIC, row.getTab());
		assertNull(row.getSearched().getEngine().thrall());
	}

	@Test
	public void changingSwitchLimitsOrStylesReusesTheSearches() throws Exception
	{
		FightPlanner.Result first = plan(job(queen, FEW).build());
		assertEquals("one search per target", 2, searches.get());
		assertNotNull(first.getWorn());

		FightPlanner.Result again = plan(job(queen, FEW).maxSwitches(0).switchSlots(2)
			.choices(FightChoices.NONE.withStyle(1, Style.Type.RANGED).withBoss(1)).build());
		assertEquals("planned from the kept searches", 2, searches.get());
		assertEquals(Style.Type.RANGED, again.getRows().get(1).getPicked());

		plan(job(queen, owning(4151, 12954)).build());
		assertEquals("other owned items search again", 4, searches.get());
		plan(job(queen, FEW).build());
		assertEquals("still kept", 4, searches.get());
		search.clear();
		plan(job(queen, FEW).build());
		assertEquals(6, searches.get());
	}

	@Test
	public void aSetupPickOverridesTheFasterWeaponOnTheSameTab() throws Exception
	{
		Account account = owning(4151, 4587, 12954, 9185, 9144);
		FightChoices slash = FightChoices.NONE.withStyle(0, Style.Type.SLASH);
		FightPlanner.Row first = plan(job(queen, account).choices(slash).build()).getRows().get(0);
		assertEquals(4151, first.getOutfit().getWeapon().getId());

		FightChoices scimitar = slash.withWeapon(0, Style.Type.SLASH, 4587);
		FightPlanner.Row picked = plan(job(queen, account).choices(scimitar).build()).getRows().get(0);
		assertEquals(Style.Type.SLASH, picked.getPicked());
		assertEquals(4587, picked.getOutfit().getWeapon().getId());
		assertEquals(2, searches.get());

		FightPlanner.Result unavailable = plan(job(queen, FEW).choices(scimitar).build());
		assertNull(unavailable.getRows().get(0).getPicked());
		assertTrue(unavailable.getNotes().stream().anyMatch(note -> note.contains("picked weapon") && !note.contains("switch slots")));
	}

	@Test
	public void aRaidWeaponPickUsesTheGlobalTargetIndex() throws Exception
	{
		Fights.Fight tob = Fights.get("theatre of blood");
		FightChoices bloat = FightChoices.NONE.withWeapon(2, Style.Type.SLASH, 4587);
		FightPlanner.Result raid = plan(job(tob, owning(4151, 4587, 12954, 9185, 9144, 1409)).choices(bloat)
			.switchSlots(FightPlanner.DEFAULT_RAID_SLOTS).build());
		FightPlanner.Row row = raid.getGroups().get(1).getRows().get(0);
		assertEquals("Bloat", row.getLabel());
		assertEquals(Style.Type.SLASH, row.getPicked());
		assertEquals(4587, row.getOutfit().getWeapon().getId());
	}

	/** A picked melee type or atlatl is among its target's searched tabs, and is honoured or explained. */
	@Test
	public void aPickedTabIsSearchedAndHonoured() throws Exception
	{
		Account account = owning(4151, 12954, 9185, 9144, 13576, 29000, 28991);
		FightPlanner.Result result = plan(job(queen, account)
			.choices(FightChoices.NONE.withStyle(0, Style.Type.CRUSH).withStyle(1, Style.Type.ATLATL)).build());
		assertEquals("each target's search finds every tab", 2, searches.get());
		assertEquals(Style.Type.CRUSH, result.getRows().get(0).getTab());
		assertEquals(Style.Type.CRUSH, result.getRows().get(0).getPicked());
		assertEquals(Style.Type.ATLATL, result.getRows().get(1).getTab());
		assertTrue(result.getNotes().toString(), result.getNotes().isEmpty());

		FightPlanner.Result stab = plan(job(queen, account).choices(FightChoices.NONE.withStyle(0, Style.Type.STAB)).build());
		assertEquals(2, searches.get());
		assertNull(stab.getRows().get(0).getPicked());
		assertEquals(Collections.singletonList("Crawling: no Stab setup was found, so it is planned on Auto."), stab.getNotes());
	}

	/** A Slayer task, unlocked prayers and spellbooks change what a search finds, so each is searched apart. */
	@Test
	public void taskPrayersAndSpellbooksAreSearchedApart() throws Exception
	{
		plan(job(queen, FEW).build());
		assertEquals(2, searches.get());
		assertEquals(Arrays.asList(false, true), flags);

		Fights.Fight taskOnly = new Fights.Fight("q", "Q", null, queen.getGroups(), null, true, false, Layout.NONE);
		plan(job(taskOnly, FEW).build());
		assertEquals(4, searches.get());
		assertEquals(Arrays.asList(true, true), flags);
		plan(job(queen, FEW).onTask(true).build());
		assertEquals("on a task: the task-only fight's searches", 4, searches.get());

		plan(job(queen, FEW).unlockedPrayers(false).build());
		assertEquals(6, searches.get());
		assertEquals(Arrays.asList(false, false), flags);
		plan(job(queen, FEW).ancientMagicks(false).build());
		assertEquals(8, searches.get());
	}

	@Test
	public void limitsFollowTheSpellbooksAndTheWildernessLimit()
	{
		assertEquals(new HashSet<>(FightSearch.SPELLBOOKS), FightSearch.limits(job(queen, FEW).build()).getSpellbooks());
		assertEquals(Collections.singleton("standard"),
			FightSearch.limits(job(queen, FEW).ancientMagicks(false).arceuusSpells(false).build()).getSpellbooks());
		assertEquals(new HashSet<>(Arrays.asList("standard", "ancient")),
			FightSearch.limits(job(queen, FEW).arceuusSpells(false).build()).getSpellbooks());

		Fights.Fight vetion = Fights.get("vet'ion");
		Limits risked = FightSearch.limits(job(vetion, FEW).wildernessItems(2).build());
		assertTrue(risked.isWildernessRiskLimited());
		assertEquals(2, risked.getMaxExpensiveItems());
		assertTrue("expensive items are known by price", FightSearch.priced(risked));
		assertFalse("no limit", FightSearch.limits(job(vetion, FEW).build()).isWildernessRiskLimited());
		assertFalse("not in the Wilderness", FightSearch.limits(job(queen, FEW).wildernessItems(2).build()).isWildernessRiskLimited());
		Limits theirs = FightSearch.limits(job(vetion, FEW).wildernessLimited(true).wildernessThreshold(500_000)
			.wildernessMaxRisk(2_000_000).build());
		assertTrue("limited to no expensive items at all", theirs.isWildernessRiskLimited());
		assertEquals(0, theirs.getMaxExpensiveItems());
		assertEquals(500_000, theirs.getExpensiveItemThreshold());
		assertEquals(2_000_000, theirs.getMaxTotalRisk());

		// The whole plan's risk: worn and carried together, each item once, but for the most valuable items kept.
		Map<Integer, Long> values = new HashMap<>(Map.of(1, 5_000_000L, 2, 900_000L, 3, 600_000L, 4, Long.MAX_VALUE));
		List<Gear> items = new ArrayList<>();
		for (int id : new int[]{1, 2, 3, 2})
		{
			Gear item = new Gear();
			item.setId(id);
			items.add(item);
		}
		java.util.function.ToLongFunction<Gear> value = item -> values.get(item.getId());
		Limits capped = FightSearch.limits(job(vetion, FEW).wildernessItems(1).wildernessMaxRisk(1_500_000).build());
		assertEquals("all but the one kept", 1_500_000, FightPlanner.lost(items, value, capped));
		assertTrue("over the cap", FightPlanner.lost(items, value,
			FightSearch.limits(job(vetion, FEW).wildernessItems(1).wildernessMaxRisk(1_499_999).build())) > 1_499_999);
		assertEquals("all kept", 0, FightPlanner.lost(items, value,
			FightSearch.limits(job(vetion, FEW).wildernessItems(3).wildernessMaxRisk(1).build())));
		assertEquals("no total risk set", 0, FightPlanner.lost(items, value, risked));
		Gear unpriced = new Gear();
		unpriced.setId(4);
		items.add(unpriced);
		Limits two = FightSearch.limits(job(vetion, FEW).wildernessItems(2).wildernessMaxRisk(1_500_000).build());
		assertEquals("an unpriced item is kept first", 1_500_000, FightPlanner.lost(items, value, two));
		values.put(5, Long.MAX_VALUE);
		Gear another = new Gear();
		another.setId(5);
		items.add(another);
		assertTrue("one lost is over any cap, without overflowing", FightPlanner.lost(items, value, two) > 1_500_000);
		assertFalse(FightSearch.priced(FightSearch.limits(job(queen, FEW).build())));
	}

	/** A Wilderness fight's plan takes at most the risked items worth 1m or unpriced: the whip or the defender here. */
	@Test
	public void aWildernessPlanRisksAtMostTheItemsAllowed() throws Exception
	{
		Fights.Fight wild = new Fights.Fight("q", "Q", null, queen.getGroups(), null, false, true, Layout.NONE);
		Map<Integer, Long> prices = new HashMap<>();
		prices.put(4151, 2_000_000L);
		prices.put(9185, 10_000L);
		prices.put(9144, 100L);
		Account priced = FEW.toBuilder().prices(prices).build();
		Set<Integer> free = items(plan(job(wild, priced).build()));
		assertTrue(free.toString(), free.containsAll(Arrays.asList(4151, 12954)));
		Set<Integer> risked = items(plan(job(wild, priced).wildernessItems(1).build()));
		assertFalse(risked.toString(), risked.containsAll(Arrays.asList(4151, 12954)));
		assertFalse(risked.toString(), risked.isEmpty());
	}

	/** The ids of everything a plan wears going in or carries. */
	private static Set<Integer> items(FightPlanner.Result result)
	{
		Set<Integer> items = new HashSet<>();
		result.getCarried().forEach(g -> items.add(g.getId()));
		for (Slot slot : Slot.values())
		{
			Optional.ofNullable(result.getWorn() == null ? null : result.getWorn().get(slot)).ifPresent(g -> items.add(g.getId()));
		}
		return items;
	}

	@Test
	public void unlockedPrayersArePrayedOnlyWhenAssumed()
	{
		Set<String> unlocked = new HashSet<>(Arrays.asList("chivalry", "piety", "rigour", "augury", "deadeye", "mystic vigour",
			"zeal"));
		Map<Combat, OffensivePrayer> assumed = FightSearch.prayers(data, Account.builder().build(), true);
		Map<Combat, OffensivePrayer> not = FightSearch.prayers(data, Account.builder().build(), false);
		for (Combat cls : Combat.values())
		{
			assertTrue(cls + ": " + assumed.get(cls).getName(), unlocked.contains(assumed.get(cls).getName()));
			assertFalse(cls + ": " + not.get(cls).getName(), unlocked.contains(not.get(cls).getName()));
		}
		assertEquals("eagle eye", not.get(Combat.RANGED).getName());
		assertEquals("mystic might", not.get(Combat.MAGIC).getName());
	}

	/** An Error such as a stack overflow is told as a failure, not left searching; a stopped search takes no work. */
	@Test
	public void anErrorIsToldAndAStoppedSearchTakesNoWork() throws Exception
	{
		FightSearch failing = new FightSearch(RuneLiteAPI.GSON, (game, scaled, styles, account, limits, onTask, prayers,
			raidPotions, cluster, cancelled, progress) ->
		{
			throw new StackOverflowError();
		});
		CompletableFuture<FightPlanner.Result> done = new CompletableFuture<>();
		failing.start(job(queen, FEW).build(), gen -> listener(done));
		try
		{
			done.get(60, TimeUnit.SECONDS);
			fail("planned");
		}
		catch (ExecutionException e)
		{
			assertTrue(String.valueOf(e.getCause()), e.getCause() instanceof StackOverflowError);
		}
		failing.stop();
		failing.submit(() -> { });
		failing.start(job(queen, FEW).build(), gen -> listener(done));
	}

	@Test
	public void ocellusFinalQuadrantResetsDefenceAndPacksBothSwitches() throws Exception
	{
		Fights.Fight raid = Fights.get("the fractured archive");
		var job = job(raid, FEW).party(4).choices(FightChoices.NONE.withManual(true)).build();
		var plan = plan(job);
		var boss = plan.getGroups().get(4);
		var phases = boss.getGroup().getTargets();
		assertEquals(8, phases.size());
		assertEquals(5, boss.getRows().size());
		assertNotEquals(phases.get(2).getBar(), phases.get(3).getBar());
		assertEquals(phases.get(3).getBar(), phases.get(4).getBar());
		assertFalse(phases.get(3).allows(Combat.MELEE));
		assertFalse(phases.get(4).allows(Combat.RANGED));
		var rows = boss.getRows();
		Monster third = rows.get(2).getSearched().getEngine().getMonster();
		Monster last = rows.get(3).getSearched().getEngine().getMonster();
		assertEquals(250, third.getDefenceLevel());
		assertEquals(250, third.getDefRanged());
		assertEquals(166, last.getDefenceLevel());
		assertEquals(150, Specials.NONE.withElderMaul(1).apply(last).getDefenceLevel());
		assertEquals(100, last.getDefMagic());
		assertEquals(100, last.getDefRanged());
		assertEquals(100, last.getDefLightOrStandard());
		assertEquals(100, last.getDefHeavyOrStandard());
		assertSame(last, rows.get(4).getSearched().getEngine().getMonster());
		assertEquals(third.getHitpoints(), last.getHitpoints());
		double share = third.getHitpoints() / 4.0;
		assertEquals(share * 0.75, phases.get(2).work(4, third.getHitpoints()), 0);
		for (int i : List.of(3, 4))
		{
			assertEquals(share / 8, phases.get(i).work(4, last.getHitpoints()), 0);
			assertTrue(Double.isFinite(rows.get(i).getSeconds()));
		}
		assertEquals(Combat.RANGED, rows.get(3).getStyle());
		assertEquals(Combat.MELEE, rows.get(4).getStyle());
		var gear = FightPlan.items(plan.getWorn());
		gear.addAll(plan.getCarried());
		assertTrue(gear.containsAll(FightPlan.items(rows.get(3).getOutfit())));
		assertTrue(gear.containsAll(FightPlan.items(rows.get(4).getOutfit())));

		int grounded = raid.getGroups().stream().mapToInt(group -> group.getTargets().size()).sum() - 4;
		var current = FightSearch.current(job, rows.get(4), raid.getGroups().size() - 1, grounded, plan.getWorn(),
			Specials.NONE.withElderMaul(2), "standard", () -> false);
		assertEquals("P3 drains on the same NPC must not leak into P4", 166,
			current.getSearched().getEngine().getMonster().getDefenceLevel());
	}

	@Test
	public void archiveRolesKeepBombWorkOptionalAndSeparateBorksStun() throws Exception
	{
		var raid = Fights.get("the fractured archive");
		int bork = LayoutTest.room(raid, "Bork and the Smorks");
		var route = FightChoices.NONE.withManual(true).withIncluded(LayoutTest.room(raid, "Ezekiel"), false)
			.withIncluded(bork, true);
		var kit = owning(4151, 12954, 9185, 9144, 3204, 13263);
		var result = plan(job(raid, kit).party(4).choices(route.withCrystals(true)).build());
		var guardian = result.getGroups().get(0).getRows().get(0);
		var melee = guardian.getSearched().getSetups().get(Combat.MELEE);
		assertNotNull(melee);
		assertTrue(melee.stream().anyMatch(setup -> setup.getLoadout().getWeapon().getId() == 3204));
		assertTrue(melee.stream().noneMatch(setup -> setup.getLoadout().getWeapon().getId() == 4151));
		var ogre = result.getGroups().get(1).getRows();
		assertEquals(3, ogre.size());
		assertEquals(Phase.BORK_25, ogre.get(1).getSearched().getEngine().getMonster().getPhase());
		assertEquals(Phase.BORK_STUNNED, ogre.get(2).getSearched().getEngine().getMonster().getPhase());
		assertEquals(1, ogre.get(2).getStats().getAccuracy(), 0);
		var rows = result.getGroups().get(4).getRows();
		assertEquals(8, rows.size());
		assertEquals("ocellus (phase 3)", raid.boss());
		assertEquals(Combat.RANGED, rows.get(1).getStyle());
		assertEquals("void rift", rows.get(5).getMonster());
		assertEquals("void siphon", rows.get(6).getMonster());
		assertEquals("void augmenter", rows.get(7).getMonster());
		assertEquals(1, rows.get(5).getStats().getAccuracy(), 0);
		assertEquals(1, rows.get(6).getStats().getAccuracy(), 0);
		assertEquals(5, plan(job(raid, kit).party(4).choices(route).build()).getGroups().get(4).getRows().size());
	}

	@Test
	public void compareArchiveBooksRoutesAndCarriedItems() throws Exception
	{
		var raid = Fights.get("the fractured archive");
		var kit = owning(4151, 12954, 9185, 9144, 27610, 11212, ItemID.BOOK_OF_THE_DEAD).toBuilder().thrall(true).build();
		var choices = FightChoices.NONE.cox("Learner", 1).cox("Books", 1).cox("Savings", 1);
		var result = plan(job(raid, kit).party(4).switchSlots(16).choices(choices).build());
		assertEquals(24, lastLayout);
		assertEquals(6, result.getSlotLimit());
		assertTrue(result.getSlots() > 0 && result.getSlots() <= 6);
		assertEquals(result.getSlots(), result.getSavings().size());
		assertTrue(RaidKit.rows(result).stream().allMatch(row -> row.getMaxSwitches() <= 2));
		assertEquals(8, candidates.size());
		var books = candidates.get(selected);
		assertEquals(Set.of("standard", "ancient", "arceuus"), books.keySet());
		assertTrue(books.containsValue(result));
		assertTrue(RaidKit.rows(books.get("arceuus")).stream().anyMatch(row ->
			row.engine().support(row.outfit).contains(com.bestgearsetupfights.calc.SupportSpell.THRALL)));
		var manual = selected.withManual(true);
		var none = kit.toBuilder().excludedSpellbooks(Set.copyOf(FightSearch.SPELLBOOKS)).build();
		result = plan(job(raid, none).choices(manual).build());
		assertTrue(candidates.isEmpty());
		var blocked = kit.toBuilder().excludedSpellbooks(Set.of("standard")).build();
		result = plan(job(raid, blocked).choices(manual.cox("Swords", 1)).build());
		assertEquals(2, lastLayout);
		assertEquals(Set.of("ancient", "arceuus"), candidates.get(selected).keySet());
		result = plan(job(raid, kit).choices(manual).ancientMagicks(false).arceuusSpells(false).build());
		assertEquals(1, lastLayout);
		assertEquals(Set.of("standard"), candidates.get(selected).keySet());
	}

	@Test
	public void changingOnlyAddDensityInvalidatesJustThatTarget() throws Exception
	{
		var raid = Fights.get("the fractured archive");
		var gear = owning(4151, 12954, 9185, 9144, 27610, 11212);
		var choices = FightChoices.NONE.withManual(true);
		var job = job(raid, gear).party(4).choices(choices);
		var packed = plan(job.build()).getGroups().get(2).getRows().get(1);
		assertEquals(2, packed.getStats().getTargetsHit());
		int count = searches.get();
		var loose = plan(job.choices(choices.cox("Binders", 1)).build()).getGroups().get(2).getRows().get(1);
		assertEquals(1, loose.getStats().getTargetsHit());
		assertEquals(count + 1, searches.get());
		assertTrue(loose.getSeconds() > packed.getSeconds());
	}

	@Test
	public void archiveAddWavesUseGroupedDamageOnlyOnTheSelectedAdds() throws Exception
	{
		Fights.Fight raid = Fights.get("the fractured archive");
		int moia = LayoutTest.room(raid, "Moia");
		for (boolean binders : List.of(true, false))
		{
			var route = FightChoices.NONE.withManual(true).withIncluded(moia, binders)
				.withIncluded(LayoutTest.room(raid, "Dreadnoth"), !binders)
				.withIncluded(LayoutTest.room(raid, "Dagon'hai"), binders)
				.withIncluded(LayoutTest.room(raid, "Xarth"), !binders);
			int weapon = binders ? 27610 : 11959; // Venator bow or black chinchompas
			var account = owning(4151, 12954, 9185, 9144, 11212, weapon, 3024);
			var plan = plan(job(raid, account).choices(route).party(4).switchSlots(12).build());
			var room = plan.getGroups().get(2);
			var adds = room.getRows().get(1);
			assertEquals(binders ? "Binders" : "Jellies", adds.getLabel());
			assertEquals(weapon, adds.getOutfit().getWeapon().getId());
			assertEquals(binders ? 2 : 3, adds.getStats().getTargetsHit());
			assertEquals(1, room.getRows().get(0).getStats().getTargetsHit());
			assertTrue(adds.getStats().getDps() > adds.getStats().getPrimaryDps());
			double hp = adds.getSearched().getEngine().getTargetHitpoints();
			assertEquals((binders ? 8 : 4 * 18 + 3.5) * hp / 4, adds.getSeconds() * adds.getStats().getDps(), 1e-6);
			List<String> visited = new ArrayList<>();
			RaidPrayer.TFA.restores(plan, account, group ->
			{
				visited.add(group.getGroup().getLabel());
				return 80;
			});
			assertEquals(List.of("Archive Guardian", "Ezekiel", binders ? "Moia" : "Dreadnoth"), visited);
		}
	}

	@Test
	public void warningForAnUnavailableStyleDoesNotMakeAutoTakeASlowerRoute() throws Exception
	{
		Fights.Fight raid = Fights.get("the fractured archive");
		int bork = LayoutTest.room(raid, "Bork and the Smorks");
		FightPlanner.Result reference = plan(job(raid, FEW).build());
		int winner = selected.getExcluded().contains(bork) ? LayoutTest.room(raid, "Ezekiel") : bork;
		int first = raid.getGroups().subList(0, winner).stream().mapToInt(g -> g.getTargets().size()).sum();
		FightChoices pick = FightChoices.NONE.withStyle(first, Style.Type.ATLATL);
		FightPlanner.Result auto = plan(job(raid, FEW).choices(pick).build());
		assertFalse(auto.getNotes().isEmpty());
		assertEquals(reference.getTotalSeconds(), auto.getTotalSeconds(), 1e-8);
	}

	@Test
	public void scalingAndPhasesPreserveTheRaidClassificationUsedForCacheKeys() throws Exception
	{
		Monsters monsters = Monsters.get(RuneLiteAPI.GSON);
		List<Fights.Fight> fights = new ArrayList<>(Fights.all());
		fights.addAll(Fights.raids());
		List<Scaling.Settings> profiles = List.of(Scaling.Settings.builder().build(),
			Scaling.Settings.builder().partySize(4).toaRaidLevel(300).toaPathLevel(2).build(),
			Scaling.Settings.builder().partySize(8).toaRaidLevel(600).toaPathLevel(6).coxChallengeMode(true).build());
		for (Fights.Fight fight : fights)
		{
			for (Fights.Group group : fight.getGroups())
			{
				for (Fights.Target target : group.getTargets())
				{
					Monster base = monsters.monster(target.getMonster());
					Scaling.Raid raid = Scaling.raid(base);
					for (Scaling.Settings profile : profiles)
					{
						Monster scaled = search.scaled(base, target, profile);
						assertNotSame(base, scaled);
						assertEquals(target.getMonster(), raid, Scaling.raid(scaled));
					}
				}
			}
		}
	}

	@Test
	public void toaTeammatesAndKephriInvocationsChangeWorkWithoutPackingTheirWeapons() throws Exception
	{
		var toa = Fights.get("tombs of amascut");
		var choices = FightChoices.NONE.withManual(true).option(Toa.SWARM, true);
		var job = job(toa, FEW.toBuilder().filters(Limits.builder().killSpecials(false).build()).build())
			.choices(choices).party(2).raidLevel(300);
		var normal = plan(job.build());
		var more = choices.option(Toa.MEDIC, true).option(Toa.OVERLORDS, true);
		var raid = plan(job.choices(more).build());
		var adds = raid.getGroups().get(2).getRows();
		var regular = normal.getGroups().get(2).getRows();
		for (int i : List.of(2, 4, 5))
			assertEquals(adds.get(i).getLabel(), regular.get(i).getSeconds() * (i == 5 ? 1.5 : 2), adds.get(i).getSeconds(), 1e-6);
		var partner = more.option(Toa.PARTNER, true).withTeamBgs(1).withTeamRalos(0).withTeamMaul(0);
		assertEquals(partner, FightChoices.parse(FightChoices.format(Map.of(toa.getKey(), partner))).get(toa.getKey()));
		job.account(FEW.toBuilder().filters(Limits.builder().killSpecials(true).build()).build());
		var alone = plan(job.choices(partner.withTeamBgs(0)).build());
		var helped = plan(job.choices(partner).build());
		assertEquals(5, helped.getGroups().get(2).getRows().size());
		assertFalse(helped.getCarried().contains(data.findItem(11804)));
		var phases = helped.getGroups().get(5).getRows();
		assertTrue(phases.get(5).getSeconds() < alone.getGroups().get(5).getRows().get(5).getSeconds());
		var slow = plan(job.account(FEW.toBuilder().filters(Limits.builder().killSpecials(false).build()).build()).choices(choices.option(Toa.SLOW, true)).build());
		assertTrue(slow.getTotalSeconds() > normal.getTotalSeconds());
		assertEquals(regular.get(5).getStats().getExpectedSpeedTicks() + 1,
			slow.getGroups().get(2).getRows().get(5).getStats().getExpectedSpeedTicks(), 0);
	}

	@Test
	public void leavingTombsReusesTheWholePlanAfterAnOutOfOrderClear() throws Exception
	{
		var toa = Fights.get("tombs of amascut");
		var before = job(toa, FEW).raidLevel(300).build();
		var original = plan(before);
		var winner = selected;
		int zebak = LayoutTest.room(toa, "Zebak");
		int other = winner.order(toa).get(0) == zebak ? LayoutTest.room(toa, "Kephri") : zebak;
		var progress = before.toBuilder().choices(before.choices.withStarted(List.of(other))).build();
		assertNotSame(original, plan(progress));
		assertEquals(other, (int) selected.order(toa).get(0));
		assertEquals(6, lastLayout);
		int count = searches.get();
		lastLayout = 0;
		var items = new OwnedItems(null, null);
		items.catalogue(data);
		// The published snapshot at the exit can still contain salts for a tick.
		var held = new HashMap<>(FEW.owned.quantities);
		held.put(27345, 1L);
		held.put(13441, 3L);
		var now = FEW.toBuilder().owned(OwnedItems.Snapshot.of(items.relevant(held, 0)))
			.held(OwnedItems.Snapshot.of(held)).prices(Map.of(11802, 123456L)).build();
		assertSame(original, plan(before.toBuilder().account(now).build()));
		assertEquals(winner, selected);
		assertEquals("no route comparison", 0, lastLayout);
		assertEquals("no new searches", count, searches.get());
		assertEquals(123456L, original.groups.get(0).rows.get(0).engine().itemCost(data.findItem(11802)));
		search.clear();
		assertNotSame("profile reset", original, plan(before));
	}

	@Test
	public void supplyPlanningUsesHeldIdsButIgnoresStackSizes() throws Exception
	{
		var chambers = Fights.get("chambers of xeric");
		var choices = FightChoices.NONE;
		for (int group = 0; group < chambers.groups.size() - 1; group++)
			choices = choices.withIncluded(group, false);
		var job = job(chambers, FEW).choices(choices).build();
		var empty = plan(job);
		var held = FEW.toBuilder().held(OwnedItems.Snapshot.of(Map.of(5340, 1L))).build();
		var stocked = plan(job.toBuilder().account(held).build());
		assertNotSame("a filled watering can changes Olm's advice", empty, stocked);
		var overload = held.toBuilder().held(OwnedItems.Snapshot.of(Map.of(5340, 1L, 20996, 1L))).build();
		assertSame("Chambers provides overloads", stocked, plan(job.toBuilder().account(overload).build()));
		var more = held.toBuilder().held(OwnedItems.Snapshot.of(Map.of(5340, 2L))).build();
		assertSame(stocked, plan(job.toBuilder().account(more).build()));
	}

	@Test
	public void raidPlanRequiresMatchingGearLevelsSettingsAndBudgetPrices() throws Exception
	{
		var toa = Fights.get("tombs of amascut");
		var request = job(toa, FEW).choices(FightChoices.NONE.withManual(true)).build();
		var budget = FEW.toBuilder().mode(SearchMode.BUDGET).budget(10_000).build();
		for (var changed : List.of(
			request.toBuilder().account(owning(4151, 12954, 9185, 9144, 11907)).build(),
			request.toBuilder().account(FEW.toBuilder().levels(new Levels(95, 99, 99, 99, 99, 99, 99, 99)).build()).build(),
			request.toBuilder().raidLevel(300).build(), request.toBuilder().party(3).build(),
			request.toBuilder().switchSlots(2).build(), request.toBuilder().choices(request.choices.option(Toa.WALK, true)).build(),
			request.toBuilder().account(budget).build()))
		{
			var original = plan(request);
			lastLayout = 0;
			var result = plan(changed);
			assertNotSame(original, result);
			assertTrue(lastLayout > 0);
			assertSame(result, plan(changed));
		}
		var priced = request.toBuilder().account(budget).build();
		assertNotSame(plan(priced), plan(priced.toBuilder()
			.account(budget.toBuilder().prices(Map.of(11907, 5000L)).build()).build()));
	}

	@Test
	public void autoScalesOnlyMissingTargetsAndKeepsSpellbookAlternativesOutOfTheCache() throws Exception
	{
		Fights.Fight toa = Fights.get("tombs of amascut");
		Account enabled = owning(4151, 12954, 9185, 9144, ItemID.BOOK_OF_THE_DEAD).toBuilder().thrall(true).build();
		var walk = FightChoices.NONE.option(Toa.WALK, true);
		FightSearch.Job both = job(toa, enabled).choices(walk).raidLevel(300).party(4).build();
		FightPlanner.Result first = plan(both);
		assertEquals(48, lastLayout);
		assertEquals("53 distinct searches per spellbook across 24 routes", 106, searches.get());
		var wardens = first.getGroups().get(5).getRows();
		var p3 = wardens.get(4).getSearched().getEngine().getMonster();
		var p4 = wardens.get(5).getSearched().getEngine().getMonster();
		assertEquals(150, p3.getDefenceLevel());
		assertEquals(180, p4.getDefenceLevel());
		assertEquals(p3.getHitpoints() / 4, p4.getHitpoints());
		assertEquals(120, Specials.NONE.withBandosGodswordDamage(100).apply(p4).getDefenceLevel());
		assertEquals(searches.get(), copies.get());
		FightChoices winner = selected;
		assertEquals(first.getTotalSeconds(), plan(both).getTotalSeconds(), 0);
		assertEquals(winner, selected);

		Account arceuus = enabled.toBuilder().excludedSpellbooks(Set.of("standard", "ancient")).build();
		FightPlanner.Result only = plan(job(toa, arceuus).choices(walk).raidLevel(300).party(4).build());
		assertEquals(24, lastLayout);
		only.getGroups().forEach(group -> group.getRows().forEach(row -> assertNull(row.getSearched().getAlternative())));
		assertEquals("warm routes reuse both books", 106, searches.get());
		assertEquals("no scaled copies on either warm job", 106, copies.get());
	}

	@Test
	public void autoMatchesTheFastestManualRaidAndReusesSearches() throws Exception
	{
		for (String name : List.of("tombs of amascut", "the fractured archive"))
		{
			Fights.Fight raid = Fights.get(name);
			FightChoices base = FightChoices.NONE.in(raid);
			FightPlanner.Result auto = plan(job(raid, FEW).build());
			FightChoices winner = selected;
			int calls = searches.get();
			List<FightChoices> routes = raid.getLayout().alternatives(raid, base);
			assertEquals(routes.size(), lastLayout);
			assertEquals(name, "toa".equals(raid.getRaid()) ? 24 : 8, new HashSet<>(routes).size());
			boolean matched = false;
			for (FightChoices route : routes)
			{
				FightPlanner.Result manual = plan(job(raid, FEW).choices(route.withManual(true)).build());
				assertTrue(name, FightSearch.BY_TIME.compare(auto, manual) <= 0);
				if (route.in(raid).equals(winner))
				{
					matched = true;
					assertEquals(name, manual.getTotalSeconds(), auto.getTotalSeconds(), 1e-6);
				}
			}
			assertTrue(name, matched);
			assertEquals(name, calls, searches.get());
		}
	}

	@Test
	public void movingAnExcludedPathDoesNotRescaleTheOtherPaths() throws Exception
	{
		Fights.Fight toa = Fights.get("tombs of amascut");
		FightChoices skipped = FightChoices.NONE.withManual(true)
			.withIncluded(LayoutTest.room(toa, "Baboons"), false).withIncluded(LayoutTest.room(toa, "Ba-Ba"), false);
		FightPlanner.Result first = plan(job(toa, FEW).choices(skipped).build());
		int calls = searches.get();
		List<Integer> last = toa.getLayout().before(skipped.order(toa), LayoutTest.room(toa, "Ba-Ba"), -1);
		FightPlanner.Result moved = plan(job(toa, FEW).choices(skipped.withOrder(last)).build());
		assertEquals(calls, searches.get());
		assertEquals(first.getTotalSeconds(), moved.getTotalSeconds(), 1e-8);
	}

	/** Only Walk the Path levels later rooms, using the distribution of the random rolls. */
	@Test
	public void laterPathsUseExpectedHealthWithWalkThePath() throws Exception
	{
		Fights.Fight toa = Fights.get("tombs of amascut");
		Fights.Fight paths = new Fights.Fight("paths", "Paths", null, Arrays.asList(toa.getGroups().get(LayoutTest.room(toa, "Zebak")),
			toa.getGroups().get(LayoutTest.room(toa, "Ba-Ba"))), "toa", false, false,
			new Layout(true, false, Collections.emptySet(), Collections.emptyList(), Collections.emptyList()));
		assertEquals(Arrays.asList(2, 6, 6, 3), Arrays.asList(FightSearch.pathLevel(2, 0), FightSearch.pathLevel(5, 1),
			FightSearch.pathLevel(4, 3), FightSearch.pathLevel(-1, 3)));
		var walk = FightChoices.NONE.option(Toa.WALK, true).option(Toa.PATHSEEKER, true).withManual(true);
		FightChoices reversed = walk.withOrder(Arrays.asList(1, 0));

		plan(job(paths, FEW).choices(walk).party(1).raidLevel(300).build());
		int zebakFirst = health("zebak");
		int baBaSecond = health("ba-ba");
		plan(job(paths, FEW).party(1).raidLevel(300).choices(reversed).build());
		int zebakSecond = health("zebak");
		assertTrue(zebakSecond + " after " + zebakFirst, zebakSecond > zebakFirst);
		assertTrue(health("ba-ba") + " before " + baBaSecond, health("ba-ba") < baBaSecond);
		// The second path gains one level in four of six outcomes.
		plan(job(paths, FEW).choices(FightChoices.NONE.withManual(true).option(Toa.PATHFINDER, true)).party(1).raidLevel(300).build());
		assertEquals(zebakSecond, Math.round((zebakFirst + 2 * health("zebak")) / 3f));
		search.clear();
		plan(job(paths, FEW).choices(reversed.option(Toa.WALK, false)).party(1).raidLevel(300).build());
		assertEquals(zebakFirst, health("zebak"));
	}

	/**
	 * The first two rooms met go without the raid's potions; a later one set to go without them is searched without
	 * them, and searched again when that changes.
	 */
	@Test
	public void aRoomCanGoWithoutTheRaidsPotions() throws Exception
	{
		Fights.Fight toa = Fights.get("tombs of amascut");
		Fights.Fight paths = new Fights.Fight("paths", "Paths", null, Arrays.asList(toa.getGroups().get(LayoutTest.room(toa, "Ba-Ba")),
			toa.getGroups().get(LayoutTest.room(toa, "Baboons")), toa.getGroups().get(LayoutTest.room(toa, "Zebak"))), "toa", false, false,
			new Layout(true, false, Collections.emptySet(), Collections.emptyList(), Collections.emptyList()));
		plan(job(paths, FEW).choices(FightChoices.NONE.withManual(true)).party(1).raidLevel(300).build());
		plain.forEach((name, without) -> assertEquals(name, !name.toLowerCase(Locale.ROOT).startsWith("zebak"), without));
		int before = searches.get();
		FightPlanner.Result result = plan(job(paths, FEW).party(1).raidLevel(300).choices(FightChoices.NONE.withManual(true).withRaidPotions(2, false)).build());
		assertTrue(searches.get() > before);
		assertFalse(plain.toString(), plain.containsValue(false));
		assertFalse(result.getGroups().get(2).getRows().isEmpty());
		result.getGroups().forEach(group -> group.getRows().forEach(row -> assertFalse(row.getLabel(), row.getSearched().isRaidPotions())));
		List<Potion> handed = new ArrayList<>(data.getPotions("attack"));
		handed.removeIf(potion -> !potion.isRaidSupply());
		assertFalse(handed.isEmpty());
		assertTrue(handed.stream().noneMatch(FightSearch.boosts(FEW, FightSearch.limits(FEW), false)));
		assertTrue(handed.stream().allMatch(FightSearch.boosts(FEW, FightSearch.limits(FEW), true)));
	}

	@Test
	public void liveTombsStatsReplacePrepotsAndPlannedSaltsWithoutChangingThePlan() throws Exception
	{
		var toa = Fights.get("tombs of amascut");
		var paths = new Fights.Fight("paths", "Paths", null, List.of(toa.groups.get(LayoutTest.room(toa, "Ba-Ba")),
			toa.groups.get(LayoutTest.room(toa, "Baboons")), toa.groups.get(LayoutTest.room(toa, "Zebak"))),
			"toa", false, false, new Layout(true, false, Set.of(), List.of(), List.of()));
		var request = job(paths, FEW).choices(FightChoices.NONE.withManual(true)).raidLevel(300).build();
		var plan = plan(request);
		for (int group : List.of(0, 2))
		{
			var original = plan.groups.get(group).rows.get(0);
			assertEquals(group == 2, original.searched.raidPotions);
			int plannedMagic = original.engine().getMagic();
			assertEquals(group == 2, plannedMagic > 99);
			var local = FEW.toBuilder().mode(SearchMode.INVENTORY_ONLY);
			// No bottle remains after pre-potting. A later brew drain still counts with potions in hand.
			var high = local.live(new int[]{118, 118, 112, 108}).build();
			var low = local.owned(owning(4151, 12954, 9185, 9144, 12695, 2444).owned)
				.live(new int[]{85, 80, 83, 79}).build();
			int first = paths.groups.subList(0, group).stream().mapToInt(g -> g.targets.size()).sum();
			var boosted = FightSearch.current(request.toBuilder().account(high).build(), original, group, first,
				plan.initial, Specials.NONE, "standard", () -> false);
			var drained = FightSearch.current(request.toBuilder().account(low).build(), original, group, first,
				plan.initial, Specials.NONE, "standard", () -> false);
			assertEquals(108, boosted.engine().getMagic());
			assertEquals(79, drained.engine().getMagic());
			assertEquals(99, drained.engine().getLevels().magic);
			assertEquals(99, drained.engine().getLevels().attack);
			for (var type : List.of(Style.Type.SLASH, Style.Type.RANGED))
			{
				var outfit = boosted.searched.typed.get(type).get(0).loadout;
				var before = boosted.engine().stats(outfit);
				var after = drained.engine().stats(outfit);
				assertTrue(type.name(), before.accuracy > after.accuracy);
				assertTrue(type.name(), before.maxHit > after.maxHit);
			}
			var shown = RaidKit.results(drained.searched, drained.searched.typed, low, null);
			assertTrue(shown.potions.values().stream().allMatch(List::isEmpty));
			assertEquals(plannedMagic, original.engine().getMagic());
		}
		lastLayout = 0;
		assertSame(plan, plan(request));
		assertEquals(0, lastLayout);
	}

	/** Raid scaling leaves the Baboons alone, but the raid's potions boost against them, so the tick searches them apart. */
	@Test
	public void anUnscaledRaidTargetIsSearchedApartWithoutTheRaidsPotions() throws Exception
	{
		Fights.Fight toa = Fights.get("tombs of amascut");
		Fights.Fight rooms = new Fights.Fight("rooms", "Rooms", null, Arrays.asList(toa.getGroups().get(LayoutTest.room(toa, "Ba-Ba")),
			toa.getGroups().get(LayoutTest.room(toa, "Zebak")), toa.getGroups().get(LayoutTest.room(toa, "Baboons"))), "toa", false, false,
			new Layout(true, false, Collections.emptySet(), Collections.emptyList(), Collections.emptyList()));
		plan(job(rooms, FEW).party(1).raidLevel(300).choices(FightChoices.NONE.withManual(true)).build());
		assertTrue(plain.toString(), plain.entrySet().stream().anyMatch(e -> e.getKey().toLowerCase(Locale.ROOT).contains("baboon") && !e.getValue()));
		plain.clear();
		plan(job(rooms, FEW).party(1).raidLevel(300).choices(FightChoices.NONE.withManual(true).withRaidPotions(2, false)).build());
		assertTrue(plain.toString(), plain.entrySet().stream().anyMatch(e -> e.getKey().toLowerCase(Locale.ROOT).contains("baboon") && e.getValue()));
	}

	/** The most hitpoints a monster whose name starts so was last searched with. */
	private int health(String name)
	{
		return health.entrySet().stream().filter(e -> e.getKey().toLowerCase(Locale.ROOT).startsWith(name))
			.mapToInt(Map.Entry::getValue).max().orElseThrow(() -> new AssertionError(health.keySet().toString()));
	}

	@Test
	public void targetsWithTheSameStatsShareOneSearch() throws Exception
	{
		Fights.Target crawling = queen.getGroups().get(0).getTargets().get(0);
		Fights.Fight twice = new Fights.Fight("twice", "Twice", null,
			Collections.singletonList(new Fights.Group("Twice", Arrays.asList(crawling, crawling), 0, 0)), null, false, false, Layout.NONE);

		FightPlanner.Result result = plan(job(twice, FEW).build());
		assertEquals(1, searches.get());
		assertEquals(2, result.getRows().size());
		assertEquals(result.getRows().get(0).getSeconds(), result.getRows().get(1).getSeconds(), 1e-9);
	}

	@Test
	public void planningIsToldAfterTheSearches() throws Exception
	{
		List<String> told = Collections.synchronizedList(new ArrayList<>());
		CompletableFuture<FightPlanner.Result> done = new CompletableFuture<>();
		search.start(job(queen, FEW).build(), gen -> new FightSearch.Listener()
		{
			@Override
			public void progress(double fraction)
			{
			}

			@Override
			public void searching(int search, int searches)
			{
				told.add("searching " + search + " of " + searches);
			}

			@Override
			public void planning(int layout, int layouts, double fraction)
			{
				assertEquals(2.0 / 3, fraction, 1e-9);
				told.add("planning");
			}

			@Override
			public void done(FightPlanner.Result result, FightChoices resolved)
			{
				told.add("done");
				done.complete(result);
			}

			@Override
			public void failed(Throwable e)
			{
				done.completeExceptionally(e);
			}
		});
		done.get(60, TimeUnit.SECONDS);
		assertEquals(Arrays.asList("searching 1 of 2", "searching 2 of 2", "planning", "done"), told);
	}

	@Test
	public void aNewerPlanCancelsTheRunningOne() throws Exception
	{
		hold = new CountDownLatch(1);
		CompletableFuture<FightPlanner.Result> cancelled = new CompletableFuture<>();
		search.start(job(queen, FEW).build(), gen -> listener(cancelled));
		assertTrue(entered.await(60, TimeUnit.SECONDS));
		CompletableFuture<FightPlanner.Result> latest = new CompletableFuture<>();
		search.start(job(queen, FEW).maxSwitches(1).build(), gen -> listener(latest));
		hold.countDown();
		hold = null;

		assertNotNull(latest.get(60, TimeUnit.SECONDS));
		assertFalse("the cancelled plan never reports", cancelled.isDone());
		assertEquals("the cancelled search is not kept", 3, searches.get());
	}

	@Test
	public void theatreAssignmentsAndMixedOpenersRoundTrip()
	{
		String key = "theatre of blood";
		var choices = FightChoices.NONE.withRole("North freeze").withFreeze(true).withWave(4, false)
			.withTeam(0, List.of(1, 2, 85, 19)).withTeam(3, List.of(0, 0, 0, 0));
		var saved = Map.of(key, choices);
		assertEquals(saved, FightChoices.parse(FightChoices.format(saved)));
		assertFalse(FightChoices.parse(key + ":|maiden=f/1/2/9999/0|").get(key).getTeam().containsKey(0));
	}

	@Test
	public void theatreWaveDefaultsFollowPartySizeAndAllowOverrides()
	{
		var raid = Fights.get("theatre of blood");
		var north = FightChoices.NONE.preset("North freeze");
		assertEquals(Set.of(4, 5), north.waves(raid, 4).getSkipped());
		assertEquals(Set.of(3, 4), north.waves(raid, 5).getSkipped());
		assertEquals(Set.of(3, 4), north.preset("South freeze").waves(raid, 4).getSkipped());
		assertEquals(Set.of(3, 5), north.preset("Range DPS").waves(raid, 5).getSkipped());
		assertEquals(Set.of(4, 5), north.preset("Melee DPS").waves(raid, 5).getSkipped());
		assertTrue(north.preset("Balanced").waves(raid, 4).getSkipped().isEmpty());
		assertTrue(north.waves(raid, 1).getSkipped().isEmpty());
	}

	@Test
	public void manualWaveOverridesKeepTheSpecialistsShare() throws Exception
	{
		var raid = Fights.get("theatre of blood");
		var duty = FightChoices.NONE.preset("North freeze").waves(raid, 4).cox("Custom waves", 1);
		for (int g = 0; g < raid.getGroups().size(); g++)
			if (g != 2) duty = duty.withIncluded(g, false);
		var gear = owning(4151, 12954, 9185, 9144, 11907, 22323);
		var job = job(raid, gear).party(4).switchSlots(12);
		var both = duty.withWave(5, true);
		for (var selected : List.of(duty.withWave(3, false).withWave(3, true), both.withWave(3, false), both, both.withWave(4, true)))
		{
			var saved = FightChoices.format(Map.of(raid.getKey(), selected));
			var choices = FightChoices.parse(saved).get(raid.getKey()).raidPlan(raid);
			var request = job.choices(choices).build();
			var plan = plan(request);
			var rows = plan.getGroups().get(0).getRows();
			int count = 3 - selected.getSkipped().size();
			assertEquals(count + 3, rows.size());
			for (var wave : rows.subList(0, count))
			{
				assertEquals(63.0 / count, wave.getSeconds() * wave.getStats().getDps()
					/ wave.engine().getTargetHitpoints(), 1e-6);
				int index = List.of("Melee waves", "Ranged waves", "Magic waves").indexOf(wave.getLabel()) + 3;
				var live = FightSearch.current(request, wave, 2, index, plan.initial, Specials.NONE, "standard", () -> false);
				assertEquals(63.0 / count, live.getSeconds() * live.getStats().getDps()
					/ live.engine().getTargetHitpoints(), 1e-6);
			}
		}
	}

	@Test
	public void theatreChangingRolesRepricesCrabsWithoutLeakingTeamDrains() throws Exception
	{
		var raid = Fights.get("theatre of blood");
		var choices = FightChoices.NONE.preset("Range DPS");
		for (int g = 1; g < raid.getGroups().size(); g++) choices = choices.withIncluded(g, false);
		var gear = owning(4151, 12954, 9185, 9144, 11959, 4675, 4091, 4093, 4089, 6889, 21006, 22323);
		var job = job(raid, gear).party(4).switchSlots(12);
		var ranged = plan(job.choices(choices).build()).getGroups().get(0);
		var stack = ranged.getRows().get(1);
		assertEquals(11959, stack.getOutfit().getWeapon().getId());
		assertEquals(5, stack.getStats().getTargetsHit());
		assertEquals(15 * stack.getSearched().getEngine().getTargetHitpoints(),
			stack.getSeconds() * stack.getStats().getDps(), 1e-6);
		var drained = choices.withTeam(0, List.of(1, 1, 60, 30));
		var team = plan(job.choices(drained).build()).getGroups().get(0);
		assertTrue(team.getRows().get(0).getSeconds() < ranged.getRows().get(0).getSeconds());
		assertEquals(stack.getSeconds(), team.getRows().get(1).getSeconds(), 1e-6);
		var live = job.choices(drained).build();
		var current = FightSearch.current(live, stack, 0, 1, null, Specials.NONE, "standard", () -> false);
		assertEquals(5, current.getStats().getTargetsHit());
		// In-raid gear and boosts can differ. The same three stacks should still be timed.
		assertEquals(15 * current.getSearched().getEngine().getTargetHitpoints(),
			current.getSeconds() * current.getStats().getDps(), 1e-6);
		var boss = ranged.getRows().get(0);
		var observed = Specials.NONE.withDragonWarhammer(1);
		var withEstimate = FightSearch.current(live, boss, 0, 0, null, observed, "standard", () -> false);
		var without = FightSearch.current(job.choices(choices).build(), boss, 0, 0, null, observed, "standard", () -> false);
		assertTrue(Double.isFinite(withEstimate.getSeconds()));
		assertEquals(without.getSeconds(), withEstimate.getSeconds(), 1e-6);
		var north = choices.preset("North freeze");
		var barrage = plan(job.choices(north).build()).getGroups().get(0).getRows().get(1);
		assertEquals(5, barrage.getStats().getTargetsHit());
		assertTrue(barrage.getStats().getDps() > barrage.getStats().getPrimaryDps());
		var south = plan(job.choices(north.preset("South freeze")).build()).getGroups().get(0).getRows().get(1);
		assertEquals(1, south.getStats().getTargetsHit());
		assertEquals(1, FightSearch.cluster(job.party(2).choices(choices).build(), Maiden.TARGET));
	}

	@Test
	public void theatreSoloHardModeCoversTheStackAndThreeIsolatedCrabsPerWave() throws Exception
	{
		var raid = Fights.get("theatre of blood");
		var gear = owning(4151, 12954, 9185, 9144, 11959, 4675, 4091, 4093, 4089, 6889, 21006, 22323)
			.toBuilder().filters(Limits.builder().killSpecials(false).build()).build();
		var choices = FightChoices.NONE.cox("Mode", 2);
		for (int g = 1; g < raid.getGroups().size(); g++) choices = choices.withIncluded(g, false);
		for (String role : List.of("Range DPS", "North freeze"))
		{
			var duty = choices.preset(role);
			var job = job(raid, gear).party(1).choices(duty).switchSlots(12).build();
			var row = plan(job).getGroups().get(0).getRows().get(1);
			var hit = row.engine().stats(row.getOutfit());
			assertEquals(role, 7, hit.getTargetsHit());
			double scale = row.getStats().getAccuracy() / hit.getAccuracy();
			double wave = (7 / hit.getDps() + 3 / hit.getPrimaryDps()) / scale;
			double hp = row.engine().getTargetHitpoints();
			assertEquals(role, 3 * hp * wave, row.getSeconds(), 1e-6);
			assertEquals(role, 30 * hp, row.getSeconds() * row.getStats().getDps(), 1e-6);
			assertEquals(7, FightChoicesTest.crabs(duty, 1).assignments(1), 0);
			assertEquals(5, FightChoicesTest.crabs(duty, 3).assignments(1), 0);
			assertEquals(7, duty.assignments(3), 0);
		}
	}

	@Test
	public void theatreDrainsOnlyApplyToOneEnemyAtATime() throws Exception
	{
		var raid = Fights.get("theatre of blood");
		var gear = owning(4151, 12954, 9185, 9144, 11907, 11804);
		var choices = FightChoices.NONE.cox("Mode", 2).cox("Reds", 2);
		var job = job(raid, gear).party(1).choices(choices).build();
		var result = plan(job);
		var targets = new ArrayList<FightPlanner.Searched>();
		for (var group : result.getGroups())
			for (var row : group.getRows()) targets.add(row.getSearched());
		var request = FightPlanner.Request.builder().fight(raid).limits(FightSearch.limits(job))
			.choices(choices).targets(targets);
		var nylo = new FightPlanner.Prepared(request.build(), 2, () -> false);
		for (int i = 3; i < 6; i++) assertNull(nylo.bar[i]);
		assertNotNull(nylo.bar[6]);
		assertEquals(nylo.bar[6], nylo.bar[8]);
		var verzik = new FightPlanner.Prepared(request.build(), 5, () -> false);
		assertNull("two waves", verzik.bar[2]);
		for (var group : result.getGroups())
			for (var spec : group.getSpecs())
			{
				String name = group.getRows().get(spec.getRow()).getLabel();
				if (name.startsWith("Prinkipas") || name.equals("Red crabs")) assertFalse(name, spec.isDrain());
			}
		request.choices(choices.cox("Reds", 1));
		assertNotNull("one crab", new FightPlanner.Prepared(request.build(), 5, () -> false).bar[2]);
		assertNull("two crabs", new FightPlanner.Prepared(request.party(2).build(), 5, () -> false).bar[2]);
	}

	@Test
	public void theatreWholeKitReservesEachRolesShareOfTheWaves() throws Exception
	{
		var raid = Fights.get("theatre of blood");
		var gear = owning(4151, 12954, 9185, 9144, 11959, 4675, 4091, 4093, 4089, 6889, 21006, 22323);
		for (String role : FightChoices.ROLES)
		{
			var choices = FightChoices.NONE.preset(role).withTeam(3, List.of(1, 2, 30, 60))
				.cox("Waves", 3).withGroupMax(2, 4).withMaxSwitches(10, 3);
			var plan = plan(job(raid, gear).choices(choices).party(4).switchSlots(12).build());
			assertEquals(6, plan.getGroups().size());
			assertTrue(plan.getSlots() <= 12);
			assertEquals(plan.getCarried().stream().map(item -> item.getId()).collect(java.util.stream.Collectors.toSet()), plan.getSavings().keySet());
			var rows = plan.getGroups().get(2).getRows();
			int waves = role.equals("Balanced") ? 3 : 1;
			assertEquals(waves + 3, rows.size());
			if (waves == 1)
			{
				String colour = role.equals("Range DPS") ? "Ranged" : role.equals("South freeze") ? "Magic" : "Melee";
				assertEquals(colour + " waves", rows.get(0).getLabel());
			}
			for (var wave : rows.subList(0, waves))
			{
				double work = 63.0 / waves * wave.engine().getTargetHitpoints();
				assertEquals(role + " " + wave.getLabel(), work, wave.getSeconds() * wave.getStats().getDps(), 1e-6);
				assertEquals(2, wave.getMaxSwitches());
			}
			assertEquals(4, rows.get(waves).getMaxSwitches());
			assertEquals(3, rows.get(waves + 1).getMaxSwitches());
			assertEquals(4, rows.get(waves + 2).getMaxSwitches());
			for (var row : rows) assertTrue(row.getSwitchedIn().size() <= row.getMaxSwitches());
		}
	}

	@Test
	public void theatreDifficultiesScaleAndKeepSavedRolesAcrossCachedSearches() throws Exception
	{
		var raid = Fights.get("theatre of blood");
		var route = FightChoicesTest.crabs(FightChoices.NONE.preset("North freeze"), 1).cox("Reds", 2)
			.cox("Delay", 1).cox("Purple", 2).cox("Dawn", 6).cox("Supplies", 1);
		var gear = owning(4151, 12954, 9185, 9144, 11959, 4675, 4091, 4093, 4089, 6889, 21006, 22323);
		var job = job(raid, gear).party(3).switchSlots(12);
		for (int mode : new int[]{0, 1, 2, 0})
		{
			var c = route.cox("Mode", mode).cox("Waves", 3).withGroupMax(2, 4);
			var saved = Map.of(raid.getKey(), c);
			assertEquals(saved, FightChoices.parse(FightChoices.format(saved)));
			var rooms = plan(job.choices(c).build()).getGroups();
			var maiden = rooms.get(0).getRows();
			assertEquals(mode == 1 ? 1350 : 2625, maiden.get(0).getSearched().getEngine().getTargetHitpoints());
			assertEquals(mode == 2 ? 7 : 3, maiden.get(1).getStats().getTargetsHit());
			var nylo = rooms.get(2).getRows();
			assertEquals(mode == 2 ? 7 : 4, nylo.size());
			assertEquals("Melee waves", nylo.get(0).getLabel());
			if (mode == 2)
			{
				assertEquals(300, nylo.get(3).getSearched().getEngine().getTargetHitpoints());
				for (var row : nylo.subList(1, 4)) assertEquals(2, row.getMaxSwitches());
			}
			assertEquals(4, nylo.get(nylo.size() - 1).getMaxSwitches());
			var xarpus = rooms.get(4).getRows().get(0);
			assertEquals(new int[]{3750, 2295, 4500}[mode], xarpus.getSearched().getEngine().getTargetHitpoints());
			var verzik = rooms.get(5);
			assertEquals(mode == 1 ? 3 : 4, verzik.getRows().size());
			assertFalse(verzik.getSpecs().stream().anyMatch(spec -> spec.getSpecial().equals("Dawnbringer")));
			if (mode != 1)
			{
				var red = verzik.getRows().get(2);
				assertEquals("Red crabs", red.getLabel());
				assertEquals(200, red.getSeconds() * red.getStats().getDps(), 1e-6);
			}
		}
	}

	@Test
	public void theatreCrabAssignmentsCanOverrideTheRoleAndFallBackWithoutChins() throws Exception
	{
		var c = FightChoices.NONE.preset("Melee DPS");
		var solo = FightChoicesTest.crabs(c, 2);
		assertTrue(solo.isFreeze());
		assertEquals(8, solo.assignments(4), 0);
		assertEquals(5, solo.stack(4));
		var shared = FightChoicesTest.crabs(solo, 3);
		assertTrue(shared.isFreeze());
		assertEquals(4, shared.stack(4));
		assertEquals(4, shared.assignments(4), 0);
		assertEquals(1, FightChoicesTest.crabs(shared, 4).stack(4));
		assertEquals(c, FightChoicesTest.crabs(shared, 0));
		var only = FightChoicesTest.crabs(c, 1);
		for (int i = 1; i < 6; i++) only = only.withIncluded(i, false);
		var raid = Fights.get("theatre of blood");
		var fallback = plan(job(raid, FEW.toBuilder().filters(Limits.builder().killSpecials(false).build()).build()).party(4).choices(only).build()).getGroups().get(0).getRows().get(1);
		assertEquals(1, fallback.getStats().getTargetsHit());
		assertEquals(15 * 87, fallback.getSeconds() * fallback.getStats().getDps(), 1e-6);
	}
}

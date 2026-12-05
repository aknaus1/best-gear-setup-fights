package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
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
	/** Holds the engine until released, for the cancellation test; null lets it run. */
	private volatile CountDownLatch hold;
	private final CountDownLatch entered = new CountDownLatch(1);
	private final FightSearch search = new FightSearch(RuneLiteAPI.GSON, (game, scaled, styles, account, limits, cancelled, progress) ->
	{
		searches.incrementAndGet();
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
		return FightSearch.searchTarget(game, scaled, styles, account, limits, cancelled, progress);
	});

	@BeforeClass
	public static void load() throws Exception
	{
		data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		queen = Fights.get("kalphite queen");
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

	private static FightSearch.Listener listener(CompletableFuture<FightPlanner.Result> done)
	{
		return new FightSearch.Listener()
		{
			@Override
			public void progress(double fraction)
			{
				assertTrue(fraction >= 0 && fraction <= 1);
			}

			@Override
			public void done(FightPlanner.Result result)
			{
				done.complete(result);
			}

			@Override
			public void failed(Exception e)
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

	/** A picked melee type or atlatl gets its own search, as a Best Gear Setup tab, and is honoured or explained. */
	@Test
	public void aPickedTabIsSearchedAndHonoured() throws Exception
	{
		Account account = owning(4151, 12954, 9185, 9144, 13576, 29000, 28991);
		FightPlanner.Result result = plan(job(queen, account)
			.choices(FightChoices.NONE.withStyle(0, Style.Type.CRUSH).withStyle(1, Style.Type.ATLATL)).build());
		assertEquals("a class search per target and one per picked tab", 4, searches.get());
		assertEquals(Style.Type.CRUSH, result.getRows().get(0).getTab());
		assertEquals(Style.Type.CRUSH, result.getRows().get(0).getPicked());
		assertEquals(Style.Type.ATLATL, result.getRows().get(1).getTab());
		assertTrue(result.getNotes().toString(), result.getNotes().isEmpty());

		FightPlanner.Result stab = plan(job(queen, account).choices(FightChoices.NONE.withStyle(0, Style.Type.STAB)).build());
		assertEquals(5, searches.get());
		assertNull(stab.getRows().get(0).getPicked());
		assertEquals(Collections.singletonList("Crawling: no Stab setup was found, so it is planned on Auto."), stab.getNotes());
	}

	@Test
	public void targetsWithTheSameStatsShareOneSearch() throws Exception
	{
		Fights.Target crawling = queen.getGroups().get(0).getTargets().get(0);
		Fights.Fight twice = new Fights.Fight("twice", "Twice", null,
			Collections.singletonList(new Fights.Group("Twice", Arrays.asList(crawling, crawling))));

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
			public void planning()
			{
				told.add("planning");
			}

			@Override
			public void done(FightPlanner.Result result)
			{
				told.add("done");
				done.complete(result);
			}

			@Override
			public void failed(Exception e)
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
}

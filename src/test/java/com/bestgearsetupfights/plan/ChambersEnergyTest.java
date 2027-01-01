package com.bestgearsetupfights.plan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Limits;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.Game;
import com.bestgearsetupfights.data.OwnershipRules;
import com.bestgearsetupfights.data.WikiData;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

public class ChambersEnergyTest
{
	private static Game data;
	private static FightSearch search;
	private static final Fights.Fight COX = Fights.get("chambers of xeric");

	@BeforeClass
	public static void load() throws Exception
	{
		OwnershipRules.init(RuneLiteAPI.GSON);
		data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		OwnershipRules.load();
		search = new FightSearch(RuneLiteAPI.GSON);
	}

	@AfterClass
	public static void stop()
	{
		search.stop();
	}

	private static FightChoices route(String... rooms)
	{
		var choices = FightChoices.NONE.cox("Muttadiles", 2);
		for (var room : COX.getGroups())
			if (!Set.of(rooms).contains(room.getLabel()))
				choices = choices.withIncluded(COX.getGroups().indexOf(room), false);
		return choices;
	}

	private static Account account(boolean specials)
	{
		var items = new HashMap<Integer, Long>();
		for (int id : new int[]{11808, 13576, 22978, 12954, 10551, 9185, 9144, 2503, 12899, 4091, 4093, 1712, 6737})
			items.put(id, 1L);
		return Account.builder().mode(SearchMode.OWNED_ONLY).owned(OwnedItems.Snapshot.of(items))
			.filters(Limits.builder().killSpecials(specials).build()).build();
	}

	private static FightPlanner.Result plan(FightChoices choices, boolean specials) throws Exception
	{
		return plan(choices, account(specials));
	}

	private static FightPlanner.Result plan(FightChoices choices, Account account) throws Exception
	{
		var job = FightSearch.Job.builder().data(data).account(account).fight(COX).party(3)
			.switchSlots(8).choices(choices).build();
		CompletableFuture<FightPlanner.Result> done = new CompletableFuture<>();
		search.start(job, gen -> new FightSearch.Listener()
		{
			public void progress(double fraction) {}
			public void done(FightPlanner.Result result, FightChoices resolved) {done.complete(result);}
			public void failed(Throwable failure) {done.completeExceptionally(failure);}
		});
		return done.get(2, TimeUnit.MINUTES);
	}

	@Test
	public void paidSwitchesAreRankedByMarginalTimeSavedPerMillion() throws Exception
	{
		var choices = route("Muttadiles", "Tekton", "Great Olm");
		var prices = Map.of(13576, 2_000_000L, 22978, 1_000_000L, 21018, 1_000_000L, 21021, 1_000_000L,
			21024, 1_000_000L, 12002, 1_000_000L, 22323, 1_000_000L, 11808, 1_000_000L, 19544, 1_000_000L, 2503, 1L);
		var items = new HashMap<>(account(true).getOwned().getQuantities());
		items.remove(13576);
		items.remove(22978);
		items.put(4151, 1L);
		var budget = account(true).toBuilder().owned(OwnedItems.Snapshot.of(items)).mode(SearchMode.BUDGET)
			.budget(20_000_000L).prices(prices).build();
		var raid = plan(choices, budget);
		var tips = raid.getTips().stream().filter(t -> t.startsWith("Carry upgrade")).collect(Collectors.toList());
		// The hammer's larger absolute saving loses to the robe at half the price.
		// The black d'hide body has a nominal price of one coin but is already held.
		assertEquals(3, tips.size());
		assertTrue(tips.get(0).contains("sanguinesti staff"));
		assertTrue(tips.get(1).contains("ancestral robe top"));
		assertTrue(tips.get(2).contains("dragon warhammer"));
		double saved = Double.parseDouble(raid.getSavings().get(13576).split("s")[0]);
		assertEquals(saved / 2, Double.parseDouble(tips.get(2).split("~")[1].split(" ")[0]), .04);
		assertTrue(plan(choices, account(true)).getTips().stream().noneMatch(t -> t.startsWith("Carry upgrade")));
	}

	@Test
	public void saveHalfTheBarForTheScoutedTree() throws Exception
	{
		var choices = route("Muttadiles", "Tekton", "Great Olm")
			.withOrder(List.of(LayoutTest.room(COX, "Tekton"), LayoutTest.room(COX, "Muttadiles")));
		var rooms = plan(choices, true).getGroups();
		var tekton = rooms.get(0);
		assertEquals("Tekton", tekton.getGroup().getLabel());
		assertEquals(1, tekton.getSpecs().stream().mapToInt(FightPlanner.SpecUse::getUses).sum());
		assertEquals(50 + tekton.getTotalSeconds() / 3, rooms.get(1).getEnergy(), 1e-8);
		var free = plan(choices.cox("Muttadiles", 0), true).getGroups();
		assertTrue(free.get(1).getEnergy() < 50);
	}

	@Test
	public void travelAndPrepRechargeBetweenRooms() throws Exception
	{
		var choices = route("Muttadiles", "Great Olm");
		var rooms = plan(choices, false).getGroups();
		double entry = 50 + rooms.get(0).getTotalSeconds() / 3;
		assertTrue(entry < 90);
		assertEquals(entry, rooms.get(1).getEnergy(), 1e-8);
		for (int gap : new int[]{1, 2})
		{
			var travel = choices.cox("Travel", gap);
			assertEquals(entry + gap * 5, plan(travel.cox("No prep", 1), false).getGroups().get(1).getEnergy(), 1e-8);
			assertEquals(Math.min(100, entry + gap * 5 + 20), plan(travel, false).getGroups().get(1).getEnergy(), 1e-8);
		}
	}

	@Test
	public void anvilVisitsPoolHealedHitpointsAndRecoveryTimeOnEnragedRow() throws Exception
	{
		var choices = route("Tekton", "Great Olm");
		var base = plan(choices, false).getGroups().get(0).getRows();
		for (int visits : new int[]{1, 2})
		{
			var rows = plan(choices.cox("Anvil", visits), false).getGroups().get(0).getRows();
			assertEquals(base.get(0).getSeconds(), rows.get(0).getSeconds(), 1e-8);
			assertEquals(base.get(1).getSeconds() * (1 + .20 * visits) + 10 * visits, rows.get(1).getSeconds(), 1e-8);
		}
	}
}

package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Limits;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.SpellFilter;
import com.bestgearsetupfights.data.Combat;
import com.bestgearsetupfights.data.Game;
import com.bestgearsetupfights.data.OwnershipRules;
import com.bestgearsetupfights.data.WikiData;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.BeforeClass;
import org.junit.Test;

public class ArchiveAddsTest
{
	private static final Fights.Fight RAID = Fights.get("the fractured archive");
	private static final FightChoices SELECTED = FightChoices.NONE.withManual(true)
		.withIncluded(5, false).withIncluded(6, true).setting("Swords", 1).setting("Corpses", 1);
	private static Game data;

	@BeforeClass
	public static void load() throws Exception
	{
		OwnershipRules.init(RuneLiteAPI.GSON);
		data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		OwnershipRules.load();
	}

	@Test
	public void optionalAddsKeepIndependentWork()
	{
		var sword = RAID.getGroups().get(1).getTargets().get(1);
		var corpse = RAID.getGroups().get(6).getTargets().get(1);
		for (var add : List.of(sword, corpse))
		{
			assertTrue(FightChoices.NONE.omit(add));
			assertFalse(SELECTED.omit(add));
			assertNull(add.getBar());
		}
		assertEquals(60, sword.work(4, 120), 0);
		int[] counts = {3, 6, 6, 6, 9, 9, 12, 12};
		for (int i = 1; i <= counts.length; i++)
			assertEquals(counts[i - 1] * 62.0 / i, corpse.work(i, 62), 1e-8);
	}

	private FightPlanner.Result plan(FightChoices choices, SpellFilter filter, Set<String> blocked) throws Exception
	{
		return plan(choices, filter, blocked, false);
	}

	private FightPlanner.Result plan(FightChoices choices, SpellFilter filter, Set<String> blocked, boolean autoOnly) throws Exception
	{
		var owned = new HashMap<Integer, Long>();
		for (int id : new int[]{4151, 12954, 4675, 21006, 4091, 4093, 11907, 27610, 11212, 11959, 12926, 11230, 21018, 21021, 21024, 21791})
			if (!autoOnly || id != 21006 && id != 4675)
				owned.put(id, 1L);
		var account = Account.builder().mode(SearchMode.OWNED_ONLY).owned(OwnedItems.Snapshot.of(owned))
			.filters(Limits.builder().killSpecials(false).preventManualCast(autoOnly).build()).spells(filter).excludedSpellbooks(blocked).build();
		var search = new FightSearch(RuneLiteAPI.GSON);
		try
		{
			var job = FightSearch.Job.builder().data(data).account(account).fight(RAID).party(4)
				.switchSlots(12).choices(choices).build();
			var done = new CompletableFuture<FightPlanner.Result>();
			search.start(job, gen -> new FightSearch.Listener()
			{
				public void progress(double fraction) {}
				public void done(FightPlanner.Result result, FightChoices resolved) {done.complete(result);}
				public void failed(Throwable failure) {done.completeExceptionally(failure);}
			});
			return done.get(1, TimeUnit.MINUTES);
		}
		finally
		{
			search.stop();
		}
	}

	@Test
	public void windChargesAndAdjacentCorpsesShareTheRaidKit() throws Exception
	{
		var result = plan(SELECTED.withXarthFreezer(true).setting("Savings", 1), SpellFilter.NONE, Set.of());
		var boss = result.getGroups().get(1).getRows().get(0);
		var swords = result.getGroups().get(1).getRows().get(1);
		assertEquals(boss.getSearched().getEngine().getTargetHitpoints() / 4.0 - 60,
			boss.getSeconds() * boss.getStats().getDps(), 1e-6);
		assertNotNull(swords.getStats());
		assertEquals(1, swords.getStats().getAccuracy(), 0);
		assertTrue(swords.getOutfit().getSpell().getLowerName().startsWith("wind "));
		var rows = result.getGroups().get(3).getRows();
		var corpses = rows.get(1);
		assertEquals("Corpses", corpses.getLabel());
		assertEquals(1, rows.get(2).getStats().getTargetsHit());
		var options = corpses.getSearched().getSetups();
		var ranged = options.get(Combat.RANGED);
		assertTrue(ranged.stream().noneMatch(s -> s.getLoadout().getWeapon().getId() == 11959));
		assertTrue(ranged.stream().anyMatch(s -> s.getLoadout().getWeapon().getId() == 12926 && s.getDps().getTargetsHit() == 1));
		assertTrue(ranged.stream().anyMatch(s -> s.getLoadout().getWeapon().getId() == 27610 && s.getDps().getTargetsHit() == 2));
		var magic = options.get(Combat.MAGIC);
		assertFalse(magic.isEmpty());
		assertTrue(magic.stream().allMatch(s -> s.getLoadout().getSpell().getLowerName().startsWith("water ")));
		assertNotNull(result.getRole());
		assertTrue(result.getRole().getSummary().contains("from Xarth:"));
		assertTrue(result.getSlots() <= 12);
		assertTrue(result.getCarried().stream().allMatch(item -> result.getSavings().containsKey(item.getId())));
	}

	@Test
	public void blockedWindDoesNotBorrowPoweredStavesOrFire() throws Exception
	{
		for (var plan : List.of(plan(SELECTED, SpellFilter.parse("", "fire surge"), Set.of()),
			plan(SELECTED, SpellFilter.NONE, Set.of("standard")), plan(SELECTED, SpellFilter.NONE, Set.of(), true)))
		{
			var boss = plan.getGroups().get(1).getRows().get(0);
			assertNull(plan.getGroups().get(1).getRows().get(1).getStats());
			assertEquals(boss.getSearched().getEngine().getTargetHitpoints() / 4.0,
				boss.getSeconds() * boss.getStats().getDps(), 1e-6);
			assertEquals(Combat.RANGED, plan.getGroups().get(3).getRows().get(1).getStyle());
		}
	}
}

package com.bestgearsetupfights.plan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Limits;
import com.bestgearsetupfights.calc.Lock;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.Specials;
import com.bestgearsetupfights.calc.SpellFilter;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.calc.WeaponHands;
import com.bestgearsetupfights.data.Game;
import com.bestgearsetupfights.data.OwnershipRules;
import com.bestgearsetupfights.data.Slot;
import com.bestgearsetupfights.data.WikiData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

public class ChambersKitTest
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

	private static FightPlanner.Result plan(FightChoices choices, boolean specials) throws Exception
	{
		return plan(choices, specials, 3);
	}

	private static FightPlanner.Result plan(FightChoices choices, boolean specials, int players) throws Exception
	{
		return plan(choices, players, gear(specials));
	}

	private static Account gear(boolean specials)
	{
		var items = new HashMap<Integer, Long>();
		for (int id : new int[]{11808, 1387, 13576, 22978, 12954, 10551, 9185, 9144, 2503, 12899, 4091, 4093, 1712, 6737})
			items.put(id, 1L);
		return Account.builder().mode(SearchMode.OWNED_ONLY).owned(OwnedItems.Snapshot.of(items))
			.filters(Limits.builder().killSpecials(specials).build()).build();
	}

	private static FightPlanner.Result plan(FightChoices choices, int players, Account account) throws Exception
	{
		var job = FightSearch.Job.builder().data(data).account(account).fight(COX).party(players)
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
	public void extraPlayersAffectDifficultyAndCountButDoNotDealDamage() throws Exception
	{
		var c = route("Mystics", "Great Olm");
		var three = plan(c.cox("Extra players", 4), false);
		var seven = plan(c, false, 7);
		assertEquals(100, c.cox("Extra players", 99).scale(3));
		for (var part : three.getGroups())
		{
			int i = three.getGroups().indexOf(part);
			for (var row : part.getRows())
			{
				var other = seven.getGroups().get(i).getRows().get(part.getRows().indexOf(row));
				assertEquals(other.getSearched().getEngine().getTargetHitpoints(), row.getSearched().getEngine().getTargetHitpoints());
				assertEquals(7 * other.getSeconds() * other.getStats().getDps(), 3 * row.getSeconds() * row.getStats().getDps(), .01);
			}
		}
	}

	@Test
	public void savedScoutsAreRepricedAndComparisonsIncludeOnlyCompleteTimes() throws Exception
	{
		var scout = route("Mystics", "Tekton", "Great Olm").withOrder(List.of(8, 0)).scout(COX, "Scout A", true);
		var c = scout.withIncluded(8, false).scout(COX, "Scout B", true).withIncluded(0, false);
		var restored = FightChoices.parse(FightChoices.format(java.util.Map.of(COX.getKey(), c))).get(COX.getKey());
		var saved = restored.scout(COX, "Scout A", false);
		assertEquals(scout.getExcluded(), saved.getExcluded());
		assertEquals(8, saved.order(COX).get(0).intValue());
		assertEquals(0, saved.order(COX).get(1).intValue());
		assertTrue(!restored.scout(COX, "Scout B", false).includes(COX, "Mystics"));
		var result = plan(c.cox("Compare", 3), false);
		assertEquals(1, result.getGroups().size());
		String tips = String.join("\n", result.getTips());
		assertTrue(tips, tips.contains("Scout A - ") && tips.contains("Scout B - ") && tips.contains("Current - "));
		assertTrue(tips, !tips.contains("incomplete"));
		var kits = plan(c.cox("Compare", 1), false);
		assertTrue(kits.getTips().toString(), kits.getTips().get(1).contains("Easier"));
		assertTrue(kits.getTips().get(1).contains("vs current"));
		assertTrue(kits.getTips().stream().anyMatch(t -> t.contains("5 min each")));
		var extra = plan(c.cox("Compare", 2), false);
		assertTrue(extra.getTips().get(0).startsWith("+1 potion slot"));
		assertEquals(3, extra.getSupplies().get(0).getCount());
	}

	@Test
	public void iceDemonRespectsBookAndNeverCallsAnIncompletePlanFastest() throws Exception
	{
		var c = route("Ice demon", "Great Olm").cox("Compare", 4);
		var open = plan(c, false);
		assertTrue(open.getTips().toString(), open.getTips().get(0).contains("gear slots"));
		assertTrue(open.getTips().toString(), open.getTips().get(1).contains("gear slots"));
		var ice = plan(c.withIncluded(9, true).cox("Muttadiles", 1), false);
		assertTrue(ice.getTips().toString(), ice.getTips().get(0).contains("incomplete"));
		assertTrue(ice.getTips().toString(), ice.getTips().get(1).contains("gear slots"));
	}

	@Test
	public void controlledVanguardsPriceRiskOnlyWhileChoosingGear() throws Exception
	{
		int index = LayoutTest.room(COX, "Vanguards");
		var c = route("Vanguards", "Great Olm").cox("Vanguards", 1);
		var rows = plan(c, false).getGroups().get(0).getRows();
		var searches = new ArrayList<FightPlanner.Searched>();
		for (var group : COX.getGroups())
			for (var target : group.getTargets())
				searches.add(group == COX.getGroups().get(index) ? rows.get(group.getTargets().indexOf(target)).getSearched() : null);
		for (int added : new int[]{0, 2})
		{
			var request = FightPlanner.Request.builder().fight(COX).party(3).targets(searches)
				.limits(Limits.builder().build()).choices(c.cox("Extra players", added)).build();
			var room = new FightPlanner.Prepared(request, index, () -> false);
			var o = rows.get(0).getOutfit();
			double raw = room.model.dps(o, 0, Specials.NONE);
			double hit = rows.get(0).getStats().getMaxHit();
			assertTrue(hit > 0 && raw > 0);
			// Leave enough room for a pair of hits at 40%, but not at one third.
			room.cap[0] = 5 * hit;
			room.model.specsOff = true;
			assertEquals(added == 0 ? raw : raw * 5 / 6, room.model.dps(o, 0, Specials.NONE), .001);
			room.model.specsOff = false;
			assertEquals(raw, room.model.dps(o, 0, Specials.NONE), .001);
		}
	}

	@Test
	public void dedicatedHeadSwitchesAndLearningDoNotChangeHandLimits() throws Exception
	{
		var c = route("Great Olm").withBoss(3);
		var normal = plan(c, false, 1).getGroups().get(0).getRows();
		var learning = plan(c.cox("Head", 1).cox("Solo Olm", 3), false, 1).getGroups().get(0).getRows();
		assertEquals(3, learning.get(0).getMaxSwitches());
		assertEquals(8, learning.get(2).getMaxSwitches());
		assertTrue(learning.get(0).getSeconds() > normal.get(0).getSeconds());
	}

	@Test
	public void scoutedSkipAndDousingReuseBarrage() throws Exception
	{
		var choices = route("Tightrope", "Muttadiles", "Great Olm")
			.cox("Muttadiles", 1).cox("Rope", 1).cox("Flames", 1);
		var raid = plan(choices, false);
		var tips = String.join("\n", raid.getTips());
		assertEquals(1, raid.getSupplies().stream().filter(s -> s.getIds().contains(11090)).count());
		assertTrue(raid.getGroups().stream().noneMatch(r -> r.getGroup().getLabel().equals("Tightrope")));
		assertEquals(0, raid.getSupplies().stream().filter(s -> s.getIds().contains(5340)).count());
		assertTrue(tips, tips.contains("ranged defence"));
		assertTrue(tips, tips.contains("save runes for Ice Barrage"));
		assertTrue(raid.getNotes().stream().noneMatch(n -> n.contains("watering can")));
		assertTrue(tips, tips.matches("(?s).*80 WC.*Ice Barrage.*Small [1-9][0-9]?%.*Large [1-9][0-9]?%.*"));
		assertTrue(tips, tips.contains("8 guaranteed"));
		assertTrue(tips, tips.contains("Withdraw"));
		var clear = plan(choices.cox("Rope", 0), false);
		assertTrue(clear.getGroups().stream().anyMatch(r -> r.getGroup().getLabel().equals("Tightrope")));
		assertTrue(clear.getSupplies().stream().noneMatch(s -> s.getIds().contains(11090)));
	}

	@Test
	public void treeCannotBypassHandsOrEnabledAttackTypes() throws Exception
	{
		var route = route("Muttadiles", "Great Olm");
		for (var limits : List.of(Limits.builder().weaponHands(WeaponHands.ONE_HANDED).build(),
			Limits.builder().styles(Set.of(Style.Type.MAGIC, Style.Type.RANGED)).build()))
		{
			var raid = plan(route, 3, gear(false).toBuilder().filters(limits).build());
			assertTrue(raid.getNotes().stream().anyMatch(n -> n.contains("bronze axe")));
			assertTrue(raid.getTips().stream().noneMatch(n -> n.contains("ZGS spec")));
			assertTrue(raid.getSupplies().stream().noneMatch(s -> s.getIds().contains(11808)));
			assertEquals(100, raid.getGroups().get(1).getEnergy(), 0);
		}
	}

	@Test
	public void barrageFallbackReleasesAncientsAndDoesNotPromiseDousing() throws Exception
	{
		var c = route("Ice demon", "Muttadiles", "Great Olm").cox("Muttadiles", 1).cox("Flames", 1);
		var account = gear(false).toBuilder().filters(Limits.builder().preventManualCast(true).build()).build();
		var raid = plan(c, 3, account);
		var axe = plan(c.cox("Muttadiles", 0), 3, account);
		assertTrue(raid.getUtilityRunes().isEmpty());
		assertTrue(raid.getNotes().stream().anyMatch(n -> n.contains("bronze axe")));
		assertTrue(raid.getTips().stream().noneMatch(n -> n.contains("Ice Barrage")));
		assertTrue(raid.getSupplies().stream().anyMatch(s -> s.getIds().contains(5340)));
		assertEquals(axe.getTotalSeconds(), raid.getTotalSeconds(), 0);
	}

	@Test
	public void barrageUsesAPackedCompatibleStaffAndHonoursSpellFilter() throws Exception
	{
		var c = route("Muttadiles", "Great Olm").cox("Muttadiles", 1);
		var account = Account.builder().owned(OwnedItems.Snapshot.of(Map.of(4675, 1L, 4091, 1L)))
			.filters(Limits.builder().preventManualCast(true).build()).build();
		var raid = plan(c, 3, account);
		assertEquals(3, raid.getUtilityRunes().size());
		assertTrue(raid.getTips().stream().anyMatch(n -> n.contains("Ice Barrage")));
		var forced = account.toBuilder().spells(SpellFilter.parse("", "ice burst")).build();
		assertTrue(plan(c, 3, forced).getUtilityRunes().isEmpty());
		var trident = account.toBuilder().owned(OwnedItems.Snapshot.of(Map.of(4675, 1L, 12899, 1L)))
			.locks(Map.of(Slot.WEAPON, Lock.item(12899))).build();
		assertTrue(plan(c, 3, trident).getUtilityRunes().isEmpty());
	}

	@Test
	public void godswordAndNoPrepUseTheirOwnSupplies() throws Exception
	{
		var choices = route("Muttadiles", "Great Olm")
			.cox("Woodcutting", 99).cox("No prep", 1).cox("Rope", 1).cox("Flames", 1);
		var raid = plan(choices, false);
		var tips = String.join("\n", raid.getTips());
		assertEquals(0, raid.getSupplies().stream().filter(s -> s.getIds().contains(11090)).count());
		assertEquals(1, raid.getSupplies().stream().filter(s -> s.getIds().contains(5340)).count());
		assertTrue(tips, tips.matches("(?s).*99 WC.*ZGS spec.*Small [1-9][0-9]?%.*Large [1-9][0-9]?%.*"));
		assertTrue(tips, tips.contains("Check remaining brews"));
		assertTrue(raid.getNotes().stream().anyMatch(n -> n.contains("No full watering can")));
		assertTrue(tips, tips.matches("(?is).*Store before Olm.*zamorak godsword.*"));
		assertTrue(tips, tips.contains("8 guaranteed"));
	}

	@Test
	public void oneExtraBottleLeavesOtherSuppliesAlone() throws Exception
	{
		var choices = route("Great Olm");
		for (int n = 1; n <= 3; n++)
		{
			var trial = plan(choices.cox("Bottle", n).cox("Compare", 2), false);
			assertTrue(trial.getTips().get(0).startsWith("Without extra potion"));
			var supplies = trial.getSupplies();
			assertEquals(n == 1 ? 4 : 3, supplies.get(0).getCount());
			assertEquals(n == 2 ? 2 : 1, supplies.get(1).getCount());
			assertEquals(n == 3 ? 3 : 2, supplies.size());
			if (n == 3) assertEquals(1, supplies.get(2).getCount());
		}
	}

	@Test
	public void prepOnlyOlmReportsTeamDeficit() throws Exception
	{
		var raid = plan(route("Great Olm").cox("Extra players", 4), false);
		var tips = String.join("\n", raid.getTips());
		int doses = (int) Math.ceil(raid.getTotalSeconds() / 300);
		assertTrue(tips, tips.contains(doses + " fresh overload"));
		assertTrue(tips, tips.contains("0 guaranteed"));
		assertTrue(tips, tips.contains("Short by " + 3 * doses));
	}

	@Test
	public void extraScaleIncreasesTreeHpWithoutAddingChoppers() throws Exception
	{
		var choices = route("Muttadiles", "Great Olm").cox("Muttadiles", 0);
		var base = String.join("\n", plan(choices, false).getTips());
		var scaled = String.join("\n", plan(choices.cox("Extra players", 4), false).getTips());
		assertTrue(base, base.contains("Meat tree ~38s"));
		assertTrue(scaled, scaled.contains("Meat tree ~88s"));
		assertTrue(scaled, scaled.contains("3 chopping"));
		assertTrue(scaled, scaled.contains("8 guaranteed"));
	}
}

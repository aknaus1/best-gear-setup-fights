package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Limits;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.Specials;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.data.Combat;
import com.bestgearsetupfights.data.WikiData;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class InRaidTimingTest
{
	private FightSearch.Job job;
	private FightPlanner.Result plan;

	private void plan(Fights.Fight fight, FightChoices choices, int party) throws Exception
	{
		var data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		var items = OwnedItems.Snapshot.of(Map.of(4151, 1L, 12954, 1L, 9185, 1L, 9144, 1L, 11907, 1L,
			1387, 1L, 13576, 1L));
		var account = Account.builder().owned(items).filters(Limits.builder().killSpecials(false).build()).build();
		var request = FightSearch.Job.builder().data(data).fight(fight).account(account).party(party)
			.maxSwitches(8).choices(choices).build();
		var search = new FightSearch(RuneLiteAPI.GSON);
		try
		{
			var done = new CompletableFuture<FightPlanner.Result>();
			search.start(request, gen -> new FightSearch.Listener()
			{
				public void progress(double fraction) {}
				public void done(FightPlanner.Result result, FightChoices resolved)
				{
					job = request.toBuilder().account(account.toBuilder().mode(SearchMode.INVENTORY_ONLY).build())
						.choices(resolved).build();
					done.complete(result);
				}
				public void failed(Throwable e) { done.completeExceptionally(e); }
			});
			plan = done.get(60, TimeUnit.SECONDS);
		}
		finally
		{
			search.stop();
		}
	}

	private FightPlanner.Row current(int room, int phase, Specials drains)
	{
		var group = plan.groups.get(room);
		int index = job.fight.groups.indexOf(group.group);
		int first = job.fight.groups.subList(0, index).stream().mapToInt(g -> g.targets.size()).sum();
		var row = FightSearch.current(job, group.rows.get(phase), index, first + phase, plan.initial, drains,
			"standard", () -> false);
		assertNotNull(row.stats);
		return row;
	}

	@Test
	public void archiveRetainsShieldsSwordsBladeAndCenser() throws Exception
	{
		var raid = Fights.get("the fractured archive");
		int p3 = FightChoices.targetKeys(raid).indexOf("ocellus.p3");
		var choices = FightChoices.NONE.withManual(true).cox("Inerts", 1).cox("Swords", 1)
			.cox("Censer", 2).withStyle(p3, Style.Type.RANGED);
		plan(raid, choices, 3);
		var guardian = plan.groups.get(0).rows;
		assertTrue(guardian.get(1).seconds > ArchiveTiming.WINDOW);
		for (int i = 0; i < 2; i++)
		{
			var row = current(0, i, Specials.NONE);
			assertEquals(guardian.get(i).seconds * guardian.get(i).stats.dps, row.seconds * row.stats.dps, 1e-6);
		}
		assertNotNull(plan.groups.get(1).rows.get(1).stats);
		var boss = current(1, 0, Specials.NONE);
		assertEquals((boss.engine().getTargetHitpoints() - 240) / 3.0, boss.seconds * boss.stats.dps, 1e-6);
		var blade = plan.groups.get(4).rows.get(1);
		assertNotNull(blade.stats);
		var row = current(4, 2, Specials.NONE);
		assertEquals(Combat.RANGED, row.style);
		double hp = row.engine().getTargetHitpoints() / 3.0;
		double credit = blade.engine().getTargetHitpoints() / 12.0;
		assertEquals(.75 * hp - credit - Math.min(credit, .05 * hp),
			(row.seconds - 2.4) * row.stats.dps + row.stats.maxHit, 1e-6);
	}

	@Test
	public void tektonKeepsRepairTimeAndHealingWhenDamageRateChanges() throws Exception
	{
		var raid = Fights.get("chambers of xeric");
		var choices = FightChoices.NONE.withManual(true).cox("Anvil", 2);
		for (int i = 1; i < raid.groups.size() - 1; i++)
			choices = choices.withIncluded(i, false);
		plan(raid, choices, 1);
		var planned = plan.groups.get(0).rows.get(1);
		var enraged = current(0, 1, Specials.NONE);
		assertEquals(planned.seconds, enraged.seconds, 1e-6);
		var drained = current(0, 1, Specials.NONE.withDragonWarhammer(1));
		assertTrue(drained.stats.dps > enraged.stats.dps);
		assertEquals((planned.seconds - 20) * planned.stats.dps, (drained.seconds - 20) * drained.stats.dps, 1e-6);
	}
}

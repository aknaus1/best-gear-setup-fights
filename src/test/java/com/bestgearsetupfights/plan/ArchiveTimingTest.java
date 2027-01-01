package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Dps;
import com.bestgearsetupfights.calc.Limits;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.Specials;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.data.WikiData;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class ArchiveTimingTest
{
	private static final FightChoices DEFAULT = FightChoices.NONE.withManual(true);
	private static final Outfit MELEE = new Outfit();
	static
	{
		MELEE.setStyle(Style.parse("smash,crush,aggressive"));
	}

	private static FightPlan.Specs.Rotation rotate(String label, FightChoices choices, double[] work,
		double energy, FightPlan.Spec... specials)
	{
		var timing = new ArchiveTiming(label, choices, work);
		var model = new FightPlans.Plain((o, i) -> 10.0)
		{
			@Override
			public ArchiveTiming archive()
			{
				return timing;
			}

			@Override
			public Dps stats(Outfit o, int i)
			{
				return new Dps(10, 60, 1, 4, 24, null);
			}

			@Override
			public double[] spec(Outfit held, int i, Specials drains)
			{
				if (held.getStyle().getType() == Style.Type.RANGED)
					return new double[]{3, 35, 0.75, 0, 0.30, 120};
				return new double[]{3, 25, 0.5, 0, 0, 100};
			}

			@Override
			public double regen(Outfit worn)
			{
				return 0;
			}
		};
		return new FightPlan.Specs(work, new String[work.length], work, model, true, FightPlans.unlimited(work.length))
			.rotate(Collections.nCopies(work.length, MELEE), List.of(specials), energy);
	}

	@Test
	public void guardianPricesExtraShieldsAndInertDamage()
	{
		for (int i = 0; i < 4; i++)
		{
			var c = DEFAULT.setting("Inerts", i);
			double hit = 100 * Math.max(0, 1 - i * .4);
			var once = rotate("Archive Guardian", c, new double[]{200, 300}, 100).getSeconds();
			assertEquals(20.1, once[1], 1e-8);
			assertEquals((hit + 99) / 10, once[0], 1e-8);
			var twice = rotate("Archive Guardian", c, new double[]{200, 310}, 100).getSeconds();
			assertEquals(20.77, twice[1], 1e-8);
			assertEquals((hit + 102.3 + 100) / 10, twice[0], 1e-8);
		}
	}

	@Test
	public void bladeCreditsOnlyPhaseThreeAndCenserFundsOneHit()
	{
		// 2000 full HP. 600 Blade damage stores 200 in the first 10% and another 50 afterwards.
		double[] work = {100, 600, 1500, 250, 250};
		var unlit = rotate("Ocellus", DEFAULT, work, 65);
		assertEquals(125, unlit.getSeconds()[2], 1e-8);
		var lit = DEFAULT.setting("Censer", 1).setting("Ancient", 1);
		var basic = rotate("Ocellus", lit, work, 65);
		assertEquals(100, basic.getLeft(), 0);
		assertEquals(119 + 2.4, basic.getSeconds()[2], 1e-8);
		assertEquals(125, rotate("Ocellus", lit.setting("Censer", 2), work, 65).getSeconds()[2], 1e-8);
		var specs = rotate("Ocellus", lit, work, 65, new FightPlan.Spec(MELEE, 2, 2, false));
		assertEquals(0, specs.getLeft(), 0);
		assertEquals(2.4 + 3 + (1250 - 100 - 25) / 10.0, specs.getSeconds()[2], 1e-8);
		assertEquals(25, specs.getSeconds()[3], 1e-8);

		// Ralos maxes one 60, then rolls a 60% chance to hit for 35 / 1.05 expected on success.
		var ranged = new Outfit();
		ranged.setStyle(Style.parse("rapid,ranged,rapid"));
		var ralos = rotate("Ocellus", lit.setting("Censer", 2), work, 65, new FightPlan.Spec(ranged, 2, 1, false));
		assertEquals(2.4 + (1250 - 60 - .60 * 35 / 1.05) / 10, ralos.getSeconds()[2], 1e-8);
	}

	@Test
	public void dodgesFundOnlyLaterDamageAndSwordsContributeOnce()
	{
		var dodge = DEFAULT.setting("Dodges", 10);
		double[] work = {1200, 240};
		var damage = rotate("Ezekiel", dodge, work, 0, new FightPlan.Spec(MELEE, 0, 1, false));
		assertEquals(0, damage.getLeft(), 0);
		assertEquals(3 + (1200 - 240 - 25) / 10.0, damage.getSeconds()[0], 1e-8);
		var opener = rotate("Ezekiel", dodge, work, 0, new FightPlan.Spec(MELEE, 0, 1, true));
		assertTrue(opener.getLeft() < 0);
	}

	@Test
	public void customDrainsAreLocalAndCurrentUsesOnlyItsOwnPhase() throws Exception
	{
		var data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		var search = new FightSearch(RuneLiteAPI.GSON);
		try
		{
			var fight = Fights.get("the fractured archive");
			var owned = OwnedItems.Snapshot.of(Map.of(9185, 1L, 9144, 1L, 4151, 1L));
			var account = Account.builder().mode(SearchMode.OWNED_ONLY).owned(owned)
				.filters(Limits.builder().killSpecials(true).build()).build();
			var options = DEFAULT.setting("Movement", 1).setting("Censer", 1).setting("Ancient", 1).setting("Dodges", 3)
				.setting("Ezekiel team", 1).setting("Ezekiel DWH", 6);
			var job = FightSearch.Job.builder().fight(fight).account(account).data(data).party(4).choices(options).build();
			var done = new CompletableFuture<FightPlanner.Result>();
			search.start(job, gen -> new FightSearch.Listener()
			{
				@Override public void progress(double fraction) {}
				@Override public void done(FightPlanner.Result result, FightChoices resolved) { done.complete(result); }
				@Override public void failed(Throwable e) { done.completeExceptionally(e); }
			});
			var result = done.get(60, TimeUnit.SECONDS);
			assertTrue(result.getNotes().toString(), result.getNotes().stream().anyMatch(s -> s.startsWith("Ezekiel: Extra openers")));
			assertTrue(result.getNotes().stream().anyMatch(s -> s.startsWith("Ezekiel: A team opener")));
			assertTrue(result.getNotes().stream().noneMatch(s -> s.startsWith("Ocellus: Extra openers")));
			for (int i : List.of(0, 1, 4))
			{
				var room = result.getGroups().get(i);
				int group = fight.getGroups().indexOf(room.getGroup());
				int first = fight.getGroups().subList(0, group).stream().mapToInt(g -> g.getTargets().size()).sum();
				for (int k = 0; k < room.getRows().size(); k++)
				{
					var row = room.getRows().get(k);
					var current = FightSearch.current(job, row, group, first + k, result.getWorn(), Specials.NONE,
						"standard", () -> false);
					assertNotNull(current);
					assertEquals(row.getLabel(), current.getLabel());
					if (i == 0)
					{
						assertNotNull(row.getStats());
						assertEquals(row.getStats().getAttackSpeedTicks() + 1, row.getStats().getExpectedSpeedTicks(), 0);
					}
				}
			}
		}
		finally
		{
			search.stop();
		}
	}
}

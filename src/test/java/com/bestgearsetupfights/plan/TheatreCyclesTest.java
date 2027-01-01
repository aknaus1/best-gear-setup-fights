package com.bestgearsetupfights.plan;

import static com.bestgearsetupfights.plan.FightPlanner.EngineModel.theatreTicks;
import static com.bestgearsetupfights.plan.FightPlanner.EngineModel.dawn;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.calc.Specials;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Slot;
import java.util.List;
import org.junit.Test;

public class TheatreCyclesTest
{
	@Test
	public void fiveTickWalksApplyOnlyToMeleeInTheIntendedPhase()
	{
		var normal = FightChoices.NONE;
		var advanced = normal.cox("Xarpus", 1).cox("Verzik", 1);
		assertEquals(16.0 / 3, theatreTicks("xarpus", normal, 5, true, 5), 0);
		assertEquals(5, theatreTicks("xarpus", advanced, 5, true, 5), 0);
		assertEquals(5 + 1.0 / 12, theatreTicks("xarpus", normal, 5, false, 5), 1e-6);
		assertEquals(2, theatreTicks("xarpus", normal, 2, false, 2), 0);
		assertEquals(4, theatreTicks("xarpus", normal, 4, true, 4), 0);
		String p2 = "verzik vitur (phase 2)";
		assertEquals(8, theatreTicks(p2, normal, 5, true, 5), 0);
		assertEquals(16.0 / 3, theatreTicks(p2, advanced, 5, true, 5), 0);
		assertEquals(4, theatreTicks(p2, normal, 4, true, 4), 0);
		assertEquals(5, theatreTicks(p2, normal, 5, false, 5), 0);
		assertEquals(5, theatreTicks("verzik vitur (phase 3)", normal, 5, true, 5), 0);
	}

	@Test
	public void vasiliasCountsAttackStartsAndCarriesCooldownIntoEachWindow()
	{
		var normal = FightChoices.NONE;
		var slow = normal.cox("Delay", 2);
		String name = "nylocas vasilias (ranged) (normal)";
		assertEquals(4, theatreTicks(name, normal, 4, false, 4), 0);
		assertEquals(5, theatreTicks(name, slow, 4, false, 4), 0);
		assertEquals(5, theatreTicks(name, slow, 5, false, 5), 0);
		assertEquals(2.5, theatreTicks(name, slow, 2, false, 2), 0);
		assertEquals(10.0 / 3, theatreTicks(name, normal.cox("Delay", 1), 3, false, 3), 0);
		assertEquals(2, theatreTicks("nylocas toxobolos (normal)", slow, 2, false, 2), 0);
	}

	@Test
	public void bloodMoonKeepsItsExpectedSpeedWhenMovementAddsTime()
	{
		var standard = FightChoices.NONE;
		var slow = standard.cox("Delay", 2);
		double expected = 3.7;
		assertEquals(expected, theatreTicks("xarpus", standard, 4, true, expected), 0);
		assertEquals(expected, theatreTicks("verzik vitur (phase 2)", standard, 4, true, expected), 0);
		assertEquals(expected + 1, theatreTicks("nylocas vasilias (melee) (normal)", slow, 4, true, expected), 1e-6);
	}

	@Test
	public void staffPassesWaitForEarlierPlayersAndThirtySecondRecharges()
	{
		double regen = 1.0 / 3;
		assertEquals(4.8, dawn(0, 4, 2, 2.4, regen), 1e-6);
		assertEquals(19.2, dawn(4, 4, 2, 2.4, regen), 1e-6);
		assertEquals(39.6, dawn(4, 4, 3, 2.4, regen), 1e-6);
		assertEquals(28.8, dawn(4, 4, 3, 2.4, 2 * regen), 1e-6);
		assertEquals(122.4, dawn(1, 1, 4, 2.4, regen), 1e-6);
		assertTrue(Double.isInfinite(dawn(6, 5, 1, 2.4, regen)));
		assertTrue(Double.isInfinite(dawn(4, 3, 1, 2.4, regen)));
	}

	@Test
	public void latePassAllowsOrdinaryDamageWhileWaitingAndSpendsOnlyOurEnergy()
	{
		var weapon = new Gear();
		weapon.setName("Dawnbringer");
		weapon.setSlot(Slot.WEAPON);
		var held = new Outfit();
		held.set(Slot.WEAPON, weapon);
		var model = new FightPlans.Plain((o, i) -> 5)
		{
			public int energy(Outfit outfit) { return 35; }
			public double[] spec(Outfit outfit, int i, Specials drains) { return new double[]{2.4, 112.5, 1}; }
			public double dawn(int uses, double interval, double regen)
			{
				return FightPlanner.EngineModel.dawn(4, 4, uses, interval, regen);
			}
		};
		var specs = new FightPlan.Specs(new double[]{240}, new String[1], new double[]{960}, model, true, new int[]{1});
		var result = specs.rotate(List.of(new Outfit()), List.of(new FightPlan.Spec(held, 0, 2, false)), 100);
		assertEquals(19.2, result.getSeconds()[0], 1e-6);
		assertEquals(36.4, result.getLeft(), 1e-6);
	}
}

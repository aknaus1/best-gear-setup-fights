package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.Dps;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.calc.Specials;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Slot;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.*;

public class CoreTest
{
	private final Outfit whip = melee("Whip", 4, 50);
	private final Outfit dagger = melee("Dagger", 4, 40);
	private final Outfit sword = melee("Greatsword", 6, 65);
	private Set<Slot> locked = Set.of();
	private Set<Toa> flags = Set.of();
	private double regen;

	private final FightPlan.Model model = new FightPlan.Model()
	{
		public Set<Toa> toa(){return flags;}
		public boolean wardens(){return true;}
		public boolean shield(int index){return index < 2;}
		public int core(){return 2;}
		public Set<Slot> locked(){return locked;}
		public double dps(Outfit o, int phase, Specials drains){return 1;}
		public List<Outfit> specs(Outfit o){return List.of(dagger);}
		public int energy(Outfit o){return 25;}
		public Specials landed(Outfit o, Specials drains, double hit){return drains;}
		public double regen(Outfit o){return regen;}

		public Dps stats(Outfit o, int i)
		{
			int hit = o.getWeapon().getMeleeStr();
			int speed = o.getWeapon().getAttackSpeed();
			return new Dps(hit / (0.6 * speed), hit, 1, speed, hit, null);
		}

		public double[] spec(Outfit o, int i, Specials drains)
		{
			// A single special attack deals the sum of both dagger hits.
			return i == 2 ? new double[]{2.4, 80, 1} : new double[3];
		}
	};

	private static Outfit melee(String name, int ticks, int max)
	{
		Gear weapon = new Gear();
		weapon.setId(max);
		weapon.setSlot(Slot.WEAPON);
		weapon.setName(name);
		weapon.setAttackSpeed(ticks);
		weapon.setMeleeStr(max);
		weapon.setTwoHanded(ticks == 6);
		Outfit outfit = new Outfit();
		outfit.setStyle(Style.parse("slash,slash,accurate"));
		outfit.set(Slot.WEAPON, weapon);
		return outfit;
	}

	private FightPlan.Plan plan(double breakTime)
	{
		return new FightPlan.Plan(whip, List.of(), null, List.of(whip, whip, whip),
			new double[]{breakTime, breakTime, 0}, List.of(), 100);
	}

	@Test
	public void exposureDependsOnHealthAtEjection()
	{
		assertEquals(21, Core.window(100, 100));
		assertEquals(21, Core.window(80, 100));
		assertEquals(29, Core.window(79, 100));
		assertEquals(29, Core.window(60, 100));
		assertEquals(37, Core.window(59, 100));
	}

	@Test
	public void packedFinisherCanSaveOneShieldWithinGearLimits()
	{
		var plan = plan(19);
		var core = new Core(model, 2, 780);
		core.prepare(plan, List.of(sword), 1);
		var notes = new ArrayList<String>();
		double fast = core.time(whip, List.of(), notes, null);
		assertTrue(notes.toString(), notes.get(0).contains("2 down, 6/10"));
		assertTrue(notes.get(0).contains("Greatsword"));
		for (int limit : List.of(0, 1))
		{
			if (limit == 1)
			{
				locked = Set.of(Slot.SHIELD);
				whip.set(Slot.SHIELD, new Gear());
			}
			core = new Core(model, 2, 780);
			core.prepare(plan, List.of(sword), limit);
			notes.clear();
			double slow = core.time(whip, List.of(), notes, null);
			assertTrue(slow > fast);
			assertEquals((21 + 29 + 4 * 1.6) * 0.6 + 19, slow, 1e-6);
			assertTrue(notes.toString(), notes.get(0).contains("3 down, 6/8/2"));
			assertFalse(notes.get(0).contains("Greatsword"));
		}
	}

	private FightPlan.Specs specs(double breakTime)
	{
		double[] work = {breakTime, breakTime, 1170};
		var specs = new FightPlan.Specs(work, new String[3], work, model, true, new int[]{1, 1, 1});
		specs.prepare(plan(breakTime), List.of());
		return specs;
	}

	private FightPlan.Plan plain(double breakTime)
	{
		var plan = plan(breakTime);
		plan.getSeconds()[2] = specs(breakTime).seconds(plan.getUsed(), List.of())[2];
		return plan;
	}

	private String price(double seconds, Toa... options)
	{
		flags = Set.of(options);
		var specs = specs(seconds);
		var plan = plain(seconds);
		var uses = specs.allocate(plan, List.of(dagger));
		assertTrue(specs.costs.isEmpty());
		specs.rotate(plan.used, uses, 100, false, new double[3]);
		return specs.costs.get(uses.get(0));
	}

	@Test
	public void displayedCostMatchesEnergySpentAcrossExposures()
	{
		assertEquals("25", price(10));
		assertEquals("100", price(10, Toa.DRAINING));
		assertEquals("50", price(10, Toa.DRAINING, Toa.ADRENALINE));
		assertEquals("12.5", price(10, Toa.ADRENALINE));
		assertEquals("6 x 12.5%, 1 x 25", price(140, Toa.ADRENALINE));
	}

	private int count(double breakTime, Toa... options)
	{
		flags = Set.of(options);
		return specs(breakTime).allocate(plain(breakTime), List.of(dagger)).stream()
			.mapToInt(FightPlan.Spec::getUses).sum();
	}

	@Test
	public void adrenalineAndOverlyDrainingChangeTheNumberOfDaggerSpecials()
	{
		assertEquals(4, count(10));
		assertEquals(8, count(10, Toa.ADRENALINE));
		assertEquals(1, count(10, Toa.DRAINING));
		assertEquals(2, count(10, Toa.DRAINING, Toa.ADRENALINE));
		assertEquals(1, count(10, Toa.HEAL));
		assertEquals(0, count(10, Toa.HEAL, Toa.DRAINING));
		assertEquals(1, count(10, Toa.HEAL, Toa.DRAINING, Toa.ADRENALINE));
		// The seventh attack is in the second exposure, after the adrenaline expired.
		assertEquals(7, count(140, Toa.ADRENALINE));
	}

	@Test
	public void lastStandCanSaveMoreThanTheBestOpenerUnlessTheKerisNeedsItsEnergy()
	{
		var akkha = new FightPlan.Model()
		{
			public boolean finale(){return true;}
			public Set<Toa> toa(){return flags;}
			public double dps(Outfit o, int phase, Specials drains){return 1;}
			public List<Outfit> specs(Outfit o){return List.of(dagger, sword);}
			public int energy(Outfit o){return o == sword ? 100 : 50;}
			public Specials landed(Outfit o, Specials drains, double hit){return drains;}
			public double regen(Outfit o){return 0;}
			public double[] spec(Outfit o, int i, Specials drains)
			{
				// An opening hit saves 97 seconds. Two late hits save 124 together.
				return new double[]{3, (i == 0) == (o == sword) ? (i == 0 ? 100 : 65) : 0, 1};
			}
		};
		var hp = new double[]{100, 200};
		var room = new FightPlan.Specs(hp, new String[2], hp, akkha, true, new int[]{1, 1});
		var kit = new FightPlan.Plan(whip, List.of(), null, List.of(whip, whip), hp, List.of(), 100);
		flags = Set.of(Toa.HEAL);
		assertEquals(List.of(new FightPlan.Spec(dagger, 1, 2, false)), room.allocate(kit, akkha.specs(whip)));
		flags = Set.of(Toa.HEAL, Toa.EXTRA);
		assertTrue(room.allocate(kit, akkha.specs(whip)).isEmpty());
	}

	@Test
	public void coreAloneChargesOnlyTheBreaksAfterTheFirstExposure()
	{
		var single = new FightPlan.Plan(whip, List.of(), null, List.of(whip), new double[1], List.of(), 100);
		for (int hp : new int[]{300, 350})
		{
			var core = new Core(model, 0, hp);
			core.prepare(single, List.of(), 0);
			assertEquals(21 * 0.6 + (hp == 350 ? 20 + 2.4 : 0), core.time(whip, List.of(), null, null), 1e-6);
		}
	}

	@Test
	public void oneMissedTickReducesTheFirstWindowAndAppliesToTheSecond()
	{
		flags = Set.of(Toa.SLOW);
		var core = new Core(model, 2, 500);
		var notes = new ArrayList<String>();
		core.time(whip, List.of(), notes, null);
		assertTrue(notes.toString(), notes.get(0).contains("2 down, 5/5"));
	}

	@Test
	public void deathChargeIsCreditedOnlyAfterTheFirstRetraction()
	{
		assertEquals(4, count(10, Toa.DEATH));
		assertEquals(9, count(10, Toa.ADRENALINE, Toa.DEATH));
		var noCharge = specs(10).rotate(plan(10).getUsed(), List.of(new FightPlan.Spec(dagger, 2, 6, false)), 60);
		assertTrue("the first six specs cannot spend the future 15%", noCharge.getLeft() < 0);
		var after = specs(10).rotate(plan(10).getUsed(), List.of(new FightPlan.Spec(dagger, 2, 7, false)), 75);
		assertEquals(2.5, after.getLeft(), 1e-6);
		var one = new Core(model, 2, 150);
		one.time(whip, List.of(), null, new ArrayList<>());
		assertFalse(Double.isFinite(one.retract));
	}

	@Test
	public void futureShieldRegenerationCannotFundAnOpeningSpecial()
	{
		regen = 1;
		var specs = specs(13);
		assertTrue(specs.allocate(plain(13).withEnergy(0), List.of(dagger)).isEmpty());
		assertEquals(1, specs.allocate(plain(13).withEnergy(12), List.of(dagger)).get(0).getUses());
	}
}

package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Slot;
import java.util.*;
import java.util.function.Predicate;
import org.junit.Test;

/**
 * Max switches: each phase's setup may change at most that many items from the worn one, counted in clicks. Made-up
 * setups whose DPS is the sum of each item's per-phase value, unless a test gives its own table.
 */
public class MaxSwitchesTest
{
	private static final Set<Slot> NO_LOCKS = EnumSet.noneOf(Slot.class);
	private static final Predicate<Collection<Gear>> ANY = items -> true;

	private final Map<Integer, double[]> power = new HashMap<>();

	private Gear gear(Slot slot, double... perPhase)
	{
		Gear gear = new Gear();
		gear.setId(power.size() + 1);
		gear.setName("item " + gear.getId());
		gear.setSlot(slot);
		power.put(gear.getId(), perPhase);
		return gear;
	}

	private static Outfit outfit(Gear... items)
	{
		Outfit outfit = new Outfit();
		for (Gear item : items)
		{
			outfit.set(item.getSlot(), item);
		}
		return outfit;
	}

	private double dps(Outfit outfit, int phase)
	{
		double sum = 0;
		for (Slot slot : Slot.values())
		{
			sum += outfit.get(slot) == null ? 0 : power.get(outfit.get(slot).getId())[phase];
		}
		return sum;
	}

	private FightPlan.Plan plan(int[] maxSwitches, double[] work, Outfit... candidates)
	{
		return FightPlans.plan(Arrays.asList(candidates), work, this::dps, 8, maxSwitches, NO_LOCKS, ANY, () -> false);
	}

	@Test
	public void aPhaseChangesNoMoreItemsThanItsLimit()
	{
		Gear sword = gear(Slot.WEAPON, 10, 0);
		Outfit melee = outfit(sword, gear(Slot.HEAD, 2, 0), gear(Slot.BODY, 2, 0), gear(Slot.LEGS, 2, 0));
		Gear bow = gear(Slot.WEAPON, 0, 10);
		Gear body = gear(Slot.BODY, 0, 5);
		Gear legs = gear(Slot.LEGS, 0, 3);
		Gear helm = gear(Slot.HEAD, 0, 1);
		Outfit ranged = outfit(bow, helm, body, legs);
		double[] work = {1000, 100};

		FightPlan.Plan two = plan(new int[]{0, 2}, work, melee, ranged);
		assertEquals(melee, two.getWorn());
		assertEquals(Arrays.asList(bow, body), two.switches(1));
		assertEquals(100 / 15.0, two.getSeconds()[1], 1e-9);

		FightPlan.Plan four = plan(new int[]{0, 4}, work, melee, ranged);
		assertEquals(new HashSet<>(Arrays.asList(bow, body, legs, helm)), new HashSet<>(four.switches(1)));
		assertEquals(ranged, four.getUsed().get(1));
	}

	@Test
	public void zeroKeepsTheWornItems()
	{
		Outfit melee = outfit(gear(Slot.WEAPON, 10, 1), gear(Slot.BODY, 1, 1));
		Outfit ranged = outfit(gear(Slot.WEAPON, 1, 10));
		FightPlan.Plan plan = plan(new int[]{4, 0}, new double[]{1000, 100}, melee, ranged);

		// Worn ranged, the first phase switches to the sword; the second can't switch at all.
		assertEquals(ranged, plan.getWorn());
		assertEquals(ranged, plan.getUsed().get(1));
		assertTrue(plan.switches(1).isEmpty());
		assertEquals(1000 / 11.0 + 100 / 10.0, plan.getTotal(), 1e-9);
		FightPlan.Plan none = plan(new int[]{0, 0}, new double[]{1000, 100}, melee, ranged);
		assertEquals(Arrays.asList(melee, melee), none.getUsed());
		assertTrue(none.getCarried().isEmpty());
	}

	@Test
	public void aTwoHanderReplacingWeaponAndShieldIsOneClick()
	{
		Gear sword = gear(Slot.WEAPON, 10, 0);
		Gear shield = gear(Slot.SHIELD, 2, 0);
		Gear bow = gear(Slot.WEAPON, 0, 10);
		bow.setTwoHanded(true);
		FightPlan.Plan plan = plan(new int[]{0, 1}, new double[]{1000, 100}, outfit(sword, shield), outfit(bow));

		assertEquals(outfit(sword, shield), plan.getWorn());
		assertEquals(Collections.singletonList(bow), plan.switches(1));
		assertNull(plan.getUsed().get(1).get(Slot.SHIELD));
		assertEquals("only the bow is carried", 1, plan.getSlots());
	}

	@Test
	public void goingBackFromATwoHanderIsTwoClicks()
	{
		Gear bow = gear(Slot.WEAPON, 10, 0);
		bow.setTwoHanded(true);
		Gear sword = gear(Slot.WEAPON, 0, 10);
		Gear shield = gear(Slot.SHIELD, 0, 5);
		Outfit melee = outfit(sword, shield);
		double[] work = {1000, 150};

		FightPlan.Plan one = plan(new int[]{0, 1}, work, outfit(bow), melee);
		assertEquals(outfit(bow), one.getWorn());
		assertEquals(Collections.singletonList(sword), one.switches(1));
		assertEquals(150 / 10.0, one.getSeconds()[1], 1e-9);

		FightPlan.Plan two = plan(new int[]{0, 2}, work, outfit(bow), melee);
		assertEquals(Arrays.asList(sword, shield), two.switches(1));
		assertEquals(150 / 15.0, two.getSeconds()[1], 1e-9);
	}

	/** The weapon alone barely helps and the whole set is too many items: the weapon with the body is best. */
	@Test
	public void theBestFewItemsBeatTheWeaponAlone()
	{
		Gear sword = gear(Slot.WEAPON);
		Gear plate = gear(Slot.BODY);
		Outfit worn = outfit(sword, plate);
		Gear bow = gear(Slot.WEAPON);
		Gear hide = gear(Slot.BODY);
		Gear coif = gear(Slot.HEAD);
		Gear chaps = gear(Slot.LEGS);
		Outfit ranged = outfit(bow, hide, coif, chaps);
		Map<Outfit, double[]> table = new HashMap<>();
		table.put(worn, new double[]{10, 0});
		table.put(outfit(bow, plate), new double[]{0, 1});
		table.put(outfit(bow, hide), new double[]{0, 10});
		table.put(outfit(bow, plate, coif), new double[]{0, 2});
		table.put(outfit(bow, plate, chaps), new double[]{0, 2});
		table.put(outfit(bow, hide, coif), new double[]{0, 10});
		table.put(outfit(bow, hide, chaps), new double[]{0, 10});
		table.put(ranged, new double[]{0, 20});
		double[] work = {1000, 100};

		FightPlan.Plan plan = FightPlans.plan(Arrays.asList(worn, ranged), work,
			(outfit, phase) -> table.getOrDefault(outfit, new double[2])[phase], 8, new int[]{0, 2}, NO_LOCKS, ANY, () -> false);
		assertEquals(worn, plan.getWorn());
		assertEquals(outfit(bow, hide), plan.getUsed().get(1));
		assertEquals(10, plan.getSeconds()[1], 1e-9);
	}

	@Test
	public void switchSlotsStillLimitTheWholeFight()
	{
		Outfit melee = outfit(gear(Slot.WEAPON, 10, 0, 0), gear(Slot.BODY, 0, 0, 0));
		Gear bow = gear(Slot.WEAPON, 0, 10, 0);
		Gear hide = gear(Slot.BODY, 0, 5, 0);
		Gear staff = gear(Slot.WEAPON, 0, 0, 10);
		FightPlan.Plan plan = FightPlans.plan(Arrays.asList(melee, outfit(bow, hide), outfit(staff)), new double[]{1000, 100, 100},
			this::dps, 2, new int[]{0, 4, 4}, NO_LOCKS, ANY, () -> false);
		assertEquals(2, plan.getSlots());
		assertEquals(new HashSet<>(Arrays.asList(bow, staff)), new HashSet<>(plan.getCarried()));
	}

	@Test
	public void partSwitchesForFourPhasesOfTwentyCandidatesAreQuick()
	{
		Random random = new Random(4);
		List<Outfit> candidates = new ArrayList<>();
		for (int i = 0; i < 20; i++)
		{
			Outfit outfit = new Outfit();
			for (Slot slot : new Slot[]{Slot.WEAPON, Slot.HEAD, Slot.BODY, Slot.LEGS, Slot.SHIELD, Slot.HANDS, Slot.FEET})
			{
				outfit.set(slot, gear(slot, random.nextDouble() * 5, random.nextDouble() * 5, random.nextDouble() * 5,
					random.nextDouble() * 5));
			}
			candidates.add(outfit);
		}
		int[] max = {1, 2, 3, 2};
		double[] work = {400, 300, 200, 100};
		long start = System.nanoTime();
		FightPlan.Plan plan = FightPlans.plan(candidates, work, this::dps, 8, max, NO_LOCKS, ANY, () -> false);
		long millis = (System.nanoTime() - start) / 1_000_000;

		assertTrue(plan.getSlots() <= 8);
		for (int i = 0; i < max.length; i++)
		{
			assertTrue(plan.switches(i).size() <= max[i]);
		}
		assertTrue("took " + millis + " ms", millis < 500);
	}

	@Test
	public void aTargetsOverrideBeatsTheBossesWhichBeatsTheDefault()
	{
		FightChoices choices = FightChoices.NONE.withBoss(2).withGroupMax(3, 1).withMaxSwitches(1, 0);
		FightPlanner.Request request = FightPlanner.Request.builder().maxSwitches(4).choices(choices).build();
		assertEquals(2, request.maxSwitches(0, -1, false));
		assertEquals(0, request.maxSwitches(1, -1, false));
		assertEquals(1, request.maxSwitches(0, 3, false));
		assertEquals(0, request.maxSwitches(1, 3, false));
		FightPlanner.Request plain = FightPlanner.Request.builder().choices(FightChoices.NONE.withMaxSwitches(2, 6)).build();
		assertEquals(FightPlanner.DEFAULT_MAX_SWITCHES, plain.maxSwitches(0, -1, false));
		assertEquals(6, plain.maxSwitches(2, -1, false));
	}
}

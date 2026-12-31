package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Slot;
import java.util.*;
import java.util.function.Predicate;
import org.junit.Test;

/** The fight planner on small made-up setups whose DPS is the sum of each item's per-phase value. */
public class FightPlanTest
{
	private static final Set<Slot> NO_LOCKS = EnumSet.noneOf(Slot.class);
	private static final Set<Slot> HELD = EnumSet.of(Slot.WEAPON, Slot.SHIELD, Slot.AMMO);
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

	private FightPlan.Plan plan(int slots, Set<Slot> locked, Predicate<Collection<Gear>> allowed, double[] work,
		Outfit... candidates)
	{
		return FightPlans.plan(Arrays.asList(candidates), work, this::dps, slots, locked, allowed, () -> false);
	}

	@Test
	public void wearBoltsOnMagicPhasesBeforeTestingTheOneClickRangedSwitch()
	{
		Outfit magic = outfit(gear(Slot.WEAPON, 10, 10, 0));
		Gear bow = gear(Slot.WEAPON, 0, 0, 10);
		Gear bolts = gear(Slot.AMMO, 0, 0, 0);
		bolts.setName("runite bolts");
		bow.setAmmunition(List.of(bolts.getId()));
		Outfit ranged = outfit(bow, bolts);
		double[] work = {100, 100, 100};
		FightPlan.Plan result = FightPlans.plan(List.of(magic, ranged), work, this::dps, 1, new int[]{0, 0, 1},
			NO_LOCKS, ANY, () -> false);
		assertEquals(magic.getWeapon(), result.getWorn().getWeapon());
		assertEquals(bolts, result.getWorn().get(Slot.AMMO));
		assertNull(magic.get(Slot.AMMO));
		assertEquals(List.of(bow), result.getCarried());
		assertEquals(List.of(bow), result.switches(2));
		assertEquals(30, result.getTotal(), 0);
		assertNull(plan(1, NO_LOCKS, items -> !items.contains(bolts), work, magic, ranged).getWorn().get(Slot.AMMO));
		assertNull(plan(0, NO_LOCKS, ANY, work, magic, ranged).getWorn().get(Slot.AMMO));

		// The bow is the only item carried and clicked, even with a shield worn on entry.
		bow.setTwoHanded(true);
		magic.set(Slot.SHIELD, gear(Slot.SHIELD, 5, 5, 0));
		result = plan(1, NO_LOCKS, ANY, work, magic, ranged);
		assertEquals(bolts, result.getWorn().get(Slot.AMMO));
		assertEquals(1, result.getSlots());
		assertEquals(List.of(bow), result.getCarried());
		assertEquals(List.of(bow), result.switches(2));
	}

	@Test
	public void quiverHoldsOneAdditionalStackWhenTheWeaponCannotFireThePrimary()
	{
		Gear bow = gear(Slot.WEAPON, 10, 0, 0);
		Gear crossbow = gear(Slot.WEAPON, 0, 10, 0);
		Gear other = gear(Slot.WEAPON, 0, 0, 10);
		Gear cape = gear(Slot.CAPE, 0, 0, 0);
		cape.setName("Blessed Dizana's quiver");
		Gear arrows = gear(Slot.AMMO, 0, 0, 0);
		arrows.setName("Dragon arrow");
		Gear bolts = gear(Slot.AMMO, 0, 0, 0);
		bolts.setName("Dragon bolts");
		Gear ruby = gear(Slot.AMMO, 0, 0, 0);
		ruby.setName("Ruby bolts");
		bow.setAmmunition(List.of(arrows.getId()));
		crossbow.setAmmunition(List.of(bolts.getId()));
		other.setAmmunition(List.of(ruby.getId()));
		Outfit a = outfit(bow, arrows, cape);
		Outfit b = outfit(crossbow, bolts, cape);
		Outfit c = outfit(other, ruby, cape);
		FightPlan.Plan result = plan(3, NO_LOCKS, ANY, new double[]{100, 100, 100}, a, b, c);
		assertEquals(a, result.getWorn());
		assertEquals(List.of(crossbow), result.switches(1));
		assertEquals(3, result.getSlots());
		assertFalse(result.getCarried().contains(bolts));
		assertTrue(result.getCarried().contains(ruby));
		// Each room has an empty local inventory. Only the raid's loaded stack can be omitted.
		Gear stored = FightPlan.pocket(a, List.of(a, b, c));
		assertEquals(result.getFreeAmmo(), stored);
		FightPlan.Plan room = new FightPlan.Plan(a, List.of(), RaidPlanner.freeAmmo(a, a, stored), List.of(b, c),
			new double[]{10, 10}, List.of(), 100);
		assertEquals(List.of(crossbow), room.switches(0));
		assertEquals(Set.of(other, ruby), new HashSet<>(room.switches(1)));
		FightPlan.Plan reverse = new FightPlan.Plan(b, List.of(), RaidPlanner.freeAmmo(a, b, stored), List.of(a, c),
			new double[]{10, 10}, List.of(), 100);
		assertEquals(List.of(bow), reverse.switches(0));
		assertEquals(Set.of(other, ruby), new HashSet<>(reverse.switches(1)));
		Outfit empty = outfit(gear(Slot.WEAPON, 1, 1, 1), cape);
		Outfit base = RaidPlanner.roomBase(a, empty);
		assertEquals(arrows, base.get(Slot.AMMO));
		assertNull(empty.get(Slot.AMMO));
		assertSame(b, RaidPlanner.roomBase(a, b));
		FightPlan.Plan pipe = new FightPlan.Plan(base, List.of(), RaidPlanner.freeAmmo(a, base, stored),
			List.of(a, b, c), new double[]{10, 10, 10}, List.of(), 100);
		assertEquals(List.of(bow), pipe.switches(0));
		assertEquals(List.of(crossbow), pipe.switches(1));
		assertEquals(Set.of(other, ruby), new HashSet<>(pipe.switches(2)));
		assertEquals(List.of(crossbow), pipe.switches(b));
		FightPlan.Plan noQuiver = pipe.withFreeAmmo(null);
		assertEquals(List.of(bow), noQuiver.switches(0));
		assertEquals(Set.of(crossbow, bolts), new HashSet<>(noQuiver.switches(1)));
		assertNull(FightPlan.pouch(a, outfit(crossbow, bolts)));
		crossbow.setAmmunition(List.of(bolts.getId(), arrows.getId()));
		assertNull(FightPlan.pouch(a, b));
	}

	@Test
	public void greedyCarriesTheFastestSwitch()
	{
		Outfit melee = outfit(gear(Slot.WEAPON, 10, 1));
		Outfit slowRanged = outfit(gear(Slot.WEAPON, 1, 5));
		Gear bow = gear(Slot.WEAPON, 1, 10);
		FightPlan.Plan plan = plan(1, NO_LOCKS, ANY, new double[]{100, 100}, melee, slowRanged, outfit(bow));

		assertEquals(melee, plan.getWorn());
		assertEquals(Collections.singletonList(bow), plan.getCarried());
		assertEquals(1, plan.getSlots());
		assertEquals(Arrays.asList(melee, outfit(bow)), plan.getUsed());
		assertEquals(Collections.singletonList(bow), plan.switches(1));
		assertEquals(20, plan.getTotal(), 1e-9);
	}

	@Test
	public void slotsZeroGivesTheBestSingleSetup()
	{
		Outfit melee = outfit(gear(Slot.WEAPON, 10, 1));
		Outfit ranged = outfit(gear(Slot.WEAPON, 1, 10));
		Outfit hybrid = outfit(gear(Slot.WEAPON, 4, 4));
		FightPlan.Plan plan = plan(0, NO_LOCKS, ANY, new double[]{100, 100}, melee, ranged, hybrid);

		assertEquals(hybrid, plan.getWorn());
		assertTrue(plan.getCarried().isEmpty());
		assertEquals(0, plan.getSlots());
		assertEquals(Arrays.asList(hybrid, hybrid), plan.getUsed());
		assertEquals(50, plan.getTotal(), 1e-9);
	}

	@Test
	public void twoHanderClearsTheShieldAndUsesOneSlot()
	{
		Gear sword = gear(Slot.WEAPON, 10, 0);
		Gear shield = gear(Slot.SHIELD, 2, 0);
		Gear bow = gear(Slot.WEAPON, 0, 5);
		bow.setTwoHanded(true);
		Outfit swordAndShield = outfit(sword, shield);
		double[] work = {120, 10};

		FightPlan.Plan tight = plan(1, NO_LOCKS, ANY, work, swordAndShield, outfit(bow));
		assertEquals(swordAndShield, tight.getWorn());
		assertEquals(Collections.singletonList(bow), tight.getCarried());
		assertEquals(1, tight.getSlots());
		assertEquals(swordAndShield, tight.getUsed().get(0));
		assertNull(tight.getUsed().get(1).get(Slot.SHIELD));
		assertEquals(12, tight.getTotal(), 1e-9);
	}

	@Test
	public void lockedShieldStopsATwoHanderSwitch()
	{
		Outfit swordAndShield = outfit(gear(Slot.WEAPON, 10, 0), gear(Slot.SHIELD, 1, 0));
		Gear bow = gear(Slot.WEAPON, 0, 10);
		bow.setTwoHanded(true);
		Set<Slot> shieldLocked = EnumSet.of(Slot.SHIELD);

		assertNull(FightPlan.switchTo(swordAndShield, outfit(bow), null, shieldLocked));
		assertNull(FightPlan.switchTo(swordAndShield, outfit(bow), HELD, shieldLocked));
		assertEquals(outfit(bow), FightPlan.switchTo(swordAndShield, outfit(bow), HELD, NO_LOCKS));
		FightPlan.Plan plan = plan(5, shieldLocked, ANY, new double[]{10, 10}, swordAndShield);
		assertEquals(Double.POSITIVE_INFINITY, plan.getSeconds()[1], 0);
		assertEquals("only the damaged phase counts", 10 / 11.0, plan.getTotal(), 1e-9);
	}

	@Test
	public void loadedAmmoFollowsTheWeaponHeld()
	{
		Outfit sword = outfit(gear(Slot.WEAPON, 1));
		Gear blowpipe = gear(Slot.WEAPON, 1);
		Outfit loaded = outfit(blowpipe);
		loaded.setLoadedAmmo(gear(Slot.AMMO, 0));

		assertEquals(loaded, FightPlan.switchTo(sword, loaded, HELD, NO_LOCKS));
		assertNull(FightPlan.switchTo(sword, loaded, HELD, EnumSet.of(Slot.WEAPON)).getLoadedAmmo());
		Outfit worn = sword.copy();
		worn.setLoadedAmmo(gear(Slot.AMMO, 0));
		assertEquals(worn.getLoadedAmmo(), FightPlan.switchTo(worn, loaded, null, EnumSet.of(Slot.WEAPON))
			.getLoadedAmmo());
	}

	@Test
	public void allowedSeesWornAndCarriedItems()
	{
		Gear melee = gear(Slot.WEAPON, 10, 1, 1);
		Gear bow = gear(Slot.WEAPON, 1, 10, 1);
		Gear staff = gear(Slot.WEAPON, 1, 1, 8);
		List<Collection<Gear>> seen = new ArrayList<>();
		Predicate<Collection<Gear>> twoItems = items ->
		{
			seen.add(new ArrayList<>(items));
			return items.size() <= 2;
		};
		FightPlan.Plan plan = plan(5, NO_LOCKS, twoItems, new double[]{100, 100, 100}, outfit(melee), outfit(bow),
			outfit(staff));

		assertEquals(1, plan.getCarried().size());
		assertTrue(seen.contains(Arrays.asList(bow, melee)));
		assertTrue(seen.contains(Collections.singletonList(melee)));
	}

	@Test
	public void disallowedItemsAreNeitherWornNorCarried()
	{
		Gear best = gear(Slot.WEAPON, 20, 20);
		Outfit melee = outfit(gear(Slot.WEAPON, 10, 1));
		Gear bow = gear(Slot.WEAPON, 1, 10);
		FightPlan.Plan plan = plan(5, NO_LOCKS, items -> !items.contains(best), new double[]{100, 100}, outfit(best),
			melee, outfit(bow));

		assertEquals(melee, plan.getWorn());
		assertEquals(Collections.singletonList(bow), plan.getCarried());
		assertNull(FightPlans.plan(Collections.singletonList(outfit(best)), new double[]{1}, this::dps, 5, NO_LOCKS,
			items -> !items.contains(best), () -> false));
	}

	@Test
	public void aSwitchEveryPhaseUsesIsWornInstead()
	{
		Gear helm = gear(Slot.HEAD, 5, 5);
		Gear bow = gear(Slot.WEAPON, 10, 10);
		FightPlan.Plan plan = plan(5, NO_LOCKS, ANY, new double[]{150, 150}, outfit(gear(Slot.WEAPON, 1, 1), helm),
			outfit(bow, gear(Slot.HEAD, 0, 0)));

		assertEquals(outfit(bow, helm), plan.getWorn());
		assertEquals(0, plan.getSlots());
		assertEquals(20, plan.getTotal(), 1e-9);
	}

	@Test
	public void equalTimesPreferFewerSlots()
	{
		Outfit weak = outfit(gear(Slot.WEAPON, 10, 5));
		Outfit even = outfit(gear(Slot.WEAPON, 10, 10));
		FightPlan.Plan plan = plan(5, NO_LOCKS, ANY, new double[]{100, 100}, weak, even);

		assertEquals(even, plan.getWorn());
		assertEquals(0, plan.getSlots());
		assertEquals(20, plan.getTotal(), 1e-9);
	}

	@Test
	public void deadPhaseTakesTheFasterFixEvenWhenListedLater()
	{
		Outfit melee = outfit(gear(Slot.WEAPON, 10, 0));
		Gear slow = gear(Slot.WEAPON, 0, 2);
		Gear fast = gear(Slot.WEAPON, 0, 10);
		double[] work = {100, 100};

		FightPlan.Plan single = plan(0, NO_LOCKS, ANY, work, melee, outfit(slow), outfit(fast));
		assertEquals(melee, single.getWorn());
		assertEquals(Double.POSITIVE_INFINITY, single.getSeconds()[1], 0);
		assertEquals("the damaged phase only", 10, single.getTotal(), 1e-9);

		FightPlan.Plan plan = plan(1, NO_LOCKS, ANY, work, melee, outfit(slow), outfit(fast));
		assertEquals(20, plan.getTotal(), 1e-9);
		assertEquals(outfit(fast), plan.getUsed().get(1));
	}

	@Test
	public void weaponSwitchKeepsTheWornArmour()
	{
		Gear helm = gear(Slot.HEAD, 3, 3);
		Gear sword = gear(Slot.WEAPON, 10, 1);
		Gear bow = gear(Slot.WEAPON, 1, 10);
		Outfit ranged = outfit(bow, gear(Slot.HEAD, 0, 0));
		FightPlan.Plan plan = plan(1, NO_LOCKS, ANY, new double[]{130, 130}, outfit(sword, helm), ranged);

		assertEquals(Collections.singletonList(bow), plan.getCarried());
		assertEquals(outfit(bow, helm), plan.getUsed().get(1));
	}

	@Test
	public void dpsIsAskedOncePerSetupAndPhase()
	{
		List<Outfit> candidates = new ArrayList<>();
		for (int i = 0; i < 6; i++)
		{
			candidates.add(outfit(gear(Slot.WEAPON, i, 6 - i, 3), gear(Slot.BODY, 1, i % 2, 0)));
		}
		candidates.add(candidates.get(2).copy());
		Map<Outfit, Integer> perOutfit = new HashMap<>();
		FightPlans.plan(candidates, new double[]{50, 50, 50}, (outfit, phase) ->
		{
			perOutfit.merge(outfit, 1, Integer::sum);
			return dps(outfit, phase);
		}, 4, NO_LOCKS, ANY, () -> false);

		assertFalse(perOutfit.isEmpty());
		for (int count : perOutfit.values())
		{
			assertEquals(3, count);
		}
	}

	@Test
	public void plansFourPhasesOfTwentyCandidatesQuickly()
	{
		Random random = new Random(103);
		List<Outfit> candidates = new ArrayList<>();
		for (int i = 0; i < 20; i++)
		{
			Outfit outfit = new Outfit();
			for (Slot slot : new Slot[]{Slot.WEAPON, Slot.HEAD, Slot.BODY, Slot.LEGS, Slot.SHIELD})
			{
				outfit.set(slot, gear(slot, random.nextDouble() * 5, random.nextDouble() * 5, random.nextDouble() * 5,
					random.nextDouble() * 5));
			}
			candidates.add(outfit);
		}
		double[] work = {400, 300, 200, 100};
		long start = System.nanoTime();
		FightPlan.Plan plan = FightPlans.plan(candidates, work, this::dps, 8, NO_LOCKS, ANY, () -> false);
		long millis = (System.nanoTime() - start) / 1_000_000;

		assertTrue(plan.getSlots() <= 8);
		assertEquals(plan, FightPlans.plan(candidates, work, this::dps, 8, NO_LOCKS, ANY, () -> false));
		assertTrue("took " + millis + " ms", millis < 1000);
	}

	@Test
	public void supersededSwitchIsDroppedAndFreesItsSlot()
	{
		// Phase 1 takes the wand first (best per slot), then the mage set replaces it, which leaves room for the axe.
		Gear wand = gear(Slot.WEAPON, 0, 8, 0);
		Outfit mage = outfit(gear(Slot.WEAPON, 0, 5, 0), gear(Slot.BODY, 0, 5, 0));
		Gear axe = gear(Slot.WEAPON, 0, 0, 12);
		Outfit worn = outfit(gear(Slot.WEAPON, 10, 1, 1), gear(Slot.SHIELD, 0, 0, 0));
		Map<Outfit, double[]> table = new HashMap<>();
		table.put(worn, new double[]{10, 1, 1});
		table.put(outfit(wand, worn.get(Slot.SHIELD)), new double[]{0, 8, 0});
		table.put(mage, new double[]{0, 10, 0});
		table.put(outfit(mage.getWeapon(), mage.get(Slot.BODY), worn.get(Slot.SHIELD)), new double[]{0, 10, 0});
		table.put(outfit(axe, worn.get(Slot.SHIELD)), new double[]{0, 0, 10.5});
		FightPlan.Plan plan = FightPlans.plan(Arrays.asList(worn, outfit(wand), mage, outfit(axe)), new double[]{10, 120, 150},
			(outfit, phase) -> table.getOrDefault(outfit, new double[3])[phase], 3, NO_LOCKS, ANY, () -> false);

		assertEquals(worn, plan.getWorn());
		assertFalse(plan.getCarried().contains(wand));
		assertTrue(plan.getCarried().contains(axe));
		assertEquals(3, plan.getSlots());
		assertEquals(1 + 12 + 150 / 10.5, plan.getTotal(), 1e-9);
	}

	@Test
	public void mostSecondsCanBeatMostSecondsPerSlot()
	{
		// From the worn setup: the dagger saves 10 s for one slot, the armour 30 s for five; only one fits.
		Gear weapon = gear(Slot.WEAPON);
		Outfit worn = outfit(weapon);
		Outfit dagger = outfit(gear(Slot.WEAPON));
		Outfit armour = outfit(gear(Slot.HEAD), gear(Slot.BODY), gear(Slot.LEGS), gear(Slot.HANDS), gear(Slot.FEET));
		Outfit armoured = armour.copy();
		armoured.set(Slot.WEAPON, weapon);
		Map<Outfit, double[]> table = new HashMap<>();
		table.put(worn, new double[]{10, 10});
		table.put(dagger, new double[]{20, 0});
		table.put(armoured, new double[]{0, 40});
		FightPlan.Plan plan = FightPlans.plan(Arrays.asList(worn, dagger, armour), new double[]{200, 400},
			(outfit, phase) -> table.getOrDefault(outfit, new double[2])[phase], 5, NO_LOCKS, ANY, () -> false);

		assertEquals(worn, plan.getWorn());
		assertEquals(Arrays.asList(worn, armoured), plan.getUsed());
		assertEquals(5, plan.getSlots());
		assertEquals(20 + 10, plan.getTotal(), 1e-9);
	}

	@Test
	public void spellsFromAnotherSpellbookAreNotAFreeSwitch()
	{
		Gear staff = gear(Slot.WEAPON, 1);
		Outfit standard = outfit(staff);
		standard.setSpell(spell("fire surge", "standard"));
		Outfit ancient = outfit(staff);
		ancient.setSpell(spell("ice barrage", "ancient"));
		Outfit sameBook = outfit(staff);
		sameBook.setSpell(spell("water surge", "standard"));

		assertEquals(sameBook, FightPlan.switchTo(standard, sameBook, HELD, NO_LOCKS));
		// The ancient spell is far better in the second phase, but the worn spell fixes the spellbook.
		Map<Outfit, double[]> table = new HashMap<>();
		table.put(standard, new double[]{10, 1});
		table.put(ancient, new double[]{1, 100});
		table.put(sameBook, new double[]{1, 5});
		FightPlan.Plan plan = FightPlans.plan(Arrays.asList(standard, ancient, sameBook), new double[]{100, 100},
			(outfit, phase) -> table.getOrDefault(outfit, new double[2])[phase], 8, NO_LOCKS, ANY, () -> false);
		assertEquals(Arrays.asList(standard, sameBook), plan.getUsed());
	}

	@Test
	public void theFirstSpellSwitchFixesTheSpellbook()
	{
		Gear sword = gear(Slot.WEAPON, 1);
		Gear staff = gear(Slot.WEAPON, 1);
		Outfit melee = outfit(sword);
		Outfit standard = outfit(staff);
		standard.setSpell(spell("fire surge", "standard"));
		Outfit ancient = outfit(staff);
		ancient.setSpell(spell("ice barrage", "ancient"));
		Map<Outfit, double[]> table = new HashMap<>();
		table.put(melee, new double[]{10, 1, 1});
		table.put(standard, new double[]{1, 20, 1});
		table.put(ancient, new double[]{1, 1, 50});
		FightPlan.Plan plan = FightPlans.plan(Arrays.asList(melee, standard, ancient), new double[]{100, 100, 100},
			(outfit, phase) -> table.getOrDefault(outfit, new double[3])[phase], 8, NO_LOCKS, ANY, () -> false);
		// The ancient spell saves the most, so the standard spell can't be cast in the same fight.
		assertFalse(plan.getUsed().contains(standard));
		assertTrue(plan.getUsed().contains(ancient));
		assertEquals(10 + 100 + 2, plan.getTotal(), 1e-9);
	}

	@Test
	public void cancellingDuringTheSwitchesGivesNoPlan()
	{
		Outfit melee = outfit(gear(Slot.WEAPON, 10, 1));
		Outfit ranged = outfit(gear(Slot.WEAPON, 1, 10));
		int[] asked = {0};
		// Not cancelled when each worn setup is started, only once its switches are being chosen.
		assertNull(FightPlans.plan(Arrays.asList(melee, ranged), new double[]{100, 100}, this::dps, 8, NO_LOCKS, ANY,
			() -> asked[0]++ >= 2));
	}

	@Test
	public void loadedAmmoCountsTowardTheLimits()
	{
		Gear darts = gear(Slot.AMMO, 0, 0);
		Outfit blowpipe = outfit(gear(Slot.WEAPON, 1, 10));
		blowpipe.setLoadedAmmo(darts);
		Outfit sword = outfit(gear(Slot.WEAPON, 10, 1));

		FightPlan.Plan plan = plan(1, NO_LOCKS, items -> !items.contains(darts), new double[]{100, 100}, sword, blowpipe);
		assertEquals(sword, plan.getWorn());
		assertTrue(plan.getCarried().isEmpty());
	}

	@Test
	public void cancelledPlanningGivesNoPlan()
	{
		assertNull(FightPlans.plan(Collections.singletonList(outfit(gear(Slot.WEAPON, 1))), new double[]{1}, this::dps,
			0, NO_LOCKS, ANY, () -> true));
	}

	private static com.bestgearsetupfights.data.Spell spell(String name, String spellbook)
	{
		com.bestgearsetupfights.data.Spell spell = new com.bestgearsetupfights.data.Spell();
		spell.setName(name);
		spell.setSpellbook(spellbook);
		return spell;
	}

	@Test
	public void teamWorkFollowsThePartySize()
	{
		// Shield 2,000 up to five players, then +200 each, capped at 19,600; three per kill, shared by the party.
		Fights.Target shield = new Fights.Target("Shield", "the nightmare", 3, com.bestgearsetupfights.data.Phase.STANDARD,
			EnumSet.noneOf(com.bestgearsetupfights.data.Combat.class), "shield", new double[]{2000, 200, 5, 19600}, true, 3, null, java.util.Set.of());
		assertEquals(3 * 2000, shield.work(1, 999), 1e-9);
		assertEquals(3 * 2000 / 5.0, shield.work(5, 999), 1e-9);
		assertEquals(3 * 2200 / 6.0, shield.work(6, 999), 1e-9);
		assertEquals(3 * 19600 / 100.0, shield.work(100, 999), 1e-9);
		assertEquals("below 1 counts as solo", shield.work(1, 999), shield.work(0, 999), 1e-9);
		Fights.Target own = new Fights.Target("Husk", "husk (magic)", 2, com.bestgearsetupfights.data.Phase.STANDARD,
			EnumSet.noneOf(com.bestgearsetupfights.data.Combat.class), null, null, true, 2, null, java.util.Set.of());
		assertEquals("the target's hitpoints, shared", 2 * 70 / 4.0, own.work(4, 70), 1e-9);
		assertTrue(Fights.get("the nightmare").isPartySized());
		assertFalse(Fights.get("zulrah").isPartySized());
	}

	/** A phase nothing damages doesn't stretch the time a plan dressed for the first phase may cost. */
	@Test
	public void aDeadPhaseDoesntLetAMuchSlowerDressedPlanWin()
	{
		Gear first = gear(Slot.WEAPON, 10, 0, 0);
		Gear second = gear(Slot.WEAPON, 1, 10, 0);
		Gear weak = gear(Slot.WEAPON, 1, 1, 0);
		// The first phase's weapon can't be worn going in, so no plan dressed for that phase comes of it.
		FightPlan.Plan plan = plan(1, NO_LOCKS, items -> items.contains(second) || items.contains(weak),
			new double[]{100, 1000, 10}, outfit(second), outfit(weak), outfit(first));

		assertEquals(outfit(second), plan.getWorn());
		assertEquals(10 + 100, plan.getTotal(), 1e-9);
	}

	/** Wearing either kit and switching to the other ties, and the fight starts in the first phase's. */
	@Test
	public void goesInDressedForTheFirstPhase()
	{
		Outfit melee = outfit(gear(Slot.HEAD, 10, 1), gear(Slot.WEAPON, 10, 1));
		Outfit ranged = outfit(gear(Slot.HEAD, 1, 10), gear(Slot.WEAPON, 1, 10));
		FightPlan.Plan plan = plan(2, NO_LOCKS, ANY, new double[]{10, 1000}, ranged, melee);

		assertEquals(melee, plan.getWorn());
		assertEquals(Arrays.asList(melee, ranged), plan.getUsed());
		assertEquals(0.5 + 50, plan.getTotal(), 1e-9);
	}

	/** Every slot as the first phase's, except an offhand worn going in that its two-handed weapon takes off. */
	@Test
	public void dressedAllowsAWornOffhandOnly()
	{
		Gear helm = gear(Slot.HEAD, 1);
		Gear sword = gear(Slot.WEAPON, 1);
		Gear shield = gear(Slot.SHIELD, 1);
		Gear godsword = gear(Slot.WEAPON, 1);
		godsword.setTwoHanded(true);
		Outfit twoHanded = outfit(helm, godsword);
		assertTrue(FightPlan.dressed(dressedIn(twoHanded, twoHanded)));
		assertTrue("an offhand worn going in", FightPlan.dressed(dressedIn(outfit(helm, sword, shield), twoHanded)));
		assertFalse("another weapon, no offhand", FightPlan.dressed(dressedIn(outfit(helm, sword), twoHanded)));
		assertFalse("other armour", FightPlan.dressed(dressedIn(outfit(sword, shield), twoHanded)));
		assertFalse("the first phase's offhand left off", FightPlan.dressed(dressedIn(outfit(helm, sword), outfit(helm, sword, shield))));
	}

	private static FightPlan.Plan dressedIn(Outfit worn, Outfit first)
	{
		return new FightPlan.Plan(worn, Collections.emptyList(), null, Collections.singletonList(first), new double[]{1},
			Collections.emptyList(), 100);
	}
}

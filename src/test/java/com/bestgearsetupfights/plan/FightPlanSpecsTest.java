package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.calc.SpecialAttack;
import com.bestgearsetupfights.calc.Specials;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Slot;
import java.util.*;
import java.util.function.Predicate;
import org.junit.Test;

/**
 * Special attacks in the fight planner, on a made-up fight: a setup's DPS is the sum of its items' per-phase values,
 * half as much again per landed hammer drain. A spec takes 3 seconds and always hits unless said otherwise.
 */
public class FightPlanSpecsTest
{
	private static final Set<Slot> NO_LOCKS = EnumSet.noneOf(Slot.class);
	private static final Predicate<Collection<Gear>> ANY = items -> true;

	private final Map<Integer, double[]> power = new HashMap<>();
	/** Spec weapon id to {energy, damage, accuracy, drains (1 or 0)}. */
	private final Map<Integer, double[]> specs = new LinkedHashMap<>();
	private final Map<Integer, Gear> weapons = new HashMap<>();
	/** Spec weapon id to the ammunition loaded into it. */
	private final Map<Integer, Gear> loaded = new HashMap<>();
	/** Spec weapon id to another item its switch puts on, such as an off-hand. */
	private final Map<Integer, Gear> alsoHeld = new HashMap<>();
	private double regen = 1.0 / 3;
	private int specCalls;
	private double thrallDamage;
	private double drainBonus = 0.5;
	private int players = 1;
	private List<FightPlan.Spec> team = List.of();
	private double followUp;
	private double both;
	private int hands = 1;
	private boolean guaranteed;
	private boolean worst;

	private Gear gear(Slot slot, double... perPhase)
	{
		Gear gear = new Gear();
		gear.setId(power.size() + 1);
		gear.setName("item " + gear.getId());
		gear.setSlot(slot);
		power.put(gear.getId(), perPhase);
		return gear;
	}

	private Gear specWeapon(boolean twoHanded, double energy, double damage, double accuracy, boolean drains)
	{
		Gear gear = gear(Slot.WEAPON, 0, 0, 0, 0);
		gear.setTwoHanded(twoHanded);
		specs.put(gear.getId(), new double[]{energy, damage, accuracy, drains ? 1 : 0});
		weapons.put(gear.getId(), gear);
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

	private static Outfit holding(Outfit worn, Gear weapon)
	{
		Outfit held = worn.copy();
		held.set(Slot.WEAPON, weapon);
		if (weapon.isTwoHanded())
		{
			held.set(Slot.SHIELD, null);
		}
		return held;
	}

	private final FightPlan.Model fight = new FightPlan.Model()
	{
		@Override
		public double dps(Outfit outfit, int phase, Specials drains)
		{
			double sum = 0;
			for (Slot slot : Slot.values())
			{
				sum += outfit.get(slot) == null ? 0 : power.get(outfit.get(slot).getId())[phase];
			}
			return sum * (1 + drainBonus * drains.getDragonWarhammer());
		}

		@Override
		public double[] spec(Outfit held, int phase, Specials drains)
		{
			specCalls++;
			double[] spec = specs.get(held.getWeapon().getId());
			double bonus = drains.isAny() && spec[3] == 0 ? followUp : 0;
			return new double[]{3, (spec[1] + bonus) * (spec[2] + both), spec[2], thrallDamage, both};
		}

		@Override
		public int hands()
		{
			return hands;
		}

		@Override
		public boolean worst()
		{
			return worst;
		}

		@Override
		public boolean guaranteed(Outfit held, int phase)
		{
			return guaranteed;
		}

		@Override
		public int players(int phase)
		{
			return players;
		}

		@Override
		public List<FightPlan.Spec> team()
		{
			return team;
		}

		@Override
		public List<Outfit> specs(Outfit worn)
		{
			List<Outfit> out = new ArrayList<>();
			specs.keySet().forEach(id ->
			{
				Outfit held = holding(worn, weapons.get(id));
				held.setLoadedAmmo(loaded.get(id));
				Optional.ofNullable(alsoHeld.get(id)).ifPresent(also -> held.set(also.getSlot(), also));
				out.add(held);
			});
			return out;
		}

		@Override
		public int energy(Outfit held)
		{
			return (int) specs.get(held.getWeapon().getId())[0];
		}

		@Override
		public Specials landed(Outfit held, Specials drains, double damage)
		{
			return specs.get(held.getWeapon().getId())[3] > 0
				? drains.landed(SpecialAttack.Drain.DRAGON_WARHAMMER, (int) damage) : drains;
		}

		@Override
		public double regen(Outfit outfit)
		{
			return bearer != null && bearer.equals(outfit.get(Slot.RING)) ? 2 * regen : regen;
		}
	};

	/** The ring that doubles regeneration. */
	private Gear bearer;

	/** @param bar 0 for the fight's shared health bar, -1 for several targets, else the phase's own */
	private FightPlan.Plan plan(int slots, boolean fullBar, Predicate<Collection<Gear>> allowed, double[] work, int[] bar,
		double[] cap, Outfit... candidates)
	{
		String[] bars = new String[bar.length];
		for (int i = 0; i < bar.length; i++)
		{
			bars[i] = bar[i] < 0 ? null : bar[i] == 0 ? "shared" : "own " + bar[i];
		}
		return FightPlan.plan(Arrays.asList(candidates), work, bars, cap, fight, fullBar, slots, FightPlans.unlimited(work.length),
			NO_LOCKS, allowed, () -> false, false);
	}

	/** From a full bar, each phase its own health bar, with these Max switches. */
	private FightPlan.Plan plan(int slots, int[] maxSwitches, double[] work, Outfit... candidates)
	{
		String[] bars = new String[work.length];
		Arrays.setAll(bars, i -> "own " + i);
		return FightPlan.plan(Arrays.asList(candidates), work, bars, work, fight, true, slots, maxSwitches, NO_LOCKS, ANY,
			() -> false, false);
	}

	@Test
	public void crossbowSpecSharesTheQuiveredBoltsWithTheOrdinarySwitch()
	{
		Gear bow = gear(Slot.WEAPON, 10, 0);
		Gear arrows = gear(Slot.AMMO, 0, 0);
		Gear bolts = gear(Slot.AMMO, 0, 0);
		Gear cape = gear(Slot.CAPE, 0, 0);
		Gear crossbow = gear(Slot.WEAPON, 0, 10);
		Gear special = specWeapon(false, 50, 100, 1, false);
		arrows.setName("Dragon arrow");
		bolts.setName("Dragon bolts");
		cape.setName("Dizana's quiver");
		bow.setAmmunition(List.of(arrows.getId()));
		crossbow.setAmmunition(List.of(bolts.getId()));
		special.setAmmunition(List.of(bolts.getId()));
		alsoHeld.put(special.getId(), bolts);
		Outfit start = outfit(bow, arrows, cape);
		FightPlan.Plan result = plan(2, new int[]{1, 1}, new double[]{400, 400}, start, outfit(crossbow, bolts, cape));
		assertEquals(start, result.getWorn());
		assertEquals(Set.of(crossbow, special), new HashSet<>(result.getCarried()));
		assertEquals(bolts, result.getFreeAmmo());
		assertEquals(List.of(crossbow), result.switches(1));
		assertFalse(result.getSpecs().isEmpty());

		FightPlan.Plan only = plan(1, new int[]{1}, new double[]{400}, start);
		assertEquals(List.of(special), only.getCarried());
		assertEquals(bolts, only.getFreeAmmo());
		assertFalse(only.getSpecs().isEmpty());
		FightPlanner.SpecUse use = new FightPlanner.SpecUse(only.getSpecs().get(0).getHeld(), "Spec", 0, 1, false, null);
		FightPlanner.Result boss = new FightPlanner.Result(null, null, start, only.getCarried(),
			1, List.of(), List.of(use), 100, List.of(), List.of());
		assertEquals(bolts, boss.quiverAmmo());
		FightPlanner.Result raid = new FightPlanner.Result(null, null, start, only.getCarried(),
			1, List.of(), List.of(), 100, List.of(), List.of(boss));
		assertEquals(bolts, raid.quiverAmmo());
		assertTrue(plan(1, new int[]{1}, new double[]{400}, outfit(bow, arrows)).getSpecs().isEmpty());
	}

	@Test
	public void removingUnusedEntryArrowsKeepsBoltsForASpecialOnlyCrossbow()
	{
		Gear arrows = gear(Slot.AMMO, 0);
		arrows.setName("Dragon arrow");
		arrows.setRangedStr(60);
		Gear bolts = gear(Slot.AMMO, 0);
		bolts.setName("Dragon bolts");
		bolts.setRangedStr(122);
		Gear cape = gear(Slot.CAPE, 0);
		cape.setName("Dizana's quiver");
		Gear special = specWeapon(false, 50, 100, 1, false);
		special.setAmmunition(List.of(bolts.getId()));
		alsoHeld.put(special.getId(), bolts);
		Outfit entry = outfit(gear(Slot.WEAPON, 10), arrows, cape);
		var state = new RaidPlanner.State(entry, 1);
		state.bases[0] = entry;
		state.used[0] = new Outfit[]{entry};
		var before = plan(1, new int[]{1}, new double[]{400}, entry);
		assertEquals(bolts, before.getFreeAmmo());
		var clean = state.trimAmmo(before.outfits(), true);
		assertEquals(arrows, state.initial.get(Slot.AMMO));
		assertEquals(bolts, clean.initial.get(Slot.AMMO));
		assertEquals(bolts, clean.bases[0].get(Slot.AMMO));
		assertEquals(bolts, clean.used[0][0].get(Slot.AMMO));
		var after = plan(1, new int[]{1}, new double[]{400}, clean.initial);
		assertEquals(List.of(special), after.getCarried());
		assertFalse(after.getSpecs().isEmpty());
		assertSame(clean, clean.trimAmmo(after.outfits(), false));
		assertNull(clean.trimAmmo(List.of(clean.initial), false).initial.get(Slot.AMMO));
	}

	@Test
	public void raidRoomWithNoAmmoCanSpecFromEitherLoadedStackWithOneClick()
	{
		Gear arrows = gear(Slot.AMMO, 0);
		Gear bolts = gear(Slot.AMMO, 0);
		Gear cape = gear(Slot.CAPE, 0);
		cape.setName("Dizana's quiver");
		arrows.setName("Dragon arrow");
		bolts.setName("Dragon bolts");
		Outfit entry = outfit(gear(Slot.WEAPON, 10), cape, arrows);
		Outfit base = RaidPlanner.roomBase(entry, outfit(gear(Slot.WEAPON, 10), cape));
		for (Gear stack : List.of(arrows, bolts))
		{
			Gear weapon = specWeapon(false, 50, 100, 1, false);
			weapon.setAmmunition(List.of(stack.getId()));
			alsoHeld.put(weapon.getId(), stack);
		}
		List<Outfit> held = fight.specs(base);
		Gear stored = FightPlan.pocket(entry, held);
		assertEquals(bolts, stored);
		double[] work = {400};
		FightPlan.Specs planner = new FightPlan.Specs(work, new String[]{"own"}, work, fight, true, new int[]{1});
		FightPlan.Plan room = new FightPlan.Plan(base, List.of(), RaidPlanner.freeAmmo(entry, base, stored),
			List.of(base), new double[]{40}, List.of(), 100);
		for (Outfit spec : held)
		{
			assertEquals(List.of(spec.getWeapon()), room.switches(spec));
			assertFalse(planner.allocate(room, List.of(spec)).isEmpty());
		}
		assertTrue(planner.allocate(room.withFreeAmmo(null), List.of(held.get(1))).isEmpty());
	}

	@Test
	public void aSpecWeaponSwitchCountsAgainstThePhasesMaxSwitches()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10, 10));
		Gear claws = specWeapon(false, 50, 50, 1, false);
		Outfit held = holding(worn, claws);
		double[] work = {200, 200};
		FightPlan.Plan none = plan(8, new int[]{0, 0}, work, worn);
		assertTrue("no switch where none may be made", none.getSpecs().isEmpty());
		assertTrue(none.getCarried().isEmpty());
		assertEquals(Collections.singletonList(new FightPlan.Spec(held, 1, 2, false)),
			plan(8, new int[]{0, 1}, work, worn).getSpecs());

		// With an off-hand put on too, the switch changes two items.
		Gear defender = gear(Slot.SHIELD, 0, 0);
		alsoHeld.put(claws.getId(), defender);
		assertTrue(plan(8, new int[]{1, 1}, work, worn).getSpecs().isEmpty());
		FightPlan.Plan two = plan(8, new int[]{1, 2}, work, worn);
		assertEquals(1, two.getSpecs().size());
		assertEquals(1, two.getSpecs().get(0).getPhase());
		assertEquals(defender, two.getSpecs().get(0).getHeld().get(Slot.SHIELD));
	}

	@Test
	public void theWornWeaponsOwnSpecNeedsNoSwitch()
	{
		Gear own = specWeapon(false, 50, 50, 1, false);
		power.put(own.getId(), new double[]{10, 10});
		Outfit worn = outfit(own);
		double[] work = {200, 200};
		assertEquals(Collections.singletonList(new FightPlan.Spec(worn, 0, 2, false)),
			plan(0, new int[]{0, 0}, work, worn).getSpecs());
	}

	@Test
	public void aTwoHandedSpecAndATwoHandedSwitchFitInTwoSlots()
	{
		// The shield helps the first phase, so the bow isn't worn there with one item switched in.
		Outfit worn = outfit(gear(Slot.WEAPON, 10, 1), gear(Slot.SHIELD, 5, 0));
		Gear bow = gear(Slot.WEAPON, 1, 10);
		bow.setTwoHanded(true);
		Gear maul = specWeapon(true, 50, 100, 1, false);
		double[] work = {400, 200};
		FightPlan.Plan plan = plan(2, true, ANY, work, new int[]{1, 2}, work, worn, outfit(bow));
		assertEquals(new HashSet<>(Arrays.asList(bow, maul)), new HashSet<>(plan.getCarried()));
		assertEquals("one slot per weapon", 2, plan.getSlots());
		assertFalse(plan.getSpecs().isEmpty());
	}

	@Test
	public void aDrainCarriesOverTheSharedHealthBarOnly()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10, 10, 10));
		Gear hammer = specWeapon(false, 50, 20, 1, true);
		double[] work = {100, 100, 10};
		FightPlan.Plan plan = plan(8, true, ANY, work, new int[]{0, 0, 3}, work, worn);

		Outfit held = holding(worn, hammer);
		assertEquals(Collections.singletonList(new FightPlan.Spec(held, 0, 2, true)), plan.getSpecs());
		assertEquals(Collections.singletonList(hammer), plan.getCarried());
		assertEquals(1, plan.getSlots());
		// Two specs, then 60 left at double DPS; the next form is drained too, the other target isn't.
		assertArrayEquals(new double[]{6 + 60 / 20.0, 100 / 20.0, 1}, plan.getSeconds(), 1e-9);
		assertEquals(100, plan.getEnergy(), 0);
		assertEquals(Arrays.asList(worn, worn, worn), plan.getUsed());
	}

	@Test
	public void aMissLeavesTheTargetUndrained()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10, 10));
		specWeapon(false, 100, 20, 0.5, true);
		double[] work = {100, 200};
		FightPlan.Plan plan = plan(8, true, ANY, work, new int[]{0, 0}, work, worn);

		assertEquals(1, plan.getSpecs().get(0).getUses());
		// Only the drained half of the kills have 20 damage dealt. Both start the next phase at 200.
		assertEquals(3 + 0.5 * 80 / 15 + 0.5 * 100 / 10, plan.getSeconds()[0], 1e-9);
		assertEquals(0.5 * 200 / 15 + 0.5 * 200 / 10, plan.getSeconds()[1], 1e-9);
	}

	@Test
	public void averageTheTimesOfTheHitAndMiss()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 5));
		drainBonus = 1;
		specWeapon(false, 100, 40, 0.5, true);
		double[] work = {100};
		FightPlan.Plan plan = plan(8, true, ANY, work, new int[]{1}, work, worn);
		// A hit takes 3 + 60/10 seconds. A miss takes 3 + 100/5 seconds.
		assertEquals(16, plan.getTotal(), 1e-9);
	}

	@Test
	public void thrallDamageAppliesOnBothOutcomes()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 5));
		specWeapon(false, 100, 40, 0.5, true);
		thrallDamage = 3;
		double[] work = {100};
		FightPlan.Plan plan = plan(8, true, ANY, work, new int[]{1}, work, worn);
		assertEquals(3 + 0.5 * 57 / 7.5 + 0.5 * 97 / 5, plan.getTotal(), 1e-9);
	}

	@Test
	public void twoDrainAttemptsKeepBothDamageAndMisses()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 5));
		specWeapon(false, 50, 40, 0.5, true);
		double[] work = {200};
		FightPlan.Plan plan = plan(8, true, ANY, work, new int[]{1}, work, worn);
		assertEquals(2, plan.getSpecs().get(0).getUses());
		assertEquals(6 + 0.25 * 200 / 5 + 0.5 * 160 / 7.5 + 0.25 * 120 / 10, plan.getTotal(), 1e-9);
	}

	@Test
	public void aSecondAttemptOnlyTakesTimeIfTheFirstMissesALethalHit()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 5));
		specWeapon(false, 50, 120, 0.5, false);
		double[] work = {100};
		FightPlan.Plan plan = plan(8, true, ANY, work, new int[]{1}, work, worn);
		assertEquals(2, plan.getSpecs().get(0).getUses());
		assertEquals(3 + 0.5 * 3 + 0.25 * 100 / 5, plan.getTotal(), 1e-9);
	}

	@Test
	public void independentDamageCannotSpillIntoTheNextTarget()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10));
		specWeapon(false, 100, 30, 1, false);
		thrallDamage = 3;
		FightPlan.Plan plan = plan(8, true, ANY, new double[]{120}, new int[]{-1}, new double[]{30}, worn);
		assertTrue(plan.getSpecs().isEmpty());
		assertEquals(12, plan.getTotal(), 1e-9);
	}

	@Test
	public void eachLandedSpecialIsCappedBeforeAveraging()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10));
		specWeapon(false, 100, 120, 0.5, false);
		// Each of four targets has 40 HP. A hit saves four seconds, a miss none, and the attack costs three.
		FightPlan.Plan plan = plan(8, true, ANY, new double[]{160}, new int[]{-1}, new double[]{40}, worn);
		assertTrue(plan.getSpecs().isEmpty());
		assertEquals(16, plan.getTotal(), 1e-9);
	}

	@Test
	public void severalTargetsGetNoDrain()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10));
		specWeapon(false, 50, 20, 1, true);
		double[] work = {100};
		// 3 s for 20 damage is slower than attacking, unless the drain counts.
		assertTrue(plan(8, true, ANY, work, new int[]{-1}, work, worn).getSpecs().isEmpty());
		FightPlan.Plan own = plan(8, true, ANY, work, new int[]{1}, work, worn);
		assertEquals(1, own.getSpecs().size());
		assertTrue(own.getSpecs().get(0).isDrain());
	}

	@Test
	public void oneHandGetsTheOpeningDrainAndTheOthersReset()
	{
		hands = 3;
		Outfit worn = outfit(gear(Slot.WEAPON, 10, 10));
		specWeapon(false, 100, 80, 0.5, true);
		var result = plan(1, true, ANY, new double[]{300, 100}, new int[]{-1, -1}, new double[]{100, 100}, worn);
		assertTrue(result.getSpecs().get(0).isDrain());
		assertEquals(3 + 0.5 * (20 / 15.0 + 200 / 10.0) + 0.5 * 300 / 10.0, result.getSeconds()[0], 1e-9);
		assertEquals(10, result.getSeconds()[1], 1e-9);
	}

	@Test
	public void aRoomCanEnterPartlyChargedAndRechargeBetweenFreshHands()
	{
		hands = 3;
		regen = 1;
		var worn = outfit(gear(Slot.WEAPON, 10, 10, 10));
		var hammer = holding(worn, specWeapon(false, 50, 20, 1, true));
		double[] work = {960, 900, 100};
		var planner = new FightPlan.Specs(work, new String[]{null, null, "head"}, new double[]{320, 300, 100},
			fight, true, new int[]{1, 0, 0});
		var kits = List.of(worn, worn, worn);
		var everyHand = List.of(new FightPlan.Spec(hammer, 0, 3, true));
		// Each fresh hand takes 3 + (320 - 20) / 15 = 23 seconds. Its mage hand returns another 30%.
		var rotation = planner.rotate(kits, everyHand, 50);
		assertArrayEquals(new double[]{69, 90, 10}, rotation.getSeconds(), 1e-9);
		assertEquals(69, rotation.getLeft(), 1e-9);
		// Missing the first opener leaves time for two, not three.
		assertTrue(planner.rotate(kits, everyHand, 49).getLeft() < 0);
		var available = new FightPlan.Plan(worn, List.of(), null, kits, planner.seconds(kits, List.of()), List.of(), 0);
		assertEquals(List.of(new FightPlan.Spec(hammer, 0, 2, true)), planner.allocate(available, List.of(hammer)));
		assertEquals(everyHand, planner.allocate(available.withEnergy(50), List.of(hammer)));
	}

	@Test
	public void onlyOneTeamHitIsGuaranteedAcrossBothStances()
	{
		guaranteed = true;
		players = 2;
		var worn = outfit(gear(Slot.WEAPON, 10, 10));
		var hammer = holding(worn, specWeapon(false, 50, 40, 0.5, true));
		double[] work = {300, 300};
		var planner = new FightPlan.Specs(work, new String[]{"boss", "boss"}, work, fight, true, new int[]{1, 1});
		var seconds = planner.seconds(List.of(worn, worn), List.of(new FightPlan.Spec(hammer, 0, 1, true),
			new FightPlan.Spec(hammer, 1, 1, true)));
		// First round has one guaranteed hit and one roll. Both players roll normally in round two.
		assertEquals(3 + 0.5 * 280 / 15 + 0.5 * 260 / 20, seconds[0], 1e-9);
		double second = 3;
		for (int first : new int[]{1, 2})
			second += 0.5 * (0.25 * 300 / (10 + 5 * first) + 0.5 * 280 / (15 + 5 * first)
				+ 0.25 * 260 / (20 + 5 * first));
		assertEquals(second, seconds[1], 1e-9);
	}

	@Test
	public void worstCaseKeepsTheOneGuaranteedHammerAcrossTheTeam()
	{
		guaranteed = worst = true;
		players = 2;
		var worn = outfit(gear(Slot.WEAPON, 10));
		var hammer = holding(worn, specWeapon(false, 50, 40, 0.5, true));
		double[] work = {300};
		var planner = new FightPlan.Specs(work, new String[]{"boss"}, work, fight, true, new int[]{1});
		var seconds = planner.seconds(List.of(worn), List.of(new FightPlan.Spec(hammer, 0, 2, true)));
		assertEquals(6 + (300 - 20) / 15.0, seconds[0], 1e-9);
	}

	@Test
	public void ignoringDrainsStillSharesTektonsGuaranteedHit()
	{
		guaranteed = true;
		players = 2;
		var worn = outfit(gear(Slot.WEAPON, 10));
		var hammer = holding(worn, specWeapon(false, 50, 40, 0.5, true));
		double[] work = {300};
		var planner = new FightPlan.Specs(work, new String[]{"boss"}, work, fight, true, new int[]{1});
		var seconds = planner.seconds(List.of(worn), List.of(new FightPlan.Spec(hammer, 0, 1, false)));
		// One guaranteed 40 and one expected 20 deal 30 per player, with no Defence reduction.
		assertEquals(3 + (300 - 30) / 10.0, seconds[0], 1e-9);
	}

	@Test
	public void assignedOpenersCarryOnlyTheirDrainsThroughTheSharedBar()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10, 10, 10));
		team = List.of(new FightPlan.Spec(outfit(specWeapon(true, 50, 100, 0.5, true)), 0, 2, true));
		double[] work = {300, 300, 300};
		var planner = new FightPlan.Specs(work, new String[]{"a", "a", "b"}, work, fight, true, new int[3]);
		// Zero, one and two independent teammate hits. No personal attack delay or credit for their damage.
		double expected = 0.25 * 300 / 10 + 0.5 * 300 / 15 + 0.25 * 300 / 20;
		assertArrayEquals(new double[]{expected, expected, 30},
			planner.seconds(Collections.nCopies(3, worn), List.of()), 1e-9);
	}

	@Test
	public void teammatesRollDrainsIndependentlyAndShareOnlyTheDamage()
	{
		players = 2;
		Outfit worn = outfit(gear(Slot.WEAPON, 10));
		specWeapon(false, 100, 40, 0.5, true);
		double[] work = {300};
		var result = plan(8, true, ANY, work, new int[]{1}, work, worn);
		// One round of attacks. Zero, one and two hits leave 300, 280 and 260 per player.
		assertEquals(3 + 0.25 * 300 / 10 + 0.5 * 280 / 15 + 0.25 * 260 / 20, result.getTotal(), 1e-9);
		assertEquals(1, result.getSpecs().get(0).getUses());
	}

	@Test
	public void teammatesCanEachDrainTwiceWithOneAttack()
	{
		players = 2;
		both = 0.375;
		Outfit worn = outfit(gear(Slot.WEAPON, 10));
		specWeapon(false, 100, 40, 0.75, true);
		double[] work = {300};
		var result = plan(8, true, ANY, work, new int[]{1}, work, worn);
		// Per player, 2/8 miss both, 3/8 land one, 3/8 land both. Each hit takes 20 off our share.
		int[] ways = {4, 12, 21, 18, 9};
		double expected = 3;
		for (int hits = 0; hits < ways.length; hits++)
		{
			expected += ways[hits] / 64.0 * (300 - 20 * hits) / (10 + 5 * hits);
		}
		assertEquals(expected, result.getTotal(), 1e-9);
		assertEquals(1, result.getSpecs().get(0).getUses());
	}

	@Test
	public void teamDrainPrecedesDamageEvenWhenDamageWeaponIsListedFirst()
	{
		players = 4;
		followUp = 60;
		Outfit worn = outfit(gear(Slot.WEAPON, 10));
		Gear claws = specWeapon(false, 50, 120, 1, false);
		Gear hammer = specWeapon(false, 50, 20, 1, true);
		double[] work = {350};
		var result = plan(2, true, ANY, work, new int[]{1}, work, worn);
		assertEquals(List.of(new FightPlan.Spec(holding(worn, hammer), 0, 1, true),
			new FightPlan.Spec(holding(worn, claws), 0, 1, false)), result.getSpecs());
		// Four landed drains triple DPS. Damage, energy and attack time are counted once per player.
		assertEquals(6 + (350 - 20 - 180) / 30.0, result.getTotal(), 1e-9);
	}

	@Test
	public void onlyDamageSpecsCanSpendEnergyRegeneratedDuringTheTarget()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10));
		Gear claws = specWeapon(false, 50, 50, 1, false);
		double[] work = {1600};
		// Three uses leave 154 seconds of combat, enough to start the last attack at 150.
		assertEquals(3, plan(1, true, ANY, work, new int[]{1}, work, worn).getSpecs().get(0).getUses());
		specs.get(claws.getId())[3] = 1;
		drainBonus = 0;
		assertEquals(2, plan(1, true, ANY, work, new int[]{1}, work, worn).getSpecs().get(0).getUses());
	}

	@Test
	public void energyIsPaidInPhaseOrderAndRegenerates()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10, 10));
		Gear claws = specWeapon(false, 50, 50, 1, false);
		Outfit held = holding(worn, claws);
		double[] work = {200, 200};
		int[] bar = {1, 2};
		// Each use saves 2 s. A full bar pays two; the first phase's 16 s with them regenerate under 6%.
		assertEquals(Collections.singletonList(new FightPlan.Spec(held, 0, 2, false)),
			plan(8, true, ANY, work, bar, work, worn).getSpecs());
		// A third attack must start by 31 seconds (16 + 18 minus its own 3 seconds).
		regen = 1.6;
		assertEquals(Collections.singletonList(new FightPlan.Spec(held, 0, 2, false)),
			plan(8, true, ANY, work, bar, work, worn).getSpecs());
		// At 2% per second a third use becomes available during the second phase.
		regen = 2;
		FightPlan.Plan plan = plan(8, true, ANY, work, bar, work, worn);
		assertEquals(Arrays.asList(new FightPlan.Spec(held, 0, 2, false), new FightPlan.Spec(held, 1, 1, false)),
			plan.getSpecs());
		assertEquals(40 - 3 * 2, plan.getTotal(), 1e-9);
	}

	@Test
	public void regenerationHasOnlyWhatOneFightRegenerates()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10, 10));
		Gear claws = specWeapon(false, 50, 50, 1, false);
		double[] work = {300, 300};
		int[] bar = {1, 2};
		// 60 s at a third of a percent: 20%, never enough for a 50% special.
		FightPlan.Plan plan = plan(8, false, ANY, work, bar, work, worn);
		assertTrue(plan.getSpecs().isEmpty());
		assertEquals(20, plan.getEnergy(), 1e-9);
		// 40% is still short: the energy isn't regenerated a second time while the phases pass.
		regen = 2.0 / 3;
		plan = plan(8, false, ANY, work, bar, work, worn);
		assertEquals(40, plan.getEnergy(), 1e-9);
		assertTrue(plan.getSpecs().isEmpty());
		// 90% pays one use and no more, wherever it is used.
		regen = 1.5;
		plan = plan(8, false, ANY, work, bar, work, worn);
		assertEquals(90, plan.getEnergy(), 1e-9);
		assertEquals(Collections.singletonList(new FightPlan.Spec(holding(worn, claws), 0, 1, false)), plan.getSpecs());
	}

	@Test
	public void aPhaseNothingDamagesRegeneratesNoEnergy()
	{
		// Nothing damages the second phase: its placeholder time is no fight time.
		Outfit worn = outfit(gear(Slot.WEAPON, 10, 0, 10));
		specWeapon(false, 50, 50, 1, false);
		double[] work = {300, 300, 300};
		int[] bar = {1, 2, 3};
		FightPlan.Plan plan = plan(8, false, ANY, work, bar, work, worn);
		assertEquals(20, plan.getEnergy(), 1e-9);
		assertTrue(plan.getSpecs().isEmpty());
		assertTrue(Double.isInfinite(plan.getSeconds()[1]));
		// From a full bar, two uses and no more after the phase that never ends.
		assertEquals(2, plan(8, true, ANY, work, bar, work, worn).getSpecs().stream().mapToInt(FightPlan.Spec::getUses).sum());
	}

	@Test
	public void eachPhaseRegeneratesAtItsOwnSetupsRate()
	{
		// The second phase's switch wears the ring that doubles regeneration: 20 s at 1% and 20 s at 2%.
		Outfit melee = outfit(gear(Slot.WEAPON, 10, 1), gear(Slot.RING, 5, 0));
		bearer = gear(Slot.RING, 0, 5);
		Outfit ringed = outfit(gear(Slot.WEAPON, 1, 10), bearer);
		regen = 1;
		double[] work = {300, 300};
		FightPlan.Plan plan = plan(8, false, ANY, work, new int[]{1, 2}, work, melee, ringed);
		assertEquals(melee, plan.getWorn());
		assertEquals(Arrays.asList(melee, ringed), plan.getUsed());
		assertEquals(60, plan.getEnergy(), 1e-9);
	}

	@Test
	public void aSpecWeaponCompetesWithSwitchesForSlots()
	{
		Outfit melee = outfit(gear(Slot.WEAPON, 10, 1));
		Gear bow = gear(Slot.WEAPON, 1, 10);
		Gear claws = specWeapon(false, 50, 50, 1, false);
		double[] work = {200, 200};
		int[] bar = {1, 2};
		FightPlan.Plan one = plan(1, true, ANY, work, bar, work, melee, outfit(bow));
		assertEquals("the switch saves far more", Collections.singletonList(bow), one.getCarried());
		assertTrue(one.getSpecs().isEmpty());

		FightPlan.Plan two = plan(2, true, ANY, work, bar, work, melee, outfit(bow));
		assertEquals(new HashSet<>(Arrays.asList(bow, claws)), new HashSet<>(two.getCarried()));
		assertEquals(2, two.getSlots());
		assertEquals(2, two.getSpecs().stream().mapToInt(FightPlan.Spec::getUses).sum());
		assertEquals(40 - 2 * 2, two.getTotal(), 1e-9);
	}

	@Test
	public void theWornWeaponsSpecNeedsNoSlotAndATwoHanderNeedsOne()
	{
		Gear own = specWeapon(false, 50, 50, 1, false);
		power.put(own.getId(), new double[]{10});
		Gear shield = gear(Slot.SHIELD, 0);
		Outfit worn = outfit(own, shield);
		double[] work = {200};
		FightPlan.Plan plan = plan(0, true, ANY, work, new int[]{1}, work, worn);
		assertEquals(Collections.singletonList(new FightPlan.Spec(worn, 0, 2, false)), plan.getSpecs());
		assertTrue(plan.getCarried().isEmpty());
		assertEquals(0, plan.getSlots());

		specs.clear();
		Gear maul = specWeapon(true, 50, 50, 1, false);
		assertTrue(plan(0, true, ANY, work, new int[]{1}, work, worn).getSpecs().isEmpty());
		FightPlan.Plan carried = plan(1, true, ANY, work, new int[]{1}, work, worn);
		assertEquals(Collections.singletonList(maul), carried.getCarried());
		assertEquals(1, carried.getSlots());
		assertNull(carried.getSpecs().get(0).getHeld().get(Slot.SHIELD));
	}

	@Test
	public void loadedAmmunitionIsLimitedButNeedsNoSlot()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10));
		Gear blowpipe = specWeapon(false, 50, 50, 1, false);
		Gear darts = gear(Slot.AMMO, 0);
		loaded.put(blowpipe.getId(), darts);
		double[] work = {200};
		FightPlan.Plan plan = plan(1, true, ANY, work, new int[]{1}, work, worn);
		assertEquals(Collections.singletonList(blowpipe), plan.getCarried());
		assertEquals(1, plan.getSlots());
		assertEquals(darts, plan.getSpecs().get(0).getHeld().getLoadedAmmo());
		assertTrue(plan(1, true, items -> !items.contains(darts), work, new int[]{1}, work, worn).getSpecs().isEmpty());
	}

	@Test
	public void aSpecWeaponThatMayNotBeTakenIsLeftOut()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10));
		Gear claws = specWeapon(false, 50, 50, 1, false);
		double[] work = {200};
		FightPlan.Plan plan = plan(8, true, items -> !items.contains(claws), work, new int[]{1}, work, worn);
		assertTrue(plan.getSpecs().isEmpty());
		assertTrue(plan.getCarried().isEmpty());
		assertEquals(20, plan.getTotal(), 1e-9);
	}

	@Test
	public void aSpecDealsNoMoreThanOneTargetsWork()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10));
		specWeapon(false, 50, 50, 1, false);
		double[] work = {100};
		// Ten targets of 10: a 50-damage special kills one, 3 s for 1 s of attacks.
		assertTrue(plan(8, true, ANY, work, new int[]{-1}, new double[]{10}, worn).getSpecs().isEmpty());
		assertEquals(2 * 3, plan(8, true, ANY, work, new int[]{-1}, work, worn).getTotal(), 1e-9);
	}

	@Test
	public void atMostTwoSpecWeaponsAreCarried()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10, 10, 10));
		// Each is worth one use: a hammer on the long first form, and two that hit hard.
		Gear hammer = specWeapon(false, 50, 0, 1, true);
		Gear claws = specWeapon(false, 25, 60, 1, false);
		specWeapon(false, 25, 59, 1, false);
		double[] work = {2000, 100, 100};
		FightPlan.Plan plan = plan(8, true, ANY, work, new int[]{0, 2, 3}, work, worn);
		assertEquals(new HashSet<>(Arrays.asList(hammer, claws)), new HashSet<>(plan.getCarried()));
		assertEquals(2, plan.getSpecs().stream().map(FightPlan.Spec::getHeld).distinct().count());
	}

	@Test
	public void plansAreRepeatableAndEachNumberIsAskedOnce()
	{
		Outfit worn = outfit(gear(Slot.WEAPON, 10, 10, 10));
		specWeapon(false, 50, 20, 0.7, true);
		specWeapon(false, 25, 40, 1, false);
		double[] work = {300, 200, 100};
		int[] bar = {0, 0, 0};
		FightPlan.Plan plan = plan(8, true, ANY, work, bar, work, worn);
		int calls = specCalls;
		assertFalse(plan.getSpecs().isEmpty());
		assertEquals(plan, plan(8, true, ANY, work, bar, work, worn));
		// Two weapons, three phases and at most three sets of landed drains.
		assertTrue("spec numbers asked " + calls + " times", calls <= 2 * 3 * 3);
	}

	@Test
	public void withoutSpecWeaponsThePlanIsTheSwitchPlan()
	{
		Outfit melee = outfit(gear(Slot.WEAPON, 10, 1));
		Gear bow = gear(Slot.WEAPON, 1, 10);
		FightPlan.Plan plan = plan(1, true, ANY, new double[]{100, 100}, new int[]{1, 2}, new double[]{100, 100}, melee,
			outfit(bow));
		assertTrue(plan.getSpecs().isEmpty());
		assertEquals(Collections.singletonList(bow), plan.getCarried());
		assertEquals(20, plan.getTotal(), 1e-9);
	}
}

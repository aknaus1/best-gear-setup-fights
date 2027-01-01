package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;
import net.runelite.api.gameval.ItemID;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * Spec weapons no target's own search planned: the Kalphite Queen searched without the dragon warhammer and with the
 * searches' special attacks dropped, then planned by engines that may use it, so only the planner's own enumeration of
 * spec weapons can bring it.
 */
public class SpecWeaponsTest
{
	private static final int HAMMER = 13576;
	private static final int WHIP = 4151;
	/** Every item's price: the bundled data carries none. */
	private static final long PRICE = 10_000_000;
	/** Whip, dragon defender, fighter torso, rune crossbow, runite bolts, black d'hide body. */
	private static final Set<Integer> GEAR = new HashSet<>(Arrays.asList(WHIP, 12954, 10551, 9185, 9144, 2503));
	private static final Limits LIMITS = Limits.builder().mode(SearchMode.OWNED_ONLY).spellbooks(Collections.emptySet())
		.killSpecials(true).build();
	private static Game data;
	private static Fights.Fight queen;
	private static final List<Context> CONTEXTS = new ArrayList<>();
	/** Each target's setups, searched without the hammer, and without their special attacks. */
	private static final List<Map<Combat, List<Setup>>> SETUPS = new ArrayList<>();

	@BeforeClass
	public static void search() throws Exception
	{
		data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		queen = Fights.get("kalphite queen");
		for (Fights.Target target : queen.getGroups().get(0).getTargets())
		{
			Monster monster = Monsters.get(RuneLiteAPI.GSON).monster(target.getMonster());
			monster.setPhase(target.getPhase());
			Context ctx = TestFactories.combatContext(monster, Levels.maxed(), false, true, null);
			Optimizer optimizer = Optimizers.of(data, ctx, LIMITS, GEAR::contains, Gear::getPrice);
			Map<Combat, List<Setup>> setups = new EnumMap<>(Combat.class);
			for (Combat cls : Combat.values())
			{
				setups.put(cls, optimizer.optimize(cls, () -> false, done -> { }).stream()
					.map(s -> new Setup(s.getCombatClass(), s.getLoadout(), s.getDps(), s.getBuyCost(), s.getUnpricedItems(),
						s.getFilledSlots(), s.getSupportSpells(), null, s.getThrall()))
					.collect(Collectors.toList()));
			}
			CONTEXTS.add(ctx);
			SETUPS.add(setups);
		}
	}

	/** The fight planned from those searches, with engines made for these limits and owned items. */
	private static FightPlanner.Result plan(Limits limits, IntPredicate owned, int maxSwitches)
	{
		List<FightPlanner.Searched> searched = new ArrayList<>();
		for (int i = 0; i < SETUPS.size(); i++)
		{
			Optimizer optimizer = Optimizers.of(data, CONTEXTS.get(i), limits, owned, item -> PRICE);
			searched.add(new FightPlanner.Searched(new EngineAccess(data, CONTEXTS.get(i), limits, optimizer), SETUPS.get(i), Collections.emptyMap(), true));
		}
		assertTrue(FightPlanner.specials(searched).isEmpty());
		return FightPlanner.plan(FightPlanner.Request.builder().fight(queen).targets(searched).limits(limits)
			.maxSwitches(maxSwitches).build(), () -> false);
	}

	private static List<Integer> specWeapons(FightPlanner.Result result)
	{
		return result.getSpecs().stream().map(spec -> spec.getHeld().getWeapon().getId()).collect(Collectors.toList());
	}

	private static boolean ownedWithHammer(int id)
	{
		return id == HAMMER || GEAR.contains(id);
	}

	@Test
	public void tektonGuaranteesOnlyTheHammerAndMaul() throws Exception
	{
		var cox = Fights.get("chambers of xeric");
		var targets = cox.getGroups().get(LayoutTest.room(cox, "Tekton")).getTargets();
		var engines = new ArrayList<FightPlanner.Searched>();
		var weapons = Set.of(HAMMER, 21003, 11804);
		for (var target : targets)
		{
			var monster = Monsters.get(RuneLiteAPI.GSON).monster(target.getMonster());
			var ctx = TestFactories.combatContext(monster, Levels.maxed(), false, true, null);
			var optimizer = Optimizers.of(data, ctx, LIMITS, weapons::contains, item -> PRICE);
			engines.add(new FightPlanner.Searched(new EngineAccess(data, ctx, LIMITS, optimizer), Map.of(), Map.of(), false));
		}
		var model = new FightPlanner.EngineModel(targets, engines, null, LIMITS, List.of(), () -> false);
		var found = new HashSet<Integer>();
		for (var held : model.specs(new Outfit()))
		{
			int id = held.getWeapon().getId();
			found.add(id);
			assertEquals(id != 11804, model.guaranteed(held, 0));
			assertEquals(id != 11804, model.guaranteed(held, 1));
			var after = Specials.NONE.withDragonWarhammer(1);
			var target = engines.get(0).getEngine().getMonster();
			int def = after.apply(target).getDefenceLevel();
			assertEquals(def - (id == 11804 ? 10 : def / 20), model.missed(held, 0, after, 1).apply(target).getDefenceLevel());
		}
		assertEquals(weapons, found);
		var choices = FightChoices.NONE.setting("Custom team", 1).setting("Mauls", 1).setting("Hammers", 1).setting("BGS", 2);
		var all = new ArrayList<>(engines);
		int total = cox.getGroups().stream().mapToInt(g -> g.getTargets().size()).sum();
		while (all.size() < total)
			all.add(null);
		var custom = new FightPlanner.Prepared(FightPlanner.Request.builder().fight(cox).targets(all).limits(LIMITS)
			.choices(choices).party(4).build(), 0, () -> false).model;
		assertEquals(1, custom.players(0));
		assertEquals(Specials.builder().elderMaul(1).dragonWarhammer(1).bandosGodswordDamage(30).build(), custom.team(0));
		assertEquals(Specials.NONE, custom.team(1));
	}

	@Test
	public void chargedRalosRollsTheSecondThrowAgainstLoweredDefence() throws Exception
	{
		Monster moia = Monsters.get(RuneLiteAPI.GSON).monster("moia");
		Context ctx = TestFactories.combatContext(moia, Levels.maxed(), false, true, null);
		int ralos = ItemID.TONALZTICS_OF_RALOS_CHARGED;
		Optimizer optimizer = Optimizers.of(data, ctx, LIMITS, id -> id == ralos, item -> PRICE);
		EngineAccess engine = new EngineAccess(data, ctx, LIMITS, optimizer);
		Outfit held = engine.specOutfits(new Outfit(), Combat.RANGED, () -> false).stream()
			.filter(o -> o.getWeapon().getId() == ralos).findFirst().orElseThrow();
		assertEquals(SpecialAttack.Drain.TONALZTICS, engine.special(held).getDrain());
		double first = engine.specStats(held).getAccuracy();
		double[] hit = engine.spec(held, Specials.NONE);
		double[] after = engine.spec(held, Specials.NONE.withTonalztics(1));
		double second = 1 - Math.sqrt(1 - after[2]);
		assertTrue(second > first);
		assertEquals(1 - Math.pow(1 - first, 2), hit[2], 1e-9);
		assertEquals(first * second, hit[4], 1e-9);
		assertEquals(117, Specials.NONE.withTonalztics(2).apply(moia).getDefenceLevel());
		assertArrayEquals(engine.spec(held, Specials.NONE.withTonalztics(2)),
			engine.spec(held, Specials.NONE.withTonalztics(3)), 1e-9);

		// The damage engine rolls again on the current target, including earlier Magic drains.
		Specials seercull = Specials.NONE.withSeercullDamage(160);
		Context reduced = TestFactories.combatContext(seercull.apply(moia), Levels.maxed(), false, true, null);
		EngineAccess prior = new EngineAccess(data, reduced, LIMITS,
			Optimizers.of(data, reduced, LIMITS, id -> id == ralos, item -> PRICE));
		assertArrayEquals(prior.spec(held, Specials.NONE), engine.spec(held, seercull), 1e-9);
		assertTrue(engine.spec(held, seercull)[4] < hit[4]);
	}

	@Test
	public void anOwnedSpecWeaponNoSearchPlannedIsPlanned()
	{
		FightPlanner.Result result = plan(LIMITS, SpecWeaponsTest::ownedWithHammer, FightPlanner.DEFAULT_MAX_SWITCHES);

		assertTrue(specWeapons(result).toString(), specWeapons(result).contains(HAMMER));
		assertTrue(result.getCarried().stream().anyMatch(item -> item.getId() == HAMMER));
		assertTrue(result.getSlots() <= FightPlanner.DEFAULT_SWITCH_SLOTS);
		assertTrue(result.getSpecs().stream().anyMatch(spec -> spec.getSpecial().equals("Dragon warhammer")));
	}

	@Test
	public void anExcludedSpecWeaponIsNot()
	{
		Limits excluded = LIMITS.toBuilder().excluded(Collections.singleton(HAMMER)).build();
		assertFalse(specWeapons(plan(excluded, SpecWeaponsTest::ownedWithHammer, FightPlanner.DEFAULT_MAX_SWITCHES))
			.contains(HAMMER));
	}

	@Test
	public void anUnownedSpecWeaponIsNotInMyItems()
	{
		assertFalse(specWeapons(plan(LIMITS, GEAR::contains, FightPlanner.DEFAULT_MAX_SWITCHES)).contains(HAMMER));
	}

	@Test
	public void unownedSpecWeaponsAreBoughtOnlyWithinTheBudget()
	{
		Limits budget = LIMITS.toBuilder().mode(SearchMode.BUDGET).budget(100_000_000).build();
		FightPlanner.Result rich = plan(budget, GEAR::contains, FightPlanner.DEFAULT_MAX_SWITCHES);
		assertTrue(specWeapons(rich).stream().anyMatch(id -> !GEAR.contains(id)));
		assertTrue(rich.getCarried().stream().filter(item -> !GEAR.contains(item.getId())).count() * PRICE
			<= budget.getBudget());

		Limits poor = budget.toBuilder().budget(1).build();
		assertTrue(GEAR.containsAll(specWeapons(plan(poor, GEAR::contains, FightPlanner.DEFAULT_MAX_SWITCHES))));
	}

	@Test
	public void aLockedWeaponSlotSwitchesToNoSpecWeapon()
	{
		Limits locked = LIMITS.toBuilder().locks(Collections.singletonMap(Slot.WEAPON, Lock.item(WHIP))).build();
		FightPlanner.Result result = plan(locked, SpecWeaponsTest::ownedWithHammer, FightPlanner.DEFAULT_MAX_SWITCHES);

		result.getSpecs().forEach(spec -> assertEquals(result.getWorn().getWeapon(), spec.getHeld().getWeapon()));
		assertFalse(specWeapons(result).contains(HAMMER));
	}

	@Test
	public void noMaxSwitchesPlansNoSpecWeaponSwitch()
	{
		FightPlanner.Result result = plan(LIMITS, SpecWeaponsTest::ownedWithHammer, 0);

		result.getSpecs().forEach(spec -> assertEquals(result.getWorn().getWeapon(), spec.getHeld().getWeapon()));
		assertFalse(specWeapons(result).contains(HAMMER));
	}

	/** The spec weapons offered for a worn setup don't depend on which setups were asked about before it. */
	@Test
	public void specWeaponsDontDependOnAskOrder()
	{
		Set<Integer> owned = new HashSet<>(GEAR);
		owned.add(HAMMER);
		Outfit plain = new Outfit();
		plain.set(Slot.WEAPON, item(Slot.WEAPON, WHIP));
		Outfit armoured = plain.copy();
		armoured.set(Slot.BODY, item(Slot.BODY, 10551));
		armoured.set(Slot.SHIELD, item(Slot.SHIELD, 12954));
		List<List<Gear>> forwards = new ArrayList<>();
		List<List<Gear>> backwards = new ArrayList<>();
		EngineAccess first = engine(owned);
		EngineAccess second = engine(owned);
		forwards.add(weapons(first.specOutfits(plain, Combat.MELEE, () -> false)));
		forwards.add(weapons(first.specOutfits(armoured, Combat.MELEE, () -> false)));
		backwards.add(0, weapons(second.specOutfits(armoured, Combat.MELEE, () -> false)));
		backwards.add(0, weapons(second.specOutfits(plain, Combat.MELEE, () -> false)));

		assertEquals(forwards, backwards);
		assertTrue(forwards.get(0).contains(item(Slot.WEAPON, HAMMER)));
	}

	private static EngineAccess engine(Set<Integer> owned)
	{
		Optimizer optimizer = Optimizers.of(data, CONTEXTS.get(0), LIMITS, owned::contains, item -> PRICE);
		return new EngineAccess(data, CONTEXTS.get(0), LIMITS, optimizer);
	}

	private static Gear item(Slot slot, int id)
	{
		return data.getItems(slot).stream().filter(item -> item.getId() == id).findFirst().get();
	}

	private static List<Gear> weapons(List<Outfit> held)
	{
		return held.stream().map(Outfit::getWeapon).collect(Collectors.toList());
	}
}

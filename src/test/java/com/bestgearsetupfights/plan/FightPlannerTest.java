package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import java.util.*;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * A whole plan from the real engine, the way the plugin drives it: search each target of a fight per
 * combat class with a few owned items, then plan the fight.
 */
public class FightPlannerTest
{
	/** Whip, dragon defender, rune crossbow, runite bolts, dragon warhammer, fighter torso, black d'hide body. */
	private static final Set<Integer> OWNED = new HashSet<>(Arrays.asList(4151, 12954, 9185, 9144, 13576, 10551, 2503));
	private static final Limits LIMITS = Limits.builder().mode(SearchMode.OWNED_ONLY).spellbooks(Collections.emptySet())
		.killSpecials(true).build();
	private static Game data;
	private static Fights.Fight queen;
	private static List<FightPlanner.Searched> searched;

	@BeforeClass
	public static void search() throws Exception
	{
		data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		queen = Fights.get("kalphite queen");
		searched = search(queen, LIMITS, OWNED);
	}

	private static List<FightPlanner.Searched> search(Fights.Fight fight, Limits limits, Set<Integer> owned) throws Exception
	{
		List<FightPlanner.Searched> targets = new ArrayList<>();
		for (Fights.Target target : fight.getGroups().get(0).getTargets())
		{
			Monster monster = Monsters.get(RuneLiteAPI.GSON).monster(target.getMonster());
			monster.setPhase(target.getPhase());
			Context ctx = TestFactories.combatContext(monster, Levels.maxed(), false, true, null);
			Optimizer optimizer = Optimizers.of(data, ctx, limits, owned::contains, Gear::getPrice);
			Map<Combat, List<Setup>> setups = new EnumMap<>(Combat.class);
			for (Combat cls : Combat.values())
			{
				setups.put(cls, optimizer.optimize(cls, () -> false, done -> { }));
			}
			targets.add(new FightPlanner.Searched(new EngineAccess(data, ctx, limits, optimizer), setups, Collections.emptyMap(), true));
		}
		return targets;
	}

	private static FightPlanner.Request.RequestBuilder request()
	{
		return FightPlanner.Request.builder().fight(queen).targets(searched).limits(LIMITS);
	}

	@Test
	public void zulrahCanSpendAFullBarOnZoryasTome() throws Exception
	{
		int tome = 34725;
		Fights.Fight zulrah = Fights.get("zulrah");
		Limits limits = LIMITS.toBuilder().specEnergy(SpecEnergy.FULL_BAR).build();
		// Charged tome, rune crossbow and runite bolts. No competing special attacks.
		List<FightPlanner.Searched> targets = search(zulrah, limits, Set.of(tome, 9185, 9144));
		FightPlanner.Result result = FightPlanner.plan(FightPlanner.Request.builder().fight(zulrah)
			.targets(targets).limits(limits).build(), () -> false);

		assertTrue(result.getSpecs().stream().filter(spec -> spec.getHeld().getWeapon().getId() == tome)
			.mapToInt(FightPlanner.SpecUse::getUses).sum() >= 2);
	}

	@Test
	public void sharedStacksArePricedOnceAcrossSlotsAndPhases()
	{
		Gear dart = data.getItem(Slot.WEAPON, 11230);
		Gear loaded = data.getItem(Slot.AMMO, 11230);
		Gear bolts = data.getItem(Slot.AMMO, 9144);
		assertEquals(120_000L, FightPlanner.purchaseCost(List.of(dart, loaded, bolts, bolts),
			item -> item.getId() == 11230 ? 20_000L : 100_000L));
	}

	@Test
	public void preventMeleeAppliesToAttacksAndSpecials()
	{
		FightPlanner.Result result = FightPlanner.plan(request().choices(FightChoices.NONE.withPreventMelee(0, true)).build(), () -> false);
		assertEquals(Combat.RANGED, result.getRows().get(0).getStyle());
		assertTrue(result.getSpecs().stream().noneMatch(spec -> spec.getRow() == 0
			&& EngineAccess.classOf(spec.getHeld()) == Combat.MELEE));
		assertTrue(queen.getGroups().get(0).getTargets().get(0).allows(Combat.MELEE));
	}

	@Test
	public void plansTheWholeFight()
	{
		FightPlanner.Result result = FightPlanner.plan(request().build(), () -> false);

		assertNotNull(result.getWorn());
		assertEquals(Arrays.asList("Crawling", "Airborne"), Arrays.asList(result.getRows().get(0).getLabel(),
			result.getRows().get(1).getLabel()));
		assertTrue(result.getSlots() <= FightPlanner.DEFAULT_SWITCH_SLOTS);
		assertEquals("the limit planned within, shown with the plan", FightPlanner.DEFAULT_SWITCH_SLOTS, result.getSlotLimit());
		for (FightPlanner.Row row : result.getRows())
		{
			assertTrue(row.getLabel(), Double.isFinite(row.getSeconds()) && row.getSeconds() > 0);
			assertTrue(row.getSwitchedIn().size() <= row.getMaxSwitches());
			assertNotNull(row.getStyle());
			assertTrue(OWNED.containsAll(itemIds(row.getOutfit())));
		}
		assertEquals(result.getRows().get(0).getSeconds() + result.getRows().get(1).getSeconds(), result.getTotalSeconds(), 1e-9);
		assertTrue(result.getNotes().toString(), result.getNotes().isEmpty());
		result.getSpecs().forEach(spec -> assertNotNull(spec.getSpecial()));
	}

	@Test
	public void aStylePickIsHonouredOrExplained()
	{
		FightChoices picks = FightChoices.NONE.withStyle(0, Style.Type.RANGED).withStyle(1, Style.Type.MAGIC);
		FightPlanner.Result result = FightPlanner.plan(request().choices(picks).build(), () -> false);

		assertEquals(Style.Type.RANGED, result.getRows().get(0).getPicked());
		assertEquals(Combat.RANGED, result.getRows().get(0).getStyle());
		assertNull("no magic gear is owned", result.getRows().get(1).getPicked());
		assertEquals(Collections.singletonList("Airborne: no Magic setup was found, so it is planned on Auto."),
			result.getNotes());
	}

	@Test
	public void zeroMaxSwitchesWearsOneSetupThroughout()
	{
		FightPlanner.Result result = FightPlanner.plan(request().maxSwitches(0).build(), () -> false);

		result.getRows().forEach(row -> assertTrue(row.getSwitchedIn().isEmpty()));
		assertEquals(itemIds(result.getWorn()), itemIds(result.getRows().get(1).getOutfit()));
	}

	@Test
	public void specWeaponsComeFromEveryTargetsSearchEvenForASharedSetup()
	{
		// Both targets found the same setup, each with its own spec weapon; candidates keep the setup once.
		Outfit loadout = new Outfit();
		loadout.set(Slot.WEAPON, data.getItems(Slot.WEAPON).get(0));
		SpecialPlan claws = special(data.getItems(Slot.WEAPON).get(1));
		SpecialPlan hammer = special(data.getItems(Slot.WEAPON).get(2));
		List<FightPlanner.Searched> targets = Arrays.asList(searched(loadout, claws), searched(loadout, null),
			searched(loadout, hammer));
		assertEquals(Arrays.asList(claws, hammer), FightPlanner.specials(targets));
	}

	private static SpecialPlan special(Gear weapon)
	{
		return new SpecialPlan(weapon, null, null, null, null, null, null, null, null, null, 1, 0, 0, null);
	}

	private static FightPlanner.Searched searched(Outfit loadout, SpecialPlan special)
	{
		Setup setup = new Setup(Combat.MELEE, loadout, null, 0, 0, Collections.emptySet(), Collections.emptySet(), special, null);
		return new FightPlanner.Searched(null, Collections.singletonMap(Combat.MELEE, Collections.singletonList(setup)), Collections.emptyMap(), true);
	}

	/** A boss fight is one group: the raid-only choices change nothing, and it plans as it did before raids. */
	@Test
	public void raidChoicesLeaveABossFightAlone()
	{
		FightPlanner.Result plain = FightPlanner.plan(request().build(), () -> false);
		FightChoices choices = FightChoices.NONE.withGroupMax(0, 0).withIncluded(0, false);
		FightPlanner.Result raidChoices = FightPlanner.plan(request().choices(choices).build(), () -> false);
		assertEquals(plain.getWorn(), raidChoices.getWorn());
		assertEquals(plain.getCarried(), raidChoices.getCarried());
		assertEquals(plain.getRows(), raidChoices.getRows());
		assertTrue(plain.getGroups().isEmpty());
		assertEquals(Collections.emptyList(), raidChoices.getGroups());
	}

	@Test
	public void cancellingGivesNoResult()
	{
		assertNull(FightPlanner.plan(request().build(), () -> true));
	}

	private static List<Integer> itemIds(Outfit outfit)
	{
		List<Integer> ids = new ArrayList<>();
		for (Slot slot : Slot.values())
		{
			if (outfit.get(slot) != null)
			{
				ids.add(outfit.get(slot).getId());
			}
		}
		return ids;
	}
}

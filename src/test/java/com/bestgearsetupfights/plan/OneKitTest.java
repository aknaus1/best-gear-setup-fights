package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.calc.EngineAccess;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Test;

/**
 * A boss fight's setups of one combat class, the worn one among them, wear the same items in every slot but the
 * weapon, shield and ammunition. On made-up setups whose DPS is the sum of each item's per-phase value, then Zulrah.
 */
public class OneKitTest
{
	private static final Style MELEE = Style.parse("flick,slash,accurate");
	private static final Style RANGED = Style.parse("rapid,ranged,rapid");
	private static final Style MAGIC = Style.parse("spell,magic,magic");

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

	private static Outfit outfit(Style style, Gear... items)
	{
		Outfit outfit = new Outfit();
		for (Gear item : items)
		{
			outfit.set(item.getSlot(), item);
		}
		outfit.setStyle(style);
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

	private FightPlan.Plan plan(boolean oneKit, int slots, int[] maxSwitches, Outfit... candidates)
	{
		double[] work = new double[maxSwitches.length];
		Arrays.fill(work, 100);
		String[] bar = new String[work.length];
		Arrays.setAll(bar, i -> "own " + i);
		return FightPlan.plan(Arrays.asList(candidates), work, bar, work, new FightPlans.Plain(this::dps), true, slots,
			maxSwitches, EnumSet.noneOf(Slot.class), items -> true, () -> false, oneKit);
	}

	/** Every pair of the worn and the phases' setups of one class wears the same armour. */
	private static void assertOneKit(Outfit worn, List<Outfit> used)
	{
		List<Outfit> all = new ArrayList<>(used);
		all.add(worn);
		for (Outfit a : all)
		{
			for (Outfit b : all)
			{
				if (EngineAccess.classOf(a) != null && EngineAccess.classOf(a) == EngineAccess.classOf(b))
				{
					assertTrue(EngineAccess.classOf(a) + " setups wear " + a + " and " + b, FightPlan.sameArmour(a, b));
				}
			}
		}
	}

	/** A ranged phase, then two magic phases that each have their own best staff, hat and top. */
	private Outfit[] zulrahLike()
	{
		return new Outfit[]{
			outfit(RANGED, gear(Slot.WEAPON, 10, 0, 0), gear(Slot.HEAD, 1, 0, 0), gear(Slot.BODY, 1, 0, 0)),
			outfit(MAGIC, gear(Slot.WEAPON, 0, 10, 2), gear(Slot.HEAD, 0, 3, 2), gear(Slot.BODY, 0, 3, 2)),
			outfit(MAGIC, gear(Slot.WEAPON, 0, 2, 10), gear(Slot.HEAD, 0, 1, 3), gear(Slot.BODY, 0, 1, 3))};
	}

	@Test
	public void phasesOfOneClassShareTheirArmourAndMayHoldDifferentWeapons()
	{
		Outfit[] sets = zulrahLike();
		FightPlan.Plan apart = plan(false, 28, FightPlans.unlimited(3), sets);
		assertEquals("without the rule each magic phase wears its own set", sets[1], apart.getUsed().get(1));
		assertEquals(sets[2], apart.getUsed().get(2));

		FightPlan.Plan plan = plan(true, 28, FightPlans.unlimited(3), sets);
		assertOneKit(plan.getWorn(), plan.getUsed());
		assertEquals("each its own staff", sets[1].getWeapon(), plan.getUsed().get(1).getWeapon());
		assertEquals(sets[2].getWeapon(), plan.getUsed().get(2).getWeapon());
		assertEquals(sets[0], plan.getUsed().get(0));
		assertEquals("one magic hat and top, two staves and the ranged phase's three items", 7,
			new HashSet<>(plan.getCarried()).size() + FightPlan.items(plan.getWorn()).size());
	}

	@Test
	public void aPhaseOfTheWornClassChangesOnlyWhatItHolds()
	{
		Outfit one = outfit(MELEE, gear(Slot.WEAPON, 10, 1), gear(Slot.HEAD, 3, 0));
		Outfit other = outfit(MELEE, gear(Slot.WEAPON, 1, 10), gear(Slot.HEAD, 0, 3));
		FightPlan.Plan plan = plan(true, 28, FightPlans.unlimited(2), one, other);
		assertOneKit(plan.getWorn(), plan.getUsed());
		assertEquals(1, plan.getCarried().size());
		assertEquals(Slot.WEAPON, plan.getCarried().get(0).getSlot());
		assertNotEquals(plan.getUsed().get(0).getWeapon(), plan.getUsed().get(1).getWeapon());
	}

	@Test
	public void theSwitchSlotsHoldWhenAClassMovesToOtherArmour()
	{
		for (int slots = 0; slots <= 6; slots++)
		{
			FightPlan.Plan plan = plan(true, slots, FightPlans.unlimited(3), zulrahLike());
			assertOneKit(plan.getWorn(), plan.getUsed());
			assertTrue(slots + " slots hold " + plan.getCarried(), plan.getSlots() <= slots && plan.getCarried().size() <= slots);
			Set<Gear> switched = new HashSet<>();
			plan.getUsed().forEach(used -> switched.addAll(FightPlan.changed(plan.getWorn(), used)));
			assertEquals("carried is what the phases switch in", switched, new HashSet<>(plan.getCarried()));
		}
	}

	/** The last phase may change one item, so the magic phases can only share the worn armour: none is left dead. */
	@Test
	public void aPhaseThatCantAffordTheSharedArmourKeepsItsClassOnOneItCan()
	{
		Outfit[] sets = zulrahLike();
		FightPlan.Plan plan = plan(true, 28, new int[]{Integer.MAX_VALUE, Integer.MAX_VALUE, 1}, sets);
		assertOneKit(plan.getWorn(), plan.getUsed());
		for (int i = 0; i < 3; i++)
		{
			assertTrue("phase " + i + " is damaged", Double.isFinite(plan.getSeconds()[i]));
			assertTrue(FightPlan.changed(plan.getWorn(), plan.getUsed().get(i)).size() <= (i == 2 ? 1 : 3));
		}
	}

	@Test
	public void realFightsShareOneKitPerClass() throws Exception
	{
		// Planned without the rule, Araxxor's melee phases wear different armour; Zulrah's plan keeps it anyway.
		for (String key : new String[]{"zulrah", "araxxor"})
		{
			sharesOneKit(Fights.get(key));
		}
	}

	private static void sharesOneKit(Fights.Fight fight) throws Exception
	{
		OwnershipRules.init(RuneLiteAPI.GSON);
		Game data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		OwnershipRules.load();
		FightSearch search = new FightSearch(RuneLiteAPI.GSON);
		try
		{
			CompletableFuture<FightPlanner.Result> done = new CompletableFuture<>();
			search.start(FightSearch.Job.builder().data(data).fight(fight)
				.account(Account.builder().mode(SearchMode.UNLIMITED).build()).build(), gen -> new FightSearch.Listener()
				{
					@Override
					public void progress(double fraction)
					{
					}

					@Override
					public void done(FightPlanner.Result result, FightChoices resolved)
					{
						done.complete(result);
					}

					@Override
					public void failed(Throwable e)
					{
						done.completeExceptionally(e);
					}
				});
			FightPlanner.Result result = done.get(300, TimeUnit.SECONDS);
			List<Outfit> used = new ArrayList<>();
			result.getRows().forEach(row -> used.add(row.getOutfit()));
			assertOneKit(result.getWorn(), used);
			result.getRows().forEach(row -> assertTrue(row.getLabel() + " is damaged", Double.isFinite(row.getSeconds())));
			// Every carried item has one inventory cell.
			List<Gear> cells = Packing.cells(result);
			assertEquals(Packing.CELLS, cells.size());
			List<Gear> packed = new ArrayList<>(cells);
			packed.removeIf(Objects::isNull);
			assertEquals(result.getCarried().size(), packed.size());
			assertEquals(new HashSet<>(result.getCarried()), new HashSet<>(packed));
		}
		finally
		{
			search.stop();
		}
	}
}

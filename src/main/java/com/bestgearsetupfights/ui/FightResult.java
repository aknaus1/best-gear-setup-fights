package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.BestGearSetupPlugin;
import com.bestgearsetupfights.SearchResults;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.FightPlanner;
import com.bestgearsetupfights.plan.FightSearch;
import com.bestgearsetupfights.plan.Fights;
import com.bestgearsetupfights.supplies.Runes;
import com.bestgearsetupfights.supplies.Supplies;
import java.util.*;
import java.util.function.Consumer;
import javax.swing.JLabel;
import javax.swing.JPanel;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;

/**
 * Not mirrored: one page of a fight plan shown by Best Gear Setup's own result view, so a phase looks as a search of
 * it does there. Only the cost differs: it is the whole fight's gear, worn and carried, since that is what is bought.
 */
final class FightResult extends ResultView
{
	/** Unset while the result view builds itself, which then shows its own setup's cost. */
	private transient BestGearSetupPlugin account;
	private transient Collection<Gear> gear;
	private int ammo;

	FightResult(SearchResults results, BestGearSetupPlugin plugin, ItemManager items, SpriteCache sprites, SkillIconManager skillIcons,
		Style.Type kept, Consumer<Style.Type> onPick, Collection<Gear> gear)
	{
		super(results, plugin, items, sprites, skillIcons, plugin.getAmmoCount(), kept, onPick);
		this.account = plugin;
		this.gear = gear;
		this.ammo = plugin.getAmmoCount();
		refreshSupplies();
	}

	/** Best Gear Setup's cost box, saying the fight's gear in place of the one setup's. */
	@Override
	JPanel costBox(Outfit l, SpecialPlan special)
	{
		JPanel box = super.costBox(l, special);
		if (gear == null)
		{
			return box;
		}
		long total = 0;
		long owned = 0;
		int unpriced = 0;
		for (Gear item : gear)
		{
			boolean stack = Weapons.consumedPerAttack(item);
			long price = account.price(item);
			long units = stack ? Math.max(0, ammo) : 1;
			long ownedUnits = !account.owns(item) ? 0 : stack ? Math.min(units, account.heldQuantity(item)) : 1;
			if (!ItemCosts.isKnown(price))
			{
				unpriced += ownedUnits < units ? 1 : 0;
				continue;
			}
			total += price * units;
			owned += price * ownedUnits;
		}
		long buy = total - owned;
		String unknown = unpriced == 0 ? "" : " + <font color='#FF6B6B'>" + unpriced + " unpriced</font>";
		String green = Controls.hex(Theme.color("owned"));
		JLabel label = (JLabel) box.getComponent(0);
		label.setText("<html>Cost: <font color='" + green + "'>" + Budget.format(total) + "</font>" + unknown
			+ " (own <font color='" + green + "'>" + Budget.format(owned) + "</font>)<br>To buy: <font color='"
			+ (buy == 0 && unpriced == 0 ? "#FFFFFF" : "#FFD24D") + "'>" + Budget.format(buy) + "</font>" + unknown + "</html>");
		label.setToolTipText("The fight's gear, worn and carried. Cost minus owned = to buy; " + (unpriced > 0 ? "unpriced left out"
			: ammo > 0 ? "ammo x" + ammo + " included" : "ammo not counted"));
		return box;
	}

	/** The fight's gear to cost: what is worn going in with its loaded ammunition, and what is carried; each once. */
	static Collection<Gear> gear(FightPlanner.Result plan)
	{
		Map<Integer, Gear> all = new LinkedHashMap<>();
		Outfit worn = plan.getWorn();
		if (worn != null)
		{
			for (Slot slot : Slot.values())
			{
				add(all, worn.get(slot));
			}
			add(all, worn.getLoadedAmmo());
		}
		plan.getCarried().forEach(item -> add(all, item));
		return all.values();
	}

	private static void add(Map<Integer, Gear> all, Gear item)
	{
		if (item != null)
		{
			all.putIfAbsent(item.getId(), item);
		}
	}

	/** One target's search as Best Gear Setup's results, with these setups per tab. */
	static SearchResults results(EngineAccess engine, Map<Style.Type, List<Setup>> byType, Account account)
	{
		Monster monster = engine.getMonster();
		Levels levels = engine.getLevels();
		return new SearchResults(monster, engine.getTargetHitpoints(), byType, Collections.emptyList(), engine.getPrayers(),
			engine.potions(FightSearch.boosts(account, FightSearch.limits(account))), !account.isLevelsKnown(), engine.locks(), false,
			false, Collections.emptyList(), null, null, monster.getDefenceLevel(), levels.getMagic(), engine.getMagic(), levels,
			account.getExcludedPrayers(), Antifire.NONE, Collections.emptyList(), engine::recalculator, null);
	}

	/**
	 * A planned target's setups per result tab: those its search found for the tabs it may be attacked with, and the
	 * plan's own setup first in its tab, with the special attacks planned on it.
	 */
	static Map<Style.Type, List<Setup>> setups(FightPlanner.Row row, Fights.Target target, FightPlanner.SpecUse spec)
	{
		EngineAccess engine = row.getSearched().getEngine();
		Outfit worn = row.getOutfit();
		Map<Style.Type, List<Setup>> byType = new LinkedHashMap<>();
		Setup found = null;
		for (Style.Type type : Style.Type.values())
		{
			List<Setup> list = new ArrayList<>(row.getSearched().getTyped().getOrDefault(type, Collections.emptyList()));
			if (type == row.getTab())
			{
				for (Setup s : list)
				{
					found = found == null && same(s.getLoadout(), worn) ? s : found;
				}
				list.remove(found);
				list.add(0, planned(engine, row, found, spec));
			}
			if (!list.isEmpty() && (type == row.getTab() || target.allows(type)))
			{
				byType.put(type, list);
			}
		}
		return byType;
	}

	/** Whether the plan's setup is the search's: ammunition left in the slot of a weapon that fires none doesn't count. */
	private static boolean same(Outfit found, Outfit worn)
	{
		Gear weapon = worn.getWeapon();
		for (Slot slot : Slot.values())
		{
			if (found.get(slot) != worn.get(slot) && (slot != Slot.AMMO || weapon != null && Weapons.firesAmmoSlot(weapon)))
			{
				return false;
			}
		}
		return found.getStyle() == worn.getStyle() && found.getSpell() == worn.getSpell() && found.getLoadedAmmo() == worn.getLoadedAmmo();
	}

	private static Setup planned(EngineAccess engine, FightPlanner.Row row, Setup found, FightPlanner.SpecUse spec)
	{
		Outfit worn = row.getOutfit();
		SpecialPlan special = null;
		if (spec != null)
		{
			Outfit held = spec.getHeld();
			boolean switched = held.getWeapon() != worn.getWeapon();
			Gear offhand = held.get(Slot.SHIELD);
			Gear ammunition = held.get(Slot.AMMO);
			special = new SpecialPlan(held.getWeapon(), offhand != worn.get(Slot.SHIELD) ? offhand : null,
				ammunition != worn.get(Slot.AMMO) ? ammunition : null, held.getStyle(), held.getSpell(),
				switched ? held.getLoadedAmmo() : null, engine.special(held), engine.specStats(held), row.getStats(), null,
				spec.getUses(), 0, 0);
			special = special.getSpecial() == null ? null : special;
		}
		long[] cost = found == null ? engine.cost(worn) : new long[]{found.getBuyCost(), found.getUnpricedItems()};
		return new Setup(row.getStyle(), worn, row.getStats(), cost[0], (int) cost[1],
			found == null ? EnumSet.noneOf(Slot.class) : found.getFilledSlots(),
			found == null || found.getSupportSpells() == null ? Collections.emptySet() : found.getSupportSpells(), special, null);
	}

	/** Every target the plan attacks, a raid's rooms included. */
	static List<FightPlanner.Row> rows(FightPlanner.Result plan)
	{
		List<FightPlanner.Row> rows = new ArrayList<>(plan.getRows());
		plan.getGroups().forEach(room -> rows.addAll(room.getRows()));
		rows.removeIf(row -> row.getSearched() == null || row.getStats() == null || !Double.isFinite(row.getSeconds()));
		return rows;
	}

	/**
	 * What the bank lays out after the fight's gear, each a count and its item ids: the rune pouch and runes its
	 * spells cast with, then the boosts, restores and food Best Gear Setup brings for its targets, the most any one
	 * of them needs, with the food cut to the room the carried gear leaves.
	 */
	static List<List<Integer>> supplies(BestGearSetupPlugin plugin, Account account, FightPlanner.Result plan)
	{
		Set<Integer> runes = new LinkedHashSet<>();
		Map<Integer, List<Integer>> ids = new LinkedHashMap<>();
		Map<Integer, Integer> counts = new HashMap<>();
		for (FightPlanner.Row row : rows(plan))
		{
			EngineAccess engine = row.getSearched().getEngine();
			Setup setup = planned(engine, row, null, null);
			SearchResults results = results(engine, Map.of(row.getTab(), List.of(setup)), account);
			runes.addAll(Runes.required(setup));
			for (Supplies.Supply supply : plugin.tripSupplies(setup, results, potionsFor(results, row.getTab(), row.getStyle())))
			{
				int first = supply.getIds().get(0);
				ids.putIfAbsent(first, supply.getIds());
				counts.merge(first, supply.getCount(), Math::max);
			}
		}
		List<List<Integer>> out = new ArrayList<>();
		if (!runes.isEmpty())
		{
			out.add(entry(1, Runes.POUCHES));
		}
		for (int rune : runes)
		{
			List<Integer> any = new ArrayList<>(List.of(rune));
			Runes.substitutes(rune).stream().filter(id -> id != rune).forEach(any::add);
			out.add(entry(1, any));
		}
		int free = 28 - plan.getCarried().size() - out.size();
		for (boolean food : new boolean[]{false, true})
		{
			for (Map.Entry<Integer, List<Integer>> supply : ids.entrySet())
			{
				int count = counts.get(supply.getKey());
				if (Supplies.isFood(supply.getKey()) == food && (!food || free > 0))
				{
					count = food ? Math.min(count, free) : count;
					free -= count;
					out.add(entry(count, supply.getValue()));
				}
			}
		}
		return out;
	}

	private static List<Integer> entry(int count, List<Integer> ids)
	{
		List<Integer> entry = new ArrayList<>(List.of(count));
		entry.addAll(ids);
		return entry;
	}

	/** A setup worn without a search of its own, e.g. the gear going in. */
	static Setup worn(EngineAccess engine, Outfit worn)
	{
		long[] cost = engine.cost(worn);
		return new Setup(EngineAccess.classOf(worn), worn, engine.stats(worn), cost[0], (int) cost[1], EnumSet.noneOf(Slot.class),
			Collections.emptySet(), null, null);
	}
}

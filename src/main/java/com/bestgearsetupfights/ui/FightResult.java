package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.BestGearSetupPlugin;
import com.bestgearsetupfights.SearchResults;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.BoostAccess;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.*;
import com.bestgearsetupfights.plan.FightPlanner.Result;
import com.bestgearsetupfights.plan.FightPlanner.Row;
import com.bestgearsetupfights.supplies.*;
import com.bestgearsetupfights.supplies.Supplies.Supply;
import java.util.*;
import java.util.List;
import java.util.function.BiConsumer;
import java.awt.*;
import java.awt.image.BufferedImage;
import javax.swing.*;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.SpriteID;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.ui.ColorScheme;

/** One page of a fight, always priced for the whole kit and timed for the plan even when trying on swaps. */
final class FightResult extends SetupView {
	private final String plannedTime;
	/** By phase for Going in, empty on a raid's opening page, null on an ordinary target page. */
	private final transient Map<Overheads.Overhead, List<String>> overheads;

	FightResult(SearchResults results, BestGearSetupPlugin plugin, ItemManager items, SpriteCache sprites, SkillIconManager skillIcons,
		Style.Type kept, BiConsumer<Style.Type, Integer> onPick, Collection<Gear> gear, String plannedTime,
		Map<Overheads.Overhead, List<String>> overheads){
		super(results, plugin, items, sprites, skillIcons, plugin.getAmmoCount(), Map.of(), onPick, gear, overheads != null);
		this.plannedTime = plannedTime;
		this.overheads = overheads;
		openInitial(kept);
	}

	@Override
	void addKillTime(JPanel box, Dps d){
		line(box, "", "plannedTime", "Combat time for the plan, including specials. Previewing gear does not change it.")
			.setText(plannedTime);
	}

	@Override
	void addPrayerIcons(JPanel boosts){
		if(overheads == null){
			super.addPrayerIcons(boosts);
			return;
		}
		for(Map.Entry<Overheads.Overhead, List<String>> entry : overheads.entrySet()){
			String phases = String.join(", ", entry.getValue());
			Integer sprite = entry.getKey() == null ? null : PrayerBook.SPRITES.get(entry.getKey().toString().toLowerCase(Locale.ROOT));
			if(entry.getKey() == null){
				boosts.add(new Sprite(SpriteID.Staticons.PRAYER, "No overhead needed: " + phases, true));
			} else if(sprite != null){
				boosts.add(new Sprite(sprite, entry.getKey() + ": " + phases, false));
			}
		}
	}

	/** Where no overhead is needed, Best Gear Setup's Prayer icon crossed out in red. */
	@Override
	JComponent overheadIcon(Overheads.Advice advice){
		JComponent icon = super.overheadIcon(advice);
		if(advice.getPrayer() != null || !advice.getSwitches().isEmpty() || !advice.getExcluded().isEmpty()){
			return icon;
		}
		Sprite none = new Sprite(SpriteID.Staticons.PRAYER, null, true);
		none.setToolTipText(icon.getToolTipText());
		none.setComponentPopupMenu(icon.getComponentPopupMenu());
		return none;
	}

	/** A game sprite, centred, with hover text, and if {@code crossed} a red crossed-out circle over it. */
	private final class Sprite extends JComponent {
		private final int id;
		private final boolean crossed;

		Sprite(int id, String tip, boolean crossed){
			this.id = id;
			this.crossed = crossed;
			setName("overheadIcon");
			setPreferredSize(new Dimension(30, 32));
			setToolTipText(tip);
		}

		@Override
		protected void paintComponent(Graphics g){
			BufferedImage img = sprites.get(id, this::repaint);
			if(img != null){
				g.drawImage(img, (getWidth() - img.getWidth()) / 2, (getHeight() - img.getHeight()) / 2, null);
			}
			if(crossed){
				Graphics2D g2 = (Graphics2D) g.create();
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				g2.setColor(ColorScheme.PROGRESS_ERROR_COLOR);
				g2.setStroke(new BasicStroke(2.5f));
				int x = (getWidth() - 22) / 2;
				int y = (getHeight() - 22) / 2;
				g2.drawOval(x, y, 22, 22);
				g2.drawLine(x + 3, y + 3, x + 19, y + 19);
				g2.dispose();
			}
		}
	}

	/**
	 * Each overhead a boss fight's phases advise, by the labels of the phases it is advised for, and under null those
	 * that need none; none for a raid.
	 */
	static Map<Overheads.Overhead, List<String>> overheads(Result plan, Account account){
		Map<Overheads.Overhead, List<String>> found = new LinkedHashMap<>();
		if(plan.getGroups().isEmpty()){
			for(Row row : rows(plan)){
				Overheads.Advice advice = Overheads.recommend(row.getSearched().getEngine().getMonster(), row.getStyle());
				Overheads.Advice left = advice == null ? null : advice.without(account.getExcludedPrayers());
				// A phase that needs none is listed under null; one whose advised overheads are all excluded, nowhere.
				if(left != null && (left.getPrayer() != null || left.getSwitches().isEmpty() && left.getExcluded().isEmpty())){
					found.computeIfAbsent(left.getPrayer(), p -> new ArrayList<>()).add(row.getLabel());
				}
			}
		}
		return found;
	}

	/** The fight's gear to cost: what is worn going in with its loaded ammunition, and what is carried; each once. */
	static Collection<Gear> gear(Result plan){
		Map<Integer, Gear> all = new LinkedHashMap<>();
		Outfit worn = plan.getWorn();
		if(worn != null){
			for(Slot slot : Slot.values()){
				add(all, worn.get(slot));
			}
		}
		plan.getCarried().forEach(item -> add(all, item));
		all.putAll(loaded(plan));
		return all.values();
	}

	/** Darts are loaded before entry, including those for a carried switch or a special. */
	private static Map<Integer, Gear> loaded(Result plan){
		Map<Integer, Gear> ammo = new LinkedHashMap<>();
		if(plan.getWorn() != null)
			add(ammo, plan.getWorn().getLoadedAmmo());
		for(Result part : plan.getGroups().isEmpty() ? List.of(plan) : plan.getGroups()){
			for(Row row : part.getRows())
				if(row.getOutfit() != null && Double.isFinite(row.getSeconds()))
					add(ammo, row.getOutfit().getLoadedAmmo());
			for(FightPlanner.SpecUse spec : part.getSpecs())
				add(ammo, spec.getHeld().getLoadedAmmo());
		}
		// A stack also thrown already has a gear cell and a price.
		plan.getCarried().forEach(item -> ammo.remove(item.getId()));
		if(plan.getWorn() != null && plan.getWorn().getWeapon() != null)
			ammo.remove(plan.getWorn().getWeapon().getId());
		return ammo;
	}

	private static void add(Map<Integer, Gear> all, Gear item){
		if(item != null){
			all.putIfAbsent(item.getId(), item);
		}
	}

	/**
	 * One target's search as Best Gear Setup's results, with these setups per tab; with {@code prepots}, every class
	 * assumes that class's potions but those the raid hands out, as the gear going in does.
	 */
	static SearchResults results(FightPlanner.Searched searched, Map<Style.Type, List<Setup>> byType, Account account,
		List<Potion> prepots){
		EngineAccess engine = searched.getEngine();
		Monster monster = engine.getMonster();
		Levels levels = engine.getLevels();
		Map<Combat, List<Potion>> potions = engine.potions(FightSearch.boosts(account, FightSearch.limits(account), searched.isRaidPotions()));
		if(prepots != null){
			potions = new EnumMap<>(Combat.class);
			for(Combat cls : Combat.values()){
				potions.put(cls, prepots);
			}
		}
		return new SearchResults(monster, engine.getTargetHitpoints(), byType, List.of(), engine.getPrayers(), potions, !account.isLevelsKnown(), engine.locks(), account.getModifiers().isMarkOfDarkness(),
			false, List.of(), engine.thrall(), null, monster.getDefenceLevel(), levels.getMagic(), engine.getMagic(), levels,
			account.getExcludedPrayers(), Antifire.NONE, List.of(),
			type -> searched.tab(type).getEngine().recalculator(type), null);
	}

	/**
	 * A planned target's setups per result tab: those its search found for the tabs it may be attacked with, and the
	 * plan's own setup first in its tab, with the special attacks planned on it.
	 */
	static Map<Style.Type, List<Setup>> setups(Row row, Fights.Target target, FightPlanner.SpecUse spec){
		EngineAccess engine = row.getSearched().getEngine();
		Outfit worn = row.getOutfit();
		Map<Style.Type, List<Setup>> byType = new LinkedHashMap<>();
		Setup found = null;
		for(Style.Type type : Style.Type.values()){
			List<Setup> list = new ArrayList<>(row.getSearched().tab(type).getTyped().getOrDefault(type, List.of()));
			if(type == row.getTab()){
				for(Setup s : list){
					found = found == null && same(s.getLoadout(), worn) ? s : found;
				}
				list.remove(found);
				list.add(0, planned(engine, row, found, spec));
			}
			if(!list.isEmpty() && (type == row.getTab() || target.allows(type))){
				byType.put(type, list);
			}
		}
		return byType;
	}

	/** Whether the plan's setup is the search's: ammunition left in the slot of a weapon that fires none doesn't count. */
	private static boolean same(Outfit found, Outfit worn){
		Gear weapon = worn.getWeapon();
		for(Slot slot : Slot.values()){
			if(found.get(slot) != worn.get(slot) && (slot != Slot.AMMO || weapon != null && Weapons.firesAmmoSlot(weapon))){
				return false;
			}
		}
		return found.getStyle() == worn.getStyle() && found.getSpell() == worn.getSpell() && found.getLoadedAmmo() == worn.getLoadedAmmo();
	}

	private static Setup planned(EngineAccess engine, Row row, Setup found, FightPlanner.SpecUse spec){
		Outfit worn = row.getOutfit();
		SpecialPlan special = null;
		if(spec != null){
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
		// At the prices read for this plan: a kept search's own setups are costed at the prices of their search.
		long[] cost = engine.cost(worn);
		return new Setup(row.getStyle(), worn, row.getStats(), cost[0], (int) cost[1],
			found == null ? EnumSet.noneOf(Slot.class) : found.getFilledSlots(),
			engine.support(worn), special, engine.thrall());
	}

	/**
	 * The potions drunk before going in: each of these targets' own, once, but those the raid hands out inside.
	 */
	static List<Potion> prepots(List<Row> against, Account account){
		Map<Integer, Potion> drunk = new LinkedHashMap<>();
		for(Row row : against){
			FightPlanner.Searched searched = row.getSearched();
			searched.getEngine().potions(FightSearch.boosts(account, FightSearch.limits(account), searched.isRaidPotions()))
				.getOrDefault(row.getStyle(), List.of()).stream().filter(potion -> !potion.isRaidSupply())
				.forEach(potion -> drunk.putIfAbsent(potion.getId(), potion));
		}
		return new ArrayList<>(drunk.values());
	}

	/** Summons used anywhere in the plan, including on melee and ranged targets. */
	static Map<String, Thrall.Type> summons(Result plan){
		Map<String, Thrall.Type> names = new LinkedHashMap<>();
		for(Row row : rows(plan)){
			EngineAccess engine = row.getSearched().getEngine();
			if(engine.support(row.getOutfit()).contains(SupportSpell.THRALL)){
				Thrall.Type type = Thrall.eligibleType(engine.getMonster());
				names.put(engine.thrall().displayName(type), type);
			}
		}
		return names;
	}

	/** Combat spells actually cast, in order of first use, with the targets for each. */
	static Map<Spell, Set<String>> spells(Result plan){
		Map<Spell, Set<String>> casts = new LinkedHashMap<>();
		for(Result part : plan.getGroups().isEmpty() ? List.of(plan) : plan.getGroups()){
			for(Row row : rows(part)){
				Spell spell = row.getOutfit().getSpell();
				if(spell != null){
					String room = part.getGroup() == null ? "" : part.getGroup().getLabel();
					String target = room.isEmpty() || room.equals(row.getLabel()) ? row.getLabel() : room + ": " + row.getLabel();
					casts.computeIfAbsent(spell, key -> new LinkedHashSet<>()).add(target);
				}
			}
		}
		return casts;
	}

	/** Every target the plan attacks, a raid's rooms included. */
	static List<Row> rows(Result plan){
		List<Row> rows = new ArrayList<>(plan.getRows());
		plan.getGroups().forEach(room -> rows.addAll(room.getRows()));
		rows.removeIf(row -> row.getSearched() == null || row.getStats() == null || !Double.isFinite(row.getSeconds()));
		return rows;
	}

	/** Raid supplies come from outside the ordinary trip planner. Include hazards from unplanned adds too. */
	static Supply cure(BestGearSetupPlugin plugin, Result plan){
		boolean queen = plan.getFight().getKey().equals("kalphite queen");
		if(!queen && !plan.getFight().isRaid())
			return null;
		Supply cure = null;
		Set<Integer> excluded = plugin.getExcluded();
		// Model the hazard separately so the trip selector doesn't assume a raid resupply.
		Monster hazard = new Monster();
		for(Row row : rows(plan)){
			EngineAccess engine = row.getSearched().getEngine();
			String effect = queen ? "poison" : row.getMonster().startsWith("baboon ") ? "venom" : engine.getMonster().getPoisons();
			if(effect == null)
				continue;
			hazard.setPoisons(effect);
			Supply bottle = Supplies.cure(planned(engine, row, null, null), hazard, excluded::contains);
			if(bottle != null){
				if("venom".equals(effect))
					return bottle;
				cure = bottle;
			}
		}
		return cure;
	}

	/** Scale the engine's full-kill drain to each phase's planned time, including party shares and specials. */
	static List<Supply> raidRestores(Result plan, Account account){
		RaidPrayer raid = RaidPrayer.forPlan(plan);
		return raid == null ? List.of() : raid.restores(plan, account, room -> rows(room).stream().mapToDouble(row -> {
			Setup setup = planned(row.getSearched().getEngine(), row, null, null);
			SearchResults target = results(row.getSearched(), Map.of(row.getTab(), List.of(setup)), account, null);
			double seconds = Supplies.killSeconds(setup, target);
			return seconds > 0 ? Supplies.prayerPerKill(setup, target) * row.getSeconds() / seconds : 0;
		}).sum());
	}

	/** What a cell of the bank's inventory holds, as Best Gear Setup groups its alternatives. */
	static final int GEAR = 0;
	static final int SPELL = 1;
	static final int BOOST = 2;
	static final int RESTORE = 3;
	static final int ANTI = 4;
	static final int FOOD = 5;

	/**
	 * The inventory the bank lays out beside the fight's gear, by cell: empty, or what it holds ({@link #GEAR} and the
	 * rest) and its item ids, its own first. The carried gear sits where {@link Packing} puts it, with the rune pouch
	 * and runes its spells cast with below it. The free cells then fill from the top with the boosts, restores, cures and food
	 * Best Gear Setup brings for its targets, the most any one of them needs, with the food cut to the room left;
	 * the gear alone before the panel is built. Raids reserve a cure before packing one of each outside boost for later rooms, then
	 * the restores needed before resupply. A host with preparation rows takes three runes out of that slot
	 * count, leaving the pouch itself and any book or further runes in the inventory.
	 */
	static List<List<Integer>> inventory(BestGearSetupPlugin plugin, Account account, Result plan,
		List<List<Integer>> preparation, List<Supply> restores, List<Potion> laterBoosts){
		return inventory(plugin, account, plan, preparation, restores, laterBoosts, null);
	}

	/** Collect the bottles for Going in in the same pass that assigns the bank's inventory cells. */
	static List<List<Integer>> inventory(BestGearSetupPlugin plugin, Account account, Result plan,
		List<List<Integer>> preparation, List<Supply> restores, List<Potion> laterBoosts, Map<Integer, String> bottles){
		Set<Integer> runes = new LinkedHashSet<>();
		Map<Integer, List<Integer>> ids = new LinkedHashMap<>();
		Map<Integer, Integer> counts = new HashMap<>();
		Map<Integer, Integer> kinds = new HashMap<>();
		Supply cure = plugin == null ? null : cure(plugin, plan);
		if(cure != null){
			int id = cure.getIds().get(0);
			ids.put(id, cure.getIds());
			counts.put(id, 1);
			kinds.put(id, ANTI);
			if(bottles != null)
				bottles.put(id, cure.getName());
		}
		for(Row row : plugin == null ? List.<Row>of() : rows(plan)){
			EngineAccess engine = row.getSearched().getEngine();
			Setup setup = planned(engine, row, null, null);
			runes.addAll(Runes.required(setup));
			if(plan.getFight().isRaid())
				continue;
			SearchResults results = results(row.getSearched(), Map.of(row.getTab(), List.of(setup)), account, null);
			List<Potion> potions = potionsFor(results, row.getTab(), row.getStyle());
			for(Supply supply : plugin.tripSupplies(setup, results, potions)){
				int first = supply.getIds().get(0);
				if(bottles != null && !Supplies.isFood(first)){
					bottles.put(first, supply.getName());
				}
				ids.putIfAbsent(first, supply.getIds());
				counts.merge(first, supply.getCount(), Math::max);
				kinds.put(first, Supplies.isFood(first) || supply.getIds().contains(ItemID._4DOSEPOTIONOFSARADOMIN) ? FOOD
					: supply.getIds().contains(ItemID._4DOSEPRAYERRESTORE) ? RESTORE
					: potions.stream().anyMatch(potion -> BoostAccess.itemIds(potion).contains(first)) ? BOOST : ANTI);
			}
		}
		for(Potion potion : laterBoosts){
			int id = potion.getId();
			if(bottles != null)
				bottles.put(id, Game.titleCase(potion.getName()));
			ids.put(id, new ArrayList<>(BoostAccess.itemIds(potion)));
			counts.put(id, 1);
			kinds.put(id, BOOST);
		}
		for(Supply restore : restores){
			int first = restore.getIds().get(0);
			if(bottles != null)
				bottles.put(first, restore.getName());
			ids.put(first, restore.getIds());
			counts.put(first, restore.getCount());
			kinds.put(first, RESTORE);
		}
		List<List<Integer>> cells = new ArrayList<>();
		// The host's second preparation group sits below the pouch runes. Loading costs no switch slot.
		if(preparation != null)
			loaded(plan).keySet().forEach(id -> preparation.add(List.of(BOOST, id)));
		for(Gear item : Packing.cells(plan)){
			cells.add(item == null ? List.of() : List.of(GEAR, item.getId()));
		}
		// The runes go below the carried gear when they fit there, the supplies into the free cells from the top.
		int below = 0;
		for(int i = 0; i < cells.size(); i++){
			below = cells.get(i).isEmpty() ? below : i + 1;
		}
		boolean pouch = runes.stream().anyMatch(id -> id != ItemID.BOOK_OF_THE_DEAD);
		if(preparation != null && pouch && plan.getCarried().size() < Packing.CELLS){
			int packed = 0;
			for(Iterator<Integer> it = runes.iterator(); it.hasNext() && packed < 3; ){
				int rune = it.next();
				if(rune != ItemID.BOOK_OF_THE_DEAD){
					preparation.add(spellCell(rune));
					it.remove();
					packed++;
				}
			}
		}
		int spellSlots = runes.size() + (pouch ? 1 : 0);
		int at = below + spellSlots <= cells.size() ? below : 0;
		if(pouch){
			at = fill(cells, at, 1, bankCell(SPELL, Runes.POUCHES));
		}
		for(int rune : runes){
			at = fill(cells, at, 1, spellCell(rune));
		}
		at = 0;
		int free = Packing.CELLS - plan.getCarried().size() - spellSlots;
		for(boolean food : new boolean[]{false, true}){
			for(int id : ids.keySet()){
				int count = counts.get(id);
				int kind = kinds.get(id);
				if((kind == FOOD) == food && (!food || free > 0)){
					count = food ? Math.min(count, free) : count;
					free -= count;
					at = fill(cells, at, count, bankCell(kind, ids.get(id)));
				}
			}
		}
		if(plugin != null && plan.getFight().isRaid() && plugin.fillFood() && free > 0){
			for(Supply food : RaidFood.forSlots(free, account, rows(plan), restores))
				at = fill(cells, at, food.getCount(), bankCell(FOOD, food.getIds()));
		}
		while(!cells.isEmpty() && cells.get(cells.size() - 1).isEmpty()){
			cells.remove(cells.size() - 1);
		}
		// Raids show everything assumed up to resupply, even when the player needs to free slots.
		// A boss trip shows only the bottles that fit, in inventory order.
		if(bottles != null && !plan.getFight().isRaid()){
			Map<Integer, String> names = new HashMap<>(bottles);
			bottles.clear();
			for(List<Integer> cell : cells)
				if(!cell.isEmpty() && names.containsKey(cell.get(1)))
					bottles.put(cell.get(1), names.get(cell.get(1)));
		}
		return List.copyOf(cells);
	}

	private static List<Integer> spellCell(int rune){
		List<Integer> cell = new ArrayList<>(List.of(SPELL, rune));
		cell.addAll(Runes.substitutes(rune));
		return List.copyOf(cell);
	}

	static List<Integer> bankCell(int kind, Collection<Integer> ids){
		List<Integer> entry = new ArrayList<>(List.of(kind));
		entry.addAll(ids);
		return List.copyOf(entry);
	}

	/** {@code count} of a supply into the free cells from {@code at}, what doesn't fit left out; where the next goes. */
	private static int fill(List<List<Integer>> cells, int at, int count, List<Integer> entry){
		for(; count > 0 && at < cells.size(); at++){
			if(cells.get(at).isEmpty()){
				cells.set(at, entry);
				count--;
			}
		}
		return at;
	}

	/** A setup worn without a search of its own, e.g. the gear going in. */
	static Setup worn(EngineAccess engine, Outfit worn){
		long[] cost = engine.cost(worn);
		return new Setup(EngineAccess.classOf(worn), worn, engine.stats(worn), cost[0], (int) cost[1], EnumSet.noneOf(Slot.class),
			engine.support(worn), null, engine.thrall());
	}
}

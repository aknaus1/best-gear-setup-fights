package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.EngineAccess;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.data.Combat;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Slot;
import java.util.*;
import java.util.stream.Collectors;
import lombok.Value;

/**
 * Where a fight's carried gear sits in the inventory, so a switch is one run of clicks. Each combat class's pieces
 * form a block along a click path: paired rows (cells 1, 5, 2, 6, 3, 7, 4, 8, then 9, 13, ...) or, when a block
 * doesn't fit a row pair, paired columns (1, 2, 5, 6, ... then 3, 4, 7, 8, ...); every block uses the same one. A
 * block leads with its core, the main weapon and each slot's most used piece, in a fixed order: weapon, cape, then
 * by damage and accuracy, the shield last. Pieces used less than half as often as the class's most used, second
 * pieces of a slot and special attack weapons follow as extras. Eight pieces or fewer share one block.
 */
public final class Packing
{
	public static final int CELLS = 28;
	private static final int SHARED_BLOCK = 8;
	/** The order of pieces equal in damage and accuracy. */
	private static final List<Slot> SLOTS = List.of(Slot.WEAPON, Slot.CAPE, Slot.HEAD, Slot.BODY, Slot.LEGS, Slot.NECK,
		Slot.HANDS, Slot.FEET, Slot.RING, Slot.AMMO, Slot.SHIELD);
	private static final Comparator<Piece> BY_USES = Comparator.comparingInt(Piece::getUses).reversed();
	private static final Comparator<Piece> WEAPON_FIRST = Comparator.comparingInt((Piece p) -> p.slot() == Slot.WEAPON ? 0 : 1)
		.thenComparing(BY_USES);
	private static final Comparator<Piece> GEAR_ORDER = Comparator.comparingInt((Piece p) ->
			p.slot() == Slot.WEAPON ? 0 : p.slot() == Slot.CAPE ? 1 : p.slot() == Slot.SHIELD ? 3 : 2)
		.thenComparing(Comparator.comparingDouble(Piece::getDamage).reversed())
		.thenComparing(Comparator.comparingInt(Piece::getAccuracy).reversed())
		.thenComparingInt(p -> SLOTS.indexOf(p.slot()))
		.thenComparing(p -> p.item.getName(), String.CASE_INSENSITIVE_ORDER)
		.thenComparingInt(p -> p.item.getId());

	private Packing()
	{
	}

	/** A carried item: the combat class whose block it joins (null for none), and how many targets wear it. */
	@Value
	static class Piece
	{
		Gear item;
		Combat group;
		/** A special attack weapon or what it is held with: an extra of its block, never core. */
		boolean special;
		int uses;
		double damage;
		int accuracy;

		Slot slot()
		{
			return item.getSlot();
		}
	}

	/** The plan's carried items by inventory cell, {@link #CELLS} of them; null where a cell is left for supplies. */
	public static List<Gear> cells(FightPlanner.Result plan)
	{
		List<FightPlanner.Row> rows = new ArrayList<>(plan.getRows());
		List<FightPlanner.SpecUse> specs = new ArrayList<>(plan.getSpecs());
		for (FightPlanner.Result room : plan.getGroups())
		{
			rows.addAll(room.getRows());
			specs.addAll(room.getSpecs());
		}
		List<Piece> pieces = new ArrayList<>();
		for (Gear item : plan.getCarried())
		{
			int[] uses = new int[Combat.values().length];
			for (FightPlanner.Row row : rows)
			{
				if (row.getStyle() != null && wears(row.getOutfit(), item))
				{
					uses[row.getStyle().ordinal()]++;
				}
			}
			Combat group = null;
			for (Combat combat : Combat.values())
			{
				if (uses[combat.ordinal()] > (group == null ? 0 : uses[group.ordinal()]))
				{
					group = combat;
				}
			}
			boolean special = group == null;
			for (FightPlanner.SpecUse spec : specs)
			{
				if (group == null && wears(spec.getHeld(), item))
				{
					group = EngineAccess.classOf(spec.getHeld());
				}
			}
			pieces.add(new Piece(item, group, special, special ? 0 : uses[group.ordinal()],
				group == Combat.MAGIC ? item.getMagicStr() : group == Combat.RANGED ? item.getRangedStr() : item.getMeleeStr(),
				group == Combat.MAGIC ? item.getMagicBonus() : group == Combat.RANGED ? item.getRangedBonus()
					: Math.max(item.getStabBonus(), Math.max(item.getSlashBonus(), item.getCrushBonus()))));
		}
		List<Gear> cells = new ArrayList<>();
		pack(pieces).forEach(piece -> cells.add(piece == null ? null : piece.item));
		return cells;
	}

	private static boolean wears(Outfit outfit, Gear item)
	{
		return outfit != null && (item.equals(outfit.getLoadedAmmo()) || item.getSlot() != null && item.equals(outfit.get(item.getSlot())));
	}

	/** The pieces by cell, {@link #CELLS} of them: the blocks, then the loose pieces in the free cells from the top. */
	static List<Piece> pack(List<Piece> pieces)
	{
		List<List<Piece>> groups = new ArrayList<>();
		List<List<Piece>> cores = new ArrayList<>();
		List<Piece> loose = pieces.stream().filter(p -> p.group == null).collect(Collectors.toList());
		for (Combat group : Combat.values())
		{
			List<Piece> gear = pieces.stream().filter(p -> p.group == group).sorted(BY_USES.thenComparing(GEAR_ORDER))
				.collect(Collectors.toList());
			int frequent = gear.stream().filter(p -> !p.special).mapToInt(Piece::getUses).max().orElse(0);
			Map<Slot, Piece> core = new LinkedHashMap<>();
			List<Piece> extras = new ArrayList<>();
			for (Piece piece : gear)
			{
				boolean mainWeapon = piece.slot() == Slot.WEAPON && !core.containsKey(Slot.WEAPON);
				if (piece.special || !mainWeapon && piece.uses * 2 < frequent || core.putIfAbsent(piece.slot(), piece) != null)
				{
					extras.add(piece);
				}
			}
			List<Piece> ordered = new ArrayList<>(core.values());
			ordered.sort(GEAR_ORDER);
			extras.sort(WEAPON_FIRST.thenComparing(GEAR_ORDER));
			ordered.addAll(extras);
			if (core.size() < 2)
			{
				loose.addAll(ordered);
			}
			else
			{
				groups.add(ordered);
				cores.add(ordered.subList(0, core.size()));
			}
		}
		// The largest switch leads, whatever its class.
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < groups.size(); i++)
		{
			order.add(i);
		}
		order.sort(Comparator.comparingInt((Integer i) -> -groups.get(i).size()).thenComparingInt(i -> -cores.get(i).size()));
		List<List<Piece>> blocks = order.stream().map(groups::get).collect(Collectors.toList());
		List<List<Piece>> blockCores = order.stream().map(cores::get).collect(Collectors.toList());
		loose.sort(WEAPON_FIRST.thenComparingInt((Piece p) -> p.group == null ? Combat.values().length : p.group.ordinal())
			.thenComparing(GEAR_ORDER));
		List<Piece> cells = new ArrayList<>(Collections.nCopies(CELLS, null));
		if (!blocks.isEmpty())
		{
			// When every piece fits one block, the classes share it, each one's pieces together and the loose after.
			if (pieces.size() <= SHARED_BLOCK && (blocks.size() > 1 || !loose.isEmpty()))
			{
				List<Piece> shared = blocks.stream().flatMap(List::stream).collect(Collectors.toList());
				shared.addAll(loose);
				loose.clear();
				blocks = List.of(shared);
				blockCores = blocks;
			}
			List<List<Integer>> paths = paths(blocks, blockCores);
			for (int b = 0; paths != null && b < blocks.size(); b++)
			{
				List<Piece> gear = blocks.get(b);
				int size = Math.min(gear.size(), paths.get(b).size());
				for (int i = 0; i < size; i++)
				{
					cells.set(paths.get(b).get(i), gear.get(i));
				}
				loose.addAll(gear.subList(size, gear.size()));
			}
			// Without disjoint blocks (three nine-piece switches), every piece keeps its place in the click order.
			List<Piece> flat = paths != null ? List.of() : blocks.stream().flatMap(List::stream).collect(Collectors.toList());
			for (int i = 0; i < Math.min(CELLS, flat.size()); i++)
			{
				cells.set(rowCell(i), flat.get(i));
			}
		}
		Iterator<Piece> rest = loose.iterator();
		for (int cell = 0; cell < CELLS && rest.hasNext(); cell++)
		{
			if (cells.get(cell) == null)
			{
				cells.set(cell, rest.next());
			}
		}
		return cells;
	}

	/** Each block's cells: whole blocks in rows, their cores in rows, then the same in columns; null when none fit. */
	private static List<List<Integer>> paths(List<List<Piece>> blocks, List<List<Piece>> cores)
	{
		for (boolean columns : new boolean[]{false, true})
		{
			for (List<List<Piece>> placed : List.of(blocks, cores))
			{
				Found best = new Found();
				find(placed, blocks, 0, 0, 0, columns, new ArrayList<>(), best);
				if (best.paths != null)
				{
					return best.paths;
				}
			}
		}
		return null;
	}

	private static final class Found
	{
		private int score = Integer.MAX_VALUE;
		private List<List<Integer>> paths;
	}

	/**
	 * Every placing of the blocks along the click path, each after the one before: a block continues in the current
	 * row or column pair when it fits there, else starts a later one. The fewest rows win, then the fewest cells.
	 */
	private static void find(List<List<Piece>> placed, List<List<Piece>> blocks, int block, int occupied, int next,
		boolean columns, List<List<Integer>> paths, Found best)
	{
		if (block == placed.size())
		{
			int required = 0;
			for (int b = 0; b < placed.size(); b++)
			{
				required += Math.max(blocks.get(b).size(), paths.get(b).size());
			}
			int score = (32 - Integer.numberOfLeadingZeros(occupied) + 3) / 4 * 100 + Integer.bitCount(occupied);
			if (required <= CELLS && score < best.score)
			{
				best.score = score;
				best.paths = new ArrayList<>(paths);
			}
			return;
		}
		int size = placed.get(block).size();
		for (int start = next; start + size <= CELLS; start++)
		{
			// A block never spans two row pairs or column pairs; the seventh row holds only four cells.
			int end = columns ? (start / 14 + 1) * 14 : start >= 24 ? CELLS : (start / 8 + 1) * 8;
			if (start + size > end)
			{
				continue;
			}
			List<Integer> path = new ArrayList<>();
			int mask = 0;
			for (int i = start; i < start + size; i++)
			{
				int cell = columns ? columnCell(i % 14, i / 14) : rowCell(i);
				path.add(cell);
				mask |= 1 << cell;
			}
			paths.add(path);
			find(placed, blocks, block + 1, occupied | mask, start + size, columns, paths, best);
			paths.remove(paths.size() - 1);
		}
	}

	/** Zero-based paired-row click path: cells 1, 5, 2, 6, 3, 7, 4, 8; then 9, 13, ... */
	static int rowCell(int index)
	{
		return index >= 24 ? index : index / 8 * 8 + index % 2 * 4 + index % 8 / 2;
	}

	/** Zero-based paired-column click path: cells 1, 2, 5, 6, ... on the left side, 3, 4, 7, 8, ... on the right. */
	static int columnCell(int index, int side)
	{
		return index / 2 * 4 + index % 2 + side * 2;
	}
}

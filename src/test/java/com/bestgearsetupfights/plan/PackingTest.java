package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.data.Combat;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Slot;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.Test;

/** The carried gear's inventory cells: one block per combat class along the paired-row or paired-column click path. */
public class PackingTest
{
	private static final Slot[] SLOTS = {Slot.WEAPON, Slot.CAPE, Slot.HEAD, Slot.BODY, Slot.LEGS, Slot.NECK, Slot.HANDS,
		Slot.FEET, Slot.RING, Slot.AMMO, Slot.SHIELD};

	private static Packing.Piece piece(int id, String name, Combat group, Slot slot, int uses, boolean special, double damage,
		int accuracy)
	{
		Gear gear = new Gear();
		gear.setId(id);
		gear.setName(name);
		gear.setSlot(slot);
		return new Packing.Piece(gear, group, special, uses, damage, accuracy);
	}

	private static Packing.Piece piece(int id, String name, Combat group, Slot slot, int uses)
	{
		return piece(id, name, group, slot, uses, false, 0, 0);
	}

	private static List<Packing.Piece> set(int id, int size, Combat group)
	{
		List<Packing.Piece> set = new ArrayList<>();
		for (int i = 0; i < size; i++)
		{
			set.add(piece(id + i, "Switch " + (id + i), group, SLOTS[i], 2));
		}
		return set;
	}

	/** The item ids by cell, 0 where a cell is free. */
	private static List<Integer> cells(List<Packing.Piece> pieces)
	{
		List<Packing.Piece> packed = Packing.pack(pieces);
		assertEquals(Packing.CELLS, packed.size());
		List<Integer> ids = packed.stream().map(p -> p == null ? 0 : p.getItem().getId()).collect(Collectors.toList());
		List<Integer> all = pieces.stream().map(p -> p.getItem().getId()).sorted().collect(Collectors.toList());
		assertEquals("every piece has one cell", all, ids.stream().filter(id -> id != 0).sorted().collect(Collectors.toList()));
		List<Packing.Piece> reversed = new ArrayList<>(pieces);
		Collections.reverse(reversed);
		assertEquals("whatever order they come in", packed, Packing.pack(reversed));
		return ids;
	}

	private static List<Integer> rows(List<Integer> cells, int base, int count)
	{
		return IntStream.range(0, count).mapToObj(i -> cells.get(base + Packing.rowCell(i))).collect(Collectors.toList());
	}

	private static List<Integer> columns(List<Integer> cells, int side, int from, int count)
	{
		return IntStream.range(from, from + count).mapToObj(i -> cells.get(Packing.columnCell(i, side))).collect(Collectors.toList());
	}

	private static List<Integer> ids(int from, int count)
	{
		return IntStream.range(from, from + count).boxed().collect(Collectors.toList());
	}

	@Test
	public void clickPaths()
	{
		assertEquals(Arrays.asList(1, 5, 2, 6, 3, 7, 4, 8, 9, 13, 10, 14, 11, 15, 12, 16),
			IntStream.range(0, 16).map(i -> Packing.rowCell(i) + 1).boxed().collect(Collectors.toList()));
		assertEquals(Arrays.asList(25, 26, 27, 28), IntStream.range(24, 28).map(i -> Packing.rowCell(i) + 1).boxed().collect(Collectors.toList()));
		assertEquals(Arrays.asList(1, 2, 5, 6, 9, 10, 13, 14, 17, 18),
			IntStream.range(0, 10).map(i -> Packing.columnCell(i, 0) + 1).boxed().collect(Collectors.toList()));
		assertEquals(Arrays.asList(3, 4, 7, 8, 11, 12, 15, 16, 19, 20),
			IntStream.range(0, 10).map(i -> Packing.columnCell(i, 1) + 1).boxed().collect(Collectors.toList()));
	}

	@Test
	public void frequentlyUsedPiecesLeadEvenWhenTheRareSetHasMorePieces()
	{
		List<Packing.Piece> pieces = set(10, 6, Combat.MELEE);
		pieces.add(piece(30, "Frequent weapon", Combat.MELEE, Slot.WEAPON, 8));
		pieces.add(piece(31, "Frequent body", Combat.MELEE, Slot.BODY, 7));
		assertEquals(Arrays.asList(30, 31, 10, 11, 12, 13, 14, 15), rows(cells(pieces), 0, 8));
	}

	@Test
	public void rarePiecesAreExtrasHoweverStrong()
	{
		List<Packing.Piece> pieces = new ArrayList<>(Arrays.asList(
			piece(10, "Main", Combat.MAGIC, Slot.WEAPON, 8),
			piece(11, "Head", Combat.MAGIC, Slot.HEAD, 8),
			piece(12, "Body", Combat.MAGIC, Slot.BODY, 8),
			piece(13, "Offhand", Combat.MAGIC, Slot.SHIELD, 8),
			piece(20, "Extra weapon", Combat.MAGIC, Slot.WEAPON, 3),
			piece(21, "Rare cape", Combat.MAGIC, Slot.CAPE, 1),
			piece(22, "Rare boots", Combat.MAGIC, Slot.FEET, 1, false, 200, 200)));
		assertEquals(Arrays.asList(10, 11, 12, 13, 20, 21, 22), rows(cells(pieces), 0, 7));
	}

	@Test
	public void theMainWeaponLeadsPiecesUsedMoreOften()
	{
		List<Packing.Piece> pieces = Arrays.asList(
			piece(10, "Main bow", Combat.RANGED, Slot.WEAPON, 2),
			piece(11, "Shared back", Combat.RANGED, Slot.CAPE, 8),
			piece(12, "Shared body", Combat.RANGED, Slot.BODY, 8),
			piece(20, "Alternate bow", Combat.RANGED, Slot.WEAPON, 1));
		assertEquals(Arrays.asList(10, 11, 12, 20), rows(cells(pieces), 0, 4));
	}

	@Test
	public void extrasAreWeaponsThenGearThenOffhands()
	{
		List<Packing.Piece> pieces = Arrays.asList(
			piece(10, "Main", Combat.MAGIC, Slot.WEAPON, 8),
			piece(11, "Back", Combat.MAGIC, Slot.CAPE, 8),
			piece(12, "Body", Combat.MAGIC, Slot.BODY, 8),
			piece(13, "Offhand", Combat.MAGIC, Slot.SHIELD, 8),
			piece(20, "Extra weapon", Combat.MAGIC, Slot.WEAPON, 1),
			piece(21, "Extra cape", Combat.MAGIC, Slot.CAPE, 1),
			piece(22, "Extra body", Combat.MAGIC, Slot.BODY, 1),
			piece(23, "Extra offhand", Combat.MAGIC, Slot.SHIELD, 1));
		assertEquals(Arrays.asList(10, 11, 12, 13, 20, 21, 22, 23), rows(cells(pieces), 0, 8));
	}

	@Test
	public void aBlockIsWeaponCapeThenDamageThenAccuracyThenShield()
	{
		for (Combat combat : Combat.values())
		{
			List<Packing.Piece> pieces = Arrays.asList(
				piece(16, "Shield", combat, Slot.SHIELD, 2, false, 50, 200),
				piece(12, "Head", combat, Slot.HEAD, 2, false, 5, 10),
				piece(10, "Weapon", combat, Slot.WEAPON, 2),
				piece(15, "Hands", combat, Slot.HANDS, 2, false, 0, 100),
				piece(14, "Neck", combat, Slot.NECK, 2, false, 10, 0),
				piece(11, "Cape", combat, Slot.CAPE, 2),
				piece(13, "Body", combat, Slot.BODY, 2, false, 5, 20));
			assertEquals(combat.name(), Arrays.asList(10, 11, 14, 13, 12, 15, 16), rows(cells(pieces), 0, 7));
		}
	}

	@Test
	public void switchesThatFitOneBlockShareIt()
	{
		List<Packing.Piece> pieces = set(10, 3, Combat.MELEE);
		pieces.addAll(set(30, 3, Combat.RANGED));
		pieces.add(piece(50, "Magic weapon", Combat.MAGIC, Slot.WEAPON, 1));
		// Seven pieces fill the first row pair in click order: each class's pieces together, the lone weapon last.
		List<Integer> shared = cells(pieces);
		assertEquals(Arrays.asList(10, 11, 12, 30, 31, 32, 50), rows(shared, 0, 7));
		assertEquals(Arrays.asList(10, 12, 31, 50), shared.subList(0, 4));
		// Nine no longer fit one: ranged still follows melee in the first, and the three magic pieces start the next.
		pieces.add(piece(60, "Magic cape", Combat.MAGIC, Slot.CAPE, 2));
		pieces.add(piece(61, "Magic head", Combat.MAGIC, Slot.HEAD, 2));
		List<Integer> apart = cells(pieces);
		assertEquals(Arrays.asList(10, 11, 12, 30, 31, 32), rows(apart, 0, 6));
		assertEquals(Arrays.asList(50, 60, 61), rows(apart, 8, 3));
	}

	@Test
	public void theLargestSwitchLeadsWhateverItsClass()
	{
		List<Packing.Piece> pieces = set(10, 4, Combat.MELEE);
		pieces.addAll(set(30, 4, Combat.RANGED));
		pieces.addAll(set(50, 8, Combat.MAGIC));
		List<Integer> cells = cells(pieces);
		assertEquals(ids(50, 8), rows(cells, 0, 8));
		assertEquals(ids(10, 4), rows(cells, 8, 4));
		assertEquals(Arrays.asList(30, 31, 32, 33), IntStream.range(4, 8).mapToObj(i -> cells.get(8 + Packing.rowCell(i)))
			.collect(Collectors.toList()));
	}

	@Test
	public void specialAttackWeaponsAreExtrasOfTheirClass()
	{
		List<Packing.Piece> pieces = set(10, 4, Combat.MELEE);
		pieces.add(piece(20, "Claws", Combat.MELEE, Slot.WEAPON, 0, true, 0, 0));
		pieces.add(piece(22, "Special offhand", Combat.MELEE, Slot.SHIELD, 0, true, 0, 0));
		pieces.add(piece(21, "Special bow", Combat.RANGED, Slot.WEAPON, 0, true, 0, 0));
		pieces.addAll(set(30, 3, Combat.RANGED));
		List<Integer> cells = cells(pieces);
		assertEquals(Arrays.asList(10, 11, 12, 13, 20, 22), rows(cells, 0, 6));
		assertEquals(Arrays.asList(30, 31, 32, 21), rows(cells, 8, 4));
	}

	@Test
	public void rowsWinWhereverEveryBlockFitsARowPair()
	{
		for (int first = 5; first <= 7; first++)
		{
			for (int second = 5; second <= first; second++)
			{
				List<Packing.Piece> pieces = set(10, first, Combat.MELEE);
				pieces.addAll(set(30, second, Combat.MAGIC));
				List<Integer> cells = cells(pieces);
				assertEquals(ids(10, first), rows(cells, 0, first));
				assertEquals(ids(30, second), rows(cells, 8, second));
			}
		}
	}

	@Test
	public void aNinePieceSwitchTakesAColumnPairAndSoDoTheOthers()
	{
		List<Packing.Piece> pieces = set(10, 9, Combat.MELEE);
		pieces.addAll(set(30, 3, Combat.RANGED));
		pieces.addAll(set(50, 5, Combat.MAGIC));
		List<Integer> cells = cells(pieces);
		assertEquals(ids(10, 9), columns(cells, 0, 0, 9));
		assertEquals(ids(50, 5), columns(cells, 1, 0, 5));
		// Ranged continues down the right pair right after the magic switch, with no empty cell between them.
		assertEquals(ids(30, 3), columns(cells, 1, 5, 3));
	}

	@Test
	public void aSmallSwitchFinishesARowPairRatherThanStartingAnother()
	{
		List<Packing.Piece> pieces = set(10, 2, Combat.MELEE);
		pieces.addAll(set(30, 5, Combat.RANGED));
		pieces.addAll(set(50, 6, Combat.MAGIC));
		List<Integer> cells = cells(pieces);
		assertEquals(ids(50, 6), rows(cells, 0, 6));
		assertEquals(ids(30, 5), rows(cells, 8, 5));
		assertEquals(Arrays.asList(10, 11), Arrays.asList(cells.get(Packing.rowCell(13)), cells.get(Packing.rowCell(14))));
	}

	@Test
	public void loosePiecesFillTheFreeCellsFromTheTop()
	{
		List<Packing.Piece> pieces = set(10, 9, Combat.MELEE);
		pieces.add(piece(40, "Spec weapon", null, Slot.WEAPON, 0, true, 0, 0));
		pieces.add(piece(41, "Lone staff", Combat.MAGIC, Slot.WEAPON, 1));
		List<Integer> cells = cells(pieces);
		assertEquals(ids(10, 9), columns(cells, 0, 0, 9));
		assertEquals(Arrays.asList(41, 40), cells.subList(2, 4));
	}

	@Test
	public void threeNinePieceSwitchesKeepEveryPiece()
	{
		List<Packing.Piece> pieces = set(10, 9, Combat.MELEE);
		pieces.addAll(set(30, 9, Combat.RANGED));
		pieces.addAll(set(50, 9, Combat.MAGIC));
		assertEquals(27, cells(pieces).stream().filter(id -> id != 0).count());
	}
}

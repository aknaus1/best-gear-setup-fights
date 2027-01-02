package com.bestgearsetupfights.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.bestgearsetupfights.BestGearSetupPlugin;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Dps;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.data.Potion;
import com.bestgearsetupfights.data.Spell;
import com.bestgearsetupfights.plan.ArchiveRole;
import com.bestgearsetupfights.plan.FightPlanner;
import com.bestgearsetupfights.plan.FightSearch;
import com.bestgearsetupfights.plan.Fights;
import com.bestgearsetupfights.plan.Packing;
import com.bestgearsetupfights.plan.Toa;
import com.bestgearsetupfights.plan.RaidKit;
import com.bestgearsetupfights.supplies.Supplies;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

public class FightInventoryTest
{
	@Test
	public void deathChargeReservesItsRunesAndSharesThePouch()
	{
		var raid = new FightPlanner.Result(Fights.get("tombs of amascut"), null, new Outfit(),
			List.of(), 27, List.of(), List.of(), 0, List.of(), List.of()).withToa(Set.of(Toa.DEATH));
		var job = FightSearch.Job.builder().build();
		assertEquals(27, RaidKit.tombs(raid, job));
		assertEquals(24, RaidKit.tombs(raid, job.toBuilder().looseRunes(true).build()));
		assertEquals("arceuus", FightResult.book(raid));
		assertEquals(Set.of(ItemID.DEATHRUNE, ItemID.BLOODRUNE, ItemID.SOULRUNE), raid.getUtilityRunes());
		var prep = new ArrayList<List<Integer>>();
		var packed = FightResult.inventory(null, null, raid, prep, List.of(), List.of(), new HashMap<>());
		assertEquals(1, packed.size());
		assertTrue(packed.get(0).contains(ItemID.DIVINE_RUNE_POUCH));
		assertEquals(raid.getUtilityRunes(), prep.stream().map(c -> c.get(1)).collect(Collectors.toSet()));
		assertEquals(4, FightResult.inventory(null, null, raid, null, List.of(), List.of(), new HashMap<>()).size());
		raid.getUtilityRunes().addAll(List.of(ItemID.BOOK_OF_THE_DEAD, ItemID.BLOODRUNE, ItemID.FIRERUNE, ItemID.COSMICRUNE));
		assertEquals(24, RaidKit.tombs(raid, job));
	}

	private static FightPlanner.Result timedRoom(int group, int seconds, boolean salted)
	{
		var fight = Fights.get("tombs of amascut");
		var search = new FightPlanner.Searched(null, java.util.Map.of(), java.util.Map.of(), salted);
		var row = new FightPlanner.Row("test", "test", null, 0, null, null, null, List.of(), seconds, Dps.ZERO, search, 0, 0);
		return new FightPlanner.Result(fight, fight.getGroups().get(group), null,
			List.of(), 0, List.of(row), List.of(), 0, List.of(), List.of());
	}

	@Test
	public void supplySpiritAdaptsToActualPackedFoodRestoreShortfallAndSaltDemand()
	{
		var paths = List.of(timedRoom(0, 900, false), timedRoom(3, 481, true), timedRoom(5, 60, true));
		var raid = new FightPlanner.Result(Fights.get("tombs of amascut"), null, null,
			List.of(), 20, List.of(), List.of(), 0, List.of(), paths);
		var food = List.of(FightResult.FOOD, ItemID.SHARK);
		var cells = List.of(food, food, List.of(FightResult.RESTORE, ItemID._4DOSEPRAYERRESTORE));
		var normal = FightResult.spirit(raid, cells, List.of());
		assertTrue(normal, normal.contains("take Power") && normal.contains("take Life") && normal.contains("3 salt doses"));
		var prayer = new Supplies.Supply("Prayer potion", List.of(ItemID._4DOSEPRAYERRESTORE), 2);
		assertTrue(FightResult.spirit(raid, cells, List.of(prayer)).contains("Chaos if"));
		assertTrue(FightResult.spirit(raid.withToa(Set.of(Toa.SAFE)), cells, List.of()).contains("Chaos if"));
		for (var reduction : java.util.Map.of(Toa.SOME, "66%", Toa.LESS, "33%", Toa.NONE, "10%").entrySet())
		{
			var text = FightResult.spirit(raid.withToa(Set.of(reduction.getKey(), Toa.ADRENALINE)), List.of(), List.of());
			assertTrue(text, text.contains("Wardens take Power") && text.contains(reduction.getValue()) && text.contains("adrenaline"));
		}
	}

	@Test
	public void casterSpellsAndRunesAppearEvenWithoutMagicDamageRows()
	{
		List<Spell> spells = new ArrayList<>();
		for (String element : List.of("wind", "water", "earth", "fire"))
		{
			Spell spell = new Spell();
			spell.setName(element + " surge");
			spell.setSpellbook("standard");
			spells.add(spell);
		}
		ArchiveRole role = new ArchiveRole("Interrupts", spells, new Outfit(), 0, "No gear changes");
		var raid = new FightPlanner.Result(Fights.get("the fractured archive"), null, new Outfit(),
			List.of(), 0, List.of(), List.of(), 0, List.of(), List.of(), role, java.util.Set.of(),0);
		assertEquals("standard", FightResult.book(raid));
		assertEquals(spells, new ArrayList<>(FightResult.spells(raid).keySet()));
		var plugin = new BestGearSetupPlugin(null, Panels.saving(new HashMap<>()));
		var prep = new ArrayList<List<Integer>>();
		var inventory = FightResult.inventory(plugin, Account.builder().build(), raid, prep, List.of(), List.of(), new HashMap<>());
		assertEquals(3, prep.size());
		assertTrue(inventory.stream().anyMatch(c -> c.contains(ItemID.DIVINE_RUNE_POUCH)));
		var packed = Stream.concat(prep.stream(), inventory.stream())
			.filter(c -> !c.isEmpty() && c.get(0) == FightResult.SPELL && !c.contains(ItemID.DIVINE_RUNE_POUCH))
			.map(c -> c.get(1)).collect(Collectors.toSet());
		assertEquals(Set.of(ItemID.AIRRUNE, ItemID.FIRERUNE, ItemID.EARTHRUNE, ItemID.WATERRUNE, ItemID.WRATHRUNE), packed);
	}

	@Test
	public void raidFoodUsesHeldHunterMeatWithSharksAsAnAlternative()
	{
		var raid = new FightPlanner.Result(Fights.get("theatre of blood"), null, null,
			List.of(), 0, List.of(), List.of(), 0, List.of(), List.of());
		var plugin = new BestGearSetupPlugin(null, Panels.saving(new HashMap<>(Map.of("fillFood", "true"))));
		var stacks = Map.of(ItemID.ANTELOPEMOON_COOKED, 28L, ItemID.SHARK, 28L);
		var held = new OwnedItems.Snapshot(stacks.keySet(), stacks);
		var account = Account.builder().held(held).build();
		var packed = FightResult.inventory(plugin, account, raid, null, List.of(), List.of(), new HashMap<>());
		assertEquals(Packing.CELLS, packed.size());
		var food = List.of(FightResult.FOOD, ItemID.ANTELOPEMOON_COOKED, ItemID.SHARK);
		for (var cell : packed) assertEquals(food, cell);
	}

	@Test
	public void laterBoostsUseInventorySpaceBeforeRestores()
	{
		FightPlanner.Result raid = new FightPlanner.Result(Fights.get("theatre of blood"), null, null,
			List.of(), 0, List.of(), List.of(), 0, List.of(), List.of());
		HashMap<String, String> settings = new HashMap<>();
		settings.put("fillFood", "false");
		BestGearSetupPlugin plugin = new BestGearSetupPlugin(null, Panels.saving(settings));
		Account account = Account.builder().build();
		Potion ranging = new Potion();
		ranging.setId(ItemID._4DOSERANGERSPOTION);
		List<Potion> later = List.of(ranging, ranging);
		List<List<Integer>> preparation = new ArrayList<>();
		List<List<Integer>> boosts = FightResult.inventory(plugin, account, raid, preparation, List.of(), later, new HashMap<>());
		assertTrue(preparation.isEmpty());
		assertEquals(1, boosts.size());
		assertEquals(List.of(FightResult.BOOST, ranging.getId()), boosts.get(0).subList(0, 2));
		assertTrue(boosts.get(0).contains(ItemID._4DOSEDIVINERANGE));

		settings.put("fillFood", "true");
		List<List<Integer>> filled = FightResult.inventory(plugin, account, raid, preparation, List.of(), later, new HashMap<>());
		assertEquals(Packing.CELLS, filled.size());
		assertEquals(boosts.get(0), filled.get(0));
		assertTrue(filled.subList(1, filled.size()).stream().allMatch(cell -> cell.equals(List.of(FightResult.FOOD, ItemID.SHARK))));

		Supplies.Supply prayer = new Supplies.Supply("Prayer potion", List.of(ItemID._4DOSEPRAYERRESTORE), Packing.CELLS);
		List<List<Integer>> packed = FightResult.inventory(plugin, account, raid, null, List.of(prayer), later, new HashMap<>());
		assertEquals(Packing.CELLS, packed.size());
		assertEquals(boosts.get(0), packed.get(0));
		assertEquals(Packing.CELLS - 1, packed.stream().filter(cell -> cell.get(0) == FightResult.RESTORE).count());
	}
}

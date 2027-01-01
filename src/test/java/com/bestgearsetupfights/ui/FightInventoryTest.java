package com.bestgearsetupfights.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.bestgearsetupfights.BestGearSetupPlugin;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.data.Potion;
import com.bestgearsetupfights.data.Spell;
import com.bestgearsetupfights.plan.ArchiveRole;
import com.bestgearsetupfights.plan.FightPlanner;
import com.bestgearsetupfights.plan.Fights;
import com.bestgearsetupfights.plan.Packing;
import com.bestgearsetupfights.supplies.Supplies;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

public class FightInventoryTest
{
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
		var inventory = FightResult.inventory(plugin, Account.builder().build(), raid, prep, List.of(), List.of());
		assertEquals(3, prep.size());
		assertTrue(inventory.stream().anyMatch(c -> c.contains(ItemID.DIVINE_RUNE_POUCH)));
		var packed = Stream.concat(prep.stream(), inventory.stream())
			.filter(c -> !c.isEmpty() && c.get(0) == FightResult.SPELL && !c.contains(ItemID.DIVINE_RUNE_POUCH))
			.map(c -> c.get(1)).collect(Collectors.toSet());
		assertEquals(Set.of(ItemID.AIRRUNE, ItemID.FIRERUNE, ItemID.EARTHRUNE, ItemID.WATERRUNE, ItemID.WRATHRUNE), packed);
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
		List<List<Integer>> boosts = FightResult.inventory(plugin, account, raid, preparation, List.of(), later);
		assertTrue(preparation.isEmpty());
		assertEquals(1, boosts.size());
		assertEquals(List.of(FightResult.BOOST, ranging.getId()), boosts.get(0).subList(0, 2));
		assertTrue(boosts.get(0).contains(ItemID._4DOSEDIVINERANGE));

		settings.put("fillFood", "true");
		List<List<Integer>> filled = FightResult.inventory(plugin, account, raid, preparation, List.of(), later);
		assertEquals(Packing.CELLS, filled.size());
		assertEquals(boosts.get(0), filled.get(0));
		assertTrue(filled.subList(1, filled.size()).stream().allMatch(cell -> cell.equals(List.of(FightResult.FOOD, ItemID.SHARK))));

		Supplies.Supply prayer = new Supplies.Supply("Prayer potion", List.of(ItemID._4DOSEPRAYERRESTORE), Packing.CELLS);
		List<List<Integer>> packed = FightResult.inventory(plugin, account, raid, null, List.of(prayer), later);
		assertEquals(Packing.CELLS, packed.size());
		assertEquals(boosts.get(0), packed.get(0));
		assertEquals(Packing.CELLS - 1, packed.stream().filter(cell -> cell.get(0) == FightResult.RESTORE).count());
	}
}

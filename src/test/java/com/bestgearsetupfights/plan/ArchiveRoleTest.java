package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

public class ArchiveRoleTest
{
	private static Game data;
	private static FightSearch search;
	private static final Fights.Fight ARCHIVE = Fights.get("the fractured archive");

	@BeforeClass
	public static void load() throws Exception
	{
		OwnershipRules.init(RuneLiteAPI.GSON);
		data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		OwnershipRules.load();
		search = new FightSearch(RuneLiteAPI.GSON);
	}

	@AfterClass
	public static void stop()
	{
		search.stop();
	}

	private static Account account()
	{
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{4151, 12954, 9185, 9144, 4675, 4091, 4093, 4095, 4097, 4089, 1712, 6889, 2412,
			12002, 19544, 21006, 21018, 21021, 21024, 13235, 21791, 21793, 22323, 25985, 28313, 13576, 28262})
			gear.put(id, 1L);
		return Account.builder().mode(SearchMode.OWNED_ONLY).owned(OwnedItems.Snapshot.of(gear))
			.filters(Limits.builder().killSpecials(false).build()).build();
	}

	private static FightPlanner.Result plan(Account account, FightChoices choices, int slots) throws Exception
	{
		var job = FightSearch.Job.builder().data(data).account(account).fight(ARCHIVE).party(4)
			.switchSlots(slots).choices(choices).build();
		CompletableFuture<FightPlanner.Result> done = new CompletableFuture<>();
		search.start(job, gen -> new FightSearch.Listener()
		{
			public void progress(double fraction) {}
			public void done(FightPlanner.Result result, FightChoices resolved) {done.complete(result);}
			public void failed(Throwable failure) {done.completeExceptionally(failure);}
		});
		var result = done.get(2, TimeUnit.MINUTES);
		assertTrue(result.getSlots() <= slots);
		assertEquals(slots, result.getSlotLimit());
		var role = result.getRole();
		if (role != null)
		{
			var packed = FightPlan.items(result.getWorn());
			packed.addAll(result.getCarried());
			assertTrue(role.getSummary(), packed.containsAll(FightPlan.items(role.getOutfit())));
			assertTrue(packed.stream().allMatch(g -> account.getOwned().getIds().contains(g.getId())));
			var book = role.getSpells().get(0).getSpellbook();
			assertTrue(role.getSpells().stream().allMatch(s -> s.getSpellbook().equals(book)));
			for (var group : result.getGroups())
				for (var row : group.getRows())
					if (row.getOutfit() != null && row.getOutfit().getSpell() != null)
						assertEquals(book, row.getOutfit().getSpell().getSpellbook());
		}
		return result;
	}

	private static Spell spell(String name)
	{
		return data.getSpells().stream().filter(s -> s.getLowerName().equals(name)).findFirst().orElseThrow();
	}

	@Test
	public void corpseThresholdsFollowWikiRounding()
	{
		Outfit o = new Outfit();
		o.setSpell(spell("undead grasp"));
		assertEquals(75, ArchiveRole.minimum(o, 99, 0));
		assertEquals(50, ArchiveRole.minimum(o, 99, 25));
		o.set(Slot.WEAPON, data.findItem(28262));
		assertEquals(50, ArchiveRole.minimum(o, 99, 25));
		o.setSpell(spell("ice barrage"));
		assertEquals(63, ArchiveRole.minimum(o, 99, 0));
		assertEquals(40, ArchiveRole.minimum(o, 99, 25));
		o.setSpell(spell("water surge"));
		assertEquals(36, ArchiveRole.minimum(o, 99, 0));
		assertEquals(18, ArchiveRole.minimum(o, 99, 25));
		assertEquals(17, ArchiveRole.minimum(o, 96, 25));
	}

	@Test
	public void casterPacksFourSpellsAndRespectsLocksAndSpellFilters() throws Exception
	{
		var choices = FightChoices.NONE.withManual(true).withDagonCaster(true);
		var account = account().toBuilder().locks(Map.of(Slot.HANDS, Lock.empty())).build();
		var result = plan(account, choices, 12);
		var role = result.getRole();
		assertNotNull(result.getNotes().toString(), role);
		assertNull(role.getOutfit().get(Slot.HANDS));
		assertTrue(role.getSummary(), Maiden.bonus(role.getOutfit()) >= 75);
		assertEquals(Set.of("wind", "water", "earth", "fire"), role.getSpells().stream()
			.map(s -> s.getLowerName().split(" ")[0]).collect(Collectors.toSet()));
		var blocked = plan(account.toBuilder().spells(SpellFilter.parse("", "fire surge")).build(), choices, 12);
		assertNull(blocked.getRole());
		assertTrue(blocked.getNotes().stream().anyMatch(s -> s.contains("four standard elements")));
		assertNull(plan(account.toBuilder().excludedSpellbooks(Set.of("standard")).build(), choices, 12).getRole());
		var poor = account.toBuilder().owned(OwnedItems.Snapshot.of(Map.of(9185, 1L, 9144, 1L, 4151, 1L))).build();
		assertNull(plan(poor, choices.withBoss(0), 0).getRole());
		var rich = plan(account, choices.withBoss(0), 0);
		if (rich.getRole() != null) assertEquals(0, rich.getRole().getSwitches());
	}

	@Test
	public void automaticRoutesHonourPossibleRolesAndAvoidBlockedOnes() throws Exception
	{
		var account = account().toBuilder().excludedSpellbooks(Set.of("ancient", "arceuus")).build();
		var choices = FightChoices.NONE.withXarthFreezer(true);
		var result = plan(account, choices, 12);
		assertNotNull(result.getNotes().toString(), result.getRole());
		assertEquals(List.of(spell("water surge")), result.getRole().getSpells());
		var blocked = plan(account.toBuilder().spells(SpellFilter.parse("", "fire surge")).build(), choices, 12);
		assertNull(blocked.getRole());
		assertTrue(blocked.getGroups().stream().anyMatch(g -> g.getGroup().getLabel().equals("Dagon'hai")));
	}

	@Test
	public void freezerUsesLegalBookAndFewestSwitches() throws Exception
	{
		var choices = FightChoices.NONE.withManual(true).withIncluded(5, false).withXarthFreezer(true);
		var account = account().toBuilder().excludedSpellbooks(Set.of("standard", "arceuus")).build();
		var result = plan(account, choices, 8);
		var role = result.getRole();
		assertNotNull(result.getNotes().toString(), role);
		assertEquals(List.of(spell("ice barrage")), role.getSpells());
		var kit = role.getOutfit();
		assertTrue(role.getSummary(), Maiden.bonus(kit) >= ArchiveRole.minimum(kit, 99, 25));
		var room = result.getGroups().stream().filter(g -> g.getGroup().getLabel().equals("Xarth")).findFirst().orElseThrow();
		var base = room.getRows().get(1).getOutfit();
		for (Gear change : FightPlan.changed(base, kit))
		{
			Outfit less = kit.copy();
			less.set(change.getSlot(), base.get(change.getSlot()));
			if (less.getWeapon().isTwoHanded()) less.set(Slot.SHIELD, null);
			assertTrue(role.getSummary(), Maiden.bonus(less) < ArchiveRole.minimum(less, 99, 25));
		}
		assertNull(plan(account.toBuilder().excludedSpellbooks(Set.copyOf(FightSearch.SPELLBOOKS)).build(), choices, 8).getRole());
	}
}

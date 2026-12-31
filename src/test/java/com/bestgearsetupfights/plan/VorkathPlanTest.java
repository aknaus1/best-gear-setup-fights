package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Levels;
import com.bestgearsetupfights.calc.Limits;
import com.bestgearsetupfights.calc.SpellFilter;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.data.Game;
import com.bestgearsetupfights.data.OwnershipRules;
import com.bestgearsetupfights.data.WikiData;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.runelite.api.gameval.ItemID;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

public class VorkathPlanTest
{
	private static Game data;
	private final FightSearch search = new FightSearch(RuneLiteAPI.GSON);

	@BeforeClass
	public static void load() throws Exception
	{
		OwnershipRules.init(RuneLiteAPI.GSON);
		data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
	}

	@After
	public void stop()
	{
		search.stop();
	}

	private Account owning(int... extra)
	{
		Map<Integer, Long> items = new HashMap<>(Map.of(9185, 1L, 9144, 200L, 1540, 1L));
		for (int id : extra)
		{
			items.put(id, 1L);
		}
		return Account.builder().owned(OwnedItems.Snapshot.of(items)).build();
	}

	private FightPlanner.Result plan(Account account, int slots, FightChoices choices) throws Exception
	{
		CompletableFuture<FightPlanner.Result> done = new CompletableFuture<>();
		search.start(FightSearch.Job.builder().data(data).fight(Fights.get("vorkath")).account(account)
			.choices(choices).maxSwitches(slots).switchSlots(slots).build(), gen -> new FightSearch.Listener()
		{
			public void progress(double fraction) {}
			public void failed(Throwable error) { done.completeExceptionally(error); }
			public void done(FightPlanner.Result result, FightChoices layout) { done.complete(result); }
		});
		return done.get(60, TimeUnit.SECONDS);
	}

	@Test
	public void castsOnWornCrossbowWithZeroSwitchesEvenWhenThrallsAreAvailable() throws Exception
	{
		FightPlanner.Result plan = plan(owning(ItemID.BOOK_OF_THE_DEAD).toBuilder().thrall(true).build(), 0, FightChoices.NONE);
		FightPlanner.Row spawn = plan.getRows().get(1);
		assertEquals(0, plan.getSlots());
		assertEquals("crumble undead", spawn.getOutfit().getSpell().getLowerName());
		assertTrue(spawn.getOutfit().getStyle().isManualCast());
		assertEquals(9185, spawn.getOutfit().getWeapon().getId());
		assertEquals(38, spawn.getStats().getMaxHit());
		assertEquals(2 * 5 * 0.6 / spawn.getStats().getAccuracy(), spawn.getSeconds(), 1e-8);
		assertTrue(plan.getSpecs().stream().noneMatch(spec -> spec.getRow() == 1));
		assertNull(spawn.getSearched().getEngine().thrall());
	}

	@Test
	public void neverPacksMagicGearForAHandCastThatIsAlreadyReliable() throws Exception
	{
		FightPlanner.Result result = plan(owning(6914, 4712, 4714, 6918, 6889, 22292), 7,
			FightChoices.NONE.withStyle(0, Style.Type.RANGED));
		FightPlanner.Row spawn = result.getRows().get(1);
		assertEquals("crumble undead", spawn.getOutfit().getSpell().getLowerName());
		assertTrue(spawn.getSwitchedIn().isEmpty());
		assertEquals(6 / spawn.getStats().getAccuracy(), spawn.getSeconds(), 1e-8);
	}

	@Test
	public void respectsRestrictionsAndManualPicks() throws Exception
	{
		Account base = owning();
		Account blocked = base.toBuilder().spells(SpellFilter.parse("crumble undead", "")).build();
		Account noStandard = base.toBuilder().excludedSpellbooks(Set.of("standard")).build();
		assertTrue(plan(noStandard, 0, FightChoices.NONE).getNotes().stream().anyMatch(n -> n.contains("Standard")));
		assertTrue(plan(blocked, 0, FightChoices.NONE).getNotes().stream().anyMatch(n -> n.contains("blocked")));
		for (Account account : new Account[]{blocked, noStandard,
			base.toBuilder().filters(Limits.builder().styles(Set.of(Style.Type.RANGED)).build()).build(),
			base.toBuilder().levels(new Levels(99, 99, 99, 99, 38, 99, 99, 99)).build(),
			base.toBuilder().filters(Limits.builder().preventManualCast(true).build()).build()})
		{
			FightPlanner.Row spawn = plan(account, 0, FightChoices.NONE).getRows().get(1);
			assertTrue(Double.isFinite(spawn.getSeconds()));
			assertTrue(spawn.getOutfit().getSpell() == null
				|| !"crumble undead".equals(spawn.getOutfit().getSpell().getLowerName()));
		}
		assertEquals(Style.Type.RANGED, plan(base, 0, FightChoices.NONE.withStyle(1, Style.Type.RANGED)).getRows().get(1).getTab());
	}

	@Test
	public void unavailableRangedWeaponRestoresAutoCrumbleButOwnedCrossbowKeepsRanged() throws Exception
	{
		Account account = owning();
		FightChoices boss = FightChoices.NONE.withStyle(0, Style.Type.RANGED);
		FightPlanner.Row automatic = plan(account, 0, boss).getRows().get(1);
		assertEquals("crumble undead", automatic.getOutfit().getSpell().getLowerName());

		FightPlanner.Row ranged = plan(account, 0, boss.withWeapon(1, Style.Type.RANGED, 9185)).getRows().get(1);
		assertEquals(Style.Type.RANGED, ranged.getPicked());
		assertEquals(Style.Type.RANGED, ranged.getTab());
		assertEquals(9185, ranged.getOutfit().getWeapon().getId());
		assertNull(ranged.getOutfit().getSpell());

		// The Armadyl crossbow is unavailable, but Ranged itself is still a valid option.
		FightChoices unavailable = boss.withWeapon(1, Style.Type.RANGED, 11785);
		FightPlanner.Row fallback = plan(account, 0, unavailable).getRows().get(1);
		assertNull(fallback.getPicked());
		assertEquals(Style.Type.MAGIC, fallback.getTab());
		assertEquals(automatic.getOutfit().getSpell(), fallback.getOutfit().getSpell());
		assertEquals(automatic.getSeconds(), fallback.getSeconds(), 1e-8);

		Account blocked = account.toBuilder().excludedSpellbooks(Set.of("standard")).build();
		FightPlanner.Result restricted = plan(blocked, 0, unavailable);
		assertTrue(restricted.getNotes().stream().anyMatch(n -> n.contains("Standard")));
		assertTrue(Double.isFinite(restricted.getRows().get(1).getSeconds()));
		assertTrue(plan(blocked, 0, boss.withWeapon(1, Style.Type.RANGED, 9185)).getNotes().stream()
			.noneMatch(n -> n.contains("Crumble Undead")));
	}

	@Test
	public void fallbackAfterAnImpossibleStaffPickIncludesMissChance() throws Exception
	{
		FightChoices pick = FightChoices.NONE.withStyle(0, Style.Type.RANGED).withWeapon(1, Style.Type.MAGIC, 4170);
		FightPlanner.Result result = plan(owning(), 0, pick);
		FightPlanner.Row spawn = result.getRows().get(1);
		assertNull(spawn.getPicked());
		assertEquals("crumble undead", spawn.getOutfit().getSpell().getLowerName());
		assertEquals(6 / spawn.getStats().getAccuracy(), spawn.getSeconds(), 1e-8);
	}

	@Test
	public void carriesAnAutocastingStaffOnlyIfItFits() throws Exception
	{
		Account account = owning(4170).toBuilder().filters(Limits.builder().preventManualCast(true).build()).build();
		FightChoices pick = FightChoices.NONE.withStyle(0, Style.Type.RANGED);
		FightPlanner.Row spawn = plan(account, 1, pick).getRows().get(1);
		assertEquals("crumble undead", spawn.getOutfit().getSpell().getLowerName());
		assertFalse(spawn.getOutfit().getStyle().isManualCast());
		assertEquals(4170, spawn.getOutfit().getWeapon().getId());
		assertEquals(Style.Type.RANGED, plan(account, 0, pick).getRows().get(1).getTab());
	}
}

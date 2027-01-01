package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Levels;
import com.bestgearsetupfights.calc.Limits;
import com.bestgearsetupfights.calc.Lock;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.WeaponHands;
import com.bestgearsetupfights.data.Game;
import com.bestgearsetupfights.data.OwnershipRules;
import com.bestgearsetupfights.data.Slot;
import com.bestgearsetupfights.data.WikiData;
import com.bestgearsetupfights.supplies.RaidFood;
import com.bestgearsetupfights.supplies.RaidPrayer;
import com.bestgearsetupfights.supplies.Supplies;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.runelite.api.gameval.ItemID;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

public class ToaSuppliesTest
{
	private static final int SUN = ItemID.KERIS_PARTISAN_SUN;
	private static final int BREW = ItemID._4DOSEPOTIONOFSARADOMIN;
	private static Game data;
	private static FightSearch search;
	private static Account account;

	@BeforeClass
	public static void load() throws Exception
	{
		OwnershipRules.init(RuneLiteAPI.GSON);
		data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		OwnershipRules.load();
		search = new FightSearch(RuneLiteAPI.GSON);
		account = Account.builder().mode(SearchMode.OWNED_ONLY).owned(OwnedItems.Snapshot.of(
			Map.of(SUN, 1L, 4151, 1L, 11907, 1L, 9185, 1L, 9144, 100L, BREW, 8L, ItemID.SHARK, 4L)))
			.filters(Limits.builder().killSpecials(false).build()).build();
	}

	@AfterClass
	public static void stop()
	{
		search.stop();
	}

	@Test
	public void foodAndBrewsAreRestrictedIndependently()
	{
		var restores = List.of(new Supplies.Supply("Super restore", List.of(ItemID._4DOSE2RESTORE), 2));
		var food = RaidFood.forSlots(8, account, List.of(), restores, Set.of(Toa.DEHYDRATION));
		assertEquals(8, food.stream().mapToInt(Supplies.Supply::getCount).sum());
		assertTrue(food.stream().allMatch(s -> s.getIds().stream().allMatch(Supplies::isFood)));
		var brews = RaidFood.forSlots(8, account, List.of(), restores, Set.of(Toa.DIET));
		assertEquals(1, brews.size());
		assertEquals(2, brews.get(0).getCount());
		assertEquals(BREW, (int) brews.get(0).getIds().get(0));
		assertEquals(1, RaidFood.forSlots(1, account, List.of(), restores, Set.of(Toa.DIET)).get(0).getCount());
		assertTrue(RaidFood.forSlots(8, account, List.of(), restores, Set.of(Toa.DIET, Toa.DEHYDRATION)).isEmpty());
		assertTrue(RaidFood.forSlots(8, account, List.of(), restores, Set.of()).stream()
			.anyMatch(s -> s.getIds().contains(BREW)));
	}

	@Test
	public void healingReservesARealGearSlotAndFiftyPrayerEvenWithoutDamageSpecs() throws Exception
	{
		var raid = plan(account, 4);
		assertTrue(raid.getNotes().toString(), raid.getToa().contains(Toa.HEAL));
		assertTrue(raid.getSlots() <= 4);
		assertEquals(1, Packing.cells(raid).stream().filter(data.findItem(SUN)::equals).count()
			+ (data.findItem(SUN).equals(raid.getWorn().getWeapon()) ? 1 : 0));
		// One pre-Wardens room drains 60 of 99 points. The heal pushes the total to 110.
		assertTrue(RaidPrayer.TOA.restores(raid.withToa(Set.of()), account, room -> 60).isEmpty());
		assertEquals(1, RaidPrayer.TOA.restores(raid, account, room -> 60).get(0).getCount());
		assertTrue(RaidPrayer.TOA.restores(raid, account, room -> 49).isEmpty());
		assertEquals(1, RaidPrayer.TOA.restores(raid.withToa(Set.of(Toa.HEAL, Toa.EXTRA)), account, room -> 0).get(0).getCount());
		assertTrue(RaidPrayer.TOA.restores(raid.withToa(Set.of(Toa.EXTRA)), account, room -> 49).isEmpty());
	}

	@Test
	public void unavailableHealCannotConsumePrayerOrEnergy() throws Exception
	{
		for (var raid : List.of(
			plan(account.toBuilder().excluded(Set.of(SUN)).build(), 4),
			plan(account.toBuilder().levels(new Levels(99, 99, 99, 99, 99, 49, 99, 99)).build(), 4),
			plan(account.toBuilder().locks(Map.of(Slot.WEAPON, Lock.item(4151))).build(), 4),
			plan(account.toBuilder().filters(Limits.builder().weaponHands(WeaponHands.TWO_HANDED).build()).build(), 4),
			plan(account.toBuilder().mode(SearchMode.BUDGET).budget(0)
				.owned(OwnedItems.Snapshot.of(Map.of(4151, 1L))).build(), 4),
			plan(account, 0)))
		{
			assertFalse(raid.getToa().contains(Toa.HEAL));
			assertTrue(raid.getNotes().stream().anyMatch(n -> n.contains("No heal reserved")));
			assertTrue(raid.getSlots() <= raid.getSlotLimit());
		}
	}

	private static FightPlanner.Result plan(Account player, int slots) throws Exception
	{
		var choices = FightChoices.NONE.withManual(true).withToa(Set.of(Toa.HEAL));
		for (int i = 0; i < 4; i++)
			choices = choices.withIncluded(i, false);
		var job = FightSearch.Job.builder().data(data).fight(Fights.get("tombs of amascut"))
			.account(player).choices(choices).switchSlots(slots).raidLevel(300).build();
		var done = new CompletableFuture<FightPlanner.Result>();
		search.start(job, gen -> new FightSearch.Listener()
		{
			public void progress(double fraction) { }
			public void done(FightPlanner.Result result, FightChoices resolved) { done.complete(result); }
			public void failed(Throwable e) { done.completeExceptionally(e); }
		});
		return done.get(2, TimeUnit.MINUTES);
	}
}

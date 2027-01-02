package com.bestgearsetupfights.account;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.bestgearsetupfights.FightsConfig;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.OwnershipRules;
import com.bestgearsetupfights.data.WikiData;
import java.util.*;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

public class OwnedItemsTest
{
	private static final int WHIP = 4151;
	private static final int DEFENDER = 12954;
	/** A bank placeholder of the whip. */
	private static final int PLACEHOLDER = 99999;
	private static final int SHARK = 385;
	private static final int COINS = 995;

	/** The RuneScape profile's saved values. */
	private final Map<String, String> profile = new HashMap<>();
	private OwnedItems owned;

	@BeforeClass
	public static void rules()
	{
		OwnershipRules.init(RuneLiteAPI.GSON);
	}

	@Before
	public void setUp()
	{
		ConfigManager config = mock(ConfigManager.class);
		when(config.getRSProfileConfiguration(eq(FightsConfig.GROUP), anyString())).thenAnswer(a -> profile.get(a.<String>getArgument(1)));
		doAnswer(a -> profile.put(a.getArgument(1), a.getArgument(2))).when(config)
			.setRSProfileConfiguration(eq(FightsConfig.GROUP), anyString(), any());
		ItemManager items = mock(ItemManager.class);
		when(items.canonicalize(anyInt())).thenAnswer(a -> a.getArgument(0));
		when(items.getItemComposition(anyInt())).thenAnswer(a ->
		{
			ItemComposition composition = mock(ItemComposition.class);
			when(composition.getPlaceholderTemplateId()).thenReturn(a.<Integer>getArgument(0) == PLACEHOLDER ? 14401 : -1);
			return composition;
		});
		owned = new OwnedItems(config, items);
		owned.load();
	}

	private static ItemContainer container(int... idsAndQuantities)
	{
		Item[] items = new Item[idsAndQuantities.length / 2];
		for (int i = 0; i < items.length; i++)
		{
			items[i] = new Item(idsAndQuantities[2 * i], idsAndQuantities[2 * i + 1]);
		}
		ItemContainer container = mock(ItemContainer.class);
		when(container.getItems()).thenReturn(items);
		return container;
	}

	@Test
	public void aTransferIsPublishedOnceItSettles()
	{
		owned.onContainerChanged(InventoryID.BANK, container(WHIP, 1, PLACEHOLDER, 0, -1, 0));
		assertFalse("first tick: not settled", owned.settle());
		assertTrue(owned.capture(SearchMode.OWNED_ONLY).getIds().isEmpty());
		assertTrue("second tick: the same totals", owned.settle());
		assertEquals(Collections.singletonMap(WHIP, 1L), owned.capture(SearchMode.OWNED_ONLY).getQuantities());
		assertTrue(owned.capture(SearchMode.OWNED_ONLY).getIds().contains(WHIP));
		assertFalse("nothing moved", owned.settle());

		// Withdrawn: the bank empties on one tick and the inventory fills on the next, so nothing looks lost.
		owned.onContainerChanged(InventoryID.BANK, container());
		owned.settle();
		owned.onContainerChanged(InventoryID.INV, container(WHIP, 1, DEFENDER, 1));
		owned.settle();
		assertEquals(Collections.singletonMap(WHIP, 1L), owned.capture(SearchMode.OWNED_ONLY).getQuantities());
		assertTrue(owned.settle());
		Map<Integer, Long> both = new HashMap<>();
		both.put(WHIP, 1L);
		both.put(DEFENDER, 1L);
		assertEquals(both, owned.capture(SearchMode.OWNED_ONLY).getQuantities());
		assertEquals(both, owned.capture(SearchMode.INVENTORY_ONLY).getQuantities());
	}

	@Test
	public void containersAreSavedPerProfileAndLoadedBack()
	{
		owned.onContainerChanged(InventoryID.BANK, container(WHIP, 1));
		owned.onContainerChanged(InventoryID.LOOTING_BAG, container(DEFENDER, 2, DEFENDER, 1));
		owned.onContainerChanged(123, container(11802, 1));
		assertEquals("4151:1", profile.get("ownedBank"));
		assertEquals("owned or not: a search reads no stacks", "12954:1", profile.get("ownedLootingBag"));
		assertEquals(2, profile.size());

		owned.load();
		Map<Integer, Long> expected = new HashMap<>();
		expected.put(WHIP, 1L);
		expected.put(DEFENDER, 1L);
		assertEquals(expected, owned.capture(SearchMode.UNLIMITED).getQuantities());
		assertTrue("carried only", owned.capture(SearchMode.INVENTORY_ONLY).getIds().isEmpty());
	}

	@Test
	public void aContainerIsWrittenOnlyWhenItDiffersFromWhatTheProfileHolds()
	{
		ConfigManager config = mock(ConfigManager.class);
		when(config.getRSProfileConfiguration(eq(FightsConfig.GROUP), anyString())).thenAnswer(a -> profile.get(a.<String>getArgument(1)));
		doAnswer(a -> profile.put(a.getArgument(1), a.getArgument(2))).when(config)
			.setRSProfileConfiguration(eq(FightsConfig.GROUP), anyString(), any());
		ItemManager items = mock(ItemManager.class);
		when(items.canonicalize(anyInt())).thenAnswer(a -> a.getArgument(0));
		ItemComposition plain = mock(ItemComposition.class);
		when(plain.getPlaceholderTemplateId()).thenReturn(-1);
		when(items.getItemComposition(anyInt())).thenReturn(plain);
		profile.put("ownedBank", "4151:1,12954:1");
		OwnedItems fresh = new OwnedItems(config, items);

		// Read before the saved containers load, e.g. the first event after a start: the profile already holds it.
		fresh.onContainerChanged(InventoryID.BANK, container(DEFENDER, 2, WHIP, 1));
		verify(config, never()).setRSProfileConfiguration(anyString(), anyString(), any());
		fresh.onContainerChanged(InventoryID.BANK, container(WHIP, 1));
		verify(config, times(1)).setRSProfileConfiguration(FightsConfig.GROUP, "ownedBank", "4151:1");
		fresh.onContainerChanged(InventoryID.BANK, container(WHIP, 1));
		verify(config, times(1)).setRSProfileConfiguration(anyString(), anyString(), any());
	}

	/** Food, coins and loot change nothing a search reads, so they are neither saved nor published. */
	@Test
	public void onlyWhatASearchReadsIsKeptSavedAndPublished()
	{
		// Saved before the catalogue loaded, with everything in it: still read, and kept until the catalogue is known.
		profile.put("ownedBank", "4151:1,385:20,995:1000000");
		owned.onContainerChanged(InventoryID.INV, container(SHARK, 3));
		assertEquals("385:1", profile.get("ownedInventory"));
		owned.catalogue(new HashSet<>(Arrays.asList(WHIP, DEFENDER)));
		owned.load();
		assertEquals(Collections.singletonMap(WHIP, 1L), owned.capture(SearchMode.OWNED_ONLY).getQuantities());

		owned.onContainerChanged(InventoryID.INV, container(SHARK, 2, COINS, 50));
		owned.onContainerChanged(InventoryID.INV, container(SHARK, 1, COINS, 75, WHIP, 1));
		owned.settle();
		assertTrue(owned.settle());
		// The first read since the load saves the bank whole, an older save having been cut.
		owned.onContainerChanged(InventoryID.BANK, container(SHARK, 3, WHIP, 1));
		assertEquals("385:1,4151:1", profile.get("ownedBank"));
		Map<String, String> saved = new HashMap<>(profile);
		owned.onContainerChanged(InventoryID.INV, container(COINS, 99, WHIP, 1));
		owned.onContainerChanged(InventoryID.BANK, container(SHARK, 4, WHIP, 1));
		assertEquals("nothing new to save", saved, profile);
		assertFalse("nothing moved", owned.settle());
		assertFalse(owned.settle());
	}

	@Test
	public void standaloneFoodFollowsContainersWithoutChangingGearSearches() throws Exception
	{
		owned.catalogue(WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON));
		int meat = ItemID.ANTELOPEMOON_COOKED;
		owned.onContainerChanged(InventoryID.BANK, container(WHIP, 1, meat, 20, ItemID.BURNT_ANTELOPE, 3));
		owned.publish();
		var gear = owned.capture(SearchMode.OWNED_ONLY);
		assertEquals(Set.of(WHIP), gear.getQuantities().keySet());
		assertEquals(Set.of(WHIP, meat), owned.withFood(SearchMode.OWNED_ONLY).getQuantities().keySet());
		assertFalse(owned.withFood(SearchMode.INVENTORY_ONLY).getIds().contains(meat));
		assertTrue(owned.relevant(held(meat, SHARK), 100).isEmpty());

		owned.onContainerChanged(InventoryID.BANK, container(WHIP, 1, SHARK, 4));
		owned.onContainerChanged(InventoryID.INV, container(meat, 2));
		owned.settle();
		owned.settle();
		assertSame(gear, owned.capture(SearchMode.OWNED_ONLY));
		assertEquals(Set.of(meat), owned.withFood(SearchMode.INVENTORY_ONLY).getQuantities().keySet());
		owned.onContainerChanged(InventoryID.INV, container());
		owned.load();
		assertEquals(Set.of(WHIP, SHARK), owned.withFood(SearchMode.OWNED_ONLY).getQuantities().keySet());
	}

	@Test
	public void keepsEarnedUpgradeBasesEvenWhenTheyAreNotEquipment() throws Exception
	{
		owned.catalogue(WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON));
		int bonecrusher = 13116;
		assertTrue(owned.relevant(held(bonecrusher)).containsKey(bonecrusher));
		for (int id : OwnershipRules.upgradeBaseIds())
		{
			assertTrue("upgrade base " + id, owned.relevant(held(id)).containsKey(id));
		}
	}

	@Test
	public void raidBoostsDoNotChangeHostedOrStandaloneGear() throws Exception
	{
		owned.catalogue(WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON));
		var gear = held(WHIP, 2428);
		var expected = owned.relevant(gear, 100);
		owned.onContainerChanged(InventoryID.INV, container(WHIP, 1, 2428, 1));
		owned.publish();
		var plan = owned.capture(SearchMode.OWNED_ONLY);
		for (int id : List.of(27345, 27343, 20988, 20992, 20996))
		{
			assertEquals("hosted " + id, expected, owned.relevant(held(WHIP, 2428, id), 100));
			owned.onContainerChanged(InventoryID.INV, container(WHIP, 1, 2428, 1, id, 1));
			owned.settle();
			owned.settle();
			assertEquals("standalone " + id, plan, owned.capture(SearchMode.OWNED_ONLY));
			assertEquals("carried " + id, plan, owned.capture(SearchMode.INVENTORY_ONLY));
		}
		assertTrue("ordinary potions still matter", expected.containsKey(2428));
	}

	@Test
	public void anotherDoseOrChargeOfAnItemChangesNothingASearchSees() throws Exception
	{
		owned.catalogue(OwnedItems.readable(WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON)));
		// Attack potion(3) and (4), amulet of glory(1) and (4).
		Map<Integer, Long> some = owned.relevant(held(WHIP, 121, 1706, SHARK, COINS));
		Map<Integer, Long> more = owned.relevant(held(WHIP, 2428, 1712, SHARK));
		assertEquals("a sip or a teleport is no change", some, more);
		assertTrue(some.containsKey(WHIP));
		assertFalse(some.containsKey(SHARK));
		assertFalse(some.containsKey(COINS));
		assertEquals(Collections.singleton(1L), new HashSet<>(some.values()));
		assertFalse("the potion counts", owned.relevant(held(121)).isEmpty());
		assertFalse("the amulet counts", owned.relevant(held(1706)).isEmpty());
		assertNotEquals("gear gained is a change", some, owned.relevant(held(WHIP, 121)));
	}

	private static Map<Integer, Long> held(int... ids)
	{
		Map<Integer, Long> held = new HashMap<>();
		for (int id : ids)
		{
			held.put(id, 5L);
		}
		return held;
	}

	@Test
	public void theBankIsKnownOnceReadOrSaved()
	{
		assertFalse(owned.isBankKnown());
		owned.onContainerChanged(InventoryID.INV, container(WHIP, 1));
		assertFalse(owned.isBankKnown());
		owned.settle();
		owned.settle();
		owned.onContainerChanged(InventoryID.BANK, container());
		assertFalse(owned.isBankKnown());
		assertFalse(owned.settle());
		owned.setManual(DEFENDER, true);
		assertFalse(owned.settle());
		assertFalse(owned.isBankKnown());
		assertTrue(owned.settle());
		assertTrue(owned.isBankKnown());
		owned.load();
		assertTrue("saved for the profile", owned.isBankKnown());
		profile.clear();
		owned.load();
		assertFalse("another profile's", owned.isBankKnown());
	}

	/** Saved whole: gear a data update adds to the catalogue is found in what was saved before it. */
	@Test
	public void gearTheCatalogueGainsIsFoundInTheSave()
	{
		owned.catalogue(Collections.singleton(WHIP));
		owned.onContainerChanged(InventoryID.BANK, container(WHIP, 1, DEFENDER, 1));
		assertEquals("4151:1,12954:1", profile.get("ownedBank"));
		owned.catalogue(new HashSet<>(Arrays.asList(WHIP, DEFENDER)));
		owned.load();
		assertEquals(Set.of(WHIP, DEFENDER), owned.capture(SearchMode.OWNED_ONLY).getQuantities().keySet());
	}

	@Test
	public void itemsMarkedOwnedByHandAreOwnedAndSaved()
	{
		owned.setManual(WHIP, true);
		assertTrue(owned.isManual(WHIP));
		assertEquals(Set.of(WHIP), owned.capture(SearchMode.OWNED_ONLY).getQuantities().keySet());
		assertTrue("not carried", owned.capture(SearchMode.INVENTORY_ONLY).getIds().isEmpty());
		owned.load();
		assertTrue("saved for the profile", owned.isManual(WHIP));
		owned.setHosted(true);
		assertFalse("Best Gear Setup's marks are in use", owned.isManual(WHIP));
		owned.setHosted(false);
		owned.setManual(WHIP, false);
		assertFalse(owned.isManual(WHIP));
		assertTrue(owned.capture(SearchMode.OWNED_ONLY).getIds().isEmpty());
	}

	/** Glory (4) marked: after a restart, taking the mark back leaves no other charge owned. */
	@Test
	public void aMarkTakenBackAfterARestartIsGone() throws Exception
	{
		owned.catalogue(OwnedItems.readable(WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON)));
		owned.setManual(1712, true);
		owned.load();
		owned.setManual(1712, false);
		assertTrue(owned.capture(SearchMode.OWNED_ONLY).getQuantities().isEmpty());
	}

	@Test
	public void corruptSavedEntriesAreSkipped()
	{
		assertEquals(Collections.singletonMap(WHIP, 3L), OwnedItems.parse("4151:2,x:1,4151,12954:0,:"));
		assertTrue(OwnedItems.parse(null).isEmpty());
	}
}

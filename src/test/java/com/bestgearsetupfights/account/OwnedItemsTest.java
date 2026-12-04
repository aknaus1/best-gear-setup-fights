package com.bestgearsetupfights.account;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.bestgearsetupfights.FightsConfig;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.OwnershipRules;
import java.util.*;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.gameval.InventoryID;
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
		assertEquals("12954:3", profile.get("ownedLootingBag"));
		assertEquals(2, profile.size());

		owned.load();
		Map<Integer, Long> expected = new HashMap<>();
		expected.put(WHIP, 1L);
		expected.put(DEFENDER, 3L);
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
		profile.put("ownedBank", "4151:1,12954:2");
		OwnedItems fresh = new OwnedItems(config, items);

		// Read before the saved containers load, e.g. the first event after a start: the profile already holds it.
		fresh.onContainerChanged(InventoryID.BANK, container(DEFENDER, 2, WHIP, 1));
		verify(config, never()).setRSProfileConfiguration(anyString(), anyString(), any());
		fresh.onContainerChanged(InventoryID.BANK, container(WHIP, 1));
		verify(config, times(1)).setRSProfileConfiguration(FightsConfig.GROUP, "ownedBank", "4151:1");
		fresh.onContainerChanged(InventoryID.BANK, container(WHIP, 1));
		verify(config, times(1)).setRSProfileConfiguration(anyString(), anyString(), any());
	}

	@Test
	public void corruptSavedEntriesAreSkipped()
	{
		assertEquals(Collections.singletonMap(WHIP, 3L), OwnedItems.parse("4151:2,x:1,4151,12954:0,:"));
		assertTrue(OwnedItems.parse(null).isEmpty());
	}
}

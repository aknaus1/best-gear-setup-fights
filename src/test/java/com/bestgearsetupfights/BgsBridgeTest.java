package com.bestgearsetupfights;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.Slot;
import java.util.*;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Before;
import org.junit.Test;

/** The client side of Best Gear Setup's extension messages, driven as Best Gear Setup sends them. */
public class BgsBridgeTest
{
	private final List<PluginMessage> posted = new ArrayList<>();
	private FightsPlugin plugin;

	@Before
	public void start() throws Exception
	{
		com.bestgearsetupfights.data.OwnershipRules.init(RuneLiteAPI.GSON);
		plugin = new FightsPlugin();
		plugin.client = mock(Client.class);
		when(plugin.client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		plugin.clientThread = new ClientThread()
		{
			@Override
			public void invoke(Runnable r)
			{
				r.run();
			}

			@Override
			public void invokeLater(Runnable r)
			{
				r.run();
			}
		};
		plugin.clientToolbar = mock(ClientToolbar.class);
		plugin.configManager = mock(ConfigManager.class);
		plugin.itemManager = mock(ItemManager.class);
		plugin.eventBus = new EventBus()
		{
			@Override
			public void post(Object event)
			{
				if (event instanceof PluginMessage)
				{
					posted.add((PluginMessage) event);
				}
			}
		};
		plugin.config = new FightsConfig()
		{
		};
		plugin.gson = RuneLiteAPI.GSON;
		plugin.ownedItems = new OwnedItems(plugin.configManager, plugin.itemManager);
		SwingUtilities.invokeAndWait(plugin::startUp);
	}

	private void receive(String namespace, String name, Object... keysAndValues) throws Exception
	{
		Map<String, Object> data = new HashMap<>();
		for (int i = 0; i < keysAndValues.length; i += 2)
		{
			data.put((String) keysAndValues[i], keysAndValues[i + 1]);
		}
		SwingUtilities.invokeAndWait(() -> plugin.bridge.onPluginMessage(new PluginMessage(namespace, name, data)));
	}

	/** Best Gear Setup moves the content into its own panel before it says "hosted". */
	private JPanel host() throws Exception
	{
		JPanel host = new JPanel();
		SwingUtilities.invokeAndWait(() -> host.add(plugin.panel.getView()));
		receive("bestgearsetupfights", "hosted", "version", 1);
		return host;
	}

	private void assertOffered(int from)
	{
		PluginMessage offer = posted.get(from);
		assertEquals("bestgearsetup", offer.getNamespace());
		assertEquals("extension", offer.getName());
		assertEquals(Integer.valueOf(1), offer.getData().get("version"));
		assertEquals("bestgearsetupfights", offer.getData().get("id"));
		assertEquals("Fights", offer.getData().get("title"));
		assertSame(plugin.panel.getView(), offer.getData().get("component"));
		PluginMessage ask = posted.get(from + 1);
		assertEquals("account", ask.getName());
		assertEquals(Map.of("version", 1, "reply", "bestgearsetupfights"), ask.getData());
	}

	@Test
	public void offersOnStartAndOnReady() throws Exception
	{
		verify(plugin.clientToolbar).addNavigation(plugin.navButton);
		assertTrue("not offered from startUp", posted.isEmpty());
		plugin.onPluginChanged(new PluginChanged(plugin, true));
		assertEquals(2, posted.size());
		assertOffered(0);

		receive("bestgearsetup", "ready");
		assertEquals(4, posted.size());
		assertOffered(2);
	}

	@Test
	public void hostedRemovesTheButtonAndUnhostedRestoresIt() throws Exception
	{
		NavigationButton nav = plugin.navButton;
		receive("bestgearsetupfights", "hosted", "version", 2);
		verify(plugin.clientToolbar, never()).removeNavigation(any());

		JPanel host = host();
		verify(plugin.clientToolbar).removeNavigation(nav);
		assertTrue(plugin.panel.getView().isHosted());
		assertSame(host, plugin.panel.getView().getParent());

		// Best Gear Setup stops: the content arrives detached.
		SwingUtilities.invokeAndWait(() -> host.remove(plugin.panel.getView()));
		receive("bestgearsetupfights", "unhosted");
		verify(plugin.clientToolbar, times(2)).addNavigation(nav);
		assertFalse(plugin.panel.getView().isHosted());
		assertSame(plugin.panel, plugin.panel.getView().getParent());
	}

	@Test
	public void theAccountSnapshotIsUsedWhileHosted() throws Exception
	{
		Object[] snapshot = {"version", 1, "owned", new HashMap<>(Map.of(4151, 1L, 12954, Long.MAX_VALUE)),
			"mode", "UNLIMITED", "budget", 50_000_000L, "locks", "WEAPON:4151", "excluded", List.of(11802)};
		receive("bestgearsetupfights", "account", snapshot);
		assertFalse("not hosted yet", plugin.account(null).isShared());

		host();
		Account account = plugin.account(null);
		assertTrue(account.isShared());
		assertEquals(SearchMode.UNLIMITED, account.getMode());
		assertEquals(50_000_000L, account.getBudget());
		assertEquals(4151, account.getLocks().get(Slot.WEAPON).getItemId());
		assertEquals(Set.of(11802), account.getExcluded());
		assertEquals(Long.valueOf(Long.MAX_VALUE), account.getOwned().getQuantities().get(12954));
		assertTrue(account.getOwned().getIds().contains(4151));
		assertFalse("logged out with nothing remembered", account.isLevelsKnown());

		receive("bestgearsetupfights", "unhosted");
		assertFalse("back to this plugin's own items", plugin.account(null).isShared());
	}

	@Test
	public void badSnapshotsAreIgnored() throws Exception
	{
		host();
		Map<Integer, Long> owned = Map.of(4151, 1L);
		Object[][] bad = {
			{"version", 2, "owned", owned, "mode", "UNLIMITED", "budget", 1L, "locks", "", "excluded", List.of()},
			{"version", 1L, "owned", owned, "mode", "UNLIMITED", "budget", 1L, "locks", "", "excluded", List.of()},
			{"version", 1, "owned", Map.of("4151", 1L), "mode", "UNLIMITED", "budget", 1L, "locks", "", "excluded", List.of()},
			{"version", 1, "owned", Map.of(4151, 1), "mode", "UNLIMITED", "budget", 1L, "locks", "", "excluded", List.of()},
			{"version", 1, "owned", owned, "mode", "NOT_A_MODE", "budget", 1L, "locks", "", "excluded", List.of()},
			{"version", 1, "owned", owned, "mode", "UNLIMITED", "budget", 1, "locks", "", "excluded", List.of()},
			{"version", 1, "owned", owned, "mode", "UNLIMITED", "budget", 1L, "locks", "", "excluded", List.of("x")},
			{"version", 1, "owned", owned, "mode", "UNLIMITED", "budget", 1L},
		};
		for (Object[] payload : bad)
		{
			receive("bestgearsetupfights", "account", payload);
			assertFalse(Arrays.toString(payload), plugin.account(null).isShared());
		}
		receive("someoneelse", "account", "version", 1, "owned", owned, "mode", "UNLIMITED", "budget", 1L, "locks", "",
			"excluded", List.of());
		assertFalse(plugin.account(null).isShared());
	}

	@Test
	public void shuttingDownWhileHostedWithdrawsAndLeavesNothingRegistered() throws Exception
	{
		NavigationButton nav = plugin.navButton;
		host();
		posted.clear();
		SwingUtilities.invokeAndWait(plugin::shutDown);
		assertEquals(1, posted.size());
		PluginMessage withdraw = posted.get(0);
		assertEquals("bestgearsetup", withdraw.getNamespace());
		assertEquals("extension", withdraw.getName());
		assertEquals(Map.of("version", 1, "id", "bestgearsetupfights", "title", "Fights"), withdraw.getData());
		verify(plugin.clientToolbar, times(1)).removeNavigation(nav);
		assertNull(plugin.bridge);
		assertNull(plugin.search);
	}

	@Test
	public void shuttingDownStandaloneRemovesTheButton() throws Exception
	{
		NavigationButton nav = plugin.navButton;
		SwingUtilities.invokeAndWait(plugin::shutDown);
		verify(plugin.clientToolbar).removeNavigation(nav);
	}
}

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
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Before;
import org.junit.Test;

/** The client side of Best Gear Setup's extension messages, driven as Best Gear Setup sends them. */
public class BgsBridgeTest
{
	private final List<PluginMessage> posted = new ArrayList<>();
	/** The fights the panel asked to plan. */
	private final List<String> plans = new ArrayList<>();
	private FightsPlugin plugin;

	@Before
	public void start() throws Exception
	{
		com.bestgearsetupfights.data.OwnershipRules.init(RuneLiteAPI.GSON);
		plugin = new FightsPlugin()
		{
			@Override
			public void plan()
			{
				plans.add(section.getFight().getKey());
			}
		};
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
		plugin.spriteManager = mock(SpriteManager.class);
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

	/** Offered, then Best Gear Setup says "hosted" and moves the content into its own panel. */
	private JPanel host() throws Exception
	{
		plugin.bridge.offer();
		JPanel host = new JPanel();
		receive("bestgearsetupfights", "hosted", "version", 1);
		SwingUtilities.invokeAndWait(() -> host.add(plugin.section));
		return host;
	}

	private static Object[] snapshot(long budget)
	{
		return snapshot(budget, "Zulrah (Serpentine)");
	}

	/** Best Gear Setup's snapshot after it searched this target; null for one sent before any search. */
	private static Object[] snapshot(long budget, String target)
	{
		Object[] base = {"version", 1, "owned", new HashMap<>(Map.of(4151, 1L)), "mode", "UNLIMITED", "budget", budget,
			"locks", "", "excluded", List.of()};
		if (target == null)
		{
			return base;
		}
		Object[] with = Arrays.copyOf(base, base.length + 2);
		with[base.length] = "target";
		with[base.length + 1] = target;
		return with;
	}

	/** Best Gear Setup searched Zulrah, so its fight was planned once. */
	private void planned() throws Exception
	{
		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertEquals(Collections.singletonList("zulrah"), plans);
	}

	/** Lets the Swing work queued so far run. */
	private static void flush() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> { });
	}

	private void assertOffered(int from)
	{
		PluginMessage offer = posted.get(from);
		assertEquals("bestgearsetup", offer.getNamespace());
		assertEquals("extension", offer.getName());
		assertEquals(Integer.valueOf(1), offer.getData().get("version"));
		assertEquals("bestgearsetupfights", offer.getData().get("id"));
		assertEquals("Fight plan", offer.getData().get("title"));
		assertSame(plugin.section, offer.getData().get("component"));
		assertSame(plugin.hostedSettings, offer.getData().get("settings"));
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
		assertTrue(plugin.section.isHosted());
		assertSame(host, plugin.section.getParent());

		// Best Gear Setup stops: the content arrives detached. Without a version the message isn't understood.
		SwingUtilities.invokeAndWait(() -> host.remove(plugin.section));
		receive("bestgearsetupfights", "unhosted");
		assertTrue(plugin.section.isHosted());
		receive("bestgearsetupfights", "unhosted", "version", 1);
		verify(plugin.clientToolbar, times(2)).addNavigation(nav);
		assertFalse(plugin.section.isHosted());
		assertTrue("back in this plugin's own panel", SwingUtilities.isDescendingFrom(plugin.section, plugin.panel));
		assertNotNull("with the saved fight, as the picker shows", plugin.section.getFight());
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

		receive("bestgearsetupfights", "unhosted", "version", 1);
		assertFalse("back to this plugin's own items", plugin.account(null).isShared());
	}

	@Test
	public void hostedIsHeardOnlyWhileAnOfferIsOutstanding() throws Exception
	{
		NavigationButton nav = plugin.navButton;
		receive("bestgearsetupfights", "hosted", "version", 1);
		assertFalse("never offered", plugin.section.isHosted());
		plugin.bridge.offer();
		receive("bestgearsetupfights", "unhosted", "version", 1);
		receive("bestgearsetupfights", "hosted", "version", 1);
		assertFalse("handed back since the offer", plugin.section.isHosted());
		verify(plugin.clientToolbar, never()).removeNavigation(nav);

		host();
		assertTrue(plugin.section.isHosted());
	}

	@Test
	public void theSearchedTargetsFightIsShownAndPlannedWhileHosted() throws Exception
	{
		host();
		assertNull("nothing searched yet", plugin.section.getFight());
		assertFalse(plugin.section.isVisible());
		planned();
		assertEquals("zulrah", plugin.section.getFight().getKey());
		assertTrue(plugin.section.isVisible());
		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertEquals("nothing changed", 1, plans.size());
		receive("bestgearsetupfights", "account", snapshot(2));
		flush();
		assertEquals("its items or settings changed", 2, plans.size());

		// A raid's boss shows the raid; a monster of no fight hides the section.
		receive("bestgearsetupfights", "account", snapshot(2, "Sotetseg (Normal)"));
		flush();
		assertEquals("theatre of blood", plugin.section.getFight().getKey());
		assertEquals(Arrays.asList("zulrah", "zulrah", "theatre of blood"), plans);
		receive("bestgearsetupfights", "account", snapshot(2, "Goblin"));
		flush();
		assertNull(plugin.section.getFight());
		assertFalse(plugin.section.isVisible());
		assertEquals(3, plans.size());
		receive("bestgearsetupfights", "account", snapshot(2, null));
		flush();
		assertEquals(3, plans.size());

		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertEquals(4, plans.size());
		receive("bestgearsetupfights", "unhosted", "version", 1);
		receive("bestgearsetupfights", "account", snapshot(3));
		flush();
		assertEquals("not hosted", 4, plans.size());
	}

	@Test
	public void aChangedSettingPlansAPlannedFightAgain() throws Exception
	{
		host();
		planned();
		plugin.onConfigChanged(changed("bestgearsetupfights", "switchSlots"));
		flush();
		assertEquals(2, plans.size());
		plugin.onConfigChanged(changed("bestgearsetup", "raidPartySize"));
		flush();
		assertEquals("Best Gear Setup's raid settings are a raid's while it hosts", 3, plans.size());
		plugin.onConfigChanged(changed("bestgearsetup", "prayers"));
		plugin.onConfigChanged(changed("someoneelse", "switchSlots"));
		flush();
		assertEquals(3, plans.size());

		receive("bestgearsetupfights", "unhosted", "version", 1);
		plans.clear();
		plugin.onConfigChanged(changed("bestgearsetup", "raidPartySize"));
		flush();
		assertEquals("Best Gear Setup's settings are no longer the plan's", 0, plans.size());
	}

	private static net.runelite.client.events.ConfigChanged changed(String group, String key)
	{
		net.runelite.client.events.ConfigChanged event = new net.runelite.client.events.ConfigChanged();
		event.setGroup(group);
		event.setKey(key);
		return event;
	}

	@Test
	public void anotherProfileDropsThePlansAndLoggingOutKeepsThem() throws Exception
	{
		host();
		planned();
		assertTrue(plugin.search.isCurrent(0));
		// Logged out: no profile, and nothing is dropped.
		plugin.onRuneScapeProfileChanged(new RuneScapeProfileChanged("a", null));
		flush();
		assertTrue(plugin.search.isCurrent(0));
		plugin.onConfigChanged(changed("bestgearsetupfights", "switchSlots"));
		flush();
		assertEquals(2, plans.size());

		plugin.onRuneScapeProfileChanged(new RuneScapeProfileChanged(null, "b"));
		flush();
		assertFalse("a running plan is cancelled", plugin.search.isCurrent(0));
		plugin.onConfigChanged(changed("bestgearsetupfights", "switchSlots"));
		flush();
		assertEquals("the fight is no longer planned", 2, plans.size());
	}

	@Test
	public void aRedrawWhileHostedAsksToBeThemedAgain() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> plugin.section.render());
		assertTrue(posted.stream().noneMatch(m -> "restyle".equals(m.getName())));
		host();
		posted.clear();
		SwingUtilities.invokeAndWait(() -> plugin.section.render());
		assertEquals(1, posted.size());
		assertEquals("bestgearsetup", posted.get(0).getNamespace());
		assertEquals("restyle", posted.get(0).getName());
		assertEquals(Map.of("version", 1, "id", "bestgearsetupfights"), posted.get(0).getData());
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
		assertEquals(Map.of("version", 1, "id", "bestgearsetupfights", "title", "Fight plan"), withdraw.getData());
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

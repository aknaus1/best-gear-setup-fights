package com.bestgearsetupfights;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Levels;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.Slot;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Skill;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.events.RuneScapeProfileChanged;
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
	/** The fights the panel asked to plan. */
	private final List<String> plans = new ArrayList<>();
	private FightsPlugin plugin;
	/** The plugin's own Mode and Budget settings. */
	private SearchMode mode = SearchMode.OWNED_ONLY;
	private String budget = "10m";

	@Before
	public void start() throws Exception
	{
		com.bestgearsetupfights.data.OwnershipRules.init(RuneLiteAPI.GSON);
		plugin = new FightsPlugin()
		{
			@Override
			public void plan(com.bestgearsetupfights.plan.Fights.Fight fight, com.bestgearsetupfights.plan.FightChoices choices)
			{
				plans.add(fight.getKey());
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
			@Override
			public SearchMode mode()
			{
				return mode;
			}

			@Override
			public String budget()
			{
				return budget;
			}
		};
		plugin.gson = RuneLiteAPI.GSON;
		plugin.ownedItems = new OwnedItems(plugin.configManager, plugin.itemManager);
		SwingUtilities.invokeAndWait(plugin::startUp);
		// The bundled data has loaded, so its redraw can't land among the messages a test counts.
		loaded();
		flush();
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
		SwingUtilities.invokeAndWait(() -> host.add(plugin.panel.getView()));
		return host;
	}

	private static Object[] snapshot(long budget)
	{
		return new Object[]{"version", 1, "owned", new HashMap<>(Map.of(4151, 1L)), "mode", "UNLIMITED", "budget", budget,
			"locks", "", "excluded", List.of()};
	}

	/** The panel's data has loaded and its fight was planned once. */
	private void planned() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			plugin.panel.getView().setLoaded();
			find(plugin.panel.getView(), "Plan the fight").doClick();
		});
		assertEquals(1, plans.size());
	}

	private static javax.swing.JButton find(java.awt.Container root, String text)
	{
		for (java.awt.Component c : root.getComponents())
		{
			if (c instanceof javax.swing.JButton && text.equals(((javax.swing.JButton) c).getText()))
			{
				return (javax.swing.JButton) c;
			}
			javax.swing.JButton found = c instanceof java.awt.Container ? find((java.awt.Container) c, text) : null;
			if (found != null)
			{
				return found;
			}
		}
		return null;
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

		// Best Gear Setup stops: the content arrives detached. Without a version the message isn't understood.
		SwingUtilities.invokeAndWait(() -> host.remove(plugin.panel.getView()));
		receive("bestgearsetupfights", "unhosted");
		assertTrue(plugin.panel.getView().isHosted());
		receive("bestgearsetupfights", "unhosted", "version", 1);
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
		Account own = plugin.account(null, false);
		assertFalse("not hosted yet", own.isShared());
		assertFalse("no bank read for the profile", own.isBankKnown());

		host();
		Account account = plugin.account(null, false);
		assertTrue(account.isShared());
		assertTrue(account.isBankKnown());
		assertEquals(SearchMode.UNLIMITED, account.getMode());
		assertEquals(50_000_000L, account.getBudget());
		assertEquals(4151, account.getLocks().get(Slot.WEAPON).getItemId());
		assertEquals(Set.of(11802), account.getExcluded());
		assertEquals("owned or not", Long.valueOf(1), account.getOwned().getQuantities().get(12954));
		assertTrue(account.getOwned().getIds().contains(4151));
		assertFalse("logged out with nothing remembered", account.isLevelsKnown());

		receive("bestgearsetupfights", "unhosted", "version", 1);
		assertFalse("back to this plugin's own items", plugin.account(null, false).isShared());
	}

	/** Lets startUp's loading of the bundled data, the catalogue's ids among it, finish. */
	private void loaded() throws Exception
	{
		CountDownLatch done = new CountDownLatch(1);
		plugin.search.submit(done::countDown);
		assertTrue(done.await(60, TimeUnit.SECONDS));
	}

	@Test
	public void aSnapshotChangingNothingASearchReadsPlansNothingAgain() throws Exception
	{
		receive("bestgearsetupfights", "account", snapshot(1));
		host();
		planned();
		receive("bestgearsetupfights", "account", "version", 1, "owned", Map.of(4151, 2L, 385, 20L, 995, 1_000L), "mode",
			"UNLIMITED", "budget", 1L, "locks", "", "excluded", List.of());
		flush();
		assertEquals("food and coins", 1, plans.size());
		receive("bestgearsetupfights", "account", "version", 1, "owned", Map.of(4151, 1L, 11802, 1L), "mode", "UNLIMITED",
			"budget", 1L, "locks", "", "excluded", List.of());
		flush();
		assertEquals("a godsword", 2, plans.size());
	}

	@Test
	public void levelsAreTheLiveOnesSavedTheSavedOnesLoggedOutElse99s() throws Exception
	{
		Account none = plugin.account(null, false);
		assertFalse(none.isLevelsKnown());
		assertEquals(Levels.maxed(), none.getLevels());

		when(plugin.configManager.getRSProfileConfiguration(FightsConfig.GROUP, "levels")).thenReturn("60,70,65,75,80,77,85,90");
		assertEquals(new Levels(60, 70, 65, 75, 80, 77, 85, 90), plugin.account(null, false).getLevels());

		when(plugin.client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(plugin.client.getRealSkillLevel(any(Skill.class))).thenAnswer(a -> 50 + a.<Skill>getArgument(0).ordinal());
		Account live = plugin.account(null, false);
		assertTrue(live.isLevelsKnown());
		assertEquals(50 + Skill.SLAYER.ordinal(), live.getLevels().getSlayer());
		assertEquals(50 + Skill.ATTACK.ordinal(), live.getLevels().getAttack());
		verify(plugin.configManager).setRSProfileConfiguration(eq(FightsConfig.GROUP), eq("levels"),
			eq(live.getLevels().getAttack() + "," + live.getLevels().getStrength() + "," + live.getLevels().getDefence() + ","
				+ live.getLevels().getRanged() + "," + live.getLevels().getMagic() + "," + live.getLevels().getPrayer() + ","
				+ live.getLevels().getHitpoints() + "," + live.getLevels().getSlayer()));
	}

	@Test
	public void anUnreadableBudgetFailsThePlanAndAFailureAlwaysSaysWhat() throws Exception
	{
		mode = SearchMode.BUDGET;
		budget = "abc";
		try
		{
			plugin.account(null, false);
			fail("planned with no budget");
		}
		catch (IllegalArgumentException e)
		{
			assertEquals("the budget \"abc\" isn't an amount such as 50m", e.getMessage());
		}
		mode = SearchMode.OWNED_ONLY;
		assertEquals("a budget only Owned + budget reads", 0, plugin.account(null, false).getBudget());

		assertEquals("StackOverflowError", FightsPlugin.reason(new ExecutionException(new StackOverflowError())));
		assertEquals("IllegalStateException", FightsPlugin.reason(new IllegalStateException()));
		assertEquals("no data", FightsPlugin.reason(new IllegalStateException("no data")));
	}

	@Test
	public void hostedIsHeardOnlyWhileAnOfferIsOutstanding() throws Exception
	{
		NavigationButton nav = plugin.navButton;
		receive("bestgearsetupfights", "hosted", "version", 1);
		assertFalse("never offered", plugin.panel.getView().isHosted());
		plugin.bridge.offer();
		receive("bestgearsetupfights", "unhosted", "version", 1);
		receive("bestgearsetupfights", "hosted", "version", 1);
		assertFalse("handed back since the offer", plugin.panel.getView().isHosted());
		verify(plugin.clientToolbar, never()).removeNavigation(nav);

		host();
		assertTrue(plugin.panel.getView().isHosted());
	}

	@Test
	public void aChangedSnapshotPlansAPlannedFightAgainWhileHosted() throws Exception
	{
		receive("bestgearsetupfights", "account", snapshot(1));
		host();
		planned();
		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertEquals("nothing changed", 1, plans.size());
		receive("bestgearsetupfights", "account", snapshot(2));
		flush();
		assertEquals(2, plans.size());

		receive("bestgearsetupfights", "unhosted", "version", 1);
		receive("bestgearsetupfights", "account", snapshot(3));
		flush();
		assertEquals("not hosted", 2, plans.size());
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
		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertEquals(2, plans.size());

		plugin.onRuneScapeProfileChanged(new RuneScapeProfileChanged(null, "b"));
		flush();
		assertFalse("a running plan is cancelled", plugin.search.isCurrent(0));
		receive("bestgearsetupfights", "account", snapshot(2));
		flush();
		assertEquals("the fight is no longer planned", 2, plans.size());
	}

	@Test
	public void aRedrawWhileHostedAsksToBeThemedAgain() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> plugin.panel.getView().rebuild());
		assertTrue(posted.stream().noneMatch(m -> "restyle".equals(m.getName())));
		host();
		posted.clear();
		SwingUtilities.invokeAndWait(() -> plugin.panel.getView().rebuild());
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
			assertFalse(Arrays.toString(payload), plugin.account(null, false).isShared());
		}
		receive("someoneelse", "account", "version", 1, "owned", owned, "mode", "UNLIMITED", "budget", 1L, "locks", "",
			"excluded", List.of());
		assertFalse(plugin.account(null, false).isShared());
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

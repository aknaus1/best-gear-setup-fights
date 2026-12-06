package com.bestgearsetupfights;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.Levels;
import com.bestgearsetupfights.data.Slot;
import java.util.*;
import java.util.concurrent.ExecutionException;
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
	/** Best Gear Setup's part: its Version picker has an offered entry picked, as it is by default. */
	private boolean picks = true;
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
					PluginMessage message = (PluginMessage) event;
					posted.add(message);
					if (picks && "offer".equals(message.getName()))
					{
						plugin.bridge.onPluginMessage(new PluginMessage("bestgearsetupfights", "selected",
							Map.of("version", 1, "selected", message.getData().containsKey("entry"))));
					}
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
		// The game data loads on the search thread and then plans a waiting fight: over before a test counts plans.
		java.util.concurrent.CountDownLatch loaded = new java.util.concurrent.CountDownLatch(1);
		plugin.search.submit(loaded::countDown);
		loaded.await();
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
		assertTrue(account.isBankKnown());
		assertEquals("owned or not", Long.valueOf(1), account.getOwned().getQuantities().get(12954));
		assertEquals("as held, for what a plan shows", Long.valueOf(Long.MAX_VALUE), account.getHeld().getQuantities().get(12954));
		assertTrue(account.getOwned().getIds().contains(4151));
		assertFalse("logged out with nothing remembered", account.isLevelsKnown());

		receive("bestgearsetupfights", "unhosted", "version", 1);
		assertFalse("back to this plugin's own items", plugin.account(null).isShared());
	}

	@Test
	public void aSnapshotChangingNothingASearchReadsPlansNothingAgain() throws Exception
	{
		host();
		planned();
		receive("bestgearsetupfights", "account", "version", 1, "owned", Map.of(4151, 2L, 385, 20L, 995, 1_000L), "mode",
			"UNLIMITED", "budget", 1L, "locks", "", "excluded", List.of(), "target", "Zulrah (Serpentine)");
		flush();
		assertEquals("food and coins", 1, plans.size());
		receive("bestgearsetupfights", "account", "version", 1, "owned", Map.of(4151, 1L, 11802, 1L), "mode", "UNLIMITED",
			"budget", 1L, "locks", "", "excluded", List.of(), "target", "Zulrah (Serpentine)");
		flush();
		assertEquals("a godsword", 2, plans.size());
	}

	@Test
	public void levelsAreTheLiveOnesSavedTheSavedOnesLoggedOutElse99s() throws Exception
	{
		Account none = plugin.account(null);
		assertFalse(none.isLevelsKnown());
		assertFalse("no bank read for the profile", none.isBankKnown());
		assertEquals(Levels.maxed(), none.getLevels());

		when(plugin.configManager.getRSProfileConfiguration(FightsConfig.GROUP, "levels")).thenReturn("60,70,65,75,80,77,85,90");
		assertEquals(new Levels(60, 70, 65, 75, 80, 77, 85, 90), plugin.account(null).getLevels());

		when(plugin.client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(plugin.client.getRealSkillLevel(any(Skill.class))).thenAnswer(a -> 50 + a.<Skill>getArgument(0).ordinal());
		Account live = plugin.account(null);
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
			plugin.account(null);
			fail("planned with no budget");
		}
		catch (IllegalArgumentException e)
		{
			assertEquals("the budget \"abc\" isn't an amount such as 50m", e.getMessage());
		}
		mode = SearchMode.OWNED_ONLY;
		assertEquals("a budget only Owned + budget reads", 0, plugin.account(null).getBudget());

		assertEquals("StackOverflowError", FightsPlugin.reason(new ExecutionException(new StackOverflowError())));
		assertEquals("IllegalStateException", FightsPlugin.reason(new IllegalStateException()));
		assertEquals("no data", FightsPlugin.reason(new IllegalStateException("no data")));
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

	private PluginMessage last()
	{
		return posted.get(posted.size() - 1);
	}

	/** A fight's target gets an entry for the Version picker; the plan is made, and laid out in the bank, while it is picked. */
	@Test
	public void theFightIsOfferedAsAVersionAndPlannedWhilePicked() throws Exception
	{
		picks = false;
		// Once the data has loaded, which plans a fight again that was planned meanwhile.
		for (int i = 0; i < 1200 && plugin.data == null; i++)
		{
			Thread.sleep(50);
		}
		flush();
		host();
		assertEquals("no entry before a search", Map.of("version", 1, "id", "bestgearsetupfights"), last().getData());
		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertEquals("bestgearsetup", last().getNamespace());
		assertEquals("offer", last().getName());
		assertEquals(Map.of("version", 1, "id", "bestgearsetupfights", "entry", "Full fight"), last().getData());
		assertEquals("zulrah", plugin.section.getFight().getKey());
		assertTrue("not planned until its entry is picked", plans.isEmpty());

		receive("bestgearsetupfights", "selected", "version", 2, "selected", true);
		assertFalse(plugin.bridge.isSelected());
		receive("bestgearsetupfights", "selected", "version", 1, "selected", true);
		assertTrue(plugin.bridge.isSelected());
		assertEquals(Collections.singletonList("zulrah"), plans);
		receive("bestgearsetupfights", "selected", "version", 1, "selected", true);
		assertEquals("said again", 1, plans.size());
		assertEquals("nothing to lay out before the plan", "offer", last().getName());

		// The plan arrives: the bank gets the whole fight, worn and carried.
		com.bestgearsetupfights.calc.Outfit worn = new com.bestgearsetupfights.calc.Outfit();
		worn.set(Slot.HEAD, gear(10828, Slot.HEAD));
		worn.set(Slot.WEAPON, gear(12926, Slot.WEAPON));
		com.bestgearsetupfights.plan.FightPlanner.Result result = new com.bestgearsetupfights.plan.FightPlanner.Result(
			plugin.section.getFight(), null, worn, Arrays.asList(gear(22323, Slot.WEAPON), gear(11785, Slot.WEAPON)), 2, 5,
			Collections.emptyList(), Collections.emptyList(), 100, Collections.emptyList(), Collections.emptyList());
		when(plugin.itemManager.getImage(anyInt())).thenAnswer(a -> new net.runelite.client.util.AsyncBufferedImage(
			plugin.clientThread, 36, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB));
		SwingUtilities.invokeAndWait(() -> plugin.section.showResult(result, com.bestgearsetupfights.plan.FightSearch.Job.builder().account(Account.builder().build()).build()));
		// Left for a single version, nothing is laid out or planned; picked again, both are.
		receive("bestgearsetupfights", "selected", "version", 1, "selected", false);
		assertFalse(plugin.bridge.isSelected());
		receive("bestgearsetupfights", "account", snapshot(2));
		flush();
		assertEquals("offer", last().getName());
		assertEquals(1, plans.size());
		receive("bestgearsetupfights", "selected", "version", 1, "selected", true);
		assertEquals(2, plans.size());
		assertEquals("bestgearsetup", last().getNamespace());
		assertEquals("layout", last().getName());
		assertEquals(Map.of("version", 1, "id", "bestgearsetupfights", "worn", Arrays.asList(10828, 12926),
			"carried", Arrays.asList(22323, 11785), "supplies", List.of()), last().getData());
		// Searched again while picked, it is planned again.
		receive("bestgearsetupfights", "account", snapshot(3));
		flush();
		assertEquals(3, plans.size());

		// A raid's room offers the raid; a target of no fight takes the entry back.
		receive("bestgearsetupfights", "account", snapshot(3, "Sotetseg (Normal)"));
		flush();
		assertEquals("Full raid", posted.stream().filter(m -> "offer".equals(m.getName())).reduce((a, b) -> b).get().getData().get("entry"));
		receive("bestgearsetupfights", "account", snapshot(3, "Goblin"));
		flush();
		assertEquals("offer", last().getName());
		assertFalse(last().getData().containsKey("entry"));

		receive("bestgearsetupfights", "unhosted", "version", 1);
		assertFalse("handed back, it is picked nowhere", plugin.bridge.isSelected());
		int before = posted.size();
		plugin.bridge.entry("Full fight");
		plugin.bridge.layout(List.of(1), List.of(), List.of());
		assertEquals("neither is said unless hosted", before, posted.size());
	}

	private static com.bestgearsetupfights.data.Gear gear(int id, Slot slot)
	{
		com.bestgearsetupfights.data.Gear gear = new com.bestgearsetupfights.data.Gear();
		gear.setId(id);
		gear.setName("item " + id);
		gear.setSlot(slot);
		return gear;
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

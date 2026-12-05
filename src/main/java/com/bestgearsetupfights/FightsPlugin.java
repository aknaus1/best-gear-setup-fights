package com.bestgearsetupfights;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Levels;
import com.bestgearsetupfights.calc.Lock;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.*;
import com.bestgearsetupfights.ui.FightsPanel;
import com.bestgearsetupfights.ui.FightsView;
import com.google.gson.Gson;
import com.google.inject.Provides;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.*;
import net.runelite.api.events.*;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.*;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;

/**
 * Plans gear for a whole boss fight or raid: what to wear going in and what to switch to in each phase or room. It has its own side
 * panel, or shows inside Best Gear Setup's when that plugin runs (see {@link BgsBridge}). Plans are made before the
 * fight from the bundled data and the account's items; nothing reads the fight itself.
 */
@Slf4j
@PluginDescriptor(name = "Best Gear Setup: Fights", description = "Plan gear and switches for multi-phase boss fights and raids",
	tags = {"gear", "setup", "switches", "boss", "phases", "raid", "planner"})
public class FightsPlugin extends Plugin implements FightsView.Actions
{
	/** The skills of {@link Levels}, in its constructor's order; remembered per profile for logged-out plans. */
	private static final Skill[] SKILLS = {Skill.ATTACK, Skill.STRENGTH, Skill.DEFENCE, Skill.RANGED, Skill.MAGIC,
		Skill.PRAYER, Skill.HITPOINTS, Skill.SLAYER};
	private static final String LEVELS_KEY = "levels";

	@Inject
	Client client;
	@Inject
	ClientThread clientThread;
	@Inject
	ClientToolbar clientToolbar;
	@Inject
	ConfigManager configManager;
	@Inject
	ItemManager itemManager;
	@Inject
	EventBus eventBus;
	@Inject
	FightsConfig config;
	@Inject
	Gson gson;
	@Inject
	OwnedItems ownedItems;

	/** Prices are read again after this long. */
	private static final long PRICES_MILLIS = 5 * 60_000;

	FightsPanel panel;
	NavigationButton navButton;
	boolean navShown;
	/** Set and cleared on the Swing thread, read on the client thread too. */
	volatile BgsBridge bridge;
	volatile FightSearch search;
	volatile Game data;
	/** Bumped on startup and shutdown, so loading queued by an earlier run can't publish into this one. */
	private final AtomicInteger lifecycle = new AtomicInteger();
	/** The RuneScape profile whose items are loaded; logged out there is none, and this one's stay in use. */
	private volatile String profile;
	/** Client thread: the levels last read for that profile, kept for when it can't be read logged out. */
	private Levels remembered;
	/** Client thread: the catalogue's prices, the same map while they don't change, and when they were read. */
	private Map<Integer, Long> prices;
	private Game pricedGame;
	private long pricedAt;

	@Provides
	FightsConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(FightsConfig.class);
	}

	@Override
	protected void startUp()
	{
		int life = lifecycle.incrementAndGet();
		OwnershipRules.init(gson);
		search = new FightSearch(gson);
		panel = new FightsPanel(new FightsView(config, itemManager, this));
		navButton = NavigationButton.builder().tooltip("Best Gear Setup: Fights").icon(FightsPanel.icon()).priority(9)
			.panel(panel).build();
		clientToolbar.addNavigation(navButton);
		navShown = true;
		bridge = new BgsBridge(eventBus, panel::getView, this::onHosted, this::onUnhosted, this::onAccount,
			ownedItems::relevant);
		eventBus.register(bridge);
		profile = configManager.getRSProfileKey();
		FightSearch loading = search;
		loading.submit(() ->
		{
			try
			{
				Game loaded = WikiData.get(gson).gameData(gson);
				// Ownership rules read the catalogue; built here, off the Swing and client threads.
				OwnershipRules.load();
				ownedItems.catalogue(OwnedItems.readable(loaded));
				clientThread.invokeLater(this::loadOwnedItems);
				SwingUtilities.invokeLater(() ->
				{
					if (life == lifecycle.get())
					{
						data = loaded;
						panel.getView().setLoaded();
					}
				});
			}
			catch (Throwable e)
			{
				log.warn("Unable to load the bundled game data", e);
				SwingUtilities.invokeLater(() ->
				{
					if (life == lifecycle.get())
					{
						panel.getView().showError(null, "could not read the bundled game data.");
					}
				});
			}
		});
	}

	/** Offered here, not in startUp, so this plugin is registered to hear Best Gear Setup's "hosted". */
	@Subscribe
	public void onPluginChanged(PluginChanged event)
	{
		BgsBridge offering = bridge;
		if (event.getPlugin() == this && event.isLoaded() && offering != null)
		{
			offering.offer();
		}
	}

	@Override
	protected void shutDown()
	{
		lifecycle.incrementAndGet();
		bridge.withdraw();
		eventBus.unregister(bridge);
		bridge = null;
		search.stop();
		search = null;
		if (navShown)
		{
			clientToolbar.removeNavigation(navButton);
			navShown = false;
		}
		navButton = null;
		panel = null;
		data = null;
	}

	/** Swing thread: Best Gear Setup shows the content, so the side-panel button goes. */
	void onHosted()
	{
		if (panel == null)
		{
			return;
		}
		// Detached first, so it is built for Best Gear Setup's width rather than this panel's.
		panel.remove(panel.getView());
		panel.getView().setHosted(true);
		if (navShown)
		{
			clientToolbar.removeNavigation(navButton);
			navShown = false;
		}
	}

	/** Swing thread: the content is back; rebuilding it restores the colours Best Gear Setup's theme changed. */
	void onUnhosted()
	{
		if (panel == null)
		{
			return;
		}
		panel.takeBack();
		if (!navShown)
		{
			clientToolbar.addNavigation(navButton);
			navShown = true;
		}
	}

	/** Any thread: Best Gear Setup's items or settings changed; a fight already planned is planned with them. */
	void onAccount()
	{
		SwingUtilities.invokeLater(() ->
		{
			if (panel != null && bridge != null && bridge.isHosted())
			{
				panel.getView().replan();
			}
		});
	}

	@Override
	public void save(String key, String value)
	{
		configManager.setConfiguration(FightsConfig.GROUP, key, value);
	}

	@Override
	public void redrawn()
	{
		if (bridge != null)
		{
			bridge.restyle();
		}
	}

	/** Swing thread: the account is read on the client thread, then the plan is made on the search thread. */
	@Override
	public void plan(Fights.Fight fight, FightChoices choices)
	{
		Game game = data;
		if (game == null || search == null)
		{
			return;
		}
		FightSearch searching = search;
		FightsView view = panel.getView();
		clientThread.invokeLater(() ->
		{
			if (searching != search)
			{
				return;
			}
			Account account;
			try
			{
				account = account(game, fight.isWilderness() && config.wildernessItems() > 0);
			}
			catch (IllegalArgumentException e)
			{
				searching.cancel();
				SwingUtilities.invokeLater(() -> view.showError(fight, e.getMessage()));
				return;
			}
			FightSearch.Job job = FightSearch.Job.builder().data(game).account(account).fight(fight)
				.party(FightsView.party(fight, config.partySize()))
				.switchSlots(fight.isRaid() ? config.raidSwitchSlots() : config.switchSlots())
				.maxSwitches(config.maxSwitches()).choices(choices).raidLevel(config.raidLevel()).pathLevel(config.pathLevel())
				.challengeMode(config.challengeMode()).onTask(!fight.isRaid() && config.onTask()).ancientMagicks(config.ancientMagicks())
				.arceuusSpells(config.arceuusSpells()).unlockedPrayers(config.unlockedPrayers())
				.wildernessItems(config.wildernessItems()).build();
			searching.start(job, generation -> new FightSearch.Listener()
			{
				@Override
				public void progress(double fraction)
				{
					onView(generation, () -> view.showProgress(fight, fraction));
				}

				@Override
				public void searching(int search, int searches)
				{
					onView(generation, () -> view.showSearching(fight, search, searches));
				}

				@Override
				public void planning()
				{
					onView(generation, () -> view.showPlanning(fight));
				}

				@Override
				public void done(FightPlanner.Result result)
				{
					onView(generation, () -> view.showResult(result, job));
				}

				@Override
				public void failed(Throwable e)
				{
					onView(generation, () -> view.showError(fight, reason(e)));
				}
			});
		});
	}

	/** The failure's message, else its kind, e.g. OutOfMemoryError, also when wrapped in an ExecutionException. */
	static String reason(Throwable e)
	{
		Throwable shown = e instanceof ExecutionException && e.getCause() != null ? e.getCause() : e;
		return shown.getMessage() != null ? shown.getMessage() : shown.getClass().getSimpleName();
	}

	/** Swing thread, later, while that plan is the latest. */
	private void onView(int generation, Runnable action)
	{
		FightSearch searching = search;
		SwingUtilities.invokeLater(() ->
		{
			if (searching != null && searching == search && searching.isCurrent(generation))
			{
				action.run();
			}
		});
	}

	/**
	 * Client thread, once the data and ownership rules have loaded: levels, and Best Gear Setup's items and settings
	 * while hosted, else this plugin's own; priced for a budget, or when {@code risked} (a Wilderness limit). Throws
	 * IllegalArgumentException, with the message to show, for a budget that isn't an amount.
	 */
	Account account(Game game, boolean risked)
	{
		Levels levels = levels();
		BgsBridge hosting = bridge;
		BgsBridge.Shared shared = hosting == null ? null : hosting.getAccount();
		Account.AccountBuilder account = Account.builder().levels(levels != null ? levels : Levels.maxed())
			.levelsKnown(levels != null);
		if (shared != null)
		{
			account.shared(true).mode(shared.getMode()).budget(shared.getBudget()).locks(Lock.parse(shared.getLocks()))
				.excluded(shared.getExcluded()).owned(OwnedItems.Snapshot.of(ownedItems.relevant(shared.getOwned())));
		}
		else
		{
			long budget = Budget.parse(config.budget());
			if (budget < 0 && config.mode() == SearchMode.BUDGET)
			{
				throw new IllegalArgumentException("the budget \"" + config.budget() + "\" isn't an amount such as 50m");
			}
			account.mode(config.mode()).budget(Math.max(0, budget)).owned(ownedItems.capture(config.mode()))
				.bankKnown(ownedItems.isBankKnown());
		}
		Account built = account.build();
		return built.getMode() != SearchMode.BUDGET && !risked ? built
			: built.toBuilder().prices(prices(game)).build();
	}

	/**
	 * Client thread: each catalogue item's Grand Exchange price, with untradeables priced by their parts; read again
	 * after a few minutes, and the same map kept while they are unchanged, so kept searches still match it.
	 */
	private Map<Integer, Long> prices(Game game)
	{
		long now = System.currentTimeMillis();
		if (prices != null && game == pricedGame && now - pricedAt < PRICES_MILLIS)
		{
			return prices;
		}
		Map<Integer, Long> read = new HashMap<>();
		for (Gear item : game.allItems())
		{
			read.computeIfAbsent(item.getId(), id -> ItemCosts.price(item, itemManager::getItemPrice,
				i -> itemManager.getItemComposition(i).isTradeable()));
		}
		if (!read.equals(prices) || game != pricedGame)
		{
			prices = Collections.unmodifiableMap(read);
		}
		pricedGame = game;
		pricedAt = now;
		return prices;
	}

	/**
	 * Client thread: the live base levels, remembered for this profile; logged out, the saved ones, else the last
	 * ones read (logged out there is no profile, so nothing saved can be read), else null.
	 */
	private Levels levels()
	{
		if (client.getGameState() == GameState.LOGGED_IN && client.getRealSkillLevel(Skill.HITPOINTS) >= 10)
		{
			int[] l = Arrays.stream(SKILLS).mapToInt(client::getRealSkillLevel).toArray();
			configManager.setRSProfileConfiguration(FightsConfig.GROUP, LEVELS_KEY,
				Arrays.toString(l).replaceAll("[\\[\\] ]", ""));
			remembered = new Levels(l[0], l[1], l[2], l[3], l[4], l[5], l[6], l[7]);
			return remembered;
		}
		String saved = configManager.getRSProfileConfiguration(FightsConfig.GROUP, LEVELS_KEY);
		try
		{
			int[] l = Arrays.stream(saved.split(",")).mapToInt(Integer::parseInt).toArray();
			if (l.length == SKILLS.length)
			{
				remembered = new Levels(l[0], l[1], l[2], l[3], l[4], l[5], l[6], l[7]);
			}
		}
		catch (RuntimeException ignored)
		{
			// None saved or readable: the last ones read stay.
		}
		return remembered;
	}

	/**
	 * Client thread, once the ownership rules have loaded: the profile's saved containers, then the live ones over
	 * them. On this thread no container event can land between the two, so a saved one never replaces a live one.
	 */
	private void loadOwnedItems()
	{
		ownedItems.load();
		readLiveContainers();
	}

	/** Client thread: no container event fires for what is already held when the plugin starts. */
	private void readLiveContainers()
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		for (int id : new int[]{InventoryID.INV, InventoryID.WORN})
		{
			ItemContainer container = client.getItemContainer(id);
			if (container != null)
			{
				ownedItems.onContainerChanged(id, container);
			}
		}
		ownedItems.publish();
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		ownedItems.onContainerChanged(event.getContainerId(), event.getItemContainer());
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		ownedItems.settle();
	}

	/**
	 * Another account's profile: its items and levels, and none of the last one's plans, which a running plan can't
	 * show either. Logging out leaves no profile; what was loaded stays in use until another loads.
	 */
	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged event)
	{
		String key = event.getNewProfile();
		if (key == null || key.equals(profile))
		{
			return;
		}
		profile = key;
		remembered = null;
		FightSearch searching = search;
		if (searching != null)
		{
			searching.cancel();
			searching.clear();
			// After the bundled data, which the ownership rules read.
			searching.submit(() -> clientThread.invokeLater(this::loadOwnedItems));
		}
		SwingUtilities.invokeLater(() ->
		{
			if (panel != null)
			{
				panel.getView().forget();
			}
		});
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (FightsConfig.GROUP.equals(event.getGroup()) && event.getProfile() == null)
		{
			SwingUtilities.invokeLater(() ->
			{
				if (panel != null)
				{
					panel.getView().reload();
				}
			});
		}
	}
}

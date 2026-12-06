package com.bestgearsetupfights;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.*;
import com.bestgearsetupfights.ui.*;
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
import net.runelite.client.game.SpriteManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;

/**
 * Plans gear for a whole boss fight or raid: what to wear going in and what to switch to in each phase or room. With
 * Best Gear Setup running, the plan is an entry of its Version picker for the target searched there, shown in place
 * of its result and laid out in its bank, with its settings among that plugin's (see {@link BgsBridge}); without it,
 * this plugin has its own side panel. Plans are made before
 * the fight from the bundled data and the account's items; nothing reads the fight itself.
 */
@Slf4j
@PluginDescriptor(name = "Best Gear Setup: Fights", description = "Plan gear and switches for multi-phase boss fights and raids",
	tags = {"gear", "setup", "switches", "boss", "phases", "raid", "planner"})
public class FightsPlugin extends Plugin implements FightSection.Actions
{
	/** The skills of {@link Levels}, in its constructor's order; remembered per profile for logged-out plans. */
	private static final Skill[] SKILLS = {Skill.ATTACK, Skill.STRENGTH, Skill.DEFENCE, Skill.RANGED, Skill.MAGIC,
		Skill.PRAYER, Skill.HITPOINTS, Skill.SLAYER};
	private static final String LEVELS_KEY = "levels";
	/** Best Gear Setup's raid settings a hosted raid plan is made with. */
	private static final List<String> HOST_RAID_KEYS = Arrays.asList("raidPartySize", "toaRaidLevel", "toaPathLevel", "coxChallengeMode",
		"excludedPrayers", "blockedSpells", "forcedSpells");
	/** Best Gear Setup's settings that change a shown plan's supplies and cost, not its gear. */
	private static final List<String> HOST_SUPPLY_KEYS = Arrays.asList("killsPerTrip", "fillFood", "ammoCount", "sunfireRunes");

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
	SpriteManager spriteManager;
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

	FightSection section;
	/** The settings card Best Gear Setup shows among its own. */
	FightSettings hostedSettings;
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
	/** Swing thread: the plan was made since the target's entry was last offered, as picking the entry does. */
	private boolean planned;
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
		section = new FightSection(config, itemManager, spriteManager, this);
		hostedSettings = new FightSettings(config, this, false);
		panel = new FightsPanel(config, section, this);
		navButton = NavigationButton.builder().tooltip("Best Gear Setup: Fights").icon(FightsPanel.icon()).priority(9)
			.panel(panel).build();
		clientToolbar.addNavigation(navButton);
		navShown = true;
		bridge = new BgsBridge(eventBus, () -> section, () -> hostedSettings, this::onHosted, this::onUnhosted, this::onAccount,
			this::onSelected, ownedItems::relevant);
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
						panel.setLoaded();
						// A plan asked for while the data loaded.
						section.replan();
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
						section.showError("could not read the bundled game data.");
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
		section = null;
		hostedSettings = null;
		data = null;
	}

	/** Swing thread: Best Gear Setup shows the plan and the settings card, so the side-panel button goes. */
	void onHosted()
	{
		if (panel == null)
		{
			return;
		}
		theme();
		section.setHosted(true);
		target();
		if (navShown)
		{
			clientToolbar.removeNavigation(navButton);
			navShown = false;
		}
	}

	/**
	 * Swing thread: the plan is back, and goes in this plugin's panel with RuneLite's colours. The card Best Gear
	 * Setup themed is replaced by a new one for the next time.
	 */
	void onUnhosted()
	{
		if (panel == null)
		{
			return;
		}
		Theme.setCustom("");
		Theme.use(Theme.CLASSIC);
		hostedSettings = new FightSettings(config, this, false);
		panel.takeBack();
		if (!navShown)
		{
			clientToolbar.addNavigation(navButton);
			navShown = true;
		}
	}

	/** Any thread: Best Gear Setup searched a target, or its items or settings changed. */
	void onAccount()
	{
		SwingUtilities.invokeLater(this::target);
	}

	/** Swing thread: the plan's entry was picked in Best Gear Setup's Version picker, where the plan now shows, or left. */
	void onSelected()
	{
		if (section == null || bridge == null || !bridge.isSelected())
		{
			return;
		}
		planned = true;
		layout();
		section.plan();
	}

	/**
	 * Swing thread: the bank lays out the whole fight while its entry is picked: the gear worn going in, every
	 * switch and special attack weapon carried, and the runes, boosts and food its targets need.
	 */
	private void layout()
	{
		FightPlanner.Result result = section == null ? null : section.getResult();
		if (bridge == null || result == null || result.getWorn() == null)
		{
			return;
		}
		List<Integer> worn = new ArrayList<>();
		for (Slot slot : Slot.values())
		{
			Gear item = result.getWorn().get(slot);
			if (item != null)
			{
				worn.add(item.getId());
			}
		}
		List<Integer> carried = new ArrayList<>();
		result.getCarried().forEach(item -> carried.add(item.getId()));
		bridge.layout(worn, carried, section.supplies());
	}

	/**
	 * Swing thread, while hosted: offer the fight of Best Gear Setup's target as its Version picker's entry, and plan
	 * it while that is picked, as its search just ran.
	 */
	private void target()
	{
		BgsBridge.Shared shared = bridge == null ? null : bridge.getAccount();
		if (section == null || bridge == null || !bridge.isHosted())
		{
			return;
		}
		// Nothing shows until a target that is a fight was searched.
		String name = shared == null ? null : shared.getTarget();
		Fights.Fight fight = Fights.forTarget(name);
		section.setFight(fight, fight == null ? -1 : Fights.groupOf(fight, name));
		planned = false;
		bridge.entry(fight == null ? null : fight.isRaid() ? "Full raid" : "Full fight");
		// Picked by this offer, it is planned already.
		if (!planned && bridge.isSelected())
		{
			section.plan();
		}
	}

	/** Swing thread: Best Gear Setup's theme, so what this plugin colours itself matches what that plugin themes. */
	private void theme()
	{
		String custom = configManager.getConfiguration(BgsBridge.HOST, "customTheme");
		Theme.setCustom(custom == null ? "" : custom);
		try
		{
			Theme.use(Theme.valueOf(configManager.getConfiguration(BgsBridge.HOST, "theme")));
		}
		catch (RuntimeException e)
		{
			// None saved: its default.
			Theme.use(Theme.CLASSIC);
		}
	}

	/** A whole-number setting of Best Gear Setup's, or the fallback when none is saved. */
	private int hostSetting(String key, int fallback)
	{
		try
		{
			return Integer.parseInt(configManager.getConfiguration(BgsBridge.HOST, key));
		}
		catch (RuntimeException e)
		{
			return fallback;
		}
	}

	@Override
	public void save(String key, String value)
	{
		configManager.setConfiguration(FightsConfig.GROUP, key, value);
	}

	/** A rule or supply setting: Best Gear Setup's while it shows the plan, else this plugin's own copy of it. */
	@Override
	public String setting(String key)
	{
		return configManager.getConfiguration(bridge != null && bridge.isHosted() ? BgsBridge.HOST : FightsConfig.GROUP, key);
	}

	/** A rule the result's menus changed: Best Gear Setup stores its own, and the plan follows the change. */
	@Override
	public void set(String key, String value)
	{
		if (bridge != null && bridge.isHosted())
		{
			bridge.set(key, value);
		}
		else
		{
			save(key, value);
		}
	}

	@Override
	public void owned(int itemId, boolean owned)
	{
		if (bridge != null)
		{
			bridge.owned(itemId, owned);
		}
	}

	@Override
	public void chooseLock(Slot slot)
	{
		if (bridge != null)
		{
			bridge.chooseLock(slot.name());
		}
	}

	@Override
	public void offThread(Runnable work)
	{
		FightSearch searching = search;
		if (searching != null)
		{
			searching.submit(work);
		}
	}

	@Override
	public OwnedItems ownedItems()
	{
		return ownedItems;
	}

	@Override
	public void redrawn()
	{
		if (bridge != null)
		{
			bridge.restyle();
		}
	}

	/**
	 * Swing thread: the account is read on the client thread, then the plan is made on the search thread. While
	 * Best Gear Setup shows the plan, a raid's party and scaling are that plugin's raid settings.
	 */
	@Override
	public void plan()
	{
		Game game = data;
		FightSection view = section;
		if (search == null || view == null || view.getFight() == null)
		{
			return;
		}
		if (game == null)
		{
			view.showLoading();
			return;
		}
		Fights.Fight fight = view.getFight();
		FightChoices choices = view.choices();
		boolean theirs = fight.isRaid() && bridge != null && bridge.isHosted();
		int party = theirs ? hostSetting("raidPartySize", 1) : config.partySize();
		int raidLevel = theirs ? hostSetting("toaRaidLevel", 0) : config.raidLevel();
		int pathLevel = theirs ? hostSetting("toaPathLevel", 0) : config.pathLevel();
		boolean challengeMode = theirs ? Boolean.parseBoolean(configManager.getConfiguration(BgsBridge.HOST, "coxChallengeMode"))
			: config.challengeMode();
		FightSearch searching = search;
		clientThread.invokeLater(() ->
		{
			if (searching != search)
			{
				return;
			}
			Account account;
			try
			{
				account = account(game);
			}
			catch (IllegalArgumentException e)
			{
				searching.cancel();
				SwingUtilities.invokeLater(() -> shown(view, fight, () -> view.showError(e.getMessage())));
				return;
			}
			FightSearch.Job job = FightSearch.Job.builder().data(game).account(account).fight(fight)
				.party(FightSection.party(fight, party)).switchSlots(fight.isRaid() ? config.raidSwitchSlots() : config.switchSlots())
				.maxSwitches(config.maxSwitches()).choices(choices).raidLevel(raidLevel).pathLevel(pathLevel)
				.challengeMode(challengeMode).onTask(!fight.isRaid() && config.onTask()).ancientMagicks(config.ancientMagicks())
				.arceuusSpells(config.arceuusSpells()).unlockedPrayers(config.unlockedPrayers())
				.wildernessItems(config.wildernessItems()).build();
			searching.start(job, generation -> new FightSearch.Listener()
			{
				@Override
				public void progress(double fraction)
				{
					onView(generation, () -> shown(view, fight, () -> view.showProgress(fraction)));
				}

				@Override
				public void searching(int search, int searches)
				{
					onView(generation, () -> shown(view, fight, () -> view.showSearching(search, searches)));
				}

				@Override
				public void planning()
				{
					onView(generation, () -> shown(view, fight, view::showPlanning));
				}

				@Override
				public void done(FightPlanner.Result result)
				{
					onView(generation, () ->
					{
						view.showResult(result, job);
						layout();
					});
				}

				@Override
				public void failed(Throwable e)
				{
					onView(generation, () -> shown(view, fight, () -> view.showError(reason(e))));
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

	/** Swing thread: a plan's news shows only while its fight is the one shown. */
	private static void shown(FightSection view, Fights.Fight fight, Runnable action)
	{
		if (view.getFight() != null && view.getFight().getKey().equals(fight.getKey()))
		{
			action.run();
		}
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
	 * while hosted, else this plugin's own. Throws IllegalArgumentException, with the message to show, for a budget
	 * that isn't an amount.
	 */
	Account account(Game game)
	{
		Levels levels = levels();
		BgsBridge hosting = bridge;
		BgsBridge.Shared shared = hosting == null ? null : hosting.getAccount();
		Account.AccountBuilder account = Account.builder().levels(levels != null ? levels : Levels.maxed())
			.levelsKnown(levels != null);
		if (shared != null)
		{
			account.shared(true).mode(shared.getMode()).budget(shared.getBudget()).locks(Lock.parse(shared.getLocks()))
				.excluded(shared.getExcluded()).owned(OwnedItems.Snapshot.of(ownedItems.relevant(shared.getOwned())))
				.held(OwnedItems.Snapshot.of(shared.getOwned()));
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
			String locks = setting("locks");
			account.locks(Lock.parse(locks == null ? "" : locks));
			Set<Integer> excluded = new HashSet<>();
			for (String id : BestGearSetupPlugin.names(setting("excluded")))
			{
				try
				{
					excluded.add(Integer.parseInt(id));
				}
				catch (NumberFormatException e)
				{
					// Not an item id: left out.
				}
			}
			account.excluded(excluded);
		}
		String blocked = setting("blockedSpells");
		String forced = setting("forcedSpells");
		// The prices also cost the plan's gear, whichever mode it was searched in.
		return account.excludedPrayers(BestGearSetupPlugin.names(setting("excludedPrayers")))
			.spells(SpellFilter.parse(blocked == null ? "" : blocked, forced == null ? "" : forced)).prices(prices(game)).build();
	}

	/**
	 * Client thread: each catalogue item's Grand Exchange price, with untradeables priced by their parts; read again
	 * after a few minutes, and the same map kept while they are unchanged, so kept searches still match it.
	 */
	private Map<Integer, Long> prices(Game game)
	{
		if (game == null)
		{
			return Collections.emptyMap();
		}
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
				section.forget();
			}
		});
	}

	/**
	 * A setting of this plugin's changed: the controls show it and the plan is made with it. While Best Gear Setup
	 * shows the plan, so do its theme and its raid settings.
	 */
	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		String key = event.getKey();
		boolean own = FightsConfig.GROUP.equals(event.getGroup()) && event.getProfile() == null && !"fight".equals(key);
		boolean theirs = BgsBridge.HOST.equals(event.getGroup());
		if (!own && !theirs)
		{
			return;
		}
		SwingUtilities.invokeLater(() ->
		{
			if (panel == null)
			{
				return;
			}
			if (own)
			{
				panel.reload();
				hostedSettings.reload();
				// The choices are redrawn and planned by the control that saved them.
				if (!"choices".equals(key))
				{
					// The fight's and phases' default Max switches is shown with their choices.
					if ("maxSwitches".equals(key))
					{
						section.render();
					}
					section.replan();
				}
			}
			else if (bridge != null && bridge.isHosted())
			{
				if ("theme".equals(key) || "customTheme".equals(key))
				{
					theme();
					section.render();
				}
				else if (HOST_RAID_KEYS.contains(key))
				{
					section.replan();
				}
				else if (HOST_SUPPLY_KEYS.contains(key))
				{
					section.render();
					layout();
				}
			}
		});
	}
}

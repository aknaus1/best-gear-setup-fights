package com.bestgearsetupfights;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.*;
import com.bestgearsetupfights.ui.*;
import com.google.common.collect.Iterables;
import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.Image;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.*;
import net.runelite.api.events.*;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarbitID;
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
@PluginDescriptor(name="Best Gear Setup: Fights",description="Plan gear and switches for multi-phase boss fights and raids",
tags={"gear","setup","switches","boss","phases","raid","planner"})
public class FightsPlugin extends Plugin implements FightSection.Actions {
/** The skills of {@link Levels}, in its constructor's order; remembered per profile for logged-out plans. */
private static final Skill[] SKILLS={Skill.ATTACK,Skill.STRENGTH,Skill.DEFENCE,Skill.RANGED,Skill.MAGIC,
	Skill.PRAYER,Skill.HITPOINTS,Skill.SLAYER};
private static final String LEVELS_KEY="levels";
/** Best Gear Setup's raid settings a hosted raid plan is made with. */
private static final List<String> HOST_RAID_KEYS=Arrays.asList("raidPartySize","toaRaidLevel","toaPathLevel","coxChallengeMode",
	"excludedPrayers","blockedSpells","forcedSpells","excludedSpellbooks","thrall","limitWildernessRisk","maxExpensiveItems","expensiveItemThreshold",
	"maxTotalRisk","ammoCount","attackXp","strengthXp","defenceXp","membersItems","dmmItems","betaItems",
	"bountyHunterItems","requireAtlatlAmmoRecovery","weaponHands","preventManualCast","killSpecials",
	"specEnergy","drainSpecs","weaponPoison","charge","sunfireRunes","currentHitpoints","soulreaperStacks",
	"prayerUnlocks","detectedKandarinHard");
/** Best Gear Setup's settings that change a shown plan's supplies and cost, not its gear. */
private static final List<String> HOST_SUPPLY_KEYS=Arrays.asList("killsPerTrip","fillFood");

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
private static final long PRICES_MILLIS=5*60_000;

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
/** A second copy of the bundled data, waiting for the game cache to name its reskinned items; null once it has. */
private volatile Game unnamed;
/** Bumped on startup and shutdown, so loading queued by an earlier run can't publish into this one. */
private final AtomicInteger lifecycle=new AtomicInteger();
/** The RuneScape profile whose items are loaded; logged out there is none, and this one's stay in use. */
private volatile String profile;
/** Swing thread: the plan was made since the target's entry was last offered, as picking the entry does. */
private boolean planned;
/** Client thread: the levels last read for that profile, kept for when it can't be read logged out. */
private Levels remembered;
/** Client thread: the catalogue's prices, the same map while they don't change, and when they were read. */
private Map<Integer,Long> prices;
private Game pricedGame;
private long pricedAt;

@Provides
FightsConfig provideConfig(ConfigManager configManager){
	return configManager.getConfig(FightsConfig.class);
}

@Override
protected void startUp(){
	int life=lifecycle.incrementAndGet();
	OwnershipRules.init(gson);
	search=new FightSearch(gson);
	// Before the panels: they draw the account's saved choices as they are built.
	profile=configManager.getRSProfileKey();
	section=new FightSection(config,itemManager,spriteManager,this);
	hostedSettings=new FightSettings(config,this,false);
	panel=new FightsPanel(config,section,this);
	navButton=NavigationButton.builder().tooltip("Best Gear Setup: Fights").icon(FightsPanel.icon()).priority(9)
		.panel(panel).build();
	clientToolbar.addNavigation(navButton);
	navShown=true;
	bridge=new BgsBridge(eventBus,() -> section,() -> hostedSettings,
		Fights.raids().stream().map(Fights.Fight::getName).collect(Collectors.toUnmodifiableList()),
		Fights.raids().stream().collect(Collectors.toUnmodifiableMap(Fights.Fight::getName,Fights.Fight::boss)),
		this::onHosted,this::onUnhosted,this::onAccount,
		this::onSelected,event -> section.getFight()==targetFight() && section.encounter(event),
		held -> ownedItems.relevant(held,ammoCount()));
	eventBus.register(bridge);
	search.submit(() -> {
		try {
			Game loaded=WikiData.get(gson).gameData(gson);
			// Ownership rules read the catalogue; built here, off the Swing and client threads.
			OwnershipRules.load();
			ownedItems.catalogue(loaded);
			clientThread.invokeLater(this::loadOwnedItems);
			// Its own copy: the published one is read by searches while this one gains items.
			Game copy=WikiData.get(gson).gameData(gson);
			SwingUtilities.invokeLater(() -> {
				if(life==lifecycle.get()){
					data=loaded;
					unnamed=copy;
					panel.setLoaded();
					// A plan asked for while the data loaded.
					section.replan();
					clientThread.invokeLater(this::nameVariants);
				}
			});
		} catch(Throwable e){
			log.warn("Unable to load the bundled game data",e);
			SwingUtilities.invokeLater(() -> {
				if(life==lifecycle.get()){
					section.showError("could not read the bundled game data.");
				}
			});
		}
	});
}

/** Offered here, not in startUp, so this plugin is registered to hear Best Gear Setup's "hosted". */
@Subscribe
public void onPluginChanged(PluginChanged event){
	BgsBridge offering=bridge;
	if(event.getPlugin()==this && event.isLoaded() && offering!=null){
		offering.offer();
	}
}

@Override
protected void shutDown(){
	lifecycle.incrementAndGet();
	Theme.setCustom("");
	Theme.use(Theme.CLASSIC);
	prices=null;
	pricedGame=null;
	remembered=null;
	ownedItems.setHosted(false);
	bridge.withdraw();
	eventBus.unregister(bridge);
	bridge=null;
	watching=null;
	carried=null;
	inside=null;
	section.raid(null,null,null,null);
	search.stop();
	search=null;
	nav(false);
	navButton=null;
	panel=null;
	section=null;
	hostedSettings=null;
	data=null;
	unnamed=null;
}

private void nav(boolean show){
	if(show!=navShown){
		if(show){
			clientToolbar.addNavigation(navButton);
		} else {
			clientToolbar.removeNavigation(navButton);
		}
		navShown=show;
	}
}

/** A plugin enabled at client launch starts before the game cache has loaded. */
@Subscribe
public void onGameStateChanged(GameStateChanged event){
	if(event.getGameState()!=GameState.LOGGED_IN && event.getGameState()!=GameState.LOADING && inside!=null)
		updateRaid(null);
	nameVariants();
}

/**
	 * Client thread, once the game cache has loaded: each reskin the bundled data folds into its item (an ornament
	 * kit, a recolour) becomes an item of its own, named by the cache, as in Best Gear Setup. Until then a held reskin
	 * counts as nothing, and what that plugin locks or excludes by a reskin's id matches nothing.
	 */
private void nameVariants(){
	Game game=unnamed;
	if(game==null || client.getGameState().getState() < GameState.LOGIN_SCREEN.getState()){
		return;
	}
	unnamed=null;
	int life=lifecycle.get();
	int before=Iterables.size(game.allItems());
	try {
		game.addVariantItems(gson,id -> client.getItemDefinition(id).getName(),id -> client.getItemDefinition(id).isTradeable());
	} catch(RuntimeException e){
		log.warn("Unable to name the reskinned items; plans use the bundled items until the game state next changes",e);
		unnamed=game;
		return;
	}
	log.debug("The game cache named {} reskinned items",Iterables.size(game.allItems())-before);
	SwingUtilities.invokeLater(() -> {
		FightSearch searching=search;
		if(life==lifecycle.get() && searching!=null){
			data=game;
			// The kept searches read the other catalogue.
			searching.cancel();
			searching.clear();
			section.replan();
		}
	});
}

/** Swing thread: Best Gear Setup shows the plan and the settings card, so the side-panel button goes. */
void onHosted(){
	if(panel==null){
		return;
	}
	theme();
	ownedItems.setHosted(true);
	section.setHosted(true);
	target();
	nav(false);
}

/**
	 * Swing thread: the plan is back, and goes in this plugin's panel with RuneLite's colours. The card Best Gear
	 * Setup themed is replaced by a new one for the next time.
	 */
void onUnhosted(){
	if(panel==null){
		return;
	}
	Theme.setCustom("");
	Theme.use(Theme.CLASSIC);
	ownedItems.setHosted(false);
	hostedSettings=new FightSettings(config,this,false);
	panel.takeBack();
	nav(true);
}

/**
	 * Swing thread, while hosted: Best Gear Setup searched a target, or its items or settings changed; else it sent the
	 * same snapshot, maybe with its Version picker rebuilt, so the entry is offered again and the plan made stays.
	 */
void onAccount(boolean changed){
	// A replacement search leaves the previous plan visible for the same fight.
	if(section!=null && (!changed || targetFight()==section.getFight()))
		section.refreshHeld();
	if(changed){
		target();
	} else {
		entry();
	}
}

@Override
public Map<Integer,Long> held(){
	BgsBridge.Shared current=shared();
	return current==null ? null : current.getOwned();
}

/** Swing thread, while hosted: the shown fight's entry, offered again. */
private void entry(){
	Fights.Fight fight=targetFight();
	if(section!=null && fight!=null && !fight.isRaid() && fight==section.getFight()){
		bridge.entry("Full fight");
	}
}

/**
	 * Swing thread: the plan now shows in Best Gear Setup, its entry picked in the Version picker or a raid searched,
	 * or no longer.
	 */
void onSelected(){
	if(section==null || bridge==null || !bridge.isSelected()){
		return;
	}
	// A raid just searched is said to show before its snapshot was followed: target() plans it.
	if(targetFight()!=section.getFight()){
		return;
	}
	publishLayout();
	// Picked again with nothing changed since its plan (a change plans it again anyway): that plan stays.
	if(!planned || section.getResult()==null){
		planned=true;
		section.plan();
	}
}

/**
	 * Swing thread: the bank lays out the whole fight while its entry is picked: the gear worn going in, and the
	 * inventory with every switch and special attack weapon where it is clicked and the runes, boosts and food its
	 * targets need.
	 */
@Override
public void publishLayout(){
	if(!hosted() || !bridge.isSelected())
		return;
	FightSection.PackedPlan plan=section==null ? null : section.layout(bankSections());
	if(plan==null)
		bridge.layout(Map.of(),List.of(),List.of(),List.of(),List.of());
	else
		bridge.layout(plan.getWorn(),plan.getInventory(),plan.getSpecItems(),plan.getPreparation(),section.phaseGear());
}

/**
	 * Swing thread, while hosted: offer the boss fight of Best Gear Setup's target as its Version picker's entry, and
	 * plan it while that is picked, as its search just ran. A raid is searched by its own name, shows with no entry
	 * and is planned the same way.
	 */
private void target(){
	if(section==null || !hosted()){
		return;
	}
	// Nothing shows until a target that is a fight was searched.
	Fights.Fight fight=targetFight();
	section.setFight(fight,-1);
	planned=false;
	bridge.entry(fight==null || fight.isRaid() ? null : "Full fight");
	// Picked by this offer, it is planned already.
	if(!planned && bridge.isSelected()){
		planned=true;
		section.plan();
	}
}

/** Swing thread: Best Gear Setup's theme, so what this plugin colours itself matches what that plugin themes. */
private void theme(){
	String custom=host("customTheme");
	Theme.setCustom(custom==null ? "" : custom);
	try {
		Theme.use(Theme.valueOf(host("theme")));
	} catch(RuntimeException e){
		// None saved: its default.
		Theme.use(Theme.CLASSIC);
	}
}

private BgsBridge.Shared shared(){
	BgsBridge hosting=bridge;
	return hosting==null ? null : hosting.getAccount();
}

private Fights.Fight targetFight(){
	BgsBridge.Shared shared=shared();
	return Fights.forTarget(shared==null ? null : shared.getTarget());
}

@Override
public boolean bankSections(){
	return bridge!=null && bridge.isBankSections();
}

private boolean hosted(){
	return bridge!=null && bridge.isHosted();
}

private String host(String key){
	return configManager.getConfiguration(BgsBridge.HOST,key);
}

private int ammoCount(){
	return Math.max(0,hostSetting("ammoCount",0));
}

private boolean enabled(String key){
	return !"false".equals(host(key));
}

/** These host enums all default to their first entry. */
private <T extends Enum<T>> T choice(String key,T[] values){
	String saved=host(key);
	for(T value : values)
		if(value.name().equals(saved)) return value;
	return values[0];
}

/** Capture host constraints on the client thread. The planner still ranks complete routes by combat time. */
void hostRules(Account.AccountBuilder account,String unlocks,SpellFilter spells){
	Set<Style.Type> styles=EnumSet.allOf(Style.Type.class);
	styles.removeIf(type -> !enabled("style"+Game.titleCase(type.name().toLowerCase(Locale.ROOT))));
	account.filters(Limits.builder().styles(styles).weaponHands(choice("weaponHands",WeaponHands.values()))
		.attackXp(enabled("attackXp")).strengthXp(enabled("strengthXp")).defenceXp(enabled("defenceXp"))
		.membersItems(enabled("membersItems")).dmmItems(Boolean.parseBoolean(host("dmmItems")))
		.betaItems(Boolean.parseBoolean(host("betaItems"))).bountyHunterItems(Boolean.parseBoolean(host("bountyHunterItems")))
		.requireAtlatlAmmoRecovery(enabled("requireAtlatlAmmoRecovery")).preventManualCast(Boolean.parseBoolean(host("preventManualCast")))
		.killSpecials(enabled("killSpecials")).specEnergy(choice("specEnergy",SpecEnergy.values()))
		.drainSpecs(choice("drainSpecs",DrainSpecs.values())).build());
	account.modifiers(CombatModifiers.builder().charge(Boolean.parseBoolean(host("charge")))
		.markOfDarkness(!spells.getBlocked().contains("mark of darkness"))
		.sunfireRunes(Boolean.parseBoolean(host("sunfireRunes"))).weaponPoison(choice("weaponPoison",WeaponPoison.values()))
		.currentHitpoints(hostSetting("currentHitpoints",0)).soulreaperStacks(hostSetting("soulreaperStacks",0))
		.unlocks(unlocks==null ? Names.exact("unlock flags").keySet() : BestGearSetupPlugin.names(unlocks))
		.kandarinDiary(Boolean.parseBoolean(configManager.getRSProfileConfiguration(BgsBridge.HOST,"detectedKandarinHard"))).build());
}

/** A whole-number setting of Best Gear Setup's, or the fallback when none is saved. */
private int hostSetting(String key,int fallback){
	try {
		return Integer.parseInt(host(key));
	} catch(RuntimeException e){
		return fallback;
	}
}

@Override
public void save(String key,String value){
	String account=profile;
	if("choices".equals(key) && account!=null){
		configManager.setConfiguration(FightsConfig.GROUP,account,key,value);
		return;
	}
	configManager.setConfiguration(FightsConfig.GROUP,key,value);
}

/**
	 * The choices of the account in use, which keeps its own whichever RuneLite profile is active. One with none saved
	 * yet, and no account at all, reads the RuneLite profile's.
	 */
@Override
public String choices(){
	String account=profile;
	return account==null ? null : configManager.getConfiguration(FightsConfig.GROUP,account,"choices");
}

/** A rule or supply setting: Best Gear Setup's while it shows the plan, else this plugin's own copy of it. */
@Override
public String setting(String key){
	return configManager.getConfiguration(hosted() && !key.startsWith("downtime_") ? BgsBridge.HOST : FightsConfig.GROUP,key);
}

@Override
public void challengeMode(boolean on){
	if(hosted()){
		bridge.set("coxChallengeMode",String.valueOf(on));
	} else {
		save("challengeMode",String.valueOf(on));
	}
}

/** A rule the result's menus changed: Best Gear Setup stores its own, and the plan follows the change. */
@Override
public void set(String key,String value){
	if(hosted()){
		bridge.set(key,value);
	} else {
		save(key,value);
	}
}

/** Best Gear Setup's mark while it shows the plan, else this plugin's own; the plan follows the change. */
@Override
public void owned(int itemId,boolean owned){
	if(hosted()){
		bridge.owned(itemId,owned);
	} else {
		clientThread.invokeLater(() -> {
			ownedItems.setManual(itemId,owned);
			SwingUtilities.invokeLater(() -> {
				if(section!=null){
					section.replan();
				}
			});
		});
	}
}

@Override
public boolean chooseLock(Slot slot){
	if(!hosted()){
		return false;
	}
	bridge.chooseLock(slot.name());
	return true;
}

@Override
public void offThread(Runnable work){
	FightSearch searching=search;
	if(searching!=null){
		searching.submit(work);
	}
}

@Override
public OwnedItems ownedItems(){
	return ownedItems;
}

@Override
public boolean picture(String monster,Consumer<Image> to){
	BgsBridge hosting=bridge;
	return hosting!=null && hosting.picture(monster,to);
}

@Override
public void redrawn(){
	if(bridge!=null){
		bridge.restyle();
	}
}

/**
	 * Swing thread: the account is read on the client thread, then the plan is made on the search thread. While
	 * Best Gear Setup shows the plan, a raid's party and scaling are that plugin's raid settings.
	 */
@Override
public void plan(){
	Game game=data;
	FightSection view=section;
	if(search==null || view==null || view.getFight()==null){
		return;
	}
	if(game==null){
		view.showLoading();
		return;
	}
	Fights.Fight fight=view.getFight();
	FightChoices choices=view.choices();
	boolean theirs=fight.isRaid() && hosted();
	int party=theirs ? hostSetting("raidPartySize",1) : config.partySize();
	int raidLevel=theirs ? hostSetting("toaRaidLevel",0) : config.raidLevel();
	int pathLevel=theirs ? hostSetting("toaPathLevel",0) : config.pathLevel();
	boolean challengeMode=theirs ? Boolean.parseBoolean(host("coxChallengeMode"))
		: config.challengeMode();
	long[] risk=wildernessRisk();
	FightSearch searching=search;
	clientThread.invokeLater(() -> {
		if(searching!=search){
			return;
		}
		Account account;
		try {
			account=account(game);
		} catch(IllegalArgumentException e){
			searching.cancel();
			SwingUtilities.invokeLater(() -> shown(view,fight,() -> view.showError(e.getMessage())));
			return;
		}
		FightSearch.Job job=FightSearch.Job.builder().data(game).account(account).fight(fight)
			.party(FightSection.party(fight,party)).switchSlots(fight.isRaid() ? config.raidSwitchSlots() : config.switchSlots())
			.maxSwitches(config.maxSwitches()).choices(choices).raidLevel(raidLevel).pathLevel(pathLevel)
			.challengeMode(challengeMode).onTask(!fight.isRaid() && onTask()).ancientMagicks(config.ancientMagicks())
			.arceuusSpells(config.arceuusSpells()).unlockedPrayers(account.isShared() || config.unlockedPrayers())
			.wildernessItems(risk[0] > 0 ? (int) risk[1] : 0).wildernessLimited(risk[0] > 0).wildernessThreshold(risk[2])
			.wildernessMaxRisk(risk[3]).build();
		searching.start(job,generation -> new FightSearch.Listener(){
			@Override
			public void progress(double fraction){
				onView(generation,() -> shown(view,fight,() -> view.showProgress(fraction)));
			}

			@Override
			public void searching(int search,int searches){
				onView(generation,() -> shown(view,fight,() -> view.showSearching(search,searches)));
			}

			@Override
			public void planning(int layout,int layouts,double fraction){
				onView(generation,() -> shown(view,fight,() -> view.showPlanning(layout,layouts,fraction)));
			}

			@Override
			public void done(FightPlanner.Result result,FightChoices resolved){
				onView(generation,() -> {
					view.showResult(result,job,resolved);
					publishLayout();
				});
			}

			@Override
			public void failed(Throwable e){
				onView(generation,() -> shown(view,fight,() -> view.showError(reason(e))));
			}
		});
	});
}

/**
	 * A Wilderness fight's risk limit: whether there is one (1 or 0), the most expensive items, the GP an item is
	 * expensive from and the most GP the rest may lose (0 for no cap). Best Gear Setup's Wilderness limit while
	 * hosted, with its defaults for what isn't an amount; else this plugin's Wilderness items risked.
	 */
long[] wildernessRisk(){
	if(!hosted()){
		return new long[]{config.wildernessItems() > 0 ? 1 : 0,config.wildernessItems(),1_000_000,0};
	}
	long threshold=Budget.parse(host("expensiveItemThreshold"));
	long most=Budget.parse(host("maxTotalRisk"));
	return new long[]{Boolean.parseBoolean(host("limitWildernessRisk")) ? 1 : 0,
		Math.max(0,Math.min(11,hostSetting("maxExpensiveItems",3))),threshold < 0 ? 1_000_000 : threshold,Math.max(0,most)};
}

/** Best Gear Setup's Slayer task setting, as its search of the target resolved it, while hosted; else this plugin's. */
boolean onTask(){
	BgsBridge.Shared shared=shared();
	return shared!=null ? shared.isOnTask() : config.onTask();
}

/** The failure's message, else its kind, e.g. OutOfMemoryError, also when wrapped in an ExecutionException. */
static String reason(Throwable e){
	Throwable shown=e instanceof ExecutionException && e.getCause()!=null ? e.getCause() : e;
	return shown.getMessage()!=null ? shown.getMessage() : shown.getClass().getSimpleName();
}

/** Swing thread: a plan's news shows only while its fight is the one shown. */
private static void shown(FightSection view,Fights.Fight fight,Runnable action){
	if(view.getFight()!=null && view.getFight().getKey().equals(fight.getKey())){
		action.run();
	}
}

/** Swing thread, later, while that plan is the latest. */
private void onView(int generation,Runnable action){
	FightSearch searching=search;
	SwingUtilities.invokeLater(() -> {
		if(searching!=null && searching==search && searching.isCurrent(generation)){
			action.run();
		}
	});
}

/**
	 * Client thread, once the data and ownership rules have loaded: levels, and Best Gear Setup's items and settings
	 * while hosted, else this plugin's own. Throws IllegalArgumentException, with the message to show, for a budget
	 * that isn't an amount.
	 */
Account account(Game game){
	Levels levels=levels();
	BgsBridge.Shared shared=shared();
	SpellFilter spells=SpellFilter.parse(setting("blockedSpells"),setting("forcedSpells"));
	Account.AccountBuilder account=Account.builder().levels(levels!=null ? levels : Levels.maxed())
		.levelsKnown(levels!=null).spells(spells);
	String unlocks=configManager.getRSProfileConfiguration(BgsBridge.HOST,"prayerUnlocks");
	if(shared!=null){
		int count=ammoCount();
		// An older host cannot tell us what shops sell. Never assume GE purchases under No GE.
		boolean missing=!shared.isShopSettingKnown() && !shared.getMode().isHeldOnly() && Boolean.parseBoolean(host("noGe"));
		account.ammoCount(count).shopsUnavailable(missing).shops(missing ? ShopStock.of(Map.of(),Map.of()) : shared.getShops());
		account.shared(true).mode(shared.getMode()).budget(shared.getBudget()).tradeableOnly(shared.isTradeableOnly())
			.locks(Lock.parse(shared.getLocks())).excluded(shared.getExcluded())
			.owned(OwnedItems.Snapshot.of(ownedItems.relevant(shared.getOwned(),count)))
			.held(OwnedItems.Snapshot.of(shared.getOwned()));
		hostRules(account,unlocks,spells);
	} else {
		if(client.getGameState()==GameState.LOGGED_IN && client.getRealSkillLevel(Skill.HITPOINTS)>=10){
			Set<String> known=new TreeSet<>();
			if(client.getVarbitValue(net.runelite.api.gameval.VarbitID.KR_KNIGHTWAVES_STATE)>=8)
				known.addAll(List.of("chivalry","piety"));
			Names.exact("unlock flags").forEach((name,id) -> {
				if(client.getVarbitValue(id)==1) known.add(name);
			});
			unlocks=String.join(",",known);
			configManager.setRSProfileConfiguration(FightsConfig.GROUP,"prayerUnlocks",unlocks);
		} else if(unlocks==null){
			unlocks=configManager.getRSProfileConfiguration(FightsConfig.GROUP,"prayerUnlocks");
		}
		long budget=Budget.parse(config.budget());
		if(budget < 0 && config.mode()==SearchMode.BUDGET){
			throw new IllegalArgumentException("the budget \""+config.budget()+"\" isn't an amount such as 50m");
		}
		account.mode(config.mode()).budget(Math.max(0,budget)).owned(ownedItems.capture(config.mode()))
			.bankKnown(ownedItems.isBankKnown());
		account.locks(Lock.parse(setting("locks")));
		account.excluded(BestGearSetupPlugin.ids(setting("excluded")));
	}
	if(unlocks!=null){
		Set<String> locked=new HashSet<>(FightSearch.UNLOCKED_PRAYERS);
		locked.removeAll(BestGearSetupPlugin.names(unlocks));
		account.lockedPrayers(locked);
	}
	if(!"false".equals(setting("thrall"))){
		String key="kingdomDivided";
		if(client.getGameState()==GameState.LOGGED_IN){
			boolean done=Quest.A_KINGDOM_DIVIDED.getState(client)==QuestState.FINISHED;
			configManager.setRSProfileConfiguration(FightsConfig.GROUP,key,done);
			account.thrall(done);
		} else {
			String saved=configManager.getRSProfileConfiguration(FightsConfig.GROUP,key);
			account.thrall(!"false".equals(saved==null ? configManager.getRSProfileConfiguration(BgsBridge.HOST,key) : saved));
		}
	}
	// The prices also cost the plan's gear, whichever mode it was searched in.
	return account.excludedPrayers(BestGearSetupPlugin.names(setting("excludedPrayers")))
		.excludedSpellbooks(BestGearSetupPlugin.names(setting("excludedSpellbooks")))
		.prices(prices(game)).build();
}

/**
	 * Client thread: each catalogue item's Grand Exchange price, with untradeables priced by their parts; read again
	 * after a few minutes, and the same map kept while they are unchanged, so kept searches still match it.
	 */
private Map<Integer,Long> prices(Game game){
	if(game==null){
		return Collections.emptyMap();
	}
	long now=System.currentTimeMillis();
	if(prices!=null && game==pricedGame && now-pricedAt < PRICES_MILLIS){
		return prices;
	}
	Map<Integer,Long> read=new HashMap<>();
	for(Gear item : game.allItems()){
		read.computeIfAbsent(item.getId(),id -> ItemCosts.price(item,itemManager::getItemPrice,
			i -> itemManager.getItemComposition(i).isTradeable()));
	}
	if(!read.equals(prices) || game!=pricedGame){
		prices=Collections.unmodifiableMap(read);
	}
	pricedGame=game;
	pricedAt=now;
	return prices;
}

/**
	 * Client thread: the live base levels, remembered for this profile; logged out, the saved ones, else the last
	 * ones read (logged out there is no profile, so nothing saved can be read), else null.
	 */
private Levels levels(){
	int[] l=null;
	if(client.getGameState()==GameState.LOGGED_IN && client.getRealSkillLevel(Skill.HITPOINTS)>=10){
		l=Arrays.stream(SKILLS).mapToInt(client::getRealSkillLevel).toArray();
		configManager.setRSProfileConfiguration(FightsConfig.GROUP,LEVELS_KEY,
			Arrays.toString(l).replaceAll("[\\[\\] ]",""));
	} else {
		try {
			l=Arrays.stream(configManager.getRSProfileConfiguration(FightsConfig.GROUP,LEVELS_KEY).split(","))
				.mapToInt(Integer::parseInt).toArray();
		} catch(RuntimeException ignored){
			// None saved or readable: the last ones read stay.
		}
	}
	if(l!=null && l.length==SKILLS.length){
		remembered=new Levels(l[0],l[1],l[2],l[3],l[4],l[5],l[6],l[7]);
	}
	return remembered;
}

/**
	 * Client thread, once the ownership rules have loaded: the profile's saved containers, then the live ones over
	 * them. On this thread no container event can land between the two, so a saved one never replaces a live one.
	 */
private void loadOwnedItems(){
	ownedItems.load();
	// No container event fires for what is already held when the plugin starts.
	if(client.getGameState()!=GameState.LOGGED_IN){
		return;
	}
	for(int id : new int[]{InventoryID.INV,InventoryID.WORN}){
		ItemContainer container=client.getItemContainer(id);
		if(container!=null){
			ownedItems.onContainerChanged(id,container);
		}
	}
	ownedItems.publish();
}

@Subscribe
public void onItemContainerChanged(ItemContainerChanged event){
	ownedItems.onContainerChanged(event.getContainerId(),event.getItemContainer());
}

@Subscribe
public void onGameTick(GameTick event){
	ownedItems.settle();
	String key=raid();
	if(key==null || client.getItemContainer(InventoryID.INV)!=null && client.getItemContainer(InventoryID.WORN)!=null)
		updateRaid(key);
}

private void updateRaid(String raid){
	var held=raid==null ? null : ownedItems.capture(SearchMode.INVENTORY_ONLY);
	String book=raid==null ? null : spellbook(client.getVarbitValue(VarbitID.SPELLBOOK));
	var view=section;
	if(view!=null && (held!=carried || !Objects.equals(raid,inside) || !Objects.equals(book,activeBook) || view!=watching)){
		watching=view;
		carried=held;
		inside=raid;
		activeBook=book;
		SwingUtilities.invokeLater(() -> {
			if(section==view) view.raid(raid,held,search,book);
		});
	}
}

static String spellbook(int id){
	switch(id){
		case 0: return "standard";
		case 1: return "ancient";
		case 2: return "lunar";
		case 3: return "arceuus";
		default: return "unknown";
	}
}

private String activeBook;
private String inside;
private OwnedItems.Snapshot carried;
private FightSection watching;

/** Client thread. Party membership in a raid lobby is not enough. */
String raid(){
	if(client.getGameState()!=GameState.LOGGED_IN) return null;
	if(client.getVarbitValue(VarbitID.RAIDS_CLIENT_INDUNGEON)==1) return "cox";
	var world=client.getTopLevelWorldView();
	if(world==null || !world.isInstance()) return null;
	if(client.getVarbitValue(VarbitID.TOB_CLIENT_PARTYSTATUS)==2) return "tob";
	if(client.getVarbitValue(VarbitID.TOA_CLIENT_PARTYSTATUS)>0) return "toa";
	return client.getVarbitValue(VarbitID.TFA_CLIENT_PARTYSTATUS)>0 && client.getVarbitValue(VarbitID.TFA_CLIENT_SPECTATE_MODE)==0 ? "tfa" : null;
}

/**
	 * Another account's profile: its items and levels, and none of the last one's plans, which a running plan can't
	 * show either. Logging out leaves no profile; what was loaded stays in use until another loads.
	 */
@Subscribe
public void onRuneScapeProfileChanged(RuneScapeProfileChanged event){
	String key=event.getNewProfile();
	if(key==null || key.equals(profile)){
		return;
	}
	profile=key;
	updateRaid(null);
	remembered=null;
	FightSearch searching=search;
	if(searching!=null){
		searching.cancel();
		searching.clear();
		// After the bundled data, which the ownership rules read.
		searching.submit(() -> clientThread.invokeLater(this::loadOwnedItems));
	}
	SwingUtilities.invokeLater(() -> {
		if(panel!=null){
			section.forget();
			planned=false;
		}
	});
}

/**
	 * A setting of this plugin's changed: the controls show it and the plan is made with it. While Best Gear Setup
	 * shows the plan, so do its theme and its raid settings.
	 */
@Subscribe
public void onConfigChanged(ConfigChanged event){
	String key=event.getKey();
	boolean own=FightsConfig.GROUP.equals(event.getGroup()) && event.getProfile()==null && !"fight".equals(key) && !key.startsWith("downtime_");
	boolean theirs=BgsBridge.HOST.equals(event.getGroup());
	if(!own && !theirs){
		return;
	}
	SwingUtilities.invokeLater(() -> {
		if(panel==null){
			return;
		}
		if(own){
			panel.reload();
			hostedSettings.reload();
			// The choices are redrawn and planned by the control that saved them.
			if(!"choices".equals(key)){
				// The fight's and phases' default Max switches is shown with their choices.
				if("maxSwitches".equals(key)){
					section.render();
				}
				section.replan();
			}
		} else if(hosted()){
			if("theme".equals(key) || "customTheme".equals(key)){
				theme();
				section.render();
			} else if(HOST_RAID_KEYS.contains(key) || key.startsWith("style")
				|| "noGe".equals(key) && shared()!=null && !shared().isShopSettingKnown()){
				section.replan();
			} else if(HOST_SUPPLY_KEYS.contains(key)){
				section.render();
				publishLayout();
			}
		}
	});
}
}

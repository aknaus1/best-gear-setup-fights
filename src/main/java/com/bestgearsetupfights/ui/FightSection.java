package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.BestGearSetupPlugin;
import com.bestgearsetupfights.FightsConfig;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.BoostAccess;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.*;
import com.bestgearsetupfights.plan.FightPlanner.Result;
import com.bestgearsetupfights.plan.FightPlanner.Row;
import com.bestgearsetupfights.supplies.RaidPrayer;
import com.bestgearsetupfights.supplies.Supplies;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.*;
import java.util.List;
import java.util.function.*;
import java.util.stream.Collectors;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import lombok.*;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.SpriteID;
import net.runelite.client.game.*;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ImageUtil;
import static com.bestgearsetupfights.ui.PanelParts.*;
import static com.bestgearsetupfights.ui.Sidebar.*;
import static com.bestgearsetupfights.ui.Controls.*;

/**
 * A fight's plan as pages: first the gear to wear going in and what to carry, then each phase or raid target. A page
 * is Best Gear Setup's own result view of that target, with its style tabs, equipment, figures, cost and other
 * setups, under a pager and the Max switches choices; picking a style tab plans the target with that style. The
 * result pages keep one height. Best Gear Setup shows it in place of its result while the plan is
 * picked in its Version picker; this plugin's own panel shows it under its fight picker. Swing thread only.
 */
@lombok.extern.slf4j.Slf4j
public class FightSection extends JPanel {
/** What the section asks of the plugin. */
public interface Actions extends BestGearSetupPlugin.Host {
	/** Whether the host can put pouch runes outside inventory cells. */
	default boolean bankSections(){
		return false;
	}

	/** Refresh the hosted inventory highlights when the displayed phase changes. */
	default void publishLayout(){}

	/** Complete stacks from the host, including supplies a search ignores. */
	default Map<Integer,Long> held(){ return null; }

	/** Plan the section's fight with its choices and the saved settings. */
	void plan();

	/** Save a setting of this plugin's config group. */
	void save(String key,String value);

	/** Sets the Chambers of Xeric's Challenge Mode where the plan reads it: Best Gear Setup's setting while it shows the plan. */
	default void challengeMode(boolean on){
		save("challengeMode",String.valueOf(on));
	}

	/** Every fight's choices as saved for the account in use, or null to read this plugin's setting. */
	default String choices(){
		return null;
	}

	/**
		 * Asks for a bundled monster's picture, handed over on the Swing thread now or once it is drawn; false when
		 * no one draws them (Best Gear Setup doesn't show the plan).
		 */
	default boolean picture(String monster,Consumer<Image> to){
		return false;
	}

	/** The section changed its components, e.g. so Best Gear Setup can theme them while it shows them. */
	default void redrawn(){
	}
}

private static final int CARRY_COLUMNS=5;
/** The width small text wraps at, in the px of Swing's HTML, to fit where Best Gear Setup shows the section. */
private static final int TEXT_WIDTH=150;
private static final Color ERROR_COLOR=new Color(0xFF6B6B);
/** The pager's first page, with the gear worn going in, in place of a room. */
private static final int GOING_IN=-1;
/** No page was turned to yet, so the pager starts where the fight does. */
private static final int UNSET=-2;
/** The pager's page with a raid's layout. */
private static final int LAYOUT=-3;
/** The up arrow of a Layout row, beside the shared chevrons' directions. */

private final transient FightsConfig config;
private final transient ItemManager items;
private final transient SpriteCache sprites;
private final transient Actions actions;
private final transient SkillIconManager skillIcons=new SkillIconManager();
/** What the result views ask of Best Gear Setup's plugin, answered for the shown plan; null without one. */
private transient BestGearSetupPlugin view;
private transient List<Page> pages=List.of();
private JPanel pagerRow;
/** Where a page's picture goes in the page picker's list while it has none. */
private static final Icon NO_PICTURE=new ImageIcon(new java.awt.image.BufferedImage(22,20,java.awt.image.BufferedImage.TYPE_INT_ARGB));
/** The pictures asked for, by monster: null while one isn't drawn. */
private final transient Map<String,Icon> pictures=new HashMap<>();
private JPanel content;
private boolean layoutOnly;
/** Each page's Search details, which open and close together. */
private final transient List<AbstractButton> detailToggles=new ArrayList<>();
private final transient List<JComponent> details=new ArrayList<>();
private boolean detailsOpen;
/** What the page being built says first in its Search details. */
private final transient List<String> pageLines=new ArrayList<>();
private final JPanel body=new JPanel();
/** The room, or {@link #GOING_IN}, and the target in it that the pager shows. */
private int pageGroup=UNSET;
private int pageTarget;
@Getter
private transient Fights.Fight fight;
/** The raid room with the searched target, where the pager starts; -1 for none. */
private int focus=-1;
/** The Layout page's rows as last built, which the next ones slide on from. */
private Rows laidOut;
/** The plan shown, or null. */
@Getter
private transient Result result;
private transient Account account;
private transient List<Supplies.Supply> restores=List.of();
private transient PackedPlan packed;
/** The job the shown plan was made for, or null. */
private transient FightSearch.Job job;
private transient FightSearch worker;
private transient OwnedItems.Snapshot kit;
private String raid;
private String activeBook,plannedBook;
private Object npc;
private int observed=-1;
private Specials drains=Specials.NONE;
private transient volatile Object pending;
private transient Row current;
private JPanel overlay;
private JLabel pagePosition;
private String planPosition;
/** The route shown by Auto, separate from the saved choices used to replan. */
private transient FightChoices recommendation;
/** The title and the text of each card shown in a plan's place. */
private final List<JLabel[]> waiting=new ArrayList<>();
/** A plan was asked for this fight, so a change to its settings plans it again. */
private boolean active;
@Getter
private boolean hosted;
/** The plan's search under way, or null. */
private String searching;
private String status="";
/** The progress shown with the status, or -1 for none. */
private int percent=-1;
private boolean failed;
private JTextArea statusText;
private JProgressBar bar;
private JPanel statusRow;

public FightSection(FightsConfig config,ItemManager items,SpriteManager spriteManager,Actions actions){
	super(new BorderLayout());
	this.config=config;
	this.items=items;
	this.sprites=new SpriteCache(spriteManager);
	this.actions=actions;
	setName("fightSection");
	setOpaque(false);
	clearColumn(body);
	add(body,BorderLayout.NORTH);
	render();
}

/** Whether Best Gear Setup shows the section: its target is the fight, and its settings the raid's. */
public void setHosted(boolean hosted){
	if(!hosted) observed=-1;
	this.hosted=hosted;
	packed=null;
	// A Best Gear Setup started again answers afresh the pictures still asked of it.
	pictures.values().removeIf(Objects::isNull);
	render();
}

/** Show this fight, or nothing for null; another fight than the one shown starts without a plan. */
public void setFight(Fights.Fight shown,int room){
	if(shown==null || fight==null || !shown.getKey().equals(fight.getKey())){
		reset();
	}
	if(fight!=shown || focus!=room){
		packed=null;
		pageGroup=UNSET;
		pageTarget=0;
	}
	fight=shown;
	focus=room;
	render();
}

/** The choices saved for the shown fight. */
public FightChoices choices(){
	return fight==null ? FightChoices.NONE
		: FightChoices.parse(saved()).getOrDefault(fight.getKey(),FightChoices.NONE).in(fight);
}

private FightChoices displayedChoices(){
	FightChoices saved=choices();
	return result!=null && recommendation!=null && saved.automatic(fight) && saved.equals(job.getChoices().in(fight))
		? recommendation : saved;
}

private String saved(){
	String saved=actions.choices();
	return saved!=null ? saved : config.choices();
}

/** Plan the shown fight. */
public void plan(){
	if(fight==null){
		return;
	}
	active=true;
	// A plan this one replaces may have been searching.
	searching=null;
	status("Planning...",0,false);
	actions.plan();
}

/** Plan the shown fight again if a plan was asked for it, e.g. with new items or settings. */
public void replan(){
	if(active){
		plan();
	}
}

/** Another account's profile loaded: its plan is no longer shown, nor made again on a change. */
public void forget(){
	reset();
	// Another account's fight opens as a new one does, not at the page the last account left.
	pageGroup=UNSET;
	pageTarget=0;
	render();
}

/** Drops the plan shown and what was under way for it. */
private void reset(){
	pending=null;
	observed=-1;
	npc=null;
	current=null;
	plannedBook=null;
	result=null;
	packed=null;
	restores=List.of();
	view=null;
	account=null;
	job=null;
	active=false;
	searching=null;
	status="";
	percent=-1;
}

/** Packing also depends on choices and supply settings that can change without replacing the plan. */
@Value
private static class PackingOptions {
	boolean sections;
	List<Integer> order;
	Set<Integer> excluded;
	boolean fillFood;
	int kills;
	boolean sunfire;
}

/** An immutable bank layout for the whole plan, shared with Going in. Only the phase outlines change per page. */
@RequiredArgsConstructor(access=AccessLevel.PRIVATE)
public static final class PackedPlan {
	private final PackingOptions options;
	private final Row against;
	private final List<Potion> prepots;
	private final Map<Integer,String> bring;
	@Getter private final Map<String,Integer> worn;
	@Getter private final List<Integer> specItems;
	@Getter private final List<List<Integer>> preparation;
	@Getter private final List<List<Integer>> inventory;
}

/** What to send to the host, or null to clear the previous layout. */
public PackedPlan layout(boolean sections){
	return result==null || result.getWorn()==null ? null : pack(displayedChoices(),sections);
}

/** The bank inventory, with separate preparation cells when the host supports them. */
public List<List<Integer>> inventory(List<List<Integer>> preparation){
	if(result==null)
		return List.of();
	PackedPlan plan=pack(displayedChoices(),preparation!=null);
	if(preparation!=null)
		preparation.addAll(plan.preparation);
	return plan.inventory;
}

private PackedPlan pack(FightChoices choices,boolean sections){
	List<Integer> order=fight.isRaid() ? choices.order(fight) : List.of();
	PackingOptions options=new PackingOptions(sections,order,view==null ? Set.of() : view.getExcluded(),
		view!=null && view.fillFood(),view==null ? 0 : view.getKillsPerTrip(),view!=null && view.isSunfireRunes());
	if(packed!=null && packed.options.equals(options))
		return packed;

	List<Row> drunk=new ArrayList<>();
	Row against=opening(order,drunk);
	List<Potion> prepots=view==null ? List.of() : FightResult.prepots(drunk,account);
	List<List<Integer>> preparation=new ArrayList<>();
	if(sections)
		prepots.forEach(p -> preparation.add(FightResult.bankCell(FightResult.BOOST,BoostAccess.itemIds(p))));
	Map<Integer,String> bring=new LinkedHashMap<>();
	List<List<Integer>> inventory=FightResult.inventory(view,account,result,sections ? preparation : null,
		restores,laterBoosts(drunk),bring);
	Map<String,Integer> worn=new LinkedHashMap<>();
	if(result.getWorn()!=null){
		for(Slot slot : Slot.values()){
			Gear item=result.getWorn().get(slot);
			if(item!=null)
				worn.put(slot.name(),item.getId());
		}
	}
	packed=new PackedPlan(options,against,List.copyOf(prepots),Collections.unmodifiableMap(bring),
		Collections.unmodifiableMap(worn),List.copyOf(result.specItems()),List.copyOf(preparation),inventory);
	return packed;
}

/** Outside potions for rooms after the opening unit, shared by Going in and the bank. */
private List<Potion> laterBoosts(List<Row> drunk){
	if(view==null || !fight.isRaid())
		return List.of();
	List<Row> later=FightResult.rows(result);
	later.removeAll(drunk);
	return FightResult.prepots(later,account);
}

/** Pre-pot for every phase of the first playable room, including a puzzle on the same path. */
private Row opening(List<Integer> order,List<Row> drunk){
	if(result==null || result.getWorn()==null) return null;
	if(!fight.isRaid()){
		drunk.addAll(FightResult.rows(result));
		return drunk.isEmpty() ? null : drunk.get(0);
	}
	for(int g : order){
		var room=planned(g);
		if(room==null) continue;
		var rows=FightResult.rows(room);
		if(rows.isEmpty()) continue;
		for(int member : fight.getLayout().unit(g)){
			var part=planned(member);
			if(part!=null) drunk.addAll(FightResult.rows(part));
		}
		return rows.get(0);
	}
	return null;
}

public void showLoading(){
	status("Loading game data...",-1,false);
}

public void showProgress(double fraction){
	String text=searching==null ? "Searching the targets" : searching;
	int progress=(int) Math.round(fraction*100);
	if(percent>=0 && text.equals(status)){
		percent=progress;
		bar.setValue(progress);
		return;
	}
	status(text,progress,false);
}

/** Which search of the plan's runs; the plan follows the last. */
public void showSearching(int search,int searches){
	searching="Search "+search+" of "+searches;
	status(searching,Math.max(0,percent),false);
}

/** Show which layout is being evaluated after the gear searches. */
public void showPlanning(int layout,int layouts,double fraction){
	searching=null;
	String label=pageGroup==LAYOUT ? "Planning..." : "Planning from the searches...";
	status(layouts > 1 ? "Layout "+layout+"/"+layouts : label,(int) (fraction*100),false);
}

public void showError(String message){
	searching=null;
	status("The plan failed: "+message,-1,true);
}

public void showResult(Result planned,FightSearch.Job plannedWith){
	showResult(planned,plannedWith,plannedWith.getChoices());
}

public void showResult(Result planned,FightSearch.Job plannedWith,FightChoices resolved){
	if(fight==null || !planned.getFight().getKey().equals(fight.getKey())){
		return;
	}
	result=planned;
	plannedBook=fight.isRaid() ? FightResult.book(planned) : null;
	recommendation=resolved;
	job=plannedWith;
	view=null;
	for(Row row : FightResult.rows(planned)){
		view=new BestGearSetupPlugin(row.getSearched().getEngine().getData(),actions);
		view.setRaid(fight.isRaid());
		break;
	}
	stock(latest(plannedWith.getAccount()));
	searching=null;
	status="";
	percent=-1;
	render();
}

/** A search can finish after a supply change. Keep its gear inputs and pack from the newest stacks. */
private Account latest(Account source){
	Map<Integer,Long> held=hosted && source.isShared() ? actions.held() : null;
	return held==null || held.equals(source.getHeld().getQuantities()) ? source
		: source.toBuilder().held(OwnedItems.Snapshot.of(held)).build();
}

private void stock(Account updated){
	account=updated;
	if(view!=null) view.setAccount(account);
	restores=FightResult.raidRestores(result,account);
	packed=null;
}

/** Redraw the current page and bank without restarting a search or resetting its progress. */
public void refreshHeld(){
	if(account==null) return;
	Account updated=latest(account);
	if(updated==account) return;
	boolean counted=account.getAmmoCount() > 0 && account.getOwned().getIds().stream().anyMatch(id ->
		!Objects.equals(account.getHeld().getQuantities().get(id),updated.getHeld().getQuantities().get(id)));
	if(!counted && account.getHeld().getIds().equals(updated.getHeld().getIds())){
		account=updated;
		if(view!=null) view.setAccount(account);
		return;
	}
	PackedPlan previous=packed;
	List<Supplies.Supply> before=restores;
	stock(updated);
	if(!counted && before.equals(restores) && previous!=null && result.getWorn()!=null
		&& previous.inventory.equals(layout(previous.options.sections).inventory)) return;
	render();
	actions.publishLayout();
}

/** Only the progress and status controls change, so a control in use is left alone. */
private void status(String text,int progress,boolean error){
	status=text;
	percent=progress;
	failed=error;
	boolean busy=progress>=0;
	bar.setValue(Math.max(0,progress));
	bar.setString(busy && (text.startsWith("Layout ") || text.equals("Planning...")) ? text : null);
	bar.setVisible(busy);
	bar.setToolTipText(busy ? text : null);
	statusText.setText(busy ? "" : text);
	// Its height is for the width it wraps at, which a hidden row never gave it.
	statusText.setSize(body.getWidth() > 0 ? body.getWidth() : WRAP,Short.MAX_VALUE);
	statusText.setForeground(error ? ERROR_COLOR : ColorScheme.LIGHT_GRAY_COLOR);
	statusRow.setVisible(!busy && !text.isEmpty());
	awaited();
	revalidate();
	repaint();
}

/** The cards in a plan's place say what the plan will show, or while one is searched for, that it is on its way. */
private void awaited(){
	boolean busy=percent>=0 && !failed;
	for(JLabel[] card : waiting){
		card[0].setText(busy ? "Planning..." : "No plan yet");
		card[1].setText("<html><div style='text-align:center;width:118px'>"+(busy ? "The gear, the carried items and the switches"
			+ " show here as soon as the search is done." : "Starting gear, carried items and phase setups appear once the "
			+ (fight!=null && fight.isRaid() ? "raid" : "fight")+" is planned.")+"</div></html>");
	}
}

/** Rebuild everything from the saved settings and the plan; new components also carry no theme's colours. */
public void render(){
	current=null;
	overlay=null;
	pending=null;
	body.removeAll();
	content=null;
	details.clear();
	detailToggles.clear();
	waiting.clear();
	statusText=text(status,ColorScheme.LIGHT_GRAY_COLOR);
	bar=new JProgressBar(0,100);
	bar.setName("fightProgress");
	bar.setStringPainted(true);
	bar.setFont(FontManager.getRunescapeSmallFont());
	themed(bar,"progress");
	bar.setBackground(ColorScheme.DARKER_GRAY_COLOR);
	bar.setBorder(BorderFactory.createEmptyBorder());
	bar.setPreferredSize(new Dimension(80,1));
	statusRow=clearPanel(new BorderLayout(0,2));
	statusRow.setName("fightStatus");
	statusRow.setBorder(new EmptyBorder(2,0,2,0));
	statusRow.setAlignmentX(LEFT_ALIGNMENT);
	statusRow.add(statusText);
	setVisible(fight!=null);
	if(fight!=null){
		build();
	}
	actions.redrawn();
}

private void build(){
	FightChoices choices=displayedChoices();
	// Where Best Gear Setup shows the plan, its Version picker names it.
	if(!hosted){
		JPanel heading=heading(fight.isRaid() ? "Raid plan" : "Fight plan");
		JLabel name=small(fight.getName(),ColorScheme.LIGHT_GRAY_COLOR);
		name.setBorder(new EmptyBorder(8,4,2,0));
		name.setHorizontalAlignment(SwingConstants.RIGHT);
		name.setMinimumSize(new Dimension(0,0));
		heading.add(name,BorderLayout.EAST);
		body.add(heading);
	}
	body.add(statusRow);
	if(result!=null){
		addWarnings();
	}
	pages=pages(choices);
	pagerRow=clearPanel(new BorderLayout());
	pagerRow.setName("pager");
	pagerRow.setAlignmentX(LEFT_ALIGNMENT);
	body.add(pagerRow);
	JPanel rule=strut(new JPanel(),1);
	rule.setBackground(Theme.color("cardRim"));
	ownColours(rule);
	body.add(rule);
	body.add(spacer(4));

	// A layout edit and its new plan should not each build every hidden gear view.
	// Keep the result pages together at one height once the player leaves the editor.
	layoutOnly=pages.get(at()).group==LAYOUT && (active || result!=null);
	content=clearPanel(new CardLayout());
	content.setName("pageContent");
	content.setAlignmentX(LEFT_ALIGNMENT);
	int fallback=choices.getBoss()!=null ? choices.getBoss() : config.maxSwitches();
	for(int i=0; i < (layoutOnly ? 1 : pages.size()); i++){
		Page page=pages.get(i);
		JPanel column=new JPanel();
		clearColumn(column);
		pageLines.clear();
		if(page.group==LAYOUT){
			layout(column,choices);
		} else if(page.group==GOING_IN){
			goingIn(column,choices);
			details(column,result);
		} else {
			target(column,page,choices,fallback,null);
			details(column,planned(page.group));
		}
		// At the top of the room the tallest page takes.
		JPanel one=clearPanel(new BorderLayout());
		one.setName("page"+i);
		one.add(column,BorderLayout.NORTH);
		content.add(one,one.getName());
	}
	body.add(content);
	turn();
}

/** One message above the pager, with the individual issues available on click. */
private void addWarnings(){
	SearchMode mode=account.getMode();
	boolean bank=!account.isBankKnown() && (mode==SearchMode.OWNED_ONLY || mode==SearchMode.BUDGET);
	Set<String> issues=new LinkedHashSet<>(result.getNotes());
	String summary;
	if(account.isShopsUnavailable()){
		summary="No GE is on. Update Best Gear Setup to include shop purchases.";
	} else if(fight.isRaid() && result.getGroups().isEmpty()){
		summary="Every room is left out. Include a room to plan the raid.";
	} else if(result.getWorn()==null || view==null || mode.isHeldOnly()
		&& account.getOwned().getIds().isEmpty() && !issues.isEmpty()){
		if(mode==SearchMode.INVENTORY_ONLY){
			summary="Equip or carry gear for this fight, or change search mode.";
		} else if(bank || mode==SearchMode.OWNED_ONLY && account.getOwned().getIds().isEmpty()){
			summary="No usable gear found. Open your bank or change search mode.";
		} else {
			summary="No usable setup found. Check your gear and restrictions.";
		}
	} else {
		if(bank){
			issues.add("Open your bank once so plans can use what's in it.");
		}
		if(issues.isEmpty()){
			return;
		}
		summary=issues.size()==1 ? issues.iterator().next() : issues.size()+" issues with this plan.";
	}
	issues.remove(summary);
	String brief=html(escape(summary)+(issues.isEmpty() ? "" : " Show details"),TEXT_WIDTH);
	JLabel warning=small(brief,ERROR_COLOR);
	warning.setName("fightWarnings");
	ownColours(warning);
	if(!issues.isEmpty()){
		String full=html(escape(summary)+" Hide details<br>"+lines(new ArrayList<>(issues)),TEXT_WIDTH);
		onClick(warning,() -> {
			warning.setText(brief.equals(warning.getText()) ? full : brief);
			actions.redrawn();
		});
	}
	body.add(left(warning));
	body.add(spacer(4));
}

/** At most the players the raid allows (Theatre of Blood 5, Tombs of Amascut and The Fractured Archive 8), at least 1. */
public static int party(Fights.Fight fight,int size){
	return Math.max(1,Math.min("tob".equals(fight.getRaid()) ? 5 : "toa".equals(fight.getRaid()) || "tfa".equals(fight.getRaid()) ? 8 : 100,size));
}

/** Targets nothing the plan may use damages, in its rooms too. */
private static long undamaged(Result plan){
	return plan.getRows().stream().filter(r -> !Double.isFinite(r.getSeconds())).count()
		+ plan.getGroups().stream().mapToLong(FightSection::undamaged).sum();
}

/** A tick box saved as one of this plugin's settings, which plans again. */
private JPanel tick(String key,String text,boolean value,String tip){
	return tick(key,text,value,tip,on -> actions.save(key,String.valueOf(on)));
}

private static JPanel tick(String key,String text,boolean value,String tip,Consumer<Boolean> onChange){
	JCheckBox box=new JCheckBox(text,value);
	box.setName(key);
	checkBox(box);
	box.setFont(FontManager.getRunescapeSmallFont());
	box.setForeground(Color.WHITE);
	box.setOpaque(false);
	box.setFocusable(true);
	box.setToolTipText(tip);
	box.addActionListener(e -> onChange.accept(box.isSelected()));
	return clear(box);
}

private static String lines(List<String> lines){
	StringJoiner joined=new StringJoiner("<br>");
	lines.forEach(line -> joined.add(escape(line)));
	return joined.toString();
}

/**
	 * The page the pager is at: the searched target's room at first, else the layout if there is one, then where it was left;
	 * the going-in gear too when that room has no page.
	 */
private int at(){
	int room=pageGroup!=UNSET ? pageGroup : focus>=0 ? focus : LAYOUT;
	int at=-1;
	int goingIn=0;
	for(int i=0; i < pages.size(); i++){
		if(pages.get(i).group==room && (at < 0 || pages.get(i).target==pageTarget)){
			at=i;
		}
		goingIn=pages.get(i).group==GOING_IN ? i : goingIn;
	}
	return at < 0 ? goingIn : at;
}

/**
	 * Show the pager's page: its place and time over a row of the kind Best Gear Setup's Version picker has, with an
	 * arrow either side of the page's name.
	 */
private void turn(){
	int at=at();
	Page page=pages.get(at);
	pageGroup=page.group;
	pageTarget=page.target;
	FightChoices choices=displayedChoices();
	boolean skipped=skipped(page,choices);
	Row row=row(page,choices);
	String time=page.group==LAYOUT ? "" : page.group==GOING_IN ? result==null ? "" : " · "+combatTime(result)
		: skipped ? " · skipped" : row==null ? "" : " · "+time(row.getSeconds());
	JLabel position=caption(at+1+" of "+pages.size()+time);
	pagePosition=position;
	planPosition=position.getText();
	position.setName("pagePosition");
	if(page.group==GOING_IN && result!=null && undamaged(result) > 0){
		position.setForeground(ERROR_COLOR);
		ownColours(position);
	}
	List<String> titles=new ArrayList<>();
	pages.forEach(p -> titles.add(p.title));
	JComboBox<String> title=combo("pageTitle",titles,page.title);
	title.setSelectedIndex(at);
	title.setToolTipText(page.title);
	// Asked for now, so they are drawn by the time the list opens.
	pages.forEach(p -> picture(p,true));
	ListCellRenderer<? super String> plain=title.getRenderer();
	title.setRenderer((list,value,index,isSelected,cellHasFocus) -> {
		Component cell=plain.getListCellRendererComponent(list,value,index,isSelected,cellHasFocus);
		int shown=index < 0 ? title.getSelectedIndex() : index;
		if(cell instanceof JLabel){
			((JLabel) cell).setIcon(picture(shown>=0 && shown < pages.size() ? pages.get(shown) : null,index>=0));
		}
		return cell;
	});
	title.addActionListener(e -> {
		Page to=pages.get(Math.max(0,title.getSelectedIndex()));
		// Later, so the drop-down finishes its event before the row it is in is replaced.
		SwingUtilities.invokeLater(() -> show(to.group,to.target));
	});
	JPanel picker=clearPanel(new BorderLayout(4,2));
	picker.setBorder(new EmptyBorder(3,0,4,0));
	JPanel place=clearPanel(new BorderLayout(0,3));
	place.add(position);
	// Keep the controls under the pointer while replanning on any page.
	place.add(bar,BorderLayout.EAST);
	status(status,percent,failed);
	place.add(new Marks(at),BorderLayout.SOUTH);
	picker.add(place,BorderLayout.NORTH);
	picker.add(arrow("pagePrev",Chevron.LEFT,at > 0 ? pages.get(at-1) : null),BorderLayout.WEST);
	picker.add(title);
	picker.add(arrow("pageNext",Chevron.RIGHT,at+1 < pages.size() ? pages.get(at+1) : null),BorderLayout.EAST);
	pagerRow.removeAll();
	pagerRow.add(picker);
	((CardLayout) content.getLayout()).show(content,"page"+at);
	recalculate();
}

/** A settled inventory and worn kit from the matching raid, never the host's bank snapshot. */
public void raid(String key,OwnedItems.Snapshot held,FightSearch search,String book){
	activeBook=book;
	raid=key;
	kit=held;
	worker=search;
	if(key==null || !key.equals(fight==null ? null : fight.getRaid())) observed=-1;
	recalculate();
}

/** Replace just the visible card. A page turn, new plan, inventory change or raid exit invalidates pending work. */
private void recalculate(){
	pending=null;
	if(overlay!=null){
		content.remove(overlay);
		overlay=null;
		current=null;
		pagePosition.setText(planPosition);
		((CardLayout) content.getLayout()).show(content,"page"+at());
		revalidate();
		repaint();
		actions.publishLayout();
	}
	if(kit==null || worker==null || job==null || !raid.equals(fight.getRaid()) || pages.isEmpty()) return;
	Page page=pages.get(at());
	if(page.phase==null) return;
	var choices=displayedChoices();
	Row original=row(page,choices);
	if(original==null || original.getSearched()==null) return;
	var held=kit;
	var locks=new HashMap<>(account.getLocks());
	locks.values().removeIf(l -> l.getKind()==Lock.Kind.ITEM && !held.getIds().contains(l.getItemId()));
	var local=account.toBuilder().mode(SearchMode.INVENTORY_ONLY).owned(held).held(held).tradeableOnly(false)
		.locks(locks).ammoCount(0).shops(null).thrall(account.isThrall() && held.getIds().contains(ItemID.BOOK_OF_THE_DEAD)
			&& !account.getExcluded().contains(ItemID.BOOK_OF_THE_DEAD)).build();
	var book=activeBook;
	var request=job.toBuilder().account(local).choices(choices).build();
	var entry=result.getWorn();
	var landed=observed==page.index && !page.phase.finalQuadrant() ? drains : Specials.NONE;
	Object ticket=new Object();
	pending=ticket;
	worker.submit(() -> {
		if(pending!=ticket) return;
		Row updated;
		try {
			updated=FightSearch.current(request,original,page.group,page.index,entry,landed,book,() -> pending!=ticket);
		} catch(RuntimeException e){
			if(pending==ticket) log.warn("Unable to recalculate raid gear",e);
			return;
		}
		SwingUtilities.invokeLater(() -> {
			if(pending!=ticket || updated==null) return;
			current=updated;
			pagePosition.setText(at()+1+" of "+pages.size()+" · "+time(updated.getSeconds()));
			JPanel column=new JPanel();
			clearColumn(column);
			column.add(note("In raid · Equipment and inventory"+(landed.isAny() ? " · Tracked drains" : "")));
			column.add(note(Game.titleCase(book)+" spellbook"+(plannedBook!=null && !plannedBook.equals(book)
				? " · Planned "+Game.titleCase(plannedBook) : "")));
			pageLines.clear();
			target(column,page,choices,choices.getBoss()==null ? config.maxSwitches() : choices.getBoss(),local);
			var room=planned(page.group);
			for(var spec : room.getSpecs()){
				if(room.getRows().get(spec.getRow())==original
					&& FightPlan.items(spec.getHeld()).stream().allMatch(i -> held.getIds().contains(i.getId())))
					column.add(note("Planned special: "+spec.getUses()+" x "+spec.getSpecial()));
			}
			pageLines.forEach(line -> column.add(note(line)));
			overlay=clearPanel(new BorderLayout());
			overlay.setName("inRaid");
			overlay.add(column,BorderLayout.NORTH);
			content.add(overlay,"current");
			((CardLayout) content.getLayout()).show(content,"current");
			actions.redrawn();
			actions.publishLayout();
			revalidate();
			repaint();
		});
	});
}

/** A mark for each page over the pager, the shown page's in the accent: where it is in the fight. A click turns to a page. */
private final class Marks extends JComponent {
	private final int shown;

	Marks(int shown){
		this.shown=shown;
		setName("pageMarks");
		setPreferredSize(new Dimension(10,4));
		setToolTipText("");
		hand(this);
		addMouseListener(new MouseAdapter(){
			@Override
			public void mousePressed(MouseEvent e){
				Page to=pages.get(page(e.getX()));
				SwingUtilities.invokeLater(() -> FightSection.this.show(to.group,to.target));
			}
		});
	}

	private int page(int x){
		return Math.max(0,Math.min(pages.size()-1,x*pages.size()/Math.max(1,getWidth())));
	}

	@Override
	public String getToolTipText(MouseEvent e){
		return pages.get(page(e.getX())).title;
	}

	@Override
	protected void paintComponent(Graphics g){
		int count=pages.size();
		for(int i=0; i < count; i++){
			int from=i*getWidth()/count;
			g.setColor(Theme.color(i==shown ? "accent" : "cardRim"));
			g.fillRect(from,0,(i+1)*getWidth()/count-from-(i+1 < count ? 2 : 0),getHeight());
		}
	}
}

/** The picture of a page's monster for the page picker; none drawn is an empty one in its list, so the names line up. */
private Icon picture(Page page,boolean listed){
	String monster=page==null || page.phase==null ? null : page.phase.getMonster();
	if(monster!=null && !pictures.containsKey(monster) && actions.picture(monster,image -> {
		pictures.put(monster,new ImageIcon(image));
		pagerRow.repaint();
	})){
		pictures.putIfAbsent(monster,null);
	}
	Icon drawn=monster==null ? null : pictures.get(monster);
	return drawn!=null ? drawn : listed ? NO_PICTURE : null;
}

/** The target's Defence in small text, in the place and colour of Best Gear Setup's line over its result. */
private void defence(JPanel into,EngineAccess engine){
	JLabel label=small(html("Defence: <b>"+engine.getMonster().getDefenceLevel()+"</b>"
		+ (account!=null && !account.isLevelsKnown() ? "<br>Not logged in: assuming 99 in all combat stats." : ""),TEXT_WIDTH),
		Theme.color("muted"));
	label.setName("defence");
	ownColours(label);
	into.add(clear(label));
	into.add(spacer(4));
}

/** The card in a plan's place before there is one: what the plan will show. */
private JPanel unplanned(){
	JPanel card=framed(null,8,8,Theme.color("cardRim"));
	clearColumn(card);
	card.setName("unplanned");
	JLabel picture=new JLabel(new ImageIcon(FightsPanel.icon(2,Theme.color("accent"))));
	JLabel title=new JLabel();
	title.setFont(FontManager.getRunescapeBoldFont());
	title.setForeground(Color.WHITE);
	JLabel text=small("",ColorScheme.LIGHT_GRAY_COLOR);
	waiting.add(new JLabel[]{title,text});
	awaited();
	for(JLabel line : new JLabel[]{picture,title,text}){
		JPanel row=centred(line);
		row.setAlignmentX(Component.LEFT_ALIGNMENT);
		row.setBorder(new EmptyBorder(line==picture ? 0 : 3,0,0,0));
		card.add(row);
	}
	return clear(card);
}

/** Two controls side by side, each under its caption. */
private static JPanel pair(JPanel first,JPanel second){
	JPanel pair=clearPanel(new GridLayout(1,2,4,0));
	pair.setAlignmentX(LEFT_ALIGNMENT);
	pair.add(first);
	pair.add(second);
	return pair;
}

/** The first page: the plan's time and switch slots, the gear to wear going in as a result, and what to carry. */
private void goingIn(JPanel into,FightChoices choices){
	boolean raid=fight.isRaid();
	JComboBox<String> fightMax=maxCombo("fightMax",config.maxSwitches(),choices.getBoss());
	fightMax.addActionListener(e -> choose(c -> c.withBoss(picked(fightMax)),true));
	JPanel max=captioned("Max switches",fightMax,
		"Max switches for this "+(raid ? "raid" : "fight")+"; Default is the Max switches setting");
	String slots=raid ? "raidSwitchSlots" : "switchSlots";
	into.add(pair(max,captioned("Switch slots",
		spinner(slots,0,27,raid ? config.raidSwitchSlots() : config.switchSlots(),v -> actions.save(slots,String.valueOf(v))),
		raid ? "Inventory slots the raid's carried items may take" : "Inventory slots the fight's switches may take")));
	if(hosted && !raid && fight.isPartySized()){
		into.add(captioned("Party size",
			spinner("partySize",1,100,config.partySize(),v -> actions.save("partySize",String.valueOf(v))),
			"Players in the fight, which scales with them"));
	}
	// A boss fought only on a task always has the task bonus; hosted, Best Gear Setup's Slayer task setting decides.
	if(!raid && !fight.isTask() && !hosted){
		into.add(tick("onTask","On a Slayer task",config.onTask(),"Plan with the slayer helmet's task bonus"));
	}
	if(fight.isWilderness() && !hosted){
		into.add(captioned("Wilderness items risked",spinner("wildernessItems",0,28,config.wildernessItems(),
			v -> actions.save("wildernessItems",String.valueOf(v))),
			"Most items worth 1m or more the plan may take; 0 for no limit"));
	}
	into.add(spacer(4));
	if(result==null){
		into.add(spacer(4));
		into.add(unplanned());
		return;
	}
	Outfit worn=result.getWorn();
	if(worn==null || view==null)
		return;
	PackedPlan plan=pack(choices,!hosted || actions.bankSections());
	Row against=plan.against;
	if(against==null)
		return;
	long undamaged=undamaged(result);
	if(undamaged==0){
		addDuration(into);
	}
	pageLines.add("Combat: "+combatTime(result)
		+ (undamaged > 0 ? ", leaving out "+undamaged+" target"+(undamaged > 1 ? "s" : "")+" nothing damages" : ""));
	if(job!=null){
		SearchMode mode=account.getMode();
		pageLines.add("Mode: "+mode+(fight.isTask() || job.isOnTask() ? "; on a Slayer task" : "")
			+ ". Assumes the strongest prayers your levels "+(!job.isUnlockedPrayers() ? "allow without unlocks"
			: account.getLockedPrayers().isEmpty() ? "allow" : "and unlocks allow")+", and the best potions"+(mode.isHeldOnly() ? " you have." : "."));
	}
	pageLines.add("Switch slots: "+result.getSlots()+" of "+result.getSlotLimit());
	pageLines.add("Figures against "+against.getLabel()+".");
	EngineAccess engine=against.getSearched().getEngine();
	defence(into,engine);
	List<Potion> prepots=plan.prepots;
	into.add(left(new FightResult(FightResult.results(against.getSearched(),
		Collections.singletonMap(EngineAccess.tabType(worn),Collections.singletonList(FightResult.worn(engine,worn))),account,prepots),
		view,items,sprites,skillIcons,null,(type,id) -> {
		},FightResult.gear(result),"Plan: "+combatTime(result),FightResult.overheads(result,account))));
	Map<Integer,String> before=new LinkedHashMap<>();
	prepots.forEach(p -> before.put(p.getId(),Game.titleCase(p.getName())));
	potionRow(into,"Pre pot",before);
	potionRow(into,"Bring in",plan.bring);
	RaidPrayer prayer=RaidPrayer.forPlan(result);
	if(prayer!=null){
		String amount=restores.isEmpty() ? "starting points cover planned combat" : Supplies.summary(restores);
		if(!restores.isEmpty()){
			long bottles=plan.inventory.stream()
				.filter(cell -> !cell.isEmpty() && cell.get(0)==FightResult.RESTORE).count();
			long missing=restores.get(0).getCount()-bottles;
			if(missing > 0)
				amount+=". Free "+missing+" more inventory slot"+(missing==1 ? "" : "s")+" to fit all restores.";
		}
		JTextArea label=text("Prayer to "+prayer.getStop()+": "+amount,Color.WHITE);
		label.setName("raidPrayer");
		into.add(left(label));
	}
	if(result.getRole()!=null) into.add(note(result.getRole().getSummary()));
	Map<Spell,Set<String>> spells=FightResult.spells(result);
	Map<String,Thrall.Type> summons=FightResult.summons(result);
	if(!spells.isEmpty() || !summons.isEmpty()){
		if(plannedBook!=null) into.add(note(Game.titleCase(plannedBook)+" spellbook"));
		JPanel strip=iconRow(into,"Spells");
		summons.forEach((name,type) -> strip.add(spellCell("plannedThrall",name,
			type==Thrall.Type.GHOSTLY ? SpriteID.MagicNecroOn.RESURRECT_LESSER_GHOST
				: type==Thrall.Type.SKELETAL ? SpriteID.MagicNecroOn.RESURRECT_SUPERIOR_SKELETON
				: SpriteID.MagicNecroOn.RESURRECT_GREATER_ZOMBIE,
			spellMenu("Turn off thralls",() -> actions.set("thrall","false"),"arceuus"))));
		spells.forEach((spell,targets) -> strip.add(spellCell("plannedSpell",
			spell+": "+String.join(", ",targets),BestGearSetupPlugin.spellSprite(spell.getName()),
			spellMenu("Exclude "+spell,() -> view.setSpellRule(spell.getLowerName(),SpellRule.BLOCK),
				spell.getSpellbook()))));
	}
	Gear quiver=result.quiverAmmo();
	if(quiver!=null)
		into.add(note("In quiver: "+Game.titleCase(quiver.getName())));
	List<Gear> carried=result.getCarried();
	if(!carried.isEmpty()){
		JPanel heading=heading("Carried");
		JLabel used=small(result.getSlots()+" of "+result.getSlotLimit()+" slots",ColorScheme.LIGHT_GRAY_COLOR);
		used.setName("carriedSlots");
		used.setToolTipText("Carried gear counts toward the switch slot limit");
		used.setBorder(new EmptyBorder(8,4,2,0));
		heading.add(used,BorderLayout.EAST);
		into.add(heading);
		JPanel strip=iconStrip("carried");
		for(Gear item : carried){
			// Best Gear Setup's item options, as on the equipment grid: there is no slot to lock.
			JLabel cell=icon(item.getId(),"<html>"+Game.titleCase(item.getName())+"<br><i>Right-click: options</i></html>");
			cell.setComponentPopupMenu(ItemMenus.create(item,null,false,view));
			strip.add(cell);
		}
		for(int i=carried.size(); i%CARRY_COLUMNS!=0; i++){
			strip.add(new JLabel());
		}
		JPanel wrap=clear(strip);
		wrap.setBorder(new EmptyBorder(1,0,3,0));
		into.add(wrap);
	}
}

private void potionRow(JPanel into,String title,Map<Integer,String> potions){
	if(potions.isEmpty())
		return;
	JPanel strip=iconRow(into,title);
	potions.forEach((id,name) -> {
		JLabel icon=icon(id,title+": "+name);
		// Restores and brews are chosen from ownership, without an exclusion setting.
		if(id!=ItemID._4DOSEPRAYERRESTORE && id!=ItemID._4DOSE2RESTORE && id!=ItemID.SANFEW_SALVE_4_DOSE
			&& id!=ItemID._4DOSEPOTIONOFSARADOMIN){
			icon.setComponentPopupMenu(ItemMenus.withFieldGuide(ItemMenus.of("Exclude "+name,
				() -> view.setExcluded(id,true)),id,view));
		}
		strip.add(icon);
	});
}

private static JPanel iconRow(JPanel into,String title){
	into.add(heading(title));
	JPanel strip=iconStrip(title);
	into.add(clear(strip));
	return strip;
}

private static JPanel iconStrip(String name){
	JPanel strip=new JPanel(new GridLayout(0,CARRY_COLUMNS,0,0));
	strip.setName(name);
	strip.setBackground(Theme.color("rowFill"));
	ownColours(strip);
	return strip;
}

/** A page of the pager: the going-in gear, a phase, or one target of a raid's room. */
@Value
private static class Page {
	/** The room, or {@link #GOING_IN}. */
	int group;
	int target;
	Fights.Target phase;
	/** The target's place among all of the fight's, which its choices are saved by. */
	int index;
	String title;
}

private Fights.Group group(int index){
	return fight.getGroups().get(index);
}

private List<Page> pages(FightChoices choices){
	List<Page> all=new ArrayList<>();
	if(fight.getLayout().isEditable()){
		all.add(new Page(LAYOUT,0,null,-1,"Layout"));
	}
	all.add(new Page(GOING_IN,0,null,-1,"Going in"));
	int[] offsets=new int[fight.getGroups().size()];
	for(int g=1; g < offsets.length; g++){
		offsets[g]=offsets[g-1]+group(g-1).getTargets().size();
	}
	for(int g : choices.order(fight)){
		Fights.Group group=group(g);
		List<Fights.Target> targets=group.getTargets();
		boolean skipped=fight.isRaid() && choices.getExcluded().contains(g);
		if(skipped && !ticked(g)){
			continue;
		}
		// A skipped room is one page, whatever it holds.
		for(int i=0; i < (skipped ? 1 : targets.size()); i++){
			if(!skipped && !choices.isCrystals() && targets.get(i).crystal()) continue;
			String label=targets.get(i).getLabel();
			all.add(new Page(g,i,targets.get(i),offsets[g]+i,!fight.isRaid() ? label
				: skipped || label.equals(group.getLabel()) ? group.getLabel() : group.getLabel()+" · "+label));
		}
	}
	return all;
}

/** Whether a room is left out and put back with the tick on its own page; the others on the Layout page, with no page while left out. */
private boolean ticked(int group){
	return !fight.getLayout().isRemovable() && fight.getLayout().pick(group)==null;
}

/**
	 * A raid's Layout page: its rooms in the order they are met, each dragged to its place where the raid lets rooms
	 * be rearranged, with a cross where it lets them be left out, or a choice where one of several is fought.
	 */
private void layout(JPanel into,FightChoices choices){
	Layout layout=fight.getLayout();
	List<Integer> order=choices.order(fight);
	Set<Integer> out=choices.getExcluded();
	boolean paths="toa".equals(fight.getRaid());
	IntPredicate shown=g -> ticked(g) || !out.contains(g);
	boolean auto=choices().automatic(fight);
	if(FightChoices.supportsAuto(fight)){
		into.add(tick("autoLayout","Auto",auto,"Compare estimated combat time across all layouts",
			on -> choose(c -> on ? c.defaultLayout(fight) : choices.withManual(true),true)));
	}
	into.add(note(auto ? (result==null || !job.getChoices().in(fight).automatic(fight) ? "Plan to find the fastest layout for your gear."
		: "Estimated combat time: "+combatTime(result)+".")+(paths ? " Drag to set a manual order." : " Pick a boss to switch to manual.")
		: paths ? "Drag the paths into the order you take them. The first is planned at the path level setting, each later one a level higher."
		: layout.isRemovable() ? "Clear rooms, then click in scout order. Click again to remove or drag rows to reorder."
		: "The boss you fight of each pair."));
	if("cox".equals(fight.getRaid())){
		String theirs=hosted ? actions.setting("coxChallengeMode") : null;
		into.add(tick("challengeMode","Challenge Mode",theirs==null ? config.challengeMode() : Boolean.parseBoolean(theirs),
			"Plan the raid with Challenge Mode scaling",actions::challengeMode));
	}
	into.add(spacer(4));
	if(layout.isRemovable()){
		roomPicker(into,choices,order);
	}
	Rows rows=new Rows(fight,laidOut!=null && laidOut.fight==fight ? laidOut.at : Map.of());
	laidOut=rows;
	rows.setName("layoutRows");
	rows.setAlignmentX(LEFT_ALIGNMENT);
	int place=0;
	JLabel widest=small(order.size() < 10 ? "0." : "00.",Color.WHITE);
	int numbers=widest.getPreferredSize().width+(layout.isOrdered() ? 9 : 0);
	for(int g : order){
		List<Integer> unit=layout.unit(g);
		List<Integer> pick=layout.pick(g);
		// Rooms that move together are one row, at the first of them.
		if(unit.get(0)!=g || !shown.test(g)){
			continue;
		}
		place++;
		Tile row=new Tile();
		row.setName("layoutRow"+g);
		JLabel number=small(place+".",Theme.color("muted"));
		boolean moves=layout.isOrdered() && !layout.getFixed().contains(g);
		if(layout.isOrdered()){
			number.setIcon(new Grip(moves));
		}
		// The icons start in line, whatever the rows have for numbers.
		number.setPreferredSize(new Dimension(numbers,number.getPreferredSize().height));
		row.add(number,BorderLayout.WEST);
		if(pick!=null){
			List<String> names=new ArrayList<>();
			pick.forEach(room -> names.add(group(room).getLabel()));
			JComboBox<String> picked=combo("pick"+pick.get(0),names,group(g).getLabel());
			JLabel icon=new JLabel();
			roomIcon(icon,group(g));
			JPanel choice=new JPanel(new BorderLayout(4,0));
			choice.setOpaque(false);
			choice.add(icon,BorderLayout.WEST);
			choice.add(picked);
			picked.addActionListener(e -> {
				int in=pick.get(Math.max(0,picked.getSelectedIndex()));
				choose(c -> {
					FightChoices next=choices.withManual(true);
					for(int room : pick){
						next=next.withIncluded(room,room==in);
					}
					return next;
				},true);
			});
			row.add(choice);
			rows.add(row,g,false);
			continue;
		}
		StringJoiner names=new StringJoiner(" · ");
		unit.forEach(room -> names.add(group(room).getLabel()));
		JLabel name=small(names.toString(),Color.WHITE);
		name.setName("layoutName"+g);
		// A path's row has its boss's icon, the puzzle having none.
		unit.stream().map(this::group).filter(room -> room.getIcon()>0 || room.getSprite()>0)
			.findFirst().ifPresent(room -> roomIcon(name,room));
		name.setMinimumSize(new Dimension(0,0));
		if(paths && moves){
			int position=layout.place(order,g,out);
			name.setText(names+(position < 0 ? " (skipped)" : " (level "+FightSearch.pathLevel(pathLevel(),position)+")"));
		}
		row.add(name);
		if(moves){
			MouseAdapter drag=drag(rows,row,g,order);
			for(JComponent part : Arrays.asList(row,number,name)){
				part.setToolTipText("Drag to move "+names);
				part.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
				part.addMouseListener(drag);
				part.addMouseMotionListener(drag);
			}
		}
		if(layout.isRemovable() && !layout.getFixed().contains(g)){
			// Quiet until pointed at: a row of bright buttons would outweigh the rooms' names.
			JButton remove=new JButton(new Chevron(Chevron.CLOSE,null));
			remove.setName("remove"+g);
			ghost(remove);
			remove.setMargin(new Insets(3,5,3,5));
			remove.setFocusable(false);
			remove.setToolTipText("Leave "+names+" out of the raid");
			remove.addActionListener(e -> choose(c -> c.withIncluded(g,false),true));
			row.add(remove,BorderLayout.EAST);
		}
		rows.add(row,g,moves);
	}
	rows.at.keySet().retainAll(rows.rooms);
	into.add(rows);
	if("tfa".equals(fight.getRaid())) archive(into,choices);
	if(!auto && !layout.isRemovable() && !choices.getOrder().isEmpty()){
		into.add(spacer(4));
		into.add(left(layoutAction("layoutReset","Reset layout","Restore the usual order",
			c -> c.withOrder(List.of()),false)));
	}
}

private void archive(JPanel into,FightChoices choices){
	into.add(spacer(4));
	into.add(tick("dagonCaster","Dagon'hai caster",choices.isDagonCaster(),
		"Bring all four elements and +75 Magic attack",on -> choose(c -> c.withDagonCaster(on),true)));
	into.add(tick("xarthFreezer","Xarth freezer",choices.isXarthFreezer(),
		"Bring a guaranteed corpse freeze with minimal gear changes",on -> choose(c -> c.withXarthFreezer(on),true)));
	into.add(tick("crystals","Ocellus void bombs",choices.isCrystals(),
		"Plan one Rift, Siphon and Augmenter per team",on -> choose(c -> c.withCrystals(on),true)));
	String tip="One opener per teammate per boss health bar. Off assumes teammates use your drain.";
	into.add(tick("teamSpecs","Assign team specials",!choices.teamAuto(),tip,on -> choose(c -> {
		int n=on ? 0 : -1;
		return c.withTeamRalos(n).withTeamMaul(n).withTeamBgs(n);
	},true)));
	if(choices.teamAuto()) return;
	int r=choices.getTeamRalos(),m=choices.getTeamMaul(),b=choices.getTeamBgs();
	int spare=Math.max(0,7-r-m-b);
	into.add(note("Teammates only, one opener each. Limited to party size, in this order."));
	into.add(inline("Tonalztics",spinner("teamRalos",0,r+spare,r,v -> choose(c -> c.withTeamRalos(v),true)),tip));
	into.add(inline("Elder maul",spinner("teamMaul",0,m+spare,m,v -> choose(c -> c.withTeamMaul(v),true)),tip));
	into.add(inline("Bandos godsword",spinner("teamBgs",0,b+spare,b,v -> choose(c -> c.withTeamBgs(v),true)),tip));
}

/** Keep buttons in catalog order so the next room stays put as the route grows. */
private void roomPicker(JPanel into,FightChoices choices,List<Integer> order){
	Layout layout=fight.getLayout();
	List<Integer> route=new ArrayList<>(order);
	route.removeAll(choices.getExcluded());
	JPanel tools=clearPanel(new GridLayout(1,2,4,0));
	JButton clear=layoutAction("layoutClear","Clear rooms","Keep only Great Olm",c -> allRooms(c,false),true);
	clear.setEnabled(route.size() > layout.getFixed().size());
	tools.add(clear);
	JButton reset=layoutAction("layoutReset","Reset layout","Restore all rooms in the usual order",c -> allRooms(c,true),true);
	reset.setEnabled(!choices.getOrder().isEmpty() || !choices.getExcluded().isEmpty());
	tools.add(reset);
	into.add(left(tools));
	into.add(spacer(8));
	JPanel grid=clearPanel(new GridLayout(0,2,4,3));
	for(int g=0; g < order.size(); g++){
		if(layout.getFixed().contains(g)){
			continue;
		}
		int room=g;
		String name=group(g).getLabel();
		int position=route.indexOf(g)+1;
		JButton button=layoutAction("roomPick"+g,(position==0 ? "+ " : position+". ")+name,
			position==0 ? "Add "+name+" before Great Olm" : "Remove "+name,
			c -> c.getExcluded().contains(room)
				? c.withIncluded(room,true).withOrder(layout.before(c.order(fight),room,-1))
				: c.withIncluded(room,false),false);
		button.setHorizontalAlignment(SwingConstants.LEFT);
		grid.add(button);
	}
	into.add(left(grid));
	into.add(spacer(6));
}

private FightChoices allRooms(FightChoices choices,boolean include){
	FightChoices next=choices.withOrder(List.of());
	for(int g=0; g < fight.getGroups().size(); g++){
		next=next.withIncluded(g,include || fight.getLayout().getFixed().contains(g));
	}
	return next;
}

private JButton layoutAction(String key,String text,String tip,UnaryOperator<FightChoices> change,boolean primary){
	JButton button=new JButton(text);
	if(primary){
		primary(button);
	} else {
		secondary(button);
	}
	button.setMargin(new Insets(2,3,2,3));
	button.setName(key);
	button.setToolTipText(tip);
	button.addActionListener(e -> choose(change,true));
	return button;
}

private static final Icon ROOM_SPACE=new ImageIcon(new java.awt.image.BufferedImage(18,18,java.awt.image.BufferedImage.TYPE_INT_ARGB));

/** The Archive uses the boss portraits from its stats book. Its pet variants share a placeholder item model. */
private void roomIcon(JLabel label,Fights.Group room){
	if(room.getSprite()>0){
		var portrait=sprites.get(room.getSprite(),() -> roomIcon(label,room));
		label.setIcon(portrait==null ? ROOM_SPACE : new ImageIcon(ImageUtil.resizeImage(portrait,18,18)));
		return;
	}
	if(room.getIcon()<=0) return;
	AsyncBufferedImage image=items.getImage(room.getIcon());
	Runnable show=() -> label.setIcon(new ImageIcon(ImageUtil.resizeImage(image,18,16)));
	image.onLoaded(show);
	show.run();
}

/** The first path's level: Best Gear Setup's setting where it shows the plan, else this plugin's. */
private int pathLevel(){
	String theirs=hosted ? actions.setting("toaPathLevel") : null;
	try {
		return theirs==null ? config.pathLevel() : Integer.parseInt(theirs.trim());
	} catch(NumberFormatException e){
		return 0;
	}
}

/**
	 * Drags a Layout row: it follows the pointer while the others make room where it would be dropped, and letting go
	 * moves its room there.
	 */
private MouseAdapter drag(Rows rows,Tile row,int group,List<Integer> order){
	return new MouseAdapter(){
		@Override
		public void mouseEntered(MouseEvent e){
			row.light(true);
		}

		@Override
		public void mouseExited(MouseEvent e){
			row.light(false);
		}

		@Override
		public void mousePressed(MouseEvent e){
			rows.grab=SwingUtilities.convertPoint(e.getComponent(),e.getPoint(),row).y;
		}

		@Override
		public void mouseDragged(MouseEvent e){
			rows.drag(row,SwingUtilities.convertPoint(e.getComponent(),e.getPoint(),rows).y);
		}

		@Override
		public void mouseReleased(MouseEvent e){
			int slot=rows.drop();
			if(slot>=0){
				List<Integer> next=fight.getLayout().before(order,group,slot < rows.groups.size() ? rows.groups.get(slot) : -1);
				if(!next.equals(order)){
					choose(c -> c.withOrder(next).withManual(FightChoices.supportsAuto(fight)),true);
				}
			}
		}
	};
}

/** A Layout row: a rounded tile, lit under the pointer where it can be dragged and outlined while it is. */
private static final class Tile extends JPanel {
	private boolean lit;
	private boolean lifted;

	Tile(){
		super(new BorderLayout(4,0));
		setOpaque(false);
		setBorder(new EmptyBorder(3,6,3,3));
	}

	void light(boolean on){
		lit=on;
		repaint();
	}

	@Override
	protected void paintComponent(Graphics g){
		Graphics2D smooth=(Graphics2D) g.create();
		smooth.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
		smooth.setColor(lifted || lit ? ColorScheme.DARKER_GRAY_HOVER_COLOR : ColorScheme.DARKER_GRAY_COLOR);
		smooth.fillRoundRect(0,0,getWidth(),getHeight(),8,8);
		if(lifted){
			smooth.setColor(Theme.color("accent"));
			smooth.drawRoundRect(0,0,getWidth()-1,getHeight()-1,8,8);
		}
		smooth.dispose();
	}
}

/**
	 * The Layout page's rows, one under another. A row slides to its place from wherever it last was, so the rows
	 * part around one being dragged and close up after one that left.
	 */
private static final class Rows extends JPanel {
	private static final int GAP=3;
	private final transient Fights.Fight fight;
	private final List<Tile> tiles=new ArrayList<>();
	/** Each row's room. */
	private final List<Integer> rooms=new ArrayList<>();
	/** Each row's room where it may move, else -1. */
	private final List<Integer> groups=new ArrayList<>();
	/** How far down each room's row is drawn. */
	private final Map<Integer,Double> at=new HashMap<>();
	private final javax.swing.Timer slide=new javax.swing.Timer(15,e -> step());
	/** The row being dragged, or -1. */
	private int dragged=-1;
	/** The row a dragged one would be dropped before, the row count for after the last, or -1 when none is dragged. */
	private int slot=-1;
	/** How far down the dragged row is held, and how far down it the pointer took hold. */
	private int hold;
	private int grab=-1;

	Rows(Fights.Fight fight,Map<Integer,Double> from){
		super(null);
		this.fight=fight;
		at.putAll(from);
		setOpaque(false);
	}

	void add(Tile tile,int room,boolean moves){
		tiles.add(tile);
		rooms.add(room);
		groups.add(moves ? room : -1);
		add(tile);
	}

	/** The height of a row: the tallest's, all being as tall. */
	private int tile(){
		int tall=24;
		for(Tile tile : tiles){
			tall=Math.max(tall,tile.getPreferredSize().height);
		}
		return tall;
	}

	@Override
	public Dimension getPreferredSize(){
		int wide=0;
		for(Tile tile : tiles){
			wide=Math.max(wide,tile.getPreferredSize().width);
		}
		return new Dimension(wide,Math.max(0,tiles.size()*(tile()+GAP)-GAP));
	}

	@Override
	public Dimension getMinimumSize(){
		return new Dimension(0,getPreferredSize().height);
	}

	@Override
	public Dimension getMaximumSize(){
		return new Dimension(Integer.MAX_VALUE,getPreferredSize().height);
	}

	/** Where a row belongs: its place, or the one the dragged row's drop would leave it. */
	private int place(int row,int height){
		int place=row;
		if(dragged>=0 && slot>=0 && row!=dragged){
			int rest=row > dragged ? row-1 : row;
			place=rest < (slot > dragged ? slot-1 : slot) ? rest : rest+1;
		}
		return place*(height+GAP);
	}

	/** Puts each row where it is drawn; off screen, or with nothing to slide from, that is where it belongs. */
	@Override
	public void doLayout(){
		boolean settled=true;
		int height=tile();
		for(int row=0; row < tiles.size(); row++){
			double to=row==dragged ? hold : place(row,height);
			double y=isShowing() && row!=dragged ? at.getOrDefault(rooms.get(row),to) : to;
			at.put(rooms.get(row),y);
			settled &= y==to;
			tiles.get(row).setBounds(0,(int) Math.round(y),getWidth(),height);
		}
		if(settled){
			slide.stop();
		} else if(!slide.isRunning()){
			slide.start();
		}
	}

	/** Moves each row some of the way to where it belongs. */
	private void step(){
		int height=tile();
		for(int row=0; row < tiles.size(); row++){
			double to=place(row,height);
			double y=at.getOrDefault(rooms.get(row),to);
			at.put(rooms.get(row),Math.abs(to-y) < 1 ? to : y+(to-y)*0.3);
		}
		doLayout();
		repaint();
	}

	/** Holds a row under the pointer, the others making room at the slot nearest. */
	void drag(Tile tile,int y){
		dragged=tiles.indexOf(tile);
		tile.lifted=true;
		setComponentZOrder(tile,0);
		int height=tile();
		slot=slot(y,height);
		hold=Math.max(0,Math.min(getHeight()-height,y-(grab < 0 ? height/2 : grab)));
		doLayout();
		repaint();
	}

	/** Lets the dragged row go, to slide to its place from where it was held; the slot it was over, or -1. */
	int drop(){
		int over=slot;
		if(dragged>=0){
			tiles.get(dragged).lifted=false;
		}
		dragged=-1;
		slot=-1;
		grab=-1;
		doLayout();
		repaint();
		return over;
	}

	/** The slot nearest a height, among the rows that may move. */
	private int slot(int y,int height){
		int at=0;
		for(int row=0; row < tiles.size(); row++){
			at+=y > row*(height+GAP)+height/2 ? 1 : 0;
		}
		int first=0;
		while(first < groups.size() && groups.get(first) < 0){
			first++;
		}
		int last=groups.size();
		while(last > first && groups.get(last-1) < 0){
			last--;
		}
		return Math.max(first,Math.min(last,at));
	}
}

/** The dots a Layout row is dragged by; blank, to keep the rows in line, on a row that stays where it is. */
@RequiredArgsConstructor
private static final class Grip implements Icon {
	private final boolean shown;

	@Override
	public void paintIcon(Component c,Graphics g,int x,int y){
		g.setColor(Theme.color("muted"));
		for(int dot=0; shown && dot < 6; dot++){
			g.fillRect(x+dot%2*3,y+dot/2*3,2,2);
		}
	}

	@Override
	public int getIconWidth(){
		return 5;
	}

	@Override
	public int getIconHeight(){
		return 8;
	}
}

/** The plan of a page's room: the fight's, or in a raid its room's; null before a plan. */
private Result planned(int g){
	Fights.Group group=group(g);
	return !fight.isRaid() ? result : result==null ? null : result.getGroups().stream()
		.filter(r -> group.equals(r.getGroup())).findFirst().orElse(null);
}

private boolean skipped(Page page,FightChoices choices){
	return fight.isRaid() && (choices.getExcluded().contains(page.group) || choices.getSkipped().contains(page.index));
}

/** A page's target as planned, or null before a plan and for a room or wave left out. */
private Row row(Page page,FightChoices choices){
	boolean raid=fight.isRaid();
	Result planned=page.group < 0 || skipped(page,choices) ? null : planned(page.group);
	// Nylocas pages stay available to re-enable a wave. The plan contains only selected rows.
	if(planned!=null && raid && planned.getRows().size()!=group(page.group).getTargets().size())
		return planned.getRows().stream().filter(r -> r.getLabel().equals(page.phase.getLabel())).findFirst().orElse(null);
	int index=raid ? page.target : page.index;
	return planned==null || index>=planned.getRows().size() ? null : planned.getRows().get(index);
}

/**
	 * A phase's or raid target's page: its Max switches, then Best Gear Setup's result view of it, whose style tabs
	 * pick the style it is planned with.
	 */
private void target(JPanel into,Page page,FightChoices choices,int fallback,Account local){
	Fights.Group group=group(page.group);
	Fights.Target target=page.phase;
	boolean raid=fight.isRaid();
	boolean included=!raid || !choices.getExcluded().contains(page.group);
	Result planned=included ? planned(page.group) : null;
	Row row=local==null ? row(page,choices) : current;
	int index=page.index;
	int inherited=fallback;
	List<JPanel> checks=new ArrayList<>();
	JPanel roomRow=null;
	if(raid){
		int g=page.group;
		boolean wave=target.getLabel().endsWith(" waves");
		if(included && Maiden.TARGET.equals(target.getMonster()))
			checks.add(tick("freeze","Freeze Nylocas",choices.isFreeze(),
				"Prioritize a guaranteed ice spell, then damage within Target max",
				on -> choose(c -> c.withFreeze(on).withStyle(index,null),true)));
		JPanel inRow=tick("include"+g,wave ? "Include room" : "In the plan",included,
			"Plan "+group.getLabel()+"; without it, its gear isn't carried",
			on -> choose(c -> c.withIncluded(g,on),true));
		inRow.getComponent(0).setVisible(ticked(g));
		if(ticked(g)){
			checks.add(inRow);
		} else {
			into.add(inRow);
		}
		if(included && wave)
			checks.add(tick("wave"+index,target.getLabel(),!choices.getSkipped().contains(index),
				"Plan this wave style independently of Vasilias",on -> choose(c -> c.withWave(index,on),true)));
		boolean required=choices.getRequiredSalts().contains(fight.getLayout().unit(g).get(0));
		String potions="cox".equals(fight.getRaid()) ? "Overloads" : "toa".equals(fight.getRaid()) ? "Smelling salts" : null;
		if(included && potions!=null && choices.handsOut(fight,g)){
			JPanel boost=tick("raidPotions"+g,potions,choices.raidPotions(fight,g),
				"Plan "+group.getLabel()+" boosted by the raid's own "+potions.toLowerCase(Locale.ROOT)
					+ "; without it, by the potions you bring",
				on -> choose(c -> (required && !on ? c.requireSalts(fight,g,false) : c).withRaidPotions(g,on),true));
			checks.add(boost);
		}
		if(choices.canRequireSalts(fight,g)){
			checks.add(tick("requireSalts"+g,"Require salts",required,
				"Auto will place this path after two other paths and use smelling salts.",
				on -> choose(c -> c.requireSalts(fight,g,on),true)));
		}
		Integer own=choices.getGroupMax().get(g);
		JComboBox<String> roomMax=maxCombo("roomMax"+g,fallback,own);
		roomMax.addActionListener(e -> choose(c -> c.withGroupMax(g,picked(roomMax)),true));
		roomRow=captioned("Room max",roomMax,"Max switches for "+group.getLabel()+"; Default is the raid's");
		inherited=own!=null ? own : fallback;
	}
	boolean prevent=choices.getNoMelee().contains(index);
	if(included && target.canPreventMelee()){
		checks.add(tick("preventMelee"+index,"Prevent melee",prevent,
			"Exclude melee attacks and specials for "+target.getLabel(),
			on -> choose(c -> c.withPreventMelee(index,on),true)));
	}
	for(int i=0; i < checks.size(); i++){
		JPanel check=checks.get(i);
		// Allow long labels the full row in the 196 px hosted panel.
		if(i+1 < checks.size() && check.getPreferredSize().width<=96 && checks.get(i+1).getPreferredSize().width<=96){
			check=pair(check,checks.get(++i));
		}
		into.add(check);
	}
	if(!included){
		into.add(note(group.getLabel()+" is left out, so nothing is carried for it."));
		return;
	}
	if(choices.getSkipped().contains(index)){
		into.add(note(target.getLabel()+" skipped. Vasilias stays in the plan."));
		return;
	}
	JComboBox<String> max=maxCombo("max"+index,inherited,choices.getMaxSwitches().get(index));
	max.addActionListener(e -> choose(c -> c.withMaxSwitches(index,picked(max)),true));
	JPanel maxRow=captioned(raid ? "Target max" : "Max switches",max,"Items its gear may change from the going-in gear");
	into.add(roomRow!=null ? pair(roomRow,maxRow) : maxRow);
	into.add(spacer(4));
	boolean freezing=choices.isFreeze() && Maiden.TARGET.equals(target.getMonster());
	if(freezing && row!=null)
		into.add(note(Maiden.summary(row)));
	if(row==null){
		if(result==null){
			into.add(unplanned());
		}
		return;
	}
	Style.Type forced=choices.getStyles().get(index);
	boolean damaged=Double.isFinite(row.getSeconds()) && row.getSearched()!=null && view!=null;
	if(local!=null && !damaged) into.add(note("No usable setup in equipment or inventory within the switch limit."));
	if(damaged){
		// In a raid the room's gear is changed into too; in a fight these are the phase's switches.
		List<Gear> switched=row.getSwitchedIn();
		if(raid && !freezing && result.getWorn()!=null){
			switched=row.changedFrom(result.getWorn());
			switched.remove(result.quiverAmmo());
		}
		StringJoiner names=new StringJoiner(", ");
		switched.forEach(item -> names.add(Game.titleCase(item.getName())));
		EngineAccess engine=row.getSearched().getEngine();
		String from=freezing ? "Maiden" : "going in";
		pageLines.add(switched.isEmpty() ? "As worn "+(freezing ? "at Maiden." : "going in.") : (raid ? switched.size()+" changed from "+from+": "
			: switched.size()+" of "+row.getMaxSwitches()+" switches: ")+names+".");
		defence(into,engine);
	}
	if(forced!=null){
		// As Best Gear Setup's row over a swap that is tried on, with its way back.
		JPanel picked=darkPanel(new BorderLayout(6,0));
		picked.setAlignmentX(LEFT_ALIGNMENT);
		JLabel what=small((choices.getWeapons().containsKey(index) ? "Setup picked: " : "Style picked: ")
			+ Game.titleCase(forced.name().toLowerCase(Locale.ROOT)),Theme.color("accent"));
		ownColours(what);
		JLabel auto=small("Auto",Color.WHITE);
		auto.setName("auto"+index);
		auto.setToolTipText("Let the plan pick the style and weapon");
		onClick(auto,() -> choose(c -> c.withStyle(index,null),true));
		picked.add(what);
		picked.add(auto,BorderLayout.EAST);
		into.add(picked);
		into.add(spacer(4));
	}
	if(damaged){
		int place=local==null ? planned.getRows().indexOf(row) : -1;
		var specs=planned.getSpecs().stream().filter(use -> use.getRow()==place).collect(Collectors.toList());
		if(specs.size()>1)
			into.add(note(specs.stream().map(s -> s.getUses()+" x "+s.getSpecial()).collect(Collectors.joining(", then "))));
		// The view shows the tab that was clicked itself; the plan made with it then shows in its place.
		var display=view;
		if(local!=null){
			display=new BestGearSetupPlugin(job.getData(),actions);
			display.setAccount(local);
			display.setRaid(true);
		}
		into.add(left(new FightResult(FightResult.results(row.getSearched(),
			FightResult.setups(row,prevent ? target.withoutMelee() : target,specs.isEmpty() ? null : specs.get(0),
				local==null ? plannedBook : activeBook),local==null ? account : local,null),
			display,items,sprites,skillIcons,row.getTab(),
			(type,id) -> choose(c -> id==null ? c.withStyle(index,type) : c.withWeapon(index,type,id),false),
			local==null ? FightResult.gear(result) : FightPlan.items(row.getOutfit()),
			(local==null ? "Planned phase: " : "In raid: ")+time(row.getSeconds()),null)));
	}
}

/**
	 * Under a page's result, the Search details Best Gear Setup folds away: the special attacks planned, the energy
	 * they are paid from, and the fight's own note.
	 */
private void details(JPanel into,Result planned){
	List<String> lines=new ArrayList<>(pageLines);
	if(planned!=null){
		for(FightPlanner.SpecUse spec : planned.getSpecs()){
			lines.add("Special attack: "+spec.getUses()+" x "+spec.getSpecial()+" on "
				+ planned.getRows().get(spec.getRow()).getLabel()+(spec.isDrain() ? "; its stat drain is counted." : "."));
		}
		// Below a full bar, the specials are paid only from what one kill regenerates.
		if(!planned.getSpecs().isEmpty() && planned.getEnergy() < 100){
			lines.add("Special attacks planned from "+Math.round(planned.getEnergy())+"% energy, what one kill regenerates.");
		}
	}
	if(fight.getNote()!=null){
		lines.add(fight.getNote());
	}
	if(lines.isEmpty()){
		return;
	}
	JPanel box=darkPanel(new BorderLayout());
	box.setAlignmentX(LEFT_ALIGNMENT);
	JButton toggle=new JButton("Search details");
	toggle.setFocusable(false);
	ghost(toggle);
	toggle.setIcon(Chevron.fold(detailsOpen));
	toggle.setIconTextGap(6);
	JLabel notes=small(html(lines(lines),TEXT_WIDTH),ColorScheme.LIGHT_GRAY_COLOR);
	notes.setName("searchDetails");
	notes.setVisible(detailsOpen);
	toggle.addActionListener(e -> {
		detailsOpen=!detailsOpen;
		details.forEach(d -> d.setVisible(detailsOpen));
		detailToggles.forEach(t -> t.setIcon(Chevron.fold(detailsOpen)));
		revalidate();
		repaint();
	});
	details.add(notes);
	detailToggles.add(toggle);
	box.add(toggle,BorderLayout.NORTH);
	box.add(notes);
	into.add(box);
}

/** An arrow of the pager, which stops at either end. */
private JButton arrow(String name,int direction,Page to){
	Icon chevron=new Chevron(direction,to!=null ? "accent" : "chevron");
	JButton arrow=new JButton(new Icon(){
		@Override
		public int getIconWidth(){ return 18; }

		@Override
		public int getIconHeight(){ return 18; }

		@Override
		public void paintIcon(Component c,Graphics g,int x,int y){
			Graphics2D copy=(Graphics2D) g.create();
			copy.translate(x,y);
			copy.scale((double) getIconWidth()/chevron.getIconWidth(),(double) getIconHeight()/chevron.getIconHeight());
			chevron.paintIcon(c,copy,0,0);
			copy.dispose();
		}
	});
	arrow.setName(name);
	secondary(arrow);
	arrow.setMargin(new Insets(1,5,1,5));
	arrow.setFocusable(false);
	arrow.setEnabled(to!=null);
	if(to!=null){
		arrow.setToolTipText(to.title);
		arrow.addActionListener(e -> show(to.group,to.target));
	}
	return arrow;
}

/** Updates for the same NPC must not change a page the player picked manually. */
public boolean encounter(Map<String,Object> data){
	Object id=data.get("npcId");
	if(Boolean.TRUE.equals(data.get("refresh"))){
		if(Objects.equals(id,npc) && observed>=0){
			drains=tracked(data);
			if(pages.get(at()).index==observed) recalculate();
		}
		return true;
	}
	return follow((List<?>)data.get("monsters"),id,data);
}

private static Specials tracked(Map<String,Object> data){
	if(!(data.get("drains") instanceof Map)) return Specials.NONE;
	Map<?,?> amounts=(Map<?,?>)data.get("drains");
	ToIntFunction<String> n=key -> {
		Object v=amounts.get("spec"+key);
		int cap=key.endsWith("Damage") ? 2000 : key.equals("Dwh") || key.equals("ElderMaul") ? 10 : 20;
		return v instanceof Integer ? Math.max(0,Math.min(cap,(int)v)) : 0;
	};
	return Specials.builder().elderMaul(n.applyAsInt("ElderMaul")).dragonWarhammer(n.applyAsInt("Dwh"))
		.arclight(n.applyAsInt("Arclight")).emberlight(n.applyAsInt("Emberlight")).tonalztics(n.applyAsInt("Tonalztics"))
		.bandosGodswordDamage(n.applyAsInt("BgsDamage")).seercullDamage(n.applyAsInt("SeercullDamage"))
		.ayakDamage(n.applyAsInt("AyakDamage")).build();
}

public boolean follow(List<?> monsters,Object id){
	return follow(monsters,id,Map.of());
}

/** Prefer an exact NPC form, then the current matching page, then layout order. An omitted room stays omitted. */
private boolean follow(List<?> monsters,Object id,Map<String,Object> data){
	if(fight==null){
		return false;
	}
	// Unlisted raid adds can otherwise match an unrelated monster by name in the host.
	if(id instanceof Integer && fight.encounter(id.toString()).isEmpty()) return true;
	Set<String> targets=new HashSet<>();
	for(Object name : monsters){
		if(name instanceof String){
			targets.add(fight.encounter((String) name));
		}
	}
	Page current=pages.get(at());
	Page match=null;
	Set<Integer> skipped="tob".equals(fight.getRaid()) ? displayedChoices().getSkipped() : Set.of();
	for(Page page : pages){
		if(page.phase==null || skipped.contains(page.index)){ continue; }
		if(id instanceof Integer && page.phase.getForms().contains(id)){
			match=page;
			break;
		}
		if((match==null || page==current) && targets.contains(page.phase.getMonster())){
			match=page;
		}
	}
	if(match!=null){
		npc=id;
		var previous=observed==match.index ? drains : Specials.NONE;
		observed=match.index;
		drains=tracked(data);
		if(match!=current){ show(match.group,match.target); }
		else if(!previous.equals(drains)) recalculate();
		return true;
	}
	return targets.contains("") || targets.stream().anyMatch(name -> Fights.of(name)==fight);
}

/** The displayed outfit, including items also worn going in and loaded ammunition. */
public List<Integer> phaseGear(){
	if(result==null || pages.isEmpty()){ return List.of(); }
	Page page=pages.get(at());
	Row row=current!=null ? current : row(page,displayedChoices());
	Outfit outfit=page.group==GOING_IN ? result.getWorn()
		: row==null || !Double.isFinite(row.getSeconds()) ? null : row.getOutfit();
	List<Integer> ids=new ArrayList<>();
	if(outfit!=null){
		FightPlan.items(outfit).forEach(item -> ids.add(item.getId()));
	}
	return ids;
}

/** Turn the pager to a room's target, or with -1 to the going-in gear. */
void show(int group,int target){
	pageGroup=group;
	pageTarget=target;
	if(content==null || layoutOnly && group!=LAYOUT){
		render();
	} else {
		turn();
		revalidate();
		repaint();
		actions.redrawn();
	}
	actions.publishLayout();
}

private JPopupMenu spellMenu(String text,Runnable action,String book){
	JPopupMenu menu=ItemMenus.of(text,action);
	if(book!=null && FightSearch.SPELLBOOKS.contains(book.toLowerCase(Locale.ROOT))){
		ItemMenus.add(menu,"Exclude "+Game.titleCase(book)+" spellbook",() -> view.excludeSpellbook(book.toLowerCase(Locale.ROOT)));
	}
	ItemMenus.add(menu,"Exclude all spellbooks",() -> actions.set("excludedSpellbooks",String.join(",",FightSearch.SPELLBOOKS)));
	return menu;
}

private JLabel spellCell(String key,String description,int sprite,JPopupMenu menu){
	JLabel icon=new JLabel("?",SwingConstants.CENTER);
	icon.setName(key);
	icon.setPreferredSize(new Dimension(36,32));
	icon.setToolTipText(description+" (right-click for exclusions)");
	icon.getAccessibleContext().setAccessibleName(description);
	icon.setComponentPopupMenu(menu);
	if(sprite>=0)
		spellIcon(icon,sprite);
	return icon;
}

private void spellIcon(JLabel icon,int sprite){
	Image image=sprites.get(sprite,() -> spellIcon(icon,sprite));
	if(image!=null){
		icon.setText(null);
		icon.setIcon(new ImageIcon(image));
	}
}

private JLabel icon(int id,String tip){
	JLabel icon=new JLabel();
	icon.setPreferredSize(new Dimension(36,32));
	icon.setHorizontalAlignment(SwingConstants.CENTER);
	items.getImage(id).addTo(icon);
	icon.setToolTipText(tip);
	return icon;
}

/**
	 * Save a change to the fight's choices and plan again; {@code redraw} also shows what follows from it at once,
	 * which a style tab does itself.
	 */
private void choose(UnaryOperator<FightChoices> change,boolean redraw){
	// Read afresh at each change, as other fights' choices are saved with these.
	Map<String,FightChoices> all=FightChoices.parse(saved());
	all.put(fight.getKey(),change.apply(all.getOrDefault(fight.getKey(),FightChoices.NONE).in(fight)).in(fight));
	actions.save("choices",FightChoices.format(all));
	if(redraw){
		// Later, so the control that changed finishes its event before it is replaced.
		SwingUtilities.invokeLater(this::render);
	}
	replan();
}

/** A target's style choices: Auto, then each result tab it may be attacked with. */
static List<Style.Type> styles(Fights.Target target){
	List<Style.Type> allowed=new ArrayList<>(Collections.singletonList(null));
	Arrays.stream(Style.Type.values()).filter(target::allows).forEach(allowed::add);
	return allowed;
}

/** A Max switches choice: the inherited value as the default, then 0 to 11. */
private static JComboBox<String> maxCombo(String name,int inherited,Integer chosen){
	List<String> values=new ArrayList<>();
	values.add("Default ("+inherited+")");
	for(int i=0; i<=11; i++){
		values.add(String.valueOf(i));
	}
	return combo(name,values,values.get(chosen==null ? 0 : Math.min(11,Math.max(0,chosen))+1));
}

private static Integer picked(JComboBox<String> combo){
	return combo.getSelectedIndex()<=0 ? null : combo.getSelectedIndex()-1;
}

static String combatTime(Result plan){
	double seconds=plan.getTotalSeconds();
	return seconds<=0 ? "no damage" : (undamaged(plan) > 0 ? "partial " : "")+time(seconds);
}

/** Total extra seconds for this encounter, independent of gear search and energy regeneration. */
private void addDuration(JPanel into){
	String key="downtime_"+fight.getKey().replaceAll("[^a-z0-9]","_");
	int extra="kalphite queen".equals(fight.getKey()) ? 12 : 0;
	String saved=actions.setting(key);
	if(saved!=null && saved.matches("[0-9]{1,4}")){
		extra=Integer.parseInt(saved);
	}
	double combat=result.getTotalSeconds();
	JLabel total=small("",Color.WHITE);
	total.setName("durationEstimate");
	IntConsumer update=seconds -> total.setText("Combat "+time(combat)+(seconds==0 ? " only" : "  /  Total "+time(combat+seconds)));
	update.accept(extra);
	into.add(inline("Downtime (sec)",spinner("downtime",0,9999,extra,seconds -> {
		actions.save(key,String.valueOf(seconds));
		update.accept(seconds);
	}),"Extra seconds per "+(fight.isRaid() ? "raid" : "kill")+" for transitions, movement and other delays."
		+ ("kalphite queen".equals(fight.getKey()) ? " Default: 12s for the transformation." : " Default: 0.")));
	into.add(left(total));
}

static String time(double seconds){
	if(!Double.isFinite(seconds)){
		return "no damage";
	}
	long whole=Math.round(seconds);
	return seconds < 59.95 ? String.format(Locale.ROOT,"%.1fs",seconds)
		: whole/60+"m "+String.format(Locale.ROOT,"%02ds",whole%60);
}
}

package com.bestgearsetupfights.ui;

import static java.lang.Math.max;
import static java.lang.Math.min;
import com.bestgearsetupfights.BestGearSetupPlugin;
import com.bestgearsetupfights.FightsConfig;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.*;
import com.bestgearsetupfights.plan.FightPlanner.Result;
import com.bestgearsetupfights.plan.FightPlanner.Row;
import com.bestgearsetupfights.supplies.RaidPrayer;
import com.bestgearsetupfights.supplies.Runes;
import com.bestgearsetupfights.supplies.Supplies;
import java.awt.*;
import java.awt.image.BufferedImage;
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
@lombok.experimental.FieldDefaults(level=AccessLevel.PRIVATE)
@lombok.extern.slf4j.Slf4j public class FightSection extends JPanel{
/** What the section asks of the plugin. */
public interface Actions extends BestGearSetupPlugin.Host{
/** Whether the host can put pouch runes outside inventory cells. */
default boolean bankSections(){return false;}

/** Refresh the hosted inventory highlights when the displayed phase changes. */
default void publishLayout(){}

/** Complete stacks from the host, including supplies a search ignores. */
default Map<Integer,Long>held(){return null;}

/** Plan the section's fight with its choices and the saved settings. */
void plan();

/** Save a setting of this plugin's config group. */
void save(String key,String value);

/** Sets the Chambers of Xeric's Challenge Mode where the plan reads it: Best Gear Setup's setting while it shows the plan. */
default void challengeMode(boolean on){save("challengeMode",String.valueOf(on));}

/** Every fight's choices as saved for the account in use, or null to read this plugin's setting. */
default String choices(){return null;}

/**
 * Asks for a bundled monster's picture, handed over on the Swing thread now or once it is drawn; false when
 * no one draws them (Best Gear Setup doesn't show the plan).
 */
default boolean picture(String monster,Consumer<Image>to){return false;}

/** The section changed its components, e.g. so Best Gear Setup can theme them while it shows them. */
default void redrawn(){}}

static final int COLUMNS=5;
/** The width small text wraps at, in the px of Swing's HTML, to fit where Best Gear Setup shows the section. */
static final int WIDTH=150;
static final Color MUTED=ColorScheme.LIGHT_GRAY_COLOR;
static final Color ERROR_COLOR=new Color(0xFF6B6B);
/** The pager's first page, with the gear worn going in, in place of a room. */
static final int ENTRY=-1;
/** No page was turned to yet, so the pager starts where the fight does. */
static final int UNSET=-2;
/** The pager's page with a raid's layout. */
static final int LAYOUT=-3;
/** The up arrow of a Layout row, beside the shared chevrons' directions. */

final transient FightsConfig config;
final transient ItemManager items;
final transient SpriteCache sprites;
final transient Actions actions;
final transient SkillIconManager skills=new SkillIconManager();
/** What the result views ask of Best Gear Setup's plugin, answered for the shown plan; null without one. */
transient BestGearSetupPlugin view;
transient List<Page>pages=List.of();
JPanel pager;
/** Where a page's picture goes in the page picker's list while it has none. */
static final Icon PLACEHOLDER=new ImageIcon(new BufferedImage(22,20,BufferedImage.TYPE_INT_ARGB));
/** The pictures asked for, by monster: null while one isn't drawn. */
final transient Map<String,Icon>pictures=new HashMap<>();
JPanel content;
boolean editing;
/** Each page's Search details, which open and close together. */
final transient List<AbstractButton>buttons=new ArrayList<>();
final transient List<JComponent>details=new ArrayList<>();
boolean expanded;
boolean invocationsOpen,planOpen;
static final List<String>RANKING=List.of("Ranking upgrades...");
JTextArea rankings;
transient List<String>purchases=List.of();
/** What the page being built says first in its Search details. */
final transient List<String>information=new ArrayList<>();
final JPanel body=new JPanel();
/** The room, or {@link #ENTRY}, and the target in it that the pager shows. */
int pageGroup=UNSET;
int pageTarget;
@Getter transient Fights.Fight fight;
/** The raid room with the searched target, where the pager starts; -1 for none. */
int focus=-1;
/** The Layout page's rows as last built, which the next ones slide on from. */
Rows laidOut;
/** The plan shown, or null. */
@Getter transient Result result;
transient Account account;
transient List<Supplies.Supply>recovery=List.of();
transient PackedPlan packed;
/** The job the shown plan was made for, or null. */
transient FightSearch.Job job;
transient FightSearch worker;
transient OwnedItems.Snapshot kit;
String raid,lastRoom;
boolean following;
String activeBook,spellbook;
Object npc;
int observed=-1;
Specials drains=Specials.NONE;
transient volatile Object pending;
transient Row current;
JPanel overlay;
JLabel pagePosition;
String baseline;
/** The route shown by Auto, separate from the saved choices used to replan. */
transient FightChoices recommendation;
/** The title and the text of each card shown in a plan's place. */
final List<JLabel[]>waiting=new ArrayList<>();
/** A plan was asked for this fight, so a change to its settings plans it again. */
boolean active;
@Getter boolean hosted;
/** The plan's search under way, or null. */
String searching;
String status="";
/** The progress shown with the status, or -1 for none. */
int percent=-1;
boolean failed;
JTextArea statusText;
JProgressBar bar;
JPanel feedback;

public FightSection(FightsConfig config,ItemManager items,SpriteManager spriteManager,Actions actions){super(new BorderLayout());
this.config=config;
this.items=items;
this.sprites=new SpriteCache(spriteManager);
this.actions=actions;
setName("fightSection");
setOpaque(false);
clearColumn(body);
add(body,BorderLayout.NORTH);
render();}

/** Whether Best Gear Setup shows the section: its target is the fight, and its settings the raid's. */
public void setHosted(boolean hosted){if(!hosted)observed=-1;
this.hosted=hosted;
packed=null;
// A Best Gear Setup started again answers afresh the pictures still asked of it.
pictures.values().removeIf(Objects::isNull);
render();}

/** Show this fight, or nothing for null; another fight than the one shown starts without a plan. */
public void setFight(Fights.Fight shown,int room){if(shown==null||fight==null||!shown.key.equals(fight.key))reset();
if(fight!=shown||focus!=room){packed=null;
 pageGroup=UNSET;
 pageTarget=0;
 following=shown!=null&&raid!=null&&shown.is(raid);}
fight=shown;
focus=room;
render();}

private boolean challenge(){return fight.is("cox")&&(hosted?Boolean.parseBoolean(actions.setting("coxChallengeMode")):config.challengeMode());}

/** The saved choices with the current Challenge Mode layout applied. */
public FightChoices choices(){if(fight==null)return FightChoices.NONE;
var c=FightChoices.parse(saved()).getOrDefault(fight.key,FightChoices.NONE).in(fight).raidPlan(fight);
return challenge()?allRooms(c,true):c;}

private FightChoices effective(){var saved=choices();
return result!=null&&recommendation!=null&&saved.automatic(fight)&&saved.equals(job.choices.in(fight).raidPlan(fight))?recommendation.raidPlan(fight):saved;}

private String saved(){var saved=actions.choices();
return saved!=null?saved:config.choices();}

/** Plan the shown fight. */
public void plan(){if(fight==null)return;
active=true;
// A plan this one replaces may have been searching.
searching=null;
status("Planning...",0,false);
actions.plan();}

/** Plan the shown fight again if a plan was asked for it, e.g. with new items or settings. */
public void replan(){if(active)plan();}

/** Another account's profile loaded: its plan is no longer shown, nor made again on a change. */
public void forget(){reset();
// Another account's fight opens as a new one does, not at the page the last account left.
pageGroup=UNSET;
pageTarget=0;
render();}

/** Drops the plan shown and what was under way for it. */
private void reset(){pending=null;
invocationsOpen=planOpen=false;
observed=-1;
npc=null;
current=null;
spellbook=null;
result=null;
packed=null;
recovery=List.of();
view=null;
account=null;
job=null;
active=false;
searching=null;
status="";
percent=-1;}

/** Packing also depends on choices and supply settings that can change without replacing the plan. */
@Value private static class PackingOptions{
boolean sections;
List<Integer>order;
Set<Integer>excluded;
boolean fillFood;
int kills;
boolean sunfire;}

/** An immutable bank layout for the whole plan, shared with Going in. Only the phase outlines change per page. */
@RequiredArgsConstructor(access=AccessLevel.PRIVATE) public static final class PackedPlan{
private final PackingOptions options;
private final Row against;
private final List<Potion>prepots;
private final Map<Integer,String>bring;
@Getter private final Map<String,Integer>worn;
@Getter private final List<Integer>specItems;
@Getter private final List<List<Integer>>preparation;
@Getter private final List<List<Integer>>inventory;}

/** What to send to the host, or null to clear the previous layout. */
public PackedPlan layout(boolean sections){return result==null||result.initial==null?null:pack(effective(),sections);}

/** The bank inventory, with separate preparation cells when the host supports them. */
public List<List<Integer>>inventory(List<List<Integer>>preparation){if(result==null)return List.of();
var plan=pack(effective(),preparation!=null);
if(preparation!=null)preparation.addAll(plan.preparation);
return plan.inventory;}

private PackedPlan pack(FightChoices choices,boolean sections){var order=fight.isRaid()?choices.order(fight):List.<Integer>of();
var options=new PackingOptions(sections,order,view==null?Set.of():view.getExcluded(),view!=null&&view.fillFood(),view==null?0:view.getKillsPerTrip(),view!=null&&view.isSunfireRunes());
if(packed!=null&&packed.options.equals(options))return packed;

var drunk=new ArrayList<Row>();
Row against=opening(order,drunk);
var prepots=view==null?List.<Potion>of():RaidKit.prepots(drunk,account);
var preparation=new ArrayList<List<Integer>>();
if(sections)prepots.forEach(p->preparation.add(FightResult.bankCell(FightResult.BOOST,com.bestgearsetupfights.account.BoostAccess.itemIds(p))));
var bring=new LinkedHashMap<Integer,String>();
var inventory=FightResult.inventory(view,account,result,sections?preparation:null,recovery,laterBoosts(drunk),bring);
var worn=new LinkedHashMap<String,Integer>();
if(result.initial!=null){for(var slot:Slot.values()){var item=result.initial.get(slot);
  if(item!=null)worn.put(slot.name(),item.getId());}}
packed=new PackedPlan(options,against,List.copyOf(prepots),Collections.unmodifiableMap(bring),Collections.unmodifiableMap(worn),List.copyOf(result.specItems()),List.copyOf(preparation),inventory);
return packed;}

/** Outside potions for rooms after the opening unit, shared by Going in and the bank. */
private List<Potion>laterBoosts(List<Row>drunk){if(view==null||!fight.isRaid())return List.of();
var later=RaidKit.rows(result);
later.removeAll(drunk);
return RaidKit.prepots(later,account);}

/** Pre-pot for every phase of the first playable room, including a puzzle on the same path. */
private Row opening(List<Integer>order,List<Row>drunk){if(result==null||result.initial==null)return null;
if(!fight.isRaid()){drunk.addAll(RaidKit.rows(result));
 return drunk.isEmpty()?null:drunk.get(0);}
for(int g:order){var room=planned(g);
 if(room==null)continue;
 var rows=RaidKit.rows(room);
 if(rows.isEmpty())continue;
 for(int member:fight.layout.unit(g)){var part=planned(member);
  if(part!=null)drunk.addAll(RaidKit.rows(part));}
 return rows.get(0);}
return null;}

public void showLoading(){status("Loading game data...",-1,false);}

public void showProgress(double fraction){var text=searching==null?"Searching the targets":searching;
int progress=(int)Math.round(fraction*100);
if(percent>=0&&text.equals(status)){percent=progress;
 bar.setValue(progress);
 return;}
status(text,progress,false);}

/** Which search of the plan's runs; the plan follows the last. */
public void showSearching(int search,int searches){searching="Search "+search+" of "+searches;
status(searching,max(0,percent),false);}

/** Show which layout is being evaluated after the gear searches. */
public void showPlanning(int layout,int layouts,double fraction){searching=null;
var label=pageGroup==LAYOUT?"Planning...":"Planning from the searches...";
status(layouts>1?"Layout "+layout+"/"+layouts:label,(int)(fraction*100),false);}

public void showError(String message){searching=null;
if(purchases==RANKING)showUpgrades(result,List.of());
status("The plan failed: "+message,-1,true);}

public void showResult(Result planned,FightSearch.Job plannedWith){showResult(planned,plannedWith,plannedWith.choices);}

public void showResult(Result planned,FightSearch.Job plannedWith,FightChoices resolved){if(fight==null||!planned.fight.key.equals(fight.key))return;
result=planned;
purchases=plannedWith.ranks(planned)?RANKING:List.of();
spellbook=fight.isRaid()?FightResult.book(planned):null;
recommendation=resolved;
job=plannedWith;
view=null;
for(Row row:RaidKit.rows(planned)){view=new BestGearSetupPlugin(row.engine().data,actions);
 view.setRaid(fight.isRaid());
 break;}
stock(latest(plannedWith.account));
searching=null;
status="";
percent=-1;
render();}

/** Update Going in without replacing the active controls or recalculating the gear. */
public void showUpgrades(Result plan,List<String>tips){if(result!=plan)return;
purchases=tips;
if(rankings!=null){rankings.setText(String.join("\n",tips));
 rankings.setVisible(!tips.isEmpty());
 rankings.revalidate();
 rankings.repaint();
 actions.redrawn();}}

/** A search can finish after a supply change. Keep its gear inputs and pack from the newest stacks. */
private Account latest(Account source){var held=hosted&&source.shared?actions.held():null;
return held==null||held.equals(source.getHeld().quantities)?source:source.toBuilder().held(OwnedItems.Snapshot.of(held)).build();}

private void stock(Account updated){account=updated;
if(view!=null)view.setAccount(account);
recovery=RaidKit.raidRestores(result,account);
packed=null;}

/** Redraw the current page and bank without restarting a search or resetting its progress. */
public void refreshHeld(){if(account==null)return;
var updated=latest(account);
if(updated==account)return;
boolean counted=account.ammoCount>0&&account.owned.ids.stream().anyMatch(id->
!Objects.equals(account.getHeld().quantities.get(id),updated.getHeld().quantities.get(id)));
if(!counted&&account.getHeld().ids.equals(updated.getHeld().ids)){account=updated;
 if(view!=null)view.setAccount(account);
 return;}
var previous=packed;
var before=recovery;
stock(updated);
if(!counted&&before.equals(recovery)&&previous!=null&&result.initial!=null&&previous.inventory.equals(layout(previous.options.sections).inventory))return;
render();
actions.publishLayout();}

/** Only the progress and status controls change, so a control in use is left alone. */
private void status(String text,int progress,boolean error){status=text;
percent=progress;
failed=error;
boolean busy=progress>=0;
bar.setValue(max(0,progress));
bar.setString(busy&&(text.startsWith("Layout ")||text.equals("Planning..."))?text:null);
bar.setVisible(busy);
bar.setToolTipText(busy?text:null);
statusText.setText(busy?"":text);
// Its height is for the width it wraps at, which a hidden row never gave it.
statusText.setSize(body.getWidth()>0?body.getWidth():WRAP,Short.MAX_VALUE);
statusText.setForeground(error?ERROR_COLOR:MUTED);
feedback.setVisible(!busy&&!text.isEmpty());
awaited();
revalidate();
repaint();}

/** The cards in a plan's place say what the plan will show, or while one is searched for, that it is on its way. */
private void awaited(){boolean busy=percent>=0&&!failed;
for(JLabel[] card:waiting){card[0].setText(busy?"Planning...":"No plan yet");
 card[1].setText(Fights.tip("waitCard",busy?tip("planning"):Fights.tip("starting",fight!=null&&fight.isRaid()?"raid":"fight")));}}

/** Rebuild everything from the saved settings and the plan; new components also carry no theme's colours. */
public void render(){current=null;
rankings=null;
overlay=null;
pending=null;
body.removeAll();
content=null;
details.clear();
buttons.clear();
waiting.clear();
statusText=text(status,MUTED);
bar=new JProgressBar(0,100);
bar.setName("fightProgress");
bar.setStringPainted(true);
bar.setFont(FontManager.getRunescapeSmallFont());
themed(bar,"progress");
bar.setBackground(ColorScheme.DARKER_GRAY_COLOR);
bar.setBorder(BorderFactory.createEmptyBorder());
bar.setPreferredSize(new Dimension(80,1));
feedback=clearPanel(new BorderLayout(0,2));
feedback.setName("fightStatus");
feedback.setBorder(new EmptyBorder(2,0,2,0));
feedback.setAlignmentX(LEFT_ALIGNMENT);
feedback.add(statusText);
setVisible(fight!=null);
if(fight!=null)build();
actions.redrawn();}

private void build(){var choices=effective();
// Where Best Gear Setup shows the plan, its Version picker names it.
if(!hosted){var heading=heading(fight.isRaid()?"Raid plan":"Fight plan");
 var name=small(fight.name,MUTED);
 name.setBorder(new EmptyBorder(8,4,2,0));
 name.setHorizontalAlignment(SwingConstants.RIGHT);
 name.setMinimumSize(new Dimension(0,0));
 heading.add(name,BorderLayout.EAST);
 body.add(heading);}
body.add(feedback);
if(result!=null)addWarnings();
pages=pages(choices);
if(following)advance(choices);
pager=clearPanel(new BorderLayout());
pager.setName("pager");
pager.setAlignmentX(LEFT_ALIGNMENT);
body.add(pager);
var rule=strut(new JPanel(),1);
rule.setBackground(Theme.color("cardRim"));
ownColours(rule);
body.add(rule);
body.add(spacer(4));

// A layout edit and its new plan should not each build every hidden gear view.
// Keep the result pages together at one height once the player leaves the editor.
editing=pages.get(at()).group==LAYOUT&&(active||result!=null);
content=clearPanel(new CardLayout());
content.setName("pageContent");
content.setAlignmentX(LEFT_ALIGNMENT);
int fallback=choices.maximum(config.maxSwitches());
for(int i=0;i<(editing?1:pages.size());i++){Page page=pages.get(i);
 var column=new JPanel();
 clearColumn(column);
 information.clear();
 if(page.group==LAYOUT){layout(column,choices);
 }else if(page.group==ENTRY){goingIn(column,choices);
 }else{target(column,page,choices,fallback,null);
  details(column,planned(page.group));}
 // At the top of the room the tallest page takes.
 var one=clearPanel(new BorderLayout());
 one.setName("page"+i);
 one.add(column,BorderLayout.NORTH);
 content.add(one,one.getName());}
body.add(content);
turn();}

/** One message above the pager, with the individual issues available on click. */
private void addWarnings(){var mode=account.mode;
boolean bank=!account.bankKnown&&(mode==SearchMode.OWNED_ONLY||mode==SearchMode.BUDGET);
var issues=new LinkedHashSet<>(result.notes);
String summary;
if(account.shopsUnavailable){summary=tip("shops");
}else if(fight.isRaid()&&result.groups.isEmpty()){summary=tip("empty");
}else if(result.initial==null||view==null||mode.isHeldOnly()&&account.owned.ids.isEmpty()&&!issues.isEmpty()){if(mode==SearchMode.INVENTORY_ONLY){summary=tip("inventory");
 }else if(bank||mode==SearchMode.OWNED_ONLY&&account.owned.ids.isEmpty()){summary=tip("missing");
 }else{summary=tip("restricted");}
}else{if(bank)issues.add(tip("bank"));
 if(issues.isEmpty())return;
 var weapon=result.initial.getWeapon();
 summary=fight.isRaid()&&unreachable(result)>0&&weapon!=null&&Lock.item(weapon.getId()).equals(account.locks.get(Slot.WEAPON))
 ?Game.titleCase(weapon.getName())+" locked. Try unlocking."
 :issues.size()==1?issues.iterator().next():issues.size()+" issues with this plan.";}
issues.remove(summary);
var brief=html(escape(summary)+(issues.isEmpty()?"":" Show details"),WIDTH);
var warning=small(brief,ERROR_COLOR);
warning.setName("fightWarnings");
ownColours(warning);
if(!issues.isEmpty()){var full=html(escape(summary)+" Hide details<br>"+lines(issues),WIDTH);
 onClick(warning,()->{warning.setText(brief.equals(warning.getText())?full:brief);
  actions.redrawn();
 });}
body.add(left(warning));
body.add(spacer(4));}

/** At most the players the raid allows (Theatre of Blood 5, Tombs of Amascut and The Fractured Archive 8), at least 1. */
public static int party(Fights.Fight fight,int size){return max(1,min(fight.is("tob")?5:fight.is("toa")||fight.is("tfa")?8:100,size));}

/** Targets nothing the plan may use damages, in its rooms too. */
private static long unreachable(Result plan){return plan.rows.stream().filter(r->!Double.isFinite(r.seconds)).count()+plan.groups.stream().mapToLong(FightSection::unreachable).sum();}

private static JPanel tick(String key,String text,boolean value,String tip,Consumer<Boolean>onChange){return clear(Sidebar.check(key,text,value,tip,onChange));}

private static String lines(Collection<String>lines){return lines.stream().map(PanelParts::escape).collect(Collectors.joining("<br>"));}

/**
 * The page the pager is at: the searched target's room at first, else the layout if there is one, then where it was left;
 * the going-in gear too when that room has no page.
 */
private int at(){int room=pageGroup!=UNSET?pageGroup:focus>=0?focus:LAYOUT;
int at=-1;
int goingIn=0;
for(int i=0;i<pages.size();i++){if(pages.get(i).group==room&&(at<0||pages.get(i).target==pageTarget))at=i;
 goingIn=pages.get(i).group==ENTRY?i:goingIn;}
return at<0?goingIn:at;}

/**
 * Show the pager's page: its place and time over a row of the kind Best Gear Setup's Version picker has, with an
 * arrow either side of the page's name.
 */
private void turn(){int at=at();
Page page=pages.get(at);
pageGroup=page.group;
pageTarget=page.target;
var choices=effective();
boolean skipped=skipped(page,choices);
Row row=row(page,choices);
String time=page.group==LAYOUT?"":page.group==ENTRY?result==null?"":" · "+combatTime(result):skipped?" · skipped":row==null?"":" · "+time(row.seconds);
var position=caption(at+1+" of "+pages.size()+time);
pagePosition=position;
baseline=position.getText();
position.setName("pagePosition");
if(page.group==ENTRY&&result!=null&&unreachable(result)>0){position.setForeground(ERROR_COLOR);
 ownColours(position);}
var titles=new ArrayList<String>();
pages.forEach(p->titles.add(p.title));
var title=combo("pageTitle",titles,page.title);
title.setSelectedIndex(at);
title.setToolTipText(page.title);
// Asked for now, so they are drawn by the time the list opens.
pages.forEach(p->picture(p,true));
ListCellRenderer<?super String>plain=title.getRenderer();
title.setRenderer((list,value,index,isSelected,cellHasFocus)->{var cell=plain.getListCellRendererComponent(list,value,index,isSelected,cellHasFocus);
 int shown=index<0?title.getSelectedIndex():index;
 if(cell instanceof JLabel)((JLabel)cell).setIcon(picture(shown>=0&&shown<pages.size()?pages.get(shown):null,index>=0));
 return cell;});
title.addActionListener(e->{Page to=pages.get(max(0,title.getSelectedIndex()));
 // Later, so the drop-down finishes its event before the row it is in is replaced.
 SwingUtilities.invokeLater(()->show(to.group,to.target));});
var picker=clearPanel(new BorderLayout(4,2));
picker.setBorder(new EmptyBorder(3,0,4,0));
var place=clearPanel(new BorderLayout(0,3));
place.add(position);
// Keep the controls under the pointer while replanning on any page.
place.add(bar,BorderLayout.EAST);
status(status,percent,failed);
place.add(new Marks(at),BorderLayout.SOUTH);
picker.add(place,BorderLayout.NORTH);
picker.add(arrow("pagePrev",Chevron.LEFT,at>0?pages.get(at-1):null),BorderLayout.WEST);
picker.add(title);
picker.add(arrow("pageNext",Chevron.RIGHT,at+1<pages.size()?pages.get(at+1):null),BorderLayout.EAST);
pager.removeAll();
pager.add(picker);
((CardLayout)content.getLayout()).show(content,"page"+at);
recalculate();}

/** A settled inventory and worn kit from the matching raid, never the host's bank snapshot. */
public void raid(String key,OwnedItems.Snapshot held,FightSearch search,String book){activeBook=book;
boolean changed=!Objects.equals(raid,key);
raid=key;
kit=held;
worker=search;
if(changed){
 observed=-1;
 lastRoom=null;
 following=false;
 if(key!=null&&fight!=null&&fight.is(key)){cleared("");
  return;}}
recalculate();}

/** Follow room boundaries independently of the page the player happens to be reading. */
public void cleared(String room){
 if(raid==null||room.equals(lastRoom))return;
 lastRoom=room;
 if(fight!=null&&fight.is(raid)&&advance(effective())){
  observed=-1;
  show(pageGroup,pageTarget);
  following=true;}
}

/** Reapply the boundary if Auto finishes resolving a new route. A page turn stops this until the next clear. */
private boolean advance(FightChoices choices){
 var order=choices.order(fight);
 int start=0;
 if(lastRoom!=null&&!lastRoom.isEmpty()){
  var room=lastRoom.replace('\u2019','\'').toLowerCase(Locale.ROOT);
  // Only Apmeken has a separate puzzle page. Each path clear opens its own boss.
  var path=Map.of("path of apmeken","Ba-Ba","path of het","Akkha","path of crondis","Zebak","path of scabaras","Kephri").get(room);
  for(int g:order){
   var name=group(g).label;
   if(name.equals(path))break;
   start++;
   // Bork's full title varies. Archive alternatives occupy a single stage.
   if(room.contains(name.startsWith("Bork")?"bork":name.toLowerCase(Locale.ROOT))){
    var pair=fight.layout.pick(g);
    if(pair!=null)start=order.indexOf(pair.get(1))+1;
    break;
   }
  }
 }
 for(var page:pages)if(page.phase!=null&&order.indexOf(page.group)>=start&&!skipped(page,choices)){
  pageGroup=page.group;
  pageTarget=page.target;
  return true;}
 return false;
}

/** Replace just the visible card. A page turn, new plan, inventory change or raid exit invalidates pending work. */
private void recalculate(){pending=null;
if(overlay!=null){content.remove(overlay);
 overlay=null;
 current=null;
 pagePosition.setText(baseline);
 ((CardLayout)content.getLayout()).show(content,"page"+at());
 revalidate();
 repaint();
 actions.publishLayout();}
if(kit==null||worker==null||job==null||!raid.equals(fight.raid)||pages.isEmpty())return;
Page page=pages.get(at());
if(page.phase==null)return;
var choices=effective();
Row original=row(page,choices);
if(original==null||original.searched==null)return;
var held=kit;
var locks=new HashMap<>(account.locks);
locks.values().removeIf(l->l.kind==Lock.Kind.ITEM&&!held.ids.contains(l.itemId));
var local=account.toBuilder().mode(SearchMode.INVENTORY_ONLY).owned(held).held(held).tradeableOnly(false).locks(locks).ammoCount(0).shops(null).thrall(account.thrall&&held.ids.contains(ItemID.BOOK_OF_THE_DEAD)&&!account.excluded.contains(ItemID.BOOK_OF_THE_DEAD)).build();
var book=activeBook;
var request=job.toBuilder().account(local).choices(choices).build();
var entry=result.initial;
var landed=observed==page.index&&!page.phase.reset()?drains:Specials.NONE;
var ticket=new Object();
pending=ticket;
worker.submit(()->{if(pending!=ticket)return;
 Row updated;
 try{updated=FightSearch.current(request,original,page.group,page.index,entry,landed,book,()->pending!=ticket);
 }catch(RuntimeException e){if(pending==ticket)log.warn("Unable to recalculate raid gear",e);
  return;}
 SwingUtilities.invokeLater(()->{if(pending!=ticket||updated==null)return;
  current=updated;
  pagePosition.setText(at()+1+" of "+pages.size()+" · "+time(updated.seconds));
  var column=new JPanel();
  clearColumn(column);
  column.add(note("In raid · Equipment and inventory"+(landed.isAny()?" · Tracked drains":"")));
  column.add(note(Game.titleCase(book)+" spellbook"+(spellbook!=null&&!spellbook.equals(book)?" · Planned "+Game.titleCase(spellbook):"")));
  information.clear();
  target(column,page,choices,choices.maximum(config.maxSwitches()),local);
  var room=planned(page.group);
  for(var spec:room.specs){if(room.rows.get(spec.row)==original&&FightPlan.items(spec.held).stream().allMatch(i->held.ids.contains(i.getId())))
   column.add(note("Planned special: "+spec.uses+" x "+spec.special));}
  information.forEach(line->column.add(note(line)));
  overlay=clearPanel(new BorderLayout());
  overlay.setName("inRaid");
  overlay.add(column,BorderLayout.NORTH);
  content.add(overlay,"current");
  ((CardLayout)content.getLayout()).show(content,"current");
  actions.redrawn();
  actions.publishLayout();
  revalidate();
  repaint();});
});}

/** A mark for each page over the pager, the shown page's in the accent: where it is in the fight. A click turns to a page. */
private final class Marks extends JComponent{
private final int shown;

Marks(int shown){this.shown=shown;
 setName("pageMarks");
 setPreferredSize(new Dimension(10,4));
 setToolTipText("");
 hand(this);
 addMouseListener(new MouseAdapter(){public void mousePressed(MouseEvent e){Page to=pages.get(page(e.getX()));
   SwingUtilities.invokeLater(()->FightSection.this.show(to.group,to.target));}
 });}

private int page(int x){return max(0,min(pages.size()-1,x*pages.size()/max(1,getWidth())));}

public String getToolTipText(MouseEvent e){return pages.get(page(e.getX())).title;}

protected void paintComponent(Graphics g){int count=pages.size();
 for(int i=0;i<count;i++){int from=i*getWidth()/count;
  g.setColor(Theme.color(i==shown?"accent":"cardRim"));
  g.fillRect(from,0,(i+1)*getWidth()/count-from-(i+1<count?2:0),getHeight());}}}

/** The picture of a page's monster for the page picker; none drawn is an empty one in its list, so the names line up. */
private Icon picture(Page page,boolean listed){var monster=page==null||page.phase==null?null:page.phase.monster;
if(monster!=null&&!pictures.containsKey(monster)&&actions.picture(monster,image->{pictures.put(monster,new ImageIcon(image));
 pager.repaint();
})){pictures.putIfAbsent(monster,null);}
Icon drawn=monster==null?null:pictures.get(monster);
return drawn!=null?drawn:listed?PLACEHOLDER:null;}

/** The target's Defence in small text, in the place and colour of Best Gear Setup's line over its result. */
/** A stored pick cannot be read from the bank snapshot. */
static String het(Account a){int level=a.modifiers.getMiningLevel();
var ids=a.owned.ids;
return "Het, Mining "+level+". "+tip(level>=99?"het99":level>=85?"het85":level>=82?"het82":"het")+tip(ids.contains(11920)||ids.contains(23680)||ids.contains(13243)?"dragonPick":ids.contains(1275)?"runePick":"checkPick");}

private void defence(JPanel into,EngineAccess engine){var label=small(html("Defence: <b>"+engine.monster.getDefenceLevel()+"</b>"+(account!=null&&!account.levelsKnown?tip("levels"):""),WIDTH),Theme.color("muted"));
label.setName("defence");
ownColours(label);
into.add(clear(label));
into.add(spacer(4));}

/** The card in a plan's place before there is one: what the plan will show. */
private JPanel unplanned(){var card=framed(null,8,8,Theme.color("cardRim"));
clearColumn(card);
card.setName("unplanned");
var picture=new JLabel(new ImageIcon(FightsPanel.icon(2,Theme.color("accent"))));
var title=new JLabel();
title.setFont(FontManager.getRunescapeBoldFont());
title.setForeground(Color.WHITE);
var text=small("",MUTED);
waiting.add(new JLabel[]{title,text});
awaited();
for(JLabel line:new JLabel[]{picture,title,text}){var row=centred(line);
 row.setBorder(new EmptyBorder(line==picture?0:3,0,0,0));
 card.add(row);}
return clear(card);}

/** Two controls side by side, each under its caption. */
private static JPanel pair(JComponent first,JComponent second){var pair=clearPanel(new GridLayout(1,2,4,0));
pair.setAlignmentX(LEFT_ALIGNMENT);
pair.add(first);
pair.add(second);
return pair;}

/** The first page: the plan's time and switch slots, the gear to wear going in as a result, and what to carry. */
private void goingIn(JPanel into,FightChoices choices){boolean raid=fight.isRaid();
if(!raid){
	var fightMax=maxCombo("fightMax",choices.defaults(config.maxSwitches()),choices.boss);
	fightMax.addActionListener(e->choose(c->c.withBoss(picked(fightMax)),true));
	var max=captioned("Max switches",fightMax,"Max switches for this fight"+tip("max"));
	into.add(pair(max,captioned("Switch slots",spinner("switchSlots",0,27,config.switchSlots(),v->actions.save("switchSlots",String.valueOf(v))),tip("slots"))));
}
if(hosted&&!raid&&fight.isPartySized()){into.add(captioned("Party size",spinner("partySize",1,100,config.partySize(),v->actions.save("partySize",String.valueOf(v))),tip("players")));}
// A boss fought only on a task always has the task bonus; hosted, Best Gear Setup's Slayer task setting decides.
if(!raid&&!fight.task&&!hosted)into.add(tick("onTask","On a Slayer task",config.onTask(),tip("task"),on->actions.save("onTask",on.toString())));
if(fight.wilderness&&!hosted){into.add(captioned("Wilderness items risked",spinner("wildernessItems",0,28,config.wildernessItems(),v->actions.save("wildernessItems",String.valueOf(v))),tip("risk")));}
if(result!=null){
 var notes=equipment(into,choices);
 details(notes,result);}
if(fight.is("tob")){
	if(hosted||result!=null)into.add(heading("Raid plan"));
	options(into,choices,"theatre");
	var role=combo("tobRole",FightChoices.ROLES,choices.role);
	role.setFocusable(true);
	role.addItemListener(e->{if(e.getStateChange()==java.awt.event.ItemEvent.SELECTED)choose(c->c.preset((String)e.getItem()),true);});
	into.add(captioned("Team role",role,tip("role")));
}
if(result==null){into.add(unplanned());
 details(into,null);}}

/** Draw the kit first. Return the container for further details. */
private JPanel equipment(JPanel into,FightChoices choices){boolean raid=fight.isRaid();
var worn=result.initial;
if(worn==null||view==null)return into;
var plan=pack(choices,!hosted||actions.bankSections());
Row against=plan.against;
if(against==null)return into;
long unreachable=unreachable(result);
if(!raid&&unreachable==0)addDuration(into);
information.add("Combat: "+combatTime(result)+(unreachable>0?", leaving out "+unreachable+" target"+(unreachable>1?"s":"")+" nothing damages":""));
var mode=account.mode;
information.add(Fights.tip("assumptions",mode,fight.task||job.onTask?"; on a Slayer task":"",!job.unlockedPrayers?"allow without unlocks"
 :account.lockedPrayers.isEmpty()?"allow":"and unlocks allow",mode.isHeldOnly()?" you have":""));
information.add("Switch slots: "+result.getSlots()+" of "+result.slotLimit);
information.add("Figures against "+against.label+".");
var engine=against.engine();
if(!raid)defence(into,engine);
var prepots=plan.prepots;
into.add(left(new FightResult(RaidKit.results(against.searched,Collections.singletonMap(EngineAccess.tabType(worn),Collections.singletonList(FightResult.worn(engine,worn))),account,prepots),
view,items,sprites,skills,null,(type,id)->{},FightResult.gear(result),"Plan: "+combatTime(result),FightResult.overheads(result,account))));
if(raid)carried(into);
var before=new LinkedHashMap<Integer,String>();
prepots.forEach(p->before.put(p.getId(),Game.titleCase(p.getName())));
potionRow(into,"Pre pot",before);
potionRow(into,"Bring in",plan.bring);
var spells=FightResult.spells(result);
var summons=FightResult.summons(result);
if(!spells.isEmpty()||!summons.isEmpty()){if(spellbook!=null)into.add(note(Game.titleCase(spellbook)+" spellbook"));
 var strip=iconRow(into,"Spells");
 summons.forEach((name,type)->strip.add(spellCell("plannedThrall",name,type==Thrall.Type.GHOSTLY?SpriteID.MagicNecroOn.RESURRECT_LESSER_GHOST
 :type==Thrall.Type.SKELETAL?SpriteID.MagicNecroOn.RESURRECT_SUPERIOR_SKELETON:SpriteID.MagicNecroOn.RESURRECT_GREATER_ZOMBIE,spellMenu("Turn off thralls",()->actions.set("thrall","false"),"arceuus"))));
 spells.forEach((spell,targets)->strip.add(spellCell("plannedSpell",spell+": "+String.join(", ",targets),Runes.sprite(spell.getName()),spellMenu("Exclude "+spell,()->view.setSpellRule(spell.getLowerName(),SpellRule.BLOCK),spell.getSpellbook()))));}
Gear quiver=result.quiverAmmo();
if(quiver!=null)into.add(note("In quiver: "+Game.titleCase(quiver.getName())));
if(!raid)carried(into);
else{
 var panel=new JPanel();
 clearColumn(panel);
 panel.setAlignmentX(LEFT_ALIGNMENT);
 fold(into,"Plan details",panel,planOpen,on->planOpen=on);
 into=panel;
 into.add(note("Party size: "+job.party));
 defence(into,engine);}
if(!purchases.isEmpty()){
 rankings=text(String.join("\n",purchases),MUTED);
 into.add(left(rankings));}
for(var tip:result.tips)into.add(note(tip));
if(!result.supplies.isEmpty()){into.add(note(result.supplies.stream().map(s->s.getCount()+" x "+s.getName()).collect(Collectors.joining(", "))));
 if(fight.is("cox")&&!result.utilityRunes.isEmpty())into.add(note(tip("barrage")));
 if(result.groups.stream().anyMatch(r->r.group.label.equals("Muttadiles"))&&choices.mutt(fight)==0)into.add(note(tip("chop")));}

var prayer=RaidPrayer.forPlan(result);
if(prayer!=null){var amount=recovery.isEmpty()?tip("points"):Supplies.summary(recovery);
 if(!recovery.isEmpty()){long bottles=plan.inventory.stream().filter(cell->!cell.isEmpty()&&cell.get(0)==FightResult.RESTORE).count();
  long missing=recovery.get(0).getCount()-bottles;
  if(missing>0)amount+=Fights.tip("moreSpace",missing,missing==1?"":"s");}
 var label=text("Prayer to "+prayer.getStop()+": "+amount,Color.WHITE);
 label.setName("raidPrayer");
 into.add(left(label));
 if(prayer==RaidPrayer.TOA){into.add(note(FightResult.spirit(result,plan.inventory,recovery)));
  if(choices.includes(fight,"Akkha"))into.add(note(het(account)));
  into.add(note(tip("puzzles")));}}
if(result.getRole()!=null)into.add(note(result.getRole().summary));
return into;}

private void carried(JPanel into){var carried=result.carried;
if(!carried.isEmpty()){var heading=heading("Carried");
 var used=small(result.getSlots()+" of "+result.slotLimit+" slots",MUTED);
 used.setName("carriedSlots");
 used.setToolTipText(tip("carried"));
 used.setBorder(new EmptyBorder(8,4,2,0));
 heading.add(used,BorderLayout.EAST);
 into.add(heading);
 if(!result.savings.isEmpty())information.add("Switch savings can overlap.");
 var strip=iconStrip("carried");
 for(var item:carried){
  // Best Gear Setup's item options, as on the equipment grid: there is no slot to lock.
  String value=result.savings.get(item.getId());
  String name=Game.titleCase(item.getName());
  if(value!=null)information.add(name+" - "+value);
  var cell=icon(item.getId(),Fights.tip("gearMenu",name,value==null?"":"<br>"+value));
  cell.setComponentPopupMenu(ItemMenus.create(item,null,false,view));
  strip.add(cell);}
 for(int i=carried.size();i%COLUMNS!=0;i++)strip.add(new JLabel());
 var wrap=clear(strip);
 wrap.setBorder(new EmptyBorder(1,0,3,0));
 into.add(wrap);}}

private void potionRow(JPanel into,String title,Map<Integer,String>potions){if(potions.isEmpty())return;
var strip=iconRow(into,title);
potions.forEach((id,name)->{var icon=icon(id,title+": "+name);
 // Restores and brews are chosen from ownership, without an exclusion setting.
 if(result.supplies.stream().noneMatch(s->s.getIds().contains(id))&&id!=ItemID._4DOSEPRAYERRESTORE&&id!=ItemID._4DOSE2RESTORE&&id!=ItemID.SANFEW_SALVE_4_DOSE&&id!=ItemID._4DOSEPOTIONOFSARADOMIN){icon.setComponentPopupMenu(ItemMenus.of("Exclude "+name,()->view.setExcluded(id,true)));}
 strip.add(icon);
});}

private static JPanel iconRow(JPanel into,String title){into.add(heading(title));
var strip=iconStrip(title);
into.add(clear(strip));
return strip;}

private static JPanel iconStrip(String name){var strip=new JPanel(new GridLayout(0,COLUMNS,0,0));
strip.setName(name);
strip.setBackground(Theme.color("rowFill"));
ownColours(strip);
return strip;}

/** A page of the pager: the going-in gear, a phase, or one target of a raid's room. */
@Value private static class Page{
/** The room, or {@link #ENTRY}. */
int group;
int target;
Fights.Target phase;
/** The target's place among all of the fight's, which its choices are saved by. */
int index;
String title;}

private Fights.Group group(int index){return fight.groups.get(index);}

private List<Page>pages(FightChoices choices){var all=new ArrayList<Page>();
if(job!=null&&job.party==1)choices=choices.option(Toa.PARTNER,false);
if(fight.layout.isEditable())all.add(new Page(LAYOUT,0,null,-1,"Layout"));
all.add(new Page(ENTRY,0,null,-1,"Going in"));
int[] offsets=new int[fight.groups.size()];
for(int g=1;g<offsets.length;g++)offsets[g]=offsets[g-1]+group(g-1).targets.size();
for(int g:choices.order(fight)){var group=group(g);
 var targets=group.targets;
 boolean skipped=fight.isRaid()&&choices.excluded.contains(g);
 if(skipped&&!ticked(g)||choices.cox("Rope")==1&&group.label.equals("Tightrope"))continue;
 // A skipped room is one page, whatever it holds.
 for(int i=0;i<(skipped?1:targets.size());i++){if(!skipped&&choices.omit(targets.get(i)))continue;
  String label=targets.get(i).label;
  all.add(new Page(g,i,targets.get(i),offsets[g]+i,!fight.isRaid()?label:skipped||label.equals(group.label)?group.label:group.label+" · "+label));}}
return all;}

/** Whether a room is left out and put back with the tick on its own page; the others on the Layout page, with no page while left out. */
private boolean ticked(int group){return!fight.layout.removable&&fight.layout.pick(group)==null;}

/**
 * A raid's Layout page: its rooms in the order they are met, each dragged to its place where the raid lets rooms
 * be rearranged, with a cross where it lets them be left out, or a choice where one of several is fought.
 */
private void layout(JPanel into,FightChoices choices){var layout=fight.layout;
var order=choices.order(fight);
var out=choices.excluded;
boolean paths=fight.is("toa");
IntPredicate shown=g->ticked(g)||!out.contains(g);
boolean auto=choices().automatic(fight);
if(hosted)into.add(heading("Raid plan"));
if(FightChoices.supportsAuto(fight)){into.add(tick("autoLayout","Auto route",auto,tip("compare"),on->choose(c->on?c.defaultLayout(fight):choices.withManual(true),true)));}
boolean cm=challenge();
if(fight.is("cox")){
	into.add(tick("challengeMode","Challenge Mode",cm,tip("challenge"),actions::challengeMode));
	options(into,choices,"chambers");
}else if(paths)tombs(into,choices);
else if(fight.is("tfa")){
	options(into,choices,"archive");
	into.add(tick("dagonCaster","Dagon'hai caster",choices.dagonCaster,tip("dagon"),on->choose(c->c.withDagonCaster(on),true)));
	into.add(tick("xarthFreezer","Xarth freezer",choices.xarthFreezer,tip("xarth"),on->choose(c->c.withXarthFreezer(on),true)));
	into.add(tick("crystals","Ocellus void bombs",choices.crystals,tip("bombs"),on->choose(c->c.withCrystals(on),true)));
}
into.add(heading("Route"));
into.add(note(cm?tip("fixed"):auto?(result==null||!job.choices.in(fight).automatic(fight)?tip("fastest"):"Estimated combat time: "+combatTime(result)+".")+(paths?tip("dragAuto"):tip("manualBoss")):paths?tip("drag"):layout.removable?tip("scout"):tip("pairs")));
if(paths)into.add(note(choices.toa.contains(Toa.WALK)?tip("paths"):tip("startingLevel")));
into.add(spacer(4));
if(!cm&&layout.removable)roomPicker(into,choices,order);
var rows=new Rows(fight,laidOut!=null&&laidOut.fight==fight?laidOut.at:Map.of());
laidOut=rows;
rows.setName("layoutRows");
rows.setAlignmentX(LEFT_ALIGNMENT);
int place=0;
var widest=small(order.size()<10?"0.":"00.",Color.WHITE);
int numbers=widest.getPreferredSize().width+(layout.ordered?9:0);
for(int g:order){var unit=layout.unit(g);
 var pick=layout.pick(g);
 // Rooms that move together are one row, at the first of them.
 if(unit.get(0)!=g||!shown.test(g))continue;
 place++;
 var row=new Tile();
 row.setName("layoutRow"+g);
 var number=small(place+".",Theme.color("muted"));
 boolean moves=!cm&&layout.ordered&&!layout.fixed.contains(g);
 if(layout.ordered)number.setIcon(new Grip(moves));
 // The icons start in line, whatever the rows have for numbers.
 number.setPreferredSize(new Dimension(numbers,number.getPreferredSize().height));
 row.add(number,BorderLayout.WEST);
 if(pick!=null){var names=new ArrayList<String>();
  pick.forEach(room->names.add(group(room).label));
  var picked=combo("pick"+pick.get(0),names,group(g).label);
  var icon=new JLabel();
  roomIcon(icon,group(g));
  var choice=new JPanel(new BorderLayout(4,0));
  choice.setOpaque(false);
  choice.add(icon,BorderLayout.WEST);
  choice.add(picked);
  picked.addActionListener(e->{int in=pick.get(max(0,picked.getSelectedIndex()));
   choose(c->{var next=choices.withManual(true);
    for(int room:pick)next=next.withIncluded(room,room==in);
    return next;
   },true);});
  row.add(choice);
  rows.add(row,g,false);
  continue;}
 var names=new StringJoiner(" · ");
 unit.forEach(room->names.add(group(room).label));
 var name=small(names.toString(),Color.WHITE);
 name.setName("layoutName"+g);
 // A path's row has its boss's icon, the puzzle having none.
 unit.stream().map(this::group).filter(room->room.icon>0||room.sprite>0).findFirst().ifPresent(room->roomIcon(name,room));
 name.setMinimumSize(new Dimension(0,0));
 if(paths&&moves){int position=layout.place(order,g,out);
  int low=FightSearch.pathLevel(pathLevel(),position==3&&choices.toa.contains(Toa.WALK)?1:0);
  int high=choices.toa.contains(Toa.WALK)?FightSearch.pathLevel(pathLevel(),position):low;
  name.setText(names+(position<0?" (skipped)":" (level "+low+(high>low?"-"+high:"")+")"));}
 row.add(name);
 if(moves){var drag=drag(rows,row,g,order);
  for(JComponent part:Arrays.asList(row,number,name)){part.setToolTipText("Drag to move "+names);
   part.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
   part.addMouseListener(drag);
   part.addMouseMotionListener(drag);}}
 if(!cm&&layout.removable&&!layout.fixed.contains(g)){
  // Quiet until pointed at: a row of bright buttons would outweigh the rooms' names.
  var remove=new JButton(new Chevron(Chevron.CLOSE,null));
  remove.setName("remove"+g);
  ghost(remove);
  remove.setMargin(new Insets(3,5,3,5));
  remove.setFocusable(false);
  remove.setToolTipText("Leave "+names+" out of the raid");
  remove.addActionListener(e->choose(c->c.withIncluded(g,false),true));
  row.add(remove,BorderLayout.EAST);}
 rows.add(row,g,moves);}
rows.at.keySet().retainAll(rows.rooms);
into.add(rows);
if(!auto&&!layout.removable&&!choices.route.isEmpty()){into.add(spacer(4));
 into.add(left(layoutAction("layoutReset","Reset layout",tip("restoreOrder"),c->c.withOrder(List.of()),false)));}}

private void options(JPanel into,FightChoices choices,String section){for(var option:Fights.HELP.getAsJsonArray(section)){var parts=option.getAsJsonArray();
 var key=parts.get(0).getAsString();
 String label=parts.get(1).getAsString(),tip=parts.get(2).getAsString();
 if(parts.size()<=3){into.add(captioned(label,spinner(key,0,99,choices.cox(key),v->choose(c->c.cox(key,v),false)),tip));
  continue;}
 var values=new ArrayList<String>();
 for(int i=3;i<parts.size();i++)values.add(parts.get(i).getAsString());
 var box=combo(key,values,values.get(min(values.size()-1,choices.cox(key))));
 box.setFocusable(true);
 box.addActionListener(e->choose(c->c.cox(key,box.getSelectedIndex()),true));
 into.add(captioned(label,box,tip));}}

private void tombs(JPanel into,FightChoices choices){
	for(var option:List.of(Toa.SAFE,Toa.ADRENALINE,Toa.BUTTERFLY))toaOption(into,choices,option);
	var heals=List.of("None","Wardens","Akkha + Wardens");
	var keris=combo("keris",heals,heals.get(choices.toa.contains(Toa.EXTRA)?2:choices.toa.contains(Toa.HEAL)?1:0));
	keris.setFocusable(true);
	keris.addActionListener(e->choose(c->c.option(Toa.HEAL,keris.getSelectedIndex()>0).option(Toa.EXTRA,keris.getSelectedIndex()==2),true));
	into.add(captioned("Sun keris heals",keris,"Reserve the keris, special energy and 50 Prayer per heal."));

	long count=choices.toa.stream().filter(Toa.INVOCATIONS::contains).count();
	var list=new JPanel();
	clearColumn(list);
	for(var option:Toa.INVOCATIONS)toaOption(list,choices,option);
	var toggle=fold(into,"Invocations ("+count+")",list,invocationsOpen,on->invocationsOpen=on);
	toggle.setName("invocations");
	toggle.setToolTipText("Set the total raid level separately in raid settings.");
}

private JButton fold(JPanel into,String title,JPanel list,boolean open,Consumer<Boolean>changed){
	var toggle=new JButton(title,Chevron.fold(open));
	ghost(toggle);
	list.setVisible(open);
	toggle.addActionListener(e->{
		boolean show=!list.isVisible();
		changed.accept(show);
		toggle.setIcon(Chevron.fold(show));
		list.setVisible(show);
		revalidate();
		repaint();
	});
	into.add(left(toggle));
	into.add(list);
	return toggle;
}

private void toaOption(JPanel into,FightChoices choices,Toa option){
	var label=Fights.HELP.getAsJsonObject("toa").getAsJsonArray(option.name());
	into.add(tick("toa"+option,label.get(0).getAsString(),choices.toa.contains(option),
		label.get(1).getAsString(),on->choose(c->c.option(option,on),true)));
}

/** Keep buttons in catalog order so the next room stays put as the route grows. */
private void roomPicker(JPanel into,FightChoices choices,List<Integer>order){var layout=fight.layout;
var route=new ArrayList<>(order);
route.removeAll(choices.excluded);
var clear=layoutAction("layoutClear","Clear rooms","Keep only Great Olm",c->allRooms(c,false),true);
clear.setEnabled(route.size()>layout.fixed.size());
var reset=layoutAction("layoutReset","Reset layout",tip("restoreRooms"),c->allRooms(c,true),true);
reset.setEnabled(!choices.route.isEmpty()||!choices.excluded.isEmpty());
into.add(left(pair(clear,reset)));
into.add(spacer(8));
var grid=clearPanel(new GridLayout(0,2,4,3));
for(int g=0;g<order.size();g++){if(layout.fixed.contains(g))continue;
 int room=g;
 var name=group(g).label;
 int position=route.indexOf(g)+1;
 var button=layoutAction("roomPick"+g,(position==0?"+ ":position+". ")+name,position==0?"Add "+name+" before Great Olm":"Remove "+name,c->c.excluded.contains(room)?c.withIncluded(room,true).withOrder(layout.before(c.order(fight),room,-1)):c.withIncluded(room,false),false);
 button.setHorizontalAlignment(SwingConstants.LEFT);
 grid.add(button);}
into.add(left(grid));
into.add(spacer(6));}

private FightChoices allRooms(FightChoices choices,boolean include){var next=choices.withOrder(List.of());
for(int g=0;g<fight.groups.size();g++)next=next.withIncluded(g,include||fight.layout.fixed.contains(g));
return next;}

private JButton layoutAction(String key,String text,String tip,UnaryOperator<FightChoices>change,boolean primary){var button=new JButton(text);
if(primary){primary(button);
}else{secondary(button);}
button.setMargin(new Insets(2,3,2,3));
button.setName(key);
button.setToolTipText(tip);
button.addActionListener(e->choose(change,true));
return button;}

private static final Icon PORTRAIT=new ImageIcon(new BufferedImage(18,18,BufferedImage.TYPE_INT_ARGB));

/** The Archive uses the boss portraits from its stats book. Its pet variants share a placeholder item model. */
private void roomIcon(JLabel label,Fights.Group room){if(room.sprite>0){var portrait=sprites.get(room.sprite,()->roomIcon(label,room));
 label.setIcon(portrait==null?PORTRAIT:new ImageIcon(ImageUtil.resizeImage(portrait,18,18)));
 return;}
if(room.icon<=0)return;
var image=items.getImage(room.icon);
Runnable show=()->label.setIcon(new ImageIcon(ImageUtil.resizeImage(image,18,16)));
image.onLoaded(show);
show.run();}

/** The first path's level: Best Gear Setup's setting where it shows the plan, else this plugin's. */
private int pathLevel(){var theirs=hosted?actions.setting("toaPathLevel"):null;
try{return theirs==null?config.pathLevel():Integer.parseInt(theirs.trim());
}catch(NumberFormatException e){return 0;}}

/**
 * Drags a Layout row: it follows the pointer while the others make room where it would be dropped, and letting go
 * moves its room there.
 */
private MouseAdapter drag(Rows rows,Tile row,int group,List<Integer>order){return new MouseAdapter(){public void mouseEntered(MouseEvent e){row.light(true);}

 public void mouseExited(MouseEvent e){row.light(false);}

 public void mousePressed(MouseEvent e){rows.grab=SwingUtilities.convertPoint(e.getComponent(),e.getPoint(),row).y;}

 public void mouseDragged(MouseEvent e){rows.drag(row,SwingUtilities.convertPoint(e.getComponent(),e.getPoint(),rows).y);}

 public void mouseReleased(MouseEvent e){int slot=rows.drop();
  if(slot>=0){var next=fight.layout.before(order,group,slot<rows.groups.size()?rows.groups.get(slot):-1);
   if(!next.equals(order))choose(c->c.withOrder(next).withManual(FightChoices.supportsAuto(fight)),true);}}
};}

/** A Layout row: a rounded tile, lit under the pointer where it can be dragged and outlined while it is. */
private static final class Tile extends JPanel{
private boolean lit;
private boolean lifted;

Tile(){super(new BorderLayout(4,0));
 setOpaque(false);
 setBorder(new EmptyBorder(3,6,3,3));}

void light(boolean on){lit=on;
 repaint();}

protected void paintComponent(Graphics g){var smooth=Controls.smooth(g);
 smooth.setColor(lifted||lit?ColorScheme.DARKER_GRAY_HOVER_COLOR:ColorScheme.DARKER_GRAY_COLOR);
 smooth.fillRoundRect(0,0,getWidth(),getHeight(),8,8);
 if(lifted){smooth.setColor(Theme.color("accent"));
  smooth.drawRoundRect(0,0,getWidth()-1,getHeight()-1,8,8);}
 smooth.dispose();}}

/**
 * The Layout page's rows, one under another. A row slides to its place from wherever it last was, so the rows
 * part around one being dragged and close up after one that left.
 */
private static final class Rows extends JPanel{
static final int GAP=3;
final transient Fights.Fight fight;
final List<Tile>tiles=new ArrayList<>();
/** Each row's room. */
final List<Integer>rooms=new ArrayList<>();
/** Each row's room where it may move, else -1. */
final List<Integer>groups=new ArrayList<>();
/** How far down each room's row is drawn. */
final Map<Integer,Double>at=new HashMap<>();
final javax.swing.Timer slide=new javax.swing.Timer(15,e->step());
/** The row being dragged, or -1. */
int moving=-1;
/** The row a dragged one would be dropped before, the row count for after the last, or -1 when none is dragged. */
int slot=-1;
/** How far down the dragged row is held, and how far down it the pointer took hold. */
int hold;
int grab=-1;

Rows(Fights.Fight fight,Map<Integer,Double>from){super(null);
 this.fight=fight;
 at.putAll(from);
 setOpaque(false);}

void add(Tile tile,int room,boolean moves){tiles.add(tile);
 rooms.add(room);
 groups.add(moves?room:-1);
 add(tile);}

/** The height of a row: the tallest's, all being as tall. */
private int tile(){int tall=24;
 for(Tile tile:tiles)tall=max(tall,tile.getPreferredSize().height);
 return tall;}

public Dimension getPreferredSize(){int wide=0;
 for(Tile tile:tiles)wide=max(wide,tile.getPreferredSize().width);
 return new Dimension(wide,max(0,tiles.size()*(tile()+GAP)-GAP));}

public Dimension getMinimumSize(){return new Dimension(0,getPreferredSize().height);}

public Dimension getMaximumSize(){return new Dimension(Integer.MAX_VALUE,getPreferredSize().height);}

/** Where a row belongs: its place, or the one the dragged row's drop would leave it. */
private int place(int row,int height){int place=row;
 if(moving>=0&&slot>=0&&row!=moving){int rest=row>moving?row-1:row;
  place=rest<(slot>moving?slot-1:slot)?rest:rest+1;}
 return place*(height+GAP);}

/** Puts each row where it is drawn; off screen, or with nothing to slide from, that is where it belongs. */
public void doLayout(){boolean settled=true;
 int height=tile();
 for(int row=0;row<tiles.size();row++){double to=row==moving?hold:place(row,height);
  double y=isShowing()&&row!=moving?at.getOrDefault(rooms.get(row),to):to;
  at.put(rooms.get(row),y);
  settled&=y==to;
  tiles.get(row).setBounds(0,(int)Math.round(y),getWidth(),height);}
 if(settled){slide.stop();
 }else if(!slide.isRunning()){slide.start();}}

/** Moves each row some of the way to where it belongs. */
private void step(){int height=tile();
 for(int row=0;row<tiles.size();row++){double to=place(row,height);
  double y=at.getOrDefault(rooms.get(row),to);
  at.put(rooms.get(row),Math.abs(to-y)<1?to:y+(to-y)*0.3);}
 doLayout();
 repaint();}

/** Holds a row under the pointer, the others making room at the slot nearest. */
void drag(Tile tile,int y){moving=tiles.indexOf(tile);
 tile.lifted=true;
 setComponentZOrder(tile,0);
 int height=tile();
 slot=slot(y,height);
 hold=max(0,min(getHeight()-height,y-(grab<0?height/2:grab)));
 doLayout();
 repaint();}

/** Lets the dragged row go, to slide to its place from where it was held; the slot it was over, or -1. */
int drop(){int over=slot;
 if(moving>=0)tiles.get(moving).lifted=false;
 moving=-1;
 slot=-1;
 grab=-1;
 doLayout();
 repaint();
 return over;}

/** The slot nearest a height, among the rows that may move. */
private int slot(int y,int height){int at=0;
 for(int row=0;row<tiles.size();row++)at+=y>row*(height+GAP)+height/2?1:0;
 int first=0;
 while(first<groups.size()&&groups.get(first)<0)first++;
 int last=groups.size();
 while(last>first&&groups.get(last-1)<0)last--;
 return max(first,min(last,at));}}

/** The dots a Layout row is dragged by; blank, to keep the rows in line, on a row that stays where it is. */
@RequiredArgsConstructor private static final class Grip implements Icon{
private final boolean shown;

public void paintIcon(Component c,Graphics g,int x,int y){g.setColor(Theme.color("muted"));
 for(int dot=0;shown&&dot<6;dot++)g.fillRect(x+dot%2*3,y+dot/2*3,2,2);}

public int getIconWidth(){return 5;}

public int getIconHeight(){return 8;}}

/** The plan of a page's room: the fight's, or in a raid its room's; null before a plan. */
private Result planned(int g){var group=group(g);
return!fight.isRaid()?result:result==null?null:result.groups.stream().filter(r->group.equals(r.group)).findFirst().orElse(null);}

private boolean skipped(Page page,FightChoices choices){return fight.isRaid()&&(choices.excluded.contains(page.group)||choices.skipped.contains(page.index));}

/** A page's target as planned, or null before a plan and for a room or wave left out. */
private Row row(Page page,FightChoices choices){boolean raid=fight.isRaid();
var planned=page.group<0||skipped(page,choices)?null:planned(page.group);
// Nylocas pages stay available to re-enable a wave. The plan contains only selected rows.
if(planned!=null&&raid&&planned.rows.size()!=group(page.group).targets.size())return planned.rows.stream().filter(r->r.label.equals(page.phase.label)).findFirst().orElse(null);
int index=raid?page.target:page.index;
return planned==null||index>=planned.rows.size()?null:planned.rows.get(index);}

/**
 * A phase's or raid target's page: its Max switches, then Best Gear Setup's result view of it, whose style tabs
 * pick the style it is planned with.
 */
private void target(JPanel into,Page page,FightChoices choices,int fallback,Account local){var group=group(page.group);
var target=page.phase;
boolean raid=fight.isRaid();
boolean included=!raid||!choices.excluded.contains(page.group);
var planned=included?planned(page.group):null;
Row row=local==null?row(page,choices):current;
int index=page.index;
int inherited=fallback;
boolean maiden=Maiden.TARGET.equals(target.monster);
var checks=new ArrayList<JPanel>();
JPanel roomRow=null;
if(raid){int g=page.group;
 boolean wave=target.label.endsWith(" waves");
 var inRow=tick("include"+g,wave?"Include room":"In the plan",included,"Plan "+group.label+tip("leave"),on->choose(c->c.withIncluded(g,on),true));
 inRow.getComponent(0).setVisible(ticked(g));
 if(ticked(g)){checks.add(inRow);
 }else{into.add(inRow);}
 if(included&&wave)checks.add(tick("wave"+index,target.label,!choices.skipped.contains(index),tip("wave"),on->choose(c->c.withWave(index,on),true)));
 var own=choices.groupMax.get(g);
 var roomMax=maxCombo("roomMax"+g,fallback,own);
 roomMax.addActionListener(e->choose(c->c.withGroupMax(g,picked(roomMax)),true));
 roomRow=captioned("Room max",roomMax,"Max switches for "+group.label+"; Default is the raid's");
 inherited=own!=null?own:fallback;}
boolean prevent=choices.noMelee.contains(index);
if(included&&target.canPreventMelee()){checks.add(tick("preventMelee"+index,"Prevent melee",prevent,tip("exclude")+target.label,on->choose(c->c.withPreventMelee(index,on),true)));}
for(int i=0;i<checks.size();i++){var check=checks.get(i);
 // Allow long labels the full row in the 196 px hosted panel.
 if(i+1<checks.size()&&check.getPreferredSize().width<=96&&checks.get(i+1).getPreferredSize().width<=96)check=pair(check,checks.get(++i));
 into.add(check);}
if(!included){into.add(note(group.label+tip("omitted")));
 return;}
if(choices.skipped.contains(index)){into.add(note(target.label+tip("skipped")));
 return;}
var max=maxCombo("max"+index,inherited,choices.maxSwitches.get(index));
max.addActionListener(e->choose(c->c.withMaxSwitches(index,picked(max)),true));
var maxRow=captioned(raid?"Target max":"Max switches",max,tip("changes"));
into.add(roomRow!=null?pair(roomRow,maxRow):maxRow);
into.add(spacer(4));
boolean freezing=choices.freeze&&maiden;
if(row!=null&&row.stats!=null&&target.label.equals("Boulders")){int hp=row.engine().getTargetHitpoints();
 int hit=row.stats.maxHit;
 into.add(note("Max hit "+hit+" vs "+hp+" HP. "+(hit>=hp?"One hit.":"Needs "+(hp-hit)+" more to one-hit.")));}
if(freezing&&row!=null)into.add(note(Maiden.summary(row)));
if(maiden&&row!=null&&row.stats!=null&&job!=null&&choices.stack(job.party)>1&&row.stats.getTargetsHit()==1)into.add(note(tip("single")));
if(row==null){if(result==null)into.add(unplanned());
 return;}
var forced=choices.styles.get(index);
boolean damaged=Double.isFinite(row.seconds)&&row.searched!=null&&view!=null;
if(local!=null&&!damaged)into.add(note(tip("unavailable")));
if(damaged){
 // In a raid the room's gear is changed into too; in a fight these are the phase's switches.
 var switched=row.switchedIn;
 if(raid&&!freezing&&result.initial!=null){switched=row.changedFrom(result.initial);
  switched.remove(result.quiverAmmo());}
 var names=switched.stream().map(item->Game.titleCase(item.getName())).collect(Collectors.joining(", "));
 var engine=row.engine();
 var from=freezing?"Maiden":"going in";
 information.add(switched.isEmpty()?"As worn "+(freezing?"at Maiden.":"going in."):(raid?switched.size()+" changed from "+from+": ":switched.size()+" of "+row.maxSwitches+" switches: ")+names+".");
 defence(into,engine);}
if(forced!=null){
 // As Best Gear Setup's row over a swap that is tried on, with its way back.
 var picked=darkPanel(new BorderLayout(6,0));
 picked.setAlignmentX(LEFT_ALIGNMENT);
 var what=small((choices.weapons.containsKey(index)?"Setup picked: ":"Style picked: ")+Game.titleCase(forced.name().toLowerCase(Locale.ROOT)),Theme.color("accent"));
 ownColours(what);
 var auto=small("Auto",Color.WHITE);
 auto.setName("auto"+index);
 auto.setToolTipText(tip("auto"));
 onClick(auto,()->choose(c->c.withStyle(index,null),true));
 picked.add(what);
 picked.add(auto,BorderLayout.EAST);
 into.add(picked);
 into.add(spacer(4));}
if(damaged){int place=local==null?planned.rows.indexOf(row):-1;
 var specs=planned.specs.stream().filter(use->use.row==place).collect(Collectors.toList());
 if(specs.size()>1||!specs.isEmpty()&&group.label.equals("Sotetseg"))into.add(note(specs.stream().map(s->s.uses+" x "+s.special+(s.energy==null?"":" ("+s.energy+"%)")).collect(Collectors.joining(", then "))));
 // The view shows the tab that was clicked itself; the plan made with it then shows in its place.
 var display=view;
 if(local!=null){display=new BestGearSetupPlugin(job.data,actions);
  display.setAccount(local);
  display.setRaid(true);}
 into.add(left(new FightResult(RaidKit.results(row.searched,FightResult.setups(row,prevent?target.withoutMelee():target,specs.isEmpty()?null:specs.get(0),local==null?spellbook:activeBook),local==null?account:local,null),display,items,sprites,skills,row.tab,
 (type,id)->choose(c->id==null?c.withStyle(index,type):c.withWeapon(index,type,id),false),local==null?FightResult.gear(result):FightPlan.items(row.outfit),(local==null?"Planned phase: ":"In raid: ")+time(row.seconds),null)));}}

/**
 * Under a page's result, the Search details Best Gear Setup folds away: the special attacks planned, the energy
 * they are paid from, and the fight's own note.
 */
private void details(JPanel into,Result planned){var lines=new ArrayList<>(information);
if(planned!=null){for(var spec:planned.specs){lines.add(Fights.tip(spec.drain?"drainSpec":"damageSpec",spec.uses,spec.special,planned.rows.get(spec.row).label));}
 if(fight.isRaid()&&planned.group!=null&&planned.group.label.equals("Ba-Ba"))lines.add(Math.round(planned.energy)+tip("start"));
 else if(!planned.specs.isEmpty()&&planned.energy<100)
 lines.add(Fights.tip(fight.is("cox")?"entryEnergy":"killEnergy",Math.round(planned.energy)));}
if(fight.note!=null)lines.add(fight.note);
if(lines.isEmpty())return;
if(fight.isRaid()&&planned==result&&!information.isEmpty()){
 for(var line:lines)into.add(note(line));
 return;}
var toggle=new JButton("Search details");
ghost(toggle);
toggle.setIcon(Chevron.fold(expanded));
toggle.setIconTextGap(6);
var notes=small(html(lines(lines),WIDTH),MUTED);
notes.setName("searchDetails");
var body=left(notes);
body.setVisible(expanded);
toggle.addActionListener(e->{expanded=!expanded;
 details.forEach(d->d.setVisible(expanded));
 buttons.forEach(t->t.setIcon(Chevron.fold(expanded)));
 revalidate();
 repaint();});
details.add(body);
buttons.add(toggle);
into.add(left(toggle));
into.add(body);}

/** An arrow of the pager, which stops at either end. */
private JButton arrow(String name,int direction,Page to){Icon chevron=new Chevron(direction,to!=null?"accent":"chevron");
var arrow=new JButton(new Icon(){public int getIconWidth(){return 18;}

 public int getIconHeight(){return 18;}

 public void paintIcon(Component c,Graphics g,int x,int y){var copy=(Graphics2D)g.create();
  copy.translate(x,y);
  copy.scale(18d/chevron.getIconWidth(),18d/chevron.getIconHeight());
  chevron.paintIcon(c,copy,0,0);
  copy.dispose();}});
arrow.setName(name);
secondary(arrow);
arrow.setMargin(new Insets(1,5,1,5));
arrow.setFocusable(false);
arrow.setEnabled(to!=null);
if(to!=null){arrow.setToolTipText(to.title);
 arrow.addActionListener(e->show(to.group,to.target));}
return arrow;}

/** Updates for the same NPC must not change a page the player picked manually. */
public boolean encounter(Map<String,Object>data){var id=data.get("npcId");
if(Boolean.TRUE.equals(data.get("refresh"))){if(Objects.equals(id,npc)&&observed>=0){drains=tracked(data);
  if(pages.get(at()).index==observed)recalculate();}
 return true;}
return follow((List<?>)data.get("monsters"),id,data);}

private static Specials tracked(Map<String,Object>data){if(!(data.get("drains")instanceof Map))return Specials.NONE;
var amounts=(Map<?,?>)data.get("drains");
ToIntFunction<String>n=key->{var v=amounts.get("spec"+key);
 int cap=key.endsWith("Damage")?2000:key.equals("Dwh")||key.equals("ElderMaul")?10:20;
 return v instanceof Integer?max(0,min(cap,(int)v)):0;};
return Specials.builder().elderMaul(n.applyAsInt("ElderMaul")).dragonWarhammer(n.applyAsInt("Dwh")).arclight(n.applyAsInt("Arclight")).emberlight(n.applyAsInt("Emberlight")).tonalztics(n.applyAsInt("Tonalztics"))
.bandosGodswordDamage(n.applyAsInt("BgsDamage")).seercullDamage(n.applyAsInt("SeercullDamage")).ayakDamage(n.applyAsInt("AyakDamage")).build();}

public boolean follow(List<?>monsters,Object id){return follow(monsters,id,Map.of());}

/** Prefer an exact NPC form, then the current matching page, then layout order. An omitted room stays omitted. */
private boolean follow(List<?>monsters,Object id,Map<String,Object>data){if(fight==null)return false;
// Unlisted raid adds can otherwise match an unrelated monster by name in the host.
if(id instanceof Integer&&fight.encounter(id.toString()).isEmpty())return true;
var targets=new HashSet<String>();
for(Object name:monsters){if(name instanceof String)targets.add(fight.encounter((String)name));}
Page current=pages.get(at());
Page match=null;
Set<Integer>skipped=fight.is("tob")?effective().skipped:Set.of();
for(Page page:pages){if(page.phase==null||page.phase.label.equals("Boulders")||skipped.contains(page.index)){continue;}
 if(id instanceof Integer&&page.phase.forms.contains(id)){match=current.phase!=null&&current.phase.forms.contains(id)?current:page;
  break;}
 if((match==null||page==current)&&targets.contains(page.phase.monster))match=page;}
if(match!=null){npc=id;
 var previous=observed==match.index?drains:Specials.NONE;
 observed=match.index;
 drains=tracked(data);
 if(match!=current){show(match.group,match.target);}
 else if(!previous.equals(drains))recalculate();
 return true;}
return targets.contains("")||targets.stream().anyMatch(name->Fights.of(name)==fight);}

/** The displayed outfit, including items also worn going in and loaded ammunition. */
public List<Integer>phaseGear(){if(result==null||pages.isEmpty()){return List.of();}
Page page=pages.get(at());
Row row=current!=null?current:row(page,effective());
Outfit outfit=page.group==ENTRY?result.initial:row==null||!Double.isFinite(row.seconds)?null:row.outfit;
var ids=new ArrayList<Integer>();
if(outfit!=null)FightPlan.items(outfit).forEach(item->ids.add(item.getId()));
return ids;}

/** Turn the pager to a room's target, or with -1 to the going-in gear. */
void show(int group,int target){following=false;
pageGroup=group;
pageTarget=target;
if(content==null||editing&&group!=LAYOUT){render();
}else{turn();
 revalidate();
 repaint();
 actions.redrawn();}
actions.publishLayout();}

private JPopupMenu spellMenu(String text,Runnable action,String book){var menu=ItemMenus.of(text,action);
if(book!=null&&FightSearch.SPELLBOOKS.contains(book.toLowerCase(Locale.ROOT)))ItemMenus.add(menu,"Exclude "+Game.titleCase(book)+" spellbook",()->view.excludeSpellbook(book.toLowerCase(Locale.ROOT)));
ItemMenus.add(menu,"Exclude all spellbooks",()->actions.set("excludedSpellbooks",String.join(",",FightSearch.SPELLBOOKS)));
return menu;}

private JLabel spellCell(String key,String description,int sprite,JPopupMenu menu){var icon=new JLabel("?",SwingConstants.CENTER);
icon.setName(key);
icon.setPreferredSize(new Dimension(36,32));
icon.setToolTipText(description+" (right-click for exclusions)");
icon.getAccessibleContext().setAccessibleName(description);
icon.setComponentPopupMenu(menu);
if(sprite>=0)spellIcon(icon,sprite);
return icon;}

private void spellIcon(JLabel icon,int sprite){Image image=sprites.get(sprite,()->spellIcon(icon,sprite));
if(image!=null){icon.setText(null);
 icon.setIcon(new ImageIcon(image));}}

private JLabel icon(int id,String tip){var icon=new JLabel();
icon.setPreferredSize(new Dimension(36,32));
icon.setHorizontalAlignment(SwingConstants.CENTER);
items.getImage(id).addTo(icon);
icon.setToolTipText(tip);
return icon;}

/**
 * Save a change to the fight's choices and plan again; {@code redraw} also shows what follows from it at once,
 * which a style tab does itself.
 */
private void choose(UnaryOperator<FightChoices>change,boolean redraw){
// Read afresh at each change, as other fights' choices are saved with these.
var all=FightChoices.parse(saved());
var saved=all.getOrDefault(fight.key,FightChoices.NONE).in(fight);
// Retire the old Chinner preset before saving a new Maiden pick.
all.put(fight.key,change.apply(fight.is("tob")?saved.raidPlan(fight):saved).in(fight));
actions.save("choices",FightChoices.format(all));
if(redraw){
 // Later, so the control that changed finishes its event before it is replaced.
 SwingUtilities.invokeLater(this::render);}
replan();}

/** A Max switches choice: the inherited value as the default, then 0 to 11. */
private static JComboBox<String>maxCombo(String name,int inherited,Integer chosen){var values=new ArrayList<String>();
values.add("Default ("+inherited+")");
for(int i=0;i<=11;i++)values.add(String.valueOf(i));
return combo(name,values,values.get(chosen==null?0:min(11,max(0,chosen))+1));}

private static Integer picked(JComboBox<String>combo){return combo.getSelectedIndex()<=0?null:combo.getSelectedIndex()-1;}

static String combatTime(Result plan){double seconds=plan.getTotalSeconds();
return seconds<=0?"no damage":(unreachable(plan)>0?"partial ":"")+time(seconds);}

/** Total extra seconds for this encounter, independent of gear search and energy regeneration. */
private void addDuration(JPanel into){var key="downtime_"+fight.key.replaceAll("[^a-z0-9]","_");
int extra="kalphite queen".equals(fight.key)?12:0;
var saved=actions.setting(key);
if(saved!=null&&saved.matches("[0-9]{1,4}"))extra=Integer.parseInt(saved);
double combat=result.getTotalSeconds();
var total=small("",Color.WHITE);
total.setName("durationEstimate");
IntConsumer update=seconds->total.setText("Combat "+time(combat)+(seconds==0?" only":"  /  Total "+time(combat+seconds)));
update.accept(extra);
into.add(inline("Downtime (sec)",spinner("downtime",0,9999,extra,seconds->{actions.save(key,String.valueOf(seconds));
 update.accept(seconds);
}),"Extra seconds per kill"+tip("delay")+("kalphite queen".equals(fight.key)?tip("transition"):" Default: 0.")));
into.add(left(total));}

static String time(double seconds){if(!Double.isFinite(seconds))return "no damage";
long whole=Math.round(seconds);
return seconds<59.95?String.format(Locale.ROOT,"%.1fs",seconds):whole/60+"m "+String.format(Locale.ROOT,"%02ds",whole%60);}}

package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.account.BoostAccess;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.google.gson.Gson;
import com.bestgearsetupfights.plan.FightPlanner.*;
import java.io.IOException;
import static java.lang.Math.min;
import static java.lang.Math.max;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.*;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.Value;
import net.runelite.api.gameval.ItemID;

/**
 * Plans fights on one background thread: searches each target with the engine, as Best Gear Setup searches a single
 * target (each result tab on its own), keeps the searches in memory and plans from them. Targets with the same stats
 * share one search, and a plan that only changes switch limits or style picks reuses them all. A newer plan cancels
 * the running one through a generation counter; nothing is interrupted.
 */
@lombok.extern.slf4j.Slf4j public class FightSearch{
public static final List<String>SPELLBOOKS=List.of("standard","ancient","arceuus");

@Value @Builder(toBuilder=true)public static class Job{
public Game data;
public Account account;
public Fights.Fight fight;
@Builder.Default public int party=1;
@Builder.Default public int switchSlots=FightPlanner.DEFAULT_SWITCH_SLOTS;
@Builder.Default public int maxSwitches=FightPlanner.DEFAULT_MAX_SWITCHES;
@Builder.Default public FightChoices choices=FightChoices.NONE;
/** Tombs of Amascut raid level, and Chambers of Xeric's Challenge Mode. */
int raidLevel;
boolean challengeMode;
public boolean looseRunes;

/** On a Slayer task, for fights that aren't fought only on one. */
public boolean onTask;
/** The spellbooks beyond the standard one, and whether the prayers a quest or scroll unlocks may be prayed. */
@Builder.Default boolean ancientMagicks=true;
@Builder.Default boolean arceuusSpells=true;
@Builder.Default public boolean unlockedPrayers=true;
/** Most expensive items a Wilderness fight's plan may risk; 0 for no limit, unless limited anyway. */
int wildernessItems;
boolean wildernessLimited;
/** GP from which an item is expensive, and the most the items beyond those may lose on death; 0 for no cap. */
@Builder.Default long wildernessThreshold=1_000_000;
long wildernessMaxRisk;

/** Only Chambers and Theatre use held supplies to plan slots. Other supplies are packed on display. */
private Job raidKey(){var a=account;
 if(!fight.isRaid()||!choices.started.isEmpty()||a.live!=null)return null;
 // Only the rope and flame-wall advice reads held items in Chambers.
 var ids=a.getHeld().ids;
 var held=packsSupplies()?new OwnedItems.Snapshot(fight.is("cox")?
  com.google.common.collect.Sets.intersection(Set.of(11090,5340),ids):ids,Map.of()):null;
 return toBuilder().account(a.toBuilder().held(held).prices(a.mode==SearchMode.BUDGET?a.prices:Map.of()).build()).build();}

private boolean packsSupplies(){return fight.is("cox")||fight.is("tob");}

public boolean ranks(Result plan){return plan.fight.is("toa")&&plan.initial!=null&&choices.toa.contains(Toa.UPGRADES)&&account.mode==SearchMode.BUDGET&&account.bankKnown;}}

/** Told on the search thread, and only while its plan is the current one. */
public interface Listener{
void progress(double fraction);

/** The search under way, from 1, of the searches the plan needs. */
default void searching(int search,int searches){}

/** The layout now being planned, from 1, and the fraction of searches and layouts completed. */
default void planning(int layout,int layouts,double fraction){}

/** One candidate before the best book and layout are chosen. */
default void evaluated(FightChoices choices,Set<String>books,Result result){}

void done(Result result,FightChoices layout);

/** Optional purchase comparisons follow the usable plan, without mutating it. */
default void upgrades(Result result,List<String>tips){}

/** An {@link Error} too, e.g. out of memory. */
void failed(Throwable e);}

/** Searches one target for its allowed combat classes; tests count the calls. */
interface Engine{
Searched search(Game data,Monster scaled,Set<Combat>styles,Account account,Limits limits,boolean onTask,boolean unlockedPrayers,boolean raidPotions,int cluster,BooleanSupplier stop,DoubleConsumer progress);}

/** Prayers a quest or prayer scroll unlocks, which levels alone don't give. */
public static final Set<String>UNLOCKED_PRAYERS=Set.of("chivalry","piety","rigour","augury","deadeye","mystic vigour","zeal");

private static final Map<Game,Set<Integer>>GIVEN=new WeakHashMap<>();
private final Gson gson;
private final Engine engine;
private final ExecutorService executor;
private final AtomicInteger generation=new AtomicInteger();

/** One completed raid and its resolved layout. Live phases and partial routes never replace it. */
@lombok.RequiredArgsConstructor private static class Saved{
 final Job key;
 final Result plan;
 final FightChoices route;
 List<String> upgrades;}

private volatile Saved saved;

/** Keep a few fights' and raids' worth of searches in access order. */
private final Map<List<Object>,Searched>cache=new LinkedHashMap<>(16,0.75f,true){@Override
protected boolean removeEldestEntry(Map.Entry<List<Object>,Searched>eldest){return size()>128;}};

public FightSearch(Gson gson){this(gson,FightSearch::searchTarget);}

FightSearch(Gson gson,Engine engine){this.gson=gson;
this.engine=engine;
executor=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"best-gear-setup-fights");
 t.setDaemon(true);
 // The game's threads win on machines with few cores: planning takes longer instead of the client stuttering.
 t.setPriority(Thread.MIN_PRIORITY);
 return t;
});}

/** Start a plan, cancelling the running one; its listener is made for its generation. */
public void start(Job job,IntFunction<Listener>listener){int gen=generation.incrementAndGet();
var told=listener.apply(gen);
submit(()->run(gen,job,told));}

/** Run work on the search thread, after any plan queued before it; none once stopped. */
public void submit(Runnable work){try{executor.submit(work);}catch(RejectedExecutionException e){log.debug("Fight search stopped",e);}}

public boolean isCurrent(int gen){return gen==generation.get();}

public void cancel(){generation.incrementAndGet();}

/** Forget every search, e.g. when the account changes profile. */
public void clear(){synchronized(cache){cache.clear();
 saved=null;}}

/** Running work stops itself on the bumped generation. */
public void stop(){cancel();
executor.shutdown();
clear();}

/** Each route has a key per catalog position, including nulls for omitted rooms. */
@Value private static class Route{
FightChoices choices;
Limits limits;
List<List<Object>>keys;
Route alternative;

List<Searched>targets(Map<List<Object>,Searched>found){var targets=new ArrayList<Searched>(keys.size());
 for(int i=0;i<keys.size();i++){var target=found.get(keys.get(i));
  if(target!=null&&alternative!=null){
   // Attach the same route's unrestricted result without altering either cache entry.
   target=target.withAlternative(found.get(alternative.keys.get(i)));}
  targets.add(target);}
 return targets;}}

/** The inputs for one cache miss. Scaling makes a fresh copy when the search runs. */
@Value private static class Evaluation{
Monster base;
Fights.Target target;
int earlier,mauls;
Set<Combat>styles;
Account account;
Limits limits;
boolean potions;}

/** Job-local lookups shared by all routes. Only completed searches and the winning raid plan are retained. */
private final class Batch{
final Job job;
final Fights.Fight fight;
final boolean onTask;
final Scaling.Settings scaling;
final Map<String,Monster>bases=new HashMap<>();
final Map<Fights.Target,Set<Combat>>styles=new IdentityHashMap<>();
final Map<List<Object>,Searched>found=new HashMap<>();
final Map<List<Object>,Evaluation>pending=new LinkedHashMap<>();

Batch(Job job){this.job=job;
 fight=job.fight;
 onTask=fight.isTask()||job.onTask;
 var levels=job.account.levels;
 scaling=Scaling.Settings.builder().partySize(job.choices.scale(job.party)).toaRaidLevel(job.raidLevel).toaPathLevel(job.choices.pathLevel()).coxChallengeMode(job.challengeMode).partyAverageMining(job.account.modifiers.getMiningLevel()).partyMaxCombat(levels.combatLevel()).partyMaxHitpoints(levels.hitpoints).build();}

List<Route>routes(FightChoices choices)throws IOException{var layouts=choices.automatic(fight)?fight.layout.alternatives(fight,choices):List.of(choices);
 var account=job.account;
 var normal=limits(job);
 if((choices.freeze&&!choices.excluded.contains(0)||choices.mutt(fight)==1)&&normal.spellbooks.contains("ancient"))normal=withBook(normal,"ancient");
 boolean arceuus=normal.spellbooks.contains("arceuus");
 boolean summon=account.thrall&&arceuus&&!normal.excluded.contains(ItemID.BOOK_OF_THE_DEAD)&&(normal.mode==SearchMode.UNLIMITED||account.owned.ids.contains(ItemID.BOOK_OF_THE_DEAD))&&Thrall.forLevel(account.levels.magic)!=null;
 // A role uses one legal book throughout, even if no damage setup needs a spell.
 var routes=new ArrayList<Route>();
 var plain=account.thrall?account.toBuilder().thrall(false).build():account;
 var charges=new ArrayList<Route>();
 for(var layout:layouts){if(layout.toa.contains(Toa.DEATH)){if(!account.kingdomLocked&&normal.killSpecials&&arceuus&&account.levels.magic>=80&&!account.spells.getBlocked().contains("death charge")){var book=withBook(normal,"arceuus");
    // Compare after the ordinary routes, so a tie does not cost rune space.
    charges.add(prepare(layout,summon?account:plain,book,null));}
   layout=layout.option(Toa.DEATH,false);}
  String role=ArchiveRole.room(fight,layout);
  boolean swords=layout.cox("Swords")>0&&layout.includes(fight,"Ezekiel");
  boolean standard=(swords||"Dagon'hai".equals(role))&&normal.spellbooks.contains("standard");
  if((role!=null||swords||layout.cox("Books")>0)&&!normal.spellbooks.isEmpty()){for(var book:SPELLBOOKS)
   if(normal.spellbooks.contains(book)&&(!standard||book.equals("standard")))routes.add(prepare(layout,summon&&book.equals("arceuus")?account:plain,withBook(normal,book),null));
   continue;}
  Route all=null;
  if(!summon||normal.spellbooks.size()>1){all=prepare(layout,plain,normal,null);
   routes.add(all);}
  if(summon)routes.add(prepare(layout,account,withBook(normal,"arceuus"),all));}
 routes.addAll(charges);
 return routes;}

private Route prepare(FightChoices choices,Account account,Limits limits,Route alternative)throws IOException{var keys=new ArrayList<List<Object>>();
 var order=choices.order(fight);
 for(int g=0;g<fight.groups.size();g++){boolean handed=choices.raidPotions(fight,g);
  boolean in=fight.isRaid()?!choices.excluded.contains(g):g==0;
  int paths=fight.is("toa")&&in?fight.layout.place(order,g,choices.excluded):0;
  for(var target:fight.groups.get(g).targets){keys.add(in&&!choices.omit(target)&&!choices.skipped.contains(keys.size())?lookup(target,paths,handed,account,limits):null);}}
 return new Route(choices,limits,Collections.unmodifiableList(keys),alternative);}

private List<Object>lookup(Fights.Target target,int paths,boolean handed,Account account,Limits limits)throws IOException{var name=target.monster;
 boolean freeze=job.choices.freeze&&Maiden.TARGET.equals(name);
 if(name.startsWith("ice demon")&&job.choices.cox("Ice")==1){var filter=limits.spellFilter;
  if(filter.getForced().isEmpty())limits=limits.toBuilder().spellFilter(SpellFilter.of(filter.getBlocked(),Set.of("fire surge"))).build();}
 var monster=bases.get(name);
 if(monster==null){var variant=fight.variant(name,job.choices.cox("Mode"));
  monster=Monsters.get(gson).monster(variant);
  if(monster==null)throw new IllegalStateException("No bundled data for "+variant);
  bases.put(name,monster);}
 boolean rocks=target.label.equals("Boulders");
 if(!job.choices.toa.contains(Toa.WALK)||!Scaling.toaPath(monster))paths=0;
 var allowed=rocks?Set.of(Combat.RANGED):styles.computeIfAbsent(target,t->classes(fight,t));
 // Scaling and phase changes leave the raid classification intact. Potions can still boost unscaled targets.
 // Only Yama's two phases share this bar. His Judge and flares keep their own stats and cache entries.
 int mauls="yama".equals(target.bar)?account.mauls:0;
 List<Object>key=Arrays.asList(job.data,monster.getLowerName(),mauls,paths,rocks,"p4 warden".equals(target.bar),target.phase,target.finalQuadrant(),allowed,freeze,cluster(job,name),Scaling.raid(monster)==Scaling.Raid.NONE?0:scaling,account.levels,
 limits,account.modifiers,account.owned,priced(limits)?account.prices:null,account.excludedPrayers,account.lockedPrayers,onTask,job.unlockedPrayers,handed,account.thrall);
 // Touch every occurrence for LRU order, but queue each miss only on its first appearance.
 Searched cached;
 synchronized(cache){cached=cache.get(key);}
 if(cached!=null){cached.engine.prices(account.prices);
  found.put(key,cached);}else pending.putIfAbsent(key,new Evaluation(monster,target,paths,mauls,freeze?Set.of(Combat.MAGIC):allowed,account,limits,handed));
 return key;}

void evaluate(int steps,Listener listener,BooleanSupplier stop){int completed=0;
 for(var entry:pending.entrySet()){if(stopped(stop))return;
  var task=entry.getValue();
  double step=completed;
  if(listener!=null)listener.searching(++completed,pending.size());
  var monster=scaled(task.base,task.target,scaling);
  if(task.mauls>0)monster=Specials.NONE.withElderMaul(task.mauls).apply(monster);
  if(task.target.label.equals("Boulders")){
   // Only the raid attributes are shared with Ba-Ba. No boss defence, magic or ruby HP.
   monster=new Monster();
   monster.setName("Cracked boulder");
   monster.setAttributes(task.base.getAttributes());
   monster.setMagicLevel(1);
   monster.setImmuneThrall(true);
   monster.setHitpoints(boulder(job.party,pathLevel(scaling.toaPathLevel,task.earlier)));}else if(task.earlier>0){int hp=0;
   for(int extra:ROLLS[task.earlier])hp+=Scaling.apply(task.base,scaling.toBuilder().toaPathLevel(pathLevel(scaling.toaPathLevel,extra)).build()).getHitpoints();
   monster.setHitpoints(Math.round(hp/6f));}
  var searched=engine.search(job.data,monster,task.styles,task.account,task.limits,onTask,job.unlockedPrayers,task.potions,cluster(job,task.target.monster),stop,f->{if(listener!=null&&!stopped(stop))listener.progress((step+f)/steps);});
  if(stopped(stop))return;
  searched=freeze(job,task.target,searched,task.limits,stop);
  found.put(entry.getKey(),searched);
  if(listener!=null)synchronized(cache){cache.put(entry.getKey(),searched);}}}}

private static Limits withBook(Limits limits,String book){return limits.toBuilder().spellbooks(Set.of(book)).build();}

static int cluster(Job job,String name){if(Maiden.TARGET.equals(name))return job.choices.stack(job.party);
// Override the default Archive cluster sizes only for a positive count.
if(name.equals("undead binder")){int n=job.choices.cox("Binders");
 return n>0?n:2;}
if(name.equals("jelly (dreadnoth)")){int n=job.choices.cox("Jellies");
 return n>0?n:3;}
return name.equals("corpse (xarth) (normal)")?2:1;}

private static Searched freeze(Job job,Fights.Target target,Searched searched,Limits limits,BooleanSupplier stop){if(!job.choices.freeze||!Maiden.TARGET.equals(target.monster))return searched;
var ice=limits.styles.contains(Style.Type.MAGIC)?Maiden.search(searched.engine,limits,stop):List.<Setup>of();
return new Searched(searched.engine,Map.of(Combat.MAGIC,ice),Map.of(Style.Type.MAGIC,ice),searched.raidPotions);}

/** One displayed target, using its already scaled stats. Never put a transient drain or kit in the raid cache. */
public static Row current(Job job,Row original,int group,int index,Outfit entry,Specials drains,String book,BooleanSupplier stop){var choices=job.choices.withTeam(Map.of());
if(job.party<2)choices=choices.option(Toa.PARTNER,false);
int count=0;
Fights.Target phase=null;
for(var room:job.fight.groups){for(var target:room.targets){if(count==index)phase=target;
  else choices=choices.withWave(count,false);
  count++;}}
if(choices.noMelee.contains(index))phase=phase.withoutMelee();
var prior=original.searched;
// P3 and P4 share an NPC id, so the host cannot distinguish pre-reset hits.
var monster=(phase.reset()?Specials.NONE:drains).apply(prior.engine.monster);
var allowed=limits(job);
var limits=allowed.toBuilder().spellbooks(allowed.spellbooks.contains(book)?Set.of(book):Set.of()).killSpecials(false).build();
var searched=searchTarget(job.data,monster,phase.styles,job.account,limits,false,job.unlockedPrayers,prior.raidPotions,cluster(job,phase.monster),stop,f->{});
if(stopped(stop))return null;
var rows=new ArrayList<Searched>(Collections.nCopies(count,null));
rows.set(index,freeze(job,phase,searched,limits,stop));
var room=new Prepared(Request.builder().fight(job.fight).targets(rows).party(job.party).limits(limits).choices(choices.cox("Custom team",0).withTeamBgs(-1).withTeamMaul(-1).withTeamRalos(-1)).maxSwitches(choices.defaults(job.maxSwitches)).build(),group,stop);
// Keep only gear actually brought in, even when a planned item was locked or a switch limit is tight.
var initial=new Outfit();
for(var slot:Slot.values()){var item=entry==null?null:entry.get(slot);
 if(item!=null&&job.account.owned.ids.contains(item.getId()))initial.set(slot,item);}
if(original.work>0)room.work[0]=original.work;
if(room.model.archive!=null&&phase.label.equals("P3"))room.model.archive.censer=choices.cox("Censer");
room.model.specsOff=true;
var times=new FightPlan.Specs(room.work,room.bar,room.cap,room.model,false,room.maxSwitches);
var candidates=new ArrayList<>(room.candidates);
var search=new FightPlan.Search(candidates,times::alone,room.maxSwitches,room.model.locked(),stop,null);
var plan=search.best(initial,28,FightPlan.ANY);
if(stopped(stop))return null;
if(plan.used.get(0).getStyle()==null){
 if(!room.honoured.isEmpty())return current(job.toBuilder().choices(job.choices.withStyle(index,null)).build(),original,group,index,entry,drains,book,stop);
 plan=null;
}else{room.model.specsOff=false;
 times.prepare(plan,candidates);
 plan.seconds[0]=times.seconds(plan.used,List.of())[0]+original.repair;}
return room.result(plan,null,null).rows.get(0);}

private void run(int gen,Job job,Listener listener){BooleanSupplier stop=()->!isCurrent(gen);
try{var key=job.raidKey();
 var ready=saved;
 if(ready==null||!ready.key.equals(key)){
  var best=solve(job,listener,stop);
  if(best==null)return;
  var plan=best.getValue();
  var route=best.getKey().in(job.fight);
  if(job.fight.is("toa")&&plan.initial!=null&&route.toa.contains(Toa.DEATH)&&!plan.has(Toa.DEATH))plan.tips.add(Fights.tip("charge"));
  ready=new Saved(key,plan,route);
  if(key!=null)synchronized(cache){if(!stopped(stop))saved=ready;}
 }else rows(ready.plan).forEach(row->{
  // Display-only prices can change between raids. Refresh alternative spellbooks too.
  for(var s=row.searched;s!=null;s=s.getAlternative())s.engine.prices(job.account.prices);});
 if(stopped(stop))return;
 listener.done(ready.plan,ready.route);
 if(ready.upgrades!=null)listener.upgrades(ready.plan,ready.upgrades);
 else if(job.ranks(ready.plan))upgrades(job,ready,listener,stop);}catch(Throwable e){if(!stopped(stop)){log.warn("Fight plan failed",e);
  listener.failed(e);}}}

private Map.Entry<FightChoices,Result>solve(Job job,Listener listener,BooleanSupplier stop)throws IOException{var fight=job.fight;
var baseChoices=job.choices.in(fight).waves(fight,job.party);
if(job.party<2)baseChoices=baseChoices.option(Toa.PARTNER,false);
int limit=job.switchSlots;
boolean safe=baseChoices.toa.contains(Toa.SAFE);
var batch=new Batch(job);
var routes=batch.routes(baseChoices);
int searches=batch.pending.size();
int steps=searches+routes.size();
batch.evaluate(steps,listener,stop);

var plans=new LinkedHashMap<FightChoices,Result>();
var rates=new HashMap<EngineAccess,Map<Outfit,Double>>();
var byStyle=byStyle(job.party,baseChoices);
for(int n=0;n<routes.size()&&!stopped(stop);n++){if(listener!=null)listener.planning(n+1,routes.size(),(searches+n)/(double)steps);
 var route=routes.get(n);
 var choices=route.choices;
 if(choices.cox("Rope")==1)choices=choices.withIncluded(5,false);
 var builder=Request.builder().fight(fight).targets(route.targets(batch.found)).rates(rates).limits(route.limits).party(job.party).maxSwitches(choices.defaults(job.maxSwitches)).choices(choices).order(choices.order(fight));
 int slots=safe?max(0,limit-3):choices.cox("Learner")==1?min(6,limit):limit;
 Result result;
 while(true){result=ArchiveRole.plan(builder.switchSlots(slots).build(),stop);
  if(result==null||result.initial==null)break;
  int room=job.packsSupplies()?RaidKit.room(result,job,route.limits):result.has(Toa.DEATH)?RaidKit.tombs(result,job):28;
  if(room>=result.getSlots()||slots==0)break;
  slots=max(0,min(slots-1,room));}
 if(result!=null){if("vorkath".equals(fight.key)&&(result.rows.get(1).picked==null||result.rows.get(1).picked==Style.Type.MAGIC)){if(job.account.excludedSpellbooks.contains("standard"))result.notes.add(Fights.tip("standard"));
   else if(job.account.spells.getBlocked().contains("crumble undead"))result.notes.add(Fights.tip("blocked"));}
  if(listener!=null)listener.evaluated(choices,route.limits.spellbooks,result);
  plans.merge(route.choices.withToa(baseChoices.toa),result,BinaryOperator.minBy(byStyle));}}
if(stopped(stop)||plans.isEmpty())return null;
var order=Map.Entry.<FightChoices,Result>comparingByValue(COVERAGE).thenComparingInt(e->e.getValue().getRole()!=null?0:ArchiveRole.room(fight,e.getKey())==null?1:2).thenComparing(Map.Entry.comparingByValue(baseChoices.weapons.isEmpty()?BY_TIME:byStyle));
var best=Collections.min(plans.entrySet(),order);
// A packed caster can disappear when the kit shrinks. Release Ancients but retain the user's choice.
if(baseChoices.mutt(fight)==1&&best.getValue().utilityRunes.isEmpty()){
 var axe=solve(job.toBuilder().choices(baseChoices.cox("Muttadiles",0)).build(),listener,stop);
 if(axe==null)return null;
 axe.getValue().notes.add(Fights.tip("barrageAxe"));
 return Map.entry(best.getKey(),axe.getValue());}
var pending=best.getValue().getAfter();
pending.forEach(Runnable::run);
pending.clear();
return best;}

/** Yield the search thread between purchases so swaps and in-raid work can run. */
private void upgrades(Job job,Saved ready,Listener listener,BooleanSupplier stop){
var plan=ready.plan;
var account=job.account.toBuilder().mode(SearchMode.OWNED_ONLY).build();
var trial=job.toBuilder().choices(ready.route.withManual(true).option(Toa.VALUES,false));
var gains=new TreeMap<Double,List<String>>(Comparator.reverseOrder());
var kit=new LinkedHashSet<>(FightPlan.items(plan.initial));
kit.addAll(plan.carried);
rows(plan).filter(r->r.outfit!=null).forEach(r->kit.addAll(FightPlan.items(r.outfit)));
submit(new Runnable(){
 final List<String> unavailable=List.of("Upgrade comparison unavailable.");
 Result base;
 Iterator<Gear>items;
 public void run(){
  if(stopped(stop))return;
  List<String>tips;
  try{tips=step();
   if(tips!=unavailable)ready.upgrades=tips;}
  catch(Throwable e){log.warn("Upgrade comparison failed",e);
   tips=unavailable;}
  if(stopped(stop))return;
  if(tips==null)submit(this);
  else listener.upgrades(plan,tips);}

 private List<String>step()throws IOException{
  var engine=rows(plan).findFirst().orElseThrow().engine();
  var item=base==null?null:items.next();
  var buyer=account;
  if(item!=null){var held=new HashMap<>(account.owned.quantities);
   held.put(item.getId(),(long)max(1,account.ammoCount));
   buyer=account.toBuilder().owned(OwnedItems.Snapshot.of(held)).build();}
  var result=solve(trial.account(buyer).build(),null,stop);
  if(result==null)return unavailable;
  var next=result.getValue();
  if(item==null){
   base=next;
   if(base.initial==null||unreachable(base)>0)return List.of(Fights.tip("coverage"));
   kit.removeIf(gear->engine.itemCost(gear)<=0||engine.itemCost(gear)>account.budget);
   items=kit.iterator();
  }else{
   long cost=engine.itemCost(item);
   double gain=base.getTotalSeconds()-next.getTotalSeconds();
   if(gain>=.05&&COVERAGE.compare(next,base)==0)
   gains.computeIfAbsent(gain,k->new ArrayList<>()).add(Game.titleCase(item.getName())+" ("+Budget.format(cost)+")"+String.format(Locale.ROOT," %.1fs, %.2fs/M",gain,gain*1e6/cost));}
  if(items.hasNext())return null;
  var tips=new ArrayList<String>();
  tips.add(gains.isEmpty()?Fights.tip("alone"):Fights.tip("purchases"));
  gains.values().stream().flatMap(List::stream).limit(5).forEach(tips::add);
  return tips;}
});}

private static boolean stopped(BooleanSupplier stop){return stop.getAsBoolean();}
/** Count targets the plan cannot damage across every room. */
public static long unreachable(Result plan){return rows(plan).filter(row->!Double.isFinite(row.seconds)).count();}

private static Stream<Row>rows(Result plan){return plan.parts().stream().flatMap(group->group.rows.stream());}

// Total seconds omits impossible targets. Compare spellbooks for the same route by the picks they honour,
// then compare routes by time for equal coverage unless a pinned weapon needs priority too.
private static final Comparator<Result>COVERAGE=Comparator.comparingLong(FightSearch::unreachable);
static final Comparator<Result>BY_TIME=COVERAGE.thenComparingDouble(Result::getTotalSeconds);
private static final Comparator<Result>BY_STYLE=COVERAGE.thenComparing(plan->plan.getRole()==null).thenComparingLong(plan->-rows(plan).filter(row->row.picked!=null&&row.picked==row.tab).count())
.thenComparingInt(plan->plan.getRole()==null?0:plan.getRole().getSwitches()).thenComparing(plan->plan.rows.stream().noneMatch(row->row.engine().crumble(row.outfit)));

static Comparator<Result>byStyle(int party,FightChoices choices){
// Compare spellbooks using the same speed allowance for each player's share of 84 Nylocas per colour.
return BY_STYLE.thenComparingInt(p->choices.freeze?rows(p).filter(r->Maiden.TARGET.equals(r.monster)&&r.stats!=null).mapToInt(r->max(0,Maiden.minimum(r.outfit,r.engine())
-Maiden.bonus(r.outfit))).sum():0).thenComparingDouble(plan->plan.getTotalSeconds()+84.0/max(1,party)*rows(plan).filter(r->r.stats!=null&&wave(r.monster)).mapToDouble(r->choices.weight(r.monster,party)*waveCost(r.stats,r.engine().getTargetHitpoints())).sum());}

/** The combat classes any of the fight's targets with this one's monster and phase allows; empty for all. */
private static Set<Combat>classes(Fights.Fight fight,Fights.Target target){var classes=EnumSet.noneOf(Combat.class);
for(var group:fight.groups)for(var t:group.targets)if(t.monster.equals(target.monster)&&t.phase==target.phase){
 if(t.styles.isEmpty())return Set.of();
 classes.addAll(t.styles);}
return classes.size()==Combat.values().length?Set.of():classes;}

public static Limits limits(Account account){return limits(Job.builder().account(account).build());}

/** The job's settings for both the engine and the search key, with Wilderness limits only for a Wilderness fight. */
public static Limits limits(Job job){var account=job.account;
var books=new HashSet<>(SPELLBOOKS);
books.removeAll(account.excludedSpellbooks);
books.removeAll(Arrays.asList(job.ancientMagicks?"":"ancient",job.arceuusSpells?"":"arceuus"));
boolean risked=job.fight!=null&&job.fight.isWilderness()&&(job.wildernessLimited||job.wildernessItems>0);
var excluded=account.excluded;
if(job.choices.toa.contains(Toa.DIET)){excluded=new HashSet<>(excluded);
 excluded.add(ItemID.WILD_PIE);}
return account.filters.toBuilder().mode(account.mode).budget(account.budget).spellbooks(books).specEnergy(job.fight!=null&&job.fight.isRaid()?SpecEnergy.FULL_BAR:account.filters.specEnergy)
.antifire(BoostAccess.antifire(account.mode,account.owned.ids,account.excluded)).protectMagic(!account.excludedPrayers.contains("protect from magic")).tradeableOnly(account.tradeableOnly)
.wildernessRiskLimited(risked).maxExpensiveItems(risked?job.wildernessItems:3).expensiveItemThreshold(risked?job.wildernessThreshold:1_000_000).maxTotalRisk(risked?job.wildernessMaxRisk:0)
.ammoCount(account.ammoCount).shopStock(account.shops).locks(account.locks).excluded(excluded).spellFilter(account.spells).build();}

/** Whether a search reads prices: for a budget, or for which items a Wilderness limit counts as expensive. */
public static boolean priced(Limits limits){return limits.mode==SearchMode.BUDGET||limits.wildernessRiskLimited;}

// Walk the Path picks two of three, then one of two, then the remaining path.
private static final int[][] ROLLS={{},{0,0,1,1,1,1},{0,1,1,1,2,2},{1,2,2,2,3,3}};

/** Wiki Boulder (Tombs of Amascut), including rounding at each team size. */
static int boulder(int party,int level){int base=new int[]{25,36,47,55,62,70,77,85}[max(1,min(8,party))-1];
return base*(level>=4?125:level>=2?110:100)/100;}

/** Highest possible level after this many completed paths. */
public static int pathLevel(int first,int earlier){return min(6,max(0,first)+earlier);}

/** The target's monster in Best Gear Setup's order: raid scaling, then the phase and its stats. */
Monster scaled(Monster base,Fights.Target target,Scaling.Settings scaling){var scaled=target.scale(base,scaling);
if(wave(base.getLowerName()))scaled.setHitpoints(max(1,scaled.getHitpoints()));
scaled.setPhase(target.phase);
EncounterPhases.applyStats(scaled);
// Wiki: The Fractured Archive/Strategies, Ocellus phase 4. Both stances share the new stats.
if(target.finalQuadrant()){scaled.setDefenceLevel(166);
 scaled.setDefenceFloor(150);
 scaled.setDefMagic(100);
 scaled.setDefRanged(100);
 scaled.setDefLight(100);
 scaled.setDefHeavy(100);}
return scaled;}

/**
 * Each class's strongest prayer the levels allow, bar those the account excludes or hasn't unlocked; those a quest
 * or scroll unlocks only if {@code unlocked}.
 */
static Map<Combat,OffensivePrayer>prayers(Game data,Account account,boolean unlocked){return TargetSearch.prayers(data,account.levels,prayer->{var name=prayer.toLowerCase(Locale.ROOT);
 return!account.excludedPrayers.contains(name)&&!account.lockedPrayers.contains(name)&&(unlocked||!UNLOCKED_PRAYERS.contains(name));
});}

/**
 * The engine's search of one target, with the strongest prayers the levels allow (those a quest or scroll unlocks
 * only if {@code unlockedPrayers}) and the boosts the mode allows: one search per result tab, as Best Gear Setup
 * makes them, and each class's best setups over its tabs.
 */
static Searched searchTarget(Game data,Monster scaled,Set<Combat>styles,Account account,Limits limits,boolean onTask,boolean unlockedPrayers,boolean raidPotions,int cluster,BooleanSupplier stop,DoubleConsumer progress){var levels=account.levels;
var monster=MonsterStates.atHealth(scaled,0);
var owned=account.owned;
// Live levels already include every boost and drain, regardless of held potions or planned salts.
var boosted=account.live!=null?account.live:BoostAccess.boostedLevels(data,levels,monster,boosts(account,limits,raidPotions));
var ctx=new Context(monster,levels,onTask,boosted[0],boosted[1],boosted[2],boosted[3],prayers(data,account,unlockedPrayers),account.thrall&&limits.spellbooks.contains("arceuus")).withModifiers(account.modifiers).withHealthStates(hp->MonsterStates.atHealth(scaled,hp));
if(cluster>1)ctx=ctx.withFightOptions(cluster,limits.targetDistance);
// Include the relevant room pickups. The kept engine starts afresh: a search's optimizer holds every
// special attack it scored, too much to keep for a raid's targets.
var given=givenItems(data);
boolean pickup=EngineAccess.pickup(monster,limits);
IntPredicate had=id->owned.ids.contains(id)||given.contains(id)||pickup&&id==ItemID.IRON_PICKAXE;
var engine=EngineAccess.of(data,ctx,limits,had,id->owned.quantities.getOrDefault(id,0L),account.prices);
var tabs=new TargetSearch(limits,engine::optimizer);
var types=new ArrayList<>(limits.styles);
if(!styles.isEmpty())types.removeIf(type->!styles.contains(EngineAccess.classOf(type)));
var typed=new EnumMap<Style.Type,List<Setup>>(Style.Type.class);
var setups=new EnumMap<Combat,List<Setup>>(Combat.class);
for(int i=0;i<types.size()&&!stopped(stop);i++){double step=i;
 var type=types.get(i);
 var cls=EngineAccess.classOf(type);
 var found=tabs.search(type,stop,f->progress.accept((step+f)/types.size()));
 var all=setups.computeIfAbsent(cls,c->new ArrayList<>());
 if(found.isEmpty())continue;
 if(pickup)for(var s:found){var outfit=s.loadout;
  if(outfit.getWeapon().getId()==ItemID.IRON_PICKAXE)outfit.set(Slot.WEAPON,engine.roomPick());}
 typed.put(type,found);
 // A class keeps as many setups as one tab's search finds: its best over its tabs.
 int most=max(found.size(),all.size());
 found.stream().filter(s->all.stream().noneMatch(a->a.loadout.equals(s.loadout))).forEach(all::add);
 all.sort(Comparator.comparingDouble((Setup s)->-s.dps.dps));
 all.subList(min(most,all.size()),all.size()).clear();}
// Keep the normal choices for pins and tight kits. Add fast weapons after the class DPS cut.
var name=monster.getLowerName();
boolean baboon=EngineAccess.baboon(name)||engine.utility();
boolean hand=name.startsWith("great olm (")&&name.endsWith(" hand)");
if(wave(name)||baboon||hand){typed.forEach((type,list)->{if(baboon&&!engine.utility()&&!engine.maxes(type)||hand&&EngineAccess.classOf(type)!=(name.contains("mage")?Combat.MAGIC:Combat.MELEE))return;
  for(int ticks=hand?4:baboon&&type==Style.Type.RANGED?2:3;ticks<=4;ticks++){if(stopped(stop))return;
   for(var fast:engine.wave(type,ticks,stop)){for(var pool:List.of(list,setups.get(EngineAccess.classOf(type))))if(pool.stream().noneMatch(s->s.loadout.equals(fast.loadout)))pool.add(fast);}}
 });}
return new Searched(engine,setups,typed,raidPotions);}

/** At least one successful attack per small Nylo, plus two ticks per speed tier after three. */
static double waveCost(Dps hit,double hp){if(hit.primaryDps<=0)return 0;
return max(0,0.6*hit.expectedSpeedTicks/hit.accuracy-hp/hit.primaryDps)+1.2*min(2,max(0,hit.attackSpeedTicks-3));}

static boolean wave(String name){return name.startsWith("nylocas ")&&name.contains(" (small");}

/** Items supplied by the fight. Resolve once per published catalog, without keeping old catalogs alive. */
static synchronized Set<Integer>givenItems(Game data){return GIVEN.computeIfAbsent(data,game->{var ids=new HashSet<Integer>();
 // An id can repeat across slots or states. Only the first match counts.
 for(var item:game.allItems())if(FightPlan.given(item)&&FightPlan.given(game.findItem(item.getId())))ids.add(item.getId());
 return Set.copyOf(ids);
});}

/** The stat boosts a plan of this account may assume, as its searches do. */
public static Predicate<Potion>boosts(Account account,Limits limits,boolean raidPotions){return p->account.live==null&&!limits.excluded.contains(p.getId())
 &&(p.isRaidSupply()?raidPotions:!account.mode.isHeldOnly()||account.owned.ids.contains(p.getId()));}}

package com.bestgearsetupfights.plan;

import static java.lang.Math.max;
import static java.lang.Math.min;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.function.*;
import static java.util.stream.Collectors.toList;
import java.util.stream.Stream;
import lombok.*;

/**
 * Plans one group of a fight from the engine's searches of its targets: the candidates are each target's best
 * setups, scored on every target by its own engine, with the player's style picks and Max switches.
 */
@lombok.experimental.UtilityClass public class FightPlanner{
public final int DEFAULT_MAX_SWITCHES=4;
public final int DEFAULT_SWITCH_SLOTS=8;
/** A raid's switch slots: the 20 items the earlier raid kits of Best Gear Setup allowed. */
public final int DEFAULT_RAID_SLOTS=20;


/** One target as searched: its engine, its best setups per combat class and per result tab searched, best first. */
@Value @AllArgsConstructor public static class Searched{
public EngineAccess engine;
Map<Combat,List<Setup>>setups;
public Map<Style.Type,List<Setup>>typed;
/** Whether it was searched with the potions a raid hands out. */
public boolean raidPotions;
/** Other spellbooks' tabs for the panel only. Never part of the candidates for an Arceuus plan. */
@lombok.With Searched alternative;

public Searched(EngineAccess engine,Map<Combat,List<Setup>>setups,Map<Style.Type,List<Setup>>typed,boolean raidPotions){this(engine,setups,typed,raidPotions,null);}

/** The search that supplies this tab and its what-if swaps. */
public Searched tab(Style.Type type){return alternative!=null&&!typed.containsKey(type)?alternative:this;}

/** Its setups attacking with this tab. */
List<Setup>of(Style.Type type){var found=typed.get(type);
 return found!=null?found:setups.getOrDefault(EngineAccess.classOf(type),List.of()).stream().filter(s->EngineAccess.tabType(s.loadout)==type).collect(toList());}}

@Value @Builder(toBuilder=true)public static class Request{
public Fights.Fight fight;
/** The group planned; a boss fight has only group 0. */
int group;
/** Each target of the fight, in order across its groups; null for a group left out. */
public List<Searched>targets;
/** The limits the searches used: mode and budget, Wilderness limit, locks, special attack settings. */
public Limits limits;
/** Undrained rates shared by this search's layouts and slot trials, after checking each room's restrictions. */
@Builder.Default Map<EngineAccess,Map<Outfit,Double>>rates=new HashMap<>();
@Builder.Default public int party=1;
/** Inventory slots the whole fight's switch items may take, a raid's included. */
@Builder.Default public int switchSlots=DEFAULT_SWITCH_SLOTS;
/** Items a target's setup may change from the worn one, unless overridden. */
@Builder.Default public int maxSwitches=DEFAULT_MAX_SWITCHES;
/** The choices for this layout, including its room exclusions and per-target overrides. */
@Builder.Default public FightChoices choices=FightChoices.NONE;
/** The resolved raid order, including fixed rooms omitted from an automatic route. */
@Builder.Default public List<Integer>order=List.of();

/** Its own override, else its group's, else the boss's or raid's, else the default. */
int maxSwitches(int target,int group,boolean wave){var shared=choices.limit(group,wave);
 return max(0,choices.maxSwitches.getOrDefault(target,shared==null?maxSwitches:shared));}}

/** A planned group, ready to show. */
@Value @RequiredArgsConstructor @AllArgsConstructor public static class Result{
public Fights.Fight fight;
public Fights.Group group;
/** The setup to wear going in; null when no allowed setup damages any target. */
public Outfit initial;
public Outfit getWorn(){return initial;}
public boolean has(Toa option){return toa.contains(option);}
/** The switch and spec weapon items to carry. */
public List<Gear>carried;
/** Each item carried into the fight takes one switch slot. */
public int getSlots(){return carried.size();}
/** The switch slots it was planned within. */
public int slotLimit;
public List<Row>rows;
public List<SpecUse>specs;
/** Percent of special attack energy the specials are planned from: a full bar, or what one kill regenerates. */
public double energy;
/** Why a style pick was dropped, and targets nothing allowed damages. */
public List<String>notes;
/** A raid's groups, each with its base setup as the worn one; empty for a boss fight. */
public List<Result>groups;
@lombok.experimental.NonFinal ArchiveRole role;
@With @lombok.experimental.NonFinal Set<Toa>toa=Set.of();
@Setter @lombok.experimental.NonFinal int free;
public List<String>tips=new ArrayList<>();
public Map<Integer,String>savings=new HashMap<>();
@EqualsAndHashCode.Exclude @ToString.Exclude final List<Runnable>after=new ArrayList<>();
public final List<com.bestgearsetupfights.supplies.Supplies.Supply>supplies=new ArrayList<>();
public final Set<Integer>utilityRunes=new LinkedHashSet<>();

/** Extra stack loaded into Dizana's quiver before entry. */
public Gear quiverAmmo(){return initial==null?null:parts().stream().flatMap(part->Stream.concat(part.rows.stream().map(Row::getOutfit),part.specs.stream().map(SpecUse::getHeld))).filter(Objects::nonNull).map(o->FightPlan.pouch(initial,o)).filter(a->a!=null&&!carried.contains(a)).findFirst().orElse(null);}

/** The planned rooms or, for a single fight, the fight itself. */
public List<Result>parts(){return groups.isEmpty()?List.of(this):groups;}

/** Carried items used only for special attacks, excluding ordinary gear from every room. */
public List<Integer>specItems(){var special=new HashSet<Integer>();
 var regular=new HashSet<Integer>();
 for(var part:parts()){for(var spec:part.specs)FightPlan.items(spec.held).forEach(item->special.add(item.getId()));
  for(var row:part.rows){if(row.outfit!=null)FightPlan.items(row.outfit).forEach(item->regular.add(item.getId()));}}
 if(role!=null)FightPlan.items(role.outfit).forEach(item->regular.add(item.getId()));
 if(toa.contains(Toa.HEAL))special.add(net.runelite.api.gameval.ItemID.KERIS_PARTISAN_SUN);
 special.removeAll(regular);
 return carried.stream().map(Gear::getId).filter(special::contains).collect(toList());}

/** Seconds over the targets something damages. */
public double getTotalSeconds(){return rows.stream().mapToDouble(Row::getSeconds).filter(Double::isFinite).sum()+groups.stream().mapToDouble(Result::getTotalSeconds).sum();}}

/** One target of the plan. */
@Value public static class Row{
public String label;
public String monster;
/** The result tab picked, or null for Auto. */
public Style.Type picked;
public int maxSwitches;
/** The setup used, the worn one when nothing is switched. */
public Outfit outfit;
/** The combat class and result tab it attacks with. */
public Combat style;
public Style.Type tab;
/** Engine used for this target. */
public EngineAccess engine(){return searched.engine;}

/** The items switched in from the worn setup: as many as the clicks. */
public List<Gear>switchedIn;
/** Seconds to deal its work per kill, special attacks included; infinite when nothing damages it. */
public double seconds;
/** Its setup's attacks on the target, before any stat drain; null when nothing damages it. */
public Dps stats;
/** The target's search, for showing its other setups; null when its group was left out. */
@EqualsAndHashCode.Exclude @ToString.Exclude public Searched searched;
/** Damage and fixed delay from the full room, when other phases affect this page. */
public double work;
public int repair;

/** The items of its setup that this going-in setup doesn't wear. */
public List<Gear>changedFrom(Outfit goingIn){return outfit==null?List.of():FightPlan.changed(goingIn,outfit);}}

/** Special attacks with one weapon on one target. */
@Value public static class SpecUse{
/** The worn setup holding the spec weapon. */
public Outfit held;
public String special;
public int row;
public int uses;
/** Its stat drain is planned on. */
public boolean drain;
public String energy;}

/** The plan, or null when cancelled. Picks that can't be honoured are dropped, with a note why. */
public Result plan(Request request,BooleanSupplier stop){if(request.fight.isRaid())return RaidPlanner.plan(request,stop);
var group=new Prepared(request,request.group,stop);
var plan=group.plan(request.switchSlots,new ArrayList<>(group.candidates),Integer.MAX_VALUE,false,stop);
return stop.getAsBoolean()?null:group.result(plan,null,null);}

/** One group's targets ready to plan: their work, health bars, Max switches, candidates and engines. */
static final class Prepared{
final Request request;
final Fights.Group group;
final int index,n;
final double[] work,cap;
final String[] bar;
final int[] maxSwitches;
/** Compact plan rows retain their catalog indices even when individual waves are skipped. */
final List<Integer>catalog=new ArrayList<>();
final List<Fights.Target>targets=new ArrayList<>();
final Set<Outfit>candidates=new LinkedHashSet<>();
final List<String>notes=new ArrayList<>();
final Map<Integer,Style.Type>honoured=new HashMap<>();
final Predicate<Collection<Gear>>allowed;
final EngineAccess engine;
final EngineModel model;

Prepared(Request request,int index,BooleanSupplier stop){this.request=request;
 this.index=index;
 var groups=request.fight.groups;
 group=groups.get(index);
 int before=0;
 int total=0;
 for(int g=0;g<groups.size();g++){if(g==index)before=total;
  total+=groups.get(g).targets.size();}
 if(request.targets.size()!=total)throw new IllegalArgumentException(total+" targets searched as "+request.targets.size());
 var searched=new ArrayList<Searched>();
 for(var target:group.targets){int slot=before++;
  if(!request.choices.skipped.contains(slot)&&!request.choices.omit(target)){catalog.add(slot);
   targets.add(request.choices.noMelee.contains(slot)?target.withoutMelee():target);
   searched.add(request.targets.get(slot));}}
 n=targets.size();
 var limits=request.limits;
 work=new double[n];
 bar=new String[n];
 cap=new double[n];
 maxSwitches=new int[n];
 for(int i=0;i<n;i++){var target=targets.get(i);
  var one=searched.get(i);
  int hp=one.engine.getTargetHitpoints();
  var choices=request.choices;
  int scale=choices.scale(request.party);
  work[i]=Maiden.TARGET.equals(target.monster)?3*hp*choices.assignments(request.party):target.work(scale,hp)*(target.split?(double)scale/max(1,request.party):1)*choices.weight(target.monster,request.party);
  if(i==0&&hits()!=null)work[i]=max(1,work[i]-(double)hits().get(3)/request.party);
  // Weighted share, retaining both hands for the last phase and cross-cover.
  int role=request.choices.cox("Team role");
  if(request.party>1&&role!=0&&target.monster.endsWith(" hand)")&&group.label.equals("Great Olm")){boolean mage=target.monster.contains("mage");
   work[i]*=role==3?(mage?1.25:.75):mage==(role==1)?1.5:.5;}
  var tactics=request.choices.toa;
  var label=target.label;
  bar[i]=target.bar;
  if(label.equals("Red crabs")){int waves=choices.cox("Reds");
   work[i]*=waves;
   if(waves*target.count(scale)>1)bar[i]=null;}
  if(tactics.contains(Toa.BUTTERFLY)&&label.equals("Praying melee"))work[i]*=3;
  // Allow eight extra swarm shots for Medic! More Overlords adds two separate health bars.
  if(tactics.contains(Toa.MEDIC)&&label.equals("Swarms"))work[i]*=1.5;
  if(tactics.contains(Toa.OVERLORDS)&&(label.equals("Soldier scarab")||label.equals("Spitting scarab"))){work[i]*=2;
   bar[i]=null;}
  cap[i]=target.cap(scale,hp);
  maxSwitches[i]=request.maxSwitches(catalog.get(i),request.fight.isRaid()?index:-1,target.wave());
  if(target.monster.equals("great olm (head)")&&choices.cox("Head")==1&&!choices.maxSwitches.containsKey(catalog.get(i)))maxSwitches[i]=8;
  one.setups.forEach((cls,setups)->{if(target.allows(cls))setups.forEach(setup->candidates.add(setup.loadout));});
  var pick=request.choices.styles.get(catalog.get(i));
  if(pick==null)continue;
  var picked=one.of(pick);
  if(!target.allows(pick)){notes.add(Fights.tip("wrongStyle",target.label,name(pick)));
  }else if(picked.isEmpty()){notes.add(Fights.tip("notFound",target.label,pickName(i,pick)));
  }else{honoured.put(i,pick);
   picked.forEach(setup->candidates.add(setup.loadout));}}
 engine=searched.get(0).engine;
 Predicate<Collection<Gear>>mode=items->(limits.mode!=SearchMode.BUDGET||purchaseCost(items,engine::itemCost)<=limits.budget)&&(!limits.wildernessRiskLimited||items.stream().filter(engine::expensive).map(Gear::getId).distinct()
 .count()<=max(0,limits.maxExpensiveItems)&&lost(items,engine::riskValue,limits)<=limits.maxTotalRisk);
 // What the fight hands out costs and risks nothing.
 allowed=limits.mode!=SearchMode.BUDGET&&!limits.wildernessRiskLimited?FightPlan.ANY:items->mode.test(items.stream().filter(item->!FightPlan.given(item)).collect(toList()));
 model=new EngineModel(targets,searched,this,limits,specials(searched),stop);
 var c=request.choices;
 if(request.fight.is("tfa")){model.delay=max(c.cox("Movement"),c.cox("Learner"));
  String key=group.label+" ";
  boolean custom=c.cox(key+"team")==1;
  if(!c.teamAuto()||custom)model.assign(c,custom?key:null);
  model.archive=new ArchiveTiming(group.label,c,work);}
 else if(request.fight.is("toa")&&!c.teamAuto())model.assign(c,null);
 model.options=request.choices.toa;}

/**
 * The group's plan, within at most this many switches per target too; a pick whose target then deals no damage
 * needs more than fits, so it is planned again without. Only the plan within the player's own limits drops it for
 * good, with a note; a trial (a raid's tighter or one-spellbook try) keeps every pick afterwards.
 */
FightPlan.Plan plan(int slots,List<Outfit>pool,int most,boolean trial,BooleanSupplier stop){int[] max=Arrays.stream(maxSwitches).map(m->min(m,most)).toArray();
 var picks=new HashMap<>(honoured);
 boolean checkCasts="vorkath".equals(request.fight.key);
 boolean preferCrumble=false;
 try{while(true){
   // A ranged weapon pick may be dropped later. Add casts once Auto or Magic applies.
   if(checkCasts&&honoured.getOrDefault(1,Style.Type.MAGIC)==Style.Type.MAGIC){checkCasts=false;
    preferCrumble=request.targets.get(1).engine.addCasts(pool,stop);
    model.crumble=preferCrumble;}
   var plan=FightPlan.plan(pool,work,bar,cap,model,request.limits.specEnergy==SpecEnergy.FULL_BAR,slots,max,request.limits.locks.keySet(),allowed,stop,!request.fight.isRaid());
   // Allow the ordinary fallback before giving up any target or explicit pick.
   if(model.crumble&&(plan==null||!Arrays.stream(plan.seconds).allMatch(Double::isFinite))){model.crumble=false;
    continue;}
   // None, and no pick to blame: nothing allowed damages any target, as the rows say.
   if(stop.getAsBoolean()||plan==null&&(honoured.isEmpty()||pool.stream().noneMatch(set->allowed.test(FightPlan.items(set))))){return null;}
   var unfit=honoured.keySet().stream().sorted().filter(i->plan==null||Double.isInfinite(plan.seconds[i])).collect(toList());
   if(unfit.isEmpty())return plan;
   // Retry the preferred spell when a failed weapon pick returns to Auto.
   model.crumble=preferCrumble;
   for(int i:unfit){var pick=honoured.remove(i);
    if(!trial){notes.add(Fights.tip(request.choices.weapons.containsKey(catalog.get(i))?"noWeapon":plan==null?"noDamage":"noSlots",
     targets.get(i).label,pickName(i,pick),slots,maxSwitches[i]));}}}
 }finally{if(trial)honoured.putAll(picks);}}

List<Integer> hits(){return request.party>1?request.choices.team.get(index):null;}

String pickName(int i,Style.Type pick){return name(pick)+(request.choices.weapons.containsKey(catalog.get(i))?" (picked weapon)":"");}

/** The group's rows from its plan, none set up when there is no plan. */
Result result(FightPlan.Plan plan,double[] adjusted,FightPlan.Specs timing){var rows=new ArrayList<Row>();
 for(int i=0;i<n;i++){var target=targets.get(i);
  var used=plan==null?null:plan.used.get(i);
  double seconds=plan==null?Double.POSITIVE_INFINITY:plan.seconds[i];
  boolean damaged=Double.isFinite(seconds);
  var stats=damaged?model.stats(used,i):null;
  // Include the actual miss chance after selecting a reliable Crumble Undead outfit.
  if(model.crumble&&i==1&&damaged)seconds=work[i]/stats.primaryDps;
  if(damaged&&target.monster.equals("glowing crystal (normal)")&&seconds>=40)notes.add(Fights.tip("crystals"));
  if(!damaged)notes.add(target.label+": no usable setup.");
  // Live searches hide the other colours. Keep the share determined by the whole room.
  rows.add(new Row(target.label,target.monster,honoured.get(i),maxSwitches[i],used,damaged?EngineAccess.classOf(used):null,damaged?EngineAccess.tabType(used):null,used==null?List.of():plan.switches(i),seconds,stats,model.searched.get(i),FightSearch.wave(target.monster)?work[i]:adjusted==null?0:adjusted[i],i==1&&timing!=null?timing.repair:0));}
 if(plan==null){return new Result(request.fight,group,null,List.of(),request.switchSlots,rows,List.of(),0,notes,List.of());}
 var specs=plan.specs.stream().map(spec->new SpecUse(spec.held,model.special(spec.held).getName()+(model.sote(spec.phase)?" (P"+(spec.third+1)+")":""),spec.phase,spec.uses,spec.isDrain(),timing==null?null:timing.costs.get(spec))).collect(toList());
 return new Result(request.fight,group,plan.initial,plan.carried,request.switchSlots,rows,specs,plan.energy,notes,List.of());}}

/** One purchase per id, including darts used both as a thrown weapon and loaded ammunition. */
long purchaseCost(Collection<Gear>items,ToLongFunction<Gear>cost){var seen=new HashSet<Integer>();
long total=0;
for(var item:items){if(seen.add(item.getId()))total+=cost.applyAsLong(item);}
return total;}

/**
 * GP lost dying with all of these, worn and carried: each different item's risk value but the most valuable ones
 * kept, counted only up to just past the limit's total risk; 0 when no total risk is set.
 */
long lost(Collection<Gear>items,ToLongFunction<Gear>value,Limits limits){long cap=limits.maxTotalRisk;
if(!limits.wildernessRiskLimited||cap<=0)return 0;
var values=new HashMap<Integer,Long>();
items.forEach(item->values.put(item.getId(),value.applyAsLong(item)));
long[] sorted=values.values().stream().mapToLong(v->-v).sorted().map(v->-v).toArray();
long lost=0;
for(int i=max(0,limits.maxExpensiveItems);i<sorted.length&&lost<=cap;i++)lost=sorted[i]>cap-lost?cap+1:lost+sorted[i];
return lost;}

/**
 * The special attacks every target's search planned, each target's own, not only the candidates': a setup two
 * targets found is a candidate once, with one target's spec.
 */
List<SpecialPlan>specials(List<Searched>targets){var found=new LinkedHashSet<SpecialPlan>();
targets.forEach(target->Stream.concat(target.setups.values().stream(),target.typed.values().stream()).forEach(setups->setups.stream().map(Setup::getSpecial).filter(Objects::nonNull).forEach(found::add)));
return new ArrayList<>(found);}

String name(Style.Type type){return Game.titleCase(type.name().toLowerCase(Locale.ROOT));}

/** The plan's damage numbers from each target's engine. */
@RequiredArgsConstructor static final class EngineModel implements FightPlan.Model{
private final List<Fights.Target>targets;
private final List<Searched>searched;
/** A picked target is damaged only by setups of its pick; specials stay free. */
private final Prepared group;
private final Limits limits;
/** The special attacks the targets' searches planned. */
private final List<SpecialPlan>planned;
private final BooleanSupplier stop;
private final Map<Outfit,Optional<SpecialAttack>>specials=new HashMap<>();
/** Set while a raid plans its groups' gear; it picks spec weapons for the whole raid afterwards. */
boolean specsOff;
boolean raw;
int delay;
ArchiveTiming archive;
public ArchiveTiming archive(){return archive;}
private boolean moving(int i){return delay>0&&ArchiveTiming.MOVING.contains(targets.get(i).label);}

boolean waves(){return targets.stream().anyMatch(t->FightSearch.wave(t.monster));}
boolean crumble;

private FightChoices choices(){return group.request.choices;}
private int party(){return group.request.party;}
private EngineAccess engine(int i){return searched.get(i).engine;}
String monster(int i){return targets.get(i).monster;}
public boolean sote(int i){return monster(i).equals("sotetseg (normal)");}
private final Map<Outfit,Integer> speeds=new HashMap<>();
public int bloat(Outfit o,int i){return o.getStyle()!=null&&monster(i).equals("pestilent bloat (normal)")?speeds.computeIfAbsent(o,k->stats(k,i).attackSpeedTicks):0;}

public Specials team(int i,int third){var hits=group.hits();
 if(hits==null||i!=0||limits.drainSpecs!=DrainSpecs.EXPECTED)return Specials.NONE;
 int n=sote(i)?3:1,offset=n-third-1;
 return Specials.builder().elderMaul((hits.get(0)+offset)/n).dragonWarhammer((hits.get(1)+offset)/n).bandosGodswordDamage((hits.get(2)+offset)/n).build();}

boolean freeze(int i){return choices().freeze&&Maiden.TARGET.equals(monster(i));}

Set<Toa>options;

public Set<Slot>locked(){return limits.locks.keySet();}
public Set<Toa>toa(){return options==null?Set.of():options;}
public boolean wardens(){return group!=null&&group.group.label.equals("Wardens");}
public boolean finale(){return wardens()||group!=null&&group.group.label.equals("Akkha");}
public boolean shield(int i){return monster(i).endsWith("warden (phase 2)");}
public int core(){if(wardens())for(int i=0;i<targets.size();i++)if(monster(i).endsWith("warden (core-ejected)"))return i;
 return-1;}

public Dps stats(Outfit o,int i){var e=engine(i);
 return Maiden.TARGET.equals(monster(i))?Maiden.stats(o,e,choices(),party()):cycle(o,i,e.stats(o));}

// Solo 4:1 and 3:0 use all four-tick swings. A five-tick swing may lose time to movement.
private Dps cycle(Outfit o,int i,Dps hit){if(hit.dps<=0)return hit;
 var target=monster(i);
 var c=choices();
 double ticks=hit.expectedSpeedTicks;
 if(moving(i))ticks+=delay;
 else if(toa().contains(Toa.SLOW))ticks++;
 else if(party()==1&&target.startsWith("great olm")){if(hit.attackSpeedTicks==5)ticks=cycleTicks(target,1,c);
  if(c.cox("Solo Olm")==3)ticks++;}
 else if(group.request.fight.is("tob")&&hit.attackSpeedTicks>0)ticks=theatreTicks(target,c,hit.attackSpeedTicks,o.getStyle().isMelee(),ticks);
 if(ticks==hit.expectedSpeedTicks)return hit;
 var engine=engine(i);
 double pet=engine.support(o).contains(SupportSpell.THRALL)?engine.thrall().getDps():0;
 return hit.withExtraDps(-pet).withExpectedSpeed(ticks).withExtraDps(pet);}

static double theatreTicks(String name,FightChoices choices,int speed,boolean melee,double expected){
 // Average attack starts in each ten-tick form over possible cooldown offsets at a switch.
 if(name.startsWith("nylocas vasilias ")){int attacks=0,delay=choices.cox("Delay");
  for(int offset=0;offset<speed;offset++)attacks+=1+(9-max(delay,offset))/speed;
  return expected+(10.0*speed/attacks-speed);}
 // Screech covers the last quarter. Two eight-tick turns fit four whip or eight pipe
 // attacks, but a safe five-tick rotation alternates one and two hits.
 if(speed!=5)return expected;
 if(name.equals("xarpus"))return expected+(choices.cox("Xarpus")==1?0:melee?1.0/3:1.0/12);
 if(melee&&name.equals("verzik vitur (phase 2)"))return expected+(choices.cox("Verzik")==1?1.0/3:3);
 return expected;}

static double cycleTicks(String name,int party,FightChoices choices){if(party!=1||choices.cox("Solo Olm")==2)return 5;
 if(name.equals("great olm (melee hand)"))return 16.0/3;
 return name.equals("great olm (mage hand)")&&choices.cox("Solo Olm")!=1?6:5;}

private boolean allows(Outfit set,int i){var cls=EngineAccess.classOf(set);
 int ice=choices().cox("Ice");
 if(ice>0&&monster(i).startsWith("ice demon"))return ice==2?cls==Combat.RANGED:cls==Combat.MAGIC&&set.getSpell()!=null&&set.getSpell().getLowerName().equals("fire surge");
 return cls!=null&&targets.get(i).allows(cls);}

public double dps(Outfit set,int i,Specials status){var engine=engine(i);
 var held=set.getWeapon();
 var target=monster(i);
 var cls=EngineAccess.classOf(set);
 if(crumble&&i==1&&!engine.crumble(set)||!ArchiveAdds.allows(engine.monster.getId(),held,set.getSpell(),cls))return 0;
 var tab=EngineAccess.tabType(set);
 var pick=group.honoured.get(i);
 var weapon=pick==null?null:choices().weapons.get(group.catalog.get(i));
 if(!allows(set,i)||pick!=null&&pick!=tab||weapon!=null&&weapon!=(held==null?0:held.getId()))return 0;
 if(specsOff&&pick==null&&"ocellus (phase 2)".equals(target)&&cls!=Combat.RANGED&&!searched.get(i).setups.getOrDefault(Combat.RANGED,List.of()).isEmpty())return engine.dps(set,status)/100;
 // After a failed pick, compare a remaining Crumble cast using its actual hit chance.
 if(!crumble&&engine.crumble(set))return engine.stats(set).primaryDps;
 // Price slower attacks per Nylocas, without overwhelming the other rooms when switches are tight.
 if(specsOff&&!raw&&FightSearch.wave(target)&&engine.protectedSetup(set)){var hit=engine.stats(set);
  double hp=group.cap[i],rate=hit.primaryDps;
  return rate/(1+rate*FightSearch.waveCost(hit,hp)/hp);}
 var c=choices();
 if(Maiden.TARGET.equals(target)){
  // A setup borrowed from another room must still use a spell from the freezer search.
  if(c.freeze&&searched.get(i).of(Style.Type.MAGIC).stream().noneMatch(s->s.loadout.getSpell()==set.getSpell()))return 0;
  if(specsOff&&pick==Style.Type.RANGED&&weapon==null&&c.cox("Crabs")==1&&held!=null&&"chinchompa".equals(held.getSubcategory()))return engine.dps(set,status)*10;
  return Maiden.rate(set,engine,specsOff,c,party());}
 if(target.equals("xarpus")&&c.cox("Xarpus")==2&&cls!=Combat.RANGED)return 0;
 if(target.startsWith("vanguard")&&specsOff&&!raw&&c.cox("Vanguards")==1){double gap=group.cap[i]*(c.scale(party())<5?.4:1.0/3);
  return engine.dps(set,status)*min(1,gap/2/max(1,engine.stats(set).getMaxHit()));}
 if(moving(i)||target.startsWith("nylocas vasilias ")||target.equals("xarpus")||target.equals("verzik vitur (phase 2)")||target.startsWith("great olm")&&party()==1)return engine.protectedSetup(set)?cycle(set,i,engine.stats(set,status)).dps:0;
 // One timer pauses between crystals, so compare their combined active time. Price overruns only during switch selection.
 if(specsOff&&target.equals("glowing crystal (normal)")){double rate=engine.dps(set,status);
  double time=group.work[i]/rate;
  return group.work[i]/(time+max(0,time-40));}
 if(status.isAny())return timed(set,i,status);
 return group.request.rates.computeIfAbsent(engine,k->new HashMap<>()).computeIfAbsent(set,o->timed(o,i,status));}

private double timed(Outfit o,int i,Specials status){var e=engine(i);
 if(!toa().contains(Toa.SLOW))return e.dps(o,status);
 // Keep whole attacks against puzzle enemies and swarms.
 if(e.utility()||EngineAccess.baboon(targets.get(i).monster)){double speed=e.stats(o).expectedSpeedTicks;
  return e.dps(o,status)*speed/(1+speed);}
 return e.protectedSetup(o)?cycle(o,i,e.stats(o,status)).dps:0;}

public double[] spec(Outfit held,int i,Specials status){if(crumble&&i==1||freeze(i)||engine(i).utility()||engine(i).monster.getId()==16687||!allows(held,i))return new double[3];
 var hit=engine(i).spec(held,status);
 if(hit[0]>0&&toa().contains(Toa.SLOW))hit[0]+=.6;
 return hit;}

/**
 * The specials the searches planned, then every spec weapon the account may use in each class a target allows.
 * Locked slots keep the worn items, so a locked weapon slot switches to no spec weapon.
 */
public List<Outfit>specs(Outfit initial){if(!limits.killSpecials||specsOff)return List.of();
 var held=planned.stream().map(special->EngineAccess.specOutfit(initial,special)).filter(Objects::nonNull).collect(toList());
 for(int i=0;i<targets.size()&&!stop.getAsBoolean();i++){for(var cls:Combat.values()){if(targets.get(i).allows(cls))held.addAll(engine(i).specOutfits(initial,cls,stop));}}
 var locked=limits.locks.keySet();
 // At Tekton even guaranteed misses can still drain.
 return held.stream().distinct().filter(h->limits.styles.contains(EngineAccess.tabType(h))).filter(h->locked.stream().allMatch(slot->Objects.equals(h.get(slot),initial.get(slot))))
 .filter(h->special(h)!=null&&(!worst()||special(h).getDrain()==SpecialAttack.Drain.NONE||guaranteed(h,0)||tekton()&&special(h).getDrain()==SpecialAttack.Drain.BANDOS_GODSWORD)).collect(toList());}

/** The spec weapon's special, from the first target it can be used on; null if none. */
SpecialAttack special(Outfit held){return specials.computeIfAbsent(held,h->searched.stream().map(target->target.engine.special(h)).filter(Objects::nonNull).findFirst()).orElse(null);}

public List<Outfit>variants(int i,Outfit used,Outfit held){if(held.getStyle().isMelee()&&monster(i).endsWith("warden (core-ejected)")){var core=FightPlan.switchTo(used,held,Set.of(Slot.WEAPON),limits.locks.keySet());
  if(core!=null&&special(core)!=null)return List.of(held,core);}
 return List.of(held);}

public int energy(Outfit held){return special(held).energy;}

public double dawn(int uses,double interval,double regen){return dawn(choices().cox("Dawn"),party(),uses,interval,regen);}

// Earliest finish with two specials each on the first pass, then one per pass. Auto assumes first.
static double dawn(int order,int party,int uses,double interval,double regen){if(order==6||order>party)return Double.POSITIVE_INFINITY;
 int ahead=max(0,order-1);
 if(uses<=2)return interval*(2*ahead+uses);
 double charged=Math.ceil((35*uses-100)/10.0)*10/regen;
 return max(charged,(uses-1)*party*interval)+(ahead+1)*interval;}

public boolean worst(){return limits.drainSpecs==DrainSpecs.ALL_MISS;}

private boolean tekton(){return monster(0).startsWith("tekton (");}

private boolean custom(){return group!=null&&group.request.fight.is("cox")&&choices().cox("Custom team")==1;}

public int players(int i){return team==null&&group.hits()==null&&targets.get(i).split&&!custom()?max(1,party()):1;}

private List<FightPlan.Spec>team;

public List<FightPlan.Spec>team(){return team==null?List.of():team;}

/** Each teammate opens at the first legal phase per health bar. Estimate rolls at the player's levels with
 * the charged weapon alone, independently of the player's locks, ownership, inventory and personal specials. */
void assign(FightChoices c,String key){team=new ArrayList<>();
 if(!limits.killSpecials||limits.drainSpecs!=DrainSpecs.EXPECTED)return;
 int left=min(8,party())-1;
 int[] counts=key==null?new int[]{c.teamRalos,c.teamMaul,0,c.teamBgs}:new int[]{c.cox(key+"Ralos"),c.cox(key+"Maul"),c.cox(key+"DWH"),c.cox(key+"BGS")};
 int[] ids={28922,21003,13576,11804};
 if(Arrays.stream(counts).sum()>left)group.notes.add(Fights.tip("extra"));
 var landed=new HashMap<String,Specials>();
 for(int k=0;k<ids.length;k++){int n=min(counts[k],left);
  if(n<=0)continue;
  left-=n;
  var held=new Outfit();
  held.set(Slot.WEAPON,group.engine.data.findItem(ids[k]));
  held.setStyle(Style.parse(held.getWeapon().getStyles().get(0)));
  var seen=new HashSet<String>();
  for(int i=0;i<group.n;i++)if(!targets.get(i).label.startsWith("P2 ")&&!targets.get(i).label.endsWith(" scarab")&&group.bar[i]!=null&&targets.get(i).split&&allows(held,i)&&!targets.get(i).crystal()&&seen.add(group.bar[i])){team.add(new FightPlan.Spec(held,i,n,true));
   String bar=group.bar[i];
   var m=engine(i).monster;
   var d=landed.getOrDefault(bar,Specials.NONE);
   for(int a=0;a<n;a++){var before=d.apply(m);
    if(before.getDefenceLevel()==before.getDefenceFloor()){if(!group.notes.contains(WARNING))group.notes.add(WARNING);
     break;}
    d=landed(held,d,30);
    if(k==0)d=landed(held,d,0);}
   landed.put(bar,d);}}}

private static final String WARNING=Fights.tip("redundant");

public int hands(){return monster(0).equals("great olm (melee hand)")?(int)targets.get(0).count(choices().scale(party())):1;}

public Specials team(int i){if(i!=0||!custom()||limits.drainSpecs!=DrainSpecs.EXPECTED||hands()==1&&!tekton())return Specials.NONE;
 var c=choices();
 int others=max(0,party()-1),mauls=min(c.cox("Mauls"),others);
 int hammers=min(c.cox("Hammers"),others-mauls);
 return Specials.builder().elderMaul(mauls).dragonWarhammer(hammers).bandosGodswordDamage(30*min(c.cox("BGS"),others-mauls-hammers)).build();}

public Specials missed(Outfit held,int i,Specials status,int misses){if(!tekton())return status;
 boolean hammer=guaranteed(held,i);
 if(!hammer&&special(held).getDrain()!=SpecialAttack.Drain.BANDOS_GODSWORD)return status;
 int def=status.apply(engine(i).monster).getDefenceLevel(),left=def;
 while(misses-->0)left-=hammer?left/20:10;
 return status.withBandosGodswordDamage(status.getBandosGodswordDamage()+def-max(0,left));}

public boolean guaranteed(Outfit held,int i){if(!tekton())return false;
 var name=special(held).getName();
 return name.equals("Dragon warhammer")||name.equals("Elder maul");}

public Specials landed(Outfit held,Specials status,double damage){return limits.drainSpecs==DrainSpecs.DAMAGE_ONLY?status:status.landed(special(held).getDrain(),(int)Math.round(damage));}

public double regen(Outfit set){return EngineAccess.regen(set);}}}

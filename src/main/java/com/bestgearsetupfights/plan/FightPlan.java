package com.bestgearsetupfights.plan;

import static com.bestgearsetupfights.data.Slot.AMMO;

import static java.lang.Math.min;
import static java.lang.Math.max;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.function.*;
import lombok.*;

/**
 * Whole-fight plans for one group of a fight: one worn (base) setup and the inventory switches that minimise the
 * summed time to deal each phase's damage, with the special attacks one fight's energy pays for. A static pre-fight
 * plan. {@link FightPlanner} feeds it from the engine; this class only sees outfits and the numbers a
 * {@link Model} gives.
 */
@lombok.experimental.UtilityClass public class FightPlan{
String names(Collection<Gear>items){return items.stream().map(Gear::getName).collect(java.util.stream.Collectors.joining(", "));}
/** Seconds standing for "nothing damages this phase"; finite so the greedy can still rank the fixes. */
private final double NEVER=1e9;

@Value private static class Outcome{
Specials status;
double damage;}

private final Map<Outcome,Double>FRESH=Map.of(new Outcome(Specials.NONE,0),1.0);
/** Worn setups tried, the fastest alone over the whole fight, so long fights stay bounded. */
private final int WORN_TRIED=40;
/** Worn setups, the fastest without specials, that specials are planned for. */
private final int SPEC_WORN=2;
/** A plan going in dressed for its first phase is kept while at most this much slower than the fastest. */
private final double DRESSED_SLACK=1.05;
final Set<Slot>HELD=Collections.unmodifiableSet(EnumSet.of(Slot.WEAPON,Slot.SHIELD,AMMO));
/** Allows any items: no budget or risk limit, so a plan's switches depend only on its slots. */
public final Predicate<Collection<Gear>>ANY=items->true;


/** A planned group: the setup to wear, the switch items to carry and the setup used in each phase. */
@Value public static class Plan{
public Outfit initial;
public Outfit getWorn(){return initial;}
/** Switch items, in the order they were chosen. */
public List<Gear>carried;
/** The other stack already available from this base, in the quiver or worn on entry. */
@With public Gear freeAmmo;
/** Per phase: the setup used, the worn one when it needs no switch. */
public List<Outfit>used;
/** Per phase: seconds to deal its work, infinite when nothing damages it. */
public double[] seconds;
/** Special attacks used, by weapon and phase. */
public List<Spec>specs;
/** Percent of special attack energy the specials are planned from: a full bar, or what one kill regenerates. */
@With public double energy;

/** Each item carried into the fight takes one switch slot. */
public int getSlots(){return carried.size();}

/** Seconds over the phases something damages. */
public double getTotal(){return Arrays.stream(seconds).filter(Double::isFinite).sum();}

/** Every setup the fight uses: each phase's, then each special attack's. */
public List<Outfit>outfits(){var outfits=new ArrayList<>(used);
 specs.forEach(spec->outfits.add(spec.held));
 return outfits;}

/** The items switched in for this phase: as many as the clicks to equip them. */
public List<Gear>switches(int phase){return switches(used.get(phase));}

List<Gear>switches(Outfit set){var in=changed(initial,set);
 in.remove(freeAmmo);
 return in;}}

/** A special attack used in a phase: the worn setup holding the spec weapon, and how often. */
@Value @AllArgsConstructor public static class Spec{
public Outfit held;
public int phase;
public int uses;
/** Its stat drain is counted: on this phase and the later ones on the same health bar. */
boolean drain;
/** Zero-based Sotetseg third, or zero in other rooms. */
public int third;

public Spec(Outfit held,int phase,int uses,boolean drain){this(held,phase,uses,drain,0);}}

/** The fight's damage numbers, each asked once per distinct input. */
public interface Model{
/** A setup's DPS in a phase after these drains landed; 0 when it may not attack it. */
double dps(Outfit set,int phase,Specials status);

/** Seconds, expected weapon damage, chance of any hit, then optional independent damage and chance of two drains. */
double[] spec(Outfit held,int phase,Specials status);

/** The spec weapons to consider, each held with the worn setup's armour. */
List<Outfit>specs(Outfit initial);

/** Alternative special attack outfits from gear already packed for this phase. */
default List<Outfit>variants(int phase,Outfit used,Outfit held){return List.of(held);}

/** ToA settings and compact core index. No exposure windows outside Wardens. */
default Set<Toa>toa(){return Set.of();}
default Set<Slot>locked(){return Set.of();}
default boolean shield(int i){return false;}
default boolean wardens(){return false;}
default boolean finale(){return false;}
default int core(){return-1;}
default ArchiveTiming archive(){return null;}
default Dps stats(Outfit o,int i){return Dps.ZERO;}

/** Percent of energy one special attack costs. */
int energy(Outfit held);

/** Players using the same opener on this target, whose HP is already split between them. */
default int players(int phase){return 1;}

default boolean sote(int phase){return false;}
default double dawn(int uses,double interval,double regen){return 0;}

/** Attack speed in ticks at Bloat, zero elsewhere. */
default int bloat(Outfit set,int phase){return 0;}

/** Expected teammate drains for one Theatre phase or maze interval. */
default Specials team(int phase,int third){return Specials.NONE;}

/** Repetitions of the first two targets (Olm's hands) before completing this room. */
default int hands(){return 1;}

/** Drains supplied by other players before any of our own attacks. */
default Specials team(int phase){return Specials.NONE;}

/** Assigned teammates making one attempt each, without using our energy or dealing our damage. */
default List<Spec>team(){return List.of();}

/** Tekton's partial Defence reduction per missed special. */
default Specials missed(Outfit held,int phase,Specials status,int misses){return status;}

/** Whether this weapon can claim the room's one guaranteed opening hit. */
default boolean guaranteed(Outfit held,int phase){return false;}

/** Treat all non-guaranteed drain attempts as misses. */
default boolean worst(){return false;}

/** The drains after one more landed special that dealt this damage. */
Specials landed(Outfit held,Specials status,double damage);

/** Percent of energy regenerated per second in this setup. */
double regen(Outfit set);}

/**
 * The fastest plan from an allowed candidate worn setup, damaging the most phases first; null if none is allowed,
 * nothing damages any phase or it was cancelled. From each, greedily carry the switch saving the most seconds per
 * inventory slot, and again the most seconds, until none fits or helps. A switch is all of another candidate, its
 * weapon, shield and ammunition, or the best few of its items put on the worn setup (see {@link Search#options});
 * a phase uses a switch only if it changes at most that phase's Max switches items. Each plan's first-phase setup is
 * planned as worn too, and when a plan goes in dressed for its first phase (see {@link #dressed}) at most
 * {@link #DRESSED_SLACK} times the fastest plan's time, only those are kept. Ties keep the faster worn setup,
 * after fewer slots. The fastest of those then carry up to
 * two spec weapons, each in the slots it needs and only when it saves a second: uses are added where they save the
 * most while the energy lasts, walking the phases in their listed order. A spec weapon is used in a phase only if
 * its switch from the worn setup changes at most that phase's Max switches items, so none where it is 0 unless the
 * worn weapon's own. With {@code oneKit}, the phases' setups of one combat class (melee, ranged, magic), the worn
 * one among them, wear the same items in every slot but the weapon, shield and ammunition, so each class is one kit
 * to carry with the weapons its phases need. Special attack switches aren't setups to this.
 *
 * @param work hitpoints to deal in each phase
 * @param bar each phase's health bar, see {@link Fights.Target#getBar()}
 * @param cap the most one special attack can deal in each phase: one target's work
 * @param fullBar the fight starts with full energy and regenerates more, rather than having only what one fight
 *     regenerates
 * @param slots free inventory slots; 0 plans one set of items (attack style or spell changes stay free)
 * @param limits per phase, the most items its setup may change from the worn one; 0 keeps the worn items
 * @param locked slots never switched
 * @param allowed whether these distinct items, worn, carried and loaded, may be taken together
 */
public Plan plan(List<Outfit>candidates,double[] work,String[] bar,double[] cap,Model model,boolean fullBar,int slots,int[] limits,Set<Slot>locked,Predicate<Collection<Gear>>allowed,BooleanSupplier stop,boolean oneKit){var specs=new Specs(work,bar,cap,model,fullBar,limits);
var pool=new ArrayList<>(new LinkedHashSet<>(candidates));
var initial=new ArrayList<>(pool);
initial.sort(Comparator.comparingDouble(set->Arrays.stream(specs.alone(set)).sum()));
var search=new Search(pool,specs::alone,limits,locked,stop,oneKit?EngineAccess::classOf:null);
var plans=new ArrayList<Plan>();
for(var set:initial.subList(0,min(WORN_TRIED,initial.size()))){if(stop.getAsBoolean())return null;
 if(allowed.test(items(set))){Plan plan=search.best(set,slots,allowed);
  plans.add(plan);
  // The fight starts in the first phase's setup, so it is tried worn too.
  var first=plan.used.get(0);
  if(!first.equals(set)&&allowed.test(items(first)))plans.add(search.best(first,slots,allowed));}}
// Going in dressed for the first phase, when a plan is and costs little more time; the fastest of those.
// The slack is on the time of the phases something damages, not on a dead phase's placeholder.
double limit=plans.stream().min(Comparator.comparingDouble(Plan::getTotal)).map(plan->plan.getTotal()+Arrays.stream(plan.seconds).map(FightPlan::real).sum()*(DRESSED_SLACK-1)).orElse(0.0);
if(plans.stream().anyMatch(plan->dressed(plan)&&plan.getTotal()<=limit))plans.removeIf(plan->!dressed(plan)||plan.getTotal()>limit);
plans.sort(Comparator.comparingDouble(Plan::getTotal).thenComparingInt(Plan::getSlots));
Plan best=null;
for(var plain:plans.subList(0,min(SPEC_WORN,plans.size()))){
 // Only the spec weapons that help the plan as it is.
 var weapons=new LinkedHashSet<>(model.specs(plain.initial));
 weapons.removeIf(held->specs.allocate(forSpecs(plain,List.of(held)),List.of(held)).isEmpty());
 Plan current=plain.withEnergy(specs.energy(plain));
 // Without a limit on the items the switches depend only on the slots left.
 var switched=new HashMap<Integer,Plan>();
 var chosen=new ArrayList<Outfit>();
 for(int round=0;round<2;round++){Plan found=null;
  Outfit add=null;
  for(var weapon:weapons){var held=new ArrayList<>(chosen);
   held.add(weapon);
   var extra=new LinkedHashSet<Gear>();
   var taken=new LinkedHashSet<Gear>();
   for(var set:held){extra.addAll(changed(plain.initial,set));
    taken.addAll(items(set));}
   Predicate<Collection<Gear>>both=items->{var all=new LinkedHashSet<>(items);
    all.addAll(taken);
    return allowed.test(all);};
   int left=slots-extra.size()+(extra.contains(forSpecs(plain,held).freeAmmo)?1:0);
   if(chosen.contains(weapon)||left<0||!both.test(items(plain.initial))||stop.getAsBoolean())continue;
   Plan regular=allowed==ANY?switched.computeIfAbsent(left,k->search.best(plain.initial,k,both)):search.best(plain.initial,left,both);
   Plan gear=forSpecs(regular,held);
   if(extra.contains(gear.freeAmmo)){if(held.stream().anyMatch(h->gear.freeAmmo.equals(h.get(AMMO))&&pouch(gear.initial,h)==null))continue;
    extra.remove(gear.freeAmmo);}
   extra.addAll(gear.carried);
   if(extra.size()>slots)continue;
   var uses=specs.allocate(gear,held);
   Plan plan=new Plan(gear.initial,new ArrayList<>(extra),gear.freeAmmo,gear.used,specs.seconds(gear.used,uses),uses,specs.energy(gear));
   if(!uses.isEmpty()&&(dressed(plan)||!dressed(plain))&&(found==null||faster(found,plan)==plan)){found=plan;
    add=weapon;}}
  if(found==null||found.getTotal()>current.getTotal()-1)break;
  current=found;
  chosen.add(add);}
 best=best==null?current:faster(best,current);}
if(best==null||stop.getAsBoolean()||Arrays.stream(best.seconds).allMatch(seconds->real(seconds)==0))return null;
for(int i=0;i<work.length;i++)best.seconds[i]=real(best.seconds[i])>0?best.seconds[i]:Double.POSITIVE_INFINITY;
return best;}

/**
 * Whether the plan goes in wearing its first phase's setup: every slot the same, except the weapon and ammunition
 * when the worn setup holds an offhand that the first phase's (two-handed) weapon takes off, so it isn't carried.
 */
boolean dressed(Plan plan){var first=plan.used.get(0);
boolean offhand=plan.initial.get(Slot.SHIELD)!=null&&first.get(Slot.SHIELD)==null;
return Arrays.stream(Slot.values()).allMatch(slot->Objects.equals(plan.initial.get(slot),first.get(slot))||offhand&&HELD.contains(slot));}

/** The plan with the lower total, the first on ties unless the other needs fewer slots. */
private Plan faster(Plan first,Plan other){double a=first.getTotal(),b=other.getTotal();
return b<a||b==a&&other.getSlots()<first.getSlots()?other:first;}

/** The seconds, or 0 for the placeholder of a phase nothing damages. */
private double real(double seconds){return seconds<NEVER/2?seconds:0;}

/** Phase times with special attacks, on memoised damage numbers. */
@RequiredArgsConstructor static final class Specs{
private final double[] work;
private final String[] bar;
private final double[] cap;
private final Model model;
private final boolean fullBar;
private final int[] limits;
private final Map<List<Object>,Double>rates=new HashMap<>();
private final Map<List<Object>,double[]>thrown=new HashMap<>();
private final Map<Outfit,double[]>memo=new HashMap<>();
private Core core;
int repair;
/** Costs for the chosen rotation only. A dose can expire between core exposures. */
final Map<Spec,String> costs=new HashMap<>();

// The switch search may have used selection penalties. Reprice the final kit without them.
void prepare(Plan plan,List<Outfit>kit){rates.clear();
 memo.clear();
 int i=model.core();
 if(i<0)return;
 core=new Core(model,i,work[i]);
 core.prepare(plan,kit,limits[i]);}

void describe(Plan plan,List<String>notes){if(core!=null&&Double.isFinite(plan.seconds[core.index]))core.time(plan.used.get(core.index),plan.specs,notes,null);}

/** Each phase's seconds in a setup worn throughout, without specials; memoised. */
double[] alone(Outfit set){return memo.computeIfAbsent(set,o->rotate(Collections.nCopies(work.length,o),List.of(),100,true,null).seconds);}

/**
 * A landed drain changes both the damage left to do and the rate at which it is dealt. Keep those outcomes
 * together until the phase ends, then carry only the drains forward to the next phase on the same bar.
 */
double[] seconds(List<Outfit>used,List<Spec>specs){return rotate(used,specs,100).seconds;}

@Value static class Rotation{
 public double[] seconds;
 public double left;}

private int parts(int i){return model.sote(i)?3:1;}

/** Play each fresh pair of hands separately, pooling their times back onto the two displayed rows. */
Rotation rotate(List<Outfit>used,List<Spec>specs,double energy){return rotate(used,specs,energy,false,null);}

// Score each candidate independently. Only price extra shields and cross-phase credits
// with a complete kit, or a bad grounded attack can cost a good flying weapon its spot.
// On the final raid pass, retain cross-phase damage before individual attacks and drains.
Rotation rotate(List<Outfit>used,List<Spec>specs,double energy,boolean alone,double[] adjusted){double[] seconds=new double[work.length];
 boolean guaranteed=false;
 int ejected=model.core();
 double entry=energy;
 var bars=new HashMap<String,Map<Outcome,Double>>();
 var allies=model.team();
 var archive=model.archive();
 int pairs=specs.isEmpty()?1:model.hands();
 int extra=2*(pairs-1);
 for(int j=0;j<work.length+extra;j++){int i=j<extra?j%2:j-extra;
  int rounds=i<2?pairs:1;
  for(int third=0;third<parts(i);third++){double hp=work[i]/rounds/parts(i),start=seconds[i],last=0,dawn=0;
  boolean censer=(i==2||work.length==1)&&archive!=null&&archive.censer!=0;
  // A charged sword hits Ezekiel for the damage needed to charge it.
  if(!alone&&i==0&&archive!=null&&archive.swords>0&&rate(used.get(1),1,Specials.NONE)>0)hp-=archive.swords;
  if(i==2&&archive!=null){energy=min(100,energy+archive.ancient);
   if(!alone&&seconds[1]<NEVER)hp-=archive.credit;}
  if(adjusted!=null&&(archive!=null||repair>0))adjusted[i]=hp;
  if(i==ejected&&rate(used.get(i),i,Specials.NONE)>0){if(core==null)core=new Core(model,i,work[i]);
   seconds[i]=core.time(used.get(i),specs,null,null);
   continue;}
  // At the anvil Tekton heals, but Defence drains persist. Allow recharge before he re-engages.
  if(i==1&&repair>0){energy=min(100,energy+repair*model.regen(used.get(0)));
   start=seconds[i]=repair;}
  var states=bars.getOrDefault(bar[i],FRESH);
  var team=model.team(i,third);
  if(!team.isAny())team=model.team(i);
  if(team.isAny()&&states==FRESH){states=Map.of(new Outcome(team,0),1.0);
   guaranteed|=team.getDragonWarhammer()+team.getElderMaul()>0;}
  // An on-time Bloat down fits starts at ticks 0 through 20 (five scythe or six whip
  // attacks). Compare their damage over the same 24 active ticks, excluding the walk.
  int ticks=model.bloat(used.get(i),i),finishers=0;
  double slot=ticks>0?14.4/(1+20/ticks):0,cooldown=0;
  for(int s=-allies.size();s<specs.size();s++){boolean ally=s<0;
   var spec=ally?allies.get(s+allies.size()):specs.get(s);
   if(spec.phase!=i||spec.third!=third)continue;
   // Spread uses over the hands, leaving any remainder for later hands to allow regeneration.
   int count=ally?1:rounds==1?spec.uses:(spec.uses+j/2)/rounds;
   if(count==0)continue;
   if(staff(spec.held.getWeapon()))dawn=model.dawn(count,attack(spec.held,i,Specials.NONE)[0],model.regen(used.get(i)));
   if(!ally)energy-=count*model.energy(spec.held);
   if(energy<0){if(spec.drain)energy=Double.NEGATIVE_INFINITY;
    last=attack(spec.held,i,Specials.NONE)[0];}
   for(int use=0;use<count;use++){boolean finish=slot>0&&!spec.drain&&attack(spec.held,i,Specials.NONE)[0]>slot;
    if(finish)finishers++;
    // Tekton guarantees one hammer or maul across the team and both stances.
    boolean first=!guaranteed&&model.guaranteed(spec.held,i);
    // Each ally opens once. Their censer use is independent of ours.
    boolean boosted=censer&&archive.matches(spec.held);
    if(boosted&&!ally)censer=false;
    guaranteed|=first;
    var next=new LinkedHashMap<Outcome,Double>();
    for(var state:states.entrySet()){var before=state.getKey();
     double chance=state.getValue();
     if(before.damage>=hp){next.merge(before,chance,Double::sum);
      continue;}
     double[] hit=attack(spec.held,i,before.status);
     boolean max=boosted&&hit.length>5&&hit[5]>0&&hit[2]>0;
     double cost=finish?slot:max?2.4:hit[0];
     if(!ally)seconds[i]+=chance*cost;
     if(finish)cooldown+=chance*(hit[0]-cost);
     double independent=hit.length>3&&hit[0]>0?hit[3]*cost/hit[0]:0;
     double p=max(0,min(1,hit[2]));
     double both=hit.length>4?min(p,hit[4]):0;
     double landed=p>0?min(cap[i],hit[1]/(p+both)):0;
     if(max){
      // Ralos: max the first throw only. The second rolls against lowered Defence.
      if(both>0){both=min(1,both*(1+Math.sqrt(1-p))/p);
       independent+=hit[5]/2-landed;}else landed=hit[5];
      p=1;}
     // Simultaneous drain attempts roll independently against the same starting defence.
     // Apply each hit, but average damage across players to match the phase's share of HP.
     // The team shares Tekton's guaranteed hit even when ignoring the stat drain.
     int n=ally?spec.uses:spec.drain||first?model.players(i):1;
     var status=before.status;
     // Each player lands zero, one or two throws. Update high counts first to keep
     // this player's rolls separate from the rest of the team's.
     int hits=both>0?2:1;
     double[] odds=new double[n*hits+1];
     int certain=first&&p>0?1:0;
     if(spec.drain&&model.worst())p=both=0;
     odds[certain]=chance;
     for(int player=certain+1;player<=n;player++){for(int k=player*hits;k>=0;k--)odds[k]=odds[k]*(1-p)+(k>0?odds[k-1]*(p-both):0)+(k>1?odds[k-2]*both:0);}
     for(int k=0;k<odds.length;k++){if(k>0&&spec.drain)status=model.landed(spec.held,status,landed);
      double weight=odds[k];
      // Bound the number of outcomes for large teams with repeated drains.
      if(weight>(n==1?0:1e-12)){double damage=ally?0:min(cap[i],independent+landed*k/n);
       var after=spec.drain&&k<n&&hit[0]>0?model.missed(spec.held,i,status,n-k):status;
       next.merge(new Outcome(after,before.damage+damage),weight,Double::sum);}}}
    states=next;}}
  if(states!=FRESH&&bar[i]!=null&&!model.sote(i)){var carried=new LinkedHashMap<Outcome,Double>();
   states.forEach((outcome,chance)->carried.merge(new Outcome(outcome.status,0),chance,Double::sum));
   bars.put(bar[i],carried);}
  for(var state:states.entrySet()){var outcome=state.getKey();
   double left=hp-outcome.damage;
   if(left<=0)continue;
   double rate=rate(used.get(i),i,outcome.status);
   if(slot>0)rate*=ticks*.6/slot;
   if(rate<=0){seconds[i]=NEVER;
    break;}
   if(censer&&archive.matches(used.get(i))){seconds[i]+=state.getValue()*2.4;
    left=max(0,left-model.stats(used.get(i),i).maxHit);}
   seconds[i]+=state.getValue()*min(NEVER,left/rate);}
  if(archive!=null){
   // Dodges can fund later damage specials, never an opening drain.
   if(i==0&&seconds[i]<NEVER)energy+=archive.dodges;
   if(!alone&&i==1&&archive.shield>0&&seconds[0]<NEVER&&seconds[1]>ArchiveTiming.WINDOW&&seconds[1]<NEVER){double rate=rate(used.get(0),0,Specials.NONE);
    double shields=(Math.ceil(seconds[1]/ArchiveTiming.WINDOW)-1)*archive.shield;
    if(adjusted!=null)adjusted[0]+=shields;
    seconds[0]=rate<=0?NEVER:seconds[0]+shields/rate;}}
  // Only one long cooldown (e.g. a crystal halberd) can run into the walk per down.
  if(finishers>0)seconds[i]+=cooldown*max(0,1-Math.ceil(seconds[i]/14.4)/finishers);
  seconds[i]=max(seconds[i],dawn);
  double regen=fullBar?model.regen(used.get(i)):0;
  energy=min(100,energy+regen*real(seconds[i]-start));
  if(last>0&&energy<last*regen)energy=Double.NEGATIVE_INFINITY;}}
 if(!specs.isEmpty()&&(ejected>=0||!model.toa().isEmpty()))energy=balance(entry,used,specs,seconds,adjusted!=null);
 return new Rotation(seconds,energy);}

private double rate(Outfit set,int i,Specials status){return rates.computeIfAbsent(Arrays.asList(set,i,status),k->model.dps(set,i,status));}

/** Energy on entry, or only what regenerates over the plan's setups in a repeated fight. */
double energy(Plan plan){if(fullBar)return plan.energy;
 double energy=0;
 for(int i=0;i<work.length;i++)energy+=model.regen(plan.used.get(i))*real(plan.seconds[i]);
 return min(100,energy);}

private double[] attack(Outfit held,int phase,Specials status){return thrown.computeIfAbsent(Arrays.asList(held,phase,status),k->model.spec(held,phase,status));}

private String price(int cost,int half,int uses){if(half==0)return ""+cost;
 String reduced=cost/2+(cost%2==0?"":".5");
 return half==uses?reduced:half+" x "+reduced+"%, "+(uses-half)+" x "+cost;}

/** Drains are paid on entry. A damage spec can use energy regenerated before its attack starts. */
private double balance(double left,List<Outfit>used,List<Spec>uses,double[] seconds,boolean record){boolean drained=model.toa().contains(Toa.DRAINING);
 int reserve=(model.wardens()||model.finale()&&model.toa().contains(Toa.EXTRA))&&model.toa().contains(Toa.HEAL)?(drained?100:75):0;
 double adren=0;
 boolean dose=model.toa().contains(Toa.ADRENALINE);
 for(int i=0;i<work.length;i++){double regen=fullBar?model.regen(used.get(i)):0;
  if(i==model.core()&&core!=null){
   // The second shield break happens between exposures, not before the first special.
   var bursts=new ArrayList<Double>();
   core.time(used.get(i),uses,null,bursts);
   double charge=model.toa().contains(Toa.DEATH)&&Double.isFinite(core.retract)?15:0;
   double last=0;
   int n=0;
   for(var spec:uses){if(spec.phase!=i)continue;
    int half=0;
    int cost=drained?100:model.energy(spec.held);
    for(int u=0;u<spec.uses;u++){if(n>=bursts.size())return-1;
     double at=bursts.get(n++);
     double factor=dose&&at<150?0.5:1;
     if(factor<1)half++;
     if(at>=core.retract){left+=charge;
      charge=0;}
     left=min(100,left+(at-last)*regen)-factor*cost;
     if(left<reserve*factor)return-1;
     last=at;}
    if(record)costs.put(spec,price(cost,half,spec.uses));}
   double elapsed=core.duration(real(seconds[i]));
   left=min(100,left+(elapsed-last)*regen+charge);
   adren=dose?150-elapsed:0;
   continue;}
  for(var spec:uses){if(spec.phase!=i)continue;
   int cost=drained?100:model.energy(spec.held);
   double interval=attack(spec.held,i,Specials.NONE)[0];
   boolean half=adren>0&&interval*(spec.uses-1)<adren&&left>=(spec.uses*cost+reserve)/2.;
   if(record)costs.put(spec,price(cost,half?spec.uses:0,spec.uses));
   if(half){left-=spec.uses*cost/2.;
    continue;}
   if(cost+reserve>100)return-1;
   left-=spec.uses*cost;
   if(left<reserve&&(spec.drain||left+regen*(real(seconds[i])-interval)<reserve))return-1;}
  adren-=real(seconds[i]);
  if(i+1!=model.core()||i==0||!model.shield(i)||!model.shield(i-1))left=min(100,left+regen*real(seconds[i]));}
 return left;}

/** Add the most useful affordable attack each time, always scoring drains before damage on a target. */
List<Spec>allocate(Plan plan,List<Outfit>held){var best=allocate(plan,held,0);
 int last=work.length-1;
 // A single early hit can crowd out a better combination at Last stand or enrage.
 if(model.finale()&&!best.isEmpty()&&best.get(0).phase<last){var saved=allocate(plan,held,last);
  if(!saved.isEmpty()&&Arrays.stream(seconds(plan.used,saved)).sum()<Arrays.stream(seconds(plan.used,best)).sum())return saved;}
 return best;}

private List<Spec>allocate(Plan plan,List<Outfit>held,int start){List<Spec>best=List.of();
 double total=plan.getTotal();
 while(true){var current=best;
  for(var base:held)for(int i=start;i<work.length;i++)for(int third=0;third<parts(i);third++)for(var weapon:model.variants(i,plan.used.get(i),base)){if(plan.switches(weapon).size()>limits[i])continue;
   var trial=new ArrayList<>(current);
   int uses=1;
   for(var spec:current){if(spec.phase==i&&spec.third==third&&spec.held.equals(weapon)){trial.remove(spec);
     uses+=spec.uses;}}
   int rounds=i<2?model.hands():1;
   boolean drain=(bar[i]!=null||rounds>1)&&model.landed(weapon,Specials.NONE,1).isAny();
   if(drain&&uses*model.energy(weapon)>100*rounds)continue;
   trial.add(new Spec(weapon,i,uses,drain,third));
   trial.sort(Comparator.comparingInt(Spec::getPhase).thenComparingInt(Spec::getThird).thenComparing(s->!s.drain));
   var attempt=rotate(plan.used,trial,energy(plan));
   double sum=Arrays.stream(attempt.seconds).sum();
   if(sum<total-1e-9&&attempt.left>=0){total=sum;
    best=trial;}}
  if(best==current)return best;}}}

/** The switch plans from a worn setup, its options built once and shared by every budget it is planned with. */
@RequiredArgsConstructor static final class Search{
private final List<Outfit>pool;
private final Function<Outfit,double[]>time;
private final int[] limits;
private final Set<Slot>locked;
private final BooleanSupplier stop;
/** A setup's combat class, whose setups share their armour; null for no class, or as the function for no sharing. */
private final Function<Outfit,Object>classes;
private final Map<Outfit,Set<Outfit>>options=new HashMap<>();

/**
 * The faster of the plans that pick switches by seconds saved per slot and by seconds saved.
 */
Plan best(Outfit initial,int slots,Predicate<Collection<Gear>>allowed){var from=options.computeIfAbsent(initial,this::options);
 Plan best=null;
 for(var kind:classes==null?Collections.singletonList(classes):Arrays.asList(classes,null)){for(boolean perSlot:new boolean[]{true,false}){Plan plan=planFrom(initial,from,slots,allowed,perSlot,kind);
   // Planned without sharing, a plan whose classes share their armour anyway is as good.
   if(kind!=null||classes==null||oneKit(plan))best=best==null?plan:faster(best,plan);}}
 // Try wearing the stack before the switch limit is applied. With a tight cap
 // the original plan may not have been able to take the ranged weapon at all.
 if(initial.get(AMMO)==null&&!locked.contains(AMMO)){var ready=armed(initial,best.used);
  if(ready==initial)ready=armed(initial,pool);
  if(ready!=initial&&allowed.test(items(ready))){Plan loaded=best(ready,slots,allowed);
   if(armed(initial,loaded.used).equals(ready))best=faster(best,loaded);}}
 return best;}

private boolean oneKit(Plan plan){var all=new ArrayList<>(plan.used);
 all.add(plan.initial);
 for(var a:all){var cls=classes.apply(a);
  if(cls!=null&&all.stream().anyMatch(b->cls.equals(classes.apply(b))&&!sameArmour(a,b)))return false;}
 return true;}

/**
 * The switches from the worn setup: each candidate whole, its weapon, shield and ammunition, and, for each phase,
 * its items put on the worn setup one at a time while that phase gets faster and its Max switches allow, the
 * weapon first: the best few items when fewer than all may change, and the fewest slots when few are free.
 */
Set<Outfit>options(Outfit initial){var seen=new LinkedHashSet<Outfit>();
 for(var to:pool){var whole=switchTo(initial,to,null,locked);
  if(whole==null)continue;
  seen.add(whole);
  Optional.ofNullable(switchTo(initial,to,HELD,locked)).ifPresent(seen::add);
  var differing=RaidPlanner.differing(initial,whole);
  for(int i=0;i<limits.length;i++){if(limits[i]<=0||differing.size()<=1)continue;
   var picked=EnumSet.noneOf(Slot.class);
   if(differing.contains(Slot.WEAPON))picked.add(Slot.WEAPON);
   for(var current=switchTo(initial,to,picked,locked);current!=null;){seen.add(current);
    Outfit next=null;
    Slot added=null;
    for(var slot:differing){var more=EnumSet.copyOf(picked);
     more.add(slot);
     var trial=picked.contains(slot)?null:switchTo(initial,to,more,locked);
     if(trial!=null&&changed(initial,trial).size()<=limits[i]&&time.apply(trial)[i]<time.apply(next==null?current:next)[i]){next=trial;
      added=slot;}}
    if(next==null)break;
    current=next;
    picked.add(added);}}}
 seen.remove(initial);
 return seen;}

private Plan planFrom(Outfit initial,Set<Outfit>options,int slots,Predicate<Collection<Gear>>allowed,boolean perSlot,Function<Outfit,Object>kind){Gear stored=null;
 double[] now=time.apply(initial).clone();
 Outfit[] used=new Outfit[now.length];
 Arrays.fill(used,initial);
 var carried=new LinkedHashSet<Gear>();
 var taken=new LinkedHashSet<>(items(initial));
 // One spellbook per plan: the worn spell's, else the first switch's.
 var cast=initial.getSpell();
 while(true){Outfit[] pick=null;
  Gear load=null;
  double bestScore=0;
  for(var option:options){for(var trial:onSharedArmour(initial,used,option,kind)){Gear stack=stored==null?pouch(initial,trial):stored;
    Outfit[] next=assign(initial,used,now,trial,kind,stack);
    if(next==null)continue;
    // What the phases it changes bring in, losses of the phases it moves included.
    var added=new LinkedHashSet<Gear>();
    var all=new LinkedHashSet<>(taken);
    double gain=0;
    boolean book=true;
    for(int i=0;i<now.length;i++){if(next[i]!=used[i]){var in=changed(initial,next[i]);
      all.addAll(items(next[i]));
      if(stack!=null&&stack.equals(pouch(initial,next[i])))in.remove(stack);
      added.addAll(in);
      gain+=now[i]-time.apply(next[i])[i];
      var spell=next[i].getSpell();
      book&=cast==null||spell==null||Objects.equals(cast.getSpellbook(),spell.getSpellbook());}}
    added.removeAll(carried);
    all.addAll(added);
    int cost=added.size();
    double score=perSlot?gain/max(1,cost):gain;
    if(carried.size()+cost<=slots&&score>bestScore&&book&&allowed.test(all)){pick=next;
     load=stack;
     bestScore=score;}}}
  if(pick==null||stop.getAsBoolean()){return new Plan(initial,new ArrayList<>(carried),carried.contains(stored)?null:stored,Arrays.asList(used),now,List.of(),100);}
  for(int i=0;i<now.length;i++){if(pick[i]!=used[i]){carried.addAll(changed(initial,pick[i]));
    now[i]=time.apply(pick[i])[i];
    used[i]=pick[i];}}
  // Carry only what a phase uses: a later switch can replace an earlier one and free its slots.
  stored=null;
  var kept=new HashSet<Gear>();
  taken=new LinkedHashSet<>(items(initial));
  cast=initial.getSpell();
  for(var set:used){cast=cast==null?set.getSpell():cast;
   var in=changed(initial,set);
   taken.addAll(items(set));
   if(load!=null&&load.equals(pouch(initial,set))){stored=load;
    in.remove(load);}
   kept.addAll(in);}
  carried.retainAll(kept);}}

/**
 * The switch, and with it its weapon, shield and ammunition on the armour a setup of its class already wears:
 * how two phases of one class come to differ in what they hold alone.
 */
private List<Outfit>onSharedArmour(Outfit initial,Outfit[] used,Outfit set,Function<Outfit,Object>kind){var cls=kind==null?null:kind.apply(set);
 var out=new ArrayList<>(List.of(set));
 for(int i=-1;cls!=null&&out.size()<2&&i<used.length;i++){var wearing=i<0?initial:used[i];
  var held=cls.equals(kind.apply(wearing))&&!sameArmour(wearing,set)?switchTo(wearing,set,HELD,locked):null;
  if(held!=null&&!held.equals(set)&&!held.equals(wearing))out.add(held);}
 return out;}

/**
 * Each phase's setup once this switch is carried: the switch where it is faster and the phase's Max switches
 * allow. Setups of one combat class share their armour, the worn setup's when it is of that class: a phase
 * whose setup of the switch's class wears other armour moves onto the switch's, keeping what it holds if that is
 * faster. Null when the worn setup's armour or a phase's Max switches don't allow that.
 */
private Outfit[] assign(Outfit initial,Outfit[] used,double[] now,Outfit set,Function<Outfit,Object>kind,Gear stored){var cls=kind==null?null:kind.apply(set);
 if(cls!=null&&cls.equals(kind.apply(initial))&&!sameArmour(initial,set))return null;
 int clicks=changed(initial,set).size();
 if(stored!=null&&stored.equals(pouch(initial,set)))clicks--;
 double[] seconds=time.apply(set);
 Outfit[] next=used.clone();
 for(int i=0;i<used.length;i++){boolean fits=clicks<=limits[i];
  if(cls!=null&&cls.equals(kind.apply(used[i]))&&!sameArmour(used[i],set)){var held=switchTo(set,used[i],HELD,locked);
   held=held!=null&&changed(initial,held).size()<=limits[i]?held:null;
   next[i]=!fits?held:held!=null&&time.apply(held)[i]<seconds[i]?held:set;
   if(next[i]==null)return null;}else if(fits&&seconds[i]<now[i]){next[i]=set;}}
 return next;}}

/** A special attack can use the quiver when ordinary phases left it empty. */
private Plan forSpecs(Plan plan,List<Outfit>held){if(plan.freeAmmo!=null)return plan;
Gear stack=pocket(plan.initial,held);
return stack==null||plan.carried.contains(stack)?plan:plan.withFreeAmmo(stack);}

/** Replace one slot without changing a cached outfit. */
Outfit equip(Outfit o,Slot slot,Gear item){var next=o.copy();
next.set(slot,item);
return next;}

/** The stack this weapon actually fires, excluding incidental ammo and loaded darts. */
Gear fired(Outfit o){return Weapons.firesAmmoSlot(o.getWeapon())?o.get(AMMO):null;}

/** A free ammo slot can hold a later ranged weapon's stack from the start. */
Outfit armed(Outfit initial,List<Outfit>choices){if(initial.get(AMMO)==null){for(var o:choices){var ammo=fired(o);
 if(ammo!=null)return equip(initial,AMMO,ammo);}}
return initial;}

/** Dizana's quiver can supply one extra arrow or bolt stack. The normal slot takes priority. */
Gear pouch(Outfit initial,Outfit o){Gear primary=initial.get(AMMO),ammo=fired(o),cape=o.get(Slot.CAPE);
if(primary==null||ammo==null||primary.equals(ammo)||cape==null||!cape.getLowerCombatName().contains("dizana's")||o.getWeapon().getAmmunition().contains(primary.getCombatId()))return null;
var name=ammo.getLowerCombatName();
return name.contains("arrow")||name.contains("bolt")?ammo:null;}

Gear pocket(Outfit initial,List<Outfit>outfits){for(var o:outfits){Gear ammo=pouch(initial,o);
 if(ammo!=null&&outfits.stream().noneMatch(other->ammo.equals(fired(other))&&pouch(initial,other)==null))return ammo;}
return null;}

/** Whether two setups wear the same items in every slot but the weapon, shield and ammunition. */
boolean sameArmour(Outfit a,Outfit b){for(var slot:Slot.values()){if(!HELD.contains(slot)&&!Objects.equals(a.get(slot),b.get(slot)))return false;}
return true;}

/**
 * Worn with to's items in these slots switched in (null for all), with to's style when its weapon is held. Locked
 * slots keep the worn item; null when a two-hander would have to remove a locked shield.
 */
Outfit switchTo(Outfit initial,Outfit to,Set<Slot>slots,Set<Slot>locked){var set=initial.copy();
for(var slot:Slot.values()){if(to.get(slot)!=null&&!locked.contains(slot)&&(slots==null||slots.contains(slot)))set.set(slot,to.get(slot));}
var weapon=set.getWeapon();
if(weapon!=null&&weapon.isTwoHanded()){if(locked.contains(Slot.SHIELD)&&set.get(Slot.SHIELD)!=null)return null;
 set.set(Slot.SHIELD,null);}
if(Objects.equals(weapon,to.getWeapon())){set.setStyle(to.getStyle());
 set.setSpell(to.getSpell());
 set.setLoadedAmmo(to.getLoadedAmmo());}
// A weapon switched in without its ammunition can't fire what the worn setup left in the slot.
Gear ammo=set.get(AMMO);
if(Weapons.firesAmmoSlot(weapon)&&(ammo==null||!weapon.getAmmunition().contains(ammo.getCombatId())))return null;
return set;}

/**
 * An item the fight hands out, as Verzik's P1 does the Dawnbringer: had without owning or carrying it, and never
 * worn going in. The engine allows it only where it is handed out.
 */
boolean given(Gear item){return staff(item)||item!=null&&item.getName().equals("Iron pickaxe (Guardians)");}

private boolean staff(Gear item){return item!=null&&item.getName().equalsIgnoreCase("dawnbringer");}

/** The outfit's items and its loaded ammunition, which the caller's limits count too. */
public List<Gear>items(Outfit set){var items=changed(new Outfit(),set);
if(set.getLoadedAmmo()!=null)items.add(set.getLoadedAmmo());
return items;}

/**
 * Items of to that from doesn't wear in the same slot; from an empty outfit, all of to's items. From the worn
 * setup, the clicks a switch takes: a two-hander replacing weapon and shield is one, going back is two.
 */
List<Gear>changed(Outfit from,Outfit to){var items=new ArrayList<Gear>();
for(var slot:Slot.values()){if(to.get(slot)!=null&&!to.get(slot).equals(from.get(slot)))items.add(to.get(slot));}
return items;}}

package com.bestgearsetupfights.plan;

import static java.lang.Math.*;
import static com.bestgearsetupfights.data.Slot.*;
import static com.bestgearsetupfights.plan.FightPlan.*;

import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.FightPlanner.*;
import com.bestgearsetupfights.supplies.Supplies.Supply;
import java.util.*;
import java.util.function.BooleanSupplier;
import static java.util.stream.Collectors.toList;

/**
 * Plans a raid, where nothing can be fetched between rooms: one setup worn going in and one carried set shared by
 * every group. Each group changes into its own base setup, made only of those items, at the start of its room (free
 * of Max switches), and each target switches at most its Max switches items from that base. Each group is first
 * planned alone with the whole raid's switch slots; the going-in setup is then the group base that plans fastest,
 * and the carried items are dropped, least time lost per slot first, until they fit the raid's switch slots and the
 * mode's limits. A dropped item gives way to the going-in item or another carried one in that slot. Targets then take
 * the fastest switches the carried items allow. The same items are then worn as the first target's setup, as far as
 * the slots allow. Up to two spec weapons can be brought in addition to any handed out. One spellbook serves the
 * raid and locked slots keep the going-in item everywhere. A static pre-fight plan.
 */
final class RaidPlanner{
/** Group bases tried as the going-in setup: those sharing the most items with the other bases. */
private static final int WORN_TRIED=6;
/** Spec weapons kept per role per group, so damage specials cannot crowd drains out of the shortlist or vice versa. */
private static final int SPECS_KEPT=4;
/** At or above this, a target's seconds are FightPlan's placeholder for "nothing damages it". */
private static final double NEVER=1e8;
/** More than any group's targets: a group and target index as one number. */
private static final int TARGETS=1000;

private final List<Prepared>groups;
private final Prepared root;
private final List<Specs>specs=new ArrayList<>();
private final Set<Slot>locked;
private final int limit,capacity;
private final Gear sun;
private final boolean chambers;
private final BooleanSupplier stop;
/** Optional utility spec priced with the kit before trying damage specials. */
private Gear zgs,purple;

private RaidPlanner(List<Prepared>groups,Request request,int reserve,BooleanSupplier stop){this.groups=groups;
	root=groups.get(0);
	chambers="cox".equals(request.fight.raid);
	this.stop=stop;
	locked=request.limits.locks.keySet();
	capacity=request.switchSlots;
	sun=sun(groups);
	limit=max(sun==null?0:1,capacity-reserve);
	if(sun==null&&request.choices.toa.contains(Toa.HEAL))groups.forEach(g->g.model.options=request.choices.option(Toa.HEAL,false).toa);
	forget();}

/** A healing switch counts even when no damaging attack needs it. */
private static Gear sun(List<Prepared> groups){var request=groups.get(0).request;
	if(!request.choices.toa.contains(Toa.HEAL))return null;
	for(var room:groups){if(!room.group.label.equals("Wardens"))continue;
		var weapon=room.engine.sun();
		var lock=request.limits.locks.get(WEAPON);
		if(weapon!=null&& request.switchSlots>0&& request.limits.weaponHands!=WeaponHands.TWO_HANDED&&(lock==null|| lock.itemId==weapon.getId())&& room.allowed.test(List.of(weapon)))return weapon;
		room.notes.add(Fights.tip("keris"));}
	return null;}

/** Each group's times scored afresh, as after its picks change: the phase times keep the damage they found. */
private void forget(){specs.clear();
	for(var g:groups){var room=new Specs(g.work,g.bar,g.cap,g.model,true,g.caps);
		room.repair=10*visits(g);
		specs.add(room);}}

/** The going-in setup, each group's base and each target's setup. */
private static final class State{
final Outfit entry;
final Outfit[] bases;
final Outfit[][] used;
final double[] totals;

State(Outfit entry,int groups){this.entry=entry;
	bases=new Outfit[groups];
	used=new Outfit[groups][];
	totals=new double[groups];}

/** The state with another going-in setup: the same setups, the same items. */
State(State from,Outfit entry){this.entry=entry;
	bases=from.bases.clone();
	used=from.used.clone();
	totals=from.totals.clone();}

double total(){return Arrays.stream(totals).sum();}

/** Every setup the raid uses. */
List<Outfit>sets(){var all=new ArrayList<>(Arrays.asList(bases));
	Arrays.stream(used).forEach(u->all.addAll(Arrays.asList(u)));
	return all;}}

static Result plan(Request request,BooleanSupplier stop){
	// A full kit can crowd out a spec that saves more than the weakest regular switches.
	// Replan each smaller kit independently so a failed trial cannot release a pick in another.
	int trials=request.limits.killSpecials?min(2,request.switchSlots):0;
	Result best=null;
	var order=FightSearch.byStyle(request.party,request.choices);
	for(int reserve=0;reserve<=trials;reserve++){var next=plan(request,reserve,stop);
		if(next==null||stop.getAsBoolean())return null;
		if(best==null||order.compare(next,best)<0)best=next;}
	return best;}

private static Result plan(Request request,int reserve,BooleanSupplier stop){var prepared=new ArrayList<Prepared>();
	for(int g=0;g<request.fight.groups.size();g++){if(!request.choices.excluded.contains(g)){var group=new Prepared(request,g,stop);
			group.model.specsOff=true;
			// Approximate four repair pulses at 1.11-1.33% per visit, pooled in the enraged row.
			if(visits(group)>0)group.work[1]+=.05*visits(group)*Arrays.stream(group.work).sum();
			prepared.add(group);}}
	if(prepared.isEmpty()){return new Result(request.fight,null,null,List.of(),request.switchSlots,List.of(),List.of(),0,List.of("Every group is left out."),List.of());}
	return new RaidPlanner(prepared,request,reserve,stop).plan();}

private static int visits(Prepared g){return g.n==2&&"Tekton".equals(g.group.label)?min(2,g.request.choices.cox("Anvil")):0;}

private boolean stopped(){return stop.getAsBoolean();}

private Result plan(){
	// Each group alone with the whole raid's slots, within its Max switches and within at most two (fewer items to
	// share, often faster once the raid's slots are shared), then again within each spellbook another group needs;
	// the fastest raid of them all. Switches within the Max switches are added from the carried items later. Only the
	// first, within the player's own limits, may drop a style pick that can't fit; the others are tries.
	var options=new ArrayList<List<Plan>>();
	for(int most:new int[]{Integer.MAX_VALUE,2}){var alone=new ArrayList<Plan>();
		var books=new TreeSet<String>();
		for(var g:groups){var plan=g.plan(limit,new ArrayList<>(g.candidates),most,most!=Integer.MAX_VALUE,stop);
			if(stopped())return null;
			alone.add(plan);
			books.addAll(books(plan));}
		// Also seed the raid with the room's damage-first kit. Otherwise losing a fast switch can
		// look like losing a whole style, even when another room already brings a suitable weapon.
		for(int i=0;i<groups.size();i++){var g=groups.get(i);
			if(!g.model.waves())continue;
			var shared=new ArrayList<>(alone);
			g.model.raw=true;
			shared.set(i,g.plan(limit,new ArrayList<>(g.candidates),most,true,stop));
			g.model.raw=false;
			if(shared.stream().flatMap(p->books(p).stream()).distinct().count()<=1)options.add(shared);}
		if(books.size()<=1){options.add(alone);
			continue;}
		for(var book:books){var within=new ArrayList<Plan>();
			for(int g=0;g<groups.size();g++){var plan=alone.get(g);
				if(books(plan).stream().anyMatch(b->!book.equals(b))){var pool=groups.get(g).candidates.stream().filter(o->o.getSpell()==null||book.equals(book(o))).collect(toList());
					plan=groups.get(g).plan(limit,pool,most,true,stop);}
				if(stopped())return null;
				within.add(plan);}
			options.add(within);}}
	State best=null;
	for(var plans:options){for(var worn:goingIn(plans)){var state=improve(fit(start(worn,plans)));
			if(stopped())return null;
			if(best==null||state.total()<best.total()-1e-9||state.total()<best.total()+1e-9&&slots(state)<slots(best)){best=state;}}}
	if(root.request.fight.is("tfa"))best=refine(best);
	best=dressed(honour(best));
	if(root.n>1&&root.model.freeze(1))freeze(best);
	// Discard wave speed and freeze accuracy preferences before pricing specials or reporting times.
	groups.forEach(g->g.model.specsOff=false);
	forget();
	for(int g=0;g<groups.size();g++){if(groups.get(g).model.core()>=0)specs.get(g).prepare(plain(best,g),best.sets());
		best.totals[g]=total(g,best.used[g]);}
	return stopped()?null:result(best);}

/** A freezer swaps from the actual Maiden outfit. Try all subsets of the damage and accuracy kits. */
private void freeze(State state){var maiden=root;
	var base=state.used[0][0];
	state.bases[0]=base;
	var best=base;
	double fastest=time(0,base)[1];
	var kits=new ArrayList<>(maiden.candidates);
	kits.add(state.used[0][1]);
	for(var kit:kits){if(!Maiden.cast(kit))continue;
		var slots=new ArrayList<>(differing(base,kit));
		for(int mask=0;mask<1<<slots.size()&&!stopped();mask++){if(Integer.bitCount(mask)>maiden.caps[1])continue;
			var take=EnumSet.noneOf(Slot.class);
			for(int i=0;i<slots.size();i++)if((mask&1<<i)!=0)take.add(slots.get(i));
			var o=switchTo(base,kit,take,locked);
			if(o==null)continue;
			if(o.getWeapon()!=kit.getWeapon()&&!maiden.request.limits.preventManualCast){o.setStyle(Style.MANUAL_CAST);
				o.setSpell(kit.getSpell());}
			double seconds=time(0,o)[1];
			if(seconds>=fastest)continue;
			state.used[0][1]=o;
			if(fits(state)){fastest=seconds;
				best=o;}}}
	state.used[0][1]=best;}

/**
	 * The same raid going in dressed for the first target met: its setup worn where that takes no more slots. Else
	 * each of its other items is worn while the raid's switch slots and the mode allow, and its weapon, shield and
	 * ammunition only where they take no more slots, as an offhand worn going in isn't carried. What was worn in
	 * their place is carried instead.
	 */
private State dressed(State state){int first=route().get(0);
	var setup=state.used[first].length>0?state.used[first][0]:state.bases[first];
	if(given(setup.getWeapon()))return state;
	if(!locked.contains(AMMO))setup=armed(setup,state.sets());
	var whole=new State(state,setup.copy());
	if(slots(whole)<=slots(state))return whole;
	var parts=new ArrayList<>(List.of(HELD));
	for(var slot:Slot.values())if(!HELD.contains(slot))parts.add(EnumSet.of(slot));
	for(var part:parts){var worn=switchTo(state.entry,setup,part,locked);
		var next=worn==null?null:new State(state,worn);
		if(next!=null&&(part==HELD?slots(next)<=slots(state):fits(next))){state=next;}}
	return state;}

/** The spellbooks a plan casts from. */
private static Set<String>books(Plan plan){var books=new TreeSet<String>();
	if(plan!=null){var sets=plan.outfits();
		sets.add(plan.worn);
		for(var o:sets)if(o.getSpell()!=null)books.add(book(o));}
	return books;}

/** The going-in setups tried: group bases, those sharing the most items with the other bases first. */
private static List<Outfit>goingIn(List<Plan>plans){var bases=plans.stream().filter(Objects::nonNull).map(Plan::getWorn).map(o->{if(!given(o.getWeapon()))return o;
			// Enter in the armour, then take the pickaxe from the room.
			var entry=o.copy();
			entry.set(WEAPON,null);
			entry.setStyle(null);
			return entry;
		}).distinct().collect(toList());
	var shared=new HashMap<Outfit,Integer>();
	for(var base:bases){var items=new HashSet<>(worn(base));
		shared.put(base,plans.stream().filter(Objects::nonNull).mapToInt(p->(int)worn(p.worn).stream().filter(items::contains).count()).sum());}
	bases.sort(Comparator.comparing(shared::get).reversed());
	if(bases.isEmpty())bases.add(new Outfit());
	return bases.subList(0,min(WORN_TRIED,bases.size()));}

/** Each group's plan put onto the going-in setup: its base keeps the going-in items in locked slots. */
private State start(Outfit worn,List<Plan>plans){if(!locked.contains(AMMO)&&worn.get(AMMO)==null){for(var p:plans){if(p==null)continue;
			var ready=armed(worn,p.used);
			if(ready!=worn&&root.allowed.test(items(ready))){worn=ready;
				break;}}}
	var state=new State(worn,groups.size());
	for(int g=0;g<groups.size();g++){var plan=plans.get(g);
		var base=plan==null?worn:Objects.requireNonNullElse(switchTo(worn,plan.worn,null,locked),worn);
		state.bases[g]=base;
		state.used[g]=new Outfit[groups.get(g).n];
		for(int t=0;t<state.used[g].length;t++){var to=plan==null?base:plan.used.get(t);
			state.used[g][t]=Objects.requireNonNullElse(switchTo(base,to,differing(plan==null?base:plan.worn,to),locked),base);}
		state.totals[g]=total(g,state.used[g]);}
	return state;}

/**
	 * Carried items dropped, the fewest seconds lost per slot freed first, until they fit the slots and the mode. While
	 * over the slot limit, only consider drops that shrink the carried pool.
	 */
private State fit(State state){var full=state;
	var dropped=new ArrayList<Gear>();
	for(int drops=slots(state);drops>=0&&!stopped()&&!fits(state);drops--){int size=slots(state);
		State next=null;
		Gear drop=null;
		double score=Double.POSITIVE_INFINITY;
		for(var item:pool(state)){if(item==sun)continue;
			var without=without(state,item);
			int freed=size-slots(without);
			double lost=(without.total()-state.total())/max(1,freed);
			if((freed>0||size<=limit)&&lost<score){score=lost;
				next=without;
				drop=item;}}
		if(next==null)break;
		dropped.add(drop);
		state=next;}
	return!fits(state)?start(state.entry,Collections.nCopies(groups.size(),null)):refill(full,dropped,state);}

/**
	 * A drop can free several slots. Restore dropped items, the most seconds saved first, while the slots and the mode allow.
	 */
private State refill(State full,List<Gear>dropped,State state){while(slots(state)<limit&&!stopped()){var best=state;
		Gear back=null;
		for(var item:dropped){var next=full;
			for(var other:dropped)next=other==item?next:without(next,other);
			if(next.total()<best.total()-1e-9&&fits(next)){best=next;
				back=item;}}
		if(back==null)break;
		dropped.remove(back);
		state=best;}
	return state;}

/**
	 * The state with an item no longer carried: a base wearing it takes the going-in item or another carried one there,
	 * whichever is fastest for the group, and a target switching to it keeps its base's item instead. A dropped weapon
	 * or ammunition takes its weapon, shield and ammunition together from the same setup, so a ranged weapon never
	 * keeps ammunition it can't fire or loses the ammunition it needs.
	 */
private State without(State state,Gear item){var next=new State(state,state.entry);
	var sets=state.sets();
	sets.add(0,state.entry);
	for(int g=0;g<groups.size();g++){var base=state.bases[g];
		var at=slotOf(base,item);
		if(at==null&&Arrays.stream(state.used[g]).noneMatch(u->slotOf(u,item)!=null))continue;
		var bases=new ArrayList<Outfit>();
		if(at==null){bases.add(base);
		}else{
			// All pickaxes share the same styles. Price losing this one against the legal room spawn.
			var iron=item.getSubcategory().equals("pickaxe")?groups.get(g).engine.roomPick():null;
			if(iron!=null){var pickup=base.copy();
				pickup.set(WEAPON,iron);
				bases.add(pickup);}
			var seen=new HashSet<List<Gear>>();
			var slots=paired(at)?HELD:EnumSet.of(at);
			for(var from:sets){if(paired(at)&&given(from.getWeapon()))continue;
				var there=slots.stream().map(from::get).collect(toList());
				var to=!there.contains(item)&&seen.add(there)?switchTo(base,from,slots,locked):null;
				if(to!=null){
					// The going-in setup's slots may be empty.
					slots.stream().filter(slot->!locked.contains(slot)).forEach(slot->to.set(slot,from.get(slot)));
					bases.add(to);}}}
		for(var candidate:bases){var used=new Outfit[state.used[g].length];
			for(int t=0;t<used.length;t++){var u=state.used[g][t];
				var switched=differing(base,u);
				var in=slotOf(u,item);
				if(paired(in))switched.removeAll(HELD);
				switched.removeIf(slot->item.equals(u.get(slot)));
				used[t]=Objects.requireNonNullElse(switchTo(candidate,u,switched,locked),candidate);}
			double total=total(g,used);
			if(next.bases[g]==base||total<next.totals[g]){next.bases[g]=candidate;
				next.used[g]=used;
				next.totals[g]=total;}}}
	return next;}

/** A weapon or its ammunition: dropping either replaces both, with the shield. */
private static boolean paired(Slot slot){return slot==WEAPON||slot==AMMO;}

/**
	 * Each target's fastest switch from its base made only of items worn going in or carried, within its Max switches
	 * and the raid's spellbook: any group's candidates and setups, as far as those items allow.
	 */
private State improve(State state,Gear... extra){
	// Every item worn going in or carried, with the ammunition loaded in them: a switch may use only these.
	var have=kit(state);
	Collections.addAll(have,extra);
	// Only the target it is handed out for may use what the fight hands out.
	have.removeIf(FightPlan::given);
	var book=book(state);
	var sources=state.sets();
	var stored=pocket(state.entry,sources);
	groups.forEach(g->sources.addAll(g.candidates));
	for(int g=0;g<groups.size()&&!stopped();g++){var base=roomBase(state.entry,state.bases[g]);
		var pool=new LinkedHashSet<Outfit>();
		for(var source:sources){var held=EnumSet.noneOf(Slot.class);
			for(var slot:Slot.values()){if(have.contains(source.get(slot)))held.add(slot);}
			Optional.ofNullable(switchTo(base,source,held,locked)).ifPresent(pool::add);}
		int group=g;
		var search=new Search(new ArrayList<>(pool),o->time(group,o),groups.get(g).caps,locked,stop,null);
		for(var o:search.options(base)){var spell=o.getSpell();
			// A stack already in the quiver cannot become an extra carried switch.
			if(needsSlot(state.entry,stored,o))continue;
			var in=changed(base,o);
			in.remove(freeAmmo(state.entry,base,stored));
			// Only items already taken, so the mode's limits still hold.
			if(!have.containsAll(items(o))||spell!=null&&book!=null&&!book.equals(spell.getSpellbook())){continue;}
			var seconds=time(g,o);
			for(int t=0;t<state.used[g].length;t++){if(in.size()<=groups.get(g).caps[t]&&seconds[t]<time(g,state.used[g][t])[t]-1e-9){state.used[g][t]=o;
					book=spell!=null?spell.getSpellbook():book;}}}
		var used=state.used[g];
		trim(state,g,base);
		// An item every target switches to is better changed into with the base: fewer clicks, the same items.
		for(var slot:Slot.values()){var common=used[0].get(slot);
			if(common!=null&&!common.equals(state.bases[g].get(slot))&&Arrays.stream(used).allMatch(u->common.equals(u.get(slot)))){
				state.bases[g]=Objects.requireNonNullElse(switchTo(state.bases[g],used[0],EnumSet.of(slot),locked),state.bases[g]);}}
		state.totals[g]=total(g,state.used[g]);}
	return state;}

/** Replacing a whole switch can free a slot after refill. Reprice an extra item across all rooms together. */
private State refine(State state){var choices=new LinkedHashSet<Gear>();
	for(var g:groups)for(var o:g.candidates)choices.addAll(worn(o));
	while(slots(state)<limit&&!stopped()){choices.removeAll(kit(state));
		var best=state;
		for(var item:choices){if(stopped())break;
			var trial=new State(state,state.entry);
			Arrays.setAll(trial.used,g->trial.used[g].clone());
			if(improve(trial,item).total()<best.total()-1e-9&&fits(trial))best=trial;}
		if(best==state)break;
		state=best;}
	return state;}

/** Trim free baboon switches. Allow one attack per Nylo wave colour or one tick per Vasilias form. */
private void trim(State state,int g,Outfit base){var group=groups.get(g);
	var used=state.used[g];
	for(int t=0;t<used.length;t++){var name=group.targets.get(t).monster;
		double bound=time(g,used[t])[t];
		if(bound>=NEVER)continue;
		if(FightSearch.wave(name))bound+=0.6*group.model.stats(used[t],t).expectedSpeedTicks;
		else if(name.startsWith("nylocas vasilias "))bound+=0.6;
		else if(!EngineAccess.baboon(name)&&!group.request.targets.get(group.catalog.get(t)).engine.utility())continue;
		while(!stopped()){Outfit best=null;
			double least=bound;
			var changes=differing(base,used[t]);
			for(var slot:changes){if(slot==WEAPON||slot==CAPE&&pouch(state.entry,used[t])!=null)continue;
				var keep=EnumSet.copyOf(changes);
				keep.remove(slot);
				var light=switchTo(base,used[t],keep,locked);
				if(light!=null&&time(g,light)[t]<=least){least=time(g,light)[t];
					best=light;}}
			if(best==null)break;
			used[t]=best;}}}

/** The spellbook the raid's setups cast from, or null. */
private static String book(State state){for(var o:state.sets())if(o.getSpell()!=null)return book(o);
	return book(state.entry);}

private static String book(Outfit o){return o.getSpell()==null?null:o.getSpell().getSpellbook();}

/**
	 * Picks the chosen raid can't honour (their targets would deal no damage, e.g. needing another spellbook or items
	 * not carried) are planned on Auto with a note why, when Auto damages them; otherwise they are kept.
	 */
private State honour(State state){var book=book(state);
	var dropped=new HashMap<Integer,Style.Type>();
	for(int g=0;g<groups.size();g++){var group=groups.get(g);
		for(int t:new ArrayList<>(group.honoured.keySet())){if(time(g,state.used[g][t])[t]>=NEVER)dropped.put(g*TARGETS+t,group.honoured.remove(t));}}
	if(dropped.isEmpty())return state;
	forget();
	improve(state);
	dropped.forEach((at,pick)->{int g=at/TARGETS;
		int t=at%TARGETS;
		var group=groups.get(g);
		if(time(g,state.used[g][t])[t]>=NEVER){group.honoured.put(t,pick);
			return;}
		// Only setups of another spellbook attack with the pick: the raid's one spellbook rules it out.
		var spells=groups.stream().flatMap(o->o.candidates.stream()).filter(o->EngineAccess.tabType(o)==pick).map(Outfit::getSpell).collect(toList());
		String other=book==null||spells.isEmpty()||spells.stream().anyMatch(s->s==null||book.equals(s.getSpellbook()))?null:spells.get(0).getSpellbook();
		group.notes.add(Fights.tip(other!=null?"otherBook":"noFit",group.targets.get(t).label,group.pickName(t,pick),other,book));});
	forget();
	for(int g=0;g<groups.size();g++)state.totals[g]=total(g,state.used[g]);
	return state;}

/** Result rows are in catalog order but the first outfit and special energy follow the scout. */
private List<Integer>route(){var route=new ArrayList<Integer>();
	var order=new ArrayList<>(root.request.order);
	for(var g:groups){route.add(route.size());
		order.add(g.index);}
	route.sort(Comparator.comparingInt(i->order.indexOf(groups.get(i).index)));
	return route;}

private int reserve(int g){return zgs!=null&&groups.get(g).group.label.equals("Muttadiles")?50:0;}

/** Compare taking the best attacks here, holding half the bar and skipping them entirely.
 * Retain a slower path only if it brings more energy to a later room. */
@lombok.Value private static class Path{
double seconds,energy;
List<List<Spec>>uses;}

private double enter(int g,double energy,Plan plan){var c=root.request.choices;
	int gap=min(2,c.cox("Travel"));
	if(!chambers||gap<=0)return energy;
	return min(100,energy+EngineAccess.regen(plan.worn)*(gap*15+(groups.get(g).group.label.equals("Great Olm")&&c.cox("No prep")==0?60:0)));}

private double carry(int g,Specs.Rotation room){return chambers||groups.get(g).group.label.equals("Baboons")&&g+1<groups.size()&&groups.get(g+1).group.label.equals("Ba-Ba")?max(0,room.left):100;}

/** Up to two player-supplied spec weapons for the whole raid, each in the slots its items need, while one saves a second. */
private List<List<Spec>>specs(State state,Set<Gear>extra){var route=route();
	List<List<Spec>>uses=new ArrayList<>();
	var plans=new ArrayList<Plan>();
	var held=new ArrayList<Map<Gear,Outfit>>();
	var weapons=new LinkedHashSet<Gear>();
	var stored=pocket(state.entry,state.sets());
	var available=pool(state);
	int free=capacity-available.size();
	available.addAll(worn(state.entry));
	available.add(stored);
	for(int g=0;g<groups.size();g++){var plan=plain(state,g);
		plans.add(plan);
		uses.add(List.of());
		var group=groups.get(g);
		var mine=new LinkedHashMap<Gear,Outfit>();
		var saved=new HashMap<Gear,Double>();
		if(stopped())return uses;
		for(var h:group.model.specs(plan.worn)){if(needsSlot(state.entry,stored,h))continue;
			var ammo=stored==null?pouch(state.entry,h):null;
			var trial=ammo!=null&&!available.contains(ammo)?plan.withFreeAmmo(ammo):plan;
			// Check fit before deduplicating. The same weapon without an optional offhand may fit.
			if(mine.containsKey(h.getWeapon()))continue;
			var add=changed(state.entry,h);
			add.removeAll(available);
			add.remove(ammo);
			add.removeIf(FightPlan::given);
			if(add.size()>free||!allowed(state,List.of(h)))continue;
			var one=specs.get(g).allocate(trial,List.of(h));
			if(!one.isEmpty()){mine.put(h.getWeapon(),h);
				saved.put(h.getWeapon(),state.totals[g]-Arrays.stream(specs.get(g).seconds(plan.used,one)).sum());}}
		held.add(mine);
		for(boolean drain:new boolean[]{true,false}){mine.keySet().stream().filter(w->group.model.landed(mine.get(w),Specials.NONE,1).isAny()==drain).sorted(Comparator.comparing(saved::get).reversed()).limit(SPECS_KEPT).forEach(weapons::add);}}
	var chosen=new ArrayList<Gear>();
	double total=state.total();
	while(!stopped()){Gear add=null;
		List<List<Spec>>found=null;
		double best=total-1;
		Set<Gear>addItems=null;
		for(var weapon:weapons){if(chosen.contains(weapon)||!given(weapon)&&chosen.stream().filter(w->!given(w)).count()>=2)continue;
			var trying=new ArrayList<>(chosen);
			trying.add(weapon);
			var taking=held.stream().flatMap(room->trying.stream().map(room::get)).filter(Objects::nonNull).collect(toList());
			var items=new LinkedHashSet<Gear>();
			taking.forEach(h->items.addAll(worn(h)));
			items.removeAll(available);
			var ammo=stored==null?pocket(state.entry,taking):null;
			boolean load=ammo!=null&&items.remove(ammo);
			items.removeIf(FightPlan::given);
			if(items.size()>free||!allowed(state,taking))continue;
			List<Path>paths=List.of(new Path(0,100,uses));
			for(int g:route){var mine=trying.stream().map(held.get(g)::get).filter(Objects::nonNull).collect(toList());
				var trial=load?plans.get(g).withFreeAmmo(ammo):plans.get(g);
				var room=specs.get(g);
				var next=new ArrayList<Path>();
				for(var path:paths){double energy=enter(g,path.energy,trial)-reserve(g);
					if(energy<0)continue;
					for(int hold=0;;hold+=50){if(stopped())return uses;
						var spec=hold>=energy&&hold>0?List.<Spec>of():room.allocate(trial.withEnergy(energy-hold),mine);
						var rotation=room.rotate(trial.used,spec,energy);
						double sum=path.seconds+Arrays.stream(rotation.seconds).sum(),left=carry(g,rotation);
						if(next.stream().noneMatch(a->a.seconds<=sum&&a.energy>=left)){next.removeIf(a->a.seconds>=sum&&a.energy<=left);
							var plan=new ArrayList<>(path.uses);
							plan.set(g,spec);
							next.add(new Path(sum,left,plan));}
						if(!chambers||spec.isEmpty()||left==100||g==route.get(route.size()-1))break;}}
				paths=next;}
			for(var path:paths)if(path.seconds<best){best=path.seconds;
				add=weapon;
				found=path.uses;
				addItems=items;}}
		if(add==null)break;
		chosen.add(add);
		uses=found;
		total=best;
		extra.clear();
		extra.addAll(addItems);}
	return uses;}

private Result result(State state){var extra=new LinkedHashSet<Gear>();
	var notes=new LinkedHashSet<String>();
	var r=root.request;
	var c=r.choices;
	int duty=c.cox("Purple");
	boolean verzik=c.includes(r.fight,"Verzik");
	var engine=(verzik?groups.get(groups.size()-1):root).engine;
	var kit=state.sets();
	kit.add(state.entry);
	if(verzik&&duty==1&&capacity>0&&!locked.contains(WEAPON)&&kit.stream().noneMatch(engine::poisons)){
		// Self-contained poison or venom switches, with no extra ammunition stack.
		for(int id:new int[]{12006,29796,12904,12899,22292}){var w=engine.data.findItem(id);
			if(w==null||!engine.sidearm(w))continue;
			var all=kit(state);
			all.add(w);
			if(!root.allowed.test(all))continue;
			if(slots(state)>=capacity){if(limit==capacity)return plan(r,1,stop);
				break;}
			purple=w;
			break;}}
	if(c.mutt(r.fight)==2){var sword=root.engine.data.findItem(11808);
		var items=kit(state);
		if(items.contains(sword)||sword!=null&&root.engine.usable(sword)&&!locked.contains(WEAPON)&&!locked.contains(SHIELD)&&items.add(sword)&&root.allowed.test(items))zgs=sword;
		else notes.add(Fights.tip("sword"));}
	double energy=100;
	List<List<Spec>>uses=r.limits.killSpecials?specs(state,extra):Collections.nCopies(groups.size(),List.of());
	if(stopped())return null;
	var tips=new ArrayList<String>();
	var results=Arrays.asList(new Result[groups.size()]);
	for(int g:route()){var group=groups.get(g);
		var plain=plain(state,g);
		energy=enter(g,energy,plain);
		var room=specs.get(g).rotate(plain.used,uses.get(g),energy-reserve(g));
		double[] seconds=room.seconds;
		Arrays.setAll(seconds,t->seconds[t]<NEVER?seconds[t]:Double.POSITIVE_INFINITY);
		var plan=new Plan(plain.worn,List.of(),plain.freeAmmo,plain.used,seconds,uses.get(g),energy);
		specs.get(g).describe(plan,tips);
		if(group.model.archive!=null)group.model.archive.describe(seconds,r.party,tips);
		energy=carry(g,room);
		if(given(plain.worn.getWeapon())&&Double.isFinite(seconds[0]))group.notes.add(Fights.tip("pickaxe"));
		results.set(g,group.result(Arrays.stream(seconds).allMatch(Double::isInfinite)?null:plan));
		group.notes.forEach(note->notes.add(group.group.label+": "+note));}
	uses.forEach(room->room.forEach(s->kit.add(s.held)));
	if(verzik&&purple==null&&duty!=2&&kit.stream().noneMatch(engine::poisons))notes.add(duty==1?Fights.tip("noPoison"):Fights.tip("poison"));
	var carried=new ArrayList<>(pool(state));
	carried.addAll(extra);
	var result=new Result(r.fight,null,state.entry,carried,capacity,List.of(),List.of(),0,new ArrayList<>(notes),results,null,root.model.options,0);
	if(r.fight.is("tob")){int free=verzik&&c.cox("Dawn")<=r.party?1:0;
		for(var o:kit){int off=given(o.getWeapon())?1:0;
			for(var slot:Slot.values())if(slot!=AMMO&&state.entry.get(slot)!=null&&o.get(slot)==null)off++;
			free=max(free,off);}
		if(purple!=null&&purple.isTwoHanded()&&state.entry.get(SHIELD)!=null)free=max(1,free);
		result.setFree(free);}
	if(zgs!=null&&!carried.contains(zgs)&&!zgs.equals(state.entry.getWeapon()))result.supplies.add(new Supply("Zamorak godsword",List.of(11808),1));
	if(sun!=null)tips.add(Fights.tip("sun"));
	result.tips.addAll(tips);
	if(c.cox("Savings")>0||Set.of("cox","tob").contains(result.fight.raid)||result.getToa().contains(Toa.VALUES))savings(result,state,uses);
	return result;}

/** Drop one item at a time. Retain the other switches and reconsider the remaining special weapons. */
private void savings(Result result,State state,List<List<Spec>>uses){var upgrades=new LinkedHashMap<Gear,Double>();
	for(var item:result.carried){if(stopped())return;
		if(item==purple){result.savings.put(item.getId(),"Reserved for purple Nylocas");
			continue;}
		forget();
		var less=without(state,item);
		double delta=0;
		double energy=100;
		for(int g:route()){var room=specs.get(g);
			if(groups.get(g).model.core()>=0)room.prepare(plain(less,g),less.sets());
			var plan=plain(less,g);
			List<Spec> kept;
			if(chambers)kept=uses.get(g).stream().filter(s->!items(s.held).contains(item)).collect(toList());
			else{var held=new ArrayList<Outfit>();
				for(var spec:uses.get(g)){var set=spec.held;
					var slot=slotOf(set,item);
					if(slot!=null){if(slot==WEAPON|| slot==AMMO&& Weapons.firesAmmoSlot(set.getWeapon()))continue;
						set=set.copy();
						set.set(slot,less.bases[g].get(slot));}
					if(!held.contains(set))held.add(set);}
				kept=room.allocate(plan.withEnergy(energy),held);}
			var rotation=room.rotate(plan.used,kept,enter(g,energy,plan)-reserve(g));
			energy=carry(g,rotation);
			var times=rotation.seconds;
			var rows=result.groups.get(g).rows;
			for(int i=0;i<times.length;i++)if(Double.isFinite(rows.get(i).seconds))delta+=times[i]-rows.get(i).seconds;}
		if(chambers&&root.request.limits.mode==SearchMode.BUDGET&&delta>0&&delta<NEVER/2){long gp=root.engine.itemCost(item);
			if(gp>0)upgrades.put(item,delta*1e6/gp);}
		result.savings.put(item.getId(),item==sun?"Reserved for healing":delta>=NEVER/2?"No replacement in this kit":Fights.tip(chambers?"saved":"saving",max(0,delta)));}
	upgrades.keySet().stream().sorted(Comparator.comparing(upgrades::get).reversed()).limit(3).forEach(item->
		result.tips.add(Fights.tip("upgrade",item.getName(),upgrades.get(item))));}

private static boolean needsSlot(Outfit worn,Gear stored,Outfit o){return stored!=null&&stored.equals(o.get(AMMO))&&Weapons.firesAmmoSlot(o.getWeapon())&&pouch(worn,o)==null;}

/** A room that specifies no ammo keeps the entry stack. The quiver remains available separately. */
static Outfit roomBase(Outfit entry,Outfit base){if(base.get(AMMO)!=null||entry.get(AMMO)==null)return base;
	var equipped=base.copy();
	equipped.set(AMMO,entry.get(AMMO));
	return equipped;}

/** A room starting on quivered ammo can switch back to the entry stack without a click. */
static Gear freeAmmo(Outfit entry,Outfit base,Gear stored){return stored!=null&&stored.equals(base.get(AMMO))?entry.get(AMMO):stored;}

/** The group's setups as a plan without specials. */
private Plan plain(State state,int g){var used=Arrays.asList(state.used[g]);
	var base=roomBase(state.entry,state.bases[g]);
	var free=freeAmmo(state.entry,base,pocket(state.entry,state.sets()));
	return new Plan(base,List.of(),free,used,specs.get(g).seconds(used,List.of()),List.of(),100);}

/** Each target's seconds in a setup worn throughout, from FightPlan's phase times. */
private double[] time(int g,Outfit set){return specs.get(g).alone(set);}

private double total(int g,Outfit[] used){var a=groups.get(g).model.archive;
	if(a!=null&&(a.shield>0||a.credit>0||a.swords>0))return Arrays.stream(specs.get(g).seconds(Arrays.asList(used),List.of())).sum();
	double total=0;
	for(int t=0;t<used.length;t++)total+=time(g,used[t])[t];
	return total;}

/** Carried items: every item the raid's setups wear that the going-in setup doesn't, but what the fight hands out. */
private Set<Gear>pool(State state){var pool=new LinkedHashSet<Gear>();
	var sets=state.sets();
	sets.forEach(o->pool.addAll(worn(o)));
	if(sun!=null)pool.add(sun);
	if(purple!=null)pool.add(purple);
	pool.removeAll(worn(state.entry));
	pool.remove(pocket(state.entry,sets));
	pool.removeIf(FightPlan::given);
	return pool;}

private int slots(State state){return pool(state).size();}

/** Every item including loaded ammunition. */
private Set<Gear>kit(State state){var all=new LinkedHashSet<>(items(state.entry));
	if(sun!=null)all.add(sun);
	if(purple!=null)all.add(purple);
	state.sets().forEach(o->all.addAll(items(o)));
	return all;}

private boolean fits(State state){return slots(state)<=limit&&root.allowed.test(kit(state));}

private boolean allowed(State state,List<Outfit>extra){var all=kit(state);
	if(zgs!=null)all.add(zgs);
	extra.forEach(o->all.addAll(items(o)));
	return root.allowed.test(all);}

private static List<Gear>worn(Outfit set){return changed(new Outfit(),set);}

/** Slots where to wears an item from doesn't. */
static Set<Slot>differing(Outfit from,Outfit to){var slots=EnumSet.noneOf(Slot.class);
	for(var slot:Slot.values()){if(to.get(slot)!=null&&!to.get(slot).equals(from.get(slot)))slots.add(slot);}
	return slots;}

private static Slot slotOf(Outfit set,Gear item){for(var slot:Slot.values()){if(item.equals(set.get(slot)))return slot;}
	return null;}}

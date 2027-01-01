package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.account.BoostAccess;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.google.gson.Gson;
import com.bestgearsetupfights.plan.FightPlanner.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.*;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.gameval.ItemID;

/**
 * Plans fights on one background thread: searches each target with the engine, as Best Gear Setup searches a single
 * target (each result tab on its own), keeps the searches in memory and plans from them. Targets with the same stats
 * share one search, and a plan that only changes switch limits or style picks reuses them all. A newer plan cancels
 * the running one through a generation counter; nothing is interrupted.
 */
@Slf4j
public class FightSearch{
public static final List<String>SPELLBOOKS=Arrays.asList("standard","ancient","arceuus");
/** Searched targets kept: a few fights' and raids' worth, each a handful of setups. */
private static final int CACHE_SIZE=128;
/** Assumed cluster sizes for the add waves in the Archive. */
private static final Map<String,Integer>CLUSTERS=Map.of("undead binder",2,"jelly (dreadnoth)",3);

@Value
@Builder(toBuilder=true)
public static class Job{
	Game data;
	Account account;
	Fights.Fight fight;
	@Builder.Default int party=1;
	@Builder.Default int switchSlots=FightPlanner.DEFAULT_SWITCH_SLOTS;
	@Builder.Default int maxSwitches=FightPlanner.DEFAULT_MAX_SWITCHES;
	@Builder.Default FightChoices choices=FightChoices.NONE;
	/** Tombs of Amascut raid and path levels, and Chambers of Xeric's Challenge Mode. */
	int raidLevel;
	int pathLevel;
	boolean challengeMode;
	boolean looseRunes;

	public boolean barrage(){return choices.mutt(fight)==1&&account.getLevels().getMagic()>=94&&!account.getSpells().getBlocked().contains("ice barrage");}
	/** On a Slayer task, for fights that aren't fought only on one. */
	boolean onTask;
	/** The spellbooks beyond the standard one, and whether the prayers a quest or scroll unlocks may be prayed. */
	@Builder.Default boolean ancientMagicks=true;
	@Builder.Default boolean arceuusSpells=true;
	@Builder.Default boolean unlockedPrayers=true;
	/** Most expensive items a Wilderness fight's plan may risk; 0 for no limit, unless limited anyway. */
	int wildernessItems;
	boolean wildernessLimited;
	/** GP from which an item is expensive, and the most the items beyond those may lose on death; 0 for no cap. */
	@Builder.Default long wildernessThreshold=1_000_000;
	long wildernessMaxRisk;}

/** Told on the search thread, and only while its plan is the current one. */
public interface Listener{
	void progress(double fraction);

	/** The search under way, from 1, of the searches the plan needs. */
	default void searching(int search,int searches){}

	/** The layout now being planned, from 1, and the fraction of searches and layouts completed. */
	default void planning(int layout,int layouts,double fraction){}

	void done(Result result,FightChoices layout);

	/** An {@link Error} too, e.g. out of memory. */
	void failed(Throwable e);}

/** Searches one target for its allowed combat classes; tests count the calls. */
interface Engine{
	Searched search(Game data,Monster scaled,Set<Combat>styles,Account account,Limits limits,boolean onTask,boolean unlockedPrayers,boolean raidPotions,int cluster,BooleanSupplier cancelled,DoubleConsumer progress);}

/** Prayers a quest or prayer scroll unlocks, which levels alone don't give. */
public static final Set<String>UNLOCKED_PRAYERS=new HashSet<>(Arrays.asList("chivalry","piety","rigour","augury","deadeye","mystic vigour","zeal"));

private static final Map<Game,Set<Integer>>GIVEN=new WeakHashMap<>();
private final Gson gson;
private final Engine engine;
private final ExecutorService executor;
private final AtomicInteger generation=new AtomicInteger();
private final Map<List<Object>,Searched>cache=new LinkedHashMap<>(16,0.75f,true){@Override
	protected boolean removeEldestEntry(Map.Entry<List<Object>,Searched>eldest){return size()>CACHE_SIZE;}
};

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
public void submit(Runnable work){try{executor.submit(work);
	}catch(RejectedExecutionException e){log.debug("Fight search stopped",e);}}

public boolean isCurrent(int gen){return gen==generation.get();}

public void cancel(){generation.incrementAndGet();}

/** Forget every search, e.g. when the account changes profile. */
public void clear(){synchronized(cache){cache.clear();}}

/** Running work stops itself on the bumped generation. */
public void stop(){cancel();
	executor.shutdown();
	clear();}

/** Each route has a key per catalog position, including nulls for omitted rooms. */
@Value
private static class Route{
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
@Value
private static class Evaluation{
	Monster base;
	Fights.Target target;
	Scaling.Settings settings;
	int earlier;
	Set<Combat>styles;
	Account account;
	Limits limits;
	boolean potions;}

/** Job-local lookups shared by all routes. Only the completed target searches survive this job. */
private final class Batch{
	private final Job job;
	private final boolean onTask;
	private final Scaling.Settings scaling;
	private final Map<String,Monster>bases=new HashMap<>();
	private final Map<Fights.Target,Set<Combat>>styles=new IdentityHashMap<>();
	private final Map<List<Object>,Searched>found=new HashMap<>();
	private final Map<List<Object>,Evaluation>pending=new LinkedHashMap<>();

	Batch(Job job){this.job=job;
		onTask=job.fight.isTask()||job.onTask;
		var levels=job.account.getLevels();
		scaling=Scaling.Settings.builder().partySize(job.party).toaRaidLevel(job.raidLevel).toaPathLevel(job.pathLevel).coxChallengeMode(job.challengeMode)
			.partyAverageMining(job.account.getModifiers().getMiningLevel()).partyMaxCombat(levels.combatLevel()).partyMaxHitpoints(levels.getHitpoints()).build();}

	List<Route>routes(FightChoices choices)throws java.io.IOException{var layouts=choices.automatic(job.fight)?job.fight.layout.alternatives(job.fight,choices):List.of(choices);
		var account=job.account;
		var normal=limits(job);
		if((choices.isFreeze()&&!choices.getExcluded().contains(0)||job.barrage())&&normal.getSpellbooks().contains("ancient"))normal=normal.toBuilder().spellbooks(Set.of("ancient")).build();
		boolean summon=account.isThrall()&&normal.getSpellbooks().contains("arceuus")&&!normal.getExcluded().contains(ItemID.BOOK_OF_THE_DEAD)
			&&(normal.getMode()==SearchMode.UNLIMITED||account.getOwned().getIds().contains(ItemID.BOOK_OF_THE_DEAD))&&Thrall.forLevel(account.getLevels().getMagic())!=null;
		// A role uses one legal book throughout, even if no damage setup needs a spell.
		var routes=new ArrayList<Route>();
		var plain=account.isThrall()?account.toBuilder().thrall(false).build():account;
		var charges=new ArrayList<Route>();
		for(FightChoices layout:layouts){if(layout.getToa().contains(Toa.DEATH)){if(!account.isKingdomLocked()&&normal.isKillSpecials()&&normal.getSpellbooks().contains("arceuus")&&account.getLevels().getMagic()>=80
					&&!account.getSpells().getBlocked().contains("death charge")){var book=normal.toBuilder().spellbooks(Set.of("arceuus")).build();
					// Compare after the ordinary routes, so a tie does not cost rune space.
					charges.add(prepare(layout,summon?account:plain,book,null));}
				layout=layout.option(Toa.DEATH,false);}
			String role=ArchiveRole.room(job.fight,layout);
			if(role!=null&&!normal.getSpellbooks().isEmpty()&&(role.equals("Xarth")||normal.getSpellbooks().contains("standard"))){for(String book:SPELLBOOKS)
					if(normal.getSpellbooks().contains(book)&&(role.equals("Xarth")||book.equals("standard")))
						routes.add(prepare(layout,summon&&book.equals("arceuus")?account:plain,normal.toBuilder().spellbooks(Set.of(book)).build(),null));
				continue;}
			Route all=null;
			if(!summon||normal.getSpellbooks().size()>1){all=prepare(layout,plain,normal,null);
				routes.add(all);}
			if(summon)routes.add(prepare(layout,account,normal.toBuilder().spellbooks(Set.of("arceuus")).build(),all));}
		routes.addAll(charges);
		return routes;}

	private Route prepare(FightChoices choices,Account account,Limits limits,Route alternative)throws java.io.IOException{var keys=new ArrayList<List<Object>>();
		var order=choices.order(job.fight);
		for(int g=0;g<job.fight.groups.size();g++){boolean handed=choices.raidPotions(job.fight,g);
			boolean in=job.fight.isRaid()?!choices.getExcluded().contains(g):g==0;
			int paths="toa".equals(job.fight.raid)&&in?job.fight.layout.place(order,g,choices.getExcluded()):0;
			for(Fights.Target target:job.fight.groups.get(g).targets){keys.add(in&&!choices.omit(target)&&!choices.getSkipped().contains(keys.size())?lookup(target,paths,handed,account,limits):null);
			}}
		return new Route(choices,limits,Collections.unmodifiableList(keys),alternative);}

	private List<Object>lookup(Fights.Target target,int paths,boolean handed,Account account,Limits limits)throws java.io.IOException{var name=target.monster;
		boolean freeze=job.choices.isFreeze()&&Maiden.TARGET.equals(name);
		var monster=bases.get(name);
		if(monster==null){monster=base(target);
			bases.put(name,monster);}
		boolean rocks=target.label.equals("Boulders");
		if(!job.choices.getToa().contains(Toa.WALK)||!Scaling.toaPath(monster))paths=0;
		Set<Combat>allowed=rocks?Set.of(Combat.RANGED):styles.computeIfAbsent(target,t->classes(job.fight,t));
		// Scaling and phase changes leave the raid classification intact. Potions can still boost unscaled targets.
		List<Object>key=Arrays.asList(job.data,name,paths,rocks,"p4 warden".equals(target.getBar()),target.getPhase(),target.finalQuadrant(),allowed,freeze,cluster(job,name),Scaling.raid(monster)==Scaling.Raid.NONE?0:scaling,account.getLevels(),
			limits,account.getModifiers(),account.getOwned(),priced(limits)?account.getPrices():null,account.getExcludedPrayers(),account.getLockedPrayers(),onTask,job.unlockedPrayers,handed,account.isThrall());
		// Touch every occurrence for LRU order, but queue each miss only on its first appearance.
		Searched cached;
		synchronized(cache){cached=cache.get(key);}
		if(cached!=null){cached.getEngine().prices(account.getPrices());
			found.put(key,cached);
		}else if(!pending.containsKey(key)){pending.put(key,new Evaluation(monster,target,scaling,paths,freeze?Set.of(Combat.MAGIC):allowed,account,limits,handed));}
		return key;}

	void evaluate(int steps,Listener listener,BooleanSupplier cancelled){int completed=0;
		for(var entry:pending.entrySet()){if(cancelled.getAsBoolean())return;
			var task=entry.getValue();
			double step=completed;
			listener.searching(++completed,pending.size());
			var monster=scaled(task.base,task.target,task.settings);
			if(task.target.label.equals("Boulders")){
				// Only the raid attributes are shared with Ba-Ba. No boss defence, magic or ruby HP.
				monster=new Monster();
				monster.setName("Cracked boulder");
				monster.setAttributes(task.base.getAttributes());
				monster.setMagicLevel(1);
				monster.setImmuneThrall(true);
				monster.setHitpoints(boulder(job.party,pathLevel(job.pathLevel,task.earlier)));
			}else if(task.earlier>0){int hp=0;
				for(int extra:ROLLS[task.earlier])hp+=Scaling.apply(task.base,scaling.toBuilder().toaPathLevel(pathLevel(job.pathLevel,extra)).build()).getHitpoints();
				monster.setHitpoints(Math.round(hp/6f));}
			var searched=engine.search(job.data,monster,task.styles,task.account,task.limits,onTask,job.unlockedPrayers,task.potions,cluster(job,task.target.getMonster()),cancelled,f->{if(!cancelled.getAsBoolean())listener.progress((step+f)/steps);
				});
			if(cancelled.getAsBoolean())return;
			searched=freeze(job,task.target,searched,task.limits,cancelled);
			found.put(entry.getKey(),searched);
			synchronized(cache){cache.put(entry.getKey(),searched);}}}}

static int cluster(Job job,String name){return Maiden.TARGET.equals(name)?job.choices.stack(job.party):CLUSTERS.getOrDefault(name,1);}

private static Searched freeze(Job job,Fights.Target target,Searched searched,Limits limits,BooleanSupplier cancelled){if(!job.choices.isFreeze()||!Maiden.TARGET.equals(target.getMonster()))return searched;
	var ice=limits.getStyles().contains(Style.Type.MAGIC)?Maiden.search(searched.getEngine(),limits,cancelled):List.<Setup>of();
	return new Searched(searched.getEngine(),Map.of(Combat.MAGIC,ice),Map.of(Style.Type.MAGIC,ice),searched.isRaidPotions());}

/** One displayed target, using its already scaled stats. Never put a transient drain or kit in the raid cache. */
public static Row current(Job job,Row original,int group,int index,Outfit entry,Specials drains,String book,BooleanSupplier cancelled){var choices=job.choices.withTeam(Map.of());
	if(job.party<2)choices=choices.option(Toa.PARTNER,false);
	int count=0;
	Fights.Target phase=null;
	for(var room:job.fight.groups){for(var target:room.targets){if(count==index)phase=target;
			else choices=choices.withWave(count,false);
			count++;}}
	if(choices.getNoMelee().contains(index))phase=phase.withoutMelee();
	var prior=original.getSearched();
	// P3 and P4 share an NPC id, so the host cannot distinguish pre-reset hits.
	var monster=(phase.finalQuadrant()||"p4 warden".equals(phase.getBar())?Specials.NONE:drains).apply(prior.getEngine().getMonster());
	var allowed=limits(job);
	var limits=allowed.toBuilder().spellbooks(allowed.getSpellbooks().contains(book)?Set.of(book):Set.of()).killSpecials(false).build();
	var searched=searchTarget(job.data,monster,phase.getStyles(),job.account,limits,false,job.unlockedPrayers,prior.isRaidPotions(),cluster(job,phase.getMonster()),cancelled,f->{});
	if(cancelled.getAsBoolean())return null;
	var rows=new ArrayList<Searched>(Collections.nCopies(count,null));
	rows.set(index,freeze(job,phase,searched,limits,cancelled));
	var room=new Prepared(Request.builder().fight(job.fight).targets(rows).party(job.party).limits(limits).choices(choices.cox("Custom team",0).withTeamBgs(-1).withTeamMaul(-1).withTeamRalos(-1)).maxSwitches(job.maxSwitches).build(),group,cancelled);
	// Keep only gear actually brought in, even when a planned item was locked or a switch limit is tight.
	var worn=new Outfit();
	for(Slot slot:Slot.values()){var item=entry==null?null:entry.get(slot);
		if(item!=null&&job.account.getOwned().getIds().contains(item.getId()))worn.set(slot,item);}
	room.model.specsOff=true;
	var times=new FightPlan.Specs(room.work,room.bar,room.cap,room.model,false,room.maxSwitches);
	var search=new FightPlan.Search(new ArrayList<>(room.candidates),times::alone,room.maxSwitches,limits.getLocks().keySet(),cancelled,null);
	var plan=search.best(worn,28,FightPlan.ANY);
	if(cancelled.getAsBoolean())return null;
	if(plan.used.get(0).getStyle()==null&&!room.honoured.isEmpty())return current(job.toBuilder().choices(job.choices.withStyle(index,null)).build(),original,group,index,entry,drains,book,cancelled);
	if(plan.used.get(0).getStyle()==null)plan=null;
	else if(room.model.bloat(plan.used.get(0),0)==0){room.model.specsOff=false;
		if(room.model.core()==0){times.prepare(plan,new ArrayList<>(room.candidates));
			plan.getSeconds()[0]=times.seconds(plan.used,List.of())[0];
		}else plan.getSeconds()[0]=room.work[0]/room.model.dps(plan.used.get(0),0,Specials.NONE);}
	return room.result(plan).rows.get(0);}

private void run(int gen,Job job,Listener listener){BooleanSupplier cancelled=()->gen!=generation.get();
	try{var best=solve(job,listener,cancelled);
		if(best==null)return;
		var result=best.getValue();
		var choices=best.getKey().in(job.fight);
		if("toa".equals(job.fight.raid)&&result.worn!=null){if(choices.getToa().contains(Toa.DEATH)&&!result.getToa().contains(Toa.DEATH))result.getTips().add("Death Charge unavailable or no faster.");
			if(choices.getToa().contains(Toa.UPGRADES))upgrades(job,choices,result,listener,cancelled);}
		if(!cancelled.getAsBoolean())listener.done(result,choices);
	}catch(Throwable e){if(!cancelled.getAsBoolean()){log.warn("Fight plan failed",e);
			listener.failed(e);}}}

private Map.Entry<FightChoices,Result>solve(Job job,Listener listener,BooleanSupplier cancelled)throws java.io.IOException{var baseChoices=job.choices.in(job.fight);
		if(job.party<2&&baseChoices.getToa().contains(Toa.PARTNER))baseChoices=baseChoices.option(Toa.PARTNER,false);
		boolean safe=baseChoices.getToa().contains(Toa.SAFE);
		var batch=new Batch(job);
		var routes=batch.routes(baseChoices);
		int searches=batch.pending.size();
		int steps=searches+routes.size();
		batch.evaluate(steps,listener,cancelled);

		var plans=new LinkedHashMap<FightChoices,Result>();
		var rates=new HashMap<EngineAccess,Map<Outfit,Double>>();
		var byStyle=byStyle(job.party,baseChoices);
		for(int n=0;n<routes.size()&&!cancelled.getAsBoolean();n++){listener.planning(n+1,routes.size(),(searches+n)/(double)steps);
			var route=routes.get(n);
			var choices=route.choices;
			var builder=Request.builder().fight(job.fight).targets(route.targets(batch.found)).rates(rates).limits(route.limits).party(job.party).maxSwitches(safe?Math.min(2,job.maxSwitches):job.maxSwitches).choices(choices).order(choices.order(job.fight));
			int slots=safe?Math.max(0,job.switchSlots-3):job.switchSlots;
			Result result;
			while(true){result=ArchiveRole.plan(builder.switchSlots(slots).build(),cancelled);
				if(result==null||result.worn==null)break;
				int room="cox".equals(job.fight.raid)?RaidKit.chambers(result,job,route.limits):result.getToa().contains(Toa.DEATH)?ToaSupplies.slots(job,result):28;
				if(room>=result.getSlots()||slots==0)break;
				slots=Math.max(0,Math.min(slots-1,room));}
			if(result!=null){if("vorkath".equals(job.fight.key)&&(result.rows.get(1).getPicked()==null||result.rows.get(1).getPicked()==Style.Type.MAGIC)){
					if(job.account.getExcludedSpellbooks().contains("standard"))result.getNotes().add("Crumble Undead needs the excluded Standard spellbook.");
					else if(job.account.getSpells().getBlocked().contains("crumble undead"))result.getNotes().add("Crumble Undead is blocked in spell rules.");}
				plans.merge(choices.withToa(baseChoices.getToa()),result,BinaryOperator.minBy(byStyle));}}
		if(!cancelled.getAsBoolean()){var order=Map.Entry.<FightChoices,Result>comparingByValue(COVERAGE).thenComparingInt(e->e.getValue().getRole()!=null?0:ArchiveRole.room(job.fight,e.getKey())==null?1:2)
				.thenComparing(Map.Entry.comparingByValue(baseChoices.getWeapons().isEmpty()?BY_TIME:byStyle));
			var best=plans.entrySet().stream().min(order).orElse(null);
			if(best!=null){var pending=best.getValue().getAfter();
				pending.forEach(Runnable::run);
				pending.clear();}
			return best;}
		return null;}

/** Re-plan each purchase on the same path order, with no other purchases. */
private void upgrades(Job job,FightChoices layout,Result plan,Listener listener,BooleanSupplier cancelled)throws java.io.IOException{var tips=plan.getTips();
	if(job.account.getMode()!=SearchMode.BUDGET||!job.account.isBankKnown()){tips.add("Open your bank and use Budget mode to rank purchases.");
		return;}
	var choices=layout.withManual(true).option(Toa.VALUES,false);
	var account=job.account.toBuilder().mode(SearchMode.OWNED_ONLY).build();
	var trial=job.toBuilder().choices(choices);
	var base=solve(trial.account(account).build(),listener,cancelled);
	if(base==null)return;
	if(rows(base.getValue()).anyMatch(r->!Double.isFinite(r.getSeconds()))){tips.add("Owned kit lacks coverage. Fill missing styles before comparing upgrades.");
		return;}
	var engine=rows(plan).findFirst().orElseThrow().engine();
	var kit=new LinkedHashSet<>(FightPlan.items(plan.worn));
	kit.addAll(plan.carried);
	rows(plan).filter(r->r.getOutfit()!=null).forEach(r->kit.addAll(FightPlan.items(r.getOutfit())));
	var gains=new TreeMap<Double,List<String>>(Comparator.reverseOrder());
	for(var item:kit){long cost=engine.itemCost(item);
		if(cost<=0||cost>account.getBudget())continue;
		var held=new HashMap<>(account.getOwned().getQuantities());
		held.put(item.getId(),(long)Math.max(1,account.getAmmoCount()));
		var one=account.toBuilder().owned(OwnedItems.Snapshot.of(held)).build();
		var next=solve(trial.account(one).build(),listener,cancelled);
		if(next==null)return;
		double gain=base.getValue().getTotalSeconds()-next.getValue().getTotalSeconds();
		if(gain>=.05&&COVERAGE.compare(next.getValue(),base.getValue())==0)
			gains.computeIfAbsent(gain,k->new ArrayList<>()).add(Game.titleCase(item.getName())+" ("+Budget.format(cost)+")"+String.format(Locale.ROOT," %.1fs, %.2fs/M",gain,gain*1e6/cost));}
	tips.add(gains.isEmpty()?"No individual kit purchase saves time.":"Kit upgrades vs owned, one at a time:");
	gains.values().stream().flatMap(List::stream).limit(5).forEach(tips::add);}

private static Stream<Row>rows(Result plan){return plan.parts().stream().flatMap(group->group.rows.stream());}

// Total seconds omits impossible targets. Compare spellbooks for the same route by the picks they honour,
// then compare routes by time for equal coverage unless a pinned weapon needs priority too.
private static final Comparator<Result>COVERAGE=Comparator.comparingLong(plan->
	rows(plan).filter(row->!Double.isFinite(row.getSeconds())).count());
static final Comparator<Result>BY_TIME=COVERAGE.thenComparingDouble(Result::getTotalSeconds);
private static final Comparator<Result>BY_STYLE=COVERAGE.thenComparing(plan->plan.getRole()==null).thenComparingLong(plan->-rows(plan).filter(row->row.getPicked()!=null&&row.getPicked()==row.getTab()).count())
	.thenComparingInt(plan->plan.getRole()==null?0:plan.getRole().getSwitches()).thenComparing(plan->plan.rows.stream().noneMatch(row->row.engine().crumble(row.getOutfit())));

static Comparator<Result>byStyle(int party,FightChoices choices){
	// Compare spellbooks using the same speed allowance for each player's share of 84 Nylocas per colour.
	return BY_STYLE.thenComparingInt(p->choices.isFreeze()?rows(p).filter(r->Maiden.TARGET.equals(r.monster)&&r.getStats()!=null).mapToInt(r->Math.max(0,Maiden.minimum(r.getOutfit(),r.engine())
			-Maiden.bonus(r.getOutfit()))).sum():0).thenComparingDouble(plan->plan.getTotalSeconds()+84.0/Math.max(1,party)*rows(plan).filter(r->r.getStats()!=null&&wave(r.monster))
				.mapToDouble(r->choices.weight(r.monster,party)*waveCost(r.getStats(),r.engine().getTargetHitpoints())).sum());}

/** The combat classes any of the fight's targets with this one's monster and phase allows; empty for all. */
private static Set<Combat>classes(Fights.Fight fight,Fights.Target target){var classes=EnumSet.noneOf(Combat.class);
	for(var group:fight.groups){for(var t:group.targets){if(t.monster.equals(target.monster)&&t.getPhase()==target.getPhase()){if(t.getStyles().isEmpty())return Set.of();
				classes.addAll(t.getStyles());}}}
	return classes.size()==Combat.values().length?Set.of():classes;}

public static Limits limits(Account account){return limits(Job.builder().account(account).build());}

/** The job's settings for both the engine and the search key, with Wilderness limits only for a Wilderness fight. */
public static Limits limits(Job job){var account=job.account;
	var books=new HashSet<>(SPELLBOOKS);
	books.removeAll(account.getExcludedSpellbooks());
	books.removeAll(Arrays.asList(job.ancientMagicks?"":"ancient",job.arceuusSpells?"":"arceuus"));
	boolean risked=job.fight!=null&&job.fight.isWilderness()&&(job.wildernessLimited||job.wildernessItems>0);
	var excluded=account.getExcluded();
	if(job.choices.getToa().contains(Toa.DIET)){excluded=new HashSet<>(excluded);
		excluded.add(ItemID.WILD_PIE);}
	return account.getFilters().toBuilder().mode(account.getMode()).budget(account.getBudget()).spellbooks(books).specEnergy(job.fight!=null&&job.fight.isRaid()?SpecEnergy.FULL_BAR:account.getFilters().getSpecEnergy())
		.antifire(BoostAccess.antifire(account.getMode(),account.getOwned().getIds(),account.getExcluded())).protectMagic(!account.getExcludedPrayers().contains("protect from magic")).tradeableOnly(account.isTradeableOnly())
		.wildernessRiskLimited(risked).maxExpensiveItems(risked?job.wildernessItems:3).expensiveItemThreshold(risked?job.wildernessThreshold:1_000_000).maxTotalRisk(risked?job.wildernessMaxRisk:0)
		.ammoCount(account.getAmmoCount()).shopStock(account.getShops()).locks(account.getLocks()).excluded(excluded).spellFilter(account.getSpells()).build();}

/** Whether a search reads prices: for a budget, or for which items a Wilderness limit counts as expensive. */
public static boolean priced(Limits limits){return limits.getMode()==SearchMode.BUDGET||limits.isWildernessRiskLimited();}

// Walk the Path picks two of three, then one of two, then the remaining path.
private static final int[][] ROLLS={{},{0,0,1,1,1,1},{0,1,1,1,2,2},{1,2,2,2,3,3}};

/** Wiki Boulder (Tombs of Amascut), including rounding at each team size. */
static int boulder(int party,int level){int base=new int[]{25,36,47,55,62,70,77,85}[Math.max(1,Math.min(8,party))-1];
	return base*(level>=4?125:level>=2?110:100)/100;}

/** Highest possible level after this many completed paths. */
public static int pathLevel(int first,int earlier){return Math.min(6,Math.max(0,first)+earlier);}

private Monster base(Fights.Target target)throws java.io.IOException{var base=Monsters.get(gson).monster(target.monster);
	if(base==null)throw new IllegalStateException("No bundled data for "+target.monster);
	return base;}

/** The target's monster in Best Gear Setup's order: raid scaling, then the phase and its stats. */
Monster scaled(Monster base,Fights.Target target,Scaling.Settings scaling){var scaled=target.scale(base,scaling);
	scaled.setPhase(target.getPhase());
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
static Map<Combat,OffensivePrayer>prayers(Game data,Account account,boolean unlocked){return TargetSearch.prayers(data,account.getLevels(),prayer->{var name=prayer.toLowerCase(Locale.ROOT);
		return!account.getExcludedPrayers().contains(name)&&!account.getLockedPrayers().contains(name)&&(unlocked||!UNLOCKED_PRAYERS.contains(name));
	});}

/**
 * The engine's search of one target, with the strongest prayers the levels allow (those a quest or scroll unlocks
 * only if {@code unlockedPrayers}) and the boosts the mode allows: one search per result tab, as Best Gear Setup
 * makes them, and each class's best setups over its tabs.
 */
static Searched searchTarget(Game data,Monster scaled,Set<Combat>styles,Account account,Limits limits,boolean onTask,boolean unlockedPrayers,boolean raidPotions,int cluster,BooleanSupplier cancelled,DoubleConsumer progress){
	var levels=account.getLevels();
	var monster=MonsterStates.atHealth(scaled,0);
	var owned=account.getOwned().getIds();
	var quantities=account.getOwned().getQuantities();
	var boosts=boosts(account,limits,raidPotions);
	int[] boosted=BoostAccess.boostedLevels(data,levels,monster,boosts);
	var ctx=new Context(monster,levels,onTask,boosted[0],boosted[1],boosted[2],boosted[3],prayers(data,account,unlockedPrayers),account.isThrall()&&limits.getSpellbooks().contains("arceuus"))
		.withModifiers(account.getModifiers()).withHealthStates(hp->MonsterStates.atHealth(scaled,hp));
	if(cluster>1)ctx=ctx.withFightOptions(cluster,limits.getTargetDistance());
	// Include the relevant room pickups. The kept engine starts afresh: a search's optimizer holds every
	// special attack it scored, too much to keep for a raid's targets.
	var given=givenItems(data);
	boolean pickup=EngineAccess.pickup(monster,limits);
	IntPredicate had=id->owned.contains(id)||given.contains(id)||pickup&&id==ItemID.IRON_PICKAXE;
	var engine=EngineAccess.of(data,ctx,limits,had,id->quantities.getOrDefault(id,0L),account.getPrices());
	var tabs=new TargetSearch(limits,engine::optimizer);
	var types=new ArrayList<>(limits.getStyles());
	if(!styles.isEmpty())types.removeIf(type->!styles.contains(EngineAccess.classOf(type)));
	var typed=new EnumMap<Style.Type,List<Setup>>(Style.Type.class);
	var setups=new EnumMap<Combat,List<Setup>>(Combat.class);
	for(int i=0;i<types.size()&&!cancelled.getAsBoolean();i++){double step=i;
		var type=types.get(i);
		var cls=EngineAccess.classOf(type);
		var found=tabs.search(type,cancelled,f->progress.accept((step+f)/types.size()));
		var all=setups.computeIfAbsent(cls,c->new ArrayList<>());
		if(!found.isEmpty()){if(pickup)for(Setup s:found){var outfit=s.getLoadout();
				if(outfit.getWeapon().getId()==ItemID.IRON_PICKAXE)outfit.set(Slot.WEAPON,engine.roomPick());}
			typed.put(type,found);
			// A class keeps as many setups as one tab's search finds: its best over its tabs.
			int most=Math.max(found.size(),all.size());
			found.stream().filter(s->all.stream().noneMatch(a->a.getLoadout().equals(s.getLoadout()))).forEach(all::add);
			all.sort(Comparator.comparingDouble((Setup s)->-s.getDps().getDps()));
			all.subList(Math.min(most,all.size()),all.size()).clear();}}
	// Keep the normal choices for pins and tight kits. Add fast weapons after the class DPS cut.
	boolean baboon=EngineAccess.baboon(monster.getLowerName())||engine.utility();
	boolean hand=monster.getLowerName().startsWith("great olm (")&&monster.getLowerName().endsWith(" hand)");
	if(wave(monster.getLowerName())||baboon||hand){typed.forEach((type,list)->{
			if(baboon&&!engine.utility()&&!engine.maxes(type)||hand&&EngineAccess.classOf(type)!=(monster.getLowerName().contains("mage")?Combat.MAGIC:Combat.MELEE))return;
			for(int ticks=hand?4:baboon&&type==Style.Type.RANGED?2:3;ticks<=4;ticks++){if(cancelled.getAsBoolean())return;
				for(Setup fast:engine.wave(type,ticks,cancelled)){for(var pool:List.of(list,setups.get(EngineAccess.classOf(type))))if(pool.stream().noneMatch(s->s.getLoadout().equals(fast.getLoadout())))pool.add(fast);
				}}
		});}
	return new Searched(engine,setups,typed,raidPotions);}

/** At least one successful attack per small Nylo, plus two ticks per speed tier after three. */
static double waveCost(Dps hit,double hp){if(hit.getPrimaryDps()<=0)return 0;
	return Math.max(0,0.6*hit.getExpectedSpeedTicks()/hit.getAccuracy()-hp/hit.getPrimaryDps())+1.2*Math.min(2,Math.max(0,hit.getAttackSpeedTicks()-3));}

static boolean wave(String name){return name.startsWith("nylocas ")&&name.endsWith(" (small)");}

/** Items supplied by the fight. Resolve once per published catalog, without keeping old catalogs alive. */
static synchronized Set<Integer>givenItems(Game data){return GIVEN.computeIfAbsent(data,game->{var ids=new HashSet<Integer>();
		// An id can repeat across slots or states. Only the first match counts.
		for(Gear item:game.allItems())if(FightPlan.given(item)&&FightPlan.given(game.findItem(item.getId())))ids.add(item.getId());
		return Set.copyOf(ids);
	});}

/** The stat boosts a plan of this account may assume, as its searches do. */
public static Predicate<Potion>boosts(Account account,Limits limits,boolean raidPotions){var owned=account.getOwned().getIds();
	return p->!limits.getExcluded().contains(p.getId())&&(raidPotions||!p.isRaidSupply())&&(!account.getMode().isHeldOnly()||p.isRaidSupply()||owned.contains(p.getId()));}}

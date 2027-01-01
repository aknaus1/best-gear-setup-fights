package com.bestgearsetupfights.plan;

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
public final class FightPlanner{
public static final int DEFAULT_MAX_SWITCHES=4;
public static final int DEFAULT_SWITCH_SLOTS=8;
/** A raid's switch slots: the 20 items the earlier raid kits of Best Gear Setup allowed. */
public static final int DEFAULT_RAID_SLOTS=20;

private FightPlanner(){}

/** One target as searched: its engine, its best setups per combat class and per result tab searched, best first. */
@Value @AllArgsConstructor public static class Searched{
	EngineAccess engine;
	Map<Combat,List<Setup>>setups;
	Map<Style.Type,List<Setup>>typed;
	/** Whether it was searched with the potions a raid hands out. */
	boolean raidPotions;
	/** Other spellbooks' tabs for the panel only. Never part of the candidates for an Arceuus plan. */
	@lombok.With Searched alternative;

	public Searched(EngineAccess engine,Map<Combat,List<Setup>>setups,Map<Style.Type,List<Setup>>typed,boolean raidPotions){this(engine,setups,typed,raidPotions,null);}

	/** The search that supplies this tab and its what-if swaps. */
	public Searched tab(Style.Type type){return alternative!=null&&!typed.containsKey(type)?alternative:this;}

	/** Its setups attacking with this tab. */
	List<Setup>of(Style.Type type){var found=typed.get(type);
		return found!=null?found:setups.getOrDefault(EngineAccess.classOf(type),List.of()).stream().filter(s->EngineAccess.tabType(s.getLoadout())==type).collect(toList());}}

@Value @Builder(toBuilder=true) public static class Request{
	Fights.Fight fight;
	/** The group planned; a boss fight has only group 0. */
	int group;
	/** Each target of the fight, in order across its groups; null for a group left out. */
	List<Searched>targets;
	/** The limits the searches used: mode and budget, Wilderness limit, locks, special attack settings. */
	Limits limits;
	/** Undrained rates shared by this search's layouts and slot trials, after checking each room's restrictions. */
	@Builder.Default Map<EngineAccess,Map<Outfit,Double>>rates=new HashMap<>();
	@Builder.Default int party=1;
	/** Inventory slots the whole fight's switch items may take, a raid's included. */
	@Builder.Default int switchSlots=DEFAULT_SWITCH_SLOTS;
	/** Items a target's setup may change from the worn one, unless overridden. */
	@Builder.Default int maxSwitches=DEFAULT_MAX_SWITCHES;
	/** The choices for this layout, including its room exclusions and per-target overrides. */
	@Builder.Default FightChoices choices=FightChoices.NONE;
	/** The resolved raid order, including fixed rooms omitted from an automatic route. */
	@Builder.Default List<Integer>order=List.of();

	/** Its own override, else its group's, else the boss's or raid's, else the default. */
	int maxSwitches(int target,int group){var shared=choices.getGroupMax().getOrDefault(group,choices.getBoss());
		return Math.max(0,choices.getMaxSwitches().getOrDefault(target,shared==null?maxSwitches:shared));}}

/** A planned group, ready to show. */
@Value @RequiredArgsConstructor @AllArgsConstructor public static class Result{
	Fights.Fight fight;
	Fights.Group group;
	/** The setup to wear going in; null when no allowed setup damages any target. */
	Outfit worn;
	/** The switch and spec weapon items to carry. */
	List<Gear>carried;
	/** Each item carried into the fight takes one switch slot. */
	public int getSlots(){return carried.size();}
	/** The switch slots it was planned within. */
	int slotLimit;
	List<Row>rows;
	List<SpecUse>specs;
	/** Percent of special attack energy the specials are planned from: a full bar, or what one kill regenerates. */
	double energy;
	/** Why a style pick was dropped, and targets nothing allowed damages. */
	List<String>notes;
	/** A raid's groups, each with its base setup as the worn one; empty for a boss fight. */
	List<Result>groups;
	@lombok.experimental.NonFinal ArchiveRole role;
	@With @lombok.experimental.NonFinal Set<Toa>toa=Set.of();
	List<String>tips=new ArrayList<>();
	Map<Integer,String>savings=new HashMap<>();
	final List<com.bestgearsetupfights.supplies.Supplies.Supply>supplies=new ArrayList<>();
	final Set<Integer>utilityRunes=new LinkedHashSet<>();

	/** Extra stack loaded into Dizana's quiver before entry. */
	public Gear quiverAmmo(){return worn==null?null:parts().stream().flatMap(part->Stream.concat(part.rows.stream().map(Row::getOutfit),part.specs.stream().map(SpecUse::getHeld)))
			.filter(Objects::nonNull).map(o->FightPlan.pouch(worn,o)).filter(a->a!=null&&!carried.contains(a)).findFirst().orElse(null);}

	/** The planned rooms or, for a single fight, the fight itself. */
	public List<Result>parts(){return groups.isEmpty()?List.of(this):groups;}

	/** Carried items used only for special attacks, excluding ordinary gear from every room. */
	public List<Integer>specItems(){var special=new HashSet<Integer>();
		var regular=new HashSet<Integer>();
		for(Result part:parts()){for(SpecUse spec:part.specs)FightPlan.items(spec.held).forEach(item->special.add(item.getId()));
			for(Row row:part.rows){if(row.outfit!=null)FightPlan.items(row.outfit).forEach(item->regular.add(item.getId()));}}
		if(role!=null)FightPlan.items(role.getOutfit()).forEach(item->regular.add(item.getId()));
		if(toa.contains(Toa.HEAL))special.add(net.runelite.api.gameval.ItemID.KERIS_PARTISAN_SUN);
		special.removeAll(regular);
		return carried.stream().map(Gear::getId).filter(special::contains).collect(toList());}

	/** Seconds over the targets something damages. */
	public double getTotalSeconds(){return rows.stream().mapToDouble(Row::getSeconds).filter(Double::isFinite).sum()+groups.stream().mapToDouble(Result::getTotalSeconds).sum();}}

/** One target of the plan. */
@Value public static class Row{
	/** Combat engine for a target included in the plan. */
	public EngineAccess engine(){return searched.engine;}
	String label;
	String monster;
	/** The result tab picked, or null for Auto. */
	Style.Type picked;
	int maxSwitches;
	/** The setup used, the worn one when nothing is switched. */
	Outfit outfit;
	/** The combat class and result tab it attacks with. */
	Combat style;
	Style.Type tab;
	/** The items switched in from the worn setup: as many as the clicks. */
	List<Gear>switchedIn;
	/** Seconds to deal its work per kill, special attacks included; infinite when nothing damages it. */
	double seconds;
	/** Its setup's attacks on the target, before any stat drain; null when nothing damages it. */
	Dps stats;
	/** The target's search, for showing its other setups; null when its group was left out. */
	@EqualsAndHashCode.Exclude @ToString.Exclude Searched searched;

	/** The items of its setup that this going-in setup doesn't wear. */
	public List<Gear>changedFrom(Outfit goingIn){return outfit==null?List.of():FightPlan.changed(goingIn,outfit);}}

/** Special attacks with one weapon on one target. */
@Value public static class SpecUse{
	/** The worn setup holding the spec weapon. */
	Outfit held;
	String special;
	int row;
	int uses;
	/** Its stat drain is planned on. */
	boolean drain;}

/** The plan, or null when cancelled. Picks that can't be honoured are dropped, with a note why. */
public static Result plan(Request request,BooleanSupplier cancelled){if(request.fight.isRaid())return RaidPlanner.plan(request,cancelled);
	var group=new Prepared(request,request.group,cancelled);
	FightPlan.Plan plan=group.plan(request.switchSlots,new ArrayList<>(group.candidates),Integer.MAX_VALUE,false,cancelled);
	return cancelled.getAsBoolean()?null:group.result(plan);}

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

	Prepared(Request request,int index,BooleanSupplier cancelled){this.request=request;
		this.index=index;
		var groups=request.fight.getGroups();
		group=groups.get(index);
		int before=0;
		int total=0;
		for(int g=0;g<groups.size();g++){if(g==index)before=total;
			total+=groups.get(g).getTargets().size();}
		if(request.targets.size()!=total)throw new IllegalArgumentException(total+" targets searched as "+request.targets.size());
		var searched=new ArrayList<Searched>();
		for(var target:group.getTargets()){int slot=before++;
			if(!request.choices.getSkipped().contains(slot)&&!request.choices.omit(target)){catalog.add(slot);
				targets.add(request.choices.getNoMelee().contains(slot)?target.withoutMelee():target);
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
			int stack=choices.stack(request.party);
			work[i]=stack>1&&Maiden.TARGET.equals(target.getMonster())?3*hp*stack:target.work(request.party,hp)*choices.weight(target.getMonster(),request.party);
			if(i==0&&hits()!=null)work[i]=Math.max(1,work[i]-(double)hits().get(3)/request.party);
			// Weighted share, retaining both hands for the last phase and cross-cover.
			int role=request.choices.cox("Team role");
			if(request.party>1&&role!=0&&target.getMonster().endsWith(" hand)")&&group.getLabel().equals("Great Olm")){boolean mage=target.getMonster().contains("mage");
				work[i]*=role==3?(mage?1.25:.75):mage==(role==1)?1.5:.5;}
			if(request.choices.getToa().contains(Toa.BUTTERFLY)&&target.getLabel().equals("Praying melee"))work[i]*=3;
			bar[i]=target.getBar();
			cap[i]=target.cap(request.party,hp);
			maxSwitches[i]=request.maxSwitches(catalog.get(i),request.fight.isRaid()?index:-1);
			one.setups.forEach((cls,setups)->{if(target.allows(cls))setups.forEach(setup->candidates.add(setup.getLoadout()));});
			var pick=request.choices.getStyles().get(catalog.get(i));
			if(pick==null)continue;
			var picked=one.of(pick);
			if(!target.allows(pick)){notes.add(target.getLabel()+": "+name(pick)+" can't attack it, so it is planned on Auto.");
			}else if(picked.isEmpty()){notes.add(target.getLabel()+": no "+pickName(i,pick)+" setup was found, so it is planned on Auto.");
			}else{honoured.put(i,pick);
				picked.forEach(setup->candidates.add(setup.getLoadout()));}}
		engine=searched.get(0).engine;
		Predicate<Collection<Gear>>mode=items->(limits.getMode()!=SearchMode.BUDGET||purchaseCost(items,engine::itemCost)<=limits.getBudget())&&(!limits.isWildernessRiskLimited()||items.stream().filter(engine::expensive).map(Gear::getId).distinct()
			.count()<=Math.max(0,limits.getMaxExpensiveItems())&&lost(items,engine::riskValue,limits)<=limits.getMaxTotalRisk());
		// What the fight hands out costs and risks nothing.
		allowed=limits.getMode()!=SearchMode.BUDGET&&!limits.isWildernessRiskLimited()?FightPlan.ANY:items->mode.test(items.stream().filter(item->!FightPlan.given(item)).collect(toList()));
		model=new EngineModel(targets,searched,this,limits,specials(searched),cancelled);
		if(request.fight.is("tfa")){var c=request.choices;
			model.delay=Math.max(c.cox("Movement"),c.cox("Learner"));
			String key=group.getLabel()+" ";
			boolean custom=c.cox(key+"team")==1;
			if(!c.teamAuto()||custom)model.assign(c,custom?key:null);
			model.archive=new ArchiveTiming(group.getLabel(),c,work);}
		model.options=request.choices.getToa();}

	/**
	 * The group's plan, within at most this many switches per target too; a pick whose target then deals no damage
	 * needs more than fits, so it is planned again without. Only the plan within the player's own limits drops it for
	 * good, with a note; a trial (a raid's tighter or one-spellbook try) keeps every pick afterwards.
	 */
	FightPlan.Plan plan(int slots,List<Outfit>pool,int most,boolean trial,BooleanSupplier cancelled){int[] max=Arrays.stream(maxSwitches).map(m->Math.min(m,most)).toArray();
		var picks=new HashMap<>(honoured);
		boolean checkCasts="vorkath".equals(request.fight.getKey());
		boolean preferCrumble=false;
		try{while(true){
				// A ranged weapon pick may be dropped later. Add casts once Auto or Magic applies.
				if(checkCasts&&honoured.getOrDefault(1,Style.Type.MAGIC)==Style.Type.MAGIC){checkCasts=false;
					preferCrumble=request.targets.get(1).engine.addCasts(pool,cancelled);
					model.crumble=preferCrumble;}
				var plan=FightPlan.plan(pool,work,bar,cap,model,request.limits.getSpecEnergy()==SpecEnergy.FULL_BAR,slots,max,request.limits.getLocks().keySet(),allowed,cancelled,!request.fight.isRaid());
				// Allow the ordinary fallback before giving up any target or explicit pick.
				if(model.crumble&&(plan==null||!Arrays.stream(plan.getSeconds()).allMatch(Double::isFinite))){model.crumble=false;
					continue;}
				// None, and no pick to blame: nothing allowed damages any target, as the rows say.
				if(cancelled.getAsBoolean()||plan==null&&(honoured.isEmpty()||pool.stream().noneMatch(outfit->allowed.test(FightPlan.items(outfit))))){return null;}
				var unfit=honoured.keySet().stream().sorted().filter(i->plan==null||Double.isInfinite(plan.getSeconds()[i])).collect(toList());
				if(unfit.isEmpty())return plan;
				// Retry the preferred spell when a failed weapon pick returns to Auto.
				model.crumble=preferCrumble;
				for(int i:unfit){var pick=honoured.remove(i);
					if(!trial){notes.add(targets.get(i).getLabel()+": no "+pickName(i,pick)+(request.choices.getWeapons().containsKey(catalog.get(i))?" setup is available under these settings":plan==null
							?" setup allowed damages it":" setup fits "+slots+" switch slots and "+maxSwitches[i]+" Max switches")+", so it is planned on Auto.");}}}}finally{if(trial)honoured.putAll(picks);}}

	List<Integer> hits(){return request.party>1?request.choices.getTeam().get(index):null;}

	String pickName(int i,Style.Type pick){return name(pick)+(request.choices.getWeapons().containsKey(catalog.get(i))?" (picked weapon)":"");}

	/** The group's rows from its plan, none set up when there is no plan. */
	Result result(FightPlan.Plan plan){var rows=new ArrayList<Row>();
		for(int i=0;i<n;i++){var target=targets.get(i);
			var used=plan==null?null:plan.getUsed().get(i);
			double seconds=plan==null?Double.POSITIVE_INFINITY:plan.getSeconds()[i];
			boolean damaged=Double.isFinite(seconds);
			var stats=damaged?model.stats(used,i):null;
			// Include the actual miss chance after selecting a reliable Crumble Undead outfit.
			if(model.crumble&&i==1&&damaged)seconds=work[i]/stats.getPrimaryDps();
			if(damaged&&target.getMonster().equals("glowing crystal (normal)")&&seconds>=40)notes.add("Crystals may exceed the shared 40s window. Consider a stab switch.");
			if(!damaged)notes.add(target.getLabel()+": nothing allowed damages it.");
			rows.add(new Row(target.getLabel(),target.getMonster(),honoured.get(i),maxSwitches[i],used,damaged?EngineAccess.classOf(used):null,damaged?EngineAccess.tabType(used):null,used==null?List.of():plan.switches(i),seconds,stats,model.searched.get(i)));}
		if(plan==null){return new Result(request.fight,group,null,List.of(),request.switchSlots,rows,List.of(),0,notes,List.of());}
		var specs=plan.getSpecs().stream().map(spec->new SpecUse(spec.getHeld(),model.special(spec.getHeld()).getName()+(model.sote(spec.getPhase())?" (P"+(spec.getThird()+1)+")":""),spec.getPhase(),spec.getUses(),spec.isDrain())).collect(toList());
		return new Result(request.fight,group,plan.getWorn(),plan.getCarried(),request.switchSlots,rows,specs,plan.getEnergy(),notes,List.of());}}

/** One purchase per id, including darts used both as a thrown weapon and loaded ammunition. */
static long purchaseCost(Collection<Gear>items,ToLongFunction<Gear>cost){var seen=new HashSet<Integer>();
	long total=0;
	for(Gear item:items){if(seen.add(item.getId()))total+=cost.applyAsLong(item);}
	return total;}

/**
 * GP lost dying with all of these, worn and carried: each different item's risk value but the most valuable ones
 * kept, counted only up to just past the limit's total risk; 0 when no total risk is set.
 */
static long lost(Collection<Gear>items,ToLongFunction<Gear>value,Limits limits){long cap=limits.getMaxTotalRisk();
	if(!limits.isWildernessRiskLimited()||cap<=0)return 0;
	var values=new HashMap<Integer,Long>();
	items.forEach(item->values.put(item.getId(),value.applyAsLong(item)));
	long[] sorted=values.values().stream().mapToLong(v->-v).sorted().map(v->-v).toArray();
	long lost=0;
	for(int i=Math.max(0,limits.getMaxExpensiveItems());i<sorted.length&&lost<=cap;i++)lost=sorted[i]>cap-lost?cap+1:lost+sorted[i];
	return lost;}

/**
 * The special attacks every target's search planned, each target's own, not only the candidates': a setup two
 * targets found is a candidate once, with one target's spec.
 */
static List<SpecialPlan>specials(List<Searched>targets){var found=new LinkedHashSet<SpecialPlan>();
	targets.forEach(target->Stream.concat(target.setups.values().stream(),target.typed.values().stream()).forEach(setups->setups.stream().map(Setup::getSpecial).filter(Objects::nonNull).forEach(found::add)));
	return new ArrayList<>(found);}

static String name(Style.Type type){return Game.titleCase(type.name().toLowerCase(Locale.ROOT));}

/** The plan's damage numbers from each target's engine. */
@RequiredArgsConstructor static final class EngineModel implements FightPlan.Model{
	private final List<Fights.Target>targets;
	private final List<Searched>searched;
	/** A picked target is damaged only by setups of its pick; specials stay free. */
	private final Prepared group;
	private final Limits limits;
	/** The special attacks the targets' searches planned. */
	private final List<SpecialPlan>planned;
	private final BooleanSupplier cancelled;
	private final Map<Outfit,Optional<SpecialAttack>>specials=new HashMap<>();
	/** Set while a raid plans its groups' gear; it picks spec weapons for the whole raid afterwards. */
	boolean specsOff;
	boolean raw;
	int delay;
	ArchiveTiming archive;
	public ArchiveTiming archive(){return archive;}
	private boolean moving(int i){return delay>0&&ArchiveTiming.MOVING.contains(targets.get(i).getLabel());}

	boolean waves(){return targets.stream().anyMatch(t->FightSearch.wave(t.getMonster()));}
	boolean crumble;

	String monster(int i){return targets.get(i).getMonster();}
	public boolean sote(int i){return monster(i).equals("sotetseg (normal)");}
	private final Map<Outfit,Integer> speeds=new HashMap<>();
	public int bloat(Outfit o,int i){return o.getStyle()!=null&&monster(i).equals("pestilent bloat (normal)")?speeds.computeIfAbsent(o,k->stats(k,i).getAttackSpeedTicks()):0;}

	public Specials team(int i,int third){var hits=group.hits();
		if(hits==null||i!=0||limits.getDrainSpecs()!=DrainSpecs.EXPECTED)return Specials.NONE;
		int n=sote(i)?3:1,offset=n-third-1;
		return Specials.builder().elderMaul((hits.get(0)+offset)/n).dragonWarhammer((hits.get(1)+offset)/n).bandosGodswordDamage((hits.get(2)+offset)/n).build();}

	boolean freeze(int i){return group.request.choices.isFreeze()&&Maiden.TARGET.equals(monster(i));}

	Set<Toa>options;

	public Set<Slot>locked(){return limits.getLocks().keySet();}
	public Set<Toa>toa(){return options==null?Set.of():options;}
	public boolean wardens(){return group!=null&&group.group.getLabel().equals("Wardens");}
	public boolean shield(int i){return monster(i).endsWith("warden (phase 2)");}
	public int core(){if(wardens())for(int i=0;i<targets.size();i++)if(monster(i).endsWith("warden (core-ejected)"))return i;
		return-1;}

	public Dps stats(Outfit o,int i){var e=searched.get(i).engine;
		return freeze(i)?Maiden.stats(o,e):cycle(o,i,e.stats(o));}

	// Solo 4:1 and 3:0 use all four-tick swings. A five-tick swing may lose time to movement.
	private Dps cycle(Outfit o,int i,Dps hit){if(hit.getDps()<=0)return hit;
		double ticks;
		if(moving(i))ticks=hit.getExpectedSpeedTicks()+delay;
		else if(hit.getAttackSpeedTicks()!=5)return hit;
		else{ticks=cycleTicks(monster(i),group.request.party,group.request.choices);
			if(ticks==5)return hit;}
		var engine=searched.get(i).engine;
		double pet=engine.support(o).contains(SupportSpell.THRALL)?engine.thrall().getDps():0;
		return hit.withExtraDps(-pet).withExpectedSpeed(ticks).withExtraDps(pet);}

	static double cycleTicks(String name,int party,FightChoices choices){if(party!=1||choices.cox("Solo Olm")==2)return 5;
		if(name.equals("great olm (melee hand)"))return 16.0/3;
		return name.equals("great olm (mage hand)")&&choices.cox("Solo Olm")==0?6:5;}

	private boolean allows(Outfit outfit,int i){var cls=EngineAccess.classOf(outfit);
		return cls!=null&&targets.get(i).allows(cls);}

	@Override public double dps(Outfit outfit,int i,Specials drains){var engine=searched.get(i).engine;
		if(crumble&&i==1&&!engine.crumble(outfit)||!ArchiveAdds.allows(engine.getMonster().getId(),outfit.getWeapon(),outfit.getSpell(),EngineAccess.classOf(outfit)))return 0;
		var tab=EngineAccess.tabType(outfit);
		var pick=group.honoured.get(i);
		var weapon=pick==null?null:group.request.choices.getWeapons().get(group.catalog.get(i));
		if(!allows(outfit,i)||pick!=null&&pick!=tab||weapon!=null&&weapon!=(outfit.getWeapon()==null?0:outfit.getWeapon().getId()))return 0;
		if(specsOff&&pick==null&&"ocellus (phase 2)".equals(monster(i))&&EngineAccess.classOf(outfit)!=Combat.RANGED&&!searched.get(i).setups.getOrDefault(Combat.RANGED,List.of()).isEmpty())return engine.dps(outfit,drains)/100;
		// After a failed pick, compare a remaining Crumble cast using its actual hit chance.
		if(!crumble&&engine.crumble(outfit))return engine.stats(outfit).getPrimaryDps();
		// Price slower attacks per Nylocas, without overwhelming the other rooms when switches are tight.
		if(specsOff&&!raw&&FightSearch.wave(monster(i))&&engine.protectedSetup(outfit)){var hit=engine.stats(outfit);
			double hp=group.cap[i],rate=hit.getPrimaryDps();
			return rate/(1+rate*FightSearch.waveCost(hit,hp)/hp);}
		// A setup borrowed from another room must still use a spell from the freezer search.
		if(freeze(i))return searched.get(i).of(Style.Type.MAGIC).stream().anyMatch(s->s.getLoadout().getSpell()==outfit.getSpell())?Maiden.rate(outfit,engine,specsOff):0;
		var target=monster(i);
		if(moving(i)||target.startsWith("great olm")&&cycleTicks(target,group.request.party,group.request.choices)!=5)return engine.protectedSetup(outfit)?cycle(outfit,i,engine.stats(outfit,drains)).getDps():0;
		// One timer pauses between crystals, so compare their combined active time. Price overruns only during switch selection.
		if(specsOff&&target.equals("glowing crystal (normal)")){double rate=engine.dps(outfit,drains);
			double time=group.work[i]/rate;
			return group.work[i]/(time+Math.max(0,time-40));}
		if(drains.isAny())return engine.dps(outfit,drains);
		return group.request.rates.computeIfAbsent(engine,k->new HashMap<>()).computeIfAbsent(outfit,o->engine.dps(o,drains));}

	@Override public double[] spec(Outfit held,int i,Specials drains){if(crumble&&i==1||freeze(i)||searched.get(i).engine.utility()||searched.get(i).engine.getMonster().getId()==16687)return new double[3];
		return allows(held,i)?searched.get(i).engine.spec(held,drains):new double[3];}

	/**
	 * The specials the searches planned, then every spec weapon the account may use in each class a target allows.
	 * Locked slots keep the worn items, so a locked weapon slot switches to no spec weapon.
	 */
	@Override public List<Outfit>specs(Outfit worn){if(!limits.isKillSpecials()||specsOff)return List.of();
		var held=planned.stream().map(special->EngineAccess.specOutfit(worn,special)).filter(Objects::nonNull).collect(toList());
		for(int i=0;i<targets.size()&&!cancelled.getAsBoolean();i++){for(Combat cls:Combat.values()){if(targets.get(i).allows(cls))held.addAll(searched.get(i).engine.specOutfits(worn,cls,cancelled));}}
		var locked=limits.getLocks().keySet();
		// At Tekton even guaranteed misses can still drain.
		return held.stream().distinct().filter(h->limits.getStyles().contains(EngineAccess.tabType(h))).filter(h->locked.stream().allMatch(slot->Objects.equals(h.get(slot),worn.get(slot))))
			.filter(h->special(h)!=null&&(!worst()||special(h).getDrain()==SpecialAttack.Drain.NONE||guaranteed(h,0)||tekton()&&special(h).getDrain()==SpecialAttack.Drain.BANDOS_GODSWORD)).collect(toList());}

	/** The spec weapon's special, from the first target it can be used on; null if none. */
	SpecialAttack special(Outfit held){return specials.computeIfAbsent(held,h->searched.stream().map(target->target.engine.special(h)).filter(Objects::nonNull).findFirst()).orElse(null);}

	@Override public List<Outfit>variants(int i,Outfit used,Outfit held){if(held.getStyle().isMelee()&&monster(i).endsWith("warden (core-ejected)")){
			var core=FightPlan.switchTo(used,held,Set.of(Slot.WEAPON),limits.getLocks().keySet());
			if(core!=null&&special(core)!=null)return List.of(held,core);}
		return List.of(held);}

	@Override public int energy(Outfit held){return special(held).getEnergy();}

	@Override public boolean worst(){return limits.getDrainSpecs()==DrainSpecs.ALL_MISS;}

	private boolean tekton(){return monster(0).startsWith("tekton (");}

	private boolean custom(){return group!=null&&group.request.fight.is("cox")&&group.request.choices.cox("Custom team")==1;}

	@Override public int players(int i){return team==null&&group.hits()==null&&targets.get(i).isSplit()&&!custom()?Math.max(1,group.request.party):1;}

	private List<FightPlan.Spec>team;

	@Override public List<FightPlan.Spec>team(){return team==null?List.of():team;}

	/** Each teammate opens at the first legal phase per health bar. Estimate rolls at the player's levels with
	 * the charged weapon alone, independently of the player's locks, ownership, inventory and personal specials. */
	void assign(FightChoices c,String key){team=new ArrayList<>();
		if(!limits.isKillSpecials()||limits.getDrainSpecs()!=DrainSpecs.EXPECTED)return;
		int left=Math.min(8,group.request.party)-1;
		int[] counts=key==null?new int[]{c.getTeamRalos(),c.getTeamMaul(),0,c.getTeamBgs()}:new int[]{c.cox(key+"Ralos"),c.cox(key+"Maul"),c.cox(key+"DWH"),c.cox(key+"BGS")};
		int[] ids={28922,21003,13576,11804};
		if(Arrays.stream(counts).sum()>left)group.notes.add("Extra openers exceed the party size and were ignored.");
		var landed=new HashMap<String,Specials>();
		for(int k=0;k<ids.length;k++){int n=Math.min(counts[k],left);
			if(n<=0)continue;
			left-=n;
			var held=new Outfit();
			held.set(Slot.WEAPON,group.engine.getData().findItem(ids[k]));
			held.setStyle(Style.parse(held.getWeapon().getStyles().get(0)));
			var seen=new HashSet<String>();
			for(int i=0;i<group.n;i++)if(group.bar[i]!=null&&targets.get(i).isSplit()&&allows(held,i)&&!targets.get(i).crystal()&&seen.add(group.bar[i])){team.add(new FightPlan.Spec(held,i,n,true));
					String bar=group.bar[i];
					var m=searched.get(i).engine.getMonster();
					var d=landed.getOrDefault(bar,Specials.NONE);
					for(int a=0;a<n;a++){var before=d.apply(m);
						if(before.getDefenceLevel()==before.getDefenceFloor()){if(!group.notes.contains(WARNING))group.notes.add(WARNING);
							break;}
						d=landed(held,d,30);
						if(k==0)d=landed(held,d,0);}
					landed.put(bar,d);}}}

	private static final String WARNING="A team opener may be redundant if earlier drains land (30 damage per BGS).";

	@Override public int hands(){return monster(0).equals("great olm (melee hand)")?(int)targets.get(0).count(group.request.party):1;}

	@Override public Specials team(int i){if(i!=0||!custom()||limits.getDrainSpecs()!=DrainSpecs.EXPECTED||hands()==1&&!tekton())return Specials.NONE;
		var c=group.request.choices;
		int others=Math.max(0,group.request.party-1),mauls=Math.min(c.cox("Mauls"),others);
		int hammers=Math.min(c.cox("Hammers"),others-mauls);
		return Specials.builder().elderMaul(mauls).dragonWarhammer(hammers).bandosGodswordDamage(30*Math.min(c.cox("BGS"),others-mauls-hammers)).build();}

	@Override public Specials missed(Outfit held,int i,Specials drains,int misses){if(!tekton())return drains;
		boolean hammer=guaranteed(held,i);
		if(!hammer&&special(held).getDrain()!=SpecialAttack.Drain.BANDOS_GODSWORD)return drains;
		int def=drains.apply(searched.get(i).engine.getMonster()).getDefenceLevel(),left=def;
		while(misses-->0)left-=hammer?left/20:10;
		return drains.withBandosGodswordDamage(drains.getBandosGodswordDamage()+def-Math.max(0,left));}

	@Override public boolean guaranteed(Outfit held,int i){if(!tekton())return false;
		var name=special(held).getName();
		return name.equals("Dragon warhammer")||name.equals("Elder maul");}

	@Override public Specials landed(Outfit held,Specials drains,double damage){return limits.getDrainSpecs()==DrainSpecs.DAMAGE_ONLY?drains:drains.landed(special(held).getDrain(),(int)Math.round(damage));}

	@Override public double regen(Outfit outfit){return EngineAccess.regen(outfit);}}}

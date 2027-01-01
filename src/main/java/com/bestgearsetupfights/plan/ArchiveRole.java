package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.FightPlanner.*;
import com.bestgearsetupfights.supplies.Runes;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import lombok.Value;
import static com.bestgearsetupfights.plan.FightPlan.*;
import static com.bestgearsetupfights.plan.Maiden.*;

/** Utility casts from the room's damage setup. They do not add a fictitious kill to the raid. */
@Value
public class ArchiveRole{
String label;
List<Spell> spells;
Outfit outfit;
int switches;
String summary;


/** A staff or tome can substitute for a different rune on each cast. */
public Set<Integer> runes(){
	var all=new LinkedHashSet<Integer>();
	var cast=outfit.copy();
	for(Spell spell:spells){
		cast.setSpell(spell);
		all.addAll(Runes.required(new Setup(Combat.MAGIC,cast,null,0,0,Set.of(),Set.of(),null,null)));}
	return all;}

static String room(Fights.Fight fight,FightChoices c){
	if("tfa".equals(fight.getRaid()))
		for(int i=0;i<fight.getGroups().size();i++){
			String name=fight.getGroups().get(i).getLabel();
			if(!c.getExcluded().contains(i)&&(name.equals("Dagon'hai")&&c.isDagonCaster()||name.equals("Xarth")&&c.isXarthFreezer()))return name;}
	return null;}

/** Wiki: Corpse (Xarth), Accuracy thresholds. Use base Magic so a boost wearing off cannot break the freeze. */
static int minimum(Outfit o,int magic,double prayer){
	int level=level(o,magic,prayer);
	String w=name(o,Slot.WEAPON),spell=o.getSpell().getLowerName();
	boolean water=spell.startsWith("water ");
	boolean smoke=water&&(w.startsWith("smoke battlestaff")||w.startsWith("mystic smoke staff"));
	int need=(magic+9)*139;
	int bonus=(need+level-1)/level;
	for(;bonus>0;bonus--){
		int roll=(bonus-1)*level;
		int hit=smoke||spell.startsWith("ice ")&&w.startsWith("ice ancient sceptre")?roll*11/10:roll;
		if(water&&name(o,Slot.SHIELD).equals("tome of water"))hit=hit*6/5;
		if(hit+(water?roll*2/5:0)<need)break;}
	return bonus-64;}

static Result plan(Request request,BooleanSupplier cancelled){
	Result original=FightPlanner.plan(request,cancelled);
	String room=room(request.getFight(),request.getChoices());
	if(room==null || original==null || original.getWorn()==null)return original;
	boolean freeze=room.equals("Xarth");
	String label=freeze?"Xarth corpses":"Dagon'hai interrupts";
	Result trial=original;
	int cap=request.getSwitchSlots();
	while(trial!=null&&!cancelled.getAsBoolean()){
		var rows=trial.getGroups().stream().filter(g->room.equals(g.getGroup().getLabel())).findFirst().get().getRows();
		Row row=rows.get(rows.size()-1);
		if(row.getStats()==null ||!request.getLimits().getStyles().contains(Style.Type.MAGIC))break;
		var search=new Switch(row,request.getLimits(),trial,freeze,cancelled);
		if(search.spells.isEmpty())break;
		search.tryGear(0,row.getOutfit(),0,0,search.budget);
		// If the shortest switch does not fit, try a longer one reusing more of the existing kit.
		if(search.best!=null && trial.getSlots()+search.slots>request.getSwitchSlots()){
			search.free=request.getSwitchSlots()-trial.getSlots();
			search.clicks=row.getMaxSwitches();
			search.tryGear(0,row.getOutfit(),0,0,search.budget);}
		if(search.best==null)break;
		var carried=new ArrayList<>(trial.getCarried());
		var kit=search.best;
		var changes=changed(row.getOutfit(),kit);
		for(Gear item:changes)if(!search.have.contains(item))carried.add(item);
		var p=search.prayer;
		String summary=label+" from "+row.getLabel()+": "+(changes.isEmpty()?"no changes":
			changes.stream().map(Gear::getName).collect(Collectors.joining(", ")))+". Magic attack "
			+bonus(kit)+" / "+search.need(kit)+(freeze&&p!=null?" with "+p.getName():"")+".";
		var role=new ArchiveRole(label,search.spells,kit,changes.size(),summary);
		int space=Math.min(request.getSwitchSlots(),Packing.CELLS-1-role.runes().size());
		if(carried.size()<=space){
			var result=new Result(trial.getFight(),null,trial.getWorn(),carried,request.getSwitchSlots(),List.of(),List.of(),0,trial.getNotes(),trial.getGroups(),role,trial.getToa());
			result.getTips().addAll(trial.getTips());
			if(request.getChoices().cox("Savings")!=0){
				result.getSavings().putAll(trial.getSavings());
				for(var item:items(kit))if(carried.contains(item))result.getSavings().put(item.getId(),"Used for "+label);}
			return result;}
		cap-=carried.size()-space;
		if(cap<0)break;
		trial=FightPlanner.plan(request.toBuilder().switchSlots(cap).build(),cancelled);}
	original.getNotes().add(label+": no guaranteed switch. Check "+(freeze?"water, ice or Undead Grasp":"all four standard elements")+", Magic gear and switch limits.");
	return original;}

/** Explore switches from the actual attack outfit, keeping separate candidates for carried gear and special effects. */
private static class Switch{
	final List<List<Gear>> options=new ArrayList<>();
	final Set<Gear> have=new HashSet<>();
	final List<Spell> spells=new ArrayList<>();
	final Limits limits;
	final EngineAccess engine;
	final BooleanSupplier cancelled;
	final OffensivePrayer prayer;
	final long budget;
	final boolean freeze;
	int clicks,slots=Integer.MAX_VALUE,free=Integer.MAX_VALUE;
	Outfit best;

	Switch(Row row,Limits limits,Result plan,boolean freeze,BooleanSupplier cancelled){
		this.limits=limits;
		this.cancelled=cancelled;
		this.freeze=freeze;
		engine=row.getSearched().getEngine();
		prayer=engine.getPrayers().get(Combat.MAGIC);
		clicks=row.getMaxSwitches();
		have.addAll(items(plan.getWorn()));
		have.addAll(plan.getCarried());
		for(Result group:plan.getGroups()){
			for(Row r:group.getRows())if(r.getOutfit()!=null)have.addAll(items(r.getOutfit()));
			for(SpecUse use:group.getSpecs())have.addAll(items(use.getHeld()));}
		budget=limits.getMode()==SearchMode.BUDGET?limits.getBudget()-FightPlanner.purchaseCost(have,engine::itemCost):Long.MAX_VALUE;
		var allowed=SpellRules.autocastSpells(engine.getData(),engine.getLevels().getMagic(),engine.getMonster(),limits);
		for(String prefix:freeze?List.of("water ","ice ","undead grasp"):List.of("wind ","water ","earth ","fire "))
			allowed.stream().filter(s->s.getLowerName().startsWith(prefix)).max(Comparator.comparingInt(Spell::getLevel)).ifPresent(spells::add);
		if(spells.size()!=(freeze?1:4)){
			spells.clear();
			return;}
		for(Slot slot:Slot.values()){
			if(limits.getLocks().containsKey(slot))continue;
			var picks=new ArrayList<Gear>();
			for(Gear g:engine.getData().getItems(slot)){
				if(g.getMagicBonus()<0||!engine.usable(g)||!valid(g)||cost(g)>budget)continue;
				if(picks.stream().anyMatch(p->dominates(p,g)))continue;
				picks.removeIf(p->dominates(g,p));
				picks.add(g);}
			if(!picks.isEmpty())options.add(picks);}}

	boolean valid(Gear g){
		if(g.getSlot()!=Slot.WEAPON)return true;
		return limits.getWeaponHands()!=(g.isTwoHanded()?WeaponHands.ONE_HANDED:WeaponHands.TWO_HANDED)
			&&(!limits.isPreventManualCast()||spells.stream().allMatch(s->s.castableWith(g.getCombatId())));}

	long cost(Gear g){return budget==Long.MAX_VALUE||have.contains(g)?0:engine.itemCost(g);}

	boolean dominates(Gear a,Gear b){
		if(a.getMagicBonus()<b.getMagicBonus()||a.isTwoHanded()!=b.isTwoHanded()||have.contains(b)&&!have.contains(a)||cost(a)>cost(b))return false;
		String name=b.getLowerCombatName();
		return!freeze||!(name.startsWith("ice ancient sceptre")||name.contains("smoke")
			||name.contains("void")||name.equals("tome of water"))||name.equals(a.getLowerCombatName());}

	int need(Outfit o){
		return freeze?minimum(o,engine.getLevels().getMagic(),prayer==null?0:prayer.getAccuracyPercent()):75;}

	void tryGear(int i,Outfit o,int count,int extra,long left){
		if(extra>free || count>clicks || count==clicks && extra>=slots || left<0 || cancelled.getAsBoolean())return;
		if(i==options.size()){
			if(limits.isPreventManualCast()&&(o.getWeapon()==null||!valid(o.getWeapon())))return;
			var cast=o.copy();
			cast.setSpell(spells.get(0));
			cast.setStyle(limits.isPreventManualCast()?Style.parse("spell,magic,magic"):Style.MANUAL_CAST);
			if(cast.getWeapon()!=null&&!AttackReach.canReach(engine.getMonster(),cast.getWeapon(),cast.getStyle(),limits.getTargetDistance())||bonus(cast)<need(cast))return;
			best=cast;
			clicks=count;
			slots=extra;
			return;}
		tryGear(i+1,o,count,extra,left);
		if(count>=clicks)return;
		for(Gear g:options.get(i)){
			Slot slot=g.getSlot();
			if(o.get(slot)==g || slot==Slot.SHIELD && o.getWeapon()!=null && o.getWeapon().isTwoHanded())continue;
			var next=o.copy();
			next.set(slot,g);
			if(slot==Slot.WEAPON){
				next.setLoadedAmmo(null);
				if(g.isTwoHanded()){
					if(limits.getLocks().containsKey(Slot.SHIELD)&&o.get(Slot.SHIELD)!=null)continue;
					next.set(Slot.SHIELD,null);}}
			tryGear(i+1,next,count+1,extra+(have.contains(g)?0:1),left-cost(g));}
	}}
}

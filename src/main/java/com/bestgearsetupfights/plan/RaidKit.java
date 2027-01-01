package com.bestgearsetupfights.plan;

import static java.lang.Math.*;
import static com.bestgearsetupfights.plan.Fights.tip;
import com.bestgearsetupfights.SearchResults;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.BoostAccess;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.FightPlanner.Result;
import com.bestgearsetupfights.plan.FightPlanner.Row;
import com.bestgearsetupfights.supplies.RaidPrayer;
import com.bestgearsetupfights.supplies.Supplies;
import com.bestgearsetupfights.supplies.Supplies.Supply;
import java.util.*;
import net.runelite.api.gameval.ItemID;

/** Shared supply calculations for switch selection and the bank layout. */
public final class RaidKit{
private RaidKit(){}

public static Setup planned(EngineAccess engine,Row row,Setup found,FightPlanner.SpecUse spec){var worn=row.outfit;
	SpecialPlan special=null;
	if(spec!=null){var held=spec.held;
		boolean switched=held.getWeapon()!=worn.getWeapon();
		var offhand=held.get(Slot.SHIELD);
		var ammunition=held.get(Slot.AMMO);
		special=new SpecialPlan(held.getWeapon(),offhand!=worn.get(Slot.SHIELD)?offhand:null,ammunition!=worn.get(Slot.AMMO)?ammunition:null,held.getStyle(),held.getSpell(),switched?held.getLoadedAmmo():null,engine.special(held),engine.specStats(held),row.stats,null,spec.uses,0,0);
		special=special.special==null?null:special;}
	// At the prices read for this plan: a kept search's own setups are costed at the prices of their search.
	long[] cost=engine.cost(worn);
	return new Setup(row.style,worn,row.stats,cost[0],(int)cost[1],found==null?EnumSet.noneOf(Slot.class):found.filledSlots,engine.support(worn),special,engine.thrall());}

/**
	 * The potions drunk before going in: each of these targets' own, once, but those the raid hands out inside.
	 */
public static List<Potion>prepots(List<Row>against,Account account){Map<Integer,Potion>drunk=new LinkedHashMap<>();
	for(Row row:against){var searched=row.searched;
		searched.engine.potions(FightSearch.boosts(account,FightSearch.limits(account),searched.raidPotions)).getOrDefault(row.style,List.of()).stream().filter(potion->!potion.isRaidSupply()).forEach(potion->drunk.putIfAbsent(potion.getId(),potion));}
	return new ArrayList<>(drunk.values());}

/** Every target the plan attacks, a raid's rooms included. */
public static List<Row>rows(Result plan){var rows=new ArrayList<>(plan.rows);
	plan.groups.forEach(room->rows.addAll(room.rows));
	rows.removeIf(row->row.searched==null||row.stats==null||!Double.isFinite(row.seconds));
	return rows;}

public static Supply cure(Set<Integer>excluded,Result plan){boolean queen=plan.fight.key.equals("kalphite queen");
	if(!queen&&!plan.fight.isRaid())return null;
	Supply cure=null;
	// Model the hazard separately so the trip selector doesn't assume a raid resupply.
	var hazard=new Monster();
	for(Row row:rows(plan)){var engine=row.engine();
		var effect=queen?"poison":EngineAccess.baboon(row.monster)?"venom":engine.monster.getPoisons();
		if(effect==null)continue;
		hazard.setPoisons(effect);
		var bottle=Supplies.cure(planned(engine,row,null,null),hazard,excluded::contains);
		if(bottle!=null){if("venom".equals(effect))return bottle;
			cure=bottle;}}
	return cure;}

/**
	 * One target's search as Best Gear Setup's results, with these setups per tab; with {@code prepots}, every class
	 * assumes that class's potions but those the raid hands out, as the gear going in does.
	 */
public static SearchResults results(FightPlanner.Searched searched,Map<Style.Type,List<Setup>> byType,Account account,List<Potion> prepots){var engine=searched.engine;
	var monster=engine.monster;
	var levels=engine.getLevels();
	var potions=engine.potions(FightSearch.boosts(account,FightSearch.limits(account),searched.raidPotions));
	if(prepots!=null){potions=new EnumMap<>(Combat.class);
		for(var cls:Combat.values())potions.put(cls,prepots);}
	return new SearchResults(monster,engine.getTargetHitpoints(),byType,engine.getPrayers(),potions,engine.locks(),account.modifiers.markOfDarkness,engine.thrall(),levels.magic,engine.getMagic(),
		levels,account.excludedPrayers,engine.antifire(),type-> searched.tab(type).engine.recalculator(type));}

/** Scale the engine's full-kill drain to each phase's planned time, including party shares and specials. */
public static List<Supply> raidRestores(Result plan,Account account){var raid=RaidPrayer.forPlan(plan);
	return raid==null?plan.supplies:raid.restores(plan,account,room-> rows(room).stream().mapToDouble(row->{var setup=planned(row.engine(),row,null,null);
		var target=results(row.searched,Map.of(row.tab,List.of(setup)),account,null);
		double seconds=Supplies.killSeconds(setup,target);
		return seconds > 0?Supplies.prayerPerKill(setup,target)*row.seconds/seconds:0;
	}).sum());}

/** Reserve inventory before accepting a raid kit. All inputs are the search snapshot. */
static int room(Result plan,FightSearch.Job job,Limits limits){var c=job.choices;
	var fight=plan.fight;
	var account=job.account;
	var supplies=plan.supplies;
	var rows=rows(plan);
	int extra=c.cox("Supplies"),change=extra==1?-2:extra==2?2:0;
	if(fight.is("tob")){var tips=plan.tips;
		if(plan.getFree()>0)tips.add("Free slots for gear changes"+(c.includes(fight,"Verzik")&&c.cox("Dawn")<=job.party?" and Dawnbringer":"")+": "+plan.getFree());
		int mode=c.cox("Mode");
		for(String boss:List.of("Bloat","Sotetseg"))if(extra!=3&&c.includes(fight,boss))tips.add("After "+boss+": "+(mode==1?"up to 10 bandages.":boss.equals("Bloat")?tip("afterBloat"):tip("afterSote")));
		// Turning off the preset keeps the prayer, rune and boost requirements of the actual setups.
		if(extra==3)supplies=raidRestores(plan,account);
		else{supplies.add(new Supply("Saradomin brew",BoostAccess.doseIds(6685),max(1,(mode==1?2:mode==2?5:3)+change)));
			supplies.addAll(raidRestores(plan,account));
			if(mode!=1&&extra!=1)supplies.add(new Supply("Stamina potion",BoostAccess.doseIds(12625),1));}}
	else chambers(plan,job,limits,rows,change);
	var order=c.order(fight);
	plan.groups.stream().filter(g->!rows(g).isEmpty()).min(Comparator.comparingInt(g->order.indexOf(fight.groups.indexOf(g.group)))).ifPresent(g->rows.removeAll(rows(g)));
	int room=Packing.CELLS-plan.getFree()-supplies.stream().mapToInt(Supply::getCount).sum()-spellSlots(plan,job)-prepots(rows,account).size()-(cure(account.excluded,plan)==null?0:1);
	if(room<0)plan.notes.add(tip("pack"));
	return room;}

private static void chambers(Result plan,FightSearch.Job job,Limits limits,List<Row>rows,int change){var c=job.choices;
	var fight=plan.fight;
	var account=job.account;
	boolean prep=c.cox("No prep")==0;
	var supplies=plan.supplies;
	int bottle=c.cox("Bottle"),brews=(prep?3:6)+change;
	int restores=(brews+2)/3+(c.includes(fight,"Vespula")&&c.cox("Vespula")==0?1:0);
	supplies.add(new Supply("Saradomin brew",BoostAccess.doseIds(6685),brews+(bottle==1?1:0)));
	supplies.add(new Supply("Super restore",BoostAccess.doseIds(3024),restores+(bottle==2?1:0)));
	int stamina=(job.party==1||c.cox("Team role")==3?prep?1:2:0)+(bottle==3?1:0);
	if(stamina>0)supplies.add(new Supply("Stamina potion",BoostAccess.doseIds(12625),stamina));
	if(c.mutt(fight)==1){if(!limits.spellbooks.contains("ancient")||!job.barrage())plan.notes.add(tip("axe"));
		else plan.utilityRunes.addAll(List.of(ItemID.WATERRUNE,ItemID.DEATHRUNE,ItemID.BLOODRUNE));}
	var tips=plan.tips;
	var held=account.mode.isHeldOnly()?account.getHeld().ids:null;
	if(c.cox("Rope")==1&&c.includes(fight,"Tightrope")){if(limits.getExcluded().contains(11090)||account.locks.containsKey(Slot.NECK))plan.notes.add(tip("ropeLock"));
		else{supplies.add(new Supply("Phoenix necklace",List.of(11090),1));
			if(held!=null&&!held.contains(11090))plan.notes.add(tip("phoenix"));
			rows.stream().filter(r->!FightPlan.given(r.outfit.getWeapon())).max(Comparator.comparingInt(r->defence(r.outfit))).ifPresent(r->tips.add(tip("skipGear",r.label,defence(r.outfit),defence(plan.worn))));}}
	if(c.cox("Flames")==1&&c.includes(fight,"Great Olm")){String water=plan.utilityRunes.isEmpty()?rows.stream().map(r->r.outfit.getSpell()).filter(Objects::nonNull).filter(s->s.getLowerName().matches("(ice|water) .*")).map(Spell::toString).findFirst().orElse(null):"Ice Barrage";
		if(water==null&&limits.getExcluded().contains(5340))plan.notes.add(tip("can"));
		else{if(water==null){supplies.add(new Supply("Watering can(8)",List.of(5340),1));
				if(held!=null&&!held.contains(5340))plan.notes.add(tip("fill"));}
			tips.add("Olm flame wall — "+(water==null?"bring a filled watering can":"save runes for "+water));}}
	forecast(plan,job,rows);}

private static int defence(Outfit o){return FightPlan.items(o).stream().filter(g->g.getSlot()!=Slot.NECK).mapToInt(Gear::getRangedDef).sum();}

private static void forecast(Result plan,FightSearch.Job job,List<Row>rows){var c=job.choices;
	var fight=job.fight;
	var tips=plan.tips;
	int party=job.party,travel=15*min(2,c.cox("Travel")),drops=0,used=0,shortage=0;
	var store=new LinkedHashSet<>(FightPlan.items(plan.worn));
	store.addAll(plan.carried);
	var sword=job.data.findItem(11808);
	if(plan.supplies.stream().anyMatch(s->s.getIds().contains(11808)))store.add(sword);
	double left=0;
	var refills=new StringJoiner(", ");
	for(int i:c.order(fight)){var group=fight.groups.get(i);
		var room=plan.groups.stream().filter(g->group.equals(g.group)).findFirst().orElse(null);
		if(room==null)continue;
		String name=group.label;
		boolean olm=name.equals("Great Olm");
		// One five-minute timer per player. Only count drops after payment for that room.
		left=max(0,left-travel-(olm&&travel>0&&c.cox("No prep")==0?60:0))-room.getTotalSeconds();
		int doses=c.raidPotions(fight,i)?max(0,(int)ceil(-left/300)):0;
		left+=300*doses;
		used+=doses*party;
		if(doses>0)refills.add(name+" x"+doses);
		shortage=max(shortage,used-drops);
		if(name.equals("Muttadiles"))tree(job,plan,room,rows,store.contains(sword)?sword:null);
		drops+=FightChoices.OVERLOADS.getOrDefault(name,0);
		if(olm){rows(room).forEach(r->store.removeAll(FightPlan.items(r.outfit)));
			room.specs.forEach(s->store.removeAll(FightPlan.items(s.held)));
			store.removeIf(FightPlan::given);
			if(!store.isEmpty())tips.add("Store before Olm — "+FightPlan.names(store));
			tips.add(tip("stock",doses)+(c.cox("No prep")==0?tip("withdraw"):tip("brewCheck")));}}
	if(used>0)tips.add(tip("refills",refills));
	tips.add(tip("doses",used,drops)+(shortage>0?". Short by "+shortage+" along route.":"."));}

private static void tree(FightSearch.Job job,Result plan,Result room,List<Row>rows,Gear sword){int wc=job.choices.cox("Woodcutting"),n=job.party;
	if(wc==0)wc=80;
	// Meat tree HP and damage range from the Wiki. Interpolate success between 1 and 99 WC.
	double time=2.4*max(100,5*wc*job.choices.scale(n))/n/max(1,wc/2-2)/(.2+.58*(wc-1)/98);
	String tip=tip("tree",round(time),wc,n);
	boolean ice=!plan.utilityRunes.isEmpty();
	if(ice||job.choices.mutt(job.fight)==2&&sword!=null){var spell=job.data.getSpells().stream().filter(s->s.getLowerName().equals("ice barrage")).findFirst().orElse(null);
		tip+=ice?" Ice Barrage":" ZGS spec";
		for(Row r:rows(room)){var engine=r.engine();
			double best=0;
			for(Row base:rows){var o=base.outfit.copy();
				if(ice){o.setStyle(Style.MANUAL_CAST);
					o.setSpell(spell);}
				else{o.set(Slot.WEAPON,sword);
					o.set(Slot.SHIELD,null);
					o.setStyle(Style.parse("chop,slash,accurate"));
					o.setSpell(null);}
				best=max(best,(ice?engine.stats(o):engine.specStats(o)).accuracy);}
			tip+=" · "+r.label+" "+round(100*best)+"%";}
		tip+=" per attempt in best planned gear.";}
	plan.tips.add(tip);}

static int spellSlots(Result plan,FightSearch.Job job){var runes=new HashSet<>(plan.utilityRunes);
	if(plan.getRole()!=null)runes.addAll(plan.getRole().runes());
	for(Row row:rows(plan))runes.addAll(com.bestgearsetupfights.supplies.Runes.required(planned(row.engine(),row,null,null)));
	int book=runes.remove(ItemID.BOOK_OF_THE_DEAD)?1:0;
	return book+(runes.isEmpty()?0:1+max(0,runes.size()-(job.looseRunes?0:3)));}}

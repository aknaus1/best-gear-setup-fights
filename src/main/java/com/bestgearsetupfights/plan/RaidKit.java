package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.SearchResults;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.BoostAccess;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.FightPlanner.Result;
import com.bestgearsetupfights.plan.FightPlanner.Row;
import com.bestgearsetupfights.supplies.RaidPrayer;
import com.bestgearsetupfights.supplies.Runes;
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
		special=special.getSpecial()==null?null:special;}
	// At the prices read for this plan: a kept search's own setups are costed at the prices of their search.
	long[] cost=engine.cost(worn);
	return new Setup(row.style,worn,row.stats,cost[0],(int)cost[1],found==null?EnumSet.noneOf(Slot.class):found.getFilledSlots(),engine.support(worn),special,engine.thrall());}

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
	return new SearchResults(monster,engine.getTargetHitpoints(),byType,engine.getPrayers(),potions,engine.locks(),account.modifiers.isMarkOfDarkness(),engine.thrall(),levels.getMagic(),engine.getMagic(),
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
	boolean prep=c.setting("No prep")==0;
	var supplies=plan.supplies;
	var rows=rows(plan);
	boolean tob=fight.is("tob");
	int extra=c.setting("Supplies");
	int mode=c.setting("Mode");
	int brews=(tob?mode==1?2:mode==2?5:3:prep?3:6)+(extra==1?-2:extra==2?2:0);
	if(tob){var tips=plan.tips;
		if(plan.getFree()>0)tips.add("Free slots for gear changes"+(c.includes(fight,"Verzik")&&c.setting("Dawn")<=job.party?" and Dawnbringer":"")+": "+plan.getFree());
		brews=Math.max(1,brews);
		for(String boss:List.of("Bloat","Sotetseg"))if(extra!=3&&c.includes(fight,boss))
			tips.add("After "+boss+": "+(mode==1?"up to 10 bandages.":boss.equals("Bloat")?Fights.tip("afterBloat"):Fights.tip("afterSote")));}
	// Turning off the preset keeps the prayer, rune and boost requirements of the actual setups.
	if(tob&&extra==3)supplies=raidRestores(plan,account);
	else{supplies.add(new Supply("Saradomin brew",BoostAccess.doseIds(6685),brews));
		if(tob)supplies.addAll(raidRestores(plan,account));
		else supplies.add(new Supply("Super restore",BoostAccess.doseIds(3024),(brews+2)/3+(c.includes(fight,"Vespula")&&c.setting("Vespula")==0?1:0)));
		if(tob?mode!=1&&extra!=1:job.party==1||c.setting("Team role")==3)supplies.add(new Supply("Stamina potion",BoostAccess.doseIds(12625),tob||prep?1:2));}
	if(c.mutt(fight)==1){if(!limits.getSpellbooks().contains("ancient")||!job.barrage())plan.notes.add(Fights.tip("noIce"));
		else plan.utilityRunes.addAll(List.of(ItemID.WATERRUNE,ItemID.DEATHRUNE,ItemID.BLOODRUNE));}
	var order=c.order(fight);
	int first=order.stream().filter(i->!c.excluded.contains(i)).findFirst().orElse(-1);
	if(first>=0)rows.removeIf(row->fight.groups.get(first).targets.stream().anyMatch(t->t.monster.equals(row.monster)));
	int room=Packing.CELLS-plan.getFree()-supplies.stream().mapToInt(Supply::getCount).sum()-spellSlots(plan,job)-prepots(rows,account).size()-(cure(account.excluded,plan)==null?0:1);
	if(room<0)plan.notes.add(Fights.tip("overflow"));
	return room;}

static int spellSlots(Result plan,FightSearch.Job job){var runes=new HashSet<>(plan.utilityRunes);
	if(plan.getRole()!=null)runes.addAll(plan.getRole().runes());
	for(Row row:rows(plan))runes.addAll(Runes.required(planned(row.engine(),row,null,null)));
	int book=runes.remove(ItemID.BOOK_OF_THE_DEAD)?1:0;
	return book+(runes.isEmpty()?0:1+Math.max(0,runes.size()-(job.isLooseRunes()?0:3)));}}

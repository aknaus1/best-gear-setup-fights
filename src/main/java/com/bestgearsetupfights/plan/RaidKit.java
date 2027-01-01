package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.BoostAccess;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.FightPlanner.Result;
import com.bestgearsetupfights.plan.FightPlanner.Row;
import com.bestgearsetupfights.supplies.Runes;
import com.bestgearsetupfights.supplies.Supplies;
import com.bestgearsetupfights.supplies.Supplies.Supply;
import java.util.*;
import net.runelite.api.gameval.ItemID;

/** Shared supply calculations for switch selection and the bank layout. */
@lombok.experimental.UtilityClass public class RaidKit{

public Setup planned(EngineAccess engine,Row row,Setup found,FightPlanner.SpecUse spec){var initial=row.outfit;
	SpecialPlan special=null;
	if(spec!=null){var held=spec.held;
		boolean switched=held.getWeapon()!=initial.getWeapon();
		Gear offhand=held.get(Slot.SHIELD);
		Gear ammunition=held.get(Slot.AMMO);
		special=new SpecialPlan(held.getWeapon(),offhand!=initial.get(Slot.SHIELD)?offhand:null,ammunition!=initial.get(Slot.AMMO)?ammunition:null,held.getStyle(),held.getSpell(),switched?held.getLoadedAmmo():null,engine.special(held),engine.specStats(held),row.stats,null,spec.uses,0,0);
		special=special.getSpecial()==null?null:special;}
	// At the prices read for this plan: a kept search's own setups are costed at the prices of their search.
	long[] cost=engine.cost(initial);
	return new Setup(row.style,initial,row.stats,cost[0],(int)cost[1],found==null?EnumSet.noneOf(Slot.class):found.filledSlots,engine.support(initial),special,engine.thrall());}

/**
	 * The potions drunk before going in: each of these targets' own, once, but those the raid hands out inside.
	 */
public List<Potion>prepots(List<Row>against,Account account){Map<Integer,Potion>drunk=new LinkedHashMap<>();
	for(Row row:against){var searched=row.searched;
		searched.engine.potions(FightSearch.boosts(account,FightSearch.limits(account),searched.isRaidPotions())).getOrDefault(row.style,List.of()).stream().filter(potion->!potion.isRaidSupply()).forEach(potion->drunk.putIfAbsent(potion.getId(),potion));}
	return new ArrayList<>(drunk.values());}

/** Every target the plan attacks, a raid's rooms included. */
public List<Row>rows(Result plan){var rows=new ArrayList<>(plan.rows);
	plan.groups.forEach(room->rows.addAll(room.rows));
	rows.removeIf(row->row.searched==null||row.stats==null||!Double.isFinite(row.seconds));
	return rows;}

public Supply cure(Set<Integer>excluded,Result plan){boolean queen=plan.fight.key.equals("kalphite queen");
	if(!queen&&!plan.fight.isRaid())return null;
	Supply cure=null;
	// Model the hazard separately so the trip selector doesn't assume a raid resupply.
	Monster hazard=new Monster();
	for(Row row:rows(plan)){var engine=row.engine();
		var effect=queen?"poison":EngineAccess.baboon(row.monster)?"venom":engine.monster.getPoisons();
		if(effect==null)continue;
		hazard.setPoisons(effect);
		Supply bottle=Supplies.cure(planned(engine,row,null,null),hazard,excluded::contains);
		if(bottle!=null){if("venom".equals(effect))return bottle;
			cure=bottle;}}
	return cure;}

/** Reserve Death Charge and the chosen kit's other spells before finalising switch space. */
public int tombs(Result plan,FightSearch.Job job){if(plan.has(Toa.DEATH))plan.utilityRunes.addAll(List.of(ItemID.DEATHRUNE,ItemID.BLOODRUNE,ItemID.SOULRUNE));
	return Packing.CELLS-runeSlots(plan,job,rows(plan));}

Gear sun(List<FightPlanner.Prepared> groups){var request=groups.get(0).request;
	if(!request.choices.toa.contains(Toa.HEAL))return null;
	for(var room:groups){if(!room.group.label.equals("Wardens"))continue;
		var weapon=room.engine.sun();
		var lock=request.limits.locks.get(Slot.WEAPON);
		if(weapon!=null&& request.switchSlots>0&& request.limits.weaponHands!=WeaponHands.TWO_HANDED&&(lock==null|| lock.itemId==weapon.getId())&& room.allowed.test(List.of(weapon)))return weapon;
		room.notes.add(Fights.tip("keris"));}
	return null;}

/** Reserve each rune type once across damage, utility and support spells. */
int runeSlots(Result plan,FightSearch.Job job,List<Row>rows){var runes=new HashSet<>(plan.utilityRunes);
	if(plan.getRole()!=null)runes.addAll(plan.getRole().runes());
	for(Row row:rows)runes.addAll(Runes.required(planned(row.engine(),row,null,null)));
	int book=runes.remove(ItemID.BOOK_OF_THE_DEAD)?1:0;
	return book+(runes.isEmpty()?0:1+Math.max(0,runes.size()-(job.isLooseRunes()?0:3)));}

/** Reserve inventory before accepting a Chambers kit. All inputs are the search snapshot. */
int chambers(Result plan,FightSearch.Job job,Limits limits){var c=job.choices;
	var fight=plan.fight;
	var account=job.account;
	boolean prep=c.cox("No prep")==0;
	var supplies=plan.supplies;
	var rows=rows(plan);
	int extra=c.cox("Supplies");
	int brews=(prep?3:6)+(extra==1?-2:extra==2?2:0);
	int restores=(brews+2)/3+(c.includes(fight,"Vespula")&&c.cox("Vespula")==0?1:0);
	supplies.add(new Supply("Saradomin brew",BoostAccess.doseIds(6685),brews));
	supplies.add(new Supply("Super restore",BoostAccess.doseIds(3024),restores));
	if(job.party==1||c.cox("Team role")==3)supplies.add(new Supply("Stamina potion",BoostAccess.doseIds(12625),prep?1:2));
	if(c.mutt(fight)==1){if(!limits.spellbooks.contains("ancient")||!job.barrage())plan.notes.add(Fights.tip("bronze"));
		else plan.utilityRunes.addAll(List.of(ItemID.WATERRUNE,ItemID.DEATHRUNE,ItemID.BLOODRUNE));}
	int spells=runeSlots(plan,job,rows);
	var order=c.order(fight);
	int first=order.stream().filter(i->!c.excluded.contains(i)).findFirst().orElse(-1);
	if(first>=0)rows.removeIf(row->fight.groups.get(first).targets.stream().anyMatch(t->t.monster.equals(row.monster)));
	int room=Packing.CELLS-supplies.stream().mapToInt(Supply::getCount).sum()-spells-prepots(rows,account).size()-(cure(account.excluded,plan)==null?0:1);
	if(room<0)plan.notes.add(Fights.tip("overflow"));
	return room;}}

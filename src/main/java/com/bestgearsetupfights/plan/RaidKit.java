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
public final class RaidKit{
private RaidKit(){}

public static Setup planned(EngineAccess engine,Row row,Setup found,FightPlanner.SpecUse spec){var worn=row.getOutfit();
	SpecialPlan special=null;
	if(spec!=null){var held=spec.getHeld();
		boolean switched=held.getWeapon()!=worn.getWeapon();
		Gear offhand=held.get(Slot.SHIELD);
		Gear ammunition=held.get(Slot.AMMO);
		special=new SpecialPlan(held.getWeapon(),offhand!=worn.get(Slot.SHIELD)?offhand:null,ammunition!=worn.get(Slot.AMMO)?ammunition:null,held.getStyle(),held.getSpell(),
			switched?held.getLoadedAmmo():null,engine.special(held),engine.specStats(held),row.getStats(),null,spec.getUses(),0,0);
		special=special.getSpecial()==null?null:special;}
	// At the prices read for this plan: a kept search's own setups are costed at the prices of their search.
	long[] cost=engine.cost(worn);
	return new Setup(row.getStyle(),worn,row.getStats(),cost[0],(int)cost[1],found==null?EnumSet.noneOf(Slot.class):found.getFilledSlots(),engine.support(worn),special,engine.thrall());}

/**
	 * The potions drunk before going in: each of these targets' own, once, but those the raid hands out inside.
	 */
public static List<Potion>prepots(List<Row>against,Account account){Map<Integer,Potion>drunk=new LinkedHashMap<>();
	for(Row row:against){var searched=row.getSearched();
		searched.getEngine().potions(FightSearch.boosts(account,FightSearch.limits(account),searched.isRaidPotions()))
			.getOrDefault(row.getStyle(),List.of()).stream().filter(potion->!potion.isRaidSupply()).forEach(potion->drunk.putIfAbsent(potion.getId(),potion));}
	return new ArrayList<>(drunk.values());}

/** Every target the plan attacks, a raid's rooms included. */
public static List<Row>rows(Result plan){var rows=new ArrayList<>(plan.getRows());
	plan.getGroups().forEach(room->rows.addAll(room.getRows()));
	rows.removeIf(row->row.getSearched()==null||row.getStats()==null||!Double.isFinite(row.getSeconds()));
	return rows;}

public static Supply cure(Set<Integer>excluded,Result plan){boolean queen=plan.getFight().getKey().equals("kalphite queen");
	if(!queen&&!plan.getFight().isRaid())return null;
	Supply cure=null;
	// Model the hazard separately so the trip selector doesn't assume a raid resupply.
	Monster hazard=new Monster();
	for(Row row:rows(plan)){var engine=row.getSearched().getEngine();
		var effect=queen?"poison":EngineAccess.baboon(row.getMonster())?"venom":engine.getMonster().getPoisons();
		if(effect==null)continue;
		hazard.setPoisons(effect);
		Supply bottle=Supplies.cure(planned(engine,row,null,null),hazard,excluded::contains);
		if(bottle!=null){if("venom".equals(effect))return bottle;
			cure=bottle;}}
	return cure;}

/** Reserve inventory before accepting a Chambers kit. All inputs are the search snapshot. */
static int chambers(Result plan,FightSearch.Job job,Limits limits){var c=job.getChoices();
	var fight=plan.getFight();
	var account=job.getAccount();
	boolean prep=c.cox("No prep")==0;
	var supplies=plan.getSupplies();
	var rows=rows(plan);
	int extra=c.cox("Supplies");
	int brews=(prep?3:6)+(extra==1?-2:extra==2?2:0);
	int restores=(brews+2)/3+(c.includes(fight,"Vespula")&&c.cox("Vespula")==0?1:0);
	supplies.add(new Supply("Saradomin brew",BoostAccess.doseIds(6685),brews));
	supplies.add(new Supply("Super restore",BoostAccess.doseIds(3024),restores));
	if(job.getParty()==1||c.cox("Team role")==3)supplies.add(new Supply("Stamina potion",BoostAccess.doseIds(12625),prep?1:2));
	if(c.mutt(fight)==1){if(!limits.getSpellbooks().contains("ancient")||!job.barrage())plan.getNotes().add("Ice Barrage unavailable. Use the bronze axe in Muttadiles.");
		else plan.getUtilityRunes().addAll(List.of(ItemID.WATERRUNE,ItemID.DEATHRUNE,ItemID.BLOODRUNE));}
	var order=c.order(fight);
	int first=order.stream().filter(i->!c.getExcluded().contains(i)).findFirst().orElse(-1);
	if(first>=0)rows.removeIf(row->fight.getGroups().get(first).getTargets().stream().anyMatch(t->t.getMonster().equals(row.getMonster())));
	int room=Packing.CELLS-supplies.stream().mapToInt(Supply::getCount).sum()-spellSlots(plan,job)
		-prepots(rows,account).size()-(cure(account.getExcluded(),plan)==null?0:1);
	if(room<0)plan.getNotes().add("Supplies alone exceed 28 slots. Reduce the supply preset.");
	return room;}

static int spellSlots(Result plan,FightSearch.Job job){
	var runes=new HashSet<>(plan.getUtilityRunes());
	if(plan.getRole()!=null)runes.addAll(plan.getRole().runes());
	for(Row row:rows(plan))runes.addAll(Runes.required(planned(row.getSearched().getEngine(),row,null,null)));
	int book=runes.remove(ItemID.BOOK_OF_THE_DEAD)?1:0;
	return book+(runes.isEmpty()?0:1+Math.max(0,runes.size()-(job.isLooseRunes()?0:3)));}}

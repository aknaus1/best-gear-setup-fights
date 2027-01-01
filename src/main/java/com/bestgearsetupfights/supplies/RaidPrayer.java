package com.bestgearsetupfights.supplies;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.BoostAccess;
import com.bestgearsetupfights.plan.FightPlanner;
import com.bestgearsetupfights.plan.Toa;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Prayer from the bank, including Entry mode refills after each boss. */
@RequiredArgsConstructor
public enum RaidPrayer{
TOA("last ghost before Wardens","Wardens"),TOB("chest after Bloat","Nylocas"),TFA("quartermaster after room 3","Dagon'hai");

@Getter
private final String stop;
private final String boss;

/** The resupply planned for this raid, or null for fights without a known cutoff. */
public static RaidPrayer forPlan(FightPlanner.Result plan){String raid=plan.fight.raid;
	return "toa".equals(raid)?TOA:"tob".equals(raid)?TOB:"tfa".equals(raid)?TFA:null;}

/** Sum the selected rooms before resupply, rounding to bottles only once for the whole route. */
public List<Supplies.Supply> restores(FightPlanner.Result plan,Account account,ToDoubleFunction<FightPlanner.Result> points){
	// The first room after resupply in catalog order, even when that room is skipped.
	var rooms=plan.fight.groups;
	long end=rooms.stream().takeWhile(room->!room.label.equals(boss)).count();
	int level=account.levels.getPrayer();
	double drain=0;
	for(var room:plan.groups)if(rooms.indexOf(room.group)<end){double cost=points.applyAsDouble(room);
		if(this==TOB&&room.rows.stream().anyMatch(r->r.searched!=null&&r.searched.engine.getMonster().getLowerName().contains("(entry")))drain=Math.max(level,drain)+Math.max(0,cost-level);
		else drain+=cost;}
	if(this==TOB&&!plan.supplies.isEmpty()){
		// The first supply is always the brew reserve. Bring a restore per three brews even on a short route.
		int bottles=(plan.supplies.get(0).getCount()+2)/3;
		return List.of(new Supplies.Supply(Supplies.SUPER_RESTORE,BoostAccess.doseIds(3024),Math.max(bottles,(int)Math.ceil((drain-level)/(4.0*(8+level/4))))));}
	// Budget Tumeken's Light separately from combat before the last ghost.
	if(this==TOA && plan.getToa().contains(Toa.HEAL))drain+=50;
	List<Supplies.Supply> out=new ArrayList<>();
	Supplies.addRestores(out,drain,level,account.getHeld().ids::contains);
	return out;}}

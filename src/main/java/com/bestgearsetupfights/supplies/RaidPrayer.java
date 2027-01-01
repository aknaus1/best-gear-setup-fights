package com.bestgearsetupfights.supplies;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.plan.FightPlanner;
import com.bestgearsetupfights.plan.Toa;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Prayer to bring from the bank, assuming a full bar at entry and no earlier refills. */
@RequiredArgsConstructor
public enum RaidPrayer {
TOA("last ghost before Wardens","Wardens"),
TOB("last chest before Xarpus","Xarpus"),
TFA("quartermaster after room 3","Dagon'hai");

@Getter
private final String stop;
private final String boss;

/** The resupply planned for this raid, or null for fights without a known cutoff. */
public static RaidPrayer forPlan(FightPlanner.Result plan){
	String raid=plan.getFight().getRaid();
	return "toa".equals(raid) ? TOA : "tob".equals(raid) ? TOB : "tfa".equals(raid) ? TFA : null;
}

/** Sum the selected rooms before resupply, rounding to bottles only once for the whole route. */
public List<Supplies.Supply> restores(FightPlanner.Result plan,Account account,
	ToDoubleFunction<FightPlanner.Result> points){
	// The first room after resupply in catalog order, even when that room is skipped.
	var rooms=plan.getFight().getGroups();
	long end=rooms.stream().takeWhile(room -> !room.getLabel().equals(boss)).count();
	double drain=plan.getGroups().stream()
		.filter(room -> rooms.indexOf(room.getGroup()) < end).mapToDouble(points).sum();
	// Budget Tumeken's Light separately from combat before the last ghost.
	if(this==TOA && plan.getToa().contains(Toa.HEAL)) drain+=50;
	List<Supplies.Supply> out=new ArrayList<>();
	Supplies.addRestores(out,drain,account.getLevels().getPrayer(),account.getHeld().getIds()::contains);
	return out;
}
}

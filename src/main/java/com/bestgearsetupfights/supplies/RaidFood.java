package com.bestgearsetupfights.supplies;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.BoostAccess;
import com.bestgearsetupfights.plan.FightPlanner;
import com.bestgearsetupfights.plan.Toa;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.runelite.api.gameval.ItemID;

/** Food for the free slots in a raid loadout, using the same mix as a single target. */
public final class RaidFood {
private RaidFood(){}

/** Count the packed restores for brews and allow combo food if any planned target hits hard enough. */
public static List<Supplies.Supply> forSlots(int free,Account account,List<FightPlanner.Row> rows,
	List<Supplies.Supply> restores,Set<Toa> toa){
	// Dehydration still permits food. On a Diet still permits brews. Never include a
	// forbidden alternative in the bank cell, or leave gaps when replacing brews with food.
	var held=account.getHeld().getIds();
	boolean dry=toa.contains(Toa.DEHYDRATION);
	var brew=BoostAccess.doseIds(ItemID._4DOSEPOTIONOFSARADOMIN);
	if(toa.contains(Toa.DIET)){
		int count=restores.stream().filter(s -> s.getName().equals(Supplies.SUPER_RESTORE)
			|| s.getName().equals(Supplies.SANFEW)).mapToInt(Supplies.Supply::getCount).sum();
		return dry || free<=0 || count==0 || brew.stream().noneMatch(held::contains) ? List.of()
			: List.of(new Supplies.Supply("Saradomin brew",brew,Math.min(free,count)));
	}
	List<Supplies.Supply> out=new ArrayList<>(restores);
	boolean combo=rows.stream().anyMatch(row ->
		Supplies.maxHit(row.getSearched().getEngine().getMonster())>=Supplies.COMBO_MAX_HIT);
	Supplies.addFood(out,free,id -> held.contains(id) && !(dry && brew.contains(id)),combo);
	return out.subList(restores.size(),out.size());
}
}

package com.bestgearsetupfights.supplies;

import com.bestgearsetupfights.plan.Toa;
import java.util.List;

/** Food for the free slots in a raid loadout, using the same mix as a single target. */
public final class RaidFood{
private RaidFood(){}

/** Count the packed restores for brews and allow combo food if any planned target hits hard enough. */
public static List<Supplies.Supply> forSlots(int free,com.bestgearsetupfights.account.Account account,List<com.bestgearsetupfights.plan.FightPlanner.Row> rows,List<Supplies.Supply> restores,java.util.Set<Toa> toa){
	// Dehydration still permits food. On a Diet still permits brews. Never include a
	// forbidden alternative in the bank cell, or leave gaps when replacing brews with food.
	var held=account.getHeld().ids;
	boolean dry=toa.contains(Toa.DEHYDRATION);
	var brew=com.bestgearsetupfights.account.BoostAccess.doseIds(net.runelite.api.gameval.ItemID._4DOSEPOTIONOFSARADOMIN);
	if(toa.contains(Toa.DIET)){int count=restores.stream().filter(s-> s.getName().equals(Supplies.SUPER_RESTORE)|| s.getName().equals(Supplies.SANFEW)).mapToInt(Supplies.Supply::getCount).sum();
		return dry|| free<=0|| count==0|| brew.stream().noneMatch(held::contains)?List.of():List.of(new Supplies.Supply("Saradomin brew",brew,Math.min(free,count)));}
	List<Supplies.Supply> out=new java.util.ArrayList<>(restores);
	boolean combo=rows.stream().anyMatch(row->
		Supplies.maxHit(row.searched.engine.getMonster())>=Supplies.COMBO_MAX_HIT);
	Supplies.addFood(out,free,id-> held.contains(id)&&!(dry&& brew.contains(id)),combo);
	return out.subList(restores.size(),out.size());}}

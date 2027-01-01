package com.bestgearsetupfights.supplies;

import com.bestgearsetupfights.plan.Toa;
import com.bestgearsetupfights.account.*;
import java.util.*;
import static com.bestgearsetupfights.supplies.Supplies.*;

/** Food for the free slots in a raid loadout, using the same mix as a single target. */
public final class RaidFood{
private RaidFood(){}

/** Count the packed restores for brews and allow combo food if any planned target hits hard enough. */
public static List<Supply> forSlots(int free,Account account,List<com.bestgearsetupfights.plan.FightPlanner.Row> rows,List<Supply> restores,Set<Toa> toa){
// Dehydration still permits food. On a Diet still permits brews. Never include a
// forbidden alternative in the bank cell, or leave gaps when replacing brews with food.
var held=account.getHeld().ids;
boolean dry=toa.contains(Toa.DEHYDRATION);
var brew=BoostAccess.doseIds(6685); // Saradomin brew (4)
if(toa.contains(Toa.DIET)){int count=restores.stream().filter(s->s.getName().equals(SUPER_RESTORE)||s.getName().equals(SANFEW)).mapToInt(Supply::getCount).sum();
	return dry||free<=0||count==0||brew.stream().noneMatch(held::contains)?List.of():List.of(new Supply("Saradomin brew",brew,Math.min(free,count)));}
var out=new ArrayList<>(restores);
boolean combo=rows.stream().anyMatch(row->maxHit(row.engine().monster)>=COMBO_MAX_HIT);
addFood(out,free,id->held.contains(id)&&!(dry&&brew.contains(id)),combo);
return out.subList(restores.size(),out.size());}}

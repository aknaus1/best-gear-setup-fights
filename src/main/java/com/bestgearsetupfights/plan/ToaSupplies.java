package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.WeaponHands;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Slot;
import com.bestgearsetupfights.plan.FightPlanner.Prepared;
import java.util.List;
import net.runelite.api.gameval.ItemID;

/** A healing switch counts even when no damaging attack needs it. */
public final class ToaSupplies{
private ToaSupplies(){}

/** Reserve Death Charge and the chosen kit's other spells before finalising switch space. */
public static int slots(FightSearch.Job job,FightPlanner.Result plan){if(plan.getToa().contains(Toa.DEATH))plan.getUtilityRunes().addAll(List.of(ItemID.DEATHRUNE,ItemID.BLOODRUNE,ItemID.SOULRUNE));
	return Packing.CELLS-RaidKit.runeSlots(plan,job,RaidKit.rows(plan));}

static Gear sun(List<Prepared> groups){var request=groups.get(0).request;
	if(!request.getChoices().getToa().contains(Toa.HEAL))return null;
	for(var room:groups){if(!room.group.label.equals("Wardens"))continue;
		var weapon=room.engine.sun();
		var lock=request.getLimits().getLocks().get(Slot.WEAPON);
		if(weapon!=null&& request.getSwitchSlots()>0&& request.getLimits().getWeaponHands()!=WeaponHands.TWO_HANDED&&(lock==null|| lock.getItemId()==weapon.getId())&& room.allowed.test(List.of(weapon)))return weapon;
		room.notes.add("No heal reserved. Allow the Keris partisan of the sun, 50 Prayer and a switch slot.");}
	return null;}}

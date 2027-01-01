package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.WeaponHands;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Slot;
import com.bestgearsetupfights.plan.FightPlanner.Prepared;
import java.util.List;

/** A healing switch counts even when no damaging attack needs it. */
final class ToaSupplies{
private ToaSupplies(){}

static Gear sun(List<Prepared> groups){var request=groups.get(0).request;
	if(!request.choices.toa.contains(Toa.HEAL))return null;
	for(var room:groups){if(!room.group.label.equals("Wardens"))continue;
		var weapon=room.engine.sun();
		var lock=request.limits.getLocks().get(Slot.WEAPON);
		if(weapon!=null && request.switchSlots>0 && request.limits.getWeaponHands()!=WeaponHands.TWO_HANDED&&(lock==null || lock.getItemId()==weapon.getId())&& room.allowed.test(List.of(weapon)))return weapon;
		room.notes.add(Fights.tip("noHeal"));}
	return null;}}

package com.bestgearsetupfights.data;

import java.util.*;
import lombok.Getter;

/** Fights picks targets by name from the fight tables. Keep the bundle order for exact NPC matches. */
public class MonsterCatalog {
	@Getter
	private final List<Summary> monsters;

	/** Keep the room pickup distinct from a banked pickaxe with the same item ID. */
	public static Gear roomPick(Gear iron){
		var pick=iron.copy();
		pick.setCombatName(iron.getName());
		pick.setName("Iron pickaxe (Guardians)");
		return pick;
	}

	MonsterCatalog(List<Summary> source){
		monsters = Collections.unmodifiableList(new ArrayList<>(source));
	}
}

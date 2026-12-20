package com.bestgearsetupfights.data;

import java.util.*;
import lombok.Getter;

/** Fights picks targets by name from the fight tables. Keep the bundle order for exact NPC matches. */
public class MonsterCatalog
{
	@Getter
	private final List<Summary> monsters;

	MonsterCatalog(List<Summary> source)
	{
		monsters = Collections.unmodifiableList(new ArrayList<>(source));
	}
}

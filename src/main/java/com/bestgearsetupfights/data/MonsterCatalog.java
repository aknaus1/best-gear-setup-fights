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

	/** The first bundled variant with this ID, as the host would match it. */
	public Summary byId(int id)
	{
		return monsters.stream().filter(m -> m.getIds().contains(id)).findFirst().orElse(null);
	}
}

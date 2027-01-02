package com.bestgearsetupfights.plan;

/** Optional pre-raid assumptions, stored by name with the raid layout. */
public enum Toa{
	SAFE,UPGRADES,VALUES,RINGS,SLOW,
	// Keep the invocation checkboxes together in display order.
	PATHSEEKER,PATHFINDER,PATHMASTER,WALK,DRAINING,OVERLORDS,MEDIC,DIET,DEHYDRATION,SOME,LESS,NONE,
	DEATH,ADRENALINE,HEAL,EXTRA,BOULDERS,SWARM,PARTNER,BUTTERFLY;

	/** Invocations are independent of the five planning choices. */
	public static final java.util.Set<Toa> INVOCATIONS=java.util.Collections.unmodifiableSet(
		java.util.EnumSet.range(PATHSEEKER,NONE));
}

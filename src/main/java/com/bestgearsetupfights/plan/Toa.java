package com.bestgearsetupfights.plan;

import lombok.RequiredArgsConstructor;

/** Optional pre-raid assumptions, stored by name with the raid layout. */
@RequiredArgsConstructor
public enum Toa {
	WALK("Walk the Path","Average the six possible level rolls. Size boulders for the highest possible level."),
	DRAINING("Overly Draining","Each special costs a full bar before adrenaline."),
	DIET("On a Diet","Leave solid food out of the raid."),
	DEHYDRATION("Dehydration","Leave healing potions out of the raid."),
	ADRENALINE("Adrenaline at core","Halve special costs for 150 seconds from the first core."),
	HEAL("Reserve sun keris heal","Pack the yellow keris and save prayer and special energy at Wardens."),
	BOULDERS("Plan Ba-Ba boulders","Check ranged gear against cracked boulders at your team size."),
	SWARM("Clear Kephri swarms","Plan fast ranged attacks during shield recharges."),
	BUTTERFLY("Butterfly Akkha","Focus on the melee prayer phase. Pick ranged or magic on that page."),
	VALUES("Show switch savings","Hover over carried items on Going in to see the estimated combat time saved.");

	public final String label,tip;
}

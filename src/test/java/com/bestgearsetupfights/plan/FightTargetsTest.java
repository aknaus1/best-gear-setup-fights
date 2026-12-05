package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import org.junit.Test;

/** Which fight a target searched in Best Gear Setup belongs to. */
public class FightTargetsTest
{
	@Test
	public void aTargetOfAFightNamesIt()
	{
		assertEquals("zulrah", Fights.forTarget("Zulrah (Serpentine)").getKey());
		assertEquals("zulrah", Fights.forTarget("zulrah (magma)").getKey());
		assertEquals("vorkath", Fights.forTarget("Vorkath (Post-quest)").getKey());
		assertEquals("royal titans", Fights.forTarget("Eldric the Ice King").getKey());
		assertEquals("theatre of blood", Fights.forTarget("Sotetseg (Normal)").getKey());
		assertEquals("tombs of amascut", Fights.forTarget("Ba-Ba").getKey());
	}

	/** Another variant of a fight's monster than the ones it lists is still that fight. */
	@Test
	public void anotherVariantOfAFightsMonsterNamesIt()
	{
		assertEquals("zulrah", Fights.forTarget("Zulrah").getKey());
		assertEquals("vorkath", Fights.forTarget("Vorkath (Dragon Slayer II)").getKey());
		assertEquals("theatre of blood", Fights.forTarget("Sotetseg (Hard Mode)").getKey());
	}

	@Test
	public void otherMonstersNameNone()
	{
		assertNull(Fights.forTarget("Goblin"));
		assertNull(Fights.forTarget(""));
		assertNull(Fights.forTarget(null));
	}

	@Test
	public void aRaidsTargetNamesItsRoom()
	{
		Fights.Fight tob = Fights.get("theatre of blood");
		assertEquals("Sotetseg", tob.getGroups().get(Fights.groupOf(tob, "Sotetseg (Normal)")).getLabel());
		assertEquals("Sotetseg", tob.getGroups().get(Fights.groupOf(tob, "Sotetseg (Hard Mode)")).getLabel());
		assertEquals("Bloat", tob.getGroups().get(Fights.groupOf(tob, "Pestilent Bloat (Normal)")).getLabel());
		assertEquals(-1, Fights.groupOf(tob, "Goblin"));
		assertEquals(-1, Fights.groupOf(tob, null));
	}
}

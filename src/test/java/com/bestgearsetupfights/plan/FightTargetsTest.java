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
	}

	/** Another variant of a fight's monster than the ones it lists is still that fight. */
	@Test
	public void anotherVariantOfAFightsMonsterNamesIt()
	{
		assertEquals("zulrah", Fights.forTarget("Zulrah").getKey());
		assertEquals("vorkath", Fights.forTarget("Vorkath (Dragon Slayer II)").getKey());
	}

	@Test
	public void otherMonstersNameNone()
	{
		assertNull(Fights.forTarget("Goblin"));
		assertNull(Fights.forTarget(""));
		assertNull(Fights.forTarget(null));
	}

	/** A raid is a search item of its own, so its name finds it and its bosses and rooms find nothing. */
	@Test
	public void aRaidIsNamedByItsOwnNameOnly()
	{
		for (Fights.Fight raid : Fights.raids())
		{
			assertSame(raid, Fights.forTarget(raid.getName()));
			assertSame(raid, Fights.forTarget(raid.getKey()));
		}
		assertEquals("theatre of blood", Fights.forTarget("Theatre of Blood").getKey());
		assertNull(Fights.forTarget("Sotetseg (Normal)"));
		assertNull(Fights.forTarget("Sotetseg (Hard Mode)"));
		assertNull(Fights.forTarget("Pestilent Bloat (Normal)"));
		assertNull(Fights.forTarget("Ba-Ba"));
		assertNull(Fights.forTarget("Great Olm (Head)"));
	}
}

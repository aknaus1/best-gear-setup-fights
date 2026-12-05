package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.data.Combat;
import java.util.*;
import org.junit.Test;

public class FightChoicesTest
{
	@Test
	public void choicesRoundTrip()
	{
		Map<String, FightChoices> all = new LinkedHashMap<>();
		all.put("zulrah", FightChoices.NONE.withStyle(1, Combat.RANGED).withStyle(2, Combat.MAGIC).withMaxSwitches(2, 2)
			.withMaxSwitches(3, 0));
		all.put("phosani's nightmare", FightChoices.NONE.withBoss(3));
		all.put("vet'ion", FightChoices.NONE);

		String text = FightChoices.format(all);
		assertEquals("zulrah:,,ranged,magic2,0;phosani's nightmare:3", text);
		Map<String, FightChoices> back = FightChoices.parse(text);
		all.remove("vet'ion");
		assertEquals(all, back);
		assertEquals(text, FightChoices.format(back));
	}

	@Test
	public void clearingAChoiceRemovesIt()
	{
		FightChoices choices = FightChoices.NONE.withStyle(0, Combat.MELEE).withMaxSwitches(0, 1).withBoss(2);
		assertEquals(FightChoices.NONE, choices.withStyle(0, null).withMaxSwitches(0, null).withBoss(null));
		assertEquals("", FightChoices.format(Collections.singletonMap("zulrah", FightChoices.NONE)));
	}

	@Test
	public void unreadablePartsAreSkipped()
	{
		Map<String, FightChoices> all = FightChoices.parse("zulrah:x,RANGED,bogus7,?;no colon;:4;vorkath:,,magic");
		assertEquals(2, all.size());
		FightChoices zulrah = all.get("zulrah");
		assertNull(zulrah.getBoss());
		assertEquals(Collections.singletonMap(0, Combat.RANGED), zulrah.getStyles());
		assertEquals(Collections.singletonMap(1, 7), zulrah.getMaxSwitches());
		assertEquals(Collections.singletonMap(1, Combat.MAGIC), all.get("vorkath").getStyles());
		assertTrue(FightChoices.parse(null).isEmpty());
		assertTrue(FightChoices.parse("").isEmpty());
	}

	@Test
	public void raidGroupsRoundTrip()
	{
		Map<String, FightChoices> all = new LinkedHashMap<>();
		all.put("theatre of blood", FightChoices.NONE.withStyle(1, Combat.MELEE).withIncluded(1, false).withGroupMax(2, 2)
			.withGroupMax(1, 0));
		all.put("tombs of amascut", FightChoices.NONE.withIncluded(3, false));
		String text = FightChoices.format(all);
		assertEquals("theatre of blood:,,melee|,x0,2;tombs of amascut:|,,,x", text);
		assertEquals(all, FightChoices.parse(text));
		assertEquals(FightChoices.NONE, all.get("tombs of amascut").withIncluded(3, true));
	}
}

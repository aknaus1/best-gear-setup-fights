package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.calc.Style;
import java.util.*;
import org.junit.Test;

public class FightChoicesTest
{
	@Test
	public void choicesRoundTrip()
	{
		Map<String, FightChoices> all = new LinkedHashMap<>();
		all.put("zulrah", FightChoices.NONE.withStyle(1, Style.Type.RANGED).withStyle(2, Style.Type.MAGIC).withMaxSwitches(2, 2)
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
		FightChoices choices = FightChoices.NONE.withStyle(0, Style.Type.SLASH).withMaxSwitches(0, 1).withBoss(2);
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
		assertEquals(Collections.singletonMap(0, Style.Type.RANGED), zulrah.getStyles());
		assertEquals(Collections.singletonMap(1, 7), zulrah.getMaxSwitches());
		assertEquals(Collections.singletonMap(1, Style.Type.MAGIC), all.get("vorkath").getStyles());
		assertTrue(FightChoices.parse(null).isEmpty());
		assertTrue(FightChoices.parse("").isEmpty());
	}

	@Test
	public void raidGroupsRoundTrip()
	{
		Map<String, FightChoices> all = new LinkedHashMap<>();
		all.put("theatre of blood", FightChoices.NONE.withStyle(1, Style.Type.SLASH).withIncluded(1, false).withGroupMax(2, 2)
			.withGroupMax(1, 0));
		all.put("tombs of amascut", FightChoices.NONE.withIncluded(3, false));
		String text = FightChoices.format(all);
		assertEquals("theatre of blood:|bloat=x0,nylocas=2|maiden.nylocas=slash;tombs of amascut:|akkha=x|", text);
		assertEquals(all, FightChoices.parse(text));
		assertEquals(FightChoices.NONE, all.get("tombs of amascut").withIncluded(3, true));
	}

	/** Raid choices follow their rooms and targets by name, whatever their order, and names nothing else. */
	@Test
	public void raidChoicesAreKeptByName()
	{
		FightChoices reordered = FightChoices.parse("theatre of blood:3|nylocas=2,gone=x,bloat=x0|verzik.p3=magic1,"
			+ "maiden.nylocas=slash,verzik.p1=ranged").get("theatre of blood");
		assertEquals(FightChoices.NONE.withBoss(3).withStyle(1, Style.Type.SLASH).withIncluded(1, false).withGroupMax(1, 0)
			.withGroupMax(2, 2).withStyle(targetIndex("theatre of blood", "verzik.p3"), Style.Type.MAGIC)
			.withMaxSwitches(targetIndex("theatre of blood", "verzik.p3"), 1), reordered);
		for (Fights.Fight raid : Fights.raids())
		{
			List<String> groups = FightChoices.groupKeys(raid);
			List<String> targets = FightChoices.targetKeys(raid);
			assertEquals(raid.getKey(), groups.size(), new HashSet<>(groups).size());
			assertEquals(raid.getKey(), targets.size(), new HashSet<>(targets).size());
		}
	}

	/** Raid choices saved by position before can't follow their rooms, so they're dropped; boss fights' are kept. */
	@Test
	public void positionalRaidChoicesAreDropped()
	{
		Map<String, FightChoices> all = FightChoices.parse("theatre of blood:2,,melee|,x0,2;tombs of amascut:|,,,x;"
			+ "zulrah:,,ranged,magic2,0");
		assertEquals(FightChoices.NONE.withBoss(2), all.get("theatre of blood"));
		assertNull(all.get("tombs of amascut"));
		assertEquals(FightChoices.NONE.withStyle(1, Style.Type.RANGED).withStyle(2, Style.Type.MAGIC).withMaxSwitches(2, 2)
			.withMaxSwitches(3, 0), all.get("zulrah"));
	}

	/** Every result tab is stored by name; melee, saved before the tabs, reads as Auto and keeps its Max switches. */
	@Test
	public void tabsRoundTripAndOldMeleeIsAuto()
	{
		FightChoices tabs = FightChoices.NONE;
		for (Style.Type type : Style.Type.values())
		{
			tabs = tabs.withStyle(type.ordinal(), type);
		}
		Map<String, FightChoices> all = Collections.singletonMap("zulrah", tabs);
		assertEquals("zulrah:,stab,slash,crush,ranged,magic,atlatl", FightChoices.format(all));
		assertEquals(all, FightChoices.parse(FightChoices.format(all)));
		assertEquals(FightChoices.NONE.withMaxSwitches(1, 2), FightChoices.parse("zulrah:,melee,melee2").get("zulrah"));
		assertNull(FightChoices.parse("theatre of blood:|maiden.maiden=melee").get("theatre of blood"));
	}

	private static int targetIndex(String raid, String key)
	{
		return FightChoices.targetKeys(Fights.get(raid)).indexOf(key);
	}
}

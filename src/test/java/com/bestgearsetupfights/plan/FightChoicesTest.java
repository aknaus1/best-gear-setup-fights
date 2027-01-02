package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.calc.Style;
import java.util.*;
import org.junit.Test;

public class FightChoicesTest
{
	/** Build profiles from the retired Maiden assignment picker. */
	static FightChoices crabs(FightChoices choices, int duty)
	{
		if (duty == 0) return choices.preset(choices.role);
		return choices.cox("Crabs", duty).withFreeze(duty == 2 || duty == 3)
			.withStyle(1, duty == 1 ? Style.Type.RANGED : null);
	}

	@Test
	public void theatreSavedLimitsMatchThePlan()
	{
		var limits = Fights.HELP.getAsJsonObject("theatreLimits");
		var legacy = new HashSet<>(limits.keySet());
		for (var option : Fights.HELP.getAsJsonArray("theatre"))
		{
			var values = option.getAsJsonArray();
			String key = values.get(0).getAsString();
			assertEquals(key, values.size() - 4, limits.get(key).getAsInt());
			legacy.remove(key);
		}
		assertEquals(12, limits.get("Waves").getAsInt());
		assertEquals(1, limits.get("Custom waves").getAsInt());
		legacy.removeAll(Set.of("Waves", "Custom waves"));
		assertEquals(Set.of("Crabs", "Verzik", "Xarpus", "Reds", "Delay"), legacy);
	}

	@Test
	public void oldChinnerDefaultDoesNotEraseAnExplicitStyleOrWeapon()
	{
		var raid = Fights.get("theatre of blood");
		var legacy = FightChoicesTest.crabs(FightChoices.NONE, 1);
		assertFalse(legacy.raidPlan(raid).getStyles().containsKey(1));
		assertEquals(Style.Type.MAGIC, legacy.withStyle(1, Style.Type.MAGIC).raidPlan(raid).getStyles().get(1));
		var pinned = legacy.withWeapon(1, Style.Type.RANGED, 9185).raidPlan(raid);
		assertEquals(Integer.valueOf(9185), pinned.getWeapons().get(1));
		assertEquals(Style.Type.RANGED, pinned.getStyles().get(1));
	}

	@Test
	public void retiredOverridesCannotChangeThePlan()
	{
		var archive = Fights.get("the fractured archive");
		var tombs = Fights.get("tombs of amascut");
		var theatre = Fights.get("theatre of blood");
		var chambers = Fights.get("chambers of xeric");
		var old = FightChoices.NONE.withBoss(9).withGroupMax(1, 1).withWeapon(3, Style.Type.RANGED, 9185)
			.withTeamRalos(3).withTeamMaul(0).withTeamBgs(0).withRaidPotions(3, false);
		var tfa = old.cox("Censer", 1).cox("Ezekiel team", 1).cox("Movement", 2).withXarthFreezer(true).raidPlan(archive);
		assertTrue(tfa.teamAuto());
		assertEquals(0, tfa.cox("Ezekiel team"));
		assertEquals(0, tfa.cox("Movement"));
		assertEquals(0, tfa.cox("Censer"));
		assertEquals(1, tfa.cox("Corpses"));
		assertEquals(1, tfa.cox("Savings"));
		var toa = old.option(Toa.PARTNER, true).option(Toa.SLOW, true).option(Toa.DRAINING, true)
			.requireSalts(tombs, 0, true).raidPlan(tombs);
		assertTrue(toa.teamAuto());
		assertEquals(Set.of(0), toa.getRequiredSalts());
		assertTrue(toa.raidPotions(tombs, 3));
		assertEquals(EnumSet.of(Toa.DRAINING, Toa.BOULDERS, Toa.SWARM, Toa.RINGS, Toa.VALUES, Toa.UPGRADES), toa.getToa());
		var tob = old.withTeam(0, List.of(1, 2, 0, 50)).withFreeze(true).cox("Crabs", 2).cox("Reds", 2).raidPlan(theatre);
		assertTrue(tob.getTeam().isEmpty());
		assertFalse(tob.isFreeze());
		assertEquals(0, tob.cox("Crabs"));
		assertEquals(1, tob.cox("Reds"));
		var cox = old.cox("Custom team", 1).cox("Compare", 2).cox("Muttadiles", 1).cox("Rope", 1).raidPlan(chambers);
		assertEquals(0, cox.cox("Custom team"));
		assertEquals(0, cox.cox("Compare"));
		assertEquals(0, cox.cox("Rope"));
		assertEquals(0, cox.mutt(chambers));
		for (var plan : List.of(tfa, toa, tob, cox))
		{
			assertNull(plan.getBoss());
			assertEquals(old.getGroupMax(), plan.getGroupMax());
			assertEquals(old.getWeapons(), plan.getWeapons());
		}
		assertSame(old, old.raidPlan(Fights.get("zulrah")));
	}

	@Test
	public void maidenFreezeAndSkippedWavesAreSavedByName()
	{
		String raid = "theatre of blood";
		int wave = targetIndex(raid, "nylocas.rangedwaves");
		FightChoices settings = FightChoices.NONE.withWave(wave, false).withWeapon(wave, Style.Type.RANGED, 9185)
			.withMaxSwitches(wave, 2).withFreeze(true).withGroupMax(0, 3).withIncluded(0, false);
		String saved = FightChoices.format(Map.of(raid, settings));
		assertEquals("theatre of blood:|maiden=x3f|nylocas.rangedwaves=ranged2@9185-", saved);
		assertEquals(settings, FightChoices.parse(saved).get(raid).in(Fights.get(raid)));
		assertEquals(Map.of(wave, 9185), settings.withWave(wave, true).getWeapons());
		assertEquals(FightChoices.NONE, FightChoices.NONE.withWave(wave, false).withWave(wave, true));
		assertTrue(FightChoices.parse("theatre of blood:||nylocas.vasiliasmelee=-,maiden.nylocas=-").isEmpty());
	}

	@Test
	public void preventMeleeFollowsTheTargetAndClearsOnlyMeleePicks()
	{
		FightChoices choices = FightChoices.NONE.withStyle(0, Style.Type.SLASH).withPreventMelee(0, true)
			.withStyle(1, Style.Type.RANGED).withMaxSwitches(1, 2).withPreventMelee(1, true);
		assertEquals(Map.of(1, Style.Type.RANGED), choices.getStyles());
		Map<String, FightChoices> saved = Map.of("kalphite queen", choices, "tombs of amascut", choices);
		assertEquals(saved, FightChoices.parse(FightChoices.format(saved)));
		assertEquals(Set.of(1), choices.withPreventMelee(0, false).getNoMelee());
	}

	@Test
	public void weaponsFollowNamedTargetsUntilTheStyleChanges()
	{
		FightChoices picked = FightChoices.NONE.withWeapon(0, Style.Type.SLASH, 4151)
			.withWeapon(1, Style.Type.RANGED, 9185).withPreventMelee(1, true).withMaxSwitches(1, 2);
		Map<String, FightChoices> saved = Map.of("kalphite queen", picked, "theatre of blood", picked);
		assertEquals(saved, FightChoices.parse(FightChoices.format(saved)));
		assertEquals(picked, picked.withStyle(0, Style.Type.SLASH));
		assertEquals(Map.of(1, 9185), picked.withStyle(0, null).getWeapons());
		assertEquals(Map.of(1, 9185), picked.withPreventMelee(0, true).getWeapons());
		assertEquals(Map.of(0, 4151), picked.withStyle(1, Style.Type.MAGIC).getWeapons());
	}

	@Test
	public void choicesRoundTrip()
	{
		Map<String, FightChoices> all = new LinkedHashMap<>();
		all.put("zulrah", FightChoices.NONE.withStyle(1, Style.Type.RANGED).withStyle(2, Style.Type.MAGIC).withMaxSwitches(2, 2)
			.withMaxSwitches(0, 0));
		all.put("phosani's nightmare", FightChoices.NONE.withBoss(3));
		all.put("vet'ion", FightChoices.NONE);

		String text = FightChoices.format(all);
		assertEquals("zulrah:,serpentine=0,magma=ranged,tanzanite=magic2;phosani's nightmare:3", text);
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
			.withGroupMax(1, 0).withRaidPotions(2, false).withRaidPotions(3, false));
		all.put("tombs of amascut", FightChoices.NONE.withIncluded(3, false).withRaidPotions(3, false));
		String text = FightChoices.format(all);
		assertEquals("theatre of blood:|bloat=x0,nylocas=2n,sotetseg=n|maiden.nylocas=slash;tombs of amascut:|akkha=xn|", text);
		assertEquals(all, FightChoices.parse(text));
		assertEquals(FightChoices.NONE, all.get("tombs of amascut").withIncluded(3, true).withRaidPotions(3, true));
	}

	/**
	 * The rooms met before a raid hands out its potions go without them whatever is set: the Chambers' first and the
	 * Tombs' first two, following the path order.
	 */
	@Test
	public void theFirstRoomsMetGoWithoutTheRaidsPotions()
	{
		Fights.Fight toa = Fights.get("tombs of amascut");
		int baboons = LayoutTest.room(toa, "Baboons");
		int baba = LayoutTest.room(toa, "Ba-Ba");
		int kephri = LayoutTest.room(toa, "Kephri");
		int akkha = LayoutTest.room(toa, "Akkha");
		assertFalse(FightChoices.NONE.raidPotions(toa, baboons));
		assertFalse(FightChoices.NONE.raidPotions(toa, baba));
		assertFalse(FightChoices.NONE.withRaidPotions(kephri, true).raidPotions(toa, kephri));
		assertTrue(FightChoices.NONE.raidPotions(toa, akkha));
		assertFalse(FightChoices.NONE.withRaidPotions(akkha, false).raidPotions(toa, akkha));
		assertTrue(FightChoices.NONE.raidPotions(toa, LayoutTest.room(toa, "Wardens")));

		FightChoices reordered = FightChoices.NONE.withOrder(List.of(kephri, baboons, baba, akkha)).in(toa);
		assertFalse(reordered.raidPotions(toa, kephri));
		assertFalse(reordered.raidPotions(toa, baboons));
		assertFalse(reordered.raidPotions(toa, baba));
		assertTrue(reordered.raidPotions(toa, akkha));
		FightChoices third = FightChoices.NONE.withOrder(List.of(kephri, akkha, baboons, baba)).in(toa);
		assertTrue(third.raidPotions(toa, baboons));
		assertTrue(third.raidPotions(toa, baba));

		Fights.Fight cox = Fights.get("chambers of xeric");
		FightChoices in = FightChoices.NONE.in(cox);
		List<Integer> rooms = new ArrayList<>(in.order(cox));
		rooms.removeAll(in.getExcluded());
		assertFalse(in.raidPotions(cox, rooms.get(0)));
		assertTrue(in.raidPotions(cox, rooms.get(1)));
		assertTrue("other raids hand out none", FightChoices.NONE.raidPotions(Fights.get("theatre of blood"), 0));
	}

	@Test
	public void overloadsFollowIncludedRoomsInScoutOrder()
	{
		var cox = Fights.get("chambers of xeric");
		int mystics = LayoutTest.room(cox, "Mystics");
		int shamans = LayoutTest.room(cox, "Shamans");
		int olm = LayoutTest.room(cox, "Great Olm");
		for (String name : List.of("Vanguards", "Vespula", "Tekton", "Vasa", "Muttadiles"))
		{
			int drop = LayoutTest.room(cox, name);
			var route = FightChoices.NONE.withOrder(List.of(shamans, drop, mystics)).in(cox);
			assertFalse(route.raidPotions(cox, shamans));
			assertFalse(route.raidPotions(cox, drop));
			assertTrue(name, route.raidPotions(cox, mystics));
			assertFalse(route.withRaidPotions(mystics, false).raidPotions(cox, mystics));
			assertFalse(route.withIncluded(drop, false).raidPotions(cox, mystics));
			assertFalse(route.withOrder(List.of(mystics, drop)).raidPotions(cox, mystics));
		}
		var prep = FightChoices.NONE;
		for (int i : prep.order(cox)) prep = prep.withIncluded(i, i == olm);
		assertTrue(prep.raidPotions(cox, olm));
		assertFalse(prep.withRaidPotions(olm, false).raidPotions(cox, olm));
	}

	/** Raid choices follow their rooms and targets by name, whatever their order, and names nothing else. */
	@Test
	public void raidChoicesAreKeptByName()
	{
		FightChoices reordered = FightChoices.parse("theatre of blood:3|nylocas=2,gone=x,bloat=x0|verzik.p3=magic1,"
			+ "maiden.nylocas=slash,verzik.p1=ranged").get("theatre of blood");
		assertEquals(FightChoices.NONE.withBoss(3).withStyle(1, Style.Type.SLASH).withIncluded(1, false).withGroupMax(1, 0)
			.withGroupMax(2, 2).withStyle(targetIndex("theatre of blood", "verzik.p3"), Style.Type.MAGIC)
			.withMaxSwitches(targetIndex("theatre of blood", "verzik.p3"), 1)
			.withStyle(targetIndex("theatre of blood", "verzik.p1"), Style.Type.RANGED), reordered);
		for (Fights.Fight raid : Fights.raids())
		{
			List<String> groups = FightChoices.groupKeys(raid);
			List<String> targets = FightChoices.targetKeys(raid);
			assertEquals(raid.getKey(), groups.size(), new HashSet<>(groups).size());
			assertEquals(raid.getKey(), targets.size(), new HashSet<>(targets).size());
		}
	}

	/** A boss fight's choices follow their phases by name, whatever their order; names of nothing are skipped. */
	@Test
	public void bossChoicesAreKeptByName()
	{
		Map<String, FightChoices> all = FightChoices.parse("zulrah:2,tanzanite=magic2,gone=ranged,serpentine=slash;"
			+ "not a fight:,serpentine=ranged");
		assertEquals(Collections.singletonMap("zulrah", FightChoices.NONE.withBoss(2).withStyle(2, Style.Type.MAGIC)
			.withMaxSwitches(2, 2).withStyle(0, Style.Type.SLASH)), all);
		assertEquals("zulrah:2,serpentine=slash,tanzanite=magic2", FightChoices.format(all));
		for (Fights.Fight fight : Fights.all())
		{
			List<String> targets = FightChoices.targetKeys(fight);
			assertEquals(fight.getKey(), targets.size(), new HashSet<>(targets).size());
		}
		Fights.Target husk = Fights.get("the nightmare").getGroups().get(0).getTargets().get(1);
		Fights.Fight twice = new Fights.Fight("twice", "Twice", null, Collections.singletonList(new Fights.Group("Twice",
			Arrays.asList(husk, husk, husk), 0, 0)), null, false, false, Layout.NONE);
		assertEquals(Arrays.asList("husk", "husk~2", "husk~3"), FightChoices.targetKeys(twice));
	}

	/** Choices saved by position before are read so once and saved by name, so a later reorder can't move them. */
	@Test
	public void positionalBossChoicesAreSavedByName()
	{
		Map<String, FightChoices> all = FightChoices.parse("zulrah:1,,ranged,magic2;kalphite queen:,melee3");
		assertEquals(FightChoices.NONE.withBoss(1).withStyle(1, Style.Type.RANGED).withStyle(2, Style.Type.MAGIC)
			.withMaxSwitches(2, 2), all.get("zulrah"));
		String text = FightChoices.format(all);
		assertEquals("zulrah:1,magma=ranged,tanzanite=magic2;kalphite queen:,crawling=3", text);
		assertEquals(all, FightChoices.parse(text));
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
		StringJoiner names = new StringJoiner(",");
		for (Style.Type type : Style.Type.values())
		{
			Map<String, FightChoices> all = Collections.singletonMap("zulrah", FightChoices.NONE.withStyle(1, type));
			names.add(FightChoices.format(all).replace("zulrah:,magma=", ""));
			assertEquals(all, FightChoices.parse(FightChoices.format(all)));
		}
		assertEquals("stab,slash,crush,ranged,magic,atlatl", names.toString());
		assertEquals(FightChoices.NONE.withMaxSwitches(1, 2), FightChoices.parse("zulrah:,melee,melee2").get("zulrah"));
		assertEquals(FightChoices.NONE.withMaxSwitches(1, 2), FightChoices.parse("zulrah:,magma=melee2,tanzanite=melee")
			.get("zulrah"));
		assertNull(FightChoices.parse("theatre of blood:|maiden.maiden=melee").get("theatre of blood"));
	}

	/** A raid's room order is saved by room name after its other choices, and only when it isn't the usual one. */
	@Test
	public void aRoomOrderRoundTrips()
	{
		Fights.Fight toa = Fights.get("tombs of amascut");
		int zebak = LayoutTest.room(toa, "Zebak");
		FightChoices choices = FightChoices.NONE.withOrder(Arrays.asList(zebak, LayoutTest.room(toa, "Ba-Ba"))).in(toa);
		assertEquals(Arrays.asList(zebak, 0, 1, 2, 3, 5), choices.getRoute());
		String text = FightChoices.format(Collections.singletonMap(toa.getKey(), choices));
		assertEquals("tombs of amascut:|||zebak,baboons,baba,kephri,akkha,wardens", text);
		assertEquals(Collections.singletonMap(toa.getKey(), choices), FightChoices.parse(text));
		// The usual order isn't stored, and rooms named twice or unknown are skipped.
		assertEquals(FightChoices.NONE, choices.withOrder(Arrays.asList(0, 1, 2, 3, 4, 5)).in(toa));
		assertEquals(choices, FightChoices.parse("tombs of amascut:|||zebak,gone,zebak").get(toa.getKey()));
		assertEquals(Arrays.asList(0, 1, 2, 3, 4, 5), FightChoices.NONE.order(toa));
		// A raid whose rooms don't move keeps no order.
		assertNull(FightChoices.parse("theatre of blood:|||verzik,maiden").get("theatre of blood"));
	}

	/** The Fractured Archive always has one boss of each pair in, whatever was saved. */
	@Test
	public void onlyOneOfEachPickIsEverIn()
	{
		Fights.Fight tfa = Fights.get("the fractured archive");
		int bork = LayoutTest.room(tfa, "Bork and the Smorks");
		Set<Integer> usual = new HashSet<>(Arrays.asList(bork, LayoutTest.room(tfa, "Dreadnoth"), LayoutTest.room(tfa, "Xarth")));
		assertEquals(usual, FightChoices.NONE.in(tfa).getExcluded());
		FightChoices picked = FightChoices.parse("the fractured archive:|ezekiel=x,dreadnoth=x,xarth=x|").get(tfa.getKey());
		usual.remove(bork);
		usual.add(LayoutTest.room(tfa, "Ezekiel"));
		assertEquals(usual, picked.getExcluded());
		assertEquals(picked, picked.in(tfa));
	}

	private static int targetIndex(String raid, String key)
	{
		return FightChoices.targetKeys(Fights.get(raid)).indexOf(key);
	}

	@Test
	public void archiveOptionsRoundTripIndependentlyOfRoute()
	{
		String key = "the fractured archive";
		var options = FightChoices.NONE.cox("Bork and the Smorks team", 1).cox("Bork and the Smorks DWH", 2)
			.cox("Dagon'hai Maul", 1).cox("Dodges", 12).cox("Censer", 2).cox("Jellies", 8)
			.withDagonCaster(true).withXarthFreezer(true).withCrystals(true)
			.withTeamRalos(1).withTeamMaul(2).withTeamBgs(0);
		for (var chosen : java.util.List.of(options, options.withManual(true), options.in(Fights.get(key))))
		{
			String tombs = "tombs of amascut";
			var toa = FightChoices.NONE.option(Toa.BUTTERFLY, true).option(Toa.HEAL, true).in(Fights.get(tombs));
			var saved = java.util.Map.of(key, chosen.in(Fights.get(key)), tombs, toa);
			assertEquals(saved, FightChoices.parse(FightChoices.format(saved)));
		}
		assertTrue(FightChoices.NONE.teamAuto());
		assertFalse(options.teamAuto());
	}

	@Test
	public void theatreRolesAndTeamHitsSurviveOtherRaidsSettings()
	{
		var archive = FightChoices.NONE.withXarthFreezer(true).withManual(true)
			.withTeamRalos(1).withTeamMaul(0).withTeamBgs(2).in(Fights.get("the fractured archive"));
		var tombs = FightChoices.NONE.option(Toa.HEAL, true).option(Toa.WALK, true);
		var theatre = FightChoices.NONE.preset("North freeze").withGroupMax(0, 3)
			.withTeam(0, List.of(2, 1, 75, 10)).withTeam(3, List.of(0, 0, 0, 0));
		var chambers = FightChoices.NONE.withManual(true).cox("Team role", 3).cox("Custom team", 1).cox("Hammers", 2);
		var saved = Map.of("theatre of blood", theatre, "tombs of amascut", tombs,
			"the fractured archive", archive, "chambers of xeric", chambers);
		String text = FightChoices.format(saved);
		assertTrue(text, text.contains("maiden=3f/2/1/75/10"));
		assertEquals(saved, FightChoices.parse(text));
	}

	@Test
	public void teamHitsAreLimitedToRoomsWithTeamControls()
	{
		String raid = "theatre of blood";
		var choices = FightChoices.parse(raid + ":|maiden=/0/0/0/0,bloat=/1/1/1/1,nylocas=2/2/2/2/2,"
			+ "sotetseg=/3/3/3/3,xarpus=/4/4/4/4,verzik=x/5/5/5/5|").get(raid);
		var rooms = FightChoices.groupKeys(Fights.get(raid));
		assertEquals(Set.of(rooms.indexOf("maiden"), rooms.indexOf("bloat"), rooms.indexOf("sotetseg"),
			rooms.indexOf("xarpus")), choices.getTeam().keySet());
		assertEquals(Map.of(rooms.indexOf("nylocas"), 2), choices.getGroupMax());
		assertEquals(Set.of(rooms.indexOf("verzik")), choices.getExcluded());
	}
}

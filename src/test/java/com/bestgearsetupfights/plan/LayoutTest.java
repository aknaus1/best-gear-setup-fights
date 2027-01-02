package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.*;
import org.junit.Test;

/** A raid's layout: which rooms move, leave or are picked, and the orders that come of it. */
public class LayoutTest
{
	private static final Fights.Fight COX = Fights.get("chambers of xeric");
	private static final Fights.Fight TOA = Fights.get("tombs of amascut");
	private static final Fights.Fight TFA = Fights.get("the fractured archive");

	static int room(Fights.Fight raid, String label)
	{
		for (int g = 0; g < raid.getGroups().size(); g++)
		{
			if (raid.getGroups().get(g).getLabel().equals(label))
			{
				return g;
			}
		}
		throw new AssertionError(label);
	}

	private static List<String> names(Fights.Fight raid, List<Integer> order)
	{
		List<String> names = new ArrayList<>();
		order.forEach(g -> names.add(raid.getGroups().get(g).getLabel()));
		return names;
	}

	@Test
	public void manualModePersistsEvenForTheDefaultRoute()
	{
		assertFalse(FightChoices.NONE.automatic(COX));
		for (Fights.Fight raid : List.of(TOA, TFA))
		{
			FightChoices base = FightChoices.NONE.withGroupMax(0, 2).in(raid);
			assertTrue(base.automatic(raid));
			String text = FightChoices.format(Map.of(raid.getKey(), base.withManual(true)));
			FightChoices manual = FightChoices.parse(text).get(raid.getKey());
			assertFalse(manual.automatic(raid));
			assertEquals(base, manual.defaultLayout(raid));
			FightChoices custom = raid.getLayout().alternatives(raid, base).get(1).in(raid);
			String legacy = FightChoices.format(Map.of(raid.getKey(), custom));
			FightChoices saved = FightChoices.parse(legacy).get(raid.getKey());
			assertEquals(custom, saved.in(raid));
			assertTrue(saved.automatic(raid));
			assertFalse(saved.withManual(true).automatic(raid));
			assertEquals(base, custom.defaultLayout(raid));
		}
	}

	@Test
	public void autoReservesSaltedPathsTogether()
	{
		int baba = room(TOA, "Ba-Ba");
		int puzzle = room(TOA, "Baboons");
		int kephri = room(TOA, "Kephri");
		int zebak = room(TOA, "Zebak");
		FightChoices one = FightChoices.NONE.withRaidPotions(puzzle, false).requireSalts(TOA, baba, true);
		assertEquals(12, TOA.getLayout().alternatives(TOA, one).size());
		FightChoices two = one.requireSalts(TOA, kephri, true).raidPlan(TOA);
		assertFalse(two.canRequireSalts(TOA, zebak));
		assertFalse(one.canRequireSalts(TOA, room(TOA, "Wardens")));
		assertFalse(one.withManual(true).canRequireSalts(TOA, baba));
		assertTrue(two.canRequireSalts(TOA, puzzle));
		assertEquals(two, FightChoices.parse(FightChoices.format(Map.of(TOA.getKey(), two))).get(TOA.getKey()));
		List<FightChoices> routes = TOA.getLayout().alternatives(TOA, two);
		assertEquals(4, routes.size());
		for (FightChoices route : routes)
		{
			assertTrue(route.raidPotions(TOA, puzzle));
			assertTrue(route.raidPotions(TOA, baba));
			assertTrue(route.raidPotions(TOA, kephri));
			assertFalse(route.raidPotions(TOA, zebak));
		}
		assertEquals(1, two.withIncluded(zebak, false).in(TOA).getRequiredSalts().size());
		assertEquals(FightChoices.NONE, one.requireSalts(TOA, puzzle, false));
	}

	@Test
	public void autoOnlyPermutesUnplayedPathsAndHonoursRemainingSaltRequests()
	{
		int zebak = room(TOA, "Zebak");
		int puzzle = room(TOA, "Baboons");
		int baba = room(TOA, "Ba-Ba");
		int kephri = room(TOA, "Kephri");
		int akkha = room(TOA, "Akkha");
		int wardens = room(TOA, "Wardens");
		var live = FightChoices.NONE.withStarted(List.of(zebak));
		assertEquals(6, TOA.layout.alternatives(TOA, live).size());
		assertEquals(zebak, (int) live.withManual(true).withOrder(List.of(akkha)).order(TOA).get(0));
		var salted = live.requireSalts(TOA, zebak, true).requireSalts(TOA, akkha, true);
		var choices = TOA.layout.alternatives(TOA, salted.in(TOA));
		assertEquals(4, choices.size());
		for (var option : choices)
		{
			assertEquals(zebak, (int) option.order(TOA).get(0));
			assertFalse(option.raidPotions(TOA, zebak));
			assertTrue(option.raidPotions(TOA, akkha));
		}
		var remaining = TOA.layout.alternatives(TOA, live.withStarted(List.of(zebak, puzzle)));
		assertEquals(2, remaining.size());
		for (var option : remaining)
		{
			var order = option.order(TOA);
			assertEquals(List.of(zebak, puzzle, baba), order.subList(0, 3));
			assertEquals(Set.of(kephri, akkha), Set.copyOf(order.subList(3, 5)));
			assertEquals(wardens, (int) order.get(5));
			assertFalse(option.raidPotions(TOA, baba));
			assertTrue(option.raidPotions(TOA, kephri));
		}
		var complete = live.withStarted(List.of(zebak, puzzle, akkha, kephri));
		var last = TOA.layout.alternatives(TOA, complete);
		assertEquals(1, last.size());
		assertEquals(List.of(zebak, puzzle, baba, akkha, kephri, wardens), last.get(0).order(TOA));
		assertEquals(FightChoices.format(Map.of(TOA.key, FightChoices.NONE)),
			FightChoices.format(Map.of(TOA.key, complete)));
	}

	@Test
	public void theRaidsHaveTheirLayouts()
	{
		Layout cox = COX.getLayout();
		assertTrue(cox.isOrdered() && cox.isRemovable() && cox.isEditable());
		assertEquals(Collections.singleton(room(COX, "Great Olm")), cox.getFixed());
		Layout toa = TOA.getLayout();
		assertTrue(toa.isOrdered() && !toa.isRemovable());
		assertEquals(Arrays.asList(room(TOA, "Baboons"), room(TOA, "Ba-Ba")), toa.unit(room(TOA, "Ba-Ba")));
		assertEquals(Collections.singletonList(room(TOA, "Akkha")), toa.unit(room(TOA, "Akkha")));
		Layout tfa = TFA.getLayout();
		assertTrue(!tfa.isOrdered() && !tfa.isRemovable() && tfa.isEditable());
		assertEquals(3, tfa.getPicks().size());
		assertEquals(Arrays.asList(room(TFA, "Moia"), room(TFA, "Dreadnoth")), tfa.pick(room(TFA, "Dreadnoth")));
		assertNull(tfa.pick(room(TFA, "Ocellus")));
		assertFalse(Fights.get("theatre of blood").getLayout().isEditable());
		assertFalse(Fights.get("zulrah").getLayout().isEditable());
	}

	/** Every room of a raid with a Layout page has an icon, but a path's puzzle, which shares its boss's row. */
	@Test
	public void theRoomsHaveIcons()
	{
		for (Fights.Fight raid : Arrays.asList(COX, TOA, TFA))
		{
			for (Fights.Group room : raid.getGroups())
			{
				assertEquals(room.getLabel(), raid != TFA && !room.getLabel().equals("Baboons"), room.getIcon() > 0);
				assertEquals(room.getLabel(), raid == TFA, room.getSprite() > 0);
			}
		}
		assertEquals(0, Fights.get("zulrah").getGroups().get(0).getIcon());
	}

	@Test
	public void anOrderNamesEveryRoomOnceWithTheFixedInPlace()
	{
		Layout toa = TOA.getLayout();
		int size = TOA.getGroups().size();
		assertEquals(Arrays.asList(0, 1, 2, 3, 4, 5), toa.order(Collections.emptyList(), size));
		// Ba-Ba brings its puzzle, rooms it lacks follow, and names of nothing and repeats are skipped.
		List<Integer> order = toa.order(Arrays.asList(room(TOA, "Zebak"), 99, room(TOA, "Ba-Ba"), room(TOA, "Zebak"),
			room(TOA, "Wardens")), size);
		assertEquals(Arrays.asList("Zebak", "Baboons", "Ba-Ba", "Kephri", "Akkha", "Wardens"), names(TOA, order));
		assertEquals(order, toa.order(order, size));
		// A raid whose rooms don't move keeps the catalog's order.
		assertEquals(Arrays.asList(0, 1, 2, 3, 4, 5, 6, 7), TFA.getLayout().order(Arrays.asList(5, 2), TFA.getGroups().size()));
	}

	@Test
	public void roomsAreDroppedBeforeOthersAndMoveTogether()
	{
		Layout toa = TOA.getLayout();
		List<Integer> order = toa.order(Collections.emptyList(), TOA.getGroups().size());
		int akkha = room(TOA, "Akkha");
		int baboons = room(TOA, "Baboons");
		List<Integer> up = toa.before(order, akkha, room(TOA, "Kephri"));
		assertEquals(Arrays.asList("Baboons", "Ba-Ba", "Akkha", "Kephri", "Zebak", "Wardens"), names(TOA, up));
		// Before a boss is before its puzzle, which moves with it.
		List<Integer> first = toa.before(up, akkha, room(TOA, "Ba-Ba"));
		assertEquals(Arrays.asList("Akkha", "Baboons", "Ba-Ba", "Kephri", "Zebak", "Wardens"), names(TOA, first));
		assertSame(first, toa.before(first, akkha, akkha));
		assertEquals(up, toa.before(first, baboons, akkha));
		// Before the Wardens, which never move, or no room is after the other paths.
		List<Integer> last = toa.before(order, baboons, room(TOA, "Wardens"));
		assertEquals(Arrays.asList("Kephri", "Akkha", "Zebak", "Baboons", "Ba-Ba", "Wardens"), names(TOA, last));
		assertEquals(last, toa.before(order, room(TOA, "Ba-Ba"), -1));
		assertSame(order, toa.before(order, room(TOA, "Wardens"), 0));
		Set<Integer> allIn = Collections.emptySet();
		assertEquals(Arrays.asList(1, 0, 4, 2, 3, 0), Arrays.asList(toa.place(first, baboons, allIn),
			toa.place(first, akkha, allIn), toa.place(first, room(TOA, "Wardens"), allIn),
			toa.place(first, room(TOA, "Kephri"), allIn), toa.place(first, room(TOA, "Zebak"), allIn),
			toa.place(order, room(TOA, "Ba-Ba"), allIn)));
		int baba = room(TOA, "Ba-Ba");
		int kephri = room(TOA, "Kephri");
		assertEquals(2, toa.place(first, kephri, Set.of(baboons)));
		assertEquals(2, toa.place(first, kephri, Set.of(baba)));
		assertEquals(1, toa.place(first, kephri, Set.of(baboons, baba)));
		assertEquals(-1, toa.place(first, baba, Set.of(baboons, baba)));

		Layout cox = COX.getLayout();
		List<Integer> all = cox.order(Collections.emptyList(), COX.getGroups().size());
		int olm = room(COX, "Great Olm");
		List<Integer> moved = cox.before(all, 3, 0);
		assertEquals(Arrays.asList(3, 0, 1, 2), moved.subList(0, 4));
		assertEquals(olm, (int) moved.get(moved.size() - 1));
		List<Integer> end = cox.before(all, 0, -1);
		assertEquals(Arrays.asList(0, olm), end.subList(end.size() - 2, end.size()));
		assertSame(all, cox.before(all, olm, 0));
	}

	@Test
	public void oneRoomOfEachPickIsIn()
	{
		Layout tfa = TFA.getLayout();
		int ezekiel = room(TFA, "Ezekiel");
		int bork = room(TFA, "Bork and the Smorks");
		int moia = room(TFA, "Moia");
		int dreadnoth = room(TFA, "Dreadnoth");
		int dagon = room(TFA, "Dagon'hai");
		int xarth = room(TFA, "Xarth");
		// The first of each by default; the one left in where the other was left out; the first again where both were.
		assertEquals(new HashSet<>(Arrays.asList(bork, dreadnoth, xarth)), tfa.excluded(Collections.emptySet()));
		assertEquals(new HashSet<>(Arrays.asList(ezekiel, dreadnoth, dagon, 0)),
			tfa.excluded(new HashSet<>(Arrays.asList(ezekiel, dagon, 0))));
		assertEquals(new HashSet<>(Arrays.asList(bork, dreadnoth, xarth)),
			tfa.excluded(new HashSet<>(Arrays.asList(moia, dreadnoth))));
		assertEquals(Collections.singleton(4), COX.getLayout().excluded(Collections.singleton(4)));
	}

	@Test
	public void aLayoutNamingNoRoomOrOneTwiceIsRefused()
	{
		for (String json : new String[]{"{\"fixed\": [\"Nobody\"]}", "{\"pick\": [[\"Moia\", \"Dreadnoth\"], [\"Moia\", \"Xarth\"]]}",
			"{\"fixed\": [\"Moia\"], \"together\": [[\"Moia\", \"Xarth\"]]}"})
		{
			try
			{
				Layout.parse("tfa", new JsonParser().parse(json).getAsJsonObject(), TFA.getGroups());
				fail(json);
			}
			catch (IllegalStateException expected)
			{
				assertTrue(expected.getMessage(), expected.getMessage().startsWith("tfa"));
			}
		}
		assertSame(Layout.NONE, Layout.parse("tfa", null, TFA.getGroups()));
		assertFalse(Layout.parse("tfa", new JsonObject(), TFA.getGroups()).isEditable());
	}
}

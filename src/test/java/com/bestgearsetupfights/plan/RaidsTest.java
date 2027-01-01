package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.calc.Scaling;
import com.bestgearsetupfights.data.*;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.*;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.BeforeClass;
import org.junit.Test;

/** The raid catalog: every target is a bundled monster of its raid, with the documented fields and team counts. */
public class RaidsTest
{
	private static final Set<String> RAID_FIELDS = new HashSet<>(Arrays.asList("raid", "groups", "note", "layout", "encounters", "variants"));
	private static final Set<String> GROUP_FIELDS = new HashSet<>(Arrays.asList("label", "icon", "sprite", "phases"));
	private static final Set<String> PHASE_FIELDS = new HashSet<>(Arrays.asList("target", "label", "share", "count", "phase",
		"styles", "hp", "split", "bar", "forms"));
	private static JsonObject raids;
	private static Monsters monsters;

	@BeforeClass
	public static void load() throws Exception
	{
		raids = Names.load("/com/bestgearsetupfights/raids.json");
		monsters = Monsters.get(RuneLiteAPI.GSON);
	}

	@Test
	public void everyTargetResolvesToItsRaid()
	{
		Map<String, Scaling.Raid> scaling = new HashMap<>();
		scaling.put("cox", Scaling.Raid.COX);
		scaling.put("toa", Scaling.Raid.TOA);
		scaling.put("tob", Scaling.Raid.TOB);
		scaling.put("tfa", Scaling.Raid.TFA);
		int raidCount = 0;
		for (Map.Entry<String, JsonElement> entry : raids.entrySet())
		{
			if (entry.getKey().startsWith("_"))
			{
				continue;
			}
			raidCount++;
			JsonObject raid = entry.getValue().getAsJsonObject();
			assertTrue(entry.getKey(), RAID_FIELDS.containsAll(raid.keySet()));
			Scaling.Raid kind = scaling.get(raid.get("raid").getAsString());
			assertNotNull(entry.getKey(), kind);
			for (JsonElement g : raid.getAsJsonArray("groups"))
			{
				JsonObject group = g.getAsJsonObject();
				assertTrue(group.toString(), GROUP_FIELDS.containsAll(group.keySet()));
				assertFalse("Choose an item or a sprite for " + group, group.has("icon") && group.has("sprite"));
				for (JsonElement p : group.getAsJsonArray("phases"))
				{
					JsonObject phase = p.getAsJsonObject();
					assertTrue(phase.toString(), PHASE_FIELDS.containsAll(phase.keySet()));
					String name = phase.get("target").getAsString();
					Monster monster = monsters.monster(name);
					assertNotNull("no bundled monster " + name, monster);
					// Puzzle-room baboons, the swarm, Archive secondary targets and Ocellus's Blade keep their stats. Everything else
					// gets its raid's scaling.
					if (!name.equals("animated sword") && !name.startsWith("corpse (xarth)") && !name.startsWith("void ") && !name.equals("scarab swarm (tombs of amascut)") && !name.startsWith("baboon") && !name.startsWith("jelly") && !name.equals("ocellus (phase 2)"))
					{
						assertEquals(name, kind, Scaling.raid(monster));
					}
					assertTrue(name + " is shared by the party", phase.get("split").getAsBoolean());
				}
			}
		}
		assertEquals(4, raidCount);
		assertEquals(4, Fights.raids().size());
		Fights.raids().forEach(raid ->
		{
			assertTrue(raid.isRaid());
			assertTrue(raid.isPartySized());
			assertEquals(raid, Fights.get(raid.getKey()));
			raid.getGroups().forEach(group -> group.getTargets().forEach(t ->
			{
				assertEquals(raid, Fights.of(t.getMonster()));
				assertTrue(t.getLabel(), t.work(1, 100) > 0);
			}));
		});
		Fights.all().forEach(fight -> assertFalse(fight.getKey(), fight.isRaid()));
	}

	@Test
	public void extraEncountersOnlyPointToPagesInTheirOwnRaid()
	{
		for (Fights.Fight raid : Fights.raids())
		{
			JsonObject aliases = raids.getAsJsonObject(raid.getKey()).getAsJsonObject("encounters");
			for (String name : aliases.keySet())
			{
				String target = raid.encounter(name);
				if (name.matches("[0-9]+"))
				{
					assertTrue(name, target.isEmpty());
				}
				else
				{
					assertNotNull(name, monsters.monster(name));
				}
				if (!target.isEmpty())
				{
					assertSame(name, raid, Fights.of(target));
				}
			}
		}
	}

	@Test
	public void teamCountsFollowTheWiki()
	{
		Fights.Fight cox = Fights.get("chambers of xeric");
		Fights.Target shamans = target(cox, "Shamans", "Shamans");
		Fights.Target mystics = target(cox, "Mystics", "Mystics");
		Fights.Target hand = target(cox, "Great Olm", "Melee hand");
		assertEquals(2, shamans.count(1), 0);
		assertEquals(3, shamans.count(5), 0);
		assertEquals(5, shamans.count(40), 0);
		assertEquals(3, mystics.count(2), 0);
		assertEquals(4, mystics.count(3), 0);
		assertEquals(12, mystics.count(100), 0);
		assertEquals(3, hand.count(7), 0);
		assertEquals(4, hand.count(8), 0);
		assertNull("several hands share no health bar", hand.getBar());
		assertEquals("the party shares the work", 3 * 600 / 2.0, hand.work(2, 600), 1e-9);
		Fights.Target brawlers = target(Fights.get("tombs of amascut"), "Baboons", "Brawlers");
		assertEquals(5, brawlers.count(1), 0);
		assertEquals(8, brawlers.count(3), 0);
		Fights.Target nylocas = target(Fights.get("theatre of blood"), "Maiden", "Nylocas");
		assertEquals(6, nylocas.count(1), 0);
		assertEquals(30, nylocas.count(5), 0);
	}

	/** Phases of one boss share their group's health bar, not one across the raid. */
	@Test
	public void sharedBarsStayInTheirGroup()
	{
		Fights.Fight toa = Fights.get("tombs of amascut");
		String akkha = target(toa, "Akkha", "Praying melee").getBar();
		assertEquals(akkha, target(toa, "Akkha", "Last stand").getBar());
		assertEquals(Set.of(Combat.MELEE), target(toa, "Akkha", "Last stand").getStyles());
		assertNotEquals(akkha, target(toa, "Zebak", "Zebak").getBar());
		var p3 = target(toa, "Wardens", "P3");
		var p4 = target(toa, "Wardens", "P4");
		assertEquals("p3 warden", p3.getBar());
		assertNotEquals(p3.getBar(), p4.getBar());
		var base = monsters.monster(p3.getMonster());
		var settings = Scaling.Settings.builder().toaRaidLevel(300).partySize(4).build();
		var normal = p3.scale(base, settings);
		var enraged = p4.scale(base, settings);
		assertEquals(150, normal.getDefenceLevel());
		assertEquals(180, enraged.getDefenceLevel());
		assertEquals(normal.getHitpoints() / 4, enraged.getHitpoints());
		assertEquals(0.95 * normal.getHitpoints() / 4, p3.work(4, normal.getHitpoints()), 1e-6);
		assertEquals(enraged.getHitpoints() / 4.0, p4.work(4, enraged.getHitpoints()), 1e-6);
	}

	/** Styles follow the engine's rules for these targets, and Verzik's P1 is planned, with the Dawnbringer it hands out. */
	@Test
	public void stylesFollowTheEngine()
	{
		Fights.Fight cox = Fights.get("chambers of xeric");
		for (String label : new String[]{"Tekton", "Enraged"})
		{
			Fights.Target tekton = target(cox, "Tekton", label);
			assertTrue(tekton.allows(Combat.MELEE));
			assertFalse(tekton.allows(Combat.RANGED));
			assertFalse(tekton.allows(Combat.MAGIC));
		}
		assertTrue(target(cox, "Mystics", "Mystics").allows(Combat.MELEE));
		assertFalse(target(cox, "Vespula", "Portal").allows(Combat.MELEE));
		Fights.Fight toa = Fights.get("tombs of amascut");
		assertTrue("Zebak can be meleed", target(toa, "Zebak", "Zebak").allows(Combat.MELEE));
		assertTrue(target(toa, "Zebak", "Enraged").allows(Combat.MELEE));
		Fights.Group verzik = Fights.get("theatre of blood").getGroups().stream().filter(g -> g.getLabel().equals("Verzik"))
			.findFirst().get();
		assertTrue(verzik.getTargets().stream().anyMatch(t -> t.getMonster().equals("verzik vitur (phase 1)")));
	}

	private static Fights.Target target(Fights.Fight fight, String group, String label)
	{
		return fight.getGroups().stream().filter(g -> g.getLabel().equals(group)).findFirst().get().getTargets().stream()
			.filter(t -> t.getLabel().equals(label)).findFirst().get();
	}
}

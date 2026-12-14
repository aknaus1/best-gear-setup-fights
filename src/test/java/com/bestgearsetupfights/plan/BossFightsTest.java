package com.bestgearsetupfights.plan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.bestgearsetupfights.data.Combat;
import com.bestgearsetupfights.data.Monsters;
import com.bestgearsetupfights.data.Names;
import com.bestgearsetupfights.data.Phase;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.BeforeClass;
import org.junit.Test;

/** The fight catalog: every target is a bundled monster, and only the documented fields are used. */
public class BossFightsTest
{
	private static final Set<String> FIGHT_FIELDS = new HashSet<>(Arrays.asList("phases", "groups", "note", "task", "wilderness"));
	private static final Set<String> PHASE_FIELDS = new HashSet<>(Arrays.asList("target", "label", "share", "count", "phase",
		"styles", "hp", "split", "bar"));
	private static JsonObject fights;
	private static Monsters monsters;

	@BeforeClass
	public static void load() throws Exception
	{
		fights = Names.load("/com/bestgearsetupfights/boss-fights.json");
		monsters = Monsters.get(RuneLiteAPI.GSON);
	}

	private static void checkPhases(String key, JsonArray phases)
	{
		assertNotNull(key + " has no phases", phases);
		assertTrue(key + " needs at least two phases", phases.size() >= 2);
		for (JsonElement element : phases)
		{
			JsonObject phase = element.getAsJsonObject();
			assertTrue(key + " phase has an unknown field: " + phase, PHASE_FIELDS.containsAll(phase.keySet()));
			String target = phase.get("target").getAsString();
			assertNotNull(key + ": no bundled monster " + target, monsters.monster(target));
			if (phase.has("phase"))
			{
				Phase.valueOf(phase.get("phase").getAsString());
			}
			if (phase.has("share"))
			{
				double share = Fights.fraction(phase.get("share"));
				assertTrue(key + " share out of (0, 1]: " + phase, share > 0 && share <= 1);
			}
			if (phase.has("count"))
			{
				assertTrue(key + " count below 1: " + phase, phase.get("count").getAsInt() >= 1);
			}
			if (phase.has("hp") && phase.get("hp").isJsonPrimitive())
			{
				assertTrue(key + " hp not positive: " + phase, phase.get("hp").getAsDouble() > 0);
			}
			else if (phase.has("hp"))
			{
				JsonObject hp = phase.getAsJsonObject("hp");
				assertTrue(key + " hp formula has an unknown field: " + hp,
					new HashSet<>(Arrays.asList("base", "per", "from", "cap")).containsAll(hp.keySet()));
				double base = hp.get("base").getAsDouble();
				assertTrue(key + " hp base not positive", base > 0);
				assertTrue(key + " hp per below 0", !hp.has("per") || hp.get("per").getAsDouble() >= 0);
				assertTrue(key + " hp from below 1", !hp.has("from") || hp.get("from").getAsDouble() >= 1);
				assertTrue(key + " hp cap below base", !hp.has("cap") || hp.get("cap").getAsDouble() >= base);
			}
			if (phase.has("split"))
			{
				assertTrue(key + " split isn't a boolean", phase.get("split").getAsJsonPrimitive().isBoolean());
			}
			if (phase.has("styles"))
			{
				for (JsonElement style : phase.getAsJsonArray("styles"))
				{
					Combat.valueOf(style.getAsString().toUpperCase(Locale.ROOT));
				}
			}
		}
	}

	/** A party splits a target's work, not what one special attack can deal to it. */
	@Test
	public void aSpecialCanDealAWholeSplitTarget()
	{
		Fights.Target split = new Fights.Target("Split", "zulrah", 1, null, java.util.Collections.emptySet(), null, null, true, 2, null, java.util.Set.of());
		assertEquals(100, split.work(4, 400), 1e-9);
		assertEquals("half the bar per fight of it, all of it the special's", 200, split.cap(4, 400), 1e-9);
		Fights.Target shared = new Fights.Target("Shared", "zulrah", 1, null, java.util.Collections.emptySet(), null, null, false, 2, null, java.util.Set.of());
		assertEquals(400, shared.work(4, 400), 1e-9);
		assertEquals(200, shared.cap(4, 400), 1e-9);
	}

	@Test
	public void everyTargetResolvesAndEveryFieldIsKnown()
	{
		for (Map.Entry<String, JsonElement> fight : fights.entrySet())
		{
			String key = fight.getKey();
			if (key.startsWith("_"))
			{
				continue;
			}
			assertEquals("Fight keys are lower-case: " + key, key.toLowerCase(Locale.ROOT), key);
			JsonObject body = fight.getValue().getAsJsonObject();
			assertTrue(key + " has an unknown field", FIGHT_FIELDS.containsAll(body.keySet()));
			assertTrue(key + " has both phases and groups", !body.has("phases") || !body.has("groups"));
			for (String flag : new String[]{"task", "wilderness"})
			{
				assertTrue(key + " " + flag + " isn't true", !body.has(flag) || body.get(flag).getAsBoolean());
			}
			if (body.has("groups"))
			{
				body.getAsJsonArray("groups").forEach(group -> checkPhases(key, group.getAsJsonObject().getAsJsonArray("phases")));
			}
			else
			{
				checkPhases(key, body.getAsJsonArray("phases"));
			}
		}
	}

	@Test
	public void taskOnlyAndWildernessBossesAreFlagged()
	{
		for (String key : new String[]{"alchemical hydra", "araxxor", "abyssal sire"})
		{
			assertTrue(key, Fights.get(key).isTask());
		}
		for (String key : new String[]{"vet'ion", "calvar'ion"})
		{
			assertTrue(key, Fights.get(key).isWilderness());
		}
		assertTrue(!Fights.get("zulrah").isTask() && !Fights.get("zulrah").isWilderness());
	}

	/** The catalog as the planner reads it: every target leads back to its fight, with its phases in order. */
	@Test
	public void plannerReadsEveryFight()
	{
		int count = 0;
		for (Map.Entry<String, JsonElement> entry : fights.entrySet())
		{
			if (entry.getKey().startsWith("_"))
			{
				continue;
			}
			count++;
			Fights.Fight fight = Fights.get(entry.getKey());
			assertEquals(1, fight.getGroups().size());
			JsonArray rows = entry.getValue().getAsJsonObject().getAsJsonArray("phases");
			List<Fights.Target> targets = fight.getGroups().get(0).getTargets();
			assertEquals(fight.getKey(), rows.size(), targets.size());
			for (int i = 0; i < rows.size(); i++)
			{
				JsonObject row = rows.get(i).getAsJsonObject();
				Fights.Target target = targets.get(i);
				assertEquals(row.get("target").getAsString(), target.getMonster());
				assertEquals(target.getMonster(), fight, Fights.of(target.getMonster()));
				assertTrue(target.getMonster() + " has no work", target.getWork() > 0);
				assertEquals(target.getMonster(), row.has("styles") ? row.getAsJsonArray("styles").size() : 0,
					target.getStyles().size());
			}
		}
		assertEquals(count, Fights.all().size());
		assertEquals(13, count);
		assertNull(Fights.of("abyssal demon"));
		assertEquals("Zulrah", Fights.get("zulrah").getName());
	}

	/** Forms sharing a health bar share the fight's bar, several targets get none, and a separate target has its own. */
	@Test
	public void healthBarsFollowShareAndCount()
	{
		Fights.get("zulrah").getGroups().get(0).getTargets().forEach(target ->
		{
			assertEquals(target.getLabel(), "zulrah", target.getBar());
			assertTrue(target.isShared());
		});
		List<Fights.Target> vetion = Fights.get("vet'ion").getGroups().get(0).getTargets();
		assertNull(vetion.get(1).getBar());
		assertEquals(2, vetion.get(1).getCount(), 0);
		assertNotNull(vetion.get(0).getBar());
		assertTrue("he is reborn undrained", !vetion.get(0).getBar().equals(vetion.get(2).getBar()));
		assertTrue(!vetion.get(0).isShared());
		assertTrue(!Fights.get("alchemical hydra").getGroups().get(0).getTargets().get(0).getBar()
			.equals(Fights.get("zulrah").getGroups().get(0).getTargets().get(0).getBar()));
	}

	/** Raids list one group per boss, each planned around its own base setup. */
	@Test
	public void groupsAreReadInOrder()
	{
		JsonObject json = new JsonParser().parse("{\"raid\": {\"groups\": ["
			+ "{\"label\": \"First\", \"phases\": [{\"target\": \"a\"}, {\"target\": \"b\", \"share\": \"1/2\"}]},"
			+ "{\"label\": \"Second\", \"phases\": [{\"target\": \"c\", \"styles\": [\"magic\"]}]}]}}").getAsJsonObject();
		Fights.Fight raid = Fights.parse(json).get("raid");
		assertEquals(2, raid.getGroups().size());
		assertEquals("First", raid.getGroups().get(0).getLabel());
		assertEquals(Arrays.asList("a", "b"), Arrays.asList(raid.getGroups().get(0).getTargets().get(0).getMonster(),
			raid.getGroups().get(0).getTargets().get(1).getMonster()));
		assertEquals(0.5, raid.getGroups().get(0).getTargets().get(1).getWork(), 1e-9);
		assertTrue(raid.getGroups().get(1).getTargets().get(0).allows(Combat.MAGIC));
		assertTrue(!raid.getGroups().get(1).getTargets().get(0).allows(Combat.MELEE));
	}
}

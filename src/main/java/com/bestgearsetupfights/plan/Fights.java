package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.data.*;
import com.google.gson.*;
import java.util.*;
import lombok.Value;

/**
 * The fights in boss-fights.json. A fight is a list of groups, each planned around one base setup (a boss's
 * phases or targets); a boss fight has one group, a raid one per boss or room.
 */
public final class Fights
{
	private Fights()
	{
	}

	@Value
	public static class Fight
	{
		/** The catalog key: the lower-case boss name. */
		String key;
		String name;
		/** A short fact shown with the fight, or null. */
		String note;
		List<Group> groups;

		/** Whether the fight's work depends on the party size. */
		public boolean isPartySized()
		{
			return groups.stream().flatMap(group -> group.targets.stream())
				.anyMatch(target -> target.split || target.hp != null && target.hp[1] > 0);
		}
	}

	@Value
	public static class Group
	{
		String label;
		List<Target> targets;
	}

	/** One phase or target of a fight; work = count × share, the times its hitpoints (or hp) are dealt per kill. */
	@Value
	public static class Target
	{
		String label;
		/** The bundled monster's name. */
		String monster;
		double work;
		/** The boss state applied to the monster. */
		Phase phase;
		/** Combat classes that may attack it; empty for any. */
		Set<Combat> styles;
		/**
		 * Its health bar: targets with the same one are one NPC, so drains carry over. The catalog's, else the fight
		 * for a share below 1, null for several targets (count above 1), which no drain is planned for, else its own.
		 */
		String bar;
		/** Damage per count in place of the target's hitpoints: base, per player, from, cap; null for its hitpoints. */
		double[] hp;
		/** The party shares the work. */
		boolean split;
		/** Times the target is fought per kill. */
		double count;

		/** Your damage to deal to it per kill, for this party size. */
		public double work(int party, double hitpoints)
		{
			int players = Math.max(1, party);
			double each = hp == null ? hitpoints : Math.min(hp[3], hp[0] + hp[1] * Math.max(0, players - hp[2]));
			return work * each / (split ? players : 1);
		}

		/** A share below 1: its health bar is shared with other phases, so pre-fight drains carry over. */
		public boolean isShared()
		{
			return work < count;
		}

		public boolean allows(Combat style)
		{
			return styles.isEmpty() || styles.contains(style);
		}
	}

	/** Read on first use. */
	private static final class Catalog
	{
		static final Map<String, Fight> FIGHTS = parse(Names.load("/com/bestgearsetupfights/boss-fights.json"));
		static final Map<String, Fight> BY_MONSTER = new HashMap<>();

		static
		{
			for (Fight fight : FIGHTS.values())
			{
				fight.groups.forEach(group -> group.targets.forEach(target ->
				{
					Fight other = BY_MONSTER.put(target.monster, fight);
					if (other != null && other != fight)
					{
						throw new IllegalStateException(target.monster + " is in both " + other.key + " and " + fight.key);
					}
				}));
			}
		}
	}

	/** Every fight, in catalog order. */
	public static Collection<Fight> all()
	{
		return Catalog.FIGHTS.values();
	}

	/** The fight with this key, or null. */
	public static Fight get(String key)
	{
		return key == null ? null : Catalog.FIGHTS.get(key.toLowerCase(Locale.ROOT));
	}

	/** The fight with this monster as a target, or null. */
	public static Fight of(String monster)
	{
		return monster == null ? null : Catalog.BY_MONSTER.get(monster.toLowerCase(Locale.ROOT));
	}

	static Map<String, Fight> parse(JsonObject json)
	{
		Map<String, Fight> fights = new LinkedHashMap<>();
		for (Map.Entry<String, JsonElement> entry : json.entrySet())
		{
			String key = entry.getKey();
			if (key.startsWith("_"))
			{
				continue;
			}
			JsonObject body = entry.getValue().getAsJsonObject();
			String name = Game.titleCase(key);
			List<Group> groups = new ArrayList<>();
			if (body.has("groups"))
			{
				for (JsonElement group : body.getAsJsonArray("groups"))
				{
					JsonObject row = group.getAsJsonObject();
					groups.add(new Group(row.get("label").getAsString(), targets(key, row.getAsJsonArray("phases"))));
				}
			}
			else
			{
				groups.add(new Group(name, targets(key, body.getAsJsonArray("phases"))));
			}
			fights.put(key, new Fight(key, name, body.has("note") ? body.get("note").getAsString() : null,
				Collections.unmodifiableList(groups)));
		}
		return fights;
	}

	private static List<Target> targets(String fight, JsonArray rows)
	{
		List<Target> targets = new ArrayList<>();
		for (JsonElement element : rows)
		{
			JsonObject row = element.getAsJsonObject();
			String monster = row.get("target").getAsString();
			Set<Combat> styles = EnumSet.noneOf(Combat.class);
			if (row.has("styles"))
			{
				row.getAsJsonArray("styles").forEach(style -> styles.add(Combat.valueOf(style.getAsString().toUpperCase(Locale.ROOT))));
			}
			double share = fraction(row.get("share"));
			double count = fraction(row.get("count"));
			targets.add(new Target(row.has("label") ? row.get("label").getAsString() : Game.titleCase(monster), monster,
				count * share, row.has("phase") ? Phase.valueOf(row.get("phase").getAsString()) : Phase.STANDARD, styles,
				row.has("bar") ? row.get("bar").getAsString() : share < 1 ? fight : count > 1 ? null : monster + targets.size(),
				hp(row.get("hp")), row.has("split") && row.get("split").getAsBoolean(), count));
		}
		return Collections.unmodifiableList(targets);
	}

	/** A number, or a team formula {base, per, from, cap}; null when absent. */
	private static double[] hp(JsonElement value)
	{
		if (value == null || value.isJsonPrimitive())
		{
			return value == null ? null : new double[]{value.getAsDouble(), 0, 1, Double.POSITIVE_INFINITY};
		}
		JsonObject formula = value.getAsJsonObject();
		return new double[]{formula.get("base").getAsDouble(), formula.has("per") ? formula.get("per").getAsDouble() : 0,
			formula.has("from") ? formula.get("from").getAsDouble() : 1,
			formula.has("cap") ? formula.get("cap").getAsDouble() : Double.POSITIVE_INFINITY};
	}

	/** A number or "a/b"; 1 when absent. */
	static double fraction(JsonElement value)
	{
		if (value == null)
		{
			return 1;
		}
		String[] parts = value.getAsString().split("/");
		return Double.parseDouble(parts[0]) / (parts.length > 1 ? Double.parseDouble(parts[1]) : 1);
	}
}

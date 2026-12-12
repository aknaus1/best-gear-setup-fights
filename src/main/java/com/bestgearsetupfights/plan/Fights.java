package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.EngineAccess;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.data.*;
import com.google.gson.*;
import java.util.*;
import lombok.AllArgsConstructor;
import lombok.Value;

/**
 * The fights in boss-fights.json. A fight is a list of groups, each planned around one base setup (a boss's
 * phases or targets); a boss fight has one group, a raid (raids.json) one per boss or room.
 */
public final class Fights
{
	private Fights()
	{
	}

	@Value
	@AllArgsConstructor
	public static class Fight
	{
		/** The catalog key: the lower-case boss name. */
		String key;
		String name;
		/** A short fact shown with the fight, or null. */
		String note;
		List<Group> groups;
		/** The raid scaling its targets get (cox, toa, tob or tfa); null for a boss fight. */
		String raid;
		/** Fought only on a Slayer task, so the slayer helmet always counts. */
		boolean task;
		/** In the Wilderness, where the Wilderness items risked setting applies. */
		boolean wilderness;
		/** How a raid's rooms may be laid out. */
		Layout layout;

		public Fight(String key, String name, String note, List<Group> groups)
		{
			this(key, name, note, groups, null);
		}

		public Fight(String key, String name, String note, List<Group> groups, String raid)
		{
			this(key, name, note, groups, raid, false, false);
		}

		public Fight(String key, String name, String note, List<Group> groups, String raid, boolean task, boolean wilderness)
		{
			this(key, name, note, groups, raid, task, wilderness, Layout.NONE);
		}

		/** The bundled monster fought last, which a raid is pictured by. */
		public String boss()
		{
			List<Target> last = groups.get(groups.size() - 1).getTargets();
			return last.get(last.size() - 1).getMonster();
		}

		/** Whether the fight's work depends on the party size. */
		public boolean isPartySized()
		{
			return raid != null || groups.stream().flatMap(group -> group.targets.stream())
				.anyMatch(target -> target.split || target.hp != null && target.hp[1] > 0 || target.counts != null);
		}

		public boolean isRaid()
		{
			return raid != null;
		}
	}

	@Value
	@AllArgsConstructor
	public static class Group
	{
		String label;
		List<Target> targets;
		/** The item whose icon stands for the room on a raid's Layout page, or 0. */
		int icon;

		public Group(String label, List<Target> targets)
		{
			this(label, targets, 0);
		}
	}

	/** One phase or target of a fight; work = count × share, the times its hitpoints (or hp) are dealt per kill. */
	@Value
	@AllArgsConstructor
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
		/** Times the target is fought per kill, solo. */
		double count;
		/** The count as a team formula like hp's, or null for a fixed count. */
		double[] counts;

		public Target(String label, String monster, double work, Phase phase, Set<Combat> styles, String bar, double[] hp,
			boolean split, double count)
		{
			this(label, monster, work, phase, styles, bar, hp, split, count, null);
		}

		/** Times the target is fought per kill, for this party size. */
		public double count(int party)
		{
			return counts == null ? count : team(counts, Math.max(1, party));
		}

		/** Your damage to deal to it per kill, for this party size. */
		public double work(int party, double hitpoints)
		{
			int players = Math.max(1, party);
			double each = hp == null ? hitpoints : team(hp, players);
			return work / count * count(players) * each / (split ? players : 1);
		}

		/** The most one special attack can deal to it per fight of it: its whole share, though a party splits it. */
		public double cap(int party, double hitpoints)
		{
			return work(party, hitpoints) / count(party) * (split ? Math.max(1, party) : 1);
		}

		/** A share below 1: its health bar is shared with other phases, so pre-fight drains carry over. */
		public boolean isShared()
		{
			return work < count;
		}

		/** Whether excluding melee leaves an alternative attack class. */
		public boolean canPreventMelee()
		{
			return allows(Combat.MELEE) && (allows(Combat.RANGED) || allows(Combat.MAGIC));
		}

		/** Apply the player's restriction without changing the catalog or enabling a forbidden style. */
		public Target withoutMelee()
		{
			if (!canPreventMelee())
			{
				return this;
			}
			Set<Combat> allowed = EnumSet.of(Combat.RANGED, Combat.MAGIC);
			allowed.removeIf(style -> !allows(style));
			return new Target(label, monster, work, phase, Collections.unmodifiableSet(allowed), bar, hp, split, count, counts);
		}

		public boolean allows(Combat style)
		{
			return styles.isEmpty() || styles.contains(style);
		}

		public boolean allows(Style.Type type)
		{
			return allows(EngineAccess.classOf(type));
		}
	}

	/** min(cap, base + per × n), n = max(0, party − from), divided by step and rounded down when there is one. */
	static double team(double[] formula, int party)
	{
		double n = Math.max(0, party - formula[2]);
		return Math.min(formula[3], formula[0] + formula[1] * (formula.length > 4 && formula[4] > 0 ? Math.floor(n / formula[4]) : n));
	}

	/** Read on first use. */
	private static final class Catalog
	{
		static final Map<String, Fight> FIGHTS = parse(Names.load("/com/bestgearsetupfights/boss-fights.json"));
		static final Map<String, Fight> RAIDS = parse(Names.load("/com/bestgearsetupfights/raids.json"));
		static final Map<String, Fight> BY_MONSTER = new HashMap<>();
		/** By a target's name without its variant in brackets, for the names only one fight has. */
		static final Map<String, Fight> BY_BASE = new HashMap<>();

		static
		{
			List<Fight> every = new ArrayList<>(FIGHTS.values());
			every.addAll(RAIDS.values());
			for (Fight fight : every)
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
			Set<String> shared = new HashSet<>();
			BY_MONSTER.forEach((monster, fight) ->
			{
				Fight other = BY_BASE.put(base(monster), fight);
				if (other != null && other != fight)
				{
					shared.add(base(monster));
				}
			});
			BY_BASE.keySet().removeAll(shared);
		}
	}

	/** Every boss fight, in catalog order. */
	public static Collection<Fight> all()
	{
		return Catalog.FIGHTS.values();
	}

	/** Every raid, in catalog order. */
	public static Collection<Fight> raids()
	{
		return Catalog.RAIDS.values();
	}

	/** The boss fight or raid with this key, or null. */
	public static Fight get(String key)
	{
		String k = key == null ? null : key.toLowerCase(Locale.ROOT);
		return k == null ? null : Catalog.FIGHTS.getOrDefault(k, Catalog.RAIDS.get(k));
	}

	/** The fight with this monster as a target, or null. */
	public static Fight of(String monster)
	{
		return monster == null ? null : Catalog.BY_MONSTER.get(monster.toLowerCase(Locale.ROOT));
	}

	/**
	 * The fight a target searched in Best Gear Setup names, or null: the raid of that name, else the boss fight with
	 * that monster, else the one boss fight with a monster of that name in another variant (so a variant the fight
	 * doesn't list still finds it). A raid's own monsters name none.
	 */
	public static Fight forTarget(String name)
	{
		if (name == null)
		{
			return null;
		}
		String key = name.toLowerCase(Locale.ROOT);
		Fight fight = Catalog.RAIDS.get(key);
		if (fight == null)
		{
			fight = Catalog.BY_MONSTER.getOrDefault(key, Catalog.BY_BASE.get(base(key)));
			fight = fight == null || fight.isRaid() ? null : fight;
		}
		return fight;
	}

	private static String base(String monster)
	{
		int variant = monster.indexOf(" (");
		return variant < 0 ? monster : monster.substring(0, variant);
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
					String label = row.get("label").getAsString();
					groups.add(new Group(label, targets(key + ": " + label, row.getAsJsonArray("phases")),
						row.has("icon") ? row.get("icon").getAsInt() : 0));
				}
			}
			else
			{
				groups.add(new Group(name, targets(key, body.getAsJsonArray("phases"))));
			}
			fights.put(key, new Fight(key, name, body.has("note") ? body.get("note").getAsString() : null,
				Collections.unmodifiableList(groups), body.has("raid") ? body.get("raid").getAsString() : null,
				body.has("task") && body.get("task").getAsBoolean(), body.has("wilderness") && body.get("wilderness").getAsBoolean(),
				Layout.parse(key, body.has("layout") ? body.getAsJsonObject("layout") : null, groups)));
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
			double[] counts = row.has("count") && row.get("count").isJsonObject() ? hp(row.get("count")) : null;
			double count = counts != null ? team(counts, 1) : fraction(row.get("count"));
			targets.add(new Target(row.has("label") ? row.get("label").getAsString() : Game.titleCase(monster), monster,
				count * share, row.has("phase") ? Phase.valueOf(row.get("phase").getAsString()) : Phase.STANDARD, styles,
				row.has("bar") ? row.get("bar").getAsString() : share < 1 ? fight : count > 1 ? null : monster + targets.size(),
				hp(row.get("hp")), row.has("split") && row.get("split").getAsBoolean(), count, counts));
		}
		return Collections.unmodifiableList(targets);
	}

	/** A number, or a team formula {base, per, from, cap, step}; null when absent. */
	private static double[] hp(JsonElement value)
	{
		if (value == null || value.isJsonPrimitive())
		{
			return value == null ? null : new double[]{value.getAsDouble(), 0, 1, Double.POSITIVE_INFINITY};
		}
		JsonObject formula = value.getAsJsonObject();
		return new double[]{formula.get("base").getAsDouble(), formula.has("per") ? formula.get("per").getAsDouble() : 0,
			formula.has("from") ? formula.get("from").getAsDouble() : 1,
			formula.has("cap") ? formula.get("cap").getAsDouble() : Double.POSITIVE_INFINITY,
			formula.has("step") ? formula.get("step").getAsDouble() : 0};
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

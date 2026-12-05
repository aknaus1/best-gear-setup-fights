package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.data.Combat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.Value;

/**
 * The player's choices for one fight: the boss's Max switches, and each target's style and Max switches. Stored for
 * every fight in one setting, e.g. {@code zulrah:,ranged,magic2,1;kalphite queen:2}: the fight key, then the boss's
 * Max switches and one token per target (a style name, a Max switches number, both or neither for the defaults).
 * A raid numbers its targets across its groups and adds {@code |} and one token per group: {@code x} when it is
 * left out, then its Max switches, e.g. {@code theatre of blood:,,melee|,x,2}.
 */
@Value
public class FightChoices
{
	public static final FightChoices NONE = new FightChoices(null, Collections.emptyMap(), Collections.emptyMap(),
		Collections.emptyMap(), Collections.emptySet());
	private static final Pattern TOKEN = Pattern.compile("([a-z]*)(\\d*)");

	/** The boss's Max switches, or null for the default. */
	Integer boss;
	/** Picked styles by target index; absent for Auto. */
	Map<Integer, Combat> styles;
	/** Max switches by target index; absent for the boss's. */
	Map<Integer, Integer> maxSwitches;
	/** A raid's Max switches by group index; absent for the raid's. */
	Map<Integer, Integer> groupMax;
	/** The raid's groups left out of the plan. */
	Set<Integer> excluded;

	public FightChoices withBoss(Integer max)
	{
		return new FightChoices(max, styles, maxSwitches, groupMax, excluded);
	}

	public FightChoices withStyle(int target, Combat style)
	{
		return new FightChoices(boss, put(styles, target, style), maxSwitches, groupMax, excluded);
	}

	public FightChoices withMaxSwitches(int target, Integer max)
	{
		return new FightChoices(boss, styles, put(maxSwitches, target, max), groupMax, excluded);
	}

	public FightChoices withGroupMax(int group, Integer max)
	{
		return new FightChoices(boss, styles, maxSwitches, put(groupMax, group, max), excluded);
	}

	public FightChoices withIncluded(int group, boolean included)
	{
		Set<Integer> out = new TreeSet<>(excluded);
		if (included)
		{
			out.remove(group);
		}
		else
		{
			out.add(group);
		}
		return new FightChoices(boss, styles, maxSwitches, groupMax, Collections.unmodifiableSet(out));
	}

	private static <V> Map<Integer, V> put(Map<Integer, V> map, int key, V value)
	{
		Map<Integer, V> next = new TreeMap<>(map);
		if (value == null)
		{
			next.remove(key);
		}
		else
		{
			next.put(key, value);
		}
		return Collections.unmodifiableMap(next);
	}

	/** Every fight's choices from the setting; unreadable parts are skipped. */
	public static Map<String, FightChoices> parse(String text)
	{
		Map<String, FightChoices> all = new LinkedHashMap<>();
		for (String entry : text == null ? new String[0] : text.split(";"))
		{
			int colon = entry.indexOf(':');
			if (colon <= 0)
			{
				continue;
			}
			String[] parts = entry.substring(colon + 1).split("\\|", -1);
			String[] tokens = parts[0].split(",", -1);
			FightChoices choices = NONE.withBoss(number(tokens[0]));
			String[] groups = parts.length > 1 ? parts[1].split(",", -1) : new String[0];
			for (int g = 0; g < groups.length; g++)
			{
				String token = groups[g].trim().toLowerCase(Locale.ROOT);
				boolean out = token.startsWith("x");
				choices = choices.withIncluded(g, !out).withGroupMax(g, number(out ? token.substring(1) : token));
			}
			for (int i = 1; i < tokens.length; i++)
			{
				Matcher m = TOKEN.matcher(tokens[i].trim().toLowerCase(Locale.ROOT));
				if (m.matches())
				{
					choices = choices.withStyle(i - 1, style(m.group(1))).withMaxSwitches(i - 1, number(m.group(2)));
				}
			}
			if (!choices.equals(NONE))
			{
				all.put(entry.substring(0, colon).trim(), choices);
			}
		}
		return all;
	}

	public static String format(Map<String, FightChoices> all)
	{
		StringJoiner out = new StringJoiner(";");
		all.forEach((fight, choices) ->
		{
			if (choices.equals(NONE))
			{
				return;
			}
			int targets = Math.max(choices.styles.keySet().stream().max(Integer::compare).orElse(-1),
				choices.maxSwitches.keySet().stream().max(Integer::compare).orElse(-1)) + 1;
			StringBuilder entry = new StringBuilder(fight).append(':').append(choices.boss == null ? "" : choices.boss);
			for (int i = 0; i < targets; i++)
			{
				Combat style = choices.styles.get(i);
				Integer max = choices.maxSwitches.get(i);
				entry.append(',').append(style == null ? "" : style.name().toLowerCase(Locale.ROOT)).append(max == null ? "" : max);
			}
			int groups = Math.max(choices.groupMax.keySet().stream().max(Integer::compare).orElse(-1),
				choices.excluded.stream().max(Integer::compare).orElse(-1)) + 1;
			for (int g = 0; g < groups; g++)
			{
				Integer max = choices.groupMax.get(g);
				entry.append(g == 0 ? '|' : ',').append(choices.excluded.contains(g) ? "x" : "").append(max == null ? "" : max);
			}
			out.add(entry);
		});
		return out.toString();
	}

	private static Integer number(String text)
	{
		try
		{
			return text.trim().isEmpty() ? null : Integer.valueOf(text.trim());
		}
		catch (NumberFormatException e)
		{
			return null;
		}
	}

	private static Combat style(String name)
	{
		for (Combat c : Combat.values())
		{
			if (c.name().equalsIgnoreCase(name))
			{
				return c;
			}
		}
		return null;
	}
}

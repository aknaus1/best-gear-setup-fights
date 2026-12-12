package com.bestgearsetupfights.plan;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.*;
import lombok.Value;

/**
 * How a raid's rooms may be laid out, from its {@code layout} in raids.json: {@code order} lets its rooms be
 * rearranged, {@code remove} left out and put back, {@code fixed} names the rooms that keep their place,
 * {@code together} lists rooms that move as one (a path's puzzle and boss), and {@code pick} lists rooms of which one
 * is fought. Rooms are group indices; an order names every group once.
 */
@Value
public class Layout
{
	public static final Layout NONE = new Layout(false, false, Collections.emptySet(), Collections.emptyList(),
		Collections.emptyList());

	boolean ordered;
	boolean removable;
	Set<Integer> fixed;
	List<List<Integer>> together;
	List<List<Integer>> picks;

	/** Whether the layout leaves anything to choose. */
	public boolean isEditable()
	{
		return ordered || removable || !picks.isEmpty();
	}

	/** The rooms that move with this one, itself included, in catalog order. */
	public List<Integer> unit(int group)
	{
		return within(together, group, Collections.singletonList(group));
	}

	/** The rooms this one is picked from, or null when it is always fought. */
	public List<Integer> pick(int group)
	{
		return within(picks, group, null);
	}

	private static List<Integer> within(List<List<Integer>> lists, int group, List<Integer> none)
	{
		return lists.stream().filter(list -> list.contains(group)).findFirst().orElse(none);
	}

	/**
	 * Every group once: the fixed in their catalog places and the others in the stored order, those it lacks last,
	 * each beside the rooms it moves with.
	 */
	public List<Integer> order(List<Integer> stored, int size)
	{
		List<Integer> moving = new ArrayList<>();
		List<Integer> wanted = new ArrayList<>(ordered ? stored : Collections.emptyList());
		for (int g = 0; g < size; g++)
		{
			wanted.add(g);
		}
		for (int g : wanted)
		{
			if (g >= 0 && g < size && !fixed.contains(g))
			{
				unit(g).stream().filter(member -> !moving.contains(member)).forEach(moving::add);
			}
		}
		Iterator<Integer> next = moving.iterator();
		List<Integer> order = new ArrayList<>();
		for (int g = 0; g < size; g++)
		{
			order.add(fixed.contains(g) ? g : next.next());
		}
		return order;
	}

	/**
	 * The order with a room, and those it moves with, moved to before another; after every other room that may move
	 * when that one keeps its place or is no room. The same order when the room doesn't move.
	 */
	public List<Integer> before(List<Integer> order, int group, int target)
	{
		List<List<Integer>> units = units(order);
		List<Integer> unit = unit(group);
		if (!ordered || unit.equals(unit(target)) || !units.remove(unit))
		{
			return order;
		}
		int at = units.indexOf(unit(target));
		units.add(at < 0 ? units.size() : at, unit);
		return flat(units, order.size());
	}

	/** Zero-based position among included rooms or paths. A shared path counts once even with its puzzle skipped. */
	public int place(List<Integer> order, int group, Set<Integer> excluded)
	{
		List<List<Integer>> met = new ArrayList<>();
		for (int room : order)
		{
			List<Integer> path = unit(room);
			if (!excluded.contains(room) && !met.contains(path))
			{
				met.add(path);
			}
		}
		return met.indexOf(unit(group));
	}

	/** The rooms that may move, in order, those that move together as one. */
	private List<List<Integer>> units(List<Integer> order)
	{
		List<List<Integer>> units = new ArrayList<>();
		for (int g : order)
		{
			if (!fixed.contains(g) && !units.contains(unit(g)))
			{
				units.add(unit(g));
			}
		}
		return units;
	}

	private List<Integer> flat(List<List<Integer>> units, int size)
	{
		List<Integer> stored = new ArrayList<>();
		units.forEach(stored::addAll);
		return order(stored, size);
	}

	/** The rooms left out, with one room in of each the raid has a choice of: the first not left out, else its first. */
	public Set<Integer> excluded(Set<Integer> stored)
	{
		Set<Integer> out = new TreeSet<>(stored);
		for (List<Integer> pick : picks)
		{
			int in = pick.stream().filter(g -> !stored.contains(g)).findFirst().orElse(pick.get(0));
			out.addAll(pick);
			out.remove(in);
		}
		return Collections.unmodifiableSet(out);
	}

	/** A raid's layout from raids.json, its rooms named by their groups' labels. */
	static Layout parse(String raid, JsonObject json, List<Fights.Group> groups)
	{
		if (json == null)
		{
			return NONE;
		}
		List<String> labels = new ArrayList<>();
		groups.forEach(group -> labels.add(group.getLabel()));
		Layout layout = new Layout(flag(json, "order"), flag(json, "remove"),
			json.has("fixed") ? new TreeSet<>(rooms(raid, json.getAsJsonArray("fixed"), labels)) : Collections.emptySet(),
			lists(raid, json, "together", labels), lists(raid, json, "pick", labels));
		Set<Integer> listed = new HashSet<>();
		for (List<List<Integer>> lists : Arrays.asList(layout.together, layout.picks))
		{
			for (List<Integer> list : lists)
			{
				for (int g : list)
				{
					if (!listed.add(g) || layout.fixed.contains(g))
					{
						throw new IllegalStateException(raid + ": " + labels.get(g) + " is in its layout twice");
					}
				}
			}
		}
		return layout;
	}

	private static boolean flag(JsonObject json, String name)
	{
		return json.has(name) && json.get(name).getAsBoolean();
	}

	private static List<List<Integer>> lists(String raid, JsonObject json, String name, List<String> labels)
	{
		List<List<Integer>> lists = new ArrayList<>();
		if (json.has(name))
		{
			json.getAsJsonArray(name).forEach(list -> lists.add(rooms(raid, list.getAsJsonArray(), labels)));
		}
		return Collections.unmodifiableList(lists);
	}

	/** The named rooms, in catalog order. */
	private static List<Integer> rooms(String raid, JsonArray names, List<String> labels)
	{
		Set<Integer> rooms = new TreeSet<>();
		for (JsonElement name : names)
		{
			int g = labels.indexOf(name.getAsString());
			if (g < 0)
			{
				throw new IllegalStateException(raid + " has no room " + name.getAsString());
			}
			rooms.add(g);
		}
		return Collections.unmodifiableList(new ArrayList<>(rooms));
	}
}

package com.bestgearsetupfights.account;

import com.bestgearsetupfights.FightsConfig;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemVariationMapping;

/**
 * The items this account holds in the bank, inventory, worn equipment and looting bag, by canonical id, saved per
 * RuneScape profile so the bank is remembered once opened. Only what the engine reads is kept, as owned or not: the
 * catalogue's gear and the boosting potions (it reads stacks only for an Ammo quantity, which plans don't set), so
 * food, coins and loot change nothing. A deposit or equip arrives as one container event per side, so the combined
 * totals plans read are published only once they agree on two consecutive game ticks.
 */
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class OwnedItems
{
	/** Containers read, with the profile keys they are saved under. */
	private static final Map<Integer, String> KEYS = Map.of(InventoryID.BANK, "ownedBank", InventoryID.INV,
		"ownedInventory", InventoryID.WORN, "ownedWorn", InventoryID.LOOTING_BAG, "ownedLootingBag");

	private final ConfigManager configManager;
	private final ItemManager itemManager;

	/** Owned ids with their reviewed equivalent charge states, and the stacks held per canonical id. */
	@Value
	public static class Snapshot
	{
		public static final Snapshot EMPTY = new Snapshot(Collections.emptySet(), Collections.emptyMap());
		Set<Integer> ids;
		Map<Integer, Long> quantities;

		public static Snapshot of(Map<Integer, Long> quantities)
		{
			return new Snapshot(expand(quantities.keySet()), Collections.unmodifiableMap(new HashMap<>(quantities)));
		}
	}

	/** Each container's stacks, by container id. Client thread. */
	private final Map<Integer, Map<Integer, Long>> containers = new HashMap<>();
	private volatile Snapshot owned = Snapshot.EMPTY;
	private volatile Snapshot carried = Snapshot.EMPTY;
	/** Totals seen on the previous tick; published when the next tick sees them again. Client thread. */
	private Map<Integer, Long> pendingOwned;
	private Map<Integer, Long> pendingCarried;
	/** Something moved since the totals were combined, and whether they are still unpublished. */
	private boolean moved;
	private boolean unsettled;
	/** Set once loaded: publishing reads the ownership rules, which load with the bundled data off this thread. */
	private volatile boolean ready;
	/** Whether the profile's bank was ever read or saved. */
	private volatile boolean bankKnown;
	/** The ids a search asks about, once the catalogue has loaded, and each held id's verdict. */
	private volatile Set<Integer> readable;
	private volatile Map<Integer, Set<Integer>> verdicts = new ConcurrentHashMap<>();

	/** The catalogue's gear with its variants, and the boosting potions: what a search asks whether is owned. */
	public static Set<Integer> readable(Game game)
	{
		Set<Integer> ids = new HashSet<>();
		for (Gear item : game.allItems())
		{
			ids.add(item.getId());
			ids.addAll(item.getVariants());
		}
		for (String skill : new String[]{"attack", "strength", "defence", "ranged", "magic"})
		{
			game.getPotions(skill).forEach(p -> ids.add(p.getId()));
		}
		return ids;
	}

	/** Any thread, once the ownership rules have loaded: from now on only these ids and their equivalents are kept. */
	public void catalogue(Set<Integer> ids)
	{
		verdicts = new ConcurrentHashMap<>();
		readable = Collections.unmodifiableSet(new HashSet<>(ids));
	}

	/**
	 * Any thread: the ids a search asks about that the held ones stand for, each as one held, so another dose or
	 * charge of the same item changes nothing; before the catalogue loads every held id, as the ownership rules can't
	 * be asked yet.
	 */
	public Map<Integer, Long> relevant(Map<Integer, Long> held)
	{
		Set<Integer> ids = readable;
		Map<Integer, Set<Integer>> known = verdicts;
		Map<Integer, Long> out = new HashMap<>();
		for (int id : held.keySet())
		{
			if (ids == null)
			{
				out.put(id, 1L);
				continue;
			}
			known.computeIfAbsent(id, i -> expand(Collections.singleton(i)).stream().filter(ids::contains)
				.collect(Collectors.toSet())).forEach(seen -> out.put(seen, 1L));
		}
		return out;
	}

	public boolean isBankKnown()
	{
		return bankKnown;
	}

	/** Reload the saved containers of the current profile and publish them. */
	public synchronized void load()
	{
		containers.clear();
		KEYS.forEach((id, key) ->
		{
			// None saved stays unread, so the first read is saved even when empty: the bank is then known.
			String saved = configManager.getRSProfileConfiguration(FightsConfig.GROUP, key);
			if (saved != null)
			{
				containers.put(id, relevant(parse(saved)));
			}
		});
		bankKnown = containers.containsKey(InventoryID.BANK);
		publish();
		ready = true;
	}

	/** Publish the current totals without waiting for them to settle. */
	public synchronized void publish()
	{
		owned = Snapshot.of(combine(containers.keySet()));
		carried = Snapshot.of(combine(Arrays.asList(InventoryID.INV, InventoryID.WORN)));
		pendingOwned = null;
		pendingCarried = null;
		moved = false;
		unsettled = false;
	}

	/**
	 * Client thread: take a container's new contents as a search sees them; saved at once if new, published by
	 * {@link #settle()}. Before the catalogue loads all of it is kept and saved, so {@link #load()} reads it back.
	 */
	public synchronized void onContainerChanged(int containerId, ItemContainer container)
	{
		String key = KEYS.get(containerId);
		if (key == null)
		{
			return;
		}
		Map<Integer, Long> items = new HashMap<>();
		for (Item item : container.getItems())
		{
			// A bank placeholder has quantity 0 and its own id, which canonicalize would map to the real item.
			if (item.getId() > 0 && item.getQuantity() > 0
				&& itemManager.getItemComposition(item.getId()).getPlaceholderTemplateId() == -1)
			{
				items.merge(itemManager.canonicalize(item.getId()), (long) item.getQuantity(), OwnedItems::add);
			}
		}
		bankKnown |= containerId == InventoryID.BANK;
		items = relevant(items);
		if (items.equals(containers.put(containerId, items)))
		{
			return;
		}
		// Written only when it differs from what the profile holds, e.g. not for the first read after a start.
		String value = format(items);
		if (!value.equals(configManager.getRSProfileConfiguration(FightsConfig.GROUP, key)))
		{
			configManager.setRSProfileConfiguration(FightsConfig.GROUP, key, value);
		}
		moved = true;
	}

	/** Client thread, once per game tick: publish totals unchanged since the last tick. Returns whether any were. */
	public synchronized boolean settle()
	{
		if (!ready || !moved && !unsettled)
		{
			return false;
		}
		unsettled = moved;
		moved = false;
		Map<Integer, Long> total = combine(containers.keySet());
		Map<Integer, Long> held = combine(Arrays.asList(InventoryID.INV, InventoryID.WORN));
		Snapshot ownedBefore = owned;
		Snapshot carriedBefore = carried;
		if (total.equals(pendingOwned) && !total.equals(owned.getQuantities()))
		{
			owned = Snapshot.of(total);
		}
		if (held.equals(pendingCarried) && !held.equals(carried.getQuantities()))
		{
			carried = Snapshot.of(held);
		}
		pendingOwned = total;
		pendingCarried = held;
		return ownedBefore != owned || carriedBefore != carried;
	}

	/** A stack count that means "as many as needed", as Best Gear Setup's result view reads it. */
	public static final long UNLIMITED = Long.MAX_VALUE;
	/** Where an item is held, in the order a result names the places. */
	private static final Map<Integer, String> PLACES = placeNames();

	private static Map<Integer, String> placeNames()
	{
		Map<Integer, String> names = new LinkedHashMap<>();
		names.put(InventoryID.WORN, "Equipment");
		names.put(InventoryID.INV, "Inventory");
		names.put(InventoryID.BANK, "Bank");
		names.put(InventoryID.LOOTING_BAG, "Looting bag");
		return names;
	}

	/** Items are never marked as owned by hand here; that is Best Gear Setup's. */
	public boolean isManual(int itemId)
	{
		return false;
	}

	/** Whether the item, or one of these variants of it, is worn now. */
	public synchronized boolean isWorn(int itemId, Collection<Integer> variants)
	{
		Map<Integer, Long> worn = containers.getOrDefault(InventoryID.WORN, Collections.emptyMap());
		return worn.containsKey(itemId) || variants.stream().anyMatch(worn::containsKey);
	}

	/** The places the item, or one of these variants of it, is held. */
	public synchronized Set<String> locations(int itemId, Collection<Integer> variants)
	{
		Set<String> out = new LinkedHashSet<>();
		PLACES.forEach((container, name) ->
		{
			Map<Integer, Long> held = containers.getOrDefault(container, Collections.emptyMap());
			if (held.containsKey(itemId) || variants.stream().anyMatch(held::containsKey))
			{
				out.add(name);
			}
		});
		return out;
	}

	/** What a plan of this mode may use: the carried containers alone for Inventory + equipped only. */
	public Snapshot capture(SearchMode mode)
	{
		return mode == SearchMode.INVENTORY_ONLY ? carried : owned;
	}

	private Map<Integer, Long> combine(Collection<Integer> ids)
	{
		Map<Integer, Long> total = new HashMap<>();
		for (int id : ids)
		{
			containers.getOrDefault(id, Collections.emptyMap()).keySet().forEach(item -> total.put(item, 1L));
		}
		return total;
	}

	private static long add(long a, long b)
	{
		long sum = a + b;
		return sum < 0 ? Long.MAX_VALUE : sum;
	}

	/** Exact holdings plus the reviewed charge states that count as the same item. */
	public static Set<Integer> expand(Set<Integer> held)
	{
		Set<Integer> all = new HashSet<>(held);
		for (int id : held)
		{
			for (int variant : ItemVariationMapping.getVariations(ItemVariationMapping.map(id)))
			{
				if (OwnershipRules.equivalent(id, variant) && ItemCosts.equivalent(id, variant))
				{
					all.add(variant);
				}
			}
		}
		return Collections.unmodifiableSet(all);
	}

	/** In item id order, so the same contents always give the same string. */
	static String format(Map<Integer, Long> items)
	{
		return new TreeMap<>(items).entrySet().stream().map(e -> e.getKey() + ":" + e.getValue()).collect(Collectors.joining(","));
	}

	static Map<Integer, Long> parse(String value)
	{
		Map<Integer, Long> out = new HashMap<>();
		for (String part : value == null || value.isEmpty() ? new String[0] : value.split(","))
		{
			String[] fields = part.split(":", 2);
			try
			{
				long qty = fields.length > 1 ? Long.parseLong(fields[1].trim()) : 1;
				if (qty > 0)
				{
					out.merge(Integer.parseInt(fields[0].trim()), qty, OwnedItems::add);
				}
			}
			catch (NumberFormatException ignored)
			{
				// skip a corrupt entry
			}
		}
		return out;
	}
}

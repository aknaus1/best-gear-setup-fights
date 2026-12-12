package com.bestgearsetupfights;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.supplies.Runes;
import com.bestgearsetupfights.supplies.Supplies;
import java.util.*;
import java.util.stream.Collectors;
import javax.swing.JComboBox;
import javax.swing.JOptionPane;
import lombok.Setter;

/**
 * Not mirrored, and not a plugin: what Best Gear Setup's result view asks of its plugin, answered for a fight plan.
 * The mirrored view classes (the result view, its equipment grid and menus) are built against Best Gear Setup's
 * plugin class by name, so this stands under that name here. Ownership and prices are the plan's {@link Account};
 * the settings are Best Gear Setup's own while the plan shows there, and changes to them are asked of it.
 */
public class BestGearSetupPlugin
{
	/** What the stand-in needs from the real plugin; every call is on the Swing thread unless it says otherwise. */
	public interface Host
	{
		/** Run a what-if calculation off the Swing thread. */
		default void offThread(Runnable work)
		{
		}

		/** A rule or supply setting by Best Gear Setup's key ("locks", "excluded", "killsPerTrip"...), or null. */
		default String setting(String key)
		{
			return null;
		}

		/** Change a rule setting; the plan is made again once it is stored. */
		default void set(String key, String value)
		{
		}

		/** Mark an item as owned by hand, or take the mark back. */
		default void owned(int itemId, boolean owned)
		{
		}

		/** Open Best Gear Setup's item search that locks this slot; false when it can't, as this plugin stands alone. */
		default boolean chooseLock(Slot slot)
		{
			return false;
		}

		default boolean fieldGuideActive()
		{
			return false;
		}

		default void lookUpInFieldGuide(int itemId)
		{
		}

		/** The items held now, for worn marks and tooltips; null without any. */
		default OwnedItems ownedItems()
		{
			return null;
		}
	}

	private static final OwnedItems NONE = new OwnedItems(null, null);

	private final Game data;
	private final Host host;
	/** The account the shown plan was made for. */
	@Setter
	private volatile Account account = Account.builder().build();
	/** Swing thread: rule settings asked for by key, as the value asked and the value stored when it was asked. */
	private final Map<String, String[]> asked = new HashMap<>();

	public BestGearSetupPlugin(Game data, Host host)
	{
		this.data = data;
		this.host = host;
	}

	public Game getGameData()
	{
		return data;
	}

	public OwnedItems getOwnedItems()
	{
		OwnedItems held = host.ownedItems();
		return held == null ? NONE : held;
	}

	public void offThread(Runnable work, Runnable dropped)
	{
		host.offThread(work);
	}

	/** The bank follows the whole fight, which the plugin lays out when a plan is shown. */
	public void setBankHighlightedSetup(Setup setup, List<Potion> potions, List<Supplies.Supply> supplies)
	{
	}

	public List<Supplies.Supply> tripSupplies(Setup setup, SearchResults results, List<Potion> potions)
	{
		Set<Integer> owned = account.getHeld().getIds();
		return Supplies.plan(setup, results, potions, getKillsPerTrip(), !"false".equals(host.setting("fillFood")),
			owned::contains, results.getAntifire(), getExcluded()::contains);
	}

	public boolean isSunfireRunes()
	{
		return "true".equals(host.setting("sunfireRunes"));
	}

	public int getKillsPerTrip()
	{
		return number("killsPerTrip", 1);
	}

	/** Arrows or darts a setup is costed with, as Best Gear Setup's Ammo count. */
	public int getAmmoCount()
	{
		return number("ammoCount", 0);
	}

	private int number(String key, int fallback)
	{
		try
		{
			String value = host.setting(key);
			return value == null ? fallback : Integer.parseInt(value.trim());
		}
		catch (NumberFormatException e)
		{
			return fallback;
		}
	}

	public static int spellSprite(String name)
	{
		return Runes.sprite(name);
	}

	public void setSpellRule(String name, SpellRule rule)
	{
		String blocked = host.setting("blockedSpells");
		String forced = host.setting("forcedSpells");
		SpellFilter changed = SpellFilter.parse(blocked == null ? "" : blocked, forced == null ? "" : forced).withRule(name, rule);
		host.set("blockedSpells", SpellFilter.format(changed.getBlocked()));
		host.set("forcedSpells", SpellFilter.format(changed.getForced()));
	}

	/** Exclude this book alongside the player's existing spellbook exclusions. */
	public void excludeSpellbook(String book)
	{
		Set<String> books = names(host.setting("excludedSpellbooks"));
		if (books.add(book))
		{
			host.set("excludedSpellbooks", String.join(",", books));
		}
	}

	public void setPrayerExcluded(String name, boolean excluded)
	{
		Set<String> names = names(host.setting("excludedPrayers"));
		if (excluded ? names.add(name.toLowerCase(Locale.ROOT)) : names.remove(name.toLowerCase(Locale.ROOT)))
		{
			host.set("excludedPrayers", String.join(",", names));
		}
	}

	/** Lower-case names of a comma-separated list, in its order. */
	public static Set<String> names(String csv)
	{
		Set<String> names = new LinkedHashSet<>();
		for (String part : csv == null ? new String[0] : csv.split(","))
		{
			if (!part.trim().isEmpty())
			{
				names.add(part.trim().toLowerCase(Locale.ROOT));
			}
		}
		return names;
	}

	/** The result's thrall icon can turn off thralls. */
	public void setConfig(String key, Object value)
	{
		if ("thrall".equals(key))
		{
			host.set(key, String.valueOf(value));
		}
	}

	/**
	 * A rule setting as last asked for, until what is stored changes since: a change asked of Best Gear Setup may not be
	 * stored yet when the next one builds on it.
	 */
	private String latest(String key)
	{
		String stored = host.setting(key);
		String[] mine = asked.get(key);
		if (mine != null && Objects.equals(mine[1], stored))
		{
			return mine[0];
		}
		asked.remove(key);
		return stored;
	}

	private void ask(String key, String value)
	{
		String before = host.setting(key);
		host.set(key, value);
		// Kept only until it is stored: standalone that is at once.
		if (Objects.equals(host.setting(key), value))
		{
			asked.remove(key);
		}
		else
		{
			asked.put(key, new String[]{value, before});
		}
	}

	public void setLock(Slot slot, Lock lock)
	{
		Map<Slot, Lock> locks = new EnumMap<>(Slot.class);
		String last = latest("locks");
		locks.putAll(Lock.parse(last == null ? "" : last));
		if (lock == null)
		{
			locks.remove(slot);
		}
		else
		{
			locks.put(slot, lock);
		}
		ask("locks", Lock.format(locks));
	}

	/** Best Gear Setup's item search, else a list of the slot's items. */
	public void chooseLockItem(Slot slot)
	{
		if (host.chooseLock(slot))
		{
			return;
		}
		Map<String, Integer> items = new TreeMap<>();
		data.getItems(slot).forEach(item -> items.putIfAbsent(Game.titleCase(item.getName()), item.getId()));
		JComboBox<String> box = new JComboBox<>(items.keySet().toArray(new String[0]));
		if (JOptionPane.showConfirmDialog(null, box, "Lock " + slot.getDisplayName().toLowerCase(Locale.ROOT) + " slot to",
			JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION && box.getSelectedItem() != null)
		{
			setLock(slot, Lock.item(items.get(box.getSelectedItem())));
		}
	}

	/** The items excluded as last asked for, else as stored. */
	public Set<Integer> getExcluded()
	{
		return ids(latest("excluded"));
	}

	/** The item ids of a comma-separated list, leaving out what isn't one. */
	public static Set<Integer> ids(String csv)
	{
		Set<Integer> ids = new TreeSet<>();
		for (String id : names(csv))
		{
			try
			{
				ids.add(Integer.parseInt(id));
			}
			catch (NumberFormatException e)
			{
				// Not an item id: left out.
			}
		}
		return ids;
	}

	public void setExcluded(int itemId, boolean excluded)
	{
		setExcluded(Collections.singleton(itemId), excluded);
	}

	public void setExcluded(Collection<Integer> itemIds, boolean excluded)
	{
		Set<Integer> ids = getExcluded();
		if (excluded ? ids.addAll(itemIds) : ids.removeAll(itemIds))
		{
			ask("excluded", ids.stream().map(String::valueOf).collect(Collectors.joining(",")));
		}
	}

	public void setManualOwned(int itemId, boolean owned)
	{
		host.owned(itemId, owned);
	}

	public boolean fieldGuideActive()
	{
		return host.fieldGuideActive();
	}

	public void lookUpInFieldGuide(int itemId)
	{
		host.lookUpInFieldGuide(itemId);
	}

	/** Shop prices are Best Gear Setup's No GE mode, which a fight plan doesn't have. */
	public String shopCurrency(Gear item)
	{
		return null;
	}

	public boolean shopPriced(Gear item)
	{
		return false;
	}

	public boolean owns(Gear item)
	{
		Set<Integer> owned = account.getHeld().getIds();
		return owned.contains(item.getId()) || item.getOwnershipVariants().stream().anyMatch(owned::contains);
	}

	public boolean wears(Gear item)
	{
		return getOwnedItems().isWorn(item.getId(), item.getOwnershipVariants());
	}

	public Set<String> itemLocations(Gear item)
	{
		return getOwnedItems().locations(item.getId(), item.getOwnershipVariants());
	}

	public long heldQuantity(Gear item)
	{
		Map<Integer, Long> quantities = account.getHeld().getQuantities();
		long held = quantities.getOrDefault(item.getId(), 0L);
		for (int variant : item.getOwnershipVariants())
		{
			if (variant != item.getId())
			{
				long more = quantities.getOrDefault(variant, 0L);
				held = held > OwnedItems.UNLIMITED - more ? OwnedItems.UNLIMITED : held + more;
			}
		}
		return held;
	}

	public long price(Gear item)
	{
		return account.getPrices().getOrDefault(item.getId(), ItemCosts.UNKNOWN);
	}
}

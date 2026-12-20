package com.bestgearsetupfights;

import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.ShopStock;
import java.awt.Image;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.*;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import lombok.*;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;

/**
 * This plugin's side of Best Gear Setup's extension messages (version 1; only JDK types cross the plugins'
 * classloaders). It offers the fight plan and the settings card to Best Gear Setup, which keeps the card among its
 * Assumptions and says "hosted"; "unhosted" hands both back. While hosted it subscribes to Best Gear Setup's account
 * snapshot, so plans are for the target it searched and use the same owned items, mode, budget, locks, exclusions and
 * Tradeable only. The snapshot may come on any thread and at any time after it is asked for; it is followed on the
 * Swing thread, against the one last followed there.
 * The offer names the raids, which Best Gear Setup's search then lists as items of their own: one searched is the
 * snapshot's target and shows the plan at once; each has the picture of the monster the offer names for it, and
 * "icon" asks for a monster's picture for this plugin's own page picker. For a monster that is a boss fight it offers an entry for Best Gear Setup's Version picker ("offer"); while that entry is
 * picked ("selected") Best Gear Setup shows the plan in place of its result, and its bank lays out the plan's items
 * ("layout"). After each redraw it asks Best Gear Setup to theme the components again ("restyle"), since a theme only
 * reaches them there when it is applied.
 */
@RequiredArgsConstructor
public class BgsBridge
{
	static final String ID = FightsConfig.GROUP;
	static final String HOST = "bestgearsetup";
	static final String TITLE = "Fight plan";

	private final EventBus eventBus;
	private final Supplier<JComponent> content;
	private final Supplier<JComponent> settings;
	/** The names Best Gear Setup's search lists as items of this plugin's own: the raids. */
	private final List<String> targets;
	/** The bundled monster whose picture stands for each of them in that search. */
	private final Map<String, String> icons;
	/** Swing thread: Best Gear Setup now shows the content. */
	private final Runnable onHosted;
	/** Swing thread: the content is back, detached. */
	private final Runnable onUnhosted;
	/**
	 * Swing thread, while hosted: an account snapshot arrived, true when a search sees it differently from the one last
	 * followed (by this or by being hosted). The same one again can follow Best Gear Setup rebuilding its Version picker,
	 * which drops the entry.
	 */
	private final Consumer<Boolean> onAccount;
	/** Swing thread: the plan now shows in Best Gear Setup (its entry was picked, or a raid searched), or no longer. */
	private final Runnable onSelected;
	private final BiPredicate<List<?>, Object> follow;
	/** The owned items a search can see ({@link com.bestgearsetupfights.account.OwnedItems#relevant}). */
	private final UnaryOperator<Map<Integer, Long>> relevant;

	@Getter
	private volatile boolean hosted;
	/** The host has separate bank rows for pouch runes and pre-pots. */
	@Getter
	private boolean bankSections;
	/** The plan's entry is picked in Best Gear Setup's Version picker, or a raid is searched, so the plan shows there. */
	@Getter
	private volatile boolean selected;
	/** The content was offered and not withdrawn or handed back since: only then may it be hosted. */
	private volatile boolean offered;
	/** Best Gear Setup's latest account snapshot for the current offer, kept from any thread; else null. */
	private volatile Shared account;
	/** Swing thread: the snapshot last followed while hosted, which decides whether a new one plans again. */
	private Shared followed;
	/** Account messages counted as they arrive, and the count of the one kept or of the last at a hand-back. */
	private final AtomicLong arrivals = new AtomicLong();
	private long kept;

	/** Best Gear Setup's owned items and search settings. */
	@Value
	public static class Shared
	{
		/** Stacks by canonical item id, Long.MAX_VALUE for items marked owned by hand. */
		@With
		Map<Integer, Long> owned;
		SearchMode mode;
		long budget;
		String locks;
		Set<Integer> excluded;
		/** The monster Best Gear Setup last searched, or the one of this plugin's own search items, or empty. */
		String target;
		/** Whether its Slayer task setting puts that monster on task. */
		boolean onTask;
		ShopStock shops;
		boolean shopSettingKnown;
		/** Its search's effective Tradeable only: on in Best in slot unless No GE replaces it; false from an older host. */
		boolean tradeableOnly;
	}

	public Shared getAccount()
	{
		return hosted ? account : null;
	}

	/** Offer the content and ask for the account snapshot; no one answers while Best Gear Setup is off. */
	public void offer()
	{
		offered = true;
		post("extension", "title", TITLE, "component", content.get(), "settings", settings.get(), "targets", targets,
			"icons", icons);
		eventBus.post(new PluginMessage(HOST, "account", Map.of("version", 1, "reply", ID)));
	}

	/** While hosted: name the plan's entry in the Version picker of the target just searched, or with null remove it. */
	public void entry(String label)
	{
		if (label == null)
		{
			send("offer");
		}
		else
		{
			send("offer", "entry", label);
		}
	}

	/**
	 * While the entry is picked: what the bank lays out, the item ids worn in the equipment cells and the inventory
	 * beside them by cell, each empty or what it holds (0 gear, 1 spell item, 2 boost, 3 prayer restore, 4 cure or
	 * antifire, 5 food) and its item ids, its own first. The optional specItems list identifies
	 * special-only gear. Only phaseGear is outlined as ordinary gear in inventory.
	 * Preparation uses the same cell format for pouch runes and pre-pots.
	 */
	public void layout(Map<String, Integer> worn, List<List<Integer>> inventory, List<Integer> specItems,
		List<List<Integer>> preparation, List<Integer> phaseGear)
	{
		if (hosted && selected)
		{
			post("layout", "worn", new ArrayList<>(worn.values()), "wornSlots", worn, "inventory", inventory,
				"specItems", specItems, "preparation", preparation, "phaseGear", phaseGear);
		}
	}

	/** While hosted: ask Best Gear Setup to store a rule setting of its own that the shown result changed. */
	public void set(String key, String value)
	{
		send("set", "key", key, "value", value);
	}

	/** While hosted: mark an item as owned by hand in Best Gear Setup, or take the mark back. */
	public void owned(int item, boolean owned)
	{
		send("owned", "item", item, "owned", owned);
	}

	/** While hosted: open Best Gear Setup's item search that locks this slot. */
	public void chooseLock(String slot)
	{
		send("chooseLock", "slot", slot);
	}

	/**
	 * While hosted (else false): ask Best Gear Setup for the picture of the bundled monster of this name, handed over
	 * on the Swing thread now or once it is drawn, and never for a monster the game has no model of.
	 */
	public boolean picture(String monster, Consumer<Image> to)
	{
		send("icon", "monster", monster, "to", to);
		return hosted;
	}

	private void send(String name, Object... more)
	{
		if (hosted)
		{
			post(name, more);
		}
	}

	private void post(String name, Object... more)
	{
		Map<String, Object> data = new HashMap<>(Map.of("version", 1, "id", ID));
		for (int i = 0; i < more.length; i += 2)
		{
			data.put((String) more[i], more[i + 1]);
		}
		eventBus.post(new PluginMessage(HOST, name, Map.copyOf(data)));
	}

	/** On shutdown: Best Gear Setup drops the content if it shows it. */
	public void withdraw()
	{
		post("extension", "title", TITLE);
		offered = false;
		hosted = false;
		selected = false;
		drop();
	}

	/** Forgets the snapshot, and any of the offer handed back that is still being read. */
	private synchronized void drop()
	{
		account = null;
		kept = arrivals.get();
	}

	/**
	 * Keeps a snapshot at once, as the host's "selected" can follow in the same Swing event, unless a later one is kept
	 * or its offer was handed back. It is followed after that event, so what this sends back reaches the host after
	 * its own messages.
	 */
	synchronized void keep(long arrival, Shared shared)
	{
		if (shared != null && offered && arrival > kept)
		{
			kept = arrival;
			account = shared;
			SwingUtilities.invokeLater(this::follow);
		}
	}

	/** Swing thread, after the content changed its components: Best Gear Setup themes them too while it hosts them. */
	public void restyle()
	{
		send("restyle");
	}

	@Subscribe
	public void onPluginMessage(PluginMessage message)
	{
		String name = message.getName();
		Map<String, Object> data = message.getData();
		if (data == null)
		{
			return;
		}
		if (HOST.equals(message.getNamespace()) && "ready".equals(name))
		{
			offer();
		}
		if (!ID.equals(message.getNamespace()))
		{
			return;
		}
		if (!Integer.valueOf(1).equals(data.get("version")))
		{
			return;
		}
		if ("hosted".equals(name))
		{
			swing(() ->
			{
				// A late answer to an offer already withdrawn or handed back is ignored.
				if (offered)
				{
					bankSections = Boolean.TRUE.equals(data.get("bankSections"));
					hosted = true;
					// What onHosted plans with; a snapshot that came before this and is followed after it changes nothing.
					followed = account;
					onHosted.run();
				}
			});
		}
		else if ("unhosted".equals(name))
		{
			swing(() ->
			{
				boolean was = hosted;
				offered = false;
				hosted = false;
				selected = false;
				drop();
				if (was)
				{
					onUnhosted.run();
				}
			});
		}
		else if ("selected".equals(name))
		{
			boolean now = Boolean.TRUE.equals(data.get("selected"));
			swing(() ->
			{
				if (hosted && selected != now)
				{
					selected = now;
					onSelected.run();
				}
			});
		}
		// The host falls back to a monster search as soon as this Swing-thread message returns.
		else if ("encounter".equals(name) && SwingUtilities.isEventDispatchThread() && hosted && selected
			&& data.get("monsters") instanceof List && data.get("handled") instanceof AtomicBoolean
			&& follow.test((List<?>) data.get("monsters"), data.get("npcId")))
		{
			((AtomicBoolean) data.get("handled")).set(true);
		}
		else if ("account".equals(name))
		{
			// Counted before it is read, so one read more slowly can't replace a later one.
			keep(arrivals.incrementAndGet(), parse(data));
		}
	}

	/**
	 * Swing thread: follow the latest snapshot while hosted. Compared as a search sees them, so a stack that changes
	 * nothing it reads (food, coins) plans nothing again, nor does a snapshot already followed, however late it is.
	 */
	private void follow()
	{
		Shared now = account;
		if (!hosted || now == null)
		{
			return;
		}
		Shared last = followed;
		followed = now;
		onAccount.accept(last == null || !seen(now).equals(seen(last)));
	}

	private Shared seen(Shared shared)
	{
		return shared.withOwned(relevant.apply(shared.getOwned()));
	}

	private static void swing(Runnable r)
	{
		if (SwingUtilities.isEventDispatchThread())
		{
			r.run();
		}
		else
		{
			SwingUtilities.invokeLater(r);
		}
	}

	/** The snapshot of a message already checked for version 1, or null when any part has the wrong type. */
	static Shared parse(Map<String, Object> data)
	{
		Object owned = data.get("owned");
		Object mode = data.get("mode");
		Object budget = data.get("budget");
		Object locks = data.get("locks");
		Object excluded = data.get("excluded");
		Object target = data.get("target");
		if (!(owned instanceof Map) || !(mode instanceof String) || !(budget instanceof Long) || !(locks instanceof String)
			|| !(excluded instanceof Collection))
		{
			return null;
		}
		Map<Integer, Long> items = new HashMap<>();
		for (Map.Entry<?, ?> e : ((Map<?, ?>) owned).entrySet())
		{
			if (!(e.getKey() instanceof Integer) || !(e.getValue() instanceof Long))
			{
				return null;
			}
			items.put((Integer) e.getKey(), (Long) e.getValue());
		}
		Set<Integer> ids = new HashSet<>();
		for (Object id : (Collection<?>) excluded)
		{
			if (!(id instanceof Integer))
			{
				return null;
			}
			ids.add((Integer) id);
		}
		Object stock = data.get("shops");
		ShopStock shops = null;
		if (data.containsKey("shops"))
		{
			if (!(stock instanceof Map)) { return null; }
			@SuppressWarnings("unchecked")
			Map<String, Object> message = (Map<String, Object>) stock;
			if (!message.isEmpty())
			{
				shops = ShopStock.fromFieldGuide(message);
				if (shops == null) { return null; }
			}
		}
		try
		{
			return new Shared(Collections.unmodifiableMap(items), SearchMode.valueOf((String) mode), Math.max(0, (Long) budget),
				(String) locks, Collections.unmodifiableSet(ids), target instanceof String ? (String) target : "",
				Boolean.TRUE.equals(data.get("onTask")), shops, stock != null, Boolean.TRUE.equals(data.get("tradeableOnly")));
		}
		catch (IllegalArgumentException e)
		{
			return null;
		}
	}
}

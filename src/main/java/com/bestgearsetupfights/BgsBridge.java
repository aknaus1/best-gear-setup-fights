package com.bestgearsetupfights;

import com.bestgearsetupfights.calc.SearchMode;
import java.util.*;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;

/**
 * This plugin's side of Best Gear Setup's extension messages (version 1; only JDK types cross the plugins'
 * classloaders). It offers the panel's content to Best Gear Setup, which shows it as one of its own views and says
 * "hosted"; "unhosted" hands it back. While hosted it subscribes to Best Gear Setup's account snapshot, so plans use
 * the same owned items, mode, budget, locks and exclusions as its searches, and after each redraw it asks Best Gear
 * Setup to theme the content again ("restyle"), since a theme only reaches the components there when it is applied.
 */
@RequiredArgsConstructor
public class BgsBridge
{
	static final String ID = FightsConfig.GROUP;
	static final String HOST = "bestgearsetup";
	static final String TITLE = "Fights";

	private final EventBus eventBus;
	private final Supplier<JComponent> content;
	/** Swing thread: Best Gear Setup now shows the content. */
	private final Runnable onHosted;
	/** Swing thread: the content is back, detached. */
	private final Runnable onUnhosted;
	/** Any thread: an account snapshot that a search sees differently from the last one arrived. */
	private final Runnable onAccount;
	/** The owned items a search can see ({@link com.bestgearsetupfights.account.OwnedItems#relevant}). */
	private final UnaryOperator<Map<Integer, Long>> relevant;

	@Getter
	private volatile boolean hosted;
	/** The content was offered and not withdrawn or handed back since: only then may it be hosted. */
	private volatile boolean offered;
	/** Best Gear Setup's latest account snapshot while hosted, else null. */
	private volatile Shared account;

	/** Best Gear Setup's owned items and search settings. */
	@Value
	public static class Shared
	{
		/** Stacks by canonical item id, Long.MAX_VALUE for items marked owned by hand. */
		Map<Integer, Long> owned;
		SearchMode mode;
		long budget;
		String locks;
		Set<Integer> excluded;
	}

	public Shared getAccount()
	{
		return hosted ? account : null;
	}

	/** Offer the content and ask for the account snapshot; no one answers while Best Gear Setup is off. */
	public void offer()
	{
		offered = true;
		eventBus.post(new PluginMessage(HOST, "extension", Map.of("version", 1, "id", ID, "title", TITLE,
			"component", content.get())));
		eventBus.post(new PluginMessage(HOST, "account", Map.of("version", 1, "reply", ID)));
	}

	/** On shutdown: Best Gear Setup drops the content if it shows it. */
	public void withdraw()
	{
		eventBus.post(new PluginMessage(HOST, "extension", Map.of("version", 1, "id", ID, "title", TITLE)));
		offered = false;
		hosted = false;
		account = null;
	}

	/** Swing thread, after the content changed its components: Best Gear Setup themes them too while it hosts them. */
	public void restyle()
	{
		if (hosted)
		{
			eventBus.post(new PluginMessage(HOST, "restyle", Map.of("version", 1, "id", ID)));
		}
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
					hosted = true;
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
				account = null;
				if (was)
				{
					onUnhosted.run();
				}
			});
		}
		else if ("account".equals(name))
		{
			// Compared as a search sees them, so a stack that changes nothing it reads (food, coins) plans nothing again.
			Shared shared = parse(data);
			if (shared != null && !seen(shared).equals(account == null ? null : seen(account)))
			{
				account = shared;
				onAccount.run();
			}
		}
	}

	private Shared seen(Shared shared)
	{
		return new Shared(relevant.apply(shared.getOwned()), shared.getMode(), shared.getBudget(), shared.getLocks(),
			shared.getExcluded());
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

	/** The snapshot, or null when it isn't version 1 or any part has the wrong type. */
	static Shared parse(Map<String, Object> data)
	{
		Object owned = data.get("owned");
		Object mode = data.get("mode");
		Object budget = data.get("budget");
		Object locks = data.get("locks");
		Object excluded = data.get("excluded");
		if (!Integer.valueOf(1).equals(data.get("version")) || !(owned instanceof Map) || !(mode instanceof String)
			|| !(budget instanceof Long) || !(locks instanceof String) || !(excluded instanceof Collection))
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
		try
		{
			return new Shared(Collections.unmodifiableMap(items), SearchMode.valueOf((String) mode), Math.max(0, (Long) budget),
				(String) locks, Collections.unmodifiableSet(ids));
		}
		catch (IllegalArgumentException e)
		{
			return null;
		}
	}
}

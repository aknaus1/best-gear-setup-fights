package com.bestgearsetupfights.ui;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.bestgearsetupfights.FightsConfig;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Limits;
import com.bestgearsetupfights.calc.Lock;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.Slot;
import com.bestgearsetupfights.data.Game;
import com.bestgearsetupfights.plan.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.http.api.RuneLiteAPI;

/** The panel built outside the client: settings in a map, placeholder item icons, real plans. */
final class Panels
{
	private Panels()
	{
	}

	private static final ClientThread NOW = new ClientThread()
	{
		@Override
		public void invoke(Runnable r)
		{
			r.run();
		}
	};

	/** Settings read from and saved to the map, with the config's defaults for the rest. */
	static FightsConfig config(Map<String, String> saved)
	{
		return new FightsConfig()
		{
			@Override
			public SearchMode mode()
			{
				return saved.containsKey("mode") ? SearchMode.valueOf(saved.get("mode")) : FightsConfig.super.mode();
			}

			@Override
			public String budget()
			{
				return saved.getOrDefault("budget", FightsConfig.super.budget());
			}

			@Override
			public int maxSwitches()
			{
				return saved.containsKey("maxSwitches") ? Integer.parseInt(saved.get("maxSwitches")) : FightsConfig.super.maxSwitches();
			}

			@Override
			public int switchSlots()
			{
				return saved.containsKey("switchSlots") ? Integer.parseInt(saved.get("switchSlots")) : FightsConfig.super.switchSlots();
			}

			@Override
			public int partySize()
			{
				return saved.containsKey("partySize") ? Integer.parseInt(saved.get("partySize")) : FightsConfig.super.partySize();
			}

			@Override
			public int raidSwitchSlots()
			{
				return saved.containsKey("raidSwitchSlots") ? Integer.parseInt(saved.get("raidSwitchSlots")) : FightsConfig.super.raidSwitchSlots();
			}

			@Override
			public int raidLevel()
			{
				return saved.containsKey("raidLevel") ? Integer.parseInt(saved.get("raidLevel")) : FightsConfig.super.raidLevel();
			}

			@Override
			public int pathLevel()
			{
				return saved.containsKey("pathLevel") ? Integer.parseInt(saved.get("pathLevel")) : FightsConfig.super.pathLevel();
			}

			@Override
			public boolean challengeMode()
			{
				return Boolean.parseBoolean(saved.get("challengeMode"));
			}

			@Override
			public boolean onTask()
			{
				return Boolean.parseBoolean(saved.getOrDefault("onTask", String.valueOf(FightsConfig.super.onTask())));
			}

			@Override
			public int wildernessItems()
			{
				return saved.containsKey("wildernessItems") ? Integer.parseInt(saved.get("wildernessItems")) : FightsConfig.super.wildernessItems();
			}

			@Override
			public String fight()
			{
				return saved.getOrDefault("fight", FightsConfig.super.fight());
			}

			@Override
			public String choices()
			{
				return saved.getOrDefault("choices", FightsConfig.super.choices());
			}
		};
	}

	static FightSection.Actions saving(Map<String, String> saved)
	{
		return new FightSection.Actions()
		{
			@Override
			public boolean raidSettings()
			{
				return true;
			}

			@Override
			public void plan()
			{
				saved.merge("plans", "1", (a, b) -> String.valueOf(Integer.parseInt(a) + 1));
			}

			@Override
			public String setting(String key)
			{
				return saved.get(key);
			}

			@Override
			public void set(String key, String value)
			{
				save(key, value);
			}

			@Override
			public void save(String key, String value)
			{
				saved.put(key, value);
			}
		};
	}

	/** A section with placeholder icons and no game sprites, so tiles draw their plain fallback. */
	static FightSection section(Map<String, String> saved, Game data)
	{
		return new FightSection(config(saved), items(data), mock(SpriteManager.class), saving(saved));
	}

	/** Icons: a coloured square with the item's initials, already loaded. */
	static ItemManager items(Game data)
	{
		Map<Integer, String> names = new HashMap<>();
		if (data != null)
		{
			data.allItems().forEach(item -> names.put(item.getId(), item.getName()));
		}
		ItemManager items = mock(ItemManager.class);
		when(items.getImage(anyInt())).thenAnswer(a ->
		{
			int id = a.getArgument(0);
			AsyncBufferedImage image = new AsyncBufferedImage(NOW, 36, 32, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = image.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setColor(Color.getHSBColor((id * 0.618f) % 1, 0.45f, 0.65f));
			g.fillRoundRect(4, 2, 28, 28, 6, 6);
			g.setColor(Color.WHITE);
			g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
			String initials = initials(names.getOrDefault(id, "?"));
			g.drawString(initials, 18 - g.getFontMetrics().stringWidth(initials) / 2, 20);
			g.dispose();
			image.loaded();
			return image;
		});
		return items;
	}

	private static String initials(String name)
	{
		StringBuilder out = new StringBuilder();
		for (String word : name.split("[ '(-]+"))
		{
			if (!word.isEmpty() && out.length() < 2)
			{
				out.append(Character.toUpperCase(word.charAt(0)));
			}
		}
		return out.toString();
	}

	/** Lay the component out at this width and its preferred height, without a window. */
	static void layOut(Component c, int width)
	{
		// Never valid without a window, so a change below doesn't reach the layouts above: every cached size is dropped.
		fresh(c);
		c.setSize(width, c.getPreferredSize().height);
		layOut(c);
	}

	private static void fresh(Component c)
	{
		if (c instanceof Container)
		{
			c.invalidate();
			for (Component child : ((Container) c).getComponents())
			{
				fresh(child);
			}
		}
	}

	private static void layOut(Component c)
	{
		if (c instanceof Container)
		{
			((Container) c).doLayout();
			for (Component child : ((Container) c).getComponents())
			{
				layOut(child);
			}
		}
	}

	/** Every visible component lying past the right edge, described; empty when all fit. */
	static List<String> overflow(Component root, int width)
	{
		List<String> out = new ArrayList<>();
		overflow(root, root, width, false, out);
		return out;
	}

	private static void overflow(Component root, Component c, int width, boolean mirrored, List<String> out)
	{
		if (!c.isVisible())
		{
			return;
		}
		Point at = c == root ? new Point() : javax.swing.SwingUtilities.convertPoint(c.getParent(), c.getLocation(), root);
		// A label or tick box narrower than its text is cut short; Best Gear Setup's own result view is laid out as there.
		boolean own = !mirrored && !(c instanceof SetupView);
		if (at.x < 0 || at.x + c.getWidth() > width || own && (c instanceof javax.swing.JLabel || c instanceof javax.swing.JCheckBox)
			&& c.getWidth() < c.getPreferredSize().width)
		{
			out.add(c.getClass().getSimpleName() + " at " + at.x + " width " + c.getWidth()
				+ (c instanceof javax.swing.JLabel ? " " + ((javax.swing.JLabel) c).getText() : ""));
		}
		if (c instanceof Container)
		{
			for (Component child : ((Container) c).getComponents())
			{
				overflow(root, child, width, !own, out);
			}
		}
	}

	/** A real plan of the fight on the search thread. */
	static FightPlanner.Result plan(FightSearch search, Game data, String fight, Account account) throws Exception
	{
		return plan(search, data, fight, account, FightChoices.NONE);
	}

	static FightPlanner.Result plan(FightSearch search, Game data, String fight, Account account, FightChoices choices) throws Exception
	{
		Fights.Fight planned = Fights.get(fight);
		return plan(search, FightSearch.Job.builder().data(data).account(account).fight(planned).choices(choices)
			.party(planned.isRaid() ? 4 : 1).raidLevel(300)
			.switchSlots(planned.isRaid() ? FightPlanner.DEFAULT_RAID_SLOTS : FightPlanner.DEFAULT_SWITCH_SLOTS).build());
	}

	static FightPlanner.Result plan(FightSearch search, FightSearch.Job job) throws Exception
	{
		CompletableFuture<FightPlanner.Result> done = new CompletableFuture<>();
		search.start(job, gen -> new FightSearch.Listener()
		{
			@Override
			public void progress(double fraction)
			{
			}

			@Override
			public void done(FightPlanner.Result result, FightChoices resolved)
			{
				done.complete(result);
			}

			@Override
			public void failed(Throwable e)
			{
				done.completeExceptionally(e);
			}
		});
		return done.get(10, TimeUnit.MINUTES);
	}

	static final String SCOUT = "chambers of xeric:|tekton=x|";

	/** A large Chambers raid with manual casting disabled and an optional melee weapon lock. */
	static FightSearch.Job chambers(Game data, boolean locked)
	{
		var raid = Fights.get("chambers of xeric");
		var choices = FightChoices.parse(SCOUT).get(raid.key).raidPlan(raid);
		var held = new HashMap<Integer, Long>();
		for (int id : new int[]{ItemID.EMBERLIGHT, 12954, 10551, 9185, 9144, 2503, 12899, 4091, 4093, 1712, 6737,
			12018, 12625, 3024, 6685, 19553, 19547, 22981, 21003, 13235, 13237, 13239, 11832, 11834, 11920})
		{
			held.put(id, 100L);
		}
		var kit = Account.builder().owned(OwnedItems.Snapshot.of(held)).levelsKnown(true)
			.filters(Limits.builder().preventManualCast(true).build()).build();
		var gear = locked ? kit.toBuilder().locks(Map.of(Slot.WEAPON, Lock.item(ItemID.EMBERLIGHT))).build() : kit;
		return FightSearch.Job.builder().data(data).account(gear).fight(raid).choices(choices)
			.party(23).switchSlots(12).maxSwitches(6).build();
	}

	/** The job a result shown in the panel was planned with. */
	static FightSearch.Job job(Account account)
	{
		return FightSearch.Job.builder().account(account).build();
	}

	static FightSearch search()
	{
		return new FightSearch(RuneLiteAPI.GSON);
	}
}

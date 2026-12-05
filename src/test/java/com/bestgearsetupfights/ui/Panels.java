package com.bestgearsetupfights.ui;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.bestgearsetupfights.FightsConfig;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.Game;
import com.bestgearsetupfights.plan.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.runelite.client.game.ItemManager;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.http.api.RuneLiteAPI;

/** The panel built outside the client: settings in a map, placeholder item icons, real plans. */
final class Panels
{
	private Panels()
	{
	}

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

	static FightsView.Actions saving(Map<String, String> saved)
	{
		return saving(saved, new ArrayList<>());
	}

	/** Saving to the map, and adding each fight a plan is asked for to the list. */
	static FightsView.Actions saving(Map<String, String> saved, List<String> plans)
	{
		return new FightsView.Actions()
		{
			@Override
			public void plan(Fights.Fight fight, FightChoices choices)
			{
				plans.add(fight.getKey());
			}

			@Override
			public void save(String key, String value)
			{
				saved.put(key, value);
			}
		};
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
			AsyncBufferedImage image = new AsyncBufferedImage(null, 36, 32, BufferedImage.TYPE_INT_ARGB);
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
		c.setSize(width, c.getPreferredSize().height);
		layOut(c);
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
		overflow(root, root, width, out);
		return out;
	}

	private static void overflow(Component root, Component c, int width, List<String> out)
	{
		if (!c.isVisible())
		{
			return;
		}
		Point at = c == root ? new Point() : javax.swing.SwingUtilities.convertPoint(c.getParent(), c.getLocation(), root);
		// A label or tick box narrower than its text is cut short.
		if (at.x < 0 || at.x + c.getWidth() > width || (c instanceof javax.swing.JLabel || c instanceof javax.swing.JCheckBox)
			&& c.getWidth() < c.getPreferredSize().width)
		{
			out.add(c.getClass().getSimpleName() + " at " + at.x + " width " + c.getWidth()
				+ (c instanceof javax.swing.JLabel ? " " + ((javax.swing.JLabel) c).getText() : ""));
		}
		if (c instanceof Container)
		{
			for (Component child : ((Container) c).getComponents())
			{
				overflow(root, child, width, out);
			}
		}
	}

	/** A real plan of the fight on the search thread. */
	static FightPlanner.Result plan(FightSearch search, Game data, String fight, Account account) throws Exception
	{
		CompletableFuture<FightPlanner.Result> done = new CompletableFuture<>();
		Fights.Fight planned = Fights.get(fight);
		search.start(FightSearch.Job.builder().data(data).account(account).fight(planned).party(planned.isRaid() ? 4 : 1)
			.raidLevel(300).switchSlots(planned.isRaid() ? FightPlanner.DEFAULT_RAID_SLOTS : FightPlanner.DEFAULT_SWITCH_SLOTS)
			.build(),
			gen -> new FightSearch.Listener()
			{
				@Override
				public void progress(double fraction)
				{
				}

				@Override
				public void done(FightPlanner.Result result)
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

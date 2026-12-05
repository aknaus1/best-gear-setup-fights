package com.bestgearsetupfights.ui;

import static org.junit.Assert.*;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.*;
import java.util.*;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.laf.RuneLiteLAF;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.BeforeClass;
import org.junit.Test;

/** The panel fits RuneLite's 225 px side panel, alone and inside Best Gear Setup's, for every fight. */
public class PanelLayoutTest
{
	/** The side panel's width inside its padding. */
	private static final int WIDTH = PluginPanel.PANEL_WIDTH - 2 * PluginPanel.BORDER_OFFSET;
	/** Best Gear Setup pads its views by 8 px and scrolls them with a scroll bar beside. */
	private static final int HOSTED_WIDTH = 196;
	private static Game data;
	private static FightPlanner.Result queen;

	/** Auto, then each result tab of the classes a target allows. */
	@Test
	public void styleChoicesFollowTheTargetsClasses()
	{
		List<Fights.Target> nylocas = Fights.get("theatre of blood").getGroups().get(2).getTargets();
		assertEquals(Arrays.asList(null, Style.Type.STAB, Style.Type.SLASH, Style.Type.CRUSH), FightsView.styles(nylocas.get(0)));
		assertEquals(Arrays.asList(null, Style.Type.RANGED, Style.Type.ATLATL), FightsView.styles(nylocas.get(1)));
		assertEquals(Arrays.asList(null, Style.Type.MAGIC), FightsView.styles(nylocas.get(2)));
		assertEquals(Style.Type.values().length + 1, FightsView.styles(Fights.get("zulrah").getGroups().get(0).getTargets().get(0)).size());
	}

	@BeforeClass
	public static void plan() throws Exception
	{
		OwnershipRules.init(RuneLiteAPI.GSON);
		// The client's look and feel, so controls take the sizes they have in game.
		SwingUtilities.invokeAndWait(RuneLiteLAF::setup);
		data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		Map<Integer, Long> held = new HashMap<>();
		for (int id : new int[]{4151, 12954, 9185, 9144, 13576, 10551, 2503})
		{
			held.put(id, 1L);
		}
		FightSearch search = Panels.search();
		queen = Panels.plan(search, data, "kalphite queen",
			Account.builder().mode(SearchMode.OWNED_ONLY).owned(OwnedItems.Snapshot.of(held)).build());
		search.stop();
	}

	private static List<String> overflow(FightsView view, int width)
	{
		Panels.layOut(view, width);
		return Panels.overflow(view, width);
	}

	@Test
	public void everyFightsControlsFit() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		saved.put("mode", SearchMode.BUDGET.name());
		SwingUtilities.invokeAndWait(() ->
		{
			FightsView view = new FightsView(Panels.config(saved), Panels.items(data), Panels.saving(saved));
			view.setLoaded();
			for (Fights.Fight fight : Fights.all())
			{
				saved.put("fight", fight.getKey());
				view.rebuild();
				assertEquals(fight.getName(), Collections.emptyList(), overflow(view, WIDTH));
				view.setHosted(true);
				assertEquals(fight.getName() + " hosted", Collections.emptyList(), overflow(view, HOSTED_WIDTH));
				view.setHosted(false);
			}
		});
	}

	/** Each raid's rooms, collapsed and then all opened, alone and hosted. */
	@Test
	public void everyRaidsRoomsFit() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		FightsView[] view = new FightsView[1];
		for (Fights.Fight raid : Fights.raids())
		{
			SwingUtilities.invokeAndWait(() ->
			{
				saved.put("fight", raid.getKey());
				view[0] = new FightsView(Panels.config(saved), Panels.items(data), Panels.saving(saved));
				view[0].setLoaded();
				assertEquals(raid.getName(), Collections.emptyList(), overflow(view[0], WIDTH));
				buttons(view[0]).stream().filter(b -> b.getText().startsWith("+"))
					.forEach(javax.swing.JButton::doClick);
			});
			// The clicks rebuild the view later on the Swing thread.
			SwingUtilities.invokeAndWait(() ->
			{
				assertEquals(raid.getGroups().size(), buttons(view[0]).stream().filter(b -> b.getText().equals("Hide")).count());
				assertEquals(raid.getName() + " open", Collections.emptyList(), overflow(view[0], WIDTH));
				view[0].setHosted(true);
				assertEquals(raid.getName() + " open, hosted", Collections.emptyList(), overflow(view[0], HOSTED_WIDTH));
			});
		}
	}

	/** The fight picker names each fight and raid in full, short enough to read whole when hosted. */
	@Test
	public void thePickerShowsWholeNames() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		List<Fights.Fight> fights = new ArrayList<>(Fights.all());
		fights.addAll(Fights.raids());
		SwingUtilities.invokeAndWait(() ->
		{
			FightsView view = new FightsView(Panels.config(saved), Panels.items(data), Panels.saving(saved));
			view.setLoaded();
			view.setHosted(true);
			for (Fights.Fight fight : fights)
			{
				saved.put("fight", fight.getKey());
				view.rebuild();
				Panels.layOut(view, HOSTED_WIDTH);
				javax.swing.JComboBox<?> picker = picker(view);
				assertEquals(fight.getName(), picker.getSelectedItem());
				assertEquals(fight.getName() + (fight.isRaid() ? " (raid)" : ""), picker.getToolTipText());
				int text = picker.getFontMetrics(picker.getFont()).stringWidth(fight.getName());
				// Room for the arrow button and the editor's insets.
				assertTrue(fight.getName() + " fits", text <= picker.getWidth() - 28);
			}
		});
	}

	private static javax.swing.JComboBox<?> picker(java.awt.Container in)
	{
		for (java.awt.Component c : in.getComponents())
		{
			if (c instanceof javax.swing.JComboBox)
			{
				return (javax.swing.JComboBox<?>) c;
			}
			javax.swing.JComboBox<?> found = c instanceof java.awt.Container ? picker((java.awt.Container) c) : null;
			if (found != null)
			{
				return found;
			}
		}
		return null;
	}

	private static List<javax.swing.JButton> buttons(java.awt.Container in)
	{
		List<javax.swing.JButton> out = new ArrayList<>();
		for (java.awt.Component c : in.getComponents())
		{
			if (c instanceof javax.swing.JButton)
			{
				out.add((javax.swing.JButton) c);
			}
			else if (c instanceof java.awt.Container)
			{
				out.addAll(buttons((java.awt.Container) c));
			}
		}
		return out;
	}

	@Test
	public void aPlannedFightFits() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		saved.put("fight", "kalphite queen");
		SwingUtilities.invokeAndWait(() ->
		{
			FightsView view = new FightsView(Panels.config(saved), Panels.items(data), Panels.saving(saved));
			view.setLoaded();
			view.showResult(queen, Panels.job(Account.builder().build()));
			assertEquals(Collections.emptyList(), overflow(view, WIDTH));
			view.setHosted(true);
			assertEquals(Collections.emptyList(), overflow(view, HOSTED_WIDTH));
		});
	}

	@Test
	public void theStatusLineKeepsItsHeightAndForgettingClearsThePlan() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		saved.put("fight", "kalphite queen");
		SwingUtilities.invokeAndWait(() ->
		{
			FightsView view = new FightsView(Panels.config(saved), Panels.items(data), Panels.saving(saved));
			view.setLoaded();
			view.showResult(queen, Panels.job(Account.builder().build()));
			int top = top(view, "Wear going in");
			assertTrue(top > 0);
			view.showError(null, "x");
			assertEquals("a status line doesn't move what is below it", top, top(view, "Wear going in"));
			view.forget();
			assertEquals("another account's plan is gone", -1, top(view, "Wear going in"));
		});
	}

	@Test
	public void theStatusFollowsThePlanAndForgetsACancelledSearch() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		saved.put("fight", "kalphite queen");
		Fights.Fight queenFight = queen.getFight();
		SwingUtilities.invokeAndWait(() ->
		{
			FightsView view = new FightsView(Panels.config(saved), Panels.items(data), Panels.saving(saved));
			view.setLoaded();
			plan(view);
			view.showSearching(queenFight, 2, 3);
			view.showProgress(queenFight, 0.5);
			assertTrue(status(view), status(view).contains("Searching 2 of 3"));
			view.showPlanning(queenFight);
			assertTrue(status(view), status(view).contains("Planning the fight"));
			view.showSearching(queenFight, 1, 3);
			view.forget();
			assertFalse(status(view), status(view).contains("Searching"));
			view.showProgress(queenFight, 0.25);
			assertFalse("the cancelled search's progress", status(view).contains("25%"));
			plan(view);
			view.showProgress(queenFight, 0.25);
			assertTrue("a later plan's progress", status(view).contains("25%"));
		});
	}

	/** A plan's status and errors show with its own fight only, escaped. */
	@Test
	public void theStatusBelongsToItsFight() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		saved.put("fight", "kalphite queen");
		Fights.Fight queenFight = queen.getFight();
		SwingUtilities.invokeAndWait(() ->
		{
			FightsView view = new FightsView(Panels.config(saved), Panels.items(data), Panels.saving(saved));
			view.setLoaded();
			plan(view);
			view.showSearching(queenFight, 3, 12);
			saved.put("fight", "zulrah");
			view.rebuild();
			assertFalse(status(view), status(view).contains("Searching"));
			view.showSearching(Fights.get("zulrah"), 1, 2);
			assertFalse("not zulrah's plan", status(view).contains("Searching"));
			view.showError(queenFight, "the budget \"<b>\" isn't an amount");
			assertTrue(status(view), status(view).contains("&nbsp;"));
			saved.put("fight", "kalphite queen");
			view.rebuild();
			assertTrue(status(view), status(view).contains("failed: the budget \"&lt;b&gt;\""));
		});
	}

	/** A change to a common setting leaves other planned fights stale: planned again when shown, not shown stale. */
	@Test
	public void staleFightsArePlannedAgainWhenShown() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		List<String> plans = new ArrayList<>();
		saved.put("fight", "kalphite queen");
		SwingUtilities.invokeAndWait(() ->
		{
			FightsView view = new FightsView(Panels.config(saved), Panels.items(data), Panels.saving(saved, plans));
			view.setLoaded();
			plan(view);
			view.showResult(queen, Panels.job(Account.builder().build()));
			saved.put("fight", "zulrah");
			view.rebuild();
			// Saved from the config panel while Zulrah, never planned, is shown.
			saved.put("maxSwitches", "5");
			view.reload();
			view.replan();
			assertEquals(Collections.singletonList("kalphite queen"), plans);
			saved.put("fight", "kalphite queen");
			view.rebuild();
			assertEquals(Arrays.asList("kalphite queen", "kalphite queen"), plans);
			assertEquals("the stale plan isn't shown", -1, top(view, "Wear going in"));
			view.showResult(queen, Panels.job(Account.builder().build()));
			view.rebuild();
			assertEquals("nothing changed", 2, plans.size());
			saved.put("onTask", "true");
			view.reload();
			assertEquals("a config panel change plans the shown fight again", 3, plans.size());
			view.replan();
			assertEquals("so do Best Gear Setup's items", 4, plans.size());
		});
	}

	@Test
	public void emptyPlansAndAssumptionsReadClearly() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		saved.put("fight", "kalphite queen");
		SwingUtilities.invokeAndWait(() ->
		{
			FightsView view = new FightsView(Panels.config(saved), Panels.items(data), Panels.saving(saved));
			view.setLoaded();
			view.showResult(queen, Panels.job(Account.builder().bankKnown(false).build()));
			String shown = String.join("\n", texts(view));
			assertTrue(shown, shown.contains("Open your bank once"));
			assertTrue(shown, shown.contains("Mode: Owned items only. Assumes the strongest prayers"));
			view.showResult(queen, Panels.job(Account.builder().bankKnown(false).mode(SearchMode.UNLIMITED).build()));
			assertFalse(String.join("\n", texts(view)).contains("Open your bank once"));
			List<FightPlanner.Row> rows = new ArrayList<>(queen.getRows());
			rows.add(new FightPlanner.Row("Unhurt", "x", null, 4, null, null, null, Collections.emptyList(), Double.POSITIVE_INFINITY));
			view.showResult(new FightPlanner.Result(queen.getFight(), null, queen.getWorn(), queen.getCarried(), queen.getSlots(),
				queen.getSlotLimit(), rows, queen.getSpecs(), queen.getEnergy(), queen.getNotes(), queen.getGroups()),
				Panels.job(Account.builder().build()));
			shown = String.join("\n", texts(view));
			assertTrue(shown, shown.contains("per kill, leaving out 1 target nothing damages; switches take"));
			view.showResult(new FightPlanner.Result(queen.getFight(), null, null, Collections.emptyList(), 0, 8,
				Collections.emptyList(), Collections.emptyList(), 0, Collections.emptyList(), Collections.emptyList()),
				Panels.job(Account.builder().build()));
			shown = String.join("\n", texts(view));
			assertTrue(shown, shown.contains("No setup the plan may use damages this fight. Its Mode (Owned items only)"));
			assertFalse(shown, shown.contains("Total"));
			Fights.Fight tob = Fights.get("theatre of blood");
			saved.put("fight", tob.getKey());
			view.showResult(new FightPlanner.Result(tob, null, null, Collections.emptyList(), 0, 8, Collections.emptyList(),
				Collections.emptyList(), 0, Collections.singletonList("Every group is left out."), Collections.emptyList()),
				Panels.job(Account.builder().build()));
			view.rebuild();
			shown = String.join("\n", texts(view));
			assertTrue(shown, shown.contains("Every room is unticked"));
			assertFalse(shown, shown.contains("Raid total") || shown.contains("left out"));
			assertEquals(Collections.emptyList(), overflow(view, WIDTH));
		});
	}

	/** The Slayer task tick for bosses not fought only on a task, the Wilderness limit for Wilderness bosses. */
	@Test
	public void taskAndWildernessControlsShowWhereTheyApply() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightsView view = new FightsView(Panels.config(saved), Panels.items(data), Panels.saving(saved));
			for (String fight : new String[]{"zulrah", "alchemical hydra", "vet'ion", "theatre of blood"})
			{
				saved.put("fight", fight);
				view.rebuild();
				List<String> shown = texts(view);
				assertEquals(fight, !Fights.get(fight).isTask() && !Fights.get(fight).isRaid(), shown.contains("On a Slayer task"));
				assertEquals(fight, Fights.get(fight).isWilderness(), shown.contains("Wilderness items risked"));
			}
		});
	}

	/** Party size stays within what each raid allows, whatever was saved. */
	@Test
	public void partySizeIsClampedPerRaid() throws Exception
	{
		assertEquals(5, FightsView.party(Fights.get("theatre of blood"), 8));
		assertEquals(8, FightsView.party(Fights.get("tombs of amascut"), 100));
		assertEquals(100, FightsView.party(Fights.get("chambers of xeric"), 100));
		assertEquals(1, FightsView.party(Fights.get("zulrah"), 0));
		Map<String, String> saved = new HashMap<>();
		saved.put("fight", "theatre of blood");
		saved.put("partySize", "500");
		SwingUtilities.invokeAndWait(() ->
		{
			FightsView view = new FightsView(Panels.config(saved), Panels.items(data), Panels.saving(saved));
			assertEquals(5, spinner(view).getValue());
			assertEquals(5, ((javax.swing.SpinnerNumberModel) spinner(view).getModel()).getMaximum());
		});
	}

	/** Click the plan button. */
	private static void plan(FightsView view)
	{
		buttons(view).stream().filter(b -> b.getText().startsWith("Plan the")).findFirst().get().doClick();
	}

	private static javax.swing.JSpinner spinner(java.awt.Container in)
	{
		for (java.awt.Component c : in.getComponents())
		{
			javax.swing.JSpinner found = c instanceof javax.swing.JSpinner ? (javax.swing.JSpinner) c
				: c instanceof java.awt.Container ? spinner((java.awt.Container) c) : null;
			if (found != null)
			{
				return found;
			}
		}
		return null;
	}

	/** Every label's and button's text, HTML taken out. */
	private static List<String> texts(java.awt.Container in)
	{
		List<String> out = new ArrayList<>();
		for (java.awt.Component c : in.getComponents())
		{
			String text = c instanceof javax.swing.JLabel ? ((javax.swing.JLabel) c).getText()
				: c instanceof javax.swing.AbstractButton ? ((javax.swing.AbstractButton) c).getText() : null;
			if (text != null)
			{
				out.add(text.replaceAll("<[^>]*>", ""));
			}
			if (c instanceof java.awt.Container)
			{
				out.addAll(texts((java.awt.Container) c));
			}
		}
		return out;
	}

	/** The status line's text: the first wrapped label, above the result and the tip. */
	private static String status(FightsView view)
	{
		Panels.layOut(view, WIDTH);
		return status(view, view);
	}

	private static String status(FightsView view, java.awt.Container in)
	{
		for (java.awt.Component c : in.getComponents())
		{
			String text = c instanceof javax.swing.JLabel ? ((javax.swing.JLabel) c).getText() : null;
			if (text != null && text.startsWith("<html>"))
			{
				return text;
			}
			String found = c instanceof java.awt.Container ? status(view, (java.awt.Container) c) : null;
			if (found != null)
			{
				return found;
			}
		}
		return null;
	}

	/** Where the label with this text starts in the laid-out view, or -1 without one. */
	private static int top(FightsView view, String text)
	{
		Panels.layOut(view, WIDTH);
		return top(view, view, text);
	}

	private static int top(FightsView view, java.awt.Container in, String text)
	{
		for (java.awt.Component c : in.getComponents())
		{
			if (c instanceof javax.swing.JLabel && text.equals(((javax.swing.JLabel) c).getText()))
			{
				return SwingUtilities.convertPoint(in, c.getLocation(), view).y;
			}
			int found = c instanceof java.awt.Container ? top(view, (java.awt.Container) c, text) : -1;
			if (found >= 0)
			{
				return found;
			}
		}
		return -1;
	}

	@Test
	public void timesReadEasily()
	{
		assertEquals("42.3s", ResultView.time(42.26));
		assertEquals("1m 00s", ResultView.time(59.96));
		assertEquals("2m 05s", ResultView.time(125.2));
		assertEquals("no damage", ResultView.time(Double.POSITIVE_INFINITY));
	}
}

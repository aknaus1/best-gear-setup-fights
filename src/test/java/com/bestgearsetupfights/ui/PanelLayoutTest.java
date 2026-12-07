package com.bestgearsetupfights.ui;

import static org.junit.Assert.*;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.*;
import java.awt.Component;
import java.awt.Container;
import java.util.*;
import javax.swing.*;
import javax.swing.text.JTextComponent;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.laf.RuneLiteLAF;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * The fight plan section and this plugin's own panel fit RuneLite's 225 px side panel, alone and inside Best Gear
 * Setup's, for every fight.
 */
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
		assertEquals(Arrays.asList(null, Style.Type.STAB, Style.Type.SLASH, Style.Type.CRUSH), FightSection.styles(nylocas.get(0)));
		assertEquals(Arrays.asList(null, Style.Type.RANGED, Style.Type.ATLATL), FightSection.styles(nylocas.get(1)));
		assertEquals(Arrays.asList(null, Style.Type.MAGIC), FightSection.styles(nylocas.get(2)));
		assertEquals(Style.Type.values().length + 1, FightSection.styles(Fights.get("zulrah").getGroups().get(0).getTargets().get(0)).size());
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

	private static List<String> overflow(Component view, int width)
	{
		Panels.layOut(view, width);
		return Panels.overflow(view, width);
	}

	/**
	 * Every page of every fight's section, alone and as Best Gear Setup shows it, each as tall as the others; the party
	 * size shows there with the going-in gear for fights it scales.
	 */
	@Test
	public void everyFightsPagesFit() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			for (Fights.Fight fight : Fights.all())
			{
				view.setHosted(false);
				view.setFight(fight, -1);
				assertTrue(view.isVisible());
				assertNull("the party size is among this plugin's own settings", named(view, "partySize"));
				// The going-in gear, then a page for each target.
				int pages = 1 + fight.getGroups().stream().mapToInt(g -> g.getTargets().size()).sum();
				assertFalse(fight.getName() + " starts at its first page", named(view, "pagePrev").isEnabled());
				assertEquals("Going in", text(view, "pageTitle"));
				int height = -1;
				int hostedHeight = -1;
				for (int page = 1; ; page++)
				{
					String at = fight.getName() + " page " + page;
					assertEquals(at, page + " of " + pages, text(view, "pagePosition"));
					view.setHosted(false);
					assertEquals(at, Collections.emptyList(), overflow(view, WIDTH));
					height = sameHeight(at, height, view, WIDTH);
					view.setHosted(true);
					assertEquals(at + " hosted", Collections.emptyList(), overflow(view, HOSTED_WIDTH));
					hostedHeight = sameHeight(at + " hosted", hostedHeight, view, HOSTED_WIDTH);
					assertEquals(at, page == 1 && !fight.isRaid() && fight.isPartySized(), named(view, "partySize") != null);
					assertEquals(at, page == 1, named(view, "fightMax") != null);
					assertEquals(at, page > 1 && fight.isRaid(), find(view, "include") != null);
					if (!named(view, "pageNext").isEnabled())
					{
						assertEquals(fight.getName() + " has a page for each target", pages, page);
						break;
					}
					((AbstractButton) named(view, "pageNext")).doClick();
				}
			}
		});
	}

	/** The section's height at this width, which is the last page's unless that is -1. */
	private static int sameHeight(String at, int before, Component view, int width)
	{
		// Again once wrapped text has its width, as the client's revalidation does.
		for (int pass = 0; pass < 3; pass++)
		{
			Panels.layOut(view, width);
		}
		if (before >= 0)
		{
			assertEquals(at + " is as tall as the page before", before, view.getHeight());
		}
		return view.getHeight();
	}

	/** The arrows step from the going-in gear through a fight's phases, one page each with only its own controls, and stop at the ends. */
	@Test
	public void theArrowsStepThroughThePhases() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(new HashMap<>(), data);
			Fights.Fight zulrah = Fights.get("zulrah");
			List<Fights.Target> phases = zulrah.getGroups().get(0).getTargets();
			view.setFight(zulrah, -1);
			assertEquals("Going in", text(view, "pageTitle"));
			assertNotNull(named(view, "fightMax"));
			assertNull(named(view, "max0"));
			assertFalse(named(view, "pagePrev").isEnabled());
			((AbstractButton) named(view, "pagePrev")).doClick();
			assertEquals("Going in", text(view, "pageTitle"));
			((AbstractButton) named(view, "pageNext")).doClick();
			assertEquals(phases.get(0).getLabel(), text(view, "pageTitle"));
			assertNull(named(view, "fightMax"));
			assertNotNull(named(view, "max0"));
			assertNull(named(view, "max1"));
			((AbstractButton) named(view, "pageNext")).doClick();
			assertEquals(phases.get(1).getLabel(), text(view, "pageTitle"));
			assertEquals("3 of " + (phases.size() + 1), text(view, "pagePosition"));
			assertNull(named(view, "max0"));
			assertNotNull(named(view, "max1"));
			assertTrue(named(view, "pagePrev").isEnabled());
			for (int i = 2; i < phases.size(); i++)
			{
				((AbstractButton) named(view, "pageNext")).doClick();
			}
			assertEquals(phases.get(phases.size() - 1).getLabel(), text(view, "pageTitle"));
			assertFalse(named(view, "pageNext").isEnabled());
			((AbstractButton) named(view, "pagePrev")).doClick();
			assertEquals(phases.get(phases.size() - 2).getLabel(), text(view, "pageTitle"));
			assertEquals(1, count(view, "pager"));
		});
	}

	/** A raid's pager starts at the searched target's room, names a target within its room, and carries the room's controls. */
	@Test
	public void aRaidStartsAtTheSearchedRoom() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(new HashMap<>(), data);
			Fights.Fight raid = Fights.get("theatre of blood");
			view.setFight(raid, 3);
			assertEquals(raid.getGroups().get(3).getLabel(), text(view, "pageTitle"));
			assertNotNull(named(view, "include3"));
			assertNotNull(named(view, "roomMax3"));
			assertTrue(named(view, "pagePrev").isEnabled());
			// Back into the Nylocas room, which has a page for each of its targets.
			Fights.Group nylocas = raid.getGroups().get(2);
			for (int i = nylocas.getTargets().size() - 1; i >= 0; i--)
			{
				((AbstractButton) named(view, "pagePrev")).doClick();
				assertEquals(nylocas.getLabel() + " \u00b7 " + nylocas.getTargets().get(i).getLabel(), text(view, "pageTitle"));
				assertNotNull(named(view, "include2"));
				assertNotNull(named(view, "roomMax2"));
				assertNull(named(view, "include3"));
			}
			// Without a searched target it starts with the going-in gear.
			view.setFight(raid, -1);
			assertEquals("Going in", text(view, "pageTitle"));
			assertFalse(named(view, "pagePrev").isEnabled());
			((AbstractButton) named(view, "pageNext")).doClick();
			assertEquals(raid.getGroups().get(0).getLabel(), text(view, "pageTitle"));
		});
	}

	/** The page stays when the section is drawn again, a plan is made again or a room is left out; another search moves it. */
	@Test
	public void thePageStaysAsItWasLeft() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		FightSection[] view = new FightSection[1];
		Fights.Fight raid = Fights.get("theatre of blood");
		String second = raid.getGroups().get(2).getLabel() + " \u00b7 " + raid.getGroups().get(2).getTargets().get(1).getLabel();
		// The target's place among all of the raid's, which its choices are saved by.
		int index = raid.getGroups().get(0).getTargets().size() + raid.getGroups().get(1).getTargets().size() + 1;
		SwingUtilities.invokeAndWait(() ->
		{
			view[0] = Panels.section(saved, data);
			view[0].setFight(raid, 3);
			view[0].show(2, 1);
			assertEquals(second, text(view[0], "pageTitle"));
			view[0].render();
			assertEquals(second, text(view[0], "pageTitle"));
			// The same search again, as when a setting changed.
			view[0].setFight(raid, 3);
			view[0].plan();
			assertEquals(second, text(view[0], "pageTitle"));
			((JComboBox<?>) named(view[0], "max" + index)).setSelectedIndex(2);
		});
		SwingUtilities.invokeAndWait(() ->
		{
			assertEquals(Integer.valueOf(1), view[0].choices().getMaxSwitches().get(index));
			assertEquals(second, text(view[0], "pageTitle"));
			((AbstractButton) named(view[0], "include2")).doClick();
		});
		SwingUtilities.invokeAndWait(() ->
		{
			// A room left out is one page.
			assertEquals(raid.getGroups().get(2).getLabel(), text(view[0], "pageTitle"));
			assertTrue(text(view[0], "pagePosition").endsWith("skipped"));
			assertNull(named(view[0], "max" + index));
			assertNotNull(named(view[0], "include2"));
			view[0].setFight(raid, 4);
			assertEquals(raid.getGroups().get(4).getLabel(), text(view[0], "pageTitle"));
			view[0].setFight(Fights.get("zulrah"), -1);
			assertTrue(text(view[0], "pagePosition").startsWith("1 of "));
		});
	}

	/** This plugin's own panel: its picker names every fight and raid in full, and its controls fit. */
	@Test
	public void theOwnPanelFitsAndItsPickerShowsWholeNames() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		saved.put("mode", SearchMode.BUDGET.name());
		List<Fights.Fight> fights = new ArrayList<>(Fights.all());
		fights.addAll(Fights.raids());
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			FightsPanel panel = new FightsPanel(Panels.config(saved), view, Panels.saving(saved));
			assertFalse("no plans before the data loaded", ((JButton) named(panel, "plan")).isEnabled());
			panel.setLoaded();
			JComboBox<?> picker = (JComboBox<?>) named(panel, "fight");
			assertEquals(fights.size(), picker.getItemCount());
			assertTrue(named(panel, "budget").isShowing() || named(panel, "budget").getParent().isVisible());
			for (int i = 0; i < fights.size(); i++)
			{
				Fights.Fight fight = fights.get(i);
				picker.setSelectedIndex(i);
				assertEquals(fight.getKey(), saved.get("fight"));
				assertSame(fight, view.getFight());
				assertEquals(fight.isRaid() ? "Plan raid" : "Plan fight", ((JButton) named(panel, "plan")).getText());
				Panels.layOut(panel, PluginPanel.PANEL_WIDTH);
				assertEquals(fight.getName(), Collections.emptyList(), Panels.overflow(panel, PluginPanel.PANEL_WIDTH));
				int text = picker.getFontMetrics(picker.getFont()).stringWidth(fight.getName());
				// Room for the arrow button and the editor's insets.
				assertTrue(fight.getName() + " fits", text <= picker.getWidth() - 28);
			}
			((JButton) named(panel, "plan")).doClick();
			assertEquals("1", saved.get("plans"));
		});
	}

	@Test
	public void aPlannedFightFits() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			view.setFight(Fights.get("kalphite queen"), -1);
			view.showResult(queen, com.bestgearsetupfights.plan.FightSearch.Job.builder().account(Account.builder().build()).build());
			assertNotNull(named(view, "styleTabs"));
			assertEquals(Collections.emptyList(), overflow(view, WIDTH));
			view.setHosted(true);
			assertEquals(Collections.emptyList(), overflow(view, HOSTED_WIDTH));
		});
	}

	/**
	 * Every page is Best Gear Setup's own result view: the going-in setup first with what is carried, then each phase's
	 * setup under its style tabs, with its switches named. The section is as tall on every page.
	 */
	@Test
	public void theResultFollowsThePageAtOneHeight() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(new HashMap<>(), data);
			view.setFight(Fights.get("kalphite queen"), -1);
			view.showResult(queen, com.bestgearsetupfights.plan.FightSearch.Job.builder().account(Account.builder().build()).build());
			assertSame(queen, view.getResult());
			assertEquals("one style tab for the gear going in", 1, ((Container) named(view, "styleTabs")).getComponentCount());
			assertNotNull(named(view, "statsToggle"));
			assertFalse("only Best Gear Setup's own line over the result", String.join("\n", texts(view)).contains("Switch slots: "));
			openDetails(view);
			assertTrue(String.join("\n", texts(view)).contains("Switch slots: " + queen.getSlots() + " of "));
			assertEquals(!queen.getCarried().isEmpty(), named(view, "carried") != null);
			assertTrue(text(view, "pagePosition").endsWith(FightSection.time(queen.getTotalSeconds())));
			int height = sameHeight("going in", -1, view, WIDTH);
			view.setHosted(true);
			int hostedHeight = sameHeight("going in hosted", -1, view, HOSTED_WIDTH);
			int switching = 0;
			for (int i = 0; i < queen.getRows().size(); i++)
			{
				FightPlanner.Row row = queen.getRows().get(i);
				view.show(0, i);
				assertEquals(row.getLabel(), text(view, "pageTitle"));
				assertNotNull(row.getStats());
				assertNotNull(named(view, "styleTabs"));
				assertNotNull(named(view, "statsToggle"));
				assertNull(named(view, "carried"));
				String shown = String.join("\n", texts(view));
				assertTrue(row.getLabel(), shown.contains("Defence: <b>"));
				assertTrue(row.getLabel(), shown.contains(row.getSwitchedIn().isEmpty() ? "As worn going in"
					: row.getSwitchedIn().size() + " of " + row.getMaxSwitches() + " switches: "));
				assertTrue(row.getLabel(), shown.contains("Cost: "));
				switching += row.getSwitchedIn().isEmpty() ? 0 : 1;
				assertTrue(text(view, "pagePosition").endsWith(FightSection.time(row.getSeconds())));
				assertEquals(Collections.emptyList(), overflow(view, HOSTED_WIDTH));
				hostedHeight = sameHeight(row.getLabel() + " hosted", hostedHeight, view, HOSTED_WIDTH);
				view.setHosted(false);
				height = sameHeight(row.getLabel(), height, view, WIDTH);
				view.setHosted(true);
			}
			assertTrue("the plan switches for a phase", switching > 0);
		});
	}

	/** A style tab clicked on a phase's page is that phase's style, and Auto gives it back to the plan. */
	@Test
	public void aStyleTabPicksThePhasesStyle() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		FightSection[] view = new FightSection[1];
		SwingUtilities.invokeAndWait(() ->
		{
			view[0] = Panels.section(saved, data);
			view[0].setFight(Fights.get("kalphite queen"), -1);
			view[0].plan();
			view[0].showResult(queen, com.bestgearsetupfights.plan.FightSearch.Job.builder().account(Account.builder().build()).build());
			view[0].show(0, 0);
			assertNull(named(view[0], "auto0"));
			Container tabs = (Container) named(view[0], "styleTabs");
			assertTrue("a tab for each style found", tabs.getComponentCount() > 1);
			click(tabs.getComponent(tabs.getComponentCount() - 1));
			assertNotNull(view[0].choices().getStyles().get(0));
			assertEquals("planned again with it", "2", saved.get("plans"));
			view[0].showResult(queen, com.bestgearsetupfights.plan.FightSearch.Job.builder().account(Account.builder().build()).build());
			assertEquals("Auto", ((JLabel) named(view[0], "auto0")).getText());
			click(named(view[0], "auto0"));
			assertNull(view[0].choices().getStyles().get(0));
			assertEquals("3", saved.get("plans"));
		});
		SwingUtilities.invokeAndWait(() -> assertNull(named(view[0], "auto0")));
	}

	/** Unfolds the Search details, which every page then shows. */
	private static boolean openDetails(Container in)
	{
		for (Component c : in.getComponents())
		{
			if (c instanceof javax.swing.JButton && "Search details".equals(((javax.swing.JButton) c).getText()))
			{
				((javax.swing.JButton) c).doClick();
				return true;
			}
			if (c instanceof Container && c.isVisible() && openDetails((Container) c))
			{
				return true;
			}
		}
		return false;
	}

	private static void click(Component c)
	{
		java.awt.event.MouseEvent click = new java.awt.event.MouseEvent(c, java.awt.event.MouseEvent.MOUSE_CLICKED, 0, 0, 1, 1, 1, false);
		for (java.awt.event.MouseListener listener : c.getMouseListeners())
		{
			listener.mouseClicked(click);
		}
	}

	/** Nothing shows for a target that isn't a fight, and another fight starts without the last one's plan. */
	@Test
	public void theSectionHidesWithoutAFightAndDropsAnotherFightsPlan() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			assertFalse(view.isVisible());
			view.plan();
			assertNull("nothing to plan", saved.get("plans"));
			view.setFight(Fights.get("kalphite queen"), -1);
			view.plan();
			assertEquals("1", saved.get("plans"));
			view.showResult(queen, com.bestgearsetupfights.plan.FightSearch.Job.builder().account(Account.builder().build()).build());
			view.replan();
			assertEquals("2", saved.get("plans"));
			view.setFight(Fights.get("kalphite queen"), -1);
			assertNotNull("the same fight keeps its plan", named(view, "styleTabs"));
			view.setFight(Fights.get("zulrah"), -1);
			assertNull(named(view, "styleTabs"));
			view.replan();
			assertEquals("not planned until asked", "2", saved.get("plans"));
			view.showResult(queen, com.bestgearsetupfights.plan.FightSearch.Job.builder().account(Account.builder().build()).build());
			assertNull("a late plan of another fight", named(view, "styleTabs"));
			view.setFight(null, -1);
			assertFalse(view.isVisible());
		});
	}

	@Test
	public void forgettingClearsThePlan() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			view.setFight(Fights.get("kalphite queen"), -1);
			view.plan();
			view.showResult(queen, com.bestgearsetupfights.plan.FightSearch.Job.builder().account(Account.builder().build()).build());
			assertFalse("no status with a plan", named(view, "fightStatus").isVisible());
			view.showError("x");
			assertTrue(texts(view).contains("The plan failed: x"));
			assertNotNull("the plan stays under an error", named(view, "styleTabs"));
			view.forget();
			assertNull("another account's plan is gone", named(view, "styleTabs"));
			view.replan();
			assertEquals("nor planned again", "1", saved.get("plans"));
		});
	}

	@Test
	public void theStatusFollowsThePlan() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			view.setFight(Fights.get("kalphite queen"), -1);
			assertFalse(named(view, "fightStatus").isVisible());
			view.showLoading();
			assertTrue(texts(view).contains("Loading game data..."));
			assertFalse(named(view, "fightProgress").isVisible());
			view.showSearching(2, 3);
			view.showProgress(0.5);
			assertTrue(texts(view).contains("Search 2 of 3"));
			assertEquals(50, ((JProgressBar) named(view, "fightProgress")).getValue());
			view.showPlanning();
			assertTrue(texts(view).contains("Planning from the searches..."));
			view.showSearching(1, 3);
			view.forget();
			assertFalse(named(view, "fightStatus").isVisible());
			view.showProgress(0.25);
			assertTrue("a later plan's progress, not the cancelled search", texts(view).contains("Searching the targets"));
			assertEquals(25, ((JProgressBar) named(view, "fightProgress")).getValue());
			// A redraw keeps the status.
			view.render();
			assertTrue(texts(view).contains("Searching the targets"));
		});
	}

	/** A choice made on a page is saved for the fight and plans a planned fight again. */
	@Test
	public void aPhasesChoiceIsSavedAndPlansAgain() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			view.setFight(Fights.get("zulrah"), -1);
			view.show(0, 1);
			((JComboBox<?>) named(view, "max1")).setSelectedIndex(3);
			assertEquals(Integer.valueOf(2), view.choices().getMaxSwitches().get(1));
			assertNull("not planned until asked", saved.get("plans"));
			view.plan();
			view.show(0, 0);
			((JComboBox<?>) named(view, "max0")).setSelectedIndex(2);
			assertEquals(Integer.valueOf(1), view.choices().getMaxSwitches().get(0));
			assertEquals("2", saved.get("plans"));
			view.show(-1, 0);
			((JComboBox<?>) named(view, "fightMax")).setSelectedIndex(1);
			assertEquals(Integer.valueOf(0), view.choices().getBoss());
		});
		SwingUtilities.invokeAndWait(() -> { });
	}

	/** The settings card: Best Gear Setup's holds only what it doesn't supply itself. */
	@Test
	public void theSettingsSaveAndCountWhatChanged() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightSettings hosted = new FightSettings(Panels.config(saved), Panels.saving(saved), false);
			assertNull(named(hosted, "partySize"));
			assertNull(named(hosted, "challengeMode"));
			assertEquals(0, hosted.changed());
			((JSpinner) named(hosted, "raidSwitchSlots")).setValue(12);
			assertEquals("12", saved.get("raidSwitchSlots"));
			assertEquals(1, hosted.changed());
			assertEquals(Collections.emptyList(), overflow(hosted, HOSTED_WIDTH - 12));

			FightSettings own = new FightSettings(Panels.config(saved), Panels.saving(saved), true);
			assertEquals(12, ((JSpinner) named(own, "raidSwitchSlots")).getValue());
			assertNotNull(named(own, "partySize"));
			saved.put("maxSwitches", "3");
			saved.remove("raidSwitchSlots");
			own.reload();
			assertEquals(3, ((JSpinner) named(own, "maxSwitches")).getValue());
			assertEquals(1, own.changed());
			assertFalse("showing a setting doesn't save it", saved.containsKey("raidSwitchSlots"));
			assertEquals(Collections.emptyList(), overflow(own, WIDTH - 12));
		});
	}

	/** A label's text, or what a drop-down shows. */
	private static String text(Container in, String name)
	{
		Component c = named(in, name);
		return c instanceof JComboBox ? String.valueOf(((JComboBox<?>) c).getSelectedItem()) : ((JLabel) c).getText();
	}

	/** A page of the pager that isn't the one showing; the pager holds them all, to keep its height. */
	private static boolean turned(Component c)
	{
		return !c.isVisible() && c.getName() != null && c.getName().matches("page\\d+");
	}

	/** The first component on the page showing whose name starts with this. */
	private static Component find(Container in, String prefix)
	{
		for (Component c : in.getComponents())
		{
			Component found = turned(c) ? null : c.getName() != null && c.getName().startsWith(prefix) ? c
				: c instanceof Container ? find((Container) c, prefix) : null;
			if (found != null)
			{
				return found;
			}
		}
		return null;
	}

	/** How many components on the page showing have a name starting with this. */
	private static int count(Container in, String prefix)
	{
		int count = 0;
		for (Component c : in.getComponents())
		{
			count += turned(c) ? 0 : (c.getName() != null && c.getName().startsWith(prefix) ? 1 : 0)
				+ (c instanceof Container ? count((Container) c, prefix) : 0);
		}
		return count;
	}

	/** The component of this name, on the page showing if it is in the pager. */
	static Component named(Container in, String name)
	{
		for (Component c : in.getComponents())
		{
			if (turned(c))
			{
				continue;
			}
			if (name.equals(c.getName()))
			{
				return c;
			}
			Component found = c instanceof Container ? named((Container) c, name) : null;
			if (found != null)
			{
				return found;
			}
		}
		return null;
	}

	/** The text of every label and text area shown. */
	static List<String> texts(Container in)
	{
		List<String> out = new ArrayList<>();
		for (Component c : in.getComponents())
		{
			if (!c.isVisible())
			{
				continue;
			}
			if (c instanceof JLabel && ((JLabel) c).getText() != null)
			{
				out.add(((JLabel) c).getText());
			}
			else if (c instanceof JTextComponent)
			{
				out.add(((JTextComponent) c).getText());
			}
			if (c instanceof Container)
			{
				out.addAll(texts((Container) c));
			}
		}
		return out;
	}

	/** What an empty plan, an unread bank and the plan's assumptions say. */
	@Test
	public void emptyPlansAndAssumptionsReadClearly() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			view.setFight(Fights.get("kalphite queen"), -1);
			view.showResult(queen, Panels.job(Account.builder().bankKnown(false).build()));
			assertTrue(((JLabel) named(view, "fightWarnings")).getText().contains("Open your bank once"));
			String details = ((JLabel) named(view, "searchDetails")).getText();
			assertTrue(details, details.contains("Mode: Owned items only. Assumes the strongest prayers"));
			view.showResult(queen, Panels.job(Account.builder().bankKnown(false).mode(SearchMode.UNLIMITED).build()));
			assertNull("nothing a bank would add", named(view, "fightWarnings"));
			List<FightPlanner.Row> rows = new ArrayList<>(queen.getRows());
			rows.add(new FightPlanner.Row("Unhurt", "x", null, 4, null, null, null, Collections.emptyList(), Double.POSITIVE_INFINITY, null, null));
			view.showResult(new FightPlanner.Result(queen.getFight(), null, queen.getWorn(), queen.getCarried(), queen.getSlots(),
				queen.getSlotLimit(), rows, queen.getSpecs(), queen.getEnergy(), queen.getNotes(), queen.getGroups()),
				Panels.job(Account.builder().build()));
			details = ((JLabel) named(view, "searchDetails")).getText();
			assertTrue(details, details.contains(", leaving out 1 target nothing damages"));
			view.showResult(new FightPlanner.Result(queen.getFight(), null, null, Collections.emptyList(), 0, 8,
				Collections.emptyList(), Collections.emptyList(), 0, Collections.emptyList(), Collections.emptyList()),
				Panels.job(Account.builder().build()));
			assertTrue(said(view, "Nothing the plan may use damages its targets. Its Mode (Owned items only)"));
			Fights.Fight tob = Fights.get("theatre of blood");
			view.setFight(tob, -1);
			view.showResult(new FightPlanner.Result(tob, null, null, Collections.emptyList(), 0, 8, Collections.emptyList(),
				Collections.emptyList(), 0, Collections.emptyList(), Collections.emptyList()), Panels.job(Account.builder().build()));
			assertTrue(said(view, "Every room is left out"));
			assertEquals(Collections.emptyList(), overflow(view, WIDTH));
		});
	}

	/** Whether any text of the view holds the words. */
	private static boolean said(Component c, String words)
	{
		String text = c instanceof JLabel ? ((JLabel) c).getText() : c instanceof javax.swing.text.JTextComponent
			? ((javax.swing.text.JTextComponent) c).getText() : null;
		if (text != null && text.contains(words))
		{
			return true;
		}
		if (c instanceof Container)
		{
			for (Component child : ((Container) c).getComponents())
			{
				if (said(child, words))
				{
					return true;
				}
			}
		}
		return false;
	}

	/** The Slayer task tick for bosses not fought only on a task, the Wilderness limit for Wilderness bosses. */
	@Test
	public void taskAndWildernessControlsShowWhereTheyApply() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			for (String key : new String[]{"zulrah", "alchemical hydra", "vet'ion", "theatre of blood"})
			{
				Fights.Fight fight = Fights.get(key);
				view.setFight(fight, -1);
				assertEquals(key, !fight.isTask() && !fight.isRaid(), named(view, "onTask") != null);
				assertEquals(key, fight.isWilderness(), named(view, "wildernessItems") != null);
				assertEquals(key, Collections.emptyList(), overflow(view, WIDTH));
				view.setHosted(true);
				assertNull("Best Gear Setup's Slayer task setting decides there", named(view, "onTask"));
				assertNull("and its Wilderness limit", named(view, "wildernessItems"));
				assertEquals(key, Collections.emptyList(), overflow(view, HOSTED_WIDTH));
				view.setHosted(false);
			}
			view.setFight(Fights.get("zulrah"), -1);
			((AbstractButton) named(view, "onTask")).doClick();
			assertEquals("true", saved.get("onTask"));
		});
	}

	/** Party size stays within what each raid allows, whatever was saved. */
	@Test
	public void partySizeIsClampedPerRaid()
	{
		assertEquals(5, FightSection.party(Fights.get("theatre of blood"), 8));
		assertEquals(8, FightSection.party(Fights.get("tombs of amascut"), 100));
		assertEquals(100, FightSection.party(Fights.get("chambers of xeric"), 100));
		assertEquals(1, FightSection.party(Fights.get("zulrah"), 0));
	}

	@Test
	public void timesReadEasily()
	{
		assertEquals("42.3s", FightSection.time(42.26));
		assertEquals("1m 00s", FightSection.time(59.96));
		assertEquals("2m 05s", FightSection.time(125.2));
		assertEquals("no damage", FightSection.time(Double.POSITIVE_INFINITY));
	}
}

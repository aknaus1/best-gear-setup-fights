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

	/** Every fight's section, alone and as Best Gear Setup shows it; the party size shows there for fights it scales. */
	@Test
	public void everyFightsControlsFit() throws Exception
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
				assertEquals(fight.getName(), Collections.emptyList(), overflow(view, WIDTH));
				assertNull("the party size is among this plugin's own settings", named(view, "partySize"));
				view.setHosted(true);
				assertEquals(fight.getName() + " hosted", Collections.emptyList(), overflow(view, HOSTED_WIDTH));
				assertEquals(fight.getName(), fight.isPartySized(), named(view, "partySize") != null);
			}
		});
	}

	/** Each raid's rooms: closed at first but the one with the searched target, then all opened, alone and hosted. */
	@Test
	public void everyRaidsRoomsFit() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			for (Fights.Fight raid : Fights.raids())
			{
				view.setHosted(false);
				view.setFight(raid, 1);
				for (int g = 0; g < raid.getGroups().size(); g++)
				{
					assertEquals(raid.getName() + " room " + g, g == 1, named(view, "room" + g + "Content").isVisible());
				}
				assertEquals(raid.getName(), Collections.emptyList(), overflow(view, WIDTH));
				for (int g = 0; g < raid.getGroups().size(); g++)
				{
					if (g != 1)
					{
						((AbstractButton) named(view, "room" + g + "Toggle")).doClick();
					}
					assertTrue(named(view, "room" + g + "Content").isVisible());
				}
				assertEquals(raid.getName() + " open", Collections.emptyList(), overflow(view, WIDTH));
				view.setHosted(true);
				assertEquals(raid.getName() + " open, hosted", Collections.emptyList(), overflow(view, HOSTED_WIDTH));
			}
		});
	}

	/** A card opened by hand stays open when the section is drawn again. */
	@Test
	public void aCardStaysAsItWasLeft() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		FightSection[] view = new FightSection[1];
		SwingUtilities.invokeAndWait(() ->
		{
			view[0] = Panels.section(saved, data);
			view[0].setFight(Fights.get("theatre of blood"), -1);
			assertFalse(named(view[0], "room3Content").isVisible());
			((AbstractButton) named(view[0], "room3Toggle")).doClick();
		});
		SwingUtilities.invokeAndWait(() ->
		{
			view[0].render();
			assertTrue(named(view[0], "room3Content").isVisible());
			assertFalse(named(view[0], "room2Content").isVisible());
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
			view.showResult(queen, Account.builder().build());
			assertNotNull(named(view, "fightSummary"));
			assertTrue(texts(view).contains("Wear going in"));
			assertEquals(Collections.emptyList(), overflow(view, WIDTH));
			view.setHosted(true);
			assertEquals(Collections.emptyList(), overflow(view, HOSTED_WIDTH));
		});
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
			view.showResult(queen, Account.builder().build());
			view.replan();
			assertEquals("2", saved.get("plans"));
			view.setFight(Fights.get("kalphite queen"), -1);
			assertTrue("the same fight keeps its plan", texts(view).contains("Wear going in"));
			view.setFight(Fights.get("zulrah"), -1);
			assertFalse(texts(view).contains("Wear going in"));
			view.replan();
			assertEquals("not planned until asked", "2", saved.get("plans"));
			view.showResult(queen, Account.builder().build());
			assertFalse("a late plan of another fight", texts(view).contains("Wear going in"));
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
			view.showResult(queen, Account.builder().build());
			assertFalse("no status with a plan", named(view, "fightStatus").isVisible());
			view.showError("x");
			assertTrue(texts(view).contains("The plan failed: x"));
			assertTrue("the plan stays under an error", texts(view).contains("Wear going in"));
			view.forget();
			assertFalse("another account's plan is gone", texts(view).contains("Wear going in"));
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

	/** A choice made in a card is saved for the fight and plans a planned fight again. */
	@Test
	public void aPhasesChoiceIsSavedAndPlansAgain() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			view.setFight(Fights.get("zulrah"), -1);
			((JComboBox<?>) named(view, "max1")).setSelectedIndex(3);
			assertEquals(Integer.valueOf(2), view.choices().getMaxSwitches().get(1));
			assertNull("not planned until asked", saved.get("plans"));
			view.plan();
			((JComboBox<?>) named(view, "style0")).setSelectedIndex(1);
			assertNotNull(view.choices().getStyles().get(0));
			assertEquals("2", saved.get("plans"));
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

	static Component named(Container in, String name)
	{
		for (Component c : in.getComponents())
		{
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

	@Test
	public void timesReadEasily()
	{
		assertEquals("42.3s", FightSection.time(42.26));
		assertEquals("1m 00s", FightSection.time(59.96));
		assertEquals("2m 05s", FightSection.time(125.2));
		assertEquals("no damage", FightSection.time(Double.POSITIVE_INFINITY));
	}
}

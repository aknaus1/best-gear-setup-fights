package com.bestgearsetupfights.ui;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import com.bestgearsetupfights.BestGearSetupPlugin;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Antifire;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.*;
import com.bestgearsetupfights.supplies.RaidPrayer;
import com.bestgearsetupfights.supplies.Supplies;
import java.awt.Component;
import java.awt.Container;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.text.JTextComponent;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.SpriteID;
import net.runelite.client.game.SpriteManager;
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
	@Test
	public void hetUsesTheMiningBracketAndIdentifiesTheBankPick()
	{
		for (int level : new int[]{81, 82, 84, 85, 98, 99})
		{
			var account = Account.builder().modifiers(com.bestgearsetupfights.calc.CombatModifiers.builder()
				.miningLevel(level).build()).owned(com.bestgearsetupfights.account.OwnedItems.Snapshot.of(Map.of(11920, 1L))).build();
			String tip = FightSection.het(account);
			assertTrue(tip, tip.contains("dragon-tier"));
			assertTrue(tip, tip.contains(level < 82 ? "two solo" : level < 85 ? "boost" : level < 99 ? "max 19" : "extra hit"));
		}
	}

	/** The side panel's width inside its padding. */
	private static final int WIDTH = PluginPanel.PANEL_WIDTH - 2 * PluginPanel.BORDER_OFFSET;
	/** Best Gear Setup pads its views by 8 px and scrolls them with a scroll bar beside. */
	private static final int HOSTED_WIDTH = 196;
	private static Game data;
	private static FightPlanner.Result queen;

	@Test
	public void chambersShowsTheKitBeforeOptionalPlanDetails() throws Exception
	{
		var job = Panels.chambers(data, true);
		var search = Panels.search();
		try
		{
			var plan = Panels.plan(search, job);
			assertTrue(plan.tips.toString(), plan.tips.stream().anyMatch(t -> t.startsWith("Team overload doses")));
			SwingUtilities.invokeAndWait(() ->
			{
				for (boolean hosted : new boolean[]{true, false})
				{
					var saved = new HashMap<>(Map.of("choices", Panels.SCOUT));
					var view = Panels.section(saved, data);
					view.setHosted(hosted);
					view.setFight(job.fight, -1);
					view.showResult(plan, job);
					view.show(-1, 0);
					var before = view.layout(false).getInventory();
					var summary = String.join(" ", texts(view));
					assertTrue(summary, summary.contains("Emberlight locked"));
					assertFalse(summary, summary.contains("no usable setup"));
					assertFalse(summary, summary.contains("Meat tree"));
					assertFalse(summary, summary.contains("overload doses"));
					Panels.layOut(view, hosted ? HOSTED_WIDTH : WIDTH);
					assertTrue(SwingUtilities.convertPoint(named(view, "styleTabs"), 0, 0, view).y
						< SwingUtilities.convertPoint(named(view, "carried"), 0, 0, view).y);
					assertTrue(openDetails(view));
					var extra = String.join(" ", texts(view));
					assertTrue(extra, extra.contains("Party size: 23"));
					assertTrue(extra, extra.contains("Team overload doses"));
					assertTrue(extra, extra.contains("Meat tree"));
					assertEquals(List.of(), overflow(view, hosted ? HOSTED_WIDTH : WIDTH));
					view.render();
					assertTrue(String.join(" ", texts(view)).contains("Team overload doses"));
					assertTrue(openDetails(view));
					assertFalse(String.join(" ", texts(view)).contains("Team overload doses"));
					assertEquals(before, view.layout(false).getInventory());
					assertEquals(Panels.SCOUT, saved.get("choices"));
					assertNull(saved.get("plans"));
					assertEquals(List.of(), overflow(view, hosted ? HOSTED_WIDTH : WIDTH));
				}
			});
			var unlocked = Panels.chambers(data, false);
			var complete = Panels.plan(search, unlocked);
			SwingUtilities.invokeAndWait(() ->
			{
				var view = Panels.section(new HashMap<>(Map.of("choices", Panels.SCOUT)), data);
				view.setFight(unlocked.fight, -1);
				view.showResult(complete, unlocked);
				view.show(-1, 0);
				assertNotNull(named(view, "styleTabs"));
				assertFalse(String.join(" ", texts(view)).contains("Emberlight locked"));
			});
		}
		finally
		{
			search.stop();
		}
	}

	@Test
	public void upgradesUpdateOnlyTheMatchingPlanWithoutReplacingControls() throws Exception
	{
		var gear = Account.builder().owned(OwnedItems.Snapshot.of(Map.of(4151, 1L, 11907, 1L, 9185, 1L, 9144, 1L))).build();
		var options = FightChoices.NONE.withManual(true);
		var search = Panels.search();
		try
		{
			var raid = Panels.plan(search, data, "tombs of amascut", gear, options);
			var budget = gear.toBuilder().mode(SearchMode.BUDGET).bankKnown(true).build();
			var job = Panels.job(budget).toBuilder().choices(options.option(Toa.UPGRADES, true)).build();
			SwingUtilities.invokeAndWait(() ->
			{
				var view = Panels.section(new HashMap<>(), data);
				view.setHosted(true);
				view.setFight(raid.getFight(), -1);
				view.showResult(raid, job);
				view.show(-1, 0);
				assertTrue(said(view, "Ranking upgrades"));
				assertFalse(String.join(" ", texts(view)).contains("Ranking upgrades"));
				view.showError("Invalid budget");
				assertFalse(said(view, "Ranking upgrades"));
				view.render();
				assertFalse(said(view, "Ranking upgrades"));
				view.showResult(raid, job);
				var picker = named(view, "pageTitle");
				view.showUpgrades(queen, List.of("Stale purchase"));
				assertFalse(said(view, "Stale purchase"));
				view.showUpgrades(raid, List.of("Purchase comparison"));
				assertSame(picker, named(view, "pageTitle"));
				assertFalse(said(view, "Ranking upgrades"));
				assertFalse(String.join(" ", texts(view)).contains("Purchase comparison"));
				assertTrue(openDetails(view));
				assertTrue(String.join(" ", texts(view)).contains("Purchase comparison"));
				view.render();
				assertTrue(said(view, "Purchase comparison"));
				for (int i = 0; i < 3; i++) Panels.layOut(view, HOSTED_WIDTH);
				assertEquals(List.of(), Panels.overflow(view, HOSTED_WIDTH));
			});
		}
		finally
		{
			search.stop();
		}
	}

	@Test
	public void adrenalineCostGetsItsOwnLineInTheHostedCorePanel() throws Exception
	{
		var held = new HashMap<Integer, Long>();
		for (int id : new int[]{12926, 11230, 25865, 23971, 23975, 23979, 22109, 22981, 19547, 19553, 12002,
			27275, 21018, 21021, 21024, 21295, 13239, 22954, 26219, 1215, 11832, 11834, 11773, 7462})
			held.put(id, 1L);
		var gear = Account.builder().owned(OwnedItems.Snapshot.of(held)).build();
		var options = FightChoices.NONE.withManual(true).option(Toa.ADRENALINE, true);
		var search = Panels.search();
		try
		{
			var raid = Panels.plan(search, data, "tombs of amascut", gear, options);
			SwingUtilities.invokeAndWait(() ->
			{
				var view = Panels.section(new HashMap<>(), data);
				view.setHosted(true);
				view.setFight(raid.getFight(), -1);
				view.showResult(raid, Panels.job(gear).toBuilder().party(4).choices(options).build());
				view.show(5, 3);
				for (int i = 0; i < 3; i++) Panels.layOut(view, HOSTED_WIDTH);
				assertTrue(said(view, "<br>Spec (12.5%)<br>"));
				assertEquals(List.of(), Panels.overflow(view, HOSTED_WIDTH));
			});
		}
		finally
		{
			search.stop();
		}
	}

	@Test
	public void baboonsKeepTheRaidAndFollowBothLevelsOfEachStyle() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(new HashMap<>(), data);
			view.setFight(Fights.get("tombs of amascut"), -1);
			String[] pages = {"Brawlers", "Throwers", "Mages", "Brawlers", "Throwers", "Mages", "Shamans"};
			for (int i = 0; i < pages.length; i++)
			{
				String name = FightPlans.byId(data, 11709 + i).getName();
				assertTrue(name, view.follow(List.of(name), null));
				assertTrue(name, ((JComboBox<?>) named(view, "pageTitle")).getSelectedItem().toString().endsWith(pages[i]));
			}
			for (int id : new int[]{11716, 11717, 11718, 11781})
			{
				String name = FightPlans.byId(data, id).getName();
				assertTrue(name, view.follow(List.of(name), null));
				assertTrue(name, ((JComboBox<?>) named(view, "pageTitle")).getSelectedItem().toString().endsWith("Shamans"));
			}
			assertFalse(view.follow(List.of("abyssal demon"), null));
			view.setFight(Fights.get("zulrah"), -1);
			assertFalse(view.follow(List.of("baboon thrall"), null));
		});
	}

	@Test
	public void encounterTurnsThePagerWithinTheSamePlan() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(new HashMap<>(), data);
			view.setFight(Fights.get("kalphite queen"), -1);
			assertTrue(view.follow(List.of("kalphite queen (airborne)"), null));
			assertEquals("Airborne", ((JComboBox<?>) named(view, "pageTitle")).getSelectedItem());
			assertTrue(view.follow(List.of("kalphite queen (crawling)"), null));
			assertFalse(view.follow(List.of("zulrah (magma)"), null));
			assertEquals("Crawling", ((JComboBox<?>) named(view, "pageTitle")).getSelectedItem());
			view.setFight(Fights.get("the nightmare"), -1);
			assertTrue(view.follow(List.of("totem (phosani's nightmare)", "totem (the nightmare)"), null));
			assertEquals("Totem", ((JComboBox<?>) named(view, "pageTitle")).getSelectedItem());
			view.setFight(Fights.get("tombs of amascut"), -1);
			assertTrue(view.follow(List.of("akkha"), null));
			assertTrue(((JComboBox<?>) named(view, "pageTitle")).getSelectedItem().toString().startsWith("Akkha"));
			assertTrue(view.follow(List.of("akkha's shadow"), null));
			assertTrue(((JComboBox<?>) named(view, "pageTitle")).getSelectedItem().toString().endsWith("Shadows"));
		});
	}

	/** Auto, then each result tab of the classes a target allows. */
	@Test
	public void styleChoicesFollowTheTargetsClasses()
	{
		List<Fights.Target> nylocas = Fights.get("theatre of blood").getGroups().get(2).getTargets();
		assertEquals(Arrays.asList(null, Style.Type.STAB, Style.Type.SLASH, Style.Type.CRUSH), styles(nylocas.get(0)));
		assertEquals(Arrays.asList(null, Style.Type.RANGED, Style.Type.ATLATL), styles(nylocas.get(1)));
		assertEquals(Arrays.asList(null, Style.Type.MAGIC), styles(nylocas.get(2)));
		assertEquals(Style.Type.values().length + 1, styles(Fights.get("zulrah").getGroups().get(0).getTargets().get(0)).size());
	}

	@Test
	public void preventMeleeIsOptionalPerTarget() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(new HashMap<>(), data);
			view.setFight(Fights.get("kalphite queen"), -1);
			((AbstractButton) named(view, "pageNext")).doClick(0);
			((AbstractButton) named(view, "pageNext")).doClick();
			JCheckBox box = (JCheckBox) named(view, "preventMelee0");
			assertFalse(box.isSelected());
			box.doClick();
			assertEquals(Set.of(0), view.choices().getNoMelee());
			box.doClick();
			assertTrue(view.choices().getNoMelee().isEmpty());
		});
		List<Fights.Target> nylocas = Fights.get("theatre of blood").getGroups().get(2).getTargets();
		assertFalse(nylocas.get(0).canPreventMelee());
		assertFalse(nylocas.get(1).canPreventMelee());
	}

	@Test
	public void chambersPacksReservedSuppliesAndPricesTheMysticsSwitch() throws Exception
	{
		var cox = Fights.get("chambers of xeric");
		var route = FightChoices.NONE.cox("No prep", 1).cox("Supplies", 2).cox("Muttadiles", 1)
			.cox("Team role", 3);
		for (var room : cox.getGroups())
			if (!Set.of("Vespula", "Vasa", "Mystics", "Muttadiles", "Great Olm").contains(room.getLabel()))
				route = route.withIncluded(cox.getGroups().indexOf(room), false);
		var held = new HashMap<Integer, Long>();
		for (int id : new int[]{22978, 12954, 10551, 9185, 9144, 2503, 12899, 4091, 4093, 1712, 6737, 12018,
			12625, 3024, 6685, 19553, 19547, 22981, 21003, 13235, 13237, 13239, 11832, 11834, 21021, 21024, 21018,
			21295, 22249, 11665, 11664, 11663, 11674, 2444, 12695})
			held.put(id, 100L);
		var gear = Account.builder().owned(OwnedItems.Snapshot.of(held)).build();
		var search = Panels.search();
		try
		{
			var plan = Panels.plan(search, data, cox.getKey(), gear, route);
			assertTrue(plan.getSlots() <= 13);
			assertTrue(plan.getSavings().get(12018).endsWith("s saved"));
			assertNotEquals("0.0s saved", plan.getSavings().get(12018));
			var saved = new HashMap<String,String>();
			saved.put("choices", FightChoices.format(Map.of(cox.getKey(), route)));
			SwingUtilities.invokeAndWait(() ->
			{
				var view = Panels.section(saved, data);
				view.setFight(cox, -1);
				view.showResult(plan, Panels.job(gear).toBuilder().choices(view.choices()).build());
				var packed = view.layout(true);
				var prep = packed.getPreparation();
				var cells = packed.getInventory();
				((AbstractButton) named(view, "pageNext")).doClick(0);
				((AbstractButton) named(view, "pageNext")).doClick(0);
				assertTrue(cells.size() <= Packing.CELLS);
				assertEquals(3, prep.stream().filter(cell -> cell.get(0) == FightResult.SPELL).count());
				for (var supply : plan.getSupplies())
					assertEquals(supply.getName(), supply.getCount(), cells.stream()
						.filter(cell -> cell.size() > 1 && cell.get(1).equals(supply.getIds().get(0))).count());
				var tips = new ArrayList<String>();
				tips((Container) named(view, "carried"), tips);
				assertTrue(tips.toString(), tips.stream().anyMatch(t -> t.contains("Salve") && t.contains("s saved")));
			});
		}
		finally
		{
			search.stop();
		}
	}

	@Test
	public void challengeModePreservesTheNormalScoutAndAppliesOnlyTheFixedLayout() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var cox = Fights.get("chambers of xeric");
			var saved = new HashMap<String, String>();
			var view = Panels.section(saved, data);
			view.setFight(cox, -1);
			((AbstractButton) named(view, "pageNext")).doClick(0);
			((JButton) named(view, "remove0")).doClick();
			view.render();
			assertNull(named(view, "Scout A"));
			((AbstractButton) named(view, "pagePrev")).doClick(0);
			((JSpinner) named(view, "Extra players")).setValue(4);
			((AbstractButton) named(view, "challengeMode")).doClick();
			view.render();
			((AbstractButton) named(view, "pageNext")).doClick(0);
			assertNull(named(view, "layoutClear"));
			assertNull(named(view, "remove0"));
			assertTrue(view.choices().getExcluded().isEmpty());
			assertTrue(view.choices().getRoute().isEmpty());
			((AbstractButton) named(view, "pagePrev")).doClick(0);
			((JComboBox<?>) named(view, "Approach")).setSelectedIndex(1);
			assertEquals(2, view.choices().maximum(4));
			assertEquals(2, view.choices().cox("Supplies"));
			((AbstractButton) named(view, "challengeMode")).doClick();
			view.render();
			assertTrue(view.choices().getExcluded().contains(0));
			assertEquals(7, view.choices().scale(3));
			assertEquals(1, view.choices().cox("Approach"));
			assertEquals(1, view.choices().cox("Anvil"));
			assertEquals(1, view.choices().maximum(1));
			((JComboBox<?>) named(view, "Approach")).setSelectedIndex(2);
			assertEquals(0, view.choices().cox("Anvil"));
			assertEquals(1, view.choices().cox("Supplies"));
			assertEquals(0, view.choices().cox("Vanguards"));
			assertEquals(4, view.choices().maximum(4));
		});
	}

	@Test
	public void overloadsFollowScoutAndPreparation() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var cox = Fights.get("chambers of xeric");
			var choices = FightChoices.NONE.withOrder(List.of(6, 8, 7, 2)).in(cox);
			var saved = new HashMap<String, String>();
			saved.put("choices", FightChoices.format(Map.of(cox.getKey(), choices)));
			var view = Panels.section(saved, data);
			view.setFight(cox, -1);
			view.show(8, 0);
			// Guardians and Mystics provide no overload. Vasa drops one for the following Shamans.
			assertNull(named(view, "raidPotions8"));
			view.show(7, 0);
			assertNull(named(view, "raidPotions7"));
			view.show(2, 0);
			assertNull(named(view, "raidPotions2"));
			assertTrue(view.choices().raidPotions(cox, 2));
			assertFalse(view.choices().raidPotions(cox, 7));
			view.show(FightSection.SETTINGS, 0);
			((JComboBox<?>) named(view, "No prep")).setSelectedIndex(1);
			assertEquals(1, view.choices().cox("No prep"));
			assertTrue(view.choices().raidPotions(cox, 10));
		});
	}

	@Test
	public void raidOptionsStaySeparateFromSharedSettings() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var controls = Map.of(
				"chambers of xeric", Set.of("Approach", "Extra players", "No prep", "Team role"),
				"theatre of blood", Set.of("Mode", "Supplies", "Dawn", "Purple", "tobRole"),
				"the fractured archive", Set.of("autoLayout", "Learner", "dagonCaster", "xarthFreezer", "crystals"),
				"tombs of amascut", Set.of("autoLayout", "toaSAFE", "toaADRENALINE", "toaBUTTERFLY", "keris"));
			for (boolean hosted : new boolean[]{true, false})
			{
				var settings = new HashMap<String, String>();
				var view = Panels.section(settings, data);
				view.setHosted(hosted);
				for (var entry : controls.entrySet())
				{
					view.setFight(Fights.get(entry.getKey()), -1);
					assertNotNull(named(view, "maxSwitches"));
					assertNotNull(named(view, "raidSwitchSlots"));
					assertNull(named(view, "switchSlots"));
					var found = new HashSet<String>();
					collectPlanOptions((Container) named(view, "pageContent"), found);
					assertEquals(entry.getKey(), entry.getValue(), found);
					assertEquals(List.of(), overflow(view, hosted ? HOSTED_WIDTH : WIDTH));
				}
				view.setFight(Fights.get("tombs of amascut"), -1);
				var toggle = (JButton) named(view, "invocations");
				Controls.restyle(view);
				var heading = (JLabel) Sidebar.heading("Raid options").getComponent(0);
				assertEquals(heading.getFont(), toggle.getFont());
				assertEquals(heading.getForeground(), toggle.getForeground());
				assertEquals(heading.getInsets(), toggle.getMargin());
				assertEquals(new JButton().getBorder().getClass(), toggle.getBorder().getClass());
				assertEquals(SwingConstants.LEFT, toggle.getHorizontalTextPosition());
				assertTrue(toggle.isFocusable());
				assertNotNull(toggle.getIcon());
				assertEquals("Invocations (0)", toggle.getText());
				toggle.doClick(0);
				assertNull(settings.get("choices"));
				for (Toa option : Toa.INVOCATIONS)
					assertNotNull(named(view, "toa" + option));
				((JCheckBox) named(view, "toaSOME")).doClick(0);
				((JCheckBox) named(view, "toaNONE")).doClick(0);
				((JCheckBox) named(view, "toaWALK")).doClick(0);
				((JComboBox<?>) named(view, "keris")).setSelectedIndex(2);
				view.render();
				assertEquals("Invocations (2)", ((JButton) named(view, "invocations")).getText());
				assertFalse(((JCheckBox) named(view, "toaSOME")).isSelected());
				assertTrue(view.choices().toa.containsAll(Set.of(Toa.NONE, Toa.WALK, Toa.HEAL, Toa.EXTRA)));
				assertEquals(List.of(), overflow(view, hosted ? HOSTED_WIDTH : WIDTH));
				var heals = (JComboBox<?>) named(view, "keris");
				var label = (JLabel) heals.getParent().getComponent(0);
				assertEquals("Sun keris heals", label.getText());
				assertSame(heals, label.getLabelFor());
				assertTrue(heals.isFocusable());
				assertEquals(2, heals.getSelectedIndex());
				assertTrue(label.getWidth() >= label.getPreferredSize().width);
				assertTrue(heals.getX() >= label.getX() + label.getWidth());
				assertTrue(heals.getWidth() >= heals.getPreferredSize().width);
				heals.setSelectedIndex(1);
				assertTrue(view.choices().toa.contains(Toa.HEAL));
				assertFalse(view.choices().toa.contains(Toa.EXTRA));
				heals.setSelectedIndex(0);
				assertFalse(view.choices().toa.contains(Toa.EXTRA));
				assertFalse(view.choices().toa.contains(Toa.HEAL));
				((JButton) named(view, "invocations")).doClick(0);
				var found = new HashSet<String>();
				collectPlanOptions((Container) named(view, "pageContent"), found);
				assertEquals(controls.get("tombs of amascut"), found);
			}
		});
	}

	private static void collectPlanOptions(Container root, Set<String> found)
	{
		for (Component c : root.getComponents())
		{
			if (!c.isVisible() || "layoutRows".equals(c.getName()) || c instanceof FightSettings) continue;
			if (c instanceof JCheckBox || c instanceof JSpinner || c instanceof JComboBox)
				assertTrue(found.add(c.getName()));
			else if (c instanceof Container) collectPlanOptions((Container) c, found);
		}
	}

	@Test
	public void startingPathInvocationsReplaceTheOldLevelAndKeepWalkIndependent() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			for (boolean hosted : new boolean[]{true, false})
			{
				var saved = new HashMap<String, String>();
				saved.put(hosted ? "toaPathLevel" : "pathLevel", "3");
				var view = Panels.section(saved, data);
				view.setHosted(hosted);
				view.setFight(Fights.get("tombs of amascut"), -1);
				assertEquals(0, view.choices().pathLevel());
				((JButton) named(view, "invocations")).doClick(0);
				((JCheckBox) named(view, "toaWALK")).doClick(0);
				int level = 0;
				for (Toa option : List.of(Toa.PATHSEEKER, Toa.PATHFINDER, Toa.PATHMASTER))
				{
					((JCheckBox) named(view, "toa" + option)).doClick(0);
					view.render();
					assertEquals(++level, view.choices().pathLevel());
					assertTrue(view.choices().toa.contains(Toa.WALK));
					assertTrue(((JCheckBox) named(view, "toa" + option)).isSelected());
					assertEquals("Invocations (2)", ((JButton) named(view, "invocations")).getText());
					assertEquals(List.of(), overflow(view, hosted ? HOSTED_WIDTH : WIDTH));
				}
				view.show(FightSection.LAYOUT, 0);
				assertTrue(text(view, "layoutName0").endsWith("(level 3)"));
				assertEquals("Zebak (level 4-6)", text(view, "layoutName4"));
				view.show(FightSection.SETTINGS, 0);
				((JCheckBox) named(view, "toaPATHMASTER")).doClick(0);
				assertEquals(0, view.choices().pathLevel());
				assertEquals("3", saved.get(hosted ? "toaPathLevel" : "pathLevel"));
			}
		});
	}

	@Test
	public void requireSaltsReservesWholePathsOnlyInAuto() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var toa = Fights.get("tombs of amascut");
			for (boolean hosted : new boolean[]{true, false})
			{
				var saved = new HashMap<String, String>();
				var view = Panels.section(saved, data);
				view.setHosted(hosted);
				view.setFight(toa, -1);
				assertFalse(view.choices().raidPotions(toa, 0));
				assertFalse(view.choices().raidPotions(toa, 2));
				assertTrue(view.choices().raidPotions(toa, 3));
				salts(view, "Ba-Ba").doClick(0);
				assertTrue(view.choices().automatic(toa));
				assertEquals(Set.of(room(toa, "Baboons")), view.choices().getRequiredSalts());
				assertTrue(salts(view, "Baboons").isSelected());
				salts(view, "Kephri").doClick(0);
				assertNull(salts(view, "Zebak"));
				assertTrue(salts(view, "Ba-Ba").isSelected());
				salts(view, "Baboons").doClick(0);
				assertFalse(salts(view, "Ba-Ba").isSelected());
				assertFalse(salts(view, "Zebak").isSelected());
				assertNull(salts(view, "Wardens"));
				view.show(FightSection.SETTINGS, 0);
				((JCheckBox) named(view, "autoLayout")).doClick(0);
				assertNull(salts(view, "Kephri"));
				view.show(FightSection.SETTINGS, 0);
				((JCheckBox) named(view, "autoLayout")).doClick(0);
				assertTrue(salts(view, "Kephri").isSelected());
				((JCheckBox) named(view, "include" + room(toa, "Kephri"))).doClick(0);
				assertNull(salts(view, "Kephri"));
				assertTrue(view.choices().getRequiredSalts().isEmpty());
			}
		});
	}

	private static JCheckBox salts(FightSection view, String label)
	{
		int group = room(view.getFight(), label);
		view.render();
		view.show(group, 0);
		return (JCheckBox) named(view, "requireSalts" + group);
	}

	@Test
	public void goingInShowsLaterSpellsOnce() throws Exception
	{
		FightPlanner.Row later = queen.getRows().get(1);
		Outfit outfit = later.getOutfit().copy();
		Spell spell = new Spell();
		spell.setName("ice barrage");
		spell.setSpellbook("ancient");
		outfit.setSpell(spell);
		FightPlanner.Row cast = new FightPlanner.Row(later.getLabel(), later.getMonster(), null, 4, outfit,
			Combat.MAGIC, Style.Type.MAGIC, List.of(), 10, later.getStats(), later.getSearched(), 0, 0);
		FightPlanner.Result plan = new FightPlanner.Result(queen.getFight(), null, queen.getWorn(), queen.getCarried(), queen.getSlotLimit(), List.of(queen.getRows().get(0), cast), List.of(), 0, List.of(), List.of());
		assertTrue(FightResult.spells(queen).isEmpty());
		JLabel[] icon = new JLabel[1];
		BufferedImage barrage = new BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB);
		SwingUtilities.invokeAndWait(() ->
		{
			Map<String, String> saved = new HashMap<>();
			saved.put("excludedSpellbooks", "arceuus");
			saved.put("blockedSpells", "fire wave");
			saved.put("forcedSpells", "ice barrage");
			SpriteManager sprites = mock(SpriteManager.class);
			doAnswer(call ->
			{
				call.<Consumer<BufferedImage>>getArgument(2).accept(barrage);
				return null;
			}).when(sprites).getSpriteAsync(eq(SpriteID.Magicon2.ICE_BARRAGE), eq(0),
				org.mockito.ArgumentMatchers.<Consumer<BufferedImage>>any());
			FightSection view = new FightSection(Panels.config(saved), Panels.items(data), sprites, Panels.saving(saved));
			view.setFight(queen.getFight(), -1);
			view.showResult(plan, Panels.job(Account.builder().build()));
			((AbstractButton) named(view, "pageNext")).doClick(0);
			assertEquals(1, count(view, "plannedSpell"));
			JLabel label = (JLabel) named(view, "plannedSpell");
			icon[0] = label;
			assertTrue(label.getToolTipText().startsWith("Ice Barrage: "));
			assertTrue(label.getToolTipText().contains(later.getLabel()));
			JPopupMenu menu = label.getComponentPopupMenu();
			assertEquals("Exclude Ice Barrage", ((JMenuItem) menu.getComponent(0)).getText());
			assertEquals("Exclude Ancient spellbook", ((JMenuItem) menu.getComponent(1)).getText());
			((JMenuItem) menu.getComponent(0)).doClick(0);
			assertEquals("fire wave,ice barrage", saved.get("blockedSpells"));
			assertEquals("", saved.get("forcedSpells"));
			((JMenuItem) menu.getComponent(1)).doClick(0);
			assertEquals("arceuus,ancient", saved.get("excludedSpellbooks"));
			assertEquals(Set.of("standard"), FightSearch.limits(Account.builder()
				.excludedSpellbooks(Set.of("ancient", "arceuus")).build()).getSpellbooks());
			JMenuItem all = (JMenuItem) menu.getComponent(2);
			assertEquals("Exclude all spellbooks", all.getText());
			all.doClick(0);
			assertEquals("standard,ancient,arceuus", saved.get("excludedSpellbooks"));
			assertEquals("fire wave,ice barrage", saved.get("blockedSpells"));
			assertTrue(FightSearch.limits(Account.builder().excludedSpellbooks(
				Set.of(saved.get("excludedSpellbooks").split(","))).build()).getSpellbooks().isEmpty());
			assertEquals(Collections.emptyList(), overflow(view, WIDTH));
			view.setHosted(true);
			assertEquals(Collections.emptyList(), overflow(view, HOSTED_WIDTH));
		});
		SwingUtilities.invokeAndWait(() ->
		{
			assertSame(barrage, ((ImageIcon) icon[0].getIcon()).getImage());
			assertNull(icon[0].getText());
		});
		Fights.Fight raid = Fights.get("tombs of amascut");
		List<FightPlanner.Result> rooms = new ArrayList<>();
		for (Fights.Group group : raid.getGroups().subList(0, 2))
		{
			rooms.add(new FightPlanner.Result(raid, group, outfit, List.of(), 8, List.of(cast), List.of(), 0, List.of(), List.of()));
		}
		FightPlanner.Result whole = new FightPlanner.Result(raid, null, outfit, List.of(), 8, List.of(), List.of(), 0, List.of(), rooms);
		assertEquals(Map.of(spell, Set.of("Baboons: Airborne", "Ba-Ba: Airborne")), FightResult.spells(whole));
	}

	@Test
	public void thrallWinnerStillOffersStandardMagic() throws Exception
	{
		Account account = Account.builder().thrall(true).spells(com.bestgearsetupfights.calc.SpellFilter.parse("", "fire strike"))
			.owned(OwnedItems.Snapshot.of(Map.of(4151, 1L, 12954, 1L, 9185, 1L, 9144, 100L, 1387, 1L,
				net.runelite.api.gameval.ItemID.BOOK_OF_THE_DEAD, 1L))).build();
		FightSearch search = Panels.search();
		try
		{
			FightPlanner.Result plan = Panels.plan(search, data, "kalphite queen", account);
			FightPlanner.Row row = plan.getRows().get(0);
			assertNotNull(row.getSearched().getEngine().thrall());
			assertNull(row.getSearched().tab(Style.Type.MAGIC).getEngine().thrall());
			assertEquals("fire strike", FightResult.setups(row, plan.getGroup().getTargets().get(0), null, null)
				.get(Style.Type.MAGIC).get(0).getLoadout().getSpell().getLowerName());
			assertEquals("arceuus", FightResult.book(plan));
			assertFalse("A raid committed to thralls must not offer Standard spells from its alternative search",
				FightResult.setups(row, plan.getGroup().getTargets().get(0), null, FightResult.book(plan))
					.containsKey(Style.Type.MAGIC));
		}
		finally
		{
			search.stop();
		}
	}

	@Test
	public void vorkathPacksTheSearchedAntifireOnceAlongsideVenomProtection() throws Exception
	{
		OwnedItems items = new OwnedItems(null, null);
		items.catalogue(data);
		int partial = ItemID._2DOSE4ANTIDRAGON;
		Map<Integer, Long> held = Map.of(9185, 1L, 9144, 200L, 1540, 1L, partial, 1L);
		Account account = Account.builder().owned(OwnedItems.Snapshot.of(items.relevant(held))).build();
		assertEquals(Antifire.SUPER, FightSearch.limits(account).getAntifire());
		assertEquals(Antifire.REGULAR, FightSearch.limits(Account.builder().build()).getAntifire());
		assertEquals(Antifire.SUPER, FightSearch.limits(Account.builder().mode(SearchMode.BUDGET).build()).getAntifire());
		assertFalse(FightSearch.limits(account.toBuilder().excludedPrayers(Set.of("protect from magic")).build())
			.isProtectMagic());
		FightSearch search = Panels.search();
		try
		{
			for (Antifire potion : List.of(Antifire.SUPER, Antifire.REGULAR, Antifire.NONE))
			{
				int regular = Antifire.REGULAR.getItemId();
				int stronger = Antifire.SUPER.getItemId();
				Set<Integer> excluded = potion == Antifire.SUPER ? Set.of()
					: potion == Antifire.REGULAR ? Set.of(stronger) : Set.of(stronger, regular);
				Account current = account.toBuilder().excluded(excluded).build();
				FightPlanner.Result plan = Panels.plan(search, data, "vorkath", current);
				assertEquals(potion, plan.getRows().get(0).getSearched().getEngine().antifire());
				assertEquals(Antifire.NONE, plan.getRows().get(1).getSearched().getEngine().antifire());
				SwingUtilities.invokeAndWait(() ->
				{
					Map<String, String> settings = new HashMap<>();
					settings.put("excluded", excluded.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",")));
					FightSection section = Panels.section(settings, data);
					section.setFight(plan.getFight(), -1);
					section.showResult(plan, Panels.job(current));
					((AbstractButton) named(section, "pageNext")).doClick(0);
					List<String> brought = new ArrayList<>();
					tips((Container) named(section, "Bring in"), brought);
					assertTrue(brought.toString(), brought.contains("Bring in: Anti-venom+"));
					for (Antifire kind : List.of(Antifire.REGULAR, Antifire.SUPER))
					{
						int expected = kind == potion ? 1 : 0;
						assertEquals(brought.toString(), expected, Collections.frequency(brought, "Bring in: " + kind));
						for (boolean sections : new boolean[]{true, false})
						{
							List<List<Integer>> cells = section.layout(sections).getInventory();
							assertEquals(expected, cells.stream().filter(c -> !c.isEmpty() && c.get(0) == FightResult.ANTI
								&& c.get(1) == kind.getItemId() && c.contains(kind.getExtendedId())).count());
						}
					}
					assertEquals(potion == Antifire.SUPER, section.layout(true).getInventory().stream().anyMatch(c -> c.contains(partial)));
					assertFalse(section.layout(true).getPreparation().stream().anyMatch(c -> c.contains(stronger) || c.contains(regular)));
					section.show(0, 0);
					assertEquals(potion != Antifire.NONE, named(section, "antifireIcon") != null);
					section.show(0, 1);
					assertNull(named(section, "antifireIcon"));
				});
			}
		}
		finally
		{
			search.stop();
		}
	}

	@Test
	public void goingInIncludesThrallsAndTheirSupplies() throws Exception
	{
		Account account = Account.builder().thrall(true).owned(OwnedItems.Snapshot.of(Map.of(4151, 1L, 9185, 1L,
			9144, 100L, net.runelite.api.gameval.ItemID.BOOK_OF_THE_DEAD, 1L))).build();
		FightSearch search = Panels.search();
		FightPlanner.Result plan;
		try
		{
			plan = Panels.plan(search, data, "kalphite queen", account);
		}
		finally
		{
			search.stop();
		}
		assertFalse(FightResult.summons(plan).isEmpty());
		assertTrue(FightResult.summons(queen).isEmpty());
		SwingUtilities.invokeAndWait(() ->
		{
			Map<String, String> saved = new HashMap<>();
			FightSection section = Panels.section(saved, data);
			section.setFight(plan.getFight(), -1);
			section.showResult(plan, Panels.job(account));
			((AbstractButton) named(section, "pageNext")).doClick(0);
			JLabel label = (JLabel) named(section, "plannedThrall");
			assertTrue(label.getToolTipText().startsWith("Greater "));
			assertNotNull(named(section, "thrallDps"));
			assertEquals(Collections.emptyList(), overflow(section, HOSTED_WIDTH));
			((JMenuItem) label.getComponentPopupMenu().getComponent(0)).doClick(0);
			assertEquals("false", saved.get("thrall"));
			com.bestgearsetupfights.BestGearSetupPlugin plugin =
				new com.bestgearsetupfights.BestGearSetupPlugin(data, Panels.saving(saved));
			plugin.setAccount(account);
			List<List<Integer>> inventory = FightResult.inventory(plugin, account, plan, null, List.of(), List.of(), new HashMap<>());
			assertTrue(inventory.stream().anyMatch(cell -> cell.contains(net.runelite.api.gameval.ItemID.BOOK_OF_THE_DEAD)));
			assertTrue(inventory.stream().anyMatch(cell -> cell.contains(net.runelite.api.gameval.ItemID.COSMICRUNE)));
			var preparation = section.layout(true).getPreparation();
			var packed = section.layout(true).getInventory();
			assertTrue(preparation.stream().anyMatch(cell -> cell.contains(net.runelite.api.gameval.ItemID.COSMICRUNE)));
			assertFalse(packed.stream().anyMatch(cell -> cell.contains(net.runelite.api.gameval.ItemID.COSMICRUNE)));
			assertTrue(packed.stream().anyMatch(cell -> cell.contains(net.runelite.api.gameval.ItemID.BH_RUNE_POUCH)));
			assertTrue(packed.stream().anyMatch(cell -> cell.contains(net.runelite.api.gameval.ItemID.BOOK_OF_THE_DEAD)));
			FightSection.PackedPlan legacy = section.layout(false);
			assertTrue(legacy.getPreparation().isEmpty());
			assertEquals(inventory, legacy.getInventory());
			assertEquals(packed, section.layout(true).getInventory());
		});
	}

	@Test
	public void bankPrayerFollowsOnlyThePlannedStylesAndAllowedOverheads() throws Exception
	{
		var blocked = new HashSet<String>();
		for (Combat style : Combat.values())
			data.getPrayers(style).forEach(p -> blocked.add(p.getName().toLowerCase(Locale.ROOT)));
		var protectionOnly = Account.builder().excludedPrayers(blocked)
			.owned(OwnedItems.Snapshot.of(Map.of(4151, 1L, 9185, 1L, 9144, 1L))).build();
		var search = Panels.search();
		try
		{
			var plan = Panels.plan(search, data, "kalphite queen", protectionOnly);
			assertFalse(RaidKit.rows(plan).isEmpty());
			assertTrue(RaidKit.rows(plan).stream().allMatch(row -> row.engine().getPrayers().isEmpty()));
			var overheads = Set.of("protect from magic", "protect from missiles", "protect from melee");
			var all = new HashSet<>(blocked);
			all.addAll(overheads);
			SwingUtilities.invokeAndWait(() ->
			{
				var section = Panels.section(new HashMap<>(), data);
				section.setFight(plan.getFight(), -1);
				section.showResult(plan, Panels.job(protectionOnly));
				assertTrue(section.layout(true).isPrayer());
				section.showResult(plan, Panels.job(protectionOnly.toBuilder().excludedPrayers(all).build()));
				assertFalse(section.layout(true).isPrayer());
				section.showResult(queen, Panels.job(Account.builder().excludedPrayers(overheads).build()));
				assertTrue(section.layout(false).isPrayer());
			});
		}
		finally
		{
			search.stop();
		}
	}

	@Test
	public void aRecommendedRestoreCountsEvenWhenNoBottleFits() throws Exception
	{
		var raid = new FightPlanner.Result(Fights.get("theatre of blood"), null, queen.getWorn(), List.of(), 0,
			List.of(), List.of(), 0, List.of(), List.of());
		raid.setFree(Packing.CELLS);
		raid.supplies.add(new Supplies.Supply("Saradomin brew", List.of(6685), 3));
		raid.supplies.add(new Supplies.Supply("Super restore", List.of(3024), 1));
		SwingUtilities.invokeAndWait(() ->
		{
			var section = Panels.section(new HashMap<>(), data);
			section.setFight(raid.getFight(), -1);
			section.showResult(raid, Panels.job(Account.builder().build()));
			assertTrue(section.layout(true).getInventory().isEmpty());
			assertTrue(section.layout(true).isPrayer());
		});
	}

	@Test
	public void pageTurnsReusePackingUntilTheInputsChange() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			Map<String, String> settings = new HashMap<>();
			FightSection section = Panels.section(settings, data);
			section.setFight(queen.getFight(), -1);
			Account account = Account.builder().mode(SearchMode.UNLIMITED).build();
			section.showResult(queen, Panels.job(account));
			FightSection.PackedPlan first = section.layout(true);
			assertSame(first, section.layout(true));
			assertTrue(first.isPrayer());
			assertTrue(first.getInventory().stream().anyMatch(cell -> !cell.isEmpty()
				&& cell.get(0) == FightResult.ANTI && cell.get(1) == ItemID._4DOSE2ANTIPOISON));
			assertThrows(UnsupportedOperationException.class, () -> first.getInventory().clear());
			assertThrows(UnsupportedOperationException.class, () -> first.getInventory().get(0).add(1));
			assertThrows(UnsupportedOperationException.class, () -> first.getWorn().clear());

			section.show(0, 0);
			section.show(0, 1);
			assertSame(first, section.layout(true));
			settings.put("excluded", String.valueOf(ItemID._4DOSE2ANTIPOISON));
			FightSection.PackedPlan excluded = section.layout(true);
			assertNotSame(first, excluded);
			assertFalse(excluded.getInventory().stream().anyMatch(cell -> !cell.isEmpty()
				&& cell.get(0) == FightResult.ANTI && cell.get(1) == ItemID._4DOSE2ANTIPOISON));
			settings.put("killsPerTrip", "5");
			FightSection.PackedPlan longer = section.layout(true);
			assertNotSame(excluded, longer);
			settings.put("fillFood", "false");
			FightSection.PackedPlan food = section.layout(true);
			assertNotSame(longer, food);
			assertNotSame(food, section.layout(false));
			FightSection.PackedPlan separate = section.layout(true);
			settings.put("sunfireRunes", "true");
			FightSection.PackedPlan sunfire = section.layout(true);
			assertNotSame(separate, sunfire);
			section.showResult(queen, Panels.job(Account.builder().build()));
			assertNotSame(sunfire, section.layout(true));
			section.forget();
			assertNull(section.layout(true));
		});
	}

	@Test
	public void queenGuardsNeedOneCureAcrossBothForms()
	{
		Map<String, String> settings = new HashMap<>();
		BestGearSetupPlugin plugin = new BestGearSetupPlugin(data, Panels.saving(settings));
		assertEquals("Superantipoison", FightResult.cure(plugin, queen).getName());
		settings.put("excluded", String.valueOf(ItemID._4DOSE2ANTIPOISON));
		assertEquals("Antidote++", FightResult.cure(plugin, queen).getName());
	}

	@Test
	public void bothArchiveGuardianFormsPoison() throws Exception
	{
		Monsters monsters = Monsters.get(RuneLiteAPI.GSON);
		for (String form : List.of("archive guardian (flying)", "archive guardian (grounded)"))
			assertEquals(form, "poison", monsters.monster(form).getPoisons());
	}

	@Test
	public void excludingTheAutoSelectedRoomKeepsItsCheckboxAvailable() throws Exception
	{
		var view = new FightSection[1];
		SwingUtilities.invokeAndWait(() ->
		{
			view[0] = Panels.section(new HashMap<>(), data);
			view[0].setFight(Fights.get("theatre of blood"), -1);
			view[0].raid("tob", null, null);
			assertEquals("Maiden", text(view[0], "pageTitle"));
			((AbstractButton) named(view[0], "include0")).doClick(0);
		});
		SwingUtilities.invokeAndWait(() ->
		{
			assertEquals("Maiden", text(view[0], "pageTitle"));
			assertFalse(((AbstractButton) named(view[0], "include0")).isSelected());
			view[0].cleared("Maiden");
			assertEquals("Bloat", text(view[0], "pageTitle"));
		});
	}

	@Test
	public void unplannedClearDoesNotLoseTheRoomWhenReopeningTheRaid() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var view = Panels.section(new HashMap<>(), data);
			var raid = Fights.get("chambers of xeric");
			view.setFight(raid, -1);
			view.raid("cox", null, null);
			view.cleared("TEKTON");
			assertEquals("Ice demon", text(view, "pageTitle"));
			view.cleared("SCAVENGERS");
			view.setFight(Fights.get("theatre of blood"), -1);
			view.setFight(raid, -1);
			assertEquals("Ice demon", text(view, "pageTitle"));
		});
	}

	@Test
	public void standaloneRaidFollowsOnlyPlayablePagesAndRespectsManualNavigation() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var tob = Fights.get("theatre of blood");
			var toa = Fights.get("tombs of amascut");
			var saved = new HashMap<String, String>();
			saved.put("choices", FightChoices.format(Map.of(
				tob.key, FightChoices.NONE.withIncluded(0, false).withWave(3, false),
				toa.key, FightChoices.NONE.withOrder(List.of(4, 3)).withManual(true))));
			var view = Panels.section(saved, data);
			view.setFight(tob, -1);
			view.raid("toa", null, null);
			assertEquals("Settings", text(view, "pageTitle"));
			view.raid("tob", null, null);
			assertEquals("Bloat", text(view, "pageTitle"));
			view.cleared("Bloat");
			assertTrue(text(view, "pageTitle").endsWith("Ranged waves"));
			view.show(4, 0);
			view.raid("tob", new FightSection.Raid(OwnedItems.Snapshot.EMPTY, "ancient", new int[]{99, 99, 99, 99}), null);
			view.render();
			assertEquals("Xarpus", text(view, "pageTitle"));
			view.raid("toa", null, null);
			view.setFight(toa, -1);
			assertEquals("Zebak", text(view, "pageTitle"));
			view.cleared("Zebak");
			assertTrue(text(view, "pageTitle").endsWith("Praying melee"));
			view.cleared("Akkha");
			assertTrue(text(view, "pageTitle").endsWith("Brawlers"));
		});
	}

	@Test
	public void liveMaidenRequiresAncientsAndDistinguishesThePlannedBook() throws Exception
	{
		var raid = Fights.get("theatre of blood");
		var choices = FightChoices.NONE.preset("North freeze").raidPlan(raid);
		for (int i = 1; i < raid.getGroups().size(); i++) choices = choices.withIncluded(i, false);
		var kit = OwnedItems.Snapshot.of(Map.of(4151, 1L, 4675, 1L, 4091, 1L, 1387, 1L));
		var account = Account.builder().owned(kit).build();
		var saved = new HashMap<String, String>();
		saved.put("choices", FightChoices.format(Map.of(raid.getKey(), choices)));
		var search = Panels.search();
		try
		{
			var plan = Panels.plan(search, data, raid.getKey(), account, choices);
			assertEquals("ancient", FightResult.book(plan));
			var job = Panels.job(account).toBuilder().data(data).fight(raid).party(4).choices(choices).build();
			FightSection[] section = new FightSection[1];
			SwingUtilities.invokeAndWait(() ->
			{
				var view = section[0] = Panels.section(saved, data);
				view.setFight(raid, 0);
				view.showResult(plan, job);
				view.raid("tob", new FightSection.Raid(kit, "standard", new int[]{99, 99, 99, 99}), search);
				view.show(0, 1);
			});
			drainWorker(search);
			var view = section[0];
			SwingUtilities.invokeAndWait(() ->
			{
				String shown = String.join(" ", texts((Container) named(view, "inRaid")));
				assertTrue(shown, shown.contains("Standard spellbook") && shown.contains("Planned Ancient"));
				assertTrue(shown, shown.contains("No freeze"));
				assertTrue(view.phaseGear().isEmpty());
				view.raid("tob", new FightSection.Raid(kit, "ancient", new int[]{99, 99, 99, 99}), search);
			});
			drainWorker(search);
			SwingUtilities.invokeAndWait(() ->
			{
				String shown = String.join(" ", texts((Container) named(view, "inRaid")));
				assertTrue(shown, shown.contains("Ancient spellbook") && !shown.contains("No freeze"));
				assertFalse(view.phaseGear().isEmpty());
			});
		}
		finally
		{
			search.stop();
		}
	}

	@Test
	public void finalQuadrantDoesNotClaimTrackedDrainsFromPhaseThree() throws Exception
	{
		var kit = OwnedItems.Snapshot.of(Map.of(4151, 1L, 9185, 1L, 9144, 100L));
		var account = Account.builder().owned(kit).build();
		var search = Panels.search();
		try
		{
			var plan = Panels.plan(search, data, "the fractured archive", account);
			var job = Panels.job(account).toBuilder().data(data).fight(plan.getFight()).party(4).build();
			FightSection[] section = new FightSection[1];
			SwingUtilities.invokeAndWait(() ->
			{
				var view = section[0] = Panels.section(new HashMap<>(), data);
				view.setFight(plan.getFight(), 0);
				view.showResult(plan, job);
				view.raid("tfa", new FightSection.Raid(kit, "standard", new int[]{99, 99, 99, 99}), search);
			});
			var view = section[0];
			for (int phase : List.of(2, 3, 4))
			{
				SwingUtilities.invokeAndWait(() ->
				{
					view.show(room(plan.getFight(), "Ocellus"), phase);
					assertTrue(view.encounter(Map.of("monsters", List.of("ocellus (phase 3)"), "npcId", 16677,
						"drains", Map.of("specElderMaul", 1))));
				});
				drainWorker(search);
				SwingUtilities.invokeAndWait(() ->
				{
					Container live = (Container) named(view, "inRaid");
					assertNotNull(live);
					String shown = String.join(" ", texts(live));
					assertEquals(shown, phase == 2, shown.contains("Tracked drains"));
					assertTrue(text(live, "defence"), text(live, "defence").contains(phase == 2 ? ">163<" : ">166<"));
				});
			}
		}
		finally
		{
			search.stop();
		}
	}

	@Test
	public void liveRaidUsesTheKitAndObservedDrainsWithoutChangingThePlan() throws Exception
	{
		Account account = Account.builder().owned(OwnedItems.Snapshot.of(Map.of(4151, 1L, 6585, 1L)))
			.locks(Map.of(Slot.WEAPON, com.bestgearsetupfights.calc.Lock.item(4151))).build();
		FightSearch search = Panels.search();
		try
		{
			var plan = Panels.plan(search, data, "theatre of blood", account);
			var job = Panels.job(account).toBuilder().data(data).fight(plan.getFight()).party(4).build();
			var kit = OwnedItems.Snapshot.of(Map.of(4587, 1L, 1725, 1L));
			FightSection[] section = new FightSection[1];
			SwingUtilities.invokeAndWait(() ->
			{
				var view = section[0] = Panels.section(new HashMap<>(), data);
				view.setFight(plan.getFight(), 3);
				view.showResult(plan, job);
				assertTrue(view.phaseGear().contains(4151));
				view.raid("toa", new FightSection.Raid(kit, "standard", new int[]{99, 99, 99, 99}), search);
				assertNull(named(view, "inRaid"));
				view.raid("tob", new FightSection.Raid(kit, "standard", new int[]{99, 99, 99, 99}), search);
				assertTrue(view.encounter(Map.of("monsters", List.of("sotetseg (normal)"), "npcId", 8388,
					"drains", Map.of("specElderMaul", 1))));
			});
			drainWorker(search);
			var view = section[0];
			SwingUtilities.invokeAndWait(() ->
			{
				Container live = (Container) named(view, "inRaid");
				assertNotNull(live);
				assertTrue(view.phaseGear().toString(), view.phaseGear().containsAll(List.of(4587, 1725)));
				assertTrue(kit.getIds().containsAll(view.phaseGear()));
				assertTrue(text(live, "defence"), text(live, "defence").contains(">130<"));
				view.encounter(Map.of("refresh", true, "npcId", 8388, "drains", Map.of("specElderMaul", 2)));
			});
			drainWorker(search);
			SwingUtilities.invokeAndWait(() ->
			{
				assertTrue(text((Container) named(view, "inRaid"), "defence").contains(">100<"));
				view.encounter(Map.of("refresh", true, "npcId", 8388, "drains", Map.of()));
			});
			drainWorker(search);
			String[] before = new String[1];
			SwingUtilities.invokeAndWait(() ->
			{
				assertTrue(text((Container) named(view, "inRaid"), "defence").contains(">200<"));
				before[0] = text(view, "pagePosition");
				view.raid("tob", new FightSection.Raid(kit, "standard", new int[]{118, 118, 99, 99}), search);
			});
			drainWorker(search);
			SwingUtilities.invokeAndWait(() ->
			{
				assertNotNull(named(view, "inRaid"));
				assertNotEquals(before[0], text(view, "pagePosition"));
				assertSame(plan, view.getResult());
				view.show(1, 0);
				view.encounter(Map.of("refresh", true, "npcId", 8388, "drains", Map.of("specDwh", 2)));
				assertEquals("Bloat", text(view, "pageTitle"));
				view.raid(null, null, search);
			});
			drainWorker(search);
			SwingUtilities.invokeAndWait(() ->
			{
				assertNull(named(view, "inRaid"));
				view.show(3, 0);
				assertTrue(view.phaseGear().contains(4151));
				assertTrue(text(view, "defence").contains(">200<"));
			});
		}
		finally
		{
			search.stop();
		}
	}

	private static void drainWorker(FightSearch search) throws Exception
	{
		var done = new java.util.concurrent.CountDownLatch(1);
		search.submit(done::countDown);
		assertTrue(done.await(30, java.util.concurrent.TimeUnit.SECONDS));
	}

	@Test
	public void raidPrayerStopsAtResupplyAndPacksTheDisplayedBottles() throws Exception
	{
		Account account = Account.builder().owned(OwnedItems.Snapshot.of(Map.of(4151, 1L, 9185, 1L,
			9144, 100L, 3024, 4L, 12695, 2L, 2444, 2L, 6685, 4L))).build();
		FightSearch search = Panels.search();
		try
		{
			for (String key : List.of("tombs of amascut", "theatre of blood", "the fractured archive"))
			{
				FightPlanner.Result plan = Panels.plan(search, data, key, account);
				RaidPrayer prayer = RaidPrayer.forPlan(plan);
				List<String> visited = new ArrayList<>();
				List<Supplies.Supply> test = prayer.restores(plan, account, room ->
				{
					visited.add(room.getGroup().getLabel());
					return prayer == RaidPrayer.TFA ? 80 : 50;
				});
				assertEquals(key, prayer == RaidPrayer.TOA ? List.of("Baboons", "Ba-Ba", "Kephri", "Akkha", "Zebak")
					: prayer == RaidPrayer.TOB ? List.of("Maiden", "Bloat")
					: List.of("Archive Guardian", plan.getGroups().get(1).getGroup().getLabel(),
						plan.getGroups().get(2).getGroup().getLabel()), visited);
				assertEquals("Super restore", test.get(0).getName());
				assertEquals(key, prayer == RaidPrayer.TOB ? 1 : 2, test.get(0).getCount());
				List<Supplies.Supply> actual = RaidKit.raidRestores(plan, account);
				assertFalse(key, actual.isEmpty());
				SwingUtilities.invokeAndWait(() ->
				{
					Map<String, String> saved = new HashMap<>();
					FightSection section = Panels.section(saved, data);
					section.setFight(plan.getFight(), -1);
					section.showResult(plan, Panels.job(account));
					((AbstractButton) named(section, "pageNext")).doClick(0);
					((AbstractButton) named(section, "pageNext")).doClick(0);
					if (prayer == RaidPrayer.TOB)
					{
						var supplies = plan.getSupplies();
						assertEquals(3, supplies.size());
						assertEquals("Saradomin brew", supplies.get(0).getName());
						assertEquals(3, supplies.get(0).getCount());
						assertEquals(actual.get(0), supplies.get(1));
						assertEquals("Stamina potion", supplies.get(2).getName());
						assertEquals(1, supplies.get(2).getCount());
						assertFalse(plan.getSavings().isEmpty());
						assertFalse(String.join(" ", texts(section)).contains("Switch slots:"));
						assertTrue(openDetails(section));
						assertTrue(String.join(" ", texts(section)).contains("Switch slots:"));
					}
					String label = ((JTextArea) named(section, "raidPrayer")).getText();
					assertTrue(label.contains(Supplies.summary(actual)));
					assertFalse(label.contains("Free "));
					assertTrue(section.layout(false).getInventory().stream().allMatch(cell -> cell.isEmpty()
						|| cell.get(0) == FightResult.GEAR || cell.get(0) == FightResult.SPELL
						|| cell.get(0) == FightResult.ANTI || cell.get(0) == FightResult.BOOST || cell.get(0) == FightResult.RESTORE || cell.get(0) == FightResult.FOOD));
					List<String> brought = new ArrayList<>();
					tips((Container) named(section, "Bring in"), brought);
					if (prayer == RaidPrayer.TOA)
					{
						Map<String, String> settings = new HashMap<>();
						BestGearSetupPlugin plugin = new BestGearSetupPlugin(data, Panels.saving(settings));
						settings.put("excluded", ItemID.ANTIVENOM_4 + "," + ItemID.ANTIVENOM4);
						assertEquals("Superantipoison", FightResult.cure(plugin, plan).getName());
					}
					String cure = prayer == RaidPrayer.TOA ? "Anti-venom+" : "Superantipoison";
					// Both forms of the mandatory Archive Guardian poison even on the Dreadnoth route.
					assertEquals(key, 1, Collections.frequency(brought, "Bring in: " + cure));
					assertEquals(key, 1, Collections.frequency(brought, "Bring in: " + actual.get(0).getName()));
					if (prayer == RaidPrayer.TOB)
						assertTrue("Expected a later-room boost", brought.size() > 2);
					for (boolean separate : new boolean[]{true, false})
					{
						List<List<Integer>> inventory = section.layout(separate).getInventory();
						assertEquals(key, plan.getCarried().size(), plan.getSlots());
						assertEquals(key, Packing.CELLS - plan.getFree(), inventory.stream().filter(c -> !c.isEmpty()).count());
						if (prayer == RaidPrayer.TOB)
						{
							assertTrue(plan.getFree() > 0);
							for (var supply : plan.getSupplies())
								assertEquals(supply.getName(), supply.getCount(), inventory.stream()
									.filter(c -> c.size() > 1 && c.get(1).equals(supply.getIds().get(0))).count());
						}
						assertTrue(key, inventory.stream().anyMatch(cell -> !cell.isEmpty() && cell.get(0) == FightResult.FOOD));
						int id = prayer == RaidPrayer.TOA ? ItemID.ANTIVENOM_4 : ItemID._4DOSE2ANTIPOISON;
						assertEquals(key, 1, inventory.stream().filter(c -> !c.isEmpty() && c.get(0) == FightResult.ANTI
							&& c.get(1) == id).count());
						assertEquals(key, brought.size() - (prayer == RaidPrayer.TOB ? 3 : 2), inventory.stream()
							.filter(cell -> !cell.isEmpty() && cell.get(0) == FightResult.BOOST).count());
					}
					assertEquals(key, actual.get(0).getCount(), section.layout(true).getInventory().stream()
						.filter(cell -> !cell.isEmpty() && cell.get(0) == FightResult.RESTORE && cell.get(1) == 3024).count());
					assertEquals(Collections.emptyList(), overflow(section, HOSTED_WIDTH));
					if (prayer == RaidPrayer.TOA)
					{
						FightSection.PackedPlan opening = section.layout(true);
						FightChoices changed = FightChoices.NONE.withOrder(List.of(2, 0, 1, 3, 4, 5)).withManual(true);
						saved.put("choices", FightChoices.format(Map.of(key, changed)));
						assertNotSame("Changing the opening path repacks pre-pots", opening, section.layout(true));
					}
					if (prayer == RaidPrayer.TOB)
						checkPrayerTimeAndCapacity(plan, account, section);
				});
			}
		}
		finally
		{
			search.stop();
		}
	}

	private static void checkPrayerTimeAndCapacity(FightPlanner.Result plan, Account account, FightSection section)
	{
		FightPlanner.Result room = plan.getGroups().get(0);
		FightPlanner.Row row = RaidKit.rows(room).get(0);
		// Use one real setup for different durations, keeping the monster and DPS fixed.
		int previous = 0;
		for (double seconds : new double[]{1, Double.POSITIVE_INFINITY, 10000, 20000})
		{
			FightPlanner.Row timed = new FightPlanner.Row(row.getLabel(), row.getMonster(), row.getPicked(),
				row.getMaxSwitches(), row.getOutfit(), row.getStyle(), row.getTab(), row.getSwitchedIn(),
				seconds, row.getStats(), row.getSearched(), 0, 0);
			FightPlanner.Result first = new FightPlanner.Result(plan.getFight(), room.getGroup(), room.getWorn(),
				List.of(), 0, List.of(timed), List.of(), 0, List.of(), List.of());
			FightPlanner.Result raid = new FightPlanner.Result(plan.getFight(), null, plan.getWorn(), List.of(), 0, List.of(), List.of(), 0, List.of(), List.of(first));
			List<Supplies.Supply> needed = RaidKit.raidRestores(raid, account);
			if (!Double.isFinite(seconds) || seconds == 1)
			{
				assertTrue(needed.isEmpty());
				section.showResult(raid, Panels.job(account));
				var layout = section.layout(true);
				assertFalse(layout.getInventory().stream().anyMatch(cell -> !cell.isEmpty() && cell.get(0) == FightResult.RESTORE));
				assertEquals("Only a playable room recommends prayer", seconds == 1, layout.isPrayer());
				continue;
			}
			section.showResult(raid, Panels.job(account));
			int bottles = needed.get(0).getCount();
			// Double the drain with the same starting bar (99 points) and 128 points per bottle.
			if (previous > 0)
				assertEquals(2 * previous, bottles, 1);
			previous = bottles;
			long packed = section.layout(true).getInventory().stream()
				.filter(cell -> !cell.isEmpty() && cell.get(0) == FightResult.RESTORE).count();
			assertTrue(bottles > packed && packed > 0);
			String label = ((JTextArea) named(section, "raidPrayer")).getText();
			assertTrue(label, label.contains("Free " + (bottles - packed) + " more"));
			assertEquals(Collections.emptyList(), overflow(section, HOSTED_WIDTH));
		}
	}

	@BeforeClass
	public static void plan() throws Exception
	{
		OwnershipRules.init(RuneLiteAPI.GSON);
		// The client's look and feel, so controls take the sizes they have in game.
		SwingUtilities.invokeAndWait(RuneLiteLAF::setup);
		data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		Map<Integer, Long> held = new HashMap<>();
		for (int id : new int[]{4151, 12954, 9185, 9144, 13576, 10551, 2503, 1432, 4587})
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

	private static void checkRows(FightSection view, String at)
	{
		Set<Integer> rows = new HashSet<>();
		int count = 0;
		for (String key : List.of("include", "raidPotions", "requireSalts", "preventMelee"))
		{
			Component box = find(view, key);
			if (box != null && box.isVisible())
			{
				count++;
				rows.add(SwingUtilities.convertPoint(box, 0, 0, view).y);
				assertTrue(at + " " + key + " width " + box.getWidth() + " needs " + box.getPreferredSize().width,
					box.getWidth() >= box.getPreferredSize().width);
			}
		}
		assertEquals(at, Math.min(2, (count + 1) / 2), rows.size());
	}

	/**
	 * Every page of every fight's section, alone and as Best Gear Setup shows it, each as tall as the others; the party
	 * size shows there on Settings for fights it scales.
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
				assertEquals(fight.isPartySized(), named(view, "partySize") != null);
				// Settings, raid layout, entry gear, then the targets in route order.
				Layout layout = fight.getLayout();
				Set<Integer> out = layout.excluded(Collections.emptySet());
				int entry = fight.isRaid() ? 3 : 2;
				int pages = entry;
				for (int g = 0; g < fight.getGroups().size(); g++)
				{
					pages += out.contains(g) ? 0 : fight.getGroups().get(g).getTargets().size();
				}
				assertEquals("Settings", text(view, "pageTitle"));
				assertFalse(fight.getName() + " has no page before", named(view, "pagePrev").isEnabled());
				int height = -1;
				int hostedHeight = -1;
				for (int page = 1; ; page++)
				{
					String at = fight.getName() + " page " + page;
					assertEquals(at, page + " of " + pages, text(view, "pagePosition"));
					if (page == entry)
					{
						assertEquals("Going in", text(view, "pageTitle"));
						assertNotNull("before a plan, a card says what the plan will show", named(view, "unplanned"));
						assertTrue("the card says there is no plan while none is searched for", texts(view).contains("No plan yet"));
					}
					else if (page == 2)
					{
						assertEquals("Layout", text(view, "pageTitle"));
						assertNotNull(named(view, "layoutRows"));
					}
					view.setHosted(false);
					assertEquals(at, Collections.emptyList(), overflow(view, WIDTH));
					checkRows(view, at);
					height = sameHeight(at, height, view, WIDTH);
					view.setHosted(true);
					assertEquals(at + " hosted", Collections.emptyList(), overflow(view, HOSTED_WIDTH));
					checkRows(view, at);
					hostedHeight = sameHeight(at + " hosted", hostedHeight, view, HOSTED_WIDTH);
					assertEquals(at, page == 1 && !fight.isRaid() && fight.isPartySized(), named(view, "partySize") != null);
					assertEquals(at, page == 1 && !fight.isRaid(), named(view, "fightMax") != null);
					assertEquals(at, page == 1 && !fight.isRaid(), named(view, "switchSlots") != null);
					assertEquals(at, page == 1 && fight.isRaid(), named(view, "raidSwitchSlots") != null);
					assertEquals(at, page > entry && fight.isRaid(), find(view, "include") != null);
					if (layout.isRemovable())
					{
						// Rooms leave such a raid on its Layout page, not by a tick on their own.
						assertFalse(at, find(view, "include") != null && find(view, "include").isVisible());
					}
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

	private static int room(Fights.Fight raid, String label)
	{
		for (int g = 0; g < raid.getGroups().size(); g++)
		{
			if (raid.getGroups().get(g).getLabel().equals(label))
			{
				return g;
			}
		}
		throw new AssertionError(label);
	}

	@Test
	public void replanningKeepsLayoutRowsInPlace() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(new HashMap<>(), data);
			view.setHosted(true);
			for (String raid : Arrays.asList("chambers of xeric", "tombs of amascut", "the fractured archive"))
			{
				view.setFight(Fights.get(raid), -1);
				((AbstractButton) named(view, "pageNext")).doClick(0);
				int y = rowsTop(view);
				view.plan();
				assertEquals(raid, y, rowsTop(view));
				view.render();
				assertEquals(raid, 1, ((Container) named(view, "pageContent")).getComponentCount());
				view.showSearching(1, 3);
				view.showProgress(0.75);
				assertEquals(raid, y, rowsTop(view));
				JProgressBar bar = (JProgressBar) named(view, "fightProgress");
				assertTrue(bar.isVisible() && bar.getWidth() > 0);
				assertEquals(75, bar.getValue());
				view.showPlanning(23, 24, 0.95);
				assertEquals("Layout 23/24", bar.getString());
				assertEquals(95, bar.getValue());
				assertEquals(raid, y, rowsTop(view));
				((AbstractButton) named(view, "pageNext")).doClick(0);
				assertEquals("Going in", text(view, "pageTitle"));
				assertFalse(named(view, "fightStatus").isVisible());
				Panels.layOut(view, HOSTED_WIDTH);
				assertTrue(named(view, "fightProgress").isVisible());
			}
		});
	}

	private static int rowsTop(FightSection view)
	{
		// Let wrapping text settle at the hosted width before measuring.
		Panels.layOut(view, HOSTED_WIDTH);
		Panels.layOut(view, HOSTED_WIDTH);
		return SwingUtilities.convertPoint(named(view, "layoutRows"), 0, 0, view).y;
	}

	@Test
	public void aScoutIsBuiltInClickOrder() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		FightSection[] view = new FightSection[1];
		Fights.Fight cox = Fights.get("chambers of xeric");
		int olm = cox.getGroups().size() - 1;
		SwingUtilities.invokeAndWait(() ->
		{
			view[0] = Panels.section(saved, data);
			view[0].setFight(cox, -1);
			((AbstractButton) named(view[0], "pageNext")).doClick(0);
			((AbstractButton) named(view[0], "layoutClear")).doClick();
		});
		SwingUtilities.invokeAndWait(() ->
		{
			assertFalse(named(view[0], "layoutClear").isEnabled());
			assertEquals(olm, view[0].choices().getExcluded().size());
			assertNotNull(named(view[0], "layoutRow" + olm));
		});
		for (int room : new int[]{7, 2, 0, 2})
		{
			SwingUtilities.invokeAndWait(() -> ((AbstractButton) named(view[0], "roomPick" + room)).doClick());
		}
		SwingUtilities.invokeAndWait(() ->
		{
			FightChoices choices = FightChoices.parse(saved.get("choices")).get(cox.getKey());
			List<Integer> route = new ArrayList<>(choices.order(cox));
			route.removeAll(choices.getExcluded());
			assertEquals(Arrays.asList(7, 0, olm), route);
			assertEquals("2. Tekton", ((AbstractButton) named(view[0], "roomPick0")).getText());
			assertNull(named(view[0], "layoutRow2"));
		});
	}

	/** The Chambers of Xeric's Layout page leaves rooms out, puts them back last before the Great Olm and moves them. */
	@Test
	public void aRaidsRoomsLeaveReturnAndMove() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		FightSection[] view = new FightSection[1];
		Fights.Fight cox = Fights.get("chambers of xeric");
		String tekton = cox.getGroups().get(0).getLabel();
		int olm = cox.getGroups().size() - 1;
		SwingUtilities.invokeAndWait(() ->
		{
			view[0] = Panels.section(saved, data);
			view[0].setFight(cox, -1);
			((AbstractButton) named(view[0], "pageNext")).doClick(0);
			assertEquals("Layout", text(view[0], "pageTitle"));
			assertEquals(cox.getGroups().size(), count(view[0], "layoutRow") - 1);
			assertNull(named(view[0], "roomPick" + olm));
			assertFalse(named(view[0], "layoutReset").isEnabled());
			Container tools = named(view[0], "layoutClear").getParent();
			assertSame(tools, named(view[0], "layoutReset").getParent());
			assertNotSame(tools, named(view[0], "roomPick0").getParent());
			// The Great Olm stays where it is; the other rooms are dragged.
			assertEquals(0, named(view[0], "layoutRow" + olm).getMouseMotionListeners().length);
			assertNull(named(view[0], "remove" + olm));
			assertTrue(named(view[0], "layoutRow0").getMouseMotionListeners().length > 0);
			((AbstractButton) named(view[0], "remove0")).doClick();
		});
		SwingUtilities.invokeAndWait(() ->
		{
			assertEquals("Layout", text(view[0], "pageTitle"));
			assertEquals(Collections.singleton(0), view[0].choices().getExcluded());
			assertNull(named(view[0], "layoutRow0"));
			assertEquals("1.", ((JLabel) ((Container) named(view[0], "layoutRow1")).getComponent(0)).getText());
			// The room's pages went with it.
			int pages = 3 + cox.getGroups().stream().skip(1).mapToInt(g -> g.getTargets().size()).sum();
			assertEquals("2 of " + pages, text(view[0], "pagePosition"));
			AbstractButton add = (AbstractButton) named(view[0], "roomPick0");
			assertEquals("+ " + tekton, add.getText());
			add.doClick();
		});
		SwingUtilities.invokeAndWait(() ->
		{
			// Back in, after the others and before the Great Olm.
			assertTrue(view[0].choices().getExcluded().isEmpty());
			List<Integer> order = view[0].choices().order(cox);
			assertEquals(Arrays.asList(0, olm), order.subList(order.size() - 2, order.size()));
			// Dropped on itself it stays; dropped above the room before it, it goes there.
			drag(view[0], 0, 0, true);
			assertEquals(order, view[0].choices().order(cox));
			drag(view[0], 0, olm - 1, false);
		});
		SwingUtilities.invokeAndWait(() ->
		{
			List<Integer> order = view[0].choices().order(cox);
			assertEquals(Arrays.asList(0, olm - 1, olm), order.subList(order.size() - 3, order.size()));
			assertEquals(order, FightChoices.parse(saved.get("choices")).get(cox.getKey()).order(cox));
			// The pages follow the order: the room after the layout and the going-in gear is the one now first.
			((AbstractButton) named(view[0], "pageNext")).doClick();
			((AbstractButton) named(view[0], "pageNext")).doClick();
			assertTrue(text(view[0], "pageTitle").startsWith(cox.getGroups().get(1).getLabel()));
			((AbstractButton) named(view[0], "pagePrev")).doClick();
			((AbstractButton) named(view[0], "pagePrev")).doClick();
			((AbstractButton) named(view[0], "layoutReset")).doClick();
		});
		SwingUtilities.invokeAndWait(() ->
		{
			assertEquals(FightChoices.NONE.raidPlan(cox), view[0].choices());
			assertFalse(named(view[0], "layoutReset").isEnabled());
		});
	}

	/** A saved spinner step and the next plan must not detach a held arrow or its keyboard editor. */
	@Test
	public void spinnerSurvivesSettingsFeedback() throws Exception
	{
		for (boolean hosted : new boolean[]{false, true})
		{
			String key = hosted ? "toaRaidLevel" : "switchSlots";
			var saved = new HashMap<>(Map.of(key, hosted ? "300" : "5"));
			var steps = new java.util.concurrent.CountDownLatch(2);
			var release = new java.util.concurrent.atomic.AtomicReference<Runnable>();
			SwingUtilities.invokeAndWait(() ->
			{
				var view = Panels.section(saved, data);
				view.setHosted(hosted);
				view.setFight(hosted ? Fights.get("tombs of amascut") : queen.fight, -1);
				view.plan();
				overflow(view, hosted ? HOSTED_WIDTH : WIDTH);
				var spinner = (JSpinner) named(view, key);
				var arrow = (AbstractButton) named(spinner, "Spinner.nextButton");
				assertNotNull(arrow);
				spinner.addChangeListener(e -> SwingUtilities.invokeLater(() ->
				{
					view.settingChanged(key);
					steps.countDown();
				}));
				release.set(() ->
				{
					mouse(arrow, java.awt.event.MouseEvent.MOUSE_RELEASED);
					assertSame(key, spinner, named(view, key));
					assertEquals(saved.get(key), spinner.getValue().toString());
					if (!hosted)
					{
						view.showResult(queen, Panels.job(Account.builder().build()));
						assertSame(spinner, named(view, key));
					}
				});
				mouse(arrow, java.awt.event.MouseEvent.MOUSE_PRESSED);
			});
			try
			{
				assertTrue(key, steps.await(5, java.util.concurrent.TimeUnit.SECONDS));
			}
			finally
			{
				SwingUtilities.invokeAndWait(release.get());
			}
		}
	}

	private static void mouse(AbstractButton button, int event)
	{
		button.dispatchEvent(new java.awt.event.MouseEvent(button, event, System.currentTimeMillis(),
			0, 1, 1, 1, 1, 1, false, java.awt.event.MouseEvent.BUTTON1));
	}

	/**
	 * Bosses and raids have shared switch settings on the first page. The Chambers of Xeric Settings
	 * page uses Challenge Mode: Best Gear Setup's where it shows the plan.
	 */
	@Test
	public void theFirstPagesHaveTheSlotsAndChallengeMode() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		Map<String, String> theirs = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			view.setFight(Fights.get("zulrah"), -1);
			assertNull(named(view, "raidSwitchSlots"));
			((JSpinner) named(view, "switchSlots")).setValue(5);
			assertEquals("5", saved.get("switchSlots"));
			assertEquals(Collections.emptyList(), overflow(view, HOSTED_WIDTH - 12));

			view.setFight(Fights.get("tombs of amascut"), -1);
			assertNull(named(view, "miningLevel"));
			assertEquals(300, ((JSpinner) named(view, "raidLevel")).getValue());
			assertNull(named(view, "pathLevel"));
			for (String key : List.of("maxSwitches", "raidSwitchSlots", "partySize", "raidLevel"))
			{
				((JSpinner) named(view, key)).setValue(3);
				assertEquals(key, "3", saved.get(key));
			}
			view.setFight(Fights.get("theatre of blood"), -1);
			assertNull(named(view, "raidLevel"));
			assertNull(named(view, "challengeMode"));
			view.setFight(Fights.get("chambers of xeric"), -1);
			assertEquals("Settings", text(view, "pageTitle"));
			((AbstractButton) named(view, "challengeMode")).doClick();
			assertEquals("true", saved.get("challengeMode"));
			((AbstractButton) named(view, "pageNext")).doClick();
			assertNull(named(view, "switchSlots"));
			assertNull(named(view, "raidSwitchSlots"));
			assertNull(named(view, "fightMax"));

			FightSection hosted = new FightSection(Panels.config(saved), Panels.items(data),
				org.mockito.Mockito.mock(net.runelite.client.game.SpriteManager.class), new FightSection.Actions()
				{
					@Override
					public void plan()
					{
					}

					@Override
					public void save(String key, String value)
					{
					}

					@Override
					public String setting(String key)
					{
						return theirs.get(key);
					}

					@Override
					public void set(String key, String value)
					{
						theirs.put(key, value);
					}
				});
			hosted.setHosted(true);
			hosted.setFight(Fights.get("chambers of xeric"), -1);
			// No host override means normal scaling, even with standalone Challenge Mode enabled.
			assertFalse(((AbstractButton) named(hosted, "challengeMode")).isSelected());
			((AbstractButton) named(hosted, "pageNext")).doClick(0);
			assertNotNull(named(hosted, "layoutClear"));
			theirs.put("coxChallengeMode", "true");
			hosted.render();
			((AbstractButton) named(hosted, "pagePrev")).doClick(0);
			AbstractButton tick = (AbstractButton) named(hosted, "challengeMode");
			assertTrue(tick.isSelected());
			tick.doClick();
			assertEquals("false", theirs.get("coxChallengeMode"));
		});
	}

	/**
	 * Each account keeps its own layout, one with none saved starting from the RuneLite profile's, and another
	 * account's raid opens on the Settings page again.
	 */
	@Test
	public void anAccountKeepsItsOwnLayout() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		Map<String, String> accounts = new HashMap<>();
		String[] account = {"first"};
		FightSection[] view = new FightSection[1];
		Fights.Fight cox = Fights.get("chambers of xeric");
		SwingUtilities.invokeAndWait(() ->
		{
			saved.put("choices", FightChoices.format(Collections.singletonMap(cox.getKey(), FightChoices.NONE.withIncluded(1, false))));
			view[0] = new FightSection(Panels.config(saved), Panels.items(data), org.mockito.Mockito.mock(net.runelite.client.game.SpriteManager.class),
				new FightSection.Actions()
				{
					@Override
					public void plan()
					{
					}

					@Override
					public void save(String key, String value)
					{
						accounts.put(account[0], value);
					}

					@Override
					public String choices()
					{
						return accounts.get(account[0]);
					}
				});
			view[0].setFight(cox, -1);
			assertEquals(Collections.singleton(1), view[0].choices().getExcluded());
			((AbstractButton) named(view[0], "pageNext")).doClick(0);
			((AbstractButton) named(view[0], "remove0")).doClick();
		});
		SwingUtilities.invokeAndWait(() ->
		{
			assertEquals(new HashSet<>(Arrays.asList(0, 1)), view[0].choices().getExcluded());
			assertEquals(Collections.singleton(1), FightChoices.parse(saved.get("choices")).get(cox.getKey()).getExcluded());
			((AbstractButton) named(view[0], "pageNext")).doClick();
			assertEquals("Going in", text(view[0], "pageTitle"));
			account[0] = "second";
			view[0].forget();
			assertEquals("Settings", text(view[0], "pageTitle"));
			assertEquals(Collections.singleton(1), view[0].choices().getExcluded());
			account[0] = "first";
			view[0].forget();
			assertEquals(new HashSet<>(Arrays.asList(0, 1)), view[0].choices().getExcluded());
		});
	}

	@Test
	public void entryFollowsTheAutoRouteWhenPlanningFinishesUnlessThePlayerTurnedThePage() throws Exception
	{
		var toa = Fights.get("tombs of amascut");
		var winner = FightChoices.NONE.withOrder(List.of(room(toa, "Zebak"))).in(toa);
		var result = new FightPlanner.Result(toa, null, null, List.of(), 8, List.of(), List.of(), 0, List.of(), List.of());
		var job = Panels.job(Account.builder().build());
		SwingUtilities.invokeAndWait(() ->
		{
			var view = Panels.section(new HashMap<>(), data);
			view.setFight(toa, -1);
			view.raid("toa", null, null);
			assertTrue(text(view, "pageTitle").endsWith("Brawlers"));
			view.showResult(result, job, winner);
			assertEquals("Zebak", text(view, "pageTitle"));
			view.show(FightSection.SETTINGS, 0);
			view.showResult(result, job, winner);
			assertEquals("Settings", text(view, "pageTitle"));
			((AbstractButton) named(view, "pageNext")).doClick(0);
			assertEquals("Layout", text(view, "pageTitle"));
			view.cleared("Zebak");
			assertTrue(text(view, "pageTitle").endsWith("Brawlers"));
			view.show(room(toa, "Akkha"), 3);
			view.showResult(result, job, winner);
			assertTrue(text(view, "pageTitle").endsWith("Shadows"));
		});
	}

	@Test
	public void tombsExitAsksForTheOriginalPlanWithoutShowingAnotherSearch() throws Exception
	{
		var toa = Fights.get("tombs of amascut");
		var saved = new HashMap<String, String>();
		var owned = OwnedItems.Snapshot.of(Map.of(4151, 1L, 12954, 1L, 9185, 1L, 9144, 1L));
		var job = FightSearch.Job.builder().data(data).account(Account.builder().owned(owned).build()).fight(toa).build();
		var search = Panels.search();
		var view = new FightSection[1];
		var requests = new ArrayList<FightSearch.Job>();
		try
		{
			SwingUtilities.invokeAndWait(() ->
			{
				view[0] = Panels.section(saved, data);
				view[0].setFight(toa, -1);
				view[0].plan();
				requests.add(job.toBuilder().choices(view[0].choices()).build());
			});
			var first = Panels.plan(search, requests.get(0));
			SwingUtilities.invokeAndWait(() ->
			{
				view[0].showResult(first, requests.get(0));
				view[0].raid("toa", null, search);
				view[0].cleared("Zebak");
				requests.add(job.toBuilder().choices(view[0].choices()).build());
			});
			var during = Panels.plan(search, requests.get(1));
			assertNotSame(first, during);
			SwingUtilities.invokeAndWait(() ->
			{
				view[0].showResult(during, requests.get(1));
				view[0].raid(null, null, search);
				assertEquals("3", saved.get("plans"));
				assertFalse(named(view[0], "fightProgress").isVisible());
				requests.add(job.toBuilder().choices(view[0].choices()).build());
			});
			assertSame(first, Panels.plan(search, requests.get(2)));
		}
		finally
		{
			search.stop();
		}
	}

	@Test
	public void tombsKeepsActualPathOrderAcrossLateResultsAndPanelChanges() throws Exception
	{
		var toa = Fights.get("tombs of amascut");
		int zebak = room(toa, "Zebak");
		int kephri = room(toa, "Kephri");
		int akkha = room(toa, "Akkha");
		var saved = new HashMap<String, String>();
		var job = Panels.job(Account.builder().build());
		var result = new FightPlanner.Result(toa, null, null, List.of(), 8, List.of(), List.of(), 0, List.of(), List.of());
		SwingUtilities.invokeAndWait(() ->
		{
			var view = Panels.section(saved, data);
			view.setFight(toa, -1);
			view.raid("toa", null, null);
			view.cleared("Path of Crondis");
			assertEquals("Zebak", text(view, "pageTitle"));
			view.showResult(result, job, FightChoices.NONE.withOrder(List.of(kephri, zebak)));
			assertEquals("Zebak", text(view, "pageTitle"));
			view.cleared("Zebak");
			assertTrue(text(view, "pageTitle").endsWith("Shield"));
			assertTrue(view.follow(List.of("zebak (normal)"), null));
			assertTrue(text(view, "pageTitle").endsWith("Shield"));
			view.cleared("Kephri");
			view.showResult(result, job, FightChoices.NONE.withOrder(List.of(kephri, zebak, akkha)));
			assertTrue(text(view, "pageTitle").endsWith("Praying melee"));
			view.cleared("Zebak");
			view.cleared("Path of Crondis");
			assertTrue(text(view, "pageTitle").endsWith("Praying melee"));
			view.show(FightSection.LAYOUT, 0);
			assertTrue(text(view, "layoutName" + zebak).contains("done"));
			view.setFight(Fights.get("theatre of blood"), -1);
			view.cleared("Path of Apmeken");
			view.setFight(toa, -1);
			assertEquals("Ba-Ba", text(view, "pageTitle"));
			view.cleared("Ba-Ba");
			assertTrue(text(view, "pageTitle").endsWith("Praying melee"));
			view.cleared("Akkha");
			assertTrue(text(view, "pageTitle").endsWith("Obelisk"));
			assertEquals(List.of(zebak, kephri, room(toa, "Baboons"), akkha), view.choices().started);
			view.show(zebak, 0);
			assertEquals("Zebak", text(view, "pageTitle"));
			view.raid(null, null, null);
			assertTrue(view.choices().started.isEmpty());
			view.raid("toa", null, null);
			assertTrue(text(view, "pageTitle").endsWith("Brawlers"));
			assertNull(saved.get("choices"));
		});
	}

	@Test
	public void autoShowsTheWinningOrderWithoutSavingItUntilPinned() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		Fights.Fight toa = Fights.get("tombs of amascut");
		FightChoices winner = FightChoices.NONE.withOrder(List.of(room(toa, "Zebak"))).in(toa);
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			view.setFight(toa, -1);
			view.showResult(new FightPlanner.Result(toa, null, null, List.of(), 8, List.of(), List.of(), 0,
				List.of(), List.of()), Panels.job(Account.builder().build()), winner);
			((AbstractButton) named(view, "pageNext")).doClick(0);
			assertTrue(text(view, "layoutName4").startsWith("Zebak (level 0)"));
			assertTrue(view.choices().automatic(toa));
			((AbstractButton) named(view, "pagePrev")).doClick(0);
			((JCheckBox) named(view, "autoLayout")).doClick();
			assertEquals(winner.withManual(true).raidPlan(toa), view.choices());
		});
	}

	/** Exercise loading and repainting, including all three alternate rooms. A blank item icon would also be non-null. */
	@Test
	public void archiveLayoutShowsTheSelectedBossPortrait() throws Exception
	{
		FightSection[] section = new FightSection[1];
		SwingUtilities.invokeAndWait(() ->
		{
			Map<String, String> saved = new HashMap<>();
			SpriteManager sprites = mock(SpriteManager.class);
			doAnswer(call ->
			{
				int id = call.getArgument(0);
				BufferedImage image = new BufferedImage(25, 25, BufferedImage.TYPE_INT_ARGB);
				int[] pixels = new int[625];
				Arrays.fill(pixels, 0xff000000 | id);
				image.setRGB(0, 0, 25, 25, pixels, 0, 25);
				call.<Consumer<BufferedImage>>getArgument(2).accept(image);
				return null;
			}).when(sprites).getSpriteAsync(org.mockito.ArgumentMatchers.anyInt(), eq(0),
				org.mockito.ArgumentMatchers.<Consumer<BufferedImage>>any());
			var view = section[0] = new FightSection(Panels.config(saved), Panels.items(data), sprites, Panels.saving(saved));
			view.setFight(Fights.get("the fractured archive"), -1);
			((AbstractButton) named(view, "pageNext")).doClick(0);
		});
		SwingUtilities.invokeAndWait(() ->
		{
			var view = section[0];
			assertPortrait((JLabel) named(view, "layoutName0"), 8361);
			assertPortrait((JLabel) named(view, "layoutName7"), 8575);
			assertEquals(Collections.emptyList(), overflow(view, WIDTH));
			for (int row : List.of(1, 3, 5))
			{
				var pick = (JComboBox<?>) named(view, "pick" + row);
				assertPortrait((JLabel) pick.getParent().getComponent(0), row == 1 ? 8365 : row == 3 ? 8366 : 8364);
			}
		});
		// Each choice replaces the dropdowns. Make the next selection on the rebuilt page.
		for (int row : List.of(1, 3, 5))
			SwingUtilities.invokeAndWait(() -> ((JComboBox<?>) named(section[0], "pick" + row)).setSelectedIndex(1));
		// The selection rebuilds the rows, then the asynchronous sprite callbacks run on Swing.
		SwingUtilities.invokeAndWait(() -> section[0].setHosted(true));
		SwingUtilities.invokeAndWait(() ->
		{
			var view = section[0];
			for (int row : List.of(1, 3, 5))
			{
				var pick = (JComboBox<?>) named(view, "pick" + row);
				assertPortrait((JLabel) pick.getParent().getComponent(0), row == 1 ? 8367 : row == 3 ? 8362 : 8363);
			}
			assertEquals(Collections.emptyList(), overflow(view, HOSTED_WIDTH));
		});
	}

	private static void assertPortrait(JLabel label, int id)
	{
		var icon = (ImageIcon) label.getIcon();
		assertEquals(18, icon.getIconWidth());
		assertEquals(18, icon.getIconHeight());
		assertEquals(0xff000000 | id, ((BufferedImage) icon.getImage()).getRGB(9, 9));
	}

	/** The Tombs of Amascut's paths move with their level shown, and The Fractured Archive's bosses are picked of each pair. */
	@Test
	public void pathsAreOrderedAndBossesPicked() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		saved.put("choices", FightChoices.format(Map.of("tombs of amascut", FightChoices.NONE.option(Toa.PATHFINDER, true))));
		FightSection[] view = new FightSection[1];
		Fights.Fight toa = Fights.get("tombs of amascut");
		Fights.Fight tfa = Fights.get("the fractured archive");
		int moia = room(tfa, "Moia");
		int dreadnoth = room(tfa, "Dreadnoth");
		SwingUtilities.invokeAndWait(() ->
		{
			view[0] = Panels.section(saved, data);
			view[0].setFight(toa, -1);
			assertEquals("Settings", text(view[0], "pageTitle"));
			// Four paths and the Wardens; the puzzle moves with its boss, and nothing leaves.
			assertTrue(((JCheckBox) named(view[0], "autoLayout")).isSelected());
			((AbstractButton) named(view[0], "pageNext")).doClick(0);
			assertEquals(5, count(view[0], "layoutRow") - 1);
			assertEquals("Baboons \u00b7 Ba-Ba (level 2)", text(view[0], "layoutName0"));
			assertEquals("Zebak (level 2)", text(view[0], "layoutName4"));
			((AbstractButton) named(view[0], "pagePrev")).doClick(0);
			((JButton) named(view[0], "invocations")).doClick(0);
			((JCheckBox) named(view[0], "toaWALK")).doClick();
		});
		SwingUtilities.invokeAndWait(() ->
		{
			((AbstractButton) named(view[0], "pageNext")).doClick(0);
			assertEquals("Zebak (level 3-5)", text(view[0], "layoutName4"));
			assertEquals("Wardens", text(view[0], "layoutName5"));
			// Each row has its boss's icon, the path's puzzle none of its own.
			assertNotNull(((JLabel) named(view[0], "layoutName0")).getIcon());
			assertNotNull(((JLabel) named(view[0], "layoutName5")).getIcon());
			assertNull(named(view[0], "layoutName1"));
			assertNull(find(view[0], "remove"));
			assertEquals(0, named(view[0], "layoutRow5").getMouseMotionListeners().length);
			// Dropped below the Wardens, a path is the last before them.
			drag(view[0], 0, 5, true);
		});
		SwingUtilities.invokeAndWait(() ->
		{
			assertEquals(Arrays.asList(2, 3, 4, 0, 1, 5), view[0].choices().order(toa));
			drag(view[0], 4, 2, false);
		});
		SwingUtilities.invokeAndWait(() ->
		{
			assertEquals(Arrays.asList(4, 2, 3, 0, 1, 5), view[0].choices().order(toa));
			((AbstractButton) named(view[0], "pagePrev")).doClick(0);
			assertFalse(((JCheckBox) named(view[0], "autoLayout")).isSelected());
			((AbstractButton) named(view[0], "pageNext")).doClick(0);
			assertEquals("Zebak (level 2)", text(view[0], "layoutName4"));
			assertEquals("Baboons \u00b7 Ba-Ba (level 3-5)", text(view[0], "layoutName0"));
			assertEquals(Collections.emptyList(), overflow(view[0], WIDTH));
			view[0].setHosted(true);
			assertEquals(Collections.emptyList(), overflow(view[0], HOSTED_WIDTH));
			view[0].setHosted(false);

			view[0].setFight(tfa, -1);
			assertEquals("Settings", text(view[0], "pageTitle"));
			assertTrue(((JCheckBox) named(view[0], "autoLayout")).isSelected());
			((AbstractButton) named(view[0], "pageNext")).doClick(0);
			assertEquals(5, count(view[0], "layoutRow") - 1);
			assertEquals(0, named(view[0], "layoutRow0").getMouseMotionListeners().length);
			assertNull(find(view[0], "remove"));
			assertNull(named(view[0], "layoutClear"));
			JComboBox<?> pick = (JComboBox<?>) named(view[0], "pick" + moia);
			assertEquals("Moia", pick.getSelectedItem());
			assertNotNull(((JLabel) pick.getParent().getComponent(0)).getIcon());
			assertEquals(Collections.emptyList(), overflow(view[0], WIDTH));
			pick.setSelectedIndex(1);
		});
		SwingUtilities.invokeAndWait(() ->
		{
			assertFalse(view[0].choices().getExcluded().contains(dreadnoth));
			assertTrue(view[0].choices().getExcluded().contains(moia));
			((AbstractButton) named(view[0], "pagePrev")).doClick(0);
			assertFalse(((JCheckBox) named(view[0], "autoLayout")).isSelected());
			((AbstractButton) named(view[0], "pageNext")).doClick(0);
			assertEquals("Dreadnoth", text(view[0], "pick" + moia));
			assertEquals(3, view[0].choices().getExcluded().size());
			assertEquals("Layout", text(view[0], "pageTitle"));
			((AbstractButton) named(view[0], "pagePrev")).doClick(0);
			// A picked boss has no tick of its own; a boss always fought does.
			for (String option : List.of("dagonCaster", "xarthFreezer", "crystals"))
				((JCheckBox) named(view[0], option)).doClick();
		});
		SwingUtilities.invokeAndWait(() ->
		{
			assertTrue(view[0].choices().isDagonCaster());
			var kit = (JComboBox<?>) named(view[0], "Learner");
			assertTrue(kit.isFocusable());
			kit.setSelectedIndex(1);
			assertEquals(1, view[0].choices().cox("Learner"));
			assertTrue(view[0].choices().isXarthFreezer());
			assertTrue(view[0].choices().isCrystals());
			assertTrue(view[0].choices().teamAuto());
			assertEquals(1, view[0].choices().cox("Corpses"));
			assertEquals(Collections.emptyList(), overflow(view[0], WIDTH));
			view[0].setHosted(true);
			assertEquals(Collections.emptyList(), overflow(view[0], HOSTED_WIDTH));
			view[0].setHosted(false);
			view[0].show(dreadnoth, 0);
			assertTrue(text(view[0], "pageTitle").startsWith("Dreadnoth"));
			assertFalse(named(view[0], "include" + dreadnoth).isVisible());
			assertNull(named(view[0], "Dreadnoth team"));
			view[0].show(0, 0);
			assertTrue(named(view[0], "include0").isVisible());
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

	/** The arrows step from Settings and Going in through a fight's phases, one page each with only its own controls, and stop at the ends. */
	@Test
	public void theArrowsStepThroughThePhases() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(new HashMap<>(), data);
			Fights.Fight zulrah = Fights.get("zulrah");
			List<Fights.Target> phases = zulrah.getGroups().get(0).getTargets();
			view.setFight(zulrah, -1);
			assertEquals("Settings", text(view, "pageTitle"));
			assertNotNull(named(view, "fightMax"));
			assertNull(named(view, "max0"));
			assertFalse(named(view, "pagePrev").isEnabled());
			((AbstractButton) named(view, "pagePrev")).doClick();
			assertEquals("Settings", text(view, "pageTitle"));
			assertNotNull("a mark for each page sits over the pager", named(view, "pageMarks"));
			((AbstractButton) named(view, "pageNext")).doClick(0);
			assertEquals("Going in", text(view, "pageTitle"));
			assertNull(named(view, "fightMax"));
			((AbstractButton) named(view, "pageNext")).doClick();
			assertEquals(phases.get(0).getLabel(), text(view, "pageTitle"));
			assertNull(named(view, "fightMax"));
			assertNotNull(named(view, "max0"));
			assertNull(named(view, "max1"));
			((AbstractButton) named(view, "pageNext")).doClick();
			assertEquals(phases.get(1).getLabel(), text(view, "pageTitle"));
			assertEquals("4 of " + (phases.size() + 2), text(view, "pagePosition"));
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
				if (view.choices().omit(nylocas.getTargets().get(i))) continue;
				((AbstractButton) named(view, "pagePrev")).doClick();
				assertEquals(nylocas.getLabel() + " \u00b7 " + nylocas.getTargets().get(i).getLabel(), text(view, "pageTitle"));
				assertNotNull(named(view, "include2"));
				assertNotNull(named(view, "roomMax2"));
				assertNull(named(view, "include3"));
			}
			// Without a searched target it starts on Settings.
			view.setFight(raid, -1);
			assertEquals("Settings", text(view, "pageTitle"));
			assertFalse(named(view, "pagePrev").isEnabled());
			((AbstractButton) named(view, "pageNext")).doClick(0);
			assertEquals("Layout", text(view, "pageTitle"));
			assertEquals("Maiden", text(view, "layoutName0"));
			((AbstractButton) named(view, "pageNext")).doClick(0);
			assertEquals("Going in", text(view, "pageTitle"));
			((AbstractButton) named(view, "pageNext")).doClick();
			assertEquals(raid.getGroups().get(0).getLabel(), text(view, "pageTitle"));
		});
	}

	@Test
	public void theatreModesAndDutiesUpdateThePager() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var view = Panels.section(new HashMap<>(), data);
			view.setFight(Fights.get("theatre of blood"), -1);
			((javax.swing.JComboBox<?>) named(view, "Mode")).setSelectedItem("Hard");
			view.render();
			assertEquals(2, view.choices().cox("Mode"));
			view.show(0, 1);
			assertNull(named(view, "Crabs"));
			assertNull(named(view, "freeze"));
			assertEquals(1, view.choices().cox("Reds"));
			assertTrue(view.follow(List.of("nylocas matomenos (hard mode verzik)"), 10862));
			assertTrue(text(view, "pageTitle").contains("Red crabs"));
			assertTrue(view.follow(List.of("nylocas prinkipas (magic)"), 10805));
			assertTrue(text(view, "pageTitle").contains("Prinkipas magic"));
			view.show(FightSection.SETTINGS, 0);
			((javax.swing.JComboBox<?>) named(view, "Mode")).setSelectedItem("Entry");
			view.render();
			view.show(5, 1);
			assertEquals(0, view.choices().cox("Reds"));
		});
	}

	@Test
	public void maidenAutoSurvivesRangeRoleAndRetiredChinnerSettings() throws Exception
	{
		var raid = Fights.get("theatre of blood");
		var gear = Account.builder().owned(OwnedItems.Snapshot.of(Map.of(4151, 1L, 9185, 1L, 9144, 1L))).build();
		var saved = new HashMap<String, String>();
		var search = Panels.search();
		try
		{
			var plan = Panels.plan(search, data, raid.getKey(), gear);
			SwingUtilities.invokeAndWait(() ->
			{
				var view = Panels.section(saved, data);
				view.setFight(raid, -1);
				view.showResult(plan, Panels.job(gear));
				((JComboBox<?>) named(view, "tobRole")).setSelectedItem("Range DPS");
				view.render();
				view.show(0, 1);
				click(named(view, "auto1"));
				assertEquals("Range DPS", view.choices().getRole());
				assertFalse(view.choices().getStyles().containsKey(1));

				var old = FightChoices.NONE.cox("Crabs", 1).withStyle(1, Style.Type.RANGED);
				saved.put("choices", FightChoices.format(Map.of(raid.getKey(), old)));
				view.render();
				var tabs = (Container) named(view, "styleTabs");
				click(tabs.getComponent(tabs.getComponentCount() - 1));
				assertNotNull(view.choices().getStyles().get(1));
				assertEquals(0, FightChoices.parse(saved.get("choices")).get(raid.getKey()).cox("Crabs"));
			});
		}
		finally
		{
			search.stop();
		}
	}

	@Test
	public void theatreRoleDeterminesMaidenAndTeamDrainsAreAutomatic() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			var view = Panels.section(saved, data);
			view.setFight(Fights.get("theatre of blood"), -1);
			var role = (javax.swing.JComboBox<?>) named(view, "tobRole");
			role.setSelectedItem("Range DPS");
			assertEquals(Style.Type.RANGED, view.choices().getStyles().get(1));
			role.setSelectedItem("South freeze");
			assertTrue(view.choices().isFreeze());
			assertFalse(view.choices().getStyles().containsKey(1));
			// The UI queues a redraw after each edit. Flush the new state before the next click.
			view.render();
			view.show(0, 1);
			assertNull(named(view, "freeze"));
			view.show(FightSection.SETTINGS, 0);
			((JComboBox<?>) named(view, "tobRole")).setSelectedItem("Balanced");
			assertFalse(view.choices().isFreeze());
			view.show(3, 0);
			assertNull(named(view, "teamSpecs"));
			assertTrue(view.choices().getTeam().isEmpty());
		});
	}

	@Test
	public void northFreezeUpdatesWavesWithoutOverwritingManualSwitchLimits() throws Exception
	{
		for (boolean hosted : new boolean[]{false, true})
		{
			Map<String, String> saved = new HashMap<>();
			String size = hosted ? "raidPartySize" : "partySize";
			saved.put(size, "4");
			SwingUtilities.invokeAndWait(() ->
			{
				var view = Panels.section(saved, data);
				view.setHosted(hosted);
				view.setFight(Fights.get("theatre of blood"), -1);
				((JComboBox<?>) named(view, "tobRole")).setSelectedItem("North freeze");
				view.render();
				view.show(2, 0);
				assertTrue(((AbstractButton) named(view, "wave3")).isSelected());
				((JComboBox<?>) named(view, "roomMax2")).setSelectedIndex(1);
				view.show(2, 6);
				assertEquals(0, ((JComboBox<?>) named(view, "roomMax2")).getSelectedIndex());
				((JComboBox<?>) named(view, "roomMax2")).setSelectedIndex(5);
				saved.put(size, "5");
				view.render();
				assertEquals(Set.of(3, 4), view.choices().getSkipped());
				view.show(2, 2);
				assertEquals(1, ((JComboBox<?>) named(view, "roomMax2")).getSelectedIndex());
				assertTrue(((AbstractButton) named(view, "wave5")).isSelected());
				view.show(2, 0);
				((AbstractButton) named(view, "wave3")).doClick();
				assertEquals(Set.of(4), view.choices().getSkipped());
				view.show(2, 1);
				((AbstractButton) named(view, "wave4")).doClick();
				assertTrue(view.choices().getSkipped().isEmpty());
				view.show(FightSection.SETTINGS, 0);
				((JComboBox<?>) named(view, "tobRole")).setSelectedItem("Range DPS");
				assertEquals(Set.of(3, 5), view.choices().getSkipped());
				assertEquals(Integer.valueOf(4), view.choices().getGroupMax().get(2));
			});
		}
	}

	@Test
	public void anOmittedWaveStaysEditableWithoutHidingTheRoom() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		Fights.Fight raid = Fights.get("theatre of blood");
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			view.setFight(raid, 2);
			view.show(2, 1);
			((AbstractButton) named(view, "wave4")).doClick();
		});
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			view.setFight(raid, 2);
			view.show(2, 1);
			assertTrue(text(view, "pagePosition").endsWith("skipped"));
			assertTrue(((AbstractButton) named(view, "include2")).isSelected());
			assertFalse(((AbstractButton) named(view, "wave4")).isSelected());
			assertNull(named(view, "max4"));
			view.show(2, 7);
			assertNotNull(named(view, "max10"));
			assertNull(named(view, "wave10"));
			assertTrue(view.follow(List.of("nylocas toxobolos (small)"), null));
			assertTrue(view.follow(List.of("nylocas toxobolos (big)"), 8352));
			assertNotNull(named(view, "max10"));
			view.show(2, 1);
			((AbstractButton) named(view, "wave4")).doClick();
			assertTrue(view.choices().getSkipped().isEmpty());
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
			((AbstractButton) named(view, "pageNext")).doClick(0);
			assertNotNull(named(view, "styleTabs"));
			assertEquals(Collections.emptyList(), overflow(view, WIDTH));
			view.setHosted(true);
			assertEquals(Collections.emptyList(), overflow(view, HOSTED_WIDTH));
		});
	}

	/**
	 * The going-in page shows no prayer lines and no offensive prayer: each overhead the phases advise, named by phase,
	 * and separate pre-pot and carried potion rows, kept when the view rebuilds.
	 */
	@Test
	public void goingInShowsTheFightsOverheadsAndPrepots() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(new HashMap<>(), data);
			view.setFight(Fights.get("kalphite queen"), -1);
			// Best in slot assumes the best potions, so the page has some to show.
			view.showResult(queen, com.bestgearsetupfights.plan.FightSearch.Job.builder()
				.account(Account.builder().mode(SearchMode.UNLIMITED).build()).build());
			((AbstractButton) named(view, "pageNext")).doClick(0);
			assertEquals("Going in", text(view, "pageTitle"));
			goingIn(view);
			((FightResult) of(view, FightResult.class)).refreshSupplies();
			goingIn(view);
		});
	}

	private static void goingIn(Container view)
	{
		assertNull(named(view, "prayerPerKill"));
		assertNull(named(view, "protectionPrayer"));
		List<String> tips = new ArrayList<>();
		tips(view, tips);
		Map<com.bestgearsetupfights.calc.Overheads.Overhead, List<String>> advised =
			FightResult.overheads(queen, Account.builder().build());
		assertFalse("the Kalphite Queen advises an overhead", advised.isEmpty());
		assertEquals(advised.size(), count(view, "overheadIcon"));
		advised.forEach((overhead, phases) -> assertTrue(tips.toString(), tips.contains((overhead == null ? "No overhead needed"
			: overhead.toString()) + ": " + String.join(", ", phases))));
		assertTrue(texts(view).containsAll(List.of("Pre pot", "Bring in")));
		assertTrue(tips.toString(), tips.stream().anyMatch(t -> t.startsWith("Pre pot: ")));
		assertEquals(1, Collections.frequency(tips, "Bring in: Superantipoison"));
		// Each target's potions once, none the raid hands out.
		List<Potion> drunk = RaidKit.prepots(queen.getRows(), Account.builder().mode(SearchMode.UNLIMITED).build());
		assertEquals(drunk.size(), drunk.stream().map(Potion::getId).distinct().count());
		assertTrue(drunk.stream().noneMatch(Potion::isRaidSupply));
		var plan = ((FightSection) view).layout(true);
		var preparation = plan.getPreparation();
		var packed = plan.getInventory();
		assertEquals(drunk.size(), ((Container) named(view, "Pre pot")).getComponentCount());
		assertEquals(packed.stream().filter(cell -> !cell.isEmpty() && cell.get(0) >= FightResult.BOOST
			&& cell.get(0) < FightResult.FOOD).map(cell -> cell.get(1)).distinct().count(),
			((Container) named(view, "Bring in")).getComponentCount());
		assertEquals(drunk.size(), preparation.stream().filter(cell -> cell.get(0) == FightResult.BOOST
			&& drunk.stream().anyMatch(p -> p.getId() == cell.get(1))).count());
		for (Potion potion : drunk)
			assertTrue(preparation.stream().anyMatch(cell -> cell.get(0) == FightResult.BOOST && cell.get(1) == potion.getId()));
		Container carried = (Container) named(view, "carried");
		if (carried != null)
		{
			for (Component cell : carried.getComponents())
			{
				assertTrue("a carried item has Best Gear Setup's item options", !(cell instanceof JLabel)
					|| ((JLabel) cell).getToolTipText() == null || ((JLabel) cell).getComponentPopupMenu() != null);
			}
		}
		queen.getRows().forEach(row -> row.getSearched().getEngine().getPrayers().values().forEach(prayer ->
			assertFalse(tips.toString(), tips.contains(Game.titleCase(prayer.getName())))));
	}

	private static void tips(Container in, List<String> into)
	{
		for (Component c : in.getComponents())
		{
			if (turned(c))
			{
				continue;
			}
			if (c instanceof JComponent && ((JComponent) c).getToolTipText() != null)
			{
				into.add(((JComponent) c).getToolTipText());
			}
			if (c instanceof Container)
			{
				tips((Container) c, into);
			}
		}
	}

	@Test
	public void incompletePlansNeverShowACompletionTime()
	{
		FightPlanner.Row missing = new FightPlanner.Row("Missing", "", null, 0, null, null, null, List.of(),
			Double.POSITIVE_INFINITY, null, null, 0, 0);
		FightPlanner.Result empty = new FightPlanner.Result(queen.getFight(), null, null, List.of(), 8,
			List.of(missing), List.of(), 0, List.of(), List.of());
		assertEquals("no damage", FightSection.combatTime(empty));
		FightPlanner.Result raid = new FightPlanner.Result(Fights.get("theatre of blood"), null, queen.getWorn(),
			List.of(), 8, List.of(), List.of(), 0, List.of(), List.of(queen, empty));
		assertEquals("partial " + FightSection.time(queen.getTotalSeconds()), FightSection.combatTime(raid));
	}

	private static Component of(Container in, Class<?> type)
	{
		for (Component c : in.getComponents())
		{
			Component found = turned(c) ? null : type.isInstance(c) ? c : c instanceof Container ? of((Container) c, type) : null;
			if (found != null)
			{
				return found;
			}
		}
		return null;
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
			assertTrue(text(view, "durationEstimate").endsWith("Total " + FightSection.time(queen.getTotalSeconds() + 12)));
			JSpinner downtime = (JSpinner) named(view, "downtime");
			assertEquals(12, downtime.getValue());
			downtime.setValue(0);
			assertTrue(text(view, "durationEstimate").endsWith("only"));
			view.render();
			assertEquals(0, ((JSpinner) named(view, "downtime")).getValue());
			((AbstractButton) named(view, "pageNext")).doClick(0);
			assertEquals("one style tab for the gear going in", 1, ((Container) named(view, "styleTabs")).getComponentCount());
			assertNotNull(named(view, "statsToggle"));
			assertFalse("only Best Gear Setup's own line over the result", String.join("\n", texts(view)).contains("Switch slots: "));
			openDetails(view);
			assertTrue(String.join("\n", texts(view)).contains("Switch slots: " + queen.getSlots() + " of "));
			assertEquals(!queen.getCarried().isEmpty(), named(view, "carried") != null);
			assertTrue(text(view, "pagePosition").endsWith(FightSection.time(queen.getTotalSeconds())));
			assertEquals("Plan: " + FightSection.time(queen.getTotalSeconds()), text(view, "plannedTime"));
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
				assertEquals("Planned phase: " + FightSection.time(row.getSeconds()), text(view, "plannedTime"));
				assertEquals(Collections.emptyList(), overflow(view, HOSTED_WIDTH));
				hostedHeight = sameHeight(row.getLabel() + " hosted", hostedHeight, view, HOSTED_WIDTH);
				view.setHosted(false);
				height = sameHeight(row.getLabel(), height, view, WIDTH);
				view.setHosted(true);
			}
			assertTrue("the plan switches for a phase", switching > 0);
		});
	}

	@Test
	public void aSetupRowPlansThePhaseWithItsWeapon() throws Exception
	{
		Map<String, String> saved = new HashMap<>();
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(saved, data);
			view.setFight(Fights.get("kalphite queen"), -1);
			view.plan();
			view.showResult(queen, FightSearch.Job.builder().account(Account.builder().build()).build());
			view.show(0, 0);
			FightPlanner.Row phase = queen.getRows().get(0);
			List<com.bestgearsetupfights.calc.Setup> setups = FightResult.setups(phase,
				queen.getGroup().getTargets().get(0), null, null).get(phase.getTab());
			Gear other = setups.stream().map(s -> s.getLoadout().getWeapon())
				.filter(w -> w != null && w != phase.getOutfit().getWeapon()).findFirst().get();
			click(setupRow(view, Game.titleCase(other.getName())));
			assertEquals(phase.getTab(), view.choices().getStyles().get(0));
			assertEquals(Integer.valueOf(other.getId()), view.choices().getWeapons().get(0));
			assertEquals("2", saved.get("plans"));
			view.showResult(queen, FightSearch.Job.builder().account(Account.builder().build()).build());
			click(named(view, "auto0"));
			assertTrue(view.choices().getWeapons().isEmpty());
		});
	}

	private static Component setupRow(Container in, String name)
	{
		for (Component c : in.getComponents())
		{
			if (c instanceof JLabel && name.equals(((JLabel) c).getText()) && in instanceof JPanel
				&& String.valueOf(((JPanel) in).getToolTipText()).startsWith("Show"))
				return in;
			if (c instanceof Container)
			{
				Component row = setupRow((Container) c, name);
				if (row != null)
					return row;
			}
		}
		return null;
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

	/** The style tabs a target allows, after Auto. */
	private static List<Style.Type> styles(Fights.Target target)
	{
		var allowed = new ArrayList<Style.Type>(Collections.singletonList(null));
		Arrays.stream(Style.Type.values()).filter(target::allows).forEach(allowed::add);
		return allowed;
	}

	static boolean openDetails(Container in)
	{
		for (Component c : in.getComponents())
		{
			if (c instanceof javax.swing.JButton && Arrays.asList("Search details", "Plan details").contains(((javax.swing.JButton) c).getText()))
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

	/** Drags a Layout row by its room and drops it at the top of another's, or the bottom. */
	private static void drag(Container view, int from, int to, boolean below)
	{
		Panels.layOut(view, WIDTH);
		Component row = named(view, "layoutRow" + from);
		Component target = named(view, "layoutRow" + to);
		int y = target.getY() - row.getY() + (below ? target.getHeight() - 1 : 1);
		java.awt.event.MouseEvent moved = new java.awt.event.MouseEvent(row, java.awt.event.MouseEvent.MOUSE_DRAGGED, 0, 0, 5, y, 1, false);
		for (java.awt.event.MouseMotionListener listener : row.getMouseMotionListeners())
		{
			listener.mouseDragged(moved);
		}
		for (java.awt.event.MouseListener listener : row.getMouseListeners())
		{
			listener.mouseReleased(moved);
		}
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
			((AbstractButton) named(view, "pageNext")).doClick(0);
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
			((AbstractButton) named(view, "pageNext")).doClick(0);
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
			Panels.layOut(view, HOSTED_WIDTH);
			int y = SwingUtilities.convertPoint(named(view, "pageTitle"), 0, 0, view).y;
			view.showLoading();
			assertTrue(texts(view).contains("Loading game data..."));
			assertFalse(named(view, "fightProgress").isVisible());
			view.showSearching(2, 3);
			view.showProgress(0.5);
			Panels.layOut(view, HOSTED_WIDTH);
			assertEquals(y, SwingUtilities.convertPoint(named(view, "pageTitle"), 0, 0, view).y);
			assertEquals("Search 2 of 3", ((JProgressBar) named(view, "fightProgress")).getToolTipText());
			assertEquals(50, ((JProgressBar) named(view, "fightProgress")).getValue());
			view.showPlanning(1, 1, 0.75);
			assertEquals(75, ((JProgressBar) named(view, "fightProgress")).getValue());
			assertTrue("Planning from the searches...".equals(((JProgressBar) named(view, "fightProgress")).getToolTipText()));
			view.showSearching(1, 3);
			view.forget();
			assertFalse(named(view, "fightStatus").isVisible());
			view.showProgress(0.25);
			assertTrue("a later plan's progress, not the cancelled search", "Searching the targets".equals(((JProgressBar) named(view, "fightProgress")).getToolTipText()));
			assertEquals(25, ((JProgressBar) named(view, "fightProgress")).getValue());
			// A redraw keeps the status.
			view.render();
			assertTrue("Searching the targets".equals(((JProgressBar) named(view, "fightProgress")).getToolTipText()));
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
			view.show(FightSection.SETTINGS, 0);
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
			FightSettings hosted = new FightSettings(Panels.config(saved), Panels.saving(saved), null, true);
			assertNotNull(named(hosted, "switchSlots"));
			assertNull(named(hosted, "partySize"));
			assertNull(named(hosted, "challengeMode"));
			assertEquals(0, hosted.changed());
			((JSpinner) named(hosted, "raidSwitchSlots")).setValue(12);
			assertEquals("12", saved.get("raidSwitchSlots"));
			assertEquals(1, hosted.changed());
			assertEquals(Collections.emptyList(), overflow(hosted, HOSTED_WIDTH - 12));

			FightSettings own = new FightSettings(Panels.config(saved), Panels.saving(saved), null, false);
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
			((AbstractButton) named(view, "pageNext")).doClick(0);
			String details = ((JLabel) named(view, "searchDetails")).getText();
			assertTrue(details, details.contains("Mode: Owned items only. Assumes the strongest prayers"));
			view.showResult(queen, Panels.job(Account.builder().bankKnown(false).mode(SearchMode.UNLIMITED).build()));
			assertNull("nothing a bank would add", named(view, "fightWarnings"));
			List<FightPlanner.Row> rows = new ArrayList<>(queen.getRows());
			rows.add(new FightPlanner.Row("Unhurt", "x", null, 4, null, null, null, Collections.emptyList(), Double.POSITIVE_INFINITY, null, null, 0, 0));
			view.showResult(new FightPlanner.Result(queen.getFight(), null, queen.getWorn(), queen.getCarried(),
				queen.getSlotLimit(), rows, queen.getSpecs(), queen.getEnergy(), queen.getNotes(), queen.getGroups()),
				Panels.job(Account.builder().build()));
			details = ((JLabel) named(view, "searchDetails")).getText();
			assertTrue(details, details.contains(", leaving out 1 target nothing damages"));
			view.showResult(new FightPlanner.Result(queen.getFight(), null, null, Collections.emptyList(), 8,
				Collections.emptyList(), Collections.emptyList(), 0, Collections.emptyList(), Collections.emptyList()),
				Panels.job(Account.builder().build()));
			assertTrue(said(view, "No usable gear found."));
			Fights.Fight tob = Fights.get("theatre of blood");
			view.setFight(tob, -1);
			view.showResult(new FightPlanner.Result(tob, null, null, Collections.emptyList(), 8, Collections.emptyList(),
				Collections.emptyList(), 0, Collections.emptyList(), Collections.emptyList()), Panels.job(Account.builder().build()));
			assertTrue(said(view, "Every room is left out"));
			assertEquals(Collections.emptyList(), overflow(view, WIDTH));
		});
	}

	@Test
	public void errorsCollapseInEveryModeAndView() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			FightSection view = Panels.section(new HashMap<>(), data);
			Fights.Fight raid = Fights.get("tombs of amascut");
			view.setFight(raid, -1);
			List<String> notes = List.of("Room A: no usable setup.", "Room B: no Magic setup was found.");
			FightPlanner.Result room = new FightPlanner.Result(raid, raid.getGroups().get(0), null, List.of(), 8, List.of(), List.of(), 0, notes, List.of());
			FightPlanner.Result empty = new FightPlanner.Result(raid, null, null, List.of(), 8,
				List.of(), List.of(), 0, notes, List.of(room));
			for (SearchMode mode : SearchMode.values())
			{
				for (boolean hosted : new boolean[]{true, false})
				{
					view.setHosted(hosted);
					view.showResult(empty, Panels.job(Account.builder().mode(mode).bankKnown(false).build()));
					view.show(-1, 0);
					JLabel warning = (JLabel) named(view, "fightWarnings");
					assertEquals(new java.awt.Color(0xFF6B6B), warning.getForeground());
					assertFalse(said(view, "Room A:"));
					assertFalse(said(view, "Room B:"));
					assertFalse(said(view, "Nothing the plan may use"));
					if (mode == SearchMode.INVENTORY_ONLY)
					{
						assertTrue(said(view, "Equip or carry gear"));
					}
					if (mode == SearchMode.OWNED_ONLY)
					{
						assertTrue(said(view, "Open your bank"));
					}
					for (int n = 0; n < 2; n++)
					{
						warning.dispatchEvent(new java.awt.event.MouseEvent(warning, java.awt.event.MouseEvent.MOUSE_CLICKED,
							0, 0, 1, 1, 1, false));
						assertEquals(n == 0, said(view, "Room B:"));
					}
				}
			}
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

package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.laf.RuneLiteLAF;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;

/**
 * Pictures for review, at twice their size: this plugin's own panel before, while and after planning, and the fight
 * plan section at the width Best Gear Setup shows it, with Best in slot plans of Zulrah, the Alchemical Hydra and the
 * raids, including a partial Chambers kit. Runs only with {@code -Dbgsf.shots=<directory>}.
 */
public class PanelRenderTest
{
	private static File directory() throws Exception
	{
		String dir = System.getProperty("bgsf.shots");
		Assume.assumeTrue("set -Dbgsf.shots=<directory> to render", dir != null);
		File out = new File(dir);
		out.mkdirs();
		OwnershipRules.init(RuneLiteAPI.GSON);
		SwingUtilities.invokeAndWait(() ->
		{
			RuneLiteLAF.setup();
			Theme.use(Theme.valueOf(System.getProperty("bgsf.theme", "CLASSIC")));
		});
		return out;
	}

	@Test
	public void settings() throws Exception
	{
		File out = directory();
		Game data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		SwingUtilities.invokeAndWait(() ->
		{
			var view = Panels.section(new HashMap<>(), data);
			for (boolean hosted : new boolean[]{true, false})
			{
				view.setHosted(hosted);
				for (String key : java.util.List.of("zulrah", "chambers of xeric", "tombs of amascut", "theatre of blood", "the fractured archive"))
				{
					view.setFight(Fights.get(key), -1);
					write(view, hosted ? 196 : PluginPanel.PANEL_WIDTH, new File(out, (hosted ? "host-" : "own-") + key + ".png"));
				}
			}
		});
	}

	/** Compare the same Chambers kit with and without a weapon lock, including a partial plan's warnings. */
	@Test
	public void chambersGoingIn() throws Exception
	{
		File out = directory();
		Game data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		var search = Panels.search();
		try
		{
			for (boolean locked : new boolean[]{true, false})
			{
				var job = Panels.chambers(data, locked);
				var result = Panels.plan(search, job);
				Assert.assertNotNull(result.initial);
				SwingUtilities.invokeAndWait(() -> chambers(out, job, result, Panels.SCOUT, locked));
			}
		}
		finally
		{
			search.stop();
		}
	}

	private static void chambers(File out, FightSearch.Job job, FightPlanner.Result result, String scout, boolean locked)
	{
		for (boolean hosted : new boolean[]{true, false})
		{
			var saved = new HashMap<>(Map.of("fight", job.fight.key, "choices", scout, "partySize", String.valueOf(job.party),
				"raidSwitchSlots", String.valueOf(job.switchSlots), "maxSwitches", String.valueOf(job.maxSwitches),
				"mode", job.account.mode.name()));
			var view = Panels.section(saved, job.data);
			JComponent panel = view;
			if (hosted)
			{
				view.setHosted(true);
				view.setFight(job.fight, -1);
			}
			else
			{
				var standalone = new FightsPanel(Panels.config(saved), view, Panels.saving(saved));
				standalone.setLoaded();
				panel = standalone;
			}
			view.showResult(result, job);
			view.show(-1, 0);
			if (locked) Assert.assertNotNull(PanelLayoutTest.named(view, "fightWarnings"));
			int width = hosted ? 196 : PluginPanel.PANEL_WIDTH;
			String name = (hosted ? "hosted" : "standalone") + "-cox-" + (locked ? "locked" : "unlocked");
			write(panel, width, new File(out, name + ".png"));
			Assert.assertTrue(PanelLayoutTest.openDetails(view));
			write(panel, width, new File(out, name + "-details.png"));
		}
	}

	@Test
	public void render() throws Exception
	{
		File out = directory();
		Game data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		Account bis = Account.builder().mode(SearchMode.UNLIMITED).levelsKnown(true).build();
		FightSearch search = Panels.search();
		FightPlanner.Result zulrah = Panels.plan(search, data, "zulrah", bis);
		FightPlanner.Result hydra = Panels.plan(search, data, "alchemical hydra", bis);
		var normal = FightChoices.NONE.raidPlan(Fights.get("theatre of blood"));
		FightPlanner.Result tob = Panels.plan(search, data, "theatre of blood", bis, normal);
		FightChoices duties = normal.preset("North freeze").withWave(4, false);
		FightPlanner.Result freezer = Panels.plan(search, data, "theatre of blood", bis, duties);
		FightPlanner.Result cox = Panels.plan(search, data, "chambers of xeric", bis,
			FightChoices.NONE.raidPlan(Fights.get("chambers of xeric")));
		var paths = FightChoices.NONE.raidPlan(Fights.get("tombs of amascut"));
		FightPlanner.Result toa = Panels.plan(search, data, "tombs of amascut", bis, paths);
		FightChoices tactics = paths.withManual(true).option(Toa.WALK, true).option(Toa.ADRENALINE, true)
			.option(Toa.DRAINING, true).option(Toa.HEAL, true);
		FightPlanner.Result expert = Panels.plan(search, data, "tombs of amascut", bis, tactics);
		String archive = "the fractured archive";
		var options = FightChoices.NONE.withXarthFreezer(true).raidPlan(Fights.get(archive));
		var planned = Panels.plan(search, data, archive, bis, options);
		search.stop();

		SwingUtilities.invokeAndWait(() ->
		{
			// This plugin's own panel.
			Map<String, String> saved = new HashMap<>();
			saved.put("mode", SearchMode.BUDGET.name());
			FightSection view = Panels.section(saved, data);
			FightsPanel panel = new FightsPanel(Panels.config(saved), view, Panels.saving(saved));
			panel.setLoaded();
			write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-before.png"));
			view.plan();
			view.showSearching(2, 3);
			view.showProgress(0.4);
			write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-planning.png"));
			view.showResult(zulrah, Panels.job(bis));
			write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-settings.png"));
			view.show(-1, 0);
			write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-zulrah.png"));
			view.show(0, 0);
			write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-zulrah-page2.png"));
			view.show(0, 1);
			write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-zulrah-page3.png"));
			view.setFight(Fights.get("theatre of blood"), -1);
			view.showResult(tob, Panels.job(bis));
			view.show(-1, 0);
			write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-tob.png"));
			view.show(2, 1);
			write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-tob-nylocas.png"));

			// As Best Gear Setup shows the section, in place of its result.
			Map<String, String> settings = new HashMap<>();
			settings.put("choices", FightChoices.format(Map.of("theatre of blood", duties)));
			FightSection maiden = Panels.section(settings, data);
			maiden.setHosted(true);
			maiden.setFight(Fights.get("theatre of blood"), 0);
			maiden.showResult(freezer, Panels.job(bis).toBuilder().party(4).choices(duties).build());
			maiden.show(FightSection.SETTINGS, 0);
			write(maiden, 196, new File(out, "hosted-role.png"));
			maiden.show(3, 0);
			write(maiden, 196, new File(out, "hosted-team.png"));
			maiden.show(0, 1);
			write(maiden, 196, new File(out, "hosted-freeze.png"));
			maiden.show(5, 1);
			write(maiden, 196, new File(out, "hosted-verzik-p2.png"));
			maiden.show(4, 0);
			write(maiden, 196, new File(out, "hosted-xarpus.png"));
			maiden.show(2, 1);
			write(maiden, 196, new File(out, "hosted-skipped-wave.png"));
			settings.put("choices", FightChoices.format(Map.of("tombs of amascut", tactics)));
			FightSection tombs = Panels.section(settings, data);
			tombs.setHosted(true);
			tombs.setFight(expert.getFight(), -1);
			tombs.showResult(expert, Panels.job(bis).toBuilder().choices(tactics).build());
			tombs.show(FightSection.SETTINGS, 0);
			((javax.swing.JButton) PanelLayoutTest.named(tombs, "invocations")).doClick(0);
			write(tombs, 196, new File(out, "hosted-toa-options.png"));
			tombs.show(-1, 0);
			write(tombs, 196, new File(out, "hosted-toa-kit.png"));
			tombs.show(1, 1);
			write(tombs, 196, new File(out, "hosted-toa-boulders.png"));
			settings.put("choices", FightChoices.format(Map.of(archive, options)));
			var tfa = Panels.section(settings, data);
			tfa.setHosted(true);
			tfa.setFight(planned.getFight(), -1);
			tfa.showResult(planned, Panels.job(bis).toBuilder().choices(options).build());
			tfa.show(-1, 0);
			write(tfa, 196, new File(out, "hosted-archive-kit.png"));
			FightSection hosted = Panels.section(new HashMap<>(), data);
			hosted.setHosted(true);
			Object[][] shots = {{"zulrah", zulrah, -1}, {"alchemical hydra", hydra, -1}, {"theatre of blood", tob, 3},
				{"chambers of xeric", cox, 0}, {"tombs of amascut", toa, 2}};
			for (Object[] shot : shots)
			{
				hosted.setFight(Fights.get((String) shot[0]), (Integer) shot[2]);
				hosted.showResult((FightPlanner.Result) shot[1], Panels.job(bis));
				write(hosted, 196, new File(out, "hosted-" + ((String) shot[0]).replace(' ', '-') + ".png"));
			}
			// The Layout page of each raid.
			Object[][] layouts = {{"theatre of blood", tob}, {"chambers of xeric", cox}, {"tombs of amascut", toa}, {"the fractured archive", null}};
			for (Object[] shot : layouts)
			{
				hosted.setFight(Fights.get((String) shot[0]), -1);
				if (shot[1] != null)
				{
					hosted.showResult((FightPlanner.Result) shot[1], Panels.job(bis));
				}
				hosted.show(FightSection.LAYOUT, 0);
				write(hosted, 196, new File(out, "hosted-layout-" + ((String) shot[0]).replace(' ', '-') + ".png"));
				view.setFight(Fights.get((String) shot[0]), -1);
				view.show(FightSection.LAYOUT, 0);
				write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-layout-" + ((String) shot[0]).replace(' ', '-') + ".png"));
			}
		});
	}

	private static void write(JComponent c, int width, File file)
	{
		// Again once wrapped text has its width, as the client's revalidation does.
		for (int pass = 0; pass < 3; pass++)
		{
			Panels.layOut(c, width);
		}
		BufferedImage image = new BufferedImage(width * 2, c.getHeight() * 2, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = image.createGraphics();
		g.scale(2, 2);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		c.printAll(g);
		g.dispose();
		try
		{
			ImageIO.write(image, "png", file);
		}
		catch (java.io.IOException e)
		{
			throw new IllegalStateException(e);
		}
	}
}

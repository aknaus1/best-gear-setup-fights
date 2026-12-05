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
import org.junit.Assume;
import org.junit.Test;

/**
 * Pictures of the real panel for review, at twice its size: before planning, with Best in slot plans of Zulrah, the
 * Alchemical Hydra and the three raids (party of four, raid level 300), and as Best Gear Setup would host
 * it. Runs only with {@code -Dbgsf.shots=<directory>}.
 */
public class PanelRenderTest
{
	@Test
	public void render() throws Exception
	{
		String dir = System.getProperty("bgsf.shots");
		Assume.assumeTrue("set -Dbgsf.shots=<directory> to render", dir != null);
		File out = new File(dir);
		out.mkdirs();
		OwnershipRules.init(RuneLiteAPI.GSON);
		Game data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		Account bis = Account.builder().mode(SearchMode.UNLIMITED).levelsKnown(true).build();
		FightSearch search = Panels.search();
		FightPlanner.Result zulrah = Panels.plan(search, data, "zulrah", bis);
		FightPlanner.Result hydra = Panels.plan(search, data, "alchemical hydra", bis);
		FightPlanner.Result tob = Panels.plan(search, data, "theatre of blood", bis);
		FightPlanner.Result cox = Panels.plan(search, data, "chambers of xeric", bis);
		FightPlanner.Result toa = Panels.plan(search, data, "tombs of amascut", bis);
		search.stop();

		Map<String, String> saved = new HashMap<>();
		saved.put("mode", SearchMode.UNLIMITED.name());
		SwingUtilities.invokeAndWait(() ->
		{
			RuneLiteLAF.setup();
			FightsView view = new FightsView(Panels.config(saved), Panels.items(data), Panels.saving(saved));
			FightsPanel panel = new FightsPanel(view);
			view.setLoaded();
			write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-before.png"));
			view.showResult(zulrah, Panels.job(bis));
			write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-zulrah.png"));
			saved.put("fight", "alchemical hydra");
			view.showResult(hydra, Panels.job(bis));
			view.rebuild();
			write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-hydra.png"));
			panel.remove(view);
			view.setHosted(true);
			write(view, 196, new File(out, "hosted-hydra.png"));
			saved.put("partySize", "4");
			saved.put("fight", "tombs of amascut");
			view.showResult(toa, Panels.job(bis));
			view.rebuild();
			write(view, 196, new File(out, "hosted-toa.png"));
			saved.put("fight", "chambers of xeric");
			view.showResult(cox, Panels.job(bis));
			view.rebuild();
			write(view, 196, new File(out, "hosted-cox.png"));
			saved.put("fight", "theatre of blood");
			view.showResult(tob, Panels.job(bis));
			view.rebuild();
			write(view, 196, new File(out, "hosted-tob.png"));
			view.setHosted(false);
			panel.add(view);
			saved.put("fight", "theatre of blood");
			view.showResult(tob, Panels.job(bis));
			view.rebuild();
			write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-tob.png"));
			saved.put("fight", "chambers of xeric");
			saved.put("choices", "chambers of xeric:|icedemon=x,vespula=x,greatolm=2|");
			view.showResult(cox, Panels.job(bis));
			view.rebuild();
			write(panel, PluginPanel.PANEL_WIDTH, new File(out, "standalone-cox.png"));
		});
	}

	private static void write(JComponent c, int width, File file)
	{
		Panels.layOut(c, width);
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

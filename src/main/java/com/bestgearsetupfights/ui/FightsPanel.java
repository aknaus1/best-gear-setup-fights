package com.bestgearsetupfights.ui;

import java.awt.*;
import java.awt.image.BufferedImage;
import lombok.Getter;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;

/** This plugin's own side panel, holding the content while Best Gear Setup isn't showing it. */
public class FightsPanel extends PluginPanel
{
	@Getter
	private final FightsView view;

	public FightsPanel(FightsView view)
	{
		this.view = view;
		add(view);
	}

	/** Swing thread: the content is back from Best Gear Setup, detached and possibly recoloured by its theme. */
	public void takeBack()
	{
		add(view);
		view.setHosted(false);
		revalidate();
		repaint();
	}

	/** The side-panel button: a plain shield with two crossed blades. */
	public static BufferedImage icon()
	{
		BufferedImage icon = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = icon.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		Polygon shield = new Polygon(new int[]{2, 13, 13, 7, 2}, new int[]{2, 2, 8, 14, 8}, 5);
		g.setColor(ColorScheme.BRAND_ORANGE);
		g.fillPolygon(shield);
		g.setColor(ColorScheme.DARKER_GRAY_COLOR);
		g.setStroke(new BasicStroke(1.6f));
		g.drawLine(4, 4, 11, 11);
		g.drawLine(11, 4, 4, 11);
		g.dispose();
		return icon;
	}
}

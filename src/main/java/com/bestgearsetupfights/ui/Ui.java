package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.data.Gear;
import java.awt.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/** Small Swing parts in RuneLite's colours and fonts, sized for the 225 px side panel. */
final class Ui
{
	/** Wrapped text's width in CSS px, which Swing draws 1.3 times wider: about 185 px, inside the side panel's padding. */
	static final int WRAP = 142;
	static final int TILE = 36;

	private Ui()
	{
	}

	/** Children stacked top to bottom, each the column's full width. */
	static JPanel column(Color background)
	{
		JPanel panel = new JPanel(new GridBagLayout())
		{
			@Override
			public Component add(Component c)
			{
				GridBagConstraints g = new GridBagConstraints();
				g.gridx = 0;
				g.gridy = getComponentCount();
				g.weightx = 1;
				g.fill = GridBagConstraints.HORIZONTAL;
				g.insets = new Insets(getComponentCount() == 0 ? 0 : 4, 0, 0, 0);
				super.add(c, g);
				return c;
			}
		};
		panel.setOpaque(background != null);
		panel.setBackground(background);
		return panel;
	}

	static JLabel label(String text, Font font, Color color)
	{
		JLabel label = new JLabel(text);
		label.setFont(font);
		label.setForeground(color);
		return label;
	}

	static JLabel header(String text)
	{
		return label(text, FontManager.getRunescapeBoldFont(), ColorScheme.BRAND_ORANGE);
	}

	/** Text wrapped to the panel's width. */
	static JLabel text(String text, Color color)
	{
		return label("<html><div style='width:" + WRAP + "px'>" + escape(text) + "</div></html>", FontManager.getRunescapeSmallFont(), color);
	}

	/** Plain text made safe inside a label's HTML. */
	static String escape(String text)
	{
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	/** The left part takes the room the right parts leave. */
	static JPanel row(Component left, Component... right)
	{
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setOpaque(false);
		row.add(left, BorderLayout.CENTER);
		JPanel east = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
		east.setOpaque(false);
		for (Component c : right)
		{
			east.add(c);
		}
		row.add(east, BorderLayout.EAST);
		return row;
	}

	static <T> JComboBox<T> combo(T[] items, int width)
	{
		JComboBox<T> combo = new JComboBox<>(items);
		combo.setFont(FontManager.getRunescapeSmallFont());
		combo.setFocusable(false);
		if (width > 0)
		{
			combo.setPreferredSize(new Dimension(width, 22));
		}
		return combo;
	}

	/** An item's icon on a slot tile, named in its tooltip; an empty tile for null. */
	static JLabel tile(Gear item, ItemManager items)
	{
		JLabel tile = new JLabel();
		tile.setHorizontalAlignment(SwingConstants.CENTER);
		tile.setPreferredSize(new Dimension(TILE, TILE));
		tile.setOpaque(true);
		tile.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		tile.setBorder(BorderFactory.createLineBorder(ColorScheme.MEDIUM_GRAY_COLOR));
		if (item != null)
		{
			items.getImage(item.getId()).addTo(tile);
			String name = item.getName();
			tile.setToolTipText(name.isEmpty() ? null : Character.toUpperCase(name.charAt(0)) + name.substring(1));
		}
		return tile;
	}

	/** Item tiles, a few to a line, keeping their size. */
	static JPanel tiles(List<Gear> gear, ItemManager items)
	{
		JPanel grid = new JPanel(new GridLayout(0, 5, 2, 2));
		grid.setOpaque(false);
		gear.forEach(item -> grid.add(tile(item, items)));
		return left(grid);
	}

	/** At its own size on the left. */
	static JPanel left(Component c)
	{
		JPanel wrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		wrap.setOpaque(false);
		wrap.add(c);
		return wrap;
	}

	static JPanel box()
	{
		JPanel box = column(ColorScheme.DARKER_GRAY_COLOR);
		box.setBorder(new EmptyBorder(5, 6, 6, 6));
		return box;
	}
}

package com.bestgearsetupfights.ui;

import java.awt.*;
import java.awt.event.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/**
 * The small layout helpers of Best Gear Setup's sidebar that its mirrored controls and cards use, and that this
 * plugin's panels are built with so they come out the same. Written here: Best Gear Setup's Sidebar is its whole panel.
 */
final class Sidebar
{
	/** The narrowest column wrapped text is shown in: a card inside Best Gear Setup's panel. */
	static final int WRAP = 168;
	/** The width Best Gear Setup wraps its result text to. */
	static final int HTML_WIDTH = 160;
	/** Hover text stays under 10 words in total. */
	static final int TIP_WORDS = 9;

	private Sidebar()
	{
	}

	static JPanel left(Component c)
	{
		JPanel p = darkPanel(new BorderLayout());
		p.add(c);
		p.setMinimumSize(new Dimension(0, 0));
		p.setAlignmentX(Component.LEFT_ALIGNMENT);
		return p;
	}

	/** Stacks the panel's children top to bottom, in the sidebar's colour. */
	static void column(JPanel panel)
	{
		panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
		panel.setBackground(ColorScheme.DARK_GRAY_COLOR);
	}

	/** Stacks the panel's children top to bottom, painting nothing so what holds it shows through. */
	static void clearColumn(JPanel panel)
	{
		panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
		panel.setOpaque(false);
	}

	static JPanel darkPanel(LayoutManager layout)
	{
		JPanel p = new JPanel(layout);
		p.setBackground(ColorScheme.DARK_GRAY_COLOR);
		return p;
	}

	static JPanel clearPanel(LayoutManager layout)
	{
		JPanel p = new JPanel(layout);
		p.setOpaque(false);
		return p;
	}

	static JLabel small(String text, Color color)
	{
		JLabel label = new JLabel(text);
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(color);
		label.setBorder(BorderFactory.createEmptyBorder());
		return label;
	}

	/** A full-width gap this tall in a column. */
	static JPanel spacer(int height)
	{
		JPanel p = clearPanel(new FlowLayout());
		p.setPreferredSize(new Dimension(1, height));
		p.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
		p.setAlignmentX(Component.LEFT_ALIGNMENT);
		return p;
	}

	/** A section heading: bold, in the theme's accent. */
	static JPanel heading(String text)
	{
		JLabel header = new JLabel(text);
		header.setFont(FontManager.getRunescapeBoldFont());
		header.setForeground(Theme.color("accent"));
		header.setBorder(new EmptyBorder(8, 0, 2, 0));
		JPanel row = left(header);
		Controls.ownColours(header);
		return row;
	}

	/** Small grey text that wraps to the width it is given. */
	static JPanel note(String text)
	{
		return left(text(text, ColorScheme.LIGHT_GRAY_COLOR));
	}

	/** Small wrapping text in this colour. */
	static JTextArea text(String text, Color color)
	{
		JTextArea area = new JTextArea(text);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		area.setEditable(false);
		area.setFocusable(false);
		area.setOpaque(false);
		area.setFont(FontManager.getRunescapeSmallFont());
		area.setForeground(color);
		area.setBorder(new EmptyBorder(2, 0, 2, 0));
		// Wrapped for a narrow column until it is laid out, so its preferred height is never one long line's.
		area.setSize(WRAP, Short.MAX_VALUE);
		return area;
	}

	/** The component at its own size in the middle of a full-width row. */
	static JPanel centred(Component c)
	{
		JPanel row = clearPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
		row.add(c);
		row.setAlignmentX(Component.LEFT_ALIGNMENT);
		return row;
	}

	/** A caption above a full-width control. */
	static JPanel captioned(String caption, JComponent control, String tip)
	{
		JPanel row = clearPanel(new BorderLayout(4, 2));
		JLabel label = Controls.caption(caption);
		label.setLabelFor(control);
		control.setToolTipText(tip);
		row.add(label, BorderLayout.NORTH);
		row.add(control);
		return spaced(row);
	}

	/** A label beside a compact control such as a spinner. */
	static JPanel inline(String caption, JComponent control, String tip)
	{
		JPanel row = clearPanel(new BorderLayout(4, 0));
		JLabel label = small(caption, Color.WHITE);
		label.setLabelFor(control);
		label.setToolTipText(tip);
		control.setToolTipText(tip);
		row.add(label);
		row.add(control, BorderLayout.EAST);
		return spaced(row);
	}

	private static JPanel spaced(JPanel row)
	{
		JPanel wrap = left(row);
		wrap.setOpaque(false);
		wrap.setBorder(new EmptyBorder(3, 0, 1, 0));
		return wrap;
	}

	/** A whole-number spinner styled as a field; {@code onChange} hears the values the player sets. */
	static JSpinner spinner(String name, int min, int max, int value, java.util.function.IntConsumer onChange)
	{
		JSpinner spinner = new JSpinner(new SpinnerNumberModel(Math.max(min, Math.min(max, value)), min, max, 1));
		spinner.setName(name);
		spinner.setEditor(new JSpinner.NumberEditor(spinner, "#"));
		((JSpinner.DefaultEditor) spinner.getEditor()).getTextField().setColumns(3);
		Controls.field(spinner);
		spinner.addChangeListener(e -> onChange.accept(((Number) spinner.getValue()).intValue()));
		return spinner;
	}

	/** A drop-down styled as a field, which doesn't take the keyboard. */
	static <T> JComboBox<T> combo(String name, java.util.List<T> values, T selected)
	{
		JComboBox<T> box = new JComboBox<>();
		values.forEach(box::addItem);
		box.setSelectedItem(selected);
		box.setName(name);
		box.setFocusable(false);
		box.setFont(FontManager.getRunescapeSmallFont());
		// Sized by the column it is in, not by its longest entry.
		box.setPrototypeDisplayValue(null);
		box.setMinimumSize(new Dimension(0, box.getPreferredSize().height));
		box.setPreferredSize(new Dimension(40, box.getPreferredSize().height));
		Controls.field(box);
		return box;
	}

	/** The hand cursor, over something that can be clicked. */
	static void hand(Component c)
	{
		c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
	}

	static void onClick(Component c, Runnable action)
	{
		hand(c);
		c.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				action.run();
			}
		});
	}

	/** Gives {@code c} the background {@code over} supplies while the mouse is over it, and {@code out}'s once it leaves. */
	static void hover(Component c, Supplier<Color> over, Supplier<Color> out)
	{
		c.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseEntered(MouseEvent e)
			{
				c.setBackground(over.get());
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				c.setBackground(out.get());
			}
		});
	}

	/** Makes {@code p} a full-width gap {@code height} tall in a column. */
	static JPanel strut(JPanel p, int height)
	{
		p.setPreferredSize(new Dimension(1, height));
		p.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
		p.setAlignmentX(Component.LEFT_ALIGNMENT);
		return p;
	}

	static String html(String body)
	{
		return html(body, HTML_WIDTH);
	}

	static String html(String body, int width)
	{
		return "<html><body style='width:" + width + "px'>" + body + "</body></html>";
	}

	/**
	 * A tooltip of HTML lines, most important first: the first always shows and later lines are left out once the
	 * total would pass {@link #TIP_WORDS}. Null or empty lines are skipped; null when nothing is left.
	 */
	static String tip(String... lines)
	{
		List<String> kept = new ArrayList<>();
		int words = 0;
		for (String line : lines)
		{
			if (line == null || line.isEmpty())
			{
				continue;
			}
			int count = words(line);
			if (!kept.isEmpty() && words + count > TIP_WORDS)
			{
				continue;
			}
			kept.add(line);
			words += count;
		}
		if (kept.isEmpty())
		{
			return null;
		}
		return kept.size() == 1 && !kept.get(0).contains("<") ? kept.get(0) : "<html>" + String.join("<br>", kept) + "</html>";
	}

	/** Words in hover text: tags are spaces; a word has a letter or digit. */
	static int words(String text)
	{
		int count = 0;
		for (String word : text.replaceAll("<[^>]*>|&[a-z]+;", " ").trim().split("\\s+"))
		{
			if (word.chars().anyMatch(Character::isLetterOrDigit))
			{
				count++;
			}
		}
		return count;
	}

	static void setSmall(JLabel label, Color color)
	{
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(color);
		label.setBorder(BorderFactory.createEmptyBorder());
	}

	static String escape(String s)
	{
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}

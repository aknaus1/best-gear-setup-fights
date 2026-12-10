package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.FightsConfig;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.plan.Fights;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/**
 * This plugin's own side panel, for when Best Gear Setup isn't showing the fight plan: what Best Gear Setup otherwise
 * supplies (the fight, the mode and budget, the party and raid settings and a button to plan) above the same plan
 * section, built from the same controls. Swing thread only.
 */
public class FightsPanel extends PluginPanel
{
	private final transient FightsConfig config;
	private final transient FightSection section;
	private final transient List<Fights.Fight> fights = new ArrayList<>(Fights.all());
	private final JComboBox<String> picker;
	private final JComboBox<SearchMode> mode;
	private final JTextField budget = new JTextField();
	private final JPanel budgetRow;
	private final FightSettings settings;
	private final transient SidebarSection.Accordion cards = new SidebarSection.Accordion(true);
	private final transient SettingRows rows;
	private final JButton plan = new JButton("Loading game data...");
	private final JPanel holder = Sidebar.clearPanel(new BorderLayout());
	private boolean syncing;

	public FightsPanel(FightsConfig config, FightSection section, FightSection.Actions actions)
	{
		this.config = config;
		this.section = section;
		fights.addAll(Fights.raids());
		JPanel content = new JPanel();
		Sidebar.column(content);

		JLabel title = new JLabel("Best Gear Setup: Fights");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(ColorScheme.BRAND_ORANGE);
		title.setBorder(new EmptyBorder(0, 0, 4, 0));
		content.add(Sidebar.left(title));

		List<String> names = new ArrayList<>();
		fights.forEach(fight -> names.add(fight.getName()));
		picker = Sidebar.combo("fight", names, fight().getName());
		// The raids follow the boss fights, below a line.
		int firstRaid = Fights.all().size();
		ListCellRenderer<? super String> plain = picker.getRenderer();
		picker.setRenderer((list, value, index, selected, focus) ->
		{
			Component c = plain.getListCellRendererComponent(list, value, index, selected, focus);
			if (index != firstRaid)
			{
				return c;
			}
			JPanel line = Sidebar.clearPanel(new BorderLayout());
			line.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ColorScheme.LIGHT_GRAY_COLOR));
			line.add(c);
			return line;
		});
		picker.addActionListener(e ->
		{
			if (!syncing)
			{
				Fights.Fight picked = fights.get(Math.max(0, picker.getSelectedIndex()));
				actions.save("fight", picked.getKey());
				section.setFight(picked, -1);
				label(picked);
			}
		});
		content.add(Sidebar.captioned("Fight", picker, "The boss fight or raid to plan"));

		mode = Sidebar.combo("mode", Arrays.asList(SearchMode.values()), config.mode());
		mode.addActionListener(e ->
		{
			if (!syncing)
			{
				actions.save("mode", ((SearchMode) mode.getSelectedItem()).name());
				follow();
				section.replan();
			}
		});
		content.add(Sidebar.captioned("Mode", mode, "Which items a plan may use: yours, yours plus a budget, or anything"));

		budget.setName("budget");
		budget.setText(config.budget());
		budget.setFont(FontManager.getRunescapeSmallFont());
		Controls.field(budget);
		Runnable commit = () ->
		{
			String text = budget.getText().trim();
			if (!syncing && !text.equals(config.budget()))
			{
				actions.save("budget", text);
				section.replan();
			}
		};
		budget.addActionListener(e -> commit.run());
		budget.addFocusListener(new FocusAdapter()
		{
			@Override
			public void focusLost(FocusEvent e)
			{
				commit.run();
			}
		});
		budgetRow = Sidebar.captioned("Budget", budget, "GP to spend on items you don't own, e.g. 750k, 50m or 1.2b");
		content.add(budgetRow);
		content.add(Sidebar.spacer(4));

		settings = new FightSettings(config, actions, true);
		rows = new SettingRows(settings::changed);
		SidebarSection card = cards.create("fightSettings", "Fight settings");
		card.setAlignmentX(LEFT_ALIGNMENT);
		card.getContent().add(settings);
		content.add(card);
		content.add(Sidebar.spacer(6));

		plan.setName("plan");
		plan.setEnabled(false);
		plan.setFocusable(false);
		Controls.primary(plan);
		plan.addActionListener(e -> section.plan());
		JPanel button = Sidebar.left(plan);
		button.setOpaque(false);
		content.add(button);

		holder.setAlignmentX(LEFT_ALIGNMENT);
		content.add(holder);

		JPanel tip = Controls.framed(new BorderLayout(), 2, 3, Theme.color("accent"));
		tip.setName("recommendation");
		JLabel name = new JLabel("Best Gear Setup");
		name.setFont(FontManager.getRunescapeBoldFont());
		name.setForeground(ColorScheme.BRAND_ORANGE);
		tip.add(name, BorderLayout.NORTH);
		tip.add(Sidebar.text("With the Best Gear Setup plugin, the fight plan shows under its result for the boss or raid you"
			+ " search there, and plans with its storage tracking, item locks, gear rules and settings. To get it, search"
			+ " the Plugin Hub for \"Best Gear Setup\".", ColorScheme.LIGHT_GRAY_COLOR));
		JPanel tipRow = Sidebar.left(tip);
		tipRow.setOpaque(false);
		tipRow.setBorder(new EmptyBorder(10, 0, 0, 0));
		content.add(tipRow);

		add(content);
		takeBack();
	}

	/** The saved fight, else the first. */
	private Fights.Fight fight()
	{
		Fights.Fight saved = Fights.get(config.fight());
		return saved != null ? saved : fights.get(0);
	}

	private void label(Fights.Fight shown)
	{
		if (plan.isEnabled())
		{
			plan.setText(shown.isRaid() ? "Plan raid" : "Plan fight");
		}
	}

	/** What follows from the settings: the budget only with its mode, and the card's count of changed settings. */
	private void follow()
	{
		budgetRow.setVisible(mode.getSelectedItem() == SearchMode.BUDGET);
		cards.summarise(rows);
		revalidate();
		repaint();
	}

	/** The bundled data is ready: plans can start. */
	public void setLoaded()
	{
		plan.setEnabled(true);
		label(fight());
	}

	/** The plan section is shown here: at first, and when Best Gear Setup hands it back. */
	public final void takeBack()
	{
		holder.add(section);
		section.setHosted(false);
		section.setFight(fight(), -1);
		follow();
	}

	/** Settings saved elsewhere (RuneLite's config panel): show them without saving them again. */
	public void reload()
	{
		syncing = true;
		try
		{
			picker.setSelectedIndex(fights.indexOf(fight()));
			mode.setSelectedItem(config.mode());
			if (!budget.hasFocus())
			{
				budget.setText(config.budget());
			}
			settings.reload();
		}
		finally
		{
			syncing = false;
		}
		label(fight());
		follow();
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

package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.FightsConfig;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.data.Game;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.plan.*;
import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.function.UnaryOperator;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import lombok.AllArgsConstructor;
import lombok.Getter;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/**
 * A fight's plan: the gear to wear going in, what to carry, and one card that pages through the phases or the raid's
 * targets, each with its style and Max switches choices beside the gear it switches to. Best Gear Setup shows it under its result for the target it
 * searched; this plugin's own panel shows it under its fight picker. It is built from Best Gear Setup's own controls,
 * so it looks the same in both. Swing thread only.
 */
public class FightSection extends JPanel
{
	/** What the section asks of the plugin. */
	public interface Actions
	{
		/** Plan the section's fight with its choices and the saved settings. */
		void plan();

		/** Save a setting of this plugin's config group. */
		void save(String key, String value);

		/** The section changed its components, e.g. so Best Gear Setup can theme them while it shows them. */
		default void redrawn()
		{
		}
	}

	private static final int MAX_WIDTH = 92;
	private static final int CARRY_COLUMNS = 5;
	/** The room a page's title has between the arrows where Best Gear Setup shows the section. */
	private static final int TITLE_WIDTH = 120;

	private final transient FightsConfig config;
	private final transient ItemManager items;
	private final transient SpriteCache sprites;
	private final transient Actions actions;
	private final JPanel body = new JPanel();
	/** The room and the target in it that the pager shows; no room yet is -1, which starts it where the fight does. */
	private int pageGroup = -1;
	private int pageTarget;
	@Getter
	private transient Fights.Fight fight;
	/** The raid room with the searched target, where the pager starts; -1 for none. */
	private int focus = -1;
	private transient FightPlanner.Result result;
	private transient Account account;
	/** A plan was asked for this fight, so a change to its settings plans it again. */
	private boolean active;
	@Getter
	private boolean hosted;
	/** The plan's search under way, or null. */
	private String searching;
	private String status = "";
	/** The progress shown with the status, or -1 for none. */
	private int percent = -1;
	private boolean failed;
	private JTextArea statusText;
	private JProgressBar bar;
	private JPanel statusRow;

	public FightSection(FightsConfig config, ItemManager items, SpriteManager spriteManager, Actions actions)
	{
		super(new BorderLayout());
		this.config = config;
		this.items = items;
		this.sprites = new SpriteCache(spriteManager);
		this.actions = actions;
		setName("fightSection");
		setOpaque(false);
		Sidebar.clearColumn(body);
		add(body, BorderLayout.NORTH);
		render();
	}

	/** Whether Best Gear Setup shows the section: its target is the fight, and its settings the raid's. */
	public void setHosted(boolean hosted)
	{
		this.hosted = hosted;
		render();
	}

	/** Show this fight, or nothing for null; another fight than the one shown starts without a plan. */
	public void setFight(Fights.Fight shown, int room)
	{
		if (shown == null || fight == null || !shown.getKey().equals(fight.getKey()))
		{
			result = null;
			account = null;
			active = false;
			searching = null;
			status = "";
			percent = -1;
		}
		if (fight != shown || focus != room)
		{
			pageGroup = -1;
			pageTarget = 0;
		}
		fight = shown;
		focus = room;
		render();
	}

	/** The choices saved for the shown fight. */
	public FightChoices choices()
	{
		return fight == null ? FightChoices.NONE
			: FightChoices.parse(config.choices()).getOrDefault(fight.getKey(), FightChoices.NONE);
	}

	/** Plan the shown fight. */
	public void plan()
	{
		if (fight == null)
		{
			return;
		}
		active = true;
		// A plan this one replaces may have been searching.
		searching = null;
		status("Planning...", 0, false);
		actions.plan();
	}

	/** Plan the shown fight again if a plan was asked for it, e.g. with new items or settings. */
	public void replan()
	{
		if (active)
		{
			plan();
		}
	}

	/** Another account's profile loaded: its plan is no longer shown, nor made again on a change. */
	public void forget()
	{
		result = null;
		account = null;
		active = false;
		searching = null;
		status = "";
		percent = -1;
		render();
	}

	public void showLoading()
	{
		status("Loading game data...", -1, false);
	}

	public void showProgress(double fraction)
	{
		status(searching == null ? "Searching the targets" : searching, (int) Math.round(fraction * 100), false);
	}

	/** Which search of the plan's runs; the plan follows the last. */
	public void showSearching(int search, int searches)
	{
		searching = "Search " + search + " of " + searches;
		status(searching, Math.max(0, percent), false);
	}

	/** The searches are done: the plan is made from them. */
	public void showPlanning()
	{
		searching = null;
		status("Planning from the searches...", 100, false);
	}

	public void showError(String message)
	{
		searching = null;
		status("The plan failed: " + message, -1, true);
	}

	public void showResult(FightPlanner.Result planned, Account plannedFor)
	{
		if (fight == null || !planned.getFight().getKey().equals(fight.getKey()))
		{
			return;
		}
		result = planned;
		account = plannedFor;
		searching = null;
		status = "";
		percent = -1;
		render();
	}

	/** Only the status row changes, so a control in use is left alone. */
	private void status(String text, int progress, boolean error)
	{
		status = text;
		percent = progress;
		failed = error;
		statusText.setText(text);
		// Its height is for the width it wraps at, which a hidden row never gave it.
		statusText.setSize(body.getWidth() > 0 ? body.getWidth() : Sidebar.WRAP, Short.MAX_VALUE);
		statusText.setForeground(error ? ColorScheme.PROGRESS_ERROR_COLOR : ColorScheme.LIGHT_GRAY_COLOR);
		bar.setVisible(progress >= 0);
		bar.setValue(Math.max(0, progress));
		statusRow.setVisible(!text.isEmpty());
		revalidate();
		repaint();
	}

	/** Rebuild everything from the saved settings and the plan; new components also carry no theme's colours. */
	public void render()
	{
		body.removeAll();
		statusText = Sidebar.text(status, ColorScheme.LIGHT_GRAY_COLOR);
		bar = new JProgressBar(0, 100);
		bar.setName("fightProgress");
		bar.setStringPainted(true);
		bar.setFont(FontManager.getRunescapeSmallFont());
		Controls.themed(bar, "progress");
		bar.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		bar.setBorder(BorderFactory.createEmptyBorder());
		bar.setPreferredSize(new Dimension(0, 14));
		statusRow = Sidebar.clearPanel(new BorderLayout(0, 2));
		statusRow.setName("fightStatus");
		statusRow.setBorder(new EmptyBorder(2, 0, 2, 0));
		statusRow.setAlignmentX(LEFT_ALIGNMENT);
		statusRow.add(statusText);
		statusRow.add(bar, BorderLayout.SOUTH);
		setVisible(fight != null);
		if (fight != null)
		{
			build();
		}
		status(status, percent, failed);
		actions.redrawn();
	}

	private void build()
	{
		FightChoices choices = choices();
		boolean raid = fight.isRaid();
		JPanel heading = Sidebar.heading(raid ? "Raid plan" : "Fight plan");
		JLabel name = Sidebar.small(fight.getName(), ColorScheme.LIGHT_GRAY_COLOR);
		name.setBorder(new EmptyBorder(8, 4, 2, 0));
		name.setHorizontalAlignment(SwingConstants.RIGHT);
		name.setMinimumSize(new Dimension(0, 0));
		heading.add(name, BorderLayout.EAST);
		body.add(heading);
		body.add(statusRow);
		if (result != null)
		{
			body.add(summary());
			if (account != null && !account.isLevelsKnown())
			{
				body.add(Sidebar.left(Sidebar.text("Levels unknown until you log in, so 99s are assumed.",
					ColorScheme.PROGRESS_INPROGRESS_COLOR)));
			}
			wear();
		}

		JComboBox<String> fightMax = maxCombo("fightMax", config.maxSwitches(), choices.getBoss());
		fightMax.setPreferredSize(new Dimension(MAX_WIDTH, fightMax.getPreferredSize().height));
		fightMax.addActionListener(e -> choose(c -> c.withBoss(picked(fightMax))));
		body.add(Sidebar.inline(raid ? "Raid max switches" : "Fight max switches", fightMax,
			"Max switches for this " + (raid ? "raid" : "fight") + "; Default is the Max switches setting"));
		if (hosted && !raid && fight.isPartySized())
		{
			body.add(Sidebar.inline("Party size", Sidebar.spinner("partySize", 1, 100, config.partySize(),
				v -> actions.save("partySize", String.valueOf(v))), "Players in the fight, which scales with them"));
		}
		body.add(Sidebar.spacer(4));

		pager(choices, choices.getBoss() != null ? choices.getBoss() : config.maxSwitches());
		if (result != null)
		{
			specs(body, result);
			for (String line : result.getNotes())
			{
				body.add(Sidebar.left(Sidebar.text(line, ColorScheme.PROGRESS_INPROGRESS_COLOR)));
			}
		}
		if (fight.getNote() != null)
		{
			body.add(Sidebar.note(fight.getNote()));
		}
	}

	/** The plan's time and switch slots, boxed like Best Gear Setup's DPS. */
	private JPanel summary()
	{
		JPanel box = Controls.framed(new BorderLayout(4, 0), 2, 3, Theme.color("dpsEdge"));
		box.setName("fightSummary");
		JLabel time = new JLabel(time(result.getTotalSeconds()));
		time.setFont(FontManager.getRunescapeBoldFont());
		time.setForeground(Color.WHITE);
		box.add(time, BorderLayout.WEST);
		JLabel per = Sidebar.small(fight.isRaid() ? "whole raid" : "per kill", ColorScheme.LIGHT_GRAY_COLOR);
		box.add(per);
		JLabel slots = Sidebar.small(result.getSlots() + " of " + result.getSlotLimit() + " slots", ColorScheme.LIGHT_GRAY_COLOR);
		slots.setToolTipText("Inventory slots the " + (fight.isRaid() ? "carried gear takes" : "switches take")
			+ ", of the switch slots allowed");
		box.add(slots, BorderLayout.EAST);
		JPanel wrap = Sidebar.left(box);
		wrap.setBorder(new EmptyBorder(2, 0, 2, 0));
		return wrap;
	}

	/** The going-in gear in the equipment layout, and what to carry. */
	private void wear()
	{
		Outfit worn = result.getWorn();
		if (worn == null)
		{
			return;
		}
		body.add(caption("Wear going in"));
		JPanel grid = Sidebar.centred(new GearGrid(worn, items, sprites));
		grid.setBorder(new EmptyBorder(2, 0, 4, 0));
		body.add(grid);
		if (worn.getSpell() != null)
		{
			body.add(Sidebar.note("Autocast " + worn.getSpell()));
		}
		List<Gear> carried = result.getCarried();
		if (!carried.isEmpty())
		{
			body.add(caption("Carry"));
			JPanel strip = new JPanel(new GridLayout(0, CARRY_COLUMNS, 0, 0));
			strip.setName("carried");
			strip.setBackground(Theme.color("rowFill"));
			Controls.ownColours(strip);
			for (Gear item : carried)
			{
				strip.add(icon(item));
			}
			for (int i = carried.size(); i % CARRY_COLUMNS != 0; i++)
			{
				strip.add(new JLabel());
			}
			JPanel wrap = Sidebar.left(strip);
			wrap.setBorder(new EmptyBorder(1, 0, 3, 0));
			body.add(wrap);
		}
	}

	/** A page of the pager: a phase, or one target of a raid's room. */
	@AllArgsConstructor
	private static final class Page
	{
		private final int group;
		private final int target;
		/** The target's place among all of the fight's, which its choices are saved by. */
		private final int index;
		private final String title;
	}

	private List<Page> pages(FightChoices choices)
	{
		List<Page> pages = new ArrayList<>();
		int offset = 0;
		for (int g = 0; g < fight.getGroups().size(); g++)
		{
			Fights.Group group = fight.getGroups().get(g);
			List<Fights.Target> targets = group.getTargets();
			// A skipped room is one page, whatever it holds.
			boolean skipped = fight.isRaid() && choices.getExcluded().contains(g);
			for (int i = 0; i < (skipped ? 1 : targets.size()); i++)
			{
				String label = targets.get(i).getLabel();
				pages.add(new Page(g, i, offset + i, !fight.isRaid() ? label
					: skipped || label.equals(group.getLabel()) ? group.getLabel() : group.getLabel() + " · " + label));
			}
			offset += targets.size();
		}
		return pages;
	}

	/** One card for the phases or the raid's targets, a page each, with arrows to step through them. */
	private void pager(FightChoices choices, int fallback)
	{
		List<Page> pages = pages(choices);
		// It starts at the searched target's room, and stays where it was left when the plan is made again.
		int room = pageGroup >= 0 ? pageGroup : Math.max(0, focus);
		int at = -1;
		for (int i = 0; i < pages.size(); i++)
		{
			if (pages.get(i).group == room && (at < 0 || pages.get(i).target == pageTarget))
			{
				at = i;
			}
		}
		at = Math.max(0, at);
		Page page = pages.get(at);
		pageGroup = page.group;
		pageTarget = page.target;
		Fights.Group group = fight.getGroups().get(page.group);
		Fights.Target target = group.getTargets().get(page.target);
		boolean raid = fight.isRaid();
		boolean included = !raid || !choices.getExcluded().contains(page.group);
		FightPlanner.Result planned = !raid ? result : result == null ? null : result.getGroups().stream()
			.filter(r -> group.equals(r.getGroup())).findFirst().orElse(null);
		FightPlanner.Row row = included ? row(planned, raid ? page.target : page.index) : null;

		JPanel card = new JPanel(new BorderLayout())
		{
			@Override
			protected void paintComponent(Graphics g)
			{
				super.paintComponent(g);
				Controls.paintFrame(g, getWidth(), getHeight(), Theme.color("card"), Theme.color("cardRim"));
			}
		};
		card.setName("pager");
		card.setOpaque(false);
		card.setAlignmentX(LEFT_ALIGNMENT);

		JLabel title = new JLabel(page.title, SwingConstants.CENTER);
		title.setName("pageTitle");
		// The largest font that shows a room with its target's name whole between the arrows.
		for (Font font : new Font[]{FontManager.getRunescapeBoldFont(), FontManager.getRunescapeFont(), FontManager.getRunescapeSmallFont()})
		{
			title.setFont(Controls.plain(font));
			if (title.getFontMetrics(font).stringWidth(page.title) <= TITLE_WIDTH)
			{
				break;
			}
		}
		title.setForeground(Color.WHITE);
		title.setMinimumSize(new Dimension(0, 0));
		title.setToolTipText(page.title);
		JLabel position = Sidebar.small(at + 1 + " of " + pages.size() + (!included ? "  skipped" : row == null ? ""
			: "  " + time(row.getSeconds())), ColorScheme.LIGHT_GRAY_COLOR);
		position.setName("pagePosition");
		position.setHorizontalAlignment(SwingConstants.CENTER);
		position.setMinimumSize(new Dimension(0, 0));
		JPanel names = Sidebar.clearPanel(new GridLayout(2, 1, 0, 1));
		names.add(title);
		names.add(position);
		JPanel header = Sidebar.clearPanel(new BorderLayout(4, 0));
		header.setBorder(new EmptyBorder(4, 4, 3, 4));
		header.add(arrow("pagePrev", Controls.Chevron.LEFT, at > 0 ? pages.get(at - 1) : null), BorderLayout.WEST);
		header.add(names);
		header.add(arrow("pageNext", Controls.Chevron.RIGHT, at + 1 < pages.size() ? pages.get(at + 1) : null), BorderLayout.EAST);
		card.add(header, BorderLayout.NORTH);

		JPanel content = new JPanel();
		content.setName("pageContent");
		Sidebar.clearColumn(content);
		content.setBorder(new EmptyBorder(2, 6, 8, 6));
		card.add(content);
		int inherited = fallback;
		if (raid)
		{
			int g = page.group;
			JCheckBox in = new JCheckBox("In the plan", included);
			in.setName("include" + g);
			Controls.checkBox(in);
			in.setFont(FontManager.getRunescapeSmallFont());
			in.setForeground(Color.WHITE);
			in.setOpaque(false);
			in.setFocusable(false);
			in.setToolTipText("Plan " + group.getLabel() + "; without it, its gear isn't carried");
			in.addActionListener(e -> choose(c -> c.withIncluded(g, in.isSelected())));
			Integer own = choices.getGroupMax().get(g);
			JComboBox<String> roomMax = maxCombo("roomMax" + g, fallback, own);
			roomMax.setPreferredSize(new Dimension(MAX_WIDTH, roomMax.getPreferredSize().height));
			roomMax.setToolTipText("Max switches for " + group.getLabel() + "; Default is the raid's");
			roomMax.addActionListener(e -> choose(c -> c.withGroupMax(g, picked(roomMax))));
			JPanel top = Sidebar.clearPanel(new BorderLayout(4, 0));
			top.add(in);
			top.add(roomMax, BorderLayout.EAST);
			JPanel topRow = Sidebar.left(top);
			topRow.setOpaque(false);
			topRow.setBorder(new EmptyBorder(1, 0, 1, 0));
			content.add(topRow);
			inherited = own != null ? own : fallback;
			if (included && planned != null)
			{
				List<Gear> change = planned.changedFrom(result.getWorn());
				if (planned.getWorn() == null)
				{
					content.add(error("Nothing the plan may use damages it."));
				}
				else if (change.isEmpty())
				{
					content.add(Sidebar.note(group.getLabel() + " is fought from the going-in gear."));
				}
				else
				{
					content.add(caption(group.getLabel() + ": change to (" + change.size() + ")"));
					change.forEach(item -> content.add(pickRow(item)));
				}
			}
		}
		if (included)
		{
			phase(content, target, page.index, inherited, choices, row);
			if (raid && planned != null)
			{
				specs(content, planned);
			}
		}
		body.add(card);
		body.add(Sidebar.spacer(4));
	}

	/** An arrow of the pager, which stops at either end. */
	private JButton arrow(String name, int direction, Page to)
	{
		JButton arrow = new JButton(new Controls.Chevron(direction, to != null ? "accent" : "chevron"));
		arrow.setName(name);
		Controls.secondary(arrow);
		arrow.setMargin(new Insets(3, 5, 3, 5));
		arrow.setFocusable(false);
		arrow.setEnabled(to != null);
		if (to != null)
		{
			arrow.setToolTipText(to.title);
			arrow.addActionListener(e -> show(to.group, to.target));
		}
		return arrow;
	}

	/** Turn the pager to a room's target. */
	void show(int group, int target)
	{
		pageGroup = group;
		pageTarget = target;
		render();
	}

	/** One target's style and Max switches, and under them what its plan switches to. */
	private void phase(JPanel into, Fights.Target target, int index, int inherited, FightChoices choices, FightPlanner.Row row)
	{
		boolean damaged = row != null && Double.isFinite(row.getSeconds());
		List<Style.Type> allowed = styles(target);
		List<String> names = new ArrayList<>();
		for (Style.Type type : allowed)
		{
			names.add(type != null ? title(type.name()) : "Auto");
		}
		// Auto's caption names the style the plan chose with it.
		String chosen = damaged && row.getPicked() == null ? "Style: " + title(row.getTab().name()) : "Style";
		JComboBox<String> style = Sidebar.combo("style" + index, names,
			names.get(Math.max(0, allowed.indexOf(choices.getStyles().get(index)))));
		style.addActionListener(e -> choose(c -> c.withStyle(index, allowed.get(style.getSelectedIndex()))));
		JComboBox<String> max = maxCombo("max" + index, inherited, choices.getMaxSwitches().get(index));
		max.addActionListener(e -> choose(c -> c.withMaxSwitches(index, picked(max))));
		JPanel pair = Sidebar.clearPanel(new GridLayout(1, 2, 4, 0));
		pair.setAlignmentX(LEFT_ALIGNMENT);
		pair.add(Sidebar.captioned(chosen, style, "The style to attack " + target.getLabel() + " with; Auto plans the fastest"));
		pair.add(Sidebar.captioned("Max switches", max, "Items its gear may change from the going-in gear"));
		into.add(pair);
		if (row == null)
		{
			return;
		}
		if (!damaged)
		{
			into.add(error("Nothing the plan may use damages it."));
			return;
		}
		if (row.getOutfit() != null && row.getOutfit().getSpell() != null)
		{
			into.add(Sidebar.note("Autocast " + row.getOutfit().getSpell()));
		}
		if (row.getSwitchedIn().isEmpty())
		{
			into.add(Sidebar.note("As worn going in."));
			return;
		}
		into.add(caption("Switch to (" + row.getSwitchedIn().size() + " of " + row.getMaxSwitches() + ")"));
		row.getSwitchedIn().forEach(item -> into.add(pickRow(item)));
	}

	private void specs(JPanel into, FightPlanner.Result planned)
	{
		for (FightPlanner.SpecUse spec : planned.getSpecs())
		{
			into.add(Sidebar.left(Sidebar.text("Special attack: " + spec.getUses() + " x " + spec.getSpecial() + " on "
				+ planned.getRows().get(spec.getRow()).getLabel() + (spec.isDrain() ? "; its stat drain is counted." : "."),
				Color.WHITE)));
		}
		// Below a full bar, the specials are paid only from what one kill regenerates.
		if (!planned.getSpecs().isEmpty() && planned.getEnergy() < 100)
		{
			into.add(Sidebar.note("Special attacks planned from " + Math.round(planned.getEnergy()) + "% energy, what one "
				+ (planned.getFight().isRaid() ? "room" : "kill") + " regenerates."));
		}
	}

	/** An item as Best Gear Setup lists one: its icon and name on a row. */
	private JPanel pickRow(Gear item)
	{
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setBackground(Theme.color("rowFill"));
		Controls.ownColours(row);
		row.setBorder(new EmptyBorder(1, 2, 1, 4));
		row.add(icon(item), BorderLayout.WEST);
		JLabel name = Sidebar.small(Game.titleCase(item.getName()), Color.WHITE);
		name.setMinimumSize(new Dimension(0, 0));
		row.add(name);
		row.setToolTipText(Game.titleCase(item.getName()));
		JPanel wrap = Sidebar.left(row);
		wrap.setOpaque(false);
		wrap.setBorder(new EmptyBorder(1, 0, 1, 0));
		return wrap;
	}

	private JLabel icon(Gear item)
	{
		JLabel icon = new JLabel();
		icon.setPreferredSize(new Dimension(36, 32));
		icon.setHorizontalAlignment(SwingConstants.CENTER);
		icon.setToolTipText(Game.titleCase(item.getName()));
		items.getImage(item.getId()).addTo(icon);
		return icon;
	}

	private static JPanel caption(String text)
	{
		JPanel row = Sidebar.left(Controls.caption(text));
		row.setOpaque(false);
		row.setBorder(new EmptyBorder(3, 0, 1, 0));
		return row;
	}

	private static JPanel error(String text)
	{
		JPanel row = Sidebar.left(Sidebar.text(text, ColorScheme.PROGRESS_ERROR_COLOR));
		row.setOpaque(false);
		return row;
	}

	private static FightPlanner.Row row(FightPlanner.Result planned, int index)
	{
		return planned == null || index >= planned.getRows().size() ? null : planned.getRows().get(index);
	}

	/** Save a change to the fight's choices, show what follows from it and plan again. */
	private void choose(UnaryOperator<FightChoices> change)
	{
		// Read afresh at each change, as other fights' choices are saved with these.
		Map<String, FightChoices> all = FightChoices.parse(config.choices());
		all.put(fight.getKey(), change.apply(all.getOrDefault(fight.getKey(), FightChoices.NONE)));
		actions.save("choices", FightChoices.format(all));
		// Later, so the control that changed finishes its event before it is replaced.
		SwingUtilities.invokeLater(this::render);
		replan();
	}

	/** A target's style choices: Auto, then each result tab it may be attacked with. */
	static List<Style.Type> styles(Fights.Target target)
	{
		List<Style.Type> allowed = new ArrayList<>(Collections.singletonList(null));
		Arrays.stream(Style.Type.values()).filter(target::allows).forEach(allowed::add);
		return allowed;
	}

	/** A Max switches choice: the inherited value as the default, then 0 to 11. */
	private static JComboBox<String> maxCombo(String name, int inherited, Integer chosen)
	{
		List<String> values = new ArrayList<>();
		values.add("Default (" + inherited + ")");
		for (int i = 0; i <= 11; i++)
		{
			values.add(String.valueOf(i));
		}
		return Sidebar.combo(name, values, values.get(chosen == null ? 0 : Math.min(11, Math.max(0, chosen)) + 1));
	}

	private static Integer picked(JComboBox<String> combo)
	{
		return combo.getSelectedIndex() <= 0 ? null : combo.getSelectedIndex() - 1;
	}

	static String title(String name)
	{
		return Game.titleCase(name.toLowerCase(Locale.ROOT));
	}

	static String time(double seconds)
	{
		if (!Double.isFinite(seconds))
		{
			return "no damage";
		}
		long whole = Math.round(seconds);
		return seconds < 59.95 ? String.format(Locale.ROOT, "%.1fs", seconds)
			: whole / 60 + "m " + String.format(Locale.ROOT, "%02ds", whole % 60);
	}
}

package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.BestGearSetupPlugin;
import com.bestgearsetupfights.FightsConfig;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.calc.EngineAccess;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.calc.SearchMode;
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
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/**
 * A fight's plan as pages: first the gear to wear going in and what to carry, then each phase or raid target. A page
 * is Best Gear Setup's own result view of that target, with its style tabs, equipment, figures, cost and other
 * setups, under a pager and the Max switches choices; picking a style tab plans the target with that style. The
 * section keeps one height whichever page shows. Best Gear Setup shows it in place of its result while the plan is
 * picked in its Version picker; this plugin's own panel shows it under its fight picker. Swing thread only.
 */
public class FightSection extends JPanel
{
	/** What the section asks of the plugin. */
	public interface Actions extends BestGearSetupPlugin.Host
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

	private static final int CARRY_COLUMNS = 5;
	/** The width small text wraps at, in the px of Swing's HTML, to fit where Best Gear Setup shows the section. */
	private static final int TEXT_WIDTH = 150;
	/** The pager's first page, with the gear worn going in, in place of a room. */
	private static final int GOING_IN = -1;
	/** No page was turned to yet, so the pager starts where the fight does. */
	private static final int UNSET = -2;

	private final transient FightsConfig config;
	private final transient ItemManager items;
	private final transient SpriteCache sprites;
	private final transient Actions actions;
	private final transient SkillIconManager skillIcons = new SkillIconManager();
	/** What the result views ask of Best Gear Setup's plugin, answered for the shown plan; null without one. */
	private transient BestGearSetupPlugin view;
	private transient List<Page> pages = Collections.emptyList();
	private JPanel pagerRow;
	private JPanel content;
	/** Each page's Search details, which open and close together. */
	private final transient List<AbstractButton> detailToggles = new ArrayList<>();
	private final transient List<JComponent> details = new ArrayList<>();
	private boolean detailsOpen;
	/** What the page being built says first in its Search details. */
	private final transient List<String> pageLines = new ArrayList<>();
	private final JPanel body = new JPanel();
	/** The room, or {@link #GOING_IN}, and the target in it that the pager shows. */
	private int pageGroup = UNSET;
	private int pageTarget;
	@Getter
	private transient Fights.Fight fight;
	/** The raid room with the searched target, where the pager starts; -1 for none. */
	private int focus = -1;
	/** The plan shown, or null. */
	@Getter
	private transient FightPlanner.Result result;
	private transient Account account;
	/** The job the shown plan was made for, or null. */
	private transient FightSearch.Job job;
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
			view = null;
			account = null;
			job = null;
			active = false;
			searching = null;
			status = "";
			percent = -1;
		}
		if (fight != shown || focus != room)
		{
			pageGroup = UNSET;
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
		view = null;
		account = null;
		job = null;
		active = false;
		searching = null;
		status = "";
		percent = -1;
		render();
	}

	/** The inventory the bank lays out beside the plan's gear, by cell; empty without a plan. */
	public List<List<Integer>> inventory()
	{
		return result == null ? Collections.emptyList() : FightResult.inventory(view, account, result);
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

	public void showResult(FightPlanner.Result planned, FightSearch.Job plannedWith)
	{
		if (fight == null || !planned.getFight().getKey().equals(fight.getKey()))
		{
			return;
		}
		Account plannedFor = plannedWith.getAccount();
		result = planned;
		job = plannedWith;
		account = plannedFor;
		view = null;
		for (FightPlanner.Row row : FightResult.rows(planned))
		{
			view = new BestGearSetupPlugin(row.getSearched().getEngine().getData(), actions);
			view.setAccount(plannedFor);
			break;
		}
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
		content = null;
		details.clear();
		detailToggles.clear();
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
		// Where Best Gear Setup shows the plan, its Version picker names it.
		if (!hosted)
		{
			JPanel heading = Sidebar.heading(fight.isRaid() ? "Raid plan" : "Fight plan");
			JLabel name = Sidebar.small(fight.getName(), ColorScheme.LIGHT_GRAY_COLOR);
			name.setBorder(new EmptyBorder(8, 4, 2, 0));
			name.setHorizontalAlignment(SwingConstants.RIGHT);
			name.setMinimumSize(new Dimension(0, 0));
			heading.add(name, BorderLayout.EAST);
			body.add(heading);
		}
		body.add(statusRow);
		List<String> warned = warnings();
		if (!warned.isEmpty())
		{
			// As Best Gear Setup warns of what a search assumed.
			JLabel warnings = Sidebar.small(Sidebar.html(lines(warned), TEXT_WIDTH), Theme.color("warning"));
			warnings.setName("fightWarnings");
			Controls.ownColours(warnings);
			body.add(Sidebar.left(warnings));
			body.add(Sidebar.spacer(4));
		}
		pages = pages(choices);
		pagerRow = Sidebar.clearPanel(new BorderLayout());
		pagerRow.setName("pager");
		pagerRow.setAlignmentX(LEFT_ALIGNMENT);
		body.add(pagerRow);
		JPanel rule = Sidebar.strut(new JPanel(), 1);
		rule.setBackground(Theme.color("cardRim"));
		Controls.ownColours(rule);
		body.add(rule);
		body.add(Sidebar.spacer(4));

		// Every page is built, so the section keeps the tallest one's height whichever shows.
		content = Sidebar.clearPanel(new CardLayout());
		content.setName("pageContent");
		content.setAlignmentX(LEFT_ALIGNMENT);
		int fallback = choices.getBoss() != null ? choices.getBoss() : config.maxSwitches();
		for (int i = 0; i < pages.size(); i++)
		{
			Page page = pages.get(i);
			JPanel column = new JPanel();
			Sidebar.clearColumn(column);
			pageLines.clear();
			if (page.group == GOING_IN)
			{
				goingIn(column, choices);
			}
			else
			{
				target(column, page, choices, fallback);
			}
			details(column, page.group == GOING_IN ? result : planned(page));
			// At the top of the room the tallest page takes.
			JPanel one = Sidebar.clearPanel(new BorderLayout());
			one.setName("page" + i);
			one.add(column, BorderLayout.NORTH);
			content.add(one, one.getName());
		}
		body.add(content);
		turn();
	}

	/** The plan's notes, and that this plugin's own items lack a bank that was never opened. */
	private List<String> warnings()
	{
		List<String> warned = new ArrayList<>();
		if (result != null)
		{
			warned.addAll(result.getNotes());
			SearchMode mode = account.getMode();
			if (!account.isBankKnown() && (mode == SearchMode.OWNED_ONLY || mode == SearchMode.BUDGET))
			{
				warned.add("Open your bank once so plans can use what's in it.");
			}
		}
		return warned;
	}

	/** At most the players the raid allows (Theatre of Blood 5, Tombs of Amascut and The Fractured Archive 8), at least 1. */
	public static int party(Fights.Fight fight, int size)
	{
		return Math.max(1, Math.min("tob".equals(fight.getRaid()) ? 5 : "toa".equals(fight.getRaid()) || "tfa".equals(fight.getRaid()) ? 8 : 100, size));
	}

	/** Targets nothing the plan may use damages, in its rooms too. */
	private static long undamaged(FightPlanner.Result plan)
	{
		return plan.getRows().stream().filter(r -> !Double.isFinite(r.getSeconds())).count()
			+ plan.getGroups().stream().mapToLong(FightSection::undamaged).sum();
	}

	/** A tick box saved as one of this plugin's settings, which plans again. */
	private JPanel tick(String key, String text, boolean value, String tip)
	{
		JCheckBox box = new JCheckBox(text, value);
		box.setName(key);
		Controls.checkBox(box);
		box.setFont(FontManager.getRunescapeSmallFont());
		box.setForeground(Color.WHITE);
		box.setOpaque(false);
		box.setFocusable(false);
		box.setToolTipText(tip);
		box.addActionListener(e -> actions.save(key, String.valueOf(box.isSelected())));
		JPanel row = Sidebar.left(box);
		row.setOpaque(false);
		return row;
	}

	private static String lines(List<String> lines)
	{
		StringJoiner joined = new StringJoiner("<br>");
		lines.forEach(line -> joined.add(Sidebar.escape(line)));
		return joined.toString();
	}

	/** The page the pager is at: the searched target's room at first, else the going-in gear, then where it was left. */
	private int at()
	{
		int room = pageGroup != UNSET ? pageGroup : focus >= 0 ? focus : GOING_IN;
		int at = -1;
		for (int i = 0; i < pages.size(); i++)
		{
			if (pages.get(i).group == room && (at < 0 || pages.get(i).target == pageTarget))
			{
				at = i;
			}
		}
		return Math.max(0, at);
	}

	/**
	 * Show the pager's page: its place and time over a row of the kind Best Gear Setup's Version picker has, with an
	 * arrow either side of the page's name.
	 */
	private void turn()
	{
		int at = at();
		Page page = pages.get(at);
		pageGroup = page.group;
		pageTarget = page.target;
		FightChoices choices = choices();
		boolean skipped = fight.isRaid() && choices.getExcluded().contains(page.group);
		FightPlanner.Row row = row(page, choices);
		String time = page.group == GOING_IN ? result == null ? "" : " · " + time(result.getTotalSeconds())
			: skipped ? " · skipped" : row == null ? "" : " · " + time(row.getSeconds());
		JLabel position = Controls.caption(at + 1 + " of " + pages.size() + time);
		position.setName("pagePosition");
		List<String> titles = new ArrayList<>();
		pages.forEach(p -> titles.add(p.title));
		JComboBox<String> title = Sidebar.combo("pageTitle", titles, page.title);
		title.setSelectedIndex(at);
		title.setToolTipText(page.title);
		title.addActionListener(e ->
		{
			Page to = pages.get(Math.max(0, title.getSelectedIndex()));
			// Later, so the drop-down finishes its event before the row it is in is replaced.
			SwingUtilities.invokeLater(() -> show(to.group, to.target));
		});
		JPanel picker = Sidebar.clearPanel(new BorderLayout(4, 2));
		picker.setBorder(new EmptyBorder(3, 0, 4, 0));
		picker.add(position, BorderLayout.NORTH);
		picker.add(arrow("pagePrev", Controls.Chevron.LEFT, at > 0 ? pages.get(at - 1) : null), BorderLayout.WEST);
		picker.add(title);
		picker.add(arrow("pageNext", Controls.Chevron.RIGHT, at + 1 < pages.size() ? pages.get(at + 1) : null), BorderLayout.EAST);
		pagerRow.removeAll();
		pagerRow.add(picker);
		((CardLayout) content.getLayout()).show(content, "page" + at);
	}

	/** Small text in the place and colour of Best Gear Setup's line over its result. */
	private static JPanel statusLine(String html)
	{
		JLabel label = Sidebar.small(Sidebar.html(html, TEXT_WIDTH), Theme.color("muted"));
		Controls.ownColours(label);
		JPanel row = Sidebar.left(label);
		row.setOpaque(false);
		return row;
	}

	private String levelsLine()
	{
		return account != null && !account.isLevelsKnown() ? "<br>Not logged in: assuming 99 in all combat stats." : "";
	}

	/** Two controls side by side, each under its caption. */
	private static JPanel pair(JPanel first, JPanel second)
	{
		JPanel pair = Sidebar.clearPanel(new GridLayout(1, 2, 4, 0));
		pair.setAlignmentX(LEFT_ALIGNMENT);
		pair.add(first);
		pair.add(second);
		return pair;
	}

	/** The first page: the plan's time and switch slots, the gear to wear going in as a result, and what to carry. */
	private void goingIn(JPanel into, FightChoices choices)
	{
		boolean raid = fight.isRaid();
		JComboBox<String> fightMax = maxCombo("fightMax", config.maxSwitches(), choices.getBoss());
		fightMax.addActionListener(e -> choose(c -> c.withBoss(picked(fightMax)), true));
		JPanel max = Sidebar.captioned("Max switches", fightMax,
			"Max switches for this " + (raid ? "raid" : "fight") + "; Default is the Max switches setting");
		into.add(hosted && !raid && fight.isPartySized() ? pair(max, Sidebar.captioned("Party size",
			Sidebar.spinner("partySize", 1, 100, config.partySize(), v -> actions.save("partySize", String.valueOf(v))),
			"Players in the fight, which scales with them")) : max);
		// A boss fought only on a task always has the task bonus; hosted, Best Gear Setup's Slayer task setting decides.
		if (!raid && !fight.isTask() && !hosted)
		{
			into.add(tick("onTask", "On a Slayer task", config.onTask(), "Plan with the slayer helmet's task bonus"));
		}
		if (fight.isWilderness() && !hosted)
		{
			into.add(Sidebar.captioned("Wilderness items risked", Sidebar.spinner("wildernessItems", 0, 28, config.wildernessItems(),
				v -> actions.save("wildernessItems", String.valueOf(v))),
				"Most items worth 1m or more the plan may take; 0 for no limit"));
		}
		into.add(Sidebar.spacer(4));
		Outfit worn = result == null ? null : result.getWorn();
		FightPlanner.Row against = null;
		if (worn != null)
		{
			for (FightPlanner.Row row : FightResult.rows(result))
			{
				against = against == null || !worn.equals(against.getOutfit()) && worn.equals(row.getOutfit()) ? row : against;
			}
		}
		if (against == null || view == null)
		{
			SearchMode mode = account == null ? SearchMode.UNLIMITED : account.getMode();
			into.add(Sidebar.note(result == null ? "The gear to wear and carry shows here once the " + (raid ? "raid" : "fight")
				+ " is planned." : raid && result.getGroups().isEmpty() ? "Every room is left out: put one in the plan to plan the raid."
				: "Nothing the plan may use damages its targets." + (mode == SearchMode.UNLIMITED ? ""
				: " Its Mode (" + mode + ") limits the items: try another" + (mode == SearchMode.INVENTORY_ONLY || account.isShared()
				? "." : ", or open your bank so its gear counts."))));
			return;
		}
		long undamaged = undamaged(result);
		pageLines.add((raid ? "Whole raid: " : "Per kill: ") + time(result.getTotalSeconds())
			+ (undamaged > 0 ? ", leaving out " + undamaged + " target" + (undamaged > 1 ? "s" : "") + " nothing damages" : ""));
		if (job != null)
		{
			SearchMode mode = account.getMode();
			pageLines.add("Mode: " + mode + (fight.isTask() || job.isOnTask() ? "; on a Slayer task" : "")
				+ ". Assumes the strongest prayers your levels " + (!job.isUnlockedPrayers() ? "allow without unlocks"
				: account.getLockedPrayers().isEmpty() ? "allow" : "and unlocks allow") + ", and the best potions" + (mode.isHeldOnly() ? " you have." : "."));
		}
		pageLines.add("Switch slots: " + result.getSlots() + " of " + result.getSlotLimit());
		pageLines.add("Figures against " + against.getLabel() + ".");
		EngineAccess engine = against.getSearched().getEngine();
		into.add(statusLine("Defence: <b>" + engine.getMonster().getDefenceLevel() + "</b>" + levelsLine()));
		into.add(Sidebar.spacer(4));
		into.add(Sidebar.left(new FightResult(FightResult.results(engine,
			Collections.singletonMap(EngineAccess.tabType(worn), Collections.singletonList(FightResult.worn(engine, worn))), account),
			view, items, sprites, skillIcons, null, type ->
			{
			}, FightResult.gear(result))));
		List<Gear> carried = result.getCarried();
		if (!carried.isEmpty())
		{
			into.add(Sidebar.heading("Carried"));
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
			wrap.setOpaque(false);
			wrap.setBorder(new EmptyBorder(1, 0, 3, 0));
			into.add(wrap);
		}
	}

	/** A page of the pager: the going-in gear, a phase, or one target of a raid's room. */
	@AllArgsConstructor
	private static final class Page
	{
		/** The room, or {@link #GOING_IN}. */
		private final int group;
		private final int target;
		/** The target's place among all of the fight's, which its choices are saved by. */
		private final int index;
		private final String title;
	}

	private List<Page> pages(FightChoices choices)
	{
		List<Page> all = new ArrayList<>();
		all.add(new Page(GOING_IN, 0, -1, "Going in"));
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
				all.add(new Page(g, i, offset + i, !fight.isRaid() ? label
					: skipped || label.equals(group.getLabel()) ? group.getLabel() : group.getLabel() + " · " + label));
			}
			offset += targets.size();
		}
		return all;
	}

	/** The plan of a page's room: the fight's, or in a raid its room's; null before a plan. */
	private FightPlanner.Result planned(Page page)
	{
		Fights.Group group = fight.getGroups().get(page.group);
		return !fight.isRaid() ? result : result == null ? null : result.getGroups().stream()
			.filter(r -> group.equals(r.getGroup())).findFirst().orElse(null);
	}

	/** A page's target as planned, or null before a plan and for a room left out. */
	private FightPlanner.Row row(Page page, FightChoices choices)
	{
		boolean raid = fight.isRaid();
		FightPlanner.Result planned = page.group == GOING_IN || raid && choices.getExcluded().contains(page.group)
			? null : planned(page);
		int index = raid ? page.target : page.index;
		return planned == null || index >= planned.getRows().size() ? null : planned.getRows().get(index);
	}

	/**
	 * A phase's or raid target's page: its Max switches, then Best Gear Setup's result view of it, whose style tabs
	 * pick the style it is planned with.
	 */
	private void target(JPanel into, Page page, FightChoices choices, int fallback)
	{
		Fights.Group group = fight.getGroups().get(page.group);
		Fights.Target target = group.getTargets().get(page.target);
		boolean raid = fight.isRaid();
		boolean included = !raid || !choices.getExcluded().contains(page.group);
		FightPlanner.Result planned = included ? planned(page) : null;
		FightPlanner.Row row = row(page, choices);
		int index = page.index;
		int inherited = fallback;
		JPanel roomRow = null;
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
			in.addActionListener(e -> choose(c -> c.withIncluded(g, in.isSelected()), true));
			JPanel inRow = Sidebar.left(in);
			inRow.setOpaque(false);
			into.add(inRow);
			Integer own = choices.getGroupMax().get(g);
			JComboBox<String> roomMax = maxCombo("roomMax" + g, fallback, own);
			roomMax.addActionListener(e -> choose(c -> c.withGroupMax(g, picked(roomMax)), true));
			roomRow = Sidebar.captioned("Room max switches", roomMax, "Max switches for " + group.getLabel() + "; Default is the raid's");
			inherited = own != null ? own : fallback;
		}
		if (!included)
		{
			into.add(Sidebar.note(group.getLabel() + " is left out, so nothing is carried for it."));
			return;
		}
		JComboBox<String> max = maxCombo("max" + index, inherited, choices.getMaxSwitches().get(index));
		max.addActionListener(e -> choose(c -> c.withMaxSwitches(index, picked(max)), true));
		JPanel maxRow = Sidebar.captioned(raid ? "Target max" : "Max switches", max, "Items its gear may change from the going-in gear");
		into.add(roomRow != null ? pair(roomRow, maxRow) : maxRow);
		into.add(Sidebar.spacer(4));
		if (row == null)
		{
			return;
		}
		Style.Type forced = choices.getStyles().get(index);
		boolean damaged = Double.isFinite(row.getSeconds()) && row.getSearched() != null && view != null;
		if (damaged)
		{
			// In a raid the room's gear is changed into too; in a fight these are the phase's switches.
			List<Gear> switched = raid && result.getWorn() != null ? row.changedFrom(result.getWorn()) : row.getSwitchedIn();
			StringJoiner names = new StringJoiner(", ");
			switched.forEach(item -> names.add(Game.titleCase(item.getName())));
			EngineAccess engine = row.getSearched().getEngine();
			pageLines.add(switched.isEmpty() ? "As worn going in." : (raid ? switched.size() + " changed from going in: "
				: switched.size() + " of " + row.getMaxSwitches() + " switches: ") + names + ".");
			into.add(statusLine("Defence: <b>" + engine.getMonster().getDefenceLevel() + "</b>" + levelsLine()));
			into.add(Sidebar.spacer(4));
		}
		else
		{
			JPanel error = Sidebar.left(Sidebar.text("Nothing the plan may use damages it.", ColorScheme.PROGRESS_ERROR_COLOR));
			error.setOpaque(false);
			into.add(error);
		}
		if (forced != null)
		{
			// As Best Gear Setup's row over a swap that is tried on, with its way back.
			JPanel picked = Sidebar.darkPanel(new BorderLayout(6, 0));
			picked.setAlignmentX(LEFT_ALIGNMENT);
			JLabel what = Sidebar.small("Style picked: " + title(forced.name()), Theme.color("accent"));
			Controls.ownColours(what);
			JLabel auto = Sidebar.small("Auto", Color.WHITE);
			auto.setName("auto" + index);
			auto.setToolTipText("Back to the style the plan picks");
			Sidebar.onClick(auto, () -> choose(c -> c.withStyle(index, null), true));
			picked.add(what);
			picked.add(auto, BorderLayout.EAST);
			into.add(picked);
			into.add(Sidebar.spacer(4));
		}
		if (damaged)
		{
			int place = planned.getRows().indexOf(row);
			FightPlanner.SpecUse spec = planned.getSpecs().stream().filter(use -> use.getRow() == place).findFirst().orElse(null);
			// The view shows the tab that was clicked itself; the plan made with it then shows in its place.
			into.add(Sidebar.left(new FightResult(FightResult.results(row.getSearched().getEngine(),
				FightResult.setups(row, target, spec), account), view, items, sprites, skillIcons, row.getTab(),
				type -> choose(c -> c.withStyle(index, type), false), FightResult.gear(result))));
		}
	}

	/**
	 * Under a page's result, the Search details Best Gear Setup folds away: the special attacks planned, the energy
	 * they are paid from, and the fight's own note.
	 */
	private void details(JPanel into, FightPlanner.Result planned)
	{
		List<String> lines = new ArrayList<>(pageLines);
		if (planned != null)
		{
			for (FightPlanner.SpecUse spec : planned.getSpecs())
			{
				lines.add("Special attack: " + spec.getUses() + " x " + spec.getSpecial() + " on "
					+ planned.getRows().get(spec.getRow()).getLabel() + (spec.isDrain() ? "; its stat drain is counted." : "."));
			}
			// Below a full bar, the specials are paid only from what one kill regenerates.
			if (!planned.getSpecs().isEmpty() && planned.getEnergy() < 100)
			{
				lines.add("Special attacks planned from " + Math.round(planned.getEnergy()) + "% energy, what one "
					+ (planned.getFight().isRaid() ? "room" : "kill") + " regenerates.");
			}
		}
		if (fight.getNote() != null)
		{
			lines.add(fight.getNote());
		}
		if (lines.isEmpty())
		{
			return;
		}
		JPanel box = Sidebar.darkPanel(new BorderLayout());
		box.setAlignmentX(LEFT_ALIGNMENT);
		JButton toggle = new JButton("Search details");
		toggle.setFocusable(false);
		Controls.ghost(toggle);
		toggle.setIcon(Controls.Chevron.fold(detailsOpen));
		toggle.setIconTextGap(6);
		JLabel notes = Sidebar.small(Sidebar.html(lines(lines), TEXT_WIDTH), ColorScheme.LIGHT_GRAY_COLOR);
		notes.setName("searchDetails");
		notes.setVisible(detailsOpen);
		toggle.addActionListener(e ->
		{
			detailsOpen = !detailsOpen;
			details.forEach(d -> d.setVisible(detailsOpen));
			detailToggles.forEach(t -> t.setIcon(Controls.Chevron.fold(detailsOpen)));
			revalidate();
			repaint();
		});
		details.add(notes);
		detailToggles.add(toggle);
		box.add(toggle, BorderLayout.NORTH);
		box.add(notes);
		into.add(box);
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

	/** Turn the pager to a room's target, or with -1 to the going-in gear. */
	void show(int group, int target)
	{
		pageGroup = group;
		pageTarget = target;
		if (content == null)
		{
			render();
			return;
		}
		turn();
		revalidate();
		repaint();
		actions.redrawn();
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

	/**
	 * Save a change to the fight's choices and plan again; {@code redraw} also shows what follows from it at once,
	 * which a style tab does itself.
	 */
	private void choose(UnaryOperator<FightChoices> change, boolean redraw)
	{
		// Read afresh at each change, as other fights' choices are saved with these.
		Map<String, FightChoices> all = FightChoices.parse(config.choices());
		all.put(fight.getKey(), change.apply(all.getOrDefault(fight.getKey(), FightChoices.NONE)));
		actions.save("choices", FightChoices.format(all));
		if (redraw)
		{
			// Later, so the control that changed finishes its event before it is replaced.
			SwingUtilities.invokeLater(this::render);
		}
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

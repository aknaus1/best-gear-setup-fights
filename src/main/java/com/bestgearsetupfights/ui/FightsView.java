package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.FightsConfig;
import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.plan.*;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import lombok.Getter;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/**
 * The panel's content: the fight and its settings, the plan button and the planned fight. The same component is
 * shown in this plugin's own side panel or, while Best Gear Setup hosts it, inside that plugin's panel, where its
 * Mode and Budget apply and the recommendation to install it is hidden. Swing thread only.
 */
public class FightsView extends JPanel
{
	/** What the panel asks of the plugin. */
	public interface Actions
	{
		/** Plan the fight with the saved settings and these choices. */
		void plan(Fights.Fight fight, FightChoices choices);

		/** Save a setting of this plugin's config group. */
		void save(String key, String value);

		/** The content changed its components, e.g. so Best Gear Setup can theme them while it hosts the content. */
		default void redrawn()
		{
		}
	}

	private static final int STYLE_WIDTH = 70;
	private static final int MAX_WIDTH = 44;
	private static final int TOGGLE_WIDTH = 40;
	/**
	 * The content's width alone (the side panel inside its padding) and inside Best Gear Setup's padded view, used
	 * while hosted until it is laid out there.
	 */
	private static final int WIDTH = 213;
	private static final int HOSTED_WIDTH = 196;

	private final FightsConfig config;
	private final ItemManager items;
	private final Actions actions;
	private final List<Fights.Fight> fights = new ArrayList<>(Fights.all());
	/** A raid's groups shown open, by fight key and group index; collapsed until opened. */
	private final Set<String> open = new HashSet<>();
	/** The running plan's search under way, or null. */
	private String searching;
	/** The fight whose plan runs, or null: only one runs, and starting another cancels it. */
	private String running;
	/** Each fight's status line; the null key's (bundled data unreadable) shows for any fight without one. */
	private final Map<String, String> notes = new HashMap<>();
	private final JLabel status = Ui.text("", ColorScheme.LIGHT_GRAY_COLOR);
	private final JPanel result = Ui.column(null);
	/** The fights a plan was asked for: changing their settings plans them again. */
	private final Set<String> planned = new HashSet<>();
	/** The settings each fight's last plan was asked with ({@link #key}); a differing one makes its result stale. */
	private final Map<String, String> asked = new HashMap<>();
	private final Map<String, Shown> results = new HashMap<>();
	/** Bumped when Best Gear Setup's items or settings change. */
	private int account;
	@Getter
	private boolean hosted;
	private boolean loaded;
	/** The settings the controls were built from, so a change saved here doesn't rebuild them. */
	private String built;

	/** A plan's result with the job, account included, it was made for. */
	private static final class Shown
	{
		final FightPlanner.Result result;
		final FightSearch.Job job;

		Shown(FightPlanner.Result result, FightSearch.Job job)
		{
			this.result = result;
			this.job = job;
		}
	}

	public FightsView(FightsConfig config, ItemManager items, Actions actions)
	{
		super(new BorderLayout());
		this.config = config;
		this.items = items;
		this.actions = actions;
		fights.addAll(Fights.raids());
		rebuild();
	}

	/** The bundled data is ready: plans can start. */
	public void setLoaded()
	{
		loaded = true;
		rebuild();
	}

	public void setHosted(boolean hosted)
	{
		this.hosted = hosted;
		rebuild();
	}

	/** Another account's profile loaded: its plans are no longer shown, nor made again on a change. */
	public void forget()
	{
		results.clear();
		planned.clear();
		asked.clear();
		notes.clear();
		running = searching = null;
		showResult();
	}

	/** Best Gear Setup's items or settings changed: plan the shown fight again if it was planned; the others are stale. */
	public void replan()
	{
		account++;
		replan(fight());
	}

	/** Settings saved elsewhere (the config panel): show them, and plan the shown fight again if they change its plan. */
	public void reload()
	{
		if (!settings().equals(built))
		{
			rebuild();
		}
	}

	/** The running plan's progress; a fight's status shows only while it is shown. */
	public void showProgress(Fights.Fight fight, double fraction)
	{
		note(fight, searching == null ? String.format(Locale.ROOT, "Searching the fight's targets: %d%%", Math.round(fraction * 100))
			: searching);
	}

	/** Which search of the plan's runs; the plan follows the last. */
	public void showSearching(Fights.Fight fight, int search, int searches)
	{
		if (fight.getKey().equals(running))
		{
			searching = "Searching " + search + " of " + searches + "...";
			note(fight, searching);
		}
	}

	/** The searches are done: the plan is made from them. */
	public void showPlanning(Fights.Fight fight)
	{
		if (fight.getKey().equals(running))
		{
			searching = null;
			note(fight, "Planning the " + (fight.isRaid() ? "raid" : "fight") + " from its searches...");
		}
	}

	/** The fight's plan failed; null for a failure before any plan, shown with every fight. */
	public void showError(Fights.Fight fight, String message)
	{
		if (fight == null || fight.getKey().equals(running))
		{
			searching = running = null;
			notes.put(fight == null ? null : fight.getKey(), "The plan failed: " + message);
			status();
		}
	}

	public void showResult(FightPlanner.Result result, FightSearch.Job job)
	{
		String key = result.getFight().getKey();
		results.put(key, new Shown(result, job));
		notes.remove(key);
		if (key.equals(running))
		{
			searching = running = null;
		}
		showResult();
	}

	/** Only the result is redrawn, so a control in use is left alone. */
	private void showResult()
	{
		result.removeAll();
		Shown shown = results.get(fight().getKey());
		if (shown != null)
		{
			Account account = shown.job.getAccount();
			SearchMode mode = account.getMode();
			if (account.isShared())
			{
				result.add(Ui.text("Planned with Best Gear Setup's items, mode, budget, locks and exclusions.", ColorScheme.LIGHT_GRAY_COLOR));
			}
			if (!account.isLevelsKnown())
			{
				result.add(Ui.text("Levels unknown until you log in, so 99s are assumed.", ColorScheme.PROGRESS_INPROGRESS_COLOR));
			}
			if (!account.isBankKnown() && (mode == SearchMode.OWNED_ONLY || mode == SearchMode.BUDGET))
			{
				result.add(Ui.text("Open your bank once so plans can use what's in it.", ColorScheme.PROGRESS_INPROGRESS_COLOR));
			}
			result.add(Ui.text("Mode: " + mode + (shown.result.getFight().isTask() || shown.job.isOnTask() ? "; on a Slayer task" : "")
				+ ". Assumes the strongest prayers your levels allow" + (shown.job.isUnlockedPrayers() ? "" : " without unlocks")
				+ " and the best potions" + (mode.isHeldOnly() ? " you have." : "."), ColorScheme.LIGHT_GRAY_COLOR));
			result.add(ResultView.build(shown.result, mode, items));
		}
		status();
		repaint();
		actions.redrawn();
	}

	/** The running fight's status. */
	private void note(Fights.Fight fight, String text)
	{
		if (fight.getKey().equals(running))
		{
			notes.put(running, text);
			status();
		}
	}

	/** The shown fight's status; empty keeps the line's height, so nothing below it moves when a plan starts or ends. */
	private void status()
	{
		String text = notes.getOrDefault(fight().getKey(), notes.getOrDefault(null, ""));
		status.setText("<html><div style='width:" + Ui.WRAP + "px'>" + (text.isEmpty() ? "&nbsp;" : Ui.escape(text)) + "</div></html>");
		revalidate();
	}

	public Fights.Fight fight()
	{
		Fights.Fight saved = Fights.get(config.fight());
		return saved != null ? saved : fights.get(0);
	}

	/** The settings every fight's plan reads. */
	private String common()
	{
		return config.mode() + "|" + config.budget() + "|" + config.maxSwitches() + "|" + config.switchSlots() + "|"
			+ config.partySize() + "|" + config.raidSwitchSlots() + "|" + config.raidLevel() + "|" + config.pathLevel() + "|"
			+ config.challengeMode() + "|" + config.onTask() + "|" + config.ancientMagicks() + "|" + config.arceuusSpells() + "|"
			+ config.unlockedPrayers() + "|" + config.wildernessItems();
	}

	private String settings()
	{
		return common() + "|" + config.fight() + "|" + config.choices() + "|" + hosted + loaded;
	}

	/** What a plan of the fight is made from: the common settings, the account's changes and its own choices. */
	private String key(Fights.Fight fight)
	{
		return common() + "|" + account + "|" + choices(fight);
	}

	/** At most the players the raid allows (Theatre of Blood 5, Tombs of Amascut 8), at least 1. */
	public static int party(Fights.Fight fight, int size)
	{
		return Math.max(1, Math.min("tob".equals(fight.getRaid()) ? 5 : "toa".equals(fight.getRaid()) ? 8 : 100, size));
	}

	/** Rebuild everything from the saved settings and the shown result; also restores RuneLite's colours. */
	public void rebuild()
	{
		Fights.Fight shown = fight();
		// Planned before a change made elsewhere, e.g. while another fight was shown: planned again, not shown stale.
		if (stale(shown))
		{
			results.remove(shown.getKey());
			plan(shown);
		}
		removeAll();
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		JPanel content = Ui.column(ColorScheme.DARK_GRAY_COLOR);
		Fights.Fight fight = fight();
		if (!hosted)
		{
			content.add(Ui.label("Best Gear Setup: Fights", FontManager.getRunescapeBoldFont(), ColorScheme.BRAND_ORANGE));
		}
		controls(content, fight);
		status.setFont(FontManager.getRunescapeSmallFont());
		status.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		content.add(status);
		content.add(result);
		showResult();
		if (!hosted)
		{
			JPanel tip = Ui.box();
			tip.add(Ui.label("Best Gear Setup", FontManager.getRunescapeBoldFont(), ColorScheme.BRAND_ORANGE));
			tip.add(Ui.text("The Best Gear Setup plugin adds storage tracking across your account, item locks, gear rules and"
				+ " single-target searches. With it installed, Fights shows inside its panel and plans with its items and"
				+ " settings. To get it, search the Plugin Hub for \"Best Gear Setup\".", ColorScheme.TEXT_COLOR));
			content.add(tip);
		}
		add(content, BorderLayout.NORTH);
		built = settings();
		revalidate();
		repaint();
	}

	private void controls(JPanel content, Fights.Fight fight)
	{
		FightChoices choices = choices(fight);
		// Read afresh at each change: the controls stay while their choices are saved.
		Consumer<UnaryOperator<FightChoices>> choose = change ->
		{
			Map<String, FightChoices> all = FightChoices.parse(config.choices());
			all.put(fight.getKey(), change.apply(all.getOrDefault(fight.getKey(), FightChoices.NONE)));
			save("choices", FightChoices.format(all));
			replan(fight);
		};

		JComboBox<String> picker = Ui.combo(fights.stream().map(Fights.Fight::getName).toArray(String[]::new), 0);
		picker.setSelectedIndex(fights.indexOf(fight));
		picker.setToolTipText(fight.getName() + (fight.isRaid() ? " (raid)" : ""));
		// The raids follow the boss fights in the list, below a line; names stay short enough to fit when hosted.
		int firstRaid = (int) fights.stream().filter(f -> !f.isRaid()).count();
		ListCellRenderer<? super String> plain = picker.getRenderer();
		picker.setRenderer((list, value, index, selected, focus) ->
		{
			Component c = plain.getListCellRendererComponent(list, value, index, selected, focus);
			if (c instanceof JComponent)
			{
				((JComponent) c).setToolTipText(value + (index >= firstRaid ? " (raid)" : ""));
			}
			if (index != firstRaid)
			{
				return c;
			}
			JPanel line = new JPanel(new BorderLayout());
			line.setOpaque(false);
			line.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ColorScheme.LIGHT_GRAY_COLOR));
			line.add(c);
			return line;
		});
		picker.addActionListener(e ->
		{
			save("fight", fights.get(picker.getSelectedIndex()).getKey());
			later(this::rebuild);
		});
		JComboBox<String> bossMax = maxCombo(config.maxSwitches(), choices.getBoss());
		bossMax.setToolTipText("Max switches for this " + (fight.isRaid() ? "raid" : "boss") + "; (n) is the default");
		bossMax.addActionListener(e ->
		{
			choose.accept(c -> c.withBoss(max(bossMax)));
			// The targets' inherited Max switches change with it.
			later(this::rebuild);
		});
		content.add(Ui.label((fight.isRaid() ? "Raid" : "Fight") + ", and its Max switches", FontManager.getRunescapeSmallFont(),
			ColorScheme.LIGHT_GRAY_COLOR));
		content.add(Ui.row(picker, bossMax));

		if (fight.isPartySized())
		{
			JSpinner party = new JSpinner(new SpinnerNumberModel(party(fight, config.partySize()), 1, party(fight, 100), 1));
			party.setPreferredSize(new Dimension(MAX_WIDTH + 14, 22));
			party.addChangeListener(e ->
			{
				save("partySize", String.valueOf(party.getValue()));
				replan(fight);
			});
			content.add(Ui.row(small("Party size"), party));
		}
		if ("toa".equals(fight.getRaid()))
		{
			content.add(Ui.row(small("Raid level"), number("raidLevel", config.raidLevel(), 600, 5, fight)));
			content.add(Ui.row(small("Path level"), number("pathLevel", config.pathLevel(), 6, 1, fight)));
		}
		if ("cox".equals(fight.getRaid()))
		{
			content.add(tick("Challenge Mode", "challengeMode", config.challengeMode(), fight));
		}
		// A boss fought only on a task always has the task bonus.
		if (!fight.isRaid() && !fight.isTask())
		{
			content.add(tick("On a Slayer task", "onTask", config.onTask(), fight));
		}
		if (fight.isWilderness())
		{
			JComboBox<String> risked = number("wildernessItems", config.wildernessItems(), 28, 1, fight);
			risked.setToolTipText("Most items worth 1m or more the plan may take; 0 for no limit");
			content.add(Ui.row(small("Wilderness items risked"), risked));
		}
		if (!hosted)
		{
			JComboBox<SearchMode> mode = Ui.combo(SearchMode.values(), 0);
			mode.setSelectedItem(config.mode());
			mode.addActionListener(e ->
			{
				save("mode", ((SearchMode) mode.getSelectedItem()).name());
				later(this::rebuild);
				replan(fight);
			});
			content.add(Ui.row(small("Mode"), mode));
			if (config.mode() == SearchMode.BUDGET)
			{
				JTextField budget = new JTextField(config.budget(), 6);
				Runnable commit = () ->
				{
					if (!budget.getText().trim().equals(config.budget()))
					{
						save("budget", budget.getText().trim());
						replan(fight);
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
				content.add(Ui.row(small("Budget (e.g. 50m)"), budget));
			}
		}
		content.add(Ui.row(small("Max switches"), number("maxSwitches", config.maxSwitches(), 11, 1, fight)));
		content.add(fight.isRaid() ? Ui.row(small("Raid switch slots"), number("raidSwitchSlots", config.raidSwitchSlots(), 27, 1, fight))
			: Ui.row(small("Switch slots"), number("switchSlots", config.switchSlots(), 27, 1, fight)));

		JLabel styleHead = small(fight.isRaid() ? "Targets" : "Style");
		styleHead.setPreferredSize(new Dimension(STYLE_WIDTH, 16));
		JLabel maxHead = small("Max sw.");
		maxHead.setPreferredSize(new Dimension(MAX_WIDTH, 16));
		content.add(Ui.row(small(fight.isRaid() ? "Room" : "Phase"), styleHead, maxHead));
		int fallback = choices.getBoss() != null ? choices.getBoss() : config.maxSwitches();
		if (!fight.isRaid())
		{
			targets(content, fight.getGroups().get(0).getTargets(), 0, fallback, choices, choose);
		}
		int offset = 0;
		for (int g = 0; fight.isRaid() && g < fight.getGroups().size(); g++)
		{
			Fights.Group group = fight.getGroups().get(g);
			int index = g;
			String key = fight.getKey() + "|" + g;
			JCheckBox in = new JCheckBox(group.getLabel(), !choices.getExcluded().contains(g));
			in.setFont(FontManager.getRunescapeSmallFont());
			in.setOpaque(false);
			in.setToolTipText("Include this room in the plan");
			in.addActionListener(e -> choose.accept(c -> c.withIncluded(index, in.isSelected())));
			int count = group.getTargets().size();
			JButton toggle = new JButton(open.contains(key) ? "Hide" : "+" + count);
			toggle.setFont(FontManager.getRunescapeSmallFont());
			toggle.setMargin(new Insets(0, 0, 0, 0));
			toggle.setPreferredSize(new Dimension(TOGGLE_WIDTH, 22));
			toggle.setFocusable(false);
			toggle.setToolTipText("Show or hide its " + count + " target" + (count > 1 ? "s" : "") + ": style and Max switches");
			toggle.addActionListener(e ->
			{
				if (!open.remove(key))
				{
					open.add(key);
				}
				later(this::rebuild);
			});
			JComboBox<String> groupMax = maxCombo(fallback, choices.getGroupMax().get(g));
			groupMax.setToolTipText("Max switches for this room; (n) is the raid's");
			groupMax.addActionListener(e ->
			{
				choose.accept(c -> c.withGroupMax(index, max(groupMax)));
				later(this::rebuild);
			});
			content.add(Ui.row(in, toggle, groupMax));
			if (open.contains(key))
			{
				Integer own = choices.getGroupMax().get(g);
				targets(content, group.getTargets(), offset, own != null ? own : fallback, choices, choose);
			}
			offset += group.getTargets().size();
		}

		JButton plan = new JButton(loaded ? fight.isRaid() ? "Plan the raid" : "Plan the fight" : "Loading game data...");
		plan.setEnabled(loaded);
		plan.addActionListener(e -> plan(fight));
		content.add(plan);
		content.setBorder(new EmptyBorder(0, 0, 4, 0));
	}

	/** Each target's style and Max switches; offset numbers them across a raid's groups. */
	private void targets(JPanel content, List<Fights.Target> targets, int offset, int fallback, FightChoices choices,
		Consumer<UnaryOperator<FightChoices>> choose)
	{
		for (int i = 0; i < targets.size(); i++)
		{
			Fights.Target target = targets.get(i);
			int index = offset + i;
			List<Style.Type> allowed = styles(target);
			JComboBox<String> style = Ui.combo(allowed.stream().map(s -> s == null ? "Auto" : ResultView.title(s.name()))
				.toArray(String[]::new), STYLE_WIDTH);
			style.setSelectedIndex(Math.max(0, allowed.indexOf(choices.getStyles().get(index))));
			style.addActionListener(e -> choose.accept(c -> c.withStyle(index, allowed.get(style.getSelectedIndex()))));
			JComboBox<String> max = maxCombo(fallback, choices.getMaxSwitches().get(index));
			max.addActionListener(e -> choose.accept(c -> c.withMaxSwitches(index, max(max))));
			JLabel name = Ui.label(target.getLabel(), FontManager.getRunescapeSmallFont(), ColorScheme.TEXT_COLOR);
			// A long name gets a line of its own rather than being cut short.
			if (name.getPreferredSize().width > width() - STYLE_WIDTH - MAX_WIDTH - 12)
			{
				content.add(name);
				name = new JLabel();
			}
			content.add(Ui.row(name, style, max));
		}
	}

	/** A target's style choices: Auto, then each result tab it may be attacked with. */
	static List<Style.Type> styles(Fights.Target target)
	{
		List<Style.Type> allowed = new ArrayList<>(Collections.singletonList(null));
		Arrays.stream(Style.Type.values()).filter(target::allows).forEach(allowed::add);
		return allowed;
	}

	/** The width the content has: hosted, its place in Best Gear Setup's panel once laid out there. */
	private int width()
	{
		if (!hosted)
		{
			return WIDTH;
		}
		return getParent() != null && getParent().getWidth() > 0 ? getParent().getWidth() : HOSTED_WIDTH;
	}

	/** A Max switches choice: the inherited value in brackets, then 0 to 11. */
	private static JComboBox<String> maxCombo(int inherited, Integer chosen)
	{
		String[] values = new String[13];
		values[0] = "(" + inherited + ")";
		for (int i = 0; i <= 11; i++)
		{
			values[i + 1] = String.valueOf(i);
		}
		JComboBox<String> combo = Ui.combo(values, MAX_WIDTH);
		combo.setSelectedIndex(chosen == null ? 0 : Math.min(11, Math.max(0, chosen)) + 1);
		return combo;
	}

	private static Integer max(JComboBox<String> combo)
	{
		return combo.getSelectedIndex() <= 0 ? null : combo.getSelectedIndex() - 1;
	}

	/** A choice of 0 to top in steps; a saved value between steps shows the step below. */
	private JComboBox<String> number(String key, int value, int top, int step, Fights.Fight fight)
	{
		String[] values = new String[top / step + 1];
		Arrays.setAll(values, i -> String.valueOf(i * step));
		JComboBox<String> combo = Ui.combo(values, top > 99 ? MAX_WIDTH + 12 : MAX_WIDTH);
		combo.setSelectedIndex(Math.min(top, Math.max(0, value)) / step);
		combo.addActionListener(e ->
		{
			save(key, String.valueOf(combo.getSelectedIndex() * step));
			// The targets' inherited Max switches change with it.
			later(this::rebuild);
			replan(fight);
		});
		return combo;
	}

	private void save(String key, String value)
	{
		actions.save(key, value);
		built = settings();
	}

	private FightChoices choices(Fights.Fight fight)
	{
		return FightChoices.parse(config.choices()).getOrDefault(fight.getKey(), FightChoices.NONE);
	}

	private JCheckBox tick(String text, String key, boolean value, Fights.Fight fight)
	{
		JCheckBox box = new JCheckBox(text, value);
		box.setFont(FontManager.getRunescapeSmallFont());
		box.setOpaque(false);
		box.addActionListener(e ->
		{
			save(key, String.valueOf(box.isSelected()));
			replan(fight);
		});
		return box;
	}

	private void plan(Fights.Fight fight)
	{
		String key = fight.getKey();
		// The plan this one replaces is cancelled: its fight is planned again when next shown.
		if (running != null && !running.equals(key))
		{
			notes.remove(running);
			asked.remove(running);
		}
		running = key;
		searching = null;
		planned.add(key);
		asked.put(key, key(fight));
		note(fight, "Planning...");
		actions.plan(fight, choices(fight));
	}

	/** After a fight has been planned, a change to its settings plans it again, from the searches kept where it can. */
	private void replan(Fights.Fight fight)
	{
		if (stale(fight))
		{
			plan(fight);
		}
	}

	/** Planned, but not with the settings it has now. */
	private boolean stale(Fights.Fight fight)
	{
		return loaded && planned.contains(fight.getKey()) && !key(fight).equals(asked.get(fight.getKey()));
	}

	private static JLabel small(String text)
	{
		return Ui.label(text, FontManager.getRunescapeSmallFont(), ColorScheme.LIGHT_GRAY_COLOR);
	}

	private static void later(Runnable r)
	{
		SwingUtilities.invokeLater(r);
	}
}

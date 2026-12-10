package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.FightsConfig;
import com.bestgearsetupfights.plan.FightPlanner;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntSupplier;
import javax.swing.*;

/**
 * The settings every plan uses: Max switches and the switch slots of a fight and of a raid. Best Gear Setup shows
 * them as a card of its Assumptions; this plugin's own panel adds the party and raid settings Best Gear Setup
 * otherwise supplies. A change is saved, and the plugin plans again on hearing it.
 */
public class FightSettings extends JPanel
{
	private final FightsConfig config;
	private final FightSection.Actions actions;
	private final Map<JSpinner, IntSupplier> saved = new LinkedHashMap<>();
	private final Map<JSpinner, Integer> defaults = new LinkedHashMap<>();
	private JCheckBox challengeMode;
	private boolean syncing;

	/** @param own whether to add the party size and raid settings, for the panel shown without Best Gear Setup */
	public FightSettings(FightsConfig config, FightSection.Actions actions, boolean own)
	{
		this.config = config;
		this.actions = actions;
		setName("fightSettings");
		Sidebar.clearColumn(this);
		add("maxSwitches", "Max switches", 0, 11, config::maxSwitches, FightPlanner.DEFAULT_MAX_SWITCHES,
			"Items a phase's gear may change from the gear worn going in; a fight or phase can set its own");
		add("switchSlots", "Switch slots", 0, 27, config::switchSlots, FightPlanner.DEFAULT_SWITCH_SLOTS,
			"Inventory slots a boss fight's switch gear may take");
		add("raidSwitchSlots", "Raid switch slots", 0, 27, config::raidSwitchSlots, FightPlanner.DEFAULT_RAID_SLOTS,
			"Inventory slots a raid's carried gear may take: one set serves every room");
		if (own)
		{
			add("partySize", "Party size", 1, 100, config::partySize, 1,
				"Players in the fight, for fights and raids that scale with it");
			add("raidLevel", "ToA raid level", 0, 600, config::raidLevel, 300, "The Tombs of Amascut raid level");
			add("pathLevel", "ToA path level", 0, 6, config::pathLevel, 0, "The Tombs of Amascut path level");
			challengeMode = new JCheckBox("CoX Challenge Mode", config.challengeMode());
			challengeMode.setName("challengeMode");
			Controls.checkBox(challengeMode);
			challengeMode.setOpaque(false);
			challengeMode.setForeground(java.awt.Color.WHITE);
			challengeMode.setFont(net.runelite.client.ui.FontManager.getRunescapeSmallFont());
			challengeMode.setToolTipText("Plan the Chambers of Xeric with Challenge Mode scaling");
			challengeMode.addActionListener(e -> actions.save("challengeMode", String.valueOf(challengeMode.isSelected())));
			JPanel row = Sidebar.left(challengeMode);
			row.setOpaque(false);
			add(row);
		}
	}

	private void add(String key, String label, int min, int max, IntSupplier value, int normal, String tip)
	{
		JSpinner spinner = Sidebar.spinner(key, min, max, value.getAsInt(), v ->
		{
			if (!syncing)
			{
				actions.save(key, String.valueOf(v));
			}
		});
		saved.put(spinner, value);
		defaults.put(spinner, normal);
		JPanel row = Sidebar.inline(label, spinner, tip);
		row.setName(key + "Row");
		add(row);
	}

	/** How many settings are not at their defaults. */
	public int changed()
	{
		int changed = challengeMode != null && challengeMode.isSelected() ? 1 : 0;
		for (Map.Entry<JSpinner, Integer> e : defaults.entrySet())
		{
			changed += e.getValue().equals(e.getKey().getValue()) ? 0 : 1;
		}
		return changed;
	}

	/** Settings saved elsewhere (RuneLite's config panel): show them without saving them again. */
	public void reload()
	{
		syncing = true;
		try
		{
			saved.forEach((spinner, value) ->
			{
				SpinnerNumberModel model = (SpinnerNumberModel) spinner.getModel();
				spinner.setValue(Math.max((Integer) model.getMinimum(), Math.min((Integer) model.getMaximum(), value.getAsInt())));
			});
			if (challengeMode != null)
			{
				challengeMode.setSelected(config.challengeMode());
			}
		}
		finally
		{
			syncing = false;
		}
	}
}

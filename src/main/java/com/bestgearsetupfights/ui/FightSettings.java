package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.FightsConfig;
import com.bestgearsetupfights.plan.FightPlanner;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import javax.swing.*;

/**
 * The settings every plan uses: Max switches and the switch slots of a fight and of a raid. Best Gear Setup shows
 * them as a card of its Assumptions; this plugin's own panel adds the party and raid settings Best Gear Setup
 * otherwise supplies. A change is saved, and the plugin plans again on hearing it.
 */
public class FightSettings extends JPanel {
private final FightSection.Actions actions;
private final List<Runnable> reloaders=new ArrayList<>();
private final List<BooleanSupplier> changed=new ArrayList<>();
private boolean syncing;

/** @param own whether to add the party size and raid settings, for the panel shown without Best Gear Setup */
public FightSettings(FightsConfig config,FightSection.Actions actions,boolean own){
	this.actions=actions;
	setName("fightSettings");
	PanelParts.clearColumn(this);
	add("maxSwitches","Max switches",0,11,config::maxSwitches,FightPlanner.DEFAULT_MAX_SWITCHES,
		"Changes from entry gear, overridable per fight or phase");
	add("switchSlots","Switch slots",0,27,config::switchSlots,FightPlanner.DEFAULT_SWITCH_SLOTS,
		"Inventory slots for boss switches");
	add("raidSwitchSlots","Raid switch slots",0,27,config::raidSwitchSlots,FightPlanner.DEFAULT_RAID_SLOTS,
		"Inventory slots for switches across the raid");
	if(own){
		add("partySize","Party size",1,100,config::partySize,1,
			"Players in scaling fights and raids");
		add("raidLevel","ToA raid level",0,600,config::raidLevel,300,"Scales boss hitpoints and Defence");
		add("pathLevel","ToA path level",0,6,config::pathLevel,0,"Starting level before Walk the Path");
		var challenge=new JCheckBox("CoX Challenge Mode",config.challengeMode());
		reloaders.add(()->challenge.setSelected(config.challengeMode()));
		changed.add(challenge::isSelected);
		challenge.setName("challengeMode");
		Controls.checkBox(challenge);
		challenge.setOpaque(false);
		challenge.setForeground(java.awt.Color.WHITE);
		challenge.setFont(net.runelite.client.ui.FontManager.getRunescapeSmallFont());
		challenge.setToolTipText("Apply Challenge Mode scaling");
		challenge.addActionListener(e -> actions.save("challengeMode",String.valueOf(challenge.isSelected())));
		add(Sidebar.clear(challenge));
	}
}

private void add(String key,String label,int min,int max,IntSupplier value,int normal,String tip){
	var spinner=Sidebar.spinner(key,min,max,value.getAsInt(),v -> {
		if(!syncing) actions.save(key,String.valueOf(v));
	});
	reloaders.add(()->spinner.setValue(Math.max(min,Math.min(max,value.getAsInt()))));
	changed.add(()->!Integer.valueOf(normal).equals(spinner.getValue()));
	var row=Sidebar.inline(label,spinner,tip);
	row.setName(key+"Row");
	add(row);
}

/** How many settings are not at their defaults. */
public int changed(){
	return (int) changed.stream().filter(BooleanSupplier::getAsBoolean).count();
}

/** Settings saved elsewhere (RuneLite's config panel): show them without saving them again. */
public void reload(){
	syncing=true;
	try {
		reloaders.forEach(Runnable::run);
	} finally {
		syncing=false;
	}
}
}

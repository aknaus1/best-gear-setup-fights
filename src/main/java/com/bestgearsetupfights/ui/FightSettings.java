package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.FightsConfig;
import static com.bestgearsetupfights.plan.FightPlanner.*;
import com.bestgearsetupfights.plan.Fights.Fight;
import static com.bestgearsetupfights.ui.Sidebar.*;
import java.util.*;
import java.util.function.IntSupplier;
import javax.swing.*;

/**
 * The settings every plan uses: Max switches and the switch slots of a fight and of a raid. Best Gear Setup shows
 * them as a card of its Assumptions; this plugin's own panel adds the party and raid settings Best Gear Setup
 * otherwise supplies. A change is saved, and the plugin plans again on hearing it.
 */
public class FightSettings extends JPanel{
private final FightSection.Actions actions;
private final Collection<Runnable> saved=new ArrayList<>();
private final List<IntSupplier> changes=new ArrayList<>();
private boolean syncing;

/**
 * @param fight the plan whose Settings page is shown, or null for the general defaults
 * @param hosted whether Best Gear Setup supplies raid scaling in its Assumptions
 */
public FightSettings(FightsConfig config,FightSection.Actions actions,Fight fight,boolean hosted){
	this.actions=actions;
	setName("fightSettings");
	PanelParts.clearColumn(this);
	add("maxSwitches","Max switches",0,11,config::maxSwitches,DEFAULT_MAX_SWITCHES,"switches");
	boolean raid=fight!=null&&fight.isRaid();
	if(!raid)add("switchSlots","Switch slots",0,27,config::switchSlots,DEFAULT_SWITCH_SLOTS,"bossSlots");
	if(fight==null||raid)add("raidSwitchSlots","Raid switch slots",0,27,config::raidSwitchSlots,DEFAULT_RAID_SLOTS,"allSlots");
	if(fight==null?hosted:!fight.isPartySized())return;
	if(raid)add(heading("Raid scaling"));
	boolean host=raid&&hosted;
	if(host)raid("raidPartySize","Raid party size",1,100,"players");
	else add("partySize","Party size",1,100,config::partySize,1,"players");
	if(fight==null||fight.is("toa")){
		if(host){
			raid("toaRaidLevel","ToA raid level",0,600,"raidLevel");
			raid("toaPathLevel","ToA path level",0,6,"pathLevel");
		}else{
			add("raidLevel","ToA raid level",0,600,config::raidLevel,300,"raidLevel");
			add("pathLevel","ToA path level",0,6,config::pathLevel,0,"pathLevel");}}
	if(host&&(fight.is("cox")||fight.is("toa")))raid("miningLevel","Mining (0 = yours)",0,99,"mining");
	if(fight==null||fight.is("cox")){
		var key=host?"coxChallengeMode":"challengeMode";
		var box=check("challengeMode","CoX Challenge Mode",host?Boolean.parseBoolean(actions.host(key)):config.challengeMode(),tip("scaling"),on->actions.set(key,on.toString()));
		if(!host)saved.add(()->box.setSelected(config.challengeMode()));
		changes.add(()->box.isSelected()?1:0);
		add(clear(box));}}

private void raid(String key,String label,int min,int max,String help){
	var field=spinner(key,min,max,actions.hostSetting(key,min),v->actions.set(key,String.valueOf(v)));
	field.setEnabled(actions.raidSettings());
	add(inline(label,field,tip(field.isEnabled()?help:"olderHost")));}

void add(String key,String label,int min,int max,IntSupplier value,int normal,String help){var spinner=spinner(key,min,max,value.getAsInt(),v->{
		if(!syncing)actions.save(key,String.valueOf(v));
	});
	saved.add(()-> spinner.setValue(Math.max(min,Math.min(max,value.getAsInt()))));
	changes.add(()->spinner.getValue().equals(normal)?0:1);
	add(inline(label,spinner,tip(help)));}

/** How many settings are not at their defaults. */
public int changed(){return changes.stream().mapToInt(IntSupplier::getAsInt).sum();}

/** Settings saved elsewhere (RuneLite's config panel): show them without saving them again. */
public void reload(){syncing=true;
	try{saved.forEach(Runnable::run);
	}finally{syncing=false;}}}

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
	boolean raid=fight!=null&&fight.isRaid();
	if(raid||fight!=null&&hosted)add(heading("Fight plan"));
	add("maxSwitches","Max switches",0,11,config::maxSwitches,DEFAULT_MAX_SWITCHES,"switches");
	if(!raid)add("switchSlots","Switch slots",0,27,config::switchSlots,DEFAULT_SWITCH_SLOTS,"bossSlots");
	if(fight==null||raid)add("raidSwitchSlots","Raid switch slots",0,27,config::raidSwitchSlots,DEFAULT_RAID_SLOTS,"allSlots");
	if(!hosted&&fight!=null&&fight.wilderness)add("wildernessItems","Items risked",0,28,config::wildernessItems,0,"risk");
	if(fight==null?hosted:!fight.isPartySized())return;
	if(raid)add(heading("Raid scaling"));
	boolean host=raid&&hosted;
	add(host?"raidPartySize":"partySize",host?"Raid party size":"Party size",1,100,host?null:config::partySize,1,"players");
	if(fight==null||fight.is("toa")){
		add(host?"toaRaidLevel":"raidLevel","ToA raid level",0,600,host?null:config::raidLevel,host?0:300,"raidLevel");
		add(host?"toaPathLevel":"pathLevel","ToA path level",0,6,host?null:config::pathLevel,0,"pathLevel");}
	if(host&&(fight.is("cox")||fight.is("toa")))add("miningLevel","Mining (0 = yours)",0,99,null,0,"mining");
	if(fight==null||fight.is("cox")){
		var key=host?"coxChallengeMode":"challengeMode";
		var box=check("challengeMode","CoX Challenge Mode",false,tip("scaling"),on->actions.set(key,on.toString()));
		saved.add(()->box.setSelected(host?Boolean.parseBoolean(actions.host(key)):config.challengeMode()));
		changes.add(()->box.isSelected()?1:0);
		add(clear(box));}
	reload();}

/** Host rows read the same numeric settings as the planner. Local rows use the plugin config. */
private void add(String key,String label,int min,int max,IntSupplier local,int normal,String help){
	boolean host=local==null;
	IntSupplier read=host?()->actions.hostSetting(key,min):local;
	var spinner=spinner(key,min,max,read.getAsInt(),v->{
		if(syncing)return;
		if(host)actions.set(key,String.valueOf(v));
		else actions.save(key,String.valueOf(v));});
	saved.add(()->spinner.setValue(Math.max(min,Math.min(max,read.getAsInt()))));
	changes.add(()->spinner.getValue().equals(normal)?0:1);
	spinner.setEnabled(!host||actions.raidSettings());
	add(inline(label,spinner,tip(spinner.isEnabled()?help:"olderHost")));}

/** How many settings are not at their defaults. */
public int changed(){return changes.stream().mapToInt(IntSupplier::getAsInt).sum();}

/** Settings saved elsewhere (RuneLite's config panel): show them without saving them again. */
public void reload(){syncing=true;
	try{saved.forEach(Runnable::run);
	}finally{syncing=false;}}}

package com.bestgearsetupfights;

import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.plan.FightPlanner;
import net.runelite.client.config.*;

@ConfigGroup(FightsConfig.GROUP)
public interface FightsConfig extends Config {
String GROUP="bestgearsetupfights";

@ConfigItem(keyName="mode",name="Mode",position=0,
	description="Use owned items, add a budget or search all gear.")
default SearchMode mode(){return SearchMode.OWNED_ONLY;}

@ConfigItem(keyName="budget",name="Budget",position=1,
	description="Spending limit for unowned gear, e.g. 750k, 50m or 1.2b.")
default String budget(){return "10m";}

@Range(max=11)
@ConfigItem(keyName="maxSwitches",name="Max switches",position=2,
	description="Default item changes per phase. Override by fight or target.")
default int maxSwitches(){return FightPlanner.DEFAULT_MAX_SWITCHES;}

@Range(max=27)
@ConfigItem(keyName="switchSlots",name="Switch slots",position=3,
	description="Inventory slots for switches across the fight.")
default int switchSlots(){return FightPlanner.DEFAULT_SWITCH_SLOTS;}

@Range(min=1,max=100)
@ConfigItem(keyName="partySize",name="Party size",position=4,
	description="Players sharing the fight.")
default int partySize(){return 1;}

@Range(max=27)
@ConfigItem(keyName="raidSwitchSlots",name="Raid switch slots",position=5,
	description="Inventory slots for gear shared across all rooms.")
default int raidSwitchSlots(){return FightPlanner.DEFAULT_RAID_SLOTS;}

@Range(max=600)
@ConfigItem(keyName="raidLevel",name="ToA raid level",position=6,
	description="Scales ToA boss hitpoints and Defence.")
default int raidLevel(){return 300;}

@Range(max=6)
@ConfigItem(keyName="pathLevel",name="ToA path level",position=7,
	description="First ToA path level. Each later path gains one level in Layout order.")
default int pathLevel(){return 0;}

@ConfigItem(keyName="challengeMode",name="CoX Challenge Mode",position=8,
	description="Apply Challenge Mode scaling.")
default boolean challengeMode(){return false;}

@ConfigItem(keyName="onTask",name="On a Slayer task",position=9,
	description="Use Slayer helmet bonuses. Always on for task-only bosses. Hosted plans follow Best Gear Setup.")
default boolean onTask(){return false;}

@ConfigItem(keyName="ancientMagicks",name="Ancient Magicks",position=10,
	description="Allow Ancient spells unless excluded.")
default boolean ancientMagicks(){return true;}

@ConfigItem(keyName="arceuusSpells",name="Arceuus spells",position=11,
	description="Allow Arceuus spells.")
default boolean arceuusSpells(){return true;}

@ConfigItem(keyName="unlockedPrayers",name="Unlocked prayers",position=12,
	description="Use unlocked prayers (all if unknown). Turn off to use only prayers available to everyone. Hosted plans follow Best Gear Setup.")
default boolean unlockedPrayers(){return true;}

@Range(max=28)
@ConfigItem(keyName="wildernessItems",name="Wilderness items risked",position=13,
	description="Limit items worth 1m+ or unpriced. Use 0 for unlimited. Hosted plans follow Best Gear Setup.")
default int wildernessItems(){return 0;}

@ConfigItem(keyName="excludedSpellbooks",name="Excluded spellbooks",position=14,
	description="Standalone exclusions. Remove a name to allow that book again.")
default String excludedSpellbooks(){return "";}

@ConfigItem(keyName="blockedSpells",name="Excluded spells",position=15,
	description="Standalone exclusions. Remove a spell from this comma-separated list to allow it again.")
default String blockedSpells(){return "";}

@ConfigItem(keyName="thrall",name="Thralls",position=16,
	description="Compare thralls. Hosted plans follow Best Gear Setup.")
default boolean thrall(){return true;}

@ConfigItem(keyName="fight",name="Fight",hidden=true,description="Selected fight")
default String fight(){return "zulrah";}

@ConfigItem(keyName="choices",name="Fight choices",hidden=true,
	description="Saved fight settings")
default String choices(){return "";}
}

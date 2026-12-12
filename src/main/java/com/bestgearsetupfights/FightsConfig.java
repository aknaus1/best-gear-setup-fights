package com.bestgearsetupfights;

import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.plan.FightPlanner;
import net.runelite.client.config.*;

@ConfigGroup(FightsConfig.GROUP)
public interface FightsConfig extends Config
{
	String GROUP = "bestgearsetupfights";

	@ConfigItem(keyName = "mode", name = "Mode", position = 0,
		description = "Which items a plan may use: yours, yours plus a budget, or anything (Best in slot)")
	default SearchMode mode()
	{
		return SearchMode.OWNED_ONLY;
	}

	@ConfigItem(keyName = "budget", name = "Budget", position = 1,
		description = "GP to spend on items you don't own in Owned + budget mode, e.g. 750k, 50m or 1.2b")
	default String budget()
	{
		return "10m";
	}

	@Range(max = 11)
	@ConfigItem(keyName = "maxSwitches", name = "Max switches", position = 2,
		description = "How many items a phase's gear may change from the gear worn going in; a boss or phase can override it")
	default int maxSwitches()
	{
		return FightPlanner.DEFAULT_MAX_SWITCHES;
	}

	@Range(max = 27)
	@ConfigItem(keyName = "switchSlots", name = "Switch slots", position = 3,
		description = "Inventory slots the whole fight's switch gear may take")
	default int switchSlots()
	{
		return FightPlanner.DEFAULT_SWITCH_SLOTS;
	}

	@Range(min = 1, max = 100)
	@ConfigItem(keyName = "partySize", name = "Party size", position = 4,
		description = "Players in the fight, for fights whose health or share of the work depends on it")
	default int partySize()
	{
		return 1;
	}

	@Range(max = 27)
	@ConfigItem(keyName = "raidSwitchSlots", name = "Raid switch slots", position = 5,
		description = "Inventory slots a raid's carried gear may take: one set serves every room")
	default int raidSwitchSlots()
	{
		return FightPlanner.DEFAULT_RAID_SLOTS;
	}

	@Range(max = 600)
	@ConfigItem(keyName = "raidLevel", name = "ToA raid level", position = 6,
		description = "The Tombs of Amascut raid level, which scales its bosses' hitpoints and defence")
	default int raidLevel()
	{
		return 300;
	}

	@Range(max = 6)
	@ConfigItem(keyName = "pathLevel", name = "ToA path level", position = 7,
		description = "The Tombs of Amascut path level of the first path you take, which scales its path bosses' hitpoints; each later path is"
			+ " planned a level higher, in the order on the raid's Layout page")
	default int pathLevel()
	{
		return 0;
	}

	@ConfigItem(keyName = "challengeMode", name = "CoX Challenge Mode", position = 8,
		description = "Plan the Chambers of Xeric with Challenge Mode scaling")
	default boolean challengeMode()
	{
		return false;
	}

	@ConfigItem(keyName = "onTask", name = "On a Slayer task", position = 9,
		description = "Plan with the slayer helmet's task bonus; bosses fought only on a task always have it. In Best Gear Setup's panel, its Slayer task setting is used instead")
	default boolean onTask()
	{
		return false;
	}

	@ConfigItem(keyName = "ancientMagicks", name = "Ancient Magicks", position = 10,
		description = "Plans may cast from the Ancient spellbook unless excluded")
	default boolean ancientMagicks()
	{
		return true;
	}

	@ConfigItem(keyName = "arceuusSpells", name = "Arceuus spells", position = 11,
		description = "Plans may cast from the Arceuus spellbook")
	default boolean arceuusSpells()
	{
		return true;
	}

	@ConfigItem(keyName = "unlockedPrayers", name = "Unlocked prayers", position = 12,
		description = "Piety, Chivalry, Rigour, Augury, Deadeye, Mystic Vigour and Zeal are unlocked; "
			+ "off, plans pray only what every account has. In Best Gear Setup's panel, the unlocks it read "
			+ "from your account are used instead")
	default boolean unlockedPrayers()
	{
		return true;
	}

	@Range(max = 28)
	@ConfigItem(keyName = "wildernessItems", name = "Wilderness items risked", position = 13,
		description = "Most items worth 1m or more (or unpriced) a Wilderness boss's plan may take, e.g. 3 to keep "
			+ "them all on death; 0 for no limit. In Best Gear Setup's panel, its Wilderness limit is used instead")
	default int wildernessItems()
	{
		return 0;
	}

	@ConfigItem(keyName = "excludedSpellbooks", name = "Excluded spellbooks", position = 14,
		description = "Standalone exclusions from Going in. Remove a name to allow it again (standard, ancient, arceuus).")
	default String excludedSpellbooks()
	{
		return "";
	}

	@ConfigItem(keyName = "blockedSpells", name = "Excluded spells", position = 15,
		description = "Standalone exclusions from spell menus. Remove a name from this comma-separated list to allow it again.")
	default String blockedSpells()
	{
		return "";
	}

	@ConfigItem(keyName = "thrall", name = "Thralls", position = 16,
		description = "Compare Arceuus thralls when available. Hosted plans use Best Gear Setup's setting.")
	default boolean thrall()
	{
		return true;
	}

	@ConfigItem(keyName = "fight", name = "Fight", hidden = true, description = "The fight shown in the panel")
	default String fight()
	{
		return "zulrah";
	}

	@ConfigItem(keyName = "choices", name = "Fight choices", hidden = true,
		description = "Per-fight style and Max switches choices")
	default String choices()
	{
		return "";
	}
}

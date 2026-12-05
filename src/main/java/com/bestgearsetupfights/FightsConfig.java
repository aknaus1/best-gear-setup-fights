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
		description = "The Tombs of Amascut path level, which scales its path bosses' hitpoints")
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

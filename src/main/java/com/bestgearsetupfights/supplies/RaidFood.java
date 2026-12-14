package com.bestgearsetupfights.supplies;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.plan.FightPlanner;
import java.util.ArrayList;
import java.util.List;

/** Food for the free slots in a raid loadout, using the same mix as a single target. */
public final class RaidFood
{
	private RaidFood()
	{
	}

	/** Count the packed restores for brews and allow combo food if any planned target hits hard enough. */
	public static List<Supplies.Supply> forSlots(int free, Account account, List<FightPlanner.Row> rows,
		List<Supplies.Supply> restores)
	{
		List<Supplies.Supply> out = new ArrayList<>(restores);
		boolean combo = rows.stream().anyMatch(row ->
			Supplies.maxHit(row.getSearched().getEngine().getMonster()) >= Supplies.COMBO_MAX_HIT);
		Supplies.addFood(out, free, account.getHeld().getIds()::contains, combo);
		return out.subList(restores.size(), out.size());
	}
}

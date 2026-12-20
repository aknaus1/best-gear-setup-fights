package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.calc.Specials;
import com.bestgearsetupfights.data.Game;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Slot;
import com.bestgearsetupfights.data.Summary;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.ToDoubleBiFunction;

/** Test shorthand for fight plans without special attacks: each phase its own health bar and a full spec bar. */
public final class FightPlans
{
	private FightPlans()
	{
	}

	/** The first bundled variant the host would send, or null for a form without a catalog entry. */
	public static Summary byId(Game game, int id)
	{
		return game.getMonsters().stream().filter(m -> m.getIds().contains(id)).findFirst().orElse(null);
	}

	/** Max switches that never limit a phase. */
	public static int[] unlimited(int phases)
	{
		int[] max = new int[phases];
		Arrays.fill(max, Integer.MAX_VALUE);
		return max;
	}

	/** A fight with no spec weapons. */
	public static class Plain implements FightPlan.Model
	{
		private final ToDoubleBiFunction<Outfit, Integer> dps;

		public Plain(ToDoubleBiFunction<Outfit, Integer> dps)
		{
			this.dps = dps;
		}

		@Override
		public double dps(Outfit outfit, int phase, Specials drains)
		{
			return dps.applyAsDouble(outfit, phase);
		}

		@Override
		public double[] spec(Outfit held, int phase, Specials drains)
		{
			return new double[3];
		}

		@Override
		public List<Outfit> specs(Outfit worn)
		{
			return Collections.emptyList();
		}

		@Override
		public int energy(Outfit held)
		{
			return 50;
		}

		@Override
		public Specials landed(Outfit held, Specials drains, double damage)
		{
			return drains;
		}

		@Override
		public double regen(Outfit worn)
		{
			return 1.0 / 3;
		}
	}

	public static FightPlan.Plan plan(List<Outfit> candidates, double[] work, ToDoubleBiFunction<Outfit, Integer> dps, int slots,
		Set<Slot> locked, Predicate<Collection<Gear>> allowed, BooleanSupplier cancelled)
	{
		return plan(candidates, work, dps, slots, unlimited(work.length), locked, allowed, cancelled);
	}

	public static FightPlan.Plan plan(List<Outfit> candidates, double[] work, ToDoubleBiFunction<Outfit, Integer> dps, int slots,
		int[] maxSwitches, Set<Slot> locked, Predicate<Collection<Gear>> allowed, BooleanSupplier cancelled)
	{
		String[] bar = new String[work.length];
		for (int i = 0; i < bar.length; i++)
		{
			bar[i] = "own " + i;
		}
		return FightPlan.plan(candidates, work, bar, work, new Plain(dps), true, slots, maxSwitches, locked, allowed, cancelled, false);
	}
}

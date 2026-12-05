package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.Combat;
import com.bestgearsetupfights.data.Game;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Slot;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.Value;

/**
 * Plans one group of a fight from the engine's searches of its targets: the candidates are each target's best
 * setups, scored on every target by its own engine, with the player's style picks and Max switches.
 */
public final class FightPlanner
{
	public static final int DEFAULT_MAX_SWITCHES = 4;
	public static final int DEFAULT_SWITCH_SLOTS = 8;

	private FightPlanner()
	{
	}

	/** One target as searched: its engine and its best setups per combat class, best first. */
	@Value
	public static class Searched
	{
		EngineAccess engine;
		Map<Combat, List<Setup>> setups;
	}

	@Value
	@Builder
	public static class Request
	{
		Fights.Fight fight;
		/** The group planned; a boss fight has only group 0. */
		int group;
		/** Each target of the group, in order. */
		List<Searched> targets;
		/** The limits the searches used: mode and budget, Wilderness limit, locks, special attack settings. */
		Limits limits;
		@Builder.Default
		int party = 1;
		/** Inventory slots the whole group's switches may take. */
		@Builder.Default
		int switchSlots = DEFAULT_SWITCH_SLOTS;
		/** Items a target's setup may change from the worn one, unless overridden. */
		@Builder.Default
		int maxSwitches = DEFAULT_MAX_SWITCHES;
		/** The boss's own Max switches, or null for the default. */
		Integer bossMaxSwitches;
		/** Max switches by target index, overriding the boss's and the default. */
		@Builder.Default
		Map<Integer, Integer> targetMaxSwitches = Collections.emptyMap();
		/** The combat class picked by target index; absent for Auto. */
		@Builder.Default
		Map<Integer, Combat> styles = Collections.emptyMap();

		/** The target's Max switches: its own override, else the boss's, else the default. */
		public int maxSwitches(int target)
		{
			Integer own = targetMaxSwitches.get(target);
			return Math.max(0, own != null ? own : bossMaxSwitches != null ? bossMaxSwitches : maxSwitches);
		}
	}

	/** A planned group, ready to show. */
	@Value
	public static class Result
	{
		Fights.Fight fight;
		Fights.Group group;
		/** The setup to wear going in; null when no allowed setup damages any target. */
		Outfit worn;
		/** The switch and spec weapon items to carry. */
		List<Gear> carried;
		/** Inventory slots taken: the carried items and room for what they replace. */
		int slots;
		List<Row> rows;
		List<SpecUse> specs;
		/** Percent of special attack energy the specials are planned from: a full bar, or what one kill regenerates. */
		double energy;
		/** Why a style pick was dropped, and targets nothing allowed damages. */
		List<String> notes;

		/** Seconds over the targets something damages. */
		public double getTotalSeconds()
		{
			return rows.stream().mapToDouble(Row::getSeconds).filter(Double::isFinite).sum();
		}
	}

	/** One target of the plan. */
	@Value
	public static class Row
	{
		String label;
		String monster;
		/** The combat class picked, or null for Auto. */
		Combat picked;
		int maxSwitches;
		/** The setup used, the worn one when nothing is switched. */
		Outfit outfit;
		/** The combat class and result tab it attacks with. */
		Combat style;
		Style.Type tab;
		/** The items switched in from the worn setup: as many as the clicks. */
		List<Gear> switchedIn;
		/** Seconds to deal its work per kill, special attacks included; infinite when nothing damages it. */
		double seconds;
	}

	/** Special attacks with one weapon on one target. */
	@Value
	public static class SpecUse
	{
		/** The worn setup holding the spec weapon. */
		Outfit held;
		String special;
		int row;
		int uses;
		/** Its stat drain is planned on. */
		boolean drain;
	}

	/** The plan, or null when cancelled. Picks that can't be honoured are dropped, with a note why. */
	public static Result plan(Request request, BooleanSupplier cancelled)
	{
		Fights.Group group = request.fight.getGroups().get(request.group);
		List<Fights.Target> targets = group.getTargets();
		int n = targets.size();
		if (request.targets.size() != n)
		{
			throw new IllegalArgumentException(n + " targets searched as " + request.targets.size());
		}
		Limits limits = request.limits;
		double[] work = new double[n];
		String[] bar = new String[n];
		double[] cap = new double[n];
		int[] maxSwitches = new int[n];
		Map<Outfit, Setup> candidates = new LinkedHashMap<>();
		List<String> notes = new ArrayList<>();
		Map<Integer, Combat> honoured = new HashMap<>();
		for (int i = 0; i < n; i++)
		{
			Fights.Target target = targets.get(i);
			Searched searched = request.targets.get(i);
			work[i] = target.work(request.party, searched.engine.getTargetHitpoints());
			bar[i] = target.getBar();
			cap[i] = work[i] / target.getCount();
			maxSwitches[i] = request.maxSwitches(i);
			searched.setups.forEach((cls, setups) ->
			{
				if (target.allows(cls))
				{
					setups.forEach(setup -> candidates.putIfAbsent(setup.getLoadout(), setup));
				}
			});
			Combat pick = request.styles.get(i);
			if (pick != null && !target.allows(pick))
			{
				notes.add(target.getLabel() + ": " + name(pick) + " can't attack it, so it is planned on Auto.");
			}
			else if (pick != null && searched.setups.getOrDefault(pick, Collections.emptyList()).isEmpty())
			{
				notes.add(target.getLabel() + ": no " + name(pick) + " setup was found, so it is planned on Auto.");
			}
			else if (pick != null)
			{
				honoured.put(i, pick);
			}
		}
		EngineAccess costs = request.targets.get(0).engine;
		Predicate<Collection<Gear>> allowed = items -> (limits.getMode() != SearchMode.BUDGET
			|| items.stream().mapToLong(costs::itemCost).sum() <= limits.getBudget())
			&& (!limits.isWildernessRiskLimited() || items.stream().filter(costs::expensive).map(Gear::getId).distinct()
			.count() <= Math.max(0, limits.getMaxExpensiveItems()));
		EngineModel model = new EngineModel(targets, request.targets, honoured, limits, specials(request.targets),
			cancelled);
		// A pick whose target then deals no damage needs more switches than fit: planned again without it.
		FightPlan.Plan plan;
		while (true)
		{
			plan = FightPlan.plan(new ArrayList<>(candidates.keySet()), work, bar, cap, model,
				limits.getSpecEnergy() == SpecEnergy.FULL_BAR, request.switchSlots, maxSwitches, limits.getLocks().keySet(),
				allowed, cancelled);
			if (cancelled.getAsBoolean())
			{
				return null;
			}
			FightPlan.Plan found = plan;
			List<Integer> unfit = honoured.keySet().stream().sorted()
				.filter(i -> found == null || Double.isInfinite(found.getSeconds()[i])).collect(Collectors.toList());
			if (unfit.isEmpty())
			{
				break;
			}
			for (int i : unfit)
			{
				notes.add(targets.get(i).getLabel() + ": no " + name(honoured.remove(i)) + " setup fits " + request.switchSlots
					+ " switch slots and " + maxSwitches[i] + " Max switches, so it is planned on Auto.");
			}
		}
		List<Row> rows = new ArrayList<>();
		for (int i = 0; i < n; i++)
		{
			Fights.Target target = targets.get(i);
			Outfit used = plan == null ? null : plan.getUsed().get(i);
			double seconds = plan == null ? Double.POSITIVE_INFINITY : plan.getSeconds()[i];
			boolean damaged = Double.isFinite(seconds);
			if (!damaged)
			{
				notes.add(target.getLabel() + ": nothing allowed damages it.");
			}
			rows.add(new Row(target.getLabel(), target.getMonster(), honoured.get(i), maxSwitches[i], used,
				damaged ? EngineAccess.classOf(used) : null, damaged ? EngineAccess.tabType(used) : null,
				used == null ? Collections.emptyList() : plan.switches(i), seconds));
		}
		if (plan == null)
		{
			return new Result(request.fight, group, null, Collections.emptyList(), 0, rows, Collections.emptyList(), 0, notes);
		}
		List<SpecUse> specs = plan.getSpecs().stream().map(spec -> new SpecUse(spec.getHeld(),
			model.special(spec.getHeld()).getName(), spec.getPhase(), spec.getUses(), spec.isDrain()))
			.collect(Collectors.toList());
		return new Result(request.fight, group, plan.getWorn(), plan.getCarried(), plan.getSlots(), rows, specs,
			plan.getEnergy(), notes);
	}

	/**
	 * The special attacks every target's search planned, each target's own, not only the candidates': a setup two
	 * targets found is a candidate once, with one target's spec.
	 */
	static List<SpecialPlan> specials(List<Searched> targets)
	{
		Set<SpecialPlan> found = new LinkedHashSet<>();
		targets.forEach(target -> target.setups.values().forEach(setups -> setups.stream().map(Setup::getSpecial)
			.filter(Objects::nonNull).forEach(found::add)));
		return new ArrayList<>(found);
	}

	private static String name(Combat cls)
	{
		return Game.titleCase(cls.name().toLowerCase(Locale.ROOT));
	}

	/** The plan's damage numbers from each target's engine. */
	@RequiredArgsConstructor
	private static final class EngineModel implements FightPlan.Model
	{
		private final List<Fights.Target> targets;
		private final List<Searched> searched;
		/** A picked target is damaged only by setups of its pick; specials stay free. */
		private final Map<Integer, Combat> honoured;
		private final Limits limits;
		/** The special attacks the targets' searches planned. */
		private final List<SpecialPlan> planned;
		private final BooleanSupplier cancelled;
		private final Map<Outfit, Optional<SpecialAttack>> specials = new HashMap<>();

		private boolean allows(Outfit outfit, int i)
		{
			Combat cls = EngineAccess.classOf(outfit);
			return cls != null && targets.get(i).allows(cls);
		}

		@Override
		public double dps(Outfit outfit, int i, Specials drains)
		{
			Combat cls = EngineAccess.classOf(outfit);
			return allows(outfit, i) && honoured.getOrDefault(i, cls) == cls ? searched.get(i).engine.dps(outfit, drains) : 0;
		}

		@Override
		public double[] spec(Outfit held, int i, Specials drains)
		{
			return allows(held, i) ? searched.get(i).engine.spec(held, drains) : new double[3];
		}

		/**
		 * The specials the searches planned, then every spec weapon the account may use in each class a target allows.
		 * Locked slots keep the worn items, so a locked weapon slot switches to no spec weapon.
		 */
		@Override
		public List<Outfit> specs(Outfit worn)
		{
			if (!limits.isKillSpecials())
			{
				return Collections.emptyList();
			}
			List<Outfit> held = planned.stream().map(special -> EngineAccess.specOutfit(worn, special))
				.filter(Objects::nonNull).collect(Collectors.toList());
			for (int i = 0; i < targets.size() && !cancelled.getAsBoolean(); i++)
			{
				for (Combat cls : Combat.values())
				{
					if (targets.get(i).allows(cls))
					{
						held.addAll(searched.get(i).engine.specOutfits(worn, cls, cancelled));
					}
				}
			}
			Set<Slot> locked = limits.getLocks().keySet();
			// The worst case has every draining special miss, so none is planned.
			return held.stream().distinct()
				.filter(h -> locked.stream().allMatch(slot -> Objects.equals(h.get(slot), worn.get(slot))))
				.filter(h -> special(h) != null && (limits.getDrainSpecs() != DrainSpecs.ALL_MISS
					|| special(h).getDrain() == SpecialAttack.Drain.NONE))
				.collect(Collectors.toList());
		}

		/** The spec weapon's special, from the first target it can be used on; null if none. */
		SpecialAttack special(Outfit held)
		{
			return specials.computeIfAbsent(held, h -> searched.stream().map(target -> target.engine.special(h))
				.filter(Objects::nonNull).findFirst()).orElse(null);
		}

		@Override
		public int energy(Outfit held)
		{
			return special(held).getEnergy();
		}

		@Override
		public Specials landed(Outfit held, Specials drains, double damage)
		{
			return limits.getDrainSpecs() == DrainSpecs.DAMAGE_ONLY ? drains
				: drains.landed(special(held).getDrain(), (int) Math.round(damage));
		}

		@Override
		public double regen(Outfit outfit)
		{
			return EngineAccess.regen(outfit);
		}
	}
}

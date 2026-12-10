package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.EngineAccess;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.calc.SpecEnergy;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Slot;
import com.bestgearsetupfights.data.Spell;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/**
 * Plans a raid, where nothing can be fetched between rooms: one setup worn going in and one carried set shared by
 * every group. Each group changes into its own base setup, made only of those items, at the start of its room (free
 * of Max switches), and each target switches at most its Max switches items from that base. Each group is first
 * planned alone with the whole raid's switch slots; the going-in setup is then the group base that plans fastest,
 * and the carried items are dropped, least time lost per slot first, until they fit the raid's switch slots and the
 * mode's limits. A dropped item gives way to the going-in item or another carried one in that slot. Targets then take
 * the fastest switches the carried items allow. The same items are then worn as the first target's setup, as far as
 * the slots allow, so the raid starts dressed for it, and up to two spec weapons are added for the whole raid. One
 * spellbook serves the raid; locked slots keep the going-in item everywhere. A static pre-fight plan.
 */
final class RaidPlanner
{
	/** Group bases tried as the going-in setup: those sharing the most items with the other bases. */
	private static final int WORN_TRIED = 6;
	/** Spec weapons kept per group, the most seconds saved alone first, so the raid-wide choice stays quick. */
	private static final int SPECS_KEPT = 4;
	/** At or above this, a target's seconds are FightPlan's placeholder for "nothing damages it". */
	private static final double NEVER = 1e8;
	/** More than any group's targets: a group and target index as one number. */
	private static final int TARGETS = 1000;

	private final List<FightPlanner.Prepared> groups;
	private final List<FightPlan.Specs> specs = new ArrayList<>();
	private final List<Map<Outfit, double[]>> times = new ArrayList<>();
	private final Set<Slot> locked;
	private final int limit;
	private final BooleanSupplier cancelled;

	private RaidPlanner(List<FightPlanner.Prepared> groups, FightPlanner.Request request, BooleanSupplier cancelled)
	{
		this.groups = groups;
		this.cancelled = cancelled;
		locked = request.getLimits().getLocks().keySet();
		limit = request.getSwitchSlots();
		groups.forEach(g -> times.add(new HashMap<>()));
		forget();
	}

	/** Each group's times scored afresh, as after its picks change: the phase times keep the damage they found. */
	private void forget()
	{
		boolean full = groups.get(0).request.getLimits().getSpecEnergy() == SpecEnergy.FULL_BAR;
		specs.clear();
		groups.forEach(g -> specs.add(new FightPlan.Specs(g.work, g.bar, g.cap, g.model, full, g.maxSwitches)));
		times.forEach(Map::clear);
	}

	/** The going-in setup, each group's base and each target's setup. */
	private static final class State
	{
		final Outfit worn;
		final Outfit[] bases;
		final Outfit[][] used;
		final double[] totals;

		State(Outfit worn, int groups)
		{
			this.worn = worn;
			bases = new Outfit[groups];
			used = new Outfit[groups][];
			totals = new double[groups];
		}

		double total()
		{
			return Arrays.stream(totals).sum();
		}

		/** Every setup the raid uses. */
		List<Outfit> outfits()
		{
			List<Outfit> all = new ArrayList<>(Arrays.asList(bases));
			Arrays.stream(used).forEach(u -> all.addAll(Arrays.asList(u)));
			return all;
		}
	}

	static FightPlanner.Result plan(FightPlanner.Request request, BooleanSupplier cancelled)
	{
		List<FightPlanner.Prepared> prepared = new ArrayList<>();
		for (int g = 0; g < request.getFight().getGroups().size(); g++)
		{
			if (!request.getExcluded().contains(g))
			{
				FightPlanner.Prepared group = new FightPlanner.Prepared(request, g, cancelled);
				group.model.specsOff = true;
				prepared.add(group);
			}
		}
		if (prepared.isEmpty())
		{
			return new FightPlanner.Result(request.getFight(), null, null, Collections.emptyList(), 0, request.getSwitchSlots(),
				Collections.emptyList(), Collections.emptyList(), 0, Collections.singletonList("Every group is left out."),
				Collections.emptyList());
		}
		return new RaidPlanner(prepared, request, cancelled).plan();
	}

	private FightPlanner.Result plan()
	{
		// Each group alone with the whole raid's slots, within its Max switches and within at most two (fewer items to
		// share, often faster once the raid's slots are shared), then again within each spellbook another group needs;
		// the fastest raid of them all. Switches within the Max switches are added from the carried items later. Only the
		// first, within the player's own limits, may drop a style pick that can't fit; the others are tries.
		List<List<FightPlan.Plan>> options = new ArrayList<>();
		for (int most : new int[]{Integer.MAX_VALUE, 2})
		{
			List<FightPlan.Plan> alone = new ArrayList<>();
			Set<String> books = new TreeSet<>();
			for (FightPlanner.Prepared g : groups)
			{
				FightPlan.Plan plan = g.plan(limit, new ArrayList<>(g.candidates.keySet()), most,
					most != Integer.MAX_VALUE, cancelled);
				if (cancelled.getAsBoolean())
				{
					return null;
				}
				alone.add(plan);
				books.addAll(books(plan));
			}
			if (books.size() <= 1)
			{
				options.add(alone);
			}
			for (String book : books.size() > 1 ? books : Collections.<String>emptySet())
			{
				List<FightPlan.Plan> within = new ArrayList<>();
				for (int g = 0; g < groups.size(); g++)
				{
					FightPlan.Plan plan = alone.get(g);
					if (!books(plan).isEmpty() && !books(plan).equals(Collections.singleton(book)))
					{
						List<Outfit> pool = groups.get(g).candidates.keySet().stream().filter(o -> o.getSpell() == null
							|| book.equals(o.getSpell().getSpellbook())).collect(Collectors.toList());
						plan = groups.get(g).plan(limit, pool, most, true, cancelled);
					}
					if (cancelled.getAsBoolean())
					{
						return null;
					}
					within.add(plan);
				}
				options.add(within);
			}
		}
		State best = null;
		for (List<FightPlan.Plan> plans : options)
		{
			for (Outfit worn : goingIn(plans))
			{
				State state = improve(fit(start(worn, plans)));
				if (cancelled.getAsBoolean())
				{
					return null;
				}
				if (best == null || state.total() < best.total() - 1e-9
					|| state.total() < best.total() + 1e-9 && slots(state, null) < slots(best, null))
				{
					best = state;
				}
			}
		}
		best = dressed(honour(best));
		return cancelled.getAsBoolean() ? null : result(best);
	}

	/**
	 * The same raid going in dressed for the first target met: its setup worn where that takes no more slots. Else
	 * each of its other items is worn while the raid's switch slots and the mode allow, and its weapon, shield and
	 * ammunition only where they take no more slots, as an offhand worn going in isn't carried. What was worn in
	 * their place is carried instead.
	 */
	private State dressed(State state)
	{
		List<Integer> order = new ArrayList<>(groups.get(0).request.getOrder());
		groups.forEach(g -> order.add(g.index));
		int first = 0;
		for (int g = 1; g < groups.size(); g++)
		{
			first = order.indexOf(groups.get(g).index) < order.indexOf(groups.get(first).index) ? g : first;
		}
		Outfit setup = state.used[first].length > 0 ? state.used[first][0] : state.bases[first];
		State whole = wearing(state, setup.copy());
		if (slots(whole, null) <= slots(state, null))
		{
			return whole;
		}
		List<Set<Slot>> parts = new ArrayList<>();
		parts.add(FightPlan.HELD);
		Arrays.stream(Slot.values()).filter(slot -> !FightPlan.HELD.contains(slot)).forEach(slot -> parts.add(EnumSet.of(slot)));
		for (Set<Slot> part : parts)
		{
			Outfit worn = FightPlan.switchTo(state.worn, setup, part, locked);
			State next = worn == null ? null : wearing(state, worn);
			if (next != null && (part == FightPlan.HELD ? slots(next, null) <= slots(state, null)
				: slots(next, null) <= limit && allowed(next, Collections.emptySet())))
			{
				state = next;
			}
		}
		return state;
	}

	/** The state with another going-in setup: the same setups, the same items. */
	private State wearing(State state, Outfit worn)
	{
		State next = new State(worn, groups.size());
		for (int g = 0; g < groups.size(); g++)
		{
			next.bases[g] = state.bases[g];
			next.used[g] = state.used[g];
			next.totals[g] = state.totals[g];
		}
		return next;
	}

	/** The spellbooks a plan casts from. */
	private static Set<String> books(FightPlan.Plan plan)
	{
		Set<String> books = new TreeSet<>();
		if (plan != null)
		{
			plan.outfits().stream().map(Outfit::getSpell).filter(Objects::nonNull).forEach(s -> books.add(s.getSpellbook()));
			Optional.ofNullable(plan.getWorn().getSpell()).ifPresent(s -> books.add(s.getSpellbook()));
		}
		return books;
	}

	/** The going-in setups tried: group bases, those sharing the most items with the other bases first. */
	private static List<Outfit> goingIn(List<FightPlan.Plan> plans)
	{
		List<Outfit> bases = plans.stream().filter(Objects::nonNull).map(FightPlan.Plan::getWorn)
			.filter(o -> worn(o).stream().noneMatch(FightPlan::given)).distinct().collect(Collectors.toList());
		Map<Outfit, Integer> shared = new HashMap<>();
		for (Outfit base : bases)
		{
			Set<Gear> items = new HashSet<>(worn(base));
			shared.put(base, plans.stream().filter(Objects::nonNull)
				.mapToInt(p -> (int) worn(p.getWorn()).stream().filter(items::contains).count()).sum());
		}
		bases.sort(Comparator.comparing(shared::get).reversed());
		if (bases.isEmpty())
		{
			bases.add(new Outfit());
		}
		return bases.subList(0, Math.min(WORN_TRIED, bases.size()));
	}

	/** Each group's plan put onto the going-in setup: its base keeps the going-in items in locked slots. */
	private State start(Outfit worn, List<FightPlan.Plan> plans)
	{
		State state = new State(worn, groups.size());
		for (int g = 0; g < groups.size(); g++)
		{
			FightPlan.Plan plan = plans.get(g);
			Outfit base = plan == null ? worn : or(FightPlan.switchTo(worn, plan.getWorn(), null, locked), worn);
			state.bases[g] = base;
			state.used[g] = new Outfit[groups.get(g).n];
			for (int t = 0; t < state.used[g].length; t++)
			{
				Outfit to = plan == null ? base : plan.getUsed().get(t);
				state.used[g][t] = or(FightPlan.switchTo(base, to, differing(plan == null ? base : plan.getWorn(), to), locked), base);
			}
			state.totals[g] = total(g, state.used[g]);
		}
		return state;
	}

	/**
	 * Carried items dropped, the fewest seconds lost per slot freed first, until they fit the slots and the mode. When
	 * no single drop frees a slot (a dropped item gives way to another carried one), the least costly drop is taken and
	 * the next one may free it. Each drop carries one item fewer, so this ends; with none left, everything is worn.
	 */
	private State fit(State state)
	{
		State full = state;
		List<Gear> dropped = new ArrayList<>();
		for (int drops = pool(state).size(); drops >= 0 && !cancelled.getAsBoolean()
			&& (slots(state, null) > limit || !allowed(state, Collections.emptySet())); drops--)
		{
			boolean over = slots(state, null) > limit;
			State next = null;
			State any = null;
			Gear drop = null;
			Gear anyDrop = null;
			double score = Double.POSITIVE_INFINITY;
			double least = Double.POSITIVE_INFINITY;
			for (Gear item : pool(state))
			{
				State without = without(state, item);
				int freed = slots(state, null) - slots(without, null);
				double lost = without.total() - state.total();
				if ((freed > 0 || !over) && lost / Math.max(1, freed) < score)
				{
					score = lost / Math.max(1, freed);
					next = without;
					drop = item;
				}
				if (lost < least && pool(without).size() < pool(state).size())
				{
					least = lost;
					any = without;
					anyDrop = item;
				}
			}
			if (next == null)
			{
				next = any;
				drop = anyDrop;
			}
			if (next == null)
			{
				break;
			}
			dropped.add(drop);
			state = next;
		}
		return slots(state, null) > limit || !allowed(state, Collections.emptySet())
			? start(state.worn, Collections.nCopies(groups.size(), null)) : refill(full, dropped, state);
	}

	/**
	 * A drop can free more slots than were over, when the setup that needed room to take an item off goes with it, so
	 * the dropped items are carried again, the most seconds saved first, while the slots and the mode allow.
	 */
	private State refill(State full, List<Gear> dropped, State state)
	{
		while (slots(state, null) < limit && !cancelled.getAsBoolean())
		{
			State best = state;
			Gear back = null;
			for (Gear item : dropped)
			{
				State next = full;
				for (Gear other : dropped)
				{
					next = other == item ? next : without(next, other);
				}
				if (next.total() < best.total() - 1e-9 && slots(next, null) <= limit && allowed(next, Collections.emptySet()))
				{
					best = next;
					back = item;
				}
			}
			if (back == null)
			{
				break;
			}
			dropped.remove(back);
			state = best;
		}
		return state;
	}

	/**
	 * The state with an item no longer carried: a base wearing it takes the going-in item or another carried one there,
	 * whichever is fastest for the group, and a target switching to it keeps its base's item instead. A dropped weapon
	 * or ammunition takes its weapon, shield and ammunition together from the same setup, so a ranged weapon never
	 * keeps ammunition it can't fire or loses the ammunition it needs.
	 */
	private State without(State state, Gear item)
	{
		State next = new State(state.worn, groups.size());
		List<Outfit> outfits = state.outfits();
		outfits.add(0, state.worn);
		for (int g = 0; g < groups.size(); g++)
		{
			Outfit base = state.bases[g];
			Slot at = slotOf(base, item);
			boolean affected = at != null || Arrays.stream(state.used[g]).anyMatch(u -> slotOf(u, item) != null);
			next.bases[g] = base;
			next.used[g] = state.used[g];
			next.totals[g] = state.totals[g];
			if (!affected)
			{
				continue;
			}
			List<Outfit> bases = new ArrayList<>();
			if (at == null)
			{
				bases.add(base);
			}
			else
			{
				Set<List<Gear>> seen = new HashSet<>();
				Set<Slot> slots = paired(at) ? FightPlan.HELD
					: at == Slot.WEAPON && base.get(Slot.SHIELD) == null ? EnumSet.of(at, Slot.SHIELD) : EnumSet.of(at);
				for (Outfit from : outfits)
				{
					List<Gear> there = new ArrayList<>();
					slots.forEach(slot -> there.add(from.get(slot)));
					Outfit to = !there.contains(item) && seen.add(there) ? FightPlan.switchTo(base, from, slots, locked) : null;
					if (to != null)
					{
						// The going-in setup's slots may be empty.
						slots.stream().filter(slot -> !locked.contains(slot)).forEach(slot -> to.set(slot, from.get(slot)));
						bases.add(to);
					}
				}
			}
			for (Outfit candidate : bases)
			{
				Outfit[] used = new Outfit[state.used[g].length];
				for (int t = 0; t < used.length; t++)
				{
					Outfit u = state.used[g][t];
					Set<Slot> switched = differing(base, u);
					Slot in = slotOf(u, item);
					if (in != null && paired(in))
					{
						switched.removeAll(FightPlan.HELD);
					}
					switched.removeIf(slot -> item.equals(u.get(slot)));
					used[t] = or(FightPlan.switchTo(candidate, u, switched, locked), candidate);
				}
				double total = total(g, used);
				if (next.bases[g] == base || total < next.totals[g])
				{
					next.bases[g] = candidate;
					next.used[g] = used;
					next.totals[g] = total;
				}
			}
		}
		return next;
	}

	/** A weapon or its ammunition: dropping either replaces both, with the shield. */
	private static boolean paired(Slot slot)
	{
		return slot == Slot.WEAPON || slot == Slot.AMMO;
	}

	/**
	 * Each target's fastest switch from its base made only of items worn going in or carried, within its Max switches,
	 * the free slots and the raid's spellbook: any group's candidates and setups, as far as those items allow.
	 */
	private State improve(State state)
	{
		// Every item worn going in or carried, with the ammunition loaded in them: a switch may use only these.
		Set<Gear> have = new HashSet<>(FightPlan.items(state.worn));
		state.outfits().forEach(o -> have.addAll(FightPlan.items(o)));
		// Only the target it is handed out for may use what the fight hands out.
		have.removeIf(FightPlan::given);
		String book = book(state);
		List<Outfit> sources = new ArrayList<>(state.outfits());
		groups.forEach(g -> sources.addAll(g.candidates.keySet()));
		int room = limit - pool(state).size();
		for (int g = 0; g < groups.size() && !cancelled.getAsBoolean(); g++)
		{
			Outfit base = state.bases[g];
			List<Outfit> pool = new ArrayList<>();
			for (Outfit source : sources)
			{
				Set<Slot> held = EnumSet.noneOf(Slot.class);
				for (Slot slot : Slot.values())
				{
					if (have.contains(source.get(slot)))
					{
						held.add(slot);
					}
				}
				Optional.ofNullable(FightPlan.switchTo(base, source, held, locked)).ifPresent(pool::add);
			}
			int group = g;
			FightPlan.Search search = new FightPlan.Search(new ArrayList<>(new LinkedHashSet<>(pool)),
				o -> time(group, o), groups.get(g).maxSwitches, locked, cancelled, null);
			for (FightPlan.Option option : search.options(base))
			{
				Spell spell = option.getOutfit().getSpell();
				// Only items already taken, so the mode's limits still hold.
				if (!have.containsAll(FightPlan.items(option.getOutfit())) || count(state.worn) - count(option.getOutfit()) > room
					|| spell != null && book != null && !book.equals(spell.getSpellbook()))
				{
					continue;
				}
				for (int t = 0; t < state.used[g].length; t++)
				{
					if (option.getIn().size() <= groups.get(g).maxSwitches[t]
						&& option.getSeconds()[t] < time(g, state.used[g][t])[t] - 1e-9)
					{
						state.used[g][t] = option.getOutfit();
						book = spell != null ? spell.getSpellbook() : book;
					}
				}
			}
			// An item every target switches to is better changed into with the base: fewer clicks, the same items.
			Outfit[] used = state.used[g];
			for (Slot slot : Slot.values())
			{
				Gear common = used[0].get(slot);
				if (common != null && !common.equals(state.bases[g].get(slot))
					&& Arrays.stream(used).allMatch(u -> common.equals(u.get(slot))))
				{
					state.bases[g] = or(FightPlan.switchTo(state.bases[g], used[0], EnumSet.of(slot), locked), state.bases[g]);
				}
			}
			state.totals[g] = total(g, state.used[g]);
		}
		return state;
	}

	/** The spellbook the raid's setups cast from, or null. */
	private static String book(State state)
	{
		List<Outfit> setups = new ArrayList<>(state.outfits());
		setups.add(state.worn);
		return setups.stream().map(Outfit::getSpell).filter(Objects::nonNull).map(Spell::getSpellbook).findFirst()
			.orElse(null);
	}

	/**
	 * Picks the chosen raid can't honour (their targets would deal no damage, e.g. needing another spellbook or items
	 * not carried) are planned on Auto with a note why, when Auto damages them; otherwise they are kept.
	 */
	private State honour(State state)
	{
		String book = book(state);
		Map<Integer, Style.Type> dropped = new HashMap<>();
		for (int g = 0; g < groups.size(); g++)
		{
			FightPlanner.Prepared group = groups.get(g);
			for (int t : new ArrayList<>(group.honoured.keySet()))
			{
				if (time(g, state.used[g][t])[t] >= NEVER)
				{
					dropped.put(g * TARGETS + t, group.honoured.remove(t));
				}
			}
		}
		if (dropped.isEmpty())
		{
			return state;
		}
		forget();
		improve(state);
		dropped.forEach((at, pick) ->
		{
			int g = at / TARGETS;
			int t = at % TARGETS;
			FightPlanner.Prepared group = groups.get(g);
			if (time(g, state.used[g][t])[t] >= NEVER)
			{
				group.honoured.put(t, pick);
				return;
			}
			// Only setups of another spellbook attack with the pick: the raid's one spellbook rules it out.
			List<Spell> spells = groups.stream().flatMap(o -> o.candidates.keySet().stream())
				.filter(o -> EngineAccess.tabType(o) == pick).map(Outfit::getSpell).collect(Collectors.toList());
			String other = book == null || spells.isEmpty() || spells.stream().anyMatch(s -> s == null
				|| book.equals(s.getSpellbook())) ? null : spells.get(0).getSpellbook();
			group.notes.add(group.group.getTargets().get(t).getLabel() + ": " + (other != null ? FightPlanner.name(pick)
				+ " needs the " + other + " spellbook, but the raid casts from the " + book + " one"
				: "no " + FightPlanner.name(pick) + " setup fits the raid's carried items") + ", so it is planned on Auto.");
		});
		forget();
		for (int g = 0; g < groups.size(); g++)
		{
			state.totals[g] = total(g, state.used[g]);
		}
		return state;
	}

	/** Up to two spec weapons for the whole raid, each in the slots its items need, while one saves a second. */
	private List<List<FightPlan.Spec>> specs(State state, Set<Gear> extra)
	{
		List<List<FightPlan.Spec>> uses = new ArrayList<>();
		List<FightPlan.Plan> plans = new ArrayList<>();
		List<Map<Gear, Outfit>> held = new ArrayList<>();
		Set<Gear> weapons = new LinkedHashSet<>();
		for (int g = 0; g < groups.size(); g++)
		{
			FightPlan.Plan plan = plain(state, g);
			plans.add(plan);
			uses.add(Collections.emptyList());
			FightPlanner.Prepared group = groups.get(g);
			group.model.specsOff = false;
			Map<Gear, Outfit> mine = new LinkedHashMap<>();
			Map<Gear, Double> saved = new HashMap<>();
			for (Outfit h : cancelled.getAsBoolean() ? Collections.<Outfit>emptyList() : group.model.specs(state.bases[g]))
			{
				List<FightPlan.Spec> one = specs.get(g).allocate(plan, Collections.singletonList(h));
				if (!one.isEmpty() && !mine.containsKey(h.getWeapon()))
				{
					mine.put(h.getWeapon(), h);
					saved.put(h.getWeapon(), state.totals[g] - sum(specs.get(g).seconds(plan.getUsed(), one)));
				}
			}
			held.add(mine);
			mine.keySet().stream().sorted(Comparator.comparing(saved::get).reversed()).limit(SPECS_KEPT).forEach(weapons::add);
		}
		List<Gear> chosen = new ArrayList<>();
		double total = state.total();
		for (int round = 0; round < 2 && !cancelled.getAsBoolean(); round++)
		{
			Gear add = null;
			List<List<FightPlan.Spec>> found = null;
			double best = total - 1;
			Set<Gear> addItems = null;
			for (Gear weapon : weapons)
			{
				if (chosen.contains(weapon))
				{
					continue;
				}
				List<Gear> trying = new ArrayList<>(chosen);
				trying.add(weapon);
				Set<Gear> items = new LinkedHashSet<>();
				List<Outfit> taking = new ArrayList<>();
				for (int g = 0; g < groups.size(); g++)
				{
					for (Gear w : trying)
					{
						Outfit h = held.get(g).get(w);
						if (h != null)
						{
							items.addAll(FightPlan.changed(state.bases[g], h));
							taking.add(h);
						}
					}
				}
				items.removeAll(worn(state.worn));
				items.removeAll(pool(state));
				items.removeIf(FightPlan::given);
				Set<Gear> loaded = new HashSet<>(items);
				taking.forEach(h -> loaded.addAll(FightPlan.items(h)));
				if (slots(state, taking) + items.size() > limit || !allowed(state, loaded))
				{
					continue;
				}
				List<List<FightPlan.Spec>> plan = new ArrayList<>();
				double sum = 0;
				for (int g = 0; g < groups.size(); g++)
				{
					List<Outfit> mine = trying.stream().map(held.get(g)::get).filter(Objects::nonNull).collect(Collectors.toList());
					List<FightPlan.Spec> spec = mine.isEmpty() ? Collections.emptyList() : specs.get(g).allocate(plans.get(g), mine);
					plan.add(spec);
					sum += spec.isEmpty() ? state.totals[g] : sum(specs.get(g).seconds(plans.get(g).getUsed(), spec));
				}
				if (sum < best)
				{
					best = sum;
					add = weapon;
					found = plan;
					addItems = items;
				}
			}
			if (add == null)
			{
				break;
			}
			chosen.add(add);
			uses = found;
			total = best;
			extra.clear();
			extra.addAll(addItems);
		}
		return uses;
	}

	private FightPlanner.Result result(State state)
	{
		Set<Gear> extra = new LinkedHashSet<>();
		List<List<FightPlan.Spec>> uses = groups.get(0).request.getLimits().isKillSpecials()
			? specs(state, extra) : Collections.nCopies(groups.size(), Collections.emptyList());
		if (cancelled.getAsBoolean())
		{
			return null;
		}
		List<FightPlanner.Result> results = new ArrayList<>();
		Set<String> notes = new LinkedHashSet<>();
		List<Outfit> taking = new ArrayList<>();
		for (int g = 0; g < groups.size(); g++)
		{
			FightPlanner.Prepared group = groups.get(g);
			FightPlan.Plan plain = plain(state, g);
			double[] seconds = specs.get(g).seconds(plain.getUsed(), uses.get(g));
			for (int t = 0; t < seconds.length; t++)
			{
				seconds[t] = seconds[t] < NEVER ? seconds[t] : Double.POSITIVE_INFINITY;
			}
			uses.get(g).forEach(spec -> taking.add(spec.getHeld()));
			FightPlan.Plan plan = new FightPlan.Plan(state.bases[g], Collections.emptyList(), 0, plain.getUsed(), seconds,
				uses.get(g), specs.get(g).energy(plain));
			results.add(group.result(Arrays.stream(seconds).allMatch(Double::isInfinite) ? null : plan));
			group.notes.forEach(note -> notes.add(group.group.getLabel() + ": " + note));
		}
		List<Gear> carried = new ArrayList<>(pool(state));
		carried.addAll(extra);
		return new FightPlanner.Result(groups.get(0).request.getFight(), null, state.worn, carried,
			slots(state, taking) + extra.size(), limit, Collections.emptyList(), Collections.emptyList(), 0,
			new ArrayList<>(notes), results);
	}

	/** The group's setups as a plan without specials. */
	private FightPlan.Plan plain(State state, int g)
	{
		List<Outfit> used = Arrays.asList(state.used[g]);
		return new FightPlan.Plan(state.bases[g], Collections.emptyList(), 0, used,
			specs.get(g).seconds(used, Collections.emptyList()), Collections.emptyList(), 100);
	}

	/** Each target's seconds in a setup worn throughout, from FightPlan's phase times. */
	private double[] time(int g, Outfit outfit)
	{
		return times.get(g).computeIfAbsent(outfit, o -> specs.get(g).seconds(Collections.nCopies(groups.get(g).n, o),
			Collections.emptyList()));
	}

	private double total(int g, Outfit[] used)
	{
		double total = 0;
		for (int t = 0; t < used.length; t++)
		{
			total += time(g, used[t])[t];
		}
		return total;
	}

	private static double sum(double[] seconds)
	{
		return Arrays.stream(seconds).sum();
	}

	/** Carried items: every item the raid's setups wear that the going-in setup doesn't, but what the fight hands out. */
	private static Set<Gear> pool(State state)
	{
		Set<Gear> pool = new LinkedHashSet<>();
		state.outfits().forEach(o -> pool.addAll(worn(o)));
		pool.removeAll(worn(state.worn));
		pool.removeIf(FightPlan::given);
		return pool;
	}

	/**
	 * Inventory slots: the carried items, and room for what is taken off when a setup (or one of these extra ones)
	 * wears fewer items than the going-in setup.
	 */
	private static int slots(State state, List<Outfit> extra)
	{
		int room = 0;
		List<Outfit> all = state.outfits();
		if (extra != null)
		{
			all.addAll(extra);
		}
		for (Outfit o : all)
		{
			room = Math.max(room, count(state.worn) - count(o));
		}
		return pool(state).size() + room;
	}

	/** Whether the going-in and carried items, loaded ammunition and these extra items may be taken together. */
	private boolean allowed(State state, Set<Gear> extra)
	{
		Set<Gear> all = new LinkedHashSet<>(extra);
		state.outfits().forEach(o -> all.addAll(FightPlan.items(o)));
		all.addAll(FightPlan.items(state.worn));
		return groups.get(0).allowed.test(all);
	}

	private static List<Gear> worn(Outfit outfit)
	{
		return FightPlan.changed(new Outfit(), outfit);
	}

	/** Items worn but those the fight hands out, so the item one takes the place of needs a slot. */
	private static int count(Outfit outfit)
	{
		return (int) worn(outfit).stream().filter(item -> !FightPlan.given(item)).count();
	}

	/** Slots where to wears an item from doesn't. */
	private static Set<Slot> differing(Outfit from, Outfit to)
	{
		Set<Slot> slots = EnumSet.noneOf(Slot.class);
		for (Slot slot : Slot.values())
		{
			if (to.get(slot) != null && !to.get(slot).equals(from.get(slot)))
			{
				slots.add(slot);
			}
		}
		return slots;
	}

	private static Slot slotOf(Outfit outfit, Gear item)
	{
		for (Slot slot : Slot.values())
		{
			if (item.equals(outfit.get(slot)))
			{
				return slot;
			}
		}
		return null;
	}

	private static Outfit or(Outfit outfit, Outfit fallback)
	{
		return outfit != null ? outfit : fallback;
	}
}

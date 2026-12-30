package com.bestgearsetupfights.plan;

import static com.bestgearsetupfights.plan.FightPlan.*;

import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.FightPlanner.*;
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
final class RaidPlanner {
	/** Group bases tried as the going-in setup: those sharing the most items with the other bases. */
	private static final int WORN_TRIED = 6;
	/** Spec weapons kept per group, the most seconds saved alone first, so the raid-wide choice stays quick. */
	private static final int SPECS_KEPT = 4;
	/** At or above this, a target's seconds are FightPlan's placeholder for "nothing damages it". */
	private static final double NEVER = 1e8;
	/** More than any group's targets: a group and target index as one number. */
	private static final int TARGETS = 1000;

	private final List<Prepared> groups;
	private final List<Specs> specs = new ArrayList<>();
	private final Set<Slot> locked;
	private final int limit;
	private final BooleanSupplier cancelled;

	private RaidPlanner(List<Prepared> groups, Request request, BooleanSupplier cancelled){
		this.groups = groups;
		this.cancelled = cancelled;
		locked = request.getLimits().getLocks().keySet();
		limit = request.getSwitchSlots();
		forget();
	}

	/** Each group's times scored afresh, as after its picks change: the phase times keep the damage they found. */
	private void forget(){
		boolean full = groups.get(0).request.getLimits().getSpecEnergy() == SpecEnergy.FULL_BAR;
		specs.clear();
		groups.forEach(g -> specs.add(new Specs(g.work, g.bar, g.cap, g.model, full, g.maxSwitches)));
	}

	/** The going-in setup, each group's base and each target's setup. */
	private static final class State {
		final Outfit worn;
		final Outfit[] bases;
		final Outfit[][] used;
		final double[] totals;

		State(Outfit worn, int groups){
			this.worn = worn;
			bases = new Outfit[groups];
			used = new Outfit[groups][];
			totals = new double[groups];
		}

		/** The state with another going-in setup: the same setups, the same items. */
		State(State from, Outfit worn){
			this.worn = worn;
			bases = from.bases.clone();
			used = from.used.clone();
			totals = from.totals.clone();
		}

		double total(){
			return Arrays.stream(totals).sum();
		}

		/** Every setup the raid uses. */
		List<Outfit> outfits(){
			List<Outfit> all = new ArrayList<>(Arrays.asList(bases));
			Arrays.stream(used).forEach(u -> all.addAll(Arrays.asList(u)));
			return all;
		}
	}

	static Result plan(Request request, BooleanSupplier cancelled){
		List<Prepared> prepared = new ArrayList<>();
		for(int g = 0; g < request.getFight().getGroups().size(); g++){
			if(!request.getChoices().getExcluded().contains(g)){
				Prepared group = new Prepared(request, g, cancelled);
				group.model.specsOff = true;
				prepared.add(group);
			}
		}
		if(prepared.isEmpty()){
			return new Result(request.getFight(), null, null, List.of(), 0, request.getSwitchSlots(),
				List.of(), List.of(), 0, List.of("Every group is left out."),
				List.of());
		}
		return new RaidPlanner(prepared, request, cancelled).plan();
	}

	private Result plan(){
		// Each group alone with the whole raid's slots, within its Max switches and within at most two (fewer items to
		// share, often faster once the raid's slots are shared), then again within each spellbook another group needs;
		// the fastest raid of them all. Switches within the Max switches are added from the carried items later. Only the
		// first, within the player's own limits, may drop a style pick that can't fit; the others are tries.
		List<List<Plan>> options = new ArrayList<>();
		for(int most : new int[]{Integer.MAX_VALUE, 2}){
			List<Plan> alone = new ArrayList<>();
			Set<String> books = new TreeSet<>();
			for(Prepared g : groups){
				Plan plan = g.plan(limit, new ArrayList<>(g.candidates.keySet()), most,
					most != Integer.MAX_VALUE, cancelled);
				if(cancelled.getAsBoolean()){
					return null;
				}
				alone.add(plan);
				books.addAll(books(plan));
			}
			if(books.size() <= 1){
				options.add(alone);
			}
			for(String book : books.size() > 1 ? books : Set.<String>of()){
				List<Plan> within = new ArrayList<>();
				for(int g = 0; g < groups.size(); g++){
					Plan plan = alone.get(g);
					if(!books(plan).isEmpty() && !books(plan).equals(Set.of(book))){
						List<Outfit> pool = groups.get(g).candidates.keySet().stream().filter(o -> o.getSpell() == null
							|| book.equals(o.getSpell().getSpellbook())).collect(Collectors.toList());
						plan = groups.get(g).plan(limit, pool, most, true, cancelled);
					}
					if(cancelled.getAsBoolean()){
						return null;
					}
					within.add(plan);
				}
				options.add(within);
			}
		}
		State best = null;
		for(List<Plan> plans : options){
			for(Outfit worn : goingIn(plans)){
				State state = improve(fit(start(worn, plans)));
				if(cancelled.getAsBoolean()){
					return null;
				}
				if(best == null || state.total() < best.total() - 1e-9
					|| state.total() < best.total() + 1e-9 && slots(state) < slots(best)){
					best = state;
				}
			}
		}
		best = dressed(honour(best));
		if(groups.get(0).n > 1 && groups.get(0).model.freeze(1)){
			freeze(best);
			// Discard the accuracy ranking before allocating specials or calculating combat time.
			groups.get(0).model.specsOff = false;
			forget();
			best.totals[0] = total(0, best.used[0]);
		}
		return cancelled.getAsBoolean() ? null : result(best);
	}

	/** A freezer swaps from the actual Maiden outfit. Try all subsets of the damage and accuracy kits. */
	private void freeze(State state){
		Prepared maiden = groups.get(0);
		Outfit base = state.used[0][0];
		state.bases[0] = base;
		Outfit best = base;
		double fastest = time(0, base)[1];
		List<Outfit> kits = new ArrayList<>(maiden.candidates.keySet());
		kits.add(state.used[0][1]);
		for(Outfit kit : kits){
			if(!Maiden.cast(kit)) continue;
			List<Slot> slots = new ArrayList<>(differing(base, kit));
			for(int mask = 0; mask < 1 << slots.size() && !cancelled.getAsBoolean(); mask++){
				if(Integer.bitCount(mask) > maiden.maxSwitches[1]) continue;
				Set<Slot> take = EnumSet.noneOf(Slot.class);
				for(int i = 0; i < slots.size(); i++)
					if((mask & 1 << i) != 0) take.add(slots.get(i));
				Outfit o = switchTo(base, kit, take, locked);
				if(o == null) continue;
				if(o.getWeapon() != kit.getWeapon() && !maiden.request.getLimits().isPreventManualCast()){
					o.setStyle(Style.MANUAL_CAST);
					o.setSpell(kit.getSpell());
				}
				double seconds = time(0, o)[1];
				if(seconds >= fastest) continue;
				state.used[0][1] = o;
				if(slots(state) <= limit && allowed(state)){
					fastest = seconds;
					best = o;
				}
			}
		}
		state.used[0][1] = best;
	}

	/**
	 * The same raid going in dressed for the first target met: its setup worn where that takes no more slots. Else
	 * each of its other items is worn while the raid's switch slots and the mode allow, and its weapon, shield and
	 * ammunition only where they take no more slots, as an offhand worn going in isn't carried. What was worn in
	 * their place is carried instead.
	 */
	private State dressed(State state){
		List<Integer> order = new ArrayList<>(groups.get(0).request.getOrder());
		groups.forEach(g -> order.add(g.index));
		int first = 0;
		for(int g = 1; g < groups.size(); g++){
			first = order.indexOf(groups.get(g).index) < order.indexOf(groups.get(first).index) ? g : first;
		}
		Outfit setup = state.used[first].length > 0 ? state.used[first][0] : state.bases[first];
		if(!locked.contains(Slot.AMMO)) setup = armed(setup, state.outfits());
		State whole = new State(state, setup.copy());
		if(slots(whole) <= slots(state)){
			return whole;
		}
		List<Set<Slot>> parts = new ArrayList<>();
		parts.add(HELD);
		Arrays.stream(Slot.values()).filter(slot -> !HELD.contains(slot)).forEach(slot -> parts.add(EnumSet.of(slot)));
		for(Set<Slot> part : parts){
			Outfit worn = switchTo(state.worn, setup, part, locked);
			State next = worn == null ? null : new State(state, worn);
			if(next != null && (part == HELD ? slots(next) <= slots(state)
				: slots(next) <= limit && allowed(next))){
				state = next;
			}
		}
		return state;
	}

	/** The spellbooks a plan casts from. */
	private static Set<String> books(Plan plan){
		Set<String> books = new TreeSet<>();
		if(plan != null){
			plan.outfits().stream().map(Outfit::getSpell).filter(Objects::nonNull).forEach(s -> books.add(s.getSpellbook()));
			Optional.ofNullable(plan.getWorn().getSpell()).ifPresent(s -> books.add(s.getSpellbook()));
		}
		return books;
	}

	/** The going-in setups tried: group bases, those sharing the most items with the other bases first. */
	private static List<Outfit> goingIn(List<Plan> plans){
		List<Outfit> bases = plans.stream().filter(Objects::nonNull).map(Plan::getWorn)
			.filter(o -> worn(o).stream().noneMatch(FightPlan::given)).distinct().collect(Collectors.toList());
		Map<Outfit, Integer> shared = new HashMap<>();
		for(Outfit base : bases){
			Set<Gear> items = new HashSet<>(worn(base));
			shared.put(base, plans.stream().filter(Objects::nonNull)
				.mapToInt(p -> (int) worn(p.getWorn()).stream().filter(items::contains).count()).sum());
		}
		bases.sort(Comparator.comparing(shared::get).reversed());
		if(bases.isEmpty()){
			bases.add(new Outfit());
		}
		return bases.subList(0, Math.min(WORN_TRIED, bases.size()));
	}

	/** Each group's plan put onto the going-in setup: its base keeps the going-in items in locked slots. */
	private State start(Outfit worn, List<Plan> plans){
		if(!locked.contains(Slot.AMMO) && worn.get(Slot.AMMO) == null){
			for(Plan p : plans){
				if(p == null) continue;
				Outfit ready = armed(worn, p.getUsed());
				if(ready != worn && groups.get(0).allowed.test(items(ready))){
					worn = ready;
					break;
				}
			}
		}
		State state = new State(worn, groups.size());
		for(int g = 0; g < groups.size(); g++){
			Plan plan = plans.get(g);
			Outfit base = plan == null ? worn : or(switchTo(worn, plan.getWorn(), null, locked), worn);
			state.bases[g] = base;
			state.used[g] = new Outfit[groups.get(g).n];
			for(int t = 0; t < state.used[g].length; t++){
				Outfit to = plan == null ? base : plan.getUsed().get(t);
				state.used[g][t] = or(switchTo(base, to, differing(plan == null ? base : plan.getWorn(), to), locked), base);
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
	private State fit(State state){
		State full = state;
		List<Gear> dropped = new ArrayList<>();
		for(int drops = pool(state).size(); drops >= 0 && !cancelled.getAsBoolean()
			&& (slots(state) > limit || !allowed(state)); drops--){
			boolean over = slots(state) > limit;
			State next = null;
			State any = null;
			Gear drop = null;
			Gear anyDrop = null;
			double score = Double.POSITIVE_INFINITY;
			double least = Double.POSITIVE_INFINITY;
			for(Gear item : pool(state)){
				State without = without(state, item);
				int freed = slots(state) - slots(without);
				double lost = without.total() - state.total();
				if((freed > 0 || !over) && lost / Math.max(1, freed) < score){
					score = lost / Math.max(1, freed);
					next = without;
					drop = item;
				}
				if(lost < least && pool(without).size() < pool(state).size()){
					least = lost;
					any = without;
					anyDrop = item;
				}
			}
			if(next == null){
				next = any;
				drop = anyDrop;
			}
			if(next == null){
				break;
			}
			dropped.add(drop);
			state = next;
		}
		return slots(state) > limit || !allowed(state)
			? start(state.worn, Collections.nCopies(groups.size(), null)) : refill(full, dropped, state);
	}

	/**
	 * A drop can free more slots than were over, when the setup that needed room to take an item off goes with it, so
	 * the dropped items are carried again, the most seconds saved first, while the slots and the mode allow.
	 */
	private State refill(State full, List<Gear> dropped, State state){
		while(slots(state) < limit && !cancelled.getAsBoolean()){
			State best = state;
			Gear back = null;
			for(Gear item : dropped){
				State next = full;
				for(Gear other : dropped){
					next = other == item ? next : without(next, other);
				}
				if(next.total() < best.total() - 1e-9 && slots(next) <= limit && allowed(next)){
					best = next;
					back = item;
				}
			}
			if(back == null){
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
	private State without(State state, Gear item){
		State next = new State(state, state.worn);
		List<Outfit> outfits = state.outfits();
		outfits.add(0, state.worn);
		for(int g = 0; g < groups.size(); g++){
			Outfit base = state.bases[g];
			Slot at = slotOf(base, item);
			boolean affected = at != null || Arrays.stream(state.used[g]).anyMatch(u -> slotOf(u, item) != null);
			if(!affected){
				continue;
			}
			List<Outfit> bases = new ArrayList<>();
			if(at == null){
				bases.add(base);
			} else {
				Set<List<Gear>> seen = new HashSet<>();
				Set<Slot> slots = paired(at) ? HELD
					: at == Slot.WEAPON && base.get(Slot.SHIELD) == null ? EnumSet.of(at, Slot.SHIELD) : EnumSet.of(at);
				for(Outfit from : outfits){
					List<Gear> there = new ArrayList<>();
					slots.forEach(slot -> there.add(from.get(slot)));
					Outfit to = !there.contains(item) && seen.add(there) ? switchTo(base, from, slots, locked) : null;
					if(to != null){
						// The going-in setup's slots may be empty.
						slots.stream().filter(slot -> !locked.contains(slot)).forEach(slot -> to.set(slot, from.get(slot)));
						bases.add(to);
					}
				}
			}
			for(Outfit candidate : bases){
				Outfit[] used = new Outfit[state.used[g].length];
				for(int t = 0; t < used.length; t++){
					Outfit u = state.used[g][t];
					Set<Slot> switched = differing(base, u);
					Slot in = slotOf(u, item);
					if(in != null && paired(in)){
						switched.removeAll(HELD);
					}
					switched.removeIf(slot -> item.equals(u.get(slot)));
					used[t] = or(switchTo(candidate, u, switched, locked), candidate);
				}
				double total = total(g, used);
				if(next.bases[g] == base || total < next.totals[g]){
					next.bases[g] = candidate;
					next.used[g] = used;
					next.totals[g] = total;
				}
			}
		}
		return next;
	}

	/** A weapon or its ammunition: dropping either replaces both, with the shield. */
	private static boolean paired(Slot slot){
		return slot == Slot.WEAPON || slot == Slot.AMMO;
	}

	/**
	 * Each target's fastest switch from its base made only of items worn going in or carried, within its Max switches,
	 * the free slots and the raid's spellbook: any group's candidates and setups, as far as those items allow.
	 */
	private State improve(State state){
		// Every item worn going in or carried, with the ammunition loaded in them: a switch may use only these.
		Set<Gear> have = new HashSet<>(items(state.worn));
		state.outfits().forEach(o -> have.addAll(items(o)));
		// Only the target it is handed out for may use what the fight hands out.
		have.removeIf(FightPlan::given);
		String book = book(state);
		List<Outfit> sources = new ArrayList<>(state.outfits());
		Gear stored = pocket(state.worn, sources);
		groups.forEach(g -> sources.addAll(g.candidates.keySet()));
		int room = limit - pool(state).size();
		for(int g = 0; g < groups.size() && !cancelled.getAsBoolean(); g++){
			Outfit base = state.bases[g];
			List<Outfit> pool = new ArrayList<>();
			for(Outfit source : sources){
				Set<Slot> held = EnumSet.noneOf(Slot.class);
				for(Slot slot : Slot.values()){
					if(have.contains(source.get(slot))){
						held.add(slot);
					}
				}
				Optional.ofNullable(switchTo(base, source, held, locked)).ifPresent(pool::add);
			}
			int group = g;
			Search search = new Search(new ArrayList<>(new LinkedHashSet<>(pool)),
				o -> time(group, o), groups.get(g).maxSwitches, locked, cancelled, null);
			for(Option option : search.options(base)){
				Outfit o = option.getOutfit();
				Spell spell = o.getSpell();
				// A stack already in the quiver cannot become an extra carried switch.
				if(stored != null && stored.equals(o.get(Slot.AMMO)) && Weapons.firesAmmoSlot(o.getWeapon())
					&& pouch(state.worn, o) == null) continue;
				if(stored != null && stored.equals(pouch(state.worn, o))) option.getIn().remove(stored);
				// Only items already taken, so the mode's limits still hold.
				if(!have.containsAll(items(o)) || count(state.worn) - count(o) > room
					|| spell != null && book != null && !book.equals(spell.getSpellbook())){
					continue;
				}
				for(int t = 0; t < state.used[g].length; t++){
					if(option.getIn().size() <= groups.get(g).maxSwitches[t]
						&& option.getSeconds()[t] < time(g, state.used[g][t])[t] - 1e-9){
						state.used[g][t] = o;
						book = spell != null ? spell.getSpellbook() : book;
					}
				}
			}
			// An item every target switches to is better changed into with the base: fewer clicks, the same items.
			Outfit[] used = state.used[g];
			for(Slot slot : Slot.values()){
				Gear common = used[0].get(slot);
				if(common != null && !common.equals(state.bases[g].get(slot))
					&& Arrays.stream(used).allMatch(u -> common.equals(u.get(slot)))){
					state.bases[g] = or(switchTo(state.bases[g], used[0], EnumSet.of(slot), locked), state.bases[g]);
				}
			}
			state.totals[g] = total(g, state.used[g]);
		}
		return state;
	}

	/** The spellbook the raid's setups cast from, or null. */
	private static String book(State state){
		List<Outfit> setups = new ArrayList<>(state.outfits());
		setups.add(state.worn);
		return setups.stream().map(Outfit::getSpell).filter(Objects::nonNull).map(Spell::getSpellbook).findFirst()
			.orElse(null);
	}

	/**
	 * Picks the chosen raid can't honour (their targets would deal no damage, e.g. needing another spellbook or items
	 * not carried) are planned on Auto with a note why, when Auto damages them; otherwise they are kept.
	 */
	private State honour(State state){
		String book = book(state);
		Map<Integer, Style.Type> dropped = new HashMap<>();
		for(int g = 0; g < groups.size(); g++){
			Prepared group = groups.get(g);
			for(int t : new ArrayList<>(group.honoured.keySet())){
				if(time(g, state.used[g][t])[t] >= NEVER){
					dropped.put(g * TARGETS + t, group.honoured.remove(t));
				}
			}
		}
		if(dropped.isEmpty()){
			return state;
		}
		forget();
		improve(state);
		dropped.forEach((at, pick) -> {
			int g = at / TARGETS;
			int t = at % TARGETS;
			Prepared group = groups.get(g);
			if(time(g, state.used[g][t])[t] >= NEVER){
				group.honoured.put(t, pick);
				return;
			}
			// Only setups of another spellbook attack with the pick: the raid's one spellbook rules it out.
			List<Spell> spells = groups.stream().flatMap(o -> o.candidates.keySet().stream())
				.filter(o -> EngineAccess.tabType(o) == pick).map(Outfit::getSpell).collect(Collectors.toList());
			String other = book == null || spells.isEmpty() || spells.stream().anyMatch(s -> s == null
				|| book.equals(s.getSpellbook())) ? null : spells.get(0).getSpellbook();
			group.notes.add(group.targets.get(t).getLabel() + ": " + (other != null ? group.pickName(t, pick)
				+ " needs the " + other + " spellbook, but the raid casts from the " + book + " one"
				: "no " + group.pickName(t, pick) + " setup fits the raid's carried items") + ", so it is planned on Auto.");
		});
		forget();
		for(int g = 0; g < groups.size(); g++){
			state.totals[g] = total(g, state.used[g]);
		}
		return state;
	}

	/** Up to two spec weapons for the whole raid, each in the slots its items need, while one saves a second. */
	private List<List<Spec>> specs(State state, Set<Gear> extra){
		List<List<Spec>> uses = new ArrayList<>();
		List<Plan> plans = new ArrayList<>();
		List<Map<Gear, Outfit>> held = new ArrayList<>();
		Set<Gear> weapons = new LinkedHashSet<>();
		for(int g = 0; g < groups.size(); g++){
			Plan plan = plain(state, g);
			plans.add(plan);
			uses.add(List.of());
			Prepared group = groups.get(g);
			group.model.specsOff = false;
			Map<Gear, Outfit> mine = new LinkedHashMap<>();
			Map<Gear, Double> saved = new HashMap<>();
			for(Outfit h : cancelled.getAsBoolean() ? Collections.<Outfit>emptyList() : group.model.specs(state.bases[g])){
				List<Spec> one = specs.get(g).allocate(plan, List.of(h));
				if(!one.isEmpty() && !mine.containsKey(h.getWeapon())){
					mine.put(h.getWeapon(), h);
					saved.put(h.getWeapon(), state.totals[g] - Arrays.stream(specs.get(g).seconds(plan.getUsed(), one)).sum());
				}
			}
			held.add(mine);
			mine.keySet().stream().sorted(Comparator.comparing(saved::get).reversed()).limit(SPECS_KEPT).forEach(weapons::add);
		}
		List<Gear> chosen = new ArrayList<>();
		double total = state.total();
		for(int round = 0; round < 2 && !cancelled.getAsBoolean(); round++){
			Gear add = null;
			List<List<Spec>> found = null;
			double best = total - 1;
			Set<Gear> addItems = null;
			for(Gear weapon : weapons){
				if(chosen.contains(weapon)){
					continue;
				}
				List<Gear> trying = new ArrayList<>(chosen);
				trying.add(weapon);
				Set<Gear> items = new LinkedHashSet<>();
				List<Outfit> taking = new ArrayList<>();
				for(int g = 0; g < groups.size(); g++){
					for(Gear w : trying){
						Outfit h = held.get(g).get(w);
						if(h != null){
							items.addAll(changed(state.bases[g], h));
							taking.add(h);
						}
					}
				}
				items.removeAll(worn(state.worn));
				items.removeAll(pool(state));
				items.remove(pocket(state.worn, state.outfits()));
				items.removeIf(FightPlan::given);
				Set<Gear> loaded = new HashSet<>(items);
				taking.forEach(h -> loaded.addAll(items(h)));
				if(slots(state, taking.toArray(new Outfit[0])) + items.size() > limit || !allowed(state, loaded.toArray(new Gear[0]))){
					continue;
				}
				List<List<Spec>> plan = new ArrayList<>();
				double sum = 0;
				for(int g = 0; g < groups.size(); g++){
					List<Outfit> mine = trying.stream().map(held.get(g)::get).filter(Objects::nonNull).collect(Collectors.toList());
					List<Spec> spec = mine.isEmpty() ? List.of() : specs.get(g).allocate(plans.get(g), mine);
					plan.add(spec);
					sum += spec.isEmpty() ? state.totals[g] : Arrays.stream(specs.get(g).seconds(plans.get(g).getUsed(), spec)).sum();
				}
				if(sum < best){
					best = sum;
					add = weapon;
					found = plan;
					addItems = items;
				}
			}
			if(add == null){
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

	private Result result(State state){
		Set<Gear> extra = new LinkedHashSet<>();
		List<List<Spec>> uses = groups.get(0).request.getLimits().isKillSpecials()
			? specs(state, extra) : Collections.nCopies(groups.size(), List.of());
		if(cancelled.getAsBoolean()){
			return null;
		}
		List<Result> results = new ArrayList<>();
		Set<String> notes = new LinkedHashSet<>();
		List<Outfit> taking = new ArrayList<>();
		for(int g = 0; g < groups.size(); g++){
			Prepared group = groups.get(g);
			Plan plain = plain(state, g);
			double[] seconds = specs.get(g).seconds(plain.getUsed(), uses.get(g));
			for(int t = 0; t < seconds.length; t++){
				seconds[t] = seconds[t] < NEVER ? seconds[t] : Double.POSITIVE_INFINITY;
			}
			uses.get(g).forEach(spec -> taking.add(spec.getHeld()));
			Plan plan = new Plan(state.bases[g], List.of(), 0, plain.getUsed(), seconds,
				uses.get(g), specs.get(g).energy(plain));
			results.add(group.result(Arrays.stream(seconds).allMatch(Double::isInfinite) ? null : plan));
			group.notes.forEach(note -> notes.add(group.group.getLabel() + ": " + note));
		}
		List<Gear> carried = new ArrayList<>(pool(state));
		carried.addAll(extra);
		return new Result(groups.get(0).request.getFight(), null, state.worn, carried,
			slots(state, taking.toArray(new Outfit[0])) + extra.size(), limit, List.of(), List.of(), 0,
			new ArrayList<>(notes), results);
	}

	/** The group's setups as a plan without specials. */
	private Plan plain(State state, int g){
		List<Outfit> used = Arrays.asList(state.used[g]);
		return new Plan(state.bases[g], List.of(), 0, used,
			specs.get(g).seconds(used, List.of()), List.of(), 100);
	}

	/** Each target's seconds in a setup worn throughout, from FightPlan's phase times. */
	private double[] time(int g, Outfit outfit){
		return specs.get(g).alone(outfit);
	}

	private double total(int g, Outfit[] used){
		double total = 0;
		for(int t = 0; t < used.length; t++){
			total += time(g, used[t])[t];
		}
		return total;
	}

	/** Carried items: every item the raid's setups wear that the going-in setup doesn't, but what the fight hands out. */
	private static Set<Gear> pool(State state){
		Set<Gear> pool = new LinkedHashSet<>();
		List<Outfit> outfits = state.outfits();
		outfits.forEach(o -> pool.addAll(worn(o)));
		pool.removeAll(worn(state.worn));
		pool.remove(pocket(state.worn, outfits));
		pool.removeIf(FightPlan::given);
		return pool;
	}

	/**
	 * Inventory slots: the carried items, and room for what is taken off when a setup (or one of these extra ones)
	 * wears fewer items than the going-in setup.
	 */
	private static int slots(State state, Outfit... extra){
		int room = 0;
		List<Outfit> all = state.outfits();
		all.addAll(Arrays.asList(extra));
		for(Outfit o : all){
			room = Math.max(room, count(state.worn) - count(o));
		}
		return pool(state).size() + room;
	}

	/** Whether the going-in and carried items, loaded ammunition and these extra items may be taken together. */
	private boolean allowed(State state, Gear... extra){
		Set<Gear> all = new LinkedHashSet<>(Arrays.asList(extra));
		state.outfits().forEach(o -> all.addAll(items(o)));
		all.addAll(items(state.worn));
		return groups.get(0).allowed.test(all);
	}

	private static List<Gear> worn(Outfit outfit){
		return changed(new Outfit(), outfit);
	}

	/** Items worn but those the fight hands out, so the item one takes the place of needs a slot. */
	private static int count(Outfit outfit){
		return (int) worn(outfit).stream().filter(item -> !given(item)).count();
	}

	/** Slots where to wears an item from doesn't. */
	static Set<Slot> differing(Outfit from, Outfit to){
		Set<Slot> slots = EnumSet.noneOf(Slot.class);
		for(Slot slot : Slot.values()){
			if(to.get(slot) != null && !to.get(slot).equals(from.get(slot))){
				slots.add(slot);
			}
		}
		return slots;
	}

	private static Slot slotOf(Outfit outfit, Gear item){
		for(Slot slot : Slot.values()){
			if(item.equals(outfit.get(slot))){
				return slot;
			}
		}
		return null;
	}

	private static Outfit or(Outfit outfit, Outfit fallback){
		return outfit != null ? outfit : fallback;
	}
}

package com.bestgearsetupfights.calc;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.BoostAccess;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.*;
import lombok.Getter;
import net.runelite.api.gameval.ItemID;

/**
 * Not mirrored: this plugin's own window onto the engine for one fight target, made public here because the
 * mirrored classes keep these calls package-private (or private, re-done here in a few lines) and are never edited.
 * A kept search's engine is planned with on the search thread while a shown result reads it on the Swing thread, so
 * what the Swing thread reads is worked out when it is made ({@link #locks()}) or kept apart ({@link #cost}).
 */
public final class EngineAccess
{
	@Getter
	private final Game data;
	private final Limits limits;
	private final Optimizer optimizer;
	/** The fight at the search's distance, as the optimizer scores it, and with a special attack thrown. */
	private final Context ctx;
	private final Context specCtx;
	@Getter
	private final Monster monster;
	/** Makes an optimizer of this target for other limits, and the one made for each result tab's what-if swaps. */
	private final Function<Limits, Optimizer> maker;
	private final Map<Style.Type, Optimizer> recalculators = new EnumMap<>(Style.Type.class);
	private final boolean slayerEquipment;
	private final boolean recovery;
	private final List<LockStatus> lockStatus;
	/** The Swing thread's own, for {@link #cost}: the optimizers' caches are the search thread's. */
	private final Access shown;
	/** The prices costs are read at, made newer when a kept search is planned again; null for a fixed optimizer. */
	private final AtomicReference<Map<Integer, Long>> prices;
	/** Per combat class, each usable spec weapon's strongest way to attack with its special on this target. */
	private final Map<Combat, Map<Gear, Optimizer.Option>> specOptions = new EnumMap<>(Combat.class);

	/** For the target the optimizer was made with, from the same data, context and limits. */
	public EngineAccess(Game data, Context ctx, Limits limits, Optimizer optimizer)
	{
		this(data, ctx, limits, optimizer, null, optimizer.getAccess(), null);
	}

	private EngineAccess(Game data, Context ctx, Limits limits, Optimizer optimizer, Function<Limits, Optimizer> maker,
		Access shown, AtomicReference<Map<Integer, Long>> prices)
	{
		this.data = data;
		this.limits = limits;
		this.optimizer = optimizer;
		this.maker = maker;
		this.shown = shown;
		this.prices = prices;
		this.ctx = ctx.withFightOptions(ctx.getAoeTargets(), limits.getTargetDistance());
		specCtx = this.ctx.withModifiers(this.ctx.getModifiers().toBuilder().specialAttack(true).build());
		monster = ctx.getMonster();
		slayerEquipment = SlayerEquipment.applies(monster, limits);
		// Settled here, on the thread that makes it, so nothing is filled in later while two threads read it.
		optimizer.isFireProtectionRequired();
		Lock lock = limits.getLocks().get(Slot.CAPE);
		recovery = limits.isRequireAtlatlAmmoRecovery() && data.getItems(Slot.CAPE).stream().anyMatch(cape ->
			Weapons.isAmmoRecoveryCape(cape) && optimizer.getAccess().usable(cape) && (lock == null
				|| lock.getKind() == Lock.Kind.FILL || lock.getKind() == Lock.Kind.ITEM && lock.getItemId() == cape.getId()));
		lockStatus = LockStatus.check(data, optimizer, limits.getLocks());
	}

	/**
	 * For the target of the optimizers this makes, from the same data and context, for an account holding what
	 * {@code had} and {@code held} say, at these prices.
	 */
	public static EngineAccess of(Game data, Context ctx, Limits limits, IntPredicate had, IntToLongFunction held,
		Map<Integer, Long> prices)
	{
		AtomicReference<Map<Integer, Long>> priced = new AtomicReference<>(prices);
		ToLongFunction<Gear> ge = item -> priced.get().getOrDefault(item.getId(), ItemCosts.UNKNOWN);
		ToLongFunction<Gear> price = item -> Account.price(item, limits.getShopStock(), priced.get());
		Function<Limits, Optimizer> maker = l ->
		{
			Optimizer optimizer = new Optimizer(data, ctx, l, had, held, price);
			optimizer.getAccess().setRiskPriceFn(ge);
			return optimizer;
		};
		Access shown = new Access(data, limits, ctx.getLevels(), ctx.getMonster(), had, held, price);
		shown.setRiskPriceFn(ge);
		return new EngineAccess(data, ctx, limits, maker.apply(limits), maker, shown, priced);
	}

	/** An optimizer of this target for other limits. */
	public Optimizer optimizer(Limits other)
	{
		return maker.apply(other);
	}

	/** Costs from now on read these prices, which no search unpriced by them reads. */
	public void prices(Map<Integer, Long> now)
	{
		if (prices != null)
		{
			prices.set(now);
		}
	}

	public int getTargetHitpoints()
	{
		return ctx.getTargetHitpoints();
	}

	/**
	 * The boosts each class's setups assume, as a result shows them: each skill's strongest allowed potion, a combat
	 * potion in place of the attack and strength potions it matches.
	 */
	public Map<Combat, List<Potion>> potions(Predicate<Potion> boosts)
	{
		String[] skills = {"attack", "strength", "ranged", "magic"};
		Combat[] classes = {Combat.MELEE, Combat.MELEE, Combat.RANGED, Combat.MAGIC};
		Levels levels = ctx.getLevels();
		int[] base = {levels.getAttack(), levels.getStrength(), levels.getRanged(), levels.getMagic()};
		Potion[] picks = new Potion[base.length];
		for (int i = 0; i < base.length; i++)
		{
			picks[i] = PotionChoice.resolve(data, skills[i], base[i], boosts, monster);
		}
		Integer combo = picks[0] == null || picks[1] == null ? null : BoostAccess.combined(picks[0].getId(), picks[1].getId());
		if (combo != null)
		{
			Potion attack = data.getPotions(skills[0]).stream().filter(p -> p.getId() == combo).findFirst().orElse(null);
			Potion strength = data.getPotions(skills[1]).stream().filter(p -> p.getId() == combo).findFirst().orElse(null);
			if (attack != null && strength != null && boosts.test(attack) && boosts.test(strength)
				&& attack.boost(base[0]) >= picks[0].boost(base[0]) && strength.boost(base[1]) >= picks[1].boost(base[1]))
			{
				picks[0] = attack;
				picks[1] = strength;
			}
		}
		Map<Combat, List<Potion>> out = new EnumMap<>(Combat.class);
		for (int i = 0; i < base.length; i++)
		{
			Potion p = picks[i];
			List<Potion> list = out.computeIfAbsent(classes[i], k -> new ArrayList<>());
			if (p == null)
			{
				continue;
			}
			int same = -1;
			for (int n = 0; n < list.size(); n++)
			{
				same = list.get(n).getId() == p.getId() ? n : same;
			}
			if (same < 0)
			{
				list.add(p);
			}
			else if (i == 1)
			{
				// A combat potion stays as its Strength boost, the one the atlatl uses.
				list.set(same, p);
			}
		}
		return out;
	}

	/**
	 * Swing thread: {GP to buy what the account lacks of the setup, items among those without a price}, as a result's
	 * row says it (as the search costs its setups), at the latest prices.
	 */
	public long[] cost(Outfit l)
	{
		return new long[]{shown.cost(l), shown.unpricedItems(l)};
	}

	/** The offensive prayer each class's setups were scored with. */
	public Map<Combat, OffensivePrayer> getPrayers()
	{
		return ctx.getPrayers();
	}

	public Levels getLevels()
	{
		return ctx.getLevels();
	}

	/** The thrall tier available against this target, if any. */
	public Thrall thrall()
	{
		return ctx.isThrall() && ctx.thrallTarget() ? ctx.getThrall() : null;
	}

	/** Support spells assumed by the same calculation used to score this outfit. */
	public Set<SupportSpell> support(Outfit outfit)
	{
		return SupportSpell.assumed(outfit, ctx);
	}

	/** The boosted Magic level the search used. */
	public int getMagic()
	{
		return ctx.getMagic();
	}

	/** One special attack with the held setup, as a result shows it. */
	public Dps specStats(Outfit held)
	{
		return Calc.calculate(held, specCtx);
	}

	/** Search thread: the optimizer a result tab's what-if swaps are worked out with; the search's own without a maker. */
	public Optimizer recalculator(Style.Type type)
	{
		return maker == null ? optimizer : recalculators.computeIfAbsent(type,
			t -> maker.apply(limits.toBuilder().styles(EnumSet.of(t)).build()));
	}

	/** How each locked slot fared in this target's search. */
	public List<LockStatus> locks()
	{
		return lockStatus;
	}

	/** The setup's DPS on this target after these drains landed; 0 when it breaks the target's protection rules. */
	public double dps(Outfit outfit, Specials drains)
	{
		return protectedSetup(outfit) ? Calc.calculate(outfit, ctx.withDrains(drains)).getPrimaryDps() : 0;
	}

	/** The setup's attacks on this target, as a result shows them. */
	public Dps stats(Outfit outfit)
	{
		return Calc.calculate(outfit, ctx);
	}

	/** Seconds, expected weapon damage, chance of landing a hit and independent thrall damage. */
	public double[] spec(Outfit held, Specials drains)
	{
		SpecialAttack attack = special(held);
		if (attack == null || !protectedEquipment(held))
		{
			return new double[4];
		}
		Context context = specCtx.withDrains(drains);
		Dps spec = Calc.calculate(held, context);
		double seconds = spec.getExpectedSpeedTicks() * 0.6;
		double thrall = spec.getPrimaryDps() > 0 && SupportSpell.thrall(held, context) ? context.getThrall().getDps() : 0;
		double accuracy = spec.getAccuracy();
		switch (attack.getKind())
		{
			case MULTI:
			case WEBWEAVER:
			case ARROW_FORMULA:
			case TONALZTICS:
				// All rolls must miss. Tonalztics only changes the second roll if the first lands.
				accuracy = 1 - Math.pow(1 - accuracy, attack.getHits());
				break;
			case DARK_BOW:
			case GRANITE_HAMMER:
				// Even a missed attack deals damage. Keep its mean across rolls.
				accuracy = 1;
				break;
			default:
				break;
		}
		double weapon = Math.max(0, spec.getPrimaryDps() - thrall) * seconds;
		return new double[]{seconds, weapon, accuracy, thrall * seconds};
	}

	/**
	 * Every spec weapon of the class the account may use (owned, budget and exclusions as the search applied them),
	 * each held with the worn armour the way its special hits this target hardest; locks and limits are the caller's.
	 * A weapon's way is picked on the first worn setup its special damages with (some need worn armour) and kept for
	 * later ones; one whose special doesn't damage with this setup is tried again with the next. Empty if cancelled first.
	 */
	public List<Outfit> specOutfits(Outfit worn, Combat cls, BooleanSupplier cancelled)
	{
		Map<Gear, Optimizer.Option> best = specOptions.computeIfAbsent(cls, c -> new LinkedHashMap<>());
		List<Outfit> out = new ArrayList<>();
		for (Gear weapon : optimizer.specWeapons(cls))
		{
			if (cancelled.getAsBoolean())
			{
				return Collections.emptyList();
			}
			Outfit base = optimizer.specLoadout(worn, weapon);
			if (base == null)
			{
				continue;
			}
			Optimizer.Option way = best.get(weapon);
			double top = -1;
			for (Optimizer.Option o : way != null ? Collections.<Optimizer.Option>emptyList() : optimizer.options(weapon, cls, true))
			{
				Outfit held = base.copy();
				o.apply(held);
				SpecialAttack special = special(held);
				double dps = special != null && special.getEnergy() > 0 ? Calc.calculate(held, specCtx).getPrimaryDps() : -1;
				if (dps > top)
				{
					top = dps;
					way = o;
				}
			}
			if (way == null)
			{
				continue;
			}
			if (top > 0)
			{
				best.put(weapon, way);
			}
			Outfit held = base.copy();
			way.apply(held);
			if (protectedEquipment(held))
			{
				out.add(held);
			}
		}
		return out;
	}

	/** The held setup's damaging special attack on this target, or null. */
	public SpecialAttack special(Outfit held)
	{
		return held.getStyle() == null ? null : SpecialAttack.of(held, specCtx);
	}

	/** Required protection (dragonfire, Slayer equipment) and, when required, an ammunition recovery cape. */
	public boolean protectedSetup(Outfit l)
	{
		return protectedEquipment(l) && (!recovery || l.getStyle() == null
			|| !Weapons.firesRecoverableAmmo(l.getWeapon(), Weapons.classOf(l.getStyle()))
			|| Weapons.isAmmoRecoveryCape(l.get(Slot.CAPE)));
	}

	/** The protection rules a special attack switch must meet too; it keeps the worn cape, so no recovery cape. */
	public boolean protectedEquipment(Outfit l)
	{
		boolean fire = optimizer.isFireProtectionRequired() ? Dragonfire.protects(monster, l, limits, ctx.getLevels())
			: !optimizer.isFireShieldRequired() || Dragonfire.cutsBreath(monster, l);
		return fire && (!slayerEquipment || SlayerEquipment.allowed(monster, limits, l));
	}

	/** GP to get the item for this search: nothing when owned, ammunition by the stack. */
	public long itemCost(Gear item)
	{
		return optimizer.getAccess().itemCost(item);
	}

	/** GP the item weighs against the Wilderness limit's total risk. */
	public long riskValue(Gear item)
	{
		return optimizer.getAccess().riskValue(item);
	}

	/** Whether the item counts against the Wilderness risk limit. */
	public boolean expensive(Gear item)
	{
		return optimizer.getAccess().expensive(item);
	}

	/** The worn setup holding a setup's planned spec weapon (with its off-hand and ammunition), or null without one. */
	public static Outfit specOutfit(Outfit worn, SpecialPlan special)
	{
		if (special == null)
		{
			return null;
		}
		Outfit held = worn.copy();
		if (special.getWeapon() != worn.getWeapon())
		{
			held.set(Slot.WEAPON, special.getWeapon());
			held.setLoadedAmmo(special.getLoadedAmmo());
			if (special.getWeapon().isTwoHanded())
			{
				held.set(Slot.SHIELD, null);
			}
		}
		if (special.getOffhand() != null)
		{
			held.set(Slot.SHIELD, special.getOffhand());
		}
		if (special.getAmmo() != null)
		{
			held.set(Slot.AMMO, special.getAmmo());
		}
		held.setStyle(special.getStyle());
		held.setSpell(special.getSpell());
		return held;
	}

	/** Special energy regained per second in the setup: lightbearer doubles it. */
	public static double regen(Outfit l)
	{
		Gear ring = l.get(Slot.RING);
		return SpecialRotation.REGEN_PER_SECOND * (ring != null && ring.getId() == ItemID.LIGHTBEARER ? 2 : 1);
	}

	/** The combat class the setup attacks with, or null without a style. */
	public static Combat classOf(Outfit l)
	{
		return l.getStyle() == null ? null : Weapons.classOf(l.getStyle());
	}

	/** The combat class a result tab attacks with. */
	public static Combat classOf(Style.Type type)
	{
		return type == Style.Type.MAGIC ? Combat.MAGIC
			: type == Style.Type.RANGED || type == Style.Type.ATLATL ? Combat.RANGED : Combat.MELEE;
	}

	/** The result tab the setup belongs to (stab, slash, ..., atlatl), or null without a style. */
	public static Style.Type tabType(Outfit l)
	{
		return l.getStyle() == null ? null : Weapons.tabType(l.getWeapon(), l.getStyle());
	}
}

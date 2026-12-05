package com.bestgearsetupfights.calc;

import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import lombok.Getter;
import net.runelite.api.gameval.ItemID;

/**
 * Not mirrored: this plugin's own window onto the engine for one fight target, made public here because the
 * mirrored classes keep these calls package-private (or private, re-done here in a few lines) and are never edited.
 */
public final class EngineAccess
{
	private final Game data;
	private final Limits limits;
	@Getter
	private final Optimizer optimizer;
	/** The fight at the search's distance, as the optimizer scores it, and with a special attack thrown. */
	private final Context ctx;
	private final Context specCtx;
	private final Monster monster;
	private final boolean slayerEquipment;
	private Boolean recovery;
	/** Per combat class, each usable spec weapon's strongest way to attack with its special on this target. */
	private final Map<Combat, Map<Gear, Optimizer.Option>> specOptions = new EnumMap<>(Combat.class);

	/** For the target the optimizer was made with, from the same data, context and limits. */
	public EngineAccess(Game data, Context ctx, Limits limits, Optimizer optimizer)
	{
		this.data = data;
		this.limits = limits;
		this.optimizer = optimizer;
		this.ctx = ctx.withFightOptions(ctx.getAoeTargets(), limits.getTargetDistance());
		specCtx = this.ctx.withModifiers(this.ctx.getModifiers().toBuilder().specialAttack(true).build());
		monster = ctx.getMonster();
		slayerEquipment = SlayerEquipment.applies(monster, limits);
	}

	public int getTargetHitpoints()
	{
		return ctx.getTargetHitpoints();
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

	/** One special attack with the held setup: {seconds, expected damage, accuracy}; zeros when it can't be used. */
	public double[] spec(Outfit held, Specials drains)
	{
		if (special(held) == null || !protectedEquipment(held))
		{
			return new double[3];
		}
		Dps spec = Calc.calculate(held, specCtx.withDrains(drains));
		double seconds = spec.getExpectedSpeedTicks() * 0.6;
		return new double[]{seconds, spec.getPrimaryDps() * seconds, spec.getAccuracy()};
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
		return protectedEquipment(l) && (!recoveryRequired() || l.getStyle() == null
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

	/** As the optimizer decides it: the setting is on and a usable recovery cape fits the cape lock. */
	private boolean recoveryRequired()
	{
		if (recovery == null)
		{
			Lock lock = limits.getLocks().get(Slot.CAPE);
			recovery = limits.isRequireAtlatlAmmoRecovery() && data.getItems(Slot.CAPE).stream().anyMatch(cape ->
				Weapons.isAmmoRecoveryCape(cape) && optimizer.getAccess().usable(cape) && (lock == null
					|| lock.getKind() == Lock.Kind.FILL || lock.getKind() == Lock.Kind.ITEM && lock.getItemId() == cape.getId()));
		}
		return recovery;
	}

	/** GP to get the item for this search: nothing when owned, ammunition by the stack. */
	public long itemCost(Gear item)
	{
		return optimizer.getAccess().itemCost(item);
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

	public static boolean lightbearer(Outfit l)
	{
		Gear ring = l.get(Slot.RING);
		return ring != null && ring.getId() == ItemID.LIGHTBEARER;
	}

	/** Special energy regained per second in the setup: lightbearer doubles it. */
	public static double regen(Outfit l)
	{
		return SpecialRotation.REGEN_PER_SECOND * (lightbearer(l) ? 2 : 1);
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

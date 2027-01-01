package com.bestgearsetupfights.calc;

import com.bestgearsetupfights.data.*;

/** The special attack a setup uses during the kill: its weapon, the spec itself and how often it is used. */
@lombok.Value public class SpecialPlan{

/** The spec weapon; the setup's own weapon when no switch is needed. */
public Gear weapon;
/** An off-hand switched in with a one-handed spec weapon when the worn shield slot is empty; else null. */
public Gear offhand;
/** Ammunition equipped with an ammo-slot spec weapon when it differs from the worn ammunition; else null. */
public Gear ammo;
public Style style;
public Spell spell;
/** Darts loaded into a blowpipe spec weapon. */
public Gear loadedAmmo;
public SpecialAttack special;
/** One special attack at the start of the kill: its max hit, accuracy, average and interval. */
public Dps spec;
/** The setup's ordinary attacks alone. */
public Dps ordinary;
/** Ordinary attacks after one landed draining spec of average damage; null for specs that don't drain. */
Dps drained;
/** Expected specs per kill of the selected target HP. */
public double specsPerKill;
/** GP to buy the spec weapon (with its off-hand, ammunition and darts) on top of the worn setup. */
public long extraCost;
/** Items to buy for the spec that have no current price. */
public int unpricedItems;
public String energy;

}

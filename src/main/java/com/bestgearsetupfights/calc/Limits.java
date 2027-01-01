package com.bestgearsetupfights.calc;

import com.bestgearsetupfights.data.*;
import java.util.*;
import lombok.*;

@Value @Builder(toBuilder=true) public class Limits{

public SearchMode mode;
/** Maximum GP to spend on items not already owned (BUDGET mode only). */
public long budget;
/** No GE: when set, a budget or best-in-slot search buys only what a shop stocks. */
public ShopStock shopStock;
/** Tradeable only: a best-in-slot search without No GE leaves out gear that can't be bought, unless owned. */
public boolean tradeableOnly;
/** Limit all equipped expensive items for a Wilderness search, including owned gear. */
public boolean wildernessRiskLimited;
@Builder.Default public int maxExpensiveItems=3;
/** An item at or above this acquisition value plus PvP repair fee is expensive; unknown values count too. */
@Builder.Default public long expensiveItemThreshold=1_000_000;
/** Most GP the items beyond the kept {@link #maxExpensiveItems} may lose together on death; 0 is no cap. */
public long maxTotalRisk;
/** Lower-case spellbook names the player may autocast from: standard, ancient, arceuus. */
public Set<String> spellbooks;
/** Blocked and forced spells to apply when selecting autocast spells. */
@Builder.Default public SpellFilter spellFilter=SpellFilter.NONE;
/** How many setups to return per combat class. */
@Builder.Default public int resultsPerClass=3;

/** Attack types that may be used. */
@Builder.Default public Set<Style.Type> styles=EnumSet.allOf(Style.Type.class);
@Builder.Default public WeaponHands weaponHands=WeaponHands.ANY;
@Builder.Default public CalcMode calcMode=CalcMode.DPS;

/** Experience filter: styles granting a disallowed experience type are never used. */
@Builder.Default public boolean attackXp=true;
@Builder.Default public boolean strengthXp=true;
@Builder.Default public boolean defenceXp=true;

/** False restricts to free-to-play items. */
@Builder.Default public boolean membersItems=true;
/** Optional world-specific equipment is excluded unless explicitly enabled. */
public boolean dmmItems, betaItems, bountyHunterItems;
/**
 * Ranged attacks firing ammunition an Ava's device recovers must wear an Ava's device or quiver; special-attack
 * switches are exempt. Name retained for saved-setting compatibility.
 */
@Builder.Default public boolean requireAtlatlAmmoRecovery=true;
/** Spells are only autocast, never cast by hand. */
public boolean preventManualCast;


/** Use special attacks during the kill, switching to the best spec weapon in the same combat class. */
public boolean killSpecials;
@Builder.Default public SpecEnergy specEnergy=SpecEnergy.REGENERATION;
/** How landed stat drains from those specs count. */
@Builder.Default public DrainSpecs drainSpecs=DrainSpecs.EXPECTED;

/** Number of arrows / bolts / darts to price in the budget; 0 ignores ammo cost. */
public int ammoCount;

/** Distance from the nearest monster tile; 0 uses the encounter's minimum reach. */
public int targetDistance;

@Builder.Default public Antifire antifire=Antifire.REGULAR;
@Builder.Default public boolean protectMagic=true;
@Builder.Default public Map<Slot,Lock> locks=Collections.emptyMap();
@Builder.Default public Set<Integer> excluded=Collections.emptySet();}

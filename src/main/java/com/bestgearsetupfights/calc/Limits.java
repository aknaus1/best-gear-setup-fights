package com.bestgearsetupfights.calc;

import com.bestgearsetupfights.data.*;
import java.util.*;
import lombok.*;
import lombok.Builder.Default;

@Value
@Builder(toBuilder=true)
public class Limits{

public SearchMode mode;
/** Maximum GP to spend on items not already owned (BUDGET mode only). */
public long budget;
/** No GE: when set, a budget or best-in-slot search buys only what a shop stocks. */
public ShopStock shopStock;
/** Tradeable only: a best-in-slot search without No GE leaves out gear that can't be bought, unless owned. */
public boolean tradeableOnly;
/** Limit all equipped expensive items for a Wilderness search, including owned gear. */
public boolean wildernessRiskLimited;
@Default
public int maxExpensiveItems=3;
/** An item at or above this acquisition value plus PvP repair fee is expensive; unknown values count too. */
@Default
public long expensiveItemThreshold=1_000_000;
/** Most GP the items beyond the kept {@link #maxExpensiveItems} may lose together on death; 0 is no cap. */
public long maxTotalRisk;
/** Lower-case spellbook names the player may autocast from: standard, ancient, arceuus. */
public Set<String> spellbooks;
/** Blocked and forced spells to apply when selecting autocast spells. */
@Default
SpellFilter spellFilter=SpellFilter.NONE;
/** How many setups to return per combat class. */
@Default
int resultsPerClass=3;

/** Attack types that may be used. */
@Default
Set<Style.Type> styles=EnumSet.allOf(Style.Type.class);
@Default
public WeaponHands weaponHands=WeaponHands.ANY;
@Default
public CalcMode calcMode=CalcMode.DPS;

/** Experience filter: styles granting a disallowed experience type are never used. */
@Default
boolean attackXp=true;
@Default
boolean strengthXp=true;
@Default
boolean defenceXp=true;

/** False restricts to free-to-play items. */
@Default
boolean membersItems=true;
/** Optional world-specific equipment is excluded unless explicitly enabled. */
boolean dmmItems, betaItems, bountyHunterItems;
/**
 * Ranged attacks firing ammunition an Ava's device recovers must wear an Ava's device or quiver; special-attack
 * switches are exempt. Name retained for saved-setting compatibility.
 */
@Default
boolean requireAtlatlAmmoRecovery=true;
/** Spells are only autocast, never cast by hand. */
public boolean preventManualCast;

@Default
public FillMode fillMode=FillMode.NONE;
@Default
DefenceFocus defenceFocus=DefenceFocus.TARGET;
/** How much DPS (percent) may be given up to fit fill items. */
double fillMarginPercent;

/** Use special attacks during the kill, switching to the best spec weapon in the same combat class. */
public boolean killSpecials;
@Default
public SpecEnergy specEnergy=SpecEnergy.REGENERATION;
/** How landed stat drains from those specs count. */
@Default
public DrainSpecs drainSpecs=DrainSpecs.EXPECTED;

/** Number of arrows / bolts / darts to price in the budget; 0 ignores ammo cost. */
public int ammoCount;

/** Distance from the nearest monster tile; 0 uses the encounter's minimum reach. */
public int targetDistance;

@Default
public Antifire antifire=Antifire.REGULAR;
@Default
boolean protectMagic=true;
/** The Elite Kourend & Kebos Diary removes the Karuulm Slayer Dungeon's heat-protection boots requirement. */
boolean kourendEliteDiary;
/** The selected target is in Karuulm, or the search plans a matching Karuulm assignment. */
boolean karuulmDungeon;

@Default
public Map<Slot,Lock> locks=Collections.emptyMap();
@Default
Set<Integer> excluded=Collections.emptySet();}

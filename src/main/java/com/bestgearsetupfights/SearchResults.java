package com.bestgearsetupfights;

import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.function.*;
import lombok.Value;

/**
 * Everything the results view shows for one search.
 */
@Value public class SearchResults{

/** The target after any pre-fight stat drains. */
public Monster monster;
/** Effective starting HP used by the calculator, which may be below the target's maximum. */
public int startingHitpoints;
/** Best setups per attack type (stab, slash, crush, ranged, magic), best first. */
public Map<Style.Type,List<Setup>> byType;
public Map<Combat,OffensivePrayer> prayers;
/** Potions used per combat class (melee may use one for Attack and another for Strength). */
public Map<Combat,List<Potion>> potions;
/** How each slot lock affected the search; empty when nothing is locked. */
public List<LockStatus> locks;
/** Mark of Darkness is assumed for demonbane spells. */
boolean markOfDarkness;
/** The thrall added to setups that can cast one, or null when none is. */
public Thrall thrall;
/** Base Magic level used to time Mark of Darkness. */
public int baseMagic;
/** Boosted Magic level used to time thralls. */
public int boostedMagic;
/** Base levels searched with, which time a trip's boost and prayer restore doses; null when not known. */
public Levels levels;
/** Lower-case names of the prayers excluded in Rules. */
Set<String> excludedPrayers;
/** The antifire assumed against this target's breath; NONE when it needs none or all are excluded. */
public Antifire antifire;
/** A style tab's optimiser, as searched, for what-if swaps of its setups (search thread only); null when none. */
public Function<Style.Type,Optimizer> recalculators;
/** The target's overhead advice for a setup of this class without excluded prayers, or null when it has none. */
public Overheads.Advice overhead(Combat cls){Overheads.Advice advice=monster==null?null:Overheads.recommend(monster,cls);
 return advice==null?null:advice.without(excludedPrayers);}

}

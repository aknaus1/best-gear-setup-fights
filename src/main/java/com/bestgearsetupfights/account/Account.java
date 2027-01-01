package com.bestgearsetupfights.account;

import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import java.util.*;
import lombok.Builder;
import lombok.Value;

/**
 * What a plan reads from the account, captured on the client thread when it starts: levels, the items it may use,
 * prices, and the mode, budget, locks and exclusions (Best Gear Setup's own when shown inside it).
 */
@Value
@Builder(toBuilder = true)
public class Account {
	/** The account's base levels; 99s when not logged in. */
	@Builder.Default
	Levels levels = Levels.maxed();
	boolean levelsKnown;
	/** Override only for this target's grouped damage search. */
	int cluster;
	/** Enabled and A Kingdom Divided is not known to be incomplete. */
	boolean thrall;
	@Builder.Default
	SearchMode mode = SearchMode.OWNED_ONLY;
	long budget;
	int ammoCount;
	ShopStock shops;
	boolean shopsUnavailable;
	/**
	 * Best Gear Setup's Tradeable only as its own search applies it: only in Best in slot, and not with No GE's shop
	 * stock. Never set from this plugin's own settings.
	 */
	boolean tradeableOnly;
	/** Search preferences captured with the account, before adding the fight and route constraints. */
	@Builder.Default
	Limits filters = Limits.builder().killSpecials(true).build();
	@Builder.Default
	CombatModifiers modifiers = CombatModifiers.NONE;

	/** Price for purchases. Keep GE values separate for Wilderness risk. */
	public static long price(Gear item, ShopStock stock, Map<Integer, Long> prices){
		long shop = stock == null ? -1 : stock.price(item);
		return shop >= 0 ? shop : prices.getOrDefault(item.getId(), ItemCosts.UNKNOWN);
	}

	@Builder.Default
	Map<Slot, Lock> locks = Collections.emptyMap();
	@Builder.Default
	Set<Integer> excluded = Collections.emptySet();
	@Builder.Default
	OwnedItems.Snapshot owned = OwnedItems.Snapshot.EMPTY;
	/**
	 * Everything held with its stack sizes, where known (Best Gear Setup's snapshot), for what a plan shows: food,
	 * restores and how much ammunition. Null when only what a search reads was kept.
	 */
	OwnedItems.Snapshot held;

	/** What is held for showing a plan: everything where known, else what a search reads. */
	public OwnedItems.Snapshot getHeld(){
		return held != null ? held : owned;
	}
	/** GP per item id, {@code ItemCosts.UNKNOWN} when it has no price. */
	@Builder.Default
	Map<Integer, Long> prices = Collections.emptyMap();
	/** Lower-case names of the prayers a plan may not assume. */
	@Builder.Default
	Set<String> excludedPrayers = Collections.emptySet();
	/** Lower-case names of the prayers the account hasn't unlocked, where Best Gear Setup has read that. */
	@Builder.Default
	Set<String> lockedPrayers = Collections.emptySet();
	/** The spells blocked from, or forced on, a plan's autocasts. */
	@Builder.Default
	SpellFilter spells = SpellFilter.NONE;
	/** Whole spellbooks excluded from the plan. */
	@Builder.Default
	Set<String> excludedSpellbooks = Collections.emptySet();
	/** Whether owned items, mode, budget, locks and exclusions came from Best Gear Setup. */
	boolean shared;
	/** False when this plugin's own items are used and the profile's bank was never read: its gear is missing. */
	@Builder.Default
	boolean bankKnown = true;
}

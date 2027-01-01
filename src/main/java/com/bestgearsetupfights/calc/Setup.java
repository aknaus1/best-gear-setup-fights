package com.bestgearsetupfights.calc;

import com.bestgearsetupfights.data.*;
import java.util.Set;
import lombok.Value;

@Value public class Setup{

public Combat combatClass;
public Outfit loadout;
public Dps dps;
/** GP needed to buy the items in this setup that the player does not own. */
public long buyCost;
/** Items to buy that have no current price; when positive, {@link #buyCost} is a lower bound. */
public int unpricedItems;
/** Slots filled for prayer / defence rather than DPS. */
public Set<Slot> filledSlots;
/** Thrall, Mark of Darkness or Charge spells this setup's DPS assumes are cast. */
public Set<SupportSpell> supportSpells;
/** Special attack used during the kill and already counted in {@link #dps}; null when none helps. */
public SpecialPlan special;
/** Thrall tier whose runes this setup requires; null when no thrall is assumed. */
public Thrall thrall;

}

package com.bestgearsetupfights.calc;

import lombok.*;

/** Explicit combat snapshots; defaults do not assume optional buffs or missing health. */
@Value @Builder(toBuilder=true) public class CombatModifiers{

public static final CombatModifiers NONE=CombatModifiers.builder().build();
/** Zero selects the player's base maximum HP. */
int currentHitpoints;
/** Zero selects the monster's supplied maximum HP. */
int monsterHitpoints;
public boolean wilderness, charge, markOfDarkness, sunfireRunes, kandarinDiary;
/** Poison assumed on poisonable weapons and ammunition. */
@Builder.Default public WeaponPoison weaponPoison=WeaponPoison.NONE;
/** Score each weapon's special attack instead of its ordinary attack. */
public boolean specialAttack;
public int soulreaperStacks;
@Builder.Default public int miningLevel=99;
/** Account unlocks ({@code Unlocks}): an element's name means its fragment was broken, +2 base max hit to its spells. */
@Builder.Default java.util.Set<String> unlocks=java.util.Set.of();

int playerHp(Levels levels){return currentHitpoints<=0?levels.hitpoints:Math.min(currentHitpoints,levels.hitpoints);}

int targetHp(com.bestgearsetupfights.data.Monster monster){return monsterHitpoints<=0?monster.getHitpoints():Math.min(monsterHitpoints,monster.getHitpoints());}}

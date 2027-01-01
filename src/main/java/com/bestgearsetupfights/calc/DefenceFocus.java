package com.bestgearsetupfights.calc;


/**
 * Which defence bonus to maximise when filling slots.
 */
@lombok.RequiredArgsConstructor
public enum DefenceFocus{

TARGET("Target's attacks"),STAB("Stab"),SLASH("Slash"),CRUSH("Crush"),MELEE("All melee"),MAGIC("Magic"),RANGED("Ranged"), TOTAL("Total");

private final String displayName;

@Override public String toString(){return displayName;}}

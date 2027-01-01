package com.bestgearsetupfights.calc;


/**
 * Restrict weapons to one-handed or two-handed.
 */
@lombok.RequiredArgsConstructor
public enum WeaponHands{

ANY("Any"),ONE_HANDED("One-handed only"), TWO_HANDED("Two-handed only");

private final String displayName;

@Override public String toString(){return displayName;}}

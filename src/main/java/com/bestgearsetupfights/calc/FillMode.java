package com.bestgearsetupfights.calc;


/**
 * What to put in slots that add no DPS.
 */
@lombok.RequiredArgsConstructor
public enum FillMode{

NONE("Leave empty"),PRAYER("Prayer bonus"), DEFENCE("Defence");

private final String displayName;

@Override public String toString(){return displayName;}}

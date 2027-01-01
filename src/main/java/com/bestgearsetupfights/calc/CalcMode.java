package com.bestgearsetupfights.calc;


/**
 * What the optimiser maximises. DPS breaks ties for the other modes.
 */
@lombok.RequiredArgsConstructor
public enum CalcMode{

DPS("DPS"),ACCURACY("Accuracy"),MAX_HIT("Max hit"), AVERAGE_HIT("Average hit");

private final String displayName;

@Override public String toString(){return displayName;}}

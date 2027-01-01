package com.bestgearsetupfights.calc;

import lombok.*;

/**
 * Weapon poison assumed on poisonable daggers, spears, hastae and metal ammunition. The bundled data lists
 * only unpoisoned items, so this option stands in for the (p), (p+) and (p++) variants.
 */
@Getter @RequiredArgsConstructor public enum WeaponPoison{

NONE(0),POISON(20),POISON_PLUS(25), POISON_PLUS_PLUS(30);

/** Poison severity; ranged weapons apply it 14 lower. */
private final int severity;

}

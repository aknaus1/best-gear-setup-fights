package com.bestgearsetupfights.calc;

import lombok.*;
import static net.runelite.api.gameval.ItemID.*;

/** Antifire potion assumption; extended potions have identical protection. Ids are the 4-dose potions. */
@Getter @RequiredArgsConstructor
public enum Antifire{

NONE("None",-1,-1),REGULAR("Antifire",_4DOSE1ANTIDRAGON,_4DOSE2ANTIDRAGON),SUPER("Super antifire",_4DOSE3ANTIDRAGON,_4DOSE4ANTIDRAGON);

private final String label;
private final int itemId, extendedId;

@Override public String toString(){return label;}
}

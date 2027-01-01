package com.bestgearsetupfights.calc;

import com.bestgearsetupfights.data.*;
import static com.bestgearsetupfights.calc.Mitigation.*;

/** Tile reach and encounter restrictions, separate from damage and accuracy. */
@lombok.experimental.UtilityClass public class AttackReach{

/** Base range by weapon subcategory and name. */
private final java.util.Map<String,Names.NameTable> REACH=Names.tables("attack reach");
private final Names.NameList FLYING=Names.list("flying monsters");
private final int[] FLYING_IDS=ids("flying"), AVIANSIES=ids("aviansies");


/** Effective fighting distance. Zuk Auto covers the shield's corner positions. */
public int distance(Monster enemy,int requested){if(isZuk(enemy)){
		// Five-tile attacks cannot reach Zuk. Auto uses nine tiles for shield corner coverage.
		return requested<=0?9:Math.max(6,requested);}
	if(isAbyssalPortal(enemy)){
		// The portal sits deeper in the room: only seven-tile attacks reach it.
		return Math.max(7,requested);}
	if(isVespula(enemy)&& requested<=0){
		// Vespula flies over the far side of the room; Auto fights from the portal's reach.
		return 7;}
	String name=enemy.getLowerName();
	boolean zulrah=enemy.getId()>=2042&& enemy.getId()<=2044|| name.startsWith("zulrah");
	return Math.max(zulrah|| isOlmHead(enemy)?2:1,requested);}

/** Olm's head is a separate target; restrictions must not apply to either hand. */
public boolean isOlmHead(Monster enemy){String name=enemy.getLowerName();
	return enemy.getId()==7551|| enemy.getId()==7554|| name.startsWith("great olm")&& name.contains("head");}

/** The Inferno's final boss, excluding the wave's other NPCs. */
public boolean isZuk(Monster enemy){return enemy.getId()==7706|| named(enemy,"tzkal-zuk");}

/** Chambers of Xeric's Vespula, excluding the abyssal portal that ends the encounter. */
public boolean isVespula(Monster enemy){return enemy.getId()>=7530&& enemy.getId()<=7532|| named(enemy,"vespula");}

/** Vespula's abyssal portal in the Chambers of Xeric. */
public boolean isAbyssalPortal(Monster enemy){return enemy.getId()==7533|| named(enemy,"abyssal portal");}

/** Slayer krakens only; Sailing krakens and the boss's tentacles have different damage rules. */
public boolean isKraken(Monster enemy){return enemy.getId()==492|| enemy.getId()==494|| named(enemy,"kraken")|| named(enemy,"cave kraken");}

/** Encounters where even a halberd cannot attack with melee. */
public boolean isMeleeBlocked(Monster enemy){return isZuk(enemy)|| isKraken(enemy)|| enemy.getId()==5535|| named(enemy,"enormous tentacle");}

private boolean flying(Monster enemy){return enemy.hasAttribute("flying")|| in(FLYING_IDS,enemy)|| FLYING.matches(enemy.getLowerName().replace('\u2019','\''));}

private boolean named(Monster enemy,String target){return versionOf(enemy.getLowerName().replace('\u2019','\''),target);}

/** Melee legality independent of the selected tile distance or missing monster tags. */
public boolean meleeAllowed(Monster enemy,Gear weapon){String type=weapon.getSubcategory();
	boolean salamander=type.equals("salamander"), polearm=type.equals("polearm");
	if(in(AVIANSIES,enemy)|| named(enemy,"aviansie")|| named(enemy,"reanimated aviansie"))return salamander;
	return!isMeleeBlocked(enemy)&&(polearm||!isOlmHead(enemy)&&(salamander||!flying(enemy)));}

/** Whether this weapon style can attack from the selected distance in this encounter. */
public boolean canReach(Monster enemy,Gear weapon,Style style,int requested){if(style.isMelee()&&!meleeAllowed(enemy,weapon))return false;
	int distance=distance(enemy,requested), range=range(weapon,style);
	// Unknown equipment can still be used adjacent to ordinary monsters. Never assume it can safespot.
	return range>=distance|| range==0&& distance==1;}

/**
 * Maximum tile distance for a normal attack with this style; 0 means unknown.
 * Longrange adds two tiles, capped at ten. Ranges follow the OSRS Wiki weapon combat tables.
 */
public int range(Gear weapon,Style style){if(weapon.getSubcategory().equals("salamander"))return 1;
	if(style.isMelee())return weapon.getSubcategory().equals("polearm")?2:1;
	if(style.isAutocast())return 10;
	int base=baseRange(weapon);
	return base==0?0:Math.min(10,base+(style.stance.equals("longrange")?2:0));}

int baseRange(Gear weapon){String name=weapon.getLowerCombatName().replace("corrupted ",""), subcategory=weapon.getSubcategory();
	if(subcategory.equals("thrown")&& weapon.getId()==28919&& name.startsWith("tonalztics of ralos")){
		// The uncharged Tonalztics shares the charged item's name.
		return 6;}
	var ranges=REACH.get(subcategory);
	return ranges==null?0:ranges.get(name,0);}}

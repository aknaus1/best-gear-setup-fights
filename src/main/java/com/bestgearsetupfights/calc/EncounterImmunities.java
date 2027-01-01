package com.bestgearsetupfights.calc;

import com.bestgearsetupfights.data.*;
import static com.bestgearsetupfights.calc.Mitigation.*;
import static com.bestgearsetupfights.data.Combat.*;

/** Combat-class and equipment requirements shared by search filtering and direct DPS scoring. */
final class EncounterImmunities{

private static final Names.NameList BROAD_AMMUNITION=Names.list("broad ammunition"),VAMPYREBANE_MELEE=Names.list("vampyrebane melee weapons"),SILVER_MELEE=Names.list("silver melee weapons");

/** Slot.values() copies the array on every call, and every scored setup is checked. */
private static final Slot[] SLOTS=Slot.values();

private EncounterImmunities(){}

static boolean classAllowed(Monster enemy,Combat cls){int id=enemy.getId();
	if(Rules.eclipseClone(enemy)|| Rules.duskOrCyclops(enemy)|| guardian(enemy))return cls==MELEE;
	if(tekton(enemy)|| crystal(enemy)){
		// Crystals can take reduced Magic damage even where a broader "melee only" tag says otherwise.
		return cls!=RANGED;}
	if(cls==MELEE&&(AttackReach.isMeleeBlocked(enemy)|| AttackReach.isVespula(enemy)|| AttackReach.isAbyssalPortal(enemy)|| id==12214|| id==12215|| id==12219|| named(enemy,"the leviathan")))return false;
	if(cls==MELEE&& enemy.hasAttribute("melee immune")|| cls==RANGED&& enemy.hasAttribute("ranged immune")|| cls==MAGIC&& enemy.hasAttribute("magic immune"))return false;
	return(!enemy.hasAttribute("melee only")|| cls==MELEE)&&(!enemy.hasAttribute("ranged only")|| cls==RANGED)&&(!enemy.hasAttribute("magic only")|| cls==MAGIC);}

static boolean attackAllowed(Monster enemy,Outfit kit){var style=kit.getStyle();
	var item=kit.getWeapon();
	var cls=Weapons.classOf(style);
	if(!classAllowed(enemy,cls)|| style.isMelee()&&!AttackReach.meleeAllowed(enemy,item))return false;
	String weapon=lower(item), ammo=lower(kit.get(Slot.AMMO));
	boolean gauntlet=Rules.gauntlet(enemy);
	for(var slot:SLOTS){if(kit.get(slot)!=null&&!Rules.equipmentAllowed(enemy,gauntlet,kit.get(slot)))return false;}
	if(cls==RANGED&&(weapon.equals("holy water")&&!enemy.hasAttribute("demon")|| weapon.contains("(u)")|| weapon.contains("uncharged")))return false;
	if(Effects.ratWeapon(item)&&!enemy.hasAttribute("rat"))return false;
	if(Rules.phase(enemy,Phase.MOKHAIOTL_SHIELDED)&&!demonbane(kit)){
		// The shield blocks everything except demonbane attacks.
		return false;}
	if(named(enemy,"fire warrior of lesarkus")&&(cls!=RANGED||!ammo.equals("ice arrows")))return false;
	if(named(enemy,"fareed")&&(cls==MAGIC&&!SpellRules.element(kit.getSpell()).equals("water")|| cls==RANGED&&!ammo.contains("arrow")))return false;
	if(guardian(enemy)&&!item.getSubcategory().equals("pickaxe"))return false;
	if(leafy(enemy)){boolean leaf=cls==MELEE&& weapon.startsWith("leaf-bladed ")|| cls==MAGIC&& spell(kit).equals("magic dart")|| cls==RANGED&& Weapons.firesAmmoSlot(item)&& BROAD_AMMUNITION.matches(ammo);
		if(!leaf)return false;}
	if(enemy.hasAttribute("vampyre (t3)")&&!vampyrebane(kit,true))return false;
	if(enemy.hasAttribute("vampyre (t2)")&&!vampyrebane(kit,false)&&!lower(kit.get(Slot.RING)).equals("efaritay's aid")&&!silver(kit))return false;
	return true;}

static boolean vampyrebane(Outfit kit,boolean tierThree){String weapon=lower(kit.getWeapon());
	if(kit.getStyle().type==Style.Type.RANGED&& weapon.startsWith("blisterwood stake"))return true;
	return(!tierThree|| kit.getStyle().isMelee())&&(VAMPYREBANE_MELEE.matches(weapon)||!tierThree&& weapon.startsWith("rod of ivandis"));}

static boolean silver(Outfit kit){var item=kit.getWeapon();
	String weapon=lower(item);
	if(kit.getStyle().type==Style.Type.RANGED)
		return weapon.startsWith("blisterwood stake")|| Weapons.firesAmmoSlot(item)&& lower(kit.get(Slot.AMMO)).startsWith("silver bolts");
	return kit.getStyle().isMelee()&& SILVER_MELEE.matches(weapon);}}

package com.bestgearsetupfights.calc;

import com.bestgearsetupfights.data.*;
import static com.bestgearsetupfights.calc.Mitigation.*;
import static com.bestgearsetupfights.data.Slot.*;

/** Equipment predicates shared by calculation and optimizer set seeds. */
@lombok.experimental.UtilityClass
class Effects{

private final Names.NameList TWO_HIT=Names.list("two-hit weapons"),RAT_WEAPONS=Names.list("rat weapons"),WILDERNESS_MELEE=Names.list("wilderness melee weapons"),WILDERNESS_RANGED=Names.list("wilderness ranged weapons"),
 WILDERNESS_MAGIC=Names.list("wilderness magic weapons");
private final Names.NameTable PICKAXE_BONUS=Names.table("guardian pickaxe bonus");
private final Names.NameTable VAMPYREBANE_DAMAGE=Names.table("vampyrebane damage percent");


boolean named(Outfit l,Slot slot,String name){return namedWeapon(l.get(slot),name);}

boolean namedWeapon(Gear item,String name){String actual=lower(item);
 // "name (" is a case of "name ": test the prefix first, without building strings.
 return actual.startsWith(name)&&(actual.length()==name.length()|| actual.charAt(name.length())==' ')&&!actual.contains("uncharged")&&!actual.contains("inactive")&&!actual.contains("broken");}

boolean set(Outfit l,String head,String body,String legs,String weapon){return named(l,HEAD,head)&& named(l,BODY,body)&& named(l,LEGS,legs)&& named(l,WEAPON,weapon);}

boolean damned(Outfit l){return named(l,NECK,"amulet of the damned");}

boolean verac(Outfit l){return set(l,"verac's helm","verac's brassard","verac's plateskirt","verac's flail");}

boolean dharok(Outfit l){return set(l,"dharok's helm","dharok's platebody","dharok's platelegs","dharok's greataxe");}

boolean ahrim(Outfit l){return damned(l)&& set(l,"ahrim's hood","ahrim's robetop","ahrim's robeskirt","ahrim's staff");}

boolean karil(Outfit l){return damned(l)&& set(l,"karil's coif","karil's leathertop","karil's leatherskirt","karil's crossbow");}

boolean bloodMoon(Outfit l){return set(l,"blood moon helm","blood moon chestplate","blood moon tassets","dual macuahuitl");}

boolean twoHit(Gear w){return TWO_HIT.matches(lower(w));}

boolean ratWeapon(Gear w){return RAT_WEAPONS.matches(lower(w));}

boolean wildernessWeapon(Outfit l,Context ctx){String name=lower(l.getWeapon());
 if(!ctx.getModifiers().isWilderness()|| name.contains("uncharged")|| name.endsWith("(u)"))return false;
 Combat cls=Weapons.classOf(l.getStyle());
 return(cls==Combat.MELEE?WILDERNESS_MELEE:cls==Combat.RANGED?WILDERNESS_RANGED:WILDERNESS_MAGIC).matches(name);}

boolean vampyre(Context ctx){return ctx.getMonster().hasAttribute("vampyre (t1)")|| ctx.getMonster().hasAttribute("vampyre (t2)")|| ctx.getMonster().hasAttribute("vampyre (t3)");}

/** Effects that scale each rolled hit, rather than increasing the roll's maximum. */
long damage(Outfit l,Context ctx,long hit){String weapon=lower(l.getWeapon());
 if(l.getStyle().isMelee()){if(dharok(l)){int hp=ctx.getLevels().getHitpoints();
   hit=hit*(10000L+(hp-ctx.getModifiers().playerHp(ctx.getLevels()))*hp)/10000;}
  if(tzhaar(weapon)&& named(l,NECK,"berserker necklace"))hit=hit*6/5;
  if(guardian(ctx.getMonster())){int pick=PICKAXE_BONUS.get(weapon,61);
   hit=hit*(50+Math.max(1,Math.min(99,ctx.getModifiers().getMiningLevel()))+pick)/150;}}
 if(vampyre(ctx)){int percent=VAMPYREBANE_DAMAGE.get(weapon,ctx.getMonster().hasAttribute("vampyre (t1)")&& EncounterImmunities.silver(l)?110:100);
  if(percent!=100){if(named(l,RING,"efaritay's aid"))hit=hit*11/10;
   hit=hit*percent/100;}}
 if(Rules.tormentedBonus(ctx.getMonster(),l)){int speed=l.getSpell()!=null?castSpeed(l):Weapons.attackSpeed(l.getWeapon(),l.getStyle());
  hit+=Math.max(0,speed*speed-16);}
 if(seeking(l)){
  // Seeking broad arrows raise successful hits to at least 3.
  hit=Math.max(3,hit);}
 return hit;}

boolean tzhaar(String weapon){return weapon.startsWith("toktz-")|| weapon.startsWith("tzhaar-ket-");}

/** Ticks between casts: the harmonised staff's faster casts apply to autocast standard spells only (OSRS Wiki). */
int castSpeed(Outfit l){String weapon=lower(l.getWeapon());
 if(weapon.startsWith("harmonised nightmare staff")&&!l.getStyle().isManualCast()&& "standard".equalsIgnoreCase(l.getSpell().getSpellbook()))return 4;
 return weapon.startsWith("twinflame staff")?6:l.getSpell().getAttackSpeed();}

boolean seeking(Outfit l){return l.getStyle().getType()==Style.Type.RANGED&& Weapons.firesAmmoSlot(l.getWeapon())&& lower(l.get(AMMO)).startsWith("seeking broad");}

boolean rolledEffect(Outfit l,Context ctx){String weapon=lower(l.getWeapon());
 return vampyre(ctx)|| Rules.tormentedBonus(ctx.getMonster(),l)|| seeking(l)|| l.getStyle().isMelee()&&(dharok(l)|| guardian(ctx.getMonster())|| tzhaar(weapon)&& named(l,NECK,"berserker necklace"));}

double average(Rule rule,Outfit l,Context ctx,long min,long max){return rolledEffect(l,ctx)?HitDamage.average(rule,min,max,h-> damage(l,ctx,h)):HitDamage.average(rule,min,max);}

/** One ordinary roll: accurate damage with equipment effects, or a miss. */
double single(Rule rule,Outfit l,Context ctx,double acc,long min,long max){return acc*average(rule,l,ctx,min,max)+(1-acc)*rule.missDamage();}

int maximum(Rule rule,Outfit l,Context ctx,long max){return rule.maximum(Math.max(1,damage(l,ctx,max)));}}

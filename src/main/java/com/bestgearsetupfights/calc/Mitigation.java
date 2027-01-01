package com.bestgearsetupfights.calc;

import com.bestgearsetupfights.data.*;
import com.google.gson.*;
import java.util.*;
import static java.lang.Math.*;
import static com.bestgearsetupfights.data.Combat.*;

/** Per-hit encounter mitigation, applied after player damage bonuses and before thralls. */
@lombok.experimental.UtilityClass class Mitigation{

private final JsonObject IDS=Names.load("/com/bestgearsetupfights/monster-ids.json");
private final JsonObject NOTES=Names.load("/com/bestgearsetupfights/encounter-notes.json");
private final int[] TOTEMS=ids("nightmare totems"), VERZIK_P1=ids("verzik phase 1");
final Names.NameTable DEMONBANE_MELEE=Names.table("demonbane melee weapons");
private final Names.NameList ABYSSAL_WEAPONS=Names.list("abyssal weapons");
private final Rule NONE=scaled(1,1,false,null),THIRD=scaled(1,3,false,"divide 3"),HALF=scaled(1,2,false,"divide 2"),QUARTER=scaled(1,4,false,"divide 4"),KRAKEN=scaled(1,7,true,"kraken divide"),TEKTON=scaled(1,5,true,"tekton divide"),TD_SHIELD=scaled(4,5,true,"fire shield"),
	ZULRAH=new Rule(1,1,false,50,45,true,note("zulrah reroll"),0,false,false).tabulated(),SEREN=capped(2,22,false,"seren cap"),VERZIK_MELEE=capped(10,0,false,"verzik melee cap"),VERZIK_OTHER=capped(3,0,false,"verzik other cap"),SILVER_CAP=capped(0,10,false,"silver cap"),
	TOTEM=scaled(2,1,false,"totem"),SIRE_TRANSITION=scaled(1,2,false,"sire transition"),HUEY_OTHER=capped(4,0,false,"tail cap"),HUEY_EARTH=capped(9,0,false,"tail earth cap"), HUEY_CRUSH=capped(9,0,true,"tail crush cap");


/** Every hit multiplied by a fraction and rounded down. */
private Rule scaled(int numerator,int divisor,boolean positiveMinimum,String detail){return new Rule(numerator,divisor,positiveMinimum,-1,0,false,note(detail),0,false,false).tabulated();}

/** Every hit limited by a random cap from offset to offset + limit. */
private Rule capped(int limit,int offset,boolean outputMinimum,String detail){return new Rule(1,1,false,limit,offset,false,note(detail),0,outputMinimum,false).tabulated();}

Combat olmPreferredClass(Monster enemy){if(AttackReach.isOlmHead(enemy))return RANGED;
	int id=enemy.getId();
	String name=enemy.getLowerName();
	boolean olm=name.startsWith("great olm");
	if(id==7550|| id==7553|| olm&& name.contains("mage hand"))return MAGIC;
	if(id==7552|| id==7555|| olm&& name.contains("melee hand"))return MELEE;
	return null;}

int divisor(Monster enemy,Combat combatClass){var preferred=olmPreferredClass(enemy);
	if(preferred!=null&& preferred!=combatClass)return 3;
	return combatClass==RANGED&& AttackReach.isKraken(enemy)?7:1;}

/** The NPC ids listed under this name in monster-ids.json, sorted for {@link #in}. */
int[] ids(String key){var ids=ints(IDS.getAsJsonArray(key));
	Arrays.sort(ids);
	return ids;}

int[] ints(JsonArray values){var out=new int[values.size()];
	for(int i=0;i<out.length;i++)out[i]=values.get(i).getAsInt();
	return out;}

boolean in(int[] ids,Monster enemy){return Arrays.binarySearch(ids,enemy.getId())>=0;}

boolean named(Monster enemy,String target){return versionOf(enemy.getLowerName(),target);}

/** The name equals the base or is the base followed by a parenthesised version, without building strings. */
boolean versionOf(String name,String base){return name.startsWith(base)&&(name.length()==base.length()|| name.startsWith(" (",base.length()));}

boolean tekton(Monster m){return m.getId()==7540|| between(m,7543,7545)|| named(m,"tekton");}

boolean crystal(Monster enemy){return enemy.getId()==7568|| named(enemy,"glowing crystal");}

private boolean between(Monster m,int first,int last){int id=m.getId();
	return id>=first&& id<=last;}

boolean guardian(Monster m){return between(m,7569,7572);}

boolean zulrah(Monster m){return between(m,2042,2044)|| named(m,"zulrah");}

boolean seren(Monster m){return between(m,8917,8920)|| named(m,"fragment of seren");}

boolean iceDemon(Monster m){return between(m,7584,7585)|| named(m,"ice demon");}

boolean corp(Monster enemy){return enemy.getId()==319|| named(enemy,"corporeal beast");}

boolean gemstoneCrab(Monster enemy){return enemy.getId()==14779|| named(enemy,"gemstone crab");}

boolean hueyTail(Monster enemy){return enemy.getId()==14014|| named(enemy,"the hueycoatl")&& enemy.getLowerName().contains("tail");}

/** Leaf-bladed, broad or Magic Dart attacks only: leafy, kurask and turoth. */
boolean leafy(Monster enemy){return enemy.hasAttribute("leafy")|| named(enemy,"kurask")|| named(enemy,"turoth");}

boolean verzikP1(Monster enemy){return in(VERZIK_P1,enemy)|| named(enemy,"verzik vitur")&& enemy.getLowerName().contains("(phase 1)");}

boolean tormented(Monster enemy){return between(enemy,13599,13606)|| named(enemy,"tormented demon");}

/** An "(unshielded)" variant, or the Boss phase option on the spawn variants the Wiki lists. */
boolean unshielded(Monster enemy){return tormented(enemy)&&(enemy.getLowerName().contains("(unshielded)")|| Rules.phase(enemy,Phase.TD_UNSHIELDED));}

boolean demonbane(Outfit kit){var type=kit.getStyle().type;
	if(type==Style.Type.MAGIC)return spell(kit).contains("demonbane");
	String weapon=lower(kit.getWeapon());
	if(type==Style.Type.RANGED)return weapon.startsWith("scorching bow");
	return DEMONBANE_MELEE.get(weapon,0)>0;}

boolean abyssal(Outfit kit){return kit.getStyle().isMelee()&& ABYSSAL_WEAPONS.matches(lower(kit.getWeapon()));}

String lower(Gear item){if(item==null)return "";
	String name=item.getLowerCombatName();
	return name.startsWith("corrupted ")&& item.isDmmEquipment()?name.substring(10):name;}

/** Two detail notes joined by "; ", skipping a missing one. */
String join(String first,String second){return first==null?second:second==null?first:first+"; "+second;}

String spell(Outfit kit){return kit.getSpell()==null?"":kit.getSpell().getLowerName();}

Rule rule(Monster enemy,Outfit kit){return rule(enemy,kit,Weapons.classOf(kit.getStyle()));}

/** Mitigation for a hit of the given class, such as Voidwaker's magical special attack. */
Rule rule(Monster enemy,Outfit kit,Combat cls){var base=baseRule(enemy,kit,cls);
	int id=enemy.getId();
	Integer armour=enemy.getFlatArmour();
	int flat=id==16640?Rules.borkArmour(enemy.getPhase(),cls):cls==MAGIC?0:armour!=null?armour:id==13011?-2:id==13013?-5:id==13012?enemy.getLowerName().contains("clone")?4:6:Rules.eclipseClone(enemy)?4:0;
	boolean pillar=Rules.phase(enemy,Phase.HUEYCOATL_PILLAR);
	if(flat==0&&!pillar)return base;
	// Distinct keys for each armour value with and without the pillar buff.
	return base.derived.computeIfAbsent(flat*2+(pillar?1:0),key->{String detail=base.detail;
		if(pillar)detail=join(detail,"Pillar: damage x1.3 per hit");
		if(flat!=0)detail=join(detail,"Flat armour: "+flat+" per hit");
		return new Rule(base.numerator,base.divisor,base.positiveMinimum,base.limit,base.offset,base.reroll,detail,flat,base.outputMinimum,pillar).tabulated();});}

private Rule baseRule(Monster enemy,Outfit kit,Combat cls){String weapon=lower(kit.getWeapon());
	if(hueyTail(enemy)){var bonuses=Calc.Bonuses.of(kit);
		boolean crush=kit.getStyle().type==Style.Type.CRUSH&& bonuses.crush>bonuses.stab&& bonuses.crush>bonuses.slash;
		return crush?HUEY_CRUSH:SpellRules.element(kit.getSpell()).equals("earth")?HUEY_EARTH:HUEY_OTHER;}
	if(cls==MAGIC&&(in(TOTEMS,enemy)|| named(enemy,"nightmare totem")|| named(enemy,"phosani's nightmare totem")))return TOTEM;
	if(zulrah(enemy))return ZULRAH;
	if(seren(enemy))return SEREN;
	if(verzikP1(enemy)&&!weapon.equals("dawnbringer"))return cls==MELEE?VERZIK_MELEE:VERZIK_OTHER;
	if(cls==MAGIC&& tekton(enemy))return TEKTON;
	if(cls==MAGIC&& crystal(enemy))return THIRD;
	if(iceDemon(enemy)&&!(cls==MAGIC&& spell(kit).startsWith("fire "))&&!demonbane(kit))return THIRD;
	if(tormented(enemy)&&!unshielded(enemy)&&!demonbane(kit)&&!abyssal(kit))return TD_SHIELD;
	if(Rules.phase(enemy,Phase.ABYSSAL_SIRE_TRANSITION))return SIRE_TRANSITION;
	if(corp(enemy)){boolean stab=kit.getStyle().type==Style.Type.STAB;
		boolean suitable=cls==MAGIC|| stab&&(weapon.startsWith("osmumten's fang")|| kit.getWeapon().getSubcategory().equals("polearm")|| weapon.contains("spear")&&!weapon.startsWith("blue moon spear"));
		return suitable?NONE:HALF;}
	if(named(enemy,"slagilith")&&!kit.getWeapon().getSubcategory().equals("pickaxe"))return THIRD;
	if(named(enemy,"zogre")|| named(enemy,"skogre")|| named(enemy,"slash bash")){if(spell(kit).equals("crumble undead"))return HALF;
		return cls==RANGED&& weapon.equals("comp ogre bow")&& lower(kit.get(Slot.AMMO)).contains(" brutal")?NONE:QUARTER;}
	if(enemy.hasAttribute("vampyre (t2)")&&!EncounterImmunities.vampyrebane(kit,false))return lower(kit.get(Slot.RING)).equals("efaritay's aid")?HALF:SILVER_CAP;
	int divisor=divisor(enemy,cls);
	return divisor==7?KRAKEN:divisor==3?THIRD:NONE;}

Rule unmitigated(){return NONE;}

/** The encounter-notes.json note under this key (a Phase name or an encounter), or null without one. */
String note(String key){JsonElement note=key==null?null:NOTES.get(key);
	return note==null?null:note.getAsString();}

/**
 * A uniform raw hit is transformed before its mean is calculated: division, then a random cap or
 * reroll, then a phase multiplier, then flat armour. Prefix sums keep searches fast.
 */
@lombok.RequiredArgsConstructor(access=lombok.AccessLevel.PRIVATE) static final class Rule{
private final int numerator, divisor;
private final boolean positiveMinimum;
private final int limit, offset;
private final boolean reroll;
final String detail;
private final int flatArmour;
private final boolean outputMinimum, pillar;
private final Map<Integer,Rule> derived=new java.util.concurrent.ConcurrentHashMap<>();
private final double[] sums=new double[513];

/** Every new Rule must call this after construction. Its prefix sums depend on all phase and armour fields. */
private Rule tabulated(){for(int hit=0;hit<sums.length-1;hit++)sums[hit+1]=sums[hit]+mean(hit);
	return this;}

private long scaled(long hit){long scaled=hit*numerator/divisor;
	return positiveMinimum&& hit>0?max(1,scaled):scaled;}

/** Phase multiplier and armour for one capped outcome. Flat armour applies per outcome, not to a mean. */
private double finish(long hit,boolean armour){long value=pillar?hit*13/10:hit;
	return outputMinimum?max(1,value):max(0,value-(armour?flatArmour:0));}

/** Mean for an inaccurate hitsplat that still deals damage: flat armour only reduces accurate hits. */
double meanInaccurate(long raw){return mean(raw,false);}

double mean(long raw){return mean(raw,true);}

private double mean(long raw,boolean armour){long hit=scaled(raw);
	if(limit<0|| reroll&& hit<=limit)return finish(hit,armour);
	double sum=0;
	if(reroll){for(long rerolled=offset;rerolled<=limit;rerolled++)sum+=finish(rerolled,armour);
		return sum/(limit-offset+1.0);}
	if(!outputMinimum&& flatArmour==0&&!pillar)return cappedMean(hit);
	for(long cap=offset;cap<=offset+limit;cap++)sum+=finish(min(hit,cap),armour);
	return sum/(limit+1.0);}

/** Closed form of min(hit, cap) averaged over a uniform cap in [offset, offset + limit]. */
private double cappedMean(long hit){long upper=offset+limit;
	if(hit>=upper)return(offset+upper)/2.0;
	if(hit<=offset)return hit;
	long smaller=hit-offset;
	return(smaller*(offset+hit-1)/2.0+(upper-hit+1)*hit)/(limit+1.0);}

int maximum(long raw){long hit=scaled(raw);
	long capped=limit<0?hit:min(hit,reroll?limit:offset+limit);
	return(int)finish(capped,true);}

double missDamage(){return outputMinimum?finish(1,true):0;}

double average(long minimum,long maximum){if(this==NONE)return(minimum+maximum)/2.0;
	if(minimum>=0&& maximum<sums.length-1)return(sums[(int)maximum+1]-sums[(int)minimum])/(maximum-minimum+1.0);
	double sum=0;
	for(long hit=minimum;hit<=maximum;hit++)sum+=mean(hit);
	return sum/(maximum-minimum+1.0);}}

}

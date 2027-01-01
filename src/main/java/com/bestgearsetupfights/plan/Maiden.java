package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** The Maiden freezer's Ancient Magicks switch. See the Wiki's Freezing Nylocas Matomenos table. */
public final class Maiden{
public static final String TARGET="nylocas matomenos (normal mode maiden)";

private static final Set<String> AREA=Set.of("ice barrage","ice burst");

private Maiden(){}

/** Search for both damage and accuracy pieces. A powered attack is never a freeze. */
static List<Setup> search(EngineAccess engine,Limits limits,BooleanSupplier abort){Set<String> ice=new HashSet<>();
	for(Spell s:SpellRules.autocastSpells(engine.getData(),engine.getMagic(),engine.getMonster(),limits))if(s.getLowerName().startsWith("ice "))ice.add(s.getLowerName());
	if(ice.isEmpty())return List.of();
	// Blitz can outdamage Burst on one crab, but it cannot freeze the stack.
	if(!Collections.disjoint(ice,AREA))ice.retainAll(AREA);
	Set<Integer> excluded=new HashSet<>(limits.getExcluded());
	for(Gear w:engine.getData().getItems(Slot.WEAPON))if(Weapons.isPoweredStaff(w)||"salamander".equals(w.getSubcategory()))excluded.add(w.getId());
	List<Setup> found=new ArrayList<>();
	for(var mode:List.of(CalcMode.DPS,CalcMode.ACCURACY)){Limits only=limits.toBuilder().killSpecials(false).calcMode(mode).excluded(excluded).spellFilter(SpellFilter.of(Set.of(),ice)).build();
		for(Setup s:engine.optimizer(only).optimize(Combat.MAGIC,abort,f->{}))
			if(cast(s.getLoadout())&&!found.contains(s))found.add(s);}
	return found;}

static boolean cast(Outfit o){return o.getSpell()!=null && o.getSpell().getLowerName().startsWith("ice ");}

static String name(Outfit o,Slot slot){return o.get(slot)==null?"":o.get(slot).getLowerCombatName();}

static int bonus(Outfit o){int sum=0;
	for(Slot s:Slot.values())if(o.get(s)!=null)sum+=o.get(s).getMagicBonus();
	return sum;}

static int minimum(Outfit o,EngineAccess engine){var p=engine.getPrayers().get(Combat.MAGIC);
	return minimum(o,engine.getLevels().getMagic(),engine.getMagic(),p==null?0:p.getAccuracyPercent());}

/** Round after prayer, then Void, before adding nine. The threshold uses unboosted Magic. */
static int minimum(Outfit o,int base,int boosted,double prayer){int effective=level(o,boosted,prayer)*(name(o,Slot.WEAPON).startsWith("ice ancient sceptre")?11:10);
	return((base+9)*2040+effective-1)/effective-64;}

static int level(Outfit o,int boosted,double prayer){int level=(int)(boosted*(100+prayer)/100);
	if(name(o,Slot.HEAD).startsWith("void mage helm")&& name(o,Slot.HANDS).startsWith("void knight gloves")&& name(o,Slot.BODY).matches("(elite void|void knight) top.*")
		&& name(o,Slot.LEGS).matches("(elite void|void knight) robe.*"))level=level*29/20;
	return level+9;}

/** Preserve the real combat times. Only the gear search ranks a shortfall ahead of damage. */
static double rate(Outfit o,EngineAccess engine,boolean planning,FightChoices c){if(!cast(o)||!engine.protectedSetup(o))return 0;
	int missing=minimum(o,engine)-bonus(o);
	if(planning&&missing>0)return 0.01/(1+missing);
	return stats(o,engine,c).getDps();}

static Dps stats(Outfit o,EngineAccess engine,FightChoices c){var hit=engine.stats(o);
	// Solo covers the stack plus three isolated crabs. Only the stack receives splash damage.
	int n=hit.getTargetsHit();
	if(n>1&&c.setting("Crabs")==2)hit=hit.withDamageRates((n+3)/(n/hit.getDps()+3/hit.getPrimaryDps()),hit.getPrimaryDps());
	if(hit.getAccuracy()<=0||bonus(o)<minimum(o,engine))return hit;
	double a=hit.getAccuracy();
	return hit.toBuilder().accuracy(1).dps(hit.getDps()/a).primaryDps(hit.getPrimaryDps()/a).averageHit(hit.getAverageHit()/a).build();}

public static String summary(FightPlanner.Row row){var o=row.outfit;
	if(o==null||!cast(o)||!Double.isFinite(row.seconds))return Fights.tip("noFreeze");
	int needed=minimum(o,row.searched.engine);
	return(AREA.contains(o.getSpell().getLowerName())?"":"Single target only. ")+"Magic attack "+bonus(o)+" / "+needed+" required. "+(bonus(o)>=needed?"Guaranteed freeze.":"Freeze can miss.");}}

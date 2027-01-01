package com.bestgearsetupfights.calc;

import com.bestgearsetupfights.data.*;

/** Sustained damaging enchanted-bolt effects, including miss procs and per-hit encounter caps. */
final class Bolts{

private Bolts(){}

static Result calculate(Outfit l,Context ctx,Mitigation.Rule rule,double accuracy,long min,long max){String ammo=Mitigation.lower(l.get(Slot.AMMO));
	if(!ammo.endsWith("(e)"))return null;
	var monster=ctx.monster;
	boolean zcb=Mitigation.lower(l.getWeapon()).startsWith("zaryte crossbow");
	// The Zaryte crossbow special guarantees the effect on every accurate hit; misses keep the usual chance.
	boolean guaranteed=zcb&& ctx.modifiers.specialAttack;
	double diary=ctx.modifiers.kandarinDiary?1.1:1;
	double normal=Effects.average(rule,l,ctx,min,max);
	int normalMax=Effects.maximum(rule,l,ctx,max);
	double chance, hit;
	// Expected effect damage when it procs on a miss; negative when misses cannot proc.
	double miss;
	boolean missBecomesAccurate=false;
	int peak, hp=ctx.modifiers.targetHp(monster);
	if(ammo.startsWith("ruby ")&& ctx.modifiers.playerHp(ctx.levels)>=10){
		// The Gemstone Crab has no killable health pool, but Blood Forfeit treats it as 300 HP.
		int rubyHp=Mitigation.gemstoneCrab(monster)?300:hp;
		if(rubyHp<=0)return null;
		chance=0.06*diary;
		int damage=Math.min(500,rubyHp)*(zcb?22:20)/100;
		// Corp's reduction precedes ruby replacement, so ruby effect damage bypasses it.
		Mitigation.Rule rubyRule=Mitigation.corp(monster)?Mitigation.unmitigated():rule;
		hit=rubyRule.mean(Math.max(1,damage));
		miss=hit;
		missBecomesAccurate=true;
		peak=rubyRule.maximum(Math.max(1,damage));
	}else if(ammo.startsWith("diamond ")){chance=0.10*diary;
		long effectRoll=max*(zcb?126:115)/100;
		hit=HitDamage.average(rule,0,effectRoll);
		miss=hit;
		missBecomesAccurate=true;
		peak=rule.maximum(effectRoll);
	}else if(ammo.startsWith("onyx ")&&!monster.hasAttribute("undead")){chance=0.11*diary;
		long effectRoll=max*(zcb?132:120)/100;
		hit=HitDamage.average(rule,0,effectRoll);
		miss=-1;
		peak=rule.maximum(effectRoll);
	}else{int bonus;
		boolean missProc;
		if(ammo.startsWith("opal ")){chance=0.05*diary;
			bonus=ctx.ranged/(zcb?9:10);
			missProc=true;
		}else if(ammo.startsWith("pearl ")){chance=0.06*diary;
			int divisor=monster.hasAttribute("fiery")?15:20;
			bonus=ctx.ranged/(zcb?divisor-2:divisor);
			missProc=true;
		}else if(ammo.startsWith("dragonstone ")&&!monster.hasAttribute("dragon")&&!monster.hasAttribute("fiery")&&!monster.hasAttribute("dragonfire immune")){chance=0.06*diary;
			bonus=ctx.ranged*2/(zcb?9:10);
			missProc=false;
		}else{return null;}
		hit=HitDamage.average(rule,min,max,h-> Effects.damage(l,ctx,h)+bonus);
		// A miss that procs stays inaccurate, so flat armour does not reduce it.
		miss=missProc?rule.meanInaccurate(bonus):-1;
		peak=rule.maximum(Effects.damage(l,ctx,max)+bonus);}
	double onHit=guaranteed?1:chance;
	double average=accuracy*(onHit*hit+(1-onHit)*normal)+(miss>=0?(1-accuracy)*chance*miss:0);
	double accurate=missBecomesAccurate?accuracy+(1-accuracy)*chance:accuracy;
	return new Result(average,Math.max(normalMax,peak),accurate,String.format(java.util.Locale.ROOT,"%s: %s proc%s",ammo,guaranteed?"guaranteed on hit":String.format(java.util.Locale.ROOT,"%.1f%%",chance*100),hp>0?"; target HP "+hp:""));}

@lombok.Value static class Result{
double average;
int maximum;
double accuracy;
String detail;}}

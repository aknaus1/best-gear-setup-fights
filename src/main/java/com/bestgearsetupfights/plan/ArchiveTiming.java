package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.EngineAccess;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.data.Combat;
import java.util.List;
import java.util.Set;

/** Pre-raid estimates only. All work is already divided between players.
 * Guide: https://tonsofxp.com/blog/osrs-fractured-archive-raids-4-guide
 */
final class ArchiveTiming{
static final Set<String> MOVING=Set.of("Flying","Grounded","Moia","The Blade","P4 airborne");
static final double WINDOW=34*.6;
double shield,credit,swords;
int dodges,ancient,censer;

ArchiveTiming(String name,FightChoices c,double[] work){
	switch(name){
		case "Archive Guardian":
			if(work.length<2)break;
			// Keep the final 33% airborne. One shield break before each grounded window.
			shield=work[0]/2;
			work[0]=shield*Math.max(0,1-.4*c.cox("Inerts"))+.33*work[1];
			work[1]*=.67;
			break;
		case "Ocellus":
			if(work.length<5)break;
			// Convert at 50% to the first 10% of full HP, then 25% until P3.
			credit=.25*work[1]+Math.min(.25*work[1],.05*work[2]/.75);
			censer=c.cox("Censer");
			ancient=c.cox("Ancient")*50;
			break;
		case "Ezekiel":
			dodges=c.cox("Dodges")*5;
			if(work.length>1)swords=work[1];}}

boolean matches(Outfit o){return censer!=0&&EngineAccess.classOf(o)==(censer==1?Combat.MELEE:Combat.RANGED);}

void describe(double[] times,int party,List<String> notes){
	if(swords>0&&Double.isFinite(times[1]))notes.add(times[1]>2*14*.6?
		"Charging may exceed 14 ticks per sword. The estimate assumes both hit and stun.":"Assumes two charged swords hit and stun. No bonus attacks counted.");
	if(shield>0&&Double.isFinite(times[0]+times[1]))notes.add("Estimated downs to enrage: "+(int)Math.ceil(times[1]/WINDOW)+" (34 ticks each).");
	if(credit>0&&Double.isFinite(times[1])&&Double.isFinite(times[2]))notes.add("Blade credit: "+Math.round(credit*party)+" team damage to P3.");}
}

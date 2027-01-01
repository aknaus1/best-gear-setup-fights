package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.Slot;
import java.util.*;
import lombok.RequiredArgsConstructor;

/**
 * Estimate exposures for an equal share of the Warden's scaled HP (already divided by five).
 * See https://oldschool.runescape.wiki/w/Core . Only the HP at ejection determines that
 * window's length. A weapon may attack on the last tick regardless of its cooldown.
 */
@RequiredArgsConstructor
final class Core{
private final FightPlan.Model model;
final int index;
private final double hp;
private final Map<Outfit,Dps> hits=new HashMap<>();
private final Map<Outfit,double[]> specials=new HashMap<>();
// The initial gear search compares one outfit at a time, with no usable shield timings
// for a melee candidate. Replace this rough extra-break penalty once the kit is packed.
private double shield=20;
private int shields=2;
private int finish;
private String name;
/** Time of the first retraction for Death Charge, if a second exposure is needed. */
double retract;

/** Price additional downs from the planned shields. Check the actual packed melee weapons, including locks and picks. */
void prepare(FightPlan.Plan plan,List<Outfit> kit,int limit){shields=0;
	shield=0;
	for(int i=0;i<index;i++){if(model.shield(i)&&plan.getSeconds()[i]<1e8){shield+=plan.getSeconds()[i];
			shields++;}}
	if(shields>0)shield/=shields;
	else{
		// A core-only recalculation contains no shield rows. The first window is open.
		shields=1;
		shield=20;}
	var used=plan.used.get(index);
	if(used.getStyle()==null||!used.getStyle().isMelee())return;
	for(var item:kit){if(item.getWeapon()==null|| item.getStyle()==null||!item.getStyle().isMelee())continue;
		var o=FightPlan.switchTo(used,item,Set.of(Slot.WEAPON),model.locked());
		if(o==null|| plan.switches(o).size()>limit|| model.dps(o,index,Specials.NONE)<=0)continue;
		int hit=model.stats(o,index).getMaxHit();
		if(hit>finish){finish=hit;
			name=item.getWeapon().getName();}}}

/** Estimate the final partial interval to preserve the ranking of equal swing counts. */
double time(Outfit used,List<FightPlan.Spec> specs,List<String> notes,List<Double> bursts){retract=Double.POSITIVE_INFINITY;
	var normal=hits.computeIfAbsent(used,o-> model.stats(o,index));
	if(hp<=0|| normal.getAttackSpeedTicks()<=0|| normal.getAverageHit()<=0)return 1e9;
	double left=hp,seconds=0;
	int downs=0,next=0,uses=0;
	boolean finished=false;
	StringJoiner counts=notes==null?null:new StringJoiner("/");
	while(left>0){
		// Bound very inaccurate off-style candidates.
		if(downs>=100)return 1e9;
		int ticks=window(left,hp),attacks=0;
		if(downs==1)retract=seconds;
		if(downs++>=shields)seconds+=shield;
		while(ticks>0&& left>0){int speed=normal.getAttackSpeedTicks()+(model.toa().contains(Toa.SLOW)?1:0);
			double damage=normal.getAverageHit();
			while(next<specs.size()&& specs.get(next).getPhase()!=index)next++;
			if(next<specs.size()){var spec=specs.get(next);
				var hit=specials.computeIfAbsent(spec.getHeld(),o-> model.spec(o,index,Specials.NONE));
				if(hit[1]<=0|| hit[0]<=0)return 1e9;
				if(bursts!=null)bursts.add(seconds+(downs>1&& shields==2?shield:0));
				speed=Math.max(1,(int)Math.round(hit[0]/0.6));
				damage=hit[1];
				if(++uses==spec.getUses()){next++;
					uses=0;}
			// Substitute a stronger final swing only when another normal attack cannot fit.
			}else if(speed>=ticks&& finish>damage&& left>damage){damage=finish;
				finished=true;}
			attacks++;
			seconds+=Math.min(ticks,speed)*0.6*Math.min(1,left/damage);
			left-=damage;
			if(left<1e-7)left=0;
			ticks-=speed;}
		if(counts!=null)counts.add(""+attacks);}
	if(notes!=null)notes.add("Core estimate: "+downs+" down, "+counts+" attacks by down."+(specs.stream().anyMatch(s->s.getPhase()==index)?" Specials first.":"")+(finished?" Finish full windows with "+name+".":""));
	return seconds;}

double duration(double seconds){return seconds+(shields==2?shield:0);}

static int window(double left,double hp){return left*5>=hp*4?21:left*5>=hp*3?29:37;}}

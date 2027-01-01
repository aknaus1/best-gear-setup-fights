package com.bestgearsetupfights.supplies;

import com.bestgearsetupfights.plan.*;
import com.bestgearsetupfights.account.*;
import java.util.*;
import lombok.*;
import static com.bestgearsetupfights.supplies.Supplies.*;

/** Prayer from the bank, including Entry mode refills after each boss. */
@RequiredArgsConstructor public enum RaidPrayer{
TOA("last ghost before Wardens","Wardens"),TOB("chest after Bloat","Nylocas"),TFA("quartermaster after room 3","Dagon'hai");

@Getter private final String stop;
private final String boss;

/** The resupply planned for this raid, or null for fights without a known cutoff. */
public static RaidPrayer forPlan(FightPlanner.Result plan){var f=plan.fight;
return f.is("toa")?TOA:f.is("tob")?TOB:f.is("tfa")?TFA:null;}

/** Sum the selected rooms before resupply, rounding to bottles only once for the whole route. */
public List<Supply> restores(FightPlanner.Result plan,Account account,java.util.function.ToDoubleFunction<FightPlanner.Result> points){
// The first room after resupply in catalog order, even when that room is skipped.
var rooms=plan.fight.groups;
long end=rooms.stream().takeWhile(r->!r.label.equals(boss)).count();
int level=account.levels.prayer;
double drain=0;
for(var room:plan.groups)if(rooms.indexOf(room.group)<end){double cost=points.applyAsDouble(room);
	if(this==TOB&&room.rows.stream().anyMatch(r->r.searched!=null&&r.engine().monster.getLowerName().contains("(entry")))drain=Math.max(level,drain)+Math.max(0,cost-level);
	else drain+=cost;}
if(this==TOB&&!plan.supplies.isEmpty()){
	// The first supply is always the brew reserve. Bring a restore per three brews even on a short route.
	int bottles=(plan.supplies.get(0).getCount()+2)/3;
	return List.of(new Supply(SUPER_RESTORE,BoostAccess.doseIds(3024),Math.max(bottles,(int)Math.ceil((drain-level)/(4.0*(8+level/4))))));}
// Budget Tumeken's Light separately from combat before the last ghost.
if(this==TOA&& plan.has(Toa.HEAL))drain+=plan.has(Toa.EXTRA)?100:50;
var out=new ArrayList<Supply>();
addRestores(out,drain,level,account.getHeld().ids::contains);
return out;}}

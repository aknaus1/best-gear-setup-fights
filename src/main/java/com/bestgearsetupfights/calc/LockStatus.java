package com.bestgearsetupfights.calc;

import com.bestgearsetupfights.data.*;
import java.util.*;
import static com.bestgearsetupfights.calc.Mitigation.*;

/** How one slot lock affected a search, in plain words, for the results view. */
@lombok.Value public class LockStatus{

public Slot slot;
public Lock lock;
/** The locked item; null for empty and fill locks, or an id missing from the bundled data. */
public Gear item;
/** Why the lock could not be honoured, or null when it was applied. */
public String problem;
/** What the lock does to the search, or null when it only fixes the slot. */
public String effect;

public boolean isBlocking(){return problem!=null;}

/** Check every lock against the search the optimizer was built for. */
public static List<LockStatus> check(Game data,Optimizer optimizer,Map<Slot,Lock> locks){List<LockStatus> out=new ArrayList<>();
for(var e:locks.entrySet())out.add(check(data,optimizer,e.getKey(),e.getValue()));
return out;}

private static LockStatus check(Game data,Optimizer optimizer,Slot slot,Lock lock){var item=lock.kind==Lock.Kind.ITEM?data.getItem(slot,lock.itemId):null;
String problem=optimizer.getAccess().protectionLockReason(slot,item), effect=null;
if(problem!=null)effect=note("blocked");
else if(lock.kind==Lock.Kind.EMPTY){if(slot==Slot.AMMO)effect=note("no ammo");}else if(lock.kind==Lock.Kind.FILL)effect=note(slot==Slot.SHIELD?"fill shield":"fill");
else{problem=item==null?note("unknown item"):slot==Slot.WEAPON?optimizer.weaponLockReason(item):optimizer.getAccess().unusableReason(item);
 if(problem!=null)
  effect=slot==Slot.WEAPON?note("blocked"):slot==Slot.AMMO?note("ammo blocked"):"The "+slot.displayName.toLowerCase(Locale.ROOT)+" slot is left empty.";
 else if(slot==Slot.SHIELD)effect=note("no two hand");
 else if(slot==Slot.WEAPON)effect="Only "+Game.titleCase(item.getName())+" is searched.";
 else if(slot==Slot.AMMO)effect="Ammo weapons must fire "+Game.titleCase(item.getName())+".";}
return new LockStatus(slot,lock,item,problem,effect);}}

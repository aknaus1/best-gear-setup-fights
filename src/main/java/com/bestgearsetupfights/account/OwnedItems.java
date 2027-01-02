package com.bestgearsetupfights.account;

import static com.bestgearsetupfights.FightsConfig.GROUP;
import com.bestgearsetupfights.calc.Antifire;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.game.ItemVariationMapping;

/**
 * The items this account holds in the bank, inventory, worn equipment and looting bag, by canonical id, saved per
 * RuneScape profile so the bank is remembered once opened. Searches read the
 * catalogue's gear, earned upgrade bases and boosting potions (hosted searches also use ammo stacks from Best Gear Setup), while
 * trip food is kept separately for display. A deposit or equip arrives as one container event per side, so the combined
 * totals plans read are published only once they agree on two consecutive game ticks.
 */
@javax.inject.Singleton @lombok.RequiredArgsConstructor(onConstructor_=@javax.inject.Inject)
public class OwnedItems{
/** The items marked as owned by hand, kept as a container of their own. */
private static final int MARKED=-1;
private static final List<Integer> CARRIED=List.of(InventoryID.INV,InventoryID.WORN);
/** Containers read, with the profile keys they are saved under. */
private static final Map<Integer,String> KEYS=Map.of(InventoryID.BANK,"ownedBank",InventoryID.INV,"ownedInventory",InventoryID.WORN,"ownedWorn",InventoryID.LOOTING_BAG,"ownedLootingBag",MARKED,"ownedMarked");

private final net.runelite.client.config.ConfigManager configManager;
private final net.runelite.client.game.ItemManager itemManager;

/** Owned ids with their reviewed equivalent charge states, and the stacks held per canonical id. */
@lombok.Value public static class Snapshot{
public static final Snapshot EMPTY=of(Map.of());
public Set<Integer> ids;
public Map<Integer,Long> quantities;

public static Snapshot of(Map<Integer,Long> quantities){return new Snapshot(expand(quantities.keySet()),Map.copyOf(quantities));}}

/** Each container's stacks, by container id. Client thread. */
private final Map<Integer,Map<Integer,Long>> containers=new HashMap<>();
private volatile Snapshot owned=Snapshot.EMPTY,carried=Snapshot.EMPTY;
/** Totals seen on the previous tick; published when the next tick sees them again. Client thread. */
private Map<Integer,Long> pendingOwned,pendingCarried;
/** Something moved since the totals were combined, and whether they are still unpublished. */
private boolean moved,unsettled;
/** Set once loaded: publishing reads the ownership rules, which load with the bundled data off this thread. */
private volatile boolean ready;
/** Best Gear Setup shows the plan, with its own owned items and marks. */
@lombok.Setter private volatile boolean hosted;
/** Containers saved since the last load. */
private final Set<Integer> saved=new HashSet<>();
/** Whether published ownership includes a settled or saved bank. */
@lombok.Getter private volatile boolean bankKnown;
/** The ids a search asks about, once the catalogue has loaded, and each held id's verdict. */
private volatile Set<Integer> readable;
private volatile Map<Integer,Set<Integer>> verdicts=new ConcurrentHashMap<>();

/** Items checked for ownership, including earned upgrade bases that cannot themselves be equipped. */
public static Set<Integer> readable(Game game){var ids=new HashSet<>(OwnershipRules.upgradeBaseIds());
for(var item:game.allItems()){ids.add(item.getId());
 ids.addAll(item.getVariants());}
// Check ownership only for boosts usable anywhere. Chambers overloads also map to
// the Nightmare Zone overload, so dropping just the raid ids would still change a plan.
for(var skill:List.of("attack","strength","defence","ranged","magic"))
 for(var p:game.getPotions(skill))if(p.getAttributes().isEmpty())ids.add(p.getId());
for(var potion:List.of(Antifire.REGULAR,Antifire.SUPER)){ids.add(potion.itemId);
 ids.add(potion.extendedId);}
return ids;}

private volatile Set<Integer> ammo=Set.of(),foods=Set.of();

/** Remember the actual stack ids that a hosted search may need to price. */
public void catalogue(Game game){var stacks=new HashSet<Integer>();
for(var item:game.allItems())if(com.bestgearsetupfights.calc.Weapons.consumedPerAttack(item)){stacks.add(item.getId());
 stacks.addAll(item.getOwnershipVariants());}
ammo=stacks;
var food=new HashSet<Integer>();
Names.rows("trip foods").forEach(row->food.add(row.getAsJsonArray().get(1).getAsInt()));
foods=food;
catalogue(readable(game));}

/** Any thread, once the ownership rules have loaded: from now on only these ids and their equivalents are kept. */
public void catalogue(Set<Integer> ids){verdicts=new ConcurrentHashMap<>();
readable=Set.copyOf(ids);}

/**
 * Standalone holdings include food and the ids a search asks about, each as one held, so another dose or
 * charge of the same item changes nothing; before the catalogue loads every held id, as the ownership rules can't
 * be asked yet.
 */
public Map<Integer,Long> relevant(Map<Integer,Long> held){var seen=relevant(held,0);
addFood(seen,held);
return seen;}

/** Search inputs only. Keep each ammo stack once, up to the amount priced. */
public Map<Integer,Long> relevant(Map<Integer,Long> held,int count){var ids=readable;
var known=verdicts;
var out=new HashMap<Integer,Long>();
for(int id:held.keySet()){
 if(count>0&&(ids==null||ammo.contains(id)))out.put(id,Math.min(count,held.get(id)));
 else if(ids==null)out.put(id,1L);
 else known.computeIfAbsent(id,i->com.google.common.collect.Sets.intersection(expand(Set.of(i)),ids).immutableCopy()).forEach(seen->out.put(seen,1L));}
return out;}

private void addFood(Map<Integer,Long> out,Map<Integer,Long> items){for(int id:foods)if(items.containsKey(id))out.put(id,1L);}

/** Reload the saved containers of the current profile and publish them. */
public synchronized void load(){containers.clear();
saved.clear();
KEYS.forEach((id,key)->{
 // None saved stays unread, so the first read is saved even when empty: the bank is then known.
 String saved=configManager.getRSProfileConfiguration(GROUP,key);
 if(saved!=null){
  // Marks stay as marked, so taking one back takes it all back.
  containers.put(id,id==MARKED?parse(saved):relevant(parse(saved)));}});
bankKnown=containers.containsKey(InventoryID.BANK);
publish();
ready=true;}

/** Publish the current totals without waiting for them to settle. */
public synchronized void publish(){owned=Snapshot.of(combine(containers.keySet()));
carried=Snapshot.of(combine(CARRIED));
pendingOwned=null;
pendingCarried=null;
moved=!bankKnown&&containers.containsKey(InventoryID.BANK);
unsettled=false;}

/**
 * Client thread: take a container's new contents as a search sees them; saved at once if new, published by
 * {@link #settle()}. Before the catalogue loads all of it is kept and saved, so {@link #load()} reads it back.
 */
public synchronized void onContainerChanged(int id,net.runelite.api.ItemContainer container){String key=KEYS.get(id);
if(key==null)return;
var items=new HashMap<Integer,Long>();
for(var item:container.getItems()){int raw=item.getId();
 // A bank placeholder has quantity 0 and its own id, which canonicalize would map to the real item.
 if(raw>0&&item.getQuantity()>0&&itemManager.getItemComposition(raw).getPlaceholderTemplateId()==-1)items.put(itemManager.canonicalize(raw),1L);}
if(id==InventoryID.BANK&&!containers.containsKey(id))pendingOwned=null;
var seen=relevant(items);
boolean changed=!seen.equals(containers.put(id,seen));
// Saved whole and read through the catalogue, so gear a data update adds is found in it: when what a search sees
// changed, and on the first read since a load, whose save an older catalogue may have cut.
if(changed||saved.add(id))save(key,items);
moved |=changed;}

/** Written only when it differs from what the profile holds. */
private void save(String key,Map<Integer,Long> items){String value=format(items);
if(!value.equals(configManager.getRSProfileConfiguration(GROUP,key)))configManager.setRSProfileConfiguration(GROUP,key,value);}

/** Client thread, once per game tick: publish totals unchanged since the last tick. Returns whether any were. */
public synchronized boolean settle(){if(!ready||!moved&&!unsettled)return false;
unsettled=moved;
moved=false;
var total=combine(containers.keySet());
var held=combine(CARRIED);
var before=owned;
boolean known=bankKnown;
Snapshot carriedBefore=carried;
if(total.equals(pendingOwned)){
 if(!total.equals(owned.quantities))owned=Snapshot.of(total);
 bankKnown=containers.containsKey(InventoryID.BANK);}
if(held.equals(pendingCarried)&&!held.equals(carried.quantities))carried=Snapshot.of(held);
pendingOwned=total;
pendingCarried=held;
return known!=bankKnown||before!=owned||carriedBefore!=carried;}

/** Where an item is held, in the order a result names the places. */
private static final Map<Integer,String> PLACES=com.google.common.collect.ImmutableMap.of(
 InventoryID.WORN,"Equipment",InventoryID.INV,"Inventory",InventoryID.BANK,"Bank",InventoryID.LOOTING_BAG,"Looting bag");

/** Whether the item is marked as owned by hand in this plugin; never while Best Gear Setup's marks are in use. */
public synchronized boolean isManual(int itemId){return!hosted&&containers.getOrDefault(MARKED,Map.of()).containsKey(itemId);}

/**
 * Client thread: mark an item as owned by hand, or take the mark back; owned from now on, in every mode but
 * carried only.
 */
public synchronized void setManual(int itemId,boolean owned){var marks=new HashMap<>(containers.getOrDefault(MARKED,Map.of()));
if(owned?marks.put(itemId,1L)==null:marks.remove(itemId)!=null){containers.put(MARKED,marks);
 save(KEYS.get(MARKED),marks);
 publish();}}

/** The places the item, or one of these variants of it, is held. */
public synchronized Set<String> locations(int itemId,Collection<Integer> variants){var out=new LinkedHashSet<String>();
PLACES.forEach((container,name)->{var held=containers.getOrDefault(container,Map.of());
 if(held.containsKey(itemId)||variants.stream().anyMatch(held::containsKey))out.add(name);});
return out;}

/** What a plan of this mode may use: the carried containers alone for Inventory + equipped only. */
public Snapshot capture(SearchMode mode){return mode==SearchMode.INVENTORY_ONLY?carried:owned;}

/** Add food to the settled gear without invalidating a search when food changes. */
public synchronized Snapshot withFood(SearchMode mode){var total=new HashMap<>(capture(mode).quantities);
for(int slot:mode==SearchMode.INVENTORY_ONLY?CARRIED:containers.keySet())
 addFood(total,containers.getOrDefault(slot,Map.of()));
return Snapshot.of(total);}

private Map<Integer,Long> combine(Collection<Integer> ids){var total=new HashMap<Integer,Long>();
for(int id:ids)containers.getOrDefault(id,Map.of()).keySet().forEach(item->total.put(item,1L));
total.keySet().removeAll(foods);
return total;}

public static long add(long a,long b){long sum=a+b;
return sum<0?Long.MAX_VALUE:sum;}

/** Exact holdings plus the reviewed charge states that count as the same item. */
public static Set<Integer> expand(Set<Integer> held){var all=new HashSet<>(held);
for(int id:held)for(int variant:ItemVariationMapping.getVariations(ItemVariationMapping.map(id)))
 if(OwnershipRules.equivalent(id,variant)&&ItemCosts.equivalent(id,variant))all.add(variant);
return Collections.unmodifiableSet(all);}

/** In item id order, so the same contents always give the same string. */
static String format(Map<Integer,Long> items){var out=new StringJoiner(",");
new TreeMap<>(items).forEach((id,n)->out.add(id+":"+n));
return out.toString();}

static Map<Integer,Long> parse(String value){var out=new HashMap<Integer,Long>();
if(value!=null)for(var part:value.split(",")){var fields=part.split(":",2);
 try{long qty=fields.length>1?Long.parseLong(fields[1].trim()):1;
  if(qty>0)out.merge(Integer.parseInt(fields[0].trim()),qty,OwnedItems::add);}catch(NumberFormatException ignored){
  // skip a corrupt entry
  }}
return out;}}

package com.bestgearsetupfights.plan;

import com.google.gson.*;
import java.util.*;

/**
 * How a raid's rooms may be laid out, from its {@code layout} in raids.json: {@code order} lets its rooms be
 * rearranged, {@code remove} left out and put back, {@code fixed} names the rooms that keep their place,
 * {@code together} lists rooms that move as one (a path's puzzle and boss), and {@code pick} lists rooms of which one
 * is fought. Rooms are group indices; an order names every group once.
 */
@lombok.Value public class Layout{
public static final Layout NONE=new Layout(false,false,Set.of(),List.of(),List.of());

public boolean ordered;
public boolean removable;
public Set<Integer>fixed;
List<List<Integer>>together;
public List<List<Integer>>picks;

/** Whether the layout leaves anything to choose. */
public boolean isEditable(){return ordered||removable||!picks.isEmpty();}

/** The rooms that move with this one, itself included, in catalog order. */
public List<Integer>unit(int group){return within(together,group,List.of(group));}

/** The rooms this one is picked from, or null when it is always fought. */
public List<Integer>pick(int group){return within(picks,group,null);}

private static List<Integer>within(List<List<Integer>>lists,int group,List<Integer>none){return lists.stream().filter(list->list.contains(group)).findFirst().orElse(none);}

/**
 * Every group once: the fixed in their catalog places and the others in the stored order, those it lacks last,
 * each beside the rooms it moves with.
 */
public List<Integer>order(List<Integer>stored,int size){return order(stored,size,List.of());}

List<Integer>order(List<Integer>stored,int size,List<Integer>started){var moving=new LinkedHashSet<Integer>();
var wanted=new ArrayList<>(started);
if(ordered)wanted.addAll(stored);
for(int g=0;g<size;g++)wanted.add(g);
for(int g:wanted){if(g>=0&&g<size&&!fixed.contains(g))moving.addAll(unit(g));}
var next=moving.iterator();
var order=new ArrayList<Integer>();
for(int g=0;g<size;g++)order.add(fixed.contains(g)?g:next.next());
return order;}

/**
 * The order with a room, and those it moves with, moved to before another; after every other room that may move
 * when that one keeps its place or is no room. The same order when the room doesn't move.
 */
public List<Integer>before(List<Integer>order,int group,int target){var units=units(order);
var unit=unit(group);
if(!ordered||unit.equals(unit(target))||!units.remove(unit))return order;
int at=units.indexOf(unit(target));
units.add(at<0?units.size():at,unit);
var stored=new ArrayList<Integer>();
units.forEach(stored::addAll);
return order(stored,order.size());}

/** Zero-based position among included rooms or paths. A shared path counts once even with its puzzle skipped. */
public int place(List<Integer>order,int group,Set<Integer>excluded){return units(order,excluded).indexOf(unit(group));}

/** Distinct moving paths in layout order, or all included paths for position labels. */
private List<List<Integer>>units(List<Integer>order){return units(order,fixed);}

private List<List<Integer>>units(List<Integer>order,Set<Integer>excluded){var paths=new LinkedHashSet<List<Integer>>();
for(int g:order)if(!excluded.contains(g))paths.add(unit(g));
return new ArrayList<>(paths);}

/** The rooms left out, with one room in of each the raid has a choice of: the first not left out, else its first. */
public Set<Integer>excluded(Set<Integer>stored){var out=new TreeSet<>(stored);
for(var pick:picks){int in=pick.stream().filter(g->!stored.contains(g)).findFirst().orElse(pick.get(0));
	out.addAll(pick);
	out.remove(in);}
return Collections.unmodifiableSet(out);}

/** One stable key per path that still has a room in the plan. */
List<Integer>includedPaths(List<Integer>order,Set<Integer>excluded){var paths=new ArrayList<Integer>();
for(var path:units(order)){if(!excluded.containsAll(path))paths.add(path.get(0));}
return paths;}

/** All path permutations or combinations of boss picks, catalog first for ties. */
List<FightChoices>alternatives(Fights.Fight fight,FightChoices base){var options=new ArrayList<FightChoices>();
if(ordered){
	// Preserve the existing tie order while comparing only the unplayed part of the route.
	var open=includedPaths(base.order(fight),Set.of());
	open.removeAll(base.started);
	for(var rest:com.google.common.collect.Collections2.orderedPermutations(open,Comparator.comparingInt(open::indexOf))){
		var route=new ArrayList<>(base.started);
		route.addAll(rest);
		options.add(base.withOrder(route));}
	options.removeIf(route->base.requiredSalts.stream().anyMatch(g->!base.started.contains(g)&&!route.handsOut(fight,g)));
	return options;}
options.add(base);
for(var pair:picks){var next=new ArrayList<FightChoices>();
	for(var option:options){for(int chosen:pair){var picked=option;
			for(int room:pair)picked=picked.withIncluded(room,room==chosen);
			next.add(picked);}}
	options=next;}
return options;}

/** A raid's layout from raids.json, its rooms named by their groups' labels. */
static Layout parse(String raid,JsonObject json,List<Fights.Group>groups){if(json==null)return NONE;
var labels=new ArrayList<String>();
groups.forEach(group->labels.add(group.label));
var layout=new Layout(flag(json,"order"),flag(json,"remove"),json.has("fixed")?new TreeSet<>(rooms(raid,json.getAsJsonArray("fixed"),labels)):Set.of(),lists(raid,json,"together",labels),lists(raid,json,"pick",labels));
var listed=new HashSet<Integer>();
for(var lists:List.of(layout.together,layout.picks)){for(var list:lists){for(int g:list){if(!listed.add(g)||layout.fixed.contains(g))throw new IllegalStateException(raid+": "+labels.get(g)+" is in its layout twice");}}}
return layout;}

static boolean flag(JsonObject json,String name){return json.has(name)&&json.get(name).getAsBoolean();}

private static List<List<Integer>>lists(String raid,JsonObject json,String name,List<String>labels){var lists=new ArrayList<List<Integer>>();
if(json.has(name))json.getAsJsonArray(name).forEach(list->lists.add(rooms(raid,list.getAsJsonArray(),labels)));
return Collections.unmodifiableList(lists);}

/** The named rooms, in catalog order. */
private static List<Integer>rooms(String raid,JsonArray names,List<String>labels){var rooms=new TreeSet<Integer>();
for(var name:names){int g=labels.indexOf(name.getAsString());
	if(g<0)throw new IllegalStateException(raid+" has no room "+name.getAsString());
	rooms.add(g);}
return List.copyOf(rooms);}}

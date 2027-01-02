package com.bestgearsetupfights.plan;

import static java.lang.Math.*;
import com.bestgearsetupfights.calc.Scaling;
import com.bestgearsetupfights.data.*;
import com.google.gson.*;
import java.util.*;
import lombok.Value;

/**
 * The fights in boss-fights.json. A fight is a list of groups, each planned around one base setup (a boss's
 * phases or targets); a boss fight has one group, a raid (raids.json) one per boss or room.
 */
public final class Fights{
private Fights(){}

public static final JsonObject HELP=Names.load("/com/bestgearsetupfights/help.json");
public static String tip(String key,Object...args){var text=HELP.get(key).getAsString();
return args.length==0?text:String.format(Locale.ROOT,text,args);}

@Value public static class Fight{
	/** The catalog key: the lower-case boss name. */
	public String key;
	public String name;
	/** A short fact shown with the fight, or null. */
	public String note;
	public List<Group> groups;
	/** The raid scaling its targets get (cox, toa, tob or tfa); null for a boss fight. */
	public String raid;
	/** Fought only on a Slayer task, so the slayer helmet always counts. */
	public boolean task;
	/** In the Wilderness, where the Wilderness items risked setting applies. */
	public boolean wilderness;
	/** How a raid's rooms may be laid out. */
	public Layout layout;

	/** Extra encounters can share a planned page or keep the current one without adding work to the plan. */
	public String encounter(String name){var raid=Catalog.RAID_DATA.getAsJsonObject(key);
	var extra=raid==null?null:raid.getAsJsonObject("encounters");
	return extra!=null&&extra.has(name)?extra.get(name).getAsString():name;}

	/** Resolve the search monster without changing saved phase keys. */
	String variant(String name,int mode){if(mode==0||!is("tob"))return name;
		var forms=Catalog.RAID_DATA.getAsJsonObject(key).getAsJsonObject("variants").getAsJsonArray(name);
		return forms==null?name:forms.get(mode-1).getAsString();}

	/** The bundled monster fought last, which a raid is pictured by. */
	public String boss(){var last=groups.get(groups.size()-1).targets;
	return last.stream().filter(t->!t.crystal()).reduce((a,b)->b).orElseThrow().monster;}

	/** Whether the fight's work depends on the party size. */
	public boolean isPartySized(){return raid!=null||groups.stream().flatMap(group->group.targets.stream()).anyMatch(target->target.split||target.hp!=null&&target.hp[1]>0||target.counts!=null);}

	public boolean isRaid(){return raid!=null;}
	public boolean is(String key){return key.equals(raid);}}

@Value public static class Group{
	public String label;
	public List<Target> targets;
	/** The item whose icon stands for the room on a raid's Layout page, or 0. */
	public int icon;
	/** A game sprite instead of an inventory item, or 0. */
	public int sprite;}

/** One phase or target of a fight; work = count × share, the times its hitpoints (or hp) are dealt per kill. */
@Value public static class Target{
	/** Prinkipas appears during Hard Mode waves but has all three styles regardless of role. */
	public boolean wave(){return FightSearch.wave(monster)||label.startsWith("Prinkipas");}

	public String label;
	/** The bundled monster's name. */
	public String monster;
	double work;
	/** The boss state applied to the monster. */
	public Phase phase;
	/** Combat classes that may attack it; empty for any. */
	@lombok.With(lombok.AccessLevel.PRIVATE)public Set<Combat> styles;
	/**
	 * Its health bar: targets with the same one are one NPC, so drains carry over. The catalog's, else null for
	 * several targets (count above 1), which no drain is planned for, the fight for a share below 1, else its own.
	 */
	public String bar;
	/** Damage per count in place of the target's hitpoints: base, per player, from, cap; null for its hitpoints. */
	double[] hp;
	/** The party shares the work. */
	public boolean split;
	/** Times the target is fought per kill, solo. */
	double count;
	/** The count as a team formula like hp's, or null for a fixed count. */
	double[] counts;
	/** Exact NPC forms that select this page before name matching. */
	public Set<Integer> forms;

	/** Times the target is fought per kill, for this party size. */
	public double count(int party){if(forms.contains(16687))return count*(party<=1?1:max(2,(party+1)/2));
	return counts==null?count:team(counts,max(1,party));}

	/** Your damage to deal to it per kill, for this party size. */
	public double work(int party,double hitpoints){int players=max(1,party);
	double each=hp==null?hitpoints:team(hp,players);
	return work/count*count(players)*each/(split?players:1);}

	/** The most one special attack can deal to it per fight of it: its whole share, though a party splits it. */
	public double cap(int party,double hitpoints){return work(party,hitpoints)/count(party)*(split?max(1,party):1);}

	/** Warden enrage starts at 5% HP plus a 20% heal. Bolt effects also use this remaining HP. */
	Monster scale(Monster base,Scaling.Settings scaling){var m=Scaling.apply(base,scaling);
	if("p4 warden".equals(bar)){m.setDefenceLevel(180);
		m.setHitpoints(m.getHitpoints()/4);}
	return m;}

	/** Ignore tracked drains from the previous phase on a reused NPC. */
	public boolean reset(){return finalQuadrant()||"p4 warden".equals(bar);}

	/** Ocellus keeps his NPC id but resets his defences on the last platform. */
	public boolean finalQuadrant(){return "ocellus p4".equals(bar);}

	public boolean crystal(){return forms.contains(16678)||forms.contains(16679)||forms.contains(16680);}

	/** A share below 1: its health bar is shared with other phases, so pre-fight drains carry over. */
	public boolean isShared(){return work<count;}

	/** Whether excluding melee leaves an alternative attack class. */
	public boolean canPreventMelee(){return allows(Combat.MELEE)&&styles.size()!=1;}

	/** Apply the player's restriction without changing the catalog or enabling a forbidden style. */
	public Target withoutMelee(){if(!canPreventMelee())return this;
	var allowed=styles.isEmpty()?EnumSet.allOf(Combat.class):EnumSet.copyOf(styles);
	allowed.remove(Combat.MELEE);
	return withStyles(Set.copyOf(allowed));}

	public boolean allows(Combat style){return styles.isEmpty()|| styles.contains(style);}

	public boolean allows(com.bestgearsetupfights.calc.Style.Type type){return allows(com.bestgearsetupfights.calc.EngineAccess.classOf(type));}}

/** min(cap, base + per × n), n = max(0, party − from), divided by step and rounded down when there is one. */
static double team(double[] formula,int party){double n=max(0,party-formula[2]);
return min(formula[3],formula[0]+formula[1]*(formula.length>4&&formula[4]>0?floor(n/formula[4]):n));}

/** Read on first use. */
private static final class Catalog{
	static final Map<String,Fight> FIGHTS=parse(Names.load("/com/bestgearsetupfights/boss-fights.json"));
	static final JsonObject RAID_DATA=Names.load("/com/bestgearsetupfights/raids.json");
	static final Map<String,Fight> RAIDS=parse(RAID_DATA);
	static final Map<String,Fight> BY_MONSTER=new HashMap<>();
	/** By a target's name without its variant in brackets, for the names only one fight has. */
	static final Map<String,Fight> BY_BASE=new HashMap<>();

	static{List<Fight> every=new ArrayList<>(FIGHTS.values());
	every.addAll(RAIDS.values());
	for(var fight:every){fight.groups.forEach(group-> group.targets.forEach(target->{Fight other=BY_MONSTER.put(target.monster,fight);
			if(other!=null&&other!=fight){throw new IllegalStateException(target.monster+" is in both "+other.key+" and "+fight.key);}
		}));}
	Set<String> shared=new HashSet<>();
	BY_MONSTER.forEach((monster,fight)->{Fight other=BY_BASE.put(base(monster),fight);
		if(other!=null&&other!=fight)shared.add(base(monster));});
	BY_BASE.keySet().removeAll(shared);}}

/** Every boss fight, in catalog order. */
public static Collection<Fight> all(){return Catalog.FIGHTS.values();}

/** Every raid, in catalog order. */
public static Collection<Fight> raids(){return Catalog.RAIDS.values();}

/** The boss fight or raid with this key, or null. */
public static Fight get(String key){String k=key==null?null:key.toLowerCase(Locale.ROOT);
return k==null?null:Catalog.FIGHTS.getOrDefault(k,Catalog.RAIDS.get(k));}

/** The fight with this monster as a target, or null. */
public static Fight of(String monster){return monster==null?null:Catalog.BY_MONSTER.get(monster.toLowerCase(Locale.ROOT));}

/**
 * The fight a target searched in Best Gear Setup names, or null: the raid of that name, else the boss fight with
 * that monster, else the one boss fight with a monster of that name in another variant (so a variant the fight
 * doesn't list still finds it). A raid's own monsters name none.
 */
public static Fight forTarget(String name){if(name==null){return null;}
String key=name.toLowerCase(Locale.ROOT);
Fight fight=Catalog.RAIDS.get(key);
if(fight==null){fight=Catalog.BY_MONSTER.getOrDefault(key,Catalog.BY_BASE.get(base(key)));
	fight=fight==null||fight.isRaid()?null:fight;}
return fight;}

private static String base(String monster){int variant=monster.indexOf(" (");
return variant<0?monster:monster.substring(0,variant);}

static Map<String,Fight> parse(JsonObject json){Map<String,Fight> fights=new LinkedHashMap<>();
for(var entry:json.entrySet()){String key=entry.getKey();
	if(key.startsWith("_"))continue;
	var body=entry.getValue().getAsJsonObject();
	String name=Game.titleCase(key);
	List<Group> groups=new ArrayList<>();
	if(body.has("groups")){for(var group:body.getAsJsonArray("groups")){var row=group.getAsJsonObject();
			String label=row.get("label").getAsString();
			groups.add(new Group(label,targets(key+": "+label,row.getAsJsonArray("phases")),(int)number(row,"icon",0),(int)number(row,"sprite",0)));}
	}else{groups.add(new Group(name,targets(key,body.getAsJsonArray("phases")),0,0));}
	fights.put(key,new Fight(key,name,text(body,"note",null),List.copyOf(groups),text(body,"raid",null),Layout.flag(body,"task"),Layout.flag(body,"wilderness"),Layout.parse(key,body.getAsJsonObject("layout"),groups)));}
return fights;}

private static List<Target> targets(String fight,JsonArray rows){List<Target> targets=new ArrayList<>();
for(var element:rows){var row=element.getAsJsonObject();
	String monster=row.get("target").getAsString();
	Set<Combat> styles=EnumSet.noneOf(Combat.class);
	if(row.has("styles")){row.getAsJsonArray("styles").forEach(style-> styles.add(Combat.valueOf(style.getAsString().toUpperCase(Locale.ROOT))));}
	Set<Integer> forms=new HashSet<>();
	if(row.has("forms"))row.getAsJsonArray("forms").forEach(id->forms.add(id.getAsInt()));
	double share=fraction(row.get("share"));
	double[] counts=row.has("count")&&row.get("count").isJsonObject()?hp(row.get("count")):null;
	double count=counts!=null?team(counts,1):fraction(row.get("count"));
	targets.add(new Target(text(row,"label",Game.titleCase(monster)),monster,count*share,Phase.valueOf(text(row,"phase","STANDARD")),styles,text(row,"bar",count>1?null:share<1?fight:monster+targets.size()),hp(row.get("hp")),Layout.flag(row,"split"),count,counts,Set.copyOf(forms)));}
return List.copyOf(targets);}

private static String text(JsonObject row,String key,String fallback){return row.has(key)?row.get(key).getAsString():fallback;}

private static double number(JsonObject row,String key,double fallback){return row.has(key)?row.get(key).getAsDouble():fallback;}

/** A number, or a team formula {base, per, from, cap, step}; null when absent. */
private static double[] hp(JsonElement value){if(value==null||value.isJsonPrimitive()){return value==null?null:new double[]{value.getAsDouble(),0,1,Double.POSITIVE_INFINITY};}
var formula=value.getAsJsonObject();
return new double[]{formula.get("base").getAsDouble(),number(formula,"per",0),number(formula,"from",1),number(formula,"cap",Double.POSITIVE_INFINITY),number(formula,"step",0)};}

/** A number or "a/b"; 1 when absent. */
static double fraction(JsonElement value){if(value==null)return 1;
var parts=value.getAsString().split("/");
return Double.parseDouble(parts[0])/(parts.length>1?Double.parseDouble(parts[1]):1);}}

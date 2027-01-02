package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.plan.Fights.Fight;
import java.util.*;
import java.util.regex.Pattern;
import static java.util.Locale.ROOT;
import static java.lang.Math.*;
import lombok.*;

/**
 * The player's choices for one fight: the boss's Max switches, and each target's style and Max switches. Stored for
 * every fight in one setting, e.g. {@code zulrah:,magma=ranged,tanzanite=magic2;kalphite queen:2}: the fight key, then
 * the boss's Max switches and a token per target chosen, named by its label (a second target of the same name gets
 * {@code ~2}): a result tab's name, a Max switches number or both ({@code melee}, saved before the tabs, reads as Auto).
 * An optional @itemId pins the weapon (0 for unarmed). A trailing ! prevents melee for that target.
 * The fifth field also holds per-raid settings (comma-separated key=value pairs). The sixth stores Tombs or Archive options.
 * A trailing - omits one Nylocas wave style. A trailing f on Maiden's group selects freezing.
 * Theatre groups can append /mauls/hammers/BGS damage/extra damage. The fifth field stores the role.
 * Targets are numbered in memory but stored by name, so phases and rooms can be added or reordered. A raid stores its
 * Max switches, then {@code |} and its groups' tokens ({@code x} when left out, then Max switches, n to skip raid boosts, s to require salts in Auto), then {@code |} and
 * its targets' tokens, each named by its group and its own label, e.g.
 * {@code theatre of blood:|bloat=x,nylocas=2|maiden.nylocas=slash}; one whose rooms were rearranged then has {@code |} and
 * its groups' names in their order. A fifth field, {@code manual}, pins even the default layout. A boss fight's tokens saved by position, one per
 * target in order ({@code zulrah:,,ranged,magic2}), are read by position once and saved by name; a raid's are dropped.
 */
@Value @With(AccessLevel.PRIVATE) public class FightChoices{
public static final Set<String> TEAM_ROOMS=Set.of("Maiden","Bloat","Sotetseg","Xarpus");
public static final List<String> ROLES=List.of("Balanced","Melee DPS","Range DPS","North freeze","South freeze");
public static final FightChoices NONE=new FightChoices(null,Set.of(),Map.of(),Map.of(),Map.of(),Map.of(),Set.of(),Set.of(),List.of(),List.of(),false,Set.of(),Set.of(),false,false,false,false,-1,-1,-1,Map.of(),Set.of(),ROLES.get(0),Map.of());
private static final Pattern TOKEN=Pattern.compile("([a-z]*)(\\d*)(?:@(\\d+))?(!?)(-?)");

/** The boss's Max switches, or null for the default. */
@With public Integer boss;
/** Targets restricted to ranged or magic, by catalog index. */
public Set<Integer> noMelee;
/** Picked styles by target index; absent for Auto. */
public Map<Integer,Style.Type> styles;
/** Weapon item ID for each target with an explicit setup pick. */
public Map<Integer,Integer> weapons;
/** Max switches by target index; absent for the boss's. */
public Map<Integer,Integer> maxSwitches;
/** A raid's Max switches by group index; absent for the raid's. */
public Map<Integer,Integer> groupMax;
/** The raid's groups left out of the plan. */
public Set<Integer> excluded;
/** The raid's groups planned without the potions the raid hands out. */
Set<Integer> plain;
/** The raid's groups in the order its rooms are met; empty for the catalog's. */
public List<Integer> route;
/** First group of each path already entered, in play order. Session only, never serialized. */
@With public List<Integer> started;
/** Explicit manual mode, including when the player keeps the catalog layout. */
@With boolean manual;
/** First group of each path that Auto must schedule after the supply drop. */
@With public Set<Integer> requiredSalts;
/** Omitted Nylocas waves, by catalog target index. */
public Set<Integer> skipped;
@With public boolean freeze,dagonCaster,xarthFreezer,crystals;
/** -1 across all three keeps the default shared special. Otherwise each teammate opens once. */
@With public int teamRalos,teamMaul,teamBgs;
Map<String,Integer> chambers;

public int defaults(int max){return toa.contains(Toa.SAFE)||cox("Learner")==1||cox("Approach")==1?min(2,max):max;}
public int maximum(int max){return boss==null?defaults(max):boss;}
public boolean teamAuto(){return max(teamRalos,max(teamMaul,teamBgs))<0;}
@With public Set<Toa> toa;

/** Numeric raid settings are per layout and survive hiding a room. */
public int cox(String key){return chambers.getOrDefault(key,0);}

public FightChoices cox(String key,int value){return withChambers(put(chambers,key,value==0?null:value));}

public int scale(int players){return min(100,players+cox("Extra players"));}

/**
 * Translate profile choices to the current raid controls before planning or drawing pages.
 * Old tactical overrides stay out of the plan. Keep the route and individual gear picks.
 * Search trials use their own assumptions and must not pass through here again.
 */
public FightChoices raidPlan(Fight fight){
	if(!fight.isRaid())return this;
	var plan=withBoss(null).withChambers(Map.of()).withPlain(Set.of())
		.withTeam(Map.of()).withTeamMaul(-1).withTeamRalos(-1).withTeamBgs(-1);
	switch(fight.raid){
	case "cox":
		int approach=min(2,cox("Approach"));
		boolean learner=approach==1;
		return plan.cox("Approach",approach).cox("Extra players",cox("Extra players"))
			.cox("No prep",min(1,cox("No prep"))).cox("Team role",min(3,cox("Team role")))
			.cox("Supplies",learner?2:approach==2?1:0).cox("Vanguards",approach==2?0:1)
			.cox("Solo Olm",learner?3:0).cox("Anvil",learner?1:0).cox("Flames",learner?1:0);
	case "tob":
		for(String key:List.of("Mode","Supplies","Dawn","Purple","Waves","Custom waves"))plan=plan.cox(key,cox(key));
		plan=plan.withFreeze(role.endsWith("freeze")).cox("Reds",cox("Mode")==1?0:1);
		return cox("Crabs")==1&&styles.get(1)==Style.Type.RANGED&&!weapons.containsKey(1)?plan.withStyle(1,null):plan;
	case "tfa":
		return plan.cox("Learner",min(1,cox("Learner"))).cox("Savings",1).cox("Corpses",xarthFreezer?1:0);
	case "toa":
		var flags=EnumSet.of(Toa.VALUES,Toa.RINGS,Toa.UPGRADES,Toa.BOULDERS,Toa.SWARM);
		flags.addAll(toa);
		flags.removeAll(List.of(Toa.SLOW,Toa.DEATH,Toa.PARTNER));
		return plan.withDagonCaster(false).withXarthFreezer(false).withCrystals(false).withToa(Collections.unmodifiableSet(flags));
	default:return this;
	}
}

public int mutt(Fight fight){return includes(fight,"Muttadiles")?cox("Muttadiles"):0;}

public boolean includes(Fight fight,String label){for(int i=0;i<fight.groups.size();i++)if(fight.groups.get(i).label.equals(label))return!excluded.contains(i);
return false;}

@With public String role;
/** Expected teammate contributions by room: landed mauls, hammers, BGS damage, extra damage. */
@With public Map<Integer,List<Integer>> team;

/** Apply the role's Maiden and wave defaults. Later edits on the crab page take precedence. */
public FightChoices preset(String name){return withRole(name).withSkipped(Set.of()).cox("Custom waves",0).cox("Crabs",0).withFreeze(name.endsWith("freeze")).withStyle(1,name.startsWith("Range")?Style.Type.RANGED:null);}

public FightChoices withTeam(int room,List<Integer> hits){return withTeam(put(team,room,hits==null?null:List.copyOf(hits)));}

/** Derive wave pages afresh so a party-size change never leaves a saved role on the wrong colour. */
public FightChoices waves(Fight fight,int party){
	if(!assigned(party)||cox("Custom waves")>0||!skipped.isEmpty()||!fight.is("tob"))return this;
	String colour=role.startsWith("Range")?"Ranged":role.startsWith("South")||party>=5&&role.startsWith("North")?"Magic":"Melee";
	var omit=new HashSet<Integer>();
	int i=0;
	for(var group:fight.groups)for(var target:group.targets){
		if(FightSearch.wave(target.monster)&&!target.label.startsWith(colour))omit.add(i);
		i++;}
	return withSkipped(Set.copyOf(omit));}

private boolean assigned(int party){return party>1&&!role.equals("Balanced");}
/** Divide a specialist's share of the 252 small Nylocas over the enabled colours. */
double weight(String monster,int party){return assigned(party)&&FightSearch.wave(monster)?3.0/max(1,3-skipped.size()):1;}

/** Waves use a separate limit. Zero inherits the raid maximum, 1..12 select 0..11 switches. */
public Integer limit(int group,boolean wave){if(!wave)return groupMax.getOrDefault(group,boss);
	int max=cox("Waves");
	return max==0?null:max-1;}

int crabs(int party){return cox("Mode")==2?10:2*min(5,party);}

/** Leave three out of the stack. A shared freezer handles half the spawns. */
public int stack(int party){int duty=cox("Crabs");
return duty==3?crabs(party)/2:duty==4||duty==0&&!role.startsWith("Range")&&!role.startsWith("North")?1:max(1,crabs(party)-3);}

double assignments(int party){int duty=cox("Crabs");
return duty==2||duty==0&&party==1?crabs(party):duty==3||stack(party)>1?stack(party):crabs(party)/(double)party;}

/** Level on entry, before Walk the Path adds levels to later paths. */
public int pathLevel(){return toa.contains(Toa.PATHMASTER)?3:toa.contains(Toa.PATHFINDER)?2:toa.contains(Toa.PATHSEEKER)?1:0;}

public FightChoices option(Toa option,boolean on){var set=new TreeSet<>(toa);
if(on)for(var group:List.of(Set.of(Toa.SOME,Toa.LESS,Toa.NONE),Set.of(Toa.PATHSEEKER,Toa.PATHFINDER,Toa.PATHMASTER)))
	if(group.contains(option))set.removeAll(group);
if(on&&option==Toa.EXTRA)set.add(Toa.HEAL);
if(!on&&option==Toa.HEAL)set.remove(Toa.EXTRA);
return withToa(toggle(set,option,on));}

/** Keep catalog indices stable while planning only the chosen tactics. */
public boolean omit(Fights.Target t){if(t.label.startsWith("Prinkipas"))return cox("Mode")!=2;
switch(t.label){case "Red crabs":return cox("Reds")==0||cox("Mode")==1;
	case "Swords":case "Corpses":return cox(t.label)==0;
	case "Boulders":return!toa.contains(Toa.BOULDERS);
	case "Swarms":return toa.contains(Toa.PARTNER)||!toa.contains(Toa.SWARM)&&!toa.contains(Toa.MEDIC);
	case "Praying ranged":case "Praying magic":return toa.contains(Toa.BUTTERFLY)&&t.monster.equals("akkha");
	default:return!crystals&&t.crystal();}}

public FightChoices withWave(int target,boolean included){return withSkipped(toggle(skipped,target,!included));}

/** Exclude melee for this target, clearing a conflicting style pick. */
public FightChoices withPreventMelee(int target,boolean prevent){var next=withNoMelee(toggle(noMelee,target,prevent));
var pick=styles.get(target);
return prevent&&pick!=null&&com.bestgearsetupfights.calc.EngineAccess.classOf(pick)==com.bestgearsetupfights.data.Combat.MELEE?next.withStyle(target,null):next;}

public FightChoices withStyle(int target,Style.Type style){return style==styles.get(target)?this:withStyles(put(styles,target,style)).withWeapons(put(weapons,target,null));}

/** Pin this setup's weapon and style for the target, leaving its armour to the planner. */
public FightChoices withWeapon(int target,Style.Type style,int weaponId){return withStyles(put(styles,target,style)).withWeapons(put(weapons,target,weaponId));}

public FightChoices withMaxSwitches(int target,Integer max){return withMaxSwitches(put(maxSwitches,target,max));}

public FightChoices withGroupMax(int group,Integer max){return withGroupMax(put(groupMax,group,max));}

private static <T> Set<T> toggle(Set<T> set,T key,boolean add){var next=new TreeSet<>(set);
if(add)next.add(key);
else next.remove(key);
return Collections.unmodifiableSet(next);}

public FightChoices withIncluded(int group,boolean included){return withExcluded(toggle(excluded,group,!included));}

/**
 * Whether a group is planned with the potions the raid hands out: never in the rooms met before the raid hands any
 * out (see {@link #handsOut}), else unless set otherwise.
 */
public boolean raidPotions(Fight fight,int group){return handsOut(fight,group)&&!plain.contains(group);}

/** Assume prep before Olm. Earlier rooms need a previous overload drop on the scouted route. */
public boolean handsOut(Fight fight,int group){var layout=fight.layout;
var route=order(fight);
if(fight.is("cox")){for(int room:route){if(room==group)return layout.fixed.contains(room)&&cox("No prep")==0;
		if(!excluded.contains(room)&&OVERLOADS.containsKey(fight.groups.get(room).label))return true;}}
int position=layout.place(route,group,layout.excluded(excluded));
return!fight.is("toa")||position<0||position>=2;}

static final Map<String,Integer>OVERLOADS=Map.of("Tekton",8,"Vanguards",4,"Vespula",4,"Vasa",4,"Muttadiles",8);

/** Require the whole path to be salted in Auto, including its puzzle. */
public FightChoices requireSalts(Fight fight,int group,boolean required){var path=fight.layout.unit(group);
FightChoices choices=this;
if(required)for(int room:path)choices=choices.withRaidPotions(room,true);
return choices.withRequiredSalts(toggle(requiredSalts,path.get(0),required));}

/** Only included, movable paths can be reserved. Leave two paths for the unsalted opening. */
public boolean canRequireSalts(Fight fight,int group){var layout=fight.layout;
int path=layout.unit(group).get(0);
return fight.is("toa")&&!manual&&!layout.fixed.contains(group)&&!started.contains(path)&&!excluded.contains(group)&&(requiredSalts.contains(path)||layout.includedPaths(order(fight),excluded).size()>requiredSalts.size()+2);}

/** Whether a group is planned with the potions the raid hands out, as it is unless set otherwise. */
public FightChoices withRaidPotions(int group,boolean potions){return withPlain(toggle(plain,group,!potions));}

public FightChoices withOrder(List<Integer> groups){return withRoute(List.copyOf(groups));}

/**
 * The choices as the fight's layout allows them: one room in of each it has a choice of, and its rooms in an order
 * they can have, which stays empty for the catalog's.
 */
public FightChoices in(Fight fight){var layout=fight.layout;
var full=layout.order(route,fight.groups.size());
var catalog=layout.order(List.of(),full.size());
var valid=requiredSalts;
if(!requiredSalts.isEmpty()){var paths=layout.includedPaths(catalog,excluded);
	valid=new TreeSet<>();
	for(int path:paths){if(fight.is("toa")&&requiredSalts.contains(path)&&valid.size()<paths.size()-2)valid.add(path);}}
return withExcluded(layout.excluded(excluded)).withOrder(full.equals(catalog)?List.of():full).withRequiredSalts(Collections.unmodifiableSet(valid));}

/** Only raids whose route the player can choose before entering. */
public static boolean supportsAuto(Fight fight){return fight.is("toa")||fight.is("tfa");}

/** A saved route alone is not an explicit choice to turn off Auto. */
public boolean automatic(Fight fight){return supportsAuto(fight)&&!manual;}

/** Reset only the order and boss picks, keeping room settings and optional exclusions. */
public FightChoices defaultLayout(Fight fight){var next=withOrder(List.of()).withManual(false);
for(var pair:fight.layout.picks){for(int room:pair){next=next.withIncluded(room,true);}}
return next.in(fight);}

/** Every group of the fight in the order its rooms are met. */
public List<Integer> order(Fight fight){return fight.layout.order(route,fight.groups.size(),started);}

private static <K,V> Map<K,V> put(Map<K,V> map,K key,V value){var next=new TreeMap<>(map);
if(value==null)next.remove(key);
else next.put(key,value);
return Collections.unmodifiableMap(next);}

/** Every fight's choices from the setting; unreadable parts are skipped. */
public static Map<String,FightChoices> parse(String text){var all=new LinkedHashMap<String,FightChoices>();
for(var entry:Objects.toString(text,"").split(";")){int colon=entry.indexOf(':');
	if(colon<=0){continue;}
	String key=entry.substring(0,colon).trim();
	Fight fight=Fights.get(key);
	Fight raid=fight!=null&&fight.isRaid()?fight:null;
	boolean tob=raid!=null&&raid.is("tob");
	var groupKeys=raid==null?null:groupKeys(raid);
	var targetKeys=fight==null?null:targetKeys(fight);
	var parts=entry.substring(colon+1).split("\\|",-1);
	var tokens=parts[0].split(",",-1);
	var choices=NONE.withBoss(number(tokens[0]));
	if(raid!=null&&parts.length>1)for(var group:parts[1].split(",")){
		var pair=normalize(group).split("=",2);
		int index=groupKeys.indexOf(pair[0]);
		if(index>=0&&pair.length==2){String token=pair[1];
			if(tob&&token.contains("/")){var fields=token.split("/",-1);
				token=fields[0];
				if(fields.length==5&&TEAM_ROOMS.contains(raid.groups.get(index).label)){var hits=new ArrayList<Integer>();
					for(int k=1;k<=4;k++){Integer v=number(fields[k]);
						if(v!=null&&v>=0&&v<=(k<3?8:999))hits.add(v);}
					if(hits.size()==4)choices=choices.withTeam(index,hits);}}
			boolean out=token.startsWith("x");
			boolean required=raid.is("toa")&& token.endsWith("s");
			boolean freeze="maiden".equals(pair[0])&&token.endsWith("f");
			if(required|| freeze){token=token.substring(0,token.length()-1);
				choices=freeze?choices.withFreeze(true):choices.requireSalts(raid,index,true);}
			boolean plain=token.endsWith("n");
			choices=choices.withIncluded(index,!out).withRaidPotions(index,!plain).withGroupMax(index,number(token.substring(out?1:0,token.length()-(plain?1:0))));}}
	var targets=raid==null?Arrays.copyOfRange(tokens,1,tokens.length):parts.length>2?parts[2].split(","):new String[0];
	for(int i=0;i<targets.length;i++){
		// A named token follows its target; a boss fight's token without a name is its position.
		var pair=normalize(targets[i]).split("=",2);
		int index=pair.length==1?raid==null?i:-1:targetKeys==null?-1:targetKeys.indexOf(pair[0]);
		var m=TOKEN.matcher(pair[pair.length-1]);
		if(index>=0&& m.matches()){var style=style(m.group(1));
			Integer weapon=number(m.group(3));
			choices=style!=null&&weapon!=null?choices.withWeapon(index,style,weapon):choices.withStyle(index,style);
			choices=choices.withMaxSwitches(index,number(m.group(2))).withPreventMelee(index,!m.group(4).isEmpty());
			if(!m.group(5).isEmpty()&&pair[0].matches("nylocas\\.[a-z]+waves"))
				choices=choices.withWave(index,false);}}
	if(raid!=null&&parts.length>3){var order=new ArrayList<Integer>();
		for(var room:parts[3].split(",",-1)){order.add(groupKeys.indexOf(normalize(room)));}
		choices=choices.withOrder(order).in(raid);}
	if(parts.length>4){var first=parts[4].split(",",2)[0];
		if(first.equals("manual"))choices=choices.withManual(true);
		if(tob&&ROLES.contains(first))choices=choices.withRole(first);}
	if(parts.length>4&& raid!=null&&(tob||raid.is("cox")||raid.is("tfa"))){for(var setting:parts[4].split(",")){int at=setting.indexOf('=');
			var value=number(setting.substring(at+1));
			if(at>0&& value!=null&& value>0&& value<=(tob?switchLimit(setting.substring(0,at)):99))choices=choices.cox(setting.substring(0,at),value);}}
	if(parts.length>5&&raid!=null&&(raid.is("tfa")||raid.is("toa"))){var selected=Arrays.asList(parts[5].split(",",-1));
		String flags=selected.get(0);
		choices=choices.withDagonCaster(flags.contains("d")).withXarthFreezer(flags.contains("x")).withCrystals(flags.contains("v"));
		if(flags.matches("[dxv]*[0-7]{3}")){int n=flags.length();
			choices=choices.withTeamRalos(flags.charAt(n-3)-'0').withTeamMaul(flags.charAt(n-2)-'0').withTeamBgs(flags.charAt(n-1)-'0');}
		if(raid.is("toa"))for(var option:Toa.values())if(selected.contains(option.name()))choices=choices.option(option,true);}
	if(!choices.equals(NONE))all.put(key,choices);}
return all;}

private static int switchLimit(String key){var limit=Fights.HELP.getAsJsonObject("theatreLimits").get(key);
return limit==null?0:limit.getAsInt();}

public static String format(Map<String,FightChoices> all){var out=new StringJoiner(";");
all.forEach((fight,c)->{if(!c.withStarted(List.of()).equals(NONE))out.add(c.format(fight));});
return out.toString();}

private String format(String fight){
	var entry=fight+":"+Objects.toString(boss,"");
	Fight known=Fights.get(fight);
	var targetKeys=known==null?null:targetKeys(known);
	var targets=new StringJoiner(",");
	int count=targetKeys!=null?targetKeys.size():java.util.stream.Stream.of(styles.keySet(),maxSwitches.keySet(),noMelee).flatMap(Set::stream).max(Integer::compare).orElse(-1)+1;
	for(int i=0;i<count;i++){
		// An unknown fight's targets can only be stored by position.
		String token=token(i);
		if(targetKeys==null||!token.isEmpty())targets.add((targetKeys==null?"":targetKeys.get(i)+"=")+token);}
	if(known==null||!known.isRaid())return entry+(targets.length()>0?",":"")+targets;
	var groups=new StringJoiner(",");
	var groupKeys=groupKeys(known);
	for(int g=0;g<groupKeys.size();g++){String name=groupKeys.get(g);
		String token=(excluded.contains(g)?"x":"")+Objects.toString(groupMax.get(g),"")+(plain.contains(g)?"n":"")+(requiredSalts.contains(g)?"s":freeze&&"maiden".equals(name)?"f":"");
		for(int v:team.getOrDefault(g,List.of()))token+="/"+v;
		if(!token.isEmpty())groups.add(name+"="+token);}
	var order=new StringJoiner(",");
	route.stream().filter(g->g>=0&&g<groupKeys.size()).forEach(g->order.add(groupKeys.get(g)));
	String flags=(dagonCaster?"d":"")+(xarthFreezer?"x":"")+(crystals?"v":"");
	if(!teamAuto())for(int hits:List.of(teamRalos,teamMaul,teamBgs))flags+=max(0,hits);
	for(var option:toa)flags+=(flags.isEmpty()?"":",")+option.name();
	var settings=new StringJoiner(",");
	if(manual)settings.add("manual");
	else if(!role.equals("Balanced"))settings.add(role);
	chambers.forEach((k,v)->settings.add(k+"="+v));
	var tail=("|"+order+"|"+settings+"|"+flags).replaceFirst("\\|+$","");
	return groups.length()+targets.length()==0&&tail.isEmpty()?entry:entry+"|"+groups+"|"+targets+tail;}

/** A raid's groups by name (lower-case letters and digits), in order. */
static List<String> groupKeys(Fight raid){var keys=new ArrayList<String>();
raid.groups.forEach(group->keys.add(key(group.label)));
return keys;}

/**
 * A fight's targets in order across its groups, each named by its own label, after its group's in a raid; a name
 * already taken gets {@code ~2}, {@code ~3} and so on.
 */
static List<String> targetKeys(Fight fight){var keys=new ArrayList<String>();
fight.groups.forEach(group->group.targets.forEach(target->{String key=(fight.isRaid()?key(group.label)+".":"")+key(target.label);
	String name=key;
	for(int n=2;keys.contains(name);n++)name=key+"~"+n;
	keys.add(name);}));
return keys;}

private static String key(String label){return label.toLowerCase(ROOT).replaceAll("[^a-z0-9]","");}

private static String normalize(String s){return s.trim().toLowerCase(ROOT);}
/** A target's style and Max switches; empty for the defaults. */
private String token(int target){var style=styles.get(target);
Integer max=maxSwitches.get(target);
Integer weapon=weapons.get(target);
return(style==null?"":style.name().toLowerCase(ROOT))+(max==null?"":max)+(weapon==null?"":"@"+weapon)+(noMelee.contains(target)?"!":"")+(skipped.contains(target)?"-":"");}

private static Integer number(String text){try{return text==null||text.isBlank()?null:Integer.valueOf(text.trim());}catch(NumberFormatException e){return null;}}

private static Style.Type style(String name){for(var c:Style.Type.values()){if(c.name().equalsIgnoreCase(name))return c;}
return null;}}

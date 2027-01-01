package com.bestgearsetupfights.calc;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.BoostAccess;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.*;
import lombok.Getter;
import net.runelite.api.gameval.ItemID;

/**
 * Not mirrored: this plugin's own window onto the engine for one fight target, made public here because the
 * mirrored classes keep these calls package-private (or private, re-done here in a few lines) and are never edited.
 * A kept search's engine is planned with on the search thread while a shown result reads it on the Swing thread, so
 * what the Swing thread reads is worked out when it is made ({@link #locks()}) or kept apart ({@link #cost}).
 */
public final class EngineAccess{
@Getter public final Game data;
private final Limits limits;
private final Optimizer optimizer;
/** The fight at the search's distance, as the optimizer scores it, and with a special attack thrown. */
private final Context ctx,specCtx;
@Getter public final Monster monster;
/** Makes an optimizer of this target for other limits, and the one made for each result tab's what-if swaps. */
private final BiFunction<Limits,Integer,Optimizer>maker;
private final Map<Style.Type,Optimizer>recalculators=new EnumMap<>(Style.Type.class);
private final boolean slayerEquipment,recovery;
private final List<LockStatus>lockStatus;
/** The Swing thread's own, for {@link #cost}: the optimizers' caches are the search thread's. */
private final Access shown;
/** The prices costs are read at, made newer when a kept search is planned again; null for a fixed optimizer. */
private final AtomicReference<Map<Integer,Long>>prices;
/** Per combat class, each usable spec weapon's strongest way to attack with its special on this target. */
private final Map<Combat,Map<Gear,Optimizer.Option>>specOptions=new EnumMap<>(Combat.class);

/** For the target the optimizer was made with, from the same data, context and limits. */
public EngineAccess(Game data,Context ctx,Limits limits,Optimizer optimizer){this(data,ctx,limits,optimizer,null,optimizer.getAccess(),null);}

private EngineAccess(Game data,Context ctx,Limits limits,Optimizer optimizer,BiFunction<Limits,Integer,Optimizer>maker,Access shown,AtomicReference<Map<Integer,Long>>prices){this.data=data;
	this.limits=limits;
	this.optimizer=optimizer;
	this.maker=maker;
	this.shown=shown;
	this.prices=prices;
	this.ctx=ctx.withFightOptions(ctx.aoeTargets,limits.targetDistance);
	specCtx=this.ctx.withModifiers(this.ctx.modifiers.toBuilder().specialAttack(true).build());
	monster=ctx.monster;
	slayerEquipment=SlayerEquipment.applies(monster,limits);
	// Settled here, on the thread that makes it, so nothing is filled in later while two threads read it.
	optimizer.isFireProtectionRequired();
	var lock=limits.locks.get(Slot.CAPE);
	recovery=limits.requireAtlatlAmmoRecovery&&data.getItems(Slot.CAPE).stream().anyMatch(cape->
		Weapons.isAmmoRecoveryCape(cape)&&optimizer.getAccess().usable(cape)&&(lock==null||lock.kind==Lock.Kind.FILL||lock.kind==Lock.Kind.ITEM&&lock.itemId==cape.getId()));
	lockStatus=LockStatus.check(data,optimizer,limits.locks);}

/**
 * For the target of the optimizers this makes, from the same data and context, for an account holding what
 * {@code had} and {@code held} say, at these prices.
 */
public static EngineAccess of(Game data,Context ctx,Limits limits,IntPredicate had,IntToLongFunction held,Map<Integer,Long>prices){var priced=new AtomicReference<>(prices);
	ToLongFunction<Gear>ge=item->priced.get().getOrDefault(item.getId(),ItemCosts.UNKNOWN);
	ToLongFunction<Gear>price=item->Account.price(item,limits.shopStock,priced.get());
	BiFunction<Limits,Integer,Optimizer>maker=(l,ticks)->{var optimizer=new Optimizer(data,ctx,l,had,held,price){@Override
			List<Option>options(Gear weapon,Combat cls,boolean anyType){
				// Only special attacks ask for every attack type. Keep Dawnbringer out of normal attacks and swaps.
				if(!anyType&&weapon.getName().equalsIgnoreCase("dawnbringer"))return List.of();
				var options=super.options(weapon,cls,anyType);
				int id=ctx.monster.getId();
				if(id==16653||id==16687)options.removeIf(o->!com.bestgearsetupfights.plan.ArchiveAdds.allows(id,weapon,o.getSpell(),cls));
				if(ticks>0)options.removeIf(option->{var o=new Outfit();
					o.set(Slot.WEAPON,weapon);
					option.apply(o);
					int speed=o.getSpell()==null?Weapons.attackSpeed(weapon,o.getStyle()):Effects.castSpeed(o);
					return(baboon(ctx.monster.getLowerName())||utility(ctx.monster)?speed:Math.max(3,speed))!=ticks;});
				return options;}};
		optimizer.getAccess().setRiskPriceFn(ge);
		return optimizer;};
	var shown=new Access(data,limits,ctx.levels,ctx.monster,had,held,price);
	shown.setRiskPriceFn(ge);
	return new EngineAccess(data,ctx,limits,maker.apply(limits,0),maker,shown,priced);}

/** An optimizer of this target for other limits. */
public Optimizer optimizer(Limits other){return maker.apply(other,0);}

/** Search a wave's legal attack modes before the per-weapon and DPS cuts. */
public List<Setup>wave(Style.Type type,int ticks,BooleanSupplier cancelled){var only=limits.toBuilder().styles(Set.of(type)).resultsPerClass(1).killSpecials(false).build();
	return maker.apply(only,ticks).optimize(classOf(type),cancelled,f->{});}

/** Costs from now on read these prices, which no search unpriced by them reads. */
public void prices(Map<Integer,Long>now){if(prices!=null)prices.set(now);}

/** Inventory-only plans (including in-raid recalculation) require the pickup to be in hand. */
public static boolean pickup(Monster target,Limits limits){return Mitigation.guardian(target)&&limits.mode!=SearchMode.INVENTORY_ONLY&&!limits.locks.containsKey(Slot.WEAPON);}

/** Only the Guardians search treats the iron pickaxe spawn as available. */
public Gear roomPick(){if(!pickup(monster,limits))return null;
	Gear iron=data.findItem(ItemID.IRON_PICKAXE);
	return iron!=null&&optimizer.getAccess().usable(iron)?MonsterCatalog.roomPick(iron):null;}

public int getTargetHitpoints(){return ctx.getTargetHitpoints();}

/**
 * The boosts each class's setups assume, as a result shows them: each skill's strongest allowed potion, a combat
 * potion in place of the attack and strength potions it matches.
 */
public Map<Combat,List<Potion>>potions(Predicate<Potion>boosts){var out=BoostAccess.potionsUsed(data,ctx.levels,monster,boosts.and(p->!limits.excluded.contains(p.getId())));
	// Fight rows expect a list even for classes with no available potion.
	for(var cls:Combat.values())out.computeIfAbsent(cls,ignored->new ArrayList<>());
	return out;}

/**
 * Swing thread: {GP to buy what the account lacks of the setup, items among those without a price}, as a result's
 * row says it (as the search costs its setups), at the latest prices.
 */
public long[] cost(Outfit l){return new long[]{shown.cost(l),shown.unpricedItems(l)};}

/** The offensive prayer each class's setups were scored with. */
public Map<Combat,OffensivePrayer>getPrayers(){return ctx.getPrayers();}

public Levels getLevels(){return ctx.levels;}

/** The thrall tier available against this target, if any. */
public Thrall thrall(){return ctx.isThrall()&&ctx.thrallTarget()?ctx.getThrall():null;}

/** Support spells assumed by the same calculation used to score this outfit. */
public Set<SupportSpell>support(Outfit outfit){return SupportSpell.assumed(outfit,ctx);}


/** Check a hit on Verzik's purple Nylocas independently of the boss's immunities. */
public boolean poisons(Outfit o){if(StatusEffects.serpentineHelm(o))return true;
	if(o.getStyle()==null)return false;
	var target=new Context(new Monster(),null,false,0,0,0,0,null,false).withModifiers(ctx.modifiers);
	var hit=StatusEffects.sources(o,target,1);
	return hit.getPoisonChance()>0||hit.getVenomChance()>0;}

/** The healing keris if allowed by the account and settings. */
public Gear sun(){var gear=data.getItem(Slot.WEAPON,ItemID.KERIS_PARTISAN_SUN);
	return gear!=null&&getLevels().prayer>=50&&optimizer.getAccess().usable(gear)?gear:null;}

/** The boosted Magic level the search used. */
public int getMagic(){return ctx.magic;}

/** One special attack with the held setup, as a result shows it. */
public Dps specStats(Outfit held){return Calc.calculate(held,specCtx);}

/** Search thread: the optimizer a result tab's what-if swaps are worked out with; the search's own without a maker. */
public Optimizer recalculator(Style.Type type){return maker==null?optimizer:recalculators.computeIfAbsent(type,t->optimizer(limits.toBuilder().styles(EnumSet.of(t)).build()));}

/** How each locked slot fared in this target's search. */
public List<LockStatus>locks(){return lockStatus;}

/** The setup's DPS on this target after these drains landed; 0 when it breaks the target's protection rules. */
public double dps(Outfit outfit,Specials drains){
	// Treat reliable casts equally during selection so a tiny accuracy gain never costs a switch.
	if(crumble(outfit))return Calc.Bonuses.of(outfit).magic>=-63?getTargetHitpoints()/(0.6*Effects.castSpeed(outfit)):stats(outfit).dps;
	if(!protectedSetup(outfit))return 0;
	var hit=utility()?stats(outfit):Calc.calculate(outfit,ctx.withDrains(drains));
	double rate=hit.dps;
	if(!utility()&&!baboon(monster.getLowerName())||rate<=0)return rate;
	// A max hit cannot spill into the next baboon. Other styles need at least one successful attack.
	double hp=getTargetHitpoints();
	return utility()||Rules.alwaysMax(monster,classOf(outfit))?hp/(hit.interval()*Math.ceil(hp/hit.maxHit)):Math.min(rate,hp*hit.accuracy/hit.interval());}

private static boolean utility(Monster m){return m.getId()==16653||m.getId()==11723||m.getLowerName().equals("cracked boulder");}

/** Wind spells on animated swords, cracked boulders and Kephri swarms take a max hit. */
public boolean utility(){return utility(monster);}

/** Path of Apmeken wave targets. */
public static boolean baboon(String name){return name.startsWith("baboon ");}

/** Whether this style always hits its maximum on this target. */
public boolean maxes(Style.Type type){return Rules.alwaysMax(monster,classOf(type));}

private static final String CRUMBLE="crumble undead";

public boolean crumble(Outfit outfit){return monster.getId()==8063&&outfit!=null&&Mitigation.spell(outfit).equals(CRUMBLE);}

/** Try a hand cast without changing Vorkath gear, or a legal autocast staff when manual casting is off. */
public boolean addCasts(List<Outfit>pool,BooleanSupplier cancelled){if(!limits.styles.contains(Style.Type.MAGIC))return false;
	for(var spell:SpellRules.autocastSpells(data,getMagic(),monster,limits)){if(!spell.getLowerName().equals(CRUMBLE))continue;
		int size=pool.size();
		if(limits.preventManualCast){var excluded=new HashSet<>(limits.excluded);
			for(var w:data.getItems(Slot.WEAPON))if(!spell.castableWith(w.getCombatId()))excluded.add(w.getId());
			optimizer(limits.toBuilder().excluded(excluded).spellFilter(SpellFilter.of(Set.of(),Set.of(CRUMBLE))).killSpecials(false).build()).optimize(Combat.MAGIC,cancelled,f->{}).forEach(s->pool.add(s.loadout));}else for(int i=0;i<size;i++){var cast=pool.get(i).copy();
			cast.setStyle(Style.MANUAL_CAST);
			cast.setSpell(spell);
			pool.add(cast);}
		return pool.size()>size;}
	return false;}

/** Use the search's potion in the trip supplies, even when a full protection setup was unavailable. */
public Antifire antifire(){return Dragonfire.takesPotion(monster)?limits.antifire:Antifire.NONE;}

/** The setup's attacks on this target, as a result shows them. */
public Dps stats(Outfit outfit,Specials drains){return Calc.calculate(outfit,ctx.withDrains(drains));}

public Dps stats(Outfit outfit){
	// A bolt proc is not part of the guaranteed hit on a cracked boulder.
	var ammo=outfit.get(Slot.AMMO);
	if(utility()&&ammo!=null&&ammo.getLowerCombatName().endsWith("(e)")){var plain=new Gear();
		plain.setId(ammo.getCombatId());
		plain.setRangedStr(ammo.getRangedStr());
		outfit=outfit.copy();
		outfit.set(Slot.AMMO,plain);}
	var hit=Calc.calculate(outfit,ctx);
	if(utility())return Calc.result(hit.maxHit,hit.maxHit,1,hit.attackSpeedTicks,"Guaranteed max hit");
	return crumble(outfit)?Calc.result(getTargetHitpoints()*hit.accuracy,getTargetHitpoints(),hit.accuracy,hit.attackSpeedTicks,"Crumble Undead kills the spawn on hit"):hit;}

/** Seconds, expected weapon damage, chance of any hit, independent thrall damage and chance of two drains and maximum damage. */
public double[] spec(Outfit held,Specials drains){var attack=special(held);
	if(attack==null||!protectedEquipment(held))return new double[5];
	var context=specCtx.withDrains(drains);
	var spec=Calc.calculate(held,context);
	double seconds=spec.interval();
	double thrall=spec.primaryDps>0&&SupportSpell.thrall(held,context)?context.getThrall().getDps():0;
	double accuracy=spec.accuracy;
	double both=0;
	switch(attack.kind){case TONALZTICS:
			// A miss leaves the second throw unchanged. A hit lowers Defence before its roll.
			var lowered=context.withDrains(Specials.NONE.withTonalztics(1));
			both=accuracy*Calc.calculate(held,lowered).accuracy;
			accuracy=1-Math.pow(1-accuracy,2);
			break;
		case MULTI:case WEBWEAVER:case ARROW_FORMULA:accuracy=1-Math.pow(1-accuracy,attack.getHits());
			break;
		case DARK_BOW:case GRANITE_HAMMER:
			// Even a missed attack deals damage. Keep its mean across rolls.
			accuracy=1;
			break;
		default:break;}
	double weapon=Math.max(0,spec.dps-thrall)*seconds;
	return new double[]{seconds,weapon,accuracy,thrall*seconds,both,spec.maxHit};}

/**
 * Every spec weapon of the class the account may use (owned, budget and exclusions as the search applied them),
 * each held with the worn armour the way its special hits this target hardest; locks and limits are the caller's.
 * A weapon's way is picked on the first worn setup its special damages with (some need worn armour) and kept for
 * later ones; one whose special doesn't damage with this setup is tried again with the next. Empty if cancelled first.
 */
public List<Outfit>specOutfits(Outfit worn,Combat cls,BooleanSupplier cancelled){var best=specOptions.computeIfAbsent(cls,c->new LinkedHashMap<>());
	var out=new ArrayList<Outfit>();
	for(var weapon:optimizer.specWeapons(cls)){if(cancelled.getAsBoolean())return List.of();
		var base=optimizer.specLoadout(worn,weapon);
		if(base==null)continue;
		var way=best.get(weapon);
		double top=-1;
		if(way==null)for(var o:optimizer.options(weapon,cls,true)){var held=base.copy();
			o.apply(held);
			if(!limits.styles.contains(tabType(held)))continue;
			var special=special(held);
			double dps=special!=null&&special.energy>0?specStats(held).dps:-1;
			if(dps>top){top=dps;
				way=o;}}
		if(way==null)continue;
		if(top>0)best.put(weapon,way);
		var held=base.copy();
		way.apply(held);
		if(protectedEquipment(held))out.add(held);}
	return out;}

/** The held setup's damaging special attack on this target, or null. */
public SpecialAttack special(Outfit held){return held.getStyle()==null?null:SpecialAttack.of(held,specCtx);}

/** Required protection (dragonfire, Slayer equipment) and, when required, an ammunition recovery cape. */
public boolean protectedSetup(Outfit l){return protectedEquipment(l)&&(!recovery||l.getStyle()==null||!Weapons.firesRecoverableAmmo(l.getWeapon(),Weapons.classOf(l.getStyle()))||Weapons.isAmmoRecoveryCape(l.get(Slot.CAPE)));}

/** The protection rules a special attack switch must meet too; it keeps the worn cape, so no recovery cape. */
public boolean protectedEquipment(Outfit l){boolean fire=optimizer.isFireProtectionRequired()?Dragonfire.protects(monster,l,limits,ctx.levels):!optimizer.isFireShieldRequired()||Dragonfire.cutsBreath(monster,l);
	return fire&&(!slayerEquipment||SlayerEquipment.allowed(monster,limits,l));}

/** GP to get the item for this search: nothing when owned, ammunition by the stack. */
public long itemCost(Gear item){return optimizer.getAccess().itemCost(item);}

/** Gear eligible for a utility switch. */
public boolean usable(Gear item){return optimizer.getAccess().usable(item);}

/** A carried sidearm must also satisfy the user's hands, styles and ammo settings. */
public boolean sidearm(Gear item){return optimizer.getAccess().owns(item)&&optimizer.weaponLockReason(item)==null;}

/** Muttadiles utility attack in a packed outfit, using only the search's legal stances and spells. */
public Outfit tree(Outfit base,Gear sword){var w=sword==null?base.getWeapon():sword;
	if(w==null||sword!=null&&(optimizer.weaponLockReason(w)!=null||limits.locks.containsKey(Slot.WEAPON)&&optimizer.getAccess().lockedItem(Slot.WEAPON)!=w))return null;
	for(var option:optimizer.options(w,sword==null?Combat.MAGIC:Combat.MELEE,false)){
		if(sword==null&&(option.getSpell()==null||!option.getSpell().getLowerName().equals("ice barrage")||getLevels().magic<option.getSpell().getLevel()))continue;
		var o=base.copy();
		if(sword!=null){o.set(Slot.WEAPON,w);
			o.setLoadedAmmo(null);
			o.set(Slot.SHIELD,null);}
		option.apply(o);
		return o;}
	return null;}

/** GP the item weighs against the Wilderness limit's total risk. */
public long riskValue(Gear item){return optimizer.getAccess().riskValue(item);}

/** Whether the item counts against the Wilderness risk limit. */
public boolean expensive(Gear item){return optimizer.getAccess().expensive(item);}

/** The worn setup holding a setup's planned spec weapon (with its off-hand and ammunition), or null without one. */
public static Outfit specOutfit(Outfit worn,SpecialPlan special){if(special==null)return null;
	var held=worn.copy();
	if(special.weapon!=worn.getWeapon()){held.set(Slot.WEAPON,special.weapon);
		held.setLoadedAmmo(special.loadedAmmo);
		if(special.weapon.isTwoHanded())held.set(Slot.SHIELD,null);}
	if(special.offhand!=null)held.set(Slot.SHIELD,special.offhand);
	if(special.ammo!=null)held.set(Slot.AMMO,special.ammo);
	held.setStyle(special.style);
	held.setSpell(special.spell);
	return held;}

/** Special energy regained per second in the setup: lightbearer doubles it. */
public static double regen(Outfit l){var ring=l.get(Slot.RING);
	return SpecialRotation.REGEN_PER_SECOND*(ring!=null&&ring.getId()==ItemID.LIGHTBEARER?2:1);}

/** The combat class the setup attacks with, or null without a style. */
public static Combat classOf(Outfit l){return l.getStyle()==null?null:Weapons.classOf(l.getStyle());}

/** The combat class a result tab attacks with. */
public static Combat classOf(Style.Type type){return Weapons.classOf(type);}

/** The result tab the setup belongs to (stab, slash, ..., atlatl), or null without a style. */
public static Style.Type tabType(Outfit l){return l.getStyle()==null?null:Weapons.tabType(l.getWeapon(),l.getStyle());}}

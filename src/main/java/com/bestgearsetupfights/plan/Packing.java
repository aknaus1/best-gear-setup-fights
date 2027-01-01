package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.EngineAccess;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.data.*;
import java.util.*;
import static java.util.stream.Collectors.toList;
import lombok.Value;

/**
 * Where a fight's carried gear sits in the inventory, so a switch is one run of clicks. Each combat class's pieces
 * form a block along a click path: paired rows (cells 1, 5, 2, 6, 3, 7, 4, 8, then 9, 13, ...) or, when a block
 * doesn't fit a row pair, paired columns (1, 2, 5, 6, ... then 3, 4, 7, 8, ...); every block uses the same one. A
 * block leads with its core, the main weapon and each slot's most used piece, in a fixed order: weapon, cape, then
 * by damage and accuracy, the shield last. Pieces used less than half as often as the class's most used, second
 * pieces of a slot and special attack weapons follow as extras. Eight pieces or fewer share one block.
 */
public final class Packing {
public static final int CELLS=28;
private static final int PAIR=8;
/** The order of pieces equal in damage and accuracy. */
private static final List<Slot> SLOTS=List.of(Slot.WEAPON,Slot.CAPE,Slot.HEAD,Slot.BODY,Slot.LEGS,Slot.NECK,
	Slot.HANDS,Slot.FEET,Slot.RING,Slot.AMMO,Slot.SHIELD);
private static final Comparator<Piece> BY_USES=Comparator.comparingInt(Piece::getUses).reversed();
private static final Comparator<Piece> WEAPON_FIRST=Comparator.comparingInt((Piece p) -> p.slot()==Slot.WEAPON ? 0 : 1)
	.thenComparing(BY_USES);
private static final Comparator<Piece> GEAR_ORDER=Comparator.comparingInt((Piece p) ->
		p.slot()==Slot.WEAPON ? 0 : p.slot()==Slot.CAPE ? 1 : p.slot()==Slot.SHIELD ? 3 : 2)
	.thenComparing(Comparator.comparingDouble(Piece::getDamage).reversed())
	.thenComparing(Comparator.comparingInt(Piece::getAccuracy).reversed())
	.thenComparingInt(p -> SLOTS.indexOf(p.slot()))
	.thenComparing(p -> p.item.getName(),String.CASE_INSENSITIVE_ORDER)
	.thenComparingInt(p -> p.item.getId());

private Packing(){}

/** A carried item: the combat class whose block it joins (null for none), and how many targets wear it. */
@Value
static class Piece {
	Gear item;
	Combat group;
	/** A special attack weapon or what it is held with: an extra of its block, never core. */
	boolean special;
	int uses;
	double damage;
	int accuracy;

	Slot slot(){return item.getSlot();}
}

/** The plan's carried items by inventory cell, {@link #CELLS} of them; null where a cell is left for supplies. */
public static List<Gear> cells(FightPlanner.Result plan){
	var rows=new ArrayList<FightPlanner.Row>();
	var specs=new ArrayList<FightPlanner.SpecUse>();
	for(var room : plan.parts()){
		rows.addAll(room.getRows());
		specs.addAll(room.getSpecs());
	}
	List<Piece> pieces=new ArrayList<>();
	for(Gear item : plan.getCarried()){
		int[] uses=new int[Combat.values().length];
		for(var row : rows){
			if(row.getStyle()!=null && wears(row.getOutfit(),item)){uses[row.getStyle().ordinal()]++;}
		}
		Combat group=null;
		for(Combat combat : Combat.values()){
			if(uses[combat.ordinal()] > (group==null ? 0 : uses[group.ordinal()])){group=combat;}
		}
		boolean special=group==null;
		for(var spec : specs){
			if(group==null && wears(spec.getHeld(),item)){group=EngineAccess.classOf(spec.getHeld());}
		}
		pieces.add(new Piece(item,group,special,special ? 0 : uses[group.ordinal()],
			group==Combat.MAGIC ? item.getMagicStr() : group==Combat.RANGED ? item.getRangedStr() : item.getMeleeStr(),
			group==Combat.MAGIC ? item.getMagicBonus() : group==Combat.RANGED ? item.getRangedBonus()
				: Math.max(item.getStabBonus(),Math.max(item.getSlashBonus(),item.getCrushBonus()))));
	}
	return pack(pieces).stream().map(p -> p==null ? null : p.item).collect(toList());
}

private static boolean wears(Outfit outfit,Gear item){
	return outfit!=null && (item.equals(outfit.getLoadedAmmo()) || item.getSlot()!=null && item.equals(outfit.get(item.getSlot())));
}

/** The pieces by cell, {@link #CELLS} of them: the blocks, then the loose pieces in the free cells from the top. */
static List<Piece> pack(List<Piece> pieces){
	var blocks=new ArrayList<Block>();
	var loose=pieces.stream().filter(p -> p.group==null).collect(toList());
	for(Combat group : Combat.values()){
		var gear=pieces.stream().filter(p -> p.group==group).sorted(BY_USES.thenComparing(GEAR_ORDER))
			.collect(toList());
		int frequent=gear.stream().filter(p -> !p.special).mapToInt(Piece::getUses).max().orElse(0);
		Map<Slot,Piece> core=new LinkedHashMap<>();
		List<Piece> extras=new ArrayList<>();
		for(Piece piece : gear){
			boolean mainWeapon=piece.slot()==Slot.WEAPON && !core.containsKey(Slot.WEAPON);
			if(piece.special || !mainWeapon && piece.uses*2 < frequent || core.putIfAbsent(piece.slot(),piece)!=null){
				extras.add(piece);
			}
		}
		List<Piece> ordered=new ArrayList<>(core.values());
		ordered.sort(GEAR_ORDER);
		extras.sort(WEAPON_FIRST.thenComparing(GEAR_ORDER));
		ordered.addAll(extras);
		if(core.size()<2) loose.addAll(ordered);
		else blocks.add(new Block(ordered,core.size()));
	}
	blocks.sort(Comparator.comparingInt((Block b) -> -b.gear.size()).thenComparingInt(b -> -b.core));
	loose.sort(WEAPON_FIRST.thenComparingInt((Piece p) -> p.group==null ? Combat.values().length : p.group.ordinal())
		.thenComparing(GEAR_ORDER));
	var cells=new Piece[CELLS];
	// Keep all short switches together in the first pair. If the blocks cannot be separated,
	// keep them in click order across successive pairs instead.
	if(!blocks.isEmpty() && (pieces.size()<=PAIR || !place(cells,blocks,loose))){
		int i=0;
		for(var block : blocks)
			for(var piece : block.gear)
				if(i<CELLS) cells[rowCell(i++)]=piece;
		if(pieces.size()<=PAIR){
			for(var piece : loose) cells[rowCell(i++)]=piece;
			return Arrays.asList(cells);
		}
	}
	var rest=loose.iterator();
	for(int i=0;i<CELLS && rest.hasNext();i++)
		if(cells[i]==null) cells[i]=rest.next();
	return Arrays.asList(cells);
}

@Value
private static class Block {
	List<Piece> gear;
	int core;
}

/**
 * Try whole blocks in row pairs, then just cores, then the same in column pairs.
 * Blocks stay in order. At a fixed height the earliest fit always leaves the longest
 * suffix for later blocks. Trying column heights in order minimizes occupied rows.
 */
private static boolean place(Piece[] cells,List<Block> blocks,List<Piece> loose){
	if(blocks.stream().mapToInt(b -> b.gear.size()).sum()>CELLS) return false;
	for(boolean columns : new boolean[]{false,true})
		for(boolean cores : new boolean[]{false,true})
			attempt: for(int rows=columns ? 1 : 7;rows<=7;rows++){
				int width=columns ? rows*2 : PAIR, next=0;
				var extras=new ArrayList<Piece>();
				for(var block : blocks){
					int size=cores ? block.core : block.gear.size();
					if(next%width+size>width) next+=width-next%width;
					if(size>width || next+size>rows*4){
						Arrays.fill(cells,null);
						continue attempt;
					}
					for(int i=0;i<size;i++,next++)
						cells[columns ? columnCell(next%width,next/width) : rowCell(next)]=block.gear.get(i);
					extras.addAll(block.gear.subList(size,block.gear.size()));
				}
				loose.addAll(extras);
				return true;
			}
	return false;
}

/** Zero-based paired-row click path: cells 1, 5, 2, 6, 3, 7, 4, 8; then 9, 13, ... */
static int rowCell(int index){return index>=24 ? index : index/8*8+index % 2*4+index % 8/2;}

/** Zero-based paired-column click path: cells 1, 2, 5, 6, ... on the left side, 3, 4, 7, 8, ... on the right. */
static int columnCell(int index,int side){return index/2*4+index % 2+side*2;}
}

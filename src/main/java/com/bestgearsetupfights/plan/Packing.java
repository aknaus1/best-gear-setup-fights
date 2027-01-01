package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.calc.EngineAccess;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.stream.Collectors;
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
private static final int SHARED_BLOCK=8;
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
	var rows=new ArrayList<>(plan.getRows());
	var specs=new ArrayList<>(plan.getSpecs());
	for(var room : plan.getGroups()){
		rows.addAll(room.getRows());
		specs.addAll(room.getSpecs());
	}
	var pieces=new ArrayList<Piece>();
	for(Gear item : plan.getCarried()){
		int[] uses=new int[Combat.values().length];
		for(var row : rows)
			if(row.getStyle()!=null && wears(row.getOutfit(),item)) uses[row.getStyle().ordinal()]++;
		Combat group=null;
		for(Combat combat : Combat.values())
			if(uses[combat.ordinal()] > (group==null ? 0 : uses[group.ordinal()])) group=combat;
		boolean special=group==null;
		for(var spec : specs)
			if(group==null && wears(spec.getHeld(),item)) group=EngineAccess.classOf(spec.getHeld());
		pieces.add(new Piece(item,group,special,special ? 0 : uses[group.ordinal()],
			group==Combat.MAGIC ? item.getMagicStr() : group==Combat.RANGED ? item.getRangedStr() : item.getMeleeStr(),
			group==Combat.MAGIC ? item.getMagicBonus() : group==Combat.RANGED ? item.getRangedBonus()
				: Math.max(item.getStabBonus(),Math.max(item.getSlashBonus(),item.getCrushBonus()))));
	}
	var cells=new ArrayList<Gear>();
	pack(pieces).forEach(piece -> cells.add(piece==null ? null : piece.item));
	return cells;
}

private static boolean wears(Outfit outfit,Gear item){
	return outfit!=null && (item.equals(outfit.getLoadedAmmo()) || item.getSlot()!=null && item.equals(outfit.get(item.getSlot())));
}

/** The pieces by cell, {@link #CELLS} of them: the blocks, then the loose pieces in the free cells from the top. */
static List<Piece> pack(List<Piece> pieces){
	var blocks=new ArrayList<Block>();
	var loose=pieces.stream().filter(p -> p.group==null).collect(Collectors.toList());
	for(Combat group : Combat.values()){
		var gear=pieces.stream().filter(p -> p.group==group).sorted(BY_USES.thenComparing(GEAR_ORDER))
			.collect(Collectors.toList());
		int frequent=gear.stream().filter(p -> !p.special).mapToInt(Piece::getUses).max().orElse(0);
		var seen=new HashSet<Slot>();
		var ordered=new ArrayList<Piece>();
		var extras=new ArrayList<Piece>();
		for(Piece piece : gear){
			if(!piece.special && (piece.slot()==Slot.WEAPON || piece.uses*2>=frequent) && seen.add(piece.slot()))
				ordered.add(piece);
			else extras.add(piece);
		}
		ordered.sort(GEAR_ORDER);
		extras.sort(WEAPON_FIRST.thenComparing(GEAR_ORDER));
		ordered.addAll(extras);
		if(seen.size()<2) loose.addAll(ordered);
		else blocks.add(new Block(ordered,seen.size()));
	}
	// The largest switch leads, whatever its class.
	blocks.sort(Comparator.comparingInt((Block b) -> -b.gear.size()).thenComparingInt(b -> -b.core));
	loose.sort(WEAPON_FIRST.thenComparingInt(p -> p.group==null ? Combat.values().length : p.group.ordinal())
		.thenComparing(GEAR_ORDER));
	List<Piece> cells=new ArrayList<>(Collections.nCopies(CELLS,null));
	if(!blocks.isEmpty() && (pieces.size()<=SHARED_BLOCK || !place(blocks,cells,loose))){
		// Small switches share a row pair with loose pieces. Oversized switches keep the same click order.
		int i=0;
		for(var block : blocks){
			for(var piece : block.gear){
				if(i==CELLS) return cells;
				cells.set(rowCell(i++),piece);
			}
		}
		if(pieces.size()<=SHARED_BLOCK){
			for(var piece : loose) cells.set(rowCell(i++),piece);
			return cells;
		}
	}
	var rest=loose.iterator();
	for(int i=0;i<CELLS && rest.hasNext();i++)
		if(cells.get(i)==null) cells.set(i,rest.next());
	return cells;
}

@Value
private static class Block {
	List<Piece> gear;
	int core;
}

/** Try whole blocks before cores, paired rows before paired columns. */
private static boolean place(List<Block> blocks,List<Piece> cells,List<Piece> loose){
	if(blocks.stream().mapToInt(b -> b.gear.size()).sum()>CELLS) return false;
	for(boolean columns : List.of(false,true)){
		for(boolean core : List.of(false,true)){
			int[] sizes=blocks.stream().mapToInt(b -> core ? b.core : b.gear.size()).toArray();
			int[] starts=starts(sizes,columns);
			if(starts==null) continue;
			for(int b=0;b<sizes.length;b++){
				var gear=blocks.get(b).gear;
				for(int i=0;i<sizes[b];i++){
					int at=starts[b]+i;
					cells.set(columns ? columnCell(at%14,at/14) : rowCell(at),gear.get(i));
				}
				loose.addAll(gear.subList(sizes[b],gear.size()));
			}
			return true;
		}
	}
	return false;
}

/**
 * Left-align every block in its pair. In rows the earliest fit always wins. In columns try every split
 * between the left and right pairs, preferring more blocks on the left when the heights tie.
 */
private static int[] starts(int[] sizes,boolean columns){
	int[] starts=new int[sizes.length];
	int split=sizes.length;
	if(columns){
		int right=0,left=Arrays.stream(sizes).sum(),height=8;
		for(int i=sizes.length;i>0;i--){
			int rows=(Math.max(left,right)+1)/2;
			if(rows<height){
				height=rows;
				split=i;
			}
			right+=sizes[i-1];
			left-=sizes[i-1];
		}
		if(height>7) return null;
	}
	int next=0;
	for(int i=0;i<sizes.length;i++){
		if(i==split) next=14;
		if(!columns){
			if(sizes[i]>8) return null;
			if(next%8+sizes[i]>8) next+=8-next%8;
		}
		starts[i]=next;
		next+=sizes[i];
	}
	return next<=CELLS ? starts : null;
}

/** Zero-based paired-row click path: cells 1, 5, 2, 6, 3, 7, 4, 8; then 9, 13, ... */
static int rowCell(int index){return index>=24 ? index : index/8*8+index % 2*4+index % 8/2;}

/** Zero-based paired-column click path: cells 1, 2, 5, 6, ... on the left side, 3, 4, 7, 8, ... on the right. */
static int columnCell(int index,int side){return index/2*4+index % 2+side*2;}
}

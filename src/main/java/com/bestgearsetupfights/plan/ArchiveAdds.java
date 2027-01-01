package com.bestgearsetupfights.plan;

import com.bestgearsetupfights.data.Combat;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Spell;

/** Optional wind charging and adjacent corpse clears. Apply to borrowed outfits as well as fresh searches. */
public final class ArchiveAdds{
private ArchiveAdds(){}

/** Only the Venator gets a bounce onto Xarth. Do not score splash damage against an imaginary second corpse. */
public static boolean allows(int id,Gear weapon,Spell spell,Combat style){
	if(id==16653)return spell!=null&&spell.getLowerName().startsWith("wind ");
	if(id!=16687)return true;
	return style==Combat.RANGED?weapon!=null&&!weapon.getSubcategory().equals("chinchompa"):spell!=null&&spell.getLowerName().startsWith("water ");}
}

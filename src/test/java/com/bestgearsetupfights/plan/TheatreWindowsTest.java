package com.bestgearsetupfights.plan;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.calc.Specials;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Monsters;
import com.bestgearsetupfights.data.OwnershipRules;
import com.bestgearsetupfights.data.Slot;
import com.bestgearsetupfights.data.WikiData;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Test;

public class TheatreWindowsTest implements FightPlan.Model
{
	private final Outfit whip = weapon(4151);
	private final Outfit scythe = weapon(22325);
	private final Outfit hammer = weapon(13576);
	private final Outfit halberd = weapon(23987);
	private boolean sote;
	private int covered = -1;
	private double regen;

	private static Outfit weapon(int id)
	{
		var weapon = new Gear();
		weapon.setId(id);
		weapon.setName("weapon " + id);
		weapon.setSlot(Slot.WEAPON);
		var outfit = new Outfit();
		outfit.set(Slot.WEAPON, weapon);
		return outfit;
	}

	public boolean sote(int i) {return sote;}
	public int bloat(Outfit outfit, int i) {return sote ? 0 : outfit.equals(scythe) ? 5 : 4;}
	public double regen(Outfit outfit) {return regen;}
	public int energy(Outfit outfit) {return outfit.equals(hammer) ? 50 : 30;}
	public List<Outfit> specs(Outfit worn) {return List.of(sote ? hammer : halberd);}
	public Specials team(int i, int third) {return Specials.NONE.withDragonWarhammer(third == covered ? 1 : 0);}

	public Specials landed(Outfit held, Specials drains, double damage)
	{
		return held.equals(hammer) ? drains.withDragonWarhammer(1) : drains;
	}

	public double[] spec(Outfit held, int i, Specials drains)
	{
		return held.equals(hammer) ? new double[]{3, 20, 1} : new double[]{4.2, 36, 1};
	}

	public double dps(Outfit held, int i, Specials drains)
	{
		return drains.isAny() ? 20 : held.equals(scythe) ? 9.9 : 10;
	}

	private FightPlan.Specs window(double hp)
	{
		return new FightPlan.Specs(new double[]{hp}, new String[]{"room"}, new double[]{hp}, this, true, new int[]{1});
	}

	private FightPlan.Plan plan(double hp, int slots)
	{
		return FightPlan.plan(List.of(whip, scythe), new double[]{hp}, new String[]{"room"}, new double[]{hp}, this,
			true, slots, new int[]{1}, Set.of(), FightPlan.ANY, () -> false, false);
	}

	@Test
	public void eachMazeResetsTheOpenerAndPreservesEnergy()
	{
		sote = true;
		// One drained third takes 3 + (300 - 20) / 20 = 17 seconds. The others each take 30.
		for (int third = 0; third < 3; third++)
		{
			var one = new FightPlan.Spec(hammer, 0, 1, true, third);
			assertArrayEquals(new double[]{77}, window(900).seconds(List.of(whip), List.of(one)), 1e-8);
		}
		var result = plan(900, 1);
		assertEquals(64, result.getTotal(), 1e-8);
		assertEquals(List.of(new FightPlan.Spec(hammer, 0, 1, true, 0),
			new FightPlan.Spec(hammer, 0, 1, true, 1)), result.getSpecs());
		// Enough regeneration during the first two thirds pays for one more opener.
		regen = 1.5;
		assertEquals(51, plan(900, 1).getTotal(), 1e-8);
	}

	@Test
	public void teammateOpenerLeavesOtherThirdsForPersonalDrains()
	{
		sote = true;
		covered = 1;
		var result = plan(900, 1);
		assertEquals(49, result.getTotal(), 1e-8);
		assertEquals(List.of(new FightPlan.Spec(hammer, 0, 1, true, 0),
			new FightPlan.Spec(hammer, 0, 1, true, 2)), result.getSpecs());
	}

	@Test
	public void damagePerDownCanOutrankContinuousDps()
	{
		// Six 24-damage whip swings vs five 29.7-damage scythe swings.
		assertEquals(14.4, window(144).alone(whip)[0], 1e-8);
		assertEquals(14.4, window(148.5).alone(scythe)[0], 1e-8);
		assertEquals(scythe, plan(300, 0).getWorn());
	}

	@Test
	public void onlyOneSlowSpecialPerDownCanHideItsCooldown()
	{
		// The halberd beats the whip on damage per hit but loses on sustained DPS.
		var window = window(120);
		var plain = new FightPlan.Plan(whip, List.of(), null, List.of(whip), window.alone(whip), List.of(), 100);
		var uses = window.allocate(plain, List.of(halberd));
		assertEquals(List.of(new FightPlan.Spec(halberd, 0, 1, false)), uses);
		assertEquals(2.4 + (120 - 36) / 10.0, window.seconds(plain.getUsed(), uses)[0], 1e-8);
	}

	@Test
	public void realBloatKitPacksTheCrystalHalberdAsASpecial() throws Exception
	{
		var gson = RuneLiteAPI.GSON;
		OwnershipRules.init(gson);
		var data = WikiData.get(gson).gameData(gson);
		OwnershipRules.load();
		var account = Account.builder().owned(OwnedItems.Snapshot.of(Map.of(4151, 1L, 23987, 1L, 12954, 1L))).build();
		var limits = FightSearch.limits(account);
		var tob = Fights.get("theatre of blood");
		var choices = FightChoices.NONE;
		int count = 0;
		for (int g = 0; g < tob.getGroups().size(); g++)
		{
			count += tob.getGroups().get(g).getTargets().size();
			if (g != 1) choices = choices.withIncluded(g, false);
		}
		var bloat = Monsters.get(gson).monster("pestilent bloat (normal)");
		var target = FightSearch.searchTarget(data, bloat, Set.of(), account, limits, false, true, false, 1, () -> false, f -> {});
		var request = FightPlanner.Request.builder().fight(tob).targets(Collections.nCopies(count, target))
			.choices(choices).party(4).limits(limits).build();
		var result = FightPlanner.plan(request, () -> false);
		var room = result.getGroups().get(0);
		assertEquals(1, room.getRows().size());
		assertEquals(4151, room.getRows().get(0).getOutfit().getWeapon().getId());
		assertEquals(List.of(23987), result.specItems());
		assertEquals(23987, room.getSpecs().get(0).getHeld().getWeapon().getId());
	}
}

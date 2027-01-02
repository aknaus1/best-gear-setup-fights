package com.bestgearsetupfights;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.calc.DrainSpecs;
import com.bestgearsetupfights.calc.Limits;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.SpecEnergy;
import com.bestgearsetupfights.calc.SpellFilter;
import com.bestgearsetupfights.calc.Style;
import com.bestgearsetupfights.calc.WeaponHands;
import com.bestgearsetupfights.calc.WeaponPoison;
import com.bestgearsetupfights.data.Combat;
import com.bestgearsetupfights.data.Game;
import com.bestgearsetupfights.data.OwnershipRules;
import com.bestgearsetupfights.data.WikiData;
import com.bestgearsetupfights.plan.FightChoices;
import com.bestgearsetupfights.plan.FightPlanner;
import com.bestgearsetupfights.plan.FightSearch;
import com.bestgearsetupfights.plan.Fights;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.runelite.client.config.ConfigManager;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class HostedRulesTest
{
	private final Map<String, String> saved = new HashMap<>();
	private final FightsPlugin plugin = new FightsPlugin();

	@Before
	public void setUp()
	{
		plugin.configManager = mock(ConfigManager.class);
		when(plugin.configManager.getConfiguration(eq("bestgearsetup"), anyString()))
			.thenAnswer(call -> saved.get(call.getArgument(1)));
	}

	private Account snapshot()
	{
		Account.AccountBuilder account = Account.builder().mode(SearchMode.UNLIMITED).shared(true);
		plugin.hostRules(account, "piety,fire", SpellFilter.parse(saved.get("blockedSpells"), null));
		return account.build();
	}

	@Test
	public void captureFiltersAndModifiersWithoutChangingStandaloneDefaults()
	{
		for (String key : List.of("attackXp", "strengthXp", "defenceXp", "membersItems",
			"requireAtlatlAmmoRecovery", "killSpecials"))
		{
			saved.put(key, "false");
		}
		for (String key : List.of("dmmItems", "bountyHunterItems", "betaItems", "preventManualCast",
			"charge", "sunfireRunes"))
		{
			saved.put(key, "true");
		}
		saved.put("weaponHands", "TWO_HANDED");
		saved.put("drainSpecs", "DAMAGE_ONLY");
		saved.put("specEnergy", "FULL_BAR");
		saved.put("weaponPoison", "POISON_PLUS_PLUS");
		Account account = snapshot();
		saved.clear();
		Limits limits = FightSearch.limits(account);
		assertFalse(limits.isAttackXp());
		assertFalse(limits.isStrengthXp());
		assertFalse(limits.isDefenceXp());
		assertFalse(limits.isMembersItems());
		assertFalse(limits.isRequireAtlatlAmmoRecovery());
		assertFalse(limits.isKillSpecials());
		assertTrue(limits.isDmmItems());
		assertTrue(limits.isBountyHunterItems());
		assertTrue(limits.isBetaItems());
		assertTrue(limits.isPreventManualCast());
		assertEquals(WeaponHands.TWO_HANDED, limits.getWeaponHands());
		assertEquals(DrainSpecs.DAMAGE_ONLY, limits.getDrainSpecs());
		assertEquals(SpecEnergy.FULL_BAR, limits.getSpecEnergy());
		assertEquals(WeaponPoison.POISON_PLUS_PLUS, account.getModifiers().getWeaponPoison());
		assertTrue(account.getModifiers().isCharge());
		assertTrue(account.getModifiers().isMarkOfDarkness());
		saved.put("blockedSpells", "Mark of Darkness");
		assertFalse(snapshot().getModifiers().isMarkOfDarkness());
		assertTrue(account.getModifiers().isSunfireRunes());
		assertTrue(account.getModifiers().getUnlocks().contains("fire"));
		saved.put("weaponHands", "obsolete");
		assertEquals(FightSearch.limits(Account.builder().mode(SearchMode.UNLIMITED).build()), FightSearch.limits(snapshot()));
	}

	@Test
	public void zulrahSearchSkipsDisabledTabsAndInvalidatesCachedTargets() throws Exception
	{
		OwnershipRules.init(RuneLiteAPI.GSON);
		Game game = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		FightSearch search = new FightSearch(RuneLiteAPI.GSON);
		try
		{
			for (String key : List.of("styleMagic", "styleAtlatl", "styleSlash", "styleStab", "styleCrush",
				"killSpecials", "defenceXp"))
			{
				saved.put(key, "false");
			}
			saved.put("weaponHands", "ONE_HANDED");
			FightPlanner.Result result = plan(game, search);
			assertTrue(result.getSpecs().isEmpty());
			assertNotNull(result.getWorn());
			for (FightPlanner.Row row : result.getRows())
			{
				assertEquals(Set.of(Style.Type.RANGED), row.getSearched().getTyped().keySet());
				assertFalse(row.getOutfit().getWeapon().isTwoHanded());
				assertNotEquals("longrange", row.getOutfit().getStyle().getStance());
			}
			FightPlanner.Searched first = result.getRows().get(0).getSearched();
			assertSame(first, plan(game, search).getRows().get(0).getSearched());
			saved.put("weaponPoison", "POISON_PLUS");
			assertNotSame(first, plan(game, search).getRows().get(0).getSearched());
			saved.put("killSpecials", "true");
			FightPlanner.Result specials = plan(game, search);
			for (FightPlanner.SpecUse spec : specials.getSpecs())
			{
				assertEquals(Style.Type.RANGED, com.bestgearsetupfights.calc.EngineAccess.tabType(spec.getHeld()));
			}
			assertTrue(specials.getRows().get(0).getSearched().getEngine()
				.specOutfits(specials.getWorn(), Combat.MELEE, () -> false).isEmpty());
			saved.put("styleRanged", "false");
			assertNull(plan(game, search).getWorn());
		}
		finally
		{
			search.stop();
		}
	}

	private FightPlanner.Result plan(Game game, FightSearch search) throws Exception
	{
		return plan(game, search, "zulrah");
	}

	@Test
	public void yamaUsesTheSavedHitOnlyOnHisOwnHealthBar() throws Exception
	{
		OwnershipRules.init(RuneLiteAPI.GSON);
		Game game = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		FightSearch search = new FightSearch(RuneLiteAPI.GSON);
		try
		{
			saved.put("killSpecials", "false");
			saved.put("styleMagic", "false");
			saved.put("styleAtlatl", "false");
			saved.put("styleRanged", "false");
			var before = plan(game, search, "yama").rows;
			saved.put("specElderMaul", "1");
			var after = plan(game, search, "yama").rows;
			assertEquals(5, after.size());
			for (int i = 0; i < after.size(); i++)
			{
				var original = before.get(i);
				var changed = after.get(i);
				if (i == 0 || i == 4)
				{
					int defence = original.engine().monster.getDefenceLevel();
					assertTrue(defence > 145);
					assertEquals(Math.max(145, defence - defence * 35 / 100),
						changed.engine().monster.getDefenceLevel());
					assertTrue(changed.seconds < original.seconds);
				}
				else
				{
					assertSame(original.label, original.searched, changed.searched);
				}
			}
			saved.put("specElderMaul", "0");
			var restored = plan(game, search, "yama").rows;
			for (int i = 0; i < before.size(); i++)
				assertSame(before.get(i).searched, restored.get(i).searched);
		}
		finally
		{
			search.stop();
		}
	}

	private FightPlanner.Result plan(Game game, FightSearch search, String fight) throws Exception
	{
		CompletableFuture<FightPlanner.Result> done = new CompletableFuture<>();
		search.start(FightSearch.Job.builder().fight(Fights.get(fight)).account(snapshot()).data(game).build(),
			generation -> new FightSearch.Listener()
			{
				public void progress(double fraction) {}
				public void failed(Throwable failure) { done.completeExceptionally(failure); }
				public void done(FightPlanner.Result result, FightChoices layout) { done.complete(result); }
			});
		return done.get(1, TimeUnit.MINUTES);
	}
}

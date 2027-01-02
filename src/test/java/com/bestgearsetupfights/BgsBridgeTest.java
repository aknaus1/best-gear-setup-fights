package com.bestgearsetupfights;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.EngineAccess;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.calc.TestFactories;
import com.bestgearsetupfights.data.Game;
import com.bestgearsetupfights.data.Monsters;
import com.bestgearsetupfights.data.WikiData;
import com.bestgearsetupfights.plan.FightPlanner;
import com.bestgearsetupfights.plan.FightPlans;
import com.bestgearsetupfights.plan.FightSearch;
import com.bestgearsetupfights.ui.FightSection;
import com.bestgearsetupfights.calc.Levels;
import com.bestgearsetupfights.data.Slot;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.awt.image.BufferedImage;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.ChatMessageType;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.GameObject;
import net.runelite.api.InstanceTemplates;
import net.runelite.api.ItemContainer;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameTick;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.GameState;
import net.runelite.api.Skill;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Before;
import org.junit.Test;

/** The client side of Best Gear Setup's extension messages, driven as Best Gear Setup sends them. */
public class BgsBridgeTest
{
	@Test
	public void formsSelectExactPagesWithoutReplacingTheRaid() throws Exception
	{
		hostRaid("Tombs of Amascut");
		form(11790, "Praying melee");
		form(11791, "Praying ranged");
		form(11792, "Praying magic");
		assertTrue(encounter("akkha"));
		assertPage("Praying magic");
		form(11797, "Shadows");
		form(11790, "Praying melee");
		form(11794, "Last stand");
		form(11795, "Last stand");
		for (int first : new int[]{11753, 11756})
		{
			form(first, "P2 shield, magic");
			form(first + 1, "P2 shield, ranged");
			form(first + 2, "P2 core");
			form(first, "P2 shield, magic");
			form(first == 11753 ? 11771 : 11770, "P2 core");
		}
		form(11761, "P3");
		form(11762, "P3");
		SwingUtilities.invokeAndWait(() -> ((javax.swing.AbstractButton) find(plugin.section, "pageNext")).doClick(0));
		for (int id = 11761; id <= 11764; id++)
			form(id, "P4");
		form(11771, "P2 core");
		form(11763, "P3");
		assertEquals(List.of("tombs of amascut"), plans);
	}

	private void form(int id, String page) throws Exception
	{
		var match = FightPlans.byId(plugin.data, id);
		AtomicBoolean handled = new AtomicBoolean();
		receive("bestgearsetupfights", "encounter", "version", 1, "npcId", id,
			"monsters", match == null ? List.of() : List.of(match.getName()), "handled", handled);
		assertTrue("NPC " + id, handled.get());
		assertPage(page);
	}

	private void assertPage(String label) throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			Object selected = ((JComboBox<?>) find(plugin.section, "pageTitle")).getSelectedItem();
			assertTrue(selected.toString(), selected.toString().endsWith(label));
		});
	}

	private void raidImages()
	{
		when(plugin.itemManager.getImage(anyInt())).thenAnswer(i ->
			new AsyncBufferedImage(plugin.clientThread, 36, 32, BufferedImage.TYPE_INT_ARGB));
	}

	private void hostRaid(String raid) throws Exception
	{
		raidImages();
		host();
		picks = false;
		receive("bestgearsetupfights", "account", snapshot(1, raid));
		receive("bestgearsetupfights", "selected", "version", 1, "selected", true);
		flush();
	}

	@Test
	public void theBaboonPathAndBaBaShareOneHostedRaidPlan() throws Exception
	{
		hostRaid("Tombs of Amascut");
		for (int id = 11709; id <= 11718; id++)
		{
			assertTrue("path NPC " + id, encounter(FightPlans.byId(plugin.data, id).getName()));
		}
		// Engage the boss, her summon, and the boss again across all three forms.
		for (int id : new int[]{11778, 11781, 11779, 11780, 11778})
		{
			assertTrue("boss room NPC " + id, encounter(FightPlans.byId(plugin.data, id).getName()));
			SwingUtilities.invokeAndWait(() ->
				assertEquals("Ba-Ba", ((JComboBox<?>) find(plugin.section, "pageTitle")).getSelectedItem()));
		}
		assertEquals(List.of("tombs of amascut"), plans);
		assertFalse(encounter("abyssal demon"));
	}

	@Test
	public void maidenChangesAndLargeWavesKeepFollowingThroughVerzik() throws Exception
	{
		hostRaid("Theatre of Blood");
		form(8360, "Maiden");
		form(8361, "Maiden");
		form(8366, "Nylocas");
		form(8362, "Maiden");
		form(8363, "Maiden");
		form(8359, "Bloat");
		form(8345, "Melee waves");
		form(8352, "Ranged waves");
		form(8347, "Magic waves");
		form(8356, "Vasilias magic");
		form(8388, "Sotetseg");
		form(8340, "Xarpus");
		form(8370, "P1");
		form(8372, "P2");
		form(8385, "Red crabs");
		form(8372, "P2");
		form(8374, "P3");
		form(8381, "P3");
		assertEquals(List.of("theatre of blood"), plans);
		assertFalse(encounter("pestilent bloat (deadman) (permanent)"));
	}

	@Test
	public void theatreModesFollowTheSamePages() throws Exception
	{
		hostRaid("Theatre of Blood");
		for (int offset : new int[]{0, 8})
		{
			form(10814 + offset, "Maiden");
			form(10820 + offset, "Nylocas");
			form(10817 + offset, "Maiden");
		}
		form(10783, "Melee waves");
		form(10801, "Ranged waves");
		form(10805, "Magic waves");
		form(10787, "Vasilias melee");
		form(10810, "Vasilias ranged");
		form(10868, "Sotetseg");
		form(10768, "Xarpus");
		form(10848, "P1");
		form(10833, "P2");
		form(10852, "P3");
		assertEquals(List.of("theatre of blood"), plans);
	}

	@Test
	public void chambersAddsAndAlternateFormsKeepFollowingThroughOlm() throws Exception
	{
		hostRaid("Chambers of Xeric");
		form(7542, "Tekton");
		form(7544, "Enraged");
		form(7548, "Enraged");
		form(7585, "Ice demon");
		form(7586, "Ice demon");
		form(7570, "Guardians");
		form(7573, "Shamans");
		form(7575, "Shamans");
		form(7530, "Portal");
		form(7538, "Portal");
		form(7555, "Melee hand");
		form(7553, "Mage hand");
		form(7554, "Head");
		assertEquals(List.of("chambers of xeric"), plans);
		assertFalse(encounter("lizardman shaman (standard)"));
	}

	@Test
	public void pathAndShieldAddsKeepFollowingThroughWardens() throws Exception
	{
		hostRaid("Tombs of Amascut");
		form(11778, "Ba-Ba");
		form(11697, "Ba-Ba");
		form(11719, "Shield");
		form(11723, "Swarms");
		form(11719, "Shield");
		form(11726, "Arcane scarab");
		form(11727, "Arcane scarab");
		form(11729, "Arcane scarab");
		form(11721, "Kephri");
		form(11705, "Kephri");
		form(11732, "Enraged");
		form(11751, "Obelisk");
		form(11756, "P2 shield, magic");
		assertEquals(List.of("tombs of amascut"), plans);
	}

	@Test
	public void archiveAddsAndUnchosenRoomsKeepFollowingThroughOcellus() throws Exception
	{
		hostRaid("The Fractured Archive");
		form(16659, "Flying");
		form(16662, "Flying");
		form(16660, "Grounded");
		form(16653, "Grounded");
		form(16650, "Grounded");
		form(16687, "Grounded");
		form(16674, "P1");
		form(16676, "The Blade");
		form(16677, "P3");
		form(16679, "P3");
		assertEquals(List.of("the fractured archive"), plans);
		assertFalse(encounter("jelly (regular)"));
	}

	@Test
	public void clientSpellbookIdsHaveNoFallbackToOtherBooks()
	{
		assertEquals("standard", FightsPlugin.spellbook(0));
		assertEquals("ancient", FightsPlugin.spellbook(1));
		assertEquals("lunar", FightsPlugin.spellbook(2));
		assertEquals("arceuus", FightsPlugin.spellbook(3));
		assertEquals("unknown", FightsPlugin.spellbook(-1));
	}

	private WorldView enter(String name, int bit) throws Exception
	{
		hostRaid(name);
		var world = mock(WorldView.class);
		when(plugin.client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(plugin.client.getTopLevelWorldView()).thenReturn(world);
		when(world.isInstance()).thenReturn(true);
		when(world.isTopLevel()).thenReturn(true);
		when(plugin.client.getVarbitValue(bit)).thenReturn(bit == VarbitID.TOB_CLIENT_PARTYSTATUS ? 2 : 1);
		when(plugin.client.getItemContainer(anyInt())).thenReturn(mock(ItemContainer.class));
		tick();
		return world;
	}

	private void tick() throws Exception
	{
		plugin.onGameTick(new GameTick());
		flush();
	}

	private void challenge(String room, String target) throws Exception
	{
		message("Challenge complete: " + room + ". Duration: <col=ef1020>1:12</col>. Total: 5:00", target);
	}

	private void message(String text, String target) throws Exception
	{
		plugin.onChatMessage(new ChatMessage(null, ChatMessageType.GAMEMESSAGE, "", text, null, 0));
		assertPage(target);
	}

	@Test
	public void theatreStartsOnceAndAdvancesFromTheClearedRoom() throws Exception
	{
		enter("Theatre of Blood", VarbitID.TOB_CLIENT_PARTYSTATUS);
		assertPage("Maiden");
		form(8388, "Sotetseg");
		when(plugin.client.getVarbitValue(VarbitID.SPELLBOOK)).thenReturn(1);
		tick();
		assertPage("Sotetseg");
		String maiden = "Wave 'The Maiden of Sugadinti' (Normal Mode) complete!<br>Duration: 1:02";
		plugin.onChatMessage(new ChatMessage(null, ChatMessageType.PUBLICCHAT, "", maiden, null, 0));
		message("Wave 'The Maiden of Sugadinti' failed!", "Sotetseg");
		message(maiden, "Bloat");
		form(8388, "Sotetseg");
		message(maiden, "Sotetseg");
		message("Wave 'The Pestilent Bloat' (Entry Mode) complete!", "Melee waves");
		message("Wave 'The Nylocas' (Hard Mode) complete!", "Sotetseg");
		message("Wave 'Sotetseg' (Normal Mode) complete!", "Xarpus");
		message("Wave 'Xarpus' (Normal Mode) complete!", "P1");
		message("Wave 'The Final Challenge' (Normal Mode) complete!", "P1");
		when(plugin.client.getVarbitValue(VarbitID.TOB_CLIENT_PARTYSTATUS)).thenReturn(0);
		tick();
		message(maiden, "P1");
		when(plugin.client.getVarbitValue(VarbitID.TOB_CLIENT_PARTYSTATUS)).thenReturn(2);
		tick();
		assertPage("Maiden");
		assertEquals(List.of("theatre of blood"), plans);
	}

	@Test
	public void theatreClearWhileDeadSurvivesRevivalAndConnectionLoss() throws Exception
	{
		enter("Theatre of Blood", VarbitID.TOB_CLIENT_PARTYSTATUS);
		form(8388, "Sotetseg");
		when(plugin.client.getVarbitValue(VarbitID.TOB_CLIENT_PARTYSTATUS)).thenReturn(3);
		tick();
		assertPage("Sotetseg");
		message("Wave 'Sotetseg' (Normal Mode) complete!", "Xarpus");
		when(plugin.client.getVarbitValue(VarbitID.TOB_CLIENT_PARTYSTATUS)).thenReturn(2);
		tick();
		assertPage("Xarpus");
		for (var state : List.of(GameState.CONNECTION_LOST, GameState.LOADING, GameState.LOGGED_IN))
		{
			var event = new net.runelite.api.events.GameStateChanged();
			event.setGameState(state);
			when(plugin.client.getGameState()).thenReturn(state);
			plugin.onGameStateChanged(event);
			tick();
			assertPage("Xarpus");
		}
	}

	@Test
	public void tombsPuzzlesLeadToTheirBossAndBossesLeadToTheNextPath() throws Exception
	{
		enter("Tombs of Amascut", VarbitID.TOA_CLIENT_PARTYSTATUS);
		assertPage("Brawlers");
		challenge("Path of Apmeken", "Ba-Ba");
		challenge("Ba-Ba", "Shield");
		challenge("Path of Scabaras", "Shield");
		challenge("Kephri", "Praying melee");
		challenge("Path of Het", "Praying melee");
		challenge("Akkha", "Zebak");
		challenge("Path of Crondis", "Zebak");
		challenge("Zebak", "Obelisk");
		form(11761, "P3");
		challenge("The Wardens", "P3");
	}

	@Test
	public void tombsClearingZebakFirstLeavesAllOtherPathsAndSkipsRepeats() throws Exception
	{
		enter("Tombs of Amascut", VarbitID.TOA_CLIENT_PARTYSTATUS);
		challenge("Path of Crondis", "Zebak");
		challenge("Zebak", "Brawlers");
		challenge("Path of Apmeken", "Ba-Ba");
		challenge("Ba-Ba", "Shield");
		challenge("Zebak", "Shield");
		challenge("Kephri", "Praying melee");
		challenge("Akkha", "Obelisk");
		when(plugin.client.getVarbitValue(VarbitID.TOA_CLIENT_PARTYSTATUS)).thenReturn(0);
		tick();
		when(plugin.client.getVarbitValue(VarbitID.TOA_CLIENT_PARTYSTATUS)).thenReturn(1);
		tick();
		assertPage("Brawlers");
	}

	@Test
	public void archiveAdvancesOneStageEvenWhenTheOtherBossWasFought() throws Exception
	{
		enter("The Fractured Archive", VarbitID.TFA_CLIENT_PARTYSTATUS);
		assertPage("Flying");
		challenge("The Archive Guardian", "Ezekiel");
		when(plugin.client.getVarbitValue(VarbitID.TFA_CLIENT_SPECTATE_MODE)).thenReturn(1);
		tick();
		challenge("Bork & the Smorks", "Moia");
		when(plugin.client.getVarbitValue(VarbitID.TFA_CLIENT_SPECTATE_MODE)).thenReturn(0);
		tick();
		assertPage("Moia");
		challenge("Dreadnoth the Jellied", "Dagon'hai");
		challenge("Dagon'hai Trio", "P1");
		challenge("Ocellus", "P1");
	}

	@Test
	public void chambersWaitsForAnOpenExitAndIgnoresAnUnloadedRoom() throws Exception
	{
		var world = enter("Chambers of Xeric", VarbitID.RAIDS_CLIENT_INDUNGEON);
		assertPage("Tekton");
		when(world.getSizeX()).thenReturn(104);
		when(world.getSizeY()).thenReturn(104);
		var map = mock(CollisionData.class);
		int[][] flags = new int[104][104];
		when(map.getFlags()).thenReturn(flags);
		when(world.getCollisionMaps()).thenReturn(new CollisionData[]{map});
		int[][][] chunks = new int[1][13][13];
		var room = InstanceTemplates.RAIDS_TEKTON;
		chunks[0][1][2] = room.getPlane() << 24 | room.getBaseX() / 8 << 14 | room.getBaseY() / 8 << 3;
		when(world.getInstanceTemplateChunks()).thenReturn(chunks);
		var gate = mock(GameObject.class);
		when(gate.getWorldView()).thenReturn(world);
		when(gate.getId()).thenReturn(30017);
		when(gate.getSceneMinLocation()).thenReturn(new Point(8, 16));
		var event = new GameObjectSpawned();
		event.setGameObject(gate);
		// An already passable exit on scene load is not evidence of a clear.
		flags[8][16] = 0;
		plugin.onGameObjectSpawned(event);
		tick();
		assertPage("Tekton");
		flags[8][16] = CollisionDataFlag.BLOCK_MOVEMENT_OBJECT;
		when(plugin.client.getVarbitValue(VarbitID.RAIDS_CLIENT_INDUNGEON)).thenReturn(0);
		tick();
		when(world.getPlane()).thenReturn(1);
		plugin.onGameObjectSpawned(event);
		tick();
		when(plugin.client.getVarbitValue(VarbitID.RAIDS_CLIENT_INDUNGEON)).thenReturn(1);
		tick();
		assertPage("Tekton");
		when(world.getPlane()).thenReturn(0);
		tick();
		assertPage("Tekton");
		flags[8][16] = 0;
		tick();
		assertPage("Ice demon");
		form(7544, "Enraged");
		tick();
		assertPage("Enraged");
		flags[8][16] = CollisionDataFlag.BLOCK_MOVEMENT_OBJECT;
		plugin.onGameObjectSpawned(event);
		tick();
		flags[8][16] = 0;
		chunks[0][1][2] = -1;
		tick();
		assertPage("Enraged");
	}

	@Test
	public void raidPublishesCurrentOffenceOnlyWhenItChanges() throws Exception
	{
		var view = plugin.section = mock(FightSection.class);
		var client = plugin.client;
		var world = mock(WorldView.class);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getTopLevelWorldView()).thenReturn(world);
		when(world.isInstance()).thenReturn(true);
		when(client.getItemContainer(anyInt())).thenReturn(mock(ItemContainer.class));
		when(client.getVarbitValue(VarbitID.TOA_CLIENT_PARTYSTATUS)).thenReturn(1);
		when(client.getBoostedSkillLevel(Skill.ATTACK)).thenReturn(117);
		when(client.getBoostedSkillLevel(Skill.STRENGTH)).thenReturn(118);
		when(client.getBoostedSkillLevel(Skill.RANGED)).thenReturn(112);
		when(client.getBoostedSkillLevel(Skill.MAGIC)).thenReturn(95);
		var kit = plugin.ownedItems.capture(SearchMode.INVENTORY_ONLY);
		tick();
		tick();
		verify(view).raid("toa", new FightSection.Raid(kit, "standard", new int[]{117, 118, 112, 95}), plugin.search);
		when(client.getBoostedSkillLevel(Skill.STRENGTH)).thenReturn(117);
		tick();
		verify(view).raid("toa", new FightSection.Raid(kit, "standard", new int[]{117, 117, 112, 95}), plugin.search);
		when(client.getVarbitValue(VarbitID.TOA_CLIENT_PARTYSTATUS)).thenReturn(0);
		tick();
		verify(view).raid(null, null, plugin.search);
		verifyNoMoreInteractions(view);
	}

	@Test
	public void onlyAnActiveRaidUsesTheCarriedKit()
	{
		var client = plugin.client;
		var world = mock(net.runelite.api.WorldView.class);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getTopLevelWorldView()).thenReturn(world);
		when(client.getVarbitValue(net.runelite.api.gameval.VarbitID.TOB_CLIENT_PARTYSTATUS)).thenReturn(1);
		assertNull(plugin.raid());
		when(world.isInstance()).thenReturn(true);
		assertNull(plugin.raid());
		when(client.getVarbitValue(net.runelite.api.gameval.VarbitID.TOB_CLIENT_PARTYSTATUS)).thenReturn(2);
		assertEquals("tob", plugin.raid());
		when(client.getVarbitValue(net.runelite.api.gameval.VarbitID.TOB_CLIENT_PARTYSTATUS)).thenReturn(0);
		when(client.getVarbitValue(net.runelite.api.gameval.VarbitID.TFA_CLIENT_PARTYSTATUS)).thenReturn(1);
		assertEquals("tfa", plugin.raid());
		when(client.getVarbitValue(net.runelite.api.gameval.VarbitID.TFA_CLIENT_SPECTATE_MODE)).thenReturn(1);
		assertNull(plugin.raid());
		when(client.getVarbitValue(net.runelite.api.gameval.VarbitID.TOA_CLIENT_PARTYSTATUS)).thenReturn(1);
		assertEquals("toa", plugin.raid());
		when(world.isInstance()).thenReturn(false);
		assertNull(plugin.raid());
		when(client.getVarbitValue(net.runelite.api.gameval.VarbitID.RAIDS_CLIENT_INDUNGEON)).thenReturn(1);
		assertEquals("cox", plugin.raid());
		when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		assertNull(plugin.raid());
	}

	@Test
	public void onlyTheSelectedFightHandlesItsOwnEncountersWithoutReplanning() throws Exception
	{
		host();
		planned();
		receive("bestgearsetupfights", "selected", "version", 1, "selected", true);
		int before = plans.size();
		assertTrue(encounter("zulrah (magma)"));
		assertFalse(encounter("kalphite queen (airborne)"));
		assertEquals(before, plans.size());
		receive("bestgearsetupfights", "selected", "version", 1, "selected", false);
		assertFalse(encounter("zulrah (serpentine)"));
	}

	private boolean encounter(String monster) throws Exception
	{
		AtomicBoolean handled = new AtomicBoolean();
		receive("bestgearsetupfights", "encounter", "version", 1, "monsters", List.of(monster), "handled", handled);
		return handled.get();
	}

	private Account budget(long bolts, Map<String, Object> shops) throws Exception
	{
		receive("bestgearsetupfights", "account", "version", 1, "owned", bolts == 0 ? Map.of() : Map.of(9144, bolts),
			"mode", "BUDGET", "budget", 10_000L, "locks", "", "excluded", List.of(), "target", "Zulrah (Serpentine)",
			"shops", shops);
		flush();
		return plugin.account(null);
	}

	private EngineAccess engine(Game data, Account account) throws Exception
	{
		var target = plugin.section.getFight().getGroups().get(0).getTargets().get(0);
		var monster = Monsters.get(RuneLiteAPI.GSON).monster(target.getMonster());
		var context = TestFactories.combatContext(monster, Levels.maxed(), false, false, null);
		return EngineAccess.of(data, context, FightSearch.limits(account), account.getOwned().getIds()::contains,
			id -> account.getOwned().getQuantities().getOrDefault(id, 0L), Map.of(9144, 100L, 4151, 9_000L));
	}

	@Test
	public void shopPurchasesUseTheHostsStockAndKeepGeRisk() throws Exception
	{
		host();
		when(plugin.configManager.getConfiguration("bestgearsetup", "noGe")).thenReturn("true");
		receive("bestgearsetupfights", "account", "version", 1, "owned", Map.of(), "mode",
			"BUDGET", "budget", 10_000L, "locks", "", "excluded", List.of(), "target", "Zulrah (Serpentine)");
		flush();
		assertNotNull("older host with No GE", FightSearch.limits(plugin.account(null)).getShopStock());
		assertTrue(plugin.account(null).isShopsUnavailable());
		when(plugin.configManager.getConfiguration("bestgearsetup", "noGe")).thenReturn("false");
		plugin.onConfigChanged(changed("bestgearsetup", "noGe"));
		flush();
		assertEquals(2, plans.size());
		assertNull(plugin.account(null).getShops());

		Game game = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		Account account = budget(0, Map.of("version", 1, "coins", Map.of(4151, 30), "other", Map.of(11840, "5 points")));
		var limits = FightSearch.limits(account);
		var engine = engine(game, account);
		var whip = game.findItem(4151);
		var access = engine.optimizer(limits).getAccess();
		assertEquals("no shop stocks it (No GE)", access.unusableReason(game.findItem(9144)));
		assertNull(access.unusableReason(whip));
		assertEquals(30L, engine.itemCost(whip));
		assertEquals(9_000L, engine.riskValue(whip));
		var view = new BestGearSetupPlugin(game, plugin);
		view.setAccount(account);
		assertFalse(account.isShopsUnavailable());
		assertEquals(30L, view.price(whip));
		assertEquals("5 points", view.shopCurrency(game.findItem(11840)));
		assertTrue(view.shopPriced(game.findItem(11840)));
		int before = plans.size();
		Account changed = budget(0, Map.of("version", 1, "coins", Map.of(4151, 45), "other", Map.of()));
		assertEquals(before + 1, plans.size());
		assertEquals(45L, engine(game, changed).itemCost(whip));
		assertNull(FightSearch.limits(budget(0, Map.of())).getShopStock());
	}

	@Test
	public void ammoBudgetUsesTheMissingStackAndReplansOnlyWhenItChanges() throws Exception
	{
		host();
		when(plugin.configManager.getConfiguration("bestgearsetup", "ammoCount")).thenReturn("1000");
		Game game = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		Outfit set = new Outfit();
		set.set(Slot.AMMO, game.findItem(9144));
		Account empty = budget(0, Map.of());
		assertEquals(100_000L, engine(game, empty).cost(set)[0]);
		assertEquals(1, plans.size());
		Account partial = budget(400, Map.of());
		assertEquals(60_000L, engine(game, partial).cost(set)[0]);
		var view = new BestGearSetupPlugin(game, plugin);
		view.setAccount(partial);
		assertEquals(1000, view.getAmmoCount());
		assertEquals(400L, view.heldQuantity(game.findItem(9144)));
		assertEquals(10_000L, engine(game, budget(900, Map.of())).cost(set)[0]);
		assertEquals(0L, engine(game, budget(1000, Map.of())).cost(set)[0]);
		assertEquals(4, plans.size());
		budget(1001, Map.of());
		assertEquals("enough already", 4, plans.size());
		when(plugin.configManager.getConfiguration("bestgearsetup", "ammoCount")).thenReturn("0");
		plugin.onConfigChanged(changed("bestgearsetup", "ammoCount"));
		flush();
		assertEquals("quantity changes replan", 5, plans.size());
		assertEquals(0L, engine(game, budget(0, Map.of())).cost(set)[0]);
	}

	private final List<PluginMessage> posted = new ArrayList<>();
	/** The fights the panel asked to plan. */
	private final List<String> plans = new ArrayList<>();
	private FightsPlugin plugin;
	/** Best Gear Setup's part: its Version picker has an offered entry picked, as it is by default. */
	private boolean picks = true;
	/** The plugin's own Mode and Budget settings. */
	private SearchMode mode = SearchMode.OWNED_ONLY;
	private String budget = "10m";

	@Before
	public void start() throws Exception
	{
		com.bestgearsetupfights.data.OwnershipRules.init(RuneLiteAPI.GSON);
		plugin = new FightsPlugin()
		{
			@Override
			public void plan()
			{
				plans.add(section.getFight().getKey());
			}
		};
		plugin.client = mock(Client.class);
		// The game cache isn't loaded while the plugin starts, as at client launch.
		when(plugin.client.getGameState()).thenReturn(GameState.STARTING);
		plugin.clientThread = new ClientThread()
		{
			@Override
			public void invoke(Runnable r)
			{
				r.run();
			}

			@Override
			public void invokeLater(Runnable r)
			{
				r.run();
			}
		};
		plugin.clientToolbar = mock(ClientToolbar.class);
		plugin.configManager = mock(ConfigManager.class);
		plugin.itemManager = mock(ItemManager.class);
		plugin.spriteManager = mock(SpriteManager.class);
		plugin.eventBus = new EventBus()
		{
			@Override
			public void post(Object event)
			{
				if (event instanceof PluginMessage)
				{
					PluginMessage message = (PluginMessage) event;
					posted.add(message);
					if (picks && "offer".equals(message.getName()))
					{
						plugin.bridge.onPluginMessage(new PluginMessage("bestgearsetupfights", "selected",
							Map.of("version", 1, "selected", message.getData().containsKey("entry"))));
					}
				}
			}
		};
		plugin.config = new FightsConfig()
		{
			@Override
			public SearchMode mode()
			{
				return mode;
			}

			@Override
			public String budget()
			{
				return budget;
			}
		};
		plugin.gson = RuneLiteAPI.GSON;
		plugin.ownedItems = new OwnedItems(plugin.configManager, plugin.itemManager);
		SwingUtilities.invokeAndWait(plugin::startUp);
		// The game data loads on the search thread and then plans a waiting fight: over before a test counts plans.
		java.util.concurrent.CountDownLatch loaded = new java.util.concurrent.CountDownLatch(1);
		plugin.search.submit(loaded::countDown);
		loaded.await();
		flush();
		when(plugin.client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
	}

	/** Best Gear Setup's Slayer task setting plans the hosted fight; this plugin's own tick is for its own panel. */
	@Test
	public void theHostsSlayerTaskSettingPlansAHostedFight() throws Exception
	{
		assertFalse("this plugin's setting, off by default", plugin.onTask());
		host();
		planned();
		assertFalse(plugin.onTask());
		assertNull("no tick while hosted", find(plugin.section, "onTask"));

		Object[] onTask = Arrays.copyOf(snapshot(1), snapshot(1).length + 2);
		onTask[onTask.length - 2] = "onTask";
		onTask[onTask.length - 1] = true;
		receive("bestgearsetupfights", "account", onTask);
		flush();
		assertTrue(plugin.onTask());
		assertEquals("planned again on task", 2, plans.size());
		receive("bestgearsetupfights", "account", onTask);
		flush();
		assertEquals("once", 2, plans.size());

		receive("bestgearsetupfights", "unhosted", "version", 1);
		flush();
		assertFalse("its own again", plugin.onTask());
	}

	@Test
	public void standaloneReadsPrayerUnlocksBeforePlanning() throws Exception
	{
		assertTrue(plugin.account(null).getLockedPrayers().isEmpty());
		when(plugin.configManager.getRSProfileConfiguration("bestgearsetup", "prayerUnlocks")).thenReturn("rigour");
		assertFalse(plugin.account(null).getLockedPrayers().contains("rigour"));
		assertTrue(plugin.account(null).getLockedPrayers().contains("augury"));
		when(plugin.client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(plugin.client.getIntStack()).thenReturn(new int[]{2});
		assertFalse("use saved unlocks until levels load", plugin.account(null).getLockedPrayers().contains("rigour"));
		verify(plugin.configManager, never()).setRSProfileConfiguration(eq(FightsConfig.GROUP), eq("prayerUnlocks"), anyString());
		when(plugin.client.getRealSkillLevel(Skill.HITPOINTS)).thenReturn(99);
		when(plugin.client.getVarbitValue(net.runelite.api.gameval.VarbitID.KR_KNIGHTWAVES_STATE)).thenReturn(8);
		when(plugin.client.getVarbitValue(5452)).thenReturn(1);
		assertEquals(Set.of("rigour", "deadeye", "mystic vigour", "zeal"), plugin.account(null).getLockedPrayers());
		verify(plugin.configManager).setRSProfileConfiguration(FightsConfig.GROUP, "prayerUnlocks", "augury,chivalry,piety");
		when(plugin.client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		when(plugin.configManager.getRSProfileConfiguration("bestgearsetup", "prayerUnlocks")).thenReturn(null);
		when(plugin.configManager.getRSProfileConfiguration(FightsConfig.GROUP, "prayerUnlocks")).thenReturn("augury,chivalry,piety");
		assertEquals(Set.of("rigour", "deadeye", "mystic vigour", "zeal"), plugin.account(null).getLockedPrayers());
	}

	/** Its Wilderness limit and the prayer unlocks it read are the hosted plan's. */
	@Test
	public void theHostsWildernessLimitAndPrayerUnlocksPlanAHostedFight() throws Exception
	{
		assertArrayEquals("this plugin's Wilderness items risked, 0 by default", new long[]{0, 0, 1_000_000, 0}, plugin.wildernessRisk());
		host();
		planned();
		assertArrayEquals("its limit is off by default", new long[]{0, 3, 1_000_000, 0}, plugin.wildernessRisk());
		assertEquals("before it has read any unlocks, all are assumed", Collections.emptySet(),
			plugin.account(null).getLockedPrayers());

		when(plugin.configManager.getConfiguration("bestgearsetup", "limitWildernessRisk")).thenReturn("true");
		when(plugin.configManager.getConfiguration("bestgearsetup", "maxExpensiveItems")).thenReturn("4");
		when(plugin.configManager.getConfiguration("bestgearsetup", "expensiveItemThreshold")).thenReturn("500k");
		when(plugin.configManager.getConfiguration("bestgearsetup", "maxTotalRisk")).thenReturn("2m");
		assertArrayEquals(new long[]{1, 4, 500_000, 2_000_000}, plugin.wildernessRisk());
		when(plugin.configManager.getConfiguration("bestgearsetup", "expensiveItemThreshold")).thenReturn("lots");
		assertArrayEquals("its default for what isn't an amount", new long[]{1, 4, 1_000_000, 2_000_000}, plugin.wildernessRisk());
		for (String key : new String[]{"limitWildernessRisk", "maxExpensiveItems", "expensiveItemThreshold", "maxTotalRisk"})
		{
			int before = plans.size();
			net.runelite.client.events.ConfigChanged event = new net.runelite.client.events.ConfigChanged();
			event.setGroup("bestgearsetup");
			event.setKey(key);
			plugin.onConfigChanged(event);
			flush();
			assertEquals(key + " plans the fight again", before + 1, plans.size());
		}

		when(plugin.configManager.getRSProfileConfiguration("bestgearsetup", "prayerUnlocks")).thenReturn("piety,chivalry,rigour");
		assertEquals(new HashSet<>(Arrays.asList("augury", "deadeye", "mystic vigour", "zeal")),
			plugin.account(null).getLockedPrayers());
		assertNull("no spinner while hosted", find(plugin.section, "wildernessItems"));
	}

	private static java.awt.Component find(java.awt.Container in, String name)
	{
		for (java.awt.Component c : in.getComponents())
		{
			java.awt.Component found = name.equals(c.getName()) ? c
				: c instanceof java.awt.Container ? find((java.awt.Container) c, name) : null;
			if (found != null)
			{
				return found;
			}
		}
		return null;
	}

	/** Twisted ancestral hat 24664 is folded into the ancestral hat until the cache, loaded by the login screen, names it. */
	@Test
	public void reskinsBecomeItemsOnceTheGameCacheHasLoaded() throws Exception
	{
		com.bestgearsetupfights.data.Game bundled = plugin.data;
		assertNull(bundled.getItem(com.bestgearsetupfights.data.Slot.HEAD, 24664));
		net.runelite.api.ItemComposition named = mock(net.runelite.api.ItemComposition.class);
		when(named.getName()).thenReturn("Twisted ancestral hat");
		when(plugin.client.getItemDefinition(org.mockito.ArgumentMatchers.anyInt())).thenReturn(named);
		host();
		planned();
		plans.clear();

		plugin.onGameStateChanged(new net.runelite.api.events.GameStateChanged());
		flush();
		assertNotSame("searches still reading the bundled items aren't changed under them", bundled, plugin.data);
		assertNull(bundled.getItem(com.bestgearsetupfights.data.Slot.HEAD, 24664));
		assertEquals("twisted ancestral hat", plugin.data.getItem(com.bestgearsetupfights.data.Slot.HEAD, 24664).getName());
		assertEquals("the shown fight is planned with them", 1, plans.size());

		plugin.onGameStateChanged(new net.runelite.api.events.GameStateChanged());
		flush();
		assertEquals("once", 1, plans.size());
	}

	private void receive(String namespace, String name, Object... keysAndValues) throws Exception
	{
		Map<String, Object> data = new HashMap<>();
		for (int i = 0; i < keysAndValues.length; i += 2)
		{
			data.put((String) keysAndValues[i], keysAndValues[i + 1]);
		}
		SwingUtilities.invokeAndWait(() -> plugin.bridge.onPluginMessage(new PluginMessage(namespace, name, data)));
	}

	/** Offered, then Best Gear Setup says "hosted" and moves the content into its own panel. */
	private JPanel host() throws Exception
	{
		plugin.bridge.offer();
		JPanel host = new JPanel();
		receive("bestgearsetupfights", "hosted", "version", 1);
		SwingUtilities.invokeAndWait(() -> host.add(plugin.section));
		return host;
	}

	private static Object[] snapshot(long budget)
	{
		return snapshot(budget, "Zulrah (Serpentine)");
	}

	/** Best Gear Setup's snapshot after it searched this target; null for one sent before any search. */
	private static Object[] snapshot(long budget, String target)
	{
		Object[] base = {"version", 1, "owned", new HashMap<>(Map.of(4151, 1L)), "mode", "UNLIMITED", "budget", budget,
			"locks", "", "excluded", List.of()};
		if (target == null)
		{
			return base;
		}
		Object[] with = Arrays.copyOf(base, base.length + 2);
		with[base.length] = "target";
		with[base.length + 1] = target;
		return with;
	}

	/** Best Gear Setup searched Zulrah, so its fight was planned once. */
	private void planned() throws Exception
	{
		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertEquals(Collections.singletonList("zulrah"), plans);
	}

	/** Lets the Swing work queued so far run. */
	private static void flush() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> { });
	}

	private void assertOffered(int from)
	{
		PluginMessage offer = posted.get(from);
		assertEquals("bestgearsetup", offer.getNamespace());
		assertEquals("extension", offer.getName());
		assertEquals(Integer.valueOf(1), offer.getData().get("version"));
		assertEquals("bestgearsetupfights", offer.getData().get("id"));
		assertEquals("Fight plan", offer.getData().get("title"));
		assertSame(plugin.section, offer.getData().get("component"));
		assertSame(plugin.hostedSettings, offer.getData().get("settings"));
		assertEquals("the raids are search items of their own",
			Arrays.asList("Chambers of Xeric", "Tombs of Amascut", "Theatre of Blood", "The Fractured Archive"), offer.getData().get("targets"));
		PluginMessage ask = posted.get(from + 1);
		assertEquals("account", ask.getName());
		assertEquals(Map.of("version", 1, "reply", "bestgearsetupfights"), ask.getData());
	}

	@Test
	public void offersOnStartAndOnReady() throws Exception
	{
		verify(plugin.clientToolbar).addNavigation(plugin.navButton);
		assertTrue("not offered from startUp", posted.isEmpty());
		plugin.onPluginChanged(new PluginChanged(plugin, true));
		assertEquals(2, posted.size());
		assertOffered(0);

		receive("bestgearsetup", "ready");
		assertEquals(4, posted.size());
		assertOffered(2);
	}

	@Test
	public void hostedRemovesTheButtonAndUnhostedRestoresIt() throws Exception
	{
		NavigationButton nav = plugin.navButton;
		receive("bestgearsetupfights", "hosted", "version", 2);
		verify(plugin.clientToolbar, never()).removeNavigation(any());

		JPanel host = host();
		verify(plugin.clientToolbar).removeNavigation(nav);
		assertTrue(plugin.section.isHosted());
		assertSame(host, plugin.section.getParent());

		// Best Gear Setup stops: the content arrives detached. Without a version the message isn't understood.
		SwingUtilities.invokeAndWait(() -> host.remove(plugin.section));
		receive("bestgearsetupfights", "unhosted");
		assertTrue(plugin.section.isHosted());
		receive("bestgearsetupfights", "unhosted", "version", 1);
		verify(plugin.clientToolbar, times(2)).addNavigation(nav);
		assertFalse(plugin.section.isHosted());
		assertTrue("back in this plugin's own panel", SwingUtilities.isDescendingFrom(plugin.section, plugin.panel));
		assertNotNull("with the saved fight, as the picker shows", plugin.section.getFight());
	}

	@Test
	public void theAccountSnapshotIsUsedWhileHosted() throws Exception
	{
		Object[] snapshot = {"version", 1, "owned", new HashMap<>(Map.of(4151, 1L, 12954, Long.MAX_VALUE)),
			"mode", "UNLIMITED", "budget", 50_000_000L, "locks", "WEAPON:4151", "excluded", List.of(11802)};
		plugin.bridge.offer();
		receive("bestgearsetupfights", "account", snapshot);
		assertFalse("not hosted yet", plugin.account(null).isShared());

		host();
		Account account = plugin.account(null);
		assertTrue(account.isShared());
		assertEquals(SearchMode.UNLIMITED, account.getMode());
		assertEquals(50_000_000L, account.getBudget());
		assertEquals(4151, account.getLocks().get(Slot.WEAPON).getItemId());
		assertEquals(Set.of(11802), account.getExcluded());
		assertFalse("this snapshot omits bank status", account.isBankKnown());
		assertEquals("owned or not", Long.valueOf(1), account.getOwned().getQuantities().get(12954));
		assertEquals("as held, for what a plan shows", Long.valueOf(Long.MAX_VALUE), account.getHeld().getQuantities().get(12954));
		assertTrue(account.getOwned().getIds().contains(4151));
		assertFalse("logged out with nothing remembered", account.isLevelsKnown());
		when(plugin.configManager.getRSProfileConfiguration(FightsConfig.GROUP, "levels")).thenReturn("60,70,65,75,80,77,85,90,64");
		when(plugin.configManager.getConfiguration(BgsBridge.HOST, "miningLevel")).thenReturn("0", "74");
		assertEquals(64, plugin.account(null).getModifiers().getMiningLevel());
		assertEquals(74, plugin.account(null).getModifiers().getMiningLevel());

		receive("bestgearsetupfights", "unhosted", "version", 1);
		assertFalse("back to this plugin's own items", plugin.account(null).isShared());
	}

	private static Object[] with(Object[] payload, Object... more)
	{
		Object[] all = Arrays.copyOf(payload, payload.length + more.length);
		System.arraycopy(more, 0, all, payload.length, more.length);
		return all;
	}

	@Test
	public void bankReadinessReplansEvenWhenQuantitiesStayTheSame() throws Exception
	{
		host();
		planned();
		assertFalse("an older host cannot confirm the bank", plugin.account(null).isBankKnown());
		for (Object value : List.of(false, "true", 1, true, true))
		{
			receive("bestgearsetupfights", "account", with(snapshot(1), "bankKnown", value));
			flush();
			assertEquals(Boolean.TRUE.equals(value), plugin.account(null).isBankKnown());
			assertEquals(Boolean.TRUE.equals(value) ? 2 : 1, plans.size());
		}
		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertFalse(plugin.account(null).isBankKnown());
		assertEquals(3, plans.size());
	}

	/** Only a Boolean true turns Tradeable only on; any other value, or none from an older host, leaves it off. */
	@Test
	public void tradeableOnlyIsTheHostsAndOnlyATrueBooleanTurnsItOn() throws Exception
	{
		assertFalse("this plugin's own settings have none", plugin.account(null).isTradeableOnly());
		host();
		receive("bestgearsetupfights", "account", with(snapshot(1), "tradeableOnly", true));
		Account account = plugin.account(null);
		assertTrue(account.isShared());
		assertTrue(account.isTradeableOnly());
		for (Object[] payload : new Object[][]{snapshot(1), with(snapshot(1), "tradeableOnly", false),
			with(snapshot(1), "tradeableOnly", "true"), with(snapshot(1), "tradeableOnly", 1)})
		{
			receive("bestgearsetupfights", "account", payload);
			assertTrue("a wrong type doesn't drop the snapshot", plugin.account(null).isShared());
			assertFalse(Arrays.toString(payload), plugin.account(null).isTradeableOnly());
		}
		receive("bestgearsetupfights", "account", with(snapshot(1), "tradeableOnly", true));
		receive("bestgearsetupfights", "unhosted", "version", 1);
		assertFalse("its own again", plugin.account(null).isTradeableOnly());
	}

	@Test
	public void aChangedTradeableOnlyPlansAgainAndAnUnchangedOneDoesNot() throws Exception
	{
		host();
		planned();
		receive("bestgearsetupfights", "account", with(snapshot(1), "tradeableOnly", true));
		flush();
		assertEquals("turned on", 2, plans.size());
		receive("bestgearsetupfights", "account", with(snapshot(1), "tradeableOnly", true));
		flush();
		assertEquals("the same again", 2, plans.size());
		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertEquals("turned off", 3, plans.size());
		receive("bestgearsetupfights", "account", with(snapshot(1), "tradeableOnly", false));
		flush();
		assertEquals("false is the same as none", 3, plans.size());
	}

	@Test
	public void tradeableOnlyReachesTheEngineAndChangesTheSearchKey()
	{
		Account account = Account.builder().mode(SearchMode.UNLIMITED).tradeableOnly(true).build();
		var limits = FightSearch.limits(account);
		assertTrue(limits.isTradeableOnly());
		assertNotEquals(limits, FightSearch.limits(account.toBuilder().tradeableOnly(false).build()));
	}

	private static Map<String, Object> message(Object... keysAndValues)
	{
		Map<String, Object> data = new HashMap<>();
		for (int i = 0; i < keysAndValues.length; i += 2)
		{
			data.put((String) keysAndValues[i], keysAndValues[i + 1]);
		}
		return data;
	}

	/** The reply to the account request can come on another thread, after the request and after "hosted". */
	@Test
	public void aLateAccountReplyFromAnotherThreadStillPlansOnce() throws Exception
	{
		host();
		flush();
		assertTrue("nothing to plan before the reply", plans.isEmpty());
		Thread client = new Thread(() -> plugin.bridge.onPluginMessage(new PluginMessage("bestgearsetupfights", "account",
			message(snapshot(1)))));
		client.start();
		client.join();
		flush();
		assertEquals(Collections.singletonList("zulrah"), plans);
		assertTrue(plugin.account(null).isShared());
	}

	/** A reply kept before "hosted" is handled, and followed after it, plans nothing more than being hosted does. */
	@Test
	public void aReplyOvertakingHostedPlansOnce() throws Exception
	{
		plugin.bridge.offer();
		java.util.concurrent.CountDownLatch kept = new java.util.concurrent.CountDownLatch(1);
		// Swing waits until the reply is kept, so "hosted", queued first, is handled after it.
		SwingUtilities.invokeLater(() ->
		{
			try
			{
				kept.await();
			}
			catch (InterruptedException e)
			{
				throw new IllegalStateException(e);
			}
		});
		Thread client = new Thread(() ->
		{
			plugin.bridge.onPluginMessage(new PluginMessage("bestgearsetupfights", "hosted", Map.of("version", 1)));
			plugin.bridge.onPluginMessage(new PluginMessage("bestgearsetupfights", "account", message(snapshot(1))));
			kept.countDown();
		});
		client.start();
		client.join();
		flush();
		flush();
		assertEquals(Collections.singletonList("zulrah"), plans);
	}

	/** The host sends the new account and then "selected" in one Swing event: the plan and layout are the new fight's. */
	@Test
	public void aTargetAndItsSelectionInOneEventPlanOnlyTheNewFight() throws Exception
	{
		host();
		planned();
		Outfit worn = new Outfit();
		worn.set(Slot.WEAPON, gear(12926, Slot.WEAPON));
		FightPlanner.Result result = new FightPlanner.Result(plugin.section.getFight(), null, worn, List.of(), 5,
			List.of(new FightPlanner.Row("Zulrah", "Zulrah", null, 1, worn, null, null, List.of(), 1, null, null, 0, 0)),
			List.of(), 100, List.of(), List.of());
		SwingUtilities.invokeAndWait(() -> plugin.section.showResult(result,
			FightSearch.Job.builder().account(Account.builder().build()).build()));
		receive("bestgearsetupfights", "selected", "version", 1, "selected", false);
		plans.clear();
		posted.clear();
		picks = false;
		SwingUtilities.invokeAndWait(() ->
		{
			plugin.bridge.onPluginMessage(new PluginMessage("bestgearsetupfights", "account", message(snapshot(1, "Theatre of Blood"))));
			plugin.bridge.onPluginMessage(new PluginMessage("bestgearsetupfights", "selected",
				Map.of("version", 1, "selected", true)));
		});
		flush();
		assertEquals(Collections.singletonList("theatre of blood"), plans);
		assertEquals("theatre of blood", plugin.section.getFight().getKey());
		assertTrue("nothing of Zulrah's laid out", posted.stream().filter(m -> "layout".equals(m.getName()))
			.noneMatch(m -> ((List<?>) m.getData().get("worn")).contains(12926)));
	}

	/** Read on several threads, an older snapshot finishing last doesn't replace a newer one. */
	@Test
	public void anOlderSnapshotFinishingLastIsNotKept() throws Exception
	{
		host();
		plugin.bridge.keep(2, BgsBridge.parse(message(snapshot(1, "Theatre of Blood"))));
		plugin.bridge.keep(1, BgsBridge.parse(message(snapshot(1, "Tombs of Amascut"))));
		flush();
		assertEquals("Theatre of Blood", plugin.bridge.getAccount().getTarget());
		assertEquals("theatre of blood", plugin.section.getFight().getKey());
	}

	/** A reply that comes after its offer was handed back is never used, even once offered and hosted again. */
	@Test
	public void aReplyAfterTheHandBackIsIgnored() throws Exception
	{
		host();
		planned();
		receive("bestgearsetupfights", "unhosted", "version", 1);
		receive("bestgearsetupfights", "account", snapshot(2));
		host();
		flush();
		assertFalse("no snapshot until a fresh reply", plugin.account(null).isShared());
		assertNull(plugin.section.getFight());
		assertEquals(1, plans.size());
		receive("bestgearsetupfights", "account", snapshot(2));
		flush();
		assertEquals(2, plans.size());
	}

	@Test
	public void supplyChangesDuringAndAfterSearchRepackWithoutAnotherPlan() throws Exception
	{
		host();
		planned();
		when(plugin.itemManager.getImage(anyInt())).thenAnswer(a -> new AsyncBufferedImage(
			plugin.clientThread, 36, 32, BufferedImage.TYPE_INT_ARGB));
		FightSearch.Job job = FightSearch.Job.builder().data(plugin.data).fight(plugin.section.getFight())
			.account(plugin.account(null)).build();
		var done = new java.util.concurrent.CompletableFuture<FightPlanner.Result>();
		plugin.search.start(job, generation -> new FightSearch.Listener()
		{
			@Override
			public void progress(double fraction) {}

			@Override
			public void done(FightPlanner.Result result, com.bestgearsetupfights.plan.FightChoices choices)
			{
				done.complete(result);
			}

			@Override
			public void failed(Throwable e)
			{
				done.completeExceptionally(e);
			}
		});
		receive("bestgearsetupfights", "account", with(snapshot(1), "owned", Map.of(4151, 1L, 13441, 30L)));
		flush();
		FightPlanner.Result result = done.get(2, java.util.concurrent.TimeUnit.MINUTES);
		SwingUtilities.invokeAndWait(() ->
		{
			plugin.section.showResult(result, job);
			assertTrue(plugin.section.layout(false).getInventory().contains(List.of(5, 13441)));
			plugin.publishLayout();
			assertEquals(Boolean.TRUE, last().getData().get("prayer"));
			plugin.section.forget();
			plugin.publishLayout();
			assertEquals(Boolean.FALSE, last().getData().get("prayer"));
			plugin.section.showResult(result, job);
		});
		posted.clear();
		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertTrue("sharks replace anglerfish in the published layout", posted.stream()
			.anyMatch(m -> "layout".equals(m.getName()) && ((List<?>) m.getData().get("inventory")).contains(List.of(5, 385))));
		assertSame(result, plugin.section.getResult());
		assertEquals(1, plans.size());

		// New gear starts a replacement search. The visible plan should repack before it finishes.
		posted.clear();
		receive("bestgearsetupfights", "account", with(snapshot(1), "owned", Map.of(4151, 1L, 11802, 1L, 13441, 30L)));
		flush();
		assertEquals(2, plans.size());
		assertSame(result, plugin.section.getResult());
		assertTrue("the old plan gets the new food while replanning", posted.stream()
			.anyMatch(m -> "layout".equals(m.getName()) && ((List<?>) m.getData().get("inventory")).contains(List.of(5, 13441))));
	}

	@Test
	public void aSnapshotChangingNothingASearchReadsPlansNothingAgain() throws Exception
	{
		host();
		planned();
		receive("bestgearsetupfights", "account", "version", 1, "owned", Map.of(4151, 2L, 385, 20L, 995, 1_000L), "mode",
			"UNLIMITED", "budget", 1L, "locks", "", "excluded", List.of(), "target", "Zulrah (Serpentine)");
		flush();
		assertEquals("food and coins", 1, plans.size());
		receive("bestgearsetupfights", "account", "version", 1, "owned", Map.of(4151, 1L, 11802, 1L), "mode", "UNLIMITED",
			"budget", 1L, "locks", "", "excluded", List.of(), "target", "Zulrah (Serpentine)");
		flush();
		assertEquals("a godsword", 2, plans.size());
	}

	@Test
	public void levelsAreTheLiveOnesSavedTheSavedOnesLoggedOutElse99s() throws Exception
	{
		Account none = plugin.account(null);
		assertFalse(none.isLevelsKnown());
		assertFalse("no bank read for the profile", none.isBankKnown());
		assertEquals(Levels.maxed(), none.getLevels());
		assertEquals(99, none.getModifiers().getMiningLevel());

		when(plugin.configManager.getRSProfileConfiguration(FightsConfig.GROUP, "levels")).thenReturn("60,70,65,75,80,77,85,90");
		assertEquals(new Levels(60, 70, 65, 75, 80, 77, 85, 90), plugin.account(null).getLevels());
		assertEquals(99, plugin.account(null).getModifiers().getMiningLevel());
		when(plugin.configManager.getRSProfileConfiguration(FightsConfig.GROUP, "levels")).thenReturn("60,70,65,75,80,77,85,90,64");
		assertEquals(64, plugin.account(null).getModifiers().getMiningLevel());

		when(plugin.client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(plugin.client.getIntStack()).thenReturn(new int[]{2});
		when(plugin.client.getRealSkillLevel(any(Skill.class))).thenAnswer(a -> 50 + a.<Skill>getArgument(0).ordinal());
		Account live = plugin.account(null);
		assertTrue(live.isThrall());
		assertTrue(live.isLevelsKnown());
		assertEquals(50 + Skill.MINING.ordinal(), live.getModifiers().getMiningLevel());
		assertEquals(50 + Skill.SLAYER.ordinal(), live.getLevels().getSlayer());
		assertEquals(50 + Skill.ATTACK.ordinal(), live.getLevels().getAttack());
		verify(plugin.configManager).setRSProfileConfiguration(eq(FightsConfig.GROUP), eq("levels"),
			eq(live.getLevels().getAttack() + "," + live.getLevels().getStrength() + "," + live.getLevels().getDefence() + ","
				+ live.getLevels().getRanged() + "," + live.getLevels().getMagic() + "," + live.getLevels().getPrayer() + ","
				+ live.getLevels().getHitpoints() + "," + live.getLevels().getSlayer() + "," + live.getModifiers().getMiningLevel()));
	}

	@Test
	public void anUnreadableBudgetFailsThePlanAndAFailureAlwaysSaysWhat() throws Exception
	{
		mode = SearchMode.BUDGET;
		budget = "abc";
		try
		{
			plugin.account(null);
			fail("planned with no budget");
		}
		catch (IllegalArgumentException e)
		{
			assertEquals("the budget \"abc\" isn't an amount such as 50m", e.getMessage());
		}
		mode = SearchMode.OWNED_ONLY;
		assertEquals("a budget only Owned + budget reads", 0, plugin.account(null).getBudget());

		assertEquals("StackOverflowError", FightsPlugin.reason(new ExecutionException(new StackOverflowError())));
		assertEquals("IllegalStateException", FightsPlugin.reason(new IllegalStateException()));
		assertEquals("no data", FightsPlugin.reason(new IllegalStateException("no data")));
	}

	@Test
	public void hostedIsHeardOnlyWhileAnOfferIsOutstanding() throws Exception
	{
		NavigationButton nav = plugin.navButton;
		receive("bestgearsetupfights", "hosted", "version", 1);
		assertFalse("never offered", plugin.section.isHosted());
		plugin.bridge.offer();
		receive("bestgearsetupfights", "unhosted", "version", 1);
		receive("bestgearsetupfights", "hosted", "version", 1);
		assertFalse("handed back since the offer", plugin.section.isHosted());
		verify(plugin.clientToolbar, never()).removeNavigation(nav);

		host();
		assertTrue(plugin.section.isHosted());
	}

	@Test
	public void theSearchedTargetsFightIsShownAndPlannedWhileHosted() throws Exception
	{
		host();
		assertNull("nothing searched yet", plugin.section.getFight());
		assertFalse(plugin.section.isVisible());
		planned();
		assertEquals("zulrah", plugin.section.getFight().getKey());
		assertTrue(plugin.section.isVisible());
		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertEquals("nothing changed", 1, plans.size());
		receive("bestgearsetupfights", "account", snapshot(2));
		flush();
		assertEquals("its items or settings changed", 2, plans.size());

		// A raid's boss is no fight and hides the section, as a monster of no fight does.
		receive("bestgearsetupfights", "account", snapshot(2, "Sotetseg (Normal)"));
		flush();
		assertNull(plugin.section.getFight());
		assertFalse(plugin.section.isVisible());
		assertEquals(2, plans.size());
		// A raid searched by its own name shows at once, said before its snapshot is followed, and is planned once.
		// Best Gear Setup has no monster searched then, so the offer that takes the entry back gets no answer.
		picks = false;
		receive("bestgearsetupfights", "account", snapshot(2, "Theatre of Blood"));
		receive("bestgearsetupfights", "selected", "version", 1, "selected", true);
		flush();
		assertEquals("theatre of blood", plugin.section.getFight().getKey());
		assertTrue(plugin.section.isVisible());
		assertEquals(Arrays.asList("zulrah", "zulrah", "theatre of blood"), plans);
		assertFalse("a raid has no entry in the Version picker",
			posted.stream().filter(m -> "offer".equals(m.getName())).reduce((a, b) -> b).get().getData().containsKey("entry"));
		// Left for a monster, the plan no longer shows until that monster's fight is picked.
		receive("bestgearsetupfights", "selected", "version", 1, "selected", false);
		picks = true;
		receive("bestgearsetupfights", "account", snapshot(2, "Goblin"));
		flush();
		assertNull(plugin.section.getFight());
		assertFalse(plugin.section.isVisible());
		assertEquals(3, plans.size());
		receive("bestgearsetupfights", "account", snapshot(2, null));
		flush();
		assertEquals(3, plans.size());

		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertEquals(4, plans.size());
		receive("bestgearsetupfights", "unhosted", "version", 1);
		receive("bestgearsetupfights", "account", snapshot(3));
		flush();
		assertEquals("not hosted", 4, plans.size());
	}

	/** Hosted, the offer names the monster each raid is pictured by, and the page picker asks for its pages' pictures. */
	@Test
	public void picturesComeFromBestGearSetup() throws Exception
	{
		host();
		Map<?, ?> icons = (Map<?, ?>) posted.get(0).getData().get("icons");
		assertEquals(new HashSet<>((List<?>) posted.get(0).getData().get("targets")), icons.keySet());
		assertEquals("great olm (head)", icons.get("Chambers of Xeric"));
		planned();
		List<PluginMessage> asked = new ArrayList<>();
		posted.stream().filter(m -> "icon".equals(m.getName())).forEach(asked::add);
		assertFalse(asked.isEmpty());
		PluginMessage ask = asked.get(0);
		assertEquals("bestgearsetup", ask.getNamespace());
		assertEquals(Integer.valueOf(1), ask.getData().get("version"));
		assertEquals("bestgearsetupfights", ask.getData().get("id"));
		assertEquals("each monster is asked for once", asked.size(),
			asked.stream().map(m -> m.getData().get("monster")).distinct().count());
		java.awt.Image picture = new java.awt.image.BufferedImage(22, 20, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		SwingUtilities.invokeAndWait(() ->
		{
			@SuppressWarnings("unchecked")
			javax.swing.JComboBox<String> pages = (javax.swing.JComboBox<String>) find(plugin.section, "pageTitle");
			int page = 0;
			while (!String.valueOf(ask.getData().get("monster")).toLowerCase().contains(pages.getItemAt(page).toLowerCase()))
			{
				page++;
			}
			javax.swing.JLabel cell = (javax.swing.JLabel) pages.getRenderer().getListCellRendererComponent(
				new javax.swing.JList<>(), pages.getItemAt(page), page, false, false);
			assertEquals("room is kept for it", 22, cell.getIcon().getIconWidth());
			@SuppressWarnings("unchecked")
			java.util.function.Consumer<java.awt.Image> to = (java.util.function.Consumer<java.awt.Image>) ask.getData().get("to");
			to.accept(picture);
			cell = (javax.swing.JLabel) pages.getRenderer().getListCellRendererComponent(
				new javax.swing.JList<>(), pages.getItemAt(page), page, false, false);
			assertSame(picture, ((javax.swing.ImageIcon) cell.getIcon()).getImage());
			cell = (javax.swing.JLabel) pages.getRenderer().getListCellRendererComponent(
				new javax.swing.JList<>(), pages.getItemAt(0), -1, false, false);
			assertNull("Settings has none", cell.getIcon());
		});
	}

	private PluginMessage last()
	{
		return posted.get(posted.size() - 1);
	}

	@Test
	public void preparationRowsRequireSupportFromTheCurrentHost() throws Exception
	{
		host();
		assertFalse(plugin.bridge.isBankSections());
		receive("bestgearsetupfights", "hosted", "version", 1, "bankSections", true);
		assertTrue(plugin.bridge.isBankSections());
		receive("bestgearsetupfights", "hosted", "version", 1);
		assertFalse(plugin.bridge.isBankSections());
	}

	/** A fight's target gets an entry for the Version picker; the plan is made, and laid out in the bank, while it is picked. */
	@Test
	public void theFightIsOfferedAsAVersionAndPlannedWhilePicked() throws Exception
	{
		picks = false;
		// Once the data has loaded, which plans a fight again that was planned meanwhile.
		for (int i = 0; i < 1200 && plugin.data == null; i++)
		{
			Thread.sleep(50);
		}
		flush();
		host();
		assertEquals("no entry before a search", Map.of("version", 1, "id", "bestgearsetupfights"), last().getData());
		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertEquals("bestgearsetup", last().getNamespace());
		assertEquals("offer", last().getName());
		assertEquals(Map.of("version", 1, "id", "bestgearsetupfights", "entry", "Full fight"), last().getData());
		assertEquals("zulrah", plugin.section.getFight().getKey());
		assertTrue("not planned until its entry is picked", plans.isEmpty());

		receive("bestgearsetupfights", "selected", "version", 2, "selected", true);
		assertFalse(plugin.bridge.isSelected());
		receive("bestgearsetupfights", "selected", "version", 1, "selected", true);
		assertTrue(plugin.bridge.isSelected());
		assertEquals(Collections.singletonList("zulrah"), plans);
		receive("bestgearsetupfights", "selected", "version", 1, "selected", true);
		assertEquals("said again", 1, plans.size());
		assertEquals("no gear to lay out before the plan", Map.of("version", 1, "id", "bestgearsetupfights", "worn", List.of(), "wornSlots", Map.of(),
			"inventory", List.of(), "specItems", List.of(), "preparation", List.of(), "phaseGear", List.of(), "prayer", false), last().getData());

		// The plan arrives: the bank gets the whole fight, worn and carried.
		com.bestgearsetupfights.calc.Outfit worn = new com.bestgearsetupfights.calc.Outfit();
		worn.set(Slot.HEAD, gear(10828, Slot.HEAD));
		worn.set(Slot.WEAPON, gear(12926, Slot.WEAPON));
		Outfit held = new Outfit();
		held.set(Slot.WEAPON, gear(11785, Slot.WEAPON));
		Outfit magic = worn.copy();
		magic.set(Slot.WEAPON, gear(22323, Slot.WEAPON));
		FightPlanner.Result result = new FightPlanner.Result(
			plugin.section.getFight(), null, worn, Arrays.asList(magic.getWeapon(), held.getWeapon()), 5,
			List.of(new FightPlanner.Row("Zulrah", "Zulrah", null, 1, worn, null, null, List.of(), 1, null, null, 0, 0),
				new FightPlanner.Row("Magma", "zulrah (magma)", null, 1, magic, null, null, List.of(magic.getWeapon()), 1, null, null, 0, 0)),
			List.of(new FightPlanner.SpecUse(held, "Special", 0, 1, false, null)), 100, List.of(), List.of());
		when(plugin.itemManager.getImage(anyInt())).thenAnswer(a -> new net.runelite.client.util.AsyncBufferedImage(
			plugin.clientThread, 36, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB));
		SwingUtilities.invokeAndWait(() -> plugin.section.showResult(result, com.bestgearsetupfights.plan.FightSearch.Job.builder().account(Account.builder().build()).build()));
		// Left for a single version, nothing is laid out or planned; picked again, both are.
		receive("bestgearsetupfights", "selected", "version", 1, "selected", false);
		assertFalse(plugin.bridge.isSelected());
		receive("bestgearsetupfights", "account", snapshot(2));
		flush();
		assertEquals("offer", last().getName());
		assertEquals(1, plans.size());
		receive("bestgearsetupfights", "selected", "version", 1, "selected", true);
		assertEquals(2, plans.size());
		assertEquals("bestgearsetup", last().getNamespace());
		assertEquals("layout", last().getName());
		assertEquals(Map.of("version", 1, "id", "bestgearsetupfights", "worn", Arrays.asList(10828, 12926),
			"wornSlots", Map.of("HEAD", 10828, "WEAPON", 12926),
			"inventory", List.of(List.of(0, 11785), List.of(0, 22323)), "specItems", List.of(11785), "preparation", List.of(),
			"phaseGear", List.of(), "prayer", false), last().getData());
		Object bank = last().getData().get("inventory");
		SwingUtilities.invokeAndWait(() -> ((javax.swing.AbstractButton) find(plugin.section, "pageNext")).doClick(0));
		assertEquals("Going in shows the starting outfit", List.of(10828, 12926), last().getData().get("phaseGear"));
		assertSame(bank, last().getData().get("inventory"));
		assertTrue(encounter("zulrah (magma)"));
		assertEquals(List.of(10828, 22323), last().getData().get("phaseGear"));
		assertSame("Page changes reuse the whole bank layout", bank, last().getData().get("inventory"));
		assertTrue(encounter("zulrah (serpentine)"));
		assertEquals(List.of(10828, 12926), last().getData().get("phaseGear"));
		assertEquals(2, plans.size());
		// Searched again while picked, it is planned again.
		receive("bestgearsetupfights", "account", snapshot(3));
		flush();
		assertEquals(3, plans.size());

		// A raid's boss or a target of no fight takes the entry back.
		receive("bestgearsetupfights", "account", snapshot(3, "Sotetseg (Normal)"));
		flush();
		assertEquals("offer", last().getName());
		assertFalse(last().getData().containsKey("entry"));
		receive("bestgearsetupfights", "account", snapshot(3, "Goblin"));
		flush();
		assertEquals("offer", last().getName());
		assertFalse(last().getData().containsKey("entry"));

		receive("bestgearsetupfights", "unhosted", "version", 1);
		assertFalse("handed back, it is picked nowhere", plugin.bridge.isSelected());
		int before = posted.size();
		plugin.bridge.entry("Full fight");
		plugin.bridge.layout(plugin.section);
		assertEquals("neither is said unless hosted", before, posted.size());
	}

	/** Best Gear Setup rebuilt its Version picker, then sent the same snapshot: the entry is offered again, the plan kept. */
	@Test
	public void theSameSnapshotOffersTheEntryAgain() throws Exception
	{
		host();
		planned();
		com.bestgearsetupfights.calc.Outfit worn = new com.bestgearsetupfights.calc.Outfit();
		worn.set(Slot.WEAPON, gear(12926, Slot.WEAPON));
		com.bestgearsetupfights.plan.FightPlanner.Result result = new com.bestgearsetupfights.plan.FightPlanner.Result(
			plugin.section.getFight(), null, worn, Collections.emptyList(), 5, Collections.emptyList(), Collections.emptyList(),
			100, Collections.emptyList(), Collections.emptyList());
		when(plugin.itemManager.getImage(anyInt())).thenAnswer(a -> new net.runelite.client.util.AsyncBufferedImage(
			plugin.clientThread, 36, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB));
		SwingUtilities.invokeAndWait(() -> plugin.section.showResult(result, com.bestgearsetupfights.plan.FightSearch.Job.builder().account(Account.builder().build()).build()));
		receive("bestgearsetupfights", "selected", "version", 1, "selected", false);
		int before = posted.size();
		receive("bestgearsetupfights", "account", snapshot(1));
		flush();
		assertTrue(posted.subList(before, posted.size()).stream()
			.anyMatch(m -> "offer".equals(m.getName()) && "Full fight".equals(m.getData().get("entry"))));
		assertTrue("picked again", plugin.bridge.isSelected());
		assertEquals("nothing a search sees changed", 1, plans.size());
		assertEquals("laid out again", List.of(12926), last().getData().get("worn"));
	}

	/** Two exclusions or locks made before Best Gear Setup stores the first are both kept; a newer stored one wins. */
	@Test
	public void ruleChangesBuildOnTheLastOneAsked()
	{
		Map<String, String> stored = new HashMap<>();
		Map<String, String> sent = new HashMap<>();
		BestGearSetupPlugin view = new BestGearSetupPlugin(null, new BestGearSetupPlugin.Host()
		{
			@Override
			public String setting(String key)
			{
				return stored.get(key);
			}

			@Override
			public void set(String key, String value)
			{
				sent.put(key, value);
			}
		});
		view.setExcluded(11802, true);
		view.setExcluded(4151, true);
		assertEquals("4151,11802", sent.get("excluded"));
		assertEquals(Set.of(4151, 11802), view.getExcluded());
		view.setLock(Slot.HEAD, com.bestgearsetupfights.calc.Lock.empty());
		view.setLock(Slot.CAPE, com.bestgearsetupfights.calc.Lock.empty());
		assertEquals(Set.of(Slot.HEAD, Slot.CAPE), com.bestgearsetupfights.calc.Lock.parse(sent.get("locks")).keySet());
		// Stored since, and changed elsewhere after: what is stored is newer.
		stored.put("excluded", "4151");
		view.setExcluded(1, true);
		assertEquals("1,4151", sent.get("excluded"));
		// Stored, then taken back elsewhere: the ask is not brought back.
		stored.put("excluded", "1,4151");
		assertEquals(Set.of(1, 4151), view.getExcluded());
		stored.put("excluded", "4151");
		assertEquals(Set.of(4151), view.getExcluded());
	}

	@Test
	public void hostedRaidScalingEditsGoThroughTheHost() throws Exception
	{
		raidImages();
		plugin.bridge.offer();
		receive("bestgearsetupfights", "hosted", "version", 1, "raidSettings", true);
		when(plugin.configManager.getConfiguration("bestgearsetup", "toaRaidLevel")).thenReturn("350");
		SwingUtilities.invokeAndWait(() ->
		{
			plugin.section.setFight(com.bestgearsetupfights.plan.Fights.get("tombs of amascut"), -1);
			assertEquals(350, ((javax.swing.JSpinner) find(plugin.section, "toaRaidLevel")).getValue());
			assertNull(find(plugin.section, "partySize"));
			assertNull(find(plugin.section, "toaPathLevel"));
			for (String key : List.of("raidPartySize", "toaRaidLevel", "miningLevel"))
			{
				var spinner = (javax.swing.JSpinner) find(plugin.section, key);
				assertTrue(key, spinner.isEnabled());
				spinner.setValue(4);
				assertEquals("set", last().getName());
				assertEquals(Map.of("version", 1, "id", "bestgearsetupfights", "key", key, "value", "4"), last().getData());
			}
		});
		when(plugin.configManager.getConfiguration("bestgearsetup", "toaRaidLevel")).thenReturn("425");
		plugin.onConfigChanged(changed("bestgearsetup", "toaRaidLevel"));
		flush();
		assertEquals(425, ((javax.swing.JSpinner) find(plugin.section, "toaRaidLevel")).getValue());
		verify(plugin.configManager, never()).setConfiguration(eq("bestgearsetup"), anyString(), anyString());
	}

	/** Best Gear Setup's Challenge Mode is asked of it, never written to its settings from here. */
	@Test
	public void challengeModeIsAskedOfTheHost() throws Exception
	{
		raidImages();
		host();
		SwingUtilities.invokeAndWait(() ->
		{
			plugin.section.setFight(com.bestgearsetupfights.plan.Fights.get("chambers of xeric"), -1);
			assertFalse(find(plugin.section, "raidPartySize").isEnabled());
			((javax.swing.JCheckBox) find(plugin.section, "challengeMode")).doClick(0);
		});
		assertEquals("bestgearsetup", last().getNamespace());
		assertEquals("set", last().getName());
		assertEquals(Map.of("version", 1, "id", "bestgearsetupfights", "key", "coxChallengeMode", "value", "true"), last().getData());
		verify(plugin.configManager, never()).setConfiguration(eq("bestgearsetup"), anyString(), anyString());
		verify(plugin.configManager, never()).setConfiguration(eq("bestgearsetup"), anyString(), (Object) any());
	}

	@Test
	public void aRegularSwitchInAnotherRoomTakesPriorityOverASpecial()
	{
		Outfit held = new Outfit();
		held.set(Slot.WEAPON, gear(12926, Slot.WEAPON));
		held.setLoadedAmmo(gear(11230, Slot.AMMO));
		held.set(Slot.HEAD, gear(10828, Slot.HEAD));
		Outfit regular = new Outfit();
		regular.set(Slot.WEAPON, gear(12926, Slot.WEAPON));
		var special = new FightPlanner.SpecUse(held, "Special", 0, 1, false, null);
		var row = new FightPlanner.Row("Room", "", null, 1, regular, null, null, List.of(), 1, null, null, 0, 0);
		var carried = List.of(held.getWeapon(), held.getLoadedAmmo(), gear(4151, Slot.WEAPON));
		var first = new FightPlanner.Result(null, null, null, carried, 5, List.of(), List.of(special), 100, List.of(), List.of());
		var second = new FightPlanner.Result(null, null, null, carried, 5, List.of(row), List.of(), 100, List.of(), List.of());
		var raid = new FightPlanner.Result(null, null, null, carried, 5, List.of(), List.of(), 100, List.of(), List.of(first, second));
		assertEquals(List.of(12926, 11230), first.specItems());
		assertEquals(List.of(11230), raid.specItems());
		assertTrue(second.specItems().isEmpty());
	}

	private static com.bestgearsetupfights.data.Gear gear(int id, Slot slot)
	{
		com.bestgearsetupfights.data.Gear gear = new com.bestgearsetupfights.data.Gear();
		gear.setId(id);
		gear.setName("item " + id);
		gear.setSlot(slot);
		return gear;
	}

	@Test
	public void aChangedSettingPlansAPlannedFightAgain() throws Exception
	{
		host();
		planned();
		plugin.onConfigChanged(changed("bestgearsetupfights", "switchSlots"));
		flush();
		assertEquals(2, plans.size());
		plugin.onConfigChanged(changed("bestgearsetup", "raidPartySize"));
		flush();
		assertEquals("Best Gear Setup's raid settings are a raid's while it hosts", 3, plans.size());
		plugin.onConfigChanged(changed("bestgearsetup", "prayers"));
		plugin.onConfigChanged(changed("someoneelse", "switchSlots"));
		flush();
		assertEquals(3, plans.size());
		plugin.onConfigChanged(changed("bestgearsetup", "specElderMaul"));
		flush();
		assertEquals(4, plans.size());

		receive("bestgearsetupfights", "unhosted", "version", 1);
		plans.clear();
		plugin.onConfigChanged(changed("bestgearsetup", "specElderMaul"));
		plugin.onConfigChanged(changed("bestgearsetup", "raidPartySize"));
		flush();
		assertEquals("Best Gear Setup's settings are no longer the plan's", 0, plans.size());
	}

	private static net.runelite.client.events.ConfigChanged changed(String group, String key)
	{
		net.runelite.client.events.ConfigChanged event = new net.runelite.client.events.ConfigChanged();
		event.setGroup(group);
		event.setKey(key);
		return event;
	}

	@Test
	public void anotherProfileDropsThePlansAndLoggingOutKeepsThem() throws Exception
	{
		host();
		planned();
		assertTrue(plugin.search.isCurrent(0));
		// Logged out: no profile, and nothing is dropped.
		plugin.onRuneScapeProfileChanged(new RuneScapeProfileChanged("a", null));
		flush();
		assertTrue(plugin.search.isCurrent(0));
		plugin.onConfigChanged(changed("bestgearsetupfights", "switchSlots"));
		flush();
		assertEquals(2, plans.size());

		plugin.onRuneScapeProfileChanged(new RuneScapeProfileChanged(null, "b"));
		flush();
		assertFalse("a running plan is cancelled", plugin.search.isCurrent(0));
		plugin.onConfigChanged(changed("bestgearsetupfights", "switchSlots"));
		flush();
		assertEquals("the fight is no longer planned", 2, plans.size());
	}

	@Test
	public void aRedrawWhileHostedAsksToBeThemedAgain() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> plugin.section.render());
		assertTrue(posted.stream().noneMatch(m -> "restyle".equals(m.getName())));
		host();
		posted.clear();
		SwingUtilities.invokeAndWait(() -> plugin.section.render());
		assertEquals(1, posted.size());
		assertEquals("bestgearsetup", posted.get(0).getNamespace());
		assertEquals("restyle", posted.get(0).getName());
		assertEquals(Map.of("version", 1, "id", "bestgearsetupfights"), posted.get(0).getData());
	}

	@Test
	public void badSnapshotsAreIgnored() throws Exception
	{
		host();
		Map<Integer, Long> owned = Map.of(4151, 1L);
		Object[][] bad = {
			{"version", 2, "owned", owned, "mode", "UNLIMITED", "budget", 1L, "locks", "", "excluded", List.of()},
			{"version", 1L, "owned", owned, "mode", "UNLIMITED", "budget", 1L, "locks", "", "excluded", List.of()},
			{"version", 1, "owned", Map.of("4151", 1L), "mode", "UNLIMITED", "budget", 1L, "locks", "", "excluded", List.of()},
			{"version", 1, "owned", Map.of(4151, 1), "mode", "UNLIMITED", "budget", 1L, "locks", "", "excluded", List.of()},
			{"version", 1, "owned", owned, "mode", "NOT_A_MODE", "budget", 1L, "locks", "", "excluded", List.of()},
			{"version", 1, "owned", owned, "mode", "UNLIMITED", "budget", 1, "locks", "", "excluded", List.of()},
			{"version", 1, "owned", owned, "mode", "UNLIMITED", "budget", 1L, "locks", "", "excluded", List.of("x")},
			{"version", 1, "owned", owned, "mode", "UNLIMITED", "budget", 1L},
		};
		for (Object[] payload : bad)
		{
			receive("bestgearsetupfights", "account", payload);
			assertFalse(Arrays.toString(payload), plugin.account(null).isShared());
		}
		receive("someoneelse", "account", "version", 1, "owned", owned, "mode", "UNLIMITED", "budget", 1L, "locks", "",
			"excluded", List.of());
		assertFalse(plugin.account(null).isShared());
	}

	@Test
	public void shuttingDownWhileHostedWithdrawsAndLeavesNothingRegistered() throws Exception
	{
		NavigationButton nav = plugin.navButton;
		host();
		posted.clear();
		SwingUtilities.invokeAndWait(plugin::shutDown);
		assertEquals(1, posted.size());
		PluginMessage withdraw = posted.get(0);
		assertEquals("bestgearsetup", withdraw.getNamespace());
		assertEquals("extension", withdraw.getName());
		assertEquals(Map.of("version", 1, "id", "bestgearsetupfights", "title", "Fight plan"), withdraw.getData());
		verify(plugin.clientToolbar, times(1)).removeNavigation(nav);
		assertNull(plugin.bridge);
		assertNull(plugin.search);
	}

	@Test
	public void shuttingDownStandaloneRemovesTheButton() throws Exception
	{
		NavigationButton nav = plugin.navButton;
		SwingUtilities.invokeAndWait(plugin::shutDown);
		verify(plugin.clientToolbar).removeNavigation(nav);
	}
}

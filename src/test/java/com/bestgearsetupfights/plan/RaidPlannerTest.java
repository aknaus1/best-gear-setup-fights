package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.*;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.supplies.RaidPrayer;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * A raid planned from the real engine with a mix of owned items: one going-in setup and one carried set serve every
 * room, each room changes into a base made of those items, and each target switches within its Max switches.
 */
public class RaidPlannerTest
{
	/**
	 * Whip, dragon defender, rune crossbow, runite bolts, dragon warhammer, fighter torso, black d'hide body, iban's
	 * staff, mystic robe top and bottom, berserker ring, ring of the gods, amulet of glory, amulet of strength.
	 */
	private static final int[] OWNED = {4151, 12954, 9185, 9144, 13576, 10551, 2503, 1409, 4091, 4093, 6737, 12601, 1712, 1725};
	private static Game data;
	private static FightSearch search;
	private static final Fights.Fight TOB = Fights.get("theatre of blood");
	// Keep the closest available timings to uninterrupted melee for the existing switch comparisons.
	private static final FightChoices FAST = FightChoices.NONE.cox("Xarpus", 1).cox("Verzik", 1);
	private static final Fights.Fight TOA = Fights.get("tombs of amascut");

	@Test
	public void theatreDropsBoltsOnlyWhenItDropsTheCrossbows() throws Exception
	{
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{4151, 34681, 34696, 12899, 12926, 11230, 12954}) gear.put(id, 100L);
		var account = account(Map.of()).toBuilder().owned(OwnedItems.Snapshot.of(gear))
			.filters(Limits.builder().killSpecials(false).build()).build();
		var job = FightSearch.Job.builder().fight(TOB).account(account).party(5).maxSwitches(4)
			.choices(FightChoices.NONE.withWeapon(4, Style.Type.RANGED, 12926));
		var tight = plan(job.switchSlots(2));
		assertFalse(tight.carried.stream().anyMatch(item -> item.getId() == 34681 || item.getId() == 34696));
		assertNull(tight.initial.get(Slot.AMMO));
		for (var room : tight.groups)
		{
			assertNull(room.initial.get(Slot.AMMO));
			for (var row : room.rows)
			{
				assertTrue(Double.isFinite(row.seconds));
				assertNull(row.outfit.get(Slot.AMMO));
			}
		}
		var roomy = plan(job.switchSlots(3));
		assertTrue(roomy.carried.stream().anyMatch(item -> item.getId() == 34681));
		assertEquals(34696, roomy.initial.get(Slot.AMMO).getId());
		var pinned = account.toBuilder().locks(Map.of(Slot.AMMO, Lock.item(34696))).build();
		assertEquals(34696, plan(job.account(pinned).switchSlots(2)).initial.get(Slot.AMMO).getId());
	}

	@Test
	public void toaGuideKitHonoursPinnedBowAndBudgetGear() throws Exception
	{
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{12926, 11230, 861, 892, 1215, 11907, 1712, 7462, 22109, 4151, 12954})
			gear.put(id, 1L);
		var account = account(Map.of()).toBuilder().owned(OwnedItems.Snapshot.of(gear))
			.filters(Limits.builder().killSpecials(false).build()).build();
		var manual = FightChoices.NONE.withManual(true);
		var job = FightSearch.Job.builder().fight(TOA).account(account).raidLevel(150)
			.switchSlots(6).choices(manual.withWeapon(2, Style.Type.RANGED, 861));
		var raid = plan(job);
		check(raid, 6, Map.of());
		var mage = raid.getGroups().get(0).getRows().get(2);
		assertEquals(861, mage.getOutfit().getWeapon().getId());
		assertEquals(7.2, mage.getSeconds(), 1e-6);
		var tight = plan(job.choices(manual).switchSlots(2).account(account.toBuilder().excluded(Set.of(12926)).build()));
		check(tight, 2, Map.of());
		assertFalse(tight.getCarried().contains(data.findItem(12926)));
		assertNotEquals(data.findItem(12926), tight.getWorn().getWeapon());
	}

	@Test
	public void toaGuideKitUsesWholeAttacksAndCoreArmour() throws Exception
	{
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{12926, 11230, 25865, 23971, 23975, 23979, 22109, 22981, 19547, 19553, 12002,
			27275, 21018, 21021, 21024, 21295, 13239, 22954, 26219, 1215, 11832, 11834, 11773, 7462})
			gear.put(id, 1L);
		var account = account(Map.of()).toBuilder().owned(OwnedItems.Snapshot.of(gear)).build();
		var job = FightSearch.Job.builder().fight(TOA).account(account).raidLevel(300)
			.switchSlots(16).choices(FightChoices.NONE.withManual(true));
		var raid = plan(job);
		check(raid, 16, Map.of());
		var baboons = raid.getGroups().get(0).getRows();
		assertEquals(15, baboons.get(0).getSeconds(), 1e-6); // Five one-hit brawlers, five ticks each.
		assertEquals(12, baboons.get(1).getSeconds(), 1e-6);
		assertEquals(4.8, baboons.get(2).getSeconds(), 1e-6); // Four one-hit mages, two ticks each.
		assertEquals(12, baboons.get(3).getSeconds(), 1e-6); // Five shamans, two hits each.
		assertEquals(12926, baboons.get(2).getOutfit().getWeapon().getId());
		assertTrue(baboons.stream().allMatch(row -> row.getSwitchedIn().size() <= 2));

		var wardens = raid.getGroups().get(5);
		var core = wardens.getRows().get(3);
		assertEquals(1, core.engine().getMonster().getSize());
		var spec = wardens.getSpecs().stream().filter(s -> s.getRow() == 3).findFirst().orElseThrow();
		for (var other : wardens.getSpecs())
			if (other.getRow() != 3)
				assertTrue(other.getSpecial(), FightPlan.sameArmour(wardens.getWorn(), other.getHeld()));
		assertEquals(1215, spec.getHeld().getWeapon().getId());
		assertEquals("25", RaidKit.planned(core.engine(), core, null, spec).getSpecial().getEnergy());
		assertNotEquals(wardens.getWorn().get(Slot.NECK), core.getOutfit().get(Slot.NECK));
		assertEquals(19553, spec.getHeld().get(Slot.NECK).getId());
		assertEquals(core.getOutfit().get(Slot.HANDS), spec.getHeld().get(Slot.HANDS));
		assertTrue(FightPlan.changed(wardens.getWorn(), spec.getHeld()).size() <= core.getMaxSwitches());

		// Even if the dagger is a candidate elsewhere, only the exposed core can add its melee outfit.
		var targets = new ArrayList<FightPlanner.Searched>();
		for (var room : raid.getGroups())
		{
			var rows = room.getRows().iterator();
			for (var target : room.getGroup().getTargets())
				targets.add(FightChoices.NONE.omit(target) ? null : rows.next().getSearched());
		}
		var request = FightPlanner.Request.builder().fight(TOA).targets(targets).limits(FightSearch.limits(job.build())).build();
		var model = new FightPlanner.Prepared(request, 5, () -> false).model;
		var dagger = FightPlan.switchTo(wardens.getWorn(), spec.getHeld(), Set.of(Slot.WEAPON), Set.of());
		assertEquals(List.of(dagger, spec.getHeld()), model.variants(3, core.getOutfit(), dagger));
		assertEquals(List.of(dagger), model.variants(0, core.getOutfit(), dagger));

		var modified = plan(job.choices(FightChoices.NONE.withManual(true)
			.withToa(Set.of(Toa.DRAINING, Toa.ADRENALINE)))).getGroups().get(5);
		var use = modified.getSpecs().stream().filter(s -> s.getRow() == 3).findFirst().orElseThrow();
		var exposed = modified.getRows().get(3);
		assertEquals("50", RaidKit.planned(exposed.engine(), exposed, null, use).getSpecial().getEnergy());
	}

	@Test
	public void toaOptionsSurviveLayoutAndUseRealGear() throws Exception
	{
		var options = FightChoices.NONE.withManual(true).withToa(EnumSet.complementOf(EnumSet.of(Toa.PATHSEEKER, Toa.PATHMASTER, Toa.SOME, Toa.LESS, Toa.PARTNER, Toa.MEDIC, Toa.SAFE, Toa.UPGRADES)));
		var saved = Map.of(TOA.getKey(), options);
		assertEquals(saved, FightChoices.parse(FightChoices.format(saved)));
		assertEquals(options, options.in(TOA));
		assertEquals(25, FightSearch.boulder(1, 0));
		assertEquals(27, FightSearch.boulder(1, 3));
		assertEquals(31, FightSearch.boulder(1, 6));
		assertEquals(106, FightSearch.boulder(8, 4));
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{12926, 11230, 25865, 23971, 23975, 23979, 22109, 22981, 19547, 19553, 12002,
			27275, 21018, 21021, 21024, 21295, 13239, 22954, 26219, 1215, 11832, 11834, 11773, 7462, 27291, net.runelite.api.gameval.ItemID.LIGHTBEARER})
			gear.put(id, 1L);
		var owned = account(Map.of()).toBuilder().owned(OwnedItems.Snapshot.of(gear)).build();
		var job = FightSearch.Job.builder().fight(TOA).account(owned).raidLevel(400)
			.switchSlots(16).choices(options);
		var raid = plan(job);
		check(raid, 16, Map.of());
		assertEquals(raid.getSlots(), raid.getSavings().size());
		assertTrue(raid.getTips().toString(), raid.getTips().stream().anyMatch(s -> s.contains("Core")));
		assertTrue(raid.getToa().contains(Toa.HEAL));
		var rocks = raid.getGroups().get(1).getRows().get(1);
		assertEquals(27, rocks.getSearched().getEngine().getTargetHitpoints());
		assertTrue(rocks.getStats().getMaxHit() >= 27);
		var swarms = raid.getGroups().get(2).getRows().get(5);
		assertEquals("Swarms", swarms.getLabel());
		assertEquals(2, swarms.getStats().getAttackSpeedTicks());
		var akkha = raid.getGroups().get(3).getRows();
		assertEquals(3, akkha.size());
		assertEquals("Shadows", akkha.get(1).getLabel());
		assertEquals("Last stand", akkha.get(2).getLabel());
		assertEquals(Combat.MELEE, akkha.get(2).getStyle());
		var baseline = plan(job.choices(options.option(Toa.RINGS, false)));
		assertTrue(raid.getTotalSeconds() <= baseline.getTotalSeconds() + 1e-6);
		var locks = Map.of(Slot.RING, Lock.item(11773));
		var locked = plan(job.choices(options).account(owned.toBuilder().locks(locks).build()));
		check(locked, 16, Map.of());
		assertTrue(locked.getGroups().stream().flatMap(g -> g.getRows().stream())
			.allMatch(row -> row.getOutfit().get(Slot.RING).getId() == 11773));
		var normal = plan(job.account(owned).choices(FightChoices.NONE.withManual(true)));
		assertTrue(normal.getSavings().isEmpty());
		assertEquals(1, normal.getGroups().get(1).getRows().size());
		assertEquals(5, normal.getGroups().get(2).getRows().size());
		assertEquals(5, normal.getGroups().get(3).getRows().size());
	}

	@Test
	public void toaRankingsUseOnlyTheProposedPurchaseAndRespectTheCap() throws Exception
	{
		var held = new HashMap<>(account(Map.of()).getOwned().getQuantities());
		held.put(11907, 1L);
		var bank = Account.builder().mode(SearchMode.BUDGET).owned(OwnedItems.Snapshot.of(held))
			.budget(50_000_000L).prices(Map.of(26219, 50_000_000L, 27275, 51_000_000L))
			.filters(Limits.builder().killSpecials(false).build());
		var settings = FightChoices.NONE.withManual(true).option(Toa.UPGRADES, true);
		var job = FightSearch.Job.builder().fight(TOA).raidLevel(350).choices(settings).account(bank.build());
		var ranked = plan(job);
		var lines = ranked.getTips().toString().toLowerCase(Locale.ROOT);
		assertTrue(lines, lines.contains("fang (50m)") && lines.contains("s/m"));
		assertFalse(lines.contains("51m"));
		assertFalse(held.containsKey(26219));
		var cheap = plan(job.account(bank.budget(49_999_999L).build()));
		assertFalse(cheap.getTips().toString().contains("50m"));
	}

	@Test
	public void toaSafetySupplyAndTeammateChoices() throws Exception
	{
		var settings = FightChoices.NONE.withManual(true).withTeamBgs(1).withTeamRalos(0).withTeamMaul(0)
			.option(Toa.SOME, true).option(Toa.LESS, true).option(Toa.MEDIC, true)
			.option(Toa.PARTNER, true).option(Toa.SAFE, true).option(Toa.EXTRA, true);
		assertFalse(settings.getToa().contains(Toa.SOME));
		assertTrue(settings.getToa().contains(Toa.HEAL));
		assertFalse(settings.option(Toa.HEAL, false).getToa().contains(Toa.EXTRA));
		var saved = Map.of(TOA.getKey(), settings);
		assertEquals(saved, FightChoices.parse(FightChoices.format(saved)));
		var job = FightSearch.Job.builder().fight(TOA).account(account(Map.of())).choices(settings)
			.party(2).switchSlots(12).maxSwitches(5).raidLevel(200);
		var team = plan(job);
		assertEquals(9, team.getSlotLimit());
		assertTrue(team.getGroups().stream().flatMap(g -> g.getRows().stream()).allMatch(row -> row.getMaxSwitches() <= 2));
		assertEquals(5, team.getGroups().get(2).getRows().size());
		assertEquals(6, plan(job.party(1)).getGroups().get(2).getRows().size());
	}

	@BeforeClass
	public static void load() throws Exception
	{
		OwnershipRules.init(RuneLiteAPI.GSON);
		data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		OwnershipRules.load();
		search = new FightSearch(RuneLiteAPI.GSON);
	}

	@AfterClass
	public static void stop()
	{
		search.stop();
	}

	private static Account account(Map<Slot, Lock> locks)
	{
		Map<Integer, Long> held = new HashMap<>();
		Arrays.stream(OWNED).forEach(id -> held.put(id, 1L));
		return Account.builder().mode(SearchMode.OWNED_ONLY).owned(OwnedItems.Snapshot.of(held)).locks(locks).build();
	}

	private static FightPlanner.Result plan(FightSearch.Job.JobBuilder job) throws Exception
	{
		CompletableFuture<FightPlanner.Result> done = new CompletableFuture<>();
		var request = job.data(data).build();
		search.start(request, gen -> new FightSearch.Listener()
		{
			@Override
			public void progress(double fraction)
			{
			}

			@Override
			public void done(FightPlanner.Result result, FightChoices resolved)
			{
				if (!request.ranks(result)) done.complete(result);
			}

			@Override
			public void upgrades(FightPlanner.Result result, List<String> tips)
			{
				result.getTips().addAll(tips);
				done.complete(result);
			}

			@Override
			public void failed(Throwable e)
			{
				done.completeExceptionally(e);
			}
		});
		return done.get(5, TimeUnit.MINUTES);
	}

	private static List<Gear> items(Outfit outfit)
	{
		return FightPlan.changed(new Outfit(), outfit);
	}

	@Test
	public void magicWavesAndVasiliasUseTheSameActiveBookEvenAfterDroppingAPin() throws Exception
	{
		var kit = OwnedItems.Snapshot.of(Map.of(4675, 1L, 1387, 1L, 4151, 1L, 4091, 1L,
			net.runelite.api.gameval.ItemID.BOOK_OF_THE_DEAD, 1L));
		var account = account(Map.of()).toBuilder().owned(kit).held(kit).mode(SearchMode.INVENTORY_ONLY).build();
		var builder = FightSearch.Job.builder().account(account).fight(TOB).party(4).maxSwitches(8);
		var raid = plan(builder);
		var nylos = raid.getGroups().stream().filter(g -> g.getGroup() == TOB.getGroups().get(2)).findFirst().orElseThrow();
		for (var book : List.of("standard", "ancient", "arceuus", "lunar", "unknown"))
		{
			for (int phase : List.of(2, 5))
			{
				var original = nylos.getRows().get(phase);
				int index = FightChoices.targetKeys(TOB).indexOf(phase == 2 ? "nylocas.magicwaves" : "nylocas.vasiliasmagic");
				var job = builder.account(account.toBuilder().thrall(true).build())
					.choices(FightChoices.NONE.withWeapon(index, Style.Type.MAGIC, 999999)).build();
				var row = FightSearch.current(job, original, 2, index, raid.getWorn(), Specials.NONE, book, () -> false);
				var found = row.getSearched();
				assertEquals(book, book.equals("arceuus"), found.getEngine().thrall() != null);
				for (var setup : found.getTyped().getOrDefault(Style.Type.MAGIC, List.of()))
				{
					var spell = setup.getLoadout().getSpell();
					if (spell != null) assertEquals(book, spell.getSpellbook());
				}
				if (book.equals("standard") || book.equals("ancient"))
				{
					assertNotNull(book + " " + original.getLabel(), row.getOutfit());
					assertEquals(book, row.getOutfit().getSpell().getSpellbook());
				}
				if (book.equals("lunar") || book.equals("unknown")) assertNull(book, row.getOutfit());
			}
		}
	}

	@Test
	public void everyIncludedRaidPageCanBeRecalculatedAgainstOnlyTheKit() throws Exception
	{
		var account = account(Map.of());
		var kit = OwnedItems.Snapshot.of(Map.of(4587, 1L, 9185, 1L, 9144, 1L, 4091, 1L, 1409, 1L));
		var local = account.toBuilder().mode(SearchMode.INVENTORY_ONLY).owned(kit).held(kit).build();
		for (var fight : Fights.raids())
		{
			var builder = FightSearch.Job.builder().fight(fight).party(4).maxSwitches(4).account(account);
			var result = plan(builder);
			assertFalse(fight.getName(), result.getGroups().isEmpty());
			var job = builder.account(local).build();
			for (var group : result.getGroups())
			{
				int g = fight.getGroups().indexOf(group.getGroup());
				int offset = fight.getGroups().subList(0, g).stream().mapToInt(r -> r.getTargets().size()).sum();
				int index = offset;
				for (var original : group.getRows())
				{
					var base = original.getSearched().getEngine().getMonster();
					int defence = base.getDefenceLevel();
					while (job.getChoices().omit(group.getGroup().getTargets().get(index - offset))) index++;
					var current = FightSearch.current(job, original, g, index++, result.getWorn(), Specials.NONE, "standard", () -> false);
					String name = fight.getName() + " " + original.getLabel();
					assertEquals(name, original.getLabel(), current.getLabel());
					assertEquals(name, defence, current.getSearched().getEngine().getMonster().getDefenceLevel());
					assertEquals(name, defence, base.getDefenceLevel());
					if (current.getOutfit() != null)
					{
						assertTrue(name, Double.isFinite(current.getSeconds()));
						assertTrue(name, items(current.getOutfit()).stream().allMatch(i -> kit.getIds().contains(i.getId())));
						assertTrue(name, current.getSwitchedIn().size() <= 4);
					}
				}
			}
		}
	}

	/** The items, but what the fight hands out: those are had without being worn or carried. */
	private static List<Gear> brought(Outfit outfit)
	{
		List<Gear> items = items(outfit);
		items.removeIf(FightPlan::given);
		return items;
	}

	/** The raid's invariants, whatever it planned. */
	private static void check(FightPlanner.Result raid, int slots, Map<Integer, Integer> groupMax)
	{
		check(raid, slots, FightPlanner.DEFAULT_MAX_SWITCHES, groupMax);
	}

	private static void check(FightPlanner.Result raid, int slots, int raidMax, Map<Integer, Integer> groupMax)
	{
		assertTrue(raid.getRows().isEmpty());
		assertNotNull(raid.getWorn());
		Set<Gear> have = new HashSet<>(items(raid.getWorn()));
		have.addAll(raid.getCarried());
		assertTrue(raid.getSlots() + " slots", raid.getSlots() <= slots);
		if (raid.getFight() == TOB)
			assertTrue(raid.getSlots() <= raid.getSlotLimit() && raid.getSlotLimit() <= slots);
		else
			assertEquals(slots, raid.getSlotLimit());
		assertEquals(raid.getCarried().size(), raid.getSlots());
		assertEquals(Set.of("tob", "cox").contains(raid.getFight().getRaid()) || raid.getToa().contains(Toa.VALUES)
			? raid.getCarried().stream().map(Gear::getId).collect(java.util.stream.Collectors.toSet()) : Set.of(), raid.getSavings().keySet());
		assertTrue("nothing handed out is brought", have.stream().noneMatch(FightPlan::given));
		assertEquals("carried once each", new HashSet<>(raid.getCarried()).size(), raid.getCarried().size());
		List<Gear> cells = new ArrayList<>(Packing.cells(raid));
		assertEquals(Packing.CELLS, cells.size());
		cells.removeIf(Objects::isNull);
		assertEquals("each carried item has one inventory cell", raid.getCarried().size(), cells.size());
		assertEquals(new HashSet<>(raid.getCarried()), new HashSet<>(cells));
		Set<String> books = new HashSet<>();
		Optional.ofNullable(raid.getWorn().getSpell()).ifPresent(s -> books.add(s.getSpellbook()));
		loaded(raid.getWorn());
		for (FightPlanner.Result group : raid.getGroups())
		{
			assertNotNull(group.getGroup().getLabel(), group.getWorn());
			if ("cox".equals(raid.getFight().getRaid()) || "Ba-Ba".equals(group.getGroup().getLabel()))
				assertTrue(group.getGroup().getLabel(), group.getEnergy() >= 0 && group.getEnergy() <= 100);
			else
				assertEquals(group.getGroup().getLabel(), 100, group.getEnergy(), 0);
			loaded(group.getWorn());
			Optional.ofNullable(group.getWorn().getSpell()).ifPresent(s -> books.add(s.getSpellbook()));
			assertTrue(group.getGroup().getLabel() + " base from the raid's items", have.containsAll(brought(group.getWorn())));
			for (FightPlanner.Row row : group.getRows())
			{
				assertTrue(row.getLabel(), Double.isFinite(row.getSeconds()));
				assertTrue(row.getLabel() + " within its Max switches", row.getSwitchedIn().size() <= row.getMaxSwitches());
				assertEquals(row.getSwitchedIn(), FightPlan.changed(group.getWorn(), row.getOutfit()));
				assertTrue(row.getLabel() + " from the raid's items", have.containsAll(brought(row.getOutfit())));
				loaded(row.getOutfit());
				Optional.ofNullable(row.getOutfit().getSpell()).ifPresent(s -> books.add(s.getSpellbook()));
			}
			int index = TOB.getGroups().indexOf(group.getGroup());
			for (var row : group.getRows())
			{
				boolean wave = row.getLabel().endsWith(" waves") || row.getLabel().startsWith("Prinkipas");
				int expected = wave ? raidMax : groupMax.getOrDefault(index, raidMax);
				assertEquals(row.getLabel(), expected, row.getMaxSwitches());
			}
			for (FightPlanner.SpecUse spec : group.getSpecs())
			{
				assertTrue(spec.getSpecial(), have.containsAll(brought(spec.getHeld())));
			}
		}
		assertTrue("one spellbook: " + books, books.size() <= 1);
		assertEquals(raid.getGroups().stream().mapToDouble(FightPlanner.Result::getTotalSeconds).sum(), raid.getTotalSeconds(), 1e-6);
	}

	/** The rune crossbow is never held without its bolts, whatever was dropped to fit the slots. */
	private static void loaded(Outfit outfit)
	{
		if (outfit.getWeapon() != null && outfit.getWeapon().getId() == 9185)
		{
			Gear ammo = outfit.get(Slot.AMMO);
			assertTrue("crossbow without bolts: " + ammo, ammo != null && ammo.getId() == 9144);
		}
	}

	@Test
	public void maidenFreezeUsesTheActualMaidenSwitchAndHonoursExclusions() throws Exception
	{
		FightChoices choices = FightChoices.NONE.withFreeze(true).withMaxSwitches(1, 5);
		for (int g = 1; g < TOB.getGroups().size(); g++)
			choices = choices.withIncluded(g, false);
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{4151, 12954, 9185, 9144, 4675, 4091, 4093, 4095, 4097, 4089, 1712, 6889, 2412,
			12002, 19544, 21006, 21018, 21021, 21024, 13235, 21791, 21793, 22323, 25985, 28313})
			gear.put(id, 1L);
		Account account = Account.builder().mode(SearchMode.OWNED_ONLY).owned(OwnedItems.Snapshot.of(gear)).build();
		FightSearch.Job.JobBuilder job = FightSearch.Job.builder().fight(TOB).account(account)
			.switchSlots(12).choices(choices).party(4);
		FightPlanner.Result result = plan(job);
		List<FightPlanner.Row> rows = result.getGroups().get(0).getRows();
		FightPlanner.Row freeze = rows.get(1);
		assertTrue(Maiden.summary(freeze), Maiden.summary(freeze).contains("Guaranteed"));
		assertEquals(1, freeze.getStats().getAccuracy(), 0);
		assertEquals("ice barrage", freeze.getOutfit().getSpell().getLowerName());
		assertTrue(freeze.changedFrom(rows.get(0).getOutfit()).size() <= 5);
		assertEquals(freeze.changedFrom(rows.get(0).getOutfit()), freeze.getSwitchedIn());
		assertTrue(freeze.getSeconds() > 0 && freeze.getSeconds() < 300);
		assertTrue(result.getSlots() <= 12);
		var solo = plan(job.choices(FightChoicesTest.crabs(choices, 2))).getGroups().get(0).getRows().get(1);
		assertEquals(5, solo.getStats().getTargetsHit());
		var stacked = Maiden.stats(solo.getOutfit(), solo.getSearched().getEngine(), choices.preset("North freeze"), 4);
		double wave = 5 / stacked.getDps() + 3 / stacked.getPrimaryDps();
		assertEquals(3 * solo.getSearched().getEngine().getTargetHitpoints() * wave, solo.getSeconds(), 1e-6);
		job.choices(choices);
		Account burst = account.toBuilder().spells(SpellFilter.parse("ice barrage", "")).build();
		FightPlanner.Row stack = plan(job.account(burst)).getGroups().get(0).getRows().get(1);
		assertEquals("ice burst", stack.getOutfit().getSpell().getLowerName());
		assertFalse(Maiden.summary(stack).contains("Single target"));
		Account blitz = account.toBuilder().spells(SpellFilter.parse("", "ice blitz")).build();
		FightPlanner.Row single = plan(job.account(blitz)).getGroups().get(0).getRows().get(1);
		assertEquals("ice blitz", single.getOutfit().getSpell().getLowerName());
		assertTrue(Maiden.summary(single), Maiden.summary(single).contains("Single target only"));
		FightPlanner.Row blocked = plan(job.account(account).ancientMagicks(false)).getGroups().get(0).getRows().get(1);
		assertTrue(Maiden.summary(blocked), Maiden.summary(blocked).contains("No freeze"));
		Account low = Account.builder().mode(SearchMode.OWNED_ONLY)
			.owned(OwnedItems.Snapshot.of(Map.of(4151, 1L, 4675, 1L, 4091, 1L))).build();
		FightPlanner.Row shortfall = plan(job.ancientMagicks(true).account(low)).getGroups().get(0).getRows().get(1);
		assertTrue(Maiden.summary(shortfall), Maiden.summary(shortfall).contains("can miss"));
		assertTrue(shortfall.getStats().getAccuracy() < 1);
	}

	@Test
	public void maidenThresholdUsesBaseMagicPrayerVoidAndSceptre()
	{
		Outfit o = new Outfit();
		assertEquals(140, Maiden.minimum(o, 99, 99, 0));
		assertEquals(103, Maiden.minimum(o, 99, 99, 25));
		assertEquals(104, Maiden.minimum(o, 95, 95, 25));
		assertEquals(84, Maiden.minimum(o, 99, 112, 25));
		o.set(Slot.WEAPON, data.findItem(28262));
		assertEquals(122, Maiden.minimum(o, 99, 99, 0));
		o.set(Slot.HEAD, data.findItem(11663));
		o.set(Slot.BODY, data.findItem(8839));
		o.set(Slot.LEGS, data.findItem(8840));
		o.set(Slot.HANDS, data.findItem(8842));
		assertEquals(68, Maiden.minimum(o, 99, 99, 0));
		o.set(Slot.WEAPON, null);
		assertEquals(81, Maiden.minimum(o, 99, 99, 0));
		assertEquals(40, Maiden.minimum(o, 99, 112, 25));
	}

	@Test
	public void oneInventoryServesTheWholeRaid() throws Exception
	{
		FightPlanner.Result raid = plan(FightSearch.Job.builder().fight(TOB).account(account(Collections.emptyMap()))
			.switchSlots(FightPlanner.DEFAULT_RAID_SLOTS).party(4));
		check(raid, FightPlanner.DEFAULT_RAID_SLOTS, Collections.emptyMap());
		assertEquals(TOB.getGroups().size(), raid.getGroups().size());
	}

	@Test
	public void onlyRaidsOverrideTheTripEnergySetting()
	{
		var filters = Limits.builder().specEnergy(SpecEnergy.REGENERATION).build();
		var job = FightSearch.Job.builder().account(account(Map.of()).toBuilder().filters(filters).build());
		for (var raid : Fights.raids())
		{
			assertEquals(raid.getName(), SpecEnergy.FULL_BAR, FightSearch.limits(job.fight(raid).build()).getSpecEnergy());
		}
		assertEquals(SpecEnergy.REGENERATION, FightSearch.limits(job.fight(Fights.get("vorkath")).build()).getSpecEnergy());
	}

	@Test
	public void purpleNylocasCheckUsesThePlannedKitAndIncludedRooms() throws Exception
	{
		var account = account(Map.of());
		var job = FightSearch.Job.builder().fight(TOB).account(account).party(4).switchSlots(12);
		assertTrue(plan(job).getNotes().stream().anyMatch(s -> s.contains("purple Nylocas")));
		assertFalse(plan(job.choices(FightChoices.NONE.withIncluded(5, false))).getNotes().stream()
			.anyMatch(s -> s.contains("purple Nylocas")));
		for (int id : new int[]{12006, 12899, 12931}) // Tentacle, swamp trident, charged serpentine helm
		{
			Map<Integer, Long> gear = new HashMap<>();
			gear.put(4151, 1L);
			gear.put(id, 1L);
			var owned = account.toBuilder().owned(OwnedItems.Snapshot.of(gear)).build();
			var raid = plan(job.choices(FightChoices.NONE).account(owned));
			assertTrue(items(raid.getWorn()).contains(data.findItem(id)) || raid.getCarried().contains(data.findItem(id)));
			assertFalse(raid.getNotes().toString(), raid.getNotes().stream().anyMatch(s -> s.contains("purple Nylocas")));
			var excluded = owned.toBuilder().excluded(Set.of(id)).build();
			assertTrue(plan(job.account(excluded)).getNotes().stream().anyMatch(s -> s.contains("purple Nylocas")));
		}
	}

	@Test
	public void theatreReservesAndChestAdviceFollowThePreset() throws Exception
	{
		var job = FightSearch.Job.builder().fight(TOB).party(4).account(account(Map.of()));
		var route = FightChoices.NONE;
		var normal = plan(job);
		assertEquals(3, normal.getSupplies().get(0).getCount());
		assertEquals(3, RaidPrayer.TOB.restores(normal, account(Map.of()), room -> 210).get(0).getCount());
		assertTrue(normal.getFree() >= 1);
		for (var boss : List.of("Bloat", "Sotetseg"))
			assertTrue(normal.getTips().stream().anyMatch(s -> s.startsWith("After " + boss)));
		var hard = plan(job.choices(route.cox("Mode", 2).cox("Supplies", 2)));
		assertEquals(7, hard.getSupplies().get(0).getCount());
		assertTrue(hard.getSupplies().get(1).getCount() >= 3);
		assertTrue(hard.getSlots() + hard.getFree() + hard.getSupplies().stream().mapToInt(s -> s.getCount()).sum() <= Packing.CELLS);
		var entry = plan(job.choices(route.cox("Mode", 1).cox("Supplies", 1).withIncluded(3, false)));
		assertEquals(1, entry.getSupplies().get(0).getCount());
		// Two 210-point rooms less a fresh 99 each need two bottles, not one or three.
		assertEquals(2, RaidPrayer.TOB.restores(entry, account(Map.of()), room -> 210).get(0).getCount());
		assertTrue(entry.getTips().stream().anyMatch(s -> s.contains("bandages")));
		assertFalse(entry.getTips().stream().anyMatch(s -> s.startsWith("After Sotetseg")));
		assertTrue(plan(job.choices(route.cox("Supplies", 3))).getSupplies().isEmpty());
	}

	@Test
	public void assignedPurpleReservesAnOwnedUtilityWeapon() throws Exception
	{
		var owned = account(Map.of()).toBuilder().owned(OwnedItems.Snapshot.of(Map.of(22325, 1L, 12006, 1L)))
			.filters(Limits.builder().killSpecials(false).build()).build();
		var onlyVerzik = FAST;
		// Force the faster weapon on every boss phase. The tentacle has no DPS role.
		for (String phase : List.of("p1", "p2", "p3"))
			onlyVerzik = onlyVerzik.withWeapon(FightChoices.targetKeys(TOB).indexOf("verzik." + phase), Style.Type.SLASH, 22325);
		for (int i = 0; i < 5; i++)
			onlyVerzik = onlyVerzik.withIncluded(i, false);
		var job = FightSearch.Job.builder().fight(TOB).party(4).switchSlots(1).account(owned);
		var assigned = onlyVerzik.cox("Purple", 1);
		var raid = plan(job.choices(assigned));
		assertEquals(List.of(data.findItem(12006)), raid.getCarried());
		assertTrue(raid.getSavings().get(12006).contains("purple"));
		assertFalse(raid.getNotes().stream().anyMatch(s -> s.contains("purple Nylocas")));
		job.account(owned.toBuilder().filters(Limits.builder().killSpecials(false).weaponHands(WeaponHands.TWO_HANDED).build()).build());
		assertFalse(plan(job).getCarried().contains(data.findItem(12006)));
		job.account(owned.toBuilder().excluded(Set.of(12006)).build());
		assertTrue(plan(job).getNotes().stream().anyMatch(s -> s.contains("purple Nylocas")));
		assertFalse(plan(job.choices(onlyVerzik.cox("Purple", 2))).getNotes().stream().anyMatch(s -> s.contains("purple Nylocas")));
	}

	/** Dawnbringer is a P1 special only. Normal attacks come from the raid kit. */
	@Test
	public void verzikHandsOutTheDawnbringer() throws Exception
	{
		FightPlanner.Result raid = plan(FightSearch.Job.builder().fight(TOB).account(account(Collections.emptyMap()))
			.switchSlots(FightPlanner.DEFAULT_RAID_SLOTS).party(4));
		check(raid, FightPlanner.DEFAULT_RAID_SLOTS, Collections.emptyMap());
		for (FightPlanner.Result group : raid.getGroups())
		{
			for (FightPlanner.Row row : group.getRows())
			{
				assertFalse(row.getLabel(), FightPlan.given(row.getOutfit().getWeapon()));
				assertTrue(row.getSearched().getTyped().values().stream().flatMap(List::stream)
					.noneMatch(s -> FightPlan.given(s.getLoadout().getWeapon())));
			}
		}
		FightPlanner.Result verzik = raid.getGroups().get(raid.getGroups().size() - 1);
		assertTrue(Double.isFinite(verzik.getRows().get(0).getSeconds()));
		var staff = verzik.getSpecs().stream().filter(spec -> spec.getRow() == 0 && spec.getSpecial().equals("Dawnbringer"))
			.findFirst().orElseThrow().getHeld();
		assertEquals(35, verzik.getRows().get(0).getSearched().getEngine().special(staff).getEnergy());

		Account noSpecs = account(Map.of()).toBuilder().filters(Limits.builder().killSpecials(false).build()).build();
		FightPlanner.Result plain = plan(FightSearch.Job.builder().fight(TOB).account(noSpecs).party(4));
		FightPlanner.Result last = plain.getGroups().get(plain.getGroups().size() - 1);
		assertTrue(last.getSpecs().isEmpty());
		assertFalse(FightPlan.given(last.getRows().get(0).getOutfit().getWeapon()));
		assertTrue(Double.isFinite(last.getRows().get(0).getSeconds()));
	}

	@Test
	public void fewSlotsAndGroupLimitsAreKept() throws Exception
	{
		FightChoices choices = FightChoices.NONE.withGroupMax(2, 1).withGroupMax(5, 0);
		FightPlanner.Result raid = plan(FightSearch.Job.builder().fight(TOB).account(account(Collections.emptyMap()))
			.switchSlots(2).choices(choices));
		Map<Integer, Integer> max = new HashMap<>();
		max.put(2, 1);
		max.put(5, 0);
		check(raid, 2, max);
		raid.getGroups().get(5).getRows().forEach(row -> assertTrue(row.getSwitchedIn().isEmpty()));
	}

	@Test
	public void vasaSharesOneWindowAndTeammateHitsDoNotRequirePersonalSpecials() throws Exception
	{
		var raid = Fights.get("chambers of xeric");
		var route = FightChoices.NONE.cox("Custom team", 1);
		for (var room : raid.getGroups())
			if (!Set.of("Tekton", "Great Olm", "Vasa").contains(room.getLabel()))
				route = route.withIncluded(raid.getGroups().indexOf(room), false);
		var job = FightSearch.Job.builder().fight(raid).party(3).switchSlots(7);
		for (int weapon : new int[]{1205, 22978})
		{
			var gear = account(Map.of()).toBuilder().owned(OwnedItems.Snapshot.of(Map.of(
				weapon, 1L, 12899, 1L, 9185, 1L, 9144, 1L, 12954, 1L)))
				.filters(Limits.builder().killSpecials(false).build()).build();
			var plain = plan(job.account(gear).choices(route)).getGroups();
			var vasa = plain.get(1);
			double seconds = vasa.getRows().get(1).getSeconds();
			// Each crystal individually takes under 40s. Only the dagger exceeds 40s combined.
			assertTrue(seconds > 0 && seconds < 80);
			assertEquals(weapon == 1205, seconds > 40);
			assertEquals(weapon == 1205, vasa.getNotes().stream().anyMatch(n -> n.contains("40s")));
			var drained = plan(job.choices(route.cox("Hammers", 2))).getGroups();
			for (int g : new int[]{0, 2})
			{
				assertTrue(drained.get(g).getSpecs().isEmpty());
				assertTrue(drained.get(g).getRows().get(0).getSeconds() < plain.get(g).getRows().get(0).getSeconds());
			}
		}
	}

	@Test
	public void guardiansUseActualMiningAndOnlyBorrowThePickaxeInTheirRoom() throws Exception
	{
		var cox = Fights.get("chambers of xeric");
		var route = FightChoices.NONE;
		for (var room : cox.getGroups())
			if (!Set.of("Guardians", "Great Olm").contains(room.getLabel()))
				route = route.withIncluded(cox.getGroups().indexOf(room), false);
		var gear = account(Map.of()).toBuilder().filters(Limits.builder().killSpecials(false).build())
			.owned(OwnedItems.Snapshot.of(Map.of(22978, 1L, 12899, 1L, 9185, 1L, 9144, 1L)))
			.modifiers(CombatModifiers.builder().miningLevel(63).build()).build();
		var job = FightSearch.Job.builder().fight(cox).choices(route).switchSlots(4);
		var raid = plan(job.account(gear));
		var first = raid.getGroups().get(0).getRows().get(0);
		assertEquals(214, first.getSearched().getEngine().getTargetHitpoints());
		assertEquals(1267, first.getOutfit().getWeapon().getId());
		assertTrue(FightPlan.given(first.getOutfit().getWeapon()));
		assertFalse(FightPlan.given(data.findItem(1267)));
		assertTrue(raid.getNotes().stream().anyMatch(note -> note.contains("iron pickaxe")));
		check(raid, 4, Map.of());
		assertTrue(raid.getGroups().get(1).getRows().stream().noneMatch(row -> FightPlan.given(row.getOutfit().getWeapon())));
		var max = plan(job.account(gear.toBuilder().modifiers(CombatModifiers.NONE).build()));
		var other = max.getGroups().get(0).getRows().get(0);
		assertEquals(250, other.getSearched().getEngine().getTargetHitpoints());
		assertTrue(other.getStats().getMaxHit() > first.getStats().getMaxHit());
		var blocked = plan(job.account(gear.toBuilder().excluded(Set.of(1267)).build()));
		assertFalse(Double.isFinite(blocked.getGroups().get(0).getRows().get(0).getSeconds()));

		var items = new HashMap<>(gear.getOwned().getQuantities());
		items.put(11920, 1L);
		job.account(gear.toBuilder().owned(OwnedItems.Snapshot.of(items)).build());
		assertEquals(11920, plan(job).getGroups().get(0).getRows().get(0).getOutfit().getWeapon().getId());
		var tight = plan(job.switchSlots(2));
		check(tight, 2, Map.of());
		assertTrue(FightPlan.given(tight.getGroups().get(0).getWorn().getWeapon()));
	}

	@Test
	public void zgsUsesEnergyInScoutOrderWithoutAFullRefillAtTheNextRoom() throws Exception
	{
		var cox = Fights.get("chambers of xeric");
		int mutts = LayoutTest.room(cox, "Muttadiles");
		int tekton = LayoutTest.room(cox, "Tekton");
		var route = FightChoices.NONE.withOrder(List.of(mutts, tekton));
		for (var room : cox.getGroups())
			if (!Set.of("Muttadiles", "Tekton", "Great Olm").contains(room.getLabel()))
				route = route.withIncluded(cox.getGroups().indexOf(room), false);
		var items = new HashMap<Integer, Long>();
		for (int id : new int[]{11808, 22978, 12954, 10551, 9185, 9144, 2503, 12899, 4091, 4093, 1712, 6737})
			items.put(id, 1L);
		var gear = account(Map.of()).toBuilder().filters(Limits.builder().killSpecials(false).build())
			.owned(OwnedItems.Snapshot.of(items)).build();
		var job = FightSearch.Job.builder().fight(cox).switchSlots(8).account(gear).party(3);
		var raid = plan(job.choices(route.cox("Muttadiles", 2)));
		var first = raid.getGroups().get(1);
		assertEquals("Muttadiles", first.getGroup().getLabel());
		assertEquals(100, first.getEnergy(), 0);
		double next = 50 + first.getTotalSeconds() / 3;
		assertTrue(next < 100);
		assertEquals(next, raid.getGroups().get(0).getEnergy(), 1e-8);
		assertEquals(100, plan(job.choices(route)).getGroups().get(0).getEnergy(), 0);
		var excluded = gear.toBuilder().excluded(Set.of(11808)).build();
		var fallback = plan(job.choices(route.cox("Muttadiles", 2)).account(excluded));
		assertTrue(fallback.getNotes().stream().anyMatch(note -> note.contains("bronze axe")));
		assertEquals(100, fallback.getGroups().get(0).getEnergy(), 0);
	}

	@Test
	public void chambersRolesSuppliesAndIceFollowTheScout() throws Exception
	{
		var cox = Fights.get("chambers of xeric");
		var choices = FightChoices.NONE.cox("No prep", 1).cox("Supplies", 2).cox("Muttadiles", 1)
			.cox("Team role", 3).cox("Solo Olm", 1).cox("Custom team", 1).cox("Hammers", 2);
		for (int i = 0; i < cox.getGroups().size() - 1; i++) choices = choices.withIncluded(i, false);
		assertEquals(choices, FightChoices.parse(FightChoices.format(Map.of(cox.getKey(), choices))).get(cox.getKey()));
		int olm = LayoutTest.room(cox, "Great Olm");
		assertFalse(choices.raidPotions(cox, olm));
		var items = new HashMap<Integer, Long>();
		for (int id : new int[]{22978, 12954, 10551, 9185, 9144, 2503, 12899, 4091, 4093, 1712, 6737, 27275})
			items.put(id, 1L);
		var gear = account(Map.of()).toBuilder().filters(Limits.builder().killSpecials(false).build())
			.owned(OwnedItems.Snapshot.of(items)).build();
		var job = FightSearch.Job.builder().fight(cox).account(gear).party(3).switchSlots(27);
		var runner = plan(job.choices(choices));
		assertEquals(runner.getCarried().stream().map(Gear::getId).collect(java.util.stream.Collectors.toSet()), runner.getSavings().keySet());
		assertFalse(runner.getSavings().isEmpty());
		assertTrue(runner.getUtilityRunes().isEmpty());
		var balanced = plan(job.choices(choices.cox("Team role", 0)));
		var base = balanced.getGroups().get(0).getRows();
		var weighted = runner.getGroups().get(0).getRows();
		for (int hand = 0; hand < 2; hand++)
		{
			var original = base.get(hand);
			var row = weighted.get(hand);
			assertEquals(original.getSeconds() * original.getStats().getDps() * (hand == 0 ? .75 : 1.25),
				row.getSeconds() * row.getStats().getDps(), .01);
		}
		assertEquals(3, runner.getSupplies().size());
		assertEquals(2, balanced.getSupplies().size());
		choices = choices.withIncluded(LayoutTest.room(cox, "Vespula"), true)
			.withIncluded(LayoutTest.room(cox, "Muttadiles"), true);
		assertTrue(choices.raidPotions(cox, olm));
		var raid = plan(job.choices(choices));
		assertEquals(3, raid.getUtilityRunes().size());
		assertEquals(8, raid.getSupplies().get(0).getCount());
		assertEquals(4, raid.getSupplies().get(1).getCount());
		assertTrue(raid.getSlots() <= 28 - 8 - 4 - 2 - 1);
		var fallback = plan(job.choices(choices.cox("Vespula", 1)).ancientMagicks(false));
		assertEquals(3, fallback.getSupplies().get(1).getCount());
		assertTrue(fallback.getUtilityRunes().isEmpty());
		assertTrue(fallback.getNotes().stream().anyMatch(n -> n.contains("Ice Barrage unavailable")));
	}

	@Test
	public void soloOlmCyclesChangeFiveTickDamageOnlyForSoloMethods() throws Exception
	{
		var cox = Fights.get("chambers of xeric");
		var choices = FightChoices.NONE;
		for (int i = 0; i < cox.getGroups().size() - 1; i++) choices = choices.withIncluded(i, false);
		var held = OwnedItems.Snapshot.of(Map.of(22325, 1L, 27275, 1L, 9185, 1L, 9144, 1L));
		var gear = account(Map.of()).toBuilder().owned(held).filters(Limits.builder().killSpecials(false).build()).build();
		var job = FightSearch.Job.builder().fight(cox).account(gear).switchSlots(8);
		var solo = plan(job.choices(choices)).getGroups().get(0).getRows();
		var advanced = plan(job.choices(choices.cox("Solo Olm", 1))).getGroups().get(0).getRows();
		var team = plan(job.party(3).choices(choices)).getGroups().get(0).getRows();
		assertEquals(16.0/3, solo.get(0).getStats().getExpectedSpeedTicks(), .0001);
		assertEquals(6, solo.get(1).getStats().getExpectedSpeedTicks(), 0);
		assertEquals(5, advanced.get(1).getStats().getExpectedSpeedTicks(), 0);
		assertEquals(5, team.get(0).getStats().getExpectedSpeedTicks(), 0);
		assertEquals(5, team.get(1).getStats().getExpectedSpeedTicks(), 0);
	}

	/** A scout with no overload drop still allows prep at Olm. */
	@Test
	public void chambersOpeners() throws Exception
	{
		var cox = Fights.get("chambers of xeric");
		var held = new HashMap<Integer, Long>();
		for (int id : new int[]{22978, 12954, 10551, 13576, 9185, 9144, 11920, 2503, 12899, 4091, 4093, 1712, 6737})
			held.put(id, 1L);
		var gear = account(Map.of()).toBuilder().owned(OwnedItems.Snapshot.of(held)).build();
		var route = FightChoices.NONE;
		for (var room : cox.getGroups())
			if (!Set.of("Guardians", "Mystics", "Great Olm").contains(room.getLabel()))
				route = route.withIncluded(cox.getGroups().indexOf(room), false);
		for (int players : new int[]{1, 3, 8})
		{
			var raid = plan(FightSearch.Job.builder().fight(cox).choices(route).party(players).switchSlots(8).account(gear));
			assertTrue(raid.getSlots() <= 8);
			var rooms = raid.getGroups();
			assertEquals(11920, rooms.get(0).getRows().get(0).getOutfit().getWeapon().getId());
			assertFalse(rooms.get(1).getRows().get(0).getSearched().isRaidPotions());
			var olm = rooms.get(2);
			assertTrue(olm.getRows().get(0).getSearched().isRaidPotions());
			assertEquals(22978, olm.getRows().get(0).getOutfit().getWeapon().getId());
			assertEquals(12899, olm.getRows().get(1).getOutfit().getWeapon().getId());
			assertEquals(9185, olm.getRows().get(2).getOutfit().getWeapon().getId());
			assertTrue(olm.getSpecs().stream().anyMatch(spec -> spec.isDrain() && spec.getRow() == 0
				&& spec.getHeld().getWeapon().getId() == 13576));
		}
	}

	/** All switch slots are available for gear, even with a defender worn and a two-hander carried. */
	@Test
	public void aRaidCarriesWhatItsSlotsAllow() throws Exception
	{
		int[] owned = {1273, 12954, 13652, 20997, 21295, 22324, 22978, 22981, 24417, 24419, 24420, 24421, 24423, 26235, 26243,
			26245, 27235, 27238, 27241, 27253, 27374, 28307, 28310, 28313, 28316, 29796, 29801, 31097, 31106, 31113, 33595,
			33639, 34681, 34696, 34725};
		Map<Integer, Long> held = new HashMap<>();
		Arrays.stream(owned).forEach(id -> held.put(id, 1L));
		// Keep this test on the ordinary crossbow and bow kit. With specials, claws can win with fewer items.
		Account regular = Account.builder().mode(SearchMode.OWNED_ONLY).owned(OwnedItems.Snapshot.of(held))
			.filters(Limits.builder().killSpecials(false).build()).build();
		FightPlanner.Result raid = plan(FightSearch.Job.builder().fight(Fights.get("chambers of xeric")).party(1).raidLevel(300)
			.switchSlots(14).account(regular));
		check(raid, 14, Collections.emptyMap());
		assertEquals(14, raid.getSlots());
		assertEquals(14, raid.getCarried().size());
		assertNotNull(raid.getWorn().get(Slot.SHIELD));
		// The crossbows and twisted bow use different stacks without a quiver.
		assertTrue(raid.getWorn().get(Slot.AMMO).getLowerCombatName().contains("bolt"));
		assertEquals(1, raid.getCarried().stream().filter(g -> g.getSlot() == Slot.AMMO).count());
		assertTrue(raid.getCarried().stream().anyMatch(g -> g.getLowerCombatName().contains("arrow")));
		assertTrue(raid.getCarried().stream().anyMatch(Gear::isTwoHanded));
	}

	@Test
	public void evenOneSlotPlansARaid() throws Exception
	{
		for (int slots : new int[]{0, 1})
		{
			FightPlanner.Result raid = plan(FightSearch.Job.builder().fight(TOB).account(account(Collections.emptyMap()))
				.switchSlots(slots));
			// Some single-style rooms may be out of reach of what fits; the rest is planned within the slots.
			assertTrue(raid.getSlots() <= slots);
			assertTrue(raid.getCarried().size() <= slots);
			assertTrue(raid.getTotalSeconds() > 0);
			raid.getGroups().forEach(g -> g.getRows().forEach(row -> loaded(row.getOutfit())));
		}
	}

	/** A picked tab holds through the raid's shared items, or falls back with a note. */
	@Test
	public void aRoomTargetsPickedTabIsHonoured() throws Exception
	{
		int sote = FightChoices.targetKeys(TOB).indexOf("sotetseg.sotetseg");
		FightChoices choices = FightChoices.NONE.withStyle(2, Style.Type.CRUSH).withStyle(sote, Style.Type.STAB)
			.withStyle(3, Style.Type.MAGIC);
		FightPlanner.Result raid = plan(FightSearch.Job.builder().fight(TOB).account(account(Collections.emptyMap()))
			.switchSlots(FightPlanner.DEFAULT_RAID_SLOTS).choices(choices));
		check(raid, FightPlanner.DEFAULT_RAID_SLOTS, Collections.emptyMap());
		FightPlanner.Row bloat = raid.getGroups().get(1).getRows().get(0);
		assertEquals(Style.Type.CRUSH, bloat.getPicked());
		assertEquals(Style.Type.CRUSH, bloat.getTab());
		assertTrue(raid.getNotes().toString(), raid.getNotes().containsAll(Arrays.asList(
			"Nylocas: Melee waves: Magic can't attack it, so it is planned on Auto.",
			"Sotetseg: Sotetseg: no Stab setup was found, so it is planned on Auto.")));
	}

	@Test
	public void waveSpeedIsChosenPerStyleBeforeDamageAndDoesNotChangeReportedTime() throws Exception
	{
		FightChoices choices = FightChoices.NONE;
		for (int g = 0; g < TOB.getGroups().size(); g++)
			if (g != 2) choices = choices.withIncluded(g, false);
		Map<Integer, Long> gear = new HashMap<>();
		// The swift blade competes with several higher DPS melee weapons. Rapid makes the shortbow three ticks.
		for (int id : new int[]{4151, 12006, 22324, 4587, 22978, 24219, 12954, 861, 892, 9185, 9144, 23983,
			11907, 31113, 27275, 21018, 21021, 21024})
			gear.put(id, 1L);
		Account account = account(Map.of()).toBuilder().filters(Limits.builder().killSpecials(false).build())
			.owned(OwnedItems.Snapshot.of(gear)).build();
		FightSearch.Job.JobBuilder job = FightSearch.Job.builder().fight(TOB).account(account)
			.switchSlots(12).maxSwitches(6).choices(choices).party(4);
		FightPlanner.Result raid = plan(job);
		check(raid, 12, 6, Map.of());
		List<FightPlanner.Row> rows = raid.getGroups().get(0).getRows();
		for (int i = 0; i < 3; i++)
		{
			FightPlanner.Row row = rows.get(i);
			assertEquals(row.getLabel(), 3, row.getStats().getAttackSpeedTicks());
			double work = TOB.getGroups().get(2).getTargets().get(i).work(4, row.getSearched().getEngine().getTargetHitpoints());
			assertEquals(work / row.getStats().getPrimaryDps(), row.getSeconds(), 1e-6);
		}
		assertEquals(4, rows.get(3).getStats().getAttackSpeedTicks());
		assertEquals(4151, plan(job.choices(choices.withWeapon(3, Style.Type.SLASH, 4151))).getGroups().get(0)
			.getRows().get(0).getOutfit().getWeapon().getId());

		gear.put(868, 1L); // Rapid rune knives
		gear.remove(861);
		account = account.toBuilder().owned(OwnedItems.Snapshot.of(gear)).build();
		rows = plan(job.account(account).choices(choices)).getGroups().get(0).getRows();
		assertEquals(2, rows.get(1).getStats().getAttackSpeedTicks());

		gear.keySet().removeAll(Set.of(24219, 868, 31113));
		account = account.toBuilder().owned(OwnedItems.Snapshot.of(gear)).build();
		rows = plan(job.account(account).choices(choices)).getGroups().get(0).getRows();
		for (int i = 0; i < 3; i++)
			assertEquals(rows.get(i).getLabel(), 4, rows.get(i).getStats().getAttackSpeedTicks());
		gear.remove(23983);
		account = account.toBuilder().owned(OwnedItems.Snapshot.of(gear)).build();
		rows = plan(job.account(account).choices(choices.withWave(3, false))).getGroups().get(0).getRows();
		assertEquals("Ranged waves", rows.get(0).getLabel());
		assertEquals(5, rows.get(0).getStats().getAttackSpeedTicks());
	}

	@Test
	public void vasiliasKeepsTheScytheAndSkipsAMarginalRingSwitch() throws Exception
	{
		// Four-player freezer with melee and magic armour sharing fourteen inventory slots.
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{12006, 12954, 11665, 11664, 11663, 8842, 13072, 13073, 6585, 6570, 6737, 11865,
			13235, 19544, 12926, 11230, 11905, 12899, 21006, 12002, 21791, 4675, 4091, 4093, 13576, 13080, 10588,
			22325, 27275, 21018, 21021, 21024, 19553, 19547, 20997, 11212, 22610, 13652, 22981, 22983, 22322,
			24417, 24419, 24420, 24421, 24423, 26235, 26243, 26241, 26239, 26245, 26247, 26249, 26251, 26253,
			26382, 26384, 26386, 28310, 28313, 23995, 28262, 24219, 23360, 28997, 4151, 4587, 9185, 9144,
			12695, 2444, 2440, 2436})
			gear.put(id, 1000L);
		var account = account(Map.of()).toBuilder().owned(OwnedItems.Snapshot.of(gear)).build();
		var raid = plan(FightSearch.Job.builder().fight(TOB).account(account).party(4).switchSlots(14)
			.choices(FAST.withFreeze(true)));
		check(raid, 14, Map.of());
		var room = raid.getGroups().get(2);
		var melee = room.getRows().get(3);
		assertEquals(22325, melee.getOutfit().getWeapon().getId());
		assertEquals(room.getWorn().get(Slot.RING), melee.getOutfit().get(Slot.RING));
		assertEquals(3, melee.getSwitchedIn().size());
		var ring = melee.getOutfit().copy();
		ring.set(Slot.RING, data.findItem(6737));
		var engine = melee.getSearched().getEngine();
		double work = room.getGroup().getTargets().stream().filter(t -> t.getLabel().equals(melee.getLabel())).findFirst().orElseThrow().work(4, engine.getTargetHitpoints());
		double saved = work / melee.getStats().getPrimaryDps() - work / engine.stats(ring).getPrimaryDps();
		assertTrue("Time saved by adding the ring: " + saved, saved > 0 && saved <= 0.6);
		assertFalse(raid.getNotes().stream().anyMatch(s -> s.contains("purple Nylocas")));
	}

	@Test
	public void waveSpeedDoesNotCostTheWholeRaidItsMeleeGear() throws Exception
	{
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{22325, 20997, 11212, 24219, 868, 31113, 27275, 13072, 13073, 8842, 11663,
			11664, 11665, 19553, 19547, 12002, 21295, 22109, 13239, 11773})
			gear.put(id, 1L);
		Account account = account(Map.of()).toBuilder().filters(Limits.builder().killSpecials(false).build())
			.owned(OwnedItems.Snapshot.of(gear)).build();
		FightPlanner.Result raid = plan(FightSearch.Job.builder().fight(TOB).account(account)
			.switchSlots(3).maxSwitches(4).party(4));
		check(raid, 3, Map.of());
		assertEquals(TOB.getGroups().size(), raid.getGroups().size());
		// Keeping all three fast weapons used to cost the scythe its melee helm, cape and amulet.
		for (int room : new int[]{0, 1, 3, 4})
		{
			Outfit melee = raid.getGroups().get(room).getRows().get(0).getOutfit();
			assertEquals(22325, melee.getWeapon().getId());
			assertEquals(11665, melee.get(Slot.HEAD).getId());
			assertEquals(21295, melee.get(Slot.CAPE).getId());
			assertEquals(19553, melee.get(Slot.NECK).getId());
		}
		assertTrue("raid took " + raid.getTotalSeconds(), raid.getTotalSeconds() < 1050);

		// Two slots plus the entry weapon must cover all three styles. Share the boss weapons with waves.
		for (boolean specs : new boolean[]{true, false})
		{
			var limited = account.toBuilder().filters(Limits.builder().killSpecials(specs).build()).build();
			var tight = plan(FightSearch.Job.builder().fight(TOB).account(limited).switchSlots(2).maxSwitches(4).party(4).choices(FAST));
			check(tight, 2, Map.of());
			assertEquals(22325, tight.getGroups().get(1).getRows().get(0).getOutfit().getWeapon().getId());
			assertEquals(20997, tight.getGroups().get(2).getRows().get(1).getOutfit().getWeapon().getId());
			assertTrue("two slots took " + tight.getTotalSeconds(), tight.getTotalSeconds() < 1300);
		}
	}

	@Test
	public void shortbowCannotCrowdOutTheOneHandedMeleeKit() throws Exception
	{
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{4151, 12006, 12954, 24219, 20997, 11212, 861, 892, 31113, 27275, 10551,
			2503, 2497, 4091, 4093, 6737, 6585, 12002, 21295, 22109})
			gear.put(id, 1L);
		Account account = account(Map.of()).toBuilder().owned(OwnedItems.Snapshot.of(gear))
			.filters(Limits.builder().killSpecials(true).specEnergy(SpecEnergy.FULL_BAR).build()).build();
		var raid = plan(FightSearch.Job.builder().fight(TOB).account(account).switchSlots(3).maxSwitches(4).party(4));
		check(raid, 3, Map.of());
		var melee = raid.getGroups().get(1).getRows().get(0).getOutfit();
		assertEquals(12954, melee.get(Slot.SHIELD).getId());
		assertEquals(10551, melee.get(Slot.BODY).getId());
		assertTrue("raid took " + raid.getTotalSeconds(), raid.getTotalSeconds() < 1300);
	}

	@Test
	public void carriedSavingsUseActualCombatTimeAndFlagLostCoverage() throws Exception
	{
		FightChoices choices = FightChoices.NONE;
		for (int g = 0; g < TOB.getGroups().size(); g++)
			if (g != 2) choices = choices.withIncluded(g, false);
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{4151, 12954, 868, 11907, 10551, 21021, 12002, 19553})
			gear.put(id, 1L);
		var account = account(Map.of()).toBuilder().filters(Limits.builder().killSpecials(false).build())
			.owned(OwnedItems.Snapshot.of(gear)).build();
		var raid = plan(FightSearch.Job.builder().fight(TOB).account(account).party(4)
			.switchSlots(10).maxSwitches(6).choices(choices));
		check(raid, 10, 6, Map.of());
		// Removing the only ranged weapon loses both ranged targets. Armour is a finite trade-off.
		assertEquals("No replacement in this kit", raid.getSavings().get(868));
		var body = raid.getCarried().stream().filter(g -> g.getSlot() == Slot.BODY).findFirst().orElseThrow();
		var room = raid.getGroups().get(0);
		double saved = 0;
		for (int i = 0; i < room.getRows().size(); i++)
		{
			var row = room.getRows().get(i);
			if (!body.equals(row.getOutfit().get(Slot.BODY))) continue;
			var fallback = row.getOutfit().copy();
			fallback.set(Slot.BODY, raid.getWorn().get(Slot.BODY));
			var engine = row.getSearched().getEngine();
			double work = room.getGroup().getTargets().stream().filter(t -> t.getLabel().equals(row.getLabel()))
				.findFirst().orElseThrow().work(4, engine.getTargetHitpoints());
			saved += work / engine.stats(fallback).getPrimaryDps() - row.getSeconds();
		}
		assertTrue(saved > 0);
		assertEquals(String.format(java.util.Locale.ROOT, "Saves about %.1f s", saved), raid.getSavings().get(body.getId()));
	}

	@Test
	public void wavesSkipLowValueSwapsAndRespectZeroEvenWithSpareSlots() throws Exception
	{
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{22325, 24219, 868, 31113, 27275, 21018, 21021, 21024, 12002, 25985,
			19553, 21295, 13239, 28307, 7462, 22109})
			gear.put(id, 1L);
		Account account = account(Map.of()).toBuilder().filters(Limits.builder().killSpecials(false).build())
			.owned(OwnedItems.Snapshot.of(gear)).build();
		FightSearch.Job.JobBuilder job = FightSearch.Job.builder().fight(TOB).account(account).party(4)
			.switchSlots(16).maxSwitches(6);
		FightPlanner.Result raid = plan(job);
		check(raid, 16, 6, Map.of());
		List<FightPlanner.Row> rows = raid.getGroups().get(2).getRows();
		for (FightPlanner.Row wave : rows.subList(0, 3))
		{
			// Recoverable knives need the selected recovery cape. Magic needs no robe or shield switch.
			assertTrue(wave.getLabel(), wave.getSwitchedIn().stream().allMatch(g -> g.getSlot() == Slot.WEAPON
				|| wave.getStyle() == Combat.RANGED && g.getId() == 22109));
			assertTrue(wave.getLabel(), wave.getStats().getAttackSpeedTicks() <= 3);
		}
		assertTrue("Vasilias still uses the magic armour", rows.get(5).getSwitchedIn().size() > 1);
		FightPlanner.Row magic = plan(job.choices(FightChoices.NONE.withMaxSwitches(5, 0)))
			.getGroups().get(2).getRows().get(2);
		assertTrue(Double.isFinite(magic.getSeconds()));
		assertTrue(magic.getSwitchedIn().isEmpty());
	}

	@Test
	public void wavesCanKeepMoreThanFourUsefulSwitches() throws Exception
	{
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{24419, 21295, 19553, 24417, 11832, 12954, 24421, 22981, 13239, 28307, 24219,
			22109, 868, 11828, 1712, 6908, 4091, 4093, 7462, 11826, 19547, 11830, 4089, 2579, 6731, 4151})
			gear.put(id, 1L);
		Account account = account(Map.of()).toBuilder().filters(Limits.builder().killSpecials(false).build())
			.levels(new Levels(99, 99, 99, 99, 45, 99, 99, 99)).owned(OwnedItems.Snapshot.of(gear)).build();
		FightPlanner.Result raid = plan(FightSearch.Job.builder().fight(TOB).account(account).party(1)
			.switchSlots(16).maxSwitches(8));
		check(raid, 16, 8, Map.of());
		var rows = raid.getGroups().get(2).getRows();
		var magic = rows.get(2);
		assertTrue(magic.getSwitchedIn().toString(), magic.getSwitchedIn().size() > 4);
		assertTrue(magic.getSwitchedIn().size() < rows.get(5).getSwitchedIn().size());
		assertTrue(magic.getStats().getAccuracy() > 0.95);
	}

	@Test
	public void archiveTeammatesCanDrainWithoutUsBringingTheirWeapons() throws Exception
	{
		var choices = FightChoices.NONE.withManual(true).withTeamRalos(0).withTeamMaul(0).withTeamBgs(0);
		var account = account(Map.of(Slot.WEAPON, Lock.item(9185))).toBuilder()
			.filters(Limits.builder().killSpecials(true).build()).build();
		var job = FightSearch.Job.builder().fight(Fights.get("the fractured archive")).account(account)
			.party(4).switchSlots(0);
		var plain = plan(job.choices(choices));
		var mixed = choices.withTeamRalos(1).withTeamMaul(1).withTeamBgs(1);
		for (var assigned : List.of(choices.withTeamRalos(1), choices.withTeamMaul(1), choices.withTeamBgs(1), mixed))
		{
			var raid = plan(job.choices(assigned));
			assertTrue(raid.getTotalSeconds() < plain.getTotalSeconds());
			assertEquals(9185, raid.getWorn().getWeapon().getId());
			assertTrue(raid.getCarried().isEmpty());
			assertTrue(raid.getGroups().stream().allMatch(room -> room.getSpecs().isEmpty()));
		}
		assertEquals(plan(job.party(1).choices(choices)).getTotalSeconds(), plan(job.choices(mixed)).getTotalSeconds(), 0);
		assertEquals(plan(job.party(2).choices(choices.withTeamRalos(1))).getTotalSeconds(),
			plan(job.choices(choices.withTeamRalos(7))).getTotalSeconds(), 0);
		var onlyDamage = account.toBuilder().filters(Limits.builder().killSpecials(true).drainSpecs(DrainSpecs.DAMAGE_ONLY).build()).build();
		assertEquals(plain.getTotalSeconds(), plan(job.party(4).account(onlyDamage).choices(mixed)).getTotalSeconds(), 0);
	}

	@Test
	public void everyRaidCanTradeARegularSwitchForASpecialWhenFull() throws Exception
	{
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{22325, 24219, 868, 31113, 27275, 21018, 21021, 21024, 12002, 19553,
			21295, 13239, 28307, 7462, 22109, 21003, 13652, 23995, 26219, 20997, 11212, 11832, 11834, 12954, 11920})
			gear.put(id, 1L);
		for (var fight : Fights.raids())
		{
			String name = fight.getName();
			var kit = new HashMap<>(gear);
			if ("tfa".equals(fight.getRaid())) kit.put(13263, 1L);
			var account = account(Map.of()).toBuilder().owned(OwnedItems.Snapshot.of(kit));
			var job = FightSearch.Job.builder().fight(fight).choices(FightChoices.NONE.withManual(true)).party(4).switchSlots(5);
			var regular = plan(job.account(account.filters(Limits.builder().killSpecials(false).build()).build()));
			var specs = plan(job.account(account.filters(Limits.builder().killSpecials(true).build()).build()));
			check(regular, 5, Map.of());
			assertEquals(name, 5, regular.getSlots());
			assertTrue(name, regular.getGroups().stream().allMatch(g -> g.getSpecs().isEmpty()));
			check(specs, 5, Map.of());
			if ("toa".equals(fight.getRaid()))
			{
				var puzzle = specs.getGroups().get(0);
				// The stronger opener beats using claws on the puzzle with this kit.
				assertTrue(puzzle.getSpecs().isEmpty());
				assertEquals(100, specs.getGroups().get(1).getEnergy(), 0);
				assertFalse(specs.getGroups().get(1).getSpecs().isEmpty());
			}
			assertTrue(name, specs.specItems().contains(21003) || specs.specItems().contains(13652));
			assertTrue(name, specs.getTotalSeconds() < regular.getTotalSeconds());
			if ("tfa".equals(fight.getRaid()))
			{
				// At five slots a damage switch can now beat the claws. Allow room to carry both spec weapons.
				var pair = plan(job.switchSlots(12));
				check(pair, 12, Map.of());
				// Without the bludgeon, dropping a whole switch previously left a profitable slot empty.
				var original = account.filters(Limits.builder().killSpecials(false).build())
					.owned(OwnedItems.Snapshot.of(gear)).build();
				var refilled = plan(job.switchSlots(5).account(original));
				check(refilled, 5, Map.of());
				assertEquals(5, refilled.getSlots());
				assertTrue(refilled.getTotalSeconds() < plan(job.switchSlots(4)).getTotalSeconds());
				// Both attacks belong to the same boss and share one energy bar.
				var uses = pair.getGroups().stream().filter(g -> g.getGroup().getLabel().equals("Ezekiel"))
					.findFirst().orElseThrow().getSpecs();
				assertEquals(2, uses.size());
				assertEquals(uses.get(0).getRow(), uses.get(1).getRow());
				assertTrue(uses.get(0).isDrain());
				assertFalse(uses.get(1).isDrain());
				assertEquals(21003, uses.get(0).getHeld().getWeapon().getId());
				assertEquals(13652, uses.get(1).getHeld().getWeapon().getId());
			}
		}
	}

	@Test
	public void aRaidSpecialCanDisplaceANylocasSwitchWhenFull() throws Exception
	{
		Map<Integer, Long> gear = new HashMap<>();
		for (int id : new int[]{22325, 24219, 868, 31113, 27275, 21018, 21021, 21024, 12002, 25985, 19553,
			21295, 13239, 28307, 7462, 22109, 13576, 13652, 11773, 11832, 11834, 11826, 11828, 11830, 12954})
			gear.put(id, 1L);
		var job = FightSearch.Job.builder().fight(TOB).party(1).switchSlots(7).maxSwitches(8);
		var account = account(Map.of()).toBuilder().owned(OwnedItems.Snapshot.of(gear));
		var limits = Limits.builder().specEnergy(SpecEnergy.REGENERATION);
		var regular = plan(job.account(account.filters(limits.killSpecials(false).build()).build()));
		var specs = plan(job.account(account.filters(limits.killSpecials(true).build()).build()));
		check(specs, 7, 8, Map.of());
		assertEquals(7, regular.getSlots());
		assertTrue(regular.specItems().isEmpty());
		assertEquals(7, specs.getSlots());
		assertTrue(specs.specItems().contains(13576));
		String hammer = specs.getSavings().get(13576);
		assertTrue("A spec-only weapon saves combat time", hammer.startsWith("Saves about ") && !hammer.equals("Saves about 0.0 s"));
		var waves = specs.getGroups().get(2).getRows();
		assertTrue(waves.get(2).getSwitchedIn().size() <= 2);
		assertEquals(3, waves.get(2).getStats().getAttackSpeedTicks());
		assertTrue(waves.get(5).getSwitchedIn().size() < regular.getGroups().get(2).getRows().get(5).getSwitchedIn().size());
		assertTrue(specs.getTotalSeconds() < regular.getTotalSeconds());

		// The room supplies Dawnbringer. It should not displace either of the two weapons we bring.
		var extra = plan(job.switchSlots(9).choices(FAST));
		check(extra, 9, 8, Map.of());
		assertTrue(extra.specItems().toString(), extra.specItems().containsAll(List.of(13576, 13652)));
		assertTrue(extra.getGroups().get(5).getSpecs().stream()
			.anyMatch(s -> s.getRow() == 0 && FightPlan.given(s.getHeld().getWeapon())));
		assertTrue(extra.getTotalSeconds() < specs.getTotalSeconds());
	}

	@Test
	public void skippingIndividualWavesKeepsVasiliasAndHisOverrides() throws Exception
	{
		for (int mask : new int[]{1, 2, 4, 7})
		{
			FightChoices choices = FightChoices.NONE.withMaxSwitches(FightChoices.targetKeys(TOB).indexOf("nylocas.vasiliasranged"), 5);
			List<String> remaining = new ArrayList<>();
			for (int i = 0; i < 3; i++)
			{
				boolean include = (mask & (1 << i)) == 0;
				choices = choices.withWave(3 + i, include);
				if (include)
				{
					remaining.add(TOB.getGroups().get(2).getTargets().get(i).getLabel());
				}
			}
			remaining.addAll(List.of("Vasilias melee", "Vasilias ranged", "Vasilias magic"));
			FightPlanner.Result raid = plan(FightSearch.Job.builder().fight(TOB).account(account(Map.of()))
				.switchSlots(FightPlanner.DEFAULT_RAID_SLOTS).choices(choices));
			assertEquals(TOB.getGroups().size(), raid.getGroups().size());
			FightPlanner.Result room = raid.getGroups().get(2);
			List<String> actual = new ArrayList<>();
			room.getRows().forEach(row -> actual.add(row.getLabel()));
			assertEquals(remaining, actual);
			assertEquals(5, room.getRows().get(actual.indexOf("Vasilias ranged")).getMaxSwitches());
			assertTrue(room.getSpecs().stream().allMatch(spec -> spec.getRow() < actual.size()));
			assertEquals("Sotetseg", raid.getGroups().get(3).getGroup().getLabel());
		}
	}

	@Test
	public void untickedGroupsAreLeftOut() throws Exception
	{
		FightChoices choices = FightChoices.NONE.withIncluded(0, false).withIncluded(3, false);
		FightPlanner.Result raid = plan(FightSearch.Job.builder().fight(TOB).account(account(Collections.emptyMap()))
			.switchSlots(FightPlanner.DEFAULT_RAID_SLOTS).choices(choices));
		assertEquals(Arrays.asList("Bloat", "Nylocas", "Xarpus", "Verzik"), labels(raid));
		check(raid, FightPlanner.DEFAULT_RAID_SLOTS, Collections.emptyMap());
	}

	/** The raid starts dressed for the first target met: the first room planned, in the order the rooms are met. */
	@Test
	public void theFirstRoomsGearIsWornGoingIn() throws Exception
	{
		FightPlanner.Request cached = requestFromCache();
		FightPlanner.Result raid = FightPlanner.plan(cached, () -> false);
		check(raid, FightPlanner.DEFAULT_SWITCH_SLOTS, Collections.emptyMap());
		assertEquals(items(raid.getGroups().get(0).getRows().get(0).getOutfit()), items(raid.getWorn()));

		FightChoices skipFirst = FightChoices.NONE.withIncluded(0, false);
		FightPlanner.Result later = FightPlanner.plan(FightPlanner.Request.builder().fight(TOB).targets(cached.getTargets())
			.limits(cached.getLimits()).choices(skipFirst).order(Arrays.asList(4, 1)).build(), () -> false);
		assertEquals("Xarpus", later.getGroups().get(3).getGroup().getLabel());
		assertEquals(items(later.getGroups().get(3).getRows().get(0).getOutfit()), items(later.getWorn()));
		assertEquals("the same raid, dressed otherwise", FightPlanner.plan(FightPlanner.Request.builder().fight(TOB)
			.targets(cached.getTargets()).limits(cached.getLimits()).choices(skipFirst).build(), () -> false)
			.getTotalSeconds(), later.getTotalSeconds(), 1e-6);
	}

	@Test
	public void lockedSlotsNeverSwitch() throws Exception
	{
		Map<Slot, Lock> locks = new EnumMap<>(Slot.class);
		locks.put(Slot.RING, Lock.item(6737));
		FightPlanner.Result raid = plan(FightSearch.Job.builder().fight(TOB).account(account(locks))
			.switchSlots(FightPlanner.DEFAULT_RAID_SLOTS));
		check(raid, FightPlanner.DEFAULT_RAID_SLOTS, Collections.emptyMap());
		for (FightPlanner.Result group : raid.getGroups())
		{
			assertEquals(raid.getWorn().get(Slot.RING), group.getWorn().get(Slot.RING));
			group.getRows().forEach(row -> assertEquals(6737, row.getOutfit().get(Slot.RING).getId()));
			group.getSpecs().forEach(spec -> assertEquals(6737, spec.getHeld().get(Slot.RING).getId()));
		}
	}

	@Test
	public void aRaidWithEveryGroupLeftOutPlansNothing()
	{
		List<FightPlanner.Searched> none = new ArrayList<>(Collections.nCopies(
			TOB.getGroups().stream().mapToInt(g -> g.getTargets().size()).sum(), null));
		FightChoices choices = FightChoices.NONE;
		for (int g = 0; g < TOB.getGroups().size(); g++)
		{
			choices = choices.withIncluded(g, false);
		}
		FightPlanner.Request request = FightPlanner.Request.builder().fight(TOB).targets(none)
			.limits(Limits.builder().build()).choices(choices).build();
		assertEquals(Collections.singletonList("Every group is left out."), FightPlanner.plan(request, () -> false).getNotes());
	}

	@Test
	public void aCancelledRaidPlanReturnsNothing() throws Exception
	{
		// The searches are kept, so planning from them is cancelled at once.
		plan(FightSearch.Job.builder().fight(TOB).account(account(Collections.emptyMap())).switchSlots(8));
		List<Boolean> asked = new ArrayList<>();
		FightPlanner.Result result = RaidPlanner.plan(requestFromCache(), () -> asked.add(true));
		assertNull(result);
		assertFalse(asked.isEmpty());
	}

	/**
	 * A room's Magic pick casts from the ancient spellbook while another room's plan casts from the standard one. The
	 * raid also tries each room within the other's spellbook, where the pick can't fit; that try must neither drop the
	 * pick for the whole raid nor note it.
	 */
	@Test
	public void aPickOnlyAnotherSpellbooksTryCantFitIsKept() throws Exception
	{
		FightPlanner.Result result = twoBooks(Collections.singletonMap(0, Style.Type.MAGIC), 20);
		FightPlanner.Row crawling = result.getGroups().get(0).getRows().get(0);
		assertEquals(result.getNotes().toString(), Style.Type.MAGIC, crawling.getPicked());
		assertEquals(Style.Type.MAGIC, crawling.getTab());
		assertTrue(result.getNotes().toString(), result.getNotes().isEmpty());
	}

	/**
	 * With no switch slots the raid wears one set of items: a Magic pick in one room and a Slash pick in the other each
	 * fit their room alone, but not the one raid, so one is planned on Auto with a note why, not left undamaged.
	 */
	@Test
	public void aPickTheChosenRaidCantHonourIsPlannedOnAuto() throws Exception
	{
		Map<Integer, Style.Type> picks = new HashMap<>();
		picks.put(0, Style.Type.MAGIC);
		picks.put(1, Style.Type.SLASH);
		FightPlanner.Result result = twoBooks(picks, 0);
		List<FightPlanner.Row> rows = new ArrayList<>();
		result.getGroups().forEach(g -> rows.addAll(g.getRows()));
		rows.forEach(row -> assertTrue(row.getLabel(), Double.isFinite(row.getSeconds())));
		FightPlanner.Row auto = rows.stream().filter(row -> row.getPicked() == null).findFirst().get();
		FightPlanner.Row kept = rows.get(1 - rows.indexOf(auto));
		assertEquals(picks.get(rows.indexOf(kept)), kept.getPicked());
		assertEquals(kept.getTab(), auto.getTab());
		String pick = auto == rows.get(0) ? "Magic" : "Slash";
		assertEquals(Collections.singletonList(auto.getLabel() + ": " + auto.getLabel() + ": no " + pick
			+ " setup fits the raid's carried items, so it is planned on Auto."), result.getNotes());
	}

	/** Two rooms, a Kalphite Queen form each: the first one's Magic setups cast from the ancient spellbook, the other's not. */
	private static FightPlanner.Result twoBooks(Map<Integer, Style.Type> picks, int slots) throws Exception
	{
		Set<Integer> owned = new HashSet<>(Arrays.asList(4151, 12954, 10551, 4091, 4093, 4675));
		Limits limits = Limits.builder().mode(SearchMode.OWNED_ONLY).spellbooks(new HashSet<>(Arrays.asList("standard",
			"ancient"))).build();
		Spell barrage = data.getSpells().stream().filter(spell -> "ancient".equals(spell.getSpellbook()))
			.max(Comparator.comparingInt(Spell::getMaxHit)).get();
		List<Fights.Group> groups = new ArrayList<>();
		List<FightPlanner.Searched> searched = new ArrayList<>();
		for (Fights.Target target : Fights.get("kalphite queen").getGroups().get(0).getTargets())
		{
			groups.add(new Fights.Group(target.getLabel(), Collections.singletonList(target), 0, 0));
			Monster monster = Monsters.get(RuneLiteAPI.GSON).monster(target.getMonster());
			monster.setPhase(target.getPhase());
			Context ctx = TestFactories.combatContext(monster, Levels.maxed(), false, true, null);
			Optimizer optimizer = Optimizers.of(data, ctx, limits, owned::contains, Gear::getPrice);
			Map<Combat, List<Setup>> setups = new EnumMap<>(Combat.class);
			for (Combat cls : Combat.values())
			{
				setups.put(cls, optimizer.optimize(cls, () -> false, done -> { }));
			}
			if (searched.isEmpty())
			{
				// The first room's Magic setups cast from the ancient spellbook only.
				Outfit ancient = setups.get(Combat.MAGIC).get(0).getLoadout().copy();
				ancient.setSpell(barrage);
				setups.put(Combat.MAGIC, Collections.singletonList(new Setup(Combat.MAGIC, ancient, null, 0, 0,
					Collections.emptySet(), Collections.emptySet(), null, null)));
			}
			searched.add(new FightPlanner.Searched(new EngineAccess(data, ctx, limits, optimizer), setups, Collections.emptyMap(), true));
		}
		Fights.Fight raid = new Fights.Fight("test raid", "Test raid", null, groups, "tob", false, false, Layout.NONE);
		FightChoices choices = FightChoices.NONE;
		for (var pick : picks.entrySet())
		{
			choices = choices.withStyle(pick.getKey(), pick.getValue());
		}
		return FightPlanner.plan(FightPlanner.Request.builder().fight(raid).targets(searched).limits(limits).switchSlots(slots)
			.choices(choices).build(), () -> false);
	}

	/** A request whose searches come from the engine directly, for the planner alone. */
	private static FightPlanner.Request requestFromCache() throws Exception
	{
		Account account = account(Collections.emptyMap());
		Limits limits = FightSearch.limits(account);
		List<FightPlanner.Searched> searched = new ArrayList<>();
		for (Fights.Group group : TOB.getGroups())
		{
			for (Fights.Target target : group.getTargets())
			{
				Monster monster = Monsters.get(RuneLiteAPI.GSON).monster(target.getMonster());
				searched.add(FightSearch.searchTarget(data, monster, target.getStyles(), account, limits, false, true, true, 1, () -> false, f -> { }));
			}
		}
		return FightPlanner.Request.builder().fight(TOB).targets(searched).limits(limits).build();
	}

	private static List<String> labels(FightPlanner.Result raid)
	{
		List<String> labels = new ArrayList<>();
		raid.getGroups().forEach(g -> labels.add(g.getGroup().getLabel()));
		return labels;
	}
}

package com.bestgearsetupfights.plan;

import static org.junit.Assert.*;

import com.bestgearsetupfights.account.Account;
import com.bestgearsetupfights.account.OwnedItems;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.runelite.http.api.RuneLiteAPI;
import org.junit.Test;

/** A held reskin is the item it reskins once the game cache has named it, as the plugin does at the login screen. */
public class ReskinnedItemsTest
{
	/** Twisted ancestral hat, top and bottom, and a recoloured imbued zamorak cape. */
	private static final int[] RESKINS = {24664, 24666, 24668, 29613};
	/** Virtus mask, top and legs, and a zamorak cape. */
	private static final int[] PLAIN = {26241, 26243, 26245, 2414};

	static
	{
		OwnershipRules.init(RuneLiteAPI.GSON);
	}

	private static Set<Integer> worn(Game data) throws Exception
	{
		Map<Integer, Long> held = new HashMap<>();
		for (int[] ids : new int[][]{RESKINS, PLAIN, {12899}})
		{
			Arrays.stream(ids).forEach(id -> held.put(id, 1L));
		}
		Account account = Account.builder().mode(SearchMode.OWNED_ONLY).owned(OwnedItems.Snapshot.of(held)).build();
		FightSearch search = new FightSearch(RuneLiteAPI.GSON);
		try
		{
			CompletableFuture<FightPlanner.Result> done = new CompletableFuture<>();
			search.start(FightSearch.Job.builder().data(data).fight(Fights.get("zulrah")).account(account).build(),
				gen -> new FightSearch.Listener()
				{
					@Override
					public void progress(double fraction)
					{
					}

					@Override
					public void done(FightPlanner.Result result, FightChoices resolved)
					{
						done.complete(result);
					}

					@Override
					public void failed(Throwable e)
					{
						done.completeExceptionally(e);
					}
				});
			FightPlanner.Result result = done.get(120, TimeUnit.SECONDS);
			Set<Integer> ids = new HashSet<>();
			for (FightPlanner.Row row : result.getRows())
			{
				for (Slot slot : Slot.values())
				{
					Gear item = row.getOutfit() == null ? null : row.getOutfit().get(slot);
					if (item != null)
					{
						ids.add(item.getId());
					}
				}
			}
			return ids;
		}
		finally
		{
			search.stop();
		}
	}

	@Test
	public void aHeldReskinIsPlannedOnceTheCacheNamesIt() throws Exception
	{
		Game data = WikiData.get(RuneLiteAPI.GSON).gameData(RuneLiteAPI.GSON);
		OwnershipRules.load();
		Set<Integer> readable = OwnedItems.readable(data);
		Set<Integer> before = worn(data);
		for (int id : RESKINS)
		{
			assertFalse("unnamed, " + id + " stands for nothing", before.contains(id));
		}

		data.addVariantItems(RuneLiteAPI.GSON, id -> "reskin " + id, id -> false);
		assertEquals("a reskin's id was already asked about", readable, OwnedItems.readable(data));
		Set<Integer> after = worn(data);
		for (int id : RESKINS)
		{
			assertTrue(id + " is worn in " + after, after.contains(id));
		}
		for (int id : PLAIN)
		{
			assertFalse(id + " is worn in " + after, after.contains(id));
		}
	}
}

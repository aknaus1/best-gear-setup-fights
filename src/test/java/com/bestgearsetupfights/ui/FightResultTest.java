package com.bestgearsetupfights.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.*;
import com.bestgearsetupfights.BestGearSetupPlugin;
import com.bestgearsetupfights.SearchResults;
import com.bestgearsetupfights.calc.Antifire;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.ItemCosts;
import com.bestgearsetupfights.data.Slot;
import com.bestgearsetupfights.plan.FightPlanner.Result;
import com.bestgearsetupfights.plan.FightPlanner.Row;
import com.bestgearsetupfights.plan.FightPlanner.SpecUse;
import com.bestgearsetupfights.plan.Fights;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.junit.Test;

public class FightResultTest
{
	@Test
	public void wornAndSwitchedBlowpipesPrepareAndPriceDartsOnceWithoutUsingInventorySpace()
	{
		Gear darts = new Gear();
		darts.setId(11230);
		darts.setSlot(Slot.AMMO);
		Outfit loaded = new Outfit();
		loaded.setLoadedAmmo(darts);
		Row row = new Row("Blowpipe", "zulrah", null, 0, loaded, null, null, List.of(), 1, null, null, 0, 0);
		SpecUse spec = new SpecUse(loaded, "Spec", 0, 1, false, null);
		for (int scenario = 0; scenario < 4; scenario++)
		{
			Result part = new Result(Fights.get("zulrah"), null, scenario == 0 ? loaded : new Outfit(),
				List.of(), 8, scenario == 1 || scenario == 3 ? List.of(row) : List.of(),
				scenario >= 2 ? List.of(spec) : List.of(), 100, List.of(), List.of());
			Result plan = scenario == 3 ? new Result(Fights.get("tombs of amascut"), null, new Outfit(),
				List.of(), 20, List.of(), List.of(), 100, List.of(), List.of(part)) : part;
			List<List<Integer>> preparation = new ArrayList<>();
			assertTrue(FightResult.inventory(null, null, plan, preparation, List.of(), List.of(), new HashMap<>()).isEmpty());
			assertEquals(List.of(List.of(2, 11230)), preparation);
			assertEquals(List.of(darts), new ArrayList<>(FightResult.gear(plan)));
			assertTrue(FightResult.inventory(null, null, plan, null, List.of(), List.of(), new HashMap<>()).isEmpty());
		}
	}

	@Test
	public void pricesOnlyThePlanAndQuotesOnlyTheMissingStack() throws Exception
	{
		BestGearSetupPlugin plugin = mock(BestGearSetupPlugin.class);
		Gear arrows = new Gear();
		arrows.setId(1);
		arrows.setSlot(Slot.AMMO);
		arrows.setRangedStr(1);
		Gear unknown = new Gear();
		unknown.setId(2);
		Gear preview = new Gear();
		preview.setId(3);
		Outfit shown = new Outfit();
		shown.set(Slot.HEAD, preview);
		when(plugin.getAmmoCount()).thenReturn(10);
		when(plugin.owns(arrows)).thenReturn(true);
		when(plugin.heldQuantity(arrows)).thenReturn(4L);
		when(plugin.price(arrows)).thenReturn(5L);
		when(plugin.shopCurrency(arrows)).thenReturn("2 points & tokens");
		when(plugin.price(unknown)).thenReturn(ItemCosts.UNKNOWN);
		SwingUtilities.invokeAndWait(() ->
		{
			SearchResults empty = new SearchResults(null, 0, Map.of(), Map.of(), Map.of(), List.of(),
				false, null, 0, 0, null, Set.of(), Antifire.NONE, null);
			FightResult view = new FightResult(empty, plugin, null, null, null, null,
				(type, id) -> { }, List.of(arrows, unknown), "Plan: 10s", null);
			JLabel label = (JLabel) view.costBox(shown, null).getComponent(0);
			String text = label.getText();
			assertTrue(text, text.contains(">50</font>"));
			assertTrue(text, text.contains(">20</font>"));
			assertTrue(text, text.contains(">30</font>"));
			assertTrue(text, text.endsWith("1 unpriced</font> + 6 x 2 points &amp; tokens</html>"));
			assertTrue(label.getToolTipText().startsWith("The fight's gear, worn and carried."));
		});
		verify(plugin).price(arrows);
		verify(plugin).price(unknown);
		verify(plugin, never()).price(preview);
		verify(plugin, never()).shopCurrency(unknown);
	}
}

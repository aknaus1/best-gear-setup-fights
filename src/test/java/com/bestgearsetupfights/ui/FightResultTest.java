package com.bestgearsetupfights.ui;

import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.*;
import com.bestgearsetupfights.BestGearSetupPlugin;
import com.bestgearsetupfights.SearchResults;
import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.ItemCosts;
import com.bestgearsetupfights.data.Slot;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.junit.Test;

public class FightResultTest
{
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
			FightResult view = new FightResult(mock(SearchResults.class), plugin, null, null, null, null,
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

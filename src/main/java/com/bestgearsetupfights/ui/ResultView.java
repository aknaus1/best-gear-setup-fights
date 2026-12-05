package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.calc.SearchMode;
import com.bestgearsetupfights.data.*;
import com.bestgearsetupfights.plan.FightPlanner;
import java.awt.*;
import java.util.List;
import java.util.Locale;
import javax.swing.*;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/**
 * A planned fight: the gear to wear going in, what to carry, each phase's switches, the total and the notes. A raid
 * adds each room's base setup, as the items to change into from the going-in gear, and its subtotal.
 */
final class ResultView
{
	/** The game's worn-equipment layout, row by row. */
	private static final Slot[] LAYOUT = {
		null, Slot.HEAD, null,
		Slot.CAPE, Slot.NECK, Slot.AMMO,
		Slot.WEAPON, Slot.BODY, Slot.SHIELD,
		null, Slot.LEGS, null,
		Slot.HANDS, Slot.FEET, Slot.RING,
	};

	private ResultView()
	{
	}

	/** The mode it was planned in says why nothing may damage the fight. */
	static JPanel build(FightPlanner.Result result, SearchMode mode, ItemManager items)
	{
		JPanel view = Ui.column(null);
		Outfit worn = result.getWorn();
		if (worn != null)
		{
			view.add(Ui.header("Wear going in"));
			view.add(grid(worn, items));
			if (worn.getSpell() != null)
			{
				view.add(Ui.text("Autocast " + worn.getSpell(), ColorScheme.LIGHT_GRAY_COLOR));
			}
			if (!result.getCarried().isEmpty())
			{
				view.add(Ui.header("Carry"));
				view.add(Ui.tiles(result.getCarried(), items));
			}
		}
		for (FightPlanner.Row row : result.getRows())
		{
			view.add(row(row, items));
		}
		for (FightPlanner.Result group : result.getGroups())
		{
			view.add(Ui.row(Ui.header(group.getGroup().getLabel()), Ui.label(time(group.getTotalSeconds()),
				FontManager.getRunescapeSmallFont(), ColorScheme.LIGHT_GRAY_COLOR)));
			List<Gear> change = group.changedFrom(worn);
			view.add(Ui.text(group.getWorn() == null ? "Nothing the plan may use damages it." : change.isEmpty()
				? "Fought from the going-in gear." : "Change to (" + change.size() + "):", ColorScheme.LIGHT_GRAY_COLOR));
			if (!change.isEmpty())
			{
				view.add(Ui.tiles(change, items));
			}
			for (FightPlanner.Row row : group.getRows())
			{
				view.add(row(row, items));
			}
			specs(view, group);
		}
		boolean raid = result.getFight().isRaid();
		long undamaged = undamaged(result);
		if (raid ? result.getGroups().isEmpty() : worn == null)
		{
			// Instead of a 0.0s total; a raid's note saying so is left out.
			view.add(Ui.text(raid ? "Every room is unticked: tick one to plan the raid." : "No setup the plan may use damages this fight."
				+ (mode == SearchMode.UNLIMITED ? "" : " Its Mode (" + mode + ") limits the items: try another"
				+ (mode == SearchMode.INVENTORY_ONLY ? "." : ", or open your bank so its gear counts.")), ColorScheme.PROGRESS_ERROR_COLOR));
			return raid ? view : notes(view, result);
		}
		view.add(Ui.text((!raid ? "Total " + time(result.getTotalSeconds()) + " per kill" : "Raid total " + time(result.getTotalSeconds()))
			+ (undamaged > 0 ? ", leaving out " + undamaged + " target" + (undamaged > 1 ? "s" : "") + " nothing damages" : "")
			+ (!raid ? "; switches take " : "; carried gear takes ") + result.getSlots() + " of " + result.getSlotLimit()
			+ " switch slots.", ColorScheme.TEXT_COLOR));
		specs(view, result);
		return notes(view, result);
	}

	/** Targets nothing the plan may use damages, in its groups too. */
	private static long undamaged(FightPlanner.Result result)
	{
		return result.getRows().stream().filter(r -> !Double.isFinite(r.getSeconds())).count()
			+ result.getGroups().stream().mapToLong(ResultView::undamaged).sum();
	}

	private static JPanel notes(JPanel view, FightPlanner.Result result)
	{
		String note = result.getFight().getNote();
		for (String line : result.getNotes())
		{
			view.add(Ui.text(line, ColorScheme.PROGRESS_INPROGRESS_COLOR));
		}
		if (note != null)
		{
			view.add(Ui.text(note, ColorScheme.LIGHT_GRAY_COLOR));
		}
		return view;
	}

	private static void specs(JPanel view, FightPlanner.Result result)
	{
		for (FightPlanner.SpecUse spec : result.getSpecs())
		{
			view.add(Ui.text("Special attack: " + spec.getUses() + " x " + spec.getSpecial() + " on "
				+ result.getRows().get(spec.getRow()).getLabel() + (spec.isDrain() ? "; its stat drain is counted." : "."),
				ColorScheme.TEXT_COLOR));
		}
		// Below a full bar, the specials are paid only from what one kill regenerates.
		if (!result.getSpecs().isEmpty() && result.getEnergy() < 100)
		{
			view.add(Ui.text("Special attacks planned from " + Math.round(result.getEnergy()) + "% energy, what one "
				+ (result.getFight().isRaid() ? "room" : "kill") + " regenerates.", ColorScheme.LIGHT_GRAY_COLOR));
		}
	}

	private static JPanel grid(Outfit outfit, ItemManager items)
	{
		JPanel grid = new JPanel(new GridLayout(5, 3, 3, 3));
		grid.setOpaque(false);
		for (Slot slot : LAYOUT)
		{
			if (slot == null)
			{
				grid.add(Box.createGlue());
				continue;
			}
			// Blowpipe darts are loaded, not worn: shown in the ammunition slot as the game does.
			Gear item = slot == Slot.AMMO && outfit.get(slot) == null ? outfit.getLoadedAmmo() : outfit.get(slot);
			grid.add(Ui.tile(item, items));
		}
		JPanel centred = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
		centred.setOpaque(false);
		centred.add(grid);
		return centred;
	}

	private static JPanel row(FightPlanner.Row row, ItemManager items)
	{
		JPanel box = Ui.box();
		box.add(Ui.row(Ui.label(row.getLabel(), FontManager.getRunescapeBoldFont(), Color.WHITE),
			Ui.label(time(row.getSeconds()), FontManager.getRunescapeSmallFont(), ColorScheme.LIGHT_GRAY_COLOR)));
		if (!Double.isFinite(row.getSeconds()))
		{
			box.add(Ui.text("Nothing the plan may use damages it.", ColorScheme.PROGRESS_ERROR_COLOR));
			return box;
		}
		Spell spell = row.getOutfit().getSpell();
		box.add(Ui.label(title(row.getTab().name()) + (spell != null ? ": " + spell : "")
			+ (row.getPicked() != null ? " (your pick)" : ""), FontManager.getRunescapeSmallFont(), ColorScheme.TEXT_COLOR));
		if (row.getSwitchedIn().isEmpty())
		{
			box.add(Ui.label("As worn", FontManager.getRunescapeSmallFont(), ColorScheme.LIGHT_GRAY_COLOR));
		}
		else
		{
			box.add(Ui.label("Switch to (" + row.getSwitchedIn().size() + " of " + row.getMaxSwitches() + "):",
				FontManager.getRunescapeSmallFont(), ColorScheme.LIGHT_GRAY_COLOR));
			box.add(Ui.tiles(row.getSwitchedIn(), items));
		}
		return box;
	}

	static String title(String name)
	{
		return Game.titleCase(name.toLowerCase(Locale.ROOT));
	}

	static String time(double seconds)
	{
		if (!Double.isFinite(seconds))
		{
			return "no damage";
		}
		long whole = Math.round(seconds);
		return seconds < 59.95 ? String.format(Locale.ROOT, "%.1fs", seconds) : whole / 60 + "m " + String.format(Locale.ROOT, "%02ds", whole % 60);
	}
}

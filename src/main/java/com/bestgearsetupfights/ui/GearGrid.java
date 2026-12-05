package com.bestgearsetupfights.ui;

import com.bestgearsetupfights.calc.Outfit;
import com.bestgearsetupfights.data.Game;
import com.bestgearsetupfights.data.Gear;
import com.bestgearsetupfights.data.Slot;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Collection;
import javax.swing.JComponent;
import javax.swing.JPanel;
import net.runelite.api.gameval.SpriteID;
import net.runelite.api.gameval.SpriteID.Wornicons;
import net.runelite.client.game.ItemManager;
import net.runelite.client.util.AsyncBufferedImage;

/**
 * Worn gear in the game's equipment layout, drawn like Best Gear Setup's own grid: the game's slot tiles, an item's
 * icon or the slot's empty icon, and an outline around the items switched in. Best Gear Setup's grid is tied to its
 * searches, so this one is written here.
 */
final class GearGrid extends JPanel
{
	private static final int SLOT_SIZE = 44;
	private static final Color TILE = new Color(0x3E3529);
	private static final Color TILE_EDGE = new Color(0x5A4D3B);

	/** The empty-slot icon of each slot, in {@link Slot} order. */
	private static final int[] PLACEHOLDERS = {Wornicons.HEAD, Wornicons.CAPE, Wornicons.NECK, Wornicons.AMMUNITION,
		Wornicons.WEAPON, Wornicons.TORSO, Wornicons.SHIELD, Wornicons.LEGS, Wornicons.HANDS, Wornicons.FEET, Wornicons.RING};

	private static final Slot[] LAYOUT = {
		null, Slot.HEAD, null,
		Slot.CAPE, Slot.NECK, Slot.AMMO,
		Slot.WEAPON, Slot.BODY, Slot.SHIELD,
		null, Slot.LEGS, null,
		Slot.HANDS, Slot.FEET, Slot.RING,
	};

	/** The outfit's items, those of marked outlined. */
	GearGrid(Outfit outfit, Collection<Gear> marked, ItemManager items, SpriteCache sprites)
	{
		super(new GridLayout(5, 3, 6, 4));
		setOpaque(false);
		for (Slot slot : LAYOUT)
		{
			if (slot == null)
			{
				JPanel empty = new JPanel();
				empty.setOpaque(false);
				add(empty);
				continue;
			}
			// Blowpipe darts are loaded, not worn: shown in the ammunition slot as the game does.
			Gear item = slot == Slot.AMMO && outfit.get(slot) == null ? outfit.getLoadedAmmo() : outfit.get(slot);
			add(new Tile(slot, item, item != null && marked.contains(item), items, sprites));
		}
		setMaximumSize(getPreferredSize());
	}

	private static final class Tile extends JComponent
	{
		private final Slot slot;
		private final SpriteCache sprites;
		private final AsyncBufferedImage icon;
		private final boolean marked;

		Tile(Slot slot, Gear item, boolean marked, ItemManager items, SpriteCache sprites)
		{
			this.slot = slot;
			this.sprites = sprites;
			this.marked = marked;
			setName((marked ? "switched" : "slot") + slot.name());
			setPreferredSize(new Dimension(SLOT_SIZE, SLOT_SIZE));
			icon = item == null ? null : items.getImage(item.getId());
			if (icon != null)
			{
				icon.onLoaded(this::repaint);
			}
			setToolTipText(item == null ? slot.getDisplayName() + " (empty)"
				: Game.titleCase(item.getName()) + (marked ? " (switched in)" : ""));
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			int w = getWidth();
			int h = getHeight();
			BufferedImage tile = sprites.get(SpriteID.Miscgraphics.EQUIPMENT_SLOT_TILE, this::repaint);
			if (tile != null)
			{
				g2.drawImage(tile, 0, 0, w, h, null);
			}
			else
			{
				g2.setColor(TILE);
				g2.fillRoundRect(0, 0, w - 1, h - 1, 8, 8);
				g2.setColor(TILE_EDGE);
				g2.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);
			}
			BufferedImage shown = icon != null ? icon : sprites.get(PLACEHOLDERS[slot.ordinal()], this::repaint);
			if (shown != null)
			{
				g2.drawImage(shown, (w - shown.getWidth()) / 2, (h - shown.getHeight()) / 2, null);
			}
			if (marked)
			{
				g2.setColor(Theme.color("accent"));
				g2.setStroke(new BasicStroke(2));
				g2.drawRoundRect(1, 1, w - 3, h - 3, 6, 6);
			}
			g2.dispose();
		}
	}
}

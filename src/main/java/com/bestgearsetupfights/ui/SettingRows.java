package com.bestgearsetupfights.ui;

import java.awt.Container;
import java.util.function.IntSupplier;
import lombok.RequiredArgsConstructor;

/**
 * What the mirrored cards ask of the settings they hold: how many are changed from their defaults. Best Gear Setup's
 * own SettingRows builds its config's controls; here the settings card counts its own.
 */
@RequiredArgsConstructor
final class SettingRows
{
	private final IntSupplier changed;

	int changed(Container section)
	{
		return changed.getAsInt();
	}

	/** Nothing is marked unseen here, so every state is the same one. */
	String state(Container section)
	{
		return "";
	}
}

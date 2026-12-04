package com.bestgearsetupfights;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

/** Launches a RuneLite client with this plugin loaded, for local development ({@code ./gradlew run}). */
public class FightsPluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(FightsPlugin.class);
		RuneLite.main(args);
	}
}

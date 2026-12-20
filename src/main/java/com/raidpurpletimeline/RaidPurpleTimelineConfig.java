package com.raidpurpletimeline;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup("raidpurpletimeline")
public interface RaidPurpleTimelineConfig extends Config
{
	@ConfigItem(
		keyName = "enableChestHover",
		name = "Entrance Hover Graph",
		description = "Show the raid purple timeline preview when hovering over a Raid Entrance",
		position = 1
	)
	default boolean enableChestHover()
	{
		return true;
	}

	@ConfigItem(
		keyName = "groupPhrase",
		name = "Group Join Phrase",
		description = "Enter a shared phrase to unlock Clan View & Rankings and sync raids + Clog with your group",
		position = 2
	)
	default String groupPhrase()
	{
		return "";
	}
}

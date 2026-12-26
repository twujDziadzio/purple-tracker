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
		description = "Optional: enter a shared phrase to sync raids, purple recipient RSNs, Clog & KC with your group via Cloudflare Workers (blank = 100% local)",
		position = 2
	)
	default String groupPhrase()
	{
		return "";
	}
}

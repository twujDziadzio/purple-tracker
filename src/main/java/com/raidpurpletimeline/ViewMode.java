package com.raidpurpletimeline;

public enum ViewMode
{
	PERSONAL("My Raids"),
	CLAN("Clan View"),
	RANKINGS("Rankings");

	private final String label;

	ViewMode(String label)
	{
		this.label = label;
	}

	public String getLabel()
	{
		return label;
	}
}

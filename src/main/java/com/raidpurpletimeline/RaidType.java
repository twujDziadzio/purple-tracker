package com.raidpurpletimeline;

public enum RaidType
{
	COX("CoX / CM", 0.11),
	TOB("Theatre of Blood", 0.11),
	TOA("Tombs of Amascut", 0.065),
	TFA("The Fractured Archive", 0.078);

	private final String displayName;
	private final double defaultBasePurpleRate;

	RaidType(String displayName, double defaultBasePurpleRate)
	{
		this.displayName = displayName;
		this.defaultBasePurpleRate = defaultBasePurpleRate;
	}

	public String getDisplayName()
	{
		return displayName;
	}

	public double getDefaultBasePurpleRate()
	{
		return defaultBasePurpleRate;
	}
}

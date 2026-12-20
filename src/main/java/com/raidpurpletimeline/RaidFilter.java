package com.raidpurpletimeline;

public enum RaidFilter
{
	TFA("TFA", "The Fractured Archive - Purple Timeline", RaidType.TFA),
	ALL("All Raids", "All Raids Combined - Purple Timeline", null),
	COX("CoX + CM", "Chambers of Xeric & CM - Purple Timeline", RaidType.COX),
	TOA("ToA", "Tombs of Amascut - Purple Timeline", RaidType.TOA),
	TOB("ToB", "Theatre of Blood - Purple Timeline", RaidType.TOB);

	private final String shortLabel;
	private final String headerTitle;
	private final RaidType matchingType;

	RaidFilter(String shortLabel, String headerTitle, RaidType matchingType)
	{
		this.shortLabel = shortLabel;
		this.headerTitle = headerTitle;
		this.matchingType = matchingType;
	}

	public String getShortLabel()
	{
		return shortLabel;
	}

	public String getHeaderTitle()
	{
		return headerTitle;
	}

	public RaidType getMatchingType()
	{
		return matchingType;
	}

	public boolean matches(RaidType type)
	{
		return matchingType == null || matchingType == type;
	}

	public static RaidFilter fromRaidType(RaidType type)
	{
		if (type == null)
		{
			return ALL;
		}
		switch (type)
		{
			case COX:
				return COX;
			case TOB:
				return TOB;
			case TOA:
				return TOA;
			case TFA:
				return TFA;
			default:
				return ALL;
		}
	}
}

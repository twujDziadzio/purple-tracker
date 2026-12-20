package com.raidpurpletimeline;

public enum DataSource
{
	EXACT_LIVE("Exact (Live)", true),
	EXACT_RDT("Exact (Raid Data Tracker)", true),
	DAMAGE_DERIVED("Damage-Derived (raiding-damage)", true),
	ESTIMATED_FIRST20("Estimated (First-20 Baseline)", false),
	ESTIMATED_DEFAULT("Estimated (Default OSRS)", false);

	private final String displayLabel;
	private final boolean exactOrMeasured;

	DataSource(String displayLabel, boolean exactOrMeasured)
	{
		this.displayLabel = displayLabel;
		this.exactOrMeasured = exactOrMeasured;
	}

	public String getDisplayLabel()
	{
		return displayLabel;
	}

	public boolean isExactOrMeasured()
	{
		return exactOrMeasured;
	}

	public boolean isEstimated()
	{
		return !exactOrMeasured;
	}
}

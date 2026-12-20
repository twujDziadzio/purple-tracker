package com.raidpurpletimeline;

public enum DropOwnerFilter
{
	ALL("All"),
	MINE("Mine"),
	SEEN("Only Seen");

	private final String label;

	DropOwnerFilter(String label)
	{
		this.label = label;
	}

	public String getLabel()
	{
		return label;
	}

	public boolean matches(boolean isMine)
	{
		if (this == MINE)
		{
			return isMine;
		}
		if (this == SEEN)
		{
			return !isMine;
		}
		return true;
	}

	@Override
	public String toString()
	{
		return label;
	}
}

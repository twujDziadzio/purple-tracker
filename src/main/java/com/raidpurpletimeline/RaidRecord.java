package com.raidpurpletimeline;

public class RaidRecord
{
	private RaidType raidType;
	private int gameKc;
	private long timestampMs;
	private int teamSize;
	private int teamPoints;
	private int personalPoints;
	private int raidLevel;
	private double teamPurpleProb;
	private double personalPurpleProb;
	private boolean purpleDropped;
	private int itemId;
	private String iconKey;
	private String itemName;
	private String recipient;
	private boolean mine;
	private DataSource dataSource = DataSource.EXACT_LIVE;
	/** Raid duration in seconds (0 = unknown / not captured). */
	private int durationSec;
	/** Best-effort list of party member names captured at completion (null = unknown). */
	private java.util.List<String> players;

	public int getDurationSec()
	{
		return durationSec;
	}

	public void setDurationSec(int durationSec)
	{
		this.durationSec = Math.max(0, durationSec);
	}

	public java.util.List<String> getPlayers()
	{
		return players == null ? java.util.Collections.emptyList() : players;
	}

	public void setPlayers(java.util.List<String> players)
	{
		this.players = (players == null || players.isEmpty()) ? null : new java.util.ArrayList<>(players);
	}

	public RaidRecord()
	{
	}

	public RaidRecord(
		RaidType raidType,
		int gameKc,
		long timestampMs,
		int teamSize,
		boolean purpleDropped,
		int itemId,
		String iconKey,
		String itemName,
		String recipient,
		boolean mine)
	{
		this(raidType, gameKc, timestampMs, teamSize, 0, 0, 0, 0.0, 0.0, purpleDropped, itemId, iconKey, itemName, recipient, mine);
	}

	public RaidRecord(
		RaidType raidType,
		int gameKc,
		long timestampMs,
		int teamSize,
		int teamPoints,
		int personalPoints,
		int raidLevel,
		double teamPurpleProb,
		double personalPurpleProb,
		boolean purpleDropped,
		int itemId,
		String iconKey,
		String itemName,
		String recipient,
		boolean mine)
	{
		this.raidType = raidType;
		this.gameKc = gameKc;
		this.timestampMs = timestampMs;
		this.teamSize = Math.max(1, teamSize);
		this.teamPoints = Math.max(0, teamPoints);
		this.personalPoints = Math.max(-1, personalPoints);
		this.raidLevel = Math.max(0, raidLevel);
		this.teamPurpleProb = teamPurpleProb;
		this.personalPurpleProb = personalPurpleProb;
		this.purpleDropped = purpleDropped;
		this.itemId = itemId;
		this.iconKey = iconKey == null ? "" : iconKey;
		this.itemName = itemName == null ? "" : itemName;
		this.recipient = recipient == null ? "" : recipient;
		this.mine = mine;
	}

	public double getEffectiveTeamProb()
	{
		if (teamPurpleProb > 0.0)
		{
			return Math.min(1.0, teamPurpleProb);
		}
		return PurpleProbabilityCalculator.computeFallback(raidType, getTeamSize(), teamPoints, personalPoints, raidLevel).teamProb;
	}

	public double getEffectivePersonalProb()
	{
		if (personalPurpleProb > 0.0)
		{
			return Math.min(1.0, personalPurpleProb);
		}
		return PurpleProbabilityCalculator.computeFallback(raidType, getTeamSize(), teamPoints, personalPoints, raidLevel).personalProb;
	}

	public RaidType getRaidType()
	{
		return raidType;
	}

	public void setRaidType(RaidType raidType)
	{
		this.raidType = raidType;
	}

	public int getGameKc()
	{
		return gameKc;
	}

	public void setGameKc(int gameKc)
	{
		this.gameKc = gameKc;
	}

	public long getTimestampMs()
	{
		return timestampMs;
	}

	public void setTimestampMs(long timestampMs)
	{
		this.timestampMs = timestampMs;
	}

	public int getTeamSize()
	{
		return Math.max(1, teamSize);
	}

	public void setTeamSize(int teamSize)
	{
		this.teamSize = Math.max(1, teamSize);
	}

	public int getTeamPoints()
	{
		return teamPoints;
	}

	public void setTeamPoints(int teamPoints)
	{
		this.teamPoints = Math.max(0, teamPoints);
	}

	public int getPersonalPoints()
	{
		return personalPoints;
	}

	public void setPersonalPoints(int personalPoints)
	{
		this.personalPoints = Math.max(-1, personalPoints);
	}

	public int getRaidLevel()
	{
		return raidLevel;
	}

	public void setRaidLevel(int raidLevel)
	{
		this.raidLevel = Math.max(0, raidLevel);
	}

	public double getTeamPurpleProb()
	{
		return teamPurpleProb;
	}

	public void setTeamPurpleProb(double teamPurpleProb)
	{
		this.teamPurpleProb = teamPurpleProb;
	}

	public double getPersonalPurpleProb()
	{
		return personalPurpleProb;
	}

	public void setPersonalPurpleProb(double personalPurpleProb)
	{
		this.personalPurpleProb = personalPurpleProb;
	}

	public boolean isPurpleDropped()
	{
		return purpleDropped;
	}

	public void setPurpleDropped(boolean purpleDropped)
	{
		this.purpleDropped = purpleDropped;
	}

	public int getItemId()
	{
		return itemId;
	}

	public void setItemId(int itemId)
	{
		this.itemId = itemId;
	}

	public String getIconKey()
	{
		return iconKey;
	}

	public void setIconKey(String iconKey)
	{
		this.iconKey = iconKey;
	}

	public String getItemName()
	{
		return itemName;
	}

	public void setItemName(String itemName)
	{
		this.itemName = itemName;
	}

	public String getRecipient()
	{
		return recipient;
	}

	public void setRecipient(String recipient)
	{
		this.recipient = recipient;
	}

	public boolean isMine()
	{
		return mine;
	}

	public void setMine(boolean mine)
	{
		this.mine = mine;
	}

	public DataSource getDataSource()
	{
		return dataSource != null ? dataSource : DataSource.EXACT_LIVE;
	}

	public void setDataSource(DataSource dataSource)
	{
		this.dataSource = dataSource != null ? dataSource : DataSource.EXACT_LIVE;
	}
}

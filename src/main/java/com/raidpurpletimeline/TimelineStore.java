package com.raidpurpletimeline;

import com.google.gson.Gson;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class TimelineStore
{
	private final Gson gson;
	private final File storageFile;
	private final List<RaidRecord> records = new CopyOnWriteArrayList<>();
	private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();

	// Spoiler protection: holds completed raid until reward chest is opened or chat broadcast fires
	private volatile RaidRecord stagedPendingRaid;
	private volatile java.util.function.Consumer<RaidRecord> commitListener;

	public void setCommitListener(java.util.function.Consumer<RaidRecord> listener)
	{
		this.commitListener = listener;
	}

	public TimelineStore(File storageFile, boolean seedFromEmbeddedIfEmpty, Gson gson)
	{
		this.gson = java.util.Objects.requireNonNull(gson, "Gson must be injected").newBuilder().setPrettyPrinting().create();
		this.storageFile = storageFile;
		load(seedFromEmbeddedIfEmpty);
	}

	public void addChangeListener(Runnable listener)
	{
		if (listener != null)
		{
			changeListeners.add(listener);
		}
	}

	private void notifyListeners()
	{
		for (Runnable r : changeListeners)
		{
			try
			{
				r.run();
			}
			catch (Exception ignored)
			{
			}
		}
	}

	private synchronized void load(boolean seedIfEmpty)
	{
		records.clear();
		Type listType = new TypeToken<List<RaidRecord>>()
		{
		}.getType();

		if (storageFile != null && storageFile.exists() && storageFile.length() > 4)
		{
			try (FileReader reader = new FileReader(storageFile, StandardCharsets.UTF_8))
			{
				List<RaidRecord> loaded = gson.fromJson(reader, listType);
				if (loaded != null)
				{
					for (RaidRecord rr : loaded)
					{
						if (rr != null)
						{
							records.add(rr);
						}
					}
				}
			}
			catch (Exception ignored)
			{
			}
		}

		sortRecords();
	}

	private void sortRecords()
	{
		List<RaidRecord> copy = new ArrayList<>(records);
		copy.sort(Comparator.comparingLong(RaidRecord::getTimestampMs)
			.thenComparingInt(RaidRecord::getGameKc));
		records.clear();
		records.addAll(copy);
	}

	public synchronized void save()
	{
		if (storageFile == null)
		{
			return;
		}
		try
		{
			File parent = storageFile.getParentFile();
			if (parent != null && !parent.exists())
			{
				parent.mkdirs();
			}
			try (FileWriter writer = new FileWriter(storageFile, StandardCharsets.UTF_8))
			{
				gson.toJson(new ArrayList<>(records), writer);
			}
		}
		catch (Exception ignored)
		{
		}
	}

	public synchronized List<RaidRecord> getAllRecords()
	{
		return Collections.unmodifiableList(new ArrayList<>(records));
	}

	public synchronized List<RaidRecord> getFilteredRecords(RaidFilter filter)
	{
		List<RaidRecord> out = new ArrayList<>();
		for (RaidRecord r : records)
		{
			if (filter == null || filter.matches(r.getRaidType()))
			{
				out.add(r);
			}
		}
		return out;
	}

	/**
	 * Rolling average of the last {@code limit} raids of the given type that have valid probabilities.
	 * Used as a fallback whenever live points cannot be read for a completed raid.
	 */
	public PurpleProbabilityCalculator.ChanceResult getRecentAverageChance(RaidType type, int limit)
	{
		if (type == null || limit <= 0)
		{
			return null;
		}
		double sumTeam = 0.0;
		double sumPersonal = 0.0;
		int count = 0;
		List<RaidRecord> snap = getAllRecords();
		for (int i = snap.size() - 1; i >= 0 && count < limit; i--)
		{
			RaidRecord r = snap.get(i);
			if (r.getRaidType() == type && r.getEffectivePersonalProb() > 0.0)
			{
				sumTeam += r.getEffectiveTeamProb();
				sumPersonal += r.getEffectivePersonalProb();
				count++;
			}
		}
		if (count == 0)
		{
			return null;
		}
		return new PurpleProbabilityCalculator.ChanceResult(sumTeam / count, sumPersonal / count);
	}

	public synchronized void stageRaidCompletion(RaidType type, int gameKc, long timestampMs, int teamSize)
	{
		PurpleProbabilityCalculator.ChanceResult cr = PurpleProbabilityCalculator.computeFallback(type, teamSize, 0, 0, 0);
		stageRaidCompletion(type, gameKc, timestampMs, teamSize, 0, 0, 0, cr.teamProb, cr.personalProb);
	}

	public synchronized void stageRaidCompletion(
		RaidType type,
		int gameKc,
		long timestampMs,
		int teamSize,
		int teamPoints,
		int personalPoints,
		int raidLevel,
		double teamProb,
		double personalProb)
	{
		stagedPendingRaid = new RaidRecord(
			type,
			gameKc,
			timestampMs,
			teamSize,
			teamPoints,
			personalPoints,
			raidLevel,
			teamProb,
			personalProb,
			false,
			-1,
			"",
			"",
			"",
			false
		);
	}

	public RaidRecord getStagedPendingRaid()
	{
		return stagedPendingRaid;
	}

	public synchronized void commitStagedRaidOnChestOpen()
	{
		if (stagedPendingRaid != null)
		{
			RaidRecord committed = stagedPendingRaid;
			records.add(committed);
			stagedPendingRaid = null;
			sortRecords();
			save();
			notifyListeners();
			java.util.function.Consumer<RaidRecord> listener = commitListener;
			if (listener != null)
			{
				try
				{
					listener.accept(committed);
				}
				catch (Exception ignored)
				{
				}
			}
		}
	}

	public synchronized void updateLatestRaidProbabilities(
		RaidType type,
		int teamPoints,
		int personalPoints,
		int raidLevel,
		double teamProb,
		double personalProb,
		long nowMs)
	{
		updateLatestRaidProbabilities(type, teamPoints, personalPoints, raidLevel, 0, teamProb, personalProb, nowMs);
	}

	public synchronized void updateLatestRaidProbabilities(
		RaidType type,
		int teamPoints,
		int personalPoints,
		int raidLevel,
		int teamSize,
		double teamProb,
		double personalProb,
		long nowMs)
	{
		if (stagedPendingRaid != null && stagedPendingRaid.getRaidType() == type)
		{
			stagedPendingRaid.setTeamPoints(teamPoints);
			stagedPendingRaid.setPersonalPoints(personalPoints);
			if (teamSize > 0)
			{
				stagedPendingRaid.setTeamSize(teamSize);
			}
			if (raidLevel > 0)
			{
				stagedPendingRaid.setRaidLevel(raidLevel);
			}
			stagedPendingRaid.setTeamPurpleProb(teamProb);
			stagedPendingRaid.setPersonalPurpleProb(personalProb);
			return;
		}
		if (!records.isEmpty())
		{
			// Allow late companion PluginMessage (e.g. ToA entering Vault right after chest open) to update latest raid within 180s
			RaidRecord last = records.get(records.size() - 1);
			if (last.getRaidType() == type && Math.abs(nowMs - last.getTimestampMs()) <= 180_000L)
			{
				last.setTeamPoints(teamPoints);
				last.setPersonalPoints(personalPoints);
				if (teamSize > 0)
				{
					last.setTeamSize(teamSize);
				}
				if (raidLevel > 0)
				{
					last.setRaidLevel(raidLevel);
				}
				last.setTeamPurpleProb(teamProb);
				last.setPersonalPurpleProb(personalProb);
				last.setDataSource(DataSource.EXACT_LIVE);
				save();
				notifyListeners();
				if (commitListener != null)
				{
					try
					{
						commitListener.accept(last);
					}
					catch (Exception ignored)
					{
					}
				}
			}
		}
	}

	public synchronized void recordPurpleDrop(
		RaidType type,
		int gameKc,
		long timestampMs,
		int teamSize,
		int teamPoints,
		int personalPoints,
		int raidLevel,
		double teamProb,
		double personalProb,
		int itemId,
		String iconKey,
		String itemName,
		String recipient,
		boolean mine)
	{
		RaidRecord committedRec;
		if (stagedPendingRaid != null && stagedPendingRaid.getRaidType() == type)
		{
			stagedPendingRaid.setPurpleDropped(true);
			stagedPendingRaid.setItemId(itemId);
			stagedPendingRaid.setIconKey(iconKey);
			stagedPendingRaid.setItemName(itemName);
			stagedPendingRaid.setRecipient(recipient);
			stagedPendingRaid.setMine(mine);
			if (teamSize > 1)
			{
				stagedPendingRaid.setTeamSize(teamSize);
			}
			if (teamPoints > 0 || personalPoints > 0)
			{
				stagedPendingRaid.setTeamPoints(teamPoints);
				stagedPendingRaid.setPersonalPoints(personalPoints);
			}
			if (teamProb > 0.0 && (stagedPendingRaid.getTeamPurpleProb() <= 0.0 || teamPoints > 0 || personalPoints > 0))
			{
				stagedPendingRaid.setTeamPurpleProb(teamProb);
				stagedPendingRaid.setPersonalPurpleProb(personalProb);
			}
			records.add(stagedPendingRaid);
			committedRec = stagedPendingRaid;
			stagedPendingRaid = null;
		}
		else if (!records.isEmpty())
		{
			RaidRecord last = records.get(records.size() - 1);
			String lastWho = last.getRecipient() == null ? "" : last.getRecipient().replace('\u00A0', ' ').replace('_', ' ').trim().toLowerCase(java.util.Locale.ROOT);
			String newWho = recipient == null ? "" : recipient.replace('\u00A0', ' ').replace('_', ' ').trim().toLowerCase(java.util.Locale.ROOT);
			if (last.getRaidType() == type && last.isPurpleDropped()
				&& last.getGameKc() == gameKc && last.getItemId() == itemId
				&& lastWho.equals(newWho)
				&& Math.abs(timestampMs - last.getTimestampMs()) <= 180_000L)
			{
				// Duplicate broadcast/event for the exact same purple & recipient -> ignore
				return;
			}
			if (last.getRaidType() == type && !last.isPurpleDropped() && Math.abs(timestampMs - last.getTimestampMs()) <= 180_000L)
			{
				last.setPurpleDropped(true);
				last.setItemId(itemId);
				last.setIconKey(iconKey);
				last.setItemName(itemName);
				last.setRecipient(recipient);
				last.setMine(mine);
				if ((teamPoints > 0 || personalPoints > 0) && last.getTeamPoints() == 0 && last.getPersonalPoints() == 0)
				{
					last.setTeamPoints(teamPoints);
					last.setPersonalPoints(personalPoints);
				}
				if (teamProb > 0.0 && last.getTeamPurpleProb() <= 0.0)
				{
					last.setTeamPurpleProb(teamProb);
					last.setPersonalPurpleProb(personalProb);
				}
				committedRec = last;
			}
			else
			{
				committedRec = new RaidRecord(
					type, gameKc, timestampMs, teamSize,
					teamPoints, personalPoints, raidLevel, teamProb, personalProb,
					true, itemId, iconKey, itemName, recipient, mine
				);
				records.add(committedRec);
			}
		}
		else
		{
			committedRec = new RaidRecord(
				type, gameKc, timestampMs, teamSize,
				teamPoints, personalPoints, raidLevel, teamProb, personalProb,
				true, itemId, iconKey, itemName, recipient, mine
			);
			records.add(committedRec);
		}
		sortRecords();
		save();
		notifyListeners();
		if (commitListener != null && committedRec != null)
		{
			try
			{
				commitListener.accept(committedRec);
			}
			catch (Exception ignored)
			{
			}
		}
	}

	public synchronized void addRecordDirect(RaidRecord record)
	{
		if (record == null)
		{
			return;
		}
		records.add(record);
		sortRecords();
		save();
		notifyListeners();
	}
}

package com.raidpurpletimeline;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.client.util.Text;

/**
 * Minimal end-of-raid contribution & drop collector:
 *  - CoX: final server chat line ("Total points: ..., Personal points: ... (%)").
 *  - ToA: companion plugin "tombs-of-amascut" PluginMessage("raidCompletedPoints").
 *  - TFA: companion plugin "the-fractured-archive" PluginMessage("raidCompletedPoints").
 *  - ToB: only raid tracked live (orbs + deaths) because OSRS outputs no points/% in chat or PluginMessage.
 */
public class RaidCollectorManager
{
	private static final Pattern COMPLETED_KC_PATTERN = Pattern.compile(
		"Your completed (Chambers of Xeric(?::? Challenge Mode)?|Theatre of Blood(?::? Hard Mode)?|Tombs of Amascut(?::? (?:Entry|Expert) Mode)?|(?:The )?Fractured Archive) (?:completion )?count is:? ([\\d,]+)",
		Pattern.CASE_INSENSITIVE
	);

	private static final Pattern TEAM_SIZE_PATTERN = Pattern.compile(
		"Team size:? (\\d+|Solo)",
		Pattern.CASE_INSENSITIVE
	);

	// "Duration: 28:41.20", "total completion time: 20:05.40", "... time: 1:02:03"
	private static final Pattern DURATION_PATTERN = Pattern.compile(
		"(?:Duration|completion time):?\\s*(?:(\\d+):)?(\\d+):(\\d{2})(?:\\.\\d+)?",
		Pattern.CASE_INSENSITIVE
	);

	private int pendingDurationSec = 0;
	private long pendingDurationAtMs = 0L;
	private java.util.List<String> partySnapshot = java.util.Collections.emptyList();

	/** Best-effort snapshot of nearby party member names, taken by the plugin when the completion message arrives. */
	public void setPartySnapshot(java.util.List<String> names)
	{
		this.partySnapshot = names == null ? java.util.Collections.emptyList() : new java.util.ArrayList<>(names);
	}

	private static final Pattern COX_POINTS_CHAT_PATTERN = Pattern.compile(
		"Total points:? ([\\d,]+),\\s*Personal points:? ([\\d,]+)(?:\\s*\\((\\d+(?:\\.\\d+)?)%\\))?",
		Pattern.CASE_INSENSITIVE
	);

	private static final Pattern FOUND_SPECIAL_PATTERN = Pattern.compile(
		"^(.+?) found something special: (.+)$",
		Pattern.CASE_INSENSITIVE
	);

	private static final Pattern COX_DROP_LINE_PATTERN = Pattern.compile(
		"^((?:\\[[^\\]]+\\]\\s*)?[\\p{L}0-9 _-]{1,16})\\s+-\\s+(.+)$"
	);

	private static final Pattern TOB_DEATH_PATTERN = Pattern.compile(
		"^(?:\\[[^\\]]+\\]\\s*)?([\\p{L}0-9 _-]{1,16}) has died\\.?$",
		Pattern.CASE_INSENSITIVE
	);

	private static final Pattern CLAN_SPECIAL_LOOT_PATTERN = Pattern.compile(
		"([A-Za-z0-9 _-]{1,16}) received special loot from a raid: (.+)$",
		Pattern.CASE_INSENSITIVE
	);

	private static final Pattern CLOG_CHAT_NEW_ITEM_PATTERN = Pattern.compile(
		"New item added to your collection log:\\s*(.+)$",
		Pattern.CASE_INSENSITIVE
	);

	private final TimelineStore store;
	private CollectionLogStore clogStore;
	private boolean spoilerProtection = true;
	private RaidType lastActiveRaid = RaidType.TFA;
	private boolean inActiveRaid = false;
	private int currentPartySize = 1;
	private int peakPartySize = 1;
	private int lastObservedKc = -1;
	private boolean awaitingCoxSpecialLootLine = false;
	private long awaitingCoxSpecialLootAtMs = 0L;
	private final Map<String, Long> recentDedupeKeys = new java.util.concurrent.ConcurrentHashMap<>();

	// Last completed raid context (used if a 2nd+ purple arrives after KC reset)
	private RaidType lastCompletedRaidType = null;
	private int lastCompletedParty = 1;
	private int lastCompletedTeamPts = 0;
	private int lastCompletedPersonalPts = 0;
	private int lastCompletedRaidLvl = 0;
	private double lastCompletedTeamProb = 0.0;
	private double lastCompletedPersonalProb = 0.0;
	private long lastCompletedAtMs = 0L;

	// Live per-raid point state (authoritative from game varps/varbits & companion PluginMessage)
	private int liveCoxTotalPoints = 0;
	private int liveCoxPersonalPoints = 0;

	private int liveToaRaidLevel = -1;
	private int liveToaPersonalPoints = 0;
	private int liveToaTotalPoints = 0;
	private long lastToaCompanionMsgMs = 0L;

	private int liveTfaTotalPoints = 0;
	private int liveTfaPersonalPoints = 0;
	private long lastTfaCompanionMsgMs = 0L;

	// ToB only (no public chat/varp points breakdown in OSRS)
	private int liveTobPersonalDeaths = 0;
	private int liveTobTeamDeaths = 0;

	public RaidCollectorManager(TimelineStore store)
	{
		this(store, null);
	}

	public RaidCollectorManager(TimelineStore store, CollectionLogStore clogStore)
	{
		this.store = store;
		this.clogStore = clogStore;
	}

	public void setCollectionLogStore(CollectionLogStore clogStore)
	{
		this.clogStore = clogStore;
	}

	public void setSpoilerProtection(boolean spoilerProtection)
	{
		this.spoilerProtection = spoilerProtection;
	}

	public void setCurrentPartySize(int partySize)
	{
		int clamped = Math.max(1, Math.min(8, partySize));
		this.currentPartySize = clamped;
		if (clamped > this.peakPartySize)
		{
			this.peakPartySize = clamped;
		}
	}

	/** Authoritative setter used when an explicit game line/varbit reports the exact party size (can lower peak). */
	public void setAuthoritativePartySize(int partySize)
	{
		int clamped = Math.max(1, Math.min(8, partySize));
		this.currentPartySize = clamped;
		this.peakPartySize = clamped;
	}

	public int getCurrentPartySize()
	{
		return Math.max(currentPartySize, peakPartySize);
	}

	public RaidType getLastActiveRaid()
	{
		return lastActiveRaid;
	}

	public void setLastActiveRaid(RaidType lastActiveRaid)
	{
		if (lastActiveRaid != null)
		{
			this.lastActiveRaid = lastActiveRaid;
		}
	}

	public boolean isInActiveRaid()
	{
		return inActiveRaid;
	}

	/**
	 * Called when the player leaves Theatre of Blood (the only raid needing live state).
	 */
	public void onTobExit()
	{
		if (inActiveRaid && lastActiveRaid == RaidType.TOB)
		{
			inActiveRaid = false;
			liveTobPersonalDeaths = 0;
			liveTobTeamDeaths = 0;
			currentPartySize = 1;
			peakPartySize = 1;
			awaitingCoxSpecialLootLine = false;
		}
	}

	public void setToaRaidLevel(int raidLevel)
	{
		if (raidLevel >= 0)
		{
			this.liveToaRaidLevel = raidLevel;
		}
	}

	public void updateLiveTobState(int partySize)
	{
		this.inActiveRaid = true;
		this.lastActiveRaid = RaidType.TOB;
		if (partySize >= 1 && partySize <= 5)
		{
			setCurrentPartySize(partySize);
		}
	}

	/**
	 * Official RuneLite EventBus bridge for companion plugins ("tombs-of-amascut" & "the-fractured-archive").
	 * Both plugins already apply death penalties inside totalPoints & personalPoints!
	 */
	public void onCompanionPluginMessage(String namespace, String name, Map<String, Object> data, long nowMs)
	{
		if (namespace == null || name == null || data == null || !"raidCompletedPoints".equals(name))
		{
			return;
		}
		if (inActiveRaid && lastActiveRaid == RaidType.TOB)
		{
			return;
		}

		int totalPts = extractInt(data.get("totalPoints"), 0);
		int personalPts = extractInt(data.get("personalPoints"), -1);
		if (totalPts <= 0 && personalPts <= 0)
		{
			return;
		}

		int effParty = getCurrentPartySize();
		if ("the-fractured-archive".equals(namespace))
		{
			if (effParty <= 1 && lastCompletedRaidType == RaidType.TFA && Math.abs(nowMs - lastCompletedAtMs) <= 120_000L)
			{
				effParty = lastCompletedParty;
			}
			this.liveTfaTotalPoints = totalPts;
			this.liveTfaPersonalPoints = personalPts;
			this.lastTfaCompanionMsgMs = nowMs;
			this.lastActiveRaid = RaidType.TFA;

			PurpleProbabilityCalculator.ChanceResult cr = PurpleProbabilityCalculator.computeTfa(totalPts, personalPts, effParty);
			store.updateLatestRaidProbabilities(RaidType.TFA, totalPts, personalPts, 0, effParty, cr.teamProb, cr.personalProb, nowMs);
			if (lastCompletedRaidType == RaidType.TFA && Math.abs(nowMs - lastCompletedAtMs) <= 120_000L)
			{
				lastCompletedParty = effParty;
				lastCompletedTeamPts = totalPts;
				lastCompletedPersonalPts = personalPts;
				lastCompletedTeamProb = cr.teamProb;
				lastCompletedPersonalProb = cr.personalProb;
			}
		}
		else if ("tombs-of-amascut".equals(namespace))
		{
			if (effParty <= 1 && lastCompletedRaidType == RaidType.TOA && Math.abs(nowMs - lastCompletedAtMs) <= 120_000L)
			{
				effParty = lastCompletedParty;
			}
			this.liveToaTotalPoints = totalPts;
			this.liveToaPersonalPoints = personalPts;
			this.lastToaCompanionMsgMs = nowMs;
			this.lastActiveRaid = RaidType.TOA;

			PurpleProbabilityCalculator.ChanceResult cr = PurpleProbabilityCalculator.computeToa(totalPts, personalPts, liveToaRaidLevel, effParty);
			store.updateLatestRaidProbabilities(RaidType.TOA, totalPts, personalPts, liveToaRaidLevel, effParty, cr.teamProb, cr.personalProb, nowMs);
			if (lastCompletedRaidType == RaidType.TOA && Math.abs(nowMs - lastCompletedAtMs) <= 120_000L)
			{
				lastCompletedParty = effParty;
				lastCompletedTeamPts = totalPts;
				lastCompletedPersonalPts = personalPts;
				lastCompletedTeamProb = cr.teamProb;
				lastCompletedPersonalProb = cr.personalProb;
			}
		}
	}

	private static int extractInt(Object val, int def)
	{
		if (val instanceof Number)
		{
			return ((Number) val).intValue();
		}
		if (val != null)
		{
			try
			{
				return Integer.parseInt(val.toString().trim());
			}
			catch (NumberFormatException ignored)
			{
			}
		}
		return def;
	}

	public void onRewardChestOpened()
	{
		store.commitStagedRaidOnChestOpen();
	}

	public void onChatMessage(String rawMessage, String localPlayerName, long nowMs)
	{
		onChatMessage(rawMessage, localPlayerName, nowMs, true);
	}

	public void onChatMessage(String rawMessage, String localPlayerName, long nowMs, boolean isGameOrFcMessage)
	{
		if (rawMessage == null || rawMessage.isEmpty())
		{
			return;
		}
		String clean = Text.removeTags(rawMessage).replace('\u00A0', ' ').trim();
		if (clean.isEmpty())
		{
			return;
		}

		// 0. Collection Log new item notification (game/FC only)
		Matcher clogMatcher = CLOG_CHAT_NEW_ITEM_PATTERN.matcher(clean);
		if (isGameOrFcMessage && clogMatcher.find() && clogStore != null)
		{
			clogStore.markObtainedByName(clogMatcher.group(1).trim());
		}

		// 1. Explicit Team size in chat (game/FC only, authoritative)
		Matcher teamMatcher = TEAM_SIZE_PATTERN.matcher(clean);
		if (isGameOrFcMessage && teamMatcher.find())
		{
			String val = teamMatcher.group(1);
			if ("Solo".equalsIgnoreCase(val))
			{
				setAuthoritativePartySize(1);
			}
			else
			{
				try
				{
					setAuthoritativePartySize(Integer.parseInt(val));
				}
				catch (NumberFormatException ignored)
				{
				}
			}
		}

		// 1b. Raid duration (only from game/FC messages, ignoring spam/unrelated lines)
		Matcher durMatcher = DURATION_PATTERN.matcher(clean);
		if (isGameOrFcMessage && durMatcher.find())
		{
			try
			{
				int hh = durMatcher.group(1) == null ? 0 : Integer.parseInt(durMatcher.group(1));
				int mm = Integer.parseInt(durMatcher.group(2));
				int ss = Integer.parseInt(durMatcher.group(3));
				int total = hh * 3600 + mm * 60 + ss;
				if (total > 0)
				{
					pendingDurationSec = total;
					pendingDurationAtMs = nowMs;
					RaidRecord staged = store.getStagedPendingRaid();
					if (staged != null && staged.getDurationSec() == 0 && Math.abs(nowMs - staged.getTimestampMs()) < 120_000L)
					{
						staged.setDurationSec(total);
					}
				}
			}
			catch (NumberFormatException ignored)
			{
			}
		}

		// 2. CoX explicit server points line (game/FC only to prevent public/clan spoofing)
		Matcher coxPtsMatcher = COX_POINTS_CHAT_PATTERN.matcher(clean);
		if (isGameOrFcMessage && coxPtsMatcher.find())
		{
			try
			{
				liveCoxTotalPoints = Integer.parseInt(coxPtsMatcher.group(1).replace(",", ""));
				liveCoxPersonalPoints = Integer.parseInt(coxPtsMatcher.group(2).replace(",", ""));
				if (coxPtsMatcher.group(3) != null)
				{
					double pct = Double.parseDouble(coxPtsMatcher.group(3));
					if (pct > 5.0 && pct <= 100.0 && peakPartySize <= 1)
					{
						setCurrentPartySize((int) Math.round(100.0 / pct));
					}
				}
			}
			catch (NumberFormatException ignored)
			{
			}
		}

		// 3. ToB-only death tracking (GAMEMESSAGE/FC with anchored regex, IM strip, underscore norm, map dedupe)
		if (isGameOrFcMessage && inActiveRaid && lastActiveRaid == RaidType.TOB)
		{
			Matcher deathMatcher = TOB_DEATH_PATTERN.matcher(clean);
			if (deathMatcher.matches())
			{
				String rawVictim = stripIronmanPrefix(deathMatcher.group(1));
				String normVictim = normalizeRsn(rawVictim);
				String normMe = normalizeRsn(localPlayerName);
				String dedupeKey = "tobdeath|" + normVictim;
				if (!isDuplicateEvent(dedupeKey, nowMs, 2_000L))
				{
					if (!normMe.isEmpty() && normVictim.equals(normMe))
					{
						liveTobPersonalDeaths++;
					}
					liveTobTeamDeaths++;
				}
			}
		}

		// 4. Raid Completion KC message (game/FC only)
		Matcher kcMatcher = COMPLETED_KC_PATTERN.matcher(clean);
		if (isGameOrFcMessage && kcMatcher.find())
		{
			String raidLabel = kcMatcher.group(1).toLowerCase(Locale.ROOT);
			try
			{
				lastObservedKc = Integer.parseInt(kcMatcher.group(2).replace(",", ""));
			}
			catch (NumberFormatException ignored)
			{
				return;
			}
			int effParty = getCurrentPartySize();

			int teamPts = 0;
			int personalPts = 0;
			int raidLvl = 0;
			PurpleProbabilityCalculator.ChanceResult cr;

			if (raidLabel.contains("chambers"))
			{
				lastActiveRaid = RaidType.COX;
				teamPts = liveCoxTotalPoints;
				personalPts = liveCoxPersonalPoints;
				raidLvl = raidLabel.contains("challenge") ? 1 : 0;
				if (teamPts <= 0 && personalPts <= 0)
				{
					PurpleProbabilityCalculator.ChanceResult avg20 = store.getRecentAverageChance(RaidType.COX, 20);
					cr = avg20 != null ? avg20 : PurpleProbabilityCalculator.computeCox(0, 0, effParty);
				}
				else
				{
					cr = PurpleProbabilityCalculator.computeCox(teamPts, personalPts, effParty);
				}
			}
			else if (raidLabel.contains("theatre"))
			{
				lastActiveRaid = RaidType.TOB;
				boolean hm = raidLabel.contains("hard");
				raidLvl = hm ? 1 : 0;
				cr = PurpleProbabilityCalculator.computeTob(hm, effParty, liveTobPersonalDeaths, liveTobTeamDeaths);
			}
			else if (raidLabel.contains("tombs"))
			{
				lastActiveRaid = RaidType.TOA;
				raidLvl = liveToaRaidLevel >= 0 ? liveToaRaidLevel : (raidLabel.contains("expert") ? 300 : (raidLabel.contains("entry") ? 50 : 150));
				boolean freshCompanion = Math.abs(nowMs - lastToaCompanionMsgMs) <= 30_000L && (liveToaTotalPoints > 0 || liveToaPersonalPoints > 0);
				personalPts = freshCompanion ? liveToaPersonalPoints : 0;
				teamPts = freshCompanion ? (liveToaTotalPoints > 0 ? liveToaTotalPoints : (int) Math.min(Integer.MAX_VALUE, (long) Math.max(0, personalPts) * effParty)) : 0;
				if (teamPts <= 0 && personalPts <= 0)
				{
					PurpleProbabilityCalculator.ChanceResult avg20 = store.getRecentAverageChance(RaidType.TOA, 20);
					cr = avg20 != null ? avg20 : PurpleProbabilityCalculator.computeToa(0, 0, raidLvl, effParty);
				}
				else
				{
					cr = PurpleProbabilityCalculator.computeToa(teamPts, personalPts, raidLvl, effParty);
				}
			}
			else
			{
				lastActiveRaid = RaidType.TFA;
				boolean freshCompanion = Math.abs(nowMs - lastTfaCompanionMsgMs) <= 30_000L && (liveTfaTotalPoints > 0 || liveTfaPersonalPoints > 0);
				teamPts = freshCompanion ? liveTfaTotalPoints : 0;
				personalPts = freshCompanion ? liveTfaPersonalPoints : 0;
				if (teamPts <= 0 && personalPts <= 0)
				{
					PurpleProbabilityCalculator.ChanceResult avg20 = store.getRecentAverageChance(RaidType.TFA, 20);
					cr = avg20 != null ? avg20 : PurpleProbabilityCalculator.computeTfa(0, 0, effParty);
				}
				else
				{
					cr = PurpleProbabilityCalculator.computeTfa(teamPts, personalPts, effParty);
				}
			}

			// Snapshot completed raid context so 2nd+ purples in a multi-purple raid reuse real odds
			lastCompletedRaidType = lastActiveRaid;
			lastCompletedParty = effParty;
			lastCompletedTeamPts = teamPts;
			lastCompletedPersonalPts = personalPts;
			lastCompletedRaidLvl = raidLvl;
			lastCompletedTeamProb = cr.teamProb;
			lastCompletedPersonalProb = cr.personalProb;
			lastCompletedAtMs = nowMs;

			store.stageRaidCompletion(
				lastActiveRaid,
				lastObservedKc,
				nowMs,
				effParty,
				teamPts,
				personalPts,
				raidLvl,
				cr.teamProb,
				cr.personalProb
			);

			RaidRecord stagedNow = store.getStagedPendingRaid();
			if (stagedNow != null)
			{
				if (pendingDurationSec > 0 && Math.abs(nowMs - pendingDurationAtMs) < 120_000L)
				{
					stagedNow.setDurationSec(pendingDurationSec);
				}
				if (!partySnapshot.isEmpty())
				{
					stagedNow.setPlayers(partySnapshot);
				}
			}
			pendingDurationSec = 0;
			partySnapshot = java.util.Collections.emptyList();
			if (!spoilerProtection)
			{
				store.commitStagedRaidOnChestOpen();
			}

			// Preserve liveToaRaidLevel & awaitingCoxSpecialLootLine (only for CoX!) for late lines arriving after KC
			if (lastActiveRaid != RaidType.COX)
			{
				awaitingCoxSpecialLootLine = false;
			}
			resetTransientRaidCounters();
			return;
		}

		// 5. CoX "Special loot:" header (game/FC only; expires after 30s; CoX uniques only)
		if (isGameOrFcMessage && clean.equalsIgnoreCase("Special loot:"))
		{
			awaitingCoxSpecialLootLine = true;
			awaitingCoxSpecialLootAtMs = nowMs;
			return;
		}
		if (isGameOrFcMessage && awaitingCoxSpecialLootLine)
		{
			if (Math.abs(nowMs - awaitingCoxSpecialLootAtMs) > 30_000L)
			{
				awaitingCoxSpecialLootLine = false;
			}
			else
			{
				Matcher coxDrop = COX_DROP_LINE_PATTERN.matcher(clean);
				if (coxDrop.matches())
				{
					String itemRaw = coxDrop.group(2).trim();
					RaidUniqueRegistry.UniqueMeta um = RaidUniqueRegistry.lookup(itemRaw);
					if (um != null && um.raidType == RaidType.COX)
					{
						handleUniqueDetected(stripIronmanPrefix(coxDrop.group(1).trim()), itemRaw, localPlayerName, nowMs);
						return;
					}
				}
			}
		}

		// 6. "<Player> found something special: <Item>" (ToA, ToB, TFA — game/FC only)
		Matcher foundMatcher = FOUND_SPECIAL_PATTERN.matcher(clean);
		if (isGameOrFcMessage && foundMatcher.matches())
		{
			handleUniqueDetected(stripIronmanPrefix(foundMatcher.group(1).trim()), foundMatcher.group(2).trim(), localPlayerName, nowMs);
		}
		// NOTE: Intentionally ignore CLAN_SPECIAL_LOOT_PATTERN broadcasts so other clanmates' raids
		// elsewhere in OSRS never pollute the local player's personal timeline.
	}

	private boolean isDuplicateEvent(String key, long nowMs, long windowMs)
	{
		if (recentDedupeKeys.size() > 64)
		{
			recentDedupeKeys.entrySet().removeIf(e -> Math.abs(nowMs - e.getValue()) > 120_000L);
		}
		Long prev = recentDedupeKeys.get(key);
		if (prev != null && Math.abs(nowMs - prev) < windowMs)
		{
			return true;
		}
		recentDedupeKeys.put(key, nowMs);
		return false;
	}

	private void resetTransientRaidCounters()
	{
		liveCoxTotalPoints = 0;
		liveCoxPersonalPoints = 0;
		liveToaPersonalPoints = 0;
		liveToaTotalPoints = 0;
		liveTfaTotalPoints = 0;
		liveTfaPersonalPoints = 0;
		liveTobPersonalDeaths = 0;
		liveTobTeamDeaths = 0;
		currentPartySize = 1;
		peakPartySize = 1;
	}

	/** Full reset called on logout / GameState.LOGIN_SCREEN so no stale raid state bleeds across sessions. */
	public void resetAllTransientState()
	{
		resetTransientRaidCounters();
		inActiveRaid = false;
		awaitingCoxSpecialLootLine = false;
		awaitingCoxSpecialLootAtMs = 0L;
		lastObservedKc = -1;
		liveToaRaidLevel = -1;
		lastToaCompanionMsgMs = 0L;
		lastTfaCompanionMsgMs = 0L;
		lastCompletedAtMs = 0L;
		pendingDurationSec = 0;
		pendingDurationAtMs = 0L;
		partySnapshot = java.util.Collections.emptyList();
		lastCompletedRaidType = null;
		recentDedupeKeys.clear();
	}

	private static String stripIronmanPrefix(String name)
	{
		String s = name.trim();
		int bracket = s.lastIndexOf(']');
		if (bracket >= 0 && bracket + 1 < s.length())
		{
			s = s.substring(bracket + 1).trim();
		}
		return s;
	}

	private void handleUniqueDetected(String recipient, String itemRaw, String localPlayerName, long nowMs)
	{
		RaidUniqueRegistry.UniqueMeta meta = RaidUniqueRegistry.lookup(itemRaw);
		if (meta == null)
		{
			return;
		}

		String dedupeKey = "drop|" + normalizeRsn(recipient) + "|" + meta.itemId;
		if (isDuplicateEvent(dedupeKey, nowMs, 45_000L))
		{
			return;
		}

		boolean isMine = localPlayerName != null
			&& !localPlayerName.isEmpty()
			&& normalizeRsn(recipient).equals(normalizeRsn(localPlayerName));

		if (isMine && clogStore != null)
		{
			clogStore.incrementObtainedById(meta.itemId);
		}

		lastActiveRaid = meta.raidType;
		boolean useRecentCtx = lastCompletedRaidType == meta.raidType && Math.abs(nowMs - lastCompletedAtMs) <= 120_000L;
		int effParty = useRecentCtx ? lastCompletedParty : getCurrentPartySize();
		int teamPts = useRecentCtx ? lastCompletedTeamPts : 0;
		int personalPts = useRecentCtx ? lastCompletedPersonalPts : 0;
		int raidLvl = useRecentCtx ? lastCompletedRaidLvl : (meta.raidType == RaidType.TOA && liveToaRaidLevel >= 0 ? liveToaRaidLevel : 0);
		PurpleProbabilityCalculator.ChanceResult cr = useRecentCtx
			? new PurpleProbabilityCalculator.ChanceResult(lastCompletedTeamProb, lastCompletedPersonalProb)
			: PurpleProbabilityCalculator.computeFallback(meta.raidType, effParty, teamPts, personalPts, raidLvl);

		store.recordPurpleDrop(
			meta.raidType,
			lastObservedKc,
			nowMs,
			effParty,
			teamPts,
			personalPts,
			raidLvl,
			cr.teamProb,
			cr.personalProb,
			meta.itemId,
			meta.iconKey,
			meta.canonicalName,
			recipient,
			isMine
		);
	}

	private static String normalizeRsn(String rsn)
	{
		return rsn == null ? "" : rsn.replace('\u00A0', ' ').replace('_', ' ').trim().toLowerCase(Locale.ROOT);
	}
}

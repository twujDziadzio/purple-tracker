package com.raidpurpletimeline;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class TimelineChartRenderer
{
	private static final String[] MONTHS_EN = {
		"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
	};

	public static final class HitTarget
	{
		public final double x;
		public final double y;
		public final double radius;
		public final boolean isDrop;
		public final RaidRecord record;
		public final String tooltipText;

		public HitTarget(double x, double y, double radius, boolean isDrop, RaidRecord record, String tooltipText)
		{
			this.x = x;
			this.y = y;
			this.radius = radius;
			this.isDrop = isDrop;
			this.record = record;
			this.tooltipText = tooltipText;
		}
	}

	private static final class DayPoint
	{
		final double xDay;
		final int cumKc;
		final int addedCount;
		final String fullDateLabel;
		final boolean estimated;
		final RaidRecord rec;

		DayPoint(double xDay, int cumKc, int addedCount, String fullDateLabel, boolean estimated, RaidRecord rec)
		{
			this.xDay = xDay;
			this.cumKc = cumKc;
			this.addedCount = addedCount;
			this.fullDateLabel = fullDateLabel;
			this.estimated = estimated;
			this.rec = rec;
		}
	}

	private static final class DropPin
	{
		final RaidRecord rec;
		final double xDay;
		final int cumKc;
		final String fullDateLabel;
		double cx, cy, px, py;
		int sz;

		DropPin(RaidRecord rec, double xDay, int cumKc, String fullDateLabel)
		{
			this.rec = rec;
			this.xDay = xDay;
			this.cumKc = cumKc;
			this.fullDateLabel = fullDateLabel;
		}
	}

	private static final class PinCluster
	{
		final List<DropPin> pins = new ArrayList<>();
		double sumCx = 0.0;
		double sumCy = 0.0;
		double extraShiftY = 0.0;

		void add(DropPin dp)
		{
			pins.add(dp);
			sumCx += dp.cx;
			sumCy += dp.cy;
		}

		double avgCx()
		{
			return sumCx / pins.size();
		}

		double avgCy()
		{
			return sumCy / pins.size();
		}
	}

	private final IconSpriteLoader iconLoader;
	private CollectionLogStore clogStore;
	private volatile List<HitTarget> lastHitTargets = new ArrayList<>();
	private volatile boolean statsBoxMinimized = false;
	private volatile java.util.function.Function<RaidType, Integer> gameKcProvider;
	private volatile java.util.Map<RaidType, Integer> clanKcTotals = java.util.Collections.emptyMap();
	private volatile List<ClanSyncClient.ClanClogEntry> clanClogEntries = java.util.Collections.emptyList();
	private volatile java.util.Map<String, java.util.Map<RaidType, Integer>> clanKcByMember = java.util.Collections.emptyMap();

	public void setClanKcTotals(java.util.Map<RaidType, Integer> totals)
	{
		this.clanKcTotals = totals == null ? java.util.Collections.emptyMap() : totals;
	}

	public void setClanClogData(
		List<ClanSyncClient.ClanClogEntry> entries,
		java.util.Map<String, java.util.Map<RaidType, Integer>> kcByMember)
	{
		this.clanClogEntries = entries == null ? java.util.Collections.emptyList() : entries;
		this.clanKcByMember = kcByMember == null ? java.util.Collections.emptyMap() : kcByMember;
	}

	private int clanAllTimeKc(RaidFilter filter)
	{
		java.util.Map<RaidType, Integer> t = clanKcTotals;
		RaidType single = filter == null ? null : filter.getMatchingType();
		if (single != null)
		{
			return t.getOrDefault(single, 0);
		}
		int sum = 0;
		for (Integer v : t.values())
		{
			sum += v == null ? 0 : v;
		}
		return sum;
	}

	public void setGameKcProvider(java.util.function.Function<RaidType, Integer> provider)
	{
		this.gameKcProvider = provider;
	}

	/** All-time in-game KC for the filter (sum across raids for ALL), 0 if unknown. */
	private int allTimeGameKc(RaidFilter filter)
	{
		java.util.function.Function<RaidType, Integer> p = gameKcProvider;
		if (p == null)
		{
			return 0;
		}
		try
		{
			RaidType single = filter == null ? null : filter.getMatchingType();
			if (single != null)
			{
				Integer v = p.apply(single);
				return v == null ? 0 : Math.max(0, v);
			}
			int sum = 0;
			for (RaidType rt : RaidType.values())
			{
				Integer v = p.apply(rt);
				sum += v == null ? 0 : Math.max(0, v);
			}
			return sum;
		}
		catch (Exception e)
		{
			return 0;
		}
	}
	private volatile java.awt.Rectangle lastStatsToggleBounds = null;

	public boolean isStatsBoxMinimized()
	{
		return statsBoxMinimized;
	}

	public void setStatsBoxMinimized(boolean minimized)
	{
		this.statsBoxMinimized = minimized;
	}

	public boolean handleClick(int mx, int my)
	{
		java.awt.Rectangle r = lastStatsToggleBounds;
		if (r != null && r.contains(mx, my))
		{
			statsBoxMinimized = !statsBoxMinimized;
			return true;
		}
		return false;
	}

	public TimelineChartRenderer(IconSpriteLoader iconLoader)
	{
		this(iconLoader, null);
	}

	public TimelineChartRenderer(IconSpriteLoader iconLoader, CollectionLogStore clogStore)
	{
		this.iconLoader = iconLoader;
		this.clogStore = clogStore;
	}

	public void setCollectionLogStore(CollectionLogStore clogStore)
	{
		this.clogStore = clogStore;
	}

	public static final int PLOT_PAD_L = 48;
	public static final int PLOT_PAD_R = 40;
	public static final int PLOT_INSET_X = 22;
	public static final int DATA_X0 = PLOT_PAD_L + PLOT_INSET_X;

	public void clearHitTargets()
	{
		this.lastHitTargets = new ArrayList<>();
		this.lastStatsToggleBounds = null;
	}

	public List<HitTarget> getLastHitTargets()
	{
		return lastHitTargets;
	}

	public HitTarget findTargetAt(double mx, double my)
	{
		HitTarget best = null;
		double bestScore = 9999.0;
		for (HitTarget t : lastHitTargets)
		{
			double dist = Math.hypot(mx - t.x, my - t.y);
			double score = t.isDrop ? dist - 5.0 : dist;
			if (dist <= t.radius && score < bestScore)
			{
				best = t;
				bestScore = score;
			}
		}
		return best;
	}

	private static long epochMsToDayNum(long ms)
	{
		return Math.floorDiv(ms, 86_400_000L);
	}

	private static String dayNumToAxisLabel(long dayNum)
	{
		LocalDate ld = Instant.ofEpochMilli(dayNum * 86_400_000L).atZone(ZoneOffset.UTC).toLocalDate();
		int d = ld.getDayOfMonth();
		String m = MONTHS_EN[ld.getMonthValue() - 1];
		int yy = ld.getYear() % 100;
		return (d < 10 ? "0" + d : String.valueOf(d)) + " " + m + " '" + (yy < 10 ? "0" + yy : String.valueOf(yy));
	}

	private static String msToHourLabel(long ms)
	{
		java.time.LocalDateTime ldt = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDateTime();
		int d = ldt.getDayOfMonth();
		String m = MONTHS_EN[ldt.getMonthValue() - 1];
		int hh = ldt.getHour();
		int mm = ldt.getMinute();
		return (d < 10 ? "0" + d : String.valueOf(d)) + " " + m + " "
			+ (hh < 10 ? "0" + hh : String.valueOf(hh)) + ":"
			+ (mm < 10 ? "0" + mm : String.valueOf(mm));
	}

	private static String epochDayFloatToHourLabel(long startDay, double dayOffset)
	{
		long ms = (startDay * 86_400_000L) + Math.round(dayOffset * 86_400_000.0);
		java.time.LocalDateTime ldt = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDateTime();
		int d = ldt.getDayOfMonth();
		String m = MONTHS_EN[ldt.getMonthValue() - 1];
		int hh = ldt.getHour();
		int mm = ldt.getMinute();
		return (d < 10 ? "0" + d : String.valueOf(d)) + " " + m + " "
			+ (hh < 10 ? "0" + hh : String.valueOf(hh)) + ":"
			+ (mm < 10 ? "0" + mm : String.valueOf(mm));
	}

	private static String dayNumToFullLabel(long dayNum)
	{
		LocalDate ld = Instant.ofEpochMilli(dayNum * 86_400_000L).atZone(ZoneOffset.UTC).toLocalDate();
		int d = ld.getDayOfMonth();
		String m = MONTHS_EN[ld.getMonthValue() - 1];
		return (d < 10 ? "0" + d : String.valueOf(d)) + " " + m + " " + ld.getYear();
	}

	private static String formatOrdinal(int pct)
	{
		int p = Math.max(0, Math.min(100, pct));
		int mod100 = p % 100;
		if (mod100 >= 11 && mod100 <= 13)
		{
			return p + "th";
		}
		switch (p % 10)
		{
			case 1:
				return p + "st";
			case 2:
				return p + "nd";
			case 3:
				return p + "rd";
			default:
				return p + "th";
		}
	}

	private static String truncateToWidth(FontMetrics fm, String s, int maxW)
	{
		if (s == null || maxW <= 0)
		{
			return "";
		}
		if (fm.stringWidth(s) <= maxW)
		{
			return s;
		}
		String out = s;
		while (out.length() > 1 && fm.stringWidth(out + "..") > maxW)
		{
			out = out.substring(0, out.length() - 1);
		}
		if (fm.stringWidth(out + "..") <= maxW)
		{
			return out + "..";
		}
		return fm.stringWidth(out) <= maxW ? out : "";
	}

	private static int drawShadowText(Graphics2D g, String text, int x, int y, Color color, Font font, String align)
	{
		g.setFont(font);
		FontMetrics fm = g.getFontMetrics();
		int w = fm.stringWidth(text);
		int drawX = x;
		if ("right".equals(align))
		{
			drawX = x - w;
		}
		else if ("center".equals(align))
		{
			drawX = x - w / 2;
		}
		g.setColor(Color.BLACK);
		g.drawString(text, drawX + 1, y + 1);
		g.setColor(color);
		g.drawString(text, drawX, y);
		return w;
	}

	/**
	 * Backwards-compatible overlay entry point (default zoom 1.0x, no scroll).
	 */
	public void render(
		Graphics2D g2,
		int ox,
		int oy,
		int width,
		int height,
		List<RaidRecord> records,
		RaidFilter raidFilter,
		DropOwnerFilter ownerFilter,
		String playerName,
		HitTarget hoveredTarget)
	{
		render(g2, ox, oy, width, height, records, raidFilter, ViewMode.PERSONAL, playerName, hoveredTarget, 1.0, 0.0, 0);
	}

	public void render(
		Graphics2D g2,
		int ox,
		int oy,
		int width,
		int height,
		List<RaidRecord> records,
		RaidFilter raidFilter,
		ViewMode viewMode,
		String playerName,
		HitTarget hoveredTarget,
		double zoomLevel,
		double scrollOffset01,
		int baselineKnownGameKc)
	{
		boolean isClan = (viewMode == ViewMode.CLAN);
		double zoom = Math.max(1.0, Math.min(16.0, zoomLevel));
		double scroll01 = Math.max(0.0, Math.min(1.0, scrollOffset01));

		Graphics2D g = (Graphics2D) g2.create();
		g.translate(ox, oy);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(
			RenderingHints.KEY_TEXT_ANTIALIASING,
			OsrsFontHelper.isNativeOsrsFont()
				? RenderingHints.VALUE_TEXT_ANTIALIAS_OFF
				: RenderingHints.VALUE_TEXT_ANTIALIAS_ON
		);

		List<HitTarget> targets = new ArrayList<>();

		// Classic OSRS Stone-Brown Bevelled Frame (top/left highlight, bottom/right shadow)
		g.setColor(new Color(0x3a, 0x32, 0x26, 252));
		g.fillRect(0, 0, width, height);
		g.setColor(new Color(0x6e, 0x5f, 0x49));
		g.drawLine(0, 0, width - 1, 0);
		g.drawLine(0, 0, 0, height - 1);
		g.setColor(new Color(0x18, 0x14, 0x0f));
		g.drawLine(0, height - 1, width - 1, height - 1);
		g.drawLine(width - 1, 0, width - 1, height - 1);

		// Inner inset OSRS plot recess
		g.setColor(new Color(0x1f, 0x1a, 0x14));
		g.fillRect(4, 4, width - 8, height - 8);
		g.setColor(new Color(0x4d, 0x43, 0x33));
		g.drawRect(3, 3, width - 7, height - 7);

		// Classic OSRS Header Strip (2 rows: title, then legend underneath)
		g.setColor(new Color(0x33, 0x2c, 0x21));
		g.fillRect(4, 4, width - 8, 42);
		g.setColor(new Color(0x52, 0x47, 0x37));
		g.drawLine(4, 4, width - 5, 4);
		g.setColor(new Color(0x16, 0x12, 0x0d));
		g.drawLine(4, 46, width - 5, 46);

		Font fontHeader = OsrsFontHelper.getBold();
		Font fontRegular = OsrsFontHelper.getRegular();
		Font fontSmall = OsrsFontHelper.getSmall();
		Font fontHero = OsrsFontHelper.getHeroBold();

		// If fresh user has 0 live records, NEVER invent a fake 100 KC that makes Luck read "100th pct."!
		List<RaidRecord> effectiveRecords = records;
		boolean usingSyntheticFreshSeries = false;
		if (effectiveRecords.isEmpty())
		{
			RaidType rt = raidFilter.getMatchingType() != null ? raidFilter.getMatchingType() : RaidType.TFA;
			int fallbackKc = baselineKnownGameKc > 0 ? baselineKnownGameKc : 0;
			effectiveRecords = buildSyntheticEstimatedSeries(rt, Math.max(1, fallbackKc));
			usingSyntheticFreshSeries = true;
		}

		int totalKc = effectiveRecords.size();
		int displayKc = usingSyntheticFreshSeries ? 0 : totalKc;
		if (!isClan)
		{
			// Header counter = all-time in-game KC (not just raids logged since install)
			displayKc = Math.max(displayKc, allTimeGameKc(raidFilter));
		}
		else
		{
			// Clan header = sum of every member's all-time in-game KC
			displayKc = Math.max(displayKc, clanAllTimeKc(raidFilter));
		}
		String titlePrefix = isClan ? ("[CLAN] " + raidFilter.getHeaderTitle()) : raidFilter.getHeaderTitle();
		String trackedTxt = ", " + (usingSyntheticFreshSeries ? 0 : totalKc) + " tracked";
		String rsnSuffix = isClan
			? (" (" + displayKc + " Clan KC" + trackedTxt + ")")
			: ((playerName != null && !playerName.isEmpty())
				? " (" + playerName + " - " + displayKc + " KC" + trackedTxt + ")"
				: " (" + displayKc + " KC" + trackedTxt + ")");

		// Title takes the full first row (legend lives on its own row below)
		g.setFont(fontHeader);
		java.awt.FontMetrics titleFm = g.getFontMetrics();
		int maxTitleW = width - 24;
		String fullTitle = titlePrefix + rsnSuffix;
		if (titleFm.stringWidth(fullTitle) > maxTitleW)
		{
			fullTitle = (isClan ? "[CLAN] " : "") + raidFilter.getShortLabel() + " (" + displayKc + " KC" + trackedTxt + ")";
		}
		fullTitle = truncateToWidth(titleFm, fullTitle, Math.max(0, maxTitleW));
		drawShadowText(g, fullTitle, 12, 22, new Color(0xff, 0x98, 0x1f), fontHeader, "left");

		// Legend on second header row, right-aligned
		int legRight = width - 12;
		int legY = 40;
		int legSqY = 31;
		if (isClan)
		{
			int clanW = drawShadowText(g, "Clan (below)", legRight, legY, new Color(0xfe, 0xf0, 0x8a), fontRegular, "right");
			int clanSqX = legRight - clanW - 12;
			g.setColor(new Color(0xfa, 0xcc, 0x15));
			g.fillRect(clanSqX, legSqY, 8, 8);

			int mineTextRight = clanSqX - 12;
			int mineLegW = drawShadowText(g, "Mine (above)", mineTextRight, legY, new Color(0xe9, 0xd5, 0xff), fontRegular, "right");
			g.setColor(new Color(0xa8, 0x55, 0xf7));
			g.fillRect(mineTextRight - mineLegW - 12, legSqY, 8, 8);
		}
		else
		{
			int othersW = drawShadowText(g, "Only Seen (below)", legRight, legY, new Color(0xfe, 0xf0, 0x8a), fontRegular, "right");
			int othersSqX = legRight - othersW - 12;
			g.setColor(new Color(0xfa, 0xcc, 0x15));
			g.fillRect(othersSqX, legSqY, 8, 8);

			int mineTextRight = othersSqX - 12;
			int mineLegW = drawShadowText(g, "Mine (above)", mineTextRight, legY, new Color(0xe9, 0xd5, 0xff), fontRegular, "right");
			g.setColor(new Color(0xa8, 0x55, 0xf7));
			g.fillRect(mineTextRight - mineLegW - 12, legSqY, 8, 8);
		}

		// Compute aggregate probabilities over ALL raids (never only purples!)
		RaidType singleRaid = raidFilter.getMatchingType();
		double sumPersonalProb = 0.0;
		double sumTeamProb = 0.0;
		double sumOthersProb = 0.0;
		double[] personalProbsArr = new double[totalKc];
		double[] teamProbsArr = new double[totalKc];

		for (int i = 0; i < totalKc; i++)
		{
			RaidRecord r = effectiveRecords.get(i);
			double pMe = r.getEffectivePersonalProb();
			double pTeam = Math.max(pMe, r.getEffectiveTeamProb());
			personalProbsArr[i] = pMe;
			teamProbsArr[i] = pTeam;
			sumPersonalProb += pMe;
			sumTeamProb += pTeam;
			sumOthersProb += Math.max(0.0, pTeam - pMe);
		}

		double avgPersonalProb = totalKc > 0 && sumPersonalProb > 0.0
			? (sumPersonalProb / totalKc)
			: PurpleProbabilityCalculator.getDefaultBaselinePersonalProb(singleRaid != null ? singleRaid : RaidType.TFA);
		double avgTeamProb = totalKc > 0 && sumTeamProb > 0.0
			? (sumTeamProb / totalKc)
			: avgPersonalProb * 3.0;

		long sumDurSec = 0L;
		int durSamples = 0;
		for (RaidRecord r : effectiveRecords)
		{
			if (r.getDurationSec() > 0)
			{
				sumDurSec += r.getDurationSec();
				durSamples++;
			}
		}
		int avgDurationSec = durSamples > 0 ? (int) Math.round(sumDurSec / (double) durSamples) : 0;

		// Time domain: FIRST raid sits exactly on the Y axis and LAST on the right edge whenever count > 1;
		// a single raid is centered at 0.5.
		long firstTsMs = effectiveRecords.get(0).getTimestampMs();
		long lastTsMs = effectiveRecords.get(effectiveRecords.size() - 1).getTimestampMs();
		boolean evenIndexLayout = effectiveRecords.size() > 1 && lastTsMs <= firstTsMs;
		double domainStartMs;
		double totalSpanDays;
		if (effectiveRecords.size() == 1)
		{
			domainStartMs = firstTsMs - 12 * 3_600_000.0;
			totalSpanDays = 1.0;
		}
		else if (evenIndexLayout)
		{
			domainStartMs = firstTsMs;
			totalSpanDays = 1.0;
		}
		else
		{
			domainStartMs = firstTsMs;
			totalSpanDays = Math.max((lastTsMs - firstTsMs) / 86_400_000.0, 1.0 / 86_400.0);
		}
		final double domainStartMsF = domainStartMs;

		// Compute visible time window from zoom & scrollOffset01 (no artificial 1h floor)
		double visSpanDays = totalSpanDays / zoom;
		double maxScrollStart = Math.max(0.0, totalSpanDays - visSpanDays);
		double visStartDay = maxScrollStart * scroll01;
		double visEndDay = visStartDay + visSpanDays;

		List<DropPin> allDrops = new ArrayList<>();
		int runningKc = 0;

		for (int idx = 0; idx < effectiveRecords.size(); idx++)
		{
			RaidRecord rec = effectiveRecords.get(idx);
			runningKc++;
			long dNum = epochMsToDayNum(rec.getTimestampMs());
			if (!usingSyntheticFreshSeries && rec.isPurpleDropped() && (isClan || !rec.getDataSource().isEstimated()))
			{
				double xDay = evenIndexLayout
					? (idx / (double) Math.max(1, effectiveRecords.size() - 1))
					: ((rec.getTimestampMs() - domainStartMsF) / 86_400_000.0);
				allDrops.add(new DropPin(rec, xDay, runningKc, dayNumToFullLabel(dNum)));
			}
		}

		List<DayPoint> points = new ArrayList<>();
		if (!usingSyntheticFreshSeries)
		{
			int runningPtKc = 0;
			for (int idx = 0; idx < effectiveRecords.size(); idx++)
			{
				RaidRecord rec = effectiveRecords.get(idx);
				runningPtKc++;
				long dNum = epochMsToDayNum(rec.getTimestampMs());
				double xDay = evenIndexLayout
					? (idx / (double) Math.max(1, effectiveRecords.size() - 1))
					: ((rec.getTimestampMs() - domainStartMsF) / 86_400_000.0);
				points.add(new DayPoint(xDay, runningPtKc, 1, dayNumToFullLabel(dNum), rec.getDataSource().isEstimated(), rec));
			}
		}

		// Plot Margins & Clean Bottom Lane (extra padR so rightmost single KC stays on the RIGHT!)
		int padL = 48;
		int padR = 40;
		int padT = 54;
		int padB = 26;
		int bottomPinLane = 64;
		int plotW = width - padL - padR;
		int plotInsetX = 22;
		int dataX0 = padL + plotInsetX;
		int dataW = Math.max(40, plotW - plotInsetX * 2);
		int fullPlotH = height - padT - padB;
		int curveAreaH = fullPlotH - bottomPinLane;

		// COMPACT Top-Left Stats Bounding Box (NO Clog info — Clog lives cleanly at bottom of Pop-out!)
		int clogOwnedCount = 0;
		if (!isClan)
		{
			if (singleRaid != null && clogStore != null)
			{
				clogOwnedCount = clogStore.getTotalQuantityForRaid(singleRaid);
			}
			else if (clogStore != null)
			{
				for (RaidType rt : RaidType.values())
				{
					clogOwnedCount += clogStore.getTotalQuantityForRaid(rt);
				}
			}
		}

		PersonalStatsLayout personalLayout = null;
		int boxX = padL + 8;
		int boxY = padT + 4;
		int boxW;
		if (isClan)
		{
			boxW = Math.min(340, Math.min(Math.max(40, plotW - 16), Math.max(260, (int) Math.round(plotW * 0.44))));
		}
		else
		{
			personalLayout = computePersonalStatsLayout(
				g, totalKc, displayKc, allDrops, sumPersonalProb, sumTeamProb,
				personalProbsArr, teamProbsArr, avgPersonalProb, avgTeamProb, avgDurationSec,
				usingSyntheticFreshSeries, clogOwnedCount, fontHero, fontSmall
			);
			boxW = Math.min(Math.max(40, plotW - 16), 376);
		}
		int boxH = isClan ? 104 : 88;

		int yZero = padT + curveAreaH;
		double yMin = 0.0;
		double maxKC;
		if (zoom <= 1.05)
		{
			double step = totalKc > 200 ? 100.0 : (totalKc > 60 ? 40.0 : 20.0);
			maxKC = Math.max(4.0, Math.ceil((totalKc * 1.45) / step) * step);
		}
		else
		{
			int vMin = Integer.MAX_VALUE;
			int vMax = Integer.MIN_VALUE;
			for (DayPoint p : points)
			{
				if (p.xDay >= visStartDay && p.xDay <= visEndDay)
				{
					if (p.cumKc < vMin)
					{
						vMin = p.cumKc;
					}
					if (p.cumKc > vMax)
					{
						vMax = p.cumKc;
					}
				}
			}
			if (vMin == Integer.MAX_VALUE || vMax == Integer.MIN_VALUE)
			{
				vMin = 0;
				vMax = Math.max(4, totalKc);
			}
			double rawSpan = Math.max(4.0, vMax - vMin);
			int yStep = Math.max(1, (int) Math.ceil((rawSpan * 1.55) / 4.0));
			yMin = Math.max(0.0, Math.floor((vMin - rawSpan * 0.20) / yStep) * yStep);
			maxKC = yMin + yStep * 4.0;
			if (maxKC < vMax + 1)
			{
				maxKC += yStep;
			}
		}
		double ySpan = Math.max(1.0, maxKC - yMin);

		// Horizontal Y-Grid (exact tick count matching yStep multiples when zoomed)
		int yTicks = 4;
		if (zoom > 1.05 && ySpan >= 4.0)
		{
			int approxStep = Math.max(1, (int) Math.round(ySpan / 4.0));
			if (Math.abs((ySpan / approxStep) - 5.0) < 0.01)
			{
				yTicks = 5;
			}
		}
		int lastDrawnYVal = Integer.MIN_VALUE;
		for (int i = 0; i <= yTicks; i++)
		{
			double val = yMin + (ySpan / yTicks) * i;
			int yInt = (int) Math.round(val);
			int y = (int) Math.round(yZero - ((val - yMin) / ySpan) * (curveAreaH - 10));
			g.setColor(i == 0 ? new Color(255, 255, 255, 38) : new Color(255, 255, 255, 14));
			g.drawLine(padL, y, padL + plotW, y);
			if (!usingSyntheticFreshSeries && yInt != lastDrawnYVal)
			{
				drawShadowText(g, String.valueOf(yInt), padL - 7, y + 4, new Color(0xa8, 0x9f, 0x91), fontSmall, "right");
				lastDrawnYVal = yInt;
			}
		}

		// Vertical X-Grid (automatically shows HH:mm <= 7d and HH:mm:ss <= 1h!)
		int xTicks = 5;
		boolean showHours = visSpanDays <= 7.0;
		boolean showSeconds = visSpanDays <= (1.0 / 24.0);
		if (effectiveRecords.size() > 1 && evenIndexLayout)
		{
			// Show raid index ticks when all timestamps are identical
			for (int i = 0; i <= xTicks; i++)
			{
				double dOff = visStartDay + (visSpanDays / xTicks) * i;
				int x = (int) Math.round(dataX0 + ((dOff - visStartDay) / visSpanDays) * dataW);
				g.setColor(new Color(255, 255, 255, 13));
				g.drawLine(x, padT, x, padT + fullPlotH);
				int raidIdx = 1 + (int) Math.round(dOff * Math.max(1, effectiveRecords.size() - 1));
				String lbl = "#" + Math.max(1, Math.min(effectiveRecords.size(), raidIdx));
				String align = (i == 0) ? "left" : (i == xTicks ? "right" : "center");
				int lxTick = (i == 0) ? x - 4 : (i == xTicks ? x + 6 : x);
				if (!usingSyntheticFreshSeries)
				{
					drawShadowText(g, lbl, lxTick, height - 8, new Color(0xa8, 0x9f, 0x91), fontSmall, align);
				}
			}
		}
		else
		{
			for (int i = 0; i <= xTicks; i++)
			{
				double dOff = visStartDay + (visSpanDays / xTicks) * i;
				int x = (int) Math.round(dataX0 + ((dOff - visStartDay) / visSpanDays) * dataW);
				g.setColor(new Color(255, 255, 255, 13));
				g.drawLine(x, padT, x, padT + fullPlotH);
				String lbl;
				long labelMs = Math.round(domainStartMsF + dOff * 86_400_000.0);
				if (showSeconds)
				{
					java.time.LocalDateTime ldt = Instant.ofEpochMilli(labelMs).atZone(ZoneOffset.UTC).toLocalDateTime();
					lbl = String.format(Locale.US, "%02d:%02d:%02d", ldt.getHour(), ldt.getMinute(), ldt.getSecond());
				}
				else if (showHours)
				{
					lbl = msToHourLabel(labelMs);
				}
				else
				{
					lbl = dayNumToAxisLabel(epochMsToDayNum(labelMs));
				}
				String align = (i == 0) ? "left" : (i == xTicks ? "right" : "center");
				int lxTick = (i == 0) ? x - 4 : (i == xTicks ? x + 6 : x);
				if (!usingSyntheticFreshSeries)
				{
					drawShadowText(g, lbl, lxTick, height - 8, new Color(0xa8, 0x9f, 0x91), fontSmall, align);
				}
			}
		}

		// Clip curve & pins to plot area with extra right margin so rightmost KC badge never clips!
		Graphics2D gPlot = (Graphics2D) g.create();
		gPlot.clipRect(padL, padT, plotW + 38, fullPlotH);

		// Gradient Area under visible Curve
		Polygon areaPoly = new Polygon();
		boolean firstAreaAdded = false;
		int lastX = dataX0;
		for (DayPoint p : points)
		{
			int px = (int) Math.round(dataX0 + ((p.xDay - visStartDay) / visSpanDays) * dataW);
			int py = (int) Math.round(yZero - ((p.cumKc - yMin) / ySpan) * (curveAreaH - 10));
			if (!firstAreaAdded)
			{
				areaPoly.addPoint(px, yZero);
				firstAreaAdded = true;
			}
			areaPoly.addPoint(px, py);
			lastX = px;
		}
		if (firstAreaAdded)
		{
			areaPoly.addPoint(lastX, yZero);
			gPlot.setPaint(new GradientPaint(0, padT, new Color(168, 85, 247, 46), 0, yZero, new Color(168, 85, 247, 4)));
			gPlot.fillPolygon(areaPoly);
		}

		// ONLY 2 LINE STYLES:
		//   1) Gray dashed = estimated / pre-install (uncertain)
		//   2) Solid purple = tracked live since plugin install
		Stroke solidLive = new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
		Stroke dashedPre = new BasicStroke(2.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f, new float[]{5f, 4f}, 0f);
		Color livePurple = new Color(0xc0, 0x84, 0xfc);
		Color preGray = new Color(0x8e, 0x88, 0x7e);

		for (int i = 1; i < points.size(); i++)
		{
			DayPoint p0 = points.get(i - 1);
			DayPoint p1 = points.get(i);
			int x0 = (int) Math.round(dataX0 + ((p0.xDay - visStartDay) / visSpanDays) * dataW);
			int y0 = (int) Math.round(yZero - ((p0.cumKc - yMin) / ySpan) * (curveAreaH - 10));
			int x1 = (int) Math.round(dataX0 + ((p1.xDay - visStartDay) / visSpanDays) * dataW);
			int y1 = (int) Math.round(yZero - ((p1.cumKc - yMin) / ySpan) * (curveAreaH - 10));

			gPlot.setStroke(solidLive);
			gPlot.setColor(livePurple);
			gPlot.drawLine(x0, y0, x1, y1);
		}
		gPlot.setStroke(new BasicStroke(1f));

		// Session dots (start at i=0 so a single raid node is always clearly visible!)
		for (int i = 0; i < points.size(); i++)
		{
			DayPoint p = points.get(i);
			if (p.xDay < visStartDay - 0.5 || p.xDay > visEndDay + 0.5)
			{
				continue;
			}
			int x = (int) Math.round(dataX0 + ((p.xDay - visStartDay) / visSpanDays) * dataW);
			int y = (int) Math.round(yZero - ((p.cumKc - yMin) / ySpan) * (curveAreaH - 10));
			gPlot.setColor(livePurple);
			boolean isHoveredDot = (hoveredTarget != null && hoveredTarget.record != null && hoveredTarget.record == p.rec && !hoveredTarget.isDrop);
			if (points.size() == 1 || isHoveredDot)
			{
				gPlot.fillOval(x - 4, y - 4, 8, 8);
				gPlot.setColor(Color.WHITE);
				gPlot.drawOval(x - 4, y - 4, 8, 8);
			}
			else
			{
				gPlot.fillOval(x - 2, y - 2, 4, 4);
			}
			if (p.rec != null)
			{
				String tip = p.rec.getRaidType().name()
					+ (p.rec.getGameKc() > 0 ? " #" + p.rec.getGameKc() : "")
					+ " | " + p.fullDateLabel
					+ String.format(Locale.US, " (P:%.2f%% T:%.2f%%)",
						p.rec.getEffectivePersonalProb() * 100.0, p.rec.getEffectiveTeamProb() * 100.0);
				targets.add(new HitTarget(x, y, 10.0, false, p.rec, tip));
			}
		}

		// Collect visible drop pins inside [visStartDay, visEndDay]
		List<DropPin> mineVisible = new ArrayList<>();
		List<DropPin> seenVisible = new ArrayList<>();
		for (DropPin dp : allDrops)
		{
			if (dp.xDay < visStartDay || dp.xDay > visEndDay)
			{
				continue;
			}
			dp.cx = dataX0 + ((dp.xDay - visStartDay) / visSpanDays) * dataW;
			dp.cy = yZero - ((dp.cumKc - yMin) / ySpan) * (curveAreaH - 10);
			if (dp.rec.isMine())
			{
				mineVisible.add(dp);
			}
			else
			{
				seenVisible.add(dp);
			}
		}

		// ALWAYS show the actual item icon when a pin holds exactly 1 purple; count badge is ONLY for ranges (>= 2 purples)
		double clusterDistPx = zoom < 1.8 ? 46.0 : 24.0;
		boolean showIconsIfSingle = true;

		FontMetrics smallFm = gPlot.getFontMetrics(fontSmall);
		int pinMinY = padT + 20;
		int pinMaxY = padT + fullPlotH - 28;
		int pinPlotRight = padL + plotW;
		List<PinCluster> mineClusters = buildMergedClusters(mineVisible, true, clusterDistPx, showIconsIfSingle, smallFm, padT, fullPlotH, pinPlotRight, pinMinY, pinMaxY);
		List<PinCluster> seenClusters = buildMergedClusters(seenVisible, false, clusterDistPx, showIconsIfSingle, smallFm, padT, fullPlotH, pinPlotRight, pinMinY, pinMaxY);

		// Cross-band separation: push overlapping purple (above) UP and yellow (below) DOWN so they NEVER touch
		final int crossGap = 8;
		for (int pass = 0; pass < 4; pass++)
		{
			boolean moved = false;
			for (PinCluster mc : mineClusters)
			{
				java.awt.Rectangle rM = computeClusterBounds(mc, true, showIconsIfSingle, smallFm, padT, fullPlotH, pinPlotRight, pinMinY, pinMaxY);
				for (PinCluster sc : seenClusters)
				{
					java.awt.Rectangle rS = computeClusterBounds(sc, false, showIconsIfSingle, smallFm, padT, fullPlotH, pinPlotRight, pinMinY, pinMaxY);
					java.awt.Rectangle expM = new java.awt.Rectangle(rM.x - crossGap, rM.y - crossGap, rM.width + crossGap * 2, rM.height + crossGap * 2);
					if (expM.intersects(rS))
					{
						int overlapY = (rM.y + rM.height + crossGap) - rS.y;
						if (overlapY > 0)
						{
							double push = Math.ceil(overlapY / 2.0);
							mc.extraShiftY -= push;
							sc.extraShiftY += push;
							rM = computeClusterBounds(mc, true, showIconsIfSingle, smallFm, padT, fullPlotH, pinPlotRight, pinMinY, pinMaxY);
							moved = true;
						}
					}
				}
			}
			if (!moved)
			{
				break;
			}
		}

		drawClusters(gPlot, mineClusters, true, isClan, showIconsIfSingle, fontSmall, targets, hoveredTarget, padT, fullPlotH, pinPlotRight);
		drawClusters(gPlot, seenClusters, false, isClan, showIconsIfSingle, fontSmall, targets, hoveredTarget, padT, fullPlotH, pinPlotRight);

		gPlot.dispose();

		if (usingSyntheticFreshSeries)
		{
			String emptyMsg = isClan ? "No clan raids tracked for this raid yet" : "No raids tracked yet for this raid";
			String emptySub = "Complete a raid to start the timeline";
			int emx = padL + plotW / 2;
			int emy = padT + fullPlotH / 2 + 34;
			drawShadowText(g, emptyMsg, emx, emy, new Color(0xe2, 0xd9, 0xc8), fontRegular, "center");
			drawShadowText(g, emptySub, emx, emy + 16, new Color(0xa8, 0x9f, 0x91), fontSmall, "center");
		}

		// Compact single-line legend placed directly BELOW the 0 line (yZero)
		int lgX = padL + plotW;
		int lgY = yZero + 14;
		lgX -= drawShadowText(g, isClan ? "Clan raids (live)" : "Tracked live", lgX, lgY, livePurple, fontSmall, "right") + 5;
		g.setColor(livePurple);
		g.fillRect(lgX - 10, lgY - 5, 10, 3);

		// Smart 4-corner auto-placement: choose the corner with fewest collisions against visible curve points & drop pins
		int[][] candidates = {
			{padL + 8, padT + 4},                              // Top-Left (preferred on tie)
			{padL + plotW - boxW - 4, padT + 18},              // Top-Right (below zoom hint)
			{padL + 8, yZero - boxH - 4},                      // Bottom-Left (above legend/0-line)
			{padL + plotW - boxW - 4, yZero - boxH - 4}        // Bottom-Right (above legend)
		};
		int bestScore = Integer.MAX_VALUE;
		for (int[] c : candidates)
		{
			int cx0 = c[0];
			int cy0 = c[1];
			int cx1 = cx0 + boxW;
			int cy1 = cy0 + boxH;
			int score = 0;
			for (DayPoint p : points)
			{
				if (p.xDay < visStartDay || p.xDay > visEndDay)
				{
					continue;
				}
				int px = (int) Math.round(dataX0 + ((p.xDay - visStartDay) / visSpanDays) * dataW);
				int py = (int) Math.round(yZero - ((p.cumKc - yMin) / ySpan) * (curveAreaH - 10));
				if (px >= cx0 - 6 && px <= cx1 + 6 && py >= cy0 - 6 && py <= cy1 + 6)
				{
					score++;
				}
			}
			for (DropPin dp : mineVisible)
			{
				// Full AABB including cluster badge + centered KC range bar above pin
				double px0 = dp.cx - 42;
				double px1 = dp.cx + 42;
				double py0 = dp.cy - 62;
				double py1 = dp.cy + 14;
				if (px1 >= cx0 && px0 <= cx1 && py1 >= cy0 && py0 <= cy1)
				{
					score += 60;
				}
			}
			for (DropPin dp : seenVisible)
			{
				double px0 = dp.cx - 42;
				double px1 = dp.cx + 42;
				double py0 = dp.cy - 14;
				double py1 = dp.cy + 62;
				if (px1 >= cx0 && px0 <= cx1 && py1 >= cy0 && py0 <= cy1)
				{
					score += 60;
				}
			}
			if (score < bestScore)
			{
				bestScore = score;
				boxX = cx0;
				boxY = cy0;
			}
		}

		if (statsBoxMinimized)
		{
			int mw = 74;
			int mh = 20;
			int mx = boxX;
			int my = boxY;
			g.setColor(new Color(0x2b, 0x25, 0x1c, 248));
			g.fillRect(mx, my, mw, mh);
			g.setColor(new Color(0x63, 0x56, 0x43));
			g.drawRect(mx, my, mw, mh);
			drawShadowText(g, "Stats [+]", mx + mw / 2, my + 14, new Color(0xff, 0x98, 0x1f), fontSmall, "center");
			lastStatsToggleBounds = new java.awt.Rectangle(mx, my, mw, mh);
		}
		else
		{
			// Compact Stats Bounding Box (OSRS bevelled stone panel)
			g.setColor(new Color(0, 0, 0, 140));
			g.fillRect(boxX + 2, boxY + 2, boxW, boxH);
			g.setColor(new Color(0x2b, 0x25, 0x1c, 250));
			g.fillRect(boxX, boxY, boxW, boxH);
			g.setColor(new Color(0x63, 0x56, 0x43));
			g.drawLine(boxX, boxY, boxX + boxW - 1, boxY);
			g.drawLine(boxX, boxY, boxX, boxY + boxH - 1);
			g.setColor(new Color(0x14, 0x11, 0x0d));
			g.drawLine(boxX, boxY + boxH - 1, boxX + boxW - 1, boxY + boxH - 1);
			g.drawLine(boxX + boxW - 1, boxY, boxX + boxW - 1, boxY + boxH - 1);
			g.setColor(new Color(0x4a, 0x40, 0x31));
			g.drawRect(boxX + 2, boxY + 2, boxW - 5, boxH - 5);

			int lx = boxX + 10;
			if (isClan)
			{
				drawClanBoundingBox(
					g, boxX, boxY, boxW, lx, totalKc, displayKc, raidFilter, effectiveRecords,
					allDrops, sumPersonalProb, sumTeamProb, teamProbsArr, avgPersonalProb, avgTeamProb,
					usingSyntheticFreshSeries, fontHero, fontRegular, fontSmall
				);
			}
			else
			{
				drawCompactPersonalBoundingBox(g, boxX, boxY, boxW, lx, personalLayout, fontHero, fontSmall);
			}

			// Minimize [-] toggle in top-right corner of the stats box
			int btnW = 18;
			int btnH = 14;
			int btnX = boxX + boxW - btnW - 5;
			int btnY = boxY + 5;
			g.setColor(new Color(0x1f, 0x1a, 0x14));
			g.fillRect(btnX, btnY, btnW, btnH);
			g.setColor(new Color(0x63, 0x56, 0x43));
			g.drawRect(btnX, btnY, btnW, btnH);
			drawShadowText(g, "-", btnX + btnW / 2, btnY + 11, new Color(0xd8, 0xcf, 0xc0), fontSmall, "center");
			lastStatsToggleBounds = new java.awt.Rectangle(btnX, btnY, btnW, btnH);
		}

		// Zoom badge inside top-right plot corner (only shown when zoomed > 1.05x — footer has the static hint)
		if (zoom > 1.05)
		{
			String zoomTag = String.format(Locale.US, "Zoom %.1fx", zoom);
			drawShadowText(g, zoomTag, padL + plotW, padT + 14, new Color(0xa8, 0x9f, 0x91), fontSmall, "right");
		}

		// Ultra-compact floating tooltip for hovered raid dot/pin (no party names, no item name, no white border)
		if (hoveredTarget != null)
		{
			g.setFont(fontSmall);
			FontMetrics fm = g.getFontMetrics();
			if (hoveredTarget.record != null)
			{
				RaidRecord hr = hoveredTarget.record;
				String hTitle = hr.getRaidType().name() + (hr.getGameKc() > 0 ? " #" + hr.getGameKc() : "");
				boolean hPurple = hr.isPurpleDropped();
				String hTag = hPurple ? (hr.isMine() ? "MINE" : "SEEN") : "DRY";
				Color hAccent = hPurple
					? (hr.isMine() ? new Color(0xc0, 0x84, 0xfc) : new Color(0xfa, 0xcc, 0x15))
					: new Color(0x78, 0x6b, 0x59);
				Color hHdrBg = hPurple
					? (hr.isMine() ? new Color(0x58, 0x1c, 0x87, 215) : new Color(0x71, 0x3f, 0x12, 205))
					: new Color(0x3a, 0x33, 0x28, 220);
				Color hTagCol = hPurple
					? (hr.isMine() ? new Color(0xe9, 0xd5, 0xff) : new Color(0xfe, 0xf0, 0x8a))
					: new Color(0xc8, 0xc0, 0xb4);

				java.time.LocalDateTime ldt = java.time.LocalDateTime.ofInstant(
					java.time.Instant.ofEpochMilli(hr.getTimestampMs()), java.time.ZoneId.systemDefault());
				String[] shortM = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
				String dtPart = String.format(Locale.US, "%02d %s %02d:%02d",
					ldt.getDayOfMonth(), shortM[ldt.getMonthValue() - 1], ldt.getHour(), ldt.getMinute());
				int dSec = hr.getDurationSec();
				String durPart;
				if (dSec > 0)
				{
					int dh = dSec / 3600;
					int dm = (dSec % 3600) / 60;
					int ds = dSec % 60;
					durPart = dh > 0
						? String.format(Locale.US, " | %dh %02dm %02ds", dh, dm, ds)
						: String.format(Locale.US, " | %dm %02ds", dm, ds);
				}
				else
				{
					durPart = "";
				}
				String line1 = dtPart + durPart;
				String line2 = String.format(Locale.US, "P: %.2f%%  T: %.2f%%",
					hr.getEffectivePersonalProb() * 100.0, hr.getEffectiveTeamProb() * 100.0);

				int tw = Math.max(
					fm.stringWidth(hTitle) + fm.stringWidth(hTag) + 22,
					Math.max(fm.stringWidth(line1), fm.stringWidth(line2)) + 14
				);
				tw = Math.min(width - 20, Math.max(126, tw));
				int th = 46;
				int tx = (int) Math.round(hoveredTarget.x + 14);
				if (tx + tw > width - 8)
				{
					tx = (int) Math.round(hoveredTarget.x - tw - 14);
				}
				tx = Math.max(8, Math.min(width - tw - 8, tx));
				int ty = (int) Math.round(hoveredTarget.y - th / 2.0);
				ty = Math.max(padT + 2, Math.min(height - th - 6, ty));

				g.setColor(new Color(0, 0, 0, 145));
				g.fillRect(tx + 2, ty + 2, tw, th);
				g.setColor(new Color(0x24, 0x1e, 0x16, 246));
				g.fillRect(tx, ty, tw, th);
				g.setColor(hHdrBg);
				g.fillRect(tx + 1, ty + 1, tw - 2, 15);
				g.setColor(hAccent);
				g.drawRect(tx, ty, tw - 1, th - 1);
				g.drawLine(tx + 1, ty + 16, tx + tw - 2, ty + 16);

				drawShadowText(g, hTitle, tx + 6, ty + 12, Color.WHITE, fontSmall, "left");
				drawShadowText(g, hTag, tx + tw - 5, ty + 12, hTagCol, fontSmall, "right");
				drawShadowText(g, truncateToWidth(fm, line1, tw - 12), tx + 6, ty + 29, new Color(0xe2, 0xd9, 0xc8), fontSmall, "left");
				drawShadowText(g, truncateToWidth(fm, line2, tw - 12), tx + 6, ty + 41, new Color(0xc8, 0xc0, 0xb4), fontSmall, "left");
			}
			else if (hoveredTarget.tooltipText != null && !hoveredTarget.tooltipText.isEmpty())
			{
				int tw = Math.min(width - 24, fm.stringWidth(hoveredTarget.tooltipText) + 16);
				int ty = (int) Math.round(hoveredTarget.y > padT + 46 ? hoveredTarget.y - 36 : hoveredTarget.y + 18);
				int tx = Math.max(12, Math.min(width - tw - 10, (int) Math.round(hoveredTarget.x - tw / 2.0)));
				RoundRectangle2D tipRect = new RoundRectangle2D.Double(tx, ty, tw, 22, 4, 4);
				g.setColor(new Color(14, 13, 11, 246));
				g.fill(tipRect);
				g.setColor(new Color(0xc0, 0x84, 0xfc));
				g.draw(tipRect);
				String tipTxt = truncateToWidth(fm, hoveredTarget.tooltipText, Math.max(20, tw - 16));
				drawShadowText(g, tipTxt, tx + 8, ty + 15, Color.WHITE, fontSmall, "left");
			}
		}

		lastHitTargets = targets;
		g.dispose();
	}

	private List<PinCluster> buildMergedClusters(
		List<DropPin> pins,
		boolean aboveCurve,
		double clusterDistPx,
		boolean showIconsIfSingle,
		FontMetrics smallFm,
		int padT,
		int fullPlotH,
		int plotRight,
		int minY,
		int maxY)
	{
		List<PinCluster> clusters = new ArrayList<>();
		if (pins.isEmpty())
		{
			return clusters;
		}
		for (DropPin dp : pins)
		{
			if (!clusters.isEmpty())
			{
				PinCluster prev = clusters.get(clusters.size() - 1);
				if (Math.abs(dp.cx - prev.avgCx()) < clusterDistPx)
				{
					prev.add(dp);
					continue;
				}
			}
			PinCluster c = new PinCluster();
			c.add(dp);
			clusters.add(c);
		}

		// Iteratively merge any two clusters whose FULL 2D visual bounding boxes are too close
		// Minimum clear horizontal gap = side length x of the larger main bounding box (28px icon / 28-48px count)
		boolean mergedAny = true;
		int guard = 0;
		int maxMerges = Math.max(500, clusters.size() * 2);
		while (mergedAny && clusters.size() > 1 && guard++ < maxMerges)
		{
			mergedAny = false;
			clusters.sort(java.util.Comparator.comparingDouble(PinCluster::avgCx));
			for (int i = 0; i < clusters.size() - 1; i++)
			{
				PinCluster cA = clusters.get(i);
				java.awt.Rectangle rA = computeClusterBounds(cA, aboveCurve, showIconsIfSingle, smallFm, padT, fullPlotH, plotRight, minY, maxY);
				int sideA = (cA.pins.size() == 1 && showIconsIfSingle) ? 28 : (cA.pins.size() >= 1000 ? 48 : (cA.pins.size() >= 100 ? 40 : (cA.pins.size() >= 10 ? 32 : 28)));
				int jHit = -1;
				for (int j = i + 1; j < clusters.size(); j++)
				{
					PinCluster cB = clusters.get(j);
					java.awt.Rectangle rB = computeClusterBounds(cB, aboveCurve, showIconsIfSingle, smallFm, padT, fullPlotH, plotRight, minY, maxY);
					int sideB = (cB.pins.size() == 1 && showIconsIfSingle) ? 28 : (cB.pins.size() >= 1000 ? 48 : (cB.pins.size() >= 100 ? 40 : (cB.pins.size() >= 10 ? 32 : 28)));
					int minGap = Math.max(sideA, sideB);
					java.awt.Rectangle expA = new java.awt.Rectangle(rA.x - 1, rA.y - 6, rA.width + minGap + 1, rA.height + 12);
					if (expA.intersects(rB))
					{
						jHit = j;
						break;
					}
				}
				if (jHit != -1)
				{
					PinCluster target = clusters.get(i);
					PinCluster other = clusters.remove(jHit);
					for (DropPin dp : other.pins)
					{
						target.add(dp);
					}
					mergedAny = true;
					break;
				}
			}
		}
		return clusters;
	}

	private void drawClusters(
		Graphics2D g,
		List<PinCluster> clusters,
		boolean aboveCurve,
		boolean isClan,
		boolean showIconsIfSingle,
		Font fontSmall,
		List<HitTarget> targets,
		HitTarget hoveredTarget,
		int padT,
		int fullPlotH,
		int plotRight)
	{
		if (clusters.isEmpty())
		{
			return;
		}
		int minY = padT + 20;
		int maxY = padT + fullPlotH - 28;

		boolean isPurpleStyle = aboveCurve;
		Color stemCol = isPurpleStyle ? new Color(192, 132, 252, 225) : new Color(250, 204, 21, 215);
		Color fillCol = isPurpleStyle ? new Color(46, 19, 74, 248) : new Color(48, 38, 12, 246);
		Color borderCol = isPurpleStyle ? new Color(0xc0, 0x84, 0xfc) : new Color(0xfa, 0xcc, 0x15);
		Stroke stemStroke = isPurpleStyle
			? new BasicStroke(1.6f)
			: new BasicStroke(1.3f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{2.5f, 2.5f}, 0f);

		for (PinCluster cl : clusters)
		{
			int count = cl.pins.size();
			double cx = cl.avgCx();
			double cy = cl.avgCy();
			int sz = (count == 1 && showIconsIfSingle) ? 28 : 20;
			int stemOffset = aboveCurve ? 20 : 13;
			double py = aboveCurve ? (cy - (sz / 2.0 + stemOffset) + cl.extraShiftY) : (cy + (sz / 2.0 + stemOffset) + cl.extraShiftY);
			py = Math.max(minY, Math.min(maxY, py));

			// Strictly vertical stem
			g.setStroke(stemStroke);
			g.setColor(stemCol);
			g.drawLine((int) Math.round(cx), (int) Math.round(cy), (int) Math.round(cx), (int) Math.round(py));
			g.setStroke(new BasicStroke(1f));
			g.setColor(borderCol);
			g.fillOval((int) Math.round(cx) - 3, (int) Math.round(cy) - 3, 6, 6);

			int bx = (int) Math.round(cx - sz / 2.0);
			int by = (int) Math.round(py - sz / 2.0);

			if (count == 1 && showIconsIfSingle)
			{
				// Crisp individual item sprite tile
				DropPin dp = cl.pins.get(0);
				RoundRectangle2D pinBox = new RoundRectangle2D.Double(bx, by, sz, sz, 5, 5);
				g.setColor(fillCol);
				g.fill(pinBox);
				g.setStroke(new BasicStroke(1.6f));
				g.setColor(borderCol);
				g.draw(pinBox);
				g.setStroke(new BasicStroke(1f));

				String key = dp.rec.getIconKey();
				int itemId = dp.rec.getItemId();
				if ("skullChest".equals(key) || key == null || key.isEmpty())
				{
					RaidUniqueRegistry.UniqueMeta um = RaidUniqueRegistry.lookup(dp.rec.getItemName());
					if (um != null)
					{
						key = um.iconKey;
						itemId = um.itemId;
					}
				}
				BufferedImage icon = iconLoader.getIcon(itemId, key);
				if (icon != null)
				{
					Object prev = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
					g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
					g.drawImage(icon, bx + 2, by + 2, sz - 4, sz - 4, null);
					if (prev != null)
					{
						g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, prev);
					}
				}

				String tip = (isClan ? "[" + dp.rec.getRecipient() + "] " : (dp.rec.isMine() ? "[MINE] " : "[" + dp.rec.getRecipient() + "] "))
					+ dp.rec.getItemName() + " | #" + (dp.rec.getGameKc() > 0 ? dp.rec.getGameKc() : dp.cumKc) + " | " + dp.fullDateLabel
					+ String.format(Locale.US, " (%.2f%%)", (isClan ? dp.rec.getEffectiveTeamProb() : dp.rec.getEffectivePersonalProb()) * 100.0);
				targets.add(new HitTarget(cx, py, sz * 0.72, true, dp.rec, tip));

				// Single KC badge ALWAYS in the top-right CORNER of the icon tile
				int kcVal = dp.rec.getGameKc() > 0 ? dp.rec.getGameKc() : dp.cumKc;
				String kcStr = String.valueOf(kcVal);
				Font fontKc = fontSmall;
				g.setFont(fontKc);
				FontMetrics kfm = g.getFontMetrics();
				int kw = kfm.stringWidth(kcStr) + 8;
				int kh = 15;
				int kx = bx + sz - 3;
				kx = Math.max(50, Math.min(plotRight - kw - 2, kx));
				int ky = Math.max(padT + 1, by - kh / 2 + 1);
				g.setColor(new Color(0x16, 0x13, 0x0f, 245));
				g.fillRect(kx, ky, kw, kh);
				g.setColor(borderCol);
				g.drawRect(kx, ky, kw, kh);
				drawShadowText(g, kcStr, kx + kw / 2, ky + 11, Color.WHITE, fontKc, "center");

				// Finder name tag directly below the pin (both Personal & Clan views)
				String finder = dp.rec.isMine() ? "Me" : (dp.rec.getRecipient() != null && !dp.rec.getRecipient().isEmpty() ? dp.rec.getRecipient() : "Team");
				if (finder.length() > 9)
				{
					finder = finder.substring(0, 7) + "..";
				}
				int fHalf = g.getFontMetrics(fontSmall).stringWidth(finder) / 2;
				int fx = Math.max(50 + fHalf, Math.min(plotRight - 2 - fHalf, (int) Math.round(cx)));
				drawShadowText(g, finder, fx, by + sz + 11, isPurpleStyle ? new Color(0xe9, 0xd5, 0xff) : new Color(0xfe, 0xf0, 0x8a), fontSmall, "center");
			}
			else
			{
				// Zoomed-out / clustered clean COUNT BADGE + stacked horizontal KC rectangles flush on the right edge!
				int minKc = Integer.MAX_VALUE;
				int maxKc = Integer.MIN_VALUE;
				for (DropPin p : cl.pins)
				{
					int k = p.rec.getGameKc() > 0 ? p.rec.getGameKc() : p.cumKc;
					if (k < minKc)
					{
						minKc = k;
					}
					if (k > maxKc)
					{
						maxKc = k;
					}
				}

				int bw = count >= 1000 ? 48 : (count >= 100 ? 40 : (count >= 10 ? 32 : 28));
				int bh = 28;
				int rx = (int) Math.round(cx - bw / 2.0);
				rx = Math.max(50, Math.min(plotRight - bw - 2, rx));
				int ry = (int) Math.round(py - bh / 2.0);
				g.setColor(fillCol);
				g.fillRect(rx, ry, bw, bh);
				g.setStroke(new BasicStroke(1.5f));
				g.setColor(borderCol);
				g.drawRect(rx, ry, bw, bh);
				g.setStroke(new BasicStroke(1f));
				// Bigger purple count number centered inside clamped box
				drawShadowText(g, String.valueOf(count), rx + bw / 2, ry + 21, Color.WHITE, OsrsFontHelper.getHeroBold(), "center");

				Font fontKc = fontSmall;
				g.setFont(fontKc);
				FontMetrics kfm = g.getFontMetrics();
				int kh = 15;
				if (minKc == maxKc)
				{
					// Single KC clamped cleanly inside plot bounds
					String s = String.valueOf(minKc);
					int kw = kfm.stringWidth(s) + 8;
					int kxLocal = Math.max(50, Math.min(plotRight - kw - 2, rx + bw - 3));
					int ky = Math.max(padT + 1, ry - kh / 2 + 1);
					g.setColor(new Color(0x16, 0x13, 0x0f, 245));
					g.fillRect(kxLocal, ky, kw, kh);
					g.setColor(borderCol);
					g.drawRect(kxLocal, ky, kw, kh);
					drawShadowText(g, s, kxLocal + kw / 2, ky + 11, Color.WHITE, fontKc, "center");

					// Show finder name right underneath single-drop box
					DropPin single = cl.pins.get(0);
					String finder = single.rec.isMine() ? "Me" : (single.rec.getRecipient() != null && !single.rec.getRecipient().isEmpty() ? single.rec.getRecipient() : "Team");
					if (finder.length() > 9)
					{
						finder = finder.substring(0, 7) + "..";
					}
					int fHalf = g.getFontMetrics(fontSmall).stringWidth(finder) / 2;
					int fxLocal = Math.max(50 + fHalf, Math.min(plotRight - 2 - fHalf, rx + bw / 2));
					drawShadowText(g, finder, fxLocal, ry + bh + 11, isPurpleStyle ? new Color(0xe9, 0xd5, 0xff) : new Color(0xfe, 0xf0, 0x8a), fontSmall, "center");
				}
				else
				{
					// Symmetrical range bar: ABOVE for Mine (purple), BELOW for Only Seen / Clan (yellow)
					String kcLabel = minKc + "-" + maxKc;
					int kw = kfm.stringWidth(kcLabel) + 8;
					int kxLocal = (int) Math.round((rx + bw / 2.0) - kw / 2.0);
					kxLocal = Math.max(50, Math.min(plotRight - kw - 2, kxLocal));
					int ky = aboveCurve
						? Math.max(padT + 1, ry - kh + 1)
						: Math.min(padT + fullPlotH - kh - 1, ry + bh - 1);
					g.setColor(new Color(0x16, 0x13, 0x0f, 245));
					g.fillRect(kxLocal, ky, kw, kh);
					g.setColor(borderCol);
					g.drawRect(kxLocal, ky, kw, kh);
					drawShadowText(g, kcLabel, kxLocal + kw / 2, ky + 11, Color.WHITE, fontKc, "center");
				}

				StringBuilder sb = new StringBuilder(count + " purple" + (count > 1 ? "s" : "") + " (" + minKc + (minKc == maxKc ? "" : "-" + maxKc) + " KC): ");
				for (int i = 0; i < Math.min(3, count); i++)
				{
					if (i > 0)
					{
						sb.append(", ");
					}
					sb.append(cl.pins.get(i).rec.getItemName());
				}
				if (count > 3)
				{
					sb.append(" (+").append(count - 3).append(" more)");
				}
				targets.add(new HitTarget(rx + bw / 2.0, py, Math.max(14.0, bw * 0.6), true, cl.pins.get(0).rec, sb.toString()));
			}
		}
	}

	private static java.awt.Rectangle computeClusterBounds(
		PinCluster cl,
		boolean aboveCurve,
		boolean showIconsIfSingle,
		FontMetrics kfm,
		int padT,
		int fullPlotH,
		int plotRight,
		int minY,
		int maxY)
	{
		int count = cl.pins.size();
		double cx = cl.avgCx();
		double cy = cl.avgCy();
		int sz = (count == 1 && showIconsIfSingle) ? 28 : 20;
		int stemOffset = aboveCurve ? 20 : 13;
		double py = aboveCurve ? (cy - (sz / 2.0 + stemOffset) + cl.extraShiftY) : (cy + (sz / 2.0 + stemOffset) + cl.extraShiftY);
		py = Math.max(minY, Math.min(maxY, py));
		int kh = 15;

		if (count == 1 && showIconsIfSingle)
		{
			DropPin dp = cl.pins.get(0);
			int bx = (int) Math.round(cx - sz / 2.0);
			int by = (int) Math.round(py - sz / 2.0);
			int kcVal = dp.rec.getGameKc() > 0 ? dp.rec.getGameKc() : dp.cumKc;
			int kw = kfm.stringWidth(String.valueOf(kcVal)) + 8;
			int kx = Math.max(50, Math.min(plotRight - kw - 2, bx + sz - 3));
			int ky = Math.max(padT + 1, by - kh / 2 + 1);
			String finder = dp.rec.isMine() ? "Me" : (dp.rec.getRecipient() != null && !dp.rec.getRecipient().isEmpty() ? dp.rec.getRecipient() : "Team");
			if (finder.length() > 9)
			{
				finder = finder.substring(0, 7) + "..";
			}
			int fHalf = kfm.stringWidth(finder) / 2;
			int fx = Math.max(50 + fHalf, Math.min(plotRight - 2 - fHalf, (int) Math.round(cx)));
			int x0 = Math.min(Math.min(bx, kx), fx - fHalf);
			int x1 = Math.max(Math.max(bx + sz, kx + kw), fx + fHalf);
			int y0 = Math.min(by, ky);
			int y1 = by + sz + 13;
			return new java.awt.Rectangle(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0));
		}

		int minKc = Integer.MAX_VALUE;
		int maxKc = Integer.MIN_VALUE;
		for (DropPin p : cl.pins)
		{
			int k = p.rec.getGameKc() > 0 ? p.rec.getGameKc() : p.cumKc;
			if (k < minKc) minKc = k;
			if (k > maxKc) maxKc = k;
		}
		int bw = count >= 1000 ? 48 : (count >= 100 ? 40 : (count >= 10 ? 32 : 28));
		int bh = 28;
		int rx = Math.max(50, Math.min(plotRight - bw - 2, (int) Math.round(cx - bw / 2.0)));
		int ry = (int) Math.round(py - bh / 2.0);
		if (minKc == maxKc)
		{
			int kw = kfm.stringWidth(String.valueOf(minKc)) + 8;
			int kx = Math.max(50, Math.min(plotRight - kw - 2, rx + bw - 3));
			int ky = Math.max(padT + 1, ry - kh / 2 + 1);
			DropPin single = cl.pins.get(0);
			String finder = single.rec.isMine() ? "Me" : (single.rec.getRecipient() != null && !single.rec.getRecipient().isEmpty() ? single.rec.getRecipient() : "Team");
			if (finder.length() > 9)
			{
				finder = finder.substring(0, 7) + "..";
			}
			int fHalf = kfm.stringWidth(finder) / 2;
			int fx = Math.max(50 + fHalf, Math.min(plotRight - 2 - fHalf, rx + bw / 2));
			int x0 = Math.min(Math.min(rx, kx), fx - fHalf);
			int x1 = Math.max(Math.max(rx + bw, kx + kw), fx + fHalf);
			int y0 = Math.min(ry, ky);
			int y1 = ry + bh + 13;
			return new java.awt.Rectangle(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0));
		}
		String kcLabel = minKc + "-" + maxKc;
		int kw = kfm.stringWidth(kcLabel) + 8;
		int kx = Math.max(50, Math.min(plotRight - kw - 2, (int) Math.round((rx + bw / 2.0) - kw / 2.0)));
		int ky = aboveCurve
			? Math.max(padT + 1, ry - kh + 1)
			: Math.min(padT + fullPlotH - kh - 1, ry + bh - 1);
		int x0 = Math.min(rx, kx);
		int x1 = Math.max(rx + bw, kx + kw);
		int y0 = Math.min(ry, ky);
		int y1 = Math.max(ry + bh, ky + kh);
		return new java.awt.Rectangle(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0));
	}

	private static final class PersonalStatsLayout
	{
		String mineHeroStr;
		String mineExpStr;
		String mineDiffBadge;
		Color diffCol;
		String mineLuckVal;
		Color minePctCol;
		String mineDryTxt;
		String avgTxt;
		int mineColW;

		String seenHeroStr;
		String seenExpStr;
		String seenDiffBadge;
		Color diffSeenCol;
		String seenLuckVal;
		Color seenPctCol;
		String seenDryTxt;
		String seenAvgTxt;
		int seenColW;

		int desiredBoxW;
	}

	private PersonalStatsLayout computePersonalStatsLayout(
		Graphics2D g,
		int totalKc,
		int allTimeKc,
		List<DropPin> allDrops,
		double sumPersonalProb,
		double sumTeamProb,
		double[] personalProbsArr,
		double[] teamProbsArr,
		double avgPersonalProb,
		double avgTeamProb,
		int avgDurationSec,
		boolean isFreshSynthetic,
		int clogOwnedCount,
		Font fontHero,
		Font fontSmall)
	{
		PersonalStatsLayout lo = new PersonalStatsLayout();

		int mineCount = 0;
		int totalSeenCount = 0;
		DropPin lastMinePin = null;
		DropPin lastAnyPin = null;
		for (DropPin dp : allDrops)
		{
			totalSeenCount++;
			lastAnyPin = dp;
			if (dp.rec.isMine())
			{
				mineCount++;
				lastMinePin = dp;
			}
		}
		int dryMineKc = totalKc - (lastMinePin != null ? lastMinePin.cumKc : 0);
		int drySeenKc = totalKc - (lastAnyPin != null ? lastAnyPin.cumKc : 0);

		FontMetrics sfm = g.getFontMetrics(fontSmall);
		FontMetrics hfm = g.getFontMetrics(fontHero);

		// MINE calculations
		int effMine = Math.max(clogOwnedCount, mineCount);
		int effKc = Math.max(totalKc, allTimeKc);
		double totalExpected = (effKc > totalKc)
			? (sumPersonalProb + (effKc - totalKc) * avgPersonalProb)
			: sumPersonalProb;
		double diffMine = effMine - totalExpected;
		if (Math.abs(diffMine) < 0.05)
		{
			diffMine = 0.0;
		}
		String diffStr = (diffMine >= 0 ? "+" : "") + String.format(Locale.US, "%.1f", diffMine);
		lo.diffCol = isFreshSynthetic ? new Color(0xfd, 0xe0, 0x47) : (diffMine >= 0.0 ? new Color(0x4a, 0xde, 0x80) : new Color(0xf8, 0x71, 0x71));

		int mineLuckPct;
		if (isFreshSynthetic)
		{
			mineLuckPct = 50;
		}
		else if (effKc > totalKc)
		{
			double[] fullProbs = new double[effKc];
			int pre = effKc - totalKc;
			for (int i = 0; i < pre; i++)
			{
				fullProbs[i] = avgPersonalProb;
			}
			System.arraycopy(personalProbsArr, 0, fullProbs, pre, totalKc);
			mineLuckPct = (int) Math.round(PurpleProbabilityCalculator.computeMidPLuckPercentile(fullProbs, effMine));
		}
		else
		{
			mineLuckPct = (int) Math.round(PurpleProbabilityCalculator.computeMidPLuckPercentile(personalProbsArr, effMine));
		}
		lo.minePctCol = isFreshSynthetic ? new Color(0xc8, 0xc0, 0xb4) : (mineLuckPct >= 58 ? new Color(0x4a, 0xde, 0x80) : (mineLuckPct >= 42 ? new Color(0xe2, 0xd9, 0xc8) : new Color(0xf8, 0x71, 0x71)));

		lo.mineHeroStr = String.valueOf(effMine);
		lo.mineExpStr = isFreshSynthetic ? "/ N/A exp." : String.format(Locale.US, "/ %.1f exp.", totalExpected);
		lo.mineDiffBadge = isFreshSynthetic ? "" : ("(" + diffStr + ")");
		lo.mineLuckVal = isFreshSynthetic ? "N/A" : (formatOrdinal(mineLuckPct) + " pct.");
		lo.mineDryTxt = isFreshSynthetic ? "Dry: --" : ("Dry: " + dryMineKc + " KC");

		if (isFreshSynthetic)
		{
			lo.avgTxt = "N/A";
		}
		else if (avgDurationSec > 0)
		{
			int h = avgDurationSec / 3600;
			int m = (avgDurationSec % 3600) / 60;
			int s = avgDurationSec % 60;
			String dStr = h > 0 ? String.format(Locale.US, "%dh %02dm %02ds", h, m, s) : String.format(Locale.US, "%dm %02ds", m, s);
			double effPer10h = avgPersonalProb * (36000.0 / avgDurationSec);
			lo.avgTxt = String.format(Locale.US, "%.2f%% | %s | %.2f p/10h", avgPersonalProb * 100.0, dStr, effPer10h);
		}
		else
		{
			lo.avgTxt = String.format(Locale.US, "Avg: %.2f%%", avgPersonalProb * 100.0);
		}

		int mineHdrW = 11 + sfm.stringWidth("MINE") + 14 + sfm.stringWidth(lo.mineDryTxt);
		int mineHeroLineW = hfm.stringWidth(lo.mineHeroStr) + 5 + sfm.stringWidth(lo.mineExpStr)
			+ (lo.mineDiffBadge.isEmpty() ? 0 : (4 + sfm.stringWidth(lo.mineDiffBadge)));
		int mineLuckW = sfm.stringWidth("Luck: ") + sfm.stringWidth(lo.mineLuckVal);
		lo.mineColW = Math.max(Math.max(mineHdrW, mineHeroLineW), Math.max(mineLuckW, sfm.stringWidth(lo.avgTxt)));

		// SEEN calculations
		int seenLuckPct = isFreshSynthetic
			? 50
			: (int) Math.round(PurpleProbabilityCalculator.computeMidPLuckPercentile(teamProbsArr, totalSeenCount));
		lo.seenPctCol = isFreshSynthetic ? new Color(0xc8, 0xc0, 0xb4) : (seenLuckPct >= 58 ? new Color(0x4a, 0xde, 0x80) : (seenLuckPct >= 42 ? new Color(0xe2, 0xd9, 0xc8) : new Color(0xf8, 0x71, 0x71)));

		double seenExpected = sumTeamProb;
		double diffSeen = totalSeenCount - seenExpected;
		if (Math.abs(diffSeen) < 0.05)
		{
			diffSeen = 0.0;
		}
		String diffSeenStr = (diffSeen >= 0 ? "+" : "") + String.format(Locale.US, "%.1f", diffSeen);
		lo.diffSeenCol = isFreshSynthetic ? new Color(0xfd, 0xe0, 0x47) : (diffSeen >= 0.0 ? new Color(0x4a, 0xde, 0x80) : new Color(0xf8, 0x71, 0x71));

		lo.seenHeroStr = isFreshSynthetic ? "--" : String.valueOf(totalSeenCount);
		lo.seenExpStr = isFreshSynthetic ? "/ N/A exp." : String.format(Locale.US, "/ %.1f exp.", seenExpected);
		lo.seenDiffBadge = isFreshSynthetic ? "" : ("(" + diffSeenStr + ")");
		lo.seenLuckVal = isFreshSynthetic ? "N/A" : (formatOrdinal(seenLuckPct) + " pct.");
		lo.seenDryTxt = isFreshSynthetic ? "Dry: --" : ("Dry: " + drySeenKc + " KC");
		if (isFreshSynthetic)
		{
			lo.seenAvgTxt = "N/A";
		}
		else if (avgDurationSec > 0)
		{
			double teamEffPer10h = avgTeamProb * (36000.0 / avgDurationSec);
			lo.seenAvgTxt = String.format(Locale.US, "%.2f%% | %.2f p/10h", avgTeamProb * 100.0, teamEffPer10h);
		}
		else
		{
			lo.seenAvgTxt = String.format(Locale.US, "Avg: %.2f%%", avgTeamProb * 100.0);
		}

		// Reserve 18px on the right of the SEEN header row for the [-] minimize button
		int seenHdrW = 11 + sfm.stringWidth("SEEN") + 14 + sfm.stringWidth(lo.seenDryTxt) + 18;
		int seenHeroLineW = hfm.stringWidth(lo.seenHeroStr) + 5 + sfm.stringWidth(lo.seenExpStr)
			+ (lo.seenDiffBadge.isEmpty() ? 0 : (4 + sfm.stringWidth(lo.seenDiffBadge)));
		int seenLuckW = sfm.stringWidth("Luck: ") + sfm.stringWidth(lo.seenLuckVal);
		int rawSeenColW = Math.max(Math.max(seenHdrW, seenHeroLineW), Math.max(seenLuckW, sfm.stringWidth(lo.seenAvgTxt)));

		int sharedColW = Math.max(lo.mineColW, rawSeenColW);
		lo.mineColW = sharedColW;
		lo.seenColW = sharedColW;
		lo.desiredBoxW = 10 + sharedColW + 10 + 10 + sharedColW + 10;
		return lo;
	}

	private void drawCompactPersonalBoundingBox(
		Graphics2D g,
		int boxX,
		int boxY,
		int boxW,
		int lx,
		PersonalStatsLayout lo,
		Font fontHero,
		Font fontSmall)
	{
		FontMetrics sfm = g.getFontMetrics(fontSmall);

		int colMid = boxX + boxW / 2;
		int maxLeftX = colMid - 10;

		g.setColor(new Color(0x4a, 0x40, 0x31));
		g.drawLine(colMid, boxY + 9, colMid, boxY + 80);
		g.drawLine(boxX + 8, boxY + 63, boxX + boxW - 8, boxY + 63);

		// =========================================================
		// LEFT COLUMN: MINE (all-time Clog purples vs all-time KC)
		// =========================================================
		g.setColor(new Color(0xc0, 0x84, 0xfc));
		g.fillRect(lx, boxY + 10, 7, 7);
		int mineHdrLblW = drawShadowText(g, "MINE", lx + 11, boxY + 18, new Color(0xe9, 0xd5, 0xff), fontSmall, "left");
		int mineDryRightX = maxLeftX;
		if (mineDryRightX - sfm.stringWidth(lo.mineDryTxt) >= lx + 11 + mineHdrLblW + 6)
		{
			drawShadowText(g, lo.mineDryTxt, mineDryRightX, boxY + 18, new Color(0xd8, 0xb4, 0xfe), fontSmall, "right");
		}

		int mineNumW = drawShadowText(g, lo.mineHeroStr, lx, boxY + 40, Color.WHITE, fontHero, "left");
		int expStartX = lx + mineNumW + 5;
		String expLbl = truncateToWidth(sfm, lo.mineExpStr, Math.max(0, maxLeftX - expStartX));
		int expW = drawShadowText(g, expLbl, expStartX, boxY + 39, new Color(0xc8, 0xc0, 0xb4), fontSmall, "left");
		if (!lo.mineDiffBadge.isEmpty())
		{
			int diffStartX = expStartX + expW + 4;
			if (diffStartX + sfm.stringWidth(lo.mineDiffBadge) <= maxLeftX)
			{
				drawShadowText(g, lo.mineDiffBadge, diffStartX, boxY + 39, lo.diffCol, fontSmall, "left");
			}
		}

		// Row 3 Left: Luck
		int mlLblW = drawShadowText(g, "Luck: ", lx, boxY + 56, new Color(0xc8, 0xc0, 0xb4), fontSmall, "left");
		drawShadowText(g, lo.mineLuckVal, lx + mlLblW, boxY + 56, lo.minePctCol, fontSmall, "left");

		// Footer Left: Avg %/raid | avg duration
		drawShadowText(g, truncateToWidth(sfm, lo.avgTxt, Math.max(0, maxLeftX - lx)), lx, boxY + 79, new Color(0xe2, 0xd9, 0xc8), fontSmall, "left");

		// =========================================================
		// RIGHT COLUMN: SEEN (1:1 mirror, live tracked raids only)
		// =========================================================
		int rx = colMid + 10;
		int maxRightX = boxX + boxW - 10;
		int seenHdrRightX = boxX + boxW - 28;

		g.setColor(new Color(0xfa, 0xcc, 0x15));
		g.fillRect(rx, boxY + 10, 7, 7);
		int seenHdrLblW = drawShadowText(g, "SEEN", rx + 11, boxY + 18, new Color(0xfe, 0xf0, 0x8a), fontSmall, "left");
		if (seenHdrRightX - sfm.stringWidth(lo.seenDryTxt) >= rx + 11 + seenHdrLblW + 6)
		{
			drawShadowText(g, lo.seenDryTxt, seenHdrRightX, boxY + 18, new Color(0xfd, 0xe0, 0x47), fontSmall, "right");
		}

		int seenNumW = drawShadowText(g, lo.seenHeroStr, rx, boxY + 40, Color.WHITE, fontHero, "left");
		int sExpStartX = rx + seenNumW + 5;
		String sExpLbl = truncateToWidth(sfm, lo.seenExpStr, Math.max(0, maxRightX - sExpStartX));
		int sExpW = drawShadowText(g, sExpLbl, sExpStartX, boxY + 39, new Color(0xc8, 0xc0, 0xb4), fontSmall, "left");
		if (!lo.seenDiffBadge.isEmpty())
		{
			int sDiffStartX = sExpStartX + sExpW + 4;
			if (sDiffStartX + sfm.stringWidth(lo.seenDiffBadge) <= maxRightX)
			{
				drawShadowText(g, lo.seenDiffBadge, sDiffStartX, boxY + 39, lo.diffSeenCol, fontSmall, "left");
			}
		}

		// Row 3 Right: Luck
		int slLblW = drawShadowText(g, "Luck: ", rx, boxY + 56, new Color(0xc8, 0xc0, 0xb4), fontSmall, "left");
		drawShadowText(g, lo.seenLuckVal, rx + slLblW, boxY + 56, lo.seenPctCol, fontSmall, "left");

		// Footer Right: Team avg %/raid
		drawShadowText(g, truncateToWidth(sfm, lo.seenAvgTxt, Math.max(0, maxRightX - rx)), rx, boxY + 79, new Color(0xe2, 0xd9, 0xc8), fontSmall, "left");
	}

	private void drawClanBoundingBox(
		Graphics2D g,
		int boxX,
		int boxY,
		int boxW,
		int lx,
		int totalKc,
		int allTimeClanKc,
		RaidFilter raidFilter,
		List<RaidRecord> effectiveRecords,
		List<DropPin> allDrops,
		double sumPersonalProb,
		double sumTeamProb,
		double[] teamProbsArr,
		double avgPersonalProb,
		double avgTeamProb,
		boolean isFreshSynthetic,
		Font fontHero,
		Font fontRegular,
		Font fontSmall)
	{
		// 1. All-time per-member purples from synced Collection Logs (filtered by active raid tab)
		Map<String, Integer> clogByPlayer = new LinkedHashMap<>();
		int clogTotal = 0;
		RaidType singleRaid = raidFilter == null ? null : raidFilter.getMatchingType();
		for (ClanSyncClient.ClanClogEntry e : clanClogEntries)
		{
			if (e == null || e.quantity <= 0)
			{
				continue;
			}
			RaidUniqueRegistry.UniqueMeta um = RaidUniqueRegistry.lookupById(e.itemId);
			if (um == null || (singleRaid != null && um.raidType != singleRaid))
			{
				continue;
			}
			String who = (e.rsn == null || e.rsn.trim().isEmpty()) ? "Member" : e.rsn.trim();
			if (who.contains(" "))
			{
				who = who.substring(0, who.indexOf(' '));
			}
			clogByPlayer.merge(who, e.quantity, Integer::sum);
			clogTotal += e.quantity;
		}

		// Live drops fallback / tracking for "Since last purple"
		DropPin lastClanPin = allDrops.isEmpty() ? null : allDrops.get(allDrops.size() - 1);
		int sinceClanKc = totalKc - (lastClanPin != null ? lastClanPin.cumKc : 0);

		Map<String, Integer> byPlayer = new LinkedHashMap<>(clogByPlayer);
		if (byPlayer.isEmpty())
		{
			for (DropPin dp : allDrops)
			{
				String who = dp.rec.getRecipient();
				if (who == null || who.isEmpty())
				{
					who = "Member";
				}
				if (who.contains(" "))
				{
					who = who.substring(0, who.indexOf(' '));
				}
				byPlayer.put(who, byPlayer.getOrDefault(who, 0) + 1);
			}
		}
		List<Map.Entry<String, Integer>> topList = new ArrayList<>(byPlayer.entrySet());
		topList.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));

		int clanPurples = Math.max(clogTotal, allDrops.size());

		// 2. KC-weighted clan average personal purple chance per raid (no double-counting team %)
		Map<String, double[]> memberProbAcc = new LinkedHashMap<>();
		for (RaidRecord r : effectiveRecords)
		{
			// For non-purple clan raids, ClanSyncClient sets recipient = submitter RSN
			String key = (r.getRecipient() == null ? "" : r.getRecipient().replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT));
			if (!key.isEmpty())
			{
				double[] acc = memberProbAcc.computeIfAbsent(key, k -> new double[2]);
				acc[0] += r.getEffectivePersonalProb();
				acc[1] += 1.0;
			}
		}

		double weightedProbSum = 0.0;
		int weightedKcSum = 0;
		List<int[]> luckBlocks = new ArrayList<>();
		List<Double> luckBlockProbs = new ArrayList<>();
		if (!clanKcByMember.isEmpty())
		{
			for (Map.Entry<String, Map<RaidType, Integer>> me : clanKcByMember.entrySet())
			{
				int mKc = 0;
				if (singleRaid != null)
				{
					mKc = me.getValue().getOrDefault(singleRaid, 0);
				}
				else
				{
					for (Integer v : me.getValue().values())
					{
						mKc += v == null ? 0 : Math.max(0, v);
					}
				}
				if (mKc <= 0)
				{
					continue;
				}
				double[] acc = memberProbAcc.get(me.getKey().replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT));
				double mAvgP = (acc != null && acc[1] > 0.0) ? (acc[0] / acc[1]) : avgPersonalProb;
				weightedProbSum += mKc * mAvgP;
				weightedKcSum += mKc;
				luckBlocks.add(new int[]{mKc});
				luckBlockProbs.add(mAvgP);
			}
		}

		double effClanExpected;
		double effWeightedAvgP;
		int effLuckTotalKc;
		if (weightedKcSum > 0)
		{
			effClanExpected = weightedProbSum;
			effWeightedAvgP = weightedProbSum / weightedKcSum;
			effLuckTotalKc = weightedKcSum;
		}
		else if (allTimeClanKc > totalKc)
		{
			effWeightedAvgP = avgPersonalProb;
			effClanExpected = sumPersonalProb + (allTimeClanKc - totalKc) * avgPersonalProb;
			effLuckTotalKc = allTimeClanKc;
		}
		else
		{
			effWeightedAvgP = avgPersonalProb;
			effClanExpected = sumPersonalProb;
			effLuckTotalKc = totalKc;
		}

		g.setColor(new Color(0xc0, 0x84, 0xfc));
		g.fillRect(lx, boxY + 10, 7, 7);
		drawShadowText(g, "CLAN PURPLES", lx + 11, boxY + 18, new Color(0xe9, 0xd5, 0xff), fontSmall, "left");

		double diffClan = clanPurples - effClanExpected;
		if (Math.abs(diffClan) < 0.05)
		{
			diffClan = 0.0;
		}
		String diffStr = (diffClan >= 0 ? "+" : "") + String.format(Locale.US, "%.1f", diffClan);
		Color diffCol = isFreshSynthetic ? new Color(0xc8, 0xc0, 0xb4) : (diffClan >= 0.0 ? new Color(0x4a, 0xde, 0x80) : new Color(0xf8, 0x71, 0x71));

		int numW = drawShadowText(g, String.valueOf(clanPurples), lx, boxY + 40, Color.WHITE, fontHero, "left");
		int maxClanRightX = boxX + boxW - 10;
		if (isFreshSynthetic)
		{
			drawShadowText(g, truncateToWidth(g.getFontMetrics(fontSmall), "/ N/A exp.", Math.max(0, maxClanRightX - (lx + numW + 6))), lx + numW + 6, boxY + 39, new Color(0xc8, 0xc0, 0xb4), fontSmall, "left");
			drawShadowText(g, truncateToWidth(g.getFontMetrics(fontSmall), "Complete a raid to calculate", Math.max(0, maxClanRightX - lx)), lx, boxY + 56, new Color(0xd8, 0xb4, 0xfe), fontSmall, "left");
		}
		else
		{
			FontMetrics sfmClan = g.getFontMetrics(fontSmall);
			String expClanTxt = truncateToWidth(sfmClan, String.format(Locale.US, "/ %.1f exp.", effClanExpected), Math.max(0, maxClanRightX - (lx + numW + 6)));
			int expW = drawShadowText(g, expClanTxt, lx + numW + 6, boxY + 39, new Color(0xc8, 0xc0, 0xb4), fontSmall, "left");
			String diffBadge = "(" + diffStr + ")";
			int diffX = lx + numW + 6 + expW + 5;
			if (diffX + sfmClan.stringWidth(diffBadge) <= maxClanRightX)
			{
				drawShadowText(g, diffBadge, diffX, boxY + 39, diffCol, fontSmall, "left");
			}
			drawShadowText(g, truncateToWidth(sfmClan, "Since last purple: " + sinceClanKc + " KC", Math.max(0, maxClanRightX - lx)), lx, boxY + 56, new Color(0xd8, 0xb4, 0xfe), fontSmall, "left");
		}

		g.setColor(new Color(255, 255, 255, 26));
		g.drawLine(boxX + 8, boxY + 63, boxX + boxW - 8, boxY + 63);

		int clanLuckPct;
		if (!isFreshSynthetic && effLuckTotalKc > 0)
		{
			double[] luckProbs = new double[effLuckTotalKc];
			if (!luckBlocks.isEmpty())
			{
				int pos = 0;
				for (int bi = 0; bi < luckBlocks.size(); bi++)
				{
					int cnt = luckBlocks.get(bi)[0];
					double bp = luckBlockProbs.get(bi);
					for (int j = 0; j < cnt && pos < luckProbs.length; j++)
					{
						luckProbs[pos++] = bp;
					}
				}
			}
			else
			{
				for (int i = 0; i < luckProbs.length; i++)
				{
					luckProbs[i] = effWeightedAvgP;
				}
			}
			clanLuckPct = (int) Math.round(PurpleProbabilityCalculator.computeMidPLuckPercentile(luckProbs, clanPurples));
		}
		else
		{
			clanLuckPct = 50;
		}
		Color pctCol = isFreshSynthetic ? new Color(0xc8, 0xc0, 0xb4) : (clanLuckPct >= 58 ? new Color(0x4a, 0xde, 0x80) : (clanLuckPct >= 42 ? new Color(0xe2, 0xd9, 0xc8) : new Color(0xf8, 0x71, 0x71)));
		int luckLblW = drawShadowText(g, "Clan Luck: ", lx, boxY + 78, new Color(0xc8, 0xc0, 0xb4), fontSmall, "left");
		int luckValW = drawShadowText(g, isFreshSynthetic ? "N/A" : (formatOrdinal(clanLuckPct) + " pct."), lx + luckLblW + 2, boxY + 78, pctCol, fontRegular, "left");
		String clanAvgTxt = isFreshSynthetic ? "Avg (w): N/A" : String.format(Locale.US, "Avg (w): %.2f%%", effWeightedAvgP * 100.0);
		int maxClanAvgW = Math.max(0, (boxX + boxW - 10) - (lx + luckLblW + 2 + luckValW + 6));
		drawShadowText(g, truncateToWidth(g.getFontMetrics(fontSmall), clanAvgTxt, maxClanAvgW), boxX + boxW - 10, boxY + 78, Color.WHITE, fontSmall, "right");

		StringBuilder topSb = new StringBuilder("Top: ");
		int lim = Math.min(3, topList.size());
		for (int i = 0; i < lim; i++)
		{
			if (i > 0)
			{
				topSb.append(", ");
			}
			topSb.append(topList.get(i).getKey()).append(" (").append(topList.get(i).getValue()).append(")");
		}
		if (topList.isEmpty())
		{
			topSb.append("no purples yet");
		}
		String topTxt = topSb.toString();
		g.setFont(fontSmall);
		FontMetrics tfm = g.getFontMetrics();
		int maxTopW = Math.max(40, boxW - 20);
		if (tfm.stringWidth(topTxt) > maxTopW)
		{
			while (topTxt.length() > 6 && tfm.stringWidth(topTxt + "..") > maxTopW)
			{
				topTxt = topTxt.substring(0, topTxt.length() - 1);
			}
			topTxt = topTxt + "..";
		}
		drawShadowText(g, topTxt, lx, boxY + 91, new Color(0xfe, 0xf0, 0x8a), fontSmall, "left");
	}

	private static List<RaidRecord> buildSyntheticEstimatedSeries(RaidType raidType, int knownGameKc)
	{
		List<RaidRecord> out = new ArrayList<>();
		int count = Math.max(1, knownGameKc);
		long nowMs = System.currentTimeMillis();
		long spanDays = Math.max(14L, Math.min(180L, count / 3L));
		long startMs = nowMs - spanDays * 86_400_000L;
		double defPersonal = PurpleProbabilityCalculator.getDefaultBaselinePersonalProb(raidType);
		double defTeam = raidType == RaidType.TFA ? (1.0 / 12.5) : (raidType == RaidType.TOB ? 0.11 : Math.min(0.55, defPersonal * 3.0));

		for (int i = 0; i < count; i++)
		{
			long ts = count == 1
				? nowMs
				: (startMs + (long) ((i / (double) Math.max(1, count - 1)) * (nowMs - startMs)));
			RaidRecord r = new RaidRecord(raidType, i + 1, ts, 3, 0, 0, 0, defTeam, defPersonal, false, -1, "", "", "", false);
			r.setDataSource(DataSource.ESTIMATED_DEFAULT);
			out.add(r);
		}
		return out;
	}
}

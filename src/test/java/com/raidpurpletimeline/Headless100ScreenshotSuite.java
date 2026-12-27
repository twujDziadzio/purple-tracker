package com.raidpurpletimeline;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import javax.swing.JPanel;

/**
 * Generates exactly 100 diverse, interesting review screenshots covering:
 * - Irregular multi-year timelines (1000 raids 1y ago -> 11m gap -> 500 now, 3y gap, bursts)
 * - Shared clan raids (2+ clanmates, mixed solo/duo, offline mates, non-clan randoms)
 * - Zoom sweep (1.0x -> 16.0x) and scroll sweep (0.0 -> 1.0)
 * - Dense clusters (up to 120 purples in 1 cluster!), extreme RSNs, 4-5 digit KC
 * - All 4 raids (CoX, ToB, ToA, TFA) + All Raids combined
 * - Narrow/standard/wide windows + sidebar accordion states
 */
public class Headless100ScreenshotSuite
{
	private static final long BASE_MS = 1765000000000L; // Dec 2025
	private static final long DAY = 86_400_000L;
	private static final int[] TFA_IDS = {34717, 34681, 34679, 34727, 34719};
	private static final String[] TFA_NAMES = {"Obligator (uncharged)", "Ascension crossbows", "Horn of Bran", "Zorya's tome (uncharged)", "Rondache"};
	private static final int[] COX_IDS = {21034, 21079, 21000, 21018, 21021, 21024, 21012, 21015, 21006, 20997, 21043, 21003};
	private static final int[] TOA_IDS = {25975, 26219, 25985, 27226, 27229, 27232, 27277};
	private static final int[] TOB_IDS = {22477, 22326, 22327, 22328, 22322, 22324, 22486};
	private static final String[] MATES = {"Kamyk", "Monomer", "Bohuze", "Prox", "Roman", "Elbflo", "Coolee", "Iron Bob", "Iron Joe", "WWWWWWWWWWWW"};

	public static void main(String[] args) throws Exception
	{
		System.setProperty("java.awt.headless", "true");
		File outDir = new File("C:/Users/bryja/.gemini/antigravity/brain/89062153-5d08-4314-8d06-44c874c12170/review_100");
		outDir.mkdirs();

		IconSpriteLoader icons = new IconSpriteLoader(null, new com.google.gson.Gson());
		Random rng = new Random(2026L);
		int shot = 0;

		CollectionLogStore tfaClog4 = clogOf("{\"drops\":[34719,1,34681,2,34679,4,34727,2]}");
		CollectionLogStore tfaClog5 = clogOf("{\"drops\":[34717,2,34719,2,34681,3,34679,5,34727,3]}");
		CollectionLogStore coxClog = clogOf("{\"drops\":[21034,5,21079,4,21000,2,21018,1,21021,2,21024,1,21012,1,21015,1,20997,1]}");
		CollectionLogStore toaClog = clogOf("{\"drops\":[25975,6,26219,5,25985,2,27226,1,27229,1,27232,1]}");
		CollectionLogStore tobClog = clogOf("{\"drops\":[22477,2,22326,1,22327,1,22328,1,22324,1]}");
		CollectionLogStore emptyClog = emptyClog();

		// Dataset A: Irregular 1000 raids 1y ago -> 11-month gap -> 500 raids now
		TimelineStore irreg = emptyStore();
		for (int i = 0; i < 1000; i++)
		{
			long ts = BASE_MS + (long) ((i / 999.0) * 30 * DAY);
			boolean drop = (i % 29 == 7);
			boolean mine = drop && (rng.nextInt(100) < 48);
			addTfa(irreg, i + 1, ts, drop, mine, rng);
		}
		for (int i = 0; i < 500; i++)
		{
			long ts = BASE_MS + 365 * DAY + (long) ((i / 499.0) * 30 * DAY);
			boolean drop = (i % 24 == 5);
			boolean mine = drop && (rng.nextInt(100) < 45);
			addTfa(irreg, 1001 + i, ts, drop, mine, rng);
		}

		// 001-016: Irregular 1000+500 zoom & scroll sweep
		double[][] zs = {
			{1.0, 0.0}, {1.2, 0.0}, {1.5, 0.0}, {1.8, 0.0}, {2.5, 0.0}, {4.0, 0.0}, {8.0, 0.0}, {16.0, 0.0},
			{4.0, 0.50}, {8.0, 0.50}, {16.0, 0.50},
			{2.5, 1.0}, {4.0, 1.0}, {8.0, 1.0}, {12.0, 1.0}, {16.0, 1.0}
		};
		for (double[] p : zs)
		{
			shot++;
			render(outDir, shot, "irreg_1000_gap_500", irreg, tfaClog5, icons, RaidFilter.TFA, ViewMode.PERSONAL, p[0], p[1], kc(88, 165, 1, 1500), "twujDziadzio", 1000, 580, null, null, null);
		}

		// 017-026: 3-year gap (50 raids Jan'23 -> 50 raids Jan'26)
		TimelineStore gap3y = emptyStore();
		for (int i = 0; i < 50; i++) addTfa(gap3y, i + 1, BASE_MS - 1095 * DAY + i * DAY / 2, i % 9 == 2, i % 18 == 2, rng);
		for (int i = 0; i < 50; i++) addTfa(gap3y, 51 + i, BASE_MS + i * DAY / 2, i % 8 == 3, i % 16 == 3, rng);
		for (double z : new double[]{1.0, 1.8, 4.0, 8.0, 16.0})
		{
			shot++;
			render(outDir, shot, "gap_3y_left", gap3y, tfaClog4, icons, RaidFilter.TFA, ViewMode.PERSONAL, z, 0.0, kc(88, 165, 1, 100), "twujDziadzio", 1000, 580, null, null, null);
			shot++;
			render(outDir, shot, "gap_3y_right", gap3y, tfaClog4, icons, RaidFilter.TFA, ViewMode.PERSONAL, z, 1.0, kc(88, 165, 1, 100), "twujDziadzio", 1000, 580, null, null, null);
		}

		// 027-034: 1 raid day 0 -> 1y gap -> 1000 raids in 1 week
		TimelineStore spike = emptyStore();
		addTfa(spike, 1, BASE_MS, true, true, rng);
		for (int i = 0; i < 1000; i++) addTfa(spike, 2 + i, BASE_MS + 365 * DAY + (long) ((i / 999.0) * 7 * DAY), i % 35 == 10, i % 70 == 10, rng);
		for (double[] p : new double[][]{{1.0, 0.0}, {2.0, 0.0}, {4.0, 0.0}, {16.0, 0.0}, {2.0, 1.0}, {4.0, 1.0}, {8.0, 1.0}, {16.0, 1.0}})
		{
			shot++;
			render(outDir, shot, "single_then_1000_spike", spike, tfaClog5, icons, RaidFilter.TFA, ViewMode.PERSONAL, p[0], p[1], kc(88, 165, 1, 1001), "twujDziadzio", 1000, 580, null, null, null);
		}

		// 035-044: Fresh, single, 2 raids (1s apart, 5m apart, 1y apart), identical 50 timestamps
		TimelineStore s0 = emptyStore();
		shot++; render(outDir, shot, "empty_tfa", s0, emptyClog, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kc(0, 0, 0, 0), "FreshPlayer", 1000, 580, null, null, null);
		shot++; render(outDir, shot, "empty_cox", s0, emptyClog, icons, RaidFilter.COX, ViewMode.PERSONAL, 1.0, 0.0, kc(0, 0, 0, 0), "FreshPlayer", 1000, 580, null, null, null);
		shot++; render(outDir, shot, "empty_toa", s0, emptyClog, icons, RaidFilter.TOA, ViewMode.PERSONAL, 1.0, 0.0, kc(0, 0, 0, 0), "FreshPlayer", 1000, 580, null, null, null);
		shot++; render(outDir, shot, "empty_tob", s0, emptyClog, icons, RaidFilter.TOB, ViewMode.PERSONAL, 1.0, 0.0, kc(0, 0, 0, 0), "FreshPlayer", 1000, 580, null, null, null);

		TimelineStore s1 = emptyStore();
		addTfa(s1, 422, BASE_MS, false, true, rng);
		shot++; render(outDir, shot, "single_raid_dry", s1, tfaClog4, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kc(88, 165, 1, 422), "twujDziadzio", 1000, 580, null, null, null);
		TimelineStore s1p = emptyStore();
		addTfa(s1p, 422, BASE_MS, true, true, rng);
		shot++; render(outDir, shot, "single_raid_purple", s1p, tfaClog4, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kc(88, 165, 1, 422), "twujDziadzio", 1000, 580, null, null, null);

		TimelineStore s2sec = emptyStore();
		addTfa(s2sec, 421, BASE_MS, false, true, rng);
		addTfa(s2sec, 422, BASE_MS + 1000L, false, true, rng);
		shot++; render(outDir, shot, "two_raids_1s_apart", s2sec, tfaClog4, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kc(88, 165, 1, 422), "twujDziadzio", 1000, 580, null, null, null);

		TimelineStore s2yr = emptyStore();
		addTfa(s2yr, 1, BASE_MS, true, true, rng);
		addTfa(s2yr, 2, BASE_MS + 365 * DAY, true, false, rng);
		shot++; render(outDir, shot, "two_raids_1y_apart", s2yr, tfaClog4, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kc(88, 165, 1, 2), "twujDziadzio", 1000, 580, null, null, null);
		shot++; render(outDir, shot, "two_raids_1y_mid_zoom", s2yr, tfaClog4, icons, RaidFilter.TFA, ViewMode.PERSONAL, 2.0, 0.5, kc(88, 165, 1, 2), "twujDziadzio", 1000, 580, null, null, null);

		TimelineStore sSame = emptyStore();
		for (int i = 0; i < 50; i++) addTfa(sSame, 100 + i, BASE_MS, i % 5 == 0, i % 10 == 0, rng);
		shot++; render(outDir, shot, "50_identical_ts", sSame, tfaClog5, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kc(88, 165, 1, 150), "twujDziadzio", 1000, 580, null, null, null);

		// 045-056: 3-digit cluster (120 purples!), 5-digit KC, 12-char W RSNs, 200 purples spread
		TimelineStore s120 = emptyStore();
		for (int i = 0; i < 120; i++) addTfa(s120, 10000 + i, BASE_MS + i * 1000L, true, true, rng);
		shot++; render(outDir, shot, "cluster_120_mine_5digit", s120, tfaClog5, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kc(88, 165, 1, 10120), "twujDziadzio", 1000, 580, null, null, null);
		shot++; render(outDir, shot, "cluster_120_zoom4x", s120, tfaClog5, icons, RaidFilter.TFA, ViewMode.PERSONAL, 4.0, 0.5, kc(88, 165, 1, 10120), "twujDziadzio", 1000, 580, null, null, null);

		TimelineStore s200 = emptyStore();
		for (int i = 0; i < 200; i++) addTfa(s200, 1000 + i, BASE_MS + i * DAY / 2, true, i % 2 == 0, rng);
		for (double[] p : new double[][]{{1.0, 0.0}, {1.79, 0.2}, {1.80, 0.2}, {3.5, 0.4}, {6.0, 0.7}, {12.0, 0.9}})
		{
			shot++;
			render(outDir, shot, "200_purples_spread", s200, tfaClog5, icons, RaidFilter.TFA, ViewMode.PERSONAL, p[0], p[1], kc(88, 165, 1, 1200), "WWWWWWWWWWWW", 1000, 580, null, null, null);
		}

		// Narrow & wide sizes for CoX 12-item Clog strip + TFA
		TimelineStore coxStore = buildRaidStore(RaidType.COX, 200, 26, COX_IDS, BASE_MS, 120, rng);
		TimelineStore toaStore = buildRaidStore(RaidType.TOA, 165, 22, TOA_IDS, BASE_MS, 90, rng);
		TimelineStore tobStore = buildRaidStore(RaidType.TOB, 140, 18, TOB_IDS, BASE_MS, 75, rng);
		shot++; render(outDir, shot, "cox_min_780x500", coxStore, coxClog, icons, RaidFilter.COX, ViewMode.PERSONAL, 1.0, 0.0, kc(200, 165, 140, 422), "twujDziadzio", 780, 500, null, null, null);
		shot++; render(outDir, shot, "cox_std_1000x580", coxStore, coxClog, icons, RaidFilter.COX, ViewMode.PERSONAL, 1.0, 0.0, kc(200, 165, 140, 422), "twujDziadzio", 1000, 580, null, null, null);
		shot++; render(outDir, shot, "cox_wide_1400x720", coxStore, coxClog, icons, RaidFilter.COX, ViewMode.PERSONAL, 1.0, 0.0, kc(200, 165, 140, 422), "twujDziadzio", 1400, 720, null, null, null);
		shot++; render(outDir, shot, "cox_zoom4x_mid", coxStore, coxClog, icons, RaidFilter.COX, ViewMode.PERSONAL, 4.0, 0.5, kc(200, 165, 140, 422), "twujDziadzio", 1000, 580, null, null, null);

		// 057-068: ToA, ToB, All Raids combined across zooms
		for (double z : new double[]{1.0, 2.5, 6.0})
		{
			shot++; render(outDir, shot, "toa_zoom", toaStore, toaClog, icons, RaidFilter.TOA, ViewMode.PERSONAL, z, 0.6, kc(200, 165, 140, 422), "twujDziadzio", 1000, 580, null, null, null);
			shot++; render(outDir, shot, "tob_zoom", tobStore, tobClog, icons, RaidFilter.TOB, ViewMode.PERSONAL, z, 0.6, kc(200, 165, 140, 422), "twujDziadzio", 1000, 580, null, null, null);
		}
		TimelineStore allStore = emptyStore();
		for (RaidRecord r : coxStore.getAllRecords()) allStore.addRecordDirect(r);
		for (RaidRecord r : toaStore.getAllRecords()) allStore.addRecordDirect(r);
		for (RaidRecord r : tobStore.getAllRecords()) allStore.addRecordDirect(r);
		for (RaidRecord r : s200.getAllRecords()) allStore.addRecordDirect(r);
		for (double[] p : new double[][]{{1.0, 0.0}, {2.0, 0.0}, {4.0, 0.4}, {8.0, 0.8}, {16.0, 1.0}, {1.0, 0.0}})
		{
			shot++;
			render(outDir, shot, "all_raids_combined", allStore, tfaClog5, icons, RaidFilter.ALL, ViewMode.PERSONAL, p[0], p[1], kc(200, 165, 140, 422), "twujDziadzio", shot == 68 ? 1280 : 860, shot == 68 ? 720 : 516, null, null, null);
		}

		// 069-084: Shared Clan Raids (2 mates same raid, staggered ts, 10 members, irregular clan history)
		List<RaidRecord> clanShared = new ArrayList<>();
		List<ClanSyncClient.ClanClogEntry> clanClog = new ArrayList<>();
		Map<String, Map<RaidType, Integer>> clanKc = new LinkedHashMap<>();
		String[] clanNames = {"twujDziadzio", "Kamyk", "Monomer", "Iron Bob", "Iron Joe", "Bohuze", "Prox", "Roman", "Elbflo", "Coolee"};
		for (int m = 0; m < clanNames.length; m++)
		{
			clanKc.put(clanNames[m], kc(120 + m * 20, 90 + m * 10, 40 + m * 5, 200 + m * 60));
			for (int j = 0; j < 4; j++)
			{
				clanClog.add(new ClanSyncClient.ClanClogEntry(clanNames[m], TFA_IDS[(m + j) % TFA_IDS.length], 1 + (m % 3)));
				clanClog.add(new ClanSyncClient.ClanClogEntry(clanNames[m], COX_IDS[(m + j) % COX_IDS.length], 1 + (j % 2)));
			}
		}
		// Irregular clan burst: 250 raids a year ago, 10-month gap, 250 raids now
		for (int i = 0; i < 250; i++)
		{
			long ts = BASE_MS + (long) ((i / 249.0) * 25 * DAY);
			String who = clanNames[i % clanNames.length];
			boolean drop = (i % 12 == 2);
			clanShared.add(new RaidRecord(RaidType.TFA, 100 + i, ts, 3, 290, 660, 0, 0.075, 0.029 + (i % 5) * 0.002, drop, drop ? TFA_IDS[i % 5] : 0, drop ? "ascension" : "", drop ? TFA_NAMES[i % 5] : "", who, "twujDziadzio".equals(who)));
		}
		for (int i = 0; i < 250; i++)
		{
			long ts = BASE_MS + 320 * DAY + (long) ((i / 249.0) * 25 * DAY);
			String who = clanNames[(i + 3) % clanNames.length];
			boolean drop = (i % 10 == 4);
			clanShared.add(new RaidRecord(RaidType.TFA, 350 + i, ts, 3, 300, 660, 0, 0.076, 0.032 + (i % 4) * 0.003, drop, drop ? TFA_IDS[i % 5] : 0, drop ? "horn" : "", drop ? TFA_NAMES[i % 5] : "", who, "twujDziadzio".equals(who)));
		}
		for (double[] p : new double[][]{
			{1.0, 0.0}, {2.0, 0.0}, {4.0, 0.0}, {8.0, 0.0}, {16.0, 0.0},
			{4.0, 0.5}, {8.0, 0.5},
			{2.0, 1.0}, {4.0, 1.0}, {8.0, 1.0}, {16.0, 1.0}
		})
		{
			shot++;
			render(outDir, shot, "clan_irreg_shared", s0, tfaClog5, icons, RaidFilter.TFA, ViewMode.CLAN, p[0], p[1], kc(88, 165, 1, 422), "twujDziadzio", 1000, 580, clanShared, clanClog, clanKc);
		}
		shot++; render(outDir, shot, "clan_wide_1400", s0, tfaClog5, icons, RaidFilter.TFA, ViewMode.CLAN, 1.0, 0.0, kc(88, 165, 1, 422), "twujDziadzio", 1400, 720, clanShared, clanClog, clanKc);
		shot++; render(outDir, shot, "clan_min_780x500", s0, tfaClog5, icons, RaidFilter.TFA, ViewMode.CLAN, 1.0, 0.0, kc(88, 165, 1, 422), "twujDziadzio", 780, 500, clanShared, clanClog, clanKc);
		shot++; render(outDir, shot, "clan_cox_grid", s0, coxClog, icons, RaidFilter.COX, ViewMode.CLAN, 1.0, 0.0, kc(200, 165, 140, 422), "twujDziadzio", 1000, 580, coxStore.getAllRecords(), clanClog, clanKc);
		shot++; render(outDir, shot, "clan_all_tab", s0, tfaClog5, icons, RaidFilter.ALL, ViewMode.CLAN, 1.0, 0.0, kc(200, 165, 140, 422), "twujDziadzio", 1000, 580, clanShared, clanClog, clanKc);
		shot++; render(outDir, shot, "clan_empty_locked", s0, emptyClog, icons, RaidFilter.TFA, ViewMode.CLAN, 1.0, 0.0, kc(0, 0, 0, 0), "FreshPlayer", 1000, 580, null, null, null);

		// 085-092: Adjacent dense bursts & corner collisions
		TimelineStore adj = emptyStore();
		for (int g = 0; g < 6; g++)
		{
			long dayTs = BASE_MS + g * DAY;
			for (int j = 0; j < 8; j++)
			{
				boolean mine = (j < 4);
				addTfa(adj, 900 + g * 8 + j, dayTs + j * 1200L, true, mine, rng);
			}
		}
		for (double[] p : new double[][]{{1.0, 0.0}, {2.0, 0.0}, {4.0, 0.3}, {8.0, 0.6}, {12.0, 0.9}, {16.0, 1.0}})
		{
			shot++;
			render(outDir, shot, "dense_adjacent_clusters", adj, tfaClog5, icons, RaidFilter.TFA, ViewMode.PERSONAL, p[0], p[1], kc(88, 165, 1, 950), "twujDziadzio", 1000, 580, null, null, null);
		}
		shot++; render(outDir, shot, "dense_min_780x500", adj, tfaClog5, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kc(88, 165, 1, 950), "twujDziadzio", 780, 500, null, null, null);
		shot++; render(outDir, shot, "dense_std_1000x580", adj, tfaClog5, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kc(88, 165, 1, 950), "twujDziadzio", 1000, 580, null, null, null);

		// 093-100: Sidebar accordion variants (collapsed, expanded dry, expanded mine purple, expanded seen, missing dur/players, 5-digit KC, long names, empty)
		String[] sideCases = {"collapsed", "exp_dry", "exp_mine_purple", "exp_seen_purple", "exp_missing_data", "exp_5digit_kc", "exp_long_party", "empty_sidebar"};
		for (String sc : sideCases)
		{
			shot++;
			saveSidebarCase(new File(outDir, String.format("%03d_sidebar_%s.png", shot, sc)), sc, tfaClog5, icons);
		}

		System.out.println("[Headless100ScreenshotSuite] Generated " + shot + " screenshots in: " + outDir.getAbsolutePath());
	}

	private static void addTfa(TimelineStore st, int kc, long ts, boolean drop, boolean mine, Random rng)
	{
		int idx = rng.nextInt(TFA_IDS.length);
		int iid = drop ? TFA_IDS[idx] : 0;
		RaidUniqueRegistry.UniqueMeta um = drop ? RaidUniqueRegistry.lookupById(iid) : null;
		RaidRecord rec = new RaidRecord(
			RaidType.TFA, kc, ts, 3, 280 + rng.nextInt(50), 660, 0,
			0.0754, 0.030 + rng.nextDouble() * 0.008,
			drop, iid, um != null ? um.iconKey : "", drop ? TFA_NAMES[idx] : "",
			mine ? "twujDziadzio" : MATES[rng.nextInt(MATES.length)], mine
		);
		rec.setDurationSec(1140 + rng.nextInt(180));
		st.addRecordDirect(rec);
	}

	private static TimelineStore buildRaidStore(RaidType rt, int n, int drops, int[] ids, long startMs, int spanDays, Random rng) throws Exception
	{
		TimelineStore st = emptyStore();
		int step = Math.max(1, n / Math.max(1, drops));
		for (int i = 0; i < n; i++)
		{
			long ts = startMs + (long) ((i / (double) Math.max(1, n - 1)) * spanDays * DAY);
			boolean isDrop = (i % step == 2);
			boolean mine = isDrop && (rng.nextInt(100) < 50);
			int iid = isDrop ? ids[rng.nextInt(ids.length)] : 0;
			RaidUniqueRegistry.UniqueMeta um = isDrop ? RaidUniqueRegistry.lookupById(iid) : null;
			double pBase = PurpleProbabilityCalculator.getDefaultBaselinePersonalProb(rt);
			RaidRecord rec = new RaidRecord(
				rt, i + 1, ts, 3, 30000, 90000, 0,
				Math.min(0.55, pBase * 3.0), pBase * (0.85 + rng.nextDouble() * 0.35),
				isDrop, iid, um != null ? um.iconKey : "", um != null ? um.canonicalName : "",
				mine ? "twujDziadzio" : MATES[rng.nextInt(MATES.length)], mine
			);
			rec.setDurationSec(1320 + rng.nextInt(240));
			st.addRecordDirect(rec);
		}
		return st;
	}

	private static void render(
		File outDir, int idx, String tag, TimelineStore store, CollectionLogStore clog, IconSpriteLoader icons,
		RaidFilter filter, ViewMode mode, double zoom, double scroll, Map<RaidType, Integer> kcByType,
		String playerName, int w, int h,
		List<RaidRecord> clanLive, List<ClanSyncClient.ClanClogEntry> clanClog,
		Map<String, Map<RaidType, Integer>> clanKcByMember) throws Exception
	{
		TimelineChartRenderer renderer = new TimelineChartRenderer(icons, clog);
		renderer.setGameKcProvider(rt -> kcByType.getOrDefault(rt, 0));
		PurpleTimelineDashboardView dv = new PurpleTimelineDashboardView(store, clog, icons, renderer, playerName);
		dv.setGameKcProvider(rt -> kcByType.getOrDefault(rt, 0));

		if (clanLive != null)
		{
			ClanSyncClient noOp = new ClanSyncClient(new okhttp3.OkHttpClient(), new com.google.gson.Gson())
			{
				@Override
				public CompletableFuture<GroupInfo> fetchGroupMembersAsync(String ep, String gc)
				{
					return CompletableFuture.completedFuture(new GroupInfo(gc, new ArrayList<>(clanKcByMember.keySet())));
				}
			};
			dv.setGroupConfigSupplier(() -> "qa-100", () -> "https://invalid.local", noOp);
			Map<RaidType, Integer> totals = new EnumMap<>(RaidType.class);
			for (Map<RaidType, Integer> m : clanKcByMember.values())
			{
				for (Map.Entry<RaidType, Integer> e : m.entrySet()) totals.merge(e.getKey(), e.getValue(), Integer::sum);
			}
			renderer.setClanKcTotals(totals);
			renderer.setClanClogData(clanClog, clanKcByMember);
			setField(dv, "cachedClanClog", clanClog);
			setField(dv, "cachedClanKcByMember", clanKcByMember);
			@SuppressWarnings("unchecked")
			Map<RaidFilter, List<RaidRecord>> map = (Map<RaidFilter, List<RaidRecord>>) getField(dv, "clanRecordsByFilter");
			map.put(filter, clanLive);
			@SuppressWarnings("unchecked")
			Map<RaidFilter, Long> tsMap = (Map<RaidFilter, Long>) getField(dv, "clanRecordsFetchedAt");
			tsMap.put(filter, System.currentTimeMillis());
		}

		dv.setActiveRaidFilter(filter);
		dv.setViewMode(mode);
		dv.setZoomLevel(zoom);
		dv.setScrollOffset01(scroll);
		File out = new File(outDir, String.format("%03d_%s_z%.1f_s%.1f.png", idx, tag, zoom, scroll));
		savePanel(out, dv, w, h);
	}

	private static void saveSidebarCase(File outFile, String sc, CollectionLogStore clog, IconSpriteLoader icons) throws Exception
	{
		TimelineStore st = emptyStore();
		RaidRecord target = null;
		if (!"empty_sidebar".equals(sc))
		{
			RaidRecord dry = new RaidRecord(RaidType.TFA, 421, BASE_MS, 3, 301, 654, 0, 0.07474, 0.0344, false, 0, "", "", "twujDziadzio", true);
			dry.setDurationSec(1345);
			dry.setPlayers(Arrays.asList("twujDziadzio", "Kamyk", "Monomer"));
			RaidRecord mine = new RaidRecord(RaidType.TFA, 422, BASE_MS + 1800_000L, 3, 273, 680, 0, 0.07771, 0.0312, true, 34681, "ascension", "Ascension crossbows", "twujDziadzio", true);
			mine.setDurationSec(1198);
			mine.setPlayers(Arrays.asList("twujDziadzio", "Kamyk", "Monomer"));
			RaidRecord seen = new RaidRecord(RaidType.TFA, 423, BASE_MS + 3600_000L, 4, 210, 690, 0, 0.0788, 0.0240, true, 34679, "horn", "Horn of Bran", "Kamyk", false);
			seen.setDurationSec(1402);
			RaidRecord miss = new RaidRecord(RaidType.COX, 88, BASE_MS + 5400_000L, 3, 0, 0, 0, 0.11, 0.036, false, 0, "", "", "twujDziadzio", true);
			RaidRecord big = new RaidRecord(RaidType.TOA, 12345, BASE_MS + 7200_000L, 8, 25000, 200000, 400, 0.45, 0.056, true, 27277, "shadow", "Tumeken's shadow (uncharged)", "Prox", false);
			big.setDurationSec(3723);
			big.setPlayers(Arrays.asList("Prox", "Iron Bob", "Iron Joe", "Kamyk", "Monomer", "Bohuze", "Elbflo", "Roman"));
			st.addRecordDirect(dry);
			st.addRecordDirect(mine);
			st.addRecordDirect(seen);
			st.addRecordDirect(miss);
			st.addRecordDirect(big);
			if ("exp_dry".equals(sc)) target = dry;
			else if ("exp_mine_purple".equals(sc)) target = mine;
			else if ("exp_seen_purple".equals(sc)) target = seen;
			else if ("exp_missing_data".equals(sc)) target = miss;
			else if ("exp_5digit_kc".equals(sc) || "exp_long_party".equals(sc)) target = big;
		}
		PurpleTimelineDashboardView dv = new PurpleTimelineDashboardView(st, clog, icons, new TimelineChartRenderer(icons, clog), "twujDziadzio");
		PurpleTimelinePanel panel = new PurpleTimelinePanel(st, icons, dv);
		if (target != null)
		{
			setField(panel, "expandedKey", target.getRaidType().name() + "#" + target.getGameKc() + "@" + target.getTimestampMs());
			panel.rebuildHistoryList();
		}
		savePanel(outFile, panel, 246, 380);
	}

	private static void savePanel(File outFile, JPanel panel, int w, int h) throws Exception
	{
		panel.setSize(w, h);
		panel.setPreferredSize(new Dimension(w, h));
		layoutTree(panel);
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(new Color(0x1f, 0x1a, 0x14));
		g.fillRect(0, 0, w, h);
		panel.printAll(g);
		g.dispose();
		ImageIO.write(img, "png", outFile);
	}

	private static void layoutTree(java.awt.Component c)
	{
		c.doLayout();
		if (c instanceof java.awt.Container)
		{
			for (java.awt.Component child : ((java.awt.Container) c).getComponents()) layoutTree(child);
		}
	}

	private static void setField(Object obj, String name, Object val) throws Exception
	{
		Field f = obj.getClass().getDeclaredField(name);
		f.setAccessible(true);
		f.set(obj, val);
	}

	private static Object getField(Object obj, String name) throws Exception
	{
		Field f = obj.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(obj);
	}

	private static TimelineStore emptyStore() throws Exception
	{
		File f = Files.createTempFile("rpt_100_", ".json").toFile();
		f.deleteOnExit();
		Files.deleteIfExists(f.toPath());
		return new TimelineStore(f, false, new com.google.gson.Gson());
	}

	private static CollectionLogStore emptyClog() throws Exception
	{
		File f = Files.createTempFile("rpt_100c_", ".json").toFile();
		f.deleteOnExit();
		Files.deleteIfExists(f.toPath());
		return new CollectionLogStore(f, new com.google.gson.Gson());
	}

	private static CollectionLogStore clogOf(String json) throws Exception
	{
		CollectionLogStore cs = emptyClog();
		cs.bootstrapFromLootTrackerJson(json);
		return cs;
	}

	private static Map<RaidType, Integer> kc(int cox, int toa, int tob, int tfa)
	{
		Map<RaidType, Integer> m = new EnumMap<>(RaidType.class);
		m.put(RaidType.COX, cox);
		m.put(RaidType.TOA, toa);
		m.put(RaidType.TOB, tob);
		m.put(RaidType.TFA, tfa);
		return m;
	}
}

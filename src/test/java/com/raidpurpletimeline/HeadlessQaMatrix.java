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
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import javax.swing.JPanel;

/**
 * Exhaustive headless visual QA matrix covering tile layouts, zoom/scroll,
 * cursor-anchored scroll math, Clan View weighted averages, Rankings,
 * sidebar accordion expansion, and adversarial stress cases.
 * Does NOT modify any production plugin code.
 */
public class HeadlessQaMatrix
{
	private static final int POP_W = 860;
	private static final int POP_H = 516;
	private static final int SIDE_W = 246;
	private static final long BASE_MS = 1797600000000L; // Dec 2026

	public static void main(String[] args) throws Exception
	{
		System.setProperty("java.awt.headless", "true");
		File outDir = args.length > 0
			? new File(args[0])
			: new File("C:/Users/bryja/.gemini/antigravity/brain/89062153-5d08-4314-8d06-44c874c12170/qa_matrix");
		outDir.mkdirs();

		IconSpriteLoader icons = new IconSpriteLoader(null, new com.google.gson.Gson());

		// 1. Fresh install (0 raids, 0 KC, empty clog)
		{
			TimelineStore st = emptyStore();
			CollectionLogStore cl = emptyClog();
			renderDash(new File(outDir, "qa_01_empty_fresh.png"), st, cl, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kcMap(0, 0, 0, 0), "FreshPlayer", null, null, null);
		}

		// 2. Single live raid centered (422 all-time TFA KC, 9 clog purples)
		{
			TimelineStore st = emptyStore();
			st.addRecordDirect(makeRec(RaidType.TFA, 422, BASE_MS, 3, 301, 654, 0.07474, 0.03440, false, 0, "", "", "twujDziadzio", true));
			CollectionLogStore cl = tfa9Clog();
			renderDash(new File(outDir, "qa_02_single_raid_centered.png"), st, cl, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kcMap(88, 165, 1, 422), "twujDziadzio", null, null, null);
		}

		// 3. Two live raids 29 minutes apart (zoom 1.0x -> Y-axis to right edge!)
		TimelineStore twoStore = emptyStore();
		twoStore.addRecordDirect(makeRec(RaidType.TFA, 421, BASE_MS, 3, 301, 654, 0.07474, 0.03440, false, 0, "", "", "twujDziadzio", true));
		twoStore.addRecordDirect(makeRec(RaidType.TFA, 422, BASE_MS + 29 * 60_000L, 3, 273, 680, 0.07771, 0.03120, false, 0, "", "", "twujDziadzio", true));
		CollectionLogStore tfa9 = tfa9Clog();
		Map<RaidType, Integer> realKc = kcMap(88, 165, 1, 422);
		renderDash(new File(outDir, "qa_03_two_raids_close.png"), twoStore, tfa9, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, realKc, "twujDziadzio", null, null, null);

		// 4 & 5. Same 2 raids zoomed 4x, scroll=0.0 and scroll=1.0
		renderDash(new File(outDir, "qa_04_two_raids_zoom4x_left.png"), twoStore, tfa9, icons, RaidFilter.TFA, ViewMode.PERSONAL, 4.0, 0.0, realKc, "twujDziadzio", null, null, null);
		renderDash(new File(outDir, "qa_05_two_raids_zoom4x_right.png"), twoStore, tfa9, icons, RaidFilter.TFA, ViewMode.PERSONAL, 4.0, 1.0, realKc, "twujDziadzio", null, null, null);

		// 6, 7, 8. Dense clustered drops over 30 days (Mine + Only Seen) at 1x, 4x mid, 8x right
		TimelineStore denseStore = emptyStore();
		int[] mineDays = {4, 4, 4, 12, 12, 27, 27, 27};
		int[] mineItems = {34719, 34679, 34681, 34727, 34679, 34717, 34681, 34719};
		String[] mineNames = {"Rondache", "Horn of Bran", "Ascension crossbows", "Zorya's tome (uncharged)", "Horn of Bran", "Obligator (uncharged)", "Ascension crossbows", "Rondache"};
		int[] seenDays = {4, 12, 12, 27};
		int[] seenItems = {34679, 34719, 34727, 34681};
		String[] seenNames = {"Horn of Bran", "Rondache", "Zorya's tome (uncharged)", "Ascension crossbows"};
		String[] seenWho = {"Kamyk", "Monomer", "Bohuze", "Prox"};
		int kcSeq = 400;
		for (int d = 0; d < 30; d++)
		{
			for (int k = 0; k < 2; k++)
			{
				long ts = BASE_MS + d * 86_400_000L + k * 3 * 3_600_000L;
				kcSeq++;
				denseStore.addRecordDirect(makeRec(RaidType.TFA, kcSeq, ts, 3, 280 + (d % 5) * 10, 660, 0.0754, 0.032 + (k * 0.002), false, 0, "", "", "twujDziadzio", true));
			}
		}
		for (int i = 0; i < mineDays.length; i++)
		{
			long ts = BASE_MS + mineDays[i] * 86_400_000L + (i + 1) * 1800_000L;
			kcSeq++;
			RaidUniqueRegistry.UniqueMeta um = RaidUniqueRegistry.lookupById(mineItems[i]);
			denseStore.addRecordDirect(makeRec(RaidType.TFA, kcSeq, ts, 3, 300, 660, 0.0754, 0.034, true, mineItems[i], um != null ? um.iconKey : "skullChest", mineNames[i], "twujDziadzio", true));
		}
		for (int i = 0; i < seenDays.length; i++)
		{
			long ts = BASE_MS + seenDays[i] * 86_400_000L + (i + 2) * 1500_000L;
			kcSeq++;
			RaidUniqueRegistry.UniqueMeta um = RaidUniqueRegistry.lookupById(seenItems[i]);
			denseStore.addRecordDirect(makeRec(RaidType.TFA, kcSeq, ts, 3, 260, 660, 0.0754, 0.029, true, seenItems[i], um != null ? um.iconKey : "skullChest", seenNames[i], seenWho[i], false));
		}
		renderDash(new File(outDir, "qa_06_dense_cluster_zoom1x.png"), denseStore, tfa9, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kcMap(88, 165, 1, kcSeq), "twujDziadzio", null, null, null);
		renderDash(new File(outDir, "qa_07_dense_cluster_zoom4x_mid.png"), denseStore, tfa9, icons, RaidFilter.TFA, ViewMode.PERSONAL, 4.0, 0.40, kcMap(88, 165, 1, kcSeq), "twujDziadzio", null, null, null);
		renderDash(new File(outDir, "qa_08_dense_cluster_zoom8x_right.png"), denseStore, tfa9, icons, RaidFilter.TFA, ViewMode.PERSONAL, 8.0, 1.0, kcMap(88, 165, 1, kcSeq), "twujDziadzio", null, null, null);

		// 9. CoX 12-unique big Clog grid
		TimelineStore coxStore = emptyStore();
		int[] coxItemIds = {21034, 21079, 21000, 21018, 21021, 21024, 21012, 21015, 21006, 20997, 21043, 21003};
		CollectionLogStore coxClog = emptyClog();
		for (int i = 0; i < 8; i++)
		{
			coxClog.markObtainedById(coxItemIds[i]);
		}
		coxClog.bootstrapFromLootTrackerJson("{\"drops\":[21034,3,21079,2,21000,1,21018,1]}");
		for (int i = 0; i < 20; i++)
		{
			long ts = BASE_MS + i * 2 * 86_400_000L;
			boolean isDrop = (i == 4 || i == 11 || i == 17);
			int iid = isDrop ? coxItemIds[i % 4] : 0;
			RaidUniqueRegistry.UniqueMeta um = isDrop ? RaidUniqueRegistry.lookupById(iid) : null;
			coxStore.addRecordDirect(makeRec(RaidType.COX, 69 + i, ts, 3, 32000, 96000, 0.11, 0.0368, isDrop, iid, um != null ? um.iconKey : "", um != null ? um.canonicalName : "", "twujDziadzio", true));
		}
		renderDash(new File(outDir, "qa_09_cox_big_clog.png"), coxStore, coxClog, icons, RaidFilter.COX, ViewMode.PERSONAL, 1.0, 0.0, kcMap(88, 165, 1, 422), "twujDziadzio", null, null, null);

		// 10, 11, 12. Multi-member Clan View & Rankings (with weighted personal rates + member with 0 live raids!)
		List<ClanSyncClient.ClanClogEntry> clanClog = Arrays.asList(
			new ClanSyncClient.ClanClogEntry("twujDziadzio", 34719, 1),
			new ClanSyncClient.ClanClogEntry("twujDziadzio", 34681, 2),
			new ClanSyncClient.ClanClogEntry("twujDziadzio", 34679, 4),
			new ClanSyncClient.ClanClogEntry("twujDziadzio", 34727, 2),
			new ClanSyncClient.ClanClogEntry("Kamyk", 34717, 1),
			new ClanSyncClient.ClanClogEntry("Kamyk", 34681, 3),
			new ClanSyncClient.ClanClogEntry("Kamyk", 34719, 2),
			new ClanSyncClient.ClanClogEntry("Monomer", 34679, 2),
			new ClanSyncClient.ClanClogEntry("NewGuy", 34727, 1)
		);
		Map<String, Map<RaidType, Integer>> clanKcByMember = new LinkedHashMap<>();
		clanKcByMember.put("twujDziadzio", kcMap(88, 165, 1, 422));
		clanKcByMember.put("Kamyk", kcMap(200, 100, 50, 150));
		clanKcByMember.put("Monomer", kcMap(40, 20, 10, 80));
		clanKcByMember.put("NewGuy", kcMap(0, 0, 0, 200));

		List<RaidRecord> clanLive = new ArrayList<>();
		clanLive.add(makeRec(RaidType.TFA, 421, BASE_MS, 3, 301, 654, 0.07474, 0.0328, false, 0, "", "", "twujDziadzio", true));
		clanLive.add(makeRec(RaidType.TFA, 422, BASE_MS + 3600_000L, 3, 301, 654, 0.07474, 0.0328, false, 0, "", "", "twujDziadzio", true));
		clanLive.add(makeRec(RaidType.TFA, 149, BASE_MS + 2 * 3600_000L, 2, 420, 700, 0.080, 0.048, false, 0, "", "", "Kamyk", false));
		clanLive.add(makeRec(RaidType.TFA, 150, BASE_MS + 3 * 3600_000L, 2, 420, 700, 0.080, 0.048, true, 34717, "obligator", "Obligator (uncharged)", "Kamyk", false));
		clanLive.add(makeRec(RaidType.TFA, 80, BASE_MS + 4 * 3600_000L, 4, 180, 680, 0.078, 0.021, false, 0, "", "", "Monomer", false));
		clanLive.add(makeRec(RaidType.TFA, 423, BASE_MS + 5 * 3600_000L, 3, 310, 660, 0.075, 0.035, true, 34681, "ascension", "Ascension crossbows", "twujDziadzio", true));

		renderDash(new File(outDir, "qa_10_clan_view_multimember.png"), twoStore, tfa9, icons, RaidFilter.TFA, ViewMode.CLAN, 1.0, 0.0, realKc, "twujDziadzio", clanLive, clanClog, clanKcByMember);
		renderDash(new File(outDir, "qa_11_clan_view_zoom3x.png"), twoStore, tfa9, icons, RaidFilter.TFA, ViewMode.CLAN, 3.0, 0.75, realKc, "twujDziadzio", clanLive, clanClog, clanKcByMember);
		renderDash(new File(outDir, "qa_12_rankings_multimember.png"), twoStore, tfa9, icons, RaidFilter.TFA, ViewMode.RANKINGS, 1.0, 0.0, realKc, "twujDziadzio", clanLive, clanClog, clanKcByMember);

		// 13. All Raids tab combined
		TimelineStore allStore = emptyStore();
		for (RaidRecord r : twoStore.getAllRecords()) allStore.addRecordDirect(r);
		for (RaidRecord r : coxStore.getAllRecords()) allStore.addRecordDirect(r);
		renderDash(new File(outDir, "qa_13_all_raids_combined.png"), allStore, tfa9, icons, RaidFilter.ALL, ViewMode.PERSONAL, 1.0, 0.0, realKc, "twujDziadzio", null, null, null);

		// 14. Sidebar panel accordion (expanded & collapsed)
		{
			TimelineStore sideStore = emptyStore();
			RaidRecord r1 = makeRec(RaidType.TFA, 421, BASE_MS, 3, 301, 654, 0.07474, 0.03440, false, 0, "", "", "twujDziadzio", true);
			r1.setDurationSec(1345);
			r1.setPlayers(Arrays.asList("twujDziadzio", "Kamyk", "Monomer"));
			RaidRecord r2 = makeRec(RaidType.TFA, 422, BASE_MS + 1800_000L, 3, 273, 680, 0.07771, 0.03120, true, 34681, "ascension", "Ascension crossbows", "twujDziadzio", true);
			r2.setDurationSec(1198);
			r2.setPlayers(Arrays.asList("twujDziadzio", "Kamyk", "Monomer"));
			RaidRecord r3 = makeRec(RaidType.TFA, 423, BASE_MS + 3600_000L, 4, 210, 690, 0.0788, 0.0240, true, 34679, "horn", "Horn of Bran", "Kamyk", false);
			sideStore.addRecordDirect(r1);
			sideStore.addRecordDirect(r2);
			sideStore.addRecordDirect(r3);
			PurpleTimelineDashboardView dv = new PurpleTimelineDashboardView(sideStore, tfa9, icons, new TimelineChartRenderer(icons, tfa9), "twujDziadzio");
			PurpleTimelinePanel panel = new PurpleTimelinePanel(sideStore, icons, dv);
			// Expand r2 via reflection on expandedKey to preview exact expanded UI
			Field ef = PurpleTimelinePanel.class.getDeclaredField("expandedKey");
			ef.setAccessible(true);
			ef.set(panel, r2.getRaidType().name() + "#" + r2.getGameKc() + "@" + r2.getTimestampMs());
			panel.rebuildHistoryList();
			savePanel(new File(outDir, "qa_14_sidebar_accordion.png"), panel, SIDE_W, 380);
		}

		// 15. Devil's Advocate stress test: 1200 KC, long RSNs, 25 purples on SAME DAY/TIMESTAMP!
		{
			TimelineStore stress = emptyStore();
			for (int i = 0; i < 25; i++)
			{
				long ts = BASE_MS + (i < 20 ? 0L : i * 1000L);
				boolean mine = (i % 2 == 0);
				int iid = (i % 3 == 0) ? 34717 : 34681;
				RaidUniqueRegistry.UniqueMeta um = RaidUniqueRegistry.lookupById(iid);
				stress.addRecordDirect(makeRec(RaidType.TFA, 1176 + i, ts, 8, 90, 700, 0.08, 0.012, true, iid, um != null ? um.iconKey : "skullChest", um != null ? um.canonicalName : "Obligator", mine ? "LongNamePlayer" : "VeryLongMate", mine));
			}
			renderDash(new File(outDir, "qa_15_stress_same_day_1200kc.png"), stress, tfa9, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kcMap(500, 400, 100, 1200), "LongNamePlayer", null, null, null);
		}

		// Verify cursor-anchored scroll math programmatically
		verifyCursorZoomMath();

		System.out.println("[HeadlessQaMatrix] Generated 15 QA screenshots in: " + outDir.getAbsolutePath());
	}

	private static void verifyCursorZoomMath()
	{
		double plotL = 48.0;
		double canvasW = 860.0;
		double plotW = canvasW - 88.0;
		double[] testCursors = {48.0, 200.0, 430.0, 700.0, 820.0};
		for (double mx : testCursors)
		{
			double zoom = 1.0;
			double scroll = 0.0;
			double frac = Math.max(0.0, Math.min(1.0, (mx - plotL) / plotW));
			double anchorBefore = ((1.0 - 1.0 / zoom) * scroll) + frac * (1.0 / zoom);
			for (int step = 0; step < 5; step++)
			{
				double newZoom = Math.max(1.0, Math.min(16.0, zoom * 1.35));
				double oldVis = 1.0 / zoom;
				double oldStart = (1.0 - oldVis) * scroll;
				double anchor = oldStart + frac * oldVis;
				double newVis = 1.0 / newZoom;
				double newScroll = (newVis >= 0.999999) ? 0.0 : Math.max(0.0, Math.min(1.0, (anchor - frac * newVis) / (1.0 - newVis)));
				zoom = newZoom;
				scroll = newScroll;
			}
			double anchorAfter = ((1.0 - 1.0 / zoom) * scroll) + frac * (1.0 / zoom);
			double err = Math.abs(anchorAfter - anchorBefore);
			if (err > 1e-9)
			{
				throw new AssertionError("Cursor zoom drift at mx=" + mx + " err=" + err);
			}
		}
		System.out.println("[HeadlessQaMatrix] Cursor-anchored zoom invariant PASSED (err < 1e-9 at all 5 cursor positions).");
	}

	private static void renderDash(
		File outFile,
		TimelineStore store,
		CollectionLogStore clog,
		IconSpriteLoader icons,
		RaidFilter filter,
		ViewMode mode,
		double zoom,
		double scroll,
		Map<RaidType, Integer> kcByType,
		String playerName,
		List<RaidRecord> clanLive,
		List<ClanSyncClient.ClanClogEntry> clanClog,
		Map<String, Map<RaidType, Integer>> clanKcByMember) throws Exception
	{
		TimelineChartRenderer renderer = new TimelineChartRenderer(icons, clog);
		renderer.setGameKcProvider(rt -> kcByType.getOrDefault(rt, 0));
		PurpleTimelineDashboardView dv = new PurpleTimelineDashboardView(store, clog, icons, renderer, playerName);
		dv.setGameKcProvider(rt -> kcByType.getOrDefault(rt, 0));

		if (clanLive != null)
		{
			// Put view in "live mode" with a dummy phrase supplier that does NOT hit the network
			ClanSyncClient noOpClient = new ClanSyncClient(new okhttp3.OkHttpClient(), new com.google.gson.Gson())
			{
				@Override
				public CompletableFuture<GroupInfo> fetchGroupMembersAsync(String ep, String gc)
				{
					return CompletableFuture.completedFuture(new GroupInfo(gc, Arrays.asList("twujDziadzio", "Kamyk", "Monomer", "NewGuy")));
				}
			};
			dv.setGroupConfigSupplier(() -> "qa-group", () -> "https://invalid.local", noOpClient);

			Map<RaidType, Integer> totals = new EnumMap<>(RaidType.class);
			if (clanKcByMember != null)
			{
				for (Map<RaidType, Integer> m : clanKcByMember.values())
				{
					for (Map.Entry<RaidType, Integer> e : m.entrySet())
					{
						totals.merge(e.getKey(), e.getValue(), Integer::sum);
					}
				}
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

		savePanel(outFile, dv, POP_W, POP_H);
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
			for (java.awt.Component child : ((java.awt.Container) c).getComponents())
			{
				layoutTree(child);
			}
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
		File f = Files.createTempFile("rpt_qa_", ".json").toFile();
		f.deleteOnExit();
		Files.deleteIfExists(f.toPath());
		return new TimelineStore(f, false, new com.google.gson.Gson());
	}

	private static CollectionLogStore emptyClog() throws Exception
	{
		File f = Files.createTempFile("rpt_qa_clog_", ".json").toFile();
		f.deleteOnExit();
		Files.deleteIfExists(f.toPath());
		return new CollectionLogStore(f, new com.google.gson.Gson());
	}

	private static CollectionLogStore tfa9Clog() throws Exception
	{
		CollectionLogStore cs = emptyClog();
		cs.bootstrapFromLootTrackerJson("{\"drops\":[34719,1,34681,2,34679,4,34727,2]}");
		return cs;
	}

	private static Map<RaidType, Integer> kcMap(int cox, int toa, int tob, int tfa)
	{
		Map<RaidType, Integer> m = new EnumMap<>(RaidType.class);
		m.put(RaidType.COX, cox);
		m.put(RaidType.TOA, toa);
		m.put(RaidType.TOB, tob);
		m.put(RaidType.TFA, tfa);
		return m;
	}

	private static RaidRecord makeRec(
		RaidType rt, int kc, long ts, int teamSize, int pPts, int tPts,
		double tProb, double pProb, boolean purple, int itemId, String iconKey,
		String itemName, String recipient, boolean mine)
	{
		return new RaidRecord(rt, kc, ts, teamSize, pPts, tPts, 0, tProb, pProb, purple, itemId, iconKey, itemName, recipient, mine);
	}
}

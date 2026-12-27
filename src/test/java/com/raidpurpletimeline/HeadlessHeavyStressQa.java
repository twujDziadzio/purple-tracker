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
 * Heavy purple + seen + clan stress-test screenshot generator (8 dense cases).
 * Read-only against production code.
 */
public class HeadlessHeavyStressQa
{
	private static final int POP_W = 860;
	private static final int POP_H = 516;
	private static final long BASE_MS = 1780000000000L; // mid-2026

	public static void main(String[] args) throws Exception
	{
		System.setProperty("java.awt.headless", "true");
		File outDir = new File("C:/Users/bryja/.gemini/antigravity/brain/89062153-5d08-4314-8d06-44c874c12170/stress_qa");
		outDir.mkdirs();

		IconSpriteLoader icons = new IconSpriteLoader(null, new com.google.gson.Gson());
		int[] tfaIds = {34717, 34681, 34679, 34727, 34719};
		String[] tfaNames = {"Obligator (uncharged)", "Ascension crossbows", "Horn of Bran", "Zorya's tome (uncharged)", "Rondache"};
		String[] mates = {"Kamyk", "Monomer", "Bohuze", "Prox", "Roman", "Elbflo", "Coolee", "Zygmunt", "Szybki"};

		// 1-3: Realistic 400-raid TFA grind over 180 days with 35 purples (16 Mine, 19 Seen)
		TimelineStore s400 = emptyStore();
		Random rng = new Random(42L);
		for (int i = 0; i < 400; i++)
		{
			long ts = BASE_MS + (long) ((i / 399.0) * 180L * 86_400_000L) + rng.nextInt(3_600_000);
			boolean isDrop = (i % 11 == 4) && i > 0;
			boolean mine = isDrop && (rng.nextInt(100) < 46);
			int idx = rng.nextInt(tfaIds.length);
			int iid = isDrop ? tfaIds[idx] : 0;
			RaidUniqueRegistry.UniqueMeta um = isDrop ? RaidUniqueRegistry.lookupById(iid) : null;
			s400.addRecordDirect(new RaidRecord(
				RaidType.TFA, i + 1, ts, 3,
				290 + rng.nextInt(40), 660, 0,
				0.0754, 0.032 + rng.nextDouble() * 0.005,
				isDrop, iid, um != null ? um.iconKey : "", isDrop ? tfaNames[idx] : "",
				mine ? "twujDziadzio" : mates[rng.nextInt(mates.length)], mine
			));
		}
		CollectionLogStore clog400 = tfaClog();
		Map<RaidType, Integer> kc400 = kcMap(88, 165, 1, 400);
		renderDash(new File(outDir, "stress_01_400kc_35drops_1x.png"), s400, clog400, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kc400, "twujDziadzio", null, null, null);
		renderDash(new File(outDir, "stress_02_400kc_35drops_3x.png"), s400, clog400, icons, RaidFilter.TFA, ViewMode.PERSONAL, 3.0, 0.50, kc400, "twujDziadzio", null, null, null);
		renderDash(new File(outDir, "stress_03_400kc_35drops_8x.png"), s400, clog400, icons, RaidFilter.TFA, ViewMode.PERSONAL, 8.0, 0.85, kc400, "twujDziadzio", null, null, null);

		// 4: Back-to-back Mine + Seen purples over 5 consecutive days (20 raids, 12 purples!)
		TimelineStore b2b = emptyStore();
		int kc = 500;
		for (int d = 0; d < 5; d++)
		{
			for (int k = 0; k < 4; k++)
			{
				long ts = BASE_MS + d * 86_400_000L + k * 25 * 60_000L;
				boolean isDrop = (k == 0 || k == 1 || (d % 2 == 0 && k == 2));
				boolean mine = (k == 0 || (d == 2 && k == 2));
				int idx = (d + k) % tfaIds.length;
				int iid = isDrop ? tfaIds[idx] : 0;
				RaidUniqueRegistry.UniqueMeta um = isDrop ? RaidUniqueRegistry.lookupById(iid) : null;
				kc++;
				b2b.addRecordDirect(new RaidRecord(
					RaidType.TFA, kc, ts, 3, 300, 660, 0, 0.075, 0.034,
					isDrop, iid, um != null ? um.iconKey : "", isDrop ? tfaNames[idx] : "",
					mine ? "twujDziadzio" : mates[(d + k) % mates.length], mine
				));
			}
		}
		renderDash(new File(outDir, "stress_04_b2b_5days_12drops.png"), b2b, clog400, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kcMap(88, 165, 1, kc), "twujDziadzio", null, null, null);

		// 5-6: 10-member clan, 1200 combined live raids, ~60 purples over 90 days
		List<RaidRecord> clanBig = new ArrayList<>();
		List<ClanSyncClient.ClanClogEntry> clanClog = new ArrayList<>();
		Map<String, Map<RaidType, Integer>> clanKcByMember = new LinkedHashMap<>();
		String[] allMembers = {"twujDziadzio", "Kamyk", "Monomer", "Bohuze", "Prox", "Roman", "Elbflo", "Coolee", "Zygmunt", "Szybki"};
		for (int m = 0; m < allMembers.length; m++)
		{
			clanKcByMember.put(allMembers[m], kcMap(100, 80, 40, 150 + m * 35));
			for (int j = 0; j < 4; j++)
			{
				clanClog.add(new ClanSyncClient.ClanClogEntry(allMembers[m], tfaIds[(m + j) % tfaIds.length], 1 + rng.nextInt(3)));
			}
		}
		for (int i = 0; i < 600; i++)
		{
			long ts = BASE_MS + (long) ((i / 599.0) * 90L * 86_400_000L) + rng.nextInt(2_400_000);
			String who = allMembers[rng.nextInt(allMembers.length)];
			boolean isDrop = (i % 10 == 3);
			boolean mine = isDrop && "twujDziadzio".equals(who);
			int idx = rng.nextInt(tfaIds.length);
			int iid = isDrop ? tfaIds[idx] : 0;
			RaidUniqueRegistry.UniqueMeta um = isDrop ? RaidUniqueRegistry.lookupById(iid) : null;
			clanBig.add(new RaidRecord(
				RaidType.TFA, 100 + i, ts, 3, 290, 660, 0, 0.075, 0.028 + rng.nextDouble() * 0.015,
				isDrop, iid, um != null ? um.iconKey : "", isDrop ? tfaNames[idx] : "", who, mine
			));
		}
		renderDash(new File(outDir, "stress_05_clan_10mem_60drops_1x.png"), s400, clog400, icons, RaidFilter.TFA, ViewMode.CLAN, 1.0, 0.0, kc400, "twujDziadzio", clanBig, clanClog, clanKcByMember);
		renderDash(new File(outDir, "stress_06_clan_10mem_60drops_5x.png"), s400, clog400, icons, RaidFilter.TFA, ViewMode.CLAN, 5.0, 0.65, kc400, "twujDziadzio", clanBig, clanClog, clanKcByMember);

		// 7: Heavy CoX grind (200 raids, 25 purples)
		int[] coxIds = {21034, 21079, 21000, 21018, 21021, 21024, 21012, 21015, 21006, 20997, 21043, 21003};
		CollectionLogStore coxClog = emptyClog();
		coxClog.bootstrapFromLootTrackerJson("{\"drops\":[21034,5,21079,4,21000,2,21018,1,21021,2,21024,1,21012,1,21015,1,20997,1]}");
		TimelineStore coxHeavy = emptyStore();
		for (int i = 0; i < 200; i++)
		{
			long ts = BASE_MS + (long) ((i / 199.0) * 120L * 86_400_000L);
			boolean isDrop = (i % 8 == 2);
			boolean mine = isDrop && (rng.nextInt(100) < 50);
			int iid = isDrop ? coxIds[rng.nextInt(coxIds.length)] : 0;
			RaidUniqueRegistry.UniqueMeta um = isDrop ? RaidUniqueRegistry.lookupById(iid) : null;
			coxHeavy.addRecordDirect(new RaidRecord(
				RaidType.COX, i + 1, ts, 3, 33000, 99000, 0, 0.114, 0.038,
				isDrop, iid, um != null ? um.iconKey : "", um != null ? um.canonicalName : "",
				mine ? "twujDziadzio" : mates[rng.nextInt(mates.length)], mine
			));
		}
		renderDash(new File(outDir, "stress_07_cox_200kc_25drops_1x.png"), coxHeavy, coxClog, icons, RaidFilter.COX, ViewMode.PERSONAL, 1.0, 0.0, kcMap(200, 165, 1, 400), "twujDziadzio", null, null, null);

		// 8: Adjacent dense Mine+Seen clusters on 5 back-to-back timestamps (worst-case vertical/horizontal collision)
		TimelineStore adj = emptyStore();
		int akc = 900;
		for (int g = 0; g < 5; g++)
		{
			long dayTs = BASE_MS + g * 86_400_000L;
			for (int j = 0; j < 6; j++)
			{
				boolean mine = (j < 3);
				int idx = (g + j) % tfaIds.length;
				akc++;
				RaidUniqueRegistry.UniqueMeta um = RaidUniqueRegistry.lookupById(tfaIds[idx]);
				adj.addRecordDirect(new RaidRecord(
					RaidType.TFA, akc, dayTs + j * 1000L, 4, 280, 680, 0, 0.077, 0.031,
					true, tfaIds[idx], um != null ? um.iconKey : "", tfaNames[idx],
					mine ? "twujDziadzio" : mates[j % mates.length], mine
				));
			}
		}
		renderDash(new File(outDir, "stress_08_adjacent_clusters.png"), adj, clog400, icons, RaidFilter.TFA, ViewMode.PERSONAL, 1.0, 0.0, kcMap(88, 165, 1, akc), "twujDziadzio", null, null, null);

		System.out.println("[HeadlessHeavyStressQa] Generated 8 stress-test screenshots in: " + outDir.getAbsolutePath());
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
			ClanSyncClient noOpClient = new ClanSyncClient(new okhttp3.OkHttpClient(), new com.google.gson.Gson())
			{
				@Override
				public CompletableFuture<GroupInfo> fetchGroupMembersAsync(String ep, String gc)
				{
					return CompletableFuture.completedFuture(new GroupInfo(gc, new ArrayList<>(clanKcByMember.keySet())));
				}
			};
			dv.setGroupConfigSupplier(() -> "qa-stress", () -> "https://invalid.local", noOpClient);
			Map<RaidType, Integer> totals = new EnumMap<>(RaidType.class);
			for (Map<RaidType, Integer> m : clanKcByMember.values())
			{
				for (Map.Entry<RaidType, Integer> e : m.entrySet())
				{
					totals.merge(e.getKey(), e.getValue(), Integer::sum);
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
		File f = Files.createTempFile("rpt_st_", ".json").toFile();
		f.deleteOnExit();
		Files.deleteIfExists(f.toPath());
		return new TimelineStore(f, false, new com.google.gson.Gson());
	}

	private static CollectionLogStore emptyClog() throws Exception
	{
		File f = Files.createTempFile("rpt_sc_", ".json").toFile();
		f.deleteOnExit();
		Files.deleteIfExists(f.toPath());
		return new CollectionLogStore(f, new com.google.gson.Gson());
	}

	private static CollectionLogStore tfaClog() throws Exception
	{
		CollectionLogStore cs = emptyClog();
		cs.bootstrapFromLootTrackerJson("{\"drops\":[34717,1,34681,3,34679,5,34727,3,34719,2]}");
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
}

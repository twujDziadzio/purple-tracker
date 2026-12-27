package com.raidpurpletimeline;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Generates 4 ultra-crisp 2x INTEGER-SCALE PNG screenshots for Raid Purple Timeline v4:
 *  1) v4_shot1_tfa_zoomed_out_counts.png — Zoom 1.0x: gray dashed pre-install + solid purple live, compact box (NO Clog), count badges!
 *  2) v4_shot2_tfa_zoomed_in_icons.png   — Zoom 3.2x (scrolled to Dec '26): individual crisp OSRS item icons!
 *  3) v4_shot3_fresh_user_graph.png      — Fresh user (0 live raids, 405 Game KC): FULL gray dashed graph immediately visible!
 *  4) v4_shot4_clan_view_clean.png       — Clan View POC (clean merged Clan box + count badges).
 */
public class HeadlessScreenshotShowcase
{
	private static final int SCALE = 2;
	private static final int POP_W = 860;
	private static final int POP_H = 516;
	private static final int SIDE_W = 246;
	private static final int GAP = 10;
	private static final int LOGICAL_W = POP_W + GAP + SIDE_W;
	private static final int LOGICAL_H = POP_H + 34;

	public static void main(String[] args) throws Exception
	{
		System.setProperty("java.awt.headless", "true");
		File outDir = args.length > 0 ? new File(args[0]) : new File("build/screenshots_v4");
		if (!outDir.exists())
		{
			outDir.mkdirs();
		}

		IconSpriteLoader icons = new IconSpriteLoader(null, new com.google.gson.Gson());
		TimelineStore tfaStore = createSeededStore();
		CollectionLogStore tfaClog = createClogStore(tfaStore);
		enrichPreInstallAndLive(tfaStore);

		// 1. Zoomed OUT (1.0x): clean count badges & 2-style line (gray dashed pre-install -> solid purple live)
		renderPair(
			new File(outDir, "v4_shot1_tfa_zoomed_out_counts.png"),
			tfaStore, tfaClog, icons,
			RaidFilter.TFA, ViewMode.PERSONAL, RaidFilter.TFA, 1.0, 1.0, 405, "twujDziadzio"
		);

		// 2. Deep Zoom (10.0x, last ~5 days of Dec '26): HH:mm hours appear on OX axis + crisp single KC badges!
		renderPair(
			new File(outDir, "v4_shot2_tfa_zoomed_in_icons.png"),
			tfaStore, tfaClog, icons,
			RaidFilter.TFA, ViewMode.PERSONAL, RaidFilter.TFA, 10.0, 1.0, 405, "twujDziadzio"
		);

		// 3. Fresh User (0 live raids, 405 Game KC): FULL gray dashed graph immediately visible!
		File emptyStoreFile = Files.createTempFile("rpt_empty_v4_", ".json").toFile();
		emptyStoreFile.deleteOnExit();
		Files.deleteIfExists(emptyStoreFile.toPath());
		TimelineStore emptyStore = new TimelineStore(emptyStoreFile, false, new com.google.gson.Gson());
		File emptyClogFile = Files.createTempFile("rpt_empty_clog_v4_", ".json").toFile();
		emptyClogFile.deleteOnExit();
		Files.deleteIfExists(emptyClogFile.toPath());
		CollectionLogStore emptyClog = new CollectionLogStore(emptyClogFile, new com.google.gson.Gson());
		emptyClog.bootstrapFromLootTrackerJson("{\"drops\":[34719,1,34681,2,34679,4,34727,2]}");
		renderPair(
			new File(outDir, "v4_shot3_fresh_user_graph.png"),
			emptyStore, emptyClog, icons,
			RaidFilter.TFA, ViewMode.PERSONAL, RaidFilter.TFA, 1.0, 1.0, 405, "NewPlayer"
		);

		// 4. Clan View (Mine above / Clan below + bottom Clog totals & 1st drop owner!)
		renderPair(
			new File(outDir, "v9_shot1_clan_view_split_and_clog.png"),
			tfaStore, tfaClog, icons,
			RaidFilter.TFA, ViewMode.CLAN, RaidFilter.TFA, 1.0, 1.0, 405, "twujDziadzio"
		);

		// 5. Clan Rankings Tab (Most Purples & Luckiest Percentile side by side)
		renderPair(
			new File(outDir, "v9_shot2_clan_rankings.png"),
			tfaStore, tfaClog, icons,
			RaidFilter.TFA, ViewMode.RANKINGS, RaidFilter.TFA, 1.0, 1.0, 405, "twujDziadzio"
		);

		// 6. CoX (12 uniques in clean 2-row Clog grid + symmetrical exp. value!)
		renderPair(
			new File(outDir, "v11_shot4_cox_clog_grid.png"),
			tfaStore, tfaClog, icons,
			RaidFilter.COX, ViewMode.PERSONAL, RaidFilter.COX, 1.0, 1.0, 84, "twujDziadzio"
		);

		System.out.println("[ScreenshotShowcaseV4] Saved 6 crisp 2x PNG screenshots to: " + outDir.getAbsolutePath());
	}

	private static TimelineStore createSeededStore() throws Exception
	{
		File f = Files.createTempFile("rpt_shot4_store_", ".json").toFile();
		f.deleteOnExit();
		Files.deleteIfExists(f.toPath());
		return new TimelineStore(f, true, new com.google.gson.Gson());
	}

	private static CollectionLogStore createClogStore(TimelineStore store) throws Exception
	{
		File f = Files.createTempFile("rpt_shot4_clog_", ".json").toFile();
		f.deleteOnExit();
		Files.deleteIfExists(f.toPath());
		CollectionLogStore cs = new CollectionLogStore(f, new com.google.gson.Gson());
		cs.bootstrapFromTimelineStore(store);
		return cs;
	}

	private static void enrichPreInstallAndLive(TimelineStore store)
	{
		Random rng = new Random(123L);
		store.addRecordDirect(new RaidRecord(
			RaidType.COX, 34, 1_790_950_000_000L, 3, 98_400, 32_100, 1,
			98_400.0 / 867_600.0, 32_100.0 / 867_600.0,
			true, 13652, "claws", "Dragon claws", "Kamyk", false
		));
		store.addRecordDirect(new RaidRecord(
			RaidType.TFA, 402, 1_797_625_000_000L, 3, 692, 230, 0,
			0.08 * (692.0 / 700.0), 0.08 * (230.0 / 700.0),
			true, 34719, "rondache", "Rondache", "Monomer", false
		));

		String[] tfaKeys = {"rondache", "zorya", "horn", "ascension", "obligator"};
		String[] tfaNames = {"Rondache", "Zorya's tome (uncharged)", "Horn of Bran", "Ascension crossbows", "Obligator (uncharged)"};
		int[] tfaIds = {34719, 34727, 34679, 34681, 34717};

		List<RaidRecord> tfa = store.getFilteredRecords(RaidFilter.TFA);
		for (int i = 0; i < tfa.size(); i++)
		{
			RaidRecord r = tfa.get(i);
			if (r.isPurpleDropped() && ("skullChest".equals(r.getIconKey()) || r.getItemId() <= 0))
			{
				int pick = i % tfaKeys.length;
				r.setIconKey(tfaKeys[pick]);
				r.setItemId(tfaIds[pick]);
				r.setItemName(tfaNames[pick]);
			}
			if (i < 260)
			{
				// Pre-install estimated -> gray dashed line
				r.setDataSource(DataSource.ESTIMATED_FIRST20);
				r.setTeamPurpleProb(0.075);
				r.setPersonalPurpleProb(0.025);
			}
			else
			{
				// Tracked live since install -> solid purple line
				r.setDataSource(DataSource.EXACT_LIVE);
				int teamPts = 670 + rng.nextInt(31);
				int pMe = Math.max(110, Math.min(teamPts, (teamPts / Math.max(1, r.getTeamSize())) - 12 + rng.nextInt(28)));
				PurpleProbabilityCalculator.ChanceResult cr = PurpleProbabilityCalculator.computeTfa(teamPts, pMe, r.getTeamSize());
				r.setTeamPoints(teamPts);
				r.setPersonalPoints(pMe);
				r.setTeamPurpleProb(cr.teamProb);
				r.setPersonalPurpleProb(cr.personalProb);
			}
		}

		List<RaidRecord> cox = store.getFilteredRecords(RaidFilter.COX);
		for (RaidRecord r : cox)
		{
			int pMe = 28_000 + rng.nextInt(15_000);
			int pTeam = pMe * r.getTeamSize() + rng.nextInt(5_000);
			PurpleProbabilityCalculator.ChanceResult cr = PurpleProbabilityCalculator.computeCox(pTeam, pMe, r.getTeamSize());
			r.setPersonalPoints(pMe);
			r.setTeamPoints(pTeam);
			r.setTeamPurpleProb(cr.teamProb);
			r.setPersonalPurpleProb(cr.personalProb);
			r.setDataSource(DataSource.EXACT_LIVE);
		}
	}

	private static void renderPair(
		File outFile,
		TimelineStore store,
		CollectionLogStore clogStore,
		IconSpriteLoader icons,
		RaidFilter popFilter,
		ViewMode viewMode,
		RaidFilter sideFilter,
		double zoom,
		double scroll01,
		int knownGameKc,
		String playerName) throws Exception
	{
		TimelineChartRenderer renderer = new TimelineChartRenderer(icons, clogStore);
		PurpleTimelineDashboardView dashboard = new PurpleTimelineDashboardView(store, clogStore, icons, renderer, playerName);
		PurpleTimelinePanel sidebar = new PurpleTimelinePanel(store, icons, dashboard);

		dashboard.setActiveRaidFilter(popFilter);
		dashboard.setViewMode(viewMode);
		dashboard.setZoomLevel(zoom);
		dashboard.setScrollOffset01(scroll01);
		dashboard.setKnownGameKc(knownGameKc);
		sidebar.setSidebarFilter(sideFilter);

		dashboard.setSize(new Dimension(POP_W - 2, POP_H - 30));
		layoutRecursively(dashboard);
		sidebar.setSize(new Dimension(SIDE_W, POP_H));
		layoutRecursively(sidebar);

		BufferedImage img = new BufferedImage(LOGICAL_W * SCALE, LOGICAL_H * SCALE, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.scale(SCALE, SCALE);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);

		g.setColor(new Color(0x11, 0x10, 0x0e));
		g.fillRect(0, 0, LOGICAL_W, LOGICAL_H);

		int px = 0;
		int py = 14;
		g.setColor(new Color(0x1e, 0x1c, 0x18));
		g.fillRoundRect(px, py, POP_W, POP_H, 6, 6);
		g.setColor(new Color(0x6b, 0x5b, 0x43));
		g.setStroke(new BasicStroke(1.5f));
		g.drawRoundRect(px, py, POP_W, POP_H, 6, 6);
		g.setStroke(new BasicStroke(1f));

		g.setColor(new Color(0x28, 0x24, 0x1e));
		g.fillRect(px + 2, py + 2, POP_W - 4, 26);
		g.setColor(new Color(0xff, 0x98, 0x1f));
		g.setFont(OsrsFontHelper.getBold());
		g.drawString("Raid Purple Timeline - " + playerName + (viewMode == ViewMode.CLAN ? " [CLAN POC]" : ""), px + 12, py + 20);

		Graphics2D gPop = (Graphics2D) g.create(px + 1, py + 28, POP_W - 2, POP_H - 30);
		dashboard.paint(gPop);
		gPop.dispose();

		int sx = POP_W + GAP;
		Graphics2D gSide = (Graphics2D) g.create(sx, py, SIDE_W, POP_H);
		sidebar.paint(gSide);
		gSide.dispose();

		g.dispose();
		ImageIO.write(img, "PNG", outFile);
	}

	private static void layoutRecursively(java.awt.Container c)
	{
		c.doLayout();
		for (java.awt.Component child : c.getComponents())
		{
			if (child instanceof java.awt.Container)
			{
				layoutRecursively((java.awt.Container) child);
			}
		}
	}
}

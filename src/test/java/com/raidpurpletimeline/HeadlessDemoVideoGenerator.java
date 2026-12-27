package com.raidpurpletimeline;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

/**
 * 100% Off-Screen (Headless RAM) Authentic RuneLite Showcase Video Generator (v2.0).
 * Uses native OSRS FontManager pixel fonts, clean RuneLite chrome (no fake banners or duplicate chatboxes),
 * thin scrollable purple-glowing sidebar tiles, Entrance + Chest hover, Companion PluginMessage exact % points,
 * non-crossing pin stems, OX year dates, and live Full Clog + per-missing-item KC calculations.
 */
public class HeadlessDemoVideoGenerator
{
	private static final double SCALE = 1.5;
	private static final int W = 1280;
	private static final int H = 720;
	private static final int OUT_W = 1920;
	private static final int OUT_H = 1080;
	private static final int FPS = 30;
	private static final int TOTAL_SECONDS = 36;
	private static final int TOTAL_FRAMES = FPS * TOTAL_SECONDS; // 1080 frames
	private static final int SIDEBAR_W = 242;
	private static final int VIEWPORT_W = W - SIDEBAR_W;
	private static final int PHYS_VIEWPORT_W = (int) Math.round(VIEWPORT_W * SCALE);
	private static final int PHYS_VIEWPORT_H = (int) Math.round((H - 26) * SCALE);

	public static void main(String[] args) throws Exception
	{
		System.setProperty("java.awt.headless", "true");

		File outDir = args.length > 0 ? new File(args[0]) : new File("build/demo_frames");
		if (!outDir.exists())
		{
			outDir.mkdirs();
		}

		System.out.println("[HeadlessDemoV2] Initializing RaidPurpleTimeline v2 components in headless RAM...");
		File tempStoreFile = Files.createTempFile("rpt_v2_demo_store_", ".json").toFile();
		tempStoreFile.deleteOnExit();
		Files.deleteIfExists(tempStoreFile.toPath());

		File tempClogFile = Files.createTempFile("rpt_v2_demo_clog_", ".json").toFile();
		tempClogFile.deleteOnExit();
		Files.deleteIfExists(tempClogFile.toPath());

		TimelineStore store = new TimelineStore(tempStoreFile, true, new com.google.gson.Gson());
		// Enrich seeded demo raids with realistic exact points & % chances (as if tracked since install!)
		enrichDemoProbabilities(store);

		CollectionLogStore clogStore = new CollectionLogStore(tempClogFile, new com.google.gson.Gson());
		// Bootstrap realistic unlocked Clog items (4/5 TFA -> only Obligator missing; 5/12 CoX; 2/7 ToA)
		clogStore.bootstrapFromTimelineStore(store);

		RaidCollectorManager collector = new RaidCollectorManager(store, clogStore);
		collector.setSpoilerProtection(true);
		collector.setCurrentPartySize(3);

		IconSpriteLoader iconLoader = new IconSpriteLoader(null, new com.google.gson.Gson());
		TimelineChartRenderer chartRenderer = new TimelineChartRenderer(iconLoader, clogStore);
		PurpleTimelineDashboardView dashboardView = new PurpleTimelineDashboardView(
			store, clogStore, iconLoader, chartRenderer, "twujDziadzio"
		);
		PurpleTimelinePanel sidebarPanel = new PurpleTimelinePanel(store, iconLoader, dashboardView);

		sidebarPanel.setSize(new Dimension(SIDEBAR_W, H - 26));
		layoutRecursively(sidebarPanel);

		int popW = 860;
		int popH = 510;
		int popX = (VIEWPORT_W - popW) / 2;
		int popY = 92;
		dashboardView.setSize(new Dimension(popW - 2, popH - 30));
		layoutRecursively(dashboardView);

		// Real OSRS background scenes loaded at native Full HD 1080p resolution!
		BufferedImage bgCoxScene = loadCroppedScene(
			new File("C:/Users/bryja/.runelite/screenshots/twujDziadzio/Boss Kills/Chambers of Xeric Challenge Mode(33) 2026-09-19_19-30-56.png"),
			PHYS_VIEWPORT_W, PHYS_VIEWPORT_H
		);
		BufferedImage bgTfaBeforeOpen = loadCroppedScene(
			new File("C:/Users/bryja/.runelite/screenshots/twujDziadzio/Boss Kills/The Fractured Archive(400) 2026-12-17_22-21-30.png"),
			PHYS_VIEWPORT_W, PHYS_VIEWPORT_H
		);
		BufferedImage bgTfaPurpleOpen = loadCroppedScene(
			new File("C:/Users/bryja/.runelite/screenshots/twujDziadzio/Boss Kills/The Fractured Archive(103) 2026-11-11_01-20-55.png"),
			PHYS_VIEWPORT_W, PHYS_VIEWPORT_H
		);

		// Add 2 recent teammate ("Only Seen") purple records in the demo store so both yellow (Only Seen)
		// and purple (Mine) tiles are prominently visible right near the top of the right sidebar list!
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

		// Stage TFA #405 with exact companion PluginMessage points (685 team pts, 242 personal pts -> 2.77% personal!)
		long liveDropTimeMs = 1_797_715_000_000L;
		Map<String, Object> companionMsg = new HashMap<>();
		companionMsg.put("version", 2);
		companionMsg.put("totalPoints", 685);
		companionMsg.put("personalPoints", 242);
		companionMsg.put("accurate", true);

		boolean stagedTfa405 = false;
		boolean dropTriggered = false;
		boolean toggledCoXItem = false;

		int targetSpotX = 485;
		int targetSpotY = 358;
		int sidebarPopBtnX = VIEWPORT_W + SIDEBAR_W / 2;
		int sidebarPopBtnY = 26 + 44;

		double cursorX = 210;
		double cursorY = 510;

		for (int f = 0; f < TOTAL_FRAMES; f++)
		{
			double t = f / (double) FPS;
			boolean clickRipple = false;

			// Act 1 (0..7.5s): Hovering CoX Entrance ("Enter Chambers of Xeric") + CoX thin history tiles on right
			// Act 2 (7.5..18.5s): TFA Reward Vault Chest hover -> 11.2s Chest Open -> Live Obligator drop (2.77%, 5/5 FULL CLOG COMPLETE!)
			// Act 3 (18.5..36.0s): Opening Pop-out Window -> All Raids -> CoX 12-item Clog strip (click toggle!) -> ToA -> Mine/Only Seen filters

			if (f == 0)
			{
				sidebarPanel.setSidebarFilter(RaidFilter.COX);
				layoutRecursively(sidebarPanel);
			}
			if (t >= 7.5 && !stagedTfa405)
			{
				stagedTfa405 = true;
				sidebarPanel.setSidebarFilter(RaidFilter.ALL);
				layoutRecursively(sidebarPanel);
				collector.onCompanionPluginMessage("the-fractured-archive", "raidCompletedPoints", companionMsg, liveDropTimeMs - 3000L);
				collector.onChatMessage("Your completed Fractured Archive count is: 405.", "twujDziadzio", liveDropTimeMs - 2000L);
			}
			if (t >= 11.5 && !dropTriggered)
			{
				dropTriggered = true;
				collector.onChatMessage("twujDziadzio found something special: Obligator (uncharged)", "twujDziadzio", liveDropTimeMs);
				layoutRecursively(sidebarPanel);
				layoutRecursively(dashboardView);
			}

			boolean popoutOpen = t >= 19.6;

			if (f == (int) (21.2 * FPS))
			{
				dashboardView.setActiveRaidFilter(RaidFilter.ALL);
				layoutRecursively(dashboardView);
			}
			else if (f == (int) (25.0 * FPS))
			{
				dashboardView.setActiveRaidFilter(RaidFilter.COX);
				layoutRecursively(dashboardView);
			}
			else if (t >= 28.0 && !toggledCoXItem)
			{
				toggledCoXItem = true;
				// Toggle Twisted bow in interactive Clog strip to demonstrate live Full Clog ~KC recalculation!
				clogStore.toggleManual(20997);
				layoutRecursively(dashboardView);
			}
			else if (f == (int) (30.5 * FPS))
			{
				dashboardView.setActiveRaidFilter(RaidFilter.TOA);
				layoutRecursively(dashboardView);
			}
			else if (f == (int) (33.2 * FPS))
			{
				dashboardView.setActiveRaidFilter(RaidFilter.TFA);
				dashboardView.setViewMode(ViewMode.CLAN);
				layoutRecursively(dashboardView);
			}
			else if (f == (int) (34.7 * FPS))
			{
				dashboardView.setViewMode(ViewMode.PERSONAL);
				layoutRecursively(dashboardView);
			}

			// Cursor choreography
			double targetX = cursorX;
			double targetY = cursorY;

			if (t < 1.5)
			{
				double p = smoothStep(t / 1.5);
				targetX = lerp(210, targetSpotX, p);
				targetY = lerp(510, targetSpotY, p);
			}
			else if (t < 7.5)
			{
				targetX = targetSpotX + Math.sin(t * 1.4) * 6;
				targetY = targetSpotY + Math.cos(t * 1.2) * 4;
			}
			else if (t < 11.3)
			{
				targetX = targetSpotX + Math.sin(t * 1.5) * 5;
				targetY = targetSpotY + Math.cos(t * 1.3) * 4;
			}
			else if (t < 11.9)
			{
				targetX = targetSpotX;
				targetY = targetSpotY;
				clickRipple = true;
			}
			else if (t < 18.4)
			{
				targetX = targetSpotX + 5;
				targetY = targetSpotY - 4;
			}
			else if (t < 19.6)
			{
				double p = smoothStep((t - 18.4) / 1.1);
				targetX = lerp(targetSpotX, sidebarPopBtnX, p);
				targetY = lerp(targetSpotY, sidebarPopBtnY, p);
				clickRipple = t >= 19.35;
			}
			else if (t < 24.8)
			{
				int tabAllX = popX + 108;
				int tabY = popY + 46;
				if (t < 21.3)
				{
					double p = smoothStep((t - 19.6) / 1.4);
					targetX = lerp(sidebarPopBtnX, tabAllX, p);
					targetY = lerp(sidebarPopBtnY, tabY, p);
					clickRipple = t >= 21.05;
				}
				else
				{
					List<TimelineChartRenderer.HitTarget> drops = getDropTargets(chartRenderer);
					if (!drops.isEmpty())
					{
						TimelineChartRenderer.HitTarget lastPin = drops.get(drops.size() - 1);
						double p = smoothStep(Math.min(1.0, (t - 21.3) / 1.1));
						targetX = lerp(tabAllX, popX + 11 + lastPin.x, p);
						targetY = lerp(tabY, popY + 30 + 36 + lastPin.y, p);
					}
				}
			}
			else if (t < 30.3)
			{
				int tabCoxX = popX + 178;
				int tabY = popY + 46;
				int tbowSlotX = popX + 11 + 195;
				int clogBarY = popY + popH - 52;
				if (t < 25.3)
				{
					targetX = tabCoxX;
					targetY = tabY;
					clickRipple = t >= 24.95;
				}
				else if (t < 27.8)
				{
					double p = smoothStep(Math.min(1.0, (t - 25.3) / 1.1));
					targetX = lerp(tabCoxX, tbowSlotX, p);
					targetY = lerp(tabY, clogBarY, p);
				}
				else
				{
					targetX = tbowSlotX;
					targetY = clogBarY;
					clickRipple = t < 28.35;
				}
			}
			else if (t < 33.0)
			{
				int tabToaX = popX + 252;
				int tabY = popY + 46;
				targetX = tabToaX;
				targetY = tabY;
				clickRipple = t < 30.8;
			}
			else
			{
				int filterOnlySeenX = popX + popW - 48;
				int filterAllX = popX + popW - 155;
				int tabY = popY + 46;
				if (t < 34.5)
				{
					targetX = filterOnlySeenX;
					targetY = tabY;
					clickRipple = t < 33.5;
				}
				else
				{
					targetX = filterAllX;
					targetY = tabY;
					clickRipple = t < 35.0;
				}
			}

			cursorX = targetX;
			cursorY = targetY;

			// Render Full HD 1920x1080 Frame (Native 1080p game scene + 1.5x HiDPI crisp plugin UI)
			BufferedImage frame = new BufferedImage(OUT_W, OUT_H, BufferedImage.TYPE_INT_RGB);
			Graphics2D g = frame.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
			g.setRenderingHint(
				RenderingHints.KEY_TEXT_ANTIALIASING,
				OsrsFontHelper.isNativeOsrsFont()
					? RenderingHints.VALUE_TEXT_ANTIALIAS_OFF
					: RenderingHints.VALUE_TEXT_ANTIALIAS_ON
			);

			// Draw native 1080p background scene BEFORE scaling UI
			BufferedImage activeBg = (t < 7.5) ? bgCoxScene : (dropTriggered ? bgTfaPurpleOpen : bgTfaBeforeOpen);
			g.drawImage(activeBg, 0, (int) Math.round(26 * SCALE), null);

			// Scale UI graphics 1.5x to crisp 1920x1080 HiDPI
			g.scale(SCALE, SCALE);

			// 1. Clean Authentic RuneLite Dark Titlebar (26px)
			g.setColor(new Color(0x1b, 0x1b, 0x1b));
			g.fillRect(0, 0, W, 26);
			g.setColor(new Color(0x2e, 0x2e, 0x2e));
			g.drawLine(0, 25, W, 25);
			g.setFont(OsrsFontHelper.getRegular());
			g.setColor(new Color(0xd6, 0xcf, 0xc2));
			g.drawString("RuneLite - twujDziadzio", 12, 18);

			boolean hoveringTarget = !popoutOpen && Math.hypot(cursorX - targetSpotX, cursorY - targetSpotY) < 64;
			if (hoveringTarget)
			{
				// Authentic OSRS top-left menu action text using crisp native OSRS regular font!
				String verb = (t < 7.5) ? "Enter" : "Open";
				String noun = (t < 7.5) ? "Chambers of Xeric" : "Chest";
				Color nounCol = (t < 7.5) ? new Color(0x00, 0xff, 0xff) : new Color(0xff, 0xff, 0x00);

				g.setColor(new Color(18, 16, 14, 232));
				g.fillRoundRect(5, 30, 195, 22, 4, 4);
				g.setFont(OsrsFontHelper.getRegular());
				int vw = g.getFontMetrics().stringWidth(verb + " ");
				g.setColor(Color.BLACK);
				g.drawString(verb, 11, 47);
				g.setColor(Color.WHITE);
				g.drawString(verb, 10, 46);
				g.setColor(Color.BLACK);
				g.drawString(noun, 11 + vw, 47);
				g.setColor(nounCol);
				g.drawString(noun, 10 + vw, 46);
			}
			else
			{
				g.setColor(new Color(18, 16, 14, 225));
				g.fillRoundRect(5, 30, 86, 22, 4, 4);
				g.setFont(OsrsFontHelper.getRegular());
				g.setColor(Color.WHITE);
				g.drawString("Walk here", 10, 46);
			}

			// 3. Render Real RuneLite Sidebar Panel on the Right (with 25+ thin purple-glowing tiles!)
			Graphics2D gSide = (Graphics2D) g.create(VIEWPORT_W, 26, SIDEBAR_W, H - 26);
			sidebarPanel.paint(gSide);
			gSide.dispose();
			g.setColor(new Color(0x3a, 0x33, 0x28));
			g.drawLine(VIEWPORT_W, 26, VIEWPORT_W, H);

			// 4. Render Entrance / Chest Hover Overlay!
			if (hoveringTarget)
			{
				int ovW = 668;
				int ovH = 362;
				int ovX = Math.min(VIEWPORT_W - ovW - 14, targetSpotX + 26);
				int ovY = Math.max(38, targetSpotY - ovH / 2 - 14);

				RaidFilter activeHoverFilter = (t < 7.5) ? RaidFilter.COX : RaidFilter.TFA;
				List<RaidRecord> recs = store.getFilteredRecords(activeHoverFilter);
				chartRenderer.render(
					g,
					ovX,
					ovY,
					ovW,
					ovH,
					recs,
					activeHoverFilter,
					DropOwnerFilter.ALL,
					"twujDziadzio",
					null
				);
			}

			// 5. Render Real Pop-out Window (with Interactive Collection Log Missing-Item KC Bar!)
			if (popoutOpen)
			{
				g.setColor(new Color(0, 0, 0, 115));
				g.fillRect(0, 26, VIEWPORT_W, H - 26);

				g.setColor(new Color(0, 0, 0, 155));
				g.fillRoundRect(popX + 5, popY + 6, popW, popH, 8, 8);

				g.setColor(new Color(0x1e, 0x1c, 0x18));
				g.fillRoundRect(popX, popY, popW, popH, 6, 6);
				g.setColor(new Color(0x6b, 0x5b, 0x43));
				g.setStroke(new BasicStroke(2f));
				g.drawRoundRect(popX, popY, popW, popH, 6, 6);
				g.setStroke(new BasicStroke(1f));

				g.setColor(new Color(0x28, 0x24, 0x1e));
				g.fillRect(popX + 2, popY + 2, popW - 4, 26);
				g.setColor(new Color(0xff, 0x98, 0x1f));
				g.setFont(OsrsFontHelper.getBold());
				g.drawString("Raid Purple Timeline - twujDziadzio", popX + 12, popY + 20);

				int localCanvasX = (int) Math.round(cursorX) - (popX + 11);
				int localCanvasY = (int) Math.round(cursorY) - (popY + 28 + 36);
				if (localCanvasX >= 0 && localCanvasY >= 0 && localCanvasX < popW - 22 && localCanvasY < popH - 110)
				{
					dashboardView.handleCanvasHover(localCanvasX, localCanvasY);
				}

				Graphics2D gPop = (Graphics2D) g.create(popX + 1, popY + 28, popW - 2, popH - 30);
				dashboardView.paint(gPop);
				gPop.dispose();
			}

			// 6. Crisp Cursor
			drawCursor(g, (int) Math.round(cursorX), (int) Math.round(cursorY), clickRipple);
			g.dispose();

			File frameFile = new File(outDir, String.format("frame_%04d.png", f));
			ImageIO.write(frame, "PNG", frameFile);
			if (f % 180 == 0)
			{
				System.out.println("[HeadlessDemoV2] Rendered frame " + f + " / " + TOTAL_FRAMES);
			}
		}

		File wavFile = new File(outDir, "demo_audio.wav");
		generateDemoAudioWav(wavFile, TOTAL_SECONDS);
		System.out.println("[HeadlessDemoV2] Completed all " + TOTAL_FRAMES + " frames + audio WAV at: " + outDir.getAbsolutePath());
	}

	/**
	 * Assigns realistic per-raid points & exact purple % probabilities to demo records (plus 2025 dates on early CoX/ToA
	 * so the OX axis demonstrates multi-year '25 -> '26 formatting!).
	 */
	private static void enrichDemoProbabilities(TimelineStore store)
	{
		Random rng = new Random(42L);
		List<RaidRecord> all = store.getAllRecords();
		for (int i = 0; i < all.size(); i++)
		{
			RaidRecord r = all.get(i);
			int n = r.getTeamSize();
			if (r.getRaidType() == RaidType.COX)
			{
				int pMe = 27_500 + rng.nextInt(16_500);
				int pTeam = pMe * n + rng.nextInt(6_000);
				PurpleProbabilityCalculator.ChanceResult cr = PurpleProbabilityCalculator.computeCox(pTeam, pMe, n);
				r.setPersonalPoints(pMe);
				r.setTeamPoints(pTeam);
				r.setTeamPurpleProb(cr.teamProb);
				r.setPersonalPurpleProb(cr.personalProb);
			}
			else if (r.getRaidType() == RaidType.TOA)
			{
				int rl = 350 + (rng.nextInt(4) * 25); // RL 350..425
				int pMe = 17_500 + rng.nextInt(6_500);
				int pTeam = pMe * n;
				PurpleProbabilityCalculator.ChanceResult cr = PurpleProbabilityCalculator.computeToa(pTeam, pMe, rl, n);
				r.setRaidLevel(rl);
				r.setPersonalPoints(pMe);
				r.setTeamPoints(pTeam);
				r.setTeamPurpleProb(cr.teamProb);
				r.setPersonalPurpleProb(cr.personalProb);
			}
			else if (r.getRaidType() == RaidType.TFA)
			{
				int teamPts = 665 + rng.nextInt(36); // 665..700
				int baseShare = teamPts / Math.max(1, n);
				int pMe = Math.max(90, Math.min(teamPts, baseShare - 18 + rng.nextInt(37)));
				PurpleProbabilityCalculator.ChanceResult cr = PurpleProbabilityCalculator.computeTfa(teamPts, pMe, n);
				r.setTeamPoints(teamPts);
				r.setPersonalPoints(pMe);
				r.setTeamPurpleProb(cr.teamProb);
				r.setPersonalPurpleProb(cr.personalProb);
			}
		}
	}

	private static List<TimelineChartRenderer.HitTarget> getDropTargets(TimelineChartRenderer r)
	{
		List<TimelineChartRenderer.HitTarget> out = new ArrayList<>();
		for (TimelineChartRenderer.HitTarget t : r.getLastHitTargets())
		{
			if (t.isDrop)
			{
				out.add(t);
			}
		}
		return out;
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

	private static BufferedImage loadCroppedScene(File file, int targetW, int targetH)
	{
		BufferedImage out = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		try
		{
			if (file.exists())
			{
				BufferedImage raw = ImageIO.read(file);
				int sx = 0;
				int sy = 28;
				int sw = Math.max(400, (int) (raw.getWidth() * 0.87));
				int sh = Math.max(300, raw.getHeight() - 62);
				g.drawImage(raw, 0, 0, targetW, targetH, sx, sy, sx + sw, sy + sh, null);
				g.dispose();
				return out;
			}
		}
		catch (Exception ignored)
		{
		}
		g.setColor(new Color(0x12, 0x0e, 0x1c));
		g.fillRect(0, 0, targetW, targetH);
		g.dispose();
		return out;
	}

	private static void drawCursor(Graphics2D g, int x, int y, boolean clicking)
	{
		if (clicking)
		{
			g.setColor(new Color(250, 204, 21, 175));
			g.setStroke(new BasicStroke(2.2f));
			g.drawOval(x - 13, y - 13, 26, 26);
			g.setStroke(new BasicStroke(1f));
		}
		Polygon p = new Polygon(
			new int[]{x, x, x + 5, x + 9, x + 12, x + 8, x + 14},
			new int[]{y, y + 18, y + 14, y + 22, y + 20, y + 13, y + 13},
			7
		);
		g.setColor(Color.BLACK);
		g.translate(1, 1);
		g.fillPolygon(p);
		g.translate(-1, -1);
		g.setColor(Color.WHITE);
		g.fillPolygon(p);
		g.setColor(Color.BLACK);
		g.drawPolygon(p);
	}

	private static double lerp(double a, double b, double t)
	{
		return a + (b - a) * t;
	}

	private static double smoothStep(double x)
	{
		double c = Math.max(0.0, Math.min(1.0, x));
		return c * c * (3.0 - 2.0 * c);
	}

	private static void generateDemoAudioWav(File wavOut, int durationSec) throws Exception
	{
		float sampleRate = 44100f;
		int totalSamples = (int) (sampleRate * durationSec);
		byte[] pcm = new byte[totalSamples * 4];

		double[] samplesL = new double[totalSamples];
		double[] samplesR = new double[totalSamples];

		for (int i = 0; i < totalSamples; i++)
		{
			double t = i / sampleRate;
			double pad = 0.022 * Math.sin(2 * Math.PI * 146.83 * t)
				+ 0.016 * Math.sin(2 * Math.PI * 220.00 * t)
				+ 0.010 * Math.sin(2 * Math.PI * 293.66 * t);
			samplesL[i] = pad;
			samplesR[i] = pad;
		}

		double[] clickTimes = {1.55, 7.55, 19.4, 21.1, 25.0, 28.05, 30.5, 33.2, 34.7};
		for (double ct : clickTimes)
		{
			addTone(samplesL, samplesR, sampleRate, ct, 0.05, 880.0, 0.21);
			addTone(samplesL, samplesR, sampleRate, ct + 0.022, 0.04, 1320.0, 0.15);
		}

		// Triumphant Full Clog Completion Fanfare at t = 11.5s!
		double[] fanfareNotes = {293.66, 369.99, 440.00, 587.33, 739.99, 880.00};
		double[] fanfareOffsets = {11.50, 11.61, 11.72, 11.84, 11.98, 12.12};
		double[] fanfareDurs = {0.28, 0.28, 0.30, 0.45, 0.55, 1.20};
		for (int n = 0; n < fanfareNotes.length; n++)
		{
			addBellNote(samplesL, samplesR, sampleRate, fanfareOffsets[n], fanfareDurs[n], fanfareNotes[n], 0.33);
		}

		for (int i = 0; i < totalSamples; i++)
		{
			short sL = (short) Math.max(-32000, Math.min(32000, Math.round(samplesL[i] * 32767.0)));
			short sR = (short) Math.max(-32000, Math.min(32000, Math.round(samplesR[i] * 32767.0)));
			int base = i * 4;
			pcm[base] = (byte) (sL & 0xff);
			pcm[base + 1] = (byte) ((sL >> 8) & 0xff);
			pcm[base + 2] = (byte) (sR & 0xff);
			pcm[base + 3] = (byte) ((sR >> 8) & 0xff);
		}

		AudioFormat fmt = new AudioFormat(sampleRate, 16, 2, true, false);
		try (AudioInputStream ais = new AudioInputStream(new ByteArrayInputStream(pcm), fmt, totalSamples))
		{
			AudioSystem.write(ais, AudioFileFormat.Type.WAVE, wavOut);
		}
	}

	private static void addTone(double[] l, double[] r, float sr, double startSec, double durSec, double freq, double amp)
	{
		int i0 = Math.max(0, (int) (startSec * sr));
		int count = (int) (durSec * sr);
		for (int k = 0; k < count && (i0 + k) < l.length; k++)
		{
			double dt = k / (double) sr;
			double env = Math.exp(-dt * 42.0);
			double v = amp * env * Math.sin(2 * Math.PI * freq * dt);
			l[i0 + k] += v;
			r[i0 + k] += v;
		}
	}

	private static void addBellNote(double[] l, double[] r, float sr, double startSec, double durSec, double freq, double amp)
	{
		int i0 = Math.max(0, (int) (startSec * sr));
		int count = (int) (durSec * sr);
		for (int k = 0; k < count && (i0 + k) < l.length; k++)
		{
			double dt = k / (double) sr;
			double attack = Math.min(1.0, dt / 0.008);
			double decay = Math.exp(-dt * 3.4);
			double v = amp * attack * decay * (
				0.68 * Math.sin(2 * Math.PI * freq * dt)
				+ 0.22 * Math.sin(2 * Math.PI * (freq * 2.0) * dt)
				+ 0.10 * Math.sin(2 * Math.PI * (freq * 3.0) * dt)
			);
			l[i0 + k] += v * 0.96;
			r[i0 + k] += v * 1.04;
		}
	}
}

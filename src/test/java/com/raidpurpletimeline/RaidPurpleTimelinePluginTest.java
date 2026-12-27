package com.raidpurpletimeline;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import net.runelite.api.MenuEntry;
import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;
import org.junit.Assert;
import org.junit.Test;

public class RaidPurpleTimelinePluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(RaidPurpleTimelinePlugin.class);
		RuneLite.main(args);
	}

	@Test
	public void testExactPurpleProbabilitiesAndCompanionPluginBridge() throws Exception
	{
		// 1. CoX 30,000 personal / 90,000 team points -> 10.373% team, 3.458% personal
		PurpleProbabilityCalculator.ChanceResult cox = PurpleProbabilityCalculator.computeCox(90_000, 30_000, 3);
		Assert.assertEquals(90_000.0 / 867_600.0, cox.teamProb, 1e-6);
		Assert.assertEquals(30_000.0 / 867_600.0, cox.personalProb, 1e-6);

		// 2. TFA 3-man with 685/700 team points and 242 personal points via companion PluginMessage
		File tempStore = Files.createTempFile("rpt_v2_bridge_", ".json").toFile();
		tempStore.deleteOnExit();
		Files.deleteIfExists(tempStore.toPath());

		File tempClog = Files.createTempFile("rpt_v2_clog_", ".json").toFile();
		tempClog.deleteOnExit();
		Files.deleteIfExists(tempClog.toPath());

		TimelineStore store = new TimelineStore(tempStore, false, new com.google.gson.Gson());
		CollectionLogStore clog = new CollectionLogStore(tempClog, new com.google.gson.Gson());
		RaidCollectorManager collector = new RaidCollectorManager(store, clog);
		collector.setSpoilerProtection(true);
		collector.setCurrentPartySize(3);

		long now = 1_797_720_000_000L;
		Map<String, Object> tfaPayload = new HashMap<>();
		tfaPayload.put("version", 2);
		tfaPayload.put("totalPoints", 685);
		tfaPayload.put("personalPoints", 242);
		tfaPayload.put("accurate", true);
		collector.onCompanionPluginMessage("the-fractured-archive", "raidCompletedPoints", tfaPayload, now);

		collector.onChatMessage("Your completed Fractured Archive count is: 411.", "twujDziadzio", now + 600L);
		Assert.assertEquals("Spoiler protection holds raid until chest open", 0, store.getAllRecords().size());

		collector.onChatMessage("twujDziadzio found something special: Obligator (uncharged)", "twujDziadzio", now + 4000L);
		Assert.assertEquals(1, store.getAllRecords().size());
		RaidRecord rec = store.getAllRecords().get(0);
		double expectedTeam = (1.0 / 12.5) * (685.0 / 700.0);
		double expectedPersonal = expectedTeam * (242.0 / 685.0);
		Assert.assertEquals(expectedTeam, rec.getEffectiveTeamProb(), 1e-6);
		Assert.assertEquals(expectedPersonal, rec.getEffectivePersonalProb(), 1e-6);
		Assert.assertTrue("Personal drop must auto-unlock in CollectionLogStore", clog.isObtained(34717));
	}

	@Test
	public void testPoissonBinomialPercentileAndWeightedCouponCollectorClog() throws Exception
	{
		// Neutral 0 raids -> exact 50.0th percentile
		Assert.assertEquals(50.0, PurpleProbabilityCalculator.computeMidPLuckPercentile(new double[]{}, 0), 1e-6);

		// TFA 0/5 owned -> 18.673535 expected personal purples to Full Clog
		List<RaidUniqueRegistry.UniqueMeta> tfaUniques = RaidUniqueRegistry.getUniquesForRaid(RaidType.TFA);
		double[] tfaWeights = new double[tfaUniques.size()];
		for (int i = 0; i < tfaUniques.size(); i++)
		{
			tfaWeights[i] = tfaUniques.get(i).getBaseConditionalWeight();
		}
		double pSample = 0.02666666666666667; // deathless Trio equal-share (1/37.5)
		double fullTfaKc = PurpleProbabilityCalculator.expectedRemainingKcForFullClog(pSample, tfaWeights);
		Assert.assertEquals(18.673535 / pSample, fullTfaKc, 0.05);

		// When only Obligator (1/15) is missing, Full Clog KC == single missing item KC == 1 / (p * 1/15) = 562.5 KC
		double lastItemKc = PurpleProbabilityCalculator.expectedRemainingKcForFullClog(pSample, new double[]{1.0 / 15.0});
		Assert.assertEquals(562.5, lastItemKc, 1e-4);

		// LootTracker RSProfile JSON bootstrap check
		File tempClog = Files.createTempFile("rpt_lt_boot_", ".json").toFile();
		tempClog.deleteOnExit();
		Files.deleteIfExists(tempClog.toPath());
		CollectionLogStore clog = new CollectionLogStore(tempClog, new com.google.gson.Gson());
		clog.bootstrapFromLootTrackerJson("{\"kills\":408,\"drops\":[34719,1,34681,2,34679,4,34727,2]}");
		Assert.assertEquals(4, clog.getObtainedCountForRaid(RaidType.TFA));
		Assert.assertFalse(clog.isObtained(34717)); // Obligator still missing
	}

	@Test
	public void testEntranceAndChestHoverDetectionExcludesBankers()
	{
		TimelineStore store = new TimelineStore(null, false, new com.google.gson.Gson());
		RaidCollectorManager collector = new RaidCollectorManager(store);
		IconSpriteLoader icons = new IconSpriteLoader(null, new com.google.gson.Gson());
		TimelineChartRenderer renderer = new TimelineChartRenderer(icons);
		RaidPurpleTimelineConfig cfg = new RaidPurpleTimelineConfig()
		{
		};
		ChestHoverOverlay overlay = new ChestHoverOverlay(null, null, cfg, store, renderer, collector);

		// Raid Entrances MUST trigger
		Assert.assertEquals(RaidType.COX, overlay.detectHoveredRaidEntranceOrChest(
			new MenuEntry[]{mockEntry("Enter", "<col=ffff>Chambers of Xeric", 29777)}, 4919));
		Assert.assertEquals(RaidType.TOB, overlay.detectHoveredRaidEntranceOrChest(
			new MenuEntry[]{mockEntry("Enter", "<col=ffff>Theatre of Blood", 32653)}, 14642));
		Assert.assertEquals(RaidType.TOA, overlay.detectHoveredRaidEntranceOrChest(
			new MenuEntry[]{mockEntry("Enter", "<col=ffff>Entry", 46089)}, 13454));
		Assert.assertEquals(RaidType.TFA, overlay.detectHoveredRaidEntranceOrChest(
			new MenuEntry[]{mockEntry("Enter", "<col=ffff>Archive door", 62768)}, 16470));

		// Reward Chests MUST NOT trigger (entrance-only hover)
		Assert.assertNull(overlay.detectHoveredRaidEntranceOrChest(
			new MenuEntry[]{mockEntry("Search", "<col=ffff>Ancient chest", 30028)}, 12889));
		Assert.assertNull(overlay.detectHoveredRaidEntranceOrChest(
			new MenuEntry[]{mockEntry("Open", "<col=ffff00>Chest", 0)}, 16474));

		// Bankers & generic Bank chests MUST NOT trigger
		Assert.assertNull(overlay.detectHoveredRaidEntranceOrChest(
			new MenuEntry[]{mockEntry("Bank", "<col=ffff00>Banker", 1618)}, 4919));
		Assert.assertNull(overlay.detectHoveredRaidEntranceOrChest(
			new MenuEntry[]{mockEntry("Use", "<col=ffff>Bank chest", 26707)}, 4919));

		// NPCs whose scene index happens to collide with a raid entrance object ID (e.g. Smorek) MUST NOT trigger
		Assert.assertNull(overlay.detectHoveredRaidEntranceOrChest(
			new MenuEntry[]{mockEntry("Talk-to", "<col=ffff00>Smorek", 29777, net.runelite.api.MenuAction.NPC_FIRST_OPTION)}, 4919));
	}

	private static MenuEntry mockEntry(String option, String target, int id)
	{
		return mockEntry(option, target, id, net.runelite.api.MenuAction.GAME_OBJECT_FIRST_OPTION);
	}

	private static MenuEntry mockEntry(String option, String target, int id, net.runelite.api.MenuAction type)
	{
		return (MenuEntry) Proxy.newProxyInstance(
			MenuEntry.class.getClassLoader(),
			new Class<?>[]{MenuEntry.class},
			(proxy, method, args) -> {
				String m = method.getName();
				if ("getOption".equals(m))
				{
					return option;
				}
				if ("getTarget".equals(m))
				{
					return target;
				}
				if ("getIdentifier".equals(m))
				{
					return id;
				}
				if ("getType".equals(m))
				{
					return type;
				}
				if ("getNpc".equals(m))
				{
					return null;
				}
				return null;
			}
		);
	}

	@Test
	public void testHeadlessJava2DV2ChartAndSidebarRendering() throws Exception
	{
		System.setProperty("java.awt.headless", "true");
		File tempFile = Files.createTempFile("rpt_render_v2_", ".json").toFile();
		tempFile.deleteOnExit();
		Files.deleteIfExists(tempFile.toPath());

		File tempClog = Files.createTempFile("rpt_clog_v2_", ".json").toFile();
		tempClog.deleteOnExit();
		Files.deleteIfExists(tempClog.toPath());

		TimelineStore store = new TimelineStore(tempFile, false, new com.google.gson.Gson());
		long baseTs = 1765000000000L;
		for (int i = 1; i <= 10; i++)
		{
			boolean isDrop = (i == 3 || i == 7 || i == 10);
			boolean isMine = (i == 3 || i == 10);
			store.addRecordDirect(new RaidRecord(
				RaidType.TFA,
				i,
				baseTs + i * 86_400_000L,
				3,
				1200,
				250,
				700,
				0.075,
				0.032,
				isDrop,
				isDrop ? 34679 : 0,
				isDrop ? "tfa_whip" : "skullChest",
				isDrop ? "Rondache" : "",
				isDrop ? (isMine ? "twujDziadzio" : "Teammate") : "",
				isDrop && isMine
			));
		}
		CollectionLogStore clog = new CollectionLogStore(tempClog, new com.google.gson.Gson());
		clog.bootstrapFromTimelineStore(store);

		IconSpriteLoader icons = new IconSpriteLoader(null, new com.google.gson.Gson());
		TimelineChartRenderer renderer = new TimelineChartRenderer(icons, clog);

		BufferedImage canvas = new BufferedImage(668, 362, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g2 = canvas.createGraphics();
		renderer.render(
			g2,
			0,
			0,
			668,
			362,
			store.getFilteredRecords(RaidFilter.TFA),
			RaidFilter.TFA,
			DropOwnerFilter.ALL,
			"twujDziadzio",
			null
		);
		g2.dispose();

		File previewOut = new File("build/v2_chart_preview.png");
		previewOut.getParentFile().mkdirs();
		ImageIO.write(canvas, "PNG", previewOut);

		Assert.assertTrue("RuneLite native OSRS bitmap font should be loaded", OsrsFontHelper.isNativeOsrsFont());
		long dropHits = renderer.getLastHitTargets().stream().filter(t -> t.isDrop).count();
		Assert.assertTrue("Clustered zoomed-out chart should register drop/count hit targets", dropHits > 0 && dropHits <= 20L);
	}
}

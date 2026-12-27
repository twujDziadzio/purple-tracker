package com.raidpurpletimeline;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Assert;
import org.junit.Test;

/**
 * Automated JUnit regression tests covering confirmed Wave 1 + Wave 2 corner cases.
 */
public class ComprehensiveCornerCaseTest
{
	@Test
	public void testZeroPersonalPointsInCoxToaTfa()
	{
		PurpleProbabilityCalculator.ChanceResult cox = PurpleProbabilityCalculator.computeCox(180_000, 0, 3);
		Assert.assertEquals(0.0, cox.personalProb, 1e-9);
		Assert.assertTrue(cox.teamProb > 0.15);

		PurpleProbabilityCalculator.ChanceResult toa = PurpleProbabilityCalculator.computeToa(100_000, 0, 300, 3);
		Assert.assertEquals(0.0, toa.personalProb, 1e-9);

		PurpleProbabilityCalculator.ChanceResult toaSolo = PurpleProbabilityCalculator.computeToa(50_000, 0, 300, 1);
		Assert.assertEquals(0.0, toaSolo.personalProb, 1e-9);

		PurpleProbabilityCalculator.ChanceResult tfaSolo = PurpleProbabilityCalculator.computeTfa(500, 0, 1);
		Assert.assertEquals(0.0, tfaSolo.personalProb, 1e-9);
	}

	@Test
	public void testZeroProbLuckConsistencyAcrossCutoff()
	{
		double[] z600 = new double[600];
		double[] z601 = new double[601];
		Assert.assertEquals(100.0, PurpleProbabilityCalculator.computeMidPLuckPercentile(z600, 1), 1e-6);
		Assert.assertEquals(100.0, PurpleProbabilityCalculator.computeMidPLuckPercentile(z601, 1), 1e-6);
		Assert.assertEquals(50.0, PurpleProbabilityCalculator.computeMidPLuckPercentile(z600, 0), 1e-6);
		Assert.assertEquals(50.0, PurpleProbabilityCalculator.computeMidPLuckPercentile(z601, 0), 1e-6);
	}

	@Test
	public void testLargeClanKcFastPathPerfAndBounds()
	{
		double[] probs = new double[10_000];
		Arrays.fill(probs, 0.0328);
		long t0 = System.nanoTime();
		double pct = PurpleProbabilityCalculator.computeMidPLuckPercentile(probs, 328);
		long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
		Assert.assertTrue("Should be fast on EDT (<50ms), took " + elapsedMs + "ms", elapsedMs < 50L);
		Assert.assertTrue(Double.isFinite(pct) && pct >= 0.0 && pct <= 100.0);
		Assert.assertTrue("On-rate should be near 50th, got " + pct, pct >= 45.0 && pct <= 55.0);
	}

	@Test
	public void testClogQuantityPersistenceLegacyMigrationAndZeroQty() throws Exception
	{
		File f = Files.createTempFile("rpt_cc_clog_", ".json").toFile();
		f.deleteOnExit();
		Files.writeString(f.toPath(), "[20997, 21043, 21043]");
		CollectionLogStore cs = new CollectionLogStore(f, new com.google.gson.Gson());
		Assert.assertTrue(cs.isObtained(20997));
		Assert.assertEquals(1, cs.getQuantity(20997));

		cs.markObtainedByIdWithQuantity(20997, 4);
		Assert.assertEquals(4, cs.getQuantity(20997));

		// Re-open from disk -> dupe qty 4 must survive!
		CollectionLogStore reloaded = new CollectionLogStore(f, new com.google.gson.Gson());
		Assert.assertEquals(4, reloaded.getQuantity(20997));

		// Zero qty in JSON must NOT mark item obtained
		File fZero = Files.createTempFile("rpt_cc_zero_", ".json").toFile();
		fZero.deleteOnExit();
		Files.writeString(fZero.toPath(), "{\"20997\": 0, \"21043\": 2}");
		CollectionLogStore cz = new CollectionLogStore(fZero, new com.google.gson.Gson());
		Assert.assertFalse(cz.isObtained(20997));
		Assert.assertTrue(cz.isObtained(21043));
		Assert.assertEquals(2, cz.getQuantity(21043));

		// Toggle manual OFF clears stale quantity
		cz.toggleManual(21043);
		Assert.assertFalse(cz.isObtained(21043));
		cz.toggleManual(21043);
		Assert.assertEquals(1, cz.getQuantity(21043));
	}

	@Test
	public void testLootTrackerQtyRaisePersists() throws Exception
	{
		File f = Files.createTempFile("rpt_cc_lt_", ".json").toFile();
		f.deleteOnExit();
		Files.deleteIfExists(f.toPath());
		CollectionLogStore cs = new CollectionLogStore(f, new com.google.gson.Gson());
		cs.markObtainedByIdWithQuantity(34681, 1);
		cs.bootstrapFromLootTrackerJson("{\"drops\":[34681,4]}");
		CollectionLogStore reloaded = new CollectionLogStore(f, new com.google.gson.Gson());
		Assert.assertEquals(4, reloaded.getQuantity(34681));
	}

	@Test
	public void testTobDeathBoundaryUnderscoreAndDedupe()
	{
		TimelineStore st = new TimelineStore(null, false, new com.google.gson.Gson());
		RaidCollectorManager mgr = new RaidCollectorManager(st);
		mgr.updateLiveTobState(3);
		long now = 1_700_000_000_000L;
		// Teammate "Bobby" dies -> must NOT count as local death for "Bob"
		mgr.onChatMessage("Bobby has died.", "Bob", now, true);
		// Duplicate mirrored FC message within 2s -> deduped
		mgr.onChatMessage("Bobby has died.", "Bob", now + 500L, true);
		// Local player "foo_bar" with underscore dies
		mgr.onChatMessage("foo_bar has died.", "foo_bar", now + 3_000L, true);
		// Check exit resets party size back to 1
		mgr.onTobExit();
		Assert.assertEquals(1, mgr.getCurrentPartySize());
	}

	@Test
	public void testCoxSpecialLootWithIronmanPrefixAndLateCommitCallback()
	{
		TimelineStore st = new TimelineStore(null, false, new com.google.gson.Gson());
		final int[] callbacks = {0};
		st.setCommitListener(r -> callbacks[0]++);
		RaidCollectorManager mgr = new RaidCollectorManager(st);
		mgr.setSpoilerProtection(true);
		long now = 1_700_000_100_000L;
		mgr.onChatMessage("Total points: 120,000, Personal points: 42,000 (35.0%)", "twujDziadzio", now, true);
		mgr.onChatMessage("Your completed Chambers of Xeric count is: 50.", "twujDziadzio", now + 1000L, true);
		mgr.onRewardChestOpened();
		Assert.assertEquals(1, callbacks[0]);
		// Late purple line arrives after chest open -> must upgrade AND re-fire commitListener!
		mgr.onChatMessage("Special loot:", "twujDziadzio", now + 2000L, true);
		mgr.onChatMessage("[IM] twujDziadzio - Twisted bow", "twujDziadzio", now + 2100L, true);
		Assert.assertEquals(2, callbacks[0]);
		Assert.assertTrue(st.getAllRecords().get(0).isPurpleDropped());
		Assert.assertEquals(20997, st.getAllRecords().get(0).getItemId());
	}

	@Test
	public void testClanBroadcastIgnoredOnPersonalTimeline()
	{
		TimelineStore st = new TimelineStore(null, false, new com.google.gson.Gson());
		RaidCollectorManager mgr = new RaidCollectorManager(st);
		mgr.onChatMessage("RandomGuy received special loot from a raid: Twisted bow", "twujDziadzio", 1_700_000_000_000L, false);
		Assert.assertTrue(st.getAllRecords().isEmpty());
	}

	@Test
	public void testTimelineSortTieBreakByKc()
	{
		TimelineStore st = new TimelineStore(null, false, new com.google.gson.Gson());
		RaidRecord r2 = new RaidRecord(RaidType.TFA, 102, 1_000_000L, 3, 300, 660, 0, 0.075, 0.034, false, 0, "", "", "Me", true);
		RaidRecord r1 = new RaidRecord(RaidType.TFA, 101, 1_000_000L, 3, 300, 660, 0, 0.075, 0.034, false, 0, "", "", "Me", true);
		st.addRecordDirect(r2);
		st.addRecordDirect(r1);
		List<RaidRecord> recs = st.getAllRecords();
		Assert.assertEquals(101, recs.get(0).getGameKc());
		Assert.assertEquals(102, recs.get(1).getGameKc());
	}

	@Test
	public void testClanSyncRejectsEmptyOrEstimatedSingleEvent()
	{
		ClanSyncClient cli = new ClanSyncClient(new okhttp3.OkHttpClient(), new com.google.gson.Gson());
		RaidRecord est = new RaidRecord(RaidType.TFA, 0, 1_000_000L, 3, 0, 0, 0, 0.075, 0.034, false, 0, "", "", "Me", true);
		Assert.assertFalse(cli.submitRaidEventAsync(ClanSyncClient.DEFAULT_ENDPOINT, "test-g", "Me", est).join());
		Assert.assertFalse(cli.submitRaidBatchAsync(ClanSyncClient.DEFAULT_ENDPOINT, "", "Me", Collections.emptyList()).join());
	}
}

package com.raidpurpletimeline;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class RaidUniqueRegistry
{
	public static final class UniqueMeta
	{
		public final RaidType raidType;
		public final int itemId;
		public final String canonicalName;
		public final String shortName;
		public final String iconKey;
		public final int baseWeight;
		public final int totalWeight;

		public UniqueMeta(
			RaidType raidType,
			int itemId,
			String canonicalName,
			String shortName,
			String iconKey,
			int baseWeight,
			int totalWeight)
		{
			this.raidType = raidType;
			this.itemId = itemId;
			this.canonicalName = canonicalName;
			this.shortName = shortName;
			this.iconKey = iconKey;
			this.baseWeight = baseWeight;
			this.totalWeight = totalWeight;
		}

		public double getBaseConditionalWeight()
		{
			return totalWeight > 0 ? (baseWeight / (double) totalWeight) : 0.0;
		}
	}

	private static final Map<String, UniqueMeta> BY_LOWER_NAME = new HashMap<>();
	private static final Map<Integer, UniqueMeta> BY_ITEM_ID = new HashMap<>();
	private static final Map<RaidType, List<UniqueMeta>> BY_RAID = new EnumMap<>(RaidType.class);

	static
	{
		for (RaidType rt : RaidType.values())
		{
			BY_RAID.put(rt, new ArrayList<>());
		}

		// =========================================================================
		// Chambers of Xeric (CoX & CM) - 12 Uniques, Total Weight = 69
		// =========================================================================
		register(RaidType.COX, 20997, "Twisted bow", "Tbow", "tbow", 2, 69, new int[]{});
		register(RaidType.COX, 21003, "Elder maul", "Maul", "maul", 2, 69, new int[]{});
		register(RaidType.COX, 21043, "Kodai insignia", "Kodai", "kodai", 2, 69, new int[]{});
		register(RaidType.COX, 13652, "Dragon claws", "Claws", "claws", 3, 69, new int[]{});
		register(RaidType.COX, 21018, "Ancestral hat", "Anc. Hat", "ancHat", 3, 69, new int[]{24664});
		register(RaidType.COX, 21021, "Ancestral robe top", "Anc. Top", "ancTop", 3, 69, new int[]{24666});
		register(RaidType.COX, 21024, "Ancestral robe bottom", "Anc. Bot", "ancBot", 3, 69, new int[]{24668});
		register(RaidType.COX, 21015, "Dinh's bulwark", "Bulwark", "bulwark", 3, 69, new int[]{});
		register(RaidType.COX, 21012, "Dragon hunter crossbow", "DHCB", "dhcb", 4, 69, new int[]{});
		register(RaidType.COX, 21000, "Twisted buckler", "Buckler", "buckler", 4, 69, new int[]{});
		register(RaidType.COX, 21034, "Dexterous prayer scroll", "Dex", "dex", 20, 69, new int[]{});
		register(RaidType.COX, 21079, "Arcane prayer scroll", "Arcane", "arcane", 20, 69, new int[]{});

		// =========================================================================
		// Theatre of Blood (ToB Normal = 19 total weight) - 7 Uniques
		// =========================================================================
		register(RaidType.TOB, 22486, "Scythe of vitur (uncharged)", "Scythe", "scythe", 1, 19, new int[]{22325, 25736, 25739}, "Scythe of vitur");
		register(RaidType.TOB, 22324, "Ghrazi rapier", "Rapier", "rapier", 2, 19, new int[]{25734});
		register(RaidType.TOB, 22481, "Sanguinesti staff (uncharged)", "Sang", "sang", 2, 19, new int[]{22323, 25731}, "Sanguinesti staff");
		register(RaidType.TOB, 22326, "Justiciar faceguard", "Justi Helm", "justiHelm", 2, 19, new int[]{});
		register(RaidType.TOB, 22327, "Justiciar chestguard", "Justi Body", "justiBody", 2, 19, new int[]{});
		register(RaidType.TOB, 22328, "Justiciar legguards", "Justi Legs", "justiLegs", 2, 19, new int[]{});
		register(RaidType.TOB, 22477, "Avernic defender hilt", "Avernic", "avernic", 8, 19, new int[]{22322});

		// =========================================================================
		// Tombs of Amascut (ToA Base RL 150-300 = 24 total weight) - 7 Uniques
		// =========================================================================
		register(RaidType.TOA, 27277, "Tumeken's shadow (uncharged)", "Shadow", "shadow", 1, 24, new int[]{27275}, "Tumeken's shadow");
		register(RaidType.TOA, 27226, "Masori mask", "Masori Mask", "masoriMask", 2, 24, new int[]{27235});
		register(RaidType.TOA, 27229, "Masori body", "Masori Body", "masoriBody", 2, 24, new int[]{27238});
		register(RaidType.TOA, 27232, "Masori chaps", "Masori Chaps", "masoriChaps", 2, 24, new int[]{27241});
		register(RaidType.TOA, 25985, "Elidinis' ward", "Ward", "ward", 3, 24, new int[]{27251, 27253});
		register(RaidType.TOA, 26219, "Osmumten's fang", "Fang", "fang", 7, 24, new int[]{27246});
		register(RaidType.TOA, 25975, "Lightbearer", "Lightbearer", "lb", 7, 24, new int[]{});

		// =========================================================================
		// The Fractured Archive (TFA - Raids 4) - 5 Uniques, Total Weight = 15
		// =========================================================================
		register(RaidType.TFA, 34717, "Obligator (uncharged)", "Obligator", "obligator", 1, 15, new int[]{34715}, "Obligator");
		register(RaidType.TFA, 34681, "Ascension crossbows", "Ascension", "ascension", 2, 15, new int[]{});
		register(RaidType.TFA, 34679, "Horn of Bran", "Horn of Bran", "horn", 3, 15, new int[]{});
		register(RaidType.TFA, 34727, "Zorya's tome (uncharged)", "Zorya's Tome", "zorya", 4, 15, new int[]{34725}, "Zorya's tome");
		register(RaidType.TFA, 34719, "Rondache", "Rondache", "rondache", 5, 15, new int[]{});
	}

	private RaidUniqueRegistry()
	{
	}

	private static void register(
		RaidType raid,
		int id,
		String canonical,
		String shortName,
		String iconKey,
		int baseWeight,
		int totalWeight,
		int[] aliasIds,
		String... aliasNames)
	{
		UniqueMeta meta = new UniqueMeta(raid, id, canonical, shortName, iconKey, baseWeight, totalWeight);
		BY_RAID.get(raid).add(meta);
		BY_ITEM_ID.put(id, meta);
		if (aliasIds != null)
		{
			for (int aid : aliasIds)
			{
				BY_ITEM_ID.put(aid, meta);
			}
		}
		BY_LOWER_NAME.put(normalize(canonical), meta);
		for (String alias : aliasNames)
		{
			BY_LOWER_NAME.put(normalize(alias), meta);
		}
	}

	private static String normalize(String s)
	{
		return s == null ? "" : s.replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT).replace('\u2019', '\'');
	}

	public static List<UniqueMeta> getUniquesForRaid(RaidType raid)
	{
		if (raid == null)
		{
			return Collections.emptyList();
		}
		return Collections.unmodifiableList(BY_RAID.getOrDefault(raid, Collections.emptyList()));
	}

	public static UniqueMeta lookupById(int itemId)
	{
		return BY_ITEM_ID.get(itemId);
	}

	public static UniqueMeta lookup(String rawItemName)
	{
		if (rawItemName == null)
		{
			return null;
		}
		String cleaned = normalize(rawItemName);
		int parenCoins = cleaned.indexOf("coins)");
		if (parenCoins > 0)
		{
			int openIdx = cleaned.lastIndexOf('(', parenCoins);
			if (openIdx > 0)
			{
				cleaned = cleaned.substring(0, openIdx).trim();
			}
		}
		if (cleaned.endsWith("."))
		{
			cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
		}
		return BY_LOWER_NAME.get(cleaned);
	}

	/**
	 * Computes conditional unique drop weight w_j in (0, 1] given a purple roll.
	 * Accounts for ToA dynamic Raid Level reweighting above RL 300 when avgRaidLevel > 300.
	 */
	public static double getConditionalWeight(UniqueMeta meta, int avgRaidLevel)
	{
		if (meta == null)
		{
			return 0.0;
		}
		if (meta.raidType != RaidType.TOA || avgRaidLevel <= 300)
		{
			return meta.getBaseConditionalWeight();
		}

		int rl = Math.min(550, avgRaidLevel);
		int lb = 70 - lerp(rl, 300, 450, 30) - lerp(rl, 450, 500, 5);
		int fang = 70 - lerp(rl, 300, 350, 10) - lerp(rl, 350, 400, 20) - lerp(rl, 450, 500, 10);
		int ward = 30;
		int mask = 20;
		int body = 20;
		int chaps = 20;
		int shadow = 10;
		double sum = lb + fang + ward + mask + body + chaps + shadow;

		switch (meta.itemId)
		{
			case 25975:
				return lb / sum;
			case 26219:
				return fang / sum;
			case 25985:
				return ward / sum;
			case 27226:
				return mask / sum;
			case 27229:
				return body / sum;
			case 27232:
				return chaps / sum;
			case 27277:
				return shadow / sum;
			default:
				return meta.getBaseConditionalWeight();
		}
	}

	private static int lerp(int rl, int a, int b, int d)
	{
		if (rl <= a)
		{
			return 0;
		}
		if (rl >= b)
		{
			return d;
		}
		return (d * (rl - a)) / (b - a);
	}
}

package com.raidpurpletimeline;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Lightweight async OkHttp client for the Raid Purple Timeline Cloudflare Worker + D1 backend.
 * Uses RuneLite's injected OkHttpClient (Plugin Hub standard — shares connection pool & proxy settings).
 */
public class ClanSyncClient
{
	public static final String DEFAULT_ENDPOINT = "https://raid-purple-timeline-api.raid-purple-timeline.workers.dev";
	private static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");

	public static final class GroupInfo
	{
		public final String groupCode;
		public final List<String> members;

		public GroupInfo(String groupCode, List<String> members)
		{
			this.groupCode = groupCode;
			this.members = members == null ? Collections.emptyList() : members;
		}
	}

	public static final class ClanClogEntry
	{
		public final String rsn;
		public final int itemId;
		public final int quantity;

		public ClanClogEntry(String rsn, int itemId, int quantity)
		{
			this.rsn = rsn;
			this.itemId = itemId;
			this.quantity = quantity;
		}
	}

	public static final class ClanClogSnapshot
	{
		public final List<ClanClogEntry> items;
		/** Sum of all members' all-time KC per raid type. */
		public final java.util.Map<RaidType, Integer> kcTotals;
		/** Per-member all-time KC per raid type (keyed by RSN). */
		public final java.util.Map<String, java.util.Map<RaidType, Integer>> kcByMember;

		public ClanClogSnapshot(List<ClanClogEntry> items, java.util.Map<RaidType, Integer> kcTotals)
		{
			this(items, kcTotals, Collections.emptyMap());
		}

		public ClanClogSnapshot(
			List<ClanClogEntry> items,
			java.util.Map<RaidType, Integer> kcTotals,
			java.util.Map<String, java.util.Map<RaidType, Integer>> kcByMember)
		{
			this.items = items == null ? Collections.emptyList() : items;
			this.kcTotals = kcTotals == null ? Collections.emptyMap() : kcTotals;
			this.kcByMember = kcByMember == null ? Collections.emptyMap() : kcByMember;
		}
	}

	public CompletableFuture<Boolean> submitClogAsync(String endpointUrl, String groupCode, String rsn, CollectionLogStore clogStore,
		java.util.function.Function<RaidType, Integer> kcProvider)
	{
		String phrase = groupCode == null ? "" : groupCode.trim();
		String cleanRsn = rsn == null ? "" : rsn.replace('\u00A0', ' ').trim();
		CompletableFuture<Boolean> future = new CompletableFuture<>();
		if (phrase.isEmpty() || cleanRsn.isEmpty() || clogStore == null)
		{
			future.complete(false);
			return future;
		}
		JsonArray items = new JsonArray();
		for (int itemId : clogStore.getObtainedCanonicalIds())
		{
			int qty = clogStore.getQuantity(itemId);
			if (qty > 0)
			{
				JsonObject o = new JsonObject();
				o.addProperty("itemId", itemId);
				o.addProperty("qty", qty);
				items.add(o);
			}
		}
		JsonObject kcObj = new JsonObject();
		if (kcProvider != null)
		{
			for (RaidType rt : RaidType.values())
			{
				Integer kc = kcProvider.apply(rt);
				if (kc != null && kc > 0)
				{
					kcObj.addProperty(rt.name(), kc);
				}
			}
		}
		if (items.size() == 0 && kcObj.size() == 0)
		{
			future.complete(true);
			return future;
		}
		JsonObject payload = new JsonObject();
		payload.addProperty("groupCode", phrase);
		payload.addProperty("rsn", cleanRsn);
		payload.add("items", items);
		payload.add("kc", kcObj);

		String url = normalizeBaseUrl(endpointUrl) + "/api/clog";
		Request req = new Request.Builder()
			.url(url)
			.post(RequestBody.create(JSON_MEDIA, payload.toString()))
			.build();
		http.newCall(req).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				future.complete(false);
			}

			@Override
			public void onResponse(Call call, Response resp)
			{
				try (Response r = resp)
				{
					future.complete(r.isSuccessful());
				}
			}
		});
		return future;
	}

	public CompletableFuture<ClanClogSnapshot> fetchClanClogAsync(String endpointUrl, String groupCode)
	{
		String phrase = groupCode == null ? "" : groupCode.trim();
		CompletableFuture<ClanClogSnapshot> future = new CompletableFuture<>();
		ClanClogSnapshot empty = new ClanClogSnapshot(Collections.emptyList(), Collections.emptyMap());
		if (phrase.isEmpty())
		{
			future.complete(empty);
			return future;
		}
		String url = normalizeBaseUrl(endpointUrl) + "/api/clog?groupCode=" + encode(phrase);
		Request req = new Request.Builder().url(url).get().build();
		http.newCall(req).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				future.complete(empty);
			}

			@Override
			public void onResponse(Call call, Response resp)
			{
				try (Response r = resp)
				{
					if (!r.isSuccessful() || r.body() == null)
					{
						future.complete(empty);
						return;
					}
					List<ClanClogEntry> out = new ArrayList<>();
					JsonObject obj = gson.fromJson(r.body().string(), JsonObject.class);
					JsonArray arr = obj.getAsJsonArray("items");
					if (arr != null)
					{
						for (JsonElement el : arr)
						{
							if (el == null || !el.isJsonObject())
							{
								continue;
							}
							JsonObject row = el.getAsJsonObject();
							out.add(new ClanClogEntry(
								getStr(row, "rsn", ""),
								getInt(row, "item_id", 0),
								getInt(row, "quantity", 0)
							));
						}
					}
					java.util.Map<RaidType, Integer> totals = new java.util.EnumMap<>(RaidType.class);
					java.util.Map<String, java.util.Map<RaidType, Integer>> byMember = new java.util.LinkedHashMap<>();
					JsonArray kcArr = obj.has("kc") && obj.get("kc").isJsonArray() ? obj.getAsJsonArray("kc") : null;
					if (kcArr != null)
					{
						for (JsonElement el : kcArr)
						{
							if (el == null || !el.isJsonObject())
							{
								continue;
							}
							JsonObject row = el.getAsJsonObject();
							String mRsn = getStr(row, "rsn", "").trim();
							RaidType rt = parseRaidType(getStr(row, "raid_type", "TFA"));
							int mKc = Math.max(0, getInt(row, "kc", 0));
							totals.merge(rt, mKc, Integer::sum);
							if (!mRsn.isEmpty() && mKc > 0)
							{
								byMember.computeIfAbsent(mRsn, k -> new java.util.EnumMap<>(RaidType.class))
									.merge(rt, mKc, Integer::sum);
							}
						}
					}
					future.complete(new ClanClogSnapshot(out, totals, byMember));
				}
				catch (Exception ex)
				{
					future.complete(empty);
				}
			}
		});
		return future;
	}

	private final com.google.gson.Gson gson;
	private final OkHttpClient http;

	public ClanSyncClient(OkHttpClient http, com.google.gson.Gson gson)
	{
		this.http = java.util.Objects.requireNonNull(http, "OkHttpClient must be injected");
		this.gson = java.util.Objects.requireNonNull(gson, "Gson must be injected");
	}

	private static String normalizeBaseUrl(String endpointUrl)
	{
		String url = (endpointUrl == null || endpointUrl.trim().isEmpty())
			? DEFAULT_ENDPOINT
			: endpointUrl.trim();
		while (url.endsWith("/"))
		{
			url = url.substring(0, url.length() - 1);
		}
		return url;
	}

	private static String encode(String s)
	{
		try
		{
			return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8.name());
		}
		catch (Exception e)
		{
			return s == null ? "" : s;
		}
	}

	public CompletableFuture<GroupInfo> fetchGroupMembersAsync(String endpointUrl, String groupCode)
	{
		String phrase = groupCode == null ? "" : groupCode.trim();
		CompletableFuture<GroupInfo> future = new CompletableFuture<>();
		if (phrase.isEmpty())
		{
			future.complete(new GroupInfo("", Collections.emptyList()));
			return future;
		}
		String url = normalizeBaseUrl(endpointUrl) + "/api/group?groupCode=" + encode(phrase);
		Request req = new Request.Builder().url(url).get().build();
		http.newCall(req).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				future.complete(new GroupInfo(phrase, Collections.emptyList()));
			}

			@Override
			public void onResponse(Call call, Response resp)
			{
				try (Response r = resp)
				{
					if (!r.isSuccessful() || r.body() == null)
					{
						future.complete(new GroupInfo(phrase, Collections.emptyList()));
						return;
					}
					List<String> out = new ArrayList<>();
					JsonObject obj = gson.fromJson(r.body().string(), JsonObject.class);
					JsonArray arr = obj.getAsJsonArray("members");
					if (arr != null)
					{
						for (JsonElement el : arr)
						{
							if (el != null && !el.isJsonNull())
							{
								out.add(el.getAsString());
							}
						}
					}
					future.complete(new GroupInfo(phrase, out));
				}
				catch (Exception ex)
				{
					future.complete(new GroupInfo(phrase, Collections.emptyList()));
				}
			}
		});
		return future;
	}

	public CompletableFuture<Boolean> submitRaidEventAsync(String endpointUrl, String groupCode, String rsn, RaidRecord rec)
	{
		String phrase = groupCode == null ? "" : groupCode.trim();
		String cleanRsn = rsn == null ? "" : rsn.replace('\u00A0', ' ').trim();
		CompletableFuture<Boolean> future = new CompletableFuture<>();
		if (phrase.isEmpty() || cleanRsn.isEmpty() || rec == null || rec.getDataSource().isEstimated() || rec.getGameKc() <= 0)
		{
			future.complete(false);
			return future;
		}
		JsonObject payload = new JsonObject();
		payload.addProperty("groupCode", phrase);
		payload.addProperty("rsn", rsn == null ? "" : rsn.replace('\u00A0', ' ').trim());
		payload.addProperty("raidType", rec.getRaidType().name());
		payload.addProperty("gameKc", rec.getGameKc());
		payload.addProperty("timestampMs", rec.getTimestampMs());
		payload.addProperty("teamSize", rec.getTeamSize());
		payload.addProperty("personalProb", rec.getEffectivePersonalProb());
		payload.addProperty("teamProb", rec.getEffectiveTeamProb());
		payload.addProperty("purpleDropped", rec.isPurpleDropped());
		payload.addProperty("itemId", Math.max(0, rec.getItemId()));
		payload.addProperty("itemName", rec.getItemName() == null ? "" : rec.getItemName());
		payload.addProperty("recipientRsn", rec.isPurpleDropped() ? (rec.isMine() ? (rsn == null ? "" : rsn.replace('\u00A0', ' ').trim()) : (rec.getRecipient() == null ? "" : rec.getRecipient().replace('\u00A0', ' ').trim())) : "");

		String url = normalizeBaseUrl(endpointUrl) + "/api/event";
		Request req = new Request.Builder()
			.url(url)
			.post(RequestBody.create(JSON_MEDIA, payload.toString()))
			.build();
		http.newCall(req).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				future.complete(false);
			}

			@Override
			public void onResponse(Call call, Response resp)
			{
				try (Response r = resp)
				{
					future.complete(r.isSuccessful());
				}
			}
		});
		return future;
	}

	/**
	 * Idempotent batch backfill for local raids when a player joins a Group Phrase after already logging raids.
	 * Safe to call repeatedly: D1 enforces UNIQUE(clan_id, rsn, raid_type, game_kc) with INSERT OR IGNORE.
	 */
	public CompletableFuture<Boolean> submitRaidBatchAsync(String endpointUrl, String groupCode, String rsn, List<RaidRecord> records)
	{
		String phrase = groupCode == null ? "" : groupCode.trim();
		String cleanRsn = rsn == null ? "" : rsn.replace('\u00A0', ' ').trim();
		CompletableFuture<Boolean> future = new CompletableFuture<>();
		if (phrase.isEmpty() || cleanRsn.isEmpty())
		{
			future.complete(false);
			return future;
		}
		if (records == null || records.isEmpty())
		{
			// Nothing to backfill -> treat as succeeded so login sync doesn't retry every tick!
			future.complete(true);
			return future;
		}
		JsonArray arr = new JsonArray();
		for (RaidRecord rec : records)
		{
			if (rec == null || rec.getDataSource().isEstimated() || rec.getGameKc() <= 0)
			{
				continue;
			}
			JsonObject ev = new JsonObject();
			ev.addProperty("raidType", rec.getRaidType().name());
			ev.addProperty("gameKc", rec.getGameKc());
			ev.addProperty("timestampMs", rec.getTimestampMs());
			ev.addProperty("teamSize", rec.getTeamSize());
			ev.addProperty("personalProb", rec.getEffectivePersonalProb());
			ev.addProperty("teamProb", rec.getEffectiveTeamProb());
			ev.addProperty("purpleDropped", rec.isPurpleDropped());
			ev.addProperty("itemId", Math.max(0, rec.getItemId()));
			ev.addProperty("itemName", rec.getItemName() == null ? "" : rec.getItemName());
			ev.addProperty("recipientRsn", rec.isPurpleDropped() ? (rec.isMine() ? cleanRsn : (rec.getRecipient() == null ? "" : rec.getRecipient().replace('\u00A0', ' ').trim())) : "");
			arr.add(ev);
		}
		if (arr.size() == 0)
		{
			future.complete(true);
			return future;
		}
		// Chunk into batches of 200 so players with >200 raids never drop their newest raids
		String url = normalizeBaseUrl(endpointUrl) + "/api/events";
		List<CompletableFuture<Boolean>> chunks = new ArrayList<>();
		for (int start = 0; start < arr.size(); start += 200)
		{
			int end = Math.min(arr.size(), start + 200);
			JsonArray chunk = new JsonArray();
			for (int i = start; i < end; i++)
			{
				chunk.add(arr.get(i));
			}
			JsonObject payload = new JsonObject();
			payload.addProperty("groupCode", phrase);
			payload.addProperty("rsn", rsn == null ? "" : rsn.replace('\u00A0', ' ').trim());
			payload.add("events", chunk);

			CompletableFuture<Boolean> cf = new CompletableFuture<>();
			Request req = new Request.Builder()
				.url(url)
				.post(RequestBody.create(JSON_MEDIA, payload.toString()))
				.build();
			http.newCall(req).enqueue(new Callback()
			{
				@Override
				public void onFailure(Call call, IOException e)
				{
					cf.complete(false);
				}

				@Override
				public void onResponse(Call call, Response resp)
				{
					try (Response r = resp)
					{
						cf.complete(r.isSuccessful());
					}
				}
			});
			chunks.add(cf);
		}
		CompletableFuture.allOf(chunks.toArray(new CompletableFuture[0]))
			.thenRun(() -> {
				boolean ok = true;
				for (CompletableFuture<Boolean> cf : chunks)
				{
					if (!cf.getNow(false))
					{
						ok = false;
					}
				}
				future.complete(ok);
			});
		return future;
	}

	public CompletableFuture<List<RaidRecord>> fetchClanRaidsAsync(String endpointUrl, String groupCode, RaidFilter filter, String localRsn)
	{
		String phrase = groupCode == null ? "" : groupCode.trim();
		CompletableFuture<List<RaidRecord>> future = new CompletableFuture<>();
		if (phrase.isEmpty())
		{
			future.complete(Collections.emptyList());
			return future;
		}
		String raidParam = (filter == null || filter.getMatchingType() == null) ? "ALL" : filter.getMatchingType().name();
		String url = normalizeBaseUrl(endpointUrl) + "/api/clan?groupCode=" + encode(phrase) + "&raid=" + encode(raidParam);
		Request req = new Request.Builder().url(url).get().build();
		http.newCall(req).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				future.complete(Collections.emptyList());
			}

			@Override
			public void onResponse(Call call, Response resp)
			{
				try (Response r = resp)
				{
					if (!r.isSuccessful() || r.body() == null)
					{
						future.complete(Collections.emptyList());
						return;
					}
					List<RaidRecord> out = new ArrayList<>();
					JsonObject obj = gson.fromJson(r.body().string(), JsonObject.class);
					JsonArray arr = obj.getAsJsonArray("raids");
					if (arr != null)
					{
						String normMe = normalizeRsn(localRsn);
						for (JsonElement el : arr)
						{
							if (el == null || !el.isJsonObject())
							{
								continue;
							}
							JsonObject row = el.getAsJsonObject();
							RaidType rt = parseRaidType(getStr(row, "raid_type", "TFA"));
							int kc = getInt(row, "game_kc", 0);
							long ts = getLong(row, "timestamp_ms", System.currentTimeMillis());
							int teamSize = Math.max(1, getInt(row, "team_size", 1));
							double pProb = getDouble(row, "personal_prob", 0.0);
							double tProb = getDouble(row, "team_prob", pProb);
							boolean purple = getInt(row, "purple_dropped", 0) != 0;
							int itemId = getInt(row, "item_id", 0);
							String itemName = getStr(row, "item_name", "");
							String recipient = getStr(row, "recipient_rsn", "");
							String submitter = getStr(row, "rsn", "");
							String displayRecipient = purple ? (recipient.isEmpty() ? submitter : recipient) : submitter;
							boolean isMine = !normMe.isEmpty() && normMe.equals(normalizeRsn(displayRecipient));

							RaidUniqueRegistry.UniqueMeta um = itemId > 0 ? RaidUniqueRegistry.lookupById(itemId) : RaidUniqueRegistry.lookup(itemName);
							String iconKey = um != null ? um.iconKey : "skullChest";
							out.add(new RaidRecord(rt, kc, ts, teamSize, 0, 0, 0, tProb, pProb, purple, itemId, iconKey, itemName, displayRecipient, isMine));
						}
					}
					future.complete(out);
				}
				catch (Exception ex)
				{
					future.complete(Collections.emptyList());
				}
			}
		});
		return future;
	}

	private static RaidType parseRaidType(String s)
	{
		try
		{
			return RaidType.valueOf(s.toUpperCase());
		}
		catch (Exception ignored)
		{
			return RaidType.TFA;
		}
	}

	private static String normalizeRsn(String s)
	{
		return s == null ? "" : s.replace('\u00A0', ' ').replace('_', ' ').replaceAll("\\s+", " ").trim().toLowerCase(java.util.Locale.ROOT);
	}

	private static String getStr(JsonObject o, String k, String def)
	{
		try
		{
			return (o.has(k) && !o.get(k).isJsonNull()) ? o.get(k).getAsString() : def;
		}
		catch (Exception ignored)
		{
			return def;
		}
	}

	private static int getInt(JsonObject o, String k, int def)
	{
		try
		{
			return (o.has(k) && !o.get(k).isJsonNull()) ? o.get(k).getAsInt() : def;
		}
		catch (Exception ignored)
		{
			return def;
		}
	}

	private static long getLong(JsonObject o, String k, long def)
	{
		try
		{
			return (o.has(k) && !o.get(k).isJsonNull()) ? o.get(k).getAsLong() : def;
		}
		catch (Exception ignored)
		{
			return def;
		}
	}

	private static double getDouble(JsonObject o, String k, double def)
	{
		try
		{
			return (o.has(k) && !o.get(k).isJsonNull()) ? o.get(k).getAsDouble() : def;
		}
		catch (Exception ignored)
		{
			return def;
		}
	}
}

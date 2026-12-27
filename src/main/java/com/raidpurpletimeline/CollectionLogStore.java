package com.raidpurpletimeline;

import com.google.gson.Gson;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class CollectionLogStore
{
	private final Gson gson;
	private final File storageFile;
	private final Map<Integer, Integer> obtainedQuantities = new ConcurrentHashMap<>();
	private final Set<Integer> obtainedCanonicalIds = ConcurrentHashMap.newKeySet();
	private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();

	public CollectionLogStore(File storageFile, Gson gson)
	{
		this.gson = java.util.Objects.requireNonNull(gson, "Gson must be injected").newBuilder().setPrettyPrinting().create();
		this.storageFile = storageFile;
		load();
	}

	public void addChangeListener(Runnable listener)
	{
		if (listener != null)
		{
			changeListeners.add(listener);
		}
	}

	private void notifyListeners()
	{
		for (Runnable r : changeListeners)
		{
			try
			{
				r.run();
			}
			catch (Exception ignored)
			{
			}
		}
	}

	private synchronized void load()
	{
		obtainedCanonicalIds.clear();
		obtainedQuantities.clear();
		if (storageFile != null && storageFile.exists() && storageFile.length() > 1)
		{
			try (FileReader reader = new FileReader(storageFile, StandardCharsets.UTF_8))
			{
				JsonElement root = gson.fromJson(reader, JsonElement.class);
				if (root != null && root.isJsonObject())
				{
					// New format: { "itemId": quantity, ... }
					JsonObject obj = root.getAsJsonObject();
					for (Map.Entry<String, JsonElement> e : obj.entrySet())
					{
						try
						{
							int rawId = Integer.parseInt(e.getKey());
							int qty = (e.getValue() != null && e.getValue().isJsonPrimitive()) ? e.getValue().getAsInt() : 1;
							if (qty <= 0)
							{
								continue;
							}
							RaidUniqueRegistry.UniqueMeta meta = RaidUniqueRegistry.lookupById(rawId);
							int canonical = meta != null ? meta.itemId : rawId;
							obtainedCanonicalIds.add(canonical);
							obtainedQuantities.merge(canonical, qty, Math::max);
						}
						catch (Exception ignored)
						{
						}
					}
				}
				else if (root != null && root.isJsonArray())
				{
					// Legacy format: [itemId, ...]
					for (JsonElement el : root.getAsJsonArray())
					{
						try
						{
							if (el != null && el.isJsonPrimitive())
							{
								int id = el.getAsInt();
								RaidUniqueRegistry.UniqueMeta meta = RaidUniqueRegistry.lookupById(id);
								int canonical = meta != null ? meta.itemId : id;
								obtainedCanonicalIds.add(canonical);
								obtainedQuantities.putIfAbsent(canonical, 1);
							}
						}
						catch (Exception ignored)
						{
						}
					}
				}
			}
			catch (Exception ignored)
			{
			}
		}
	}

	public synchronized void save()
	{
		if (storageFile == null)
		{
			return;
		}
		try
		{
			File parent = storageFile.getParentFile();
			if (parent != null && !parent.exists())
			{
				parent.mkdirs();
			}
			List<Integer> sorted = new ArrayList<>(obtainedCanonicalIds);
			Collections.sort(sorted);
			JsonObject out = new JsonObject();
			for (Integer id : sorted)
			{
				out.addProperty(String.valueOf(id), Math.max(1, obtainedQuantities.getOrDefault(id, 1)));
			}
			try (FileWriter writer = new FileWriter(storageFile, StandardCharsets.UTF_8))
			{
				gson.toJson(out, writer);
			}
		}
		catch (Exception ignored)
		{
		}
	}

	public boolean isObtained(int anyItemId)
	{
		RaidUniqueRegistry.UniqueMeta meta = RaidUniqueRegistry.lookupById(anyItemId);
		int canonical = meta != null ? meta.itemId : anyItemId;
		return obtainedCanonicalIds.contains(canonical);
	}

	public int getQuantity(int anyItemId)
	{
		RaidUniqueRegistry.UniqueMeta meta = RaidUniqueRegistry.lookupById(anyItemId);
		int canonical = meta != null ? meta.itemId : anyItemId;
		if (!obtainedCanonicalIds.contains(canonical))
		{
			return 0;
		}
		return Math.max(1, obtainedQuantities.getOrDefault(canonical, 1));
	}

	public Set<Integer> getObtainedCanonicalIds()
	{
		return Collections.unmodifiableSet(new HashSet<>(obtainedCanonicalIds));
	}

	public boolean markObtainedById(int anyItemId)
	{
		return markObtainedByIdWithQuantity(anyItemId, 1);
	}

	/** Marks a live drop obtained AND increments quantity by 1 if already owned. */
	public synchronized boolean incrementObtainedById(int anyItemId)
	{
		RaidUniqueRegistry.UniqueMeta meta = RaidUniqueRegistry.lookupById(anyItemId);
		if (meta == null)
		{
			return false;
		}
		int prevQty = obtainedCanonicalIds.contains(meta.itemId) ? Math.max(1, obtainedQuantities.getOrDefault(meta.itemId, 1)) : 0;
		obtainedCanonicalIds.add(meta.itemId);
		obtainedQuantities.put(meta.itemId, prevQty + 1);
		save();
		notifyListeners();
		return true;
	}

	public synchronized boolean markObtainedByIdWithQuantity(int anyItemId, int qty)
	{
		RaidUniqueRegistry.UniqueMeta meta = RaidUniqueRegistry.lookupById(anyItemId);
		if (meta == null)
		{
			return false;
		}
		int clampedQty = Math.max(1, qty);
		boolean added = obtainedCanonicalIds.add(meta.itemId);
		int prevQty = obtainedQuantities.getOrDefault(meta.itemId, 0);
		boolean qtyRaised = clampedQty > prevQty;
		if (qtyRaised)
		{
			obtainedQuantities.put(meta.itemId, clampedQty);
		}
		if (added || qtyRaised)
		{
			save();
			notifyListeners();
		}
		return added || qtyRaised;
	}

	public boolean markObtainedByName(String itemName)
	{
		RaidUniqueRegistry.UniqueMeta meta = RaidUniqueRegistry.lookup(itemName);
		if (meta == null)
		{
			return false;
		}
		return markObtainedById(meta.itemId);
	}

	public synchronized void toggleManual(int anyItemId)
	{
		RaidUniqueRegistry.UniqueMeta meta = RaidUniqueRegistry.lookupById(anyItemId);
		if (meta == null)
		{
			return;
		}
		if (obtainedCanonicalIds.contains(meta.itemId))
		{
			obtainedCanonicalIds.remove(meta.itemId);
			obtainedQuantities.remove(meta.itemId);
		}
		else
		{
			obtainedCanonicalIds.add(meta.itemId);
		}
		save();
		notifyListeners();
	}

	/**
	 * Authoritative sync when player opens a Raid page inside OSRS Collection Log (Widget 621:37, script 2731).
	 */
	public synchronized void reconcileFromWidgetItems(Map<Integer, Boolean> itemObtainedMap)
	{
		if (itemObtainedMap == null || itemObtainedMap.isEmpty())
		{
			return;
		}
		boolean changed = false;
		for (Map.Entry<Integer, Boolean> e : itemObtainedMap.entrySet())
		{
			if (e.getKey() == null)
			{
				continue;
			}
			RaidUniqueRegistry.UniqueMeta meta = RaidUniqueRegistry.lookupById(e.getKey());
			if (meta == null)
			{
				continue;
			}
			if (Boolean.TRUE.equals(e.getValue()))
			{
				changed |= obtainedCanonicalIds.add(meta.itemId);
			}
			else
			{
				if (obtainedCanonicalIds.remove(meta.itemId))
				{
					obtainedQuantities.remove(meta.itemId);
					changed = true;
				}
			}
		}
		if (changed)
		{
			save();
			notifyListeners();
		}
	}

	/**
	 * Zero-click bootstrap from RuneLite's built-in Loot Tracker RSProfile JSON ("drops":[itemId, qty, ...]).
	 */
	public synchronized void bootstrapFromLootTrackerJson(String rawJson)
	{
		if (rawJson == null || rawJson.isEmpty())
		{
			return;
		}
		boolean changed = false;
		try
		{
			JsonElement root = gson.fromJson(rawJson, JsonElement.class);
			if (root != null && root.isJsonObject())
			{
				JsonObject obj = root.getAsJsonObject();
				JsonElement dropsEl = obj.get("drops");
				if (dropsEl != null && dropsEl.isJsonArray())
				{
					JsonArray arr = dropsEl.getAsJsonArray();
					for (int i = 0; i + 1 < arr.size(); i += 2)
					{
						try
						{
							JsonElement idEl = arr.get(i);
							JsonElement qtyEl = arr.get(i + 1);
							if (idEl == null || qtyEl == null || !idEl.isJsonPrimitive() || !qtyEl.isJsonPrimitive())
							{
								continue;
							}
							int itemId = idEl.getAsInt();
							int qty = qtyEl.getAsInt();
							if (qty > 0)
							{
								RaidUniqueRegistry.UniqueMeta meta = RaidUniqueRegistry.lookupById(itemId);
								if (meta != null)
								{
									changed |= obtainedCanonicalIds.add(meta.itemId);
									int prevQ = obtainedQuantities.getOrDefault(meta.itemId, 0);
									if (qty > prevQ)
									{
										obtainedQuantities.put(meta.itemId, qty);
										changed = true;
									}
								}
							}
						}
						catch (Exception ignored)
						{
						}
					}
				}
			}
		}
		catch (Exception ignored)
		{
		}
		if (changed)
		{
			save();
			notifyListeners();
		}
	}

	public synchronized void bootstrapFromTimelineStore(TimelineStore store)
	{
		if (store == null)
		{
			return;
		}
		boolean changed = false;
		Map<Integer, Integer> counted = new java.util.HashMap<>();
		for (RaidRecord rec : store.getAllRecords())
		{
			if (rec.isPurpleDropped() && rec.isMine() && rec.getItemId() > 0)
			{
				RaidUniqueRegistry.UniqueMeta meta = RaidUniqueRegistry.lookupById(rec.getItemId());
				if (meta != null)
				{
					changed |= obtainedCanonicalIds.add(meta.itemId);
					counted.put(meta.itemId, counted.getOrDefault(meta.itemId, 0) + 1);
				}
			}
		}
		for (Map.Entry<Integer, Integer> e : counted.entrySet())
		{
			int prev = obtainedQuantities.getOrDefault(e.getKey(), 0);
			if (e.getValue() > prev)
			{
				obtainedQuantities.put(e.getKey(), e.getValue());
				changed = true;
			}
		}
		if (changed)
		{
			save();
			notifyListeners();
		}
	}

	public int getObtainedCountForRaid(RaidType raid)
	{
		int c = 0;
		for (RaidUniqueRegistry.UniqueMeta m : RaidUniqueRegistry.getUniquesForRaid(raid))
		{
			if (obtainedCanonicalIds.contains(m.itemId))
			{
				c++;
			}
		}
		return c;
	}

	public int getTotalQuantityForRaid(RaidType raid)
	{
		int total = 0;
		for (RaidUniqueRegistry.UniqueMeta m : RaidUniqueRegistry.getUniquesForRaid(raid))
		{
			total += getQuantity(m.itemId);
		}
		return total;
	}

	public List<RaidUniqueRegistry.UniqueMeta> getMissingUniquesForRaid(RaidType raid)
	{
		List<RaidUniqueRegistry.UniqueMeta> out = new ArrayList<>();
		for (RaidUniqueRegistry.UniqueMeta m : RaidUniqueRegistry.getUniquesForRaid(raid))
		{
			if (!obtainedCanonicalIds.contains(m.itemId))
			{
				out.add(m);
			}
		}
		return out;
	}
}

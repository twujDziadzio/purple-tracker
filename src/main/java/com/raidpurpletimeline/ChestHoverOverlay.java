package com.raidpurpletimeline;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.List;
import java.util.Locale;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.Point;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayPriority;
import net.runelite.client.util.Text;

public class ChestHoverOverlay extends Overlay
{
	private static final int OVERLAY_W = 580;
	private static final int OVERLAY_H = 300;

	// Verified Raid Lobby & Vault Region IDs across CoX, ToB, ToA, and TFA
	private static final int REGION_COX_MOUNT_QUIDAMORTEM = 4919;
	private static final int REGION_TOB_VER_SINHAZA = 14642;
	private static final int REGION_TOB_TREASURE_ROOM = 12867;
	private static final int REGION_TOA_LOBBY_OUTER = 13354;
	private static final int REGION_TOA_LOBBY_INNER = 13454;
	private static final int REGION_TOA_VAULT = 14672;
	private static final int REGION_TFA_LOBBY = 16470;
	private static final int REGION_TFA_VAULT = 16474;

	private final Client client;
	private final RaidPurpleTimelineConfig config;
	private final TimelineStore store;
	private final TimelineChartRenderer renderer;
	private final RaidCollectorManager collector;

	@Inject
	public ChestHoverOverlay(
		RaidPurpleTimelinePlugin plugin,
		Client client,
		RaidPurpleTimelineConfig config,
		TimelineStore store,
		TimelineChartRenderer renderer,
		RaidCollectorManager collector)
	{
		super(plugin);
		this.client = client;
		this.config = config;
		this.store = store;
		this.renderer = renderer;
		this.collector = collector;

		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ALWAYS_ON_TOP);
		setPriority(OverlayPriority.HIGH);
		setMovable(true);
		setSnappable(true);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.enableChestHover() || client == null || client.isInInstancedRegion())
		{
			return null;
		}

		int regionId = getCurrentRegionId();
		RaidType hoveredRaidTarget = detectHoveredRaidEntranceOrChest(client.getMenuEntries(), regionId);
		if (hoveredRaidTarget == null)
		{
			return null;
		}

		RaidFilter filter = RaidFilter.fromRaidType(hoveredRaidTarget);

		List<RaidRecord> records = store.getFilteredRecords(filter);
		String playerName = (client.getLocalPlayer() != null && client.getLocalPlayer().getName() != null)
			? client.getLocalPlayer().getName()
			: "Player";

		// Fixed top-left preview sized cleanly so stats box & X-axis labels never collide
		int ox = 12;
		int oy = 24;

		renderer.render(
			graphics,
			ox,
			oy,
			OVERLAY_W,
			OVERLAY_H,
			records,
			filter,
			ViewMode.PERSONAL,
			playerName,
			null,
			1.0,
			1.0,
			0
		);

		// Compact hint bar pointing to the full interactive sidebar pop-out
		String hint = "Full view: Sidebar -> Raid Purple Timeline";
		graphics.setFont(OsrsFontHelper.getSmall());
		java.awt.FontMetrics fm = graphics.getFontMetrics();
		int hy = oy + OVERLAY_H;
		graphics.setColor(new java.awt.Color(0x28, 0x22, 0x1a, 248));
		graphics.fillRect(ox, hy, OVERLAY_W, 16);
		graphics.setColor(new java.awt.Color(0x63, 0x56, 0x43));
		graphics.drawRect(ox, hy, OVERLAY_W - 1, 15);
		int hx = ox + Math.max(6, (OVERLAY_W - fm.stringWidth(hint)) / 2);
		graphics.setColor(java.awt.Color.BLACK);
		graphics.drawString(hint, hx + 1, hy + 12);
		graphics.setColor(new java.awt.Color(0xfd, 0xe0, 0x47));
		graphics.drawString(hint, hx, hy + 11);

		return new Dimension(OVERLAY_W, OVERLAY_H + 16);
	}

	private int getCurrentRegionId()
	{
		try
		{
			if (client != null && client.getLocalPlayer() != null)
			{
				WorldPoint wp = WorldPoint.fromLocalInstance(client, client.getLocalPlayer().getLocalLocation());
				if (wp != null)
				{
					return wp.getRegionID();
				}
			}
		}
		catch (Exception ignored)
		{
		}
		return -1;
	}

	private RaidType inferRaidFromRegion(int regionId)
	{
		switch (regionId)
		{
			case REGION_COX_MOUNT_QUIDAMORTEM:
				return RaidType.COX;
			case REGION_TOB_VER_SINHAZA:
			case REGION_TOB_TREASURE_ROOM:
				return RaidType.TOB;
			case REGION_TOA_LOBBY_OUTER:
			case REGION_TOA_LOBBY_INNER:
			case REGION_TOA_VAULT:
				return RaidType.TOA;
			case REGION_TFA_LOBBY:
			case REGION_TFA_VAULT:
				return RaidType.TFA;
			default:
				return collector.getLastActiveRaid();
		}
	}

	public RaidType detectHoveredRaidChest(MenuEntry[] entries)
	{
		return detectHoveredRaidEntranceOrChest(entries, getCurrentRegionId());
	}

	/**
	 * Detects hovering strictly over a Raid Entrance (CoX, ToB, ToA, TFA).
	 * Does NOT trigger on reward chests, normal bankers, or generic world objects.
	 */
	public RaidType detectHoveredRaidEntranceOrChest(MenuEntry[] entries, int regionId)
	{
		if (entries == null || entries.length == 0)
		{
			return null;
		}
		for (int i = entries.length - 1; i >= 0; i--)
		{
			MenuEntry entry = entries[i];
			if (entry == null)
			{
				continue;
			}
			int id = entry.getIdentifier();
			MenuAction type = entry.getType();
			if (type == MenuAction.CANCEL || type == MenuAction.WALK)
			{
				continue;
			}
			boolean isObj = isGameObjectAction(type);
			if (!isObj)
			{
				// Topmost actionable entry is an NPC/player/item, so an entrance behind it is occluded
				return null;
			}

			String target = Text.removeTags(entry.getTarget() == null ? "" : entry.getTarget()).toLowerCase(Locale.ROOT).trim();
			String option = Text.removeTags(entry.getOption() == null ? "" : entry.getOption()).toLowerCase(Locale.ROOT).trim();

			// -----------------------------------------------------------------
			// A. Exact Raid Entrance Object IDs (GameObjects ONLY — never NPC indices or items!)
			// -----------------------------------------------------------------
			if (isObj)
			{
				if (id == 29777 && regionId == REGION_COX_MOUNT_QUIDAMORTEM)
				{
					return RaidType.COX;
				}
				if ((id == 32653 || id == 32594 || id == 47338) && regionId == REGION_TOB_VER_SINHAZA)
				{
					return RaidType.TOB;
				}
				if ((id == 44596 || id == 46089 || id == 46090 || id == 47337)
					&& (regionId == REGION_TOA_LOBBY_OUTER || regionId == REGION_TOA_LOBBY_INNER))
				{
					return RaidType.TOA;
				}
				if ((id == 62768 || id == 63298) && regionId == REGION_TFA_LOBBY)
				{
					return RaidType.TFA;
				}
			}

			if (!isObj || target.isEmpty())
			{
				return null;
			}

			// -----------------------------------------------------------------
			// B. Raid Entrance Menu Option + Target Matchers (strictly in lobby regions)
			// -----------------------------------------------------------------
			boolean entranceAction = option.contains("enter")
				|| option.equals("spectate")
				|| option.contains("quick-start")
				|| option.contains("reload-raid");
			if (entranceAction)
			{
				if (target.equals("chambers of xeric") && regionId == REGION_COX_MOUNT_QUIDAMORTEM)
				{
					return RaidType.COX;
				}
				if (target.equals("theatre of blood") && regionId == REGION_TOB_VER_SINHAZA)
				{
					return RaidType.TOB;
				}
				if ((target.equals("tombs of amascut") || target.equals("entry"))
					&& (regionId == REGION_TOA_LOBBY_OUTER || regionId == REGION_TOA_LOBBY_INNER))
				{
					return RaidType.TOA;
				}
				if ((target.equals("the fractured archive") || target.equals("archive door"))
					&& regionId == REGION_TFA_LOBBY)
				{
					return RaidType.TFA;
				}
			}
			if (target.equals("archive door") && option.equals("open") && regionId == REGION_TFA_LOBBY)
			{
				return RaidType.TFA;
			}
			// Topmost actionable GameObject was not a raid entrance -> occluded
			return null;
		}
		return null;
	}

	private static boolean isGameObjectAction(MenuAction type)
	{
		return type == MenuAction.GAME_OBJECT_FIRST_OPTION
			|| type == MenuAction.GAME_OBJECT_SECOND_OPTION
			|| type == MenuAction.GAME_OBJECT_THIRD_OPTION
			|| type == MenuAction.GAME_OBJECT_FOURTH_OPTION
			|| type == MenuAction.GAME_OBJECT_FIFTH_OPTION
			|| type == MenuAction.EXAMINE_OBJECT;
	}
}

package com.raidpurpletimeline;

import com.google.inject.Provides;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.widgets.Widget;
import net.runelite.client.RuneLite;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;

@Slf4j
@PluginDescriptor(
	name = "Raid Purple Timeline",
	description = "Cumulative KC vs date purple timeline on Raid Entrance & Chest hover (CoX, ToB, ToA, TFA) with exact % chance, Luck Percentile & Full Clog KC",
	tags = {"raid", "purple", "cox", "tob", "toa", "tfa", "timeline", "clog", "luck"}
)
public class RaidPurpleTimelinePlugin extends Plugin
{
	// Reward Chest Widget Group IDs (CoX=539, ToB=23, ToA=771, TFA=973)
	private static final int WIDGET_COX_REWARDS = 539;
	private static final int WIDGET_TOB_REWARDS = 23;
	private static final int WIDGET_TOA_REWARDS = 771;
	private static final int WIDGET_TFA_REWARDS = 973;

	// Collection Log Widget & Scripts (POH guard Varbit 12061, draw_list 2731, search transmit 4100)
	private static final int VARBIT_POH_ADVENTURE_LOG = 12061;
	private static final int SCRIPT_CLOG_DRAW_LIST = 2731;
	private static final int SCRIPT_CLOG_SEARCH_TRANSMIT = 4100;
	private static final int WIDGET_CLOG_GROUP = 621;
	private static final int WIDGET_CLOG_ITEMS_CONTAINER = 37;

	// Only ToB needs live state (OSRS does not output ToB points/% in chat or PluginMessage)
	private static final int VARBIT_TOB_STATUS = 6440;
	private static final int VARBIT_TOB_ORB_0 = 6442;
	private static final int VARBIT_TOB_ORB_4 = 6446;

	// Read once on ToA / TFA PluginMessage (zero per-tick polling!)
	private static final int VARBIT_TOA_RAID_LEVEL = 14380;
	private static final int VARBIT_TFA_MEMBER_1 = 16388;
	private static final int VARBIT_TFA_MEMBER_7 = 16394;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private RaidPurpleTimelineConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ItemManager itemManager;

	@Inject
	private okhttp3.OkHttpClient okHttpClient;

	@Inject
	private com.google.gson.Gson gson;

	private TimelineStore store;
	private CollectionLogStore clogStore;
	private ClanSyncClient clanSyncClient;
	private RaidCollectorManager collector;
	private TimelineChartRenderer chartRenderer;
	private ChestHoverOverlay chestHoverOverlay;
	private PurpleTimelineDashboardView dashboardView;
	private PurpleTimelinePanel sidebarPanel;
	private NavigationButton navButton;
	private boolean lootTrackerBootstrapped = false;
	private volatile String clanSyncedFor = "";

	@Override
	protected void startUp()
	{
		File dataDir = new File(RuneLite.RUNELITE_DIR, "plugin-data/raid-purple-timeline");
		File historyFile = new File(dataDir, "raid_records_v2.json");
		File clogFile = new File(dataDir, "clog_obtained_v2.json");

		// Clean post-install tracking (no screenshot scraping or hardcoded historical seed)
		store = new TimelineStore(historyFile, false, gson);
		clanSyncClient = new ClanSyncClient(okHttpClient, gson);
		store.setCommitListener(rec -> {
			String phrase = config.groupPhrase();
			ClanSyncClient sync = clanSyncClient;
			CollectionLogStore cs = clogStore;
			if (phrase != null && !phrase.trim().isEmpty() && sync != null && cs != null)
			{
				String rsn = (client != null && client.getLocalPlayer() != null && client.getLocalPlayer().getName() != null)
					? client.getLocalPlayer().getName()
					: "";
				sync.submitRaidEventAsync(ClanSyncClient.DEFAULT_ENDPOINT, phrase, rsn, rec)
					.thenRun(() -> {
						if (clanSyncClient != null && clogStore != null)
						{
							sync.submitClogAsync(ClanSyncClient.DEFAULT_ENDPOINT, phrase, rsn, cs, this::readGameKcFromKillcountConfig);
						}
					});
			}
		});
		clogStore = new CollectionLogStore(clogFile, gson);
		clogStore.bootstrapFromTimelineStore(store);

		collector = new RaidCollectorManager(store, clogStore);
		collector.setSpoilerProtection(true);

		IconSpriteLoader iconLoader = new IconSpriteLoader(itemManager, gson);
		chartRenderer = new TimelineChartRenderer(iconLoader, clogStore);
		// Dedicated renderer for the in-game hover overlay so it never overwrites the dashboard's hit targets / toggle bounds
		TimelineChartRenderer overlayRenderer = new TimelineChartRenderer(iconLoader, clogStore);
		overlayRenderer.setGameKcProvider(this::readGameKcFromKillcountConfig);

		chestHoverOverlay = new ChestHoverOverlay(this, client, config, store, overlayRenderer, collector);
		overlayManager.add(chestHoverOverlay);

		dashboardView = new PurpleTimelineDashboardView(store, clogStore, iconLoader, chartRenderer, "Player");
		dashboardView.setGroupConfigSupplier(() -> config.groupPhrase(), () -> ClanSyncClient.DEFAULT_ENDPOINT, clanSyncClient);
		dashboardView.setGameKcProvider(this::readGameKcFromKillcountConfig);
		chartRenderer.setGameKcProvider(this::readGameKcFromKillcountConfig);
		sidebarPanel = new PurpleTimelinePanel(store, iconLoader, dashboardView);

		navButton = NavigationButton.builder()
			.tooltip("Raid Purple Timeline")
			.icon(buildSidebarIcon())
			.priority(1)
			.panel(sidebarPanel)
			.popup(Collections.singletonMap("Open Graph Window", () -> dashboardView.openPopoutWindow(null)))
			.build();
		clientToolbar.addNavigation(navButton);

		tryBootstrapClogFromBuiltInLootTracker();

		log.info("Raid Purple Timeline v2 started ({} tracked raids, {} unlocked raid Clog uniques).",
			store.getAllRecords().size(), clogStore.getObtainedCanonicalIds().size());
	}

	@Override
	protected void shutDown()
	{
		if (store != null)
		{
			store.setCommitListener(null);
		}
		if (chestHoverOverlay != null)
		{
			overlayManager.remove(chestHoverOverlay);
		}
		if (navButton != null)
		{
			clientToolbar.removeNavigation(navButton);
		}
		if (dashboardView != null)
		{
			dashboardView.closePopoutWindow();
		}
		clanSyncedFor = "";
		lootTrackerBootstrapped = false;
		lootTrackerBootstrappedKeys.clear();
		dashboardView = null;
		sidebarPanel = null;
		chestHoverOverlay = null;
		navButton = null;
		clanSyncClient = null;
		collector = null;
		store = null;
		clogStore = null;
	}

	private final java.util.Set<String> lootTrackerBootstrappedKeys = java.util.concurrent.ConcurrentHashMap.newKeySet();

	private void tryBootstrapClogFromBuiltInLootTracker()
	{
		if (configManager == null || clogStore == null)
		{
			return;
		}
		String[] eventKeys = {
			"drops_EVENT_Chambers of Xeric",
			"drops_EVENT_Theatre of Blood",
			"drops_EVENT_Tombs of Amascut",
			"drops_EVENT_Fractured Archive",
			"drops_EVENT_The Fractured Archive"
		};
		for (String key : eventKeys)
		{
			if (lootTrackerBootstrappedKeys.contains(key))
			{
				continue;
			}
			try
			{
				String raw = configManager.getRSProfileConfiguration("loottracker", key);
				if (raw != null && !raw.isEmpty())
				{
					clogStore.bootstrapFromLootTrackerJson(raw);
					lootTrackerBootstrappedKeys.add(key);
				}
			}
			catch (Exception ignored)
			{
			}
		}
		if (lootTrackerBootstrappedKeys.size() >= eventKeys.length)
		{
			lootTrackerBootstrapped = true;
		}
	}

	private int readGameKcFromKillcountConfig(RaidType rt)
	{
		if (configManager == null || rt == null)
		{
			return 0;
		}
		String[] keys;
		switch (rt)
		{
			case COX:
				keys = new String[]{"chambers of xeric", "chambers of xeric challenge mode"};
				break;
			case TOB:
				keys = new String[]{"theatre of blood", "theatre of blood hard mode"};
				break;
			case TOA:
				keys = new String[]{"tombs of amascut", "tombs of amascut entry mode", "tombs of amascut expert mode"};
				break;
			case TFA:
				// Take max across alias keys so TFA KC is never double-counted
				int maxTfa = 0;
				for (String k : new String[]{"fractured archive", "the fractured archive"})
				{
					try
					{
						Integer val = configManager.getRSProfileConfiguration("killcount", k, Integer.class);
						if (val != null && val > maxTfa)
						{
							maxTfa = val;
						}
					}
					catch (Exception ignored)
					{
					}
				}
				return maxTfa;
			default:
				return 0;
		}
		int sum = 0;
		for (String k : keys)
		{
			try
			{
				Integer val = configManager.getRSProfileConfiguration("killcount", k, Integer.class);
				if (val != null && val > 0)
				{
					sum += val;
				}
			}
			catch (Exception ignored)
			{
			}
		}
		return sum;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGGED_IN)
		{
			tryBootstrapClogFromBuiltInLootTracker();
		}
		else if (event.getGameState() == GameState.LOGIN_SCREEN)
		{
			lootTrackerBootstrapped = false;
			lootTrackerBootstrappedKeys.clear();
			clanSyncedFor = "";
			if (collector != null)
			{
				collector.resetAllTransientState();
			}
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!"raidpurpletimeline".equals(event.getGroup()))
		{
			return;
		}
		if ("groupPhrase".equals(event.getKey()) && dashboardView != null)
		{
			clanSyncedFor = "";
			if (!syncClanData())
			{
				dashboardView.refreshGroupInfoAsync(true);
			}
		}
	}

	/**
	 * Pushes this player's Clog, all-time KC and local raids to the group (idempotent, safe to repeat).
	 * @return true if a sync was started
	 */
	private boolean syncClanData()
	{
		String phrase = config.groupPhrase();
		if (phrase == null || phrase.trim().isEmpty() || clanSyncClient == null || store == null
			|| client == null || client.getLocalPlayer() == null || client.getLocalPlayer().getName() == null)
		{
			return false;
		}
		String rsn = client.getLocalPlayer().getName();
		clanSyncedFor = phrase.trim() + "|" + rsn;
		lastClanSyncAttemptMs = System.currentTimeMillis();
		java.util.concurrent.CompletableFuture<Boolean> a = clanSyncClient.submitClogAsync(
			ClanSyncClient.DEFAULT_ENDPOINT, phrase, rsn, clogStore, this::readGameKcFromKillcountConfig);
		java.util.concurrent.CompletableFuture<Boolean> b = clanSyncClient.submitRaidBatchAsync(
			ClanSyncClient.DEFAULT_ENDPOINT, phrase, rsn, store.getAllRecords());
		java.util.concurrent.CompletableFuture.allOf(a, b)
			.thenRun(() -> {
				if (!a.getNow(false) || !b.getNow(false))
				{
					// Cooldown prevents 600ms retry storm during backend outage
					clanSyncedFor = "";
				}
				if (dashboardView != null)
				{
					dashboardView.refreshGroupInfoAsync(true);
				}
			});
		return true;
	}

	private volatile long lastClanSyncAttemptMs = 0L;

	/**
	 * Official cross-plugin EventBus IPC bridge for companion plugins ("tombs-of-amascut" & "the-fractured-archive").
	 */
	@Subscribe
	public void onPluginMessage(PluginMessage event)
	{
		if (collector == null)
		{
			return;
		}
		if (collector.isInActiveRaid() && collector.getLastActiveRaid() == RaidType.TOB)
		{
			return;
		}
		if ("tombs-of-amascut".equals(event.getNamespace()) && client != null)
		{
			collector.setToaRaidLevel(client.getVarbitValue(VARBIT_TOA_RAID_LEVEL));
		}
		else if ("the-fractured-archive".equals(event.getNamespace()) && "raidCompletedPoints".equals(event.getName()) && client != null)
		{
			int party = 1;
			for (int vb = VARBIT_TFA_MEMBER_1; vb <= VARBIT_TFA_MEMBER_7; vb++)
			{
				if (client.getVarbitValue(vb) > 0)
				{
					party++;
				}
			}
			collector.setAuthoritativePartySize(party);
		}
		collector.onCompanionPluginMessage(
			event.getNamespace(),
			event.getName(),
			event.getData(),
			System.currentTimeMillis()
		);
	}

	/**
	 * Passive Collection Log bulk search transmit hook (CS2 script 4100).
	 */
	@Subscribe
	public void onScriptPreFired(ScriptPreFired event)
	{
		if (event.getScriptId() != SCRIPT_CLOG_SEARCH_TRANSMIT || client == null || clogStore == null)
		{
			return;
		}
		if (client.getVarbitValue(VARBIT_POH_ADVENTURE_LOG) == 1)
		{
			return;
		}
		Object[] args = event.getScriptEvent() != null ? event.getScriptEvent().getArguments() : null;
		if (args != null && args.length >= 3 && args[1] instanceof Integer && args[2] instanceof Integer)
		{
			int itemId = (Integer) args[1];
			int qty = (Integer) args[2];
			if (qty > 0)
			{
				clogStore.markObtainedByIdWithQuantity(itemId, qty);
			}
		}
	}

	/**
	 * Authoritative Collection Log raid-page sync when viewing any Raid tab in Collection Log (CS2 script 2731, widget 621:37).
	 */
	@Subscribe
	public void onScriptPostFired(ScriptPostFired event)
	{
		if (event.getScriptId() != SCRIPT_CLOG_DRAW_LIST || client == null || clientThread == null || clogStore == null)
		{
			return;
		}
		clientThread.invokeLater(() -> {
			CollectionLogStore cs = clogStore;
			if (cs == null || client == null || client.getVarbitValue(VARBIT_POH_ADVENTURE_LOG) == 1)
			{
				return;
			}
			Widget container = client.getWidget(WIDGET_CLOG_GROUP, WIDGET_CLOG_ITEMS_CONTAINER);
			if (container == null)
			{
				return;
			}
			Widget[] children = container.getDynamicChildren();
			if (children == null || children.length == 0)
			{
				return;
			}
			Map<Integer, Boolean> states = new HashMap<>();
			for (Widget w : children)
			{
				if (w != null && w.getItemId() > 0)
				{
					// Opacity 0 = obtained in OSRS Collection Log; opacity 175 = unobtained
					states.put(w.getItemId(), w.getOpacity() == 0);
				}
			}
			cs.reconcileFromWidgetItems(states);
		});
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		if (client == null || collector == null)
		{
			return;
		}
		if (client.getLocalPlayer() != null && client.getLocalPlayer().getName() != null && dashboardView != null)
		{
			dashboardView.setPlayerName(client.getLocalPlayer().getName());
		}
		if (!lootTrackerBootstrapped)
		{
			tryBootstrapClogFromBuiltInLootTracker();
		}

		// Auto-sync to the group once per login (no need to retype the phrase)
		String curPhrase = config.groupPhrase();
		if (curPhrase != null && !curPhrase.trim().isEmpty() && client.getLocalPlayer() != null
			&& client.getLocalPlayer().getName() != null
			&& !(curPhrase.trim() + "|" + client.getLocalPlayer().getName()).equals(clanSyncedFor)
			&& (System.currentTimeMillis() - lastClanSyncAttemptMs) >= 60_000L)
		{
			syncClanData();
		}

		// Only Theatre of Blood needs per-tick tracking (2 = active inside raid, 3 = dead spectating inside raid)
		int tobStatus = client.getVarbitValue(VARBIT_TOB_STATUS);
		if (tobStatus == 2 || tobStatus == 3)
		{
			int orbs = 0;
			for (int vb = VARBIT_TOB_ORB_0; vb <= VARBIT_TOB_ORB_4; vb++)
			{
				if (client.getVarbitValue(vb) > 0)
				{
					orbs++;
				}
			}
			collector.updateLiveTobState(Math.max(1, orbs));
		}
		else
		{
			collector.onTobExit();
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		int groupId = event.getGroupId();
		if (groupId == WIDGET_COX_REWARDS
			|| groupId == WIDGET_TOB_REWARDS
			|| groupId == WIDGET_TOA_REWARDS
			|| groupId == WIDGET_TFA_REWARDS)
		{
			collector.onRewardChestOpened();
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		ChatMessageType type = event.getType();
		if (type != ChatMessageType.GAMEMESSAGE
			&& type != ChatMessageType.FRIENDSCHATNOTIFICATION
			&& type != ChatMessageType.CLAN_MESSAGE
			&& type != ChatMessageType.CLAN_GIM_MESSAGE
			&& type != ChatMessageType.SPAM)
		{
			return;
		}
		String localName = (client != null && client.getLocalPlayer() != null && client.getLocalPlayer().getName() != null)
			? client.getLocalPlayer().getName()
			: "Player";
		boolean isGameOrFc = (type == ChatMessageType.GAMEMESSAGE || type == ChatMessageType.FRIENDSCHATNOTIFICATION);
		if (isGameOrFc && client != null && client.isInInstancedRegion() && client.getPlayers() != null)
		{
			java.util.List<String> names = new java.util.ArrayList<>();
			for (net.runelite.api.Player p : client.getPlayers())
			{
				if (p != null && p.getName() != null)
				{
					String pn = p.getName().replace('\u00A0', ' ').trim();
					if (!pn.isEmpty() && !names.contains(pn) && names.size() < 8)
					{
						names.add(pn);
					}
				}
			}
			if (!names.isEmpty())
			{
				collector.setPartySnapshot(names);
			}
		}
		collector.onChatMessage(event.getMessage(), localName, System.currentTimeMillis(), isGameOrFc);
	}

	@Provides
	RaidPurpleTimelineConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(RaidPurpleTimelineConfig.class);
	}

	private static BufferedImage buildSidebarIcon()
	{
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setColor(new Color(0x28, 0x22, 0x35));
		g.fillRoundRect(0, 0, 16, 16, 4, 4);
		g.setColor(new Color(0xa8, 0x55, 0xf7));
		g.drawRoundRect(0, 0, 15, 15, 4, 4);
		g.setColor(new Color(0xc0, 0x84, 0xfc));
		g.drawLine(2, 13, 6, 11);
		g.drawLine(6, 11, 10, 7);
		g.drawLine(10, 7, 13, 4);
		g.setColor(new Color(0xfa, 0xcc, 0x15));
		g.fillRect(9, 3, 4, 4);
		g.dispose();
		return img;
	}
}

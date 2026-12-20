package com.raidpurpletimeline;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.ClientUI;

public class PurpleTimelineDashboardView extends JPanel
{
	private static final String DEFAULT_PERSONAL_FOOTER =
		"Scroll to zoom (icons appear when zoomed in). Drag left/right to pan.";
	private static final String DEFAULT_CLAN_FOOTER =
		"Clan View: Mine (above, purple) vs Clan members (below, yellow). Bottom strip shows clan total & who has the most.";
	private static final String DEFAULT_RANKINGS_FOOTER =
		"Clan Rankings: Left = Most Purples, Right = Luckiest (Poisson-Binomial Percentile). Switch raid tabs above to filter.";

	private final TimelineStore store;
	private final CollectionLogStore clogStore;
	private final IconSpriteLoader iconLoader;
	private final TimelineChartRenderer renderer;
	private volatile String playerName;

	private RaidFilter activeRaidFilter = RaidFilter.TFA;
	private ViewMode activeViewMode = ViewMode.PERSONAL;
	private TimelineChartRenderer.HitTarget hoveredTarget = null;
	private double zoomLevel = 1.0;
	private double scrollOffset01 = 1.0;
	private int knownGameKc = 0;
	private int dragStartX = -1;
	private double dragStartScroll = 0.0;

	private final Map<RaidFilter, JButton> raidButtons = new EnumMap<>(RaidFilter.class);
	private final Map<ViewMode, JButton> viewModeButtons = new EnumMap<>(ViewMode.class);
	private final JLabel statusFooter = new JLabel(DEFAULT_PERSONAL_FOOTER);
	private final JPanel chartCanvas;
	private final ClogStripCanvas clogStripCanvas;

	private volatile JFrame hostedFrame;
	private final java.util.concurrent.atomic.AtomicLong groupEpoch = new java.util.concurrent.atomic.AtomicLong(0L);
	private java.util.function.Supplier<String> groupPhraseSupplier;
	private java.util.function.Supplier<String> endpointUrlSupplier;
	private ClanSyncClient clanSyncClient;
	private volatile List<String> cachedGroupMembers = java.util.Collections.emptyList();
	private final java.util.concurrent.ConcurrentHashMap<RaidFilter, List<RaidRecord>> clanRecordsByFilter = new java.util.concurrent.ConcurrentHashMap<>();
	private final java.util.concurrent.ConcurrentHashMap<RaidFilter, Long> clanRecordsFetchedAt = new java.util.concurrent.ConcurrentHashMap<>();

	private List<RaidRecord> clanRecordsFor(RaidFilter f)
	{
		List<RaidRecord> l = clanRecordsByFilter.get(f);
		return l == null ? java.util.Collections.emptyList() : l;
	}
	private volatile List<ClanSyncClient.ClanClogEntry> cachedClanClog = java.util.Collections.emptyList();
	private volatile java.util.Map<String, java.util.Map<RaidType, Integer>> cachedClanKcByMember = java.util.Collections.emptyMap();
	private java.util.function.Function<RaidType, Integer> gameKcProvider;

	public void setGameKcProvider(java.util.function.Function<RaidType, Integer> provider)
	{
		this.gameKcProvider = provider;
	}

	private int getEffectiveAllTimeKc(RaidType rt, List<RaidRecord> raidRecs)
	{
		int kc = 0;
		if (gameKcProvider != null && rt != null)
		{
			Integer provided = gameKcProvider.apply(rt);
			if (provided != null && provided > 0)
			{
				kc = provided;
			}
		}
		if (raidRecs != null)
		{
			for (RaidRecord rr : raidRecs)
			{
				if (rr.getGameKc() > kc)
				{
					kc = rr.getGameKc();
				}
			}
			kc = Math.max(kc, raidRecs.size());
		}
		return kc;
	}

	public void setGroupConfigSupplier(
		java.util.function.Supplier<String> groupPhraseSupplier,
		java.util.function.Supplier<String> endpointUrlSupplier,
		ClanSyncClient clanSyncClient)
	{
		this.groupPhraseSupplier = groupPhraseSupplier;
		this.endpointUrlSupplier = endpointUrlSupplier;
		this.clanSyncClient = clanSyncClient;
		refreshGroupInfoAsync();
	}

	private boolean isClanLocked()
	{
		if (groupPhraseSupplier == null)
		{
			return false; // headless showcase mode
		}
		String p = groupPhraseSupplier.get();
		return p == null || p.trim().isEmpty();
	}

	private volatile long lastGroupFetchMs = 0L;
	private volatile String lastFetchedKey = "";

	public void refreshGroupInfoAsync()
	{
		refreshGroupInfoAsync(false);
	}

	public void refreshGroupInfoAsync(boolean force)
	{
		if (clanSyncClient == null || groupPhraseSupplier == null)
		{
			return;
		}
		String phrase = groupPhraseSupplier.get();
		String ep = endpointUrlSupplier != null ? endpointUrlSupplier.get() : ClanSyncClient.DEFAULT_ENDPOINT;
		if (phrase == null || phrase.trim().isEmpty())
		{
			cachedGroupMembers = java.util.Collections.emptyList();
			clanRecordsByFilter.clear();
			clanRecordsFetchedAt.clear();
			cachedClanClog = java.util.Collections.emptyList();
			cachedClanKcByMember = java.util.Collections.emptyMap();
			renderer.setClanKcTotals(java.util.Collections.emptyMap());
			renderer.setClanClogData(java.util.Collections.emptyList(), java.util.Collections.emptyMap());
			lastFetchedKey = "";
			lastGroupFetchMs = 0L;
			groupEpoch.incrementAndGet();
			SwingUtilities.invokeLater(() -> {
				chartCanvas.repaint();
				clogStripCanvas.repaint();
			});
			return;
		}
		String groupKey = ep + "|" + phrase.trim();
		long now = System.currentTimeMillis();
		if (!groupKey.equals(lastFetchedKey))
		{
			groupEpoch.incrementAndGet();
			cachedGroupMembers = java.util.Collections.emptyList();
			clanRecordsByFilter.clear();
			clanRecordsFetchedAt.clear();
			cachedClanClog = java.util.Collections.emptyList();
			cachedClanKcByMember = java.util.Collections.emptyMap();
			renderer.setClanKcTotals(java.util.Collections.emptyMap());
			renderer.setClanClogData(java.util.Collections.emptyList(), java.util.Collections.emptyMap());
		}
		if (force)
		{
			groupEpoch.incrementAndGet();
			clanRecordsFetchedAt.clear();
		}

		// Group members + Clog + clan KC totals: shared across tabs, 60s client-side cache
		if (force || !groupKey.equals(lastFetchedKey) || (now - lastGroupFetchMs) >= 60_000L)
		{
			final long reqEpoch = groupEpoch.get();
			lastFetchedKey = groupKey;
			lastGroupFetchMs = now;
			clanSyncClient.fetchGroupMembersAsync(ep, phrase).thenAccept(info -> {
				if (reqEpoch != groupEpoch.get() || !groupKey.equals(lastFetchedKey) || info == null)
				{
					return;
				}
				if (info.members.isEmpty() && !cachedGroupMembers.isEmpty())
				{
					// Keep previous valid cached group members on transient empty/error response
					return;
				}
				cachedGroupMembers = info.members;
				SwingUtilities.invokeLater(() -> {
					if (reqEpoch != groupEpoch.get() || !groupKey.equals(lastFetchedKey))
					{
						return;
					}
					String memStr = info.members.isEmpty()
						? "Group connected (no raids logged yet)"
						: "Group members (" + info.members.size() + "): " + String.join(", ", info.members);
					if (activeViewMode == ViewMode.CLAN || activeViewMode == ViewMode.RANKINGS)
					{
						statusFooter.setText(memStr);
					}
					chartCanvas.repaint();
				});
			});
			clanSyncClient.fetchClanClogAsync(ep, phrase).thenAccept(snapshot -> {
				if (reqEpoch != groupEpoch.get() || !groupKey.equals(lastFetchedKey) || snapshot == null)
				{
					return;
				}
				if (snapshot.items.isEmpty() && snapshot.kcByMember.isEmpty() && (!cachedClanClog.isEmpty() || !cachedClanKcByMember.isEmpty()))
				{
					return;
				}
				cachedClanClog = snapshot.items;
				cachedClanKcByMember = snapshot.kcByMember;
				renderer.setClanKcTotals(snapshot.kcTotals);
				renderer.setClanClogData(snapshot.items, snapshot.kcByMember);
				SwingUtilities.invokeLater(() -> {
					if (reqEpoch != groupEpoch.get() || !groupKey.equals(lastFetchedKey))
					{
						return;
					}
					clogStripCanvas.repaint();
					chartCanvas.repaint();
				});
			});
		}

		// Raids are cached PER raid tab, so every tab shows its own data
		final RaidFilter filterAtRequest = activeRaidFilter;
		final long raidsEpoch = groupEpoch.get();
		Long fetchedAt = clanRecordsFetchedAt.get(filterAtRequest);
		if (fetchedAt == null || (now - fetchedAt) >= 60_000L)
		{
			clanRecordsFetchedAt.put(filterAtRequest, now);
			clanSyncClient.fetchClanRaidsAsync(ep, phrase, filterAtRequest, playerName).thenAccept(recs -> {
				if (raidsEpoch != groupEpoch.get() || !groupKey.equals(lastFetchedKey) || recs == null)
				{
					return;
				}
				List<RaidRecord> prev = clanRecordsByFilter.get(filterAtRequest);
				if (recs.isEmpty() && prev != null && !prev.isEmpty())
				{
					return;
				}
				clanRecordsByFilter.put(filterAtRequest, recs);
				SwingUtilities.invokeLater(() -> {
					if (raidsEpoch != groupEpoch.get() || !groupKey.equals(lastFetchedKey))
					{
						return;
					}
					chartCanvas.repaint();
					clogStripCanvas.repaint();
				});
			});
		}
	}

	private void renderEmptyClanOverlay(Graphics2D gRaw, int width, int height)
	{
		Graphics2D g = (Graphics2D) gRaw.create();
		g.setColor(new Color(0x28, 0x22, 0x1a));
		g.fillRect(0, 0, width, height);
		g.setColor(new Color(0x6e, 0x5f, 0x49));
		g.drawRect(0, 0, width - 1, height - 1);

		g.setFont(OsrsFontHelper.getBold());
		g.setColor(new Color(0xff, 0x98, 0x1f));
		String title = "No clan raids logged yet for this group";
		FontMetrics fm = g.getFontMetrics();
		g.drawString(title, (width - fm.stringWidth(title)) / 2, height / 2 - 8);

		g.setFont(OsrsFontHelper.getSmall());
		g.setColor(new Color(0xc8, 0xc0, 0xb4));
		String sub = "Complete a raid (or re-enter your Group Join Phrase to backfill existing raids).";
		FontMetrics sfm = g.getFontMetrics();
		g.drawString(sub, (width - sfm.stringWidth(sub)) / 2, height / 2 + 16);
		g.dispose();
	}

	private void renderClanLockedOverlay(Graphics2D gRaw, int width, int height)
	{
		Graphics2D g = (Graphics2D) gRaw.create();
		g.setColor(new Color(0x28, 0x22, 0x1a));
		g.fillRect(0, 0, width, height);
		g.setColor(new Color(0x6e, 0x5f, 0x49));
		g.drawRect(0, 0, width - 1, height - 1);

		int cw = Math.min(460, width - 40);
		int ch = 132;
		int cx = (width - cw) / 2;
		int cy = (height - ch) / 2;
		g.setColor(new Color(0x1f, 0x1a, 0x14));
		g.fillRect(cx, cy, cw, ch);
		g.setColor(new Color(0xff, 0x98, 0x1f));
		g.drawRect(cx, cy, cw, ch);

		g.setFont(OsrsFontHelper.getBold());
		String title = "Clan View & Rankings Locked";
		FontMetrics fm = g.getFontMetrics();
		g.drawString(title, cx + (cw - fm.stringWidth(title)) / 2, cy + 34);

		g.setFont(OsrsFontHelper.getSmall());
		g.setColor(new Color(0xe2, 0xd9, 0xc8));
		String l1 = "Open Plugin Settings -> Group Join Phrase and enter your group code.";
		String l2 = "Players using the same phrase will automatically share raids & rankings.";
		String l3 = "Tip: Anyone using that phrase is shown in the footer so you can verify!";
		FontMetrics sfm = g.getFontMetrics();
		g.drawString(l1, cx + (cw - sfm.stringWidth(l1)) / 2, cy + 64);
		g.drawString(l2, cx + (cw - sfm.stringWidth(l2)) / 2, cy + 84);
		g.setColor(new Color(0xfd, 0xe0, 0x47));
		g.drawString(l3, cx + (cw - sfm.stringWidth(l3)) / 2, cy + 108);
		g.dispose();
	}

	public PurpleTimelineDashboardView(
		TimelineStore store,
		CollectionLogStore clogStore,
		IconSpriteLoader iconLoader,
		TimelineChartRenderer renderer,
		String playerName)
	{
		this.store = store;
		this.clogStore = clogStore;
		this.iconLoader = iconLoader;
		this.renderer = renderer;
		this.playerName = (playerName == null || playerName.isEmpty()) ? "Player" : playerName;

		setLayout(new BorderLayout(0, 6));
		setBackground(new Color(0x2c, 0x26, 0x1d));
		setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

		// Top Bar: Raid Tabs (Left) & Personal / Clan View Toggle (Right)
		JPanel topBar = new JPanel(new BorderLayout(6, 4));
		topBar.setOpaque(false);

		JPanel leftTabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
		leftTabs.setOpaque(false);
		for (RaidFilter rf : new RaidFilter[]{RaidFilter.ALL, RaidFilter.COX, RaidFilter.TOA, RaidFilter.TOB, RaidFilter.TFA})
		{
			JButton btn = createStyledButton(formatTabTitle(rf));
			btn.addActionListener(e -> setActiveRaidFilter(rf));
			raidButtons.put(rf, btn);
			leftTabs.add(btn);
		}

		JPanel rightToggle = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
		rightToggle.setOpaque(false);
		for (ViewMode vm : ViewMode.values())
		{
			JButton btn = createStyledButton(vm.getLabel());
			btn.addActionListener(e -> setViewMode(vm));
			viewModeButtons.put(vm, btn);
			rightToggle.add(btn);
		}

		topBar.add(leftTabs, BorderLayout.WEST);
		topBar.add(rightToggle, BorderLayout.EAST);
		add(topBar, BorderLayout.NORTH);

		// Center Interactive Chart Canvas
		chartCanvas = new JPanel()
		{
			@Override
			protected void paintComponent(Graphics g)
			{
				super.paintComponent(g);
				List<RaidRecord> recs = (activeViewMode != ViewMode.PERSONAL && groupPhraseSupplier != null)
					? clanRecordsFor(activeRaidFilter)
					: store.getFilteredRecords(activeRaidFilter);
				if (activeViewMode != ViewMode.PERSONAL && isClanLocked())
				{
					renderer.clearHitTargets();
					renderClanLockedOverlay((Graphics2D) g, getWidth(), getHeight());
					return;
				}
				if (activeViewMode == ViewMode.CLAN && recs.isEmpty())
				{
					renderer.clearHitTargets();
					renderEmptyClanOverlay((Graphics2D) g, getWidth(), getHeight());
					return;
				}
				if (activeViewMode == ViewMode.RANKINGS)
				{
					renderer.clearHitTargets();
					renderClanRankingsPanel((Graphics2D) g, getWidth(), getHeight(), recs);
					return;
				}
				renderer.render(
					(Graphics2D) g,
					0,
					0,
					getWidth(),
					getHeight(),
					recs,
					activeRaidFilter,
					activeViewMode,
					PurpleTimelineDashboardView.this.playerName,
					hoveredTarget,
					zoomLevel,
					scrollOffset01,
					knownGameKc
				);
			}
		};
		chartCanvas.setOpaque(false);
		chartCanvas.setPreferredSize(new Dimension(820, 388));
		chartCanvas.setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));

		chartCanvas.addMouseWheelListener(e -> {
			if (activeViewMode == ViewMode.RANKINGS || (activeViewMode == ViewMode.CLAN && isClanLocked()))
			{
				return;
			}
			int rot = e.getWheelRotation();
			if (rot == 0)
			{
				return;
			}
			double factor = rot < 0 ? 1.35 : (1.0 / 1.35);
			double oldZoom = zoomLevel;
			double newZoom = Math.max(1.0, Math.min(16.0, oldZoom * factor));
			double plotL = TimelineChartRenderer.DATA_X0;
			double plotW = Math.max(40.0, chartCanvas.getWidth() - (TimelineChartRenderer.PLOT_PAD_L + TimelineChartRenderer.PLOT_PAD_R + TimelineChartRenderer.PLOT_INSET_X * 2));
			double frac = Math.max(0.0, Math.min(1.0, (e.getX() - plotL) / plotW));
			double oldVis = 1.0 / oldZoom;
			double oldStart = (1.0 - oldVis) * scrollOffset01;
			double anchor = oldStart + frac * oldVis;
			double newVis = 1.0 / newZoom;
			double newScroll = (newVis >= 0.999999)
				? 0.0
				: Math.max(0.0, Math.min(1.0, (anchor - frac * newVis) / (1.0 - newVis)));
			zoomLevel = newZoom;
			scrollOffset01 = newScroll;
			if (dragStartX >= 0)
			{
				dragStartX = e.getX();
				dragStartScroll = newScroll;
			}
			hoveredTarget = null;
			statusFooter.setText(activeViewMode == ViewMode.RANKINGS ? DEFAULT_RANKINGS_FOOTER : (activeViewMode == ViewMode.CLAN ? DEFAULT_CLAN_FOOTER : DEFAULT_PERSONAL_FOOTER));
			chartCanvas.repaint();
		});
		chartCanvas.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				if (activeViewMode != ViewMode.RANKINGS && renderer.handleClick(e.getX(), e.getY()))
				{
					chartCanvas.repaint();
				}
			}

			@Override
			public void mousePressed(MouseEvent e)
			{
				dragStartX = e.getX();
				dragStartScroll = scrollOffset01;
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				dragStartX = -1;
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				hoveredTarget = null;
				statusFooter.setText(activeViewMode == ViewMode.RANKINGS ? DEFAULT_RANKINGS_FOOTER : (activeViewMode == ViewMode.CLAN ? DEFAULT_CLAN_FOOTER : DEFAULT_PERSONAL_FOOTER));
				chartCanvas.repaint();
			}
		});
		chartCanvas.addMouseMotionListener(new MouseMotionAdapter()
		{
			@Override
			public void mouseDragged(MouseEvent e)
			{
				if (activeViewMode == ViewMode.RANKINGS || (activeViewMode == ViewMode.CLAN && isClanLocked()))
				{
					return;
				}
				if (dragStartX >= 0 && zoomLevel > 1.01)
				{
					int dx = e.getX() - dragStartX;
					double plotW = Math.max(40.0, chartCanvas.getWidth() - (TimelineChartRenderer.PLOT_PAD_L + TimelineChartRenderer.PLOT_PAD_R + TimelineChartRenderer.PLOT_INSET_X * 2));
					double delta = -dx / (plotW * Math.max(0.25, zoomLevel - 1.0));
					hoveredTarget = null;
					statusFooter.setText(activeViewMode == ViewMode.RANKINGS ? DEFAULT_RANKINGS_FOOTER : (activeViewMode == ViewMode.CLAN ? DEFAULT_CLAN_FOOTER : DEFAULT_PERSONAL_FOOTER));
					setScrollOffset01(dragStartScroll + delta);
				}
			}

			@Override
			public void mouseMoved(MouseEvent e)
			{
				handleCanvasHover(e.getX(), e.getY());
			}
		});

		add(chartCanvas, BorderLayout.CENTER);

		// Bottom Panel: Interactive Collection Log Strip (hidden in Clan View) + Footer
		JPanel southPanel = new JPanel(new BorderLayout(0, 4));
		southPanel.setOpaque(false);

		clogStripCanvas = new ClogStripCanvas();
		southPanel.add(clogStripCanvas, BorderLayout.NORTH);

		statusFooter.setForeground(new Color(0xc4, 0xba, 0xa8));
		statusFooter.setFont(OsrsFontHelper.getSmall());
		southPanel.add(statusFooter, BorderLayout.SOUTH);

		add(southPanel, BorderLayout.SOUTH);

		syncButtonStyles();
		Runnable refreshCb = () -> {
			if (GraphicsEnvironment.isHeadless() || SwingUtilities.isEventDispatchThread())
			{
				refreshCountsAndRepaint();
			}
			else
			{
				SwingUtilities.invokeLater(this::refreshCountsAndRepaint);
			}
		};
		store.addChangeListener(refreshCb);
		if (clogStore != null)
		{
			clogStore.addChangeListener(refreshCb);
		}
	}

	public void setPlayerName(String playerName)
	{
		if (playerName != null && !playerName.isEmpty() && !playerName.equals(this.playerName))
		{
			this.playerName = playerName;
			final JFrame frame = hostedFrame;
			if (frame != null)
			{
				final String title = "Raid Purple Timeline - " + playerName;
				if (SwingUtilities.isEventDispatchThread())
				{
					frame.setTitle(title);
				}
				else
				{
					SwingUtilities.invokeLater(() -> frame.setTitle(title));
				}
			}
			chartCanvas.repaint();
		}
	}

	public void setZoomLevel(double z)
	{
		double safe = Double.isFinite(z) ? z : 1.0;
		this.zoomLevel = Math.max(1.0, Math.min(16.0, safe));
		if (this.zoomLevel <= 1.0001)
		{
			this.scrollOffset01 = 0.0;
		}
		chartCanvas.repaint();
	}

	public void setScrollOffset01(double s)
	{
		double safe = Double.isFinite(s) ? s : 0.0;
		this.scrollOffset01 = Math.max(0.0, Math.min(1.0, safe));
		chartCanvas.repaint();
	}

	public void setKnownGameKc(int kc)
	{
		this.knownGameKc = Math.max(0, kc);
		chartCanvas.repaint();
	}

	public void setForceShowHelpPopup(boolean show)
	{
		chartCanvas.repaint();
	}

	private String formatTabTitle(RaidFilter rf)
	{
		List<RaidRecord> recs = store.getFilteredRecords(rf);
		int count = recs.size();
		if (gameKcProvider != null)
		{
			RaidType single = rf.getMatchingType();
			int gk = 0;
			if (single != null)
			{
				Integer v = gameKcProvider.apply(single);
				gk = v == null ? 0 : v;
			}
			else
			{
				for (RaidType rt : RaidType.values())
				{
					Integer v = gameKcProvider.apply(rt);
					gk += v == null ? 0 : v;
				}
			}
			count = Math.max(count, gk);
		}
		return count > 0 ? (rf.getShortLabel() + " (" + count + ")") : rf.getShortLabel();
	}

	private static JButton createStyledButton(String text)
	{
		JButton b = new JButton(text);
		b.setFocusPainted(false);
		b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		b.setFont(OsrsFontHelper.getSmall());
		b.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(new Color(0x4d, 0x43, 0x35), 1),
			BorderFactory.createEmptyBorder(4, 9, 4, 9)
		));
		return b;
	}

	public void setActiveRaidFilter(RaidFilter rf)
	{
		this.activeRaidFilter = rf == null ? RaidFilter.ALL : rf;
		this.hoveredTarget = null;
		renderer.clearHitTargets();
		statusFooter.setText(activeViewMode == ViewMode.RANKINGS ? DEFAULT_RANKINGS_FOOTER : (activeViewMode == ViewMode.CLAN ? DEFAULT_CLAN_FOOTER : DEFAULT_PERSONAL_FOOTER));
		syncButtonStyles();
		clogStripCanvas.revalidate();
		clogStripCanvas.repaint();
		chartCanvas.repaint();
		if (activeViewMode != ViewMode.PERSONAL)
		{
			refreshGroupInfoAsync(false);
		}
	}

	public RaidFilter getActiveRaidFilter()
	{
		return activeRaidFilter;
	}

	public void setViewMode(ViewMode mode)
	{
		this.activeViewMode = mode == null ? ViewMode.PERSONAL : mode;
		this.hoveredTarget = null;
		renderer.clearHitTargets();
		clogStripCanvas.setVisible(this.activeViewMode != ViewMode.RANKINGS);
		if (this.activeViewMode == ViewMode.CLAN)
		{
			statusFooter.setText(DEFAULT_CLAN_FOOTER);
		}
		else if (this.activeViewMode == ViewMode.RANKINGS)
		{
			statusFooter.setText(DEFAULT_RANKINGS_FOOTER);
		}
		else
		{
			statusFooter.setText(DEFAULT_PERSONAL_FOOTER);
		}
		syncButtonStyles();
		revalidate();
		repaint();
		if (this.activeViewMode != ViewMode.PERSONAL)
		{
			refreshGroupInfoAsync(false);
		}
	}

	public ViewMode getViewMode()
	{
		return activeViewMode;
	}

	public void handleCanvasHover(int mx, int my)
	{
		if (activeViewMode == ViewMode.RANKINGS)
		{
			if (hoveredTarget != null)
			{
				hoveredTarget = null;
				statusFooter.setText(DEFAULT_RANKINGS_FOOTER);
			}
			return;
		}
		if (activeViewMode == ViewMode.CLAN && isClanLocked())
		{
			if (hoveredTarget != null)
			{
				hoveredTarget = null;
				statusFooter.setText(DEFAULT_CLAN_FOOTER);
				chartCanvas.repaint();
			}
			return;
		}
		TimelineChartRenderer.HitTarget hit = renderer.findTargetAt(mx, my);
		if (hit != hoveredTarget)
		{
			hoveredTarget = hit;
			statusFooter.setText(hit != null ? hit.tooltipText : (activeViewMode == ViewMode.CLAN ? DEFAULT_CLAN_FOOTER : DEFAULT_PERSONAL_FOOTER));
			chartCanvas.repaint();
		}
	}

	public synchronized void refreshCountsAndRepaint()
	{
		for (Map.Entry<RaidFilter, JButton> e : raidButtons.entrySet())
		{
			e.getValue().setText(formatTabTitle(e.getKey()));
		}
		syncButtonStyles();
		clogStripCanvas.repaint();
		revalidate();
		repaint();
	}

	private void syncButtonStyles()
	{
		for (Map.Entry<RaidFilter, JButton> e : raidButtons.entrySet())
		{
			boolean active = e.getKey() == activeRaidFilter;
			e.getValue().setBackground(active ? new Color(0xff, 0x98, 0x1f) : new Color(0x26, 0x23, 0x1e));
			e.getValue().setForeground(active ? new Color(0x14, 0x12, 0x0f) : new Color(0xd6, 0xcf, 0xc2));
		}
		for (Map.Entry<ViewMode, JButton> e : viewModeButtons.entrySet())
		{
			boolean active = e.getKey() == activeViewMode;
			e.getValue().setBackground(active ? new Color(0xff, 0x98, 0x1f) : new Color(0x26, 0x23, 0x1e));
			e.getValue().setForeground(active ? new Color(0x14, 0x12, 0x0f) : new Color(0xd6, 0xcf, 0xc2));
		}
	}

	public void openPopoutWindow()
	{
		openPopoutWindow(null);
	}

	public void openPopoutWindow(Window owner)
	{
		if (GraphicsEnvironment.isHeadless())
		{
			return;
		}
		if (!SwingUtilities.isEventDispatchThread())
		{
			SwingUtilities.invokeLater(() -> openPopoutWindow(owner));
			return;
		}

		if (hostedFrame == null)
		{
			hostedFrame = new JFrame("Raid Purple Timeline - " + playerName);
			hostedFrame.setDefaultCloseOperation(JFrame.HIDE_ON_CLOSE);
			try
			{
				if (ClientUI.ICON_128 != null && ClientUI.ICON_16 != null)
				{
					hostedFrame.setIconImages(Arrays.asList(ClientUI.ICON_128, ClientUI.ICON_16));
				}
			}
			catch (Throwable ignored)
			{
			}
			hostedFrame.setContentPane(this);
			SwingUtilities.updateComponentTreeUI(hostedFrame);
			hostedFrame.pack();
			hostedFrame.setMinimumSize(new Dimension(780, 500));
			hostedFrame.setLocationRelativeTo(owner);
		}

		if ((hostedFrame.getExtendedState() & Frame.ICONIFIED) != 0)
		{
			hostedFrame.setExtendedState(Frame.NORMAL);
		}
		if (owner != null && owner.isAlwaysOnTop())
		{
			hostedFrame.setAlwaysOnTop(true);
		}
		refreshCountsAndRepaint();
		hostedFrame.setVisible(true);
		hostedFrame.toFront();
		hostedFrame.requestFocus();
	}

	public void closePopoutWindow()
	{
		if (hostedFrame != null)
		{
			JFrame f = hostedFrame;
			hostedFrame = null;
			if (SwingUtilities.isEventDispatchThread())
			{
				f.dispose();
			}
			else
			{
				SwingUtilities.invokeLater(f::dispose);
			}
		}
	}

	private void renderClanRankingsPanel(Graphics2D gRaw, int width, int height, List<RaidRecord> recs)
	{
		Graphics2D g = (Graphics2D) gRaw.create();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(
			RenderingHints.KEY_TEXT_ANTIALIASING,
			OsrsFontHelper.isNativeOsrsFont()
				? RenderingHints.VALUE_TEXT_ANTIALIAS_OFF
				: RenderingHints.VALUE_TEXT_ANTIALIAS_ON
		);

		// Classic OSRS Stone-Brown Outer Frame
		g.setColor(new Color(0x3a, 0x32, 0x26, 252));
		g.fillRect(0, 0, width, height);
		g.setColor(new Color(0x6e, 0x5f, 0x49));
		g.drawLine(0, 0, width - 1, 0);
		g.drawLine(0, 0, 0, height - 1);
		g.setColor(new Color(0x18, 0x14, 0x0f));
		g.drawLine(0, height - 1, width - 1, height - 1);
		g.drawLine(width - 1, 0, width - 1, height - 1);

		g.setColor(new Color(0x1f, 0x1a, 0x14));
		g.fillRect(4, 4, width - 8, height - 8);
		g.setColor(new Color(0x4d, 0x43, 0x33));
		g.drawRect(3, 3, width - 7, height - 7);

		// Header Strip
		g.setColor(new Color(0x33, 0x2c, 0x21));
		g.fillRect(4, 4, width - 8, 28);
		g.setColor(new Color(0x52, 0x47, 0x37));
		g.drawLine(4, 4, width - 5, 4);
		g.setColor(new Color(0x16, 0x12, 0x0d));
		g.drawLine(4, 32, width - 5, 32);

		Font fHeader = OsrsFontHelper.getBold();
		Font fReg = OsrsFontHelper.getRegular();
		Font fSmall = OsrsFontHelper.getSmall();

		g.setFont(fHeader);
		g.setColor(Color.BLACK);
		g.drawString("Clan Rankings - " + activeRaidFilter.getShortLabel(), 13, 23);
		g.setColor(new Color(0xff, 0x98, 0x1f));
		g.drawString("Clan Rankings - " + activeRaidFilter.getShortLabel(), 12, 22);

		Object[][] rows;
		if (groupPhraseSupplier == null)
		{
			// Headless showcase preview rows
			rows = new Object[][]{
				{"twujDziadzio", 9, 405, 10.3, 36},
				{"Kamyk", 14, 362, 9.8, 91},
				{"Monomer", 11, 418, 11.1, 52},
				{"Bohuze", 8, 255, 6.4, 78},
				{"Prox", 7, 310, 8.2, 34},
				{"Roman", 6, 290, 7.6, 29},
				{"Elbflo", 5, 198, 5.1, 51},
				{"Coolee", 4, 240, 6.3, 18}
			};
		}
		else
		{
			// Real live aggregation: all-time Clog purples & KC + tracked personal purple rates
			java.util.LinkedHashMap<String, String> displayNames = new java.util.LinkedHashMap<>();
			java.util.LinkedHashMap<String, Integer> liveKcByPlayer = new java.util.LinkedHashMap<>();
			java.util.LinkedHashMap<String, Integer> livePurplesByPlayer = new java.util.LinkedHashMap<>();
			java.util.LinkedHashMap<String, java.util.List<Double>> probsByPlayer = new java.util.LinkedHashMap<>();
			double globalSumP = 0.0;
			int globalCntP = 0;

			for (RaidRecord r : recs)
			{
				if (r == null)
				{
					continue;
				}
				String submitter = r.isMine() ? playerName : (r.getRecipient() != null && !r.getRecipient().isEmpty() ? r.getRecipient() : "Member");
				String sKey = submitter.replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT);
				displayNames.putIfAbsent(sKey, submitter.trim());
				if (!r.isPurpleDropped())
				{
					liveKcByPlayer.merge(sKey, 1, Integer::sum);
					probsByPlayer.computeIfAbsent(sKey, k -> new java.util.ArrayList<>()).add(r.getEffectivePersonalProb());
					globalSumP += r.getEffectivePersonalProb();
					globalCntP++;
				}
				else
				{
					String winner = (r.getRecipient() != null && !r.getRecipient().isEmpty()) ? r.getRecipient() : submitter;
					String wKey = winner.replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT);
					displayNames.putIfAbsent(wKey, winner.trim());
					livePurplesByPlayer.merge(wKey, 1, Integer::sum);
					probsByPlayer.computeIfAbsent(wKey, k -> new java.util.ArrayList<>()).add(r.getEffectivePersonalProb());
					globalSumP += r.getEffectivePersonalProb();
					globalCntP++;
				}
			}

			RaidType singleRaid = activeRaidFilter.getMatchingType();
			double globalAvgP = globalCntP > 0
				? (globalSumP / globalCntP)
				: PurpleProbabilityCalculator.getDefaultBaselinePersonalProb(singleRaid != null ? singleRaid : RaidType.TFA);

			java.util.LinkedHashMap<String, Integer> clogPurplesByPlayer = new java.util.LinkedHashMap<>();
			for (ClanSyncClient.ClanClogEntry e : cachedClanClog)
			{
				if (e == null || e.quantity <= 0 || e.rsn == null || e.rsn.trim().isEmpty())
				{
					continue;
				}
				RaidUniqueRegistry.UniqueMeta um = RaidUniqueRegistry.lookupById(e.itemId);
				if (um == null || (singleRaid != null && um.raidType != singleRaid))
				{
					continue;
				}
				String pKey = e.rsn.replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT);
				displayNames.putIfAbsent(pKey, e.rsn.trim());
				clogPurplesByPlayer.merge(pKey, e.quantity, Integer::sum);
			}

			java.util.LinkedHashMap<String, Integer> allTimeKcByPlayer = new java.util.LinkedHashMap<>();
			for (java.util.Map.Entry<String, java.util.Map<RaidType, Integer>> me : cachedClanKcByMember.entrySet())
			{
				int mKc = 0;
				if (singleRaid != null)
				{
					mKc = me.getValue().getOrDefault(singleRaid, 0);
				}
				else
				{
					for (Integer v : me.getValue().values())
					{
						mKc += v == null ? 0 : Math.max(0, v);
					}
				}
				if (mKc > 0)
				{
					String pKey = me.getKey().replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT);
					displayNames.putIfAbsent(pKey, me.getKey().trim());
					allTimeKcByPlayer.put(pKey, mKc);
				}
			}

			rows = new Object[displayNames.size()][5];
			int ri = 0;
			for (java.util.Map.Entry<String, String> ne : displayNames.entrySet())
			{
				String key = ne.getKey();
				String name = ne.getValue();
				java.util.List<Double> pList = probsByPlayer.getOrDefault(key, java.util.Collections.emptyList());
				int liveKc = liveKcByPlayer.getOrDefault(key, 0);
				int kc = Math.max(allTimeKcByPlayer.getOrDefault(key, 0), Math.max(liveKc, pList.size()));
				int purp = Math.max(clogPurplesByPlayer.getOrDefault(key, 0), livePurplesByPlayer.getOrDefault(key, 0));

				double sumLiveP = 0.0;
				for (double pv : pList)
				{
					sumLiveP += pv;
				}
				double avgP = pList.isEmpty() ? globalAvgP : (sumLiveP / pList.size());
				double exp = (kc > pList.size())
					? (sumLiveP + (kc - pList.size()) * avgP)
					: sumLiveP;

				double[] pArr = new double[kc];
				int pre = Math.max(0, kc - pList.size());
				for (int j = 0; j < pre; j++)
				{
					pArr[j] = avgP;
				}
				for (int j = 0; j < pList.size() && (pre + j) < kc; j++)
				{
					pArr[pre + j] = pList.get(j);
				}
				int pct = pArr.length == 0 ? 50 : (int) Math.round(PurpleProbabilityCalculator.computeMidPLuckPercentile(pArr, purp));
				rows[ri++] = new Object[]{name, purp, kc, exp, pct};
			}
			if (rows.length == 0)
			{
				g.setFont(fReg);
				g.setColor(new Color(0xc8, 0xc0, 0xb4));
				String emptyMsg = "No clan raids logged yet for this group.";
				FontMetrics efm = g.getFontMetrics();
				g.drawString(emptyMsg, (width - efm.stringWidth(emptyMsg)) / 2, height / 2);
				g.dispose();
				return;
			}
		}

		int gap = 12;
		int innerY = 44;
		int innerH = height - innerY - 12;
		int panelW = (width - 24 - gap) / 2;
		int leftX = 12;
		int rightX = leftX + panelW + gap;

		Object[][] byPurples = rows.clone();
		java.util.Arrays.sort(byPurples, (a, b) -> Integer.compare((Integer) b[1], (Integer) a[1]));
		drawRankingBox(g, leftX, innerY, panelW, innerH, "Most Purples", "PLAYER", "P / EXP (KC)", "DIFF", fHeader, fReg, fSmall, byPurples, false);

		Object[][] byLuck = rows.clone();
		java.util.Arrays.sort(byLuck, (a, b) -> Integer.compare((Integer) b[4], (Integer) a[4]));
		drawRankingBox(g, rightX, innerY, panelW, innerH, "Luckiest (Percentile)", "PLAYER", "LUCK PCT.", "P / EXP", fHeader, fReg, fSmall, byLuck, true);

		g.dispose();
	}

	private void drawRankingBox(
		Graphics2D g,
		int x,
		int y,
		int w,
		int h,
		String title,
		String col1,
		String col2,
		String col3,
		Font fHeader,
		Font fReg,
		Font fSmall,
		Object[][] rows,
		boolean luckMode)
	{
		g.setColor(new Color(0x28, 0x22, 0x1a));
		g.fillRect(x, y, w, h);
		g.setColor(new Color(0x5d, 0x50, 0x3d));
		g.drawLine(x, y, x + w - 1, y);
		g.drawLine(x, y, x, y + h - 1);
		g.setColor(new Color(0x14, 0x10, 0x0c));
		g.drawLine(x, y + h - 1, x + w - 1, y + h - 1);
		g.drawLine(x + w - 1, y, x + w - 1, y + h - 1);

		g.setColor(new Color(0x36, 0x2f, 0x23));
		g.fillRect(x + 1, y + 1, w - 2, 26);
		g.setColor(new Color(0x18, 0x14, 0x0f));
		g.drawLine(x + 1, y + 27, x + w - 2, y + 27);

		g.setFont(fHeader);
		g.setColor(Color.BLACK);
		g.drawString(title, x + 11, y + 19);
		g.setColor(new Color(0xff, 0x98, 0x1f));
		g.drawString(title, x + 10, y + 18);

		g.setFont(fSmall);
		g.setColor(new Color(0xa8, 0x9f, 0x91));
		g.drawString("#", x + 10, y + 43);
		g.drawString(col1, x + 30, y + 43);
		g.drawString(col2, x + w / 2 - 22, y + 43);
		g.drawString(col3, x + w - 62, y + 43);
		g.setColor(new Color(0x4a, 0x40, 0x31));
		g.drawLine(x + 8, y + 49, x + w - 8, y + 49);

		int rowH = 34;
		for (int i = 0; i < rows.length; i++)
		{
			int ry = y + 54 + i * rowH;
			if (ry + rowH > y + h - 6)
			{
				break;
			}
			Object[] r = rows[i];
			String name = (String) r[0];
			int purples = (Integer) r[1];
			int kc = (Integer) r[2];
			double exp = (Double) r[3];
			int pct = (Integer) r[4];
			String normName = name == null ? "" : name.replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT);
			String normPlayer = playerName == null ? "" : playerName.replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT);
			boolean isMe = !normPlayer.isEmpty() && normName.equals(normPlayer);

			if (isMe)
			{
				g.setColor(new Color(0x42, 0x20, 0x62, 180));
				g.fillRect(x + 6, ry, w - 12, rowH - 4);
				g.setColor(new Color(0xc0, 0x84, 0xfc));
				g.drawRect(x + 6, ry, w - 12, rowH - 4);
			}
			else if (i % 2 == 0)
			{
				g.setColor(new Color(0x2e, 0x28, 0x1f));
				g.fillRect(x + 6, ry, w - 12, rowH - 4);
			}

			Color rankCol = i == 0 ? new Color(0xff, 0xd7, 0x00) : (i == 1 ? new Color(0xd8, 0xd8, 0xd8) : (i == 2 ? new Color(0xcd, 0x7f, 0x32) : new Color(0xa8, 0x9f, 0x91)));
			g.setFont(fReg);
			g.setColor(Color.BLACK);
			g.drawString((i + 1) + ".", x + 11, ry + 19);
			g.setColor(rankCol);
			g.drawString((i + 1) + ".", x + 10, ry + 18);

			g.setColor(Color.BLACK);
			g.drawString(name, x + 31, ry + 19);
			g.setColor(isMe ? new Color(0xe9, 0xd5, 0xff) : Color.WHITE);
			g.drawString(name, x + 30, ry + 18);

			if (luckMode)
			{
				Color pctCol = pct >= 60 ? new Color(0x4a, 0xde, 0x80) : (pct >= 40 ? new Color(0xfd, 0xe0, 0x47) : new Color(0xf8, 0x71, 0x71));
				int barX = x + w / 2 - 22;
				int barW = 86;
				g.setColor(new Color(0x16, 0x13, 0x0f));
				g.fillRect(barX, ry + 8, barW, 12);
				g.setColor(pctCol);
				g.fillRect(barX + 1, ry + 9, Math.max(4, (int) Math.round((barW - 2) * (pct / 100.0))), 10);
				g.setFont(fSmall);
				String ord = formatOrdinal(pct);
				g.setColor(Color.BLACK);
				g.drawString(ord, barX + barW + 6, ry + 19);
				g.setColor(pctCol);
				g.drawString(ord, barX + barW + 5, ry + 18);

				g.setColor(new Color(0xd6, 0xcf, 0xc2));
				String pExpStr = purples + " / " + String.format(Locale.US, "%.1f", exp);
				FontMetrics pfm = g.getFontMetrics();
				g.drawString(pExpStr, x + w - pfm.stringWidth(pExpStr) - 10, ry + 18);
			}
			else
			{
				double diff = purples - exp;
				if (Math.abs(diff) < 0.05)
				{
					diff = 0.0;
				}
				String diffStr = (diff >= 0 ? "+" : "") + String.format(Locale.US, "%.1f", diff);
				Color diffCol = diff >= 0 ? new Color(0x4a, 0xde, 0x80) : new Color(0xf8, 0x71, 0x71);

				g.setFont(fReg);
				g.setColor(Color.WHITE);
				g.drawString(purples + " / " + String.format(Locale.US, "%.1f", exp), x + w / 2 - 22, ry + 18);
				g.setFont(fSmall);
				g.setColor(new Color(0x9e, 0x95, 0x85));
				g.drawString("(" + kc + ")", x + w / 2 + 46, ry + 18);

				g.setFont(fReg);
				g.setColor(diffCol);
				g.drawString(diffStr, x + w - 58, ry + 18);
			}
		}
	}

	private static String formatOrdinal(int pct)
	{
		int p = Math.max(0, Math.min(100, pct));
		int mod100 = p % 100;
		if (mod100 >= 11 && mod100 <= 13)
		{
			return p + "th";
		}
		switch (p % 10)
		{
			case 1:
				return p + "st";
			case 2:
				return p + "nd";
			case 3:
				return p + "rd";
			default:
				return p + "th";
		}
	}

	private final class ClogStripCanvas extends JPanel
	{
		ClogStripCanvas()
		{
			setPreferredSize(new Dimension(820, 56));
			setBackground(new Color(0x26, 0x21, 0x19));
			setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createMatteBorder(1, 1, 0, 0, new Color(0x63, 0x56, 0x43)),
				BorderFactory.createMatteBorder(0, 0, 1, 1, new Color(0x14, 0x11, 0x0d))
			));
			setCursor(Cursor.getDefaultCursor());
		}

		@Override
		public Dimension getPreferredSize()
		{
			RaidType rt = activeRaidFilter.getMatchingType();
			int count = rt != null ? RaidUniqueRegistry.getUniquesForRaid(rt).size() : 0;
			int h = count > 8 ? 106 : 56;
			return new Dimension(820, h);
		}

		private RaidUniqueRegistry.UniqueMeta findItemAt(int mx)
		{
			return findItemAt(mx, 0);
		}

		private RaidUniqueRegistry.UniqueMeta findItemAt(int mx, int my)
		{
			RaidType rt = activeRaidFilter.getMatchingType();
			if (rt == null)
			{
				return null;
			}
			List<RaidUniqueRegistry.UniqueMeta> uniques = RaidUniqueRegistry.getUniquesForRaid(rt);
			int leftStart = 178;
			int cols = uniques.size() > 8 ? (int) Math.ceil(uniques.size() / 2.0) : uniques.size();
			int availW = Math.max(120, getWidth() - leftStart - 8);
			int slotW = Math.min(108, availW / Math.max(1, cols));
			int col = (mx - leftStart) / Math.max(1, slotW);
			int row = (uniques.size() > 8 && my >= 54) ? 1 : 0;
			int idx = row * cols + col;
			if (mx < leftStart || col < 0 || col >= cols || idx < 0 || idx >= uniques.size())
			{
				return null;
			}
			return uniques.get(idx);
		}

		private boolean isUniqueOwned(RaidUniqueRegistry.UniqueMeta um)
		{
			if (clogStore != null && clogStore.isObtained(um.itemId))
			{
				return true;
			}
			for (RaidRecord r : store.getFilteredRecords(RaidFilter.fromRaidType(um.raidType)))
			{
				if (r.isPurpleDropped() && r.isMine())
				{
					RaidUniqueRegistry.UniqueMeta rm = r.getItemId() > 0
						? RaidUniqueRegistry.lookupById(r.getItemId())
						: RaidUniqueRegistry.lookup(r.getItemName());
					if (rm != null && rm.itemId == um.itemId)
					{
						return true;
					}
				}
			}
			return false;
		}

		private double computeCurrentRaidAvgPersonalProb(RaidType rt)
		{
			List<RaidRecord> recs = store.getFilteredRecords(RaidFilter.fromRaidType(rt));
			if (recs.isEmpty())
			{
				return PurpleProbabilityCalculator.getDefaultBaselinePersonalProb(rt);
			}
			double sum = 0.0;
			for (RaidRecord r : recs)
			{
				sum += r.getEffectivePersonalProb();
			}
			return sum > 0.0 ? (sum / recs.size()) : PurpleProbabilityCalculator.getDefaultBaselinePersonalProb(rt);
		}

		@Override
		protected void paintComponent(Graphics gRaw)
		{
			super.paintComponent(gRaw);
			Graphics2D g = (Graphics2D) gRaw;
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(
				RenderingHints.KEY_TEXT_ANTIALIASING,
				OsrsFontHelper.isNativeOsrsFont()
					? RenderingHints.VALUE_TEXT_ANTIALIAS_OFF
					: RenderingHints.VALUE_TEXT_ANTIALIAS_ON
			);

			Font fBold = OsrsFontHelper.getRegular();
			Font fSmall = OsrsFontHelper.getSmall();
			RaidType rt = activeRaidFilter.getMatchingType();

			if (rt == null)
			{
				g.setFont(fSmall);
				g.setColor(new Color(0xd6, 0xcf, 0xc2));
				g.drawString("Select a specific raid tab (TFA / CoX / ToA / ToB) to inspect per-item Clog status & Est. KC to Full Clog.", 12, 29);
				return;
			}

			List<RaidUniqueRegistry.UniqueMeta> uniques = RaidUniqueRegistry.getUniquesForRaid(rt);
			double avgP = computeCurrentRaidAvgPersonalProb(rt);
			int ownedCount = 0;
			int missingCount = 0;
			for (RaidUniqueRegistry.UniqueMeta um : uniques)
			{
				if (isUniqueOwned(um))
				{
					ownedCount++;
				}
				else
				{
					missingCount++;
				}
			}

			double[] missW = new double[missingCount];
			int mi = 0;
			int avgToaRl = 300;
			if (rt == RaidType.TOA)
			{
				List<RaidRecord> toaList = (activeViewMode == ViewMode.CLAN && groupPhraseSupplier != null)
					? clanRecordsFor(RaidFilter.TOA)
					: store.getFilteredRecords(RaidFilter.TOA);
				long rlSum = 0L;
				int rlCnt = 0;
				for (RaidRecord rr : toaList)
				{
					if (rr != null && rr.getRaidLevel() > 0)
					{
						rlSum += rr.getRaidLevel();
						rlCnt++;
					}
				}
				if (rlCnt > 0)
				{
					avgToaRl = (int) Math.round(rlSum / (double) rlCnt);
				}
			}
			for (RaidUniqueRegistry.UniqueMeta um : uniques)
			{
				if (!isUniqueOwned(um))
				{
					missW[mi++] = RaidUniqueRegistry.getConditionalWeight(um, avgToaRl);
				}
			}
			int fullEstKc = (int) Math.round(PurpleProbabilityCalculator.expectedRemainingKcForFullClog(avgP, missW));

			boolean isClanMode = (activeViewMode == ViewMode.CLAN);
			g.setFont(fBold);
			g.setColor(new Color(0xff, 0x98, 0x1f));
			g.drawString(isClanMode ? (rt.name() + " Clan Drops") : (rt.name() + " Clog: " + ownedCount + "/" + uniques.size()), 10, 20);

			g.setFont(fSmall);
			g.setColor((!isClanMode && missingCount == 0) ? new Color(0x4a, 0xde, 0x80) : Color.WHITE);
			boolean hasLiveData = !store.getFilteredRecords(RaidFilter.fromRaidType(rt)).isEmpty();
			g.drawString(isClanMode ? "Sum & most owner" : (missingCount == 0 ? "CLOG COMPLETE!" : (hasLiveData ? ("Full Clog: ~" + fullEstKc + " KC") : "Full Clog: N/A")), 10, 40);

			int leftStart = 178;
			g.setColor(new Color(255, 255, 255, 24));
			g.drawLine(leftStart - 8, 6, leftStart - 8, getHeight() - 6);

			boolean twoRows = uniques.size() > 8;
			int cols = twoRows ? (int) Math.ceil(uniques.size() / 2.0) : uniques.size();
			int availW = Math.max(120, getWidth() - leftStart - 8);
			int slotW = Math.min(108, availW / Math.max(1, cols));

			// Compute clan all-time KC & KC-weighted personal rate once per strip repaint (fixes H1 mismatch)
			int clanAllTimeKcForRaid = 0;
			double clanWeightedProbSum = 0.0;
			if (isClanMode && !cachedClanKcByMember.isEmpty())
			{
				Map<String, double[]> memberAcc = new java.util.HashMap<>();
				double clanAllProbSum = 0.0;
				int clanAllProbCnt = 0;
				for (RaidRecord rec : clanRecordsFor(RaidFilter.fromRaidType(rt)))
				{
					if (rec != null && rec.getRecipient() != null && !rec.getRecipient().isEmpty())
					{
						double[] a = memberAcc.computeIfAbsent(rec.getRecipient().replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT), k -> new double[2]);
						double rp = rec.getEffectivePersonalProb();
						a[0] += rp;
						a[1] += 1.0;
						clanAllProbSum += rp;
						clanAllProbCnt++;
					}
				}
				double clanFallbackAvgP = clanAllProbCnt > 0 ? (clanAllProbSum / clanAllProbCnt) : PurpleProbabilityCalculator.getDefaultBaselinePersonalProb(rt);
				for (Map.Entry<String, Map<RaidType, Integer>> me : cachedClanKcByMember.entrySet())
				{
					int mKc = me.getValue().getOrDefault(rt, 0);
					if (mKc <= 0)
					{
						continue;
					}
					double[] a = memberAcc.get(me.getKey().replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT));
					double mAvgP = (a != null && a[1] > 0.0) ? (a[0] / a[1]) : clanFallbackAvgP;
					clanAllTimeKcForRaid += mKc;
					clanWeightedProbSum += mKc * mAvgP;
				}
			}

			for (int i = 0; i < uniques.size(); i++)
			{
				RaidUniqueRegistry.UniqueMeta um = uniques.get(i);
				int col = i % cols;
				int row = twoRows ? (i / cols) : 0;
				int sx = leftStart + col * slotW;
				int sy = 4 + row * 51;
				int cardW = Math.max(24, slotW - 4);
				int cardH = 48;

				double wItem = RaidUniqueRegistry.getConditionalWeight(um, avgToaRl);
				int estItemKc = (int) Math.round(PurpleProbabilityCalculator.expectedKcForItem(avgP, wItem));

				// Per-item Poisson-Binomial Mid-p Luck Percentile, Expected Value, Clan Sum & "Most" owner!
				List<RaidRecord> raidRecs = (isClanMode && groupPhraseSupplier != null)
					? clanRecordsFor(activeRaidFilter)
					: store.getFilteredRecords(RaidFilter.fromRaidType(rt));
				int itemDropsMine = 0;
				int itemDropsClan = 0;
				double expectedItemDrops = 0.0;
				Map<String, Integer> dropsByPlayer = new java.util.HashMap<>();
				double[] itemProbs = new double[raidRecs.size()];
				for (int ri = 0; ri < raidRecs.size(); ri++)
				{
					RaidRecord rr = raidRecs.get(ri);
					double pItem = (isClanMode ? rr.getEffectiveTeamProb() : rr.getEffectivePersonalProb()) * wItem;
					itemProbs[ri] = pItem;
					expectedItemDrops += pItem;
					if (rr.isPurpleDropped())
					{
						RaidUniqueRegistry.UniqueMeta rm = rr.getItemId() > 0
							? RaidUniqueRegistry.lookupById(rr.getItemId())
							: RaidUniqueRegistry.lookup(rr.getItemName());
						if (rm != null && rm.itemId == um.itemId)
						{
							itemDropsClan++;
							String rawWho = rr.isMine() ? playerName : rr.getRecipient();
							String who = (rawWho == null || rawWho.replace('\u00A0', ' ').trim().isEmpty()) ? "Member" : rawWho.replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT);
							dropsByPlayer.put(who, dropsByPlayer.getOrDefault(who, 0) + 1);
							if (rr.isMine())
							{
								itemDropsMine++;
							}
						}
					}
				}
				if (isClanMode && !cachedClanClog.isEmpty())
				{
					// Aggregate authoritative clan Collection Log quantities (includes pre-install owned uniques!)
					itemDropsClan = 0;
					dropsByPlayer.clear();
					for (ClanSyncClient.ClanClogEntry ce : cachedClanClog)
					{
						RaidUniqueRegistry.UniqueMeta cm = RaidUniqueRegistry.lookupById(ce.itemId);
						if (cm != null && cm.itemId == um.itemId && ce.quantity > 0)
						{
							itemDropsClan += ce.quantity;
							String rawWho = (ce.rsn == null || ce.rsn.replace('\u00A0', ' ').trim().isEmpty()) ? "Member" : ce.rsn.replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT);
							dropsByPlayer.put(rawWho, dropsByPlayer.getOrDefault(rawWho, 0) + ce.quantity);
						}
					}
				}
				boolean owned = isClanMode ? (itemDropsClan > 0) : isUniqueOwned(um);

				// Classic OSRS inset slot box
				g.setColor(owned ? new Color(24, 38, 26, 235) : new Color(46, 39, 30, 240));
				g.fillRect(sx, sy, cardW, cardH);
				g.setColor(owned ? new Color(0x22, 0xc5, 0x5e, 185) : new Color(0x6e, 0x5f, 0x49, 210));
				g.drawLine(sx, sy, sx + cardW - 1, sy);
				g.drawLine(sx, sy, sx, sy + cardH - 1);
				g.setColor(new Color(0x12, 0x0f, 0x0b));
				g.drawLine(sx, sy + cardH - 1, sx + cardW - 1, sy + cardH - 1);
				g.drawLine(sx + cardW - 1, sy, sx + cardW - 1, sy + cardH - 1);

				BufferedImage icon = iconLoader != null ? iconLoader.getIcon(um.itemId, um.iconKey) : null;
				if (icon != null)
				{
					Object prev = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
					g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
					g.drawImage(icon, sx + (cardW - 18) / 2, sy + 2, 18, 18, null);
					if (prev != null)
					{
						g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, prev);
					}
				}
				String mostOwner = null;
				int mostCount = 0;
				for (Map.Entry<String, Integer> pe : dropsByPlayer.entrySet())
				{
					if (pe.getValue() > mostCount)
					{
						mostCount = pe.getValue();
						mostOwner = pe.getKey();
					}
				}
				if (mostOwner != null && mostOwner.length() > 8)
				{
					mostOwner = mostOwner.substring(0, 6) + "..";
				}
				int ownedQty = isClanMode
					? itemDropsClan
					: Math.max(itemDropsMine, clogStore != null ? clogStore.getQuantity(um.itemId) : 0);
				int allTimeKc = isClanMode
					? (clanAllTimeKcForRaid > 0 ? clanAllTimeKcForRaid : raidRecs.size())
					: getEffectiveAllTimeKc(rt, raidRecs);
				double allTimeExp = isClanMode
					? (clanWeightedProbSum > 0.0 ? clanWeightedProbSum * wItem : expectedItemDrops)
					: (allTimeKc > 0 ? allTimeKc * avgP * wItem : expectedItemDrops);
				double[] pctProbs = itemProbs;
				int pctActual = itemDropsMine;
				if (!isClanMode && allTimeKc > raidRecs.size() && allTimeKc > 0)
				{
					pctProbs = new double[allTimeKc];
					java.util.Arrays.fill(pctProbs, avgP * wItem);
					pctActual = ownedQty;
				}
				if (ownedQty > (isClanMode ? 0 : 1))
				{
					// Top-left: yellow actual count
					g.setFont(fSmall);
					String qStr = String.valueOf(ownedQty);
					g.setColor(Color.BLACK);
					g.drawString(qStr, sx + 5, sy + 12);
					g.setColor(new Color(0xff, 0xff, 0x00));
					g.drawString(qStr, sx + 4, sy + 11);
				}
				// Top-right (symmetrical!): expected value + readable "exp." label underneath
				boolean showExp = isClanMode ? (clanWeightedProbSum > 0.0 || !raidRecs.isEmpty()) : (hasLiveData && allTimeKc > 0);
				if (showExp)
				{
					String expStr = String.format(Locale.US, "%.1f", allTimeExp);
					g.setFont(fSmall);
					FontMetrics efm = g.getFontMetrics();
					int ex = sx + cardW - efm.stringWidth(expStr) - 4;
					g.setColor(Color.BLACK);
					g.drawString(expStr, ex + 1, sy + 12);
					g.setColor(new Color(0xd8, 0xcf, 0xc0));
					g.drawString(expStr, ex, sy + 11);

					int mxExp = sx + cardW - efm.stringWidth("exp.") - 4;
					g.setColor(Color.BLACK);
					g.drawString("exp.", mxExp + 1, sy + 22);
					g.setColor(new Color(0xa8, 0x9f, 0x91));
					g.drawString("exp.", mxExp, sy + 21);
				}

				int itemPct = (!showExp)
					? 50
					: (int) Math.round(PurpleProbabilityCalculator.computeMidPLuckPercentile(pctProbs, pctActual));

				String sub = isClanMode
					? (itemDropsClan > 0 ? (itemDropsClan + " total") : "0 drops")
					: (owned ? "OWNED" : (hasLiveData ? ("~" + estItemKc) : "--"));
				String pctTag = isClanMode
					? (mostOwner != null ? (mostOwner + " (" + mostCount + ")") : "None yet")
					: (!showExp ? "--" : (itemPct + "%"));

				g.setFont(fSmall);
				FontMetrics fm = g.getFontMetrics();
				int tx = sx + Math.max(2, (cardW - fm.stringWidth(sub)) / 2);
				g.setColor(Color.BLACK);
				g.drawString(sub, tx + 1, sy + 33);
				g.setColor(isClanMode ? (itemDropsClan > 0 ? new Color(0x86, 0xef, 0xac) : new Color(0xa8, 0x9f, 0x91)) : (owned ? new Color(0x86, 0xef, 0xac) : new Color(0xe2, 0xd9, 0xc8)));
				g.drawString(sub, tx, sy + 32);

				int ptx = sx + Math.max(2, (cardW - fm.stringWidth(pctTag)) / 2);
				Color pCol = isClanMode
					? (mostOwner != null ? new Color(0xfd, 0xe0, 0x47) : new Color(0x9e, 0x95, 0x85))
					: (raidRecs.isEmpty()
						? new Color(0x9e, 0x95, 0x85)
						: (itemPct >= 60
							? new Color(0x4a, 0xde, 0x80)
							: (itemPct <= 35
								? new Color(0xf8, 0x71, 0x71)
								: new Color(0xfd, 0xe0, 0x47))));
				g.setColor(Color.BLACK);
				g.drawString(pctTag, ptx + 1, sy + 45);
				g.setColor(pCol);
				g.drawString(pctTag, ptx, sy + 44);
			}
		}
	}
}

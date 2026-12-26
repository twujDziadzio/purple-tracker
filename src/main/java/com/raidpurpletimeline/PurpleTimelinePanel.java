package com.raidpurpletimeline;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;

public class PurpleTimelinePanel extends PluginPanel
{
	private static final String[] MONTHS_SHORT = {
		"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
	};
	private static final int TILE_HEIGHT = 23;
	private static final int TILE_GAP = 2;
	private static final int EXPANDED_EXTRA_H = 56;

	private final TimelineStore store;
	private final IconSpriteLoader iconLoader;
	private final PurpleTimelineDashboardView dashboardView;

	private RaidFilter activeFilter = RaidFilter.ALL;
	private final Map<RaidFilter, JButton> filterButtons = new EnumMap<>(RaidFilter.class);
	private final JLabel summaryLabel = new JLabel("0 raids | Avg: --");
	private final ThinRaidListCanvas listCanvas = new ThinRaidListCanvas();
	private final JScrollPane scrollPane;
	private volatile List<RaidRecord> displayedReversed = new ArrayList<>();
	private String expandedKey = null;

	public PurpleTimelinePanel(
		TimelineStore store,
		IconSpriteLoader iconLoader,
		PurpleTimelineDashboardView dashboardView)
	{
		super(false);
		this.store = store;
		this.iconLoader = iconLoader;
		this.dashboardView = dashboardView;

		setLayout(new BorderLayout(0, 6));
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

		// Top Pinned Controls (No BoxLayout mixed alignment bug!)
		JPanel north = new JPanel(new BorderLayout(0, 5));
		north.setOpaque(false);

		JPanel titleRow = new JPanel(new BorderLayout(4, 2));
		titleRow.setOpaque(false);
		JLabel title = new JLabel("Raid Purple Timeline");
		title.setForeground(new Color(0xff, 0x98, 0x1f));
		title.setFont(OsrsFontHelper.getBold());
		titleRow.add(title, BorderLayout.NORTH);

		JButton popoutBtn = new JButton("Open Graph Window (Pop-out)");
		popoutBtn.setFocusPainted(false);
		popoutBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		popoutBtn.setBackground(new Color(0x4a, 0x26, 0x68));
		popoutBtn.setForeground(new Color(0xf3, 0xe8, 0xff));
		popoutBtn.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(1, 1, 0, 0, new Color(0x8b, 0x5c, 0xc6)),
			BorderFactory.createMatteBorder(0, 0, 1, 1, new Color(0x21, 0x0f, 0x33))
		));
		popoutBtn.setFont(OsrsFontHelper.getRegular());
		popoutBtn.addActionListener(e -> dashboardView.openPopoutWindow(SwingUtilities.getWindowAncestor(this)));
		titleRow.add(popoutBtn, BorderLayout.SOUTH);

		north.add(titleRow, BorderLayout.NORTH);

		// Compact 5-button filter strip (All | TFA | CoX | ToA | ToB)
		JPanel filterStrip = new JPanel(new GridLayout(1, 5, 2, 0));
		filterStrip.setOpaque(false);
		RaidFilter[] order = {RaidFilter.ALL, RaidFilter.TFA, RaidFilter.COX, RaidFilter.TOA, RaidFilter.TOB};
		String[] btnLabels = {"All", "TFA", "CoX", "ToA", "ToB"};
		for (int i = 0; i < order.length; i++)
		{
			final RaidFilter rf = order[i];
			JButton fb = new JButton(btnLabels[i]);
			fb.setFocusPainted(false);
			fb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			fb.setFont(OsrsFontHelper.getSmall());
			fb.setMargin(new java.awt.Insets(2, 1, 2, 1));
			fb.setBorder(BorderFactory.createLineBorder(new Color(0x4a, 0x40, 0x33), 1));
			fb.addActionListener(e -> setSidebarFilter(rf));
			filterButtons.put(rf, fb);
			filterStrip.add(fb);
		}
		north.add(filterStrip, BorderLayout.CENTER);

		summaryLabel.setForeground(new Color(0xc4, 0xba, 0xa8));
		summaryLabel.setFont(OsrsFontHelper.getSmall());
		north.add(summaryLabel, BorderLayout.SOUTH);

		add(north, BorderLayout.NORTH);

		// Ultra-Thin Scrollable Raid History List in Center
		scrollPane = new JScrollPane(
			listCanvas,
			ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
			ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
		);
		scrollPane.setBorder(BorderFactory.createLineBorder(new Color(0x38, 0x31, 0x27), 1));
		scrollPane.getViewport().setBackground(new Color(0x18, 0x16, 0x13));
		scrollPane.getVerticalScrollBar().setUnitIncrement(TILE_HEIGHT + TILE_GAP);
		scrollPane.getVerticalScrollBar().setPreferredSize(new Dimension(8, 0));
		add(scrollPane, BorderLayout.CENTER);

		syncFilterButtonStyles();
		rebuildHistoryList();

		store.addChangeListener(() -> {
			if (GraphicsEnvironment.isHeadless() || SwingUtilities.isEventDispatchThread())
			{
				rebuildHistoryList();
			}
			else
			{
				SwingUtilities.invokeLater(this::rebuildHistoryList);
			}
		});
	}

	public void setSidebarFilter(RaidFilter filter)
	{
		this.activeFilter = filter == null ? RaidFilter.ALL : filter;
		this.expandedKey = null;
		syncFilterButtonStyles();
		rebuildHistoryList();
	}

	private void syncFilterButtonStyles()
	{
		for (Map.Entry<RaidFilter, JButton> e : filterButtons.entrySet())
		{
			boolean active = e.getKey() == activeFilter;
			e.getValue().setBackground(active ? new Color(0xff, 0x98, 0x1f) : new Color(0x26, 0x23, 0x1e));
			e.getValue().setForeground(active ? new Color(0x14, 0x12, 0x0f) : new Color(0xd6, 0xcf, 0xc2));
		}
	}

	public synchronized void rebuildHistoryList()
	{
		List<RaidRecord> recs = new ArrayList<>(store.getFilteredRecords(activeFilter));
		int total = recs.size();
		int purples = 0;
		double sumPersonal = 0.0;
		long sumDuration = 0L;
		int durCount = 0;
		for (RaidRecord r : recs)
		{
			sumPersonal += r.getEffectivePersonalProb();
			if (r.getDurationSec() > 0)
			{
				sumDuration += r.getDurationSec();
				durCount++;
			}
			if (r.isPurpleDropped())
			{
				purples++;
			}
		}
		Collections.reverse(recs); // Most recent raid at top!
		this.displayedReversed = recs;

		if (total == 0)
		{
			summaryLabel.setText("0 raids tracked | Ready");
		}
		else
		{
			double avgPct = (sumPersonal / total) * 100.0;
			int avgDurSec = durCount > 0 ? (int) Math.round(sumDuration / (double) durCount) : 0;
			if (avgDurSec > 0)
			{
				double avgEff10h = (sumPersonal / total) * (36000.0 / avgDurSec);
				summaryLabel.setText(String.format(Locale.US, "%d raids | %.2f p/10h | %s | %dp", total, avgEff10h, formatDuration(avgDurSec), purples));
			}
			else
			{
				summaryLabel.setText(String.format(Locale.US, "%d raids | Avg %.2f%% | %d purples", total, avgPct, purples));
			}
		}

		int contentH = Math.max(120, totalContentHeight(recs));
		listCanvas.setPreferredSize(new Dimension(195, contentH));
		listCanvas.revalidate();
		listCanvas.repaint();
		revalidate();
		repaint();
	}

	private static String rowKey(RaidRecord r)
	{
		return r.getRaidType().name() + "#" + r.getGameKc() + "@" + r.getTimestampMs();
	}

	private boolean isExpanded(RaidRecord r)
	{
		return expandedKey != null && expandedKey.equals(rowKey(r));
	}

	private int rowHeight(RaidRecord r)
	{
		return isExpanded(r) ? (TILE_HEIGHT + EXPANDED_EXTRA_H) : TILE_HEIGHT;
	}

	private int totalContentHeight(List<RaidRecord> list)
	{
		int h = 4;
		for (RaidRecord r : list)
		{
			h += rowHeight(r) + TILE_GAP;
		}
		return h;
	}

	private int rowIndexAtY(int y)
	{
		List<RaidRecord> list = displayedReversed;
		int curY = 2;
		for (int i = 0; i < list.size(); i++)
		{
			int rh = rowHeight(list.get(i));
			if (y >= curY && y < curY + rh)
			{
				return i;
			}
			curY += rh + TILE_GAP;
		}
		return -1;
	}

	private static String formatCompactDate(long tsMs)
	{
		LocalDateTime ldt = Instant.ofEpochMilli(tsMs).atZone(ZoneId.systemDefault()).toLocalDateTime();
		int d = ldt.getDayOfMonth();
		String m = MONTHS_SHORT[ldt.getMonthValue() - 1];
		int yy = ldt.getYear() % 100;
		return (d < 10 ? "0" + d : String.valueOf(d)) + " " + m + " '" + (yy < 10 ? "0" + yy : String.valueOf(yy));
	}

	private static String formatTimeHm(long tsMs)
	{
		LocalDateTime ldt = Instant.ofEpochMilli(tsMs).atZone(ZoneId.systemDefault()).toLocalDateTime();
		return String.format(Locale.US, "%02d:%02d", ldt.getHour(), ldt.getMinute());
	}

	private static String formatDuration(int sec)
	{
		if (sec <= 0)
		{
			return "--";
		}
		int h = sec / 3600;
		int m = (sec % 3600) / 60;
		int s = sec % 60;
		return h > 0
			? String.format(Locale.US, "%d:%02d:%02d", h, m, s)
			: String.format(Locale.US, "%02d:%02d", m, s);
	}

	private static String truncate(FontMetrics fm, String text, int maxW)
	{
		if (text == null || maxW <= 12)
		{
			return "";
		}
		if (fm.stringWidth(text) <= maxW)
		{
			return text;
		}
		String s = text;
		while (s.length() > 3 && fm.stringWidth(s + "..") > maxW)
		{
			s = s.substring(0, s.length() - 1);
		}
		return s + "..";
	}

	private final class ThinRaidListCanvas extends JPanel
	{
		private int hoveredRow = -1;

		ThinRaidListCanvas()
		{
			setBackground(new Color(0x18, 0x16, 0x13));
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseMotionListener(new MouseMotionAdapter()
			{
				@Override
				public void mouseMoved(MouseEvent e)
				{
					int idx = rowIndexAtY(e.getY());
					if (idx != hoveredRow)
					{
						hoveredRow = idx;
						updateTooltipForRow(idx);
						repaint();
					}
				}
			});
			addMouseListener(new MouseAdapter()
			{
				@Override
				public void mouseExited(MouseEvent e)
				{
					hoveredRow = -1;
					setToolTipText(null);
					repaint();
				}

				@Override
				public void mouseClicked(MouseEvent e)
				{
					List<RaidRecord> list = displayedReversed;
					int idx = rowIndexAtY(e.getY());
					if (idx < 0 || idx >= list.size())
					{
						return;
					}
					String key = rowKey(list.get(idx));
					expandedKey = key.equals(expandedKey) ? null : key;
					int contentH = Math.max(120, totalContentHeight(list));
					setPreferredSize(new Dimension(195, contentH));
					revalidate();
					repaint();
				}
			});
		}

		private void updateTooltipForRow(int idx)
		{
			List<RaidRecord> list = displayedReversed;
			if (idx < 0 || idx >= list.size())
			{
				setToolTipText(null);
				return;
			}
			RaidRecord r = list.get(idx);
			String base = String.format(
				Locale.US,
				"%s #%d | %s | Personal: %.2f%% | Team: %.2f%% (%d-man)",
				r.getRaidType().name(),
				r.getGameKc(),
				formatCompactDate(r.getTimestampMs()),
				r.getEffectivePersonalProb() * 100.0,
				r.getEffectiveTeamProb() * 100.0,
				r.getTeamSize()
			);
			if (r.isPurpleDropped())
			{
				String rawWho = r.getRecipient() == null ? "" : r.getRecipient().replace('\u00A0', ' ').trim();
				String who = rawWho.isEmpty() ? "Team" : rawWho;
				base += " | PURPLE: " + r.getItemName() + (r.isMine() ? " (MINE!)" : " (" + who + ")");
			}
			setToolTipText(base);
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

			List<RaidRecord> list = displayedReversed;
			int w = getWidth();
			Font fSmall = OsrsFontHelper.getSmall();
			g.setFont(fSmall);
			FontMetrics fm = g.getFontMetrics();

			if (list.isEmpty())
			{
				g.setColor(new Color(0x9e, 0x95, 0x85));
				String msg = "No raids recorded yet.";
				g.drawString(msg, Math.max(8, (w - fm.stringWidth(msg)) / 2), 36);
				return;
			}

			// Compute min/max effectiveness across displayed raids for standard -> white gradient pill
			double minEff = Double.MAX_VALUE;
			double maxEff = -1.0;
			for (RaidRecord rec : list)
			{
				if (rec.getDurationSec() > 0)
				{
					double e = rec.getEffectivePersonalProb() * (36000.0 / rec.getDurationSec());
					if (e < minEff) minEff = e;
					if (e > maxEff) maxEff = e;
				}
			}
			double effSpan = (maxEff > minEff && minEff < Double.MAX_VALUE) ? (maxEff - minEff) : 0.0;

			Rectangle clip = g.getClipBounds();
			int curY = 2;
			for (int i = 0; i < list.size(); i++)
			{
				RaidRecord r = list.get(i);
				boolean expanded = isExpanded(r);
				int rh = expanded ? (TILE_HEIGHT + EXPANDED_EXTRA_H) : TILE_HEIGHT;
				int y = curY;
				curY += rh + TILE_GAP;

				if (clip != null && (y + rh < clip.y || y > clip.y + clip.height))
				{
					continue;
				}
				int tw = Math.max(40, w - 4);
				boolean purple = r.isPurpleDropped();
				boolean hover = (i == hoveredRow);

				if (purple)
				{
					if (r.isMine())
					{
						// MINE (Personal Purple): Vibrant Royal Purple tile!
						Color c1 = hover ? new Color(0x6b, 0x21, 0xa8) : new Color(0x58, 0x1c, 0x87);
						Color c2 = hover ? new Color(0x4c, 0x1d, 0x95) : new Color(0x3b, 0x07, 0x64);
						g.setPaint(new GradientPaint(2, y, c1, tw, y + rh, c2));
						g.fillRoundRect(2, y, tw, rh, 5, 5);

						g.setColor(new Color(0xd8, 0xb4, 0xfe));
						g.fillRoundRect(2, y, 3, rh, 3, 3);

						g.setColor(new Color(0xc0, 0x84, 0xfc, 225));
						g.drawRoundRect(2, y, tw - 1, rh - 1, 5, 5);
					}
					else
					{
						// ONLY SEEN (Teammate Purple): Warm OSRS Yellow / Gold tile!
						Color c1 = hover ? new Color(0x85, 0x4d, 0x0e) : new Color(0x71, 0x3f, 0x12);
						Color c2 = hover ? new Color(0x5c, 0x34, 0x09) : new Color(0x45, 0x24, 0x07);
						g.setPaint(new GradientPaint(2, y, c1, tw, y + rh, c2));
						g.fillRoundRect(2, y, tw, rh, 5, 5);

						g.setColor(new Color(0xfa, 0xcc, 0x15));
						g.fillRoundRect(2, y, 3, rh, 3, 3);

						g.setColor(new Color(0xfd, 0xe0, 0x47, 220));
						g.drawRoundRect(2, y, tw - 1, rh - 1, 5, 5);
					}
				}
				else
				{
					// Thin compact dark stone tile for regular white-light raid
					g.setColor(hover || expanded ? new Color(0x2d, 0x29, 0x23) : new Color(0x22, 0x1f, 0x1b));
					g.fillRoundRect(2, y, tw, rh, 4, 4);
					DataSource ds = r.getDataSource();
					if (ds.isEstimated())
					{
						g.setColor(new Color(0x8e, 0x88, 0x7e));
						g.fillRoundRect(2, y, 3, rh, 2, 2);
						g.setColor(new Color(0x45, 0x41, 0x3b));
					}
					else
					{
						g.setColor(expanded ? new Color(0x78, 0x62, 0x42) : new Color(0x36, 0x30, 0x27));
					}
					g.drawRoundRect(2, y, tw - 1, rh - 1, 4, 4);
				}

				int textY = y + 16;
				int leftX = 8;

				if (purple)
				{
					java.awt.image.BufferedImage icon = iconLoader != null ? iconLoader.getIcon(r.getItemId(), r.getIconKey()) : null;
					if (icon != null)
					{
						Object prev = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
						g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
						g.drawImage(icon, 7, y + 3, 16, 16, null);
						if (prev != null)
						{
							g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, prev);
						}
						leftX = 26;
					}
				}

				String raidTag = r.getRaidType().name() + (r.getGameKc() > 0 ? " #" + r.getGameKc() : "");
				String dateStr = formatCompactDate(r.getTimestampMs());
				boolean hasEff = r.getDurationSec() > 0;
				double effVal = hasEff ? (r.getEffectivePersonalProb() * (36000.0 / r.getDurationSec())) : 0.0;
				String effStr = hasEff ? String.format(Locale.US, "%.2f p/10h", effVal) : "-- p/10h";

				// Right-aligned effectiveness rectangle (standard #2c261d at min -> pure white at max)
				double effT = (hasEff && effSpan > 0.0)
					? Math.max(0.0, Math.min(1.0, (effVal - minEff) / effSpan))
					: (hasEff ? 0.5 : 0.0);
				Color basePill = new Color(0x2c, 0x26, 0x1d);
				Color pillBg = new Color(
					(int) Math.round(basePill.getRed() + (255 - basePill.getRed()) * effT),
					(int) Math.round(basePill.getGreen() + (255 - basePill.getGreen()) * effT),
					(int) Math.round(basePill.getBlue() + (255 - basePill.getBlue()) * effT)
				);
				Color pillBorder = new Color(
					(int) Math.round(0x4a + (0xd8 - 0x4a) * effT),
					(int) Math.round(0x40 + (0xd8 - 0x40) * effT),
					(int) Math.round(0x33 + (0xd8 - 0x33) * effT)
				);
				int pillW = fm.stringWidth(effStr) + 8;
				int pillH = 15;
				int pillX = tw - pillW - 3;
				int pillY = y + 4;
				g.setColor(pillBg);
				g.fillRect(pillX, pillY, pillW, pillH);
				g.setColor(pillBorder);
				g.drawRect(pillX, pillY, pillW - 1, pillH - 1);

				double pillLum = 0.299 * pillBg.getRed() + 0.587 * pillBg.getGreen() + 0.114 * pillBg.getBlue();
				if (pillLum > 135.0)
				{
					g.setColor(new Color(0x14, 0x11, 0x0d));
					g.drawString(effStr, pillX + 4, textY - 1);
				}
				else
				{
					g.setColor(Color.BLACK);
					g.drawString(effStr, pillX + 5, textY);
					g.setColor(new Color(0xe2, 0xd9, 0xc8));
					g.drawString(effStr, pillX + 4, textY - 1);
				}
				int pctX = pillX;

				// Left: Raid #KC + Date (or Item short tag on purple/yellow tile)
				String leftLabel;
				if (purple)
				{
					RaidUniqueRegistry.UniqueMeta um = r.getItemId() > 0
						? RaidUniqueRegistry.lookupById(r.getItemId())
						: RaidUniqueRegistry.lookup(r.getItemName());
					String shortItem = um != null ? um.shortName : r.getItemName();
					if (r.isMine())
					{
						leftLabel = shortItem + " | " + dateStr;
					}
					else
					{
						String rawWho = r.getRecipient() == null ? "" : r.getRecipient().replace('\u00A0', ' ').trim();
						String who = rawWho.isEmpty() ? "Team" : rawWho;
						if (who.contains(" "))
						{
							who = who.substring(0, who.indexOf(' '));
						}
						leftLabel = shortItem + " (" + who + ") | " + dateStr;
					}
				}
				else
				{
					String kcOnly = r.getGameKc() > 0 ? String.valueOf(r.getGameKc()) : raidTag;
					leftLabel = kcOnly + " | " + dateStr;
				}

				// Truncate cleanly with ellipsis if narrow
				int maxLeftW = Math.max(30, pctX - leftX - 5);
				if (fm.stringWidth(leftLabel) > maxLeftW)
				{
					while (leftLabel.length() > 4 && fm.stringWidth(leftLabel + "..") > maxLeftW)
					{
						leftLabel = leftLabel.substring(0, leftLabel.length() - 1);
					}
					leftLabel = leftLabel + "..";
				}

				g.setColor(Color.BLACK);
				g.drawString(leftLabel, leftX + 1, textY + 1);
				g.setColor(purple
					? (r.isMine() ? Color.WHITE : new Color(0xfe, 0xf0, 0x8a))
					: new Color(0xa8, 0x9f, 0x91));
				g.drawString(leftLabel, leftX, textY);

				// Compact inline details when expanded
				if (expanded)
				{
					int sepY = y + TILE_HEIGHT;
					g.setColor(purple ? new Color(0xff, 0xff, 0xff, 45) : new Color(0x4a, 0x40, 0x33));
					g.drawLine(7, sepY, tw - 4, sepY);

					int dx = 8;
					int maxDetailW = Math.max(40, tw - 12);
					Color labelCol = purple ? new Color(0xf3, 0xe8, 0xff) : new Color(0xc9, 0xbf, 0xad);
					Color dimCol = purple ? new Color(0xe9, 0xd5, 0xff) : new Color(0x9e, 0x95, 0x85);

					String line1 = truncate(
						fm,
						formatTimeHm(r.getTimestampMs()) + " | Dur: " + formatDuration(r.getDurationSec()),
						maxDetailW
					);

					List<String> players = r.getPlayers();
					String partyStr;
					if (players != null && !players.isEmpty())
					{
						partyStr = Math.max(r.getTeamSize(), players.size()) + "p: " + String.join(", ", players);
					}
					else
					{
						partyStr = Math.max(1, r.getTeamSize()) + "-man";
					}
					String line2 = truncate(fm, partyStr, maxDetailW);

					String ptsPart = (r.getPersonalPoints() > 0 && r.getTeamPoints() > 0)
						? (" " + r.getPersonalPoints() + "/" + r.getTeamPoints())
						: "";
					String line3 = truncate(
						fm,
						String.format(
							Locale.US,
							"P:%.2f%% T:%.2f%%%s",
							r.getEffectivePersonalProb() * 100.0,
							r.getEffectiveTeamProb() * 100.0,
							ptsPart
						),
						maxDetailW
					);

					String line4;
					Color line4Col;
					if (purple)
					{
						RaidUniqueRegistry.UniqueMeta dropMeta = r.getItemId() > 0
							? RaidUniqueRegistry.lookupById(r.getItemId())
							: RaidUniqueRegistry.lookup(r.getItemName());
						String dropName = dropMeta != null ? dropMeta.shortName : r.getItemName();
						String rawWho = r.getRecipient() == null ? "" : r.getRecipient().replace('\u00A0', ' ').trim();
						String who = r.isMine() ? "Me" : (rawWho.isEmpty() ? "Team" : rawWho);
						line4 = truncate(fm, dropName + " (" + who + ")", maxDetailW);
						line4Col = r.isMine() ? new Color(0xe9, 0xd5, 0xff) : new Color(0xfe, 0xf0, 0x8a);
					}
					else
					{
						line4 = "White light (no purple)";
						line4Col = dimCol;
					}

					String[] lines = {line1, line2, line3, line4};
					Color[] cols = {labelCol, dimCol, labelCol, line4Col};
					for (int li = 0; li < lines.length; li++)
					{
						int ly = sepY + 12 + li * 13;
						g.setColor(Color.BLACK);
						g.drawString(lines[li], dx + 1, ly + 1);
						g.setColor(cols[li]);
						g.drawString(lines[li], dx, ly);
					}
				}
			}
		}
	}
}

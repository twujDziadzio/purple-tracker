<p align="center">
  <img src="icon.png" width="84" alt="Raid Purple Timeline icon" />
</p>

<h1 align="center">Raid Purple Timeline</h1>

<p align="center">
  RuneLite plugin for <b>CoX / CM</b>, <b>ToB / HM</b>, <b>ToA</b>, and <b>TFA</b> — purple timeline, exact purple %, <b>p/10h</b> effectiveness, mid-P luck percentiles, Collection Log estimates, and optional opt-in group leaderboards.
</p>

---

## Dashboard Overview (`My Raids`)

![My Raids Dashboard Overview](docs/overview_my_raids.png)

---

## Effectiveness (`p/10h`) & Sidebar

![Effectiveness and Sidebar Guide](docs/effectiveness_sidebar.png)

---

## Compact Hover Tooltip

![Ultra-Compact Dot Hover Tooltip](docs/hover_tooltip.png)

---

## Clan View & Shared Drops

![Clan View Overview](docs/clan_view.png)

---

## How Numbers Are Calculated

### Probability & Mid-P Luck Percentile
- **Expected purples (all-time KC):**
  $$\text{exp} = \sum_{\text{live raids}} p_i + (\text{all-time KC} - N_{\text{live}}) \times \bar{p}_{\text{live}}$$
  Until at least 1 live raid is tracked for a raid type, expected shows **`N/A`**.
- **Effectiveness (`p/10h`):**
  $$\text{p/10h} = p \times \frac{36000}{\text{durationSeconds}}$$
  Sidebar pills scale dynamically from **`#2c261d`** (minimum in list) to **pure white** (maximum in list), switching text color automatically for contrast.
- **Luck percentile (Poisson-Binomial mid-P):**
  $$\text{mid-P} = 100 \times \left(P(X < k) + 0.5 \cdot P(X = k)\right)$$
  `50th pct.` = on rate · `< 50th` = dry · `> 50th` = lucky.
- **Collection Log `Full Clog: ~KC`:** Weighted Coupon Collector inclusion-exclusion estimate using your live average personal rate and missing unique drop weights.

### Per-Raid Purple %

| Raid | Data Source | Formula |
| :--- | :--- | :--- |
| **CoX / CM** | End-of-raid chat points | `8,676 pts = 1%`, capped at `570,000 pts` (`65.70%`) per roll, up to 6 rolls; scaled by `personal / total`. |
| **ToA** | `tombs-of-amascut` `PluginMessage` + RL `Varbit 14380` | Two-stage diminishing returns above RL 310 & 430, capped at `55%` team; scaled by point share. |
| **ToB / HM** | Raid `Varbits` (`6440`, `6442–6446`) + deaths | `11%` (Normal) / `13%` (HM) base; pool `18N + 14`, `-4` per death (min 0). |
| **TFA** | `the-fractured-archive` `PluginMessage` + `Varbits 16388–16394` | Team scaled to `700 pts` (`8%` max); personal scaled by point share. |

### How Clan View Works
1. Enter a shared **`Group Join Phrase`** in plugin settings (optional, **100% opt-in**).
2. Each member uploads their **all-time raid KC**, **Collection Log unique quantities**, and **tracked live raids**.
3. **Expected Clan Purples** avoids double-counting party team chances by summing per member:
   $$\text{exp}_{\text{clan}} = \sum_m \text{KC}_m \times \bar{p}_m$$
4. **`Avg (w)`** is the KC-weighted mean personal purple rate:
   $$\bar{p}_w = \frac{\sum_m \text{KC}_m \times \bar{p}_m}{\sum_m \text{KC}_m}$$
5. **`Rankings`** sorts members by **Most Purples** (left) and **Luckiest mid-P percentile** (right).

---

## Settings & Privacy

| Setting | Description |
| :--- | :--- |
| **Entrance Hover Graph** | Toggle the top-left timeline overlay on raid entrance hover. |
| **Group Join Phrase** | Optional shared code for `Clan View` & `Rankings`. Leave blank for **100% local mode**. |

- **Blank phrase:** zero network requests — everything stays locally inside RuneLite's data folder.
- **With a phrase:** sends only the phrase, RSN, raid metadata, raid Clog quantities, and raid KC over HTTPS to `https://raid-purple-timeline-api.raid-purple-timeline.workers.dev` (Cloudflare Worker + D1; source in [`cloudflare/`](cloudflare/)). No passwords, credentials, or non-raid data are ever sent.

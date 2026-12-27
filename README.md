<p align="center">
  <img src="icon.png" width="84" alt="Raid Purple Timeline icon" />
</p>

<h1 align="center">Raid Purple Timeline</h1>

<p align="center">
  A RuneLite plugin for <b>Chambers of Xeric (CoX / CM)</b>, <b>Theatre of Blood (ToB / HM)</b>, <b>Tombs of Amascut (ToA)</b>, and <b>The Fractured Archive (TFA)</b> — purple timeline, exact purple %, <b>p/10h</b> effectiveness, mid-P luck percentiles, Collection Log (Clog) estimates, and optional opt-in group leaderboards.
</p>

---

## Quick Start

1. Open the **Raid Purple Timeline** icon on the RuneLite sidebar and click **`Open Graph Window (Pop-out)`** for the full interactive dashboard.
2. Hover any **Raid Entrance** in-game for the quick top-left timeline preview (toggleable in settings).
3. Open your **Collection Log** in-game once to sync historical uniques. Live raid tracking starts from install (no retroactive raid history).

> **Companion plugins:** **CoX / CM** and **ToB / HM** work standalone. For **ToA** and **TFA** (*The Fractured Archive*), also install their respective RuneLite Plugin Hub plugins (`tombs-of-amascut` / `the-fractured-archive`) so raid points are forwarded automatically.

---

## Dashboard Overview (`My Raids`)

![My Raids Dashboard Overview](docs/overview_my_raids.png)

---

## Effectiveness (`p/10h`) & Sidebar

The sidebar lists your tracked raids with **`All | TFA | CoX | ToA | ToB`** filters and a shaded **`p/10h`** box (*expected purples per 10 hours of raiding*):
- **Personal %** (e.g. `3.49%`): average personal purple chance per raid.
- **Raid duration** (e.g. `24m 12s`): average completion time.
- **Effectiveness** (e.g. `0.86 p/10h`): expected purples per 10 hours of raiding.

Each raid row's **`p/10h`** box scales smoothly from **dark** (lowest in your list) to **white** (highest in your list), with text switching automatically for readability. Click any row to expand full raid details.

![Effectiveness and Sidebar Guide](docs/effectiveness_sidebar.png)

---

## Compact Hover Tooltip

![Ultra-Compact Dot Hover Tooltip](docs/hover_tooltip.png)

---

## Clan View & Shared Drops

![Clan View Overview](docs/clan_view.png)

---

## How Numbers Are Calculated

- **`exp.` (Expected Purples):** Personal `MINE` sums every tracked live raid's exact chance (`p_i`) and projects the remaining historical KC at your live average personal rate (`p̄_live`). Until at least 1 live raid is tracked, it displays **`N/A`**. **`SEEN`** expected is tracked live raids only.

$$
\text{exp}_{\text{mine}} = \sum_{i=1}^{N_{\text{live}}} p_i + (\text{all-time KC} - N_{\text{live}}) \times \bar{p}_{\text{live}}
$$

- **Effectiveness (`p/10h`):** Expected purples per 10 hours of raiding, where `p` is personal purple probability (`0.0–1.0`). Summary values compute `avgProb × (36,000 / avgDurationSec)`. Sidebar boxes scale smoothly from **dark** (lowest in list) to **white** (highest in list), flipping text color automatically for readability.

$$
\text{p/10h} = p \times \frac{36,000}{\text{durationSeconds}}
$$

- **Luck Percentile (Poisson-Binomial mid-P):** Calculated **exactly the same way as the Collection Log luck plugin** (`50th pct.` is dead on rate, `< 50th` is dry, `> 50th` is lucky; `X` = random purple count, `k` = actual purples). Exact DP is used for `n <= 600`; larger `n` switches to Poisson / Normal CDF approximation.

$$
\text{mid-P} = 100 \times \left(P(X < k) + 0.5 \cdot P(X = k)\right)
$$

- **Collection Log `Full Clog: ~KC`:** Weighted Coupon Collector inclusion-exclusion estimate of **additional** raids remaining to finish every missing unique, using your live average personal purple rate and conditional drop weights.

### Per-Raid Purple %

| Raid | Data Source | Formula |
| :--- | :--- | :--- |
| **CoX / CM** | End-of-raid chat points | `8,676 pts = 1%`, capped at `570,000 pts` (`65.70%`) per roll, up to 6 rolls; `personal / total` share scales **each roll independently** (`1 - ∏(1 - share × qr)`). |
| **ToA** | `tombs-of-amascut` `PluginMessage` + RL `Varbit 14380` | Two-stage diminishing returns above RL `310` & `430` (capped at RL `550`), `55%` max team chance; personal scaled by point share. |
| **ToB / HM** | Raid `Varbits` (`6440`, `6442–6446`) + death tracking | `11%` (Normal) / `13%` (HM) base; pool `18N + 14`, `-4` per death (personal and teammate pools floored separately at `0`). |
| **TFA** | `the-fractured-archive` `PluginMessage` + `Varbits 16388–16394` | Points scaled against `700 pts` max team cap; base team rate scales by party size from **`5.88%`** (`1–2p`), **`8.00%`** (`3p`), up to **`13.33%`** (`8p`); personal scaled by point share. |

### How Clan View Works
1. Enter a shared **`Group Join Phrase`** in plugin settings (optional, **100% opt-in**).
2. Each member uploads their **all-time raid KC**, **Collection Log unique quantities**, and **tracked live raids**.
3. **Expected Clan Purples** avoids double-counting shared party chances by summing per member (if a member has `0` live raids tracked yet, their rate temporarily falls back to the group's average live personal rate):

$$
\text{exp}_{\text{clan}} = \sum_m \text{KC}_m \times \bar{p}_m
$$

4. **`Avg (w)`** is the KC-weighted mean personal purple rate across the group:

$$
\bar{p}_w = \frac{\sum_m \text{KC}_m \times \bar{p}_m}{\sum_m \text{KC}_m}
$$

5. **`Rankings`** sorts members by **Most Purples** (left) and **Luckiest mid-P percentile** (right).

---

## Settings & Privacy

| Setting | Default | Description |
| :--- | :---: | :--- |
| **Entrance Hover Graph** | `On` | Show the timeline preview overlay when hovering over a Raid Entrance. |
| **Group Join Phrase** | *(blank)* | Optional shared phrase for `Clan View` & `Rankings`. Leave blank for **100% local mode**. |

- **Blank phrase (default):** **zero network requests** are made. Local data is stored inside RuneLite's directory at `plugin-data/raid-purple-timeline/` (`raid_records_v2.json`, `clog_obtained_v2.json`).
- **When you enter a phrase:** the plugin sends the phrase, your RSN, raid metadata (`raidType`, `gameKc`, `timestampMs`, `teamSize`, `personalProb`, `teamProb`, `purpleDropped`, `itemId`, `itemName`, and **`recipientRsn`** when a purple drops), raid Clog item quantities, and all-time raid KC over HTTPS to `https://raid-purple-timeline-api.raid-purple-timeline.workers.dev` (Cloudflare Worker + D1; source in [`cloudflare/`](cloudflare/)).
- **Phrase safety:** group phrases have **no separate password** — anyone who knows or guesses a phrase can read and submit data to that group. Use a unique, non-sensitive phrase.
- **No passwords, Jagex credentials, emails, or non-raid data are ever sent.**
- **Stopping sharing:** clearing **`Group Join Phrase`** immediately stops future uploads and switches back to 100% local mode (note: it does not delete data already uploaded to the shared group).

---

## License

Released under the **BSD 2-Clause License** — see [`LICENSE`](LICENSE). Not affiliated with Jagex or RuneLite.

# Raid Purple Timeline

A RuneLite plugin that tracks Old School RuneScape raid completions and purple drops across **Chambers of Xeric (CoX & CM)**, **Theatre of Blood (ToB & HM)**, **Tombs of Amascut (ToA)**, and **The Fractured Archive (TFA)** — showing your cumulative KC timeline, exact purple chances, luck percentiles, Collection Log estimates, and optional group leaderboards.

---

## Features

- **Raid Entrance Hover Graph:** Hovering over any supported raid entrance displays a compact timeline overlay in the top-left corner using native OSRS pixel fonts.
- **Interactive Pop-Out Dashboard:** Open the full graph from the sidebar (`Open Graph Window (Pop-out)` or right-click the toolbar icon).
  - Cursor-anchored **scroll wheel zoom** and click-and-drag panning.
  - Switch between **`All Raids`**, **`CoX + CM`**, **`ToA`**, **`ToB`**, and **`TFA`**.
  - Switch between **`My Raids`**, **`Clan View`**, and **`Rankings`**.
- **Compact Expandable Sidebar History:** Thin raid history rows glow **purple** for your own drops and **gold/yellow** for teammate drops. Click any row to expand inline details (local time, duration, party members, personal/team `%`, points, and drop recipient).
- **Automatic Collection Log Sync:** Reads your raid uniques from the in-game Collection Log interface (`CS2 2731` / `4100`, ignoring POH Adventure Log views), built-in Loot Tracker data, and live chat notifications.
- **Optional Group Sync (`Clan View` & `Rankings`):** Share raid results, Collection Log unique counts, and all-time raid KC with friends using a shared **Group Join Phrase**.

---

## What Every Number Means & Where It Comes From

### 1. Header
- **`<KC> KC, <N> tracked`**
  - **`<KC>`** is your **all-time in-game killcount**, read from RuneLite's `killcount` RSProfile configuration (combining normal/challenge/entry/expert/hard modes for each raid).
  - **`<N> tracked`** is the number of raids recorded live since installing the plugin.
  - In **`Clan View`**, `<KC>` is the sum of every group member's synced all-time KC.

### 2. Personal Stats Box (`MY RAIDS`)
Two symmetric columns (**`MINE`** | **`SEEN`**) with **`Dry`** right-aligned in the top row of each column:
- **`MINE` — `X / Y exp. (±D)`**
  - **`X`**: Total raid purples you have obtained. Uses `max(all-time Collection Log quantity, live drops tracked)` so historical uniques already in your Collection Log are included.
  - **`Y exp.`**: Expected total purples across your all-time KC:
    $$\text{exp} = \sum_{\text{live raids}} p_i + (\text{all-time KC} - N_{\text{live}}) \times \bar{p}_{\text{live}}$$
    Until you complete at least 1 live raid for a raid type, this displays **`owned / N/A exp.`** rather than guessing a rate.
  - **`±D`**: Difference between obtained purples and expected purples (`actual - expected`). Green when ahead of rate, red when dry.
  - **`Dry: <KC> KC`** *(top-right)*: Number of **tracked live raids** completed since your last tracked personal purple drop.
  - **`Avg: X.XX% | 12m 12s`** *(footer)*: Mean **personal** purple chance across all **tracked live raids** (includes white-light raids, never only purples) alongside average raid duration.
- **`SEEN` — `X / Y exp. (±D)`**
  - Count of all purple chests seen during **tracked live raids** (personal + teammate), compared against expected team purples and team luck percentile.
  - **`Dry: <KC> KC`** *(top-right)*: Number of tracked live raids since any purple was seen.
  - **`Avg: X.XX%`** *(footer)*: Mean **team** purple chance across tracked live raids.
- **`Luck: <N>th pct.`**
  - **Poisson-Binomial mid-P percentile** across your raids:
    $$\text{mid-P} = 100 \times \left(P(X < k) + 0.5 \cdot P(X = k)\right)$$
  - This matches the convention commonly used by RuneLite/OSRS luck calculators: **50th percentile** is dead on rate, `<50th` is unlucky/dry, and `>50th` is lucky/spooned.

### 3. Bottom Collection Log Strip
- **`<Raid> Clog: A/B`**: Unique slots unlocked out of total raid uniques (e.g., `4/5` for TFA).
- **`Full Clog: ~<KC> KC`**: Estimated **additional** raids remaining to finish every missing unique, computed with the **Weighted Coupon Collector** inclusion-exclusion formula using your live average personal purple rate and each missing unique's conditional drop weight.
- **Per-Item Card:**
  - **Top-left (yellow):** Quantity owned (shown when `> 1`).
  - **Top-right (`X.X exp.`):** Expected copies at your all-time KC (`KC × avgPersonalProb × itemWeight`).
  - **Bottom status:** `OWNED` (green border) or `~<KC>` estimated remaining raids to roll that specific item (`1 / (avgPersonalProb × itemWeight)`).
  - **Bottom `%`:** Item-level **mid-P luck percentile** using your all-time KC and owned count.
- **`Clan Drops` (in `Clan View`):** Shows combined quantities across all group members plus the member who currently holds the most copies of that item.

### 4. Clan Stats Box (`CLAN VIEW`)
- **`CLAN PURPLES` — `X / Y exp. (±D)`**
  - **`X`**: Combined all-time purples from every group member's synced Collection Log (filtered to the active raid tab).
  - **`Y exp.`**: Sum of each member's expected purples using their **own KC and personal purple rate** (avoiding double-counting team probabilities across party members):
    $$\text{exp}_{\text{clan}} = \sum_{m} \text{KC}_m \times \bar{p}_{m}$$
    If a member has not yet tracked a live raid, their rate temporarily falls back to the group's tracked average personal rate.
- **`Avg (w): X.XX%`**: KC-weighted average **personal** purple chance per raid across the group:
  $$\bar{p}_{w} = \frac{\sum_{m} \text{KC}_m \times \bar{p}_{m}}{\sum_{m} \text{KC}_m}$$
- **`Clan Luck`**: Poisson-Binomial **mid-P** percentile using the group's weighted per-member raid distribution.
- **`Top:`**: Top 3 group members by total all-time purples for the selected raid tab.

### 5. Rankings Tab (`RANKINGS`)
- **`Most Purples`**: Sorted by total all-time purples (`PURPLES / EXP (KC)` and `DIFF`).
- **`Luckiest (Percentile)`**: Sorted by each member's **mid-P luck percentile** across their all-time KC and tracked personal rate.

---

## How Per-Raid Purple Chances Are Calculated

| Raid | Primary Data Source | Formula Summary |
| :--- | :--- | :--- |
| **CoX / CM** | End-of-raid chat (`Total points`, `Personal points`) | `8,676 pts = 1%`, capped at `570,000 pts` (`65.70%`) per roll, up to 6 rolls. Personal chance scales by `personal / total` share. |
| **ToA** | Companion plugin `tombs-of-amascut` (`PluginMessage`) + Raid Level `Varbit 14380` | Live two-stage diminishing-returns denominator above RL 310 & 430, capped at `55%` team chance. Personal chance scales by point share. |
| **ToB / HM** | Live raid `Varbits` (`6440`, `6442–6446`) + death tracking | `11%` base (Normal) / `13%` base (Hard Mode). Pool `= 18N + 14`, `-4` points per death (floored at 0). |
| **TFA** | Companion plugin `the-fractured-archive` (`PluginMessage`) + party `Varbits 16388–16394` | Points scaled against the 700-point team cap (`8%` max team purple chance), personal chance scaled by point share. |

---

## Configuration

Only **2 settings** are exposed:
1. **`Entrance Hover Graph`** — Enable or disable the top-left graph overlay when hovering raid entrances.
2. **`Group Join Phrase`** — Optional shared code to opt into **`Clan View`** and **`Rankings`**. Leave blank to keep all data 100% local.

---

## Privacy & External Network Disclosure

- **By default (when `Group Join Phrase` is empty):** Zero network requests are made. All raid history and Collection Log data stays strictly on your computer inside RuneLite's plugin data directory.
- **When you explicitly enter a `Group Join Phrase`:** The plugin sends the following data over HTTPS to the Raid Purple Timeline backend (`https://raid-purple-timeline-api.raid-purple-timeline.workers.dev`):
  - Your chosen group phrase
  - Your RSN
  - Completed raid metadata (`raid_type`, `game_kc`, `timestamp_ms`, `team_size`, `personal_prob`, `team_prob`, `purple_dropped`, `item_id`, `item_name`, `recipient_rsn`)
  - Your raid Collection Log unique IDs/quantities and all-time raid KC per raid type
- **No passwords, Jagex credentials, IP logs, or non-raid data are ever sent.**
- To stop sharing data at any time, clear the **`Group Join Phrase`** setting.

---

## Running in Developer Mode (Local Testing)

1. Run `2-Run-RuneLite-DevMode.bat` (or build with `./gradlew test jar writeLaunchArgs`).
2. Self-host your own optional group backend using the Cloudflare Worker & D1 files in `cloudflare/schema.sql` and `cloudflare/worker.js`.

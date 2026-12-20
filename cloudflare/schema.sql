-- Cloudflare D1 Schema for Raid Purple Timeline (Clan View + Rankings + Clan Clog + Clan KC)
-- Each player submits their own raid independently; UNIQUE index prevents duplicates during backfill/retries.

CREATE TABLE IF NOT EXISTS raids (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  clan_id TEXT NOT NULL,
  rsn TEXT NOT NULL,                    -- normalized player RSN who completed & submitted this raid
  raid_type TEXT NOT NULL,              -- 'COX' | 'TOA' | 'TOB' | 'TFA'
  game_kc INTEGER NOT NULL,
  timestamp_ms INTEGER NOT NULL,
  team_size INTEGER NOT NULL DEFAULT 1,
  personal_prob REAL NOT NULL,
  team_prob REAL NOT NULL,
  purple_dropped INTEGER NOT NULL DEFAULT 0,
  item_id INTEGER DEFAULT 0,
  item_name TEXT DEFAULT '',
  recipient_rsn TEXT DEFAULT ''         -- who actually received the purple (empty if no purple)
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_raids_unique_entry
  ON raids(clan_id, rsn, raid_type, game_kc);

CREATE INDEX IF NOT EXISTS idx_raids_clan_type_ts
  ON raids(clan_id, raid_type, timestamp_ms);

CREATE INDEX IF NOT EXISTS idx_raids_clan_rsn
  ON raids(clan_id, rsn);

-- Snapshot of each clan member's obtained raid Collection Log uniques
CREATE TABLE IF NOT EXISTS clan_clog (
  clan_id TEXT NOT NULL,
  rsn TEXT NOT NULL,
  item_id INTEGER NOT NULL,
  quantity INTEGER NOT NULL DEFAULT 1,
  PRIMARY KEY (clan_id, rsn, item_id)
);

-- Snapshot of each clan member's all-time raid killcount per raid type
CREATE TABLE IF NOT EXISTS clan_kc (
  clan_id TEXT NOT NULL,
  rsn TEXT NOT NULL,
  raid_type TEXT NOT NULL,
  kc INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (clan_id, rsn, raid_type)
);

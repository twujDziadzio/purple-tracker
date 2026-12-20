// Cloudflare Worker API for Raid Purple Timeline (D1 binding name: DB)
// Public multi-group model: NO global secret required!
// Hardened: numeric validation, RSN normalization, purple-only upgrades, monotonic Clog/KC maxima, no per-request DDL.

function safeNum(val, def = 0) {
  if (val === null || val === undefined || typeof val === "boolean" || typeof val === "object"
      || (typeof val === "string" && val.trim() === "")) {
    return def;
  }
  const n = Number(val);
  return Number.isFinite(n) ? n : def;
}

function normRsn(val) {
  return String(val || "")
    .replace(/[\u00A0_]/g, " ")
    .replace(/\s+/g, " ")
    .trim()
    .toLowerCase()
    .slice(0, 12)
    .trim();
}

async function parseJsonObject(request) {
  try {
    const body = await request.json();
    if (!body || typeof body !== "object" || Array.isArray(body)) {
      return null;
    }
    return body;
  } catch {
    return null;
  }
}

function normGroup(val) {
  return String(val || "").trim().slice(0, 48);
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const corsHeaders = {
      "Content-Type": "application/json",
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Headers": "Content-Type",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS"
    };

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders });
    }

    try {
      // 1. List distinct members in a Group Phrase (across raids, Clog, and KC tables)
      if (request.method === "GET" && url.pathname === "/api/group") {
        const groupCode = normGroup(url.searchParams.get("groupCode"));
        if (!groupCode) {
          return new Response(JSON.stringify({ memberCount: 0, members: [] }), { status: 200, headers: corsHeaders });
        }
        const { results } = await env.DB.prepare(
          `SELECT DISTINCT rsn FROM (
             SELECT rsn FROM raids WHERE clan_id = ?
             UNION
             SELECT rsn FROM clan_clog WHERE clan_id = ?
             UNION
             SELECT rsn FROM clan_kc WHERE clan_id = ?
           ) WHERE rsn != '' ORDER BY LOWER(rsn) ASC LIMIT 50`
        ).bind(groupCode, groupCode, groupCode).all();
        const members = (results || []).map(r => r.rsn);
        return new Response(JSON.stringify({ groupCode, memberCount: members.length, members }), { status: 200, headers: corsHeaders });
      }

      // Idempotent insert that ONLY upgrades white-light -> purple (never downgrades a purple!)
      const prepareUpsert = (groupCode, rsn, body) => {
        const raidType = String(body.raidType || "TFA").toUpperCase();
        if (!["COX", "TOA", "TOB", "TFA"].includes(raidType)) {
          return null;
        }
        const gameKc = Math.max(0, Math.min(1000000, Math.floor(safeNum(body.gameKc, 0))));
        if (gameKc <= 0) {
          return null;
        }
        const timestampMs = Math.max(0, Math.floor(safeNum(body.timestampMs, Date.now())));
        const teamSize = Math.max(1, Math.min(8, Math.floor(safeNum(body.teamSize, 1))));
        const personalProb = Math.max(0, Math.min(1, safeNum(body.personalProb, 0)));
        const teamProb = Math.max(0, Math.min(1, safeNum(body.teamProb, 0)));
        const purpleDropped = body.purpleDropped ? 1 : 0;
        const itemId = Math.max(0, Math.floor(safeNum(body.itemId, 0)));
        const itemName = String(body.itemName || "").trim().slice(0, 64);
        const recipientRsn = normRsn(body.recipientRsn || "");

        return env.DB.prepare(
          `INSERT INTO raids (clan_id, rsn, raid_type, game_kc, timestamp_ms, team_size, personal_prob, team_prob, purple_dropped, item_id, item_name, recipient_rsn)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
           ON CONFLICT(clan_id, rsn, raid_type, game_kc) DO UPDATE SET
             purple_dropped = CASE WHEN excluded.purple_dropped = 1 THEN 1 ELSE raids.purple_dropped END,
             item_id = CASE WHEN excluded.purple_dropped = 1 AND excluded.item_id > 0 THEN excluded.item_id ELSE raids.item_id END,
             item_name = CASE WHEN excluded.purple_dropped = 1 AND excluded.item_name != '' THEN excluded.item_name ELSE raids.item_name END,
             recipient_rsn = CASE WHEN excluded.purple_dropped = 1 AND excluded.recipient_rsn != '' THEN excluded.recipient_rsn ELSE raids.recipient_rsn END,
             team_size = CASE WHEN excluded.team_size > raids.team_size THEN excluded.team_size ELSE raids.team_size END,
             personal_prob = CASE WHEN excluded.personal_prob > 0 THEN excluded.personal_prob ELSE raids.personal_prob END,
             team_prob = CASE WHEN excluded.team_prob > 0 THEN excluded.team_prob ELSE raids.team_prob END`
        ).bind(groupCode, rsn, raidType, gameKc, timestampMs, teamSize, personalProb, teamProb, purpleDropped, itemId, itemName, recipientRsn);
      };

      // 2. Submit a single completed raid (safe upsert)
      if (request.method === "POST" && url.pathname === "/api/event") {
        const body = await parseJsonObject(request);
        if (!body) {
          return new Response(JSON.stringify({ error: "Invalid JSON body" }), { status: 400, headers: corsHeaders });
        }
        const groupCode = normGroup(body.groupCode || body.clanId);
        const rsn = normRsn(body.rsn);
        if (!groupCode || !rsn) {
          return new Response(JSON.stringify({ error: "Missing groupCode or rsn" }), { status: 400, headers: corsHeaders });
        }
        const stmt = prepareUpsert(groupCode, rsn, body);
        if (!stmt) {
          return new Response(JSON.stringify({ error: "Invalid raidType or gameKc" }), { status: 400, headers: corsHeaders });
        }
        await stmt.run();
        return new Response(JSON.stringify({ ok: true }), { status: 201, headers: corsHeaders });
      }

      // 3. Batch backfill endpoint (chunked up to 200 per request)
      if (request.method === "POST" && url.pathname === "/api/events") {
        const body = await parseJsonObject(request);
        if (!body) {
          return new Response(JSON.stringify({ error: "Invalid JSON body" }), { status: 400, headers: corsHeaders });
        }
        const groupCode = normGroup(body.groupCode || body.clanId);
        const rsn = normRsn(body.rsn);
        const events = Array.isArray(body.events) ? body.events.slice(0, 200) : [];
        if (!groupCode || !rsn) {
          return new Response(JSON.stringify({ error: "Missing groupCode or rsn" }), { status: 400, headers: corsHeaders });
        }
        const stmts = [];
        for (const ev of events) {
          if (!ev || typeof ev !== "object") continue;
          const s = prepareUpsert(groupCode, rsn, ev);
          if (s) stmts.push(s);
        }
        if (stmts.length > 0) {
          await env.DB.batch(stmts);
        }
        return new Response(JSON.stringify({ ok: true, submitted: stmts.length }), { status: 201, headers: corsHeaders });
      }

      // 4. Fetch raids for a Group Phrase (bounded to latest 2000 rows)
      if (request.method === "GET" && url.pathname === "/api/clan") {
        const groupCode = normGroup(url.searchParams.get("groupCode") || url.searchParams.get("clanId"));
        if (!groupCode) {
          return new Response(JSON.stringify({ raids: [] }), { status: 200, headers: corsHeaders });
        }
        const raid = String(url.searchParams.get("raid") || "ALL").toUpperCase();
        const since = Math.max(0, Math.floor(safeNum(url.searchParams.get("since"), 0)));

        let stmt;
        if (raid === "ALL") {
          stmt = env.DB.prepare(
            `SELECT * FROM (
               SELECT * FROM raids WHERE clan_id = ? AND timestamp_ms >= ? ORDER BY timestamp_ms DESC LIMIT 2000
             ) ORDER BY timestamp_ms ASC, game_kc ASC`
          ).bind(groupCode, since);
        } else if (["COX", "TOA", "TOB", "TFA"].includes(raid)) {
          stmt = env.DB.prepare(
            `SELECT * FROM (
               SELECT * FROM raids WHERE clan_id = ? AND raid_type = ? AND timestamp_ms >= ? ORDER BY timestamp_ms DESC LIMIT 2000
             ) ORDER BY timestamp_ms ASC, game_kc ASC`
          ).bind(groupCode, raid, since);
        } else {
          return new Response(JSON.stringify({ raids: [] }), { status: 200, headers: corsHeaders });
        }
        const { results } = await stmt.all();
        return new Response(JSON.stringify({ raids: results || [] }), { status: 200, headers: corsHeaders });
      }

      // 5. Upsert a player's raid Collection Log snapshot + all-time KC (monotonic MAX so stale clients never downgrade!)
      if (request.method === "POST" && url.pathname === "/api/clog") {
        const body = await parseJsonObject(request);
        if (!body) {
          return new Response(JSON.stringify({ error: "Invalid JSON body" }), { status: 400, headers: corsHeaders });
        }
        const groupCode = normGroup(body.groupCode);
        const rsn = normRsn(body.rsn);
        const items = Array.isArray(body.items) ? body.items.slice(0, 100) : [];
        const kcMap = (body.kc && typeof body.kc === "object") ? body.kc : {};
        if (!groupCode || !rsn) {
          return new Response(JSON.stringify({ error: "Missing groupCode or rsn" }), { status: 400, headers: corsHeaders });
        }
        const stmts = [];
        for (const it of items) {
          if (!it || typeof it !== "object") continue;
          const itemId = Math.max(0, Math.floor(safeNum(it.itemId, 0)));
          const qty = Math.max(0, Math.min(9999, Math.floor(safeNum(it.qty, 0))));
          if (itemId <= 0 || qty <= 0) continue;
          stmts.push(
            env.DB.prepare(
              `INSERT INTO clan_clog (clan_id, rsn, item_id, quantity)
               VALUES (?, ?, ?, ?)
               ON CONFLICT(clan_id, rsn, item_id) DO UPDATE SET quantity = MAX(clan_clog.quantity, excluded.quantity)`
            ).bind(groupCode, rsn, itemId, qty)
          );
        }
        for (const rt of ["COX", "TOA", "TOB", "TFA"]) {
          const kc = Math.max(0, Math.min(1000000, Math.floor(safeNum(kcMap[rt], 0))));
          if (kc <= 0) continue;
          stmts.push(
            env.DB.prepare(
              `INSERT INTO clan_kc (clan_id, rsn, raid_type, kc)
               VALUES (?, ?, ?, ?)
               ON CONFLICT(clan_id, rsn, raid_type) DO UPDATE SET kc = MAX(clan_kc.kc, excluded.kc)`
            ).bind(groupCode, rsn, rt, kc)
          );
        }
        if (stmts.length > 0) {
          await env.DB.batch(stmts);
        }
        return new Response(JSON.stringify({ ok: true, synced: stmts.length }), { status: 200, headers: corsHeaders });
      }

      // 6. Fetch aggregated clan Collection Log items + per-member all-time KC
      if (request.method === "GET" && url.pathname === "/api/clog") {
        const groupCode = normGroup(url.searchParams.get("groupCode"));
        if (!groupCode) {
          return new Response(JSON.stringify({ items: [], kc: [] }), { status: 200, headers: corsHeaders });
        }
        const { results } = await env.DB.prepare(
          `SELECT rsn, item_id, quantity FROM clan_clog WHERE clan_id = ?`
        ).bind(groupCode).all();
        const kcRes = await env.DB.prepare(
          `SELECT rsn, raid_type, kc FROM clan_kc WHERE clan_id = ?`
        ).bind(groupCode).all();
        return new Response(JSON.stringify({ items: results || [], kc: kcRes.results || [] }), { status: 200, headers: corsHeaders });
      }

      return new Response(JSON.stringify({ error: "Not found" }), { status: 404, headers: corsHeaders });
    } catch (err) {
      return new Response(JSON.stringify({ error: "Internal server error" }), { status: 500, headers: corsHeaders });
    }
  }
};

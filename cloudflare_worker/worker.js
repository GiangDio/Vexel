/**
 * Vexel Telegram Bot 24/7 Cloudflare Worker (Open-Source Template)
 *
 * Configure secrets via `wrangler secret put`:
 *   - TG_BOT_TOKEN
 *   - OWNER_CHAT_ID
 *   - NTFY_CHAT_INBOX
 *   - NTFY_REPLY_PREFIX (optional, defaults to https://ntfy.sh/vexel_reply_)
 * Bind a KV namespace named `STATS_KV` for /stats and persistent /chat mode.
 */

const CHAT_MODE_KEY = "cfg:chat_mode";

const EQ_CORS_HEADERS = {
  "Content-Type": "application/json; charset=utf-8",
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
};

const CURATED_EQ_PROFILES = [
  {
    id: "seed_vivo_x200_warm",
    name: "Trầm sâu êm tai",
    brand: "vivo",
    author: "Vexel",
    mode: "beta",
    code: "VXEQ1-_gQFAgEDAgEDAv8A",
    note: "Giữ tiếng trống chắc và giọng hát ấm, mở to ít rè.",
    votes: 18,
    ts: 1797200000,
    seed: true,
  },
  {
    id: "seed_iqoo_z10_balance",
    name: "Trống căng rõ lời",
    brand: "vivo",
    author: "Vexel",
    mode: "prev",
    code: "VXEQ1-AgMCAQMFBAICAQD-",
    note: "Cân đều hai loa, nghe nhạc và xem phim rõ lời.",
    votes: 15,
    ts: 1797190000,
    seed: true,
  },
  {
    id: "seed_xiaomi_mi10s_punch",
    name: "Nhạc sôi động",
    brand: "xiaomi",
    author: "Vexel",
    mode: "mi10s",
    code: "VXEQ1-BgcFAQACAwQFBP8A",
    note: "Tiếng trầm chắc và sáng rõ cho loa kép.",
    votes: 14,
    ts: 1797180000,
    seed: true,
  },
  {
    id: "seed_oppo_find_vocal",
    name: "Giọng hát trong trẻo",
    brand: "oppo",
    author: "Vexel",
    mode: "smooth",
    code: "VXEQ1-_v8AAgUHBgMCAQAA",
    note: "Tập trung giọng hát tự nhiên, mở loa lớn không chói.",
    votes: 11,
    ts: 1797170000,
    seed: true,
  },
  {
    id: "seed_samsung_s24_bright",
    name: "Xem phim sáng rõ",
    brand: "samsung",
    author: "Vexel",
    mode: "smooth",
    code: "VXEQ1-BAQCAQMEBQYFBP8A",
    note: "Tăng nhẹ trầm sâu và độ rõ lời thoại.",
    votes: 9,
    ts: 1797160000,
    seed: true,
  },
];

function normalizeBrand(raw) {
  const b = String(raw || "").trim().toLowerCase();
  if (!b) return "other";
  if (b.includes("vivo") || b.includes("iqoo")) return "vivo";
  if (b.includes("xiaomi") || b.includes("redmi") || b.includes("poco")) return "xiaomi";
  if (b.includes("oppo") || b.includes("oneplus") || b.includes("realme")) return "oppo";
  if (b.includes("samsung")) return "samsung";
  if (b.includes("honor") || b.includes("huawei")) return "honor";
  if (b.includes("google") || b.includes("pixel")) return "google";
  if (b.includes("sony")) return "sony";
  if (b.includes("asus") || b.includes("rog")) return "asus";
  return b.slice(0, 20);
}

function jsonResp(obj, status = 200) {
  return new Response(JSON.stringify(obj), {
    status,
    headers: {
      ...EQ_CORS_HEADERS,
      "Cache-Control": "no-store",
    },
  });
}

async function listAllKeys(kv, prefix, maxPages = 12) {
  const out = [];
  let cursor = undefined;
  let guard = 0;
  do {
    const page = await kv.list({ prefix, cursor });
    for (const k of page.keys) out.push(k);
    cursor = page.list_complete ? undefined : page.cursor;
    guard++;
  } while (cursor && guard < maxPages);
  return out;
}

function isAdminValid(env, rawKey) {
  const expected = String(env.ADMIN_KEY || "").trim();
  const given = String(rawKey || "").trim();
  if (!expected || expected.length < 8 || given.length !== expected.length) return false;
  let diff = 0;
  for (let i = 0; i < expected.length; i++) {
    diff |= expected.charCodeAt(i) ^ given.charCodeAt(i);
  }
  return diff === 0;
}

async function handleEqList(request, env) {
  const url = new URL(request.url);
  const q = (url.searchParams.get("q") || "").trim().toLowerCase();
  const brandFilter = (url.searchParams.get("brand") || "").trim().toLowerCase();
  const modeFilter = (url.searchParams.get("mode") || "").trim().toLowerCase();
  const devId = (url.searchParams.get("devId") || "").trim().toUpperCase();

  const items = [];
  if (env.STATS_KV) {
    const [voteKeys, cmtKeys, eqKeys, pinKeys, hiddenKeys, overrideKeys] = await Promise.all([
      listAllKeys(env.STATS_KV, "eqvote:", 15),
      listAllKeys(env.STATS_KV, "eqcmt:", 15),
      listAllKeys(env.STATS_KV, "eq:", 10),
      listAllKeys(env.STATS_KV, "eqpin:", 5),
      listAllKeys(env.STATS_KV, "eqhidden:", 5),
      listAllKeys(env.STATS_KV, "eqvoverride:", 5),
    ]);

    const voteCounts = {};
    const likedSet = new Set();
    for (const k of voteKeys) {
      const rest = k.name.slice("eqvote:".length);
      const lastColon = rest.lastIndexOf(":");
      if (lastColon <= 0) continue;
      const eid = rest.slice(0, lastColon);
      const vid = rest.slice(lastColon + 1).toUpperCase();
      voteCounts[eid] = (voteCounts[eid] || 0) + 1;
      if (devId && vid === devId) likedSet.add(eid);
    }

    const commentCounts = {};
    for (const k of cmtKeys) {
      const rest = k.name.slice("eqcmt:".length);
      const firstColon = rest.indexOf(":");
      if (firstColon <= 0) continue;
      const eid = rest.slice(0, firstColon);
      commentCounts[eid] = (commentCounts[eid] || 0) + 1;
    }

    const pinMap = {};
    for (const k of pinKeys) {
      pinMap[k.name.slice("eqpin:".length)] = Number(k.metadata?.ts || 1);
    }

    const hiddenSet = new Set();
    for (const k of hiddenKeys) {
      hiddenSet.add(k.name.slice("eqhidden:".length));
    }

    const overrideMap = {};
    for (const k of overrideKeys) {
      if (k.metadata && k.metadata.base !== undefined) {
        overrideMap[k.name.slice("eqvoverride:".length)] = Number(k.metadata.base);
      }
    }

    for (const s of CURATED_EQ_PROFILES) {
      if (hiddenSet.has(s.id)) continue;
      const liveVotes = voteCounts[s.id] || 0;
      const baseVotes = overrideMap[s.id] !== undefined ? overrideMap[s.id] : s.votes;
      items.push({
        id: s.id,
        name: s.name,
        brand: normalizeBrand(s.brand),
        author: s.author,
        mode: s.mode,
        code: s.code,
        note: s.note,
        votes: Math.max(0, baseVotes + liveVotes),
        liked: likedSet.has(s.id),
        comments: commentCounts[s.id] || 0,
        pinned: Boolean(pinMap[s.id]),
        pinTs: pinMap[s.id] || 0,
        ts: s.ts,
        seed: true,
      });
    }

    for (const k of eqKeys) {
      const m = k.metadata || {};
      if (!m.code || !m.name) continue;
      const eid = k.name.slice(3);
      if (hiddenSet.has(eid)) continue;
      const modeRaw = String(m.mode || "prev").trim().toLowerCase();
      const mode = ["prev", "beta", "mi10s", "smooth"].includes(modeRaw) ? modeRaw : "prev";
      const liveVotes = voteCounts[eid] !== undefined ? voteCounts[eid] : Number(m.votes || 0);
      const totalVotes = overrideMap[eid] !== undefined
        ? Math.max(0, overrideMap[eid] + (voteCounts[eid] || 0))
        : liveVotes;
      items.push({
        id: eid,
        name: String(m.name),
        brand: normalizeBrand(m.brand || m.device || "other"),
        author: String(m.author || "Người dùng"),
        mode,
        code: String(m.code),
        note: String(m.note || ""),
        votes: totalVotes,
        liked: likedSet.has(eid),
        comments: commentCounts[eid] || 0,
        pinned: Boolean(pinMap[eid]),
        pinTs: pinMap[eid] || 0,
        ts: Number(m.ts || 0),
        seed: false,
      });
    }
  } else {
    for (const s of CURATED_EQ_PROFILES) {
      items.push({ ...s, liked: false, comments: 0, pinned: false, pinTs: 0 });
    }
  }

  const normBrandFilter = brandFilter && brandFilter !== "all" ? normalizeBrand(brandFilter) : "";
  const filtered = items.filter((it) => {
    if (normBrandFilter && it.brand !== normBrandFilter) return false;
    if (modeFilter && modeFilter !== "all" && it.mode !== modeFilter) return false;
    if (q) {
      const hay = `${it.name} ${it.brand} ${it.author} ${it.note} ${it.mode}`.toLowerCase();
      if (!hay.includes(q)) return false;
    }
    return true;
  });

  filtered.sort((a, b) => (Number(b.pinned) - Number(a.pinned)) || (b.pinTs - a.pinTs) || (b.votes - a.votes) || (b.ts - a.ts));
  return jsonResp({ ok: true, items: filtered.slice(0, 60) });
}

async function handleEqSubmit(request, env) {
  if (!env.STATS_KV) return jsonResp({ ok: false, error: "KV unavailable" }, 503);
  let body;
  try {
    body = await request.json();
  } catch {
    return jsonResp({ ok: false, error: "Invalid JSON" }, 400);
  }

  const name = String(body.name || "").trim().slice(0, 32);
  const brand = normalizeBrand(body.brand || body.device || "other");
  const author = String(body.author || "Người dùng").trim().slice(0, 24) || "Người dùng";
  const modeRaw = String(body.mode || "prev").trim().toLowerCase();
  const mode = ["prev", "beta", "mi10s", "smooth"].includes(modeRaw) ? modeRaw : "prev";
  const code = String(body.code || "").trim();
  const note = String(body.note || "").trim().slice(0, 100);
  const devId = String(body.devId || "").trim().toUpperCase();

  if (name.length < 2) {
    return jsonResp({ ok: false, error: "Vui lòng nhập tên cấu hình" }, 400);
  }
  if (!/^VXEQ1-[A-Za-z0-9_-]{12,32}$/.test(code)) {
    return jsonResp({ ok: false, error: "Mã EQ không hợp lệ" }, 400);
  }
  if (!/^VX-[A-Z0-9]{4,12}$/.test(devId)) {
    return jsonResp({ ok: false, error: "Thiếu mã thiết bị hợp lệ" }, 400);
  }

  // Rate limit: max 5 community EQ uploads per device per day
  const dayTag = new Date().toISOString().slice(0, 10).replace(/-/g, "");
  const rateKey = `eqrate:${devId}:${dayTag}`;
  const curCount = Number((await env.STATS_KV.get(rateKey)) || "0");
  if (curCount >= 5) {
    return jsonResp({ ok: false, error: "Bạn đã đăng tối đa 5 cấu hình trong hôm nay" }, 429);
  }

  const nowSec = Math.floor(Date.now() / 1000);
  const uid = `${nowSec.toString(36)}_${Math.random().toString(36).slice(2, 7)}`;
  const meta = { name, brand, author, mode, code, note, votes: 1, ts: nowSec };
  await Promise.all([
    env.STATS_KV.put(`eq:${uid}`, "1", { metadata: meta }),
    env.STATS_KV.put(`eqvote:${uid}:${devId}`, "1"),
    env.STATS_KV.put(rateKey, String(curCount + 1), { expirationTtl: 86400 }),
  ]);

  return jsonResp({ ok: true, item: { id: uid, ...meta, liked: true, comments: 0, seed: false } });
}

async function handleEqVote(request, env) {
  if (!env.STATS_KV) return jsonResp({ ok: false, error: "KV unavailable" }, 503);
  let body;
  try {
    body = await request.json();
  } catch {
    return jsonResp({ ok: false, error: "Invalid JSON" }, 400);
  }
  const eqId = String(body.eqId || "").trim().slice(0, 40);
  const devId = String(body.devId || "").trim().toUpperCase();
  if (!eqId || !/^VX-[A-Z0-9]{4,12}$/.test(devId)) {
    return jsonResp({ ok: false, error: "Tham số bình chọn không hợp lệ" }, 400);
  }

  const seed = CURATED_EQ_PROFILES.find((s) => s.id === eqId);
  if (!seed) {
    const entry = await env.STATS_KV.getWithMetadata(`eq:${eqId}`);
    if (!entry || !entry.metadata) {
      return jsonResp({ ok: false, error: "Không tìm thấy cấu hình" }, 404);
    }
  }

  const voteKey = `eqvote:${eqId}:${devId}`;
  const existing = await env.STATS_KV.get(voteKey);
  const liked = !existing;
  if (liked) {
    await env.STATS_KV.put(voteKey, "1");
  } else {
    await env.STATS_KV.delete(voteKey);
  }

  // Count exact votes from atomic eqvote:<eqId>:* keys (compensating for KV list eventual consistency)
  const [keys, overrideEntry] = await Promise.all([
    listAllKeys(env.STATS_KV, `eqvote:${eqId}:`, 10),
    env.STATS_KV.getWithMetadata(`eqvoverride:${eqId}`),
  ]);
  let count = keys.length;
  const listHasKey = keys.some((k) => k.name === voteKey);
  if (liked && !listHasKey) count += 1;
  if (!liked && listHasKey) count = Math.max(0, count - 1);

  const baseVotes = overrideEntry?.metadata?.base !== undefined
    ? Number(overrideEntry.metadata.base)
    : (seed ? seed.votes : 0);
  const totalVotes = Math.max(0, baseVotes + count);
  return jsonResp({ ok: true, liked, votes: totalVotes });
}

async function handleEqCommentsList(request, env) {
  if (!env.STATS_KV) return jsonResp({ ok: true, comments: [] });
  const url = new URL(request.url);
  const eqId = String(url.searchParams.get("eqId") || "").trim().slice(0, 40);
  const devId = String(url.searchParams.get("devId") || "").trim().toUpperCase();
  if (!eqId) return jsonResp({ ok: false, error: "Thiếu eqId" }, 400);

  const keys = await listAllKeys(env.STATS_KV, `eqcmt:${eqId}:`, 10);
  const comments = [];
  for (const k of keys) {
    const m = k.metadata || {};
    if (!m.text) continue;
    comments.push({
      id: k.name.slice(`eqcmt:${eqId}:`.length),
      author: String(m.author || "Người dùng"),
      brand: normalizeBrand(m.brand || "other"),
      model: String(m.model || ""),
      text: String(m.text),
      ts: Number(m.ts || 0),
      isOwner: Boolean(devId && m.devId && String(m.devId).toUpperCase() === devId),
    });
  }
  comments.sort((a, b) => b.ts - a.ts);
  return jsonResp({ ok: true, comments: comments.slice(0, 100) });
}

async function handleEqCommentPost(request, env) {
  if (!env.STATS_KV) return jsonResp({ ok: false, error: "KV unavailable" }, 503);
  let body;
  try {
    body = await request.json();
  } catch {
    return jsonResp({ ok: false, error: "Invalid JSON" }, 400);
  }
  const eqId = String(body.eqId || "").trim().slice(0, 40);
  const devId = String(body.devId || "").trim().toUpperCase();
  const author = String(body.author || "Người dùng").trim().slice(0, 24) || "Người dùng";
  const brand = normalizeBrand(body.brand || "other");
  const model = String(body.model || "").trim().slice(0, 48);
  const text = String(body.text || "").trim().slice(0, 240);

  if (!eqId || !/^VX-[A-Z0-9]{4,12}$/.test(devId)) {
    return jsonResp({ ok: false, error: "Thiếu thông tin thiết bị" }, 400);
  }
  if (text.length < 1) {
    return jsonResp({ ok: false, error: "Nội dung bình luận trống" }, 400);
  }

  const dayTag = new Date().toISOString().slice(0, 10).replace(/-/g, "");
  const rateKey = `eqcmtrate:${devId}:${dayTag}`;
  const curCount = Number((await env.STATS_KV.get(rateKey)) || "0");
  if (curCount >= 25) {
    return jsonResp({ ok: false, error: "Bạn đã bình luận quá nhiều trong hôm nay" }, 429);
  }

  const nowMs = Date.now();
  const nowSec = Math.floor(nowMs / 1000);
  const cid = `${nowMs}_${Math.random().toString(36).slice(2, 6)}`;
  const meta = { author, brand, model, text, ts: nowSec, devId };
  const cmtKey = `eqcmt:${eqId}:${cid}`;

  await Promise.all([
    env.STATS_KV.put(cmtKey, "1", { metadata: meta }),
    env.STATS_KV.put(rateKey, String(curCount + 1), { expirationTtl: 86400 }),
  ]);

  const keys = await listAllKeys(env.STATS_KV, `eqcmt:${eqId}:`, 10);
  let count = keys.length;
  if (!keys.some((k) => k.name === cmtKey)) count += 1;

  return jsonResp({
    ok: true,
    comment: { id: cid, author, brand, model, text, ts: nowSec, isOwner: true },
    comments: count,
  });
}

async function handleEqCommentDelete(request, env) {
  if (!env.STATS_KV) return jsonResp({ ok: false, error: "KV unavailable" }, 503);
  let body;
  try {
    body = await request.json();
  } catch {
    return jsonResp({ ok: false, error: "Invalid JSON" }, 400);
  }
  const eqId = String(body.eqId || "").trim().slice(0, 40);
  const commentId = String(body.commentId || "").trim().slice(0, 40);
  const devId = String(body.devId || "").trim().toUpperCase();
  const adminKey = String(body.adminKey || "").trim();

  if (!eqId || !commentId) {
    return jsonResp({ ok: false, error: "Thiếu thông tin bình luận" }, 400);
  }

  const cmtKey = `eqcmt:${eqId}:${commentId}`;
  const entry = await env.STATS_KV.getWithMetadata(cmtKey);
  if (!entry || !entry.metadata) {
    return jsonResp({ ok: false, error: "Không tìm thấy bình luận" }, 404);
  }

  const isOwner = Boolean(devId && entry.metadata.devId && String(entry.metadata.devId).toUpperCase() === devId);
  const isAdmin = isAdminValid(env, adminKey);
  if (!isOwner && !isAdmin) {
    return jsonResp({ ok: false, error: "Bạn không có quyền xóa bình luận này" }, 403);
  }

  await env.STATS_KV.delete(cmtKey);
  const keys = await listAllKeys(env.STATS_KV, `eqcmt:${eqId}:`, 10);
  let count = keys.length;
  if (keys.some((k) => k.name === cmtKey)) count = Math.max(0, count - 1);

  return jsonResp({ ok: true, comments: count });
}

async function handleAdminVerify(request, env) {
  let body;
  try {
    body = await request.json();
  } catch {
    return jsonResp({ ok: false, error: "Invalid JSON" }, 400);
  }
  if (!isAdminValid(env, body.adminKey)) {
    return jsonResp({ ok: false, error: "Sai mã quản trị" }, 403);
  }
  return jsonResp({ ok: true });
}

async function handleAdminDelete(request, env) {
  if (!env.STATS_KV) return jsonResp({ ok: false, error: "KV unavailable" }, 503);
  let body;
  try {
    body = await request.json();
  } catch {
    return jsonResp({ ok: false, error: "Invalid JSON" }, 400);
  }
  if (!isAdminValid(env, body.adminKey)) {
    return jsonResp({ ok: false, error: "Không có quyền quản trị" }, 403);
  }
  const eqId = String(body.eqId || "").trim().slice(0, 40);
  if (!eqId) return jsonResp({ ok: false, error: "Thiếu eqId" }, 400);

  const isSeed = CURATED_EQ_PROFILES.some((s) => s.id === eqId);
  if (isSeed) {
    await Promise.all([
      env.STATS_KV.put(`eqhidden:${eqId}`, "1"),
      env.STATS_KV.delete(`eqpin:${eqId}`),
    ]);
  } else {
    await Promise.all([
      env.STATS_KV.delete(`eq:${eqId}`),
      env.STATS_KV.delete(`eqpin:${eqId}`),
      env.STATS_KV.delete(`eqvoverride:${eqId}`),
    ]);
  }
  return jsonResp({ ok: true });
}

async function handleAdminPin(request, env) {
  if (!env.STATS_KV) return jsonResp({ ok: false, error: "KV unavailable" }, 503);
  let body;
  try {
    body = await request.json();
  } catch {
    return jsonResp({ ok: false, error: "Invalid JSON" }, 400);
  }
  if (!isAdminValid(env, body.adminKey)) {
    return jsonResp({ ok: false, error: "Không có quyền quản trị" }, 403);
  }
  const eqId = String(body.eqId || "").trim().slice(0, 40);
  if (!eqId) return jsonResp({ ok: false, error: "Thiếu eqId" }, 400);

  const pinKey = `eqpin:${eqId}`;
  const existing = await env.STATS_KV.get(pinKey);
  const pinned = !existing;
  if (pinned) {
    await env.STATS_KV.put(pinKey, "1", { metadata: { ts: Math.floor(Date.now() / 1000) } });
  } else {
    await env.STATS_KV.delete(pinKey);
  }
  return jsonResp({ ok: true, pinned });
}

async function handleAdminSetVotes(request, env) {
  if (!env.STATS_KV) return jsonResp({ ok: false, error: "KV unavailable" }, 503);
  let body;
  try {
    body = await request.json();
  } catch {
    return jsonResp({ ok: false, error: "Invalid JSON" }, 400);
  }
  if (!isAdminValid(env, body.adminKey)) {
    return jsonResp({ ok: false, error: "Không có quyền quản trị" }, 403);
  }
  const eqId = String(body.eqId || "").trim().slice(0, 40);
  const targetVotes = Math.max(0, Math.min(999999, Math.floor(Number(body.votes))));
  if (!eqId || Number.isNaN(targetVotes)) {
    return jsonResp({ ok: false, error: "Tham số không hợp lệ" }, 400);
  }

  const keys = await listAllKeys(env.STATS_KV, `eqvote:${eqId}:`, 10);
  const baseOffset = targetVotes - keys.length;
  await env.STATS_KV.put(`eqvoverride:${eqId}`, "1", { metadata: { base: baseOffset } });
  return jsonResp({ ok: true, votes: targetVotes });
}

async function tgApi(env, method, payload) {
  if (!env.TG_BOT_TOKEN) return { ok: false };
  const res = await fetch(`https://api.telegram.org/bot${env.TG_BOT_TOKEN}/${method}`, {
    method: "POST",
    headers: { "Content-Type": "application/json; charset=utf-8" },
    body: JSON.stringify(payload),
  });
  return res.json().catch(() => ({ ok: false }));
}

async function sendTg(env, text, replyMarkup = null) {
  if (!env.OWNER_CHAT_ID) return { ok: false };
  const payload = { chat_id: env.OWNER_CHAT_ID, text };
  if (replyMarkup) payload.reply_markup = replyMarkup;
  return tgApi(env, "sendMessage", payload);
}

async function sendDeviceReply(env, devCode, replyBody) {
  const devUpper = devCode.toUpperCase();
  const slug = devUpper.toLowerCase().replace(/-/g, "");
  const prefix = env.NTFY_REPLY_PREFIX || "https://ntfy.sh/vexel_reply_";
  const r = await fetch(`${prefix}${slug}`, {
    method: "POST",
    headers: { "Content-Type": "text/plain; charset=utf-8" },
    body: replyBody,
  });
  if (r.ok) {
    await sendTg(env, `Đã gửi phản hồi riêng tới máy ${devUpper}:\n${replyBody}`);
  } else {
    await sendTg(env, `Lỗi khi gửi phản hồi tới ${devUpper} (HTTP ${r.status}).`);
  }
}

async function isChatModeOn(env) {
  if (!env.STATS_KV) return false;
  try {
    return (await env.STATS_KV.get(CHAT_MODE_KEY)) === "on";
  } catch {
    return false;
  }
}

async function setChatMode(env, on) {
  if (!env.STATS_KV) return;
  try {
    await env.STATS_KV.put(CHAT_MODE_KEY, on ? "on" : "off");
  } catch {}
}

async function buildStatsReport(env) {
  if (!env.STATS_KV) return "Chưa gắn kho lưu trữ STATS_KV.";
  const nowSec = Math.floor(Date.now() / 1000);
  const vnOffset = 7 * 3600;
  const startOfTodayVn = Math.floor((nowSec + vnOffset) / 86400) * 86400 - vnOffset;

  let cursor = undefined;
  let total = 0;
  let online15m = 0;
  let activeToday = 0;
  const byVer = {};
  const recentDevices = [];

  do {
    const page = await env.STATS_KV.list({ prefix: "u:", cursor });
    for (const k of page.keys) {
      total++;
      const meta = k.metadata || {};
      const ts = Number(meta.ts || 0);
      const ver = String(meta.v || "?");
      const model = String(meta.m || "");
      byVer[ver] = (byVer[ver] || 0) + 1;
      if (nowSec - ts <= 900) online15m++;
      if (ts >= startOfTodayVn) activeToday++;
      recentDevices.push({ id: k.name.slice(2), ver, model, ts });
    }
    cursor = page.list_complete ? undefined : page.cursor;
  } while (cursor);

  const verLines = Object.entries(byVer)
    .sort((a, b) => b[1] - a[1])
    .map(([v, c]) => `  - v${v}: ${c} máy`)
    .join("\n");

  recentDevices.sort((a, b) => b.ts - a.ts);
  const topRecent = recentDevices.slice(0, 5).map(d => {
    const agoMin = Math.max(0, Math.floor((nowSec - d.ts) / 60));
    const agoStr = agoMin < 60 ? `${agoMin}p trước` : `${Math.floor(agoMin / 60)}h trước`;
    return `  - ${d.id} (${d.model}, v${d.ver}) · ${agoStr}`;
  }).join("\n");

  return [
    "Thống kê người dùng Vexel (24/7):",
    `- Đang mở app (15 phút gần đây): ${online15m} máy`,
    `- Hoạt động hôm nay: ${activeToday} máy`,
    `- Tổng số máy đã ghi nhận: ${total} máy`,
    verLines ? `\nTheo phiên bản:\n${verLines}` : "",
    topRecent ? `\nMở gần đây nhất:\n${topRecent}` : "",
  ].filter(Boolean).join("\n");
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    // Community EQ Hub CORS preflight + REST API
    if (url.pathname.startsWith("/eq/")) {
      if (request.method === "OPTIONS") {
        return new Response(null, { status: 204, headers: EQ_CORS_HEADERS });
      }
      if (url.pathname === "/eq/list" && request.method === "GET") {
        return handleEqList(request, env);
      }
      if (url.pathname === "/eq/submit" && request.method === "POST") {
        return handleEqSubmit(request, env);
      }
      if (url.pathname === "/eq/vote" && request.method === "POST") {
        return handleEqVote(request, env);
      }
      if (url.pathname === "/eq/comments" && request.method === "GET") {
        return handleEqCommentsList(request, env);
      }
      if (url.pathname === "/eq/comment" && request.method === "POST") {
        return handleEqCommentPost(request, env);
      }
      if (url.pathname === "/eq/comment/delete" && request.method === "POST") {
        return handleEqCommentDelete(request, env);
      }
      if (url.pathname === "/eq/admin/verify" && request.method === "POST") {
        return handleAdminVerify(request, env);
      }
      if (url.pathname === "/eq/admin/delete" && request.method === "POST") {
        return handleAdminDelete(request, env);
      }
      if (url.pathname === "/eq/admin/pin" && request.method === "POST") {
        return handleAdminPin(request, env);
      }
      if (url.pathname === "/eq/admin/set-votes" && request.method === "POST") {
        return handleAdminSetVotes(request, env);
      }
      return jsonResp({ ok: false, error: "Not Found" }, 404);
    }

    // Anonymous active-user ping from Vexel app
    if (url.pathname === "/ping" && request.method === "POST") {
      try {
        const body = await request.json();
        const devId = String(body.id || "").trim().toUpperCase();
        if (/^VX-[A-Z0-9]{4,12}$/.test(devId) && env.STATS_KV) {
          const ver = String(body.ver || "?").slice(0, 24);
          const model = String(body.model || "").slice(0, 40);
          const nowSec = Math.floor(Date.now() / 1000);
          await env.STATS_KV.put(`u:${devId}`, "1", {
            metadata: { v: ver, m: model, ts: nowSec },
          });
        }
      } catch {}
      return new Response("OK", { status: 200 });
    }

    if (request.method === "GET") {
      return new Response("Vexel Telegram Worker OK", { status: 200 });
    }
    if (request.method !== "POST") {
      return new Response("Method Not Allowed", { status: 405 });
    }

    let upd;
    try {
      upd = await request.json();
    } catch {
      return new Response("OK", { status: 200 });
    }

    const ownerId = String(env.OWNER_CHAT_ID || "");

    if (upd.callback_query) {
      const cb = upd.callback_query;
      const cbChatId = String(cb.message?.chat?.id ?? "");
      const m = String(cb.data || "").match(/^reply:(VX-[A-Za-z0-9]{4,12})$/i);
      if (ownerId && cbChatId === ownerId && m) {
        const devCode = m[1].toUpperCase();
        await tgApi(env, "answerCallbackQuery", {
          callback_query_id: cb.id,
          text: `Nhập phản hồi cho ${devCode}`,
        });
        await sendTg(env, `Đang trả lời máy ${devCode}, nhập nội dung phản hồi bên dưới:`, {
          force_reply: true,
          input_field_placeholder: `Nhập phản hồi cho ${devCode}...`,
        });
      }
      return new Response("OK", { status: 200 });
    }

    const msg = upd.message;
    if (!msg || !ownerId || String(msg.chat?.id ?? "") !== ownerId) {
      return new Response("OK", { status: 200 });
    }

    const rawLine = String(msg.text || msg.caption || "").trim();

    if (/^\/stats$/i.test(rawLine)) {
      const report = await buildStatsReport(env);
      await sendTg(env, report);
      return new Response("OK", { status: 200 });
    }

    if (/^\/(help|start)$/i.test(rawLine)) {
      await sendTg(
        env,
        [
          "Các lệnh nhanh:",
          "- /stats: xem số người đang mở app, hoạt động hôm nay và tổng số máy.",
          '- Bấm nút "Trả lời máy VX-XXXXXX" dưới log/góp ý (hoặc vuốt Reply tin log) để nhắn riêng về máy đó.',
          "- /reply VX-XXXXXX <nội dung>: gửi phản hồi thủ công tới 1 máy.",
          "- /chat <nội dung>: chuyển tiếp tin tới agent đang mở.",
          "- /chat: bật chế độ chat liên tục.",
          "- /stop: tắt chế độ chat.",
        ].join("\n")
      );
      return new Response("OK", { status: 200 });
    }

    const replyCmd = rawLine.match(/^\/reply\s+(VX-[A-Za-z0-9]{4,12})\s+([\s\S]+)$/i);
    if (replyCmd) {
      await sendDeviceReply(env, replyCmd[1], replyCmd[2].trim());
      return new Response("OK", { status: 200 });
    }
    if (/^\/reply$/i.test(rawLine)) {
      await sendTg(env, "Cú pháp: /reply VX-XXXXXX Nội dung phản hồi");
      return new Response("OK", { status: 200 });
    }

    if (/^\/chat$/i.test(rawLine)) {
      await setChatMode(env, true);
      await sendTg(env, "Đã bật chế độ chat liên tục. Nhắn /stop để tắt.");
      return new Response("OK", { status: 200 });
    }
    if (/^\/(stop|end|off)$/i.test(rawLine)) {
      await setChatMode(env, false);
      await sendTg(env, "Đã tắt chế độ chat.");
      return new Response("OK", { status: 200 });
    }

    if (msg.reply_to_message && rawLine && !rawLine.startsWith("/")) {
      const repliedSrc = String(msg.reply_to_message.text || msg.reply_to_message.caption || "");
      const m = repliedSrc.match(/(VX-[A-Za-z0-9]{4,12})/i);
      if (m) {
        await sendDeviceReply(env, m[1], rawLine);
        return new Response("OK", { status: 200 });
      }
    }

    const chatMatch = rawLine.match(/^\/chat\s+([\s\S]+)$/i);
    const modeOn = chatMatch ? true : await isChatModeOn(env);
    if (modeOn && env.NTFY_CHAT_INBOX) {
      const textToForward = chatMatch ? chatMatch[1].trim() : rawLine;
      const photoFileId = Array.isArray(msg.photo) && msg.photo.length > 0 ? msg.photo[msg.photo.length - 1].file_id : "";
      const audioFileId = msg.audio?.file_id || "";
      const docFileId = msg.document?.file_id || "";
      const docName = msg.document?.file_name || msg.audio?.file_name || "";

      await Promise.allSettled([
        tgApi(env, "setMessageReaction", {
          chat_id: ownerId,
          message_id: msg.message_id,
          reaction: [{ type: "emoji", emoji: "👀" }],
        }),
        tgApi(env, "sendChatAction", { chat_id: ownerId, action: "typing" }),
        fetch(env.NTFY_CHAT_INBOX, {
          method: "POST",
          headers: { "Content-Type": "application/json; charset=utf-8" },
          body: JSON.stringify({
            id: msg.message_id,
            from: msg.from?.first_name || "Owner",
            text: textToForward,
            photoFileId,
            audioFileId,
            docFileId,
            docName,
          }),
        }),
      ]);
    }

    return new Response("OK", { status: 200 });
  },
};

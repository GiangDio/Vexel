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

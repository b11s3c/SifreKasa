// Şifre Kasa aktarıcısı (Cloudflare Worker + Durable Objects).
//
// İki uç nokta sunar; ikisinde de aktarıcı anahtarları hiç görmez ve hiçbir şey loglanmaz:
//   1. Tek seferlik gönderim:
//        POST /v1/s/<oturum>                 telefon şifreli iletiyi bırakır   201 | 409
//        GET  /v1/s/<oturum>                 eklenti iletiyi alır ve siler     200 | 404
//   2. Eşleştirilmiş canlı senkronizasyon kanalı (WebSocket):
//        GET  /v1/pair/<kanal>?role=phone|ext  uçtan uca şifreli çift yönlü köprü
import { DurableObject } from "cloudflare:workers";

const TTL_MS = 60_000;
const PAIR_ACK_TTL_MS = 30_000;
const MAX_BODY_BYTES = 4096;
const MAX_WS_FRAME_BYTES = 1024 * 1024; // 1 MiB şifreli kasa anlık görüntüsü için
const SEND_PATH = /^\/v1\/s\/([A-Za-z0-9_-]{22})$/; // 16 baytlık oturum kimliği, Base64url
const PAIR_PATH = /^\/v1\/pair\/([A-Za-z0-9_-]{22})$/; // 16 baytlık kanal kimliği, Base64url

const HEADERS = {
  "Access-Control-Allow-Origin": "*", // eklenti sayfaları ve telefon farklı kökenlerden gelir; ileti zaten şifrelidir
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
  "Cache-Control": "no-store",
  "Content-Type": "application/json",
};

const reply = (status, body) => new Response(body === null ? null : JSON.stringify(body), { status, headers: HEADERS });

/** İletinin biçimini denetler; içeriğini çözemez. */
function isValidMessage(text) {
  try {
    const m = JSON.parse(text);
    return m !== null && typeof m === "object" && m.v === 1 &&
      typeof m.k === "string" && /^[A-Za-z0-9_-]{43}$/.test(m.k) &&
      typeof m.c === "string" && /^[A-Za-z0-9_-]{38,}$/.test(m.c) &&
      Object.keys(m).length === 3;
  } catch {
    return false;
  }
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") return reply(204, null);
    const url = new URL(request.url);

    // 1. Eşleştirilmiş canlı senkronizasyon WebSocket kanalı
    const pairMatch = PAIR_PATH.exec(url.pathname);
    if (pairMatch) {
      if (request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
        return reply(426, { error: "upgrade_required" });
      }
      const role = url.searchParams.get("role");
      if (role !== "phone" && role !== "ext") {
        return reply(400, { error: "invalid_role" });
      }
      const channel = env.CHANNELS.get(env.CHANNELS.idFromName(pairMatch[1]));
      return channel.fetch(request);
    }

    // 2. Tek seferlik gönderim oturumu
    const match = SEND_PATH.exec(url.pathname);
    if (!match) return reply(404, { error: "not_found" });
    const session = env.SESSIONS.get(env.SESSIONS.idFromName(match[1]));

    if (request.method === "GET") {
      const message = await session.take();
      return message === null ? reply(404, { error: "empty" }) : new Response(message, { status: 200, headers: HEADERS });
    }
    if (request.method === "POST") {
      if (Number(request.headers.get("Content-Length") ?? 0) > MAX_BODY_BYTES) return reply(413, { error: "too_large" });
      const text = await request.text();
      if (new TextEncoder().encode(text).length > MAX_BODY_BYTES) return reply(413, { error: "too_large" });
      if (!isValidMessage(text)) return reply(400, { error: "invalid" });
      return (await session.put(text)) ? reply(201, { ok: true }) : reply(409, { error: "used" });
    }
    return reply(405, { error: "method" });
  },
};

/** Tek bir oturum: en çok bir ileti alır, en çok bir kez verir, 60 saniye sonra kendini siler. */
export class Session extends DurableObject {
  async put(message) {
    const storage = this.ctx.storage;
    if ((await storage.get("state")) !== undefined) return false;
    const expires = Date.now() + TTL_MS;
    await storage.put({ state: "full", message, expires });
    await storage.setAlarm(expires);
    return true;
  }

  async take() {
    const storage = this.ctx.storage;
    if ((await storage.get("state")) !== "full") return null;
    const [message, expires] = [await storage.get("message"), await storage.get("expires")];
    // İleti hemen silinir; "kullanıldı" işareti süre dolana dek kalır ki aynı oturuma yeniden yazılamasın.
    await storage.delete("message");
    await storage.put("state", "used");
    return Date.now() > expires ? null : message;
  }

  async alarm() {
    await this.ctx.storage.deleteAll();
  }
}

/**
 * Eşleştirilmiş canlı senkronizasyon kanalı (WebSocket Hibernation API).
 * Telefon (`role=phone`) ile tarayıcı eklentisi (`role=ext`) arasındaki şifreli çerçeveleri
 * diskte kasa verisi saklamadan anlık olarak iletir.
 */
export class SyncChannel extends DurableObject {
  async fetch(request) {
    const role = new URL(request.url).searchParams.get("role");
    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);

    // Aynı rolde eski bir bağlantı varsa kapat (yenisi devralır).
    for (const existing of this.ctx.getWebSockets(role)) {
      try { existing.close(4000, "replaced"); } catch {}
    }

    this.ctx.acceptWebSocket(server, [role]);

    const otherRole = role === "phone" ? "ext" : "phone";
    const others = this.ctx.getWebSockets(otherRole);

    // Yeni bağlanan tarafa karşı tarafın çevrimiçi durumunu bildir.
    this.#safeSend(server, JSON.stringify({ sys: "peer", online: others.length > 0 }));
    // Karşı tarafa da bizim bağlandığımızı bildir.
    for (const ws of others) {
      this.#safeSend(ws, JSON.stringify({ sys: "peer", online: true }));
    }

    // Eklenti eşleştirme sırasında kısa süreli yeniden bağlandıysa bekleyen pair_ack'ı ilet.
    if (role === "ext") {
      const pending = await this.ctx.storage.get("pending_ack");
      const expires = await this.ctx.storage.get("pending_ack_exp");
      if (typeof pending === "string" && typeof expires === "number" && Date.now() <= expires) {
        await this.ctx.storage.delete(["pending_ack", "pending_ack_exp"]);
        this.#safeSend(server, pending);
      }
    }

    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(ws, message) {
    if (typeof message !== "string") return;
    if (message.length > MAX_WS_FRAME_BYTES) return;
    // Ping/pong canlı tutma
    if (message === "ping") {
      this.#safeSend(ws, "pong");
      return;
    }

    const tags = this.ctx.getTags(ws);
    const role = tags[0];
    const targetRole = role === "phone" ? "ext" : "phone";
    const targets = this.ctx.getWebSockets(targetRole);

    if (targets.length > 0) {
      for (const peer of targets) {
        this.#safeSend(peer, message);
      }
      return;
    }

    // Karşı taraf o an bağlı değilse, yalnızca eşleştirme onayı (pair_ack) 30 sn tamponlanır.
    if (role === "phone") {
      try {
        const parsed = JSON.parse(message);
        if (parsed?.t === "pair_ack" && typeof parsed.k === "string" && typeof parsed.c === "string") {
          const exp = Date.now() + PAIR_ACK_TTL_MS;
          await this.ctx.storage.put({ pending_ack: message, pending_ack_exp: exp });
          await this.ctx.storage.setAlarm(exp);
        }
      } catch {}
    }
  }

  async webSocketClose(ws) {
    const tags = this.ctx.getTags(ws);
    const role = tags[0];
    const remainingSame = this.ctx.getWebSockets(role).filter((s) => s !== ws);
    if (remainingSame.length === 0) {
      const targetRole = role === "phone" ? "ext" : "phone";
      for (const peer of this.ctx.getWebSockets(targetRole)) {
        this.#safeSend(peer, JSON.stringify({ sys: "peer", online: false }));
      }
    }
  }

  async webSocketError(ws) {
    await this.webSocketClose(ws);
  }

  async alarm() {
    await this.ctx.storage.delete(["pending_ack", "pending_ack_exp"]);
  }

  #safeSend(ws, data) {
    try { ws.send(data); } catch {}
  }
}

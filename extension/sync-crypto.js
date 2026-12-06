// Eşleştirilmiş canlı senkronizasyon protokolü (v1) ve RFC 6238 TOTP hesaplayıcı (WebCrypto).
// Kotlin tarafındaki `dev.sifrekasa.core.sync.SyncProtocol` ile birebir uyumludur.
import { fromBase64Url, toBase64Url } from "./crypto.js";

const PAIR_LABEL = "SifreKasa/pair/v1";
const SYNC_LABEL = "SifreKasa/sync/v1";
const encoder = new TextEncoder();
const decoder = new TextDecoder();

const concat = (...parts) => {
  const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0));
  let offset = 0;
  for (const p of parts) { out.set(p, offset); offset += p.length; }
  return out;
};

/** Yeni bir eşleştirme oturumu başlatır (X25519 anahtar çifti + 16 bayt kanal kimliği). */
export async function createPairingSession() {
  const pair = await crypto.subtle.generateKey({ name: "X25519" }, false, ["deriveBits"]);
  const channelId = crypto.getRandomValues(new Uint8Array(16));
  return {
    privateKey: pair.privateKey,
    publicKey: new Uint8Array(await crypto.subtle.exportKey("raw", pair.publicKey)),
    channelId,
    channelIdStr: toBase64Url(channelId),
  };
}

/** Telefonun okutacağı eşleştirme QR içeriği. */
export function pairingUri(session, relayUrl, browserName, expiresAt) {
  const query = new URLSearchParams({
    v: "1",
    r: relayUrl,
    c: session.channelIdStr,
    k: toBase64Url(session.publicKey),
    n: browserName || "Tarayıcı",
    e: String(expiresAt),
  });
  return `sifrekasa://pair?${query}`;
}

/**
 * Telefondan gelen `pair_ack` çerçevesini doğrular ve kalıcı 32 baytlık kanal anahtarını türetir.
 * @returns {Promise<{keyBase64Url: string, phoneName: string}>}
 */
export async function completePairing(session, ackFrame) {
  if (ackFrame?.t !== "pair_ack" || typeof ackFrame.k !== "string" || typeof ackFrame.c !== "string") {
    throw new Error("Geçersiz eşleştirme yanıtı");
  }
  const phonePublic = fromBase64Url(ackFrame.k);
  if (phonePublic.length !== 32) throw new Error("Geçersiz açık anahtar");

  const peer = await crypto.subtle.importKey("raw", phonePublic, { name: "X25519" }, false, []);
  const shared = await crypto.subtle.deriveBits({ name: "X25519", public: peer }, session.privateKey, 256);
  const hkdf = await crypto.subtle.importKey("raw", shared, "HKDF", false, ["deriveBits"]);
  const rawKeyBits = await crypto.subtle.deriveBits(
    {
      name: "HKDF",
      hash: "SHA-256",
      salt: session.channelId,
      info: concat(encoder.encode(PAIR_LABEL), session.publicKey, phonePublic),
    },
    hkdf,
    256,
  );
  const keyBytes = new Uint8Array(rawKeyBits);
  const keyBase64Url = toBase64Url(keyBytes);

  // İlk el sıkışma kutusunu çözerek anahtarın iki tarafta da aynı olduğunu doğrula.
  const ack = await openSyncBox(keyBase64Url, session.channelIdStr, ackFrame.c);
  if (ack?.op !== "paired") throw new Error("Eşleştirme doğrulanamadı");
  return { keyBase64Url, phoneName: ack.phoneName || "ŞifreKasa" };
}

async function importAesKey(keyBase64Url, usages) {
  return crypto.subtle.importKey("raw", fromBase64Url(keyBase64Url), { name: "AES-GCM" }, false, usages);
}

/** Düz nesneyi şifreli WebSocket çerçevesine sarar. */
export async function sealSyncFrame(keyBase64Url, channelIdStr, payloadObj) {
  const key = await importAesKey(keyBase64Url, ["encrypt"]);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const plain = encoder.encode(JSON.stringify(payloadObj));
  const ct = new Uint8Array(
    await crypto.subtle.encrypt(
      { name: "AES-GCM", iv, additionalData: encoder.encode(`${SYNC_LABEL}|${channelIdStr}`), tagLength: 128 },
      key,
      plain,
    ),
  );
  return JSON.stringify({ v: 1, c: toBase64Url(concat(iv, ct)) });
}

async function openSyncBox(keyBase64Url, channelIdStr, boxBase64Url) {
  const box = fromBase64Url(boxBase64Url);
  if (box.length < 12 + 16) throw new Error("Geçersiz şifreli çerçeve");
  const key = await importAesKey(keyBase64Url, ["decrypt"]);
  const plain = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv: box.slice(0, 12), additionalData: encoder.encode(`${SYNC_LABEL}|${channelIdStr}`), tagLength: 128 },
    key,
    box.slice(12),
  );
  return JSON.parse(decoder.decode(plain));
}

/** Şifreli WebSocket çerçevesini çözer ve JSON nesnesini döndürür. */
export async function openSyncFrame(keyBase64Url, channelIdStr, frameOrText) {
  const frame = typeof frameOrText === "string" ? JSON.parse(frameOrText) : frameOrText;
  if (frame?.v !== 1 || typeof frame.c !== "string") throw new Error("Geçersiz çerçeve");
  return openSyncBox(keyBase64Url, channelIdStr, frame.c);
}

/** Aktarıcı HTTP/HTTPS adresini WebSocket kanal adresine çevirir. */
export function wsEndpoint(relayUrl, channelIdStr, role = "ext") {
  const base = relayUrl.replace(/^https:\/\//i, "wss://").replace(/^http:\/\//i, "ws://").replace(/\/+$/, "");
  return `${base}/v1/pair/${channelIdStr}?role=${role}`;
}

// RFC 4648 Base32 + RFC 6238 TOTP (WebCrypto)
function decodeBase32(input) {
  const clean = String(input || "").toUpperCase().replace(/[^A-Z2-7]/g, "");
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  let bits = 0;
  let value = 0;
  const out = [];
  for (const ch of clean) {
    const idx = alphabet.indexOf(ch);
    if (idx < 0) continue;
    value = (value << 5) | idx;
    bits += 5;
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 0xff);
      bits -= 8;
    }
  }
  return new Uint8Array(out);
}

/**
 * TOTP kodunu ve kalan saniyeyi hesaplar.
 * @param {{secret: string, algorithm?: string, digits?: number, period?: number}} cfg
 * @param {number} nowSec
 * @returns {Promise<{code: string, remaining: number, period: number}>}
 */
export async function computeTotp(cfg, nowSec = Math.floor(Date.now() / 1000)) {
  const period = cfg.period || 30;
  const digits = cfg.digits || 6;
  const hashName = cfg.algorithm === "SHA256" ? "SHA-256" : cfg.algorithm === "SHA512" ? "SHA-512" : "SHA-1";
  const secretBytes = decodeBase32(cfg.secret);
  const counter = Math.floor(nowSec / period);
  const msg = new Uint8Array(8);
  const view = new DataView(msg.buffer);
  view.setUint32(0, Math.floor(counter / 0x100000000));
  view.setUint32(4, counter >>> 0);

  const key = await crypto.subtle.importKey("raw", secretBytes, { name: "HMAC", hash: hashName }, false, ["sign"]);
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, msg));
  const offset = sig[sig.length - 1] & 0x0f;
  const bin = ((sig[offset] & 0x7f) << 24) |
    ((sig[offset + 1] & 0xff) << 16) |
    ((sig[offset + 2] & 0xff) << 8) |
    (sig[offset + 3] & 0xff);
  const code = String(bin % (10 ** digits)).padStart(digits, "0");
  const remaining = period - (nowSec % period);
  return { code, remaining, period };
}

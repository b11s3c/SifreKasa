// Canlı senkronizasyon kriptosu ve TOTP testleri (Node WebCrypto).
import assert from "node:assert/strict";
import { test } from "node:test";
import { toBase64Url } from "../crypto.js";
import {
  completePairing,
  computeTotp,
  createPairingSession,
  openSyncFrame,
  pairingUri,
  sealSyncFrame,
  wsEndpoint,
} from "../sync-crypto.js";

test("eşleştirme el sıkışması ve çift yönlü şifreli çerçeveler çalışır", async () => {
  const session = await createPairingSession();
  const uri = new URL(pairingUri(session, "https://relay.example", "Chrome", 1800000180));
  assert.equal(uri.protocol, "sifrekasa:");
  assert.equal(uri.searchParams.get("c"), session.channelIdStr);

  // Telefon tarafını simüle et (X25519 + HKDF-SHA256 + AES-256-GCM)
  const phonePair = await crypto.subtle.generateKey({ name: "X25519" }, false, ["deriveBits"]);
  const phonePub = new Uint8Array(await crypto.subtle.exportKey("raw", phonePair.publicKey));
  const extPeer = await crypto.subtle.importKey("raw", session.publicKey, { name: "X25519" }, false, []);
  const shared = await crypto.subtle.deriveBits({ name: "X25519", public: extPeer }, phonePair.privateKey, 256);
  const hkdf = await crypto.subtle.importKey("raw", shared, "HKDF", false, ["deriveBits"]);
  const enc = new TextEncoder();
  const info = new Uint8Array([
    ...enc.encode("SifreKasa/pair/v1"),
    ...session.publicKey,
    ...phonePub,
  ]);
  const phoneKeyBytes = new Uint8Array(
    await crypto.subtle.deriveBits({ name: "HKDF", hash: "SHA-256", salt: session.channelId, info }, hkdf, 256),
  );
  const phoneKeyB64 = toBase64Url(phoneKeyBytes);

  const ackBoxFrame = JSON.parse(await sealSyncFrame(phoneKeyB64, session.channelIdStr, { op: "paired", phoneName: "Pixel" }));
  const ackFrame = { t: "pair_ack", k: toBase64Url(phonePub), c: ackBoxFrame.c };

  const completed = await completePairing(session, ackFrame);
  assert.equal(completed.keyBase64Url, phoneKeyB64);
  assert.equal(completed.phoneName, "Pixel");

  // Çift yönlü çerçeve şifreleme / açma
  const frame = await sealSyncFrame(completed.keyBase64Url, session.channelIdStr, { op: "vault.get", id: "1" });
  const opened = await openSyncFrame(phoneKeyB64, session.channelIdStr, frame);
  assert.deepEqual(opened, { op: "vault.get", id: "1" });

  // Yanlış kanal kimliği reddedilmeli
  await assert.rejects(openSyncFrame(phoneKeyB64, "AAAAAAAAAAAAAAAAAAAAAA", frame));
});

test("RFC 6238 TOTP vektörü doğru hesaplanır", async () => {
  // RFC 6238 test secret "12345678901234567890" -> Base32: GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ
  const res = await computeTotp(
    { secret: "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", algorithm: "SHA1", digits: 8, period: 30 },
    59,
  );
  assert.equal(res.code, "94287082");
  assert.equal(res.remaining, 1);
});

test("wsEndpoint http/https adreslerini ws/wss'ye çevirir", () => {
  assert.equal(wsEndpoint("https://relay.example/", "abc", "ext"), "wss://relay.example/v1/pair/abc?role=ext");
  assert.equal(wsEndpoint("http://127.0.0.1:8787", "abc", "phone"), "ws://127.0.0.1:8787/v1/pair/abc?role=phone");
});

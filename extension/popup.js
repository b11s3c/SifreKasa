// ŞifreKasa Tarayıcı Eklentisi:
// 1. Eşleştirilmiş modda telefonla E2EE WebSocket üzerinden canlı kasa yönetimi (veriler telefonda kalır).
// 2. Eşleştirilmemiş modda hem QR ile eşleştirme hem de tek seferlik QR gönderimi desteklenir.
import { createSession, DEFAULT_RELAY_URL, domainOf, normalizeRelayUrl, openMessage, requestUri, toBase64Url } from "./crypto.js";
import { completePairing, computeTotp, createPairingSession, openSyncFrame, pairingUri, sealSyncFrame, wsEndpoint } from "./sync-crypto.js";
import { fillCard, fillLogin } from "./fill.js";

const api = globalThis.browser ?? globalThis.chrome;
const $ = (id) => document.getElementById(id);

let activeTab = null;
let activeDomain = null;
let relayUrl = DEFAULT_RELAY_URL;
let pairing = null; // { channelId, relayUrl, key, phoneName } — yalnızca kanal anahtarı, kasa verisi ASLA diske yazılmaz
let ws = null;
let peerOnline = false;
let phoneLocked = false;
let vault = { entries: [], notes: [], cards: [] }; // YALNIZCA bellekte yaşar
let currentFilter = "all";
let searchQuery = "";
let editing = null; // { type: 'login'|'note'|'card', id: string|null }
let totpTimer = null;
let oneShotAborted = false;

function showToast(msg) {
  const el = $("toast");
  el.textContent = msg;
  el.hidden = false;
  clearTimeout(el._t);
  el._t = setTimeout(() => { el.hidden = true; }, 1800);
}

function setDot(kind) {
  $("statusDot").className = `dot ${kind}`;
}

function drawQrOn(canvasId, text) {
  const qr = qrcode(0, "M");
  qr.addData(text);
  qr.make();
  const canvas = $(canvasId);
  const count = qr.getModuleCount();
  const scale = Math.floor(canvas.width / count);
  const margin = Math.floor((canvas.width - scale * count) / 2);
  const ctx = canvas.getContext("2d");
  ctx.fillStyle = "#fff";
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.fillStyle = "#000";
  for (let r = 0; r < count; r++) {
    for (let c = 0; c < count; c++) {
      if (qr.isDark(r, c)) ctx.fillRect(margin + c * scale, margin + r * scale, scale, scale);
    }
  }
  canvas.hidden = false;
}

function detectBrowserName() {
  const ua = navigator.userAgent;
  if (ua.includes("Firefox")) return "Firefox";
  if (ua.includes("Edg/")) return "Edge";
  if (ua.includes("OPR/")) return "Opera";
  if (ua.includes("Brave")) return "Brave";
  return "Chrome";
}

function domainMatches(entryUrl, domain) {
  if (!entryUrl || !domain) return false;
  const d = domainOf(entryUrl.startsWith("http") ? entryUrl : `https://${entryUrl}`);
  if (!d) return false;
  return d === domain || d.endsWith(`.${domain}`) || domain.endsWith(`.${d}`);
}

async function copyText(text, label = "Kopyalandı") {
  await navigator.clipboard.writeText(text);
  showToast(label);
}

// region Canlı Eşleştirilmiş Mod

function connectPairedSocket() {
  if (!pairing) return;
  if (ws) { try { ws.close(); } catch {} }
  setDot("warn");
  $("connBanner").textContent = "Aktarıcıya bağlanılıyor…";
  $("connBanner").className = "status-msg";

  const socket = new WebSocket(wsEndpoint(pairing.relayUrl, pairing.channelId, "ext"));
  ws = socket;

  socket.addEventListener("open", async () => {
    if (ws !== socket) return;
    $("connBanner").textContent = "Telefon bekleniyor… (ŞifreKasa açık ve internete bağlı olmalı)";
    await sendEncrypted({ id: crypto.randomUUID(), op: "vault.get" });
  });

  socket.addEventListener("message", async (ev) => {
    if (ws !== socket || typeof ev.data !== "string" || ev.data === "pong") return;
    let top;
    try { top = JSON.parse(ev.data); } catch { return; }

    if (top.sys === "peer") {
      peerOnline = Boolean(top.online);
      if (peerOnline) {
        phoneLocked = false;
        setDot("ok");
        $("connBanner").textContent = `${pairing.phoneName || "Telefon"} bağlı — canlı senkronize`;
        $("connBanner").className = "status-msg ok";
        await sendEncrypted({ id: crypto.randomUUID(), op: "vault.get" });
      } else {
        vault = { entries: [], notes: [], cards: [] };
        setDot("warn");
        $("connBanner").textContent = "Telefon çevrimdışı veya canlı bağlantı kapalı.";
        $("connBanner").className = "status-msg";
        $("vaultControls").hidden = true;
        $("btnAdd").hidden = true;
      }
      return;
    }

    let msg;
    try {
      msg = await openSyncFrame(pairing.key, pairing.channelId, top);
    } catch {
      return;
    }

    if (msg.op === "vault.snapshot") {
      phoneLocked = false;
      peerOnline = true;
      vault = {
        entries: Array.isArray(msg.entries) ? msg.entries : [],
        notes: Array.isArray(msg.notes) ? msg.notes : [],
        cards: Array.isArray(msg.cards) ? msg.cards : [],
      };
      setDot("ok");
      $("connBanner").textContent = `${pairing.phoneName || "Telefon"} bağlı — ${vault.entries.length} şifre, ${vault.notes.length} not, ${vault.cards.length} kart`;
      $("connBanner").className = "status-msg ok";
      $("btnAdd").hidden = false;
      if ($("editorView").hidden) $("vaultControls").hidden = false;
      renderVaultList();
      startTotpTicker();
    } else if (msg.op === "vault.locked" || msg.error === "locked") {
      phoneLocked = true;
      vault = { entries: [], notes: [], cards: [] };
      setDot("warn");
      $("connBanner").textContent = "Telefondaki ŞifreKasa kilitli. Devam etmek için telefonun kilidini aç.";
      $("connBanner").className = "status-msg error";
      $("vaultControls").hidden = true;
      $("editorView").hidden = true;
      $("btnAdd").hidden = true;
    } else if (msg.op === "unpaired") {
      await clearPairing();
      showToast("Eşleştirme telefondan kaldırıldı");
    }
  });

  socket.addEventListener("close", () => {
    if (ws !== socket) return;
    peerOnline = false;
    setDot("err");
    if (pairing) {
      $("connBanner").textContent = "Bağlantı kesildi, yeniden bağlanılıyor…";
      setTimeout(() => { if (pairing && ws === socket) connectPairedSocket(); }, 2500);
    }
  });
}

async function sendEncrypted(obj) {
  if (!pairing || !ws || ws.readyState !== WebSocket.OPEN) return false;
  const frame = await sealSyncFrame(pairing.key, pairing.channelId, obj);
  ws.send(frame);
  return true;
}

function startTotpTicker() {
  clearInterval(totpTimer);
  totpTimer = setInterval(async () => {
    if (!vault.entries.some((e) => e.totp)) return;
    const nowSec = Math.floor(Date.now() / 1000);
    for (const el of document.querySelectorAll("[data-totp-id]")) {
      const entry = vault.entries.find((e) => e.id === el.dataset.totpId);
      if (!entry?.totp) continue;
      const { code, remaining } = await computeTotp(entry.totp, nowSec);
      el.textContent = `${code.slice(0, 3)} ${code.slice(3)} (${remaining}s)`;
      el.dataset.code = code;
    }
  }, 1000);
}

async function renderVaultList() {
  const container = $("listContainer");
  container.innerHTML = "";
  const q = searchQuery.trim().toLowerCase();
  const match = (s) => !q || String(s || "").toLowerCase().includes(q);

  const matchingLogins = vault.entries.filter((e) =>
    match(e.title) || match(e.username) || match(e.url)
  );
  const matchingNotes = vault.notes.filter((n) => match(n.title) || match(n.content));
  const matchingCards = vault.cards.filter((c) => match(c.title) || match(c.cardholderName) || match(c.brand));

  // Bu sekmeye uyan şifreleri en üstte öner
  if (activeDomain && (currentFilter === "all" || currentFilter === "entries") && !q) {
    const siteMatches = matchingLogins.filter((e) => domainMatches(e.url, activeDomain));
    if (siteMatches.length > 0) {
      container.appendChild(sectionLabel(`Bu site için (${activeDomain})`));
      for (const e of siteMatches) container.appendChild(await buildLoginCard(e, true));
    }
  }

  if (currentFilter === "all" || currentFilter === "entries") {
    if (matchingLogins.length > 0) {
      container.appendChild(sectionLabel(`Şifreler (${matchingLogins.length})`));
      for (const e of matchingLogins) container.appendChild(await buildLoginCard(e, false));
    }
  }
  if (currentFilter === "all" || currentFilter === "notes") {
    if (matchingNotes.length > 0) {
      container.appendChild(sectionLabel(`Güvenli Notlar (${matchingNotes.length})`));
      for (const n of matchingNotes) container.appendChild(buildNoteCard(n));
    }
  }
  if (currentFilter === "all" || currentFilter === "cards") {
    if (matchingCards.length > 0) {
      container.appendChild(sectionLabel(`Kredi Kartları (${matchingCards.length})`));
      for (const c of matchingCards) container.appendChild(buildCardElement(c));
    }
  }

  if (!container.hasChildNodes()) {
    const empty = document.createElement("p");
    empty.className = "muted";
    empty.textContent = q ? "Eşleşen kayıt bulunamadı." : "Henüz kayıt yok. Sağ üstteki '+ Ekle' ile ekleyebilirsin.";
    container.appendChild(empty);
  }
}

function sectionLabel(text) {
  const el = document.createElement("div");
  el.className = "section-label";
  el.textContent = text;
  return el;
}

async function buildLoginCard(entry, highlight) {
  const card = document.createElement("div");
  card.className = "card";
  if (highlight) card.style.borderColor = "var(--accent)";

  const head = document.createElement("div");
  head.className = "card-head";
  const info = document.createElement("div");
  const title = document.createElement("div");
  title.className = "card-title";
  title.textContent = entry.title || "(başlıksız)";
  const sub = document.createElement("div");
  sub.className = "card-sub";
  sub.textContent = entry.username || entry.url || "";
  info.append(title, sub);
  head.appendChild(info);

  if (entry.totp) {
    const { code, remaining } = await computeTotp(entry.totp);
    const badge = document.createElement("span");
    badge.className = "totp-badge";
    badge.dataset.totpId = entry.id;
    badge.dataset.code = code;
    badge.textContent = `${code.slice(0, 3)} ${code.slice(3)} (${remaining}s)`;
    badge.title = "2FA kodunu kopyala";
    badge.onclick = () => copyText(badge.dataset.code, "2FA kodu kopyalandı");
    head.appendChild(badge);
  }
  card.appendChild(head);

  const actions = document.createElement("div");
  actions.className = "card-actions";

  if (activeDomain) {
    const btnFill = makeBtn("Doldur", "primary small", async () => {
      let totpCode = "";
      if (entry.totp) totpCode = (await computeTotp(entry.totp)).code;
      try {
        const [{ result }] = await api.scripting.executeScript({
          target: { tabId: activeTab.id },
          func: fillLogin,
          args: [entry.username || "", entry.password || "", totpCode],
        });
        showToast(result?.username || result?.password ? "Form dolduruldu" : "Giriş alanı bulunamadı");
      } catch {
        showToast("Bu sayfada doldurulamadı");
      }
    });
    actions.appendChild(btnFill);
  }
  if (entry.username) actions.appendChild(makeBtn("Kullanıcı", "small", () => copyText(entry.username, "Kullanıcı adı kopyalandı")));
  if (entry.password) actions.appendChild(makeBtn("Şifre", "small", () => copyText(entry.password, "Şifre kopyalandı")));
  actions.appendChild(makeBtn("Düzenle", "small", () => openEditor("login", entry)));

  card.appendChild(actions);
  return card;
}

function buildNoteCard(note) {
  const card = document.createElement("div");
  card.className = "card";
  const title = document.createElement("div");
  title.className = "card-title";
  title.textContent = note.title || "(başlıksız not)";
  const sub = document.createElement("div");
  sub.className = "card-sub";
  sub.textContent = (note.content || "").split("\n")[0].slice(0, 80);
  const actions = document.createElement("div");
  actions.className = "card-actions";
  actions.append(
    makeBtn("Kopyala", "small", () => copyText(note.content || "", "Not kopyalandı")),
    makeBtn("Düzenle", "small", () => openEditor("note", note)),
  );
  card.append(title, sub, actions);
  return card;
}

function buildCardElement(item) {
  const card = document.createElement("div");
  card.className = "card";
  const title = document.createElement("div");
  title.className = "card-title";
  title.textContent = item.title || item.brand || "Kredi Kartı";
  const digits = String(item.number || "").replace(/\D/g, "");
  const masked = digits.length >= 4 ? `•••• •••• •••• ${digits.slice(-4)}` : item.number || "";
  const exp = item.expiryMonth && item.expiryYear ? ` • ${item.expiryMonth}/${String(item.expiryYear).slice(-2)}` : "";
  const sub = document.createElement("div");
  sub.className = "card-sub";
  sub.textContent = `${masked}${exp}${item.brand ? ` (${item.brand})` : ""}`;

  const actions = document.createElement("div");
  actions.className = "card-actions";
  if (activeDomain) {
    actions.appendChild(makeBtn("Doldur", "primary small", async () => {
      try {
        await api.scripting.executeScript({
          target: { tabId: activeTab.id },
          func: fillCard,
          args: [item.cardholderName || "", item.number || "", item.expiryMonth || "", item.expiryYear || "", item.cvv || ""],
        });
        showToast("Kart bilgileri dolduruldu");
      } catch {
        showToast("Bu sayfada doldurulamadı");
      }
    }));
  }
  if (digits) actions.appendChild(makeBtn("No kopyala", "small", () => copyText(digits, "Kart numarası kopyalandı")));
  if (item.cvv) actions.appendChild(makeBtn("CVV", "small", () => copyText(item.cvv, "CVV kopyalandı")));
  actions.appendChild(makeBtn("Düzenle", "small", () => openEditor("card", item)));
  card.append(title, sub, actions);
  return card;
}

function makeBtn(label, cls, onClick) {
  const b = document.createElement("button");
  b.type = "button";
  b.className = cls;
  b.textContent = label;
  b.onclick = onClick;
  return b;
}

// region Ekle / Düzenle / Sil (Telefona E2EE senkronize)

function openEditor(type, item = null) {
  editing = { type, id: item?.id || null };
  $("vaultControls").hidden = true;
  $("editorView").hidden = false;
  $("editorTypeRow").hidden = Boolean(item);
  $("editorTitle").textContent = item ? "Kaydı düzenle" : "Yeni kayıt ekle";
  $("btnDeleteItem").hidden = !item;

  selectEditorType(type);
  $("fTitle").value = item?.title || (type === "login" && !item && activeDomain ? activeDomain : "");

  if (type === "login") {
    $("fUsername").value = item?.username || "";
    $("fPassword").value = item?.password || "";
    $("fUrl").value = item?.url || (!item && activeTab?.url?.startsWith("http") ? activeTab.url : "");
    $("fTotp").value = item?.totp?.secret || "";
    $("fLoginNotes").value = item?.notes || "";
  } else if (type === "note") {
    $("fNoteContent").value = item?.content || "";
  } else if (type === "card") {
    $("fCardHolder").value = item?.cardholderName || "";
    $("fCardNumber").value = item?.number || "";
    $("fExpMonth").value = item?.expiryMonth || "";
    $("fExpYear").value = item?.expiryYear || "";
    $("fCvv").value = item?.cvv || "";
    $("fBrand").value = item?.brand || "";
    $("fCardNotes").value = item?.notes || "";
  }
}

function selectEditorType(type) {
  editing.type = type;
  $("loginFields").hidden = type !== "login";
  $("noteFields").hidden = type !== "note";
  $("cardFields").hidden = type !== "card";
  for (const btn of $("editorTypeRow").querySelectorAll(".tab")) {
    btn.classList.toggle("active", btn.dataset.etype === type);
  }
}

function closeEditor() {
  editing = null;
  $("editorView").hidden = true;
  $("vaultControls").hidden = false;
}

$("editorForm").onsubmit = async (ev) => {
  ev.preventDefault();
  if (!editing) return;
  const reqId = crypto.randomUUID();
  let ok = false;
  if (editing.type === "login") {
    ok = await sendEncrypted({
      id: reqId,
      op: "entry.upsert",
      entry: {
        id: editing.id || "",
        title: $("fTitle").value.trim(),
        username: $("fUsername").value.trim(),
        password: $("fPassword").value,
        url: $("fUrl").value.trim(),
        totpSecret: $("fTotp").value.trim(),
        notes: $("fLoginNotes").value,
      },
    });
  } else if (editing.type === "note") {
    ok = await sendEncrypted({
      id: reqId,
      op: "note.upsert",
      note: {
        id: editing.id || "",
        title: $("fTitle").value.trim(),
        content: $("fNoteContent").value,
      },
    });
  } else if (editing.type === "card") {
    ok = await sendEncrypted({
      id: reqId,
      op: "card.upsert",
      card: {
        id: editing.id || "",
        title: $("fTitle").value.trim(),
        cardholderName: $("fCardHolder").value.trim(),
        number: $("fCardNumber").value.trim(),
        expiryMonth: $("fExpMonth").value.trim(),
        expiryYear: $("fExpYear").value.trim(),
        cvv: $("fCvv").value.trim(),
        brand: $("fBrand").value.trim(),
        notes: $("fCardNotes").value,
      },
    });
  }
  if (ok) {
    showToast("Telefona kaydedildi");
    closeEditor();
  } else {
    showToast("Telefon bağlı değil");
  }
};

$("btnDeleteItem").onclick = async () => {
  if (!editing?.id) return;
  const op = editing.type === "login" ? "entry.delete" : editing.type === "note" ? "note.delete" : "card.delete";
  if (await sendEncrypted({ id: crypto.randomUUID(), op, targetId: editing.id })) {
    showToast("Silindi");
    closeEditor();
  }
};

// endregion

// region Eşleştirme QR Akışı

let pairWs = null;
async function startPairingFlow() {
  if (pairWs) { try { pairWs.close(); } catch {} }
  $("pairRetry").hidden = true;
  $("pairStatus").className = "status-msg";
  $("pairStatus").textContent = "Eşleştirme QR hazırlanıyor…";

  const session = await createPairingSession();
  const expiresAt = Math.floor(Date.now() / 1000) + 180;
  drawQrOn("pairQr", pairingUri(session, relayUrl, detectBrowserName(), expiresAt));
  $("pairStatus").textContent = "Telefondan QR taranması bekleniyor…";

  const sock = new WebSocket(wsEndpoint(relayUrl, session.channelIdStr, "ext"));
  pairWs = sock;

  sock.addEventListener("message", async (ev) => {
    if (pairWs !== sock || typeof ev.data !== "string") return;
    let msg;
    try { msg = JSON.parse(ev.data); } catch { return; }
    if (msg.t !== "pair_ack") return;
    try {
      const { keyBase64Url, phoneName } = await completePairing(session, msg);
      pairing = { channelId: session.channelIdStr, relayUrl, key: keyBase64Url, phoneName };
      await api.storage.local.set({ pairing });
      sock.close();
      pairWs = null;
      showPairedView();
      showToast("Telefon eşleştirildi!");
    } catch {
      $("pairStatus").className = "status-msg error";
      $("pairStatus").textContent = "Eşleştirme doğrulanamadı.";
      $("pairRetry").hidden = false;
    }
  });

  sock.addEventListener("error", () => {
    $("pairStatus").className = "status-msg error";
    $("pairStatus").textContent = "Aktarıcıya bağlanılamadı.";
    $("pairRetry").hidden = false;
  });
}

// endregion

// region Tek Seferlik Gönderim (Eski Akış)

async function startOneShot() {
  oneShotAborted = false;
  for (const id of ["qr", "totpBox", "retry"]) $(id).hidden = true;
  $("domain").textContent = activeDomain ?? "—";
  if (!activeDomain) {
    $("status").textContent = "Bu sayfada kullanılamaz (yalnızca web sayfaları).";
    $("status").className = "status-msg error";
    return;
  }
  const session = await createSession();
  const expiresAt = Math.floor(Date.now() / 1000) + 60;
  drawQrOn("qr", requestUri(session, relayUrl, activeDomain, expiresAt));
  const endpoint = `${relayUrl}/v1/s/${toBase64Url(session.sessionId)}`;

  let message = null;
  while (!oneShotAborted && !message && Date.now() / 1000 < expiresAt + 5) {
    const left = Math.max(0, expiresAt - Math.floor(Date.now() / 1000));
    $("status").textContent = `Telefon bekleniyor… ${left} sn`;
    $("status").className = "status-msg";
    try {
      const res = await fetch(endpoint, { cache: "no-store", credentials: "omit" });
      if (res.ok) message = await res.json();
    } catch {}
    if (!message && !oneShotAborted) await new Promise((r) => setTimeout(r, 1000));
  }
  if (oneShotAborted) return;
  $("qr").hidden = true;
  if (!message) {
    $("status").textContent = "Süre doldu.";
    $("status").className = "status-msg error";
    $("retry").hidden = false;
    return;
  }
  try {
    const data = await openMessage(session, message, activeDomain);
    const [{ result }] = await api.scripting.executeScript({
      target: { tabId: activeTab.id },
      func: fillLogin,
      args: [data.u ?? "", data.p ?? "", data.t ?? ""],
    });
    $("status").textContent = result?.username || result?.password ? "Dolduruldu." : "Şifre alındı ama giriş alanı bulunamadı.";
    $("status").className = result?.username || result?.password ? "status-msg ok" : "status-msg error";
    if (data.t && !result?.totp) {
      $("totp").textContent = data.t;
      $("totpBox").hidden = false;
      $("copyTotp").onclick = () => copyText(data.t, "2FA kodu kopyalandı");
    }
  } catch {
    $("status").textContent = "İleti çözülemedi.";
    $("status").className = "status-msg error";
    $("retry").hidden = false;
  }
}

// endregion

async function clearPairing() {
  if (ws) { try { ws.close(); } catch {} ws = null; }
  pairing = null;
  vault = { entries: [], notes: [], cards: [] };
  clearInterval(totpTimer);
  await api.storage.local.remove("pairing");
  showUnpairedView();
}

function showPairedView() {
  oneShotAborted = true;
  $("unpairedView").hidden = true;
  $("vaultView").hidden = false;
  $("btnUnpair").hidden = false;
  connectPairedSocket();
}

function showUnpairedView() {
  setDot("");
  $("vaultView").hidden = true;
  $("btnAdd").hidden = true;
  $("btnUnpair").hidden = true;
  $("unpairedView").hidden = false;
  $("modePair").classList.add("active");
  $("modeOneShot").classList.remove("active");
  $("pairPane").hidden = false;
  $("oneShotPane").hidden = true;
  startPairingFlow();
}

// UI Olayları
$("btnOptions").onclick = () => api.runtime.openOptionsPage();
$("btnAdd").onclick = () => openEditor("login", null);
$("btnCancelEdit").onclick = closeEditor;
$("btnUnpair").onclick = () => clearPairing();
$("pairRetry").onclick = () => startPairingFlow();
$("retry").onclick = () => startOneShot();

$("modePair").onclick = () => {
  oneShotAborted = true;
  $("modePair").classList.add("active");
  $("modeOneShot").classList.remove("active");
  $("pairPane").hidden = false;
  $("oneShotPane").hidden = true;
  startPairingFlow();
};
$("modeOneShot").onclick = () => {
  if (pairWs) { try { pairWs.close(); } catch {} pairWs = null; }
  $("modeOneShot").classList.add("active");
  $("modePair").classList.remove("active");
  $("pairPane").hidden = true;
  $("oneShotPane").hidden = false;
  startOneShot();
};

$("searchInput").oninput = (e) => {
  searchQuery = e.target.value;
  renderVaultList();
};

for (const tab of document.querySelectorAll("#vaultControls .tab")) {
  tab.onclick = () => {
    currentFilter = tab.dataset.filter;
    for (const t of document.querySelectorAll("#vaultControls .tab")) t.classList.toggle("active", t === tab);
    renderVaultList();
  };
}

for (const tab of $("editorTypeRow").querySelectorAll(".tab")) {
  tab.onclick = () => selectEditorType(tab.dataset.etype);
}

// Başlat
(async () => {
  const [tab] = await api.tabs.query({ active: true, currentWindow: true });
  activeTab = tab;
  activeDomain = tab?.url ? domainOf(tab.url) : null;

  const stored = await api.storage.local.get(["relayUrl", "pairing"]);
  relayUrl = normalizeRelayUrl(stored.relayUrl || DEFAULT_RELAY_URL) || DEFAULT_RELAY_URL;
  if (stored.pairing?.channelId && stored.pairing?.key && stored.pairing?.relayUrl) {
    pairing = stored.pairing;
    showPairedView();
  } else {
    showUnpairedView();
  }
})();

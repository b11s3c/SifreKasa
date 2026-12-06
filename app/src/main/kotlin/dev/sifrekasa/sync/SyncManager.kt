package dev.sifrekasa.sync

import android.content.Context
import android.os.Build
import dev.sifrekasa.core.model.CreditCard
import dev.sifrekasa.core.model.LoginEntry
import dev.sifrekasa.core.model.PairedBrowser
import dev.sifrekasa.core.model.SecureNote
import dev.sifrekasa.core.model.VaultData
import dev.sifrekasa.core.sync.PairRequest
import dev.sifrekasa.core.sync.SyncException
import dev.sifrekasa.core.sync.SyncProtocol
import dev.sifrekasa.core.totp.OtpAuth
import dev.sifrekasa.core.totp.OtpAuthException
import dev.sifrekasa.core.totp.TotpAlgorithm
import dev.sifrekasa.core.totp.TotpConfig
import dev.sifrekasa.data.VaultRepository
import dev.sifrekasa.data.VaultState
import dev.sifrekasa.security.LockManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class SyncStatus(
    val active: Boolean = false,
    val connectedChannels: Int = 0,
    val onlinePeers: Int = 0,
    val lastError: String? = null,
)

/**
 * Eşleştirilmiş tarayıcı eklentileriyle canlı, uçtan uca şifreli senkronizasyonu yönetir.
 *
 * - Veriler yalnızca telefonda (`vault.skv`) tutulur; kasa kilitlenince eklentiye `vault.locked`
 *   bildirilir ve kilit açılana kadar hiçbir veri sunulmaz.
 * - Aktif edildiğinde ön plan servisi (`SyncBridgeService`) başlatılarak arka planda da
 *   WebSocket bağlantısının canlı kalması sağlanır.
 */
class SyncManager(
    private val context: Context,
    private val vault: VaultRepository,
    private val lockManager: LockManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    private class ChannelHandle(
        val browser: PairedBrowser,
        val job: Job,
        @Volatile var ws: SimpleWebSocket? = null,
        @Volatile var connected: Boolean = false,
        @Volatile var peerOnline: Boolean = false,
        @Volatile var pendingAck: String? = null,
    )

    private val channels = ConcurrentHashMap<String, ChannelHandle>()

    @Volatile
    private var bridgeRunning = false

    init {
        scope.launch {
            vault.state.collect { state ->
                when (state) {
                    is VaultState.Unlocked -> {
                        if (bridgeRunning) {
                            reconcileChannels(state.data.pairedBrowsers)
                            broadcastSnapshot(state.data)
                        }
                    }
                    VaultState.Locked, VaultState.NoVault -> {
                        if (bridgeRunning) {
                            broadcastSimpleEvent("""{"op":"vault.locked"}""")
                            stopBridge()
                        }
                    }
                }
            }
        }
    }

    /** Ön plan servisiyle canlı tarayıcı bağlantısını başlatır. */
    fun startBridge() {
        val unlocked = vault.state.value as? VaultState.Unlocked ?: return
        if (unlocked.data.pairedBrowsers.isEmpty()) return
        bridgeRunning = true
        lockManager.syncBridgeActive = true
        updateStatus(lastError = null)
        SyncBridgeService.start(context)
        reconcileChannels(unlocked.data.pairedBrowsers)
    }

    /** Canlı tarayıcı bağlantısını durdurur ve tüm WebSocket'leri kapatır. */
    fun stopBridge() {
        bridgeRunning = false
        lockManager.syncBridgeActive = false
        for (handle in channels.values) {
            handle.job.cancel()
            handle.ws?.close()
        }
        channels.clear()
        updateStatus(lastError = null)
        SyncBridgeService.stop(context)
    }

    /** QR ile yeni tarayıcı eklentisini eşleştirir ve canlı köprüyü başlatır. */
    suspend fun pairBrowser(request: PairRequest): PairedBrowser {
        val phoneName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "ŞifreKasa"
        val handshake = SyncProtocol.acceptPairing(request, phoneName = phoneName)
        val browser = PairedBrowser(
            id = UUID.randomUUID().toString(),
            name = request.browserName,
            relayUrl = request.relayUrl,
            channelId = request.channelId,
            sharedKey = handshake.sharedKeyBase64Url,
            pairedAt = System.currentTimeMillis(),
        )
        vault.addPairedBrowser(browser)
        bridgeRunning = true
        lockManager.syncBridgeActive = true
        SyncBridgeService.start(context)
        connectChannel(browser, initialAck = handshake.ackFrameJson)
        updateStatus(lastError = null)
        return browser
    }

    /** Eşleştirilmiş bir tarayıcıyı kasadan kaldırır ve bağlantısını keser. */
    suspend fun unpairBrowser(browserId: String) {
        val handle = channels.remove(browserId)
        if (handle != null) {
            sendEncrypted(handle, """{"op":"unpaired"}""")
            handle.job.cancel()
            handle.ws?.close()
        }
        vault.removePairedBrowser(browserId)
        val remaining = (vault.state.value as? VaultState.Unlocked)?.data?.pairedBrowsers.orEmpty()
        if (remaining.isEmpty() && bridgeRunning) {
            stopBridge()
        } else {
            updateStatus()
        }
    }

    private fun reconcileChannels(browsers: List<PairedBrowser>) {
        val activeIds = browsers.map { it.id }.toSet()
        for (id in channels.keys.toList()) {
            if (id !in activeIds) {
                channels.remove(id)?.let {
                    it.job.cancel()
                    it.ws?.close()
                }
            }
        }
        for (b in browsers) {
            if (!channels.containsKey(b.id)) {
                connectChannel(b, initialAck = null)
            }
        }
        updateStatus()
    }

    private fun connectChannel(browser: PairedBrowser, initialAck: String?) {
        channels.remove(browser.id)?.let {
            it.job.cancel()
            it.ws?.close()
        }
        val endpoint = SyncProtocol.wsEndpoint(browser.relayUrl, browser.channelId, "phone")
        lateinit var handle: ChannelHandle
        val job = scope.launch {
            var backoffMs = 1500L
            while (isActive && bridgeRunning) {
                val ws = SimpleWebSocket(
                    url = endpoint,
                    onOpen = {
                        handle.connected = true
                        backoffMs = 1500L
                        handle.pendingAck?.let { ack ->
                            if (handle.ws?.send(ack) == true) {
                                handle.pendingAck = null
                            }
                        }
                        updateStatus(lastError = null)
                        (vault.state.value as? VaultState.Unlocked)?.data?.let { data ->
                            sendEncrypted(handle, buildSnapshotJson(data))
                        }
                    },
                    onMessage = { raw ->
                        handleIncoming(handle, raw)
                    },
                    onClosed = { err ->
                        handle.connected = false
                        handle.peerOnline = false
                        updateStatus(lastError = if (bridgeRunning) err else null)
                    },
                )
                handle.ws = ws

                val pingJob = launch {
                    while (isActive && bridgeRunning) {
                        delay(25_000L)
                        if (handle.connected) ws.send("ping")
                    }
                }
                ws.connectAndRun()
                pingJob.cancel()
                if (!bridgeRunning) break
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(20_000L)
            }
        }
        handle = ChannelHandle(browser = browser, job = job, pendingAck = initialAck)
        channels[browser.id] = handle
    }

    private fun handleIncoming(handle: ChannelHandle, raw: String) {
        if (raw == "pong" || raw == "ping") return
        val top = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return
        }
        if (top.optString("sys") == "peer") {
            val online = top.optBoolean("online", false)
            handle.peerOnline = online
            updateStatus()
            if (online) {
                val state = vault.state.value
                if (state is VaultState.Unlocked) {
                    sendEncrypted(handle, buildSnapshotJson(state.data))
                } else {
                    sendEncrypted(handle, """{"op":"vault.locked"}""")
                }
            }
            return
        }

        val plain = try {
            SyncProtocol.openFrame(handle.browser.sharedKey, handle.browser.channelId, raw)
        } catch (_: SyncException) {
            return
        }
        val req = try {
            JSONObject(plain)
        } catch (_: Exception) {
            return
        }
        val reqId = req.optString("id", "")
        val op = req.optString("op", "").ifEmpty { return }

        scope.launch {
            val current = vault.state.value
            if (current !is VaultState.Unlocked) {
                sendEncrypted(handle, buildReply(reqId, ok = false, error = "locked"))
                return@launch
            }
            when (op) {
                "ping" -> sendEncrypted(handle, buildReply(reqId, ok = true))
                "vault.get" -> sendEncrypted(handle, buildSnapshotJson(current.data, replyId = reqId))
                "entry.upsert" -> {
                    val obj = req.optJSONObject("entry")
                    if (obj == null) {
                        sendEncrypted(handle, buildReply(reqId, ok = false, error = "invalid_entry"))
                        return@launch
                    }
                    val now = System.currentTimeMillis()
                    val id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() }
                    val existing = current.data.entries.firstOrNull { it.id == id }
                    val totp = parseTotpFromJson(obj)
                    val entry = LoginEntry(
                        id = id,
                        title = obj.optString("title", "").trim(),
                        username = obj.optString("username", "").trim(),
                        password = obj.optString("password", ""),
                        url = obj.optString("url", "").trim(),
                        notes = obj.optString("notes", ""),
                        totp = totp,
                        passkey = existing?.passkey,
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now,
                    )
                    vault.upsert(entry)
                    sendEncrypted(handle, buildReply(reqId, ok = true, idOut = id))
                }
                "entry.delete" -> {
                    val targetId = req.optString("targetId", "")
                    if (targetId.isNotBlank()) vault.delete(targetId)
                    sendEncrypted(handle, buildReply(reqId, ok = true))
                }
                "note.upsert" -> {
                    val obj = req.optJSONObject("note")
                    if (obj == null) {
                        sendEncrypted(handle, buildReply(reqId, ok = false, error = "invalid_note"))
                        return@launch
                    }
                    val now = System.currentTimeMillis()
                    val id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() }
                    val existing = current.data.notes.firstOrNull { it.id == id }
                    vault.upsertNote(
                        SecureNote(
                            id = id,
                            title = obj.optString("title", "").trim(),
                            content = obj.optString("content", ""),
                            createdAt = existing?.createdAt ?: now,
                            updatedAt = now,
                        ),
                    )
                    sendEncrypted(handle, buildReply(reqId, ok = true, idOut = id))
                }
                "note.delete" -> {
                    val targetId = req.optString("targetId", "")
                    if (targetId.isNotBlank()) vault.deleteNote(targetId)
                    sendEncrypted(handle, buildReply(reqId, ok = true))
                }
                "card.upsert" -> {
                    val obj = req.optJSONObject("card")
                    if (obj == null) {
                        sendEncrypted(handle, buildReply(reqId, ok = false, error = "invalid_card"))
                        return@launch
                    }
                    val now = System.currentTimeMillis()
                    val id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() }
                    val existing = current.data.cards.firstOrNull { it.id == id }
                    vault.upsertCard(
                        CreditCard(
                            id = id,
                            title = obj.optString("title", "").trim(),
                            cardholderName = obj.optString("cardholderName", "").trim(),
                            number = obj.optString("number", "").trim(),
                            expiryMonth = obj.optString("expiryMonth", "").trim(),
                            expiryYear = obj.optString("expiryYear", "").trim(),
                            cvv = obj.optString("cvv", "").trim(),
                            brand = obj.optString("brand", "").trim(),
                            notes = obj.optString("notes", ""),
                            createdAt = existing?.createdAt ?: now,
                            updatedAt = now,
                        ),
                    )
                    sendEncrypted(handle, buildReply(reqId, ok = true, idOut = id))
                }
                "card.delete" -> {
                    val targetId = req.optString("targetId", "")
                    if (targetId.isNotBlank()) vault.deleteCard(targetId)
                    sendEncrypted(handle, buildReply(reqId, ok = true))
                }
                else -> sendEncrypted(handle, buildReply(reqId, ok = false, error = "unknown_op"))
            }
        }
    }

    private fun parseTotpFromJson(obj: JSONObject): TotpConfig? {
        val totpObj = obj.optJSONObject("totp")
        if (totpObj != null) {
            val secret = totpObj.optString("secret", "")
            if (secret.isBlank()) return null
            val alg = when (totpObj.optString("algorithm", "SHA1").uppercase()) {
                "SHA256" -> TotpAlgorithm.SHA256
                "SHA512" -> TotpAlgorithm.SHA512
                else -> TotpAlgorithm.SHA1
            }
            val digits = totpObj.optInt("digits", 6)
            val period = totpObj.optInt("period", 30)
            return try { TotpConfig(secret, alg, digits, period) } catch (_: IllegalArgumentException) { null }
        }
        val raw = obj.optString("totpSecret", "").trim()
        if (raw.isEmpty()) return null
        return try { OtpAuth.parseManual(raw).config } catch (_: OtpAuthException) { null }
    }

    private fun broadcastSnapshot(data: VaultData) {
        val payload = buildSnapshotJson(data)
        for (handle in channels.values) {
            if (handle.connected) sendEncrypted(handle, payload)
        }
    }

    private fun broadcastSimpleEvent(payload: String) {
        for (handle in channels.values) {
            if (handle.connected) sendEncrypted(handle, payload)
        }
    }

    private fun sendEncrypted(handle: ChannelHandle, plaintextJson: String) {
        try {
            val frame = SyncProtocol.sealFrame(handle.browser.sharedKey, handle.browser.channelId, plaintextJson)
            handle.ws?.send(frame)
        } catch (_: Exception) {}
    }

    private fun buildReply(id: String, ok: Boolean, error: String? = null, idOut: String? = null): String =
        JSONObject().apply {
            if (id.isNotEmpty()) put("id", id)
            put("ok", ok)
            if (error != null) put("error", error)
            if (idOut != null) put("itemId", idOut)
        }.toString()

    private fun buildSnapshotJson(data: VaultData, replyId: String? = null): String =
        JSONObject().apply {
            if (!replyId.isNullOrEmpty()) put("id", replyId)
            put("op", "vault.snapshot")
            put("ok", true)
            put("entries", JSONArray().apply {
                for (e in data.entries) {
                    put(JSONObject().apply {
                        put("id", e.id)
                        put("title", e.title)
                        put("username", e.username)
                        put("password", e.password)
                        put("url", e.url)
                        put("notes", e.notes)
                        put("createdAt", e.createdAt)
                        put("updatedAt", e.updatedAt)
                        e.totp?.let { t ->
                            put("totp", JSONObject().apply {
                                put("secret", t.secret)
                                put("algorithm", t.algorithm.name)
                                put("digits", t.digits)
                                put("period", t.period)
                            })
                        }
                        if (e.passkey != null) {
                            put("hasPasskey", true)
                            put("passkeyRpId", e.passkey!!.rpId)
                        }
                    })
                }
            })
            put("notes", JSONArray().apply {
                for (n in data.notes) {
                    put(JSONObject().apply {
                        put("id", n.id)
                        put("title", n.title)
                        put("content", n.content)
                        put("createdAt", n.createdAt)
                        put("updatedAt", n.updatedAt)
                    })
                }
            })
            put("cards", JSONArray().apply {
                for (c in data.cards) {
                    put(JSONObject().apply {
                        put("id", c.id)
                        put("title", c.title)
                        put("cardholderName", c.cardholderName)
                        put("number", c.number)
                        put("expiryMonth", c.expiryMonth)
                        put("expiryYear", c.expiryYear)
                        put("cvv", c.cvv)
                        put("brand", c.brand)
                        put("notes", c.notes)
                        put("createdAt", c.createdAt)
                        put("updatedAt", c.updatedAt)
                    })
                }
            })
        }.toString()

    private fun updateStatus(lastError: String? = _status.value.lastError) {
        val connected = channels.values.count { it.connected }
        val peers = channels.values.count { it.peerOnline }
        _status.value = SyncStatus(
            active = bridgeRunning,
            connectedChannels = connected,
            onlinePeers = peers,
            lastError = lastError,
        )
    }
}

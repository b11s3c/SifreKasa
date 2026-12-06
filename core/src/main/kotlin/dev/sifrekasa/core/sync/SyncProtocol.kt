package dev.sifrekasa.core.sync

import com.google.crypto.tink.subtle.AesGcmJce
import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.X25519
import dev.sifrekasa.core.passkey.Base64Url
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.URI
import java.net.URLDecoder
import java.security.GeneralSecurityException

class SyncException(message: String) : Exception(message)

/**
 * Eklentinin eşleştirme QR kodundan çözülen istek:
 * `sifrekasa://pair?v=1&r=<aktarıcı>&c=<kanalId>&k=<eklentiAçıkAnahtarı>&n=<tarayıcıAdı>&e=<bitiş>`
 */
data class PairRequest(
    val relayUrl: String,
    val channelId: String,
    val channelIdBytes: ByteArray,
    val extensionPublicKey: ByteArray,
    val browserName: String,
    val expiresAt: Long,
) {
    override fun toString(): String = "PairRequest(browser=$browserName, relay=$relayUrl)"

    companion object {
        private const val MAX_LIFETIME_SECONDS = 600L

        fun isPairUri(text: String): Boolean = text.trim().startsWith("sifrekasa://pair?", ignoreCase = true)

        /** @throws SyncException QR geçersiz ya da süresi dolmuşsa */
        fun parse(text: String, nowSeconds: Long, allowInsecureLocalRelay: Boolean = false): PairRequest {
            val uri = try {
                URI(text.trim())
            } catch (_: Exception) {
                throw SyncException("Geçersiz eşleştirme QR kodu")
            }
            if (!uri.scheme.equals("sifrekasa", ignoreCase = true) || !uri.host.equals("pair", ignoreCase = true)) {
                throw SyncException("Eşleştirme QR kodu değil")
            }
            val params = HashMap<String, String>()
            uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.forEach { pair ->
                val k = pair.substringBefore('=')
                val v = pair.substringAfter('=', "")
                try {
                    params[URLDecoder.decode(k, "UTF-8")] = URLDecoder.decode(v, "UTF-8")
                } catch (_: IllegalArgumentException) {
                    throw SyncException("Geçersiz QR parametreleri")
                }
            }
            if (params["v"] != "1") throw SyncException("Desteklenmeyen eşleştirme sürümü")
            val relayUrl = normalizeRelayUrl(params["r"].orEmpty(), allowInsecureLocalRelay)
                ?: throw SyncException("Geçersiz aktarıcı adresi")
            val channelId = params["c"].orEmpty()
            val channelBytes = try {
                Base64Url.decode(channelId)
            } catch (_: IllegalArgumentException) {
                throw SyncException("Geçersiz kanal kimliği")
            }
            if (channelBytes.size != 16) throw SyncException("Geçersiz kanal kimliği")
            val pubKey = try {
                Base64Url.decode(params["k"].orEmpty())
            } catch (_: IllegalArgumentException) {
                throw SyncException("Geçersiz açık anahtar")
            }
            if (pubKey.size != 32) throw SyncException("Geçersiz açık anahtar")
            val expiresAt = params["e"]?.toLongOrNull() ?: throw SyncException("Geçersiz süre bilgisi")
            if (expiresAt < nowSeconds - 15) throw SyncException("Eşleştirme QR kodunun süresi dolmuş")
            if (expiresAt > nowSeconds + MAX_LIFETIME_SECONDS) throw SyncException("Geçersiz süre bilgisi")
            val browserName = params["n"].orEmpty().trim().take(64).ifEmpty { "Tarayıcı" }
            return PairRequest(relayUrl, channelId, channelBytes, pubKey, browserName, expiresAt)
        }

        private fun normalizeRelayUrl(raw: String, allowInsecureLocalRelay: Boolean): String? {
            return try {
                val u = URI(raw.trim())
                val host = u.host?.lowercase() ?: return null
                val local = host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2"
                val okScheme = u.scheme == "https" || (allowInsecureLocalRelay && local && u.scheme == "http")
                if (!okScheme || u.userInfo != null || u.query != null || u.fragment != null) return null
                val port = if (u.port != -1) ":${u.port}" else ""
                val path = u.path.orEmpty().trimEnd('/')
                "${u.scheme}://$host$port$path"
            } catch (_: Exception) {
                null
            }
        }
    }
}

data class PairHandshake(
    /** Base64url 32 baytlık kalıcı paylaşılan simetrik anahtar. */
    val sharedKeyBase64Url: String,
    /** Eklentiye WebSocket üzerinden gönderilecek ilk el sıkışma JSON çerçevesi. */
    val ackFrameJson: String,
) {
    override fun toString(): String = "PairHandshake()"
}

/**
 * Telefon ve eşleştirilmiş tarayıcı eklentisi arasındaki uçtan uca şifreli canlı senkronizasyon protokolü (v1).
 *
 * Eşleştirme:
 *   paylaşılan = X25519(telefonÖzel, eklentiAçık)
 *   kanalAnahtarı = HKDF-SHA256(ikm = paylaşılan, tuz = kanalIdBaytları,
 *                               bilgi = "SifreKasa/pair/v1" || eklentiAçık || telefonAçık, 32 bayt)
 *
 * Mesaj çerçevesi:
 *   kutu = AES-256-GCM(kanalAnahtarı, rastgele 12 bayt nonce, düzMetinJson, AD = "SifreKasa/sync/v1|" || kanalId)
 *   çerçeve = {"v":1,"c":"<Base64url(nonce || şifreli || etiket)>"}
 */
object SyncProtocol {
    private const val PAIR_LABEL = "SifreKasa/pair/v1"
    private const val SYNC_LABEL = "SifreKasa/sync/v1"
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Telefon tarafında eşleştirmeyi tamamlar: paylaşılan kanal anahtarını türetir ve
     * eklentinin aynı anahtarı türetebilmesi için `pair_ack` çerçevesini üretir.
     */
    fun acceptPairing(request: PairRequest, phoneName: String = "ŞifreKasa"): PairHandshake {
        val privateKey = X25519.generatePrivateKey()
        var shared: ByteArray? = null
        var channelKey: ByteArray? = null
        try {
            val publicKey = X25519.publicFromPrivate(privateKey)
            shared = X25519.computeSharedSecret(privateKey, request.extensionPublicKey)
            if (shared.all { it == 0.toByte() }) throw SyncException("Geçersiz açık anahtar")
            channelKey = Hkdf.computeHkdf(
                "HMACSHA256",
                shared,
                request.channelIdBytes,
                PAIR_LABEL.toByteArray(Charsets.US_ASCII) + request.extensionPublicKey + publicKey,
                32,
            )
            val ackPayload = buildJsonObject {
                put("op", "paired")
                put("phoneName", phoneName)
            }.toString()
            val box = encryptRaw(channelKey, request.channelId, ackPayload)
            val frame = buildJsonObject {
                put("t", "pair_ack")
                put("k", Base64Url.encode(publicKey))
                put("c", Base64Url.encode(box))
            }.toString()
            return PairHandshake(
                sharedKeyBase64Url = Base64Url.encode(channelKey),
                ackFrameJson = frame,
            )
        } catch (e: GeneralSecurityException) {
            throw SyncException("Eşleştirme şifrelemesi başarısız")
        } finally {
            privateKey.fill(0)
            shared?.fill(0)
            channelKey?.fill(0)
        }
    }

    /** Düz JSON metnini eşleştirilmiş kanal için şifreli WebSocket çerçevesine sarar. */
    fun sealFrame(sharedKeyBase64Url: String, channelId: String, plaintextJson: String): String {
        val key = Base64Url.decode(sharedKeyBase64Url)
        try {
            val box = encryptRaw(key, channelId, plaintextJson)
            return buildJsonObject {
                put("v", 1)
                put("c", Base64Url.encode(box))
            }.toString()
        } catch (_: GeneralSecurityException) {
            throw SyncException("Çerçeve şifrelenemedi")
        } finally {
            key.fill(0)
        }
    }

    /** Şifreli WebSocket çerçevesini çözer ve düz JSON metnini döndürür. */
    fun openFrame(sharedKeyBase64Url: String, channelId: String, frameJson: String): String {
        val obj: JsonObject = try {
            json.parseToJsonElement(frameJson).jsonObject
        } catch (_: Exception) {
            throw SyncException("Geçersiz çerçeve")
        }
        if (obj["v"]?.jsonPrimitive?.intOrNull != 1) throw SyncException("Desteklenmeyen çerçeve sürümü")
        val c = obj["c"]?.jsonPrimitive?.contentOrNull ?: throw SyncException("Eksik şifreli içerik")
        val box = try {
            Base64Url.decode(c)
        } catch (_: IllegalArgumentException) {
            throw SyncException("Geçersiz şifreli içerik")
        }
        val key = Base64Url.decode(sharedKeyBase64Url)
        try {
            val plain = AesGcmJce(key).decrypt(box, associatedData(channelId))
            return plain.toString(Charsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            throw SyncException("Çerçeve doğrulanamadı")
        } finally {
            key.fill(0)
        }
    }

    private fun encryptRaw(key: ByteArray, channelId: String, plaintext: String): ByteArray {
        val bytes = plaintext.toByteArray(Charsets.UTF_8)
        try {
            return AesGcmJce(key).encrypt(bytes, associatedData(channelId))
        } finally {
            bytes.fill(0)
        }
    }

    fun associatedData(channelId: String): ByteArray = "$SYNC_LABEL|$channelId".toByteArray(Charsets.UTF_8)

    /** Aktarıcı HTTP/HTTPS adresini WebSocket URL'sine dönüştürür. */
    fun wsEndpoint(relayUrl: String, channelId: String, role: String): String {
        val wsBase = when {
            relayUrl.startsWith("https://") -> "wss://" + relayUrl.removePrefix("https://")
            relayUrl.startsWith("http://") -> "ws://" + relayUrl.removePrefix("http://")
            else -> relayUrl
        }.trimEnd('/')
        return "$wsBase/v1/pair/$channelId?role=$role"
    }
}

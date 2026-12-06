package dev.sifrekasa.core

import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.X25519
import dev.sifrekasa.core.passkey.Base64Url
import dev.sifrekasa.core.sync.PairRequest
import dev.sifrekasa.core.sync.SyncException
import dev.sifrekasa.core.sync.SyncProtocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.SecureRandom

class SyncProtocolTest {

    @Test
    fun pairingHandshakeAndBidirectionalFramesWork() {
        val extPriv = X25519.generatePrivateKey()
        val extPub = X25519.publicFromPrivate(extPriv)
        val channelBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val channelId = Base64Url.encode(channelBytes)
        val now = 1_700_000_000L
        val uri = "sifrekasa://pair?v=1&r=https%3A%2F%2Frelay.example&c=$channelId&k=${Base64Url.encode(extPub)}&n=Chrome&e=${now + 120}"

        val req = PairRequest.parse(uri, now)
        assertEquals("Chrome", req.browserName)
        assertEquals("https://relay.example", req.relayUrl)

        val handshake = SyncProtocol.acceptPairing(req, phoneName = "Pixel")
        val ackObj = Json.parseToJsonElement(handshake.ackFrameJson).jsonObject
        assertEquals("pair_ack", ackObj["t"]!!.jsonPrimitive.content)
        val phonePub = Base64Url.decode(ackObj["k"]!!.jsonPrimitive.content)

        // Eklenti tarafının aynı anahtarı türetmesi:
        val extShared = X25519.computeSharedSecret(extPriv, phonePub)
        val extKey = Hkdf.computeHkdf(
            "HMACSHA256",
            extShared,
            channelBytes,
            "SifreKasa/pair/v1".toByteArray(Charsets.US_ASCII) + extPub + phonePub,
            32,
        )
        assertEquals(Base64Url.encode(extKey), handshake.sharedKeyBase64Url)

        // Çift yönlü şifreli çerçeve testi
        val frame = SyncProtocol.sealFrame(handshake.sharedKeyBase64Url, channelId, """{"op":"vault.get"}""")
        val opened = SyncProtocol.openFrame(handshake.sharedKeyBase64Url, channelId, frame)
        assertEquals("""{"op":"vault.get"}""", opened)

        // Yanlış kanal kimliği ile açılmamalı (AD doğrulaması)
        assertThrows(SyncException::class.java) {
            SyncProtocol.openFrame(handshake.sharedKeyBase64Url, "AAAAAAAAAAAAAAAAAAAAAA", frame)
        }
    }
}

package dev.sifrekasa.core

import dev.sifrekasa.core.model.CreditCard
import dev.sifrekasa.core.model.LoginEntry
import dev.sifrekasa.core.model.SecureNote
import dev.sifrekasa.core.model.VaultData
import dev.sifrekasa.core.passkey.Base64Url
import dev.sifrekasa.core.passkey.Passkey
import dev.sifrekasa.core.passkey.PasskeyCrypto
import java.util.Base64
import dev.sifrekasa.core.totp.TotpAlgorithm
import dev.sifrekasa.core.totp.TotpConfig
import dev.sifrekasa.core.vault.ExternalFormat
import dev.sifrekasa.core.vault.ExternalPortability
import dev.sifrekasa.core.vault.VaultMerge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ExternalPortabilityTest {

    private fun sampleVault(): VaultData {
        val generated = PasskeyCrypto.generate()
        val passkey = Passkey(
            credentialId = Base64Url.encode(byteArrayOf(10, 20, 30, 40)),
            rpId = "github.com",
            rpName = "GitHub",
            userHandle = Base64Url.encode(byteArrayOf(1, 2, 3, 4)),
            userName = "ali@example.com",
            userDisplayName = "Ali",
            privateKey = Base64.getEncoder().encodeToString(generated.privateKeyPkcs8),
            createdAt = 1_700_000_000_000L,
        )
        return VaultData(
            entries = listOf(
                LoginEntry(
                    id = "login-1",
                    title = "GitHub",
                    username = "ali@example.com",
                    password = "s3cr3t,with\"quote",
                    url = "https://github.com",
                    notes = "Line1\nLine2",
                    totp = TotpConfig(secret = "JBSWY3DPEHPK3PXP", algorithm = TotpAlgorithm.SHA256, digits = 6, period = 30),
                    passkey = passkey,
                    createdAt = 1_700_000_000_000L,
                    updatedAt = 1_700_000_010_000L,
                ),
            ),
            notes = listOf(
                SecureNote(
                    id = "note-1",
                    title = "Wi-Fi Şifresi",
                    content = "Ev ağı: SuperPass123",
                    createdAt = 1_700_000_000_000L,
                    updatedAt = 1_700_000_020_000L,
                ),
            ),
            cards = listOf(
                CreditCard(
                    id = "card-1",
                    title = "Kişisel Visa",
                    cardholderName = "Ali Yılmaz",
                    number = "4532015112830366",
                    expiryMonth = "08",
                    expiryYear = "2029",
                    cvv = "321",
                    brand = "Visa",
                    notes = "Alışveriş kartı",
                    createdAt = 1_700_000_000_000L,
                    updatedAt = 1_700_000_030_000L,
                ),
            ),
        )
    }

    @Test
    fun csvRoundTripPreservesLoginsAndTotp() {
        val bytes = ExternalPortability.export(sampleVault(), ExternalFormat.CSV)
        assertEquals(ExternalFormat.CSV, ExternalPortability.detectFormat(bytes))
        val imported = ExternalPortability.import(bytes)
        assertEquals(1, imported.entries.size)
        val e = imported.entries.first()
        assertEquals("GitHub", e.title)
        assertEquals("ali@example.com", e.username)
        assertEquals("s3cr3t,with\"quote", e.password)
        assertEquals("Line1\nLine2", e.notes)
        assertEquals("JBSWY3DPEHPK3PXP", e.totp?.secret)
        assertEquals(TotpAlgorithm.SHA256, e.totp?.algorithm)
    }

    @Test
    fun bitwardenJsonRoundTripPreservesAllTypesIncludingPasskey() {
        val original = sampleVault()
        val bytes = ExternalPortability.export(original, ExternalFormat.BITWARDEN_JSON)
        assertEquals(ExternalFormat.BITWARDEN_JSON, ExternalPortability.detectFormat(bytes))
        val imported = ExternalPortability.import(bytes)

        assertEquals(1, imported.entries.size)
        assertEquals(1, imported.notes.size)
        assertEquals(1, imported.cards.size)

        val e = imported.entries.first()
        assertEquals("GitHub", e.title)
        assertEquals("JBSWY3DPEHPK3PXP", e.totp?.secret)
        assertNotNull(e.passkey)
        assertEquals(original.entries.first().passkey?.credentialId, e.passkey?.credentialId)
        assertEquals(original.entries.first().passkey?.privateKey, e.passkey?.privateKey)

        assertEquals("Wi-Fi Şifresi", imported.notes.first().title)
        assertEquals("Ev ağı: SuperPass123", imported.notes.first().content)

        val c = imported.cards.first()
        assertEquals("4532015112830366", c.number)
        assertEquals("321", c.cvv)
        assertEquals("Visa", c.brand)
    }

    @Test
    fun fidoCxfRoundTripPreservesPasskeyTotpNotesAndCards() {
        val original = sampleVault()
        val bytes = ExternalPortability.export(original, ExternalFormat.FIDO_CXF)
        assertEquals(ExternalFormat.FIDO_CXF, ExternalPortability.detectFormat(bytes))
        val imported = ExternalPortability.import(bytes)

        assertEquals(1, imported.entries.size)
        assertEquals(1, imported.notes.size)
        assertEquals(1, imported.cards.size)

        val e = imported.entries.first()
        assertEquals("GitHub", e.title)
        assertEquals("JBSWY3DPEHPK3PXP", e.totp?.secret)
        assertNotNull(e.passkey)
        assertEquals(original.entries.first().passkey?.privateKey, e.passkey?.privateKey)
        assertEquals("Wi-Fi Şifresi", imported.notes.first().title)
        assertEquals("4532015112830366", imported.cards.first().number)
    }

    @Test
    fun vaultMergeHandlesNotesAndCards() {
        val base = sampleVault()
        val incoming = VaultData(
            notes = listOf(
                base.notes.first().copy(content = "Yeni içerik", updatedAt = base.notes.first().updatedAt + 1000),
                SecureNote(id = "note-2", title = "Yeni not", content = "İçerik", createdAt = 1, updatedAt = 1),
            ),
            cards = listOf(
                CreditCard(id = "card-2", title = "İş Kartı", number = "5555444433332222", createdAt = 1, updatedAt = 1),
            ),
        )
        val merged = VaultMerge.merge(base, incoming)
        assertEquals(2, merged.added)
        assertEquals(1, merged.updated)
        assertEquals(2, merged.data.notes.size)
        assertEquals("Yeni içerik", merged.data.notes.first { it.id == "note-1" }.content)
        assertEquals(2, merged.data.cards.size)
    }
}

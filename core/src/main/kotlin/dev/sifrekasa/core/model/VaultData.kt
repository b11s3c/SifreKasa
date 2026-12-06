package dev.sifrekasa.core.model

import dev.sifrekasa.core.passkey.Passkey
import dev.sifrekasa.core.totp.TotpConfig
import kotlinx.serialization.Serializable

@Serializable
data class LoginEntry(
    val id: String,
    val title: String = "",
    val username: String = "",
    val password: String = "",
    val url: String = "",
    val notes: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** Bu kayda bağlı 2FA (TOTP) ayarı; yoksa null. */
    val totp: TotpConfig? = null,
    /** Bu kayda bağlı geçiş anahtarı; yoksa null. */
    val passkey: Passkey? = null,
) {
    // Yanlışlıkla loglanırsa gizli alanlar görünmesin.
    override fun toString(): String = "LoginEntry(id=$id)"
}

@Serializable
data class SecureNote(
    val id: String,
    val title: String = "",
    val content: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    override fun toString(): String = "SecureNote(id=$id)"
}

@Serializable
data class CreditCard(
    val id: String,
    val title: String = "",
    val cardholderName: String = "",
    val number: String = "",
    val expiryMonth: String = "",
    val expiryYear: String = "",
    val cvv: String = "",
    val brand: String = "",
    val notes: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    override fun toString(): String = "CreditCard(id=$id)"
}

/**
 * Eşleştirilmiş bir tarayıcı eklentisinin bağlantı bilgileri.
 * Kasa içinde şifreli tutulur; dışa aktarım dosyalarına girmez.
 */
@Serializable
data class PairedBrowser(
    val id: String,
    val name: String = "",
    val relayUrl: String,
    /** Base64url 16 baytlık kanal kimliği. */
    val channelId: String,
    /** Base64url 32 baytlık uçtan uca şifreleme anahtarı (X25519 + HKDF-SHA256). */
    val sharedKey: String,
    val pairedAt: Long = 0,
) {
    override fun toString(): String = "PairedBrowser(id=$id, name=$name)"
}

/** Kasanın şifresi çözülmüş içeriği. Yeni alanlar varsayılan değerle eklenir; eski dosyalar okunmaya devam eder. */
@Serializable
data class VaultData(
    val schema: Int = 1,
    val entries: List<LoginEntry> = emptyList(),
    val notes: List<SecureNote> = emptyList(),
    val cards: List<CreditCard> = emptyList(),
    /** Otomatik/elle yedek için saklanan anahtar; yedekleme kurulmadıysa null. Dışa aktarılan dosyaya girmez. */
    val backup: BackupConfig? = null,
    /** Eşleştirilmiş tarayıcı eklentileri; cihaza özgüdür, dışa aktarılan dosyaya girmez. */
    val pairedBrowsers: List<PairedBrowser> = emptyList(),
) {
    override fun toString(): String =
        "VaultData(entries=${entries.size}, notes=${notes.size}, cards=${cards.size})"
}

/**
 * Yedek parolasından Argon2id ile türetilmiş anahtar ve türetme parametreleri.
 * Parolanın kendisi saklanmaz; anahtar kasanın içinde (şifreli) durur ki kasa açıkken
 * parola sormadan yedek yazılabilsin. Bayt dizileri Base64'tür.
 */
@Serializable
data class BackupConfig(
    val opsLimit: Int,
    val memKiB: Int,
    val salt: String,
    val key: String,
) {
    override fun toString(): String = "BackupConfig()"
}

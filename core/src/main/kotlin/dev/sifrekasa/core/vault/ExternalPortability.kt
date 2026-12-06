package dev.sifrekasa.core.vault

import dev.sifrekasa.core.model.CreditCard
import dev.sifrekasa.core.model.LoginEntry
import dev.sifrekasa.core.model.SecureNote
import dev.sifrekasa.core.model.VaultData
import dev.sifrekasa.core.passkey.Base64Url
import dev.sifrekasa.core.passkey.Passkey
import dev.sifrekasa.core.totp.OtpAuth
import dev.sifrekasa.core.totp.OtpAuthException
import dev.sifrekasa.core.totp.TotpAlgorithm
import dev.sifrekasa.core.totp.TotpConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.util.Base64
import java.util.UUID

enum class ExternalFormat(val extension: String, val mimeType: String, val label: String) {
    CSV("csv", "text/csv", "CSV (Chrome / Bitwarden)"),
    BITWARDEN_JSON("json", "application/json", "Bitwarden JSON"),
    FIDO_CXF("json", "application/json", "FIDO CXF (Passkey + 2FA + Tümü)"),
}

/**
 * Diğer şifre yöneticileriyle uyumlu içe/dışa aktarım:
 * - Chrome / Firefox / Bitwarden CSV (şifre + 2FA/TOTP + notlar)
 * - Bitwarden JSON (şifre + 2FA/TOTP + geçiş anahtarı + güvenli not + kredi kartı)
 * - FIDO Credential Exchange Format / CXF JSON (şifre + 2FA/TOTP + geçiş anahtarı + güvenli not + kredi kartı)
 *
 * Uyarı: Bu biçimler düz metindir (şifresiz). Kullanıcıya dışa aktarım öncesi açık uyarı gösterilmelidir.
 */
object ExternalPortability {
    private val prettyJson = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val parserJson = Json { ignoreUnknownKeys = true }

    /** Dosyanın dış biçimini otomatik algılar; tanınmazsa null döner. */
    fun detectFormat(bytes: ByteArray): ExternalFormat? {
        if (ExportFormat.looksLikeExport(bytes)) return null
        val text = bytes.toString(Charsets.UTF_8).trimStart('\uFEFF').trim()
        if (text.isEmpty()) return null
        if (text.startsWith("{")) {
            return try {
                val obj = parserJson.parseToJsonElement(text).jsonObject
                when {
                    obj["accounts"] is JsonArray && obj["version"] != null -> ExternalFormat.FIDO_CXF
                    obj["items"] is JsonArray -> ExternalFormat.BITWARDEN_JSON
                    else -> null
                }
            } catch (_: Exception) {
                null
            }
        }
        val firstLine = text.lineSequence().firstOrNull()?.lowercase().orEmpty()
        if (',' in firstLine && (firstLine.contains("password") || firstLine.contains("login_password") || firstLine.contains("username") || firstLine.contains("url"))) {
            return ExternalFormat.CSV
        }
        return null
    }

    fun export(data: VaultData, format: ExternalFormat, nowMs: Long = System.currentTimeMillis()): ByteArray =
        when (format) {
            ExternalFormat.CSV -> exportCsv(data).toByteArray(Charsets.UTF_8)
            ExternalFormat.BITWARDEN_JSON -> exportBitwardenJson(data).toByteArray(Charsets.UTF_8)
            ExternalFormat.FIDO_CXF -> exportCxfJson(data, nowMs).toByteArray(Charsets.UTF_8)
        }

    /** @throws VaultFormatException dosya biçimi geçersiz ya da desteklenmiyorsa */
    fun import(bytes: ByteArray, format: ExternalFormat? = null, nowMs: Long = System.currentTimeMillis()): VaultData {
        val actual = format ?: detectFormat(bytes)
            ?: throw VaultFormatException("Dosya biçimi tanınamadı (.skx, CSV, Bitwarden JSON veya FIDO CXF bekleniyor)")
        val text = bytes.toString(Charsets.UTF_8).trimStart('\uFEFF')
        return when (actual) {
            ExternalFormat.CSV -> importCsv(text, nowMs)
            ExternalFormat.BITWARDEN_JSON -> importBitwardenJson(text, nowMs)
            ExternalFormat.FIDO_CXF -> importCxfJson(text, nowMs)
        }
    }

    // region CSV (Chrome / Firefox / Bitwarden uyumlu)

    private fun exportCsv(data: VaultData): String {
        val sb = StringBuilder()
        sb.appendLine("name,url,username,password,note,totp")
        for (e in data.entries) {
            val totpUri = e.totp?.let { OtpAuth.format(it, e.title, e.username) }.orEmpty()
            sb.appendLine(
                listOf(e.title, e.url, e.username, e.password, e.notes, totpUri).joinToString(",") { csvEscape(it) }
            )
        }
        return sb.toString()
    }

    private fun importCsv(text: String, nowMs: Long): VaultData {
        val rows = parseCsvRows(text)
        if (rows.isEmpty()) throw VaultFormatException("CSV dosyası boş")
        val header = rows.first().map { it.trim().lowercase() }
        fun col(row: List<String>, vararg names: String): String {
            for (n in names) {
                val idx = header.indexOf(n)
                if (idx >= 0 && idx < row.size) return row[idx]
            }
            return ""
        }

        val entries = mutableListOf<LoginEntry>()
        val notes = mutableListOf<SecureNote>()
        for (row in rows.drop(1)) {
            if (row.all { it.isBlank() }) continue
            val type = col(row, "type").lowercase()
            val title = col(row, "name", "title", "service")
            val noteText = col(row, "notes", "note")
            if (type == "note") {
                if (title.isNotBlank() || noteText.isNotBlank()) {
                    notes += SecureNote(
                        id = UUID.randomUUID().toString(),
                        title = title.ifBlank { "Not" },
                        content = noteText,
                        createdAt = nowMs,
                        updatedAt = nowMs,
                    )
                }
                continue
            }
            val url = col(row, "url", "login_uri", "website", "origin")
            val username = col(row, "username", "login_username", "email", "user")
            val password = col(row, "password", "login_password", "pass")
            val totpRaw = col(row, "totp", "login_totp", "otp", "2fa")
            val totp = parseTotpQuiet(totpRaw)
            if (title.isBlank() && url.isBlank() && username.isBlank() && password.isBlank() && totp == null) continue
            entries += LoginEntry(
                id = UUID.randomUUID().toString(),
                title = title.ifBlank { url.removePrefix("https://").removePrefix("http://").substringBefore("/") },
                username = username,
                password = password,
                url = url,
                notes = noteText,
                totp = totp,
                createdAt = nowMs,
                updatedAt = nowMs,
            )
        }
        return VaultData(entries = entries, notes = notes)
    }

    private fun csvEscape(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"${value.replace("\"", "\"\"")}\"" else value
    }

    private fun parseCsvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    cell.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        row.add(cell.toString())
                        cell.setLength(0)
                    }
                    '\r' -> {
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                        row.add(cell.toString())
                        cell.setLength(0)
                        rows.add(row)
                        row = mutableListOf()
                    }
                    '\n' -> {
                        row.add(cell.toString())
                        cell.setLength(0)
                        rows.add(row)
                        row = mutableListOf()
                    }
                    else -> cell.append(c)
                }
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString())
            rows.add(row)
        }
        return rows
    }

    // endregion

    // region Bitwarden JSON

    private fun exportBitwardenJson(data: VaultData): String {
        val root = buildJsonObject {
            put("encrypted", false)
            put("items", buildJsonArray {
                for (e in data.entries) {
                    add(buildJsonObject {
                        put("id", e.id)
                        put("type", 1)
                        put("name", e.title)
                        if (e.notes.isNotEmpty()) put("notes", e.notes)
                        put("login", buildJsonObject {
                            if (e.url.isNotBlank()) {
                                put("uris", buildJsonArray {
                                    add(buildJsonObject { put("uri", e.url) })
                                })
                            }
                            put("username", e.username)
                            put("password", e.password)
                            e.totp?.let { put("totp", OtpAuth.format(it, e.title, e.username)) }
                            e.passkey?.let { pk ->
                                put("fido2Credentials", buildJsonArray {
                                    add(buildJsonObject {
                                        put("credentialId", pk.credentialId)
                                        put("keyType", "public-key")
                                        put("keyAlgorithm", "ECDSA")
                                        put("keyCurve", "P-256")
                                        put("keyValue", Base64Url.encode(Base64.getDecoder().decode(pk.privateKey)))
                                        put("rpId", pk.rpId)
                                        put("rpName", pk.rpName)
                                        put("userHandle", pk.userHandle)
                                        put("userName", pk.userName)
                                        put("userDisplayName", pk.userDisplayName)
                                        put("counter", "0")
                                    })
                                })
                            }
                        })
                    })
                }
                for (n in data.notes) {
                    add(buildJsonObject {
                        put("id", n.id)
                        put("type", 2)
                        put("name", n.title)
                        put("notes", n.content)
                        put("secureNote", buildJsonObject { put("type", 0) })
                    })
                }
                for (c in data.cards) {
                    add(buildJsonObject {
                        put("id", c.id)
                        put("type", 3)
                        put("name", c.title)
                        if (c.notes.isNotEmpty()) put("notes", c.notes)
                        put("card", buildJsonObject {
                            put("cardholderName", c.cardholderName)
                            put("brand", c.brand)
                            put("number", c.number)
                            put("expMonth", c.expiryMonth)
                            put("expYear", c.expiryYear)
                            put("code", c.cvv)
                        })
                    })
                }
            })
        }
        return prettyJson.encodeToString(JsonObject.serializer(), root)
    }

    private fun importBitwardenJson(text: String, nowMs: Long): VaultData {
        val root = try {
            parserJson.parseToJsonElement(text).jsonObject
        } catch (e: Exception) {
            throw VaultFormatException("Geçersiz Bitwarden JSON dosyası")
        }
        if (root["encrypted"]?.jsonPrimitive?.contentOrNull == "true") {
            throw VaultFormatException("Şifreli Bitwarden JSON desteklenmiyor; Bitwarden'dan şifresiz JSON dışa aktar.")
        }
        val items = root["items"] as? JsonArray ?: throw VaultFormatException("Bitwarden JSON içinde 'items' listesi yok")
        val entries = mutableListOf<LoginEntry>()
        val notes = mutableListOf<SecureNote>()
        val cards = mutableListOf<CreditCard>()

        for (el in items) {
            val item = el as? JsonObject ?: continue
            val id = item.str("id").ifBlank { UUID.randomUUID().toString() }
            val type = item["type"]?.jsonPrimitive?.intOrNull ?: continue
            val name = item.str("name")
            val itemNotes = item.str("notes")
            when (type) {
                1 -> {
                    val login = item["login"] as? JsonObject ?: continue
                    val uris = (login["uris"] as? JsonArray).orEmpty()
                    val url = uris.firstOrNull()?.let { (it as? JsonObject)?.str("uri") }.orEmpty()
                    val username = login.str("username")
                    val password = login.str("password")
                    val totp = parseTotpQuiet(login.str("totp"))
                    val passkey = (login["fido2Credentials"] as? JsonArray)
                        ?.firstOrNull()
                        ?.let { it as? JsonObject }
                        ?.let { f -> parseBitwardenPasskey(f, nowMs) }
                    entries += LoginEntry(
                        id = id,
                        title = name,
                        username = username,
                        password = password,
                        url = url,
                        notes = itemNotes,
                        totp = totp,
                        passkey = passkey,
                        createdAt = nowMs,
                        updatedAt = nowMs,
                    )
                }
                2 -> {
                    notes += SecureNote(
                        id = id,
                        title = name,
                        content = itemNotes,
                        createdAt = nowMs,
                        updatedAt = nowMs,
                    )
                }
                3 -> {
                    val card = item["card"] as? JsonObject ?: continue
                    cards += CreditCard(
                        id = id,
                        title = name,
                        cardholderName = card.str("cardholderName"),
                        number = card.str("number"),
                        expiryMonth = card.str("expMonth"),
                        expiryYear = card.str("expYear"),
                        cvv = card.str("code"),
                        brand = card.str("brand"),
                        notes = itemNotes,
                        createdAt = nowMs,
                        updatedAt = nowMs,
                    )
                }
            }
        }
        return VaultData(entries = entries, notes = notes, cards = cards)
    }

    private fun parseBitwardenPasskey(obj: JsonObject, nowMs: Long): Passkey? {
        val credId = obj.str("credentialId")
        val rpId = obj.str("rpId")
        val userHandle = obj.str("userHandle")
        val keyValue = obj.str("keyValue")
        if (credId.isBlank() || rpId.isBlank() || keyValue.isBlank()) return null
        val pkcs8StdBase64 = try {
            Base64.getEncoder().encodeToString(Base64Url.decode(keyValue))
        } catch (_: IllegalArgumentException) {
            return null
        }
        return Passkey(
            credentialId = credId,
            rpId = rpId,
            rpName = obj.str("rpName"),
            userHandle = userHandle,
            userName = obj.str("userName"),
            userDisplayName = obj.str("userDisplayName"),
            privateKey = pkcs8StdBase64,
            createdAt = nowMs,
        )
    }

    // endregion

    // region FIDO Credential Exchange Format (CXF JSON)

    private fun exportCxfJson(data: VaultData, nowMs: Long): String {
        val root = buildJsonObject {
            put("version", buildJsonObject {
                put("major", 0)
                put("minor", 0)
            })
            put("exporter", "SifreKasa")
            put("timestamp", nowMs / 1000)
            put("accounts", buildJsonArray {
                add(buildJsonObject {
                    put("id", "default")
                    put("userName", "")
                    put("collections", buildJsonArray {})
                    put("items", buildJsonArray {
                        for (e in data.entries) {
                            add(buildJsonObject {
                                put("id", e.id)
                                put("creationAt", e.createdAt / 1000)
                                put("modifiedAt", e.updatedAt / 1000)
                                put("title", e.title)
                                put("credentials", buildJsonArray {
                                    if (e.username.isNotEmpty() || e.password.isNotEmpty() || e.url.isNotEmpty()) {
                                        add(buildJsonObject {
                                            put("type", "basic-auth")
                                            if (e.url.isNotBlank()) {
                                                put("urls", buildJsonArray { add(JsonPrimitive(e.url)) })
                                            }
                                            if (e.username.isNotEmpty()) {
                                                put("username", buildJsonObject { put("value", e.username) })
                                            }
                                            if (e.password.isNotEmpty()) {
                                                put("password", buildJsonObject { put("value", e.password) })
                                            }
                                        })
                                    }
                                    e.totp?.let { t ->
                                        add(buildJsonObject {
                                            put("type", "totp")
                                            put("secret", t.secret)
                                            put("period", t.period)
                                            put("digits", t.digits)
                                            put("algorithm", t.algorithm.name.lowercase())
                                        })
                                    }
                                    e.passkey?.let { pk ->
                                        add(buildJsonObject {
                                            put("type", "passkey")
                                            put("credentialId", pk.credentialId)
                                            put("rpId", pk.rpId)
                                            put("userName", pk.userName)
                                            put("userDisplayName", pk.userDisplayName)
                                            put("userHandle", pk.userHandle)
                                            put("key", Base64Url.encode(Base64.getDecoder().decode(pk.privateKey)))
                                        })
                                    }
                                    if (e.notes.isNotEmpty()) {
                                        add(buildJsonObject {
                                            put("type", "note")
                                            put("content", buildJsonObject { put("value", e.notes) })
                                        })
                                    }
                                })
                            })
                        }
                        for (n in data.notes) {
                            add(buildJsonObject {
                                put("id", n.id)
                                put("creationAt", n.createdAt / 1000)
                                put("modifiedAt", n.updatedAt / 1000)
                                put("title", n.title)
                                put("credentials", buildJsonArray {
                                    add(buildJsonObject {
                                        put("type", "note")
                                        put("content", buildJsonObject { put("value", n.content) })
                                    })
                                })
                            })
                        }
                        for (c in data.cards) {
                            add(buildJsonObject {
                                put("id", c.id)
                                put("creationAt", c.createdAt / 1000)
                                put("modifiedAt", c.updatedAt / 1000)
                                put("title", c.title)
                                put("credentials", buildJsonArray {
                                    add(buildJsonObject {
                                        put("type", "credit-card")
                                        put("number", buildJsonObject { put("value", c.number) })
                                        put("fullName", buildJsonObject { put("value", c.cardholderName) })
                                        put("verificationNumber", buildJsonObject { put("value", c.cvv) })
                                        if (c.expiryYear.isNotBlank() && c.expiryMonth.isNotBlank()) {
                                            put("expiryDate", "${c.expiryYear}-${c.expiryMonth.padStart(2, '0')}")
                                        }
                                        if (c.brand.isNotBlank()) put("cardType", c.brand)
                                    })
                                    if (c.notes.isNotEmpty()) {
                                        add(buildJsonObject {
                                            put("type", "note")
                                            put("content", buildJsonObject { put("value", c.notes) })
                                        })
                                    }
                                })
                            })
                        }
                    })
                })
            })
        }
        return prettyJson.encodeToString(JsonObject.serializer(), root)
    }

    private fun importCxfJson(text: String, nowMs: Long): VaultData {
        val root = try {
            parserJson.parseToJsonElement(text).jsonObject
        } catch (_: Exception) {
            throw VaultFormatException("Geçersiz FIDO CXF JSON dosyası")
        }
        val accounts = root["accounts"] as? JsonArray ?: throw VaultFormatException("CXF dosyasında 'accounts' yok")
        val entries = mutableListOf<LoginEntry>()
        val notes = mutableListOf<SecureNote>()
        val cards = mutableListOf<CreditCard>()

        for (accEl in accounts) {
            val acc = accEl as? JsonObject ?: continue
            val items = acc["items"] as? JsonArray ?: continue
            for (itemEl in items) {
                val item = itemEl as? JsonObject ?: continue
                val id = item.str("id").ifBlank { UUID.randomUUID().toString() }
                val title = item.str("title")
                val createdAt = (item["creationAt"]?.jsonPrimitive?.longOrNull ?: (nowMs / 1000)) * 1000
                val updatedAt = (item["modifiedAt"]?.jsonPrimitive?.longOrNull ?: (nowMs / 1000)) * 1000
                val creds = (item["credentials"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

                val basic = creds.firstOrNull { it.str("type") == "basic-auth" }
                val totpObj = creds.firstOrNull { it.str("type") == "totp" }
                val passkeyObj = creds.firstOrNull { it.str("type") == "passkey" }
                val cardObj = creds.firstOrNull { it.str("type") == "credit-card" }
                val noteObj = creds.firstOrNull { it.str("type") == "note" }

                val noteContent = noteObj?.let { fieldValue(it["content"]) }.orEmpty()

                if (cardObj != null && basic == null && totpObj == null && passkeyObj == null) {
                    val expiry = cardObj.str("expiryDate")
                    val (expYear, expMonth) = if ('-' in expiry) {
                        expiry.substringBefore('-') to expiry.substringAfter('-').trimStart('0').ifEmpty { expiry.substringAfter('-') }
                    } else "" to ""
                    cards += CreditCard(
                        id = id,
                        title = title,
                        cardholderName = fieldValue(cardObj["fullName"]),
                        number = fieldValue(cardObj["number"]),
                        expiryMonth = expMonth,
                        expiryYear = expYear,
                        cvv = fieldValue(cardObj["verificationNumber"]),
                        brand = cardObj.str("cardType"),
                        notes = noteContent,
                        createdAt = createdAt,
                        updatedAt = updatedAt,
                    )
                } else if (noteObj != null && basic == null && totpObj == null && passkeyObj == null) {
                    notes += SecureNote(
                        id = id,
                        title = title,
                        content = noteContent,
                        createdAt = createdAt,
                        updatedAt = updatedAt,
                    )
                } else if (basic != null || totpObj != null || passkeyObj != null) {
                    val url = (basic?.get("urls") as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
                    val username = basic?.let { fieldValue(it["username"]) }.orEmpty()
                    val password = basic?.let { fieldValue(it["password"]) }.orEmpty()
                    val totp = totpObj?.let { parseCxfTotp(it) }
                    val passkey = passkeyObj?.let { parseCxfPasskey(it, createdAt) }
                    entries += LoginEntry(
                        id = id,
                        title = title.ifBlank { passkey?.rpId ?: url },
                        username = username.ifBlank { passkey?.userName.orEmpty() },
                        password = password,
                        url = url.ifBlank { passkey?.rpId?.let { "https://$it" }.orEmpty() },
                        notes = noteContent,
                        totp = totp,
                        passkey = passkey,
                        createdAt = createdAt,
                        updatedAt = updatedAt,
                    )
                }
            }
        }
        return VaultData(entries = entries, notes = notes, cards = cards)
    }

    private fun parseCxfTotp(obj: JsonObject): TotpConfig? {
        val secret = obj.str("secret")
        if (secret.isBlank()) return null
        val alg = when (obj.str("algorithm").uppercase().replace("-", "")) {
            "", "SHA1" -> TotpAlgorithm.SHA1
            "SHA256" -> TotpAlgorithm.SHA256
            "SHA512" -> TotpAlgorithm.SHA512
            else -> TotpAlgorithm.SHA1
        }
        val digits = obj["digits"]?.jsonPrimitive?.intOrNull ?: 6
        val period = obj["period"]?.jsonPrimitive?.intOrNull ?: 30
        return try {
            TotpConfig(secret, alg, digits, period)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun parseCxfPasskey(obj: JsonObject, createdAt: Long): Passkey? {
        val credId = obj.str("credentialId")
        val rpId = obj.str("rpId")
        val key = obj.str("key")
        if (credId.isBlank() || rpId.isBlank() || key.isBlank()) return null
        val pkcs8StdBase64 = try {
            Base64.getEncoder().encodeToString(Base64Url.decode(key))
        } catch (_: IllegalArgumentException) {
            return null
        }
        return Passkey(
            credentialId = credId,
            rpId = rpId,
            rpName = obj.str("rpName"),
            userHandle = obj.str("userHandle"),
            userName = obj.str("userName"),
            userDisplayName = obj.str("userDisplayName"),
            privateKey = pkcs8StdBase64,
            createdAt = createdAt,
        )
    }

    // endregion

    private fun parseTotpQuiet(raw: String): TotpConfig? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return try {
            OtpAuth.parseManual(trimmed).config
        } catch (_: OtpAuthException) {
            null
        }
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun fieldValue(el: JsonElement?): String = when (el) {
        is JsonObject -> el.str("value")
        is JsonPrimitive -> el.contentOrNull.orEmpty()
        else -> ""
    }
}

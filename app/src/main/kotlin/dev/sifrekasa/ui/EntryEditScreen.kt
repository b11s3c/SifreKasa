package dev.sifrekasa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.sifrekasa.core.model.LoginEntry
import dev.sifrekasa.core.totp.OtpAuth
import dev.sifrekasa.core.totp.OtpAuthEntry
import dev.sifrekasa.core.totp.OtpAuthException
import dev.sifrekasa.core.totp.Totp
import dev.sifrekasa.core.totp.TotpConfig
import dev.sifrekasa.data.VaultRepository
import dev.sifrekasa.security.ClipboardHelper
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryEditScreen(
    existing: LoginEntry?,
    prefill: OtpAuthEntry?,
    vault: VaultRepository,
    clipboard: ClipboardHelper,
    onClose: () -> Unit,
) {
    // Ekran açıkken kayıt değişse bile form ilk değerlerle kalsın.
    val original = remember { existing }
    var title by remember { mutableStateOf(original?.title ?: prefill?.issuer.orEmpty()) }
    var username by remember { mutableStateOf(original?.username ?: prefill?.account.orEmpty()) }
    var totp by remember { mutableStateOf(original?.totp ?: prefill?.config) }
    var passkey by remember { mutableStateOf(original?.passkey) }
    var confirmPasskeyDelete by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var showManualTotp by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf(original?.password.orEmpty()) }
    var url by remember { mutableStateOf(original?.url.orEmpty()) }
    var notes by remember { mutableStateOf(original?.notes.orEmpty()) }
    var showGenerator by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val (passwordCopied, triggerPasswordCopy) = rememberCopyFeedback()
    val (usernameCopied, triggerUsernameCopy) = rememberCopyFeedback()
    val extended = SifreKasaTokens.colors

    val dirty = title != original?.title.orEmpty() || username != original?.username.orEmpty() ||
        password != original?.password.orEmpty() || url != original?.url.orEmpty() || notes != original?.notes.orEmpty() ||
        totp != original?.totp || passkey != original?.passkey

    fun back() {
        if (dirty) confirmDiscard = true else onClose()
    }

    fun save() {
        if (saving) return
        saving = true
        val now = System.currentTimeMillis()
        val entry = LoginEntry(
            id = original?.id ?: UUID.randomUUID().toString(),
            title = title.trim(),
            username = username.trim(),
            password = password,
            url = url.trim(),
            notes = notes,
            totp = totp,
            passkey = passkey,
            createdAt = original?.createdAt ?: now,
            updatedAt = now,
        )
        scope.launch {
            vault.upsert(entry)
            onClose()
        }
    }

    /** Taranan ya da elle girilen 2FA bilgisini forma uygular; boş alanları yayıncı/hesapla doldurur. */
    fun applyTotp(entry: OtpAuthEntry) {
        totp = entry.config
        if (title.isBlank()) title = entry.issuer
        if (username.isBlank()) username = entry.account
    }

    if (scanning) {
        QrScannerScreen(
            title = "2FA QR kodunu tara",
            error = scanError,
            onScanned = { text ->
                try {
                    applyTotp(OtpAuth.parse(text))
                    scanning = false
                } catch (e: OtpAuthException) {
                    scanError = "Bu QR bir 2FA kodu değil: ${e.message}"
                }
            },
            onCancel = { scanning = false },
        )
        return
    }

    BackHandler(onBack = ::back)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                title = { Text(if (original == null) "Yeni kayıt" else "Kaydı düzenle") },
                navigationIcon = {
                    IconButton(onClick = ::back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                    }
                },
                actions = {
                    if (original != null) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Sil",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (title.isNotBlank() || url.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    EntryAvatar(title = title, url = url, size = 50.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title.ifBlank { "(başlıksız)" },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtitle = username.ifBlank { url }
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // 1. Kimlik Bilgileri
            VaultCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "KAYIT BİLGİLERİ",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Başlık") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = vaultTextFieldColors(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Kullanıcı adı") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = vaultTextFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false, imeAction = ImeAction.Next),
                        trailingIcon = if (username.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = {
                                        clipboard.copySensitive(username)
                                        triggerUsernameCopy()
                                    },
                                ) {
                                    Icon(
                                        imageVector = if (usernameCopied) Icons.Default.Check else VaultIcons.Copy,
                                        contentDescription = "Kullanıcı adını kopyala",
                                        tint = if (usernameCopied) extended.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        } else null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = vaultTextFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // 2. Şifre
            VaultCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "ŞİFRE",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    PasswordField(
                        value = password,
                        onValueChange = { password = it },
                        label = "Şifre",
                        imeAction = ImeAction.Next,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PasswordStrengthBar(password = password)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { showGenerator = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = VaultIcons.Sparkles,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Şifre üret")
                        }
                        OutlinedButton(
                            onClick = {
                                clipboard.copySensitive(password)
                                triggerPasswordCopy()
                            },
                            enabled = password.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = if (passwordCopied) Icons.Default.Check else VaultIcons.Copy,
                                contentDescription = null,
                                tint = if (passwordCopied) extended.success else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (passwordCopied) "Kopyalandı" else "Kopyala")
                        }
                    }
                }
            }

            // 3. 2FA
            TotpSection(
                totp = totp,
                onCopy = { clipboard.copySensitive(it) },
                onScan = {
                    scanError = null
                    scanning = true
                },
                onManual = { showManualTotp = true },
                onRemove = { totp = null },
            )

            // 4. Geçiş anahtarı
            passkey?.let { key ->
                VaultCard(
                    containerColor = extended.goldContainer.copy(alpha = 0.45f),
                    borderColor = extended.gold.copy(alpha = 0.4f),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = VaultIcons.Key,
                                contentDescription = null,
                                tint = extended.gold,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "GEÇİŞ ANAHTARI",
                                style = MaterialTheme.typography.labelMedium,
                                color = extended.gold,
                            )
                        }
                        Text(key.rpId, style = MaterialTheme.typography.titleMedium)
                        if (key.userName.isNotBlank()) {
                            Text("Hesap: ${key.userName}", style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            text = "Oluşturma: " + java.text.DateFormat.getDateInstance().format(java.util.Date(key.createdAt)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { confirmPasskeyDelete = true }) {
                            Text("Geçiş anahtarını sil", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            // 5. Notlar
            VaultCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "NOTLAR",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Not") },
                        minLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        colors = vaultTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Button(
                onClick = ::save,
                enabled = !saving && (title.isNotBlank() || username.isNotBlank() || password.isNotEmpty() || totp != null || passkey != null),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text("Kaydet")
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (confirmPasskeyDelete) {
        AlertDialog(
            onDismissRequest = { confirmPasskeyDelete = false },
            title = { Text("Geçiş anahtarı silinsin mi?") },
            text = { Text("Kaydettiğinde anahtar kasadan kalkar ve bu siteye onunla giremezsin. Sitedeki kaydını ayrıca sitenin ayarlarından kaldırman gerekir.") },
            confirmButton = {
                TextButton(onClick = {
                    passkey = null
                    confirmPasskeyDelete = false
                }) { Text("Sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmPasskeyDelete = false }) { Text("Vazgeç") } },
        )
    }
    if (showManualTotp) {
        ManualTotpDialog(
            onAccept = {
                applyTotp(it)
                showManualTotp = false
            },
            onDismiss = { showManualTotp = false },
        )
    }
    if (showGenerator) {
        GeneratorDialog(
            onUse = {
                password = it
                showGenerator = false
            },
            onDismiss = { showGenerator = false },
        )
    }
    if (confirmDelete && original != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Kayıt silinsin mi?") },
            text = { Text("\"${original.title.ifBlank { "(başlıksız)" }}\" kalıcı olarak silinecek.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        vault.delete(original.id)
                        onClose()
                    }
                }) { Text("Sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Vazgeç") } },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Değişiklikler kaydedilmedi") },
            text = { Text("Kaydetmeden çıkılsın mı?") },
            confirmButton = { TextButton(onClick = onClose) { Text("Çık") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Düzenlemeye dön") } },
        )
    }
}

@Composable
private fun TotpSection(
    totp: TotpConfig?,
    onCopy: (String) -> Unit,
    onScan: () -> Unit,
    onManual: () -> Unit,
    onRemove: () -> Unit,
) {
    val extended = SifreKasaTokens.colors
    val (copied, triggerCopy) = rememberCopyFeedback()

    VaultCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = VaultIcons.ShieldLock,
                    contentDescription = null,
                    tint = extended.gold,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "İKİ ADIMLI DOĞRULAMA (2FA)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (totp == null) {
                Text(
                    text = "Bu kayda bağlı bir doğrulama kodu yok.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = onScan,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = VaultIcons.QrCode,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("QR tara")
                    }
                    OutlinedButton(
                        onClick = onManual,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Elle gir")
                    }
                }
            } else {
                val now = rememberEpochSeconds()
                val code = Totp.code(totp, now)
                val remaining = Totp.secondsRemaining(totp, now)
                val urgent = remaining <= 5

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = formatCode(code),
                        style = MaterialTheme.typography.displaySmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                    MetaBadge(
                        text = "$remaining sn",
                        containerColor = if (urgent) MaterialTheme.colorScheme.errorContainer else extended.goldContainer,
                        contentColor = if (urgent) MaterialTheme.colorScheme.onErrorContainer else extended.onGoldContainer,
                    )
                }

                LinearProgressIndicator(
                    progress = { remaining / totp.period.toFloat() },
                    color = if (urgent) MaterialTheme.colorScheme.error else extended.gold,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                )

                Text(
                    text = "$remaining sn sonra yenilenir",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalButton(
                        onClick = {
                            onCopy(code)
                            triggerCopy()
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Default.Check else VaultIcons.Copy,
                            contentDescription = null,
                            tint = if (copied) extended.success else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (copied) "Kopyalandı" else "Kodu kopyala")
                    }
                    TextButton(onClick = onRemove) {
                        Text("2FA'yı kaldır", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualTotpDialog(onAccept: (OtpAuthEntry) -> Unit, onDismiss: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("2FA anahtarını gir") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                    error = null
                },
                label = { Text("Gizli anahtar ya da otpauth:// bağlantısı") },
                isError = error != null,
                shape = RoundedCornerShape(14.dp),
                colors = vaultTextFieldColors(),
                supportingText = { Text(error ?: "Sitenin \"QR okutamıyorum\" seçeneğinde gösterdiği anahtar.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = input.isNotBlank(),
                onClick = {
                    try {
                        onAccept(OtpAuth.parseManual(input))
                    } catch (e: OtpAuthException) {
                        error = e.message
                    }
                },
            ) { Text("Ekle") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}

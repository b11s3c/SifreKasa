package dev.sifrekasa.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import dev.sifrekasa.AppContainer
import dev.sifrekasa.BuildConfig
import dev.sifrekasa.core.crypto.Secrets
import dev.sifrekasa.security.BiometricAuth
import java.security.GeneralSecurityException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, activity: FragmentActivity, onBack: () -> Unit) {
    val settings = container.settings
    val biometrics = container.biometricKeyStore
    val biometricAvailable = remember { BiometricAuth.isAvailable(activity) }
    var biometricEnabled by remember { mutableStateOf(biometrics.isEnabled) }
    var biometricError by remember { mutableStateOf<String?>(null) }
    var lockOnBackground by remember { mutableStateOf(settings.lockOnBackground) }
    var autoLockMinutes by remember { mutableIntStateOf(settings.autoLockMinutes) }
    var clipboardSeconds by remember { mutableIntStateOf(settings.clipboardClearSeconds) }
    val extended = SifreKasaTokens.colors

    fun enableBiometrics() {
        biometricError = null
        val cipher = try {
            biometrics.newEncryptCipher()
        } catch (e: GeneralSecurityException) {
            biometricError = "Biyometrik anahtar oluşturulamadı."
            return
        }
        BiometricAuth.prompt(
            activity = activity,
            title = "Biyometrik kilidi etkinleştir",
            negativeText = "Vazgeç",
            cipher = cipher,
            onSuccess = { authenticated ->
                val dek = container.vault.copyDek()
                try {
                    if (dek == null) {
                        biometrics.disable()
                    } else {
                        biometrics.storeWrapped(authenticated, dek)
                        biometricEnabled = true
                    }
                } catch (e: Exception) {
                    biometrics.disable()
                    biometricError = "Biyometrik kilit etkinleştirilemedi."
                } finally {
                    Secrets.wipe(dek)
                }
            },
            onFailure = { message ->
                biometrics.disable()
                biometricError = message
            },
        )
    }

    BackHandler(onBack = onBack)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                title = { Text("Ayarlar") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Kilit & Güvenlik
            SettingsGroup(title = "KİLİT VE GÜVENLİK") {
                SwitchRow(
                    title = "Biyometriyle aç",
                    subtitle = when {
                        !biometricAvailable -> "Cihazda kayıtlı güçlü biyometri (parmak izi) yok."
                        else -> "Ana parola yine de geçerlidir. Yeni parmak izi eklenirse yeniden etkinleştirmen gerekir."
                    },
                    checked = biometricEnabled,
                    enabled = biometricAvailable || biometricEnabled,
                    onChange = { on ->
                        if (on) enableBiometrics() else {
                            biometrics.disable()
                            biometricEnabled = false
                        }
                    },
                )
                biometricError?.let {
                    InfoBanner(text = it, tone = BannerTone.ERROR)
                }
                HorizontalDivider(color = extended.cardBorder)
                SwitchRow(
                    title = "Arka plana geçince kilitle",
                    subtitle = "Uygulamadan çıkıldığında ya da ekran kapandığında kasa hemen kilitlenir.",
                    checked = lockOnBackground,
                    onChange = {
                        lockOnBackground = it
                        settings.lockOnBackground = it
                    },
                )
                HorizontalDivider(color = extended.cardBorder)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("İşlem yapılmayınca kilitle", style = MaterialTheme.typography.bodyLarge)
                    ChoicePillRow(
                        options = listOf(1 to "1 dk", 5 to "5 dk", 15 to "15 dk", 0 to "Kapalı"),
                        selected = autoLockMinutes,
                        onSelect = {
                            autoLockMinutes = it
                            settings.autoLockMinutes = it
                            container.lockManager.onUserInteraction()
                        },
                    )
                }
                HorizontalDivider(color = extended.cardBorder)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Panoyu otomatik temizle", style = MaterialTheme.typography.bodyLarge)
                    ChoicePillRow(
                        options = listOf(15 to "15 sn", 30 to "30 sn", 60 to "60 sn", 0 to "Kapalı"),
                        selected = clipboardSeconds,
                        onSelect = {
                            clipboardSeconds = it
                            settings.clipboardClearSeconds = it
                        },
                    )
                }
            }

            // 2. Otomatik doldurma ve geçiş anahtarları
            SettingsGroup(title = "OTOMATİK DOLDURMA VE GEÇİŞ ANAHTARLARI") {
                val autofillEnabled = remember {
                    activity.getSystemService(AutofillManager::class.java)?.hasEnabledAutofillServices() == true
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Otomatik doldurma", style = MaterialTheme.typography.titleMedium)
                    if (autofillEnabled) {
                        MetaBadge(
                            text = "Etkin",
                            containerColor = extended.successContainer,
                            contentColor = extended.onSuccessContainer,
                        )
                    }
                }
                Text(
                    text = if (autofillEnabled) {
                        "Otomatik doldurma hizmeti: ŞifreKasa (etkin)"
                    } else {
                        "Diğer uygulamalarda ve tarayıcılarda doldurmak için ŞifreKasa'yı otomatik doldurma hizmeti olarak seç. " +
                            "Chrome'da ayrıca Ayarlar > Otomatik doldurma hizmetleri altında \"başka bir hizmetle doldur\" seçilmelidir."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(
                    onClick = {
                        runCatching {
                            activity.startActivity(
                                Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:${activity.packageName}"))
                            )
                        }
                    },
                    enabled = !autofillEnabled,
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Otomatik doldurma hizmetini seç") }

                HorizontalDivider(color = extended.cardBorder)

                Text("Geçiş anahtarları (Passkey)", style = MaterialTheme.typography.titleMedium)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    Text(
                        text = "Geçiş anahtarları için ŞifreKasa'yı sistem ayarlarında sağlayıcı olarak etkinleştir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = { runCatching { CredentialManager.create(activity).createSettingsPendingIntent().send() } },
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("Geçiş anahtarı sağlayıcı ayarları") }
                } else {
                    Text(
                        text = "Geçiş anahtarı (Passkey) sağlayıcısı, Android 14 ve üzeri geçiş anahtarı destekleyen cihazlarda etkinleştirilebilir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 3. Bilgisayara gönder
            SettingsGroup(title = "BİLGİSAYARA GÖNDER") {
                var relay by remember { mutableStateOf(settings.relayUrl) }
                Text(
                    text = relay?.let { "Kayıtlı aktarıcı: $it" }
                        ?: "Henüz aktarıcı kaydedilmedi. Tarayıcı eklentisinin gösterdiği QR'ı ilk okuttuğunda sorulur.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        settings.relayUrl = null
                        relay = null
                    },
                    enabled = relay != null,
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Aktarıcıyı unut") }
            }

            // 4. Dışa / içe aktarım ve yedekleme
            SettingsGroup(title = "DIŞA / İÇE AKTARIM VE YEDEKLEME") {
                BackupSection(container)
            }

            // 5. Hakkında
            SettingsGroup(title = "HAKKINDA") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VaultBrandMark(size = 36.dp)
                    Column {
                        Text("ŞifreKasa", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Sürüm ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = "Açık kaynak, çevrimdışı öncelikli şifre ve geçiş anahtarı yöneticisi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                activity.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://b11s3c.github.io/SifreKasa/privacy-policy.html"))
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) { Text("Gizlilik politikası") }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                activity.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/b11s3c/SifreKasa"))
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) { Text("GitHub") }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        VaultCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    // Yalnızca anahtar değil, tüm satır dokunulabilir.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 2.dp),
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun ChoicePillRow(
    options: List<Pair<Int, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val extended = SifreKasaTokens.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else extended.cardBorder,
                ),
                modifier = Modifier
                    .weight(1f)
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(value) }),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                )
            }
        }
    }
}

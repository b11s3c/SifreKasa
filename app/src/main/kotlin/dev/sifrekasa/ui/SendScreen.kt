package dev.sifrekasa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import dev.sifrekasa.AppContainer
import dev.sifrekasa.core.autofill.DomainMatcher
import dev.sifrekasa.core.model.LoginEntry
import dev.sifrekasa.core.send.SendException
import dev.sifrekasa.core.send.SendProtocol
import dev.sifrekasa.core.send.SendRequest
import dev.sifrekasa.core.totp.Totp
import dev.sifrekasa.data.RelayClient
import dev.sifrekasa.security.BiometricAuth
import kotlinx.coroutines.launch
import java.net.URI
import java.util.Locale

/**
 * Bilgisayardaki tarayıcı eklentisine şifre gönderme. Sıra: alan adını göster → eşleşen kaydı seç →
 * biyometri / ekran kilidiyle onayla → uçtan uca şifrele → aktarıcıya bırak.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendScreen(
    container: AppContainer,
    activity: FragmentActivity,
    request: SendRequest,
    external: Boolean,
    entries: List<LoginEntry>,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val turkish = remember { Locale.forLanguageTag("tr") }
    val now = rememberEpochSeconds()
    val remaining = (request.expiresAt - now).coerceAtLeast(0)
    var savedRelay by remember { mutableStateOf(container.settings.relayUrl) }
    var sending by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }

    val sendable = remember(entries) { entries.filter { it.username.isNotEmpty() || it.password.isNotEmpty() } }
    val matches = remember(sendable) { sendable.filter { DomainMatcher.matches(it.url, request.domain) } }
    var showAll by remember { mutableStateOf(false) }
    val relayHost = remember { runCatching { URI(request.relayUrl).host }.getOrNull() ?: request.relayUrl }
    val extended = SifreKasaTokens.colors

    fun send(entry: LoginEntry) {
        if (sending || sent) return
        error = null
        BiometricAuth.verifyUser(
            activity = activity,
            title = "${request.domain} için gönder",
            subtitle = entry.title.ifBlank { entry.username },
            onFailure = { message -> error = message ?: "Onay verilmedi; hiçbir şey gönderilmedi." },
            onSuccess = {
                if (request.isExpired(System.currentTimeMillis() / 1000)) {
                    error = "QR'ın süresi doldu. Eklentide yeni bir QR oluştur."
                    return@verifyUser
                }
                sending = true
                scope.launch {
                    val failure = try {
                        val code = entry.totp?.let { Totp.code(it, System.currentTimeMillis() / 1000) }
                        RelayClient.post(request.postUrl, SendProtocol.seal(request, entry.username, entry.password, code))
                    } catch (e: SendException) {
                        e.message
                    }
                    sending = false
                    if (failure == null) sent = true else error = failure
                }
            },
        )
    }

    BackHandler(onBack = onClose)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("Bilgisayara gönder") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            // Hedef site doğrulama kartı
            VaultCard(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = VaultIcons.Laptop,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = request.domain,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!sent && savedRelay == request.relayUrl && remaining > 0L) {
                            MetaBadge(
                                text = "$remaining sn",
                                containerColor = if (remaining <= 10) MaterialTheme.colorScheme.errorContainer else extended.goldContainer,
                                contentColor = if (remaining <= 10) MaterialTheme.colorScheme.onErrorContainer else extended.onGoldContainer,
                            )
                        }
                    }
                    Text(
                        text = "Bu adres, bilgisayarındaki tarayıcının adres çubuğundakiyle aynı olmalı. Emin değilsen gönderme.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Aktarıcı: $relayHost",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (external) {
                        InfoBanner(
                            text = "Bu istek uygulamanın dışından (bir bağlantı ya da başka bir QR okuyucu) geldi. " +
                                "Az önce kendi bilgisayarındaki eklentinin QR'ını okutmadıysan gönderme.",
                            tone = BannerTone.ERROR,
                        )
                    }
                    error?.let {
                        InfoBanner(text = it, tone = BannerTone.ERROR)
                    }
                }
            }

            when {
                sent -> VaultCard(
                    modifier = Modifier.padding(16.dp),
                    containerColor = extended.successContainer.copy(alpha = 0.55f),
                    borderColor = extended.success.copy(alpha = 0.45f),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extended.success,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        Text("Gönderildi", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Tarayıcıdaki form birkaç saniye içinde dolacak.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = onClose,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) { Text("Tamam") }
                    }
                }
                sending -> Box(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                savedRelay != null && savedRelay != request.relayUrl -> VaultCard(
                    modifier = Modifier.padding(16.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        InfoBanner(
                            text = "Bu QR, kayıtlı aktarıcından farklı bir aktarıcıyı gösteriyor. QR senin eklentinden gelmiyor olabilir; gönderim yapılmadı.",
                            tone = BannerTone.ERROR,
                        )
                        Text("Kayıtlı: $savedRelay\nQR'daki: ${request.relayUrl}", style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = "Aktarıcını gerçekten değiştirdiysen Ayarlar'dan \"Aktarıcıyı unut\" seçip yeniden dene.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = onClose, shape = RoundedCornerShape(12.dp)) { Text("Kapat") }
                    }
                }
                savedRelay == null -> VaultCard(
                    modifier = Modifier.padding(16.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Bu aktarıcı ilk kez kullanılıyor", style = MaterialTheme.typography.titleMedium)
                        Text(request.relayUrl, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "Kendi kurduğun aktarıcının adresiyle aynıysa kaydet. Bundan sonra yalnızca bu aktarıcıyı gösteren QR'lar kabul edilir.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    container.settings.relayUrl = request.relayUrl
                                    savedRelay = request.relayUrl
                                },
                                shape = RoundedCornerShape(12.dp),
                            ) { Text("Kaydet ve devam et") }
                            OutlinedButton(onClick = onClose, shape = RoundedCornerShape(12.dp)) { Text("Vazgeç") }
                        }
                    }
                }
                remaining == 0L -> VaultCard(
                    modifier = Modifier.padding(16.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        InfoBanner(text = "QR'ın süresi doldu. Eklentide yeni bir QR oluştur.", tone = BannerTone.ERROR)
                        OutlinedButton(onClick = onClose, shape = RoundedCornerShape(12.dp)) { Text("Kapat") }
                    }
                }
                else -> {
                    val listed = if (!showAll) matches else sendable.filter {
                        val q = query.trim().lowercase(turkish)
                        q.isEmpty() || it.title.lowercase(turkish).contains(q) || it.username.lowercase(turkish).contains(q) || it.url.lowercase(turkish).contains(q)
                    }.sortedBy { it.title.lowercase(turkish) }

                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (showAll || matches.isEmpty()) {
                            InfoBanner(
                                text = if (matches.isEmpty()) "Bu siteyle eşleşen kayıt yok." else "Tüm kayıtlar gösteriliyor.",
                                tone = BannerTone.WARNING,
                            )
                        }
                        if (showAll) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text("Kayıtlarda ara…") },
                                singleLine = true,
                                shape = RoundedCornerShape(999.dp),
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                colors = vaultTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Text(
                                text = "Göndermek için kayda dokun",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(listed, key = { it.id }) { entry ->
                            VaultCard(onClick = { send(entry) }) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    EntryAvatar(title = entry.title, url = entry.url, size = 40.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.title.ifBlank { "(başlıksız)" },
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val secondary = listOf(entry.username, entry.url).filter { it.isNotBlank() }.joinToString(" · ")
                                        if (secondary.isNotBlank()) {
                                            Text(
                                                text = secondary,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (entry.totp != null) {
                                        MetaBadge(
                                            text = "2FA",
                                            containerColor = extended.goldContainer,
                                            contentColor = extended.onGoldContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (!showAll) {
                        Box(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), contentAlignment = Alignment.Center) {
                            TextButton(onClick = { showAll = true }) { Text("Başka bir kayıt ara") }
                        }
                    }
                }
            }
        }
    }
}

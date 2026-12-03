package dev.sifrekasa.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.sifrekasa.core.model.LoginEntry
import dev.sifrekasa.core.totp.Totp
import dev.sifrekasa.core.totp.TotpConfig
import java.util.Locale

private val turkish = Locale.forLanguageTag("tr")

private enum class VaultFilter { ALL, TOTP, PASSKEY }

/** Başlık, kullanıcı adı ve URL'de büyük/küçük harf duyarsız arama (Türkçe İ/ı kurallarıyla). Şifre ve notlarda aranmaz. */
private fun LoginEntry.matches(query: String): Boolean {
    val q = query.trim().lowercase(turkish)
    if (q.isEmpty()) return true
    return title.lowercase(turkish).contains(q) ||
        username.lowercase(turkish).contains(q) ||
        url.lowercase(turkish).contains(q)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultListScreen(
    entries: List<LoginEntry>,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    onSettings: () -> Unit,
    onScan: () -> Unit,
    onCopyCode: (String) -> Unit,
    onLock: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(VaultFilter.ALL) }
    val hasTotp = remember(entries) { entries.any { it.totp != null } }
    val hasPasskey = remember(entries) { entries.any { it.passkey != null } }
    val activeFilter = when (filter) {
        VaultFilter.TOTP -> if (hasTotp) filter else VaultFilter.ALL
        VaultFilter.PASSKEY -> if (hasPasskey) filter else VaultFilter.ALL
        VaultFilter.ALL -> VaultFilter.ALL
    }

    // Saat yalnızca listede 2FA kodu gösterilecekse işler.
    val now = if (hasTotp) rememberEpochSeconds() else 0L
    val visible = remember(entries, query, activeFilter) {
        entries.filter { entry ->
            val filterMatch = when (activeFilter) {
                VaultFilter.ALL -> true
                VaultFilter.TOTP -> entry.totp != null
                VaultFilter.PASSKEY -> entry.passkey != null
            }
            filterMatch && entry.matches(query)
        }.sortedBy { it.title.lowercase(turkish) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        VaultBrandMark(size = 30.dp)
                        Text(
                            text = "ŞifreKasa",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        if (entries.isNotEmpty()) {
                            MetaBadge(
                                text = "${entries.size}",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onScan) {
                        Icon(
                            imageVector = VaultIcons.QrCode,
                            contentDescription = "QR tara",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(onClick = onLock) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Kilitle",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(onClick = onSettings) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Ayarlar",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            if (entries.isEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onAdd,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("Yeni kayıt") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                )
            } else {
                FloatingActionButton(
                    onClick = onAdd,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Kayıt ekle")
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (entries.isNotEmpty()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Kayıtlarda ara…") },
                    singleLine = true,
                    shape = RoundedCornerShape(999.dp),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Aramayı temizle")
                            }
                        }
                    },
                    colors = vaultTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )

                if (hasTotp || hasPasskey) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VaultFilterChip(
                            label = "Tümü",
                            selected = activeFilter == VaultFilter.ALL,
                            onClick = { filter = VaultFilter.ALL },
                        )
                        if (hasTotp) {
                            VaultFilterChip(
                                label = "2FA",
                                selected = activeFilter == VaultFilter.TOTP,
                                onClick = { filter = VaultFilter.TOTP },
                            )
                        }
                        if (hasPasskey) {
                            VaultFilterChip(
                                label = "Geçiş anahtarı",
                                selected = activeFilter == VaultFilter.PASSKEY,
                                onClick = { filter = VaultFilter.PASSKEY },
                            )
                        }
                    }
                }
            }

            if (visible.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (entries.isEmpty()) {
                            VaultEmblem(size = 76.dp, locked = false)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Kasan hazır",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = "İlk şifreni eklemek için aşağıdaki düğmeye dokun veya üstten 2FA QR kodu tara.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(44.dp),
                            )
                            Text(
                                text = "Eşleşen kayıt yok.",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(visible, key = { it.id }) { entry ->
                        VaultEntryCard(
                            entry = entry,
                            now = now,
                            onClick = { onOpen(entry.id) },
                            onCopyCode = onCopyCode,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        shape = RoundedCornerShape(999.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    )
}

@Composable
private fun VaultEntryCard(
    entry: LoginEntry,
    now: Long,
    onClick: () -> Unit,
    onCopyCode: (String) -> Unit,
) {
    val extended = SifreKasaTokens.colors
    VaultCard(onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EntryAvatar(title = entry.title, url = entry.url, size = 44.dp)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = entry.title.ifBlank { "(başlıksız)" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val secondary = entry.username.ifBlank { entry.url }
                if (secondary.isNotBlank()) {
                    Text(
                        text = secondary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (entry.passkey != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    MetaBadge(
                        text = "Geçiş anahtarı",
                        containerColor = extended.goldContainer,
                        contentColor = extended.onGoldContainer,
                    )
                }
            }

            entry.totp?.let { totp ->
                TotpPill(
                    totp = totp,
                    now = now,
                    onCopy = onCopyCode,
                )
            }
        }
    }
}

@Composable
private fun TotpPill(
    totp: TotpConfig,
    now: Long,
    onCopy: (String) -> Unit,
) {
    val code = Totp.code(totp, now)
    val remaining = Totp.secondsRemaining(totp, now)
    val urgent = remaining <= 5
    val extended = SifreKasaTokens.colors
    val (copied, triggerCopy) = rememberCopyFeedback()

    Surface(
        onClick = {
            onCopy(code)
            triggerCopy()
        },
        shape = RoundedCornerShape(12.dp),
        color = if (copied) extended.successContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                copied -> extended.success.copy(alpha = 0.45f)
                urgent -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                else -> extended.cardBorder
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (copied) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = extended.success,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Kopyalandı",
                    style = MaterialTheme.typography.labelMedium,
                    color = extended.onSuccessContainer,
                )
            } else {
                Text(
                    text = formatCode(code),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { remaining / totp.period.toFloat() },
                        color = if (urgent) MaterialTheme.colorScheme.error else extended.gold,
                        trackColor = MaterialTheme.colorScheme.outlineVariant,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(26.dp),
                    )
                    Text(
                        text = "$remaining",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

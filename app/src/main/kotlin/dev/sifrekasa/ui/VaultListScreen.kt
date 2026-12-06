package dev.sifrekasa.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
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
import dev.sifrekasa.core.model.CreditCard
import dev.sifrekasa.core.model.LoginEntry
import dev.sifrekasa.core.model.SecureNote
import dev.sifrekasa.core.totp.Totp
import dev.sifrekasa.core.totp.TotpConfig
import dev.sifrekasa.sync.SyncStatus
import java.util.Locale

private val turkish = Locale.forLanguageTag("tr")

private enum class VaultFilter { ALL, LOGINS, NOTES, CARDS, TOTP, PASSKEY }

private sealed interface VaultListItem {
    val sortTitle: String
    val stableKey: String

    data class Login(val entry: LoginEntry) : VaultListItem {
        override val sortTitle get() = entry.title
        override val stableKey get() = "l:${entry.id}"
    }

    data class Note(val note: SecureNote) : VaultListItem {
        override val sortTitle get() = note.title
        override val stableKey get() = "n:${note.id}"
    }

    data class Card(val card: CreditCard) : VaultListItem {
        override val sortTitle get() = card.title
        override val stableKey get() = "c:${card.id}"
    }
}

private fun LoginEntry.matches(query: String): Boolean {
    val q = query.trim().lowercase(turkish)
    if (q.isEmpty()) return true
    return title.lowercase(turkish).contains(q) ||
        username.lowercase(turkish).contains(q) ||
        url.lowercase(turkish).contains(q)
}

private fun SecureNote.matches(query: String): Boolean {
    val q = query.trim().lowercase(turkish)
    if (q.isEmpty()) return true
    return title.lowercase(turkish).contains(q)
}

private fun CreditCard.matches(query: String): Boolean {
    val q = query.trim().lowercase(turkish)
    if (q.isEmpty()) return true
    return title.lowercase(turkish).contains(q) ||
        cardholderName.lowercase(turkish).contains(q) ||
        brand.lowercase(turkish).contains(q) ||
        number.takeLast(4).contains(q)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultListScreen(
    entries: List<LoginEntry>,
    notes: List<SecureNote>,
    cards: List<CreditCard>,
    hasPairedBrowsers: Boolean,
    syncStatus: SyncStatus,
    onToggleSync: () -> Unit,
    onAddLogin: () -> Unit,
    onAddNote: () -> Unit,
    onAddCard: () -> Unit,
    onOpenLogin: (String) -> Unit,
    onOpenNote: (String) -> Unit,
    onOpenCard: (String) -> Unit,
    onSettings: () -> Unit,
    onScan: () -> Unit,
    onCopyCode: (String) -> Unit,
    onLock: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(VaultFilter.ALL) }
    var showAddChooser by remember { mutableStateOf(false) }

    val totalCount = entries.size + notes.size + cards.size
    val hasTotp = remember(entries) { entries.any { it.totp != null } }
    val hasPasskey = remember(entries) { entries.any { it.passkey != null } }
    val now = if (hasTotp) rememberEpochSeconds() else 0L

    val visible = remember(entries, notes, cards, query, filter) {
        buildList {
            if (filter == VaultFilter.ALL || filter == VaultFilter.LOGINS || filter == VaultFilter.TOTP || filter == VaultFilter.PASSKEY) {
                entries.filter { e ->
                    val ok = when (filter) {
                        VaultFilter.TOTP -> e.totp != null
                        VaultFilter.PASSKEY -> e.passkey != null
                        else -> true
                    }
                    ok && e.matches(query)
                }.forEach { add(VaultListItem.Login(it)) }
            }
            if (filter == VaultFilter.ALL || filter == VaultFilter.NOTES) {
                notes.filter { it.matches(query) }.forEach { add(VaultListItem.Note(it)) }
            }
            if (filter == VaultFilter.ALL || filter == VaultFilter.CARDS) {
                cards.filter { it.matches(query) }.forEach { add(VaultListItem.Card(it)) }
            }
        }.sortedBy { it.sortTitle.lowercase(turkish) }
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
                        if (totalCount > 0) {
                            MetaBadge(
                                text = "$totalCount",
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
            if (totalCount == 0) {
                ExtendedFloatingActionButton(
                    onClick = { showAddChooser = true },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("Yeni ekle") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                )
            } else {
                FloatingActionButton(
                    onClick = { showAddChooser = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Yeni ekle")
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (hasPairedBrowsers) {
                SyncStatusBar(
                    status = syncStatus,
                    onToggle = onToggleSync,
                )
            }

            if (totalCount > 0) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Şifre, not veya kart ara…") },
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

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VaultFilterChip("Tümü", filter == VaultFilter.ALL) { filter = VaultFilter.ALL }
                    if (entries.isNotEmpty()) {
                        VaultFilterChip("Şifreler (${entries.size})", filter == VaultFilter.LOGINS) { filter = VaultFilter.LOGINS }
                    }
                    if (notes.isNotEmpty()) {
                        VaultFilterChip("Notlar (${notes.size})", filter == VaultFilter.NOTES) { filter = VaultFilter.NOTES }
                    }
                    if (cards.isNotEmpty()) {
                        VaultFilterChip("Kartlar (${cards.size})", filter == VaultFilter.CARDS) { filter = VaultFilter.CARDS }
                    }
                    if (hasTotp) {
                        VaultFilterChip("2FA", filter == VaultFilter.TOTP) { filter = VaultFilter.TOTP }
                    }
                    if (hasPasskey) {
                        VaultFilterChip("Geçiş anahtarı", filter == VaultFilter.PASSKEY) { filter = VaultFilter.PASSKEY }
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
                        if (totalCount == 0) {
                            VaultEmblem(size = 76.dp, locked = false)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Kasan hazır",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = "Şifre, güvenli not veya kredi kartı eklemek için aşağıdaki düğmeye dokun ya da üstten QR tara.",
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
                    items(visible, key = { it.stableKey }) { item ->
                        when (item) {
                            is VaultListItem.Login -> VaultEntryCard(
                                entry = item.entry,
                                now = now,
                                onClick = { onOpenLogin(item.entry.id) },
                                onCopyCode = onCopyCode,
                            )
                            is VaultListItem.Note -> NoteCard(
                                note = item.note,
                                onClick = { onOpenNote(item.note.id) },
                            )
                            is VaultListItem.Card -> CreditCardRow(
                                card = item.card,
                                onClick = { onOpenCard(item.card.id) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddChooser) {
        AlertDialog(
            onDismissRequest = { showAddChooser = false },
            title = { Text("Yeni kayıt türü") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AddChoiceRow(
                        icon = VaultIcons.Key,
                        title = "Şifre / 2FA",
                        subtitle = "Site, kullanıcı adı, parola ve doğrulama kodu",
                        onClick = {
                            showAddChooser = false
                            onAddLogin()
                        },
                    )
                    AddChoiceRow(
                        icon = VaultIcons.Note,
                        title = "Güvenli Not",
                        subtitle = "Şifreli serbest metin notu",
                        onClick = {
                            showAddChooser = false
                            onAddNote()
                        },
                    )
                    AddChoiceRow(
                        icon = VaultIcons.CreditCard,
                        title = "Kredi Kartı",
                        subtitle = "Kart numarası, son kullanma tarihi ve CVV",
                        onClick = {
                            showAddChooser = false
                            onAddCard()
                        },
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAddChooser = false }) { Text("Vazgeç") }
            },
        )
    }
}

@Composable
private fun SyncStatusBar(status: SyncStatus, onToggle: () -> Unit) {
    val extended = SifreKasaTokens.colors
    val container = when {
        status.active && status.onlinePeers > 0 -> extended.successContainer
        status.active -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val content = when {
        status.active && status.onlinePeers > 0 -> extended.onSuccessContainer
        status.active -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val label = when {
        status.active && status.onlinePeers > 0 -> "Tarayıcı eklentisi bağlı"
        status.active && status.connectedChannels > 0 -> "Tarayıcı senkronizasyonu aktif"
        status.active -> "Aktarıcıya bağlanılıyor…"
        else -> "Tarayıcı bağlantısı kapalı"
    }

    Surface(
        onClick = onToggle,
        color = container,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = VaultIcons.Laptop,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = if (status.active) "Durdur" else "Bağlan",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = content,
            )
        }
    }
}

@Composable
private fun AddChoiceRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    VaultCard(onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NoteCard(note: SecureNote, onClick: () -> Unit) {
    VaultCard(onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = VaultIcons.Note,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = note.title.ifBlank { "(başlıksız not)" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val preview = note.content.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                if (preview.isNotBlank()) {
                    Text(
                        text = preview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            MetaBadge(
                text = "Not",
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CreditCardRow(card: CreditCard, onClick: () -> Unit) {
    val extended = SifreKasaTokens.colors
    VaultCard(onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = extended.goldContainer,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = VaultIcons.CreditCard,
                        contentDescription = null,
                        tint = extended.onGoldContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = card.title.ifBlank { card.brand.ifBlank { "Kredi Kartı" } },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = buildString {
                    if (card.number.isNotBlank()) append(maskCardNumber(card.number))
                    if (card.expiryMonth.isNotBlank() && card.expiryYear.isNotBlank()) {
                        if (isNotEmpty()) append("  •  ")
                        append("${card.expiryMonth}/${card.expiryYear.takeLast(2)}")
                    }
                }
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            MetaBadge(
                text = card.brand.ifBlank { "Kart" },
                containerColor = extended.goldContainer,
                contentColor = extended.onGoldContainer,
            )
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

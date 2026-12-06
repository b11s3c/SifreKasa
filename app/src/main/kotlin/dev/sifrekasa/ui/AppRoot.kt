package dev.sifrekasa.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.sifrekasa.AppContainer
import dev.sifrekasa.core.send.SendException
import dev.sifrekasa.core.send.SendRequest
import dev.sifrekasa.core.sync.PairRequest
import dev.sifrekasa.core.sync.SyncException
import dev.sifrekasa.core.totp.OtpAuth
import dev.sifrekasa.core.totp.OtpAuthEntry
import dev.sifrekasa.core.totp.OtpAuthException
import dev.sifrekasa.data.VaultState

private sealed interface Screen {
    data object List : Screen
    data class EditLogin(val id: String?, val prefill: OtpAuthEntry? = null) : Screen
    data class EditNote(val id: String?) : Screen
    data class EditCard(val id: String?) : Screen
    data object ScanNew : Screen
    data class Send(val request: SendRequest, val external: Boolean = false) : Screen
    data class Pair(val request: PairRequest) : Screen
    data object Settings : Screen
}

@Composable
fun AppRoot(
    container: AppContainer,
    activity: FragmentActivity,
    allowInsecureLocalRelay: Boolean = false,
    pendingSendUri: String? = null,
    onSendUriConsumed: () -> Unit = {},
) {
    val state by container.vault.state.collectAsStateWithLifecycle()
    val syncStatus by container.sync.status.collectAsStateWithLifecycle()
    var screen by remember { mutableStateOf<Screen>(Screen.List) }
    val unlocked = state is VaultState.Unlocked

    LaunchedEffect(unlocked) {
        if (unlocked) container.lockManager.onUserInteraction() else screen = Screen.List
    }

    // Telefonun QR okuyucusundan `sifrekasa://send` ya da `sifrekasa://pair` bağlantısıyla gelen istekler
    var linkError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pendingSendUri, unlocked) {
        if (pendingSendUri != null && unlocked) {
            try {
                val nowSec = System.currentTimeMillis() / 1000
                screen = if (PairRequest.isPairUri(pendingSendUri)) {
                    Screen.Pair(PairRequest.parse(pendingSendUri, nowSec, allowInsecureLocalRelay))
                } else {
                    Screen.Send(
                        SendRequest.parse(pendingSendUri, nowSec, allowInsecureLocalRelay),
                        external = true,
                    )
                }
            } catch (e: SendException) {
                linkError = e.message
            } catch (e: SyncException) {
                linkError = e.message
            }
            onSendUriConsumed()
        }
    }
    linkError?.let { message ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { linkError = null },
            title = { androidx.compose.material3.Text("Bağlantı açılamadı") },
            text = { androidx.compose.material3.Text(message) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { linkError = null }) { androidx.compose.material3.Text("Tamam") }
            },
        )
    }

    when (val current = state) {
        VaultState.NoVault -> SetupScreen(container.vault)
        VaultState.Locked -> UnlockScreen(container, activity)
        is VaultState.Unlocked -> when (val s = screen) {
            Screen.List -> VaultListScreen(
                entries = current.data.entries,
                notes = current.data.notes,
                cards = current.data.cards,
                hasPairedBrowsers = current.data.pairedBrowsers.isNotEmpty(),
                syncStatus = syncStatus,
                onToggleSync = {
                    if (syncStatus.active) container.sync.stopBridge() else container.sync.startBridge()
                },
                onAddLogin = { screen = Screen.EditLogin(null) },
                onAddNote = { screen = Screen.EditNote(null) },
                onAddCard = { screen = Screen.EditCard(null) },
                onOpenLogin = { screen = Screen.EditLogin(it) },
                onOpenNote = { screen = Screen.EditNote(it) },
                onOpenCard = { screen = Screen.EditCard(it) },
                onSettings = { screen = Screen.Settings },
                onScan = { screen = Screen.ScanNew },
                onCopyCode = { container.clipboard.copySensitive(it) },
                onLock = { container.vault.lock() },
            )
            is Screen.EditLogin -> EntryEditScreen(
                existing = current.data.entries.firstOrNull { it.id == s.id },
                prefill = s.prefill,
                vault = container.vault,
                clipboard = container.clipboard,
                onClose = { screen = Screen.List },
            )
            is Screen.EditNote -> NoteEditScreen(
                existing = current.data.notes.firstOrNull { it.id == s.id },
                vault = container.vault,
                clipboard = container.clipboard,
                onClose = { screen = Screen.List },
            )
            is Screen.EditCard -> CardEditScreen(
                existing = current.data.cards.firstOrNull { it.id == s.id },
                vault = container.vault,
                clipboard = container.clipboard,
                onClose = { screen = Screen.List },
            )
            Screen.ScanNew -> {
                var scanError by remember { mutableStateOf<String?>(null) }
                QrScannerScreen(
                    title = "QR tara",
                    error = scanError,
                    onScanned = { text ->
                        // Üç tür QR tanınır: tarayıcı eşleştirme, tek seferlik gönderim, 2FA (otpauth).
                        val nowSec = System.currentTimeMillis() / 1000
                        try {
                            screen = when {
                                PairRequest.isPairUri(text) -> Screen.Pair(PairRequest.parse(text, nowSec, allowInsecureLocalRelay))
                                SendRequest.isSendUri(text) -> Screen.Send(SendRequest.parse(text, nowSec, allowInsecureLocalRelay))
                                else -> Screen.EditLogin(id = null, prefill = OtpAuth.parse(text))
                            }
                        } catch (e: SendException) {
                            scanError = e.message
                        } catch (e: SyncException) {
                            scanError = e.message
                        } catch (e: OtpAuthException) {
                            scanError = "Tanınmayan QR: ${e.message}"
                        }
                    },
                    onCancel = { screen = Screen.List },
                )
            }
            is Screen.Send -> SendScreen(
                container = container,
                activity = activity,
                request = s.request,
                external = s.external,
                entries = current.data.entries,
                onClose = { screen = Screen.List },
            )
            is Screen.Pair -> PairScreen(
                container = container,
                request = s.request,
                onClose = { screen = Screen.List },
            )
            Screen.Settings -> SettingsScreen(
                container = container,
                activity = activity,
                onScanPair = { screen = Screen.ScanNew },
                onBack = { screen = Screen.List },
            )
        }
    }
}

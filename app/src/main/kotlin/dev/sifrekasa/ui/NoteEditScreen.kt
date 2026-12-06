package dev.sifrekasa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.sifrekasa.core.model.SecureNote
import dev.sifrekasa.data.VaultRepository
import dev.sifrekasa.security.ClipboardHelper
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditScreen(
    existing: SecureNote?,
    vault: VaultRepository,
    clipboard: ClipboardHelper,
    onClose: () -> Unit,
) {
    val original = remember { existing }
    var title by remember { mutableStateOf(original?.title.orEmpty()) }
    var content by remember { mutableStateOf(original?.content.orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val (copied, triggerCopy) = rememberCopyFeedback()
    val extended = SifreKasaTokens.colors

    val dirty = title != original?.title.orEmpty() || content != original?.content.orEmpty()

    fun back() {
        if (dirty) confirmDiscard = true else onClose()
    }

    fun save() {
        if (saving) return
        saving = true
        val now = System.currentTimeMillis()
        val note = SecureNote(
            id = original?.id ?: UUID.randomUUID().toString(),
            title = title.trim(),
            content = content,
            createdAt = original?.createdAt ?: now,
            updatedAt = now,
        )
        scope.launch {
            vault.upsertNote(note)
            onClose()
        }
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
                title = { Text(if (original == null) "Yeni güvenli not" else "Notu düzenle") },
                navigationIcon = {
                    IconButton(onClick = ::back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                    }
                },
                actions = {
                    if (original != null) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Sil", tint = MaterialTheme.colorScheme.error)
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
            VaultCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "GÜVENLİ NOT",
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
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("Not içeriği") },
                        minLines = 6,
                        shape = RoundedCornerShape(14.dp),
                        colors = vaultTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (content.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                clipboard.copySensitive(content)
                                triggerCopy()
                            },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(
                                imageVector = if (copied) Icons.Default.Check else VaultIcons.Copy,
                                contentDescription = null,
                                tint = if (copied) extended.success else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (copied) "Kopyalandı" else "İçeriği kopyala")
                        }
                    }
                }
            }

            Button(
                onClick = ::save,
                enabled = !saving && (title.isNotBlank() || content.isNotBlank()),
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

    if (confirmDelete && original != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Not silinsin mi?") },
            text = { Text("\"${original.title.ifBlank { "(başlıksız)" }}\" kalıcı olarak silinecek.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        vault.deleteNote(original.id)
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

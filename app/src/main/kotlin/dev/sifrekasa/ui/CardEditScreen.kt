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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.sifrekasa.core.model.CreditCard
import dev.sifrekasa.data.VaultRepository
import dev.sifrekasa.security.ClipboardHelper
import kotlinx.coroutines.launch
import java.util.UUID

internal fun detectCardBrand(number: String): String {
    val digits = number.filter(Char::isDigit)
    return when {
        digits.startsWith("4") -> "Visa"
        digits.startsWith("9792") -> "Troy"
        digits.startsWith("34") || digits.startsWith("37") -> "Amex"
        digits.length >= 2 && digits.take(2).toIntOrNull() in 51..55 -> "Mastercard"
        digits.length >= 4 && digits.take(4).toIntOrNull() in 2221..2720 -> "Mastercard"
        else -> ""
    }
}

internal fun maskCardNumber(number: String): String {
    val digits = number.filter(Char::isDigit)
    if (digits.length < 4) return number
    return "•••• •••• •••• ${digits.takeLast(4)}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardEditScreen(
    existing: CreditCard?,
    vault: VaultRepository,
    clipboard: ClipboardHelper,
    onClose: () -> Unit,
) {
    val original = remember { existing }
    var title by remember { mutableStateOf(original?.title.orEmpty()) }
    var cardholderName by remember { mutableStateOf(original?.cardholderName.orEmpty()) }
    var number by remember { mutableStateOf(original?.number.orEmpty()) }
    var expiryMonth by remember { mutableStateOf(original?.expiryMonth.orEmpty()) }
    var expiryYear by remember { mutableStateOf(original?.expiryYear.orEmpty()) }
    var cvv by remember { mutableStateOf(original?.cvv.orEmpty()) }
    var brand by remember { mutableStateOf(original?.brand.orEmpty()) }
    var notes by remember { mutableStateOf(original?.notes.orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val (numCopied, triggerNumCopy) = rememberCopyFeedback()
    val (cvvCopied, triggerCvvCopy) = rememberCopyFeedback()
    val extended = SifreKasaTokens.colors

    val dirty = title != original?.title.orEmpty() ||
        cardholderName != original?.cardholderName.orEmpty() ||
        number != original?.number.orEmpty() ||
        expiryMonth != original?.expiryMonth.orEmpty() ||
        expiryYear != original?.expiryYear.orEmpty() ||
        cvv != original?.cvv.orEmpty() ||
        brand != original?.brand.orEmpty() ||
        notes != original?.notes.orEmpty()

    fun back() {
        if (dirty) confirmDiscard = true else onClose()
    }

    fun save() {
        if (saving) return
        saving = true
        val now = System.currentTimeMillis()
        val resolvedBrand = brand.trim().ifEmpty { detectCardBrand(number) }
        val card = CreditCard(
            id = original?.id ?: UUID.randomUUID().toString(),
            title = title.trim().ifEmpty { resolvedBrand.ifEmpty { "Kredi Kartı" } },
            cardholderName = cardholderName.trim(),
            number = number.filter { it.isDigit() || it == ' ' }.trim(),
            expiryMonth = expiryMonth.filter(Char::isDigit).take(2),
            expiryYear = expiryYear.filter(Char::isDigit).take(4),
            cvv = cvv.filter(Char::isDigit).take(4),
            brand = resolvedBrand,
            notes = notes,
            createdAt = original?.createdAt ?: now,
            updatedAt = now,
        )
        scope.launch {
            vault.upsertCard(card)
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
                title = { Text(if (original == null) "Yeni kredi kartı" else "Kartı düzenle") },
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
                        text = "KART BİLGİLERİ",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Kart adı (ör. Banka / Kişisel)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = vaultTextFieldColors(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = cardholderName,
                        onValueChange = { cardholderName = it },
                        label = { Text("Kart üzerindeki ad") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = vaultTextFieldColors(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = number,
                        onValueChange = { next ->
                            number = next
                            val detected = detectCardBrand(next)
                            if (detected.isNotEmpty() && brand.isBlank()) brand = detected
                        },
                        label = { Text("Kart numarası") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = vaultTextFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        trailingIcon = if (number.isNotBlank()) {
                            {
                                IconButton(
                                    onClick = {
                                        clipboard.copySensitive(number.filter(Char::isDigit))
                                        triggerNumCopy()
                                    },
                                ) {
                                    Icon(
                                        imageVector = if (numCopied) Icons.Default.Check else VaultIcons.Copy,
                                        contentDescription = "Kart numarasını kopyala",
                                        tint = if (numCopied) extended.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        } else null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = expiryMonth,
                            onValueChange = { expiryMonth = it.filter(Char::isDigit).take(2) },
                            label = { Text("Ay (AA)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = vaultTextFieldColors(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = expiryYear,
                            onValueChange = { expiryYear = it.filter(Char::isDigit).take(4) },
                            label = { Text("Yıl (YYYY)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = vaultTextFieldColors(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    PasswordField(
                        value = cvv,
                        onValueChange = { cvv = it.filter(Char::isDigit).take(4) },
                        label = "Güvenlik kodu (CVV)",
                        imeAction = ImeAction.Next,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (cvv.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                clipboard.copySensitive(cvv)
                                triggerCvvCopy()
                            },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(
                                imageVector = if (cvvCopied) Icons.Default.Check else VaultIcons.Copy,
                                contentDescription = null,
                                tint = if (cvvCopied) extended.success else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (cvvCopied) "CVV kopyalandı" else "CVV kopyala")
                        }
                    }
                    OutlinedTextField(
                        value = brand,
                        onValueChange = { brand = it },
                        label = { Text("Kart türü (Visa, Mastercard, Troy…)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = vaultTextFieldColors(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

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
                        label = { Text("Not (ör. PIN, ek bilgi)") },
                        minLines = 2,
                        shape = RoundedCornerShape(14.dp),
                        colors = vaultTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Button(
                onClick = ::save,
                enabled = !saving && (title.isNotBlank() || number.isNotBlank()),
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
            title = { Text("Kart silinsin mi?") },
            text = { Text("\"${original.title.ifBlank { "Kredi kartı" }}\" kalıcı olarak silinecek.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        vault.deleteCard(original.id)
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

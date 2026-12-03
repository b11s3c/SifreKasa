package dev.sifrekasa.ui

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import dev.sifrekasa.AppContainer
import dev.sifrekasa.data.UnlockResult
import dev.sifrekasa.security.BiometricAuth
import kotlinx.coroutines.launch
import java.security.GeneralSecurityException

@Composable
fun UnlockScreen(container: AppContainer, activity: FragmentActivity) {
    val vault = container.vault
    val biometrics = container.biometricKeyStore
    var password by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var biometricEnabled by remember { mutableStateOf(biometrics.isEnabled && BiometricAuth.isAvailable(activity)) }
    val scope = rememberCoroutineScope()

    fun report(result: UnlockResult, wrongKeyMessage: String) {
        error = when (result) {
            UnlockResult.SUCCESS -> null
            UnlockResult.WRONG_KEY -> wrongKeyMessage
            UnlockResult.CORRUPTED -> "Kasa dosyası okunamadı ya da bozuk."
        }
    }

    fun unlockWithPassword() {
        if (working || password.isEmpty()) return
        val chars = password.toCharArray()
        password = ""
        working = true
        error = null
        scope.launch {
            try {
                report(vault.unlockWithPassword(chars), "Ana parola yanlış.")
            } catch (e: Exception) {
                error = "Kilit açılamadı. Cihazda yeterli boş bellek olmayabilir."
            } finally {
                working = false
            }
        }
    }

    fun unlockWithBiometrics() {
        val cipher = biometrics.decryptCipherOrNull()
        if (cipher == null) {
            biometricEnabled = false
            error = "Biyometrik kilit geçersiz oldu (parmak izi kayıtları değişmiş olabilir). " +
                "Ana parolayla açıp Ayarlar'dan yeniden etkinleştir."
            return
        }
        BiometricAuth.prompt(
            activity = activity,
            title = "Kasayı aç",
            negativeText = "Parola kullan",
            cipher = cipher,
            onSuccess = { authenticated ->
                val dek = try {
                    biometrics.unwrap(authenticated)
                } catch (e: GeneralSecurityException) {
                    null
                }
                if (dek == null) {
                    biometrics.disable()
                    biometricEnabled = false
                    error = "Biyometrik anahtar okunamadı. Ana parolayla aç."
                } else {
                    working = true
                    scope.launch {
                        try {
                            val result = vault.unlockWithDek(dek)
                            if (result == UnlockResult.WRONG_KEY) {
                                biometrics.disable()
                                biometricEnabled = false
                            }
                            report(result, "Biyometrik anahtar bu kasayla eşleşmiyor. Ana parolayla aç.")
                        } finally {
                            working = false
                        }
                    }
                }
            },
            onFailure = { message -> error = message },
        )
    }

    LaunchedEffect(Unit) {
        if (biometricEnabled) unlockWithBiometrics()
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        VaultHeroBackdrop(
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                VaultEmblem(size = 88.dp, locked = true)
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = "ŞifreKasa",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Kasanız şifreli ve kilitli.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(28.dp))

                VaultCard {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        PasswordField(
                            value = password,
                            onValueChange = {
                                password = it
                                if (error != null) error = null
                            },
                            label = "Ana parola",
                            onImeAction = ::unlockWithPassword,
                            enabled = !working,
                            isError = error != null,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        error?.let {
                            InfoBanner(text = it, tone = BannerTone.ERROR)
                        }

                        Button(
                            onClick = ::unlockWithPassword,
                            enabled = !working && password.isNotEmpty(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            if (working) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Açılıyor…")
                            } else {
                                Text("Kilidi aç")
                            }
                        }

                        if (biometricEnabled) {
                            OutlinedButton(
                                onClick = ::unlockWithBiometrics,
                                enabled = !working,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            ) {
                                Icon(
                                    imageVector = VaultIcons.Fingerprint,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Biyometriyle aç")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = VaultIcons.ShieldLock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "Çevrimdışı · Yerel şifreleme",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    )
                }
            }
        }
    }
}

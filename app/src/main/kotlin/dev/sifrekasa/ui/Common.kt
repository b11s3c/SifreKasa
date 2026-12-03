package dev.sifrekasa.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

/** Her saniye başında güncellenen Unix zamanı (saniye). */
@Composable
fun rememberEpochSeconds(): Long {
    val seconds by produceState(System.currentTimeMillis() / 1000) {
        while (true) {
            val now = System.currentTimeMillis()
            value = now / 1000
            delay(1000 - now % 1000)
        }
    }
    return seconds
}

/** "123456" -> "123 456" */
fun formatCode(code: String): String = code.substring(0, code.length / 2) + " " + code.substring(code.length / 2)

/**
 * Parola alanı. Değer bilerek rememberSaveable ile SAKLANMAZ: kayıtlı durum paketine
 * (ve oradan diske) gizli veri yazılmasın.
 */
@Composable
fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {},
    isError: Boolean = false,
    enabled: Boolean = true,
    supportingText: String? = null,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        isError = isError,
        shape = RoundedCornerShape(14.dp),
        supportingText = supportingText?.let { { Text(it) } },
        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(onAny = { onImeAction() }),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) VaultIcons.EyeOff else VaultIcons.Eye,
                    contentDescription = if (visible) "Gizle" else "Göster",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        colors = vaultTextFieldColors(),
        modifier = modifier,
    )
}

@Composable
fun vaultTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
)

/**
 * ŞifreKasa'nın geometrik kasa madalyonu: derin lacivert + pirinç/altın kilit detayı.
 */
@Composable
fun VaultEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 84.dp,
    locked: Boolean = true,
) {
    val gold = SifreKasaTokens.colors.gold
    val navyCore = Color(0xFF1A355B)
    val navyDeep = Color(0xFF0E203B)

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val center = Offset(w / 2f, h / 2f)

        // Dış yumuşak halka
        drawCircle(
            color = gold.copy(alpha = 0.14f),
            radius = w * 0.49f,
            center = center,
        )
        drawCircle(
            color = gold.copy(alpha = 0.35f),
            radius = w * 0.49f,
            center = center,
            style = Stroke(width = w * 0.016f),
        )

        // Ana lacivert madalyon
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(navyCore, navyDeep),
                start = Offset(0f, 0f),
                end = Offset(w, h),
            ),
            radius = w * 0.41f,
            center = center,
        )

        // Kasa kilit halkası (shackle)
        val shackleWidth = w * 0.25f
        val shackleHeight = h * 0.22f
        val shackleTop = h * 0.28f
        val shackleLeft = center.x - shackleWidth / 2f
        drawArc(
            color = Color.White,
            startAngle = 180f,
            sweepAngle = if (locked) 180f else 135f,
            useCenter = false,
            topLeft = Offset(shackleLeft, shackleTop),
            size = Size(shackleWidth, shackleHeight),
            style = Stroke(width = w * 0.055f, cap = StrokeCap.Round),
        )
        drawLine(
            color = Color.White,
            start = Offset(shackleLeft, shackleTop + shackleHeight / 2f),
            end = Offset(shackleLeft, h * 0.49f),
            strokeWidth = w * 0.055f,
            cap = StrokeCap.Round,
        )
        if (locked) {
            drawLine(
                color = Color.White,
                start = Offset(shackleLeft + shackleWidth, shackleTop + shackleHeight / 2f),
                end = Offset(shackleLeft + shackleWidth, h * 0.49f),
                strokeWidth = w * 0.055f,
                cap = StrokeCap.Round,
            )
        }

        // Kilit gövdesi
        val bodyW = w * 0.40f
        val bodyH = h * 0.28f
        val bodyTop = h * 0.46f
        val bodyLeft = center.x - bodyW / 2f
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(w * 0.065f, w * 0.065f),
        )

        // Altın pirinç anahtar deliği
        drawCircle(
            color = gold,
            radius = w * 0.044f,
            center = Offset(center.x, bodyTop + bodyH * 0.42f),
        )
        drawLine(
            color = gold,
            start = Offset(center.x, bodyTop + bodyH * 0.46f),
            end = Offset(center.x, bodyTop + bodyH * 0.72f),
            strokeWidth = w * 0.042f,
            cap = StrokeCap.Round,
        )
    }
}

/** Üst çubuklar için kompakt ŞifreKasa rozeti. */
@Composable
fun VaultBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) {
    val gold = SifreKasaTokens.colors.gold
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFF1A355B),
        border = BorderStroke(1.dp, gold.copy(alpha = 0.45f)),
        modifier = modifier.size(size),
    ) {
        Canvas(modifier = Modifier.padding(6.dp)) {
            val w = this.size.width
            val h = this.size.height
            val center = Offset(w / 2f, h / 2f)

            val shackleW = w * 0.50f
            val shackleH = h * 0.46f
            val shackleLeft = center.x - shackleW / 2f
            drawArc(
                color = Color.White,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(shackleLeft, h * 0.04f),
                size = Size(shackleW, shackleH),
                style = Stroke(width = w * 0.11f, cap = StrokeCap.Round),
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(w * 0.12f, h * 0.40f),
                size = Size(w * 0.76f, h * 0.56f),
                cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
            )
            drawCircle(
                color = gold,
                radius = w * 0.10f,
                center = Offset(center.x, h * 0.68f),
            )
        }
    }
}

/** İnce kenarlıklı, yuvarlatılmış kasa kartı. */
@Composable
fun VaultCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    borderColor: Color = SifreKasaTokens.colors.cardBorder,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(18.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(content = content)
        }
    } else {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(content = content)
        }
    }
}

/** Kilit ve kurulum ekranları için yumuşak üstten aşağıya kasa arka planı. */
@Composable
fun VaultHeroBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val extended = SifreKasaTokens.colors
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                0f to extended.heroTop,
                0.38f to extended.heroBottom,
                1f to extended.heroBottom,
            )
        )
    ) {
        content()
    }
}

private val AvatarPaletteLight = listOf(
    Color(0xFF1B365D) to Color(0xFFDCE8FA),
    Color(0xFF0F5E59) to Color(0xFFD6F3EE),
    Color(0xFF8C5A0B) to Color(0xFFFAEDD0),
    Color(0xFF53347A) to Color(0xFFECE2FA),
    Color(0xFF8B2B4B) to Color(0xFFFBE1EA),
    Color(0xFF285538) to Color(0xFFDCF4E3),
)

private val AvatarPaletteDark = listOf(
    Color(0xFF9EC5FF) to Color(0xFF1A3154),
    Color(0xFF6EE7D8) to Color(0xFF123634),
    Color(0xFFF2C86B) to Color(0xFF3A2B0E),
    Color(0xFFCDB4FF) to Color(0xFF2D2047),
    Color(0xFFF9A8C9) to Color(0xFF421C2E),
    Color(0xFF86EFAC) to Color(0xFF153422),
)

/** Kayıt başlığı veya alan adından deterministik renkli monogram rozeti. */
@Composable
fun EntryAvatar(
    title: String,
    url: String = "",
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
) {
    val isDark = MaterialTheme.colorScheme.background.red < 0.2f
    val source = title.trim().ifBlank {
        url.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
    }
    val initial = source.firstOrNull { it.isLetterOrDigit() }
        ?.uppercase(Locale.forLanguageTag("tr"))
        ?: "?"
    val palette = if (isDark) AvatarPaletteDark else AvatarPaletteLight
    val (fg, bg) = palette[abs(source.lowercase(Locale.ROOT).hashCode()) % palette.size]

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(13.dp))
            .background(bg),
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = fg,
        )
    }
}

/** 2FA, Geçiş anahtarı, Etkin gibi kompakt bilgi rozetleri. */
@Composable
fun MetaBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

enum class BannerTone { INFO, SUCCESS, WARNING, ERROR }

@Composable
fun InfoBanner(
    text: String,
    tone: BannerTone = BannerTone.INFO,
    modifier: Modifier = Modifier,
) {
    val extended = SifreKasaTokens.colors
    val (bg, fg) = when (tone) {
        BannerTone.INFO -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) to MaterialTheme.colorScheme.onPrimaryContainer
        BannerTone.SUCCESS -> extended.successContainer to extended.onSuccessContainer
        BannerTone.WARNING -> extended.warningContainer to extended.onWarningContainer
        BannerTone.ERROR -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
        )
    }
}

/** 0..4 arası parola gücü tahmini (yalnızca görsel geri bildirim). */
fun estimatePasswordStrength(password: String): Int {
    if (password.isEmpty()) return 0
    var score = 0
    if (password.length >= 8) score++
    if (password.length >= 12) score++
    if (password.length >= 16) score++
    val classes = listOf(
        password.any { it.isLowerCase() },
        password.any { it.isUpperCase() },
        password.any { it.isDigit() },
        password.any { !it.isLetterOrDigit() },
    ).count { it }
    if (classes >= 3) score++
    if (classes == 4 && password.length >= 10) score++
    return when {
        password.length < 6 -> 1
        score <= 1 -> 1
        score == 2 -> 2
        score <= 4 -> 3
        else -> 4
    }
}

/** Canlı 4 segmentli parola gücü göstergesi. */
@Composable
fun PasswordStrengthBar(
    password: String,
    modifier: Modifier = Modifier,
) {
    if (password.isEmpty()) return
    val level = estimatePasswordStrength(password)
    val extended = SifreKasaTokens.colors
    val activeColor = when (level) {
        1 -> MaterialTheme.colorScheme.error
        2 -> extended.warning
        3 -> MaterialTheme.colorScheme.primary
        else -> extended.success
    }
    val label = when (level) {
        1 -> "Zayıf"
        2 -> "Orta"
        3 -> "Güçlü"
        else -> "Çok güçlü"
    }
    val inactiveColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (segment in 1..4) {
                val color by animateColorAsState(
                    targetValue = if (segment <= level) activeColor else inactiveColor,
                    label = "strengthColor",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(color),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Parola gücü: $label",
                style = MaterialTheme.typography.labelSmall,
                color = activeColor,
            )
            Text(
                text = "${password.length} karakter",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Kopyalama düğmelerinde kısa süreli "Kopyalandı" geri bildirimi yönetir. */
@Composable
fun rememberCopyFeedback(durationMs: Long = 1600L): Pair<Boolean, () -> Unit> {
    var tick by remember { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(tick) {
        if (tick > 0) {
            copied = true
            delay(durationMs)
            copied = false
        }
    }
    return copied to { tick++ }
}

package dev.sifrekasa.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * ŞifreKasa'ya özgü hafif vektör simgeler (material-icons-extended bağımlılığı olmadan).
 */
object VaultIcons {

    val Eye: ImageVector by lazy {
        ImageVector.Builder("Eye", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(2.5f, 12f)
                curveTo(4.6f, 7.6f, 8.1f, 5.5f, 12f, 5.5f)
                curveTo(15.9f, 5.5f, 19.4f, 7.6f, 21.5f, 12f)
                curveTo(19.4f, 16.4f, 15.9f, 18.5f, 12f, 18.5f)
                curveTo(8.1f, 18.5f, 4.6f, 16.4f, 2.5f, 12f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
            ) {
                moveTo(15f, 12f)
                arcTo(3f, 3f, 0f, true, true, 9f, 12f)
                arcTo(3f, 3f, 0f, true, true, 15f, 12f)
                close()
            }
        }.build()
    }

    val EyeOff: ImageVector by lazy {
        ImageVector.Builder("EyeOff", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3f, 3f)
                lineTo(21f, 21f)
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(10.6f, 5.7f)
                curveTo(11.1f, 5.6f, 11.5f, 5.5f, 12f, 5.5f)
                curveTo(15.9f, 5.5f, 19.4f, 7.6f, 21.5f, 12f)
                curveTo(20.6f, 13.8f, 19.4f, 15.2f, 18f, 16.3f)
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(14.5f, 18.1f)
                curveTo(13.7f, 18.4f, 12.9f, 18.5f, 12f, 18.5f)
                curveTo(8.1f, 18.5f, 4.6f, 16.4f, 2.5f, 12f)
                curveTo(3.5f, 10f, 4.9f, 8.4f, 6.5f, 7.3f)
            }
        }.build()
    }

    val QrCode: ImageVector by lazy {
        ImageVector.Builder("QrCode", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // Top-left finder
                moveTo(3.5f, 4.5f)
                horizontalLineTo(9.5f)
                verticalLineTo(10.5f)
                horizontalLineTo(3.5f)
                close()
                // Top-right finder
                moveTo(14.5f, 4.5f)
                horizontalLineTo(20.5f)
                verticalLineTo(10.5f)
                horizontalLineTo(14.5f)
                close()
                // Bottom-left finder
                moveTo(3.5f, 14.5f)
                horizontalLineTo(9.5f)
                verticalLineTo(20.5f)
                horizontalLineTo(3.5f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(5.7f, 6.7f); horizontalLineTo(7.3f); verticalLineTo(8.3f); horizontalLineTo(5.7f); close()
                moveTo(16.7f, 6.7f); horizontalLineTo(18.3f); verticalLineTo(8.3f); horizontalLineTo(16.7f); close()
                moveTo(5.7f, 16.7f); horizontalLineTo(7.3f); verticalLineTo(18.3f); horizontalLineTo(5.7f); close()
                moveTo(14f, 14f); horizontalLineTo(16.5f); verticalLineTo(16.5f); horizontalLineTo(14f); close()
                moveTo(18.5f, 14f); horizontalLineTo(21f); verticalLineTo(16.5f); horizontalLineTo(18.5f); close()
                moveTo(14f, 18.5f); horizontalLineTo(16.5f); verticalLineTo(21f); horizontalLineTo(14f); close()
                moveTo(18.5f, 18.5f); horizontalLineTo(21f); verticalLineTo(21f); horizontalLineTo(18.5f); close()
            }
        }.build()
    }

    val Copy: ImageVector by lazy {
        ImageVector.Builder("Copy", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9f, 9f)
                horizontalLineTo(19f)
                arcTo(1.5f, 1.5f, 0f, false, true, 20.5f, 10.5f)
                verticalLineTo(19.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 19f, 21f)
                horizontalLineTo(9f)
                arcTo(1.5f, 1.5f, 0f, false, true, 7.5f, 19.5f)
                verticalLineTo(10.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 9f, 9f)
                close()
                moveTo(5.5f, 15f)
                horizontalLineTo(5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 3.5f, 13.5f)
                verticalLineTo(4.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 5f, 3f)
                horizontalLineTo(14f)
                arcTo(1.5f, 1.5f, 0f, false, true, 15.5f, 4.5f)
                verticalLineTo(5.5f)
            }
        }.build()
    }

    val Key: ImageVector by lazy {
        ImageVector.Builder("Key", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12.2f, 11.8f)
                arcTo(4.5f, 4.5f, 0f, true, true, 5.8f, 5.4f)
                arcTo(4.5f, 4.5f, 0f, true, true, 12.2f, 11.8f)
                close()
                moveTo(12.2f, 11.8f)
                lineTo(20.5f, 20.1f)
                moveTo(17.5f, 17.1f)
                lineTo(19.8f, 14.8f)
                moveTo(15f, 14.6f)
                lineTo(17.3f, 12.3f)
            }
        }.build()
    }

    val ShieldLock: ImageVector by lazy {
        ImageVector.Builder("ShieldLock", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 2.8f)
                lineTo(19.5f, 5.8f)
                verticalLineTo(11.3f)
                curveTo(19.5f, 16.1f, 16.2f, 19.8f, 12f, 21.2f)
                curveTo(7.8f, 19.8f, 4.5f, 16.1f, 4.5f, 11.3f)
                verticalLineTo(5.8f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9.8f, 11.5f)
                verticalLineTo(10.1f)
                arcTo(2.2f, 2.2f, 0f, false, true, 14.2f, 10.1f)
                verticalLineTo(11.5f)
                moveTo(8.8f, 11.5f)
                horizontalLineTo(15.2f)
                verticalLineTo(15.8f)
                horizontalLineTo(8.8f)
                close()
            }
        }.build()
    }

    val Fingerprint: ImageVector by lazy {
        ImageVector.Builder("Fingerprint", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(12f, 11f)
                verticalLineTo(15.5f)
                curveTo(12f, 17.5f, 11.3f, 19.2f, 10.2f, 20.5f)
                moveTo(8.8f, 10.8f)
                curveTo(8.8f, 9f, 10.2f, 7.6f, 12f, 7.6f)
                curveTo(13.8f, 7.6f, 15.2f, 9f, 15.2f, 10.8f)
                verticalLineTo(14.5f)
                curveTo(15.2f, 17f, 14.3f, 19.3f, 13f, 21f)
                moveTo(5.6f, 11.5f)
                curveTo(5.6f, 7.6f, 8.5f, 4.6f, 12f, 4.6f)
                curveTo(15.5f, 4.6f, 18.4f, 7.6f, 18.4f, 11.5f)
                verticalLineTo(14f)
                curveTo(18.4f, 16.3f, 17.8f, 18.5f, 16.8f, 20.2f)
                moveTo(8.8f, 14.2f)
                curveTo(8.8f, 16.2f, 8.2f, 18f, 7.2f, 19.4f)
            }
        }.build()
    }

    val Sparkles: ImageVector by lazy {
        ImageVector.Builder("Sparkles", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(10.5f, 3f)
                lineTo(12.2f, 8.8f)
                lineTo(18f, 10.5f)
                lineTo(12.2f, 12.2f)
                lineTo(10.5f, 18f)
                lineTo(8.8f, 12.2f)
                lineTo(3f, 10.5f)
                lineTo(8.8f, 8.8f)
                close()
                moveTo(18f, 14f)
                lineTo(18.9f, 16.9f)
                lineTo(21.8f, 17.8f)
                lineTo(18.9f, 18.7f)
                lineTo(18f, 21.6f)
                lineTo(17.1f, 18.7f)
                lineTo(14.2f, 17.8f)
                lineTo(17.1f, 16.9f)
                close()
            }
        }.build()
    }

    val Laptop: ImageVector by lazy {
        ImageVector.Builder("Laptop", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4.5f, 6f)
                horizontalLineTo(19.5f)
                arcTo(1f, 1f, 0f, false, true, 20.5f, 7f)
                verticalLineTo(16f)
                horizontalLineTo(3.5f)
                verticalLineTo(7f)
                arcTo(1f, 1f, 0f, false, true, 4.5f, 6f)
                close()
                moveTo(2f, 18.5f)
                horizontalLineTo(22f)
            }
        }.build()
    }

    val Note: ImageVector by lazy {
        ImageVector.Builder("Note", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5f, 3.5f)
                horizontalLineTo(15.5f)
                lineTo(19.5f, 7.5f)
                verticalLineTo(20.5f)
                horizontalLineTo(5f)
                close()
                moveTo(15f, 3.5f)
                verticalLineTo(8f)
                horizontalLineTo(19.5f)
                moveTo(8.5f, 12f)
                horizontalLineTo(15.5f)
                moveTo(8.5f, 15.5f)
                horizontalLineTo(13.5f)
            }
        }.build()
    }

    val CreditCard: ImageVector by lazy {
        ImageVector.Builder("CreditCard", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3.5f, 6f)
                horizontalLineTo(20.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 22f, 7.5f)
                verticalLineTo(16.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 20.5f, 18f)
                horizontalLineTo(3.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 2f, 16.5f)
                verticalLineTo(7.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 3.5f, 6f)
                close()
                moveTo(2f, 10f)
                horizontalLineTo(22f)
                moveTo(6f, 14.5f)
                horizontalLineTo(10f)
            }
        }.build()
    }
}

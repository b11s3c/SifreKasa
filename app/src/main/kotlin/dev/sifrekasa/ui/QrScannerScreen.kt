package dev.sifrekasa.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.sifrekasa.core.qr.QrDecoder
import java.util.concurrent.Executors

/**
 * Kamerayla QR tarar. Kareler yalnızca bellekte, cihazda çözülür; hiçbir yere kaydedilmez.
 * [onScanned] her okunan QR için ana iş parçacığında çağrılır; çağıran içeriği beğenmezse
 * [error] ile bildirir ve tarama sürer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrScannerScreen(title: String, error: String?, onScanned: (String) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var denied by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        denied = !it
    }
    LaunchedEffect(Unit) {
        if (!granted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }
    BackHandler(onBack = onCancel)

    Scaffold(
        containerColor = if (granted) Color.Black else MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                ),
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (granted) {
                CameraPreview(onScanned)
                ScannerViewfinderOverlay(hasError = error != null)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (error != null) MaterialTheme.colorScheme.errorContainer else Color(0xCC0F172A),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                ) {
                    Text(
                        text = error ?: "QR kodunu çerçevenin içine hizala.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (error != null) MaterialTheme.colorScheme.onErrorContainer else Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    )
                }
            } else {
                VaultCard(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(
                            imageVector = VaultIcons.QrCode,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp),
                        )
                        Text(
                            text = "Kamera izni gerekli",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = "QR taramak için kamera izni gerekiyor. Görüntü yalnızca cihazda işlenir ve kaydedilmez.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        if (denied) {
                            InfoBanner(
                                text = "İzin verilmedi. Sistem ayarlarından kamera iznini açabilir ya da anahtarı elle girebilirsin.",
                                tone = BannerTone.WARNING,
                            )
                        }
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Text("İzin ver")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerViewfinderOverlay(hasError: Boolean) {
    val bracketColor = if (hasError) MaterialTheme.colorScheme.error else Color(0xFFE5B552)
    Canvas(modifier = Modifier.fillMaxSize()) {
        val boxSize = (size.minDimension * 0.66f).coerceAtMost(280.dp.toPx())
        val left = (size.width - boxSize) / 2f
        val top = (size.height - boxSize) / 2f - 24.dp.toPx()
        val radius = 22.dp.toPx()

        val scrimPath = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addRoundRect(
                RoundRect(
                    rect = Rect(Offset(left, top), Size(boxSize, boxSize)),
                    cornerRadius = CornerRadius(radius, radius),
                ),
            )
        }
        drawPath(scrimPath, color = Color.Black.copy(alpha = 0.58f))

        // Köşe çerçeve çizgileri
        val cornerLen = 30.dp.toPx()
        val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
        val right = left + boxSize
        val bottom = top + boxSize

        // Sol üst
        drawPath(
            Path().apply {
                moveTo(left, top + cornerLen)
                lineTo(left, top + radius)
                quadraticTo(left, top, left + radius, top)
                lineTo(left + cornerLen, top)
            },
            color = bracketColor,
            style = stroke,
        )
        // Sağ üst
        drawPath(
            Path().apply {
                moveTo(right - cornerLen, top)
                lineTo(right - radius, top)
                quadraticTo(right, top, right, top + radius)
                lineTo(right, top + cornerLen)
            },
            color = bracketColor,
            style = stroke,
        )
        // Sol alt
        drawPath(
            Path().apply {
                moveTo(left, bottom - cornerLen)
                lineTo(left, bottom - radius)
                quadraticTo(left, bottom, left + radius, bottom)
                lineTo(left + cornerLen, bottom)
            },
            color = bracketColor,
            style = stroke,
        )
        // Sağ alt
        drawPath(
            Path().apply {
                moveTo(right - cornerLen, bottom)
                lineTo(right - radius, bottom)
                quadraticTo(right, bottom, right, bottom - radius)
                lineTo(right, bottom - cornerLen)
            },
            color = bracketColor,
            style = stroke,
        )
    }
}

@Composable
private fun CameraPreview(onScanned: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnScanned by rememberUpdatedState(onScanned)
    val previewView = remember { PreviewView(context) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    LaunchedEffect(Unit) {
        val cameraProvider = ProcessCameraProvider.awaitInstance(context)
        provider = cameraProvider
        val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        val decoder = QrDecoder()
        val mainHandler = Handler(Looper.getMainLooper())
        var lastText: String? = null
        var lastTime = 0L
        analysis.setAnalyzer(executor) { image ->
            try {
                val plane = image.planes[0]
                val luminance = ByteArray(plane.buffer.remaining()).also { plane.buffer.get(it) }
                val text = decoder.decode(luminance, plane.rowStride, image.width, image.height)
                val now = System.currentTimeMillis()
                // Aynı QR'ı saniyede onlarca kez bildirme.
                if (text != null && (text != lastText || now - lastTime > 2000)) {
                    lastText = text
                    lastTime = now
                    mainHandler.post { currentOnScanned(text) }
                }
            } finally {
                image.close()
            }
        }
        cameraProvider.unbindAll()
        cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
    }
    DisposableEffect(Unit) {
        onDispose {
            provider?.unbindAll()
            executor.shutdown()
        }
    }
    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

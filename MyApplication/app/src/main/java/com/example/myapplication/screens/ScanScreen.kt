package com.example.myapplication.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.myapplication.api_service.PairDeviceRequest
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.friendlyError
import com.example.myapplication.ui.theme.*
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/** The glasses' QR may hold just the code or a link/prefix like "gabai:ABC123"; keep the last part. */
private fun normalizeCode(raw: String): String =
    raw.trim().substringAfterLast('/').substringAfterLast(':').substringAfterLast('=').trim().uppercase()

private fun codeError(code: String): String? = when {
    code.isBlank() -> "Enter the code printed on the glasses"
    code.length < 4 -> "The code is too short"
    code.length > 64 -> "The code is too long"
    else -> null
}

@Composable
fun ScanScreen(
    personId: Int,
    onPaired: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPermission = granted
    }
    LaunchedEffect(Unit) {
        if (!hasCameraPermission) launcher.launch(Manifest.permission.CAMERA)
    }

    var pairing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showManual by remember { mutableStateOf(false) }
    // The camera keeps finding the same QR many times a second; only try each code once.
    var lastTried by remember { mutableStateOf<String?>(null) }

    fun pair(rawCode: String) {
        val code = normalizeCode(rawCode)
        if (pairing || codeError(code) != null) return
        pairing = true
        error = null
        lastTried = code
        scope.launch {
            try {
                RetrofitClient.api.pairDevice(personId, PairDeviceRequest(code))
                showManual = false
                onPaired()
            } catch (e: Exception) {
                error = friendlyError(e)
            } finally {
                pairing = false
            }
        }
    }

    val onDetected by rememberUpdatedState<(String) -> Unit> { raw ->
        if (!pairing && normalizeCode(raw) != lastTried) pair(raw)
    }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE, Barcode.FORMAT_DATA_MATRIX, Barcode.FORMAT_CODE_128)
                .build()
        )
    }
    DisposableEffect(Unit) {
        onDispose {
            scanner.close()
            analysisExecutor.shutdown()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (hasCameraPermission) {
            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx)
                    val providerFuture = ProcessCameraProvider.getInstance(ctx)
                    providerFuture.addListener({
                        val provider = providerFuture.get()
                        val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also { it.setAnalyzer(analysisExecutor) { proxy -> analyze(proxy, scanner) { code -> onDetected(code) } } }
                        try {
                            provider.unbindAll()
                            provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                        } catch (exc: Exception) {
                            exc.printStackTrace()
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = Dimens.ScreenPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.fillMaxWidth().height(56.dp)) {
                IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
            }

            Text(
                "Scan the Eyeglass Code",
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Point your camera at the QR code on the smart glasses. It pairs automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.75f),
                textAlign = TextAlign.Center
            )

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (hasCameraPermission) {
                    ScanFrame(Modifier.size(280.dp))
                    if (pairing) CircularProgressIndicator(color = Color.White)
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Camera access is needed to scan the eyeglass code. You can also type the code instead.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        TextButton(onClick = { launcher.launch(Manifest.permission.CAMERA) }) {
                            Text("Allow camera", style = MaterialTheme.typography.titleSmall, color = BrandSoft)
                        }
                    }
                }
            }

            if (error != null && !showManual) {
                Text(
                    error!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Danger, MaterialTheme.shapes.small)
                        .padding(12.dp)
                )
                Spacer(Modifier.height(Dimens.ItemGap))
            }

            PrimaryButton(
                "Enter code manually",
                onClick = { error = null; showManual = true },
                icon = Icons.Default.Keyboard,
                loading = pairing && !showManual
            )
            Spacer(Modifier.height(Dimens.SectionGap))
        }
    }

    if (showManual) {
        var code by remember { mutableStateOf("") }
        var submitted by remember { mutableStateOf(false) }
        val normalized = normalizeCode(code)
        AppDialog(
            title = "Enter the glasses code",
            description = "It's printed under the QR code on the glasses, e.g. GABAI-7F3K2.",
            icon = Icons.Default.QrCodeScanner,
            confirmText = "Pair",
            confirmLoading = pairing,
            onDismiss = { if (!pairing) showManual = false },
            onConfirm = {
                submitted = true
                if (codeError(normalized) == null) {
                    lastTried = null
                    pair(code)
                }
            }
        ) {
            FormField(
                label = "Device code",
                value = code,
                onValueChange = { code = it; error = null },
                placeholder = "GABAI-7F3K2",
                error = (if (submitted) codeError(normalized) else null) ?: error,
                capitalization = KeyboardCapitalization.Characters,
                imeAction = ImeAction.Done
            )
        }
    }
}

@OptIn(ExperimentalGetImage::class)
private fun analyze(proxy: androidx.camera.core.ImageProxy, scanner: BarcodeScanner, onCode: (String) -> Unit) {
    val media = proxy.image
    if (media == null) {
        proxy.close()
        return
    }
    scanner.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
        .addOnSuccessListener { codes -> codes.firstNotNullOfOrNull { it.rawValue }?.let(onCode) }
        .addOnCompleteListener { proxy.close() }
}

/** Four white corner brackets, as in the design. */
@Composable
private fun ScanFrame(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val len = size.minDimension * 0.15f
        val stroke = 4.dp.toPx()
        val w = size.width
        val h = size.height
        fun l(a: Offset, b: Offset) = drawLine(Color.White, a, b, stroke, StrokeCap.Square)
        l(Offset(0f, 0f), Offset(len, 0f)); l(Offset(0f, 0f), Offset(0f, len))
        l(Offset(w, 0f), Offset(w - len, 0f)); l(Offset(w, 0f), Offset(w, len))
        l(Offset(0f, h), Offset(len, h)); l(Offset(0f, h), Offset(0f, h - len))
        l(Offset(w, h), Offset(w - len, h)); l(Offset(w, h), Offset(w, h - len))
    }
}

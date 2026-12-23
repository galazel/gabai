package com.example.myapplication.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.myapplication.models.PairDeviceRequest
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.friendlyError
import com.example.myapplication.ui.theme.*
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.ZoomSuggestionOptions
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import com.example.myapplication.ui.tr

/** Furthest ML Kit may zoom in by itself when a code is small or far away. */
private const val MAX_AUTO_ZOOM = 5f
private val FrameSize = 260.dp

/**
 * The glasses' QR may hold just the code or a link/prefix like "gabai:ABC123"; keep the last part.
 * Spaces are dropped and letters upper-cased, so "gabai 7f3k2" typed by hand still works.
 */
private fun normalizeCode(raw: String): String =
    raw.trim().substringAfterLast('/').substringAfterLast(':').substringAfterLast('=')
        .filterNot { it.isWhitespace() }.uppercase()

/** Glasses codes are letters, digits and dashes; anything else is some other QR (a website, Wi-Fi…). */
private val CodePattern = Regex("^[A-Z0-9][A-Z0-9-]{3,63}$")

private fun codeError(code: String): String? = when {
    code.isBlank() -> tr("Enter the code printed on the glasses")
    code.length < 4 -> tr("The code is too short")
    code.length > 64 -> tr("The code is too long")
    !CodePattern.matches(code) -> tr("Use only letters, numbers and dashes")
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
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    // ---- Camera permission (re-checked when coming back from system settings) ----
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var hasCameraPermission by remember { mutableStateOf(granted()) }
    var askedOnce by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        hasCameraPermission = ok
        askedOnce = true
    }
    LaunchedEffect(Unit) {
        if (!hasCameraPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }
    LifecycleResumeEffect(Unit) {
        hasCameraPermission = granted()
        onPauseOrDispose { }
    }

    // ---- Pairing state ----
    var pairing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showManual by remember { mutableStateOf(false) }
    var detectedCode by remember { mutableStateOf<String?>(null) }
    // The camera sees the same QR many times a second; try each code once until the user taps "Scan again".
    var lastTried by remember { mutableStateOf<String?>(null) }

    fun pair(rawCode: String) {
        val code = normalizeCode(rawCode)
        if (pairing || codeError(code) != null) return
        pairing = true
        error = null
        lastTried = code
        detectedCode = code
        scope.launch {
            try {
                RetrofitClient.api.pairDevice(personId, PairDeviceRequest(code))
                showManual = false
                onPaired()
            } catch (e: Exception) {
                error = friendlyError(e)
                detectedCode = null
            } finally {
                pairing = false
            }
        }
    }

    val onDetected by rememberUpdatedState<(String) -> Unit> { raw ->
        val code = normalizeCode(raw)
        if (pairing || showManual || code == lastTried) return@rememberUpdatedState
        if (codeError(code) != null) {
            // Some other QR code; say so once instead of trying to pair it.
            if (lastTried != code) {
                lastTried = code
                error = tr("That QR code isn't a GABAI glasses code. Scan the code on the glasses' arm.")
            }
            return@rememberUpdatedState
        }
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        pair(code)
    }

    // ---- Camera + ML Kit ----
    var camera by remember { mutableStateOf<Camera?>(null) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var frameRect by remember { mutableStateOf<Rect?>(null) }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        // ML Kit can zoom in by itself when it sees a code that is too small to read.
        val autoZoom = ZoomSuggestionOptions.Builder { ratio ->
            val cam = camera ?: return@Builder false
            val max = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f
            cam.cameraControl.setZoomRatio(ratio.coerceAtMost(max))
            true
        }.setMaxSupportedZoomRatio(MAX_AUTO_ZOOM).build()
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE, Barcode.FORMAT_DATA_MATRIX, Barcode.FORMAT_CODE_128)
                .setZoomSuggestionOptions(autoZoom)
                .build()
        )
    }
    DisposableEffect(Unit) {
        onDispose {
            camera?.cameraControl?.enableTorch(false)
            scanner.close()
            analysisExecutor.shutdown()
        }
    }

    // Read a code from a photo, e.g. a picture of the glasses' box.
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        error = null
        try {
            scanner.process(InputImage.fromFilePath(context, uri))
                .addOnSuccessListener { codes ->
                    val raw = codes.firstNotNullOfOrNull { it.rawValue }
                    if (raw == null) error = tr("No code found in that photo. Try a clearer, closer picture.")
                    else {
                        lastTried = null
                        onDetected(raw)
                    }
                }
                .addOnFailureListener { error = tr("Couldn't read that photo.") }
        } catch (e: Exception) {
            error = tr("Couldn't open that photo.")
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (hasCameraPermission) {
            AndroidView(
                factory = { ctx ->
                    val view = PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
                    previewView = view
                    val providerFuture = ProcessCameraProvider.getInstance(ctx)
                    providerFuture.addListener({
                        val provider = providerFuture.get()
                        val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                        // 720p gives ML Kit enough detail for small codes without slowing it down.
                        val analysis = ImageAnalysis.Builder()
                            .setResolutionSelector(
                                ResolutionSelector.Builder()
                                    .setResolutionStrategy(
                                        ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                                    )
                                    .build()
                            )
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also { it.setAnalyzer(analysisExecutor) { proxy -> analyze(proxy, scanner) { code -> view.post { onDetected(code) } } } }
                        try {
                            provider.unbindAll()
                            camera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                        } catch (exc: Exception) {
                            error = tr("Couldn't start the camera. You can enter the code instead.")
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    view
                },
                modifier = Modifier.fillMaxSize()
            )

            // Tap to focus, pinch to zoom.
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(camera) {
                        detectTapGestures { pos ->
                            val cam = camera ?: return@detectTapGestures
                            val point = previewView?.meteringPointFactory?.createPoint(pos.x, pos.y) ?: return@detectTapGestures
                            cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                            focusPoint = pos
                        }
                    }
                    .pointerInput(camera) {
                        detectTransformGestures { _, _, zoom, _ ->
                            val cam = camera ?: return@detectTransformGestures
                            val state = cam.cameraInfo.zoomState.value ?: return@detectTransformGestures
                            cam.cameraControl.setZoomRatio(
                                (state.zoomRatio * zoom).coerceIn(state.minZoomRatio, state.maxZoomRatio)
                            )
                        }
                    }
            )
            frameRect?.let { ScanScrim(it) }
            focusPoint?.let { FocusRing(it, onDone = { focusPoint = null }) }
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
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back"), tint = Color.White)
                }
                if (camera?.cameraInfo?.hasFlashUnit() == true) {
                    IconButton(
                        onClick = {
                            torchOn = !torchOn
                            camera?.cameraControl?.enableTorch(torchOn)
                        },
                        modifier = Modifier.align(Alignment.CenterEnd)
                    ) {
                        Icon(
                            if (torchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                            contentDescription = if (torchOn) tr("Turn flashlight off") else tr("Turn flashlight on"),
                            tint = Color.White
                        )
                    }
                }
            }

            Text(
                tr("Scan the Eyeglass Code"),
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                tr("Fit the QR code on the glasses inside the frame. It pairs automatically."),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.8f),
                textAlign = TextAlign.Center
            )

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (hasCameraPermission) {
                    ScanFrame(
                        locked = detectedCode != null,
                        modifier = Modifier
                            .size(FrameSize)
                            .onGloballyPositioned { frameRect = it.boundsInRoot() }
                    )
                    if (detectedCode != null) {
                        StatusChip(
                            text = if (pairing) tr("Pairing {0}…", detectedCode) else detectedCode!!,
                            loading = pairing,
                            modifier = Modifier.offset(y = FrameSize / 2 + 32.dp)
                        )
                    } else {
                        Text(
                            tr("Tap to focus · Pinch to zoom"),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.offset(y = FrameSize / 2 + 28.dp)
                        )
                    }
                } else {
                    PermissionPrompt(
                        permanentlyDenied = askedOnce,
                        onAllow = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        onOpenSettings = {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            )
                        }
                    )
                }
            }

            if (error != null && !showManual) {
                ErrorBanner(
                    message = error!!,
                    onScanAgain = {
                        error = null
                        lastTried = null
                    }
                )
                Spacer(Modifier.height(Dimens.ItemGap))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.ItemGap)) {
                SecondaryButton(
                    tr("From photo"),
                    onClick = { photoPicker.launch("image/*") },
                    icon = Icons.Default.Image,
                    enabled = !pairing,
                    modifier = Modifier.weight(1f)
                )
                PrimaryButton(
                    tr("Type code"),
                    onClick = { error = null; showManual = true },
                    icon = Icons.Default.Keyboard,
                    enabled = !pairing,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(Dimens.SectionGap))
        }
    }

    if (showManual) {
        var code by remember { mutableStateOf("") }
        var submitted by remember { mutableStateOf(false) }
        val normalized = normalizeCode(code)
        AppDialog(
            title = tr("Enter the glasses code"),
            description = tr("It's printed under the QR code on the glasses, e.g. GABAI-7F3K2."),
            icon = Icons.Default.QrCodeScanner,
            confirmText = tr("Pair"),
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
                label = tr("Device code"),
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
private fun analyze(proxy: ImageProxy, scanner: BarcodeScanner, onCode: (String) -> Unit) {
    val media = proxy.image
    if (media == null) {
        proxy.close()
        return
    }
    scanner.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
        .addOnSuccessListener { codes -> codes.firstNotNullOfOrNull { it.rawValue }?.let(onCode) }
        .addOnCompleteListener { proxy.close() }
}

/**
 * Dims everything outside a rounded window, draws the corner brackets and a sweeping line.
 * The brackets turn brand blue once a code is locked.
 */
@Composable
private fun ScanFrame(locked: Boolean, modifier: Modifier = Modifier) {
    val color by animateColorAsState(if (locked) Brand else Color.White, label = "frame")
    val sweep = rememberInfiniteTransition(label = "sweep")
    val linePos by sweep.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "line"
    )
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val len = size.minDimension * 0.18f
        val stroke = 5.dp.toPx()

        fun l(a: Offset, b: Offset) = drawLine(color, a, b, stroke, StrokeCap.Round)
        l(Offset(0f, 0f), Offset(len, 0f)); l(Offset(0f, 0f), Offset(0f, len))
        l(Offset(w, 0f), Offset(w - len, 0f)); l(Offset(w, 0f), Offset(w, len))
        l(Offset(0f, h), Offset(len, h)); l(Offset(0f, h), Offset(0f, h - len))
        l(Offset(w, h), Offset(w - len, h)); l(Offset(w, h), Offset(w, h - len))

        if (!locked) {
            val y = h * linePos
            drawRect(
                brush = Brush.horizontalGradient(listOf(Color.Transparent, BrandSoft, Color.Transparent)),
                topLeft = Offset(w * 0.06f, y - 1.5.dp.toPx()),
                size = GeoSize(w * 0.88f, 3.dp.toPx())
            )
        }
    }
}

/** Darkens the camera picture everywhere except the scan window, behind the text and buttons. */
@Composable
private fun ScanScrim(window: Rect) {
    Canvas(Modifier.fillMaxSize()) {
        val outer = Path().apply { addRect(Rect(Offset.Zero, size)) }
        val hole = Path().apply { addRoundRect(RoundRect(window, CornerRadius(16.dp.toPx()))) }
        drawPath(
            Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, outer, hole),
            Color.Black.copy(alpha = 0.5f)
        )
    }
}

/** Short-lived ring where the user tapped to focus. */
@Composable
private fun FocusRing(at: Offset, onDone: () -> Unit) {
    val anim = remember(at) { Animatable(1.4f) }
    LaunchedEffect(at) {
        anim.animateTo(1f, tween(250))
        kotlinx.coroutines.delay(600)
        onDone()
    }
    Canvas(Modifier.fillMaxSize()) {
        drawCircle(Color.White, radius = 32.dp.toPx() * anim.value, center = at, style = Stroke(2.dp.toPx()))
    }
}

@Composable
private fun StatusChip(text: String, loading: Boolean, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(CircleShape)
            .background(Brand)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = Color.White)
    }
}

@Composable
private fun ErrorBanner(message: String, onScanAgain: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(Danger, MaterialTheme.shapes.small)
            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Color.White, modifier = Modifier.weight(1f))
        TextButton(onClick = onScanAgain) {
            Text(tr("Scan again"), style = MaterialTheme.typography.labelLarge, color = Color.White)
        }
    }
}

@Composable
private fun PermissionPrompt(permanentlyDenied: Boolean, onAllow: () -> Unit, onOpenSettings: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        PromptIcon(Icons.Default.CameraAlt)
        Spacer(Modifier.height(12.dp))
        Text(
            if (permanentlyDenied) tr("Camera access is off for GABAI. Turn it on in Settings, or add the code from a photo or by typing it.")
            else tr("Camera access is needed to scan the eyeglass code. You can also add it from a photo or type it."),
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White,
            textAlign = TextAlign.Center
        )
        TextButton(onClick = if (permanentlyDenied) onOpenSettings else onAllow) {
            Text(
                if (permanentlyDenied) tr("Open settings") else tr("Allow camera"),
                style = MaterialTheme.typography.titleSmall,
                color = BrandSoft
            )
        }
    }
}

@Composable
private fun PromptIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
}

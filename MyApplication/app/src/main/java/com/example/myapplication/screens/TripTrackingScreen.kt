package com.example.myapplication.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.myapplication.BuildConfig
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.models.TripDto
import com.example.myapplication.models.TripUpdate
import com.example.myapplication.ui.*
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.RoundCap
import com.google.maps.android.compose.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Live trip view in the style of a delivery tracker: the map fills the screen and shows where
 * the glasses are, the path walked so far and the destination; a sheet at the bottom counts
 * down the time left and shows how far along the trip is.
 */
@Composable
fun TripTrackingScreen(
    tripId: Int,
    onBack: () -> Unit,
    onMessage: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val loader = rememberLoader(tripId) { RetrofitClient.api.getTrip(tripId) }
    var updating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmCancel by remember { mutableStateOf(false) }

    // The glasses report position and progress; poll while the trip is still running.
    LaunchedEffect(loader) {
        while (true) {
            delay(5_000)
            val status = loader.data?.status
            if (status == "completed" || status == "cancelled") break
            loader.load(silent = true)
        }
    }

    var pickingDestination by remember { mutableStateOf(false) }

    fun update(body: TripUpdate) {
        updating = true
        error = null
        scope.launch {
            try {
                loader.set(RetrofitClient.api.updateTrip(tripId, body))
            } catch (e: Exception) {
                error = friendlyError(e)
            } finally {
                updating = false
                confirmCancel = false
            }
        }
    }

    fun setStatus(status: String) = update(TripUpdate(status = status))

    val trip = loader.data
    if (trip == null) {
        AppScaffold(title = "Trip", onBack = onBack) { padding ->
            LoadContent(loader, Modifier.padding(padding)) { }
        }
    } else {
        TripLiveView(
            trip = trip,
            updating = updating,
            error = error,
            onBack = onBack,
            onStart = { setStatus("in_progress") },
            onComplete = { setStatus("completed") },
            onCancel = { confirmCancel = true },
            onMessage = onMessage,
            onChangeDestination = { pickingDestination = true },
        )
    }

    if (pickingDestination && trip != null) {
        LocationPickerDialog(
            initialQuery = trip.location,
            initial = trip.destination,
            onDismiss = { pickingDestination = false },
            onPicked = {
                pickingDestination = false
                update(TripUpdate(destinationLatitude = it.point.latitude, destinationLongitude = it.point.longitude))
            }
        )
    }

    if (confirmCancel) {
        AppDialog(
            title = "Cancel this trip?",
            description = "Tracking stops and the trip is marked as cancelled.",
            icon = Icons.Default.Cancel,
            confirmText = "Cancel trip",
            dismissText = "Keep",
            destructive = true,
            confirmLoading = updating,
            onDismiss = { if (!updating) confirmCancel = false },
            onConfirm = { setStatus("cancelled") }
        )
    }
}

/** Current time, ticking every second while [running] (for the countdown). */
@Composable
private fun rememberNow(running: Boolean): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running) {
        while (running) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    return now
}

/** When the person should arrive: the glasses' latest ETA, or else the usual time for this place. */
private fun TripDto.expectedArrivalMillis(): Long? {
    if (status != "in_progress") return null
    etaMinutes?.let { eta ->
        val reportedAt = parseServerTime(updatedAt)?.time ?: return null
        return reportedAt + eta * 60_000L
    }
    val started = parseServerTime(startedAt)?.time ?: return null
    return typicalMinutes?.let { started + it * 60_000L }
}

private fun clock(millis: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(millis)

/** "18:42" (min:sec) under an hour, else "1 h 05". */
private fun countdown(millis: Long): String {
    val total = (millis / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d h %02d".format(h, m) else "%02d:%02d".format(m, s)
}

@Composable
private fun TripLiveView(
    trip: TripDto,
    updating: Boolean,
    error: String?,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onComplete: () -> Unit,
    onCancel: () -> Unit,
    onMessage: () -> Unit,
    onChangeDestination: () -> Unit,
) {
    val density = LocalDensity.current
    var sheetHeight by remember { mutableIntStateOf(0) }
    val sheetHeightDp = with(density) { sheetHeight.toDp() }

    Box(Modifier.fillMaxSize().background(Canvas)) {
        TripMap(trip, bottomPadding = sheetHeightDp, modifier = Modifier.fillMaxSize())

        // Back button + trip name over the map.
        Row(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MapIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack)
            Spacer(Modifier.width(10.dp))
            Column(
                Modifier
                    .weight(1f)
                    .shadow(2.dp, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .background(Surface)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(trip.title, style = MaterialTheme.typography.titleSmall, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${trip.personName} → ${trip.location}",
                    style = MaterialTheme.typography.labelSmall, color = InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }

        TripSheet(
            trip = trip,
            updating = updating,
            error = error,
            onStart = onStart,
            onComplete = onComplete,
            onCancel = onCancel,
            onMessage = onMessage,
            onChangeDestination = onChangeDestination,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { sheetHeight = it.height }
        )
    }
}

@Composable
private fun TripMap(trip: TripDto, bottomPadding: Dp, modifier: Modifier) {
    val context = LocalContext.current
    val glasses = trip.device?.position?.toLatLng()
    val destination = trip.destination?.toLatLng()
    val path = remember(trip.path) { trip.path.orEmpty().map { LatLng(it.latitude, it.longitude) } }
    val arrived = trip.status == "completed"
    val start = trip.start?.toLatLng() ?: path.firstOrNull()
    val focus = (if (arrived) path.lastOrNull() else null) ?: glasses ?: path.lastOrNull() ?: destination

    if (!BuildConfig.HAS_MAPS_KEY || focus == null) {
        Box(modifier.padding(bottom = bottomPadding), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                IconBadge(Icons.Default.LocationOff, tone = Tone.Neutral, size = 56.dp)
                Spacer(Modifier.height(12.dp))
                Text(
                    when {
                        !BuildConfig.HAS_MAPS_KEY -> "Map unavailable: add GOOGLE_MAP to app/.env"
                        trip.device == null -> "Pair glasses to see ${trip.personName} on the map"
                        else -> "Waiting for the glasses' location"
                    },
                    style = MaterialTheme.typography.bodyMedium, color = InkMuted
                )
            }
        }
        return
    }

    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(focus, STREET_ZOOM) }
    var following by remember { mutableStateOf(true) }
    var showMe by remember { mutableStateOf(hasLocationPermission(context)) }
    LaunchedEffect(camera.isMoving) {
        if (camera.isMoving && camera.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE) following = false
    }
    // Keep the glasses and the destination (and, once arrived, the whole path) in view.
    LaunchedEffect(focus, destination, start, following, bottomPadding, arrived, path.size) {
        if (!following || bottomPadding == 0.dp) return@LaunchedEffect
        val points = buildList {
            add(focus)
            if (destination != null) add(destination)
            if (start != null) add(start)
            if (arrived) addAll(path)
        }.distinct()
        val update = if (points.size > 1) {
            val bounds = LatLngBounds.builder().apply { points.forEach { include(it) } }.build()
            CameraUpdateFactory.newLatLngBounds(bounds, 140)
        } else {
            CameraUpdateFactory.newLatLngZoom(focus, maxOf(camera.position.zoom, 15f))
        }
        try {
            camera.animate(update, 700)
        } catch (_: Exception) {
            camera.move(update) // e.g. the map isn't laid out yet
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        showMe = result.values.any { it }
    }

    Box(modifier) {
        GoogleMap(
            modifier = Modifier.matchParentSize(),
            cameraPositionState = camera,
            properties = MapProperties(isMyLocationEnabled = showMe),
            uiSettings = MapUiSettings(
                mapToolbarEnabled = false, myLocationButtonEnabled = false,
                zoomControlsEnabled = false, tiltGesturesEnabled = false
            ),
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 72.dp,
                bottom = bottomPadding,
                start = 12.dp, end = 12.dp
            ),
        ) {
            // Path walked so far.
            if (path.size >= 2) {
                Polyline(
                    points = path, color = Brand, width = 14f,
                    startCap = RoundCap(), endCap = RoundCap(), jointType = JointType.ROUND
                )
            }
            // Still to go: a dashed line from the glasses to the destination.
            if (!arrived && glasses != null && destination != null) {
                Polyline(
                    points = listOf(glasses, destination), color = InkSubtle, width = 10f,
                    pattern = listOf(Dash(30f), Gap(20f))
                )
            }
            // Where the trip started. Tap a marker for its details.
            if (start != null) {
                val startedAt = parseServerTime(trip.startedAt)?.let { clock(it.time) }
                MarkerComposable(
                    startedAt ?: "",
                    state = remember(start) { MarkerState(start) },
                    title = "Starting point",
                    snippet = startedAt?.let { "${trip.personName} left at $it" } ?: trip.personName,
                    zIndex = 1f,
                ) { StartPin(startedAt) }
            }
            // Where the trip is going.
            if (destination != null) {
                val arrivedAt = parseServerTime(trip.arrivedAt)?.let { clock(it.time) }
                MarkerComposable(
                    trip.location, arrivedAt ?: "",
                    state = remember(destination) { MarkerState(destination) },
                    title = trip.location,
                    snippet = arrivedAt?.let { "Arrived at $it" } ?: "Destination",
                    zIndex = 2f,
                ) { DestinationPin(trip.location, arrived) }
            }
            if (glasses != null && !arrived) {
                GlassesMarker(glasses, trip.personName, freshness(trip.device?.locationUpdatedAt, "Updated"), critical = false)
            }
        }

        // Map buttons, just above the sheet.
        Column(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = bottomPadding + 12.dp, end = 16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!following) {
                Surface(onClick = { following = true }, shape = CircleShape, color = Surface, shadowElevation = 3.dp) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.GpsFixed, contentDescription = null, tint = Brand, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Recenter", style = MaterialTheme.typography.labelLarge, color = Navy)
                    }
                }
            }
            MapIconButton(Icons.Default.MyLocation, "Show my location") {
                if (hasLocationPermission(context)) {
                    showMe = true
                    currentLocation(context) { me ->
                        if (me != null) {
                            following = false
                            val bounds = LatLngBounds.builder().include(me).include(focus).build()
                            camera.move(CameraUpdateFactory.newLatLngBounds(bounds, 160))
                        }
                    }
                } else {
                    permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            }
        }
    }
}

@Composable
private fun TripSheet(
    trip: TripDto,
    updating: Boolean,
    error: String?,
    onStart: () -> Unit,
    onComplete: () -> Unit,
    onCancel: () -> Unit,
    onMessage: () -> Unit,
    onChangeDestination: () -> Unit,
    modifier: Modifier,
) {
    val firstName = trip.personName.substringBefore(' ')
    val running = trip.status == "in_progress"
    val now = rememberNow(running)
    val arrival = trip.expectedArrivalMillis()
    val started = parseServerTime(trip.startedAt)?.time

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = Surface,
        shadowElevation = 12.dp,
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(horizontal = Dimens.ScreenPadding)
                .padding(top = 10.dp, bottom = 16.dp)
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(Line)
            )
            Spacer(Modifier.height(14.dp))

            // Headline + big time + progress ring.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when (trip.status) {
                            "in_progress" -> "$firstName is on the way"
                            "completed" -> "$firstName has arrived"
                            "cancelled" -> "Trip cancelled"
                            else -> "Waiting for $firstName to start"
                        },
                        style = MaterialTheme.typography.titleMedium, color = InkMuted
                    )
                    Spacer(Modifier.height(2.dp))
                    when {
                        running && arrival != null -> {
                            val left = arrival - now
                            Text(
                                if (left > 0) countdown(left) else "Arriving",
                                style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold),
                                color = Ink
                            )
                            Text(
                                if (left > 0) "Estimated time left · arrives around ${clock(arrival)}"
                                else "Should be there any moment",
                                style = MaterialTheme.typography.bodySmall, color = InkMuted
                            )
                        }
                        trip.status == "completed" -> {
                            Text(
                                trip.durationSeconds?.let { formatDuration(it) } ?: "Arrived",
                                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                                color = Ink
                            )
                            Text(
                                listOfNotNull(
                                    trip.durationSeconds?.let { "Travel time" },
                                    parseServerTime(trip.arrivedAt ?: trip.updatedAt)?.let { "arrived ${clock(it.time)}" }
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = InkMuted
                            )
                        }
                        running -> {
                            Text("Calculating…", style = MaterialTheme.typography.headlineMedium, color = Ink)
                            Text("Waiting for an arrival estimate from the glasses", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                        }
                        trip.status == "scheduled" -> {
                            Text(
                                trip.typicalMinutes?.let { "~$it min" } ?: "Not started",
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = Ink
                            )
                            Text(
                                if (trip.typicalMinutes != null) "Usual travel time to ${trip.location}"
                                else "Tracking starts when the trip begins",
                                style = MaterialTheme.typography.bodySmall, color = InkMuted
                            )
                        }
                    }
                }
                if (trip.status != "cancelled") {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { trip.progress / 100f },
                            modifier = Modifier.size(76.dp),
                            color = Brand,
                            trackColor = BrandSoft,
                            strokeWidth = 8.dp,
                        )
                        Text("${trip.progress}%", style = MaterialTheme.typography.titleSmall, color = Ink)
                    }
                }
            }

            if (trip.status != "cancelled") {
                Spacer(Modifier.height(18.dp))
                TripStepper(trip, onChangeDestination.takeIf { trip.status == "scheduled" || running })
            }

            // Timing facts.
            val facts = buildList {
                if (running && started != null) {
                    add(Icons.Default.Schedule to "On the way ${formatDuration(((now - started) / 1000).toInt().coerceAtLeast(0))}")
                }
                val usual = trip.typicalMinutes
                if (usual != null && trip.status != "scheduled") {
                    val diff = trip.durationSeconds?.let { (it + 30) / 60 - usual }
                    add(
                        Icons.Default.History to when {
                            diff == null -> "Usually $usual min"
                            diff < 0 -> "${-diff} min faster than usual"
                            diff > 0 -> "$diff min slower than usual"
                            else -> "Right on the usual time"
                        }
                    )
                }
            }
            if (facts.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    facts.forEach { (icon, text) -> FactChip(icon, text) }
                }
            }
            if (!trip.description.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(trip.description, style = MaterialTheme.typography.bodyMedium, color = InkMuted)
            }
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error, style = MaterialTheme.typography.bodySmall, color = Danger)
            }

            Spacer(Modifier.height(16.dp))
            // Message, plus round icon buttons to cancel and to start / mark arrived
            // (long-press an icon for its name).
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.ItemGap)) {
                PrimaryButton(
                    "Message $firstName", onClick = onMessage, icon = Icons.AutoMirrored.Filled.Message,
                    modifier = Modifier.weight(1f)
                )
                if (trip.status == "scheduled" || running) {
                    TripActionIcon(Icons.Default.Close, "Cancel trip", Danger, DangerContainer, !updating, onCancel)
                    if (trip.status == "scheduled") {
                        TripActionIcon(Icons.Default.PlayArrow, "Start trip", Brand, BrandSoft, !updating, onStart)
                    } else {
                        TripActionIcon(Icons.Default.Check, "Mark as arrived", Brand, BrandSoft, !updating, onComplete)
                    }
                }
            }
        }
    }
}

/** Round icon-only action with its name as a long-press tooltip and for screen readers. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripActionIcon(
    icon: ImageVector,
    label: String,
    tint: Color,
    container: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        FilledIconButton(
            onClick = onClick,
            enabled = enabled,
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = container, contentColor = tint),
            modifier = Modifier.size(Dimens.ButtonHeight)
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(26.dp))
        }
    }
}

/** Started → On the way → Arrived, with when each step happened. */
@Composable
private fun TripStepper(trip: TripDto, onChangeDestination: (() -> Unit)?) {
    val step = when (trip.status) {
        "in_progress" -> 1
        "completed" -> 2
        else -> -1
    }
    val steps = listOf(
        "Started" to parseServerTime(trip.startedAt)?.let { clock(it.time) },
        "On the way" to (if (step >= 1) "${trip.progress}%" else null),
        "Arrived" to parseServerTime(trip.arrivedAt)?.let { clock(it.time) },
    )
    Row(verticalAlignment = Alignment.Top) {
        steps.forEachIndexed { i, (label, detail) ->
            val done = i <= step
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(3.dp).background(if (i == 0) Color.Transparent else if (done) Brand else Line))
                    Box(
                        Modifier
                            .size(if (i == step) 16.dp else 12.dp)
                            .clip(CircleShape)
                            .background(if (done) Brand else Surface)
                            .border(2.dp, if (done) Brand else Line, CircleShape)
                    )
                    Box(Modifier.weight(1f).height(3.dp).background(if (i == steps.lastIndex) Color.Transparent else if (i < step) Brand else Line))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    label, style = MaterialTheme.typography.labelMedium,
                    color = if (done) Ink else InkSubtle,
                    fontWeight = if (i == step) FontWeight.SemiBold else FontWeight.Normal
                )
                Text(detail ?: " ", style = MaterialTheme.typography.labelSmall, color = InkMuted)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Flag, contentDescription = null, tint = Danger, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            trip.location, style = MaterialTheme.typography.bodyMedium, color = Ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
        )
        if (onChangeDestination != null) {
            TextButton(onClick = onChangeDestination, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(if (trip.destination == null) "Pin on map" else "Change pin")
            }
        }
    }
}

/** Label + dot marking where the trip started. */
@Composable
private fun StartPin(time: String?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (time != null) "Start · $time" else "Start",
            style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(CircleShape)
                .background(Navy)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        )
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(Color.White)
                .border(4.dp, Navy, CircleShape)
        )
    }
}

/** Red flag pin with the place name above it, marking the destination. */
@Composable
private fun DestinationPin(name: String, arrived: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (name.length > 22) name.take(21) + "…" else name,
            style = MaterialTheme.typography.labelSmall, color = Ink, fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White)
                .border(1.dp, Line, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        )
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Danger)
                .border(3.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (arrived) Icons.Default.CheckCircle else Icons.Default.Flag,
                contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)
            )
        }
        // The pin's point.
        Box(
            Modifier
                .offset(y = (-5).dp)
                .size(10.dp)
                .rotate(45f)
                .background(Danger)
        )
    }
}

@Composable
private fun FactChip(icon: ImageVector, text: String) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(BrandSoft)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Brand, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = Navy)
    }
}

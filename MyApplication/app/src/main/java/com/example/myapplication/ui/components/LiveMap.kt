package com.example.myapplication.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.myapplication.BuildConfig
import com.example.myapplication.models.GeoPoint
import com.example.myapplication.ui.formatAgo
import com.example.myapplication.ui.openDirections
import com.example.myapplication.ui.theme.*
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.*
import com.example.myapplication.ui.tr

internal const val STREET_ZOOM = 16f

internal fun GeoPoint.toLatLng() = LatLng(latitude, longitude)

/**
 * Where the glasses are, on a Google map.
 *
 * Shows a small preview inside a screen (it doesn't take scroll gestures, so the page still
 * scrolls); tapping it opens a full-screen map that follows the glasses as new positions arrive,
 * can show the phone's own location next to them, and can start directions.
 *
 * Falls back to a placeholder when there's no fix yet or no Maps API key in app/.env.
 *
 * @param target last known position of the glasses, or null if none was ever reported
 * @param title  marker title, usually the person's name
 * @param updatedAt server time of [target], shown as "[timeVerb] 2 min ago"
 * @param critical draws the pin in red (emergency alerts)
 */
@Composable
fun LiveMap(
    target: GeoPoint?,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    updatedAt: String? = null,
    critical: Boolean = false,
    height: Dp = 200.dp,
    emptyLabel: String = tr("No location from the glasses yet"),
    timeVerb: String = tr("Updated"),
) {
    val shape = MaterialTheme.shapes.small
    when {
        !BuildConfig.HAS_MAPS_KEY ->
            MediaPlaceholder(tr("Map unavailable: add GOOGLE_MAP to app/.env"), modifier.fillMaxWidth().height(height), Icons.Default.Map)
        target == null ->
            MediaPlaceholder(emptyLabel, modifier.fillMaxWidth().height(height), Icons.Default.LocationOff)
        else -> {
            var expanded by rememberSaveable { mutableStateOf(false) }
            val point = target.toLatLng()
            val camera = rememberCameraPositionState {
                position = CameraPosition.fromLatLngZoom(point, STREET_ZOOM)
            }
            // The preview always follows the glasses.
            LaunchedEffect(point) {
                camera.animate(CameraUpdateFactory.newLatLngZoom(point, STREET_ZOOM), 600)
            }
            Box(modifier.fillMaxWidth().height(height).clip(shape)) {
                GoogleMap(
                    modifier = Modifier.matchParentSize(),
                    cameraPositionState = camera,
                    uiSettings = PreviewUiSettings,
                ) {
                    GlassesMarker(point, title, subtitle, critical)
                }
                // Transparent layer on top: a tap opens the full map, a drag scrolls the page.
                Box(
                    Modifier
                        .matchParentSize()
                        .tapWithoutDrag { expanded = true }
                        .semantics {
                            role = Role.Button
                            onClick(label = tr("Open full map")) { expanded = true; true }
                        }
                )
                MapChip(
                    text = freshness(updatedAt, timeVerb),
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                )
                MapIconButton(
                    Icons.Default.Fullscreen, tr("Open full map"),
                    Modifier.align(Alignment.BottomEnd).padding(8.dp)
                ) { expanded = true }
            }
            if (expanded) {
                FullScreenMap(target, title, subtitle, freshness(updatedAt, timeVerb), critical) { expanded = false }
            }
        }
    }
}

private val PreviewUiSettings = MapUiSettings(
    compassEnabled = false,
    indoorLevelPickerEnabled = false,
    mapToolbarEnabled = false,
    myLocationButtonEnabled = false,
    rotationGesturesEnabled = false,
    scrollGesturesEnabled = false,
    scrollGesturesEnabledDuringRotateOrZoom = false,
    tiltGesturesEnabled = false,
    zoomControlsEnabled = false,
    zoomGesturesEnabled = false,
)

private val FullUiSettings = MapUiSettings(
    mapToolbarEnabled = false,
    myLocationButtonEnabled = false, // we draw our own buttons
    zoomControlsEnabled = false,
    tiltGesturesEnabled = false,
)

@Composable
internal fun GlassesMarker(point: LatLng, title: String, subtitle: String?, critical: Boolean) {
    val state = remember { MarkerState(point) }
    LaunchedEffect(point) { state.position = point }
    Marker(
        state = state,
        title = title,
        snippet = subtitle,
        icon = BitmapDescriptorFactory.defaultMarker(
            if (critical) BitmapDescriptorFactory.HUE_RED else BitmapDescriptorFactory.HUE_AZURE
        ),
    )
}

/** A still map of a home with its pin. Tapping it, or "Move the pin", opens the picker. */
@Composable
fun HomeMap(home: GeoPoint, onMovePin: () -> Unit, modifier: Modifier = Modifier) {
    if (!BuildConfig.HAS_MAPS_KEY) return
    val point = home.toLatLng()
    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(point, 17f) }
    LaunchedEffect(point) { camera.move(CameraUpdateFactory.newLatLngZoom(point, 17f)) }
    Box(modifier.fillMaxWidth().height(160.dp).clip(MaterialTheme.shapes.small)) {
        GoogleMap(modifier = Modifier.matchParentSize(), cameraPositionState = camera, uiSettings = PreviewUiSettings) {
            GlassesMarker(point, tr("Home"), null, critical = true)
        }
        // Transparent layer on top, so a drag scrolls the form and not the map.
        Box(Modifier.matchParentSize().tapWithoutDrag(onMovePin))
        Surface(
            onClick = onMovePin,
            shape = CircleShape,
            color = Surface,
            shadowElevation = 3.dp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
        ) {
            Text(
                tr("Move the pin"),
                style = MaterialTheme.typography.labelLarge, color = Brand,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    }
}

@Composable
private fun FullScreenMap(
    target: GeoPoint,
    title: String,
    subtitle: String?,
    freshnessText: String,
    critical: Boolean,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val point = target.toLatLng()
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(point, STREET_ZOOM)
    }
    // Follow the glasses until the user pans the map themselves.
    var following by remember { mutableStateOf(true) }
    var showMe by remember { mutableStateOf(hasLocationPermission(context)) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(camera.isMoving) {
        if (camera.isMoving && camera.cameraMoveStartedReason == CameraMoveStartedReason.GESTURE) following = false
    }
    LaunchedEffect(point, following) {
        if (following) camera.animate(CameraUpdateFactory.newLatLngZoom(point, maxOf(camera.position.zoom, 14f)), 600)
    }

    // Zoom out so both the phone and the glasses are on screen.
    fun fitBoth() {
        currentLocation(context) { me ->
            if (me == null) {
                message = tr("Couldn't get your location. Is location turned on?")
                return@currentLocation
            }
            following = false
            val bounds = LatLngBounds.builder().include(point).include(me).build()
            camera.move(CameraUpdateFactory.newLatLngBounds(bounds, 120))
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        showMe = result.values.any { it }
        if (showMe) fitBoth() else message = tr("Allow location access to see yourself on the map.")
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(Modifier.fillMaxSize().background(Canvas)) {
            GoogleMap(
                modifier = Modifier.matchParentSize(),
                cameraPositionState = camera,
                properties = MapProperties(isMyLocationEnabled = showMe),
                uiSettings = FullUiSettings,
                // Keep the pin and "fit both" clear of the top bar and the buttons.
                contentPadding = mapPadding(),
            ) {
                GlassesMarker(point, title, subtitle, critical)
            }

            // Top bar: back + who/when.
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MapIconButton(Icons.AutoMirrored.Filled.ArrowBack, tr("Close map"), onClick = onClose)
                Spacer(Modifier.width(10.dp))
                Column(
                    Modifier
                        .weight(1f)
                        .shadow(2.dp, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .background(Surface)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(subtitle, freshnessText).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall, color = InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Bottom-right controls.
            Column(
                Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(16.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!following) {
                    Surface(
                        onClick = { following = true },
                        shape = CircleShape,
                        color = Surface,
                        shadowElevation = 3.dp,
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.GpsFixed, contentDescription = null, tint = Brand, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Follow {0}", title.substringBefore(' ')), style = MaterialTheme.typography.labelLarge, color = Navy)
                        }
                    }
                }
                MapIconButton(Icons.Default.MyLocation, tr("Show my location")) {
                    if (hasLocationPermission(context)) {
                        showMe = true
                        fitBoth()
                    } else {
                        permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                }
                ExtendedFloatingActionButton(
                    onClick = { openDirections(context, target.latitude, target.longitude, title) },
                    containerColor = if (critical) Danger else Brand,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Default.Directions, contentDescription = null) },
                    text = { Text(tr("Directions")) }
                )
            }

            message?.let {
                Snackbar(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .windowInsetsPadding(WindowInsets.systemBars)
                        .padding(16.dp)
                        .padding(end = 150.dp),
                    action = { TextButton(onClick = { message = null }) { Text(tr("OK")) } }
                ) { Text(it) }
            }
        }
    }
}

@Composable
private fun mapPadding(): PaddingValues {
    val bars = WindowInsets.systemBars.asPaddingValues()
    return PaddingValues(
        start = 16.dp,
        end = 72.dp, // the round buttons on the right
        top = bars.calculateTopPadding() + 84.dp,
        bottom = bars.calculateBottomPadding() + 96.dp,
    )
}

@Composable
internal fun MapChip(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .shadow(1.dp, CircleShape)
            .clip(CircleShape)
            .background(Surface)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(Brand))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = Ink)
    }
}

@Composable
internal fun MapIconButton(icon: ImageVector, description: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Surface,
        shadowElevation = 3.dp,
        modifier = modifier.size(44.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, tint = Navy, modifier = Modifier.size(22.dp))
        }
    }
}

/**
 * Calls [onTap] for a tap only: unlike clickable, a finger that moves past the touch slop
 * (a scroll that started on the map) is not a tap. Never consumes, so the page still scrolls.
 */
private fun Modifier.tapWithoutDrag(onTap: () -> Unit): Modifier = pointerInput(onTap) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var moved = false
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
            if (!change.pressed) {
                if (!moved) onTap()
                break
            }
        }
    }
}

internal fun freshness(updatedAt: String?, verb: String): String =
    if (updatedAt == null) tr("Last known location") else "$verb ${formatAgo(updatedAt)}"

internal fun hasLocationPermission(context: Context): Boolean =
    listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

/** One fresh fix of the phone's location (falls back to the last known one). [precise] turns the GPS on for it. */
@SuppressLint("MissingPermission") // callers check hasLocationPermission first
internal fun currentLocation(context: Context, precise: Boolean = false, onResult: (LatLng?) -> Unit) {
    if (!hasLocationPermission(context)) return onResult(null)
    val client = LocationServices.getFusedLocationProviderClient(context)
    client.getCurrentLocation(if (precise) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
        .addOnSuccessListener { fresh ->
            if (fresh != null) onResult(LatLng(fresh.latitude, fresh.longitude))
            else client.lastLocation
                .addOnSuccessListener { last -> onResult(last?.let { LatLng(it.latitude, it.longitude) }) }
                .addOnFailureListener { onResult(null) }
        }
        .addOnFailureListener { onResult(null) }
}

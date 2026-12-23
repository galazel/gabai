package com.example.myapplication.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.myapplication.models.GeoPoint
import com.example.myapplication.ui.geocode
import com.example.myapplication.ui.reverseGeocode
import com.example.myapplication.ui.theme.*
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.*
import kotlinx.coroutines.launch
import com.example.myapplication.ui.tr

/**
 * A point chosen on the map, with the place's name or address when known. [isPlace] means that the
 * name was tapped on the map, and isn't just the nearest address.
 */
data class PickedPlace(val point: GeoPoint, val name: String?, val isPlace: Boolean = false) : java.io.Serializable

private val CebuCity = LatLng(10.3157, 123.8854)

/**
 * Full-screen map for choosing a place (a destination, a home): search for a place, then tap the exact spot
 * (or a place label on the map) to drop the pin, and confirm.
 */
@Composable
fun LocationPickerDialog(
    initialQuery: String,
    initial: GeoPoint?,
    onDismiss: () -> Unit,
    onPicked: (PickedPlace) -> Unit,
    forHome: Boolean = false,
) {
    val label = if (forHome) tr("Home") else tr("Destination")
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(initialQuery) }
    var picked by remember { mutableStateOf(initial?.let { PickedPlace(it, initialQuery.ifBlank { null }) }) }
    var searching by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(initial?.toLatLng() ?: CebuCity, if (initial != null) 17f else 12f)
    }

    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        focus.clearFocus()
        searching = true
        notice = null
        scope.launch {
            val hit = geocode(context, q)
            searching = false
            if (hit == null) {
                notice = tr("Couldn't find \"{0}\". Move the map and tap the spot instead.", q)
            } else {
                camera.animate(CameraUpdateFactory.newLatLngZoom(hit.toLatLng(), 17f), 600)
                notice = tr("Check the spot, then tap the exact place on the map.")
            }
        }
    }

    fun pick(latLng: LatLng, name: String?) {
        focus.clearFocus()
        notice = null
        val place = PickedPlace(GeoPoint(latLng.latitude, latLng.longitude), name, isPlace = name != null)
        picked = place
        if (name == null || forHome) {
            // Show an address for a plain tap on the map; a home needs one next to a building's name too.
            scope.launch {
                val address = reverseGeocode(context, latLng.latitude, latLng.longitude)
                if (picked == place && address != null) {
                    // The address often starts with the building again: "City Hospital, Hospital, Soriano Ave".
                    val street = address.split(", ").dropWhile { name != null && name.contains(it, ignoreCase = true) }
                    picked = place.copy(name = (listOfNotNull(name) + street).joinToString(", "))
                }
            }
        }
    }

    // Opened with only a typed name: look it up straight away.
    LaunchedEffect(Unit) { if (initial == null && initialQuery.isNotBlank()) search() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(Modifier.fillMaxSize().background(Canvas)) {
            GoogleMap(
                modifier = Modifier.matchParentSize(),
                cameraPositionState = camera,
                uiSettings = MapUiSettings(mapToolbarEnabled = false, zoomControlsEnabled = false, myLocationButtonEnabled = false),
                contentPadding = PaddingValues(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 76.dp,
                    bottom = 200.dp
                ),
                onMapClick = { pick(it, null) },
                onPOIClick = { poi -> pick(poi.latLng, poi.name.replace("\n", " ")) },
            ) {
                picked?.let { place ->
                    Marker(
                        state = remember(place.point) { MarkerState(place.point.toLatLng()) },
                        title = place.name ?: label,
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED),
                    )
                }
            }

            // Back + search.
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MapIconButton(Icons.AutoMirrored.Filled.ArrowBack, tr("Close"), onClick = onDismiss)
                Spacer(Modifier.width(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(tr("Search a place")) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    trailingIcon = {
                        if (searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else IconButton(onClick = { search() }) { Icon(Icons.Default.Search, contentDescription = tr("Search")) }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Surface, unfocusedContainerColor = Surface,
                        unfocusedBorderColor = Line, focusedBorderColor = Brand
                    ),
                    modifier = Modifier.weight(1f).shadow(2.dp, RoundedCornerShape(14.dp))
                )
            }

            // Selected place + confirm.
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = Surface,
                shadowElevation = 12.dp,
            ) {
                Column(
                    Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = Dimens.ScreenPadding, vertical = 18.dp)
                ) {
                    val place = picked
                    if (place == null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.TouchApp, contentDescription = null, tint = Brand)
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Tap the exact spot on the map"), style = MaterialTheme.typography.titleSmall, color = Ink)
                        }
                    } else {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = InkMuted)
                        Text(
                            place.name ?: tr("Pinned location"),
                            style = MaterialTheme.typography.titleMedium, color = Ink,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "%.5f, %.5f".format(place.point.latitude, place.point.longitude),
                            style = MaterialTheme.typography.bodySmall, color = InkSubtle
                        )
                    }
                    notice?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton(
                        tr("Use this location"),
                        onClick = { picked?.let(onPicked) },
                        enabled = picked != null
                    )
                }
            }
        }
    }
}

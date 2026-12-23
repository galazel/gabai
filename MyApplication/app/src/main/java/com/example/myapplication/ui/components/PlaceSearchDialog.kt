package com.example.myapplication.ui.components

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.myapplication.models.GeoPoint
import com.example.myapplication.ui.PlaceSearch
import com.example.myapplication.ui.PlaceSuggestion
import com.example.myapplication.ui.reverseGeocode
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.myapplication.ui.tr

/**
 * Full-screen place search, like the destination search in ride and delivery apps:
 * type a name, results appear as you type, tap one to choose it.
 * "Choose on map" stays at the bottom for places search can't find.
 *
 * @param forHome choosing where someone lives: offers the phone's own location too
 */
@Composable
fun PlaceSearchDialog(
    initialQuery: String,
    onDismiss: () -> Unit,
    onPicked: (PickedPlace) -> Unit,
    onUseMap: (query: String) -> Unit,
    placeholder: String = tr("Search a place, e.g. UCLM"),
    hint: String = tr("Type the name of a school, building, street or barangay."),
    forHome: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val placeSearch = remember { PlaceSearch(context) }
    val focusRequester = remember { FocusRequester() }
    var query by remember { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<PlaceSuggestion>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var resolving by remember { mutableStateOf<PlaceSuggestion?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    // Search a moment after the user stops typing.
    LaunchedEffect(query) {
        error = null
        val q = query.trim()
        if (q.length < 2) {
            results = emptyList()
            searched = false
            searching = false
            return@LaunchedEffect
        }
        delay(300)
        searching = true
        results = placeSearch.search(q).map { if (forHome) it.asAddress() else it }
        searching = false
        searched = true
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    var locating by remember { mutableStateOf(false) }
    fun useCurrentLocation() {
        locating = true
        error = null
        currentLocation(context, precise = true) { here ->
            if (here == null) {
                locating = false
                error = tr("Couldn't get this phone's location. Turn on Location in the phone's settings, or search instead.")
            } else scope.launch {
                val address = reverseGeocode(context, here.latitude, here.longitude)
                locating = false
                onPicked(PickedPlace(GeoPoint(here.latitude, here.longitude), address))
            }
        }
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) useCurrentLocation()
        else error = tr("Allow location for GABAI in the phone's settings to use this, or search instead.")
    }

    fun choose(s: PlaceSuggestion) {
        if (resolving != null) return
        resolving = s
        scope.launch {
            val r = placeSearch.resolve(s)
            resolving = null
            val point = r.point
            if (point == null) {
                error = tr("Couldn't get the location of {0}. Try another result or choose on the map.", s.name)
            } else {
                onPicked(PickedPlace(point, listOfNotNull(s.name, s.address).joinToString(", ")))
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Surface)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .imePadding()
        ) {
            // Back + search box.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back"), tint = Ink)
                }
                TextField(
                    value = query,
                    onValueChange = { query = it.take(100) },
                    placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Canvas,
                        unfocusedContainerColor = Canvas,
                        focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Search
                    ),
                    trailingIcon = {
                        when {
                            searching -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            query.isNotEmpty() -> IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Cancel, contentDescription = tr("Clear"), tint = InkSubtle)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f).padding(end = 8.dp).focusRequester(focusRequester)
                )
            }
            HorizontalDivider(color = Line)

            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                if (forHome && query.isBlank()) {
                    item {
                        ActionRow(Icons.Default.MyLocation, tr("Use my current location"), loading = locating) {
                            if (locating) return@ActionRow
                            if (hasLocationPermission(context)) useCurrentLocation()
                            else askLocation.launch(
                                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                            )
                        }
                        HorizontalDivider(color = Line)
                    }
                }
                error?.let { msg ->
                    item { Hint(msg, color = Danger) }
                }
                if (searched && results.isEmpty() && !searching) {
                    item { Hint(tr("No places found for \"{0}\". Check the spelling, or choose it on the map.", query.trim())) }
                }
                if (!searched && query.trim().length < 2) {
                    item { Hint(hint) }
                }
                items(results, key = { it.placeId ?: (it.name + it.address) }) { s ->
                    ResultRow(s, loading = resolving == s, onClick = { choose(s) })
                }
            }

            HorizontalDivider(color = Line)
            ActionRow(Icons.Default.Map, tr("Choose on map")) { onUseMap(query) }
        }
    }
}

/** For a home, show the address that was really found and never just the words typed. */
private fun PlaceSuggestion.asAddress(): PlaceSuggestion {
    val found = address?.takeIf { nameIsTyped } ?: return this
    return copy(name = found.substringBefore(", "), address = found.substringAfter(", ", "").ifBlank { null })
}

@Composable
private fun ActionRow(icon: ImageVector, text: String, loading: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        else Icon(icon, contentDescription = null, tint = Brand)
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.titleSmall, color = Brand)
    }
}

@Composable
private fun ResultRow(s: PlaceSuggestion, loading: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(Icons.Outlined.Place, contentDescription = null, tint = InkMuted, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                s.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Ink,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            s.address?.takeIf { it != s.name }?.let {
                Text(
                    it, style = MaterialTheme.typography.bodyMedium, color = InkMuted,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun Hint(text: String, color: androidx.compose.ui.graphics.Color = InkMuted) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.padding(20.dp))
}

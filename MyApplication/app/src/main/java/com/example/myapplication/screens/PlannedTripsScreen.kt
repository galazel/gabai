package com.example.myapplication.screens

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.Place
import androidx.compose.ui.platform.LocalContext
import com.example.myapplication.models.GeoPoint
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material.icons.filled.DirectionsCar
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.models.TripDto
import com.example.myapplication.models.TripRequest
import com.example.myapplication.ui.*
import kotlinx.coroutines.launch
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*

/** Label and colour for a trip status, shared by the list and the tracking screen. */
internal fun tripStatus(status: String): Pair<String, Tone> = when (status) {
    "in_progress" -> "In progress" to Tone.Success
    "completed" -> "Completed" to Tone.Neutral
    "cancelled" -> "Cancelled" to Tone.Danger
    else -> "Scheduled" to Tone.Warning
}

internal fun TripDto.progressLine(): String = when (status) {
    "in_progress" -> buildString {
        append("$progress% of the way")
        if (etaMinutes != null) append(" · about $etaMinutes min left")
    }
    "completed" -> durationSeconds?.let { "Arrived in ${formatDuration(it)} · ${formatServerTime(arrivedAt ?: updatedAt)}" }
        ?: "Arrived ${formatServerTime(updatedAt)}"
    "cancelled" -> "Cancelled ${formatServerTime(updatedAt)}"
    else -> "Planned ${formatServerTime(createdAt)}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlannedTripsScreen(
    personId: Int,
    onBack: () -> Unit,
    onOpenTrip: (Int) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val loader = rememberLoader(personId) { RetrofitClient.api.getTrips(personId) }
    var showCreate by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }

    AppScaffold(
        title = "Planned trips",
        onBack = onBack,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { createError = null; showCreate = true },
                containerColor = Brand,
                contentColor = Surface,
                shape = MaterialTheme.shapes.medium,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("New trip", style = MaterialTheme.typography.labelLarge) }
            )
        }
    ) { padding ->
        LoadContent(loader, Modifier.padding(padding)) { trips ->
            PullToRefreshBox(
                isRefreshing = loader.refreshing,
                onRefresh = { loader.reload() },
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                if (trips.isEmpty()) {
                    EmptyState(
                        icon = Icons.Default.DirectionsCar,
                        title = "No trips yet",
                        message = "Plan a trip so you can follow their progress and get notified when they arrive.",
                        actionLabel = "Plan a trip",
                        onAction = { showCreate = true }
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = Dimens.ScreenPadding, end = Dimens.ScreenPadding, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(Dimens.ItemGap)
                    ) {
                        items(trips, key = { it.id }) { trip -> TripCard(trip, onClick = { onOpenTrip(trip.id) }) }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateTripDialog(
            loading = creating,
            serverError = createError,
            onDismiss = { if (!creating) showCreate = false },
            onCreate = { name, location, pinned ->
                creating = true
                createError = null
                scope.launch {
                    try {
                        // Use the spot picked on the map; otherwise look the address up. The trip
                        // is saved either way.
                        val point = pinned ?: geocode(context, location)
                        val trip = RetrofitClient.api.createTrip(
                            personId,
                            TripRequest(name, location, destinationLatitude = point?.latitude, destinationLongitude = point?.longitude)
                        )
                        loader.set(listOf(trip) + loader.data.orEmpty())
                        showCreate = false
                    } catch (e: Exception) {
                        createError = friendlyError(e)
                    } finally {
                        creating = false
                    }
                }
            }
        )
    }
}

@Composable
private fun TripCard(trip: TripDto, onClick: () -> Unit) {
    val (label, tone) = tripStatus(trip.status)
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(trip.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            StatusPill(label, tone)
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.LocationOn, contentDescription = null, tint = InkSubtle, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(trip.location, style = MaterialTheme.typography.bodySmall, color = InkMuted)
        }
        if (trip.status == "in_progress") {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { trip.progress / 100f },
                color = Brand,
                trackColor = BrandSoft,
                modifier = Modifier.fillMaxWidth().height(6.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(trip.progressLine(), style = MaterialTheme.typography.bodySmall, color = Brand)
    }
}

@Composable
private fun CreateTripDialog(
    loading: Boolean,
    serverError: String?,
    onDismiss: () -> Unit,
    onCreate: (name: String, location: String, pinned: GeoPoint?) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var pinned by remember { mutableStateOf<PickedPlace?>(null) }
    var picking by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    var searchingPlace by remember { mutableStateOf(false) }
    val nameError = Validators.required(name, "Trip name")
    val locationError = Validators.required(location, "Location")

    AppDialog(
        title = "Create planned trip",
        description = "Enter the name and destination of the trip.",
        icon = Icons.Default.AddLocationAlt,
        onDismiss = onDismiss,
        confirmText = "Confirm",
        confirmLoading = loading,
        onConfirm = {
            submitted = true
            if (nameError == null && locationError == null) onCreate(name.trim(), location.trim(), pinned?.point)
        }
    ) {
        FormField(
            label = "Name",
            value = name,
            onValueChange = { name = it },
            placeholder = "Going to school",
            error = nameError.takeIf { submitted },
            capitalization = KeyboardCapitalization.Sentences
        )
        Spacer(Modifier.height(Dimens.FieldGap))
        // Tap to open the place search, like choosing a destination in a ride app.
        FieldLabel("Location")
        val place = pinned
        val shownError = locationError.takeIf { submitted }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .border(1.dp, if (shownError != null) Danger else Line, MaterialTheme.shapes.small)
                .clickable { searchingPlace = true }
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (place != null) Icons.Default.Place else Icons.Default.Search, contentDescription = null,
                tint = if (place != null) Danger else InkSubtle, modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                if (location.isBlank()) {
                    Text("Search a place, e.g. UCLM", style = MaterialTheme.typography.bodyLarge, color = InkSubtle)
                } else {
                    Text(location, style = MaterialTheme.typography.bodyLarge, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    place?.name?.removePrefix("$location, ")?.takeIf { it != location }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = InkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (shownError != null) {
            Text(shownError, style = MaterialTheme.typography.bodySmall, color = Danger, modifier = Modifier.padding(start = 14.dp, top = 4.dp))
        }
        if (serverError != null) {
            Spacer(Modifier.height(8.dp))
            Text(serverError, style = MaterialTheme.typography.bodySmall, color = Danger)
        }
    }

    if (searchingPlace) {
        PlaceSearchDialog(
            initialQuery = if (pinned == null) location else "",
            onDismiss = { searchingPlace = false },
            onPicked = {
                pinned = it
                location = (it.name ?: "").substringBefore(", ").take(100)
                searchingPlace = false
            },
            onUseMap = { q ->
                if (q.isNotBlank()) location = q.trim().take(100)
                searchingPlace = false
                picking = true
            }
        )
    }

    if (picking) {
        LocationPickerDialog(
            initialQuery = location,
            initial = pinned?.point,
            onDismiss = { picking = false },
            onPicked = {
                pinned = it
                if (it.name != null && location.isBlank()) location = it.name.substringBefore(", ").take(100)
                picking = false
            }
        )
    }
}

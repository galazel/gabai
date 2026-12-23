package com.example.myapplication.screens

import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalContext
import com.example.myapplication.models.GeoPoint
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
import androidx.compose.runtime.saveable.rememberSaveable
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
    "in_progress" -> tr("In progress") to Tone.Success
    "completed" -> tr("Completed") to Tone.Neutral
    "cancelled" -> tr("Cancelled") to Tone.Neutral
    else -> tr("Scheduled") to Tone.Warning
}

internal fun TripDto.progressLine(): String = when (status) {
    "in_progress" -> buildString {
        append(if (etaMinutes != null) tr("About {0} min left", etaMinutes) else tr("On the way"))
    }
    "completed" -> durationSeconds?.let { tr("Arrived in {0}. {1}", formatDuration(it), formatServerTime(arrivedAt ?: updatedAt)) }
        ?: tr("Arrived {0}", formatServerTime(updatedAt).midSentence())
    "cancelled" -> tr("Cancelled {0}", formatServerTime(updatedAt).midSentence())
    else -> tr("Planned {0}", formatServerTime(createdAt).midSentence())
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
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }

    AppScaffold(
        title = tr("Planned trips"),
        onBack = onBack,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { createError = null; showCreate = true },
                containerColor = Brand,
                contentColor = Surface,
                shape = MaterialTheme.shapes.medium,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(tr("New trip"), style = MaterialTheme.typography.labelLarge) }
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
                        title = tr("No trips yet"),
                        message = tr("Plan a trip so you can follow their progress and get notified when they arrive."),
                        actionLabel = tr("Plan a trip"),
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
            TripProgress(trip.progress)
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
    // Turning the phone, e.g. to see more of the map, must not lose what was entered.
    var name by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf("") }
    var pinned by rememberSaveable { mutableStateOf<PickedPlace?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var searchingPlace by rememberSaveable { mutableStateOf(false) }
    val nameError = Validators.required(name, tr("Trip name"))
    val locationError = Validators.required(location, tr("Location"))

    AppDialog(
        title = tr("Create planned trip"),
        description = tr("Enter the name and destination of the trip."),
        icon = Icons.Default.AddLocationAlt,
        onDismiss = onDismiss,
        confirmText = tr("Confirm"),
        confirmLoading = loading,
        onConfirm = {
            submitted = true
            if (nameError == null && locationError == null) onCreate(name.trim(), location.trim(), pinned?.point)
        }
    ) {
        FormField(
            label = tr("Name"),
            value = name,
            onValueChange = { name = it },
            placeholder = tr("Going to school"),
            error = nameError.takeIf { submitted },
            capitalization = KeyboardCapitalization.Sentences
        )
        Spacer(Modifier.height(Dimens.FieldGap))
        // Tap to open the place search, like choosing a destination in a ride app.
        val place = pinned
        PlaceField(
            label = tr("Location"),
            text = location,
            detail = place?.name?.removePrefix("$location, ")?.takeIf { it != location },
            pinned = place != null,
            placeholder = tr("Search a place, e.g. UCLM"),
            error = locationError.takeIf { submitted },
            onClick = { searchingPlace = true }
        )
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
                if (q.isNotBlank()) {
                    location = q.trim().take(100)
                    pinned = null            // the old pin isn't this place
                }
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
                // Moving the pin a little keeps the name; another place brings its own.
                val before = pinned?.point
                val elsewhere = before != null && (it.isPlace || metersBetween(before, it.point) > 150)
                if (elsewhere || location.isBlank()) location = (it.name ?: tr("Pinned location")).substringBefore(", ").take(100)
                pinned = it
                picking = false
            }
        )
    }
}

private fun metersBetween(a: GeoPoint, b: GeoPoint): Float = FloatArray(1).also {
    android.location.Location.distanceBetween(a.latitude, a.longitude, b.latitude, b.longitude, it)
}[0]

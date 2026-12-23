package com.example.myapplication.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.models.DeviceDto
import com.example.myapplication.models.PersonDto
import com.example.myapplication.ui.*
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonProfileScreen(
    personId: Int,
    onBack: () -> Unit,
    onOpenTrips: () -> Unit,
    onOpenAlerts: () -> Unit,
    onEditPerson: () -> Unit,
    onMessage: () -> Unit,
    onPairGlasses: () -> Unit
) {
    val loader = rememberLoader(personId) { RetrofitClient.api.getPerson(personId) }

    // Battery, location and online status change while the screen is open.
    LaunchedEffect(loader) {
        while (true) {
            delay(10_000)
            loader.load(silent = true)
        }
    }

    AppScaffold(
        title = loader.data?.fullName ?: tr("Profile"),
        subtitle = loader.data?.relationship?.let { tr(it) },
        onBack = onBack,
        actions = {
            if (loader.data != null) {
                IconButton(onClick = onEditPerson) { Icon(Icons.Default.Edit, contentDescription = tr("Edit profile")) }
            }
        }
    ) { padding ->
        LoadContent(loader, Modifier.padding(padding)) { person ->
            PullToRefreshBox(
                isRefreshing = loader.refreshing,
                onRefresh = { loader.reload() },
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                PersonProfileContent(person, onOpenTrips, onOpenAlerts, onMessage, onPairGlasses)
            }
        }
    }
}

@Composable
private fun PersonProfileContent(
    person: PersonDto,
    onOpenTrips: () -> Unit,
    onOpenAlerts: () -> Unit,
    onMessage: () -> Unit,
    onPairGlasses: () -> Unit
) {
    val device = person.device
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(Dimens.ItemGap)
    ) {
        if (person.openAlerts > 0) {
            NavRowCard(
                icon = Icons.Default.Warning,
                title = if (person.openAlerts == 1) tr("1 open alert") else tr("{0} open alerts", person.openAlerts),
                subtitle = tr("See what happened and where"),
                onClick = onOpenAlerts,
                tone = Tone.Danger
            )
        }

        if (device == null) {
            NavRowCard(
                icon = Icons.Default.QrCodeScanner,
                title = tr("Pair smart glasses"),
                subtitle = tr("Scan the code on the glasses to see where {0} is and get alerts", person.firstName),
                onClick = onPairGlasses,
                tone = Tone.Warning
            )
        } else {
            LiveMap(
                target = device.position,
                title = person.fullName,
                subtitle = device.lastLocation?.takeIf { it.isNotBlank() },
                updatedAt = device.locationUpdatedAt,
                height = 240.dp
            )
            Text(person.whereLine(), style = MaterialTheme.typography.titleLarge)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.ItemGap)) {
            PrimaryButton(tr("Message"), onClick = onMessage, icon = Icons.AutoMirrored.Filled.Message, modifier = Modifier.weight(1f))
            SecondaryButton(tr("Trips"), onClick = onOpenTrips, icon = Icons.Default.Route, modifier = Modifier.weight(1f))
        }

        person.activeTrip?.let { trip ->
            AppCard(onClick = onOpenTrips) {
                Text(trip.title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                TripProgress(trip.progress)
            }
        }

        if (device != null) GlassesCard(device, onPairGlasses)

        if (person.openAlerts == 0) {
            NavRowCard(
                icon = Icons.Default.History,
                title = tr("Alerts"),
                subtitle = tr("No open alerts. See past ones."),
                onClick = onOpenAlerts,
                tone = Tone.Neutral
            )
        }

        if (person.address.isNotBlank()) {
            Row(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Home, contentDescription = tr("Home address"), tint = InkSubtle, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(person.address, style = MaterialTheme.typography.bodyMedium, color = InkMuted)
            }
        }
        Spacer(Modifier.height(Dimens.ItemGap))
    }
}

@Composable
private fun GlassesCard(device: DeviceDto, onChange: () -> Unit) {
    AppCard(contentPadding = PaddingValues(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (device.isOnline) tr("Glasses are online") else tr("Glasses are offline"),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    tr("{0}, last seen {1}", device.deviceCode, formatAgo(device.lastSeenAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
                device.batteryLevel?.let {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BatteryLabel(it)
                        if (it <= LOW_BATTERY) {
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Needs charging soon"), style = MaterialTheme.typography.labelMedium, color = Warning)
                        }
                    }
                }
            }
            // Pairing another code replaces these glasses.
            TextButton(onClick = onChange) { Text(tr("Change"), style = MaterialTheme.typography.labelLarge) }
        }
    }
}

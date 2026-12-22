package com.example.myapplication.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.myapplication.models.PersonDto
import com.example.myapplication.api_service.RetrofitClient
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
            delay(15_000)
            loader.load(silent = true)
        }
    }

    AppScaffold(title = loader.data?.fullName ?: "Profile", onBack = onBack) { padding ->
        LoadContent(loader, Modifier.padding(padding)) { person ->
            PullToRefreshBox(
                isRefreshing = loader.refreshing,
                onRefresh = { loader.reload() },
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                PersonProfileContent(person, onOpenTrips, onOpenAlerts, onEditPerson, onMessage, onPairGlasses)
            }
        }
    }
}

@Composable
private fun PersonProfileContent(
    person: PersonDto,
    onOpenTrips: () -> Unit,
    onOpenAlerts: () -> Unit,
    onEditPerson: () -> Unit,
    onMessage: () -> Unit,
    onPairGlasses: () -> Unit
) {
    val device = person.device
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.ScreenPadding)
    ) {
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PersonAvatar(person.fullName, size = 96.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(person.fullName, style = MaterialTheme.typography.titleLarge)
                    Text(person.relationship, style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                    Spacer(Modifier.height(8.dp))
                    if (person.address.isNotBlank()) InfoLine(Icons.Default.Home, person.address)
                    InfoLine(
                        Icons.Default.LocationOn,
                        device?.lastLocation?.takeIf { it.isNotBlank() }
                            ?: if (device?.position != null) "Shown on the map below" else "Location not reported yet"
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.ItemGap)) {
                SecondaryButton("Edit profile", onClick = onEditPerson, modifier = Modifier.weight(1f))
                PrimaryButton("Message", onClick = onMessage, modifier = Modifier.weight(1f))
            }
        }

        Spacer(Modifier.height(Dimens.SectionGap))
        if (device == null) {
            NavRowCard(
                icon = Icons.Default.QrCodeScanner,
                title = "Pair smart glasses",
                subtitle = "Scan the code on the glasses to start monitoring",
                onClick = onPairGlasses,
                tone = Tone.Warning
            )
        } else {
            StatsCard(
                title = "Quick overview",
                stats = listOf(
                    Stat(if (device.isOnline) "Online" else "Offline", "Glasses"),
                    Stat(device.batteryLevel?.let { "$it%" } ?: "–", "Battery"),
                    Stat("${person.unreadAlerts}", "Unread alerts")
                )
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    InfoLine(Icons.Default.Visibility, "Glasses ${device.deviceCode} · last seen ${formatAgo(device.lastSeenAt)}")
                }
                // Pairing another code replaces these glasses.
                TextButton(onClick = onPairGlasses) { Text("Change", style = MaterialTheme.typography.labelLarge) }
            }

            Spacer(Modifier.height(Dimens.SectionGap))
            SectionHeader("Live location")
            Spacer(Modifier.height(Dimens.ItemGap))
            LiveMap(
                target = device.position,
                title = person.fullName,
                subtitle = device.lastLocation?.takeIf { it.isNotBlank() },
                updatedAt = device.locationUpdatedAt,
            )
        }

        Spacer(Modifier.height(Dimens.SectionGap))
        SectionHeader("Monitor")
        Spacer(Modifier.height(Dimens.ItemGap))
        NavRowCard(
            icon = Icons.Default.DirectionsCar,
            title = "Planned trips",
            subtitle = person.activeTrip?.let { "Active: ${it.title} · ${it.progress}%" }
                ?: "Plan routes and follow trip progress",
            onClick = onOpenTrips
        )
        Spacer(Modifier.height(Dimens.ItemGap))
        NavRowCard(
            icon = Icons.Default.Warning,
            title = "Emergency SOS",
            subtitle = if (person.unreadAlerts > 0) "${person.unreadAlerts} new alert${if (person.unreadAlerts == 1) "" else "s"} to review"
            else "Emergency alerts and alert history",
            onClick = onOpenAlerts,
            tone = Tone.Danger
        )
        Spacer(Modifier.height(Dimens.SectionGap))
    }
}

@Composable
private fun InfoLine(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Icon(icon, contentDescription = null, tint = InkSubtle, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = InkMuted)
    }
}

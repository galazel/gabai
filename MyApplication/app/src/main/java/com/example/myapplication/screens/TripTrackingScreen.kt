package com.example.myapplication.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.api_service.TripDto
import com.example.myapplication.api_service.TripUpdate
import com.example.myapplication.ui.*
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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

    // The glasses report progress; poll while the trip is still running.
    LaunchedEffect(loader) {
        while (true) {
            delay(5_000)
            val status = loader.data?.status
            if (status == "completed" || status == "cancelled") break
            loader.load(silent = true)
        }
    }

    fun setStatus(status: String) {
        updating = true
        error = null
        scope.launch {
            try {
                loader.set(RetrofitClient.api.updateTrip(tripId, TripUpdate(status = status)))
            } catch (e: Exception) {
                error = friendlyError(e)
            } finally {
                updating = false
                confirmCancel = false
            }
        }
    }

    AppScaffold(title = loader.data?.title ?: "Trip", onBack = onBack) { padding ->
        LoadContent(loader, Modifier.padding(padding)) { trip ->
            TripContent(
                trip = trip,
                updating = updating,
                error = error,
                onStart = { setStatus("in_progress") },
                onComplete = { setStatus("completed") },
                onCancel = { confirmCancel = true },
                onMessage = onMessage,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        }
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

@Composable
private fun TripContent(
    trip: TripDto,
    updating: Boolean,
    error: String?,
    onStart: () -> Unit,
    onComplete: () -> Unit,
    onCancel: () -> Unit,
    onMessage: () -> Unit,
    modifier: Modifier
) {
    val (label, tone) = tripStatus(trip.status)
    val active = trip.status == "scheduled" || trip.status == "in_progress"
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.ScreenPadding)
    ) {
        MediaPlaceholder(
            "Map preview",
            icon = Icons.Default.Map,
            modifier = Modifier.fillMaxWidth().height(200.dp)
        )
        Spacer(Modifier.height(Dimens.ItemGap))

        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    StatusPill(label, tone)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        when {
                            trip.status == "in_progress" && trip.etaMinutes != null -> "${trip.etaMinutes} min"
                            trip.status == "completed" -> "Arrived"
                            else -> "–"
                        },
                        style = MaterialTheme.typography.displaySmall
                    )
                    Text("Estimated time left", style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                }
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { trip.progress / 100f },
                        modifier = Modifier.size(72.dp),
                        color = Brand,
                        trackColor = BrandSoft,
                        strokeWidth = 8.dp
                    )
                    Text("${trip.progress}%", style = MaterialTheme.typography.titleSmall)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.LocationOn, contentDescription = null, tint = InkSubtle, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("${trip.personName} → ${trip.location}", style = MaterialTheme.typography.bodySmall, color = InkMuted)
            }
            Spacer(Modifier.height(4.dp))
            Text(trip.progressLine(), style = MaterialTheme.typography.bodySmall, color = Brand)
            if (!trip.description.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(trip.description, style = MaterialTheme.typography.bodyMedium)
            }
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error, style = MaterialTheme.typography.bodySmall, color = Danger)
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Message", onClick = onMessage, icon = Icons.AutoMirrored.Filled.Message)
            if (active) {
                Spacer(Modifier.height(Dimens.ItemGap))
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.ItemGap)) {
                    SecondaryButton("Cancel", onClick = onCancel, enabled = !updating, contentColor = Danger, modifier = Modifier.weight(1f))
                    if (trip.status == "scheduled") {
                        SecondaryButton("Start", onClick = onStart, enabled = !updating, icon = Icons.Default.PlayArrow, modifier = Modifier.weight(1f))
                    } else {
                        SecondaryButton("Arrived", onClick = onComplete, enabled = !updating, icon = Icons.Default.CheckCircle, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(Modifier.height(Dimens.ScreenPadding))
    }
}

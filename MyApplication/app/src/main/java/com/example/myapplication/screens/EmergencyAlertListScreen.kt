package com.example.myapplication.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.myapplication.api_service.AlertDto
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.ui.*
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.delay

/** Label and colour for an alert's handling status. */
internal fun alertStatus(status: String): Pair<String, Tone> = when (status) {
    "acknowledged" -> "Acknowledged" to Tone.Warning
    "resolved" -> "Resolved" to Tone.Neutral
    else -> "Active" to Tone.Danger
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmergencyAlertListScreen(
    personId: Int?,
    onBack: () -> Unit,
    onOpenAlert: (Int) -> Unit
) {
    val loader = rememberLoader(personId) { RetrofitClient.api.getAlerts(personId) }

    // Coming back from an alert marks it read on the server; refresh so the list matches.
    LifecycleResumeEffect(loader) {
        if (loader.data != null) loader.reload(silent = true)
        onPauseOrDispose { }
    }
    LaunchedEffect(loader) {
        while (true) {
            delay(15_000)
            loader.load(silent = true)
        }
    }

    AppScaffold(title = "Emergency alerts", onBack = onBack) { padding ->
        LoadContent(loader, Modifier.padding(padding)) { alerts ->
            PullToRefreshBox(
                isRefreshing = loader.refreshing,
                onRefresh = { loader.reload() },
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                if (alerts.isEmpty()) {
                    EmptyState(
                        icon = Icons.Default.NotificationsNone,
                        title = "No alerts",
                        message = "When the glasses detect an emergency, the alert shows up here right away."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = Dimens.ScreenPadding, end = Dimens.ScreenPadding, bottom = Dimens.SectionGap),
                        verticalArrangement = Arrangement.spacedBy(Dimens.ItemGap)
                    ) {
                        items(alerts, key = { it.id }) { alert -> AlertCard(alert, onClick = { onOpenAlert(alert.id) }) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertCard(alert: AlertDto, onClick: () -> Unit) {
    val (statusLabel, statusTone) = alertStatus(alert.status)
    val handled = alert.status == "resolved"
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                if (alert.isCritical) Icons.Default.Warning else Icons.Default.LocationOn,
                tone = if (handled) Tone.Neutral else if (alert.isCritical) Tone.Danger else Tone.Warning,
                size = 36.dp
            )
            Spacer(Modifier.width(12.dp))
            Text(alert.personName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (!alert.isRead) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(Danger))
                Spacer(Modifier.width(8.dp))
            }
            StatusPill(statusLabel, statusTone)
        }
        Spacer(Modifier.height(10.dp))
        Text(alert.title, style = MaterialTheme.typography.titleMedium)
        if (!alert.description.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                alert.description,
                style = MaterialTheme.typography.bodyMedium,
                color = InkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            listOfNotNull(formatServerTime(alert.createdAt), alert.locationDetected?.takeIf { it.isNotBlank() }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = InkSubtle
        )
    }
}

package com.example.myapplication.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.myapplication.models.AlertDto
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.ui.*
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.delay

/** Label and colour for an alert's handling status. */
internal fun alertStatus(status: String): Pair<String, Tone> = when (status) {
    "acknowledged" -> tr("Being handled") to Tone.Warning
    "resolved" -> tr("Resolved") to Tone.Neutral
    else -> tr("Open") to Tone.Danger
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmergencyAlertListScreen(
    personId: Int?,
    onBack: () -> Unit,
    onOpenAlert: (Int) -> Unit
) {
    val loader = rememberLoader(personId) { RetrofitClient.api.getAlerts(personId) }

    // Coming back from an alert may have changed it; refresh so the list matches.
    LifecycleResumeEffect(loader) {
        if (loader.data != null) loader.reload(silent = true)
        onPauseOrDispose { }
    }
    LaunchedEffect(loader) {
        while (true) {
            delay(10_000)
            loader.load(silent = true)
        }
    }

    AppScaffold(title = tr("Alerts"), onBack = onBack) { padding ->
        LoadContent(loader, Modifier.padding(padding)) { alerts ->
            PullToRefreshBox(
                isRefreshing = loader.refreshing,
                onRefresh = { loader.reload() },
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                if (alerts.isEmpty()) {
                    EmptyState(
                        icon = Icons.Default.NotificationsNone,
                        title = tr("No alerts"),
                        message = tr("When the emergency button on the glasses is pressed, or the wearer asks for help, it shows up here right away.")
                    )
                } else {
                    val (past, current) = alerts.partition { it.status == "resolved" }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = Dimens.ScreenPadding, end = Dimens.ScreenPadding, bottom = Dimens.SectionGap),
                        verticalArrangement = Arrangement.spacedBy(Dimens.ItemGap)
                    ) {
                        if (current.isNotEmpty()) {
                            item { SectionHeader(tr("Needs attention")) }
                            items(current, key = { it.id }) { alert -> AlertCard(alert, onClick = { onOpenAlert(alert.id) }) }
                        }
                        if (past.isNotEmpty()) {
                            item { SectionHeader(tr("Resolved"), Modifier.padding(top = if (current.isEmpty()) 0.dp else Dimens.ItemGap)) }
                            items(past, key = { it.id }) { alert -> AlertCard(alert, onClick = { onOpenAlert(alert.id) }) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertCard(alert: AlertDto, onClick: () -> Unit) {
    val (statusLabel, statusTone) = alertStatus(alert.status)
    val urgent = alert.isOpen && alert.isCritical
    AppCard(
        onClick = onClick,
        containerColor = if (urgent) DangerContainer else Surface,
        borderColor = if (urgent) Danger.copy(alpha = 0.3f) else Line
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                when {
                    alert.status == "resolved" -> Icons.Default.Check
                    alert.isCritical -> Icons.Default.Warning
                    else -> Icons.Default.Call
                },
                tone = statusTone,
                containerColor = if (urgent) Surface else null
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(alert.shownTitle, style = MaterialTheme.typography.titleMedium, color = if (urgent) Danger else Ink,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(alert.personName, style = MaterialTheme.typography.bodyMedium, color = Ink)
                Text(
                    formatAgo(alert.createdAt).replaceFirstChar { it.uppercase() }.let { ago ->
                        alert.locationDetected?.takeIf { it.isNotBlank() }?.let { tr("{0}, near {1}", ago, it) } ?: ago
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
            }
            if (alert.status != "resolved") {
                Spacer(Modifier.width(8.dp))
                StatusPill(statusLabel, statusTone)
            }
        }
    }
}

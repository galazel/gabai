package com.example.myapplication.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.api_service.AlertDto
import com.example.myapplication.api_service.PersonDto
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.ui.*
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.Calendar

private data class Overview(val people: List<PersonDto>, val alerts: List<AlertDto>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onOpenPerson: (Int) -> Unit,
    onOpenAlerts: () -> Unit,
    onAddPerson: () -> Unit
) {
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val loader = rememberLoader {
        coroutineScope {
            val people = async { RetrofitClient.api.getPersons() }
            val alerts = async { RetrofitClient.api.getAlerts() }
            Overview(people.await(), alerts.await())
        }
    }

    // Keep device status and new alerts fresh while the screen is open.
    LaunchedEffect(loader) {
        while (true) {
            delay(15_000)
            loader.load(silent = true)
        }
    }

    AppScaffold(title = greeting) { padding ->
        LoadContent(loader, Modifier.padding(padding)) { data ->
            PullToRefreshBox(
                isRefreshing = loader.refreshing,
                onRefresh = { loader.reload() },
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                val unread = data.alerts.count { !it.isRead }
                val critical = data.alerts.count { !it.isRead && it.isCritical }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = Dimens.ScreenPadding, end = Dimens.ScreenPadding, bottom = Dimens.SectionGap),
                    verticalArrangement = Arrangement.spacedBy(Dimens.ItemGap)
                ) {
                    item {
                        Text(
                            "Here's the safety overview of the people you look after.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkMuted
                        )
                    }
                    item {
                        StatsCard(
                            stats = listOf(
                                Stat("${data.people.size}", "People"),
                                Stat("${data.people.count { it.device?.isOnline == true }}", "Devices online"),
                                Stat("$unread", "New alerts")
                            )
                        )
                    }
                    if (unread > 0) {
                        item {
                            NavRowCard(
                                icon = Icons.Default.Warning,
                                title = if (critical > 0) "$critical critical alert${if (critical == 1) "" else "s"}"
                                else "$unread new alert${if (unread == 1) "" else "s"}",
                                subtitle = "Review emergency alerts from connected glasses",
                                onClick = onOpenAlerts,
                                tone = if (critical > 0) Tone.Danger else Tone.Warning
                            )
                        }
                    } else if (data.alerts.isNotEmpty()) {
                        item {
                            NavRowCard(
                                icon = Icons.Default.Warning,
                                title = "Alert history",
                                subtitle = "No new alerts. See past alerts.",
                                onClick = onOpenAlerts,
                                tone = Tone.Neutral
                            )
                        }
                    }
                    item {
                        SectionHeader(
                            "My people",
                            modifier = Modifier.padding(top = Dimens.ItemGap),
                            actionLabel = if (data.people.isEmpty()) null else "Add",
                            onAction = onAddPerson
                        )
                    }
                    if (data.people.isEmpty()) {
                        item {
                            EmptyState(
                                icon = Icons.Default.FamilyRestroom,
                                title = "No one added yet",
                                message = "Add the person who wears the GABAI glasses to start monitoring them.",
                                actionLabel = "Add a child",
                                onAction = onAddPerson
                            )
                        }
                    }
                    items(data.people, key = { it.id }) { person ->
                        PersonCard(person, onClick = { onOpenPerson(person.id) })
                    }
                }
            }
        }
    }
}

/** What to show under a person's name: active trip, last place, or pairing state. */
internal fun PersonDto.statusLine(): String {
    val where = activeTrip?.let { "On trip: ${it.title}" }
        ?: device?.lastLocation?.takeIf { it.isNotBlank() }
        ?: if (device == null) "Glasses not paired" else "Last seen ${formatAgo(device.lastSeenAt)}"
    return "$relationship · $where"
}

/** One row in a list of monitored people (Home and Search). */
@Composable
internal fun PersonCard(person: PersonDto, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PersonAvatar(person.fullName)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(person.fullName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(
                    person.statusLine(),
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                person.unreadAlerts > 0 -> StatusPill("${person.unreadAlerts} alert${if (person.unreadAlerts == 1) "" else "s"}", Tone.Danger)
                person.device == null -> StatusPill("No device", Tone.Neutral)
                person.device.isOnline -> StatusPill("Online", Tone.Success)
                else -> StatusPill("Offline", Tone.Neutral)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = InkSubtle)
        }
    }
}

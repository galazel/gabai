package com.example.myapplication.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.api_service.SessionManager
import com.example.myapplication.models.AlertDto
import com.example.myapplication.models.PersonDto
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
    onMessage: (Int) -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenAlert: (Int) -> Unit
) {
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
            delay(10_000)
            loader.load(silent = true)
        }
    }
    LightStatusBarIcons()

    val data = loader.data
    PullToRefreshBox(
        isRefreshing = loader.refreshing,
        onRefresh = { loader.reload() },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = Dimens.SectionGap),
            verticalArrangement = Arrangement.spacedBy(Dimens.ItemGap)
        ) {
            item { StatusBand(data, loader.outdatedSince, onOpenAlerts, onOpenAlert) }
            if (data == null) {
                item { LoadContent(loader, Modifier.fillParentMaxHeight(0.5f)) { } }
            } else if (data.people.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Default.FamilyRestroom,
                        title = tr("No one added yet"),
                        // Adding happens from the + button in the bottom bar.
                        message = tr("Tap the + button below to add the person who wears the GABAI glasses.")
                    )
                }
            } else {
                items(data.people, key = { it.id }) { person ->
                    PersonCard(
                        person,
                        onClick = { onOpenPerson(person.id) },
                        modifier = Modifier.padding(horizontal = Dimens.ScreenPadding),
                        onMessage = { onMessage(person.id) }
                    )
                }
            }
        }
    }
}

/**
 * The answer to "is everyone all right?" before anything else. The band itself changes colour: navy
 * when no alert is open, amber when someone asks for something, red in an emergency.
 */
@Composable
private fun StatusBand(data: Overview?, outdatedSince: java.util.Date?, onOpenAlerts: () -> Unit, onOpenAlert: (Int) -> Unit) {
    val context = LocalContext.current
    val greeting = remember(Language.current) {
        val time = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> tr("Good morning")
            in 12..17 -> tr("Good afternoon")
            else -> tr("Good evening")
        }
        listOfNotNull(time, SessionManager.getName(context)?.substringBefore(' ')?.takeIf { it.isNotBlank() }).joinToString(", ")
    }

    val open = data?.alerts.orEmpty().filter { it.isOpen }
    val first = open.firstOrNull { it.isCritical } ?: open.firstOrNull()
    val color by animateColorAsState(
        when {
            first == null -> Navy
            first.isCritical -> Danger
            else -> WarningStrong
        },
        tween(500), label = "band"
    )

    Column(
        Modifier
            .fillMaxWidth()
            .background(color, RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .statusBarsPadding()
            .padding(horizontal = Dimens.ScreenPadding)
            .padding(top = 20.dp, bottom = 24.dp)
    ) {
        Text(greeting, style = MaterialTheme.typography.bodyMedium, color = if (first == null) OnNavyMuted else Color.White)
        Spacer(Modifier.height(6.dp))
        if (data == null) {
            Text("GABAI", style = MaterialTheme.typography.displaySmall, color = Color.White)
            return@Column
        }
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            Text(
                when {
                    first == null && outdatedSince != null -> tr("Can't reach GABAI")
                    first == null -> tr("No open alerts")
                    first.isCritical -> tr("{0} may need help", first.firstName)
                    else -> "${first.firstName}: ${first.shownTitle}"
                },
                style = MaterialTheme.typography.displaySmall,
                color = Color.White
            )
            Spacer(Modifier.height(6.dp))
            fun clock(at: java.util.Date) = android.text.format.DateFormat.getTimeFormat(context).format(at)
            val asOf = outdatedSince?.let {
                tr("This was at {0}. Check this phone's internet.", clock(it))
            }
            Text(
                when {
                    first != null -> listOfNotNull(alertSummary(first, open.size - 1), asOf).joinToString("\n")
                    asOf != null -> tr("New alerts can't come in. What you see below is from {0}. Check this phone's internet.", clock(outdatedSince!!))
                    else -> quietSummary(data.people)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = if (first == null) OnNavyMuted else Color.White
            )
        }
        if (first != null) {
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = { onOpenAlert(first.id) },
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = color),
                modifier = Modifier.fillMaxWidth().height(Dimens.ButtonHeight)
            ) { Text(tr("See what happened"), style = MaterialTheme.typography.labelLarge) }
        }
        if (data.alerts.size > (if (first == null) 0 else 1)) {
            TextButton(
                onClick = onOpenAlerts,
                contentPadding = PaddingValues(vertical = 8.dp),
                modifier = Modifier.offset(y = 8.dp)
            ) {
                Text(
                    if (open.size > 1) tr("See all {0} open alerts", open.size) else tr("See past alerts"),
                    style = MaterialTheme.typography.labelLarge, color = Color.White
                )
            }
        }
    }
}

private fun quietSummary(people: List<PersonDto>): String {
    val paired = people.filter { it.device != null }
    if (people.isEmpty()) return tr("Add the person who wears the glasses to begin.")
    if (paired.isEmpty()) return tr("No glasses are paired yet.")
    val online = paired.count { it.device?.isOnline == true }
    val glasses = when {
        paired.size == 1 -> if (online == 1) tr("{0}'s glasses are online.", paired[0].firstName) else tr("{0}'s glasses are offline.", paired[0].firstName)
        online == paired.size -> tr("All {0} glasses are online.", paired.size)
        else -> tr("{0} of {1} glasses are online.", online, paired.size)
    }
    val travelling = people.filter { it.activeTrip != null }.map { it.firstName }
    return when (travelling.size) {
        0 -> glasses
        1 -> glasses + " " + tr("{0} is on a trip.", travelling[0])
        else -> glasses + " " + tr("{0} people are on a trip.", travelling.size)
    }
}

private fun alertSummary(alert: AlertDto, more: Int): String = buildString {
    if (alert.isCritical) append(alert.shownTitle + ", ")
    append(formatAgo(alert.createdAt))
    alert.locationDetected?.takeIf { it.isNotBlank() }?.let { append("\n" + tr("Near {0}", it)) }
    if (more > 0) append("\n" + if (more == 1) tr("and 1 more open alert") else tr("and {0} more open alerts", more))
}.replaceFirstChar { it.uppercase() }

/** White status bar icons while this screen, with its dark band at the top, is shown. */
@Composable
private fun LightStatusBarIcons() {
    val view = LocalView.current
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val window = (context as? android.app.Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.isAppearanceLightStatusBars = false
        onDispose { bars?.isAppearanceLightStatusBars = true }
    }
}

/** Where the person is, or why that isn't known, in a few words. */
internal fun PersonDto.whereLine(): String {
    val place = device?.lastLocation?.takeIf { it.isNotBlank() }
    return when {
        device == null -> tr("Glasses not paired yet")
        place != null -> if (device.isOnline) tr("Near {0}", place) else tr("Last seen near {0}", place)
        device.position != null -> if (device.isOnline) tr("Position shown on the map") else tr("Last position shown on the map")
        device.lastSeenAt == null -> tr("Waiting for the glasses to check in")
        else -> tr("No location yet")
    }
}

/** One person in a list (Home and Search): where they are, whether the glasses are on, and the battery. */
@Composable
internal fun PersonCard(
    person: PersonDto,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onMessage: (() -> Unit)? = null
) {
    val device = person.device
    AppCard(modifier = modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PersonAvatar(person.fullName, size = 52.dp, online = device?.isOnline)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(person.fullName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (person.openAlerts > 0) if (person.openAlerts == 1) tr("1 open alert") else tr("{0} open alerts", person.openAlerts) else person.whereLine(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (person.openAlerts > 0) Danger else Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (device != null) {
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        device.batteryLevel?.let {
                            BatteryLabel(it)
                            Spacer(Modifier.width(12.dp))
                        }
                        Text(
                            if (device.isOnline) tr("Online") else tr("Offline, seen {0}", formatAgo(device.lastSeenAt)),
                            style = MaterialTheme.typography.labelMedium,
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (onMessage != null && device != null) {
                IconButton(
                    onClick = onMessage,
                    modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.iconButtonColors(containerColor = BrandSoft, contentColor = Brand)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Message, contentDescription = tr("Message {0}", person.firstName), modifier = Modifier.size(22.dp))
                }
            }
        }
        person.activeTrip?.let {
            Spacer(Modifier.height(14.dp))
            Text(it.title, style = MaterialTheme.typography.labelMedium, color = InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TripProgress(it.progress)
        }
    }
}

/** How far along a trip is, as a bar with the number next to it. */
@Composable
internal fun TripProgress(progress: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator(
            progress = { progress / 100f },
            color = Brand,
            trackColor = BrandSoft,
            drawStopIndicator = {},
            modifier = Modifier.weight(1f).height(8.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text("$progress%", style = MaterialTheme.typography.labelMedium, color = Brand)
    }
}

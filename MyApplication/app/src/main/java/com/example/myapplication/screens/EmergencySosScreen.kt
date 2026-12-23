package com.example.myapplication.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.ImageNotSupported
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.myapplication.models.AlertDto
import com.example.myapplication.models.AlertUpdate
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.notifications.AlertWatchService
import com.example.myapplication.ui.*
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun EmergencySosScreen(
    alertId: Int,
    onBack: () -> Unit,
    onMessage: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Opening the alert marks it as read on the server.
    val loader = rememberLoader(alertId) { RetrofitClient.api.getAlert(alertId) }
    var updating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // Opening the alert stops its alarm, also when it was opened from inside the app. The alarm may
    // start a few seconds after the alert is on screen, so keep checking while it is open.
    LaunchedEffect(alertId) {
        while (true) {
            AlertWatchService.silence(context, alertId)
            delay(1_000)
        }
    }

    // More pictures and the AI's explanation arrive a little after the alert.
    LaunchedEffect(loader) {
        while (true) {
            delay(4_000)
            if (!updating) loader.load(silent = true)
        }
    }

    fun setStatus(status: String) {
        updating = true
        error = null
        scope.launch {
            try {
                loader.set(RetrofitClient.api.updateAlert(alertId, AlertUpdate(status)))
            } catch (e: Exception) {
                error = friendlyError(e)
            } finally {
                updating = false
            }
        }
    }

    AppScaffold(
        title = tr("Alert"),
        onBack = onBack,
        bottomBar = {
            loader.data?.let { alert ->
                AlertActions(alert, updating, error, { setStatus("acknowledged") }, { setStatus("resolved") }, onMessage)
            }
        }
    ) { padding ->
        LoadContent(loader, Modifier.padding(padding)) { alert ->
            AlertDetail(
                alert = alert,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        }
    }
}

/** What the guardian can do about it, always in reach. */
@Composable
private fun AlertActions(
    alert: AlertDto,
    updating: Boolean,
    error: String?,
    onAcknowledge: () -> Unit,
    onResolve: () -> Unit,
    onMessage: () -> Unit
) {
    val context = LocalContext.current
    BottomActions {
        if (error != null) Text(error, style = MaterialTheme.typography.bodyMedium, color = Danger)
        when (alert.status) {
            "active" -> PrimaryButton(tr("I'm handling this"), onClick = onAcknowledge, loading = updating, icon = Icons.Default.CheckCircle)
            "acknowledged" -> PrimaryButton(tr("Mark as resolved"), onClick = onResolve, loading = updating, icon = Icons.Default.CheckCircle)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.ItemGap)) {
            SecondaryButton(tr("Message"), onClick = onMessage, icon = Icons.AutoMirrored.Filled.Message, modifier = Modifier.weight(1f))
            if (alert.isCritical && alert.status != "resolved") {
                SecondaryButton(
                    tr("Call 911"), onClick = { openDialler(context, "911") }, icon = Icons.Default.Call,
                    contentColor = Danger, modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun AlertDetail(alert: AlertDto, modifier: Modifier) {
    val context = LocalContext.current
    val (statusLabel, statusTone) = alertStatus(alert.status)
    val urgent = alert.isCritical && alert.status != "resolved"
    val firstName = alert.firstName
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.ScreenPadding)
    ) {
        AppCard(
            containerColor = if (urgent) DangerContainer else Surface,
            borderColor = if (urgent) Danger.copy(alpha = 0.2f) else Line
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Default.Warning, tone = if (urgent) Tone.Danger else Tone.Neutral, containerColor = if (urgent) Surface else null)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(alert.shownTitle, style = MaterialTheme.typography.titleLarge, color = if (urgent) Danger else Ink)
                    Text(
                        when {
                            alert.status == "resolved" -> alert.personName
                            alert.isCritical -> tr("{0} may need help now.", alert.personName)
                            else -> tr("Check on {0} when you can.", alert.personName)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ink
                    )
                }
                StatusPill(statusLabel, statusTone)
            }
        }

        Spacer(Modifier.height(Dimens.SectionGap))
        SectionHeader(tr("What the glasses saw"))
        Spacer(Modifier.height(Dimens.ItemGap))

        AppCard {
            val imageUrl = RetrofitClient.absoluteUrl(alert.imageUrl)
            val frames = alert.liveFrames.orEmpty().mapNotNull { RetrofitClient.absoluteUrl(it) }
            if (frames.size > 1) {
                LivePhoto(frames, alert.liveFrameMs, still = imageUrl ?: frames.first())
                Spacer(Modifier.height(Dimens.ItemGap))
            } else if (imageUrl != null) {
                SubcomposeAsyncImage(
                    model = imageUrl,
                    contentDescription = tr("Photo from the glasses"),
                    contentScale = ContentScale.Crop,
                    loading = { MediaPlaceholder(tr("Loading photo…")) },
                    error = { MediaPlaceholder(tr("Photo unavailable"), icon = Icons.Default.ImageNotSupported) },
                    modifier = Modifier.fillMaxWidth().height(200.dp).clip(MaterialTheme.shapes.small)
                )
                Spacer(Modifier.height(Dimens.ItemGap))
            }
            val description = alert.shownDescription?.takeIf { it.isNotBlank() }
                ?: if (alert.hasPictures) null else tr("The glasses sent no picture or description with this alert.")
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(Dimens.ItemGap))
                HorizontalDivider(color = Line)
                Spacer(Modifier.height(Dimens.ItemGap))
            }
            DetailLine(Icons.Default.AccessTime, formatServerTime(alert.createdAt))
            DetailLine(Icons.Default.LocationOn, alert.locationDetected?.takeIf { it.isNotBlank() }
                ?: if (alert.position != null) tr("Shown on the map below") else tr("Location not reported"))
        }

        if (alert.hasPictures) {
            // Explained within seconds; if it still isn't after two minutes, the AI couldn't be reached.
            val waiting = (parseServerTime(alert.createdAt)?.time ?: 0L) > System.currentTimeMillis() - 120_000
            Spacer(Modifier.height(Dimens.SectionGap))
            SectionHeader(tr("What the AI sees"))
            Spacer(Modifier.height(Dimens.ItemGap))
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Default.AutoAwesome, size = 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        alert.aiExplanation ?: if (waiting) tr("Looking at the pictures…")
                        else tr("No explanation is available for this alert. Please check the pictures yourself."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (alert.aiExplanation != null) Ink else InkMuted,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (alert.aiExplanation != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr("Written by AI from the pictures. It can be wrong, so check with {0}.", firstName),
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSubtle
                    )
                }
            }
        }

        Spacer(Modifier.height(Dimens.SectionGap))
        SectionHeader(tr("Where it happened"))
        Spacer(Modifier.height(Dimens.ItemGap))
        LiveMap(
            target = alert.position,
            title = alert.personName,
            subtitle = alert.shownTitle,
            updatedAt = alert.createdAt,
            critical = alert.isCritical,
            timeVerb = tr("Reported"),
            emptyLabel = tr("The glasses didn't report a location")
        )

        alert.position?.let { point ->
            Spacer(Modifier.height(Dimens.ItemGap))
            SecondaryButton(
                tr("Get directions"), icon = Icons.Default.Directions,
                onClick = { openDirections(context, point.latitude, point.longitude, alert.personName) }
            )
        }
        Spacer(Modifier.height(Dimens.SectionGap))
    }
}

@Composable
private fun DetailLine(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Icon(icon, contentDescription = null, tint = InkSubtle, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = InkMuted)
    }
}

package com.example.myapplication.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CheckCircle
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
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.myapplication.models.AlertDto
import com.example.myapplication.models.AlertUpdate
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.ui.*
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun EmergencySosScreen(
    alertId: Int,
    onBack: () -> Unit,
    onMessage: () -> Unit
) {
    val scope = rememberCoroutineScope()
    // Opening the alert marks it as read on the server.
    val loader = rememberLoader(alertId) { RetrofitClient.api.getAlert(alertId) }
    var updating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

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

    AppScaffold(title = "Alert details", onBack = onBack) { padding ->
        LoadContent(loader, Modifier.padding(padding)) { alert ->
            AlertDetail(
                alert = alert,
                updating = updating,
                error = error,
                onAcknowledge = { setStatus("acknowledged") },
                onResolve = { setStatus("resolved") },
                onMessage = onMessage,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        }
    }
}

@Composable
private fun AlertDetail(
    alert: AlertDto,
    updating: Boolean,
    error: String?,
    onAcknowledge: () -> Unit,
    onResolve: () -> Unit,
    onMessage: () -> Unit,
    modifier: Modifier
) {
    val (statusLabel, statusTone) = alertStatus(alert.status)
    val firstName = alert.personName.substringBefore(' ')
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.ScreenPadding)
    ) {
        AppCard(containerColor = DangerContainer, borderColor = Danger.copy(alpha = 0.2f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Default.Warning, tone = Tone.Danger, size = 40.dp, containerColor = Surface)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(alert.title, style = MaterialTheme.typography.titleMedium, color = Danger)
                    Text(
                        if (alert.isCritical) "${alert.personName} may need immediate assistance."
                        else "Check on ${alert.personName} when you can.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
                StatusPill(statusLabel, statusTone)
            }
        }

        Spacer(Modifier.height(Dimens.SectionGap))
        SectionHeader("What the glasses saw")
        Spacer(Modifier.height(Dimens.ItemGap))

        AppCard {
            val imageUrl = RetrofitClient.absoluteUrl(alert.imageUrl)
            if (imageUrl != null) {
                SubcomposeAsyncImage(
                    model = imageUrl,
                    contentDescription = "Photo from the glasses",
                    contentScale = ContentScale.Crop,
                    loading = { MediaPlaceholder("Loading photo…") },
                    error = { MediaPlaceholder("Photo unavailable", icon = Icons.Default.ImageNotSupported) },
                    modifier = Modifier.fillMaxWidth().height(200.dp).clip(MaterialTheme.shapes.small)
                )
                Spacer(Modifier.height(Dimens.ItemGap))
            }
            Text(
                alert.description?.takeIf { it.isNotBlank() } ?: "The glasses didn't send a description for this alert.",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(Dimens.ItemGap))
            HorizontalDivider(color = Line)
            Spacer(Modifier.height(Dimens.ItemGap))
            DetailLine(Icons.Default.AccessTime, formatServerTime(alert.createdAt))
            DetailLine(Icons.Default.LocationOn, alert.locationDetected?.takeIf { it.isNotBlank() } ?: "Location not reported")
        }

        Spacer(Modifier.height(Dimens.SectionGap))
        SectionHeader("Where it happened")
        Spacer(Modifier.height(Dimens.ItemGap))
        LiveMap(
            target = alert.position,
            title = alert.personName,
            subtitle = alert.title,
            updatedAt = alert.createdAt,
            critical = alert.isCritical,
            timeVerb = "Reported",
            emptyLabel = "The glasses didn't report a location"
        )

        if (error != null) {
            Spacer(Modifier.height(Dimens.ItemGap))
            Text(error, style = MaterialTheme.typography.bodyMedium, color = Danger)
        }

        Spacer(Modifier.height(Dimens.SectionGap))
        PrimaryButton("Message $firstName", onClick = onMessage, icon = Icons.AutoMirrored.Filled.Message)
        when (alert.status) {
            "active" -> {
                Spacer(Modifier.height(Dimens.ItemGap))
                SecondaryButton("I'm handling this", onClick = onAcknowledge, enabled = !updating, icon = Icons.Default.CheckCircle)
            }
            "acknowledged" -> {
                Spacer(Modifier.height(Dimens.ItemGap))
                SecondaryButton("Mark as resolved", onClick = onResolve, enabled = !updating, icon = Icons.Default.CheckCircle)
            }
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

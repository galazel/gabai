package com.example.myapplication.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.ui.rememberLoader
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import com.example.myapplication.ui.tr

@Composable
fun SmartGlassesConnectedScreen(
    personId: Int,
    onContinueToProfile: () -> Unit,
    onGoToDashboard: () -> Unit
) {
    val person = rememberLoader(personId) { RetrofitClient.api.getPerson(personId) }.data
    Column(
        Modifier
            .fillMaxSize()
            .background(Canvas)
            .systemBarsPadding()
            .padding(horizontal = Dimens.ScreenPadding),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                Modifier.size(104.dp).border(4.dp, Brand, CircleShape).padding(10.dp).clip(CircleShape).background(Brand),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
            }

            Spacer(Modifier.height(Dimens.SectionGap))
            Text(tr("Smart Glasses Connected!"), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                if (person != null) tr("{0}'s smart glasses are now paired with GABAI.", person.fullName)
                else tr("Your smart glasses have been successfully paired with GABAI."),
                style = MaterialTheme.typography.bodyLarge,
                color = InkMuted,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(32.dp))

            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Default.Visibility)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(person?.device?.deviceCode ?: tr("Smart glasses"), style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (person?.device?.isOnline == true) tr("Online now") else tr("Waiting for the glasses to check in"),
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                    }
                    StatusPill(tr("Paired"), Tone.Success)
                }
            }
        }

        PrimaryButton(tr("Continue to Person Profile"), onClick = onContinueToProfile)
        Spacer(Modifier.height(Dimens.ItemGap))
        SecondaryButton(tr("Go to Dashboard"), onClick = onGoToDashboard)
        Spacer(Modifier.height(Dimens.SectionGap))
    }
}

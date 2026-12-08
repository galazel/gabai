package com.example.myapplication.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*

private val faqs = listOf(
    "How do I pair smart glasses?" to
        "Go to Home, tap “Add person”, fill in their details, then scan the code printed on the glasses.",
    "How do I follow a trip live?" to
        "Open a person's profile, tap Planned trips, then choose the trip you want to follow on the map.",
    "What should I do when I get an Emergency SOS?" to
        "Open the alert to see the photo and location, message them, and contact local emergency services if needed.",
    "Why does a device show Offline?" to
        "The glasses may be switched off, out of battery, or without an internet connection."
)

@Composable
fun HelpScreen() {
    AppScaffold(title = "Help & support") { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = Dimens.ScreenPadding, end = Dimens.ScreenPadding, bottom = Dimens.SectionGap),
            verticalArrangement = Arrangement.spacedBy(Dimens.ItemGap)
        ) {
            item {
                Text("Frequently asked questions", style = MaterialTheme.typography.bodyMedium, color = InkMuted)
            }
            items(faqs) { (question, answer) ->
                var open by rememberSaveable { mutableStateOf(false) }
                AppCard(onClick = { open = !open }, modifier = Modifier.animateContentSize()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(question, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Icon(
                            if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (open) "Collapse" else "Expand",
                            tint = InkSubtle
                        )
                    }
                    if (open) {
                        Spacer(Modifier.height(8.dp))
                        Text(answer, style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                    }
                }
            }
        }
    }
}

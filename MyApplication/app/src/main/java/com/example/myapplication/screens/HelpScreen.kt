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
import com.example.myapplication.ui.tr

private val faqs get() = listOf(
    tr("How do I pair smart glasses?") to
        tr("Tap the + button at the bottom, fill in their details, then scan the code printed on the glasses."),
    tr("How do I follow a trip live?") to
        tr("Open a person's profile, tap Trips, then choose the trip you want to follow on the map."),
    tr("What should I do when I get an emergency alert?") to
        tr("Open the alert to see the photo and location, then tap “I'm handling this” so other guardians know. If someone is hurt or in danger, call 911."),
    tr("How do I stop the alarm?") to
        tr("Open the alert. The alarm also stops on every guardian's phone when one of you taps “I'm handling this”."),
    tr("How do I know they heard my message?") to
        tr("Under your message it says “Heard” with the time once the glasses have read it aloud. Until then it says “Not heard yet”."),
    tr("What can they ask the glasses?") to
        tr("What is in front of them, to read a label or a sign, how much money they hold, where they are, the weather, reminders, and to send you a message."),
    tr("What is walking mode?") to
        tr("When they say “start walking mode”, the glasses look ahead every few seconds and warn about holes, steps, vehicles and poles. It turns itself off after 15 minutes."),
    tr("Can the glasses be wrong?") to
        tr("Yes. The AI can miss things or make mistakes. The glasses never say that a road is safe to cross. They help, but don't replace a cane or a companion."),
    tr("Can they use the glasses to cheat in an exam?") to
        tr("No. During an exam the camera is off and the AI doesn't answer questions about it. It works again when they say “my exam is finished”, or after 2 hours. Homework is fine."),
    tr("What does the AI refuse?") to
        tr("Looking at people who are undressed, spying on someone, reading other people's phones or passwords, and explaining how to hurt someone. If they say they want to hurt themselves, you get an emergency alert and they hear the crisis hotline 1553."),
    tr("How do messages reach the glasses?") to
        tr("The glasses say they have a message from you and ask whether to read it. The wearer can answer by voice, and you get a notification."),
    tr("Why am I not getting notifications?") to
        tr("Allow notifications for GABAI in your phone's Settings, and set its battery use to Unrestricted so alerts arrive with the screen off."),
    tr("The app can't reach the server. What should I check?") to
        tr("The phone and the GABAI server must be on the same Wi-Fi. On Android 17 and later, also allow Nearby devices or local network access for GABAI in Settings."),
    tr("Why does a device show Offline?") to
        tr("The glasses may be switched off, out of battery, or without an internet connection.")
)

@Composable
fun HelpScreen() {
    AppScaffold(title = tr("Help & support")) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = Dimens.ScreenPadding, end = Dimens.ScreenPadding, bottom = Dimens.SectionGap),
            verticalArrangement = Arrangement.spacedBy(Dimens.ItemGap)
        ) {
            item {
                Text(tr("Frequently asked questions"), style = MaterialTheme.typography.bodyMedium, color = InkMuted)
            }
            items(faqs) { (question, answer) ->
                var open by rememberSaveable { mutableStateOf(false) }
                AppCard(onClick = { open = !open }, modifier = Modifier.animateContentSize()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(question, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Icon(
                            if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (open) tr("Collapse") else tr("Expand"),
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

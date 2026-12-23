package com.example.myapplication.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.theme.*
import com.example.myapplication.ui.tr

/** A form field for a real place: tapping it opens the place search instead of the keyboard. */
@Composable
fun PlaceField(
    label: String,
    text: String,
    pinned: Boolean,
    placeholder: String,
    onClick: () -> Unit,
    detail: String? = null,
    error: String? = null,
    maxLines: Int = 1,
) {
    FieldLabel(label)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(Surface)
            .border(1.dp, if (error != null) Danger else Line, MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClickLabel = tr("Search for a place"), onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (pinned) Icons.Default.Place else Icons.Default.Search, contentDescription = null,
            tint = if (pinned) Danger else InkSubtle, modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (text.isBlank()) {
                Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = InkSubtle)
            } else {
                Text(text, style = MaterialTheme.typography.bodyLarge, color = Ink, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
                if (detail != null) {
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = InkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    if (error != null) {
        Text(error, style = MaterialTheme.typography.bodySmall, color = Danger, modifier = Modifier.padding(start = 14.dp, top = 4.dp))
    }
}

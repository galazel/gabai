package com.example.myapplication.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.AppLanguage
import com.example.myapplication.ui.Language
import com.example.myapplication.ui.theme.*

/** A form field where one of [options] is picked from a menu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> ChoiceField(
    label: String,
    selected: T,
    options: List<T>,
    onSelect: (T) -> Unit,
    text: (T) -> String,
    supportingText: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        FieldLabel(label)
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = text(selected),
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                shape = MaterialTheme.shapes.small,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Brand,
                    unfocusedBorderColor = Line,
                    focusedContainerColor = Surface,
                    unfocusedContainerColor = Surface
                ),
                textStyle = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(text(option), style = MaterialTheme.typography.bodyLarge) },
                        onClick = {
                            expanded = false
                            onSelect(option)
                        }
                    )
                }
            }
        }
        if (supportingText != null) {
            Spacer(Modifier.height(4.dp))
            Text(supportingText, style = MaterialTheme.typography.bodySmall, color = InkMuted)
        }
    }
}

/** A small button with the app's language, for before there is an account. */
@Composable
fun LanguageButton(onSelect: (AppLanguage) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box(modifier) {
        TextButton(onClick = { expanded = true }) {
            Icon(Icons.Default.Language, contentDescription = null, tint = Brand, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(Language.current.label, style = MaterialTheme.typography.labelLarge, color = Brand)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            AppLanguage.entries.forEach { language ->
                DropdownMenuItem(
                    text = { Text(language.label, style = MaterialTheme.typography.bodyLarge) },
                    trailingIcon = { if (language == Language.current) Icon(Icons.Default.Check, contentDescription = null, tint = Brand) },
                    onClick = {
                        expanded = false
                        onSelect(language)
                    }
                )
            }
        }
    }
}

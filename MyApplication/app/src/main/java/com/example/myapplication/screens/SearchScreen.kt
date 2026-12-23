package com.example.myapplication.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.ui.LoadContent
import com.example.myapplication.ui.rememberLoader
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import com.example.myapplication.ui.tr

/** Search tab: filter the people you monitor by name, relationship or location. */
@Composable
fun SearchScreen(onOpenPerson: (Int) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val loader = rememberLoader { RetrofitClient.api.getPersons() }
    val people = loader.data.orEmpty()
    val results = remember(query, people) {
        val q = query.trim()
        if (q.isEmpty()) people
        else people.filter {
            it.fullName.contains(q, true) || tr(it.relationship).contains(q, true) || it.relationship.contains(q, true) ||
                it.address.contains(q, true) || it.device?.lastLocation?.contains(q, true) == true
        }
    }

    AppScaffold(title = tr("Search")) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = Dimens.ScreenPadding)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(tr("Search by name, relationship or place")) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = InkSubtle) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = tr("Clear search"), tint = InkSubtle)
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Brand,
                    unfocusedBorderColor = Line,
                    focusedContainerColor = Surface,
                    unfocusedContainerColor = Surface,
                    focusedPlaceholderColor = InkSubtle,
                    unfocusedPlaceholderColor = InkSubtle,
                    cursorColor = Brand
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(Dimens.FieldGap))

            LoadContent(loader) { _ ->
            if (results.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    IconBadge(Icons.Default.Search, tone = Tone.Neutral, size = 56.dp)
                    Spacer(Modifier.height(Dimens.ItemGap))
                    Text(
                        if (people.isEmpty()) tr("No one to search yet") else tr("No matches for “{0}”", query.trim()),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        if (people.isEmpty()) tr("Add a child from the + button first.") else tr("Try a different name or place."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = Dimens.SectionGap),
                    verticalArrangement = Arrangement.spacedBy(Dimens.ItemGap)
                ) {
                    items(results, key = { it.id }) { person ->
                        PersonCard(person, onClick = { onOpenPerson(person.id) })
                    }
                }
            }
            }
        }
    }
}

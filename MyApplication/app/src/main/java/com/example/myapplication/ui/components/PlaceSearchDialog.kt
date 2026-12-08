package com.example.myapplication.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.myapplication.ui.PlaceSearch
import com.example.myapplication.ui.PlaceSuggestion
import com.example.myapplication.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen place search, like the destination search in ride and delivery apps:
 * type a name, results appear as you type, tap one to choose it.
 * "Choose on map" stays at the bottom for places search can't find.
 */
@Composable
fun PlaceSearchDialog(
    initialQuery: String,
    onDismiss: () -> Unit,
    onPicked: (PickedPlace) -> Unit,
    onUseMap: (query: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val placeSearch = remember { PlaceSearch(context) }
    val focusRequester = remember { FocusRequester() }
    var query by remember { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<PlaceSuggestion>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var resolving by remember { mutableStateOf<PlaceSuggestion?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    // Search a moment after the user stops typing.
    LaunchedEffect(query) {
        error = null
        val q = query.trim()
        if (q.length < 2) {
            results = emptyList()
            searched = false
            searching = false
            return@LaunchedEffect
        }
        delay(300)
        searching = true
        results = placeSearch.search(q)
        searching = false
        searched = true
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    fun choose(s: PlaceSuggestion) {
        if (resolving != null) return
        resolving = s
        scope.launch {
            val r = placeSearch.resolve(s)
            resolving = null
            val point = r.point
            if (point == null) {
                error = "Couldn't get the location of ${s.name}. Try another result or choose on the map."
            } else {
                onPicked(PickedPlace(point, listOfNotNull(s.name, s.address).joinToString(", ")))
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Surface)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .imePadding()
        ) {
            // Back + search box.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Ink)
                }
                TextField(
                    value = query,
                    onValueChange = { query = it.take(100) },
                    placeholder = { Text("Search a place, e.g. UCLM") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Canvas,
                        unfocusedContainerColor = Canvas,
                        focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Search
                    ),
                    trailingIcon = {
                        when {
                            searching -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            query.isNotEmpty() -> IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Cancel, contentDescription = "Clear", tint = InkSubtle)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f).padding(end = 8.dp).focusRequester(focusRequester)
                )
            }
            HorizontalDivider(color = Line)

            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                error?.let { msg ->
                    item { Hint(msg, color = Danger) }
                }
                if (searched && results.isEmpty() && !searching) {
                    item { Hint("No places found for \"${query.trim()}\". Check the spelling, or choose it on the map.") }
                }
                if (!searched && query.trim().length < 2) {
                    item { Hint("Type the name of a school, building, street or barangay.") }
                }
                items(results, key = { it.placeId ?: (it.name + it.address) }) { s ->
                    ResultRow(s, loading = resolving == s, onClick = { choose(s) })
                }
            }

            HorizontalDivider(color = Line)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onUseMap(query) }
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Map, contentDescription = null, tint = Brand)
                Spacer(Modifier.width(16.dp))
                Text("Choose on map", style = MaterialTheme.typography.titleSmall, color = Brand)
            }
        }
    }
}

@Composable
private fun ResultRow(s: PlaceSuggestion, loading: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(Icons.Outlined.Place, contentDescription = null, tint = InkMuted, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                s.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Ink,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            s.address?.takeIf { it != s.name }?.let {
                Text(
                    it, style = MaterialTheme.typography.bodyMedium, color = InkMuted,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun Hint(text: String, color: androidx.compose.ui.graphics.Color = InkMuted) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.padding(20.dp))
}

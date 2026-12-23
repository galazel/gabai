package com.example.myapplication.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.text.SimpleDateFormat
import java.util.*

// ---------------------------------------------------------------------------------------------
// Loading data from the API
// ---------------------------------------------------------------------------------------------

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val data: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

/** Holds the result of an API call and can re-run it (pull to refresh, retry, polling). */
class Loader<T>(private val scope: CoroutineScope, private val block: suspend () -> T) {
    var state by mutableStateOf<Load<T>>(Load.Loading)
        private set
    var refreshing by mutableStateOf(false)
        private set

    private var failures by mutableIntStateOf(0)
    private var loadedAt = 0L

    val data: T? get() = (state as? Load.Ready<T>)?.data

    /** When the data shown was loaded, if newer data can't be had; null while it is up to date. */
    val outdatedSince: Date? get() = if (failures >= 2 && state is Load.Ready) Date(loadedAt) else null

    /** [silent] keeps showing current data while refreshing, and keeps it if the refresh fails. */
    fun reload(silent: Boolean = false) {
        scope.launch { load(silent) }
    }

    suspend fun load(silent: Boolean = false) {
        val hadData = state is Load.Ready
        if (!hadData) state = Load.Loading
        refreshing = hadData && !silent
        try {
            state = Load.Ready(block())
            failures = 0
            loadedAt = System.currentTimeMillis()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // One lost request is nothing; a refresh the user asked for counts at once.
            failures += if (silent) 1 else 2
            if (!hadData) state = Load.Failed(friendlyError(e))
        } finally {
            refreshing = false
        }
    }

    /** Lets a screen update the shown data directly after a successful save. */
    fun set(value: T) {
        state = Load.Ready(value)
        loadedAt = System.currentTimeMillis()
    }
}

/** Starts loading when the screen opens (and again whenever [keys] change). */
@Composable
fun <T> rememberLoader(vararg keys: Any?, block: suspend () -> T): Loader<T> {
    val scope = rememberCoroutineScope()
    val loader = remember(*keys) { Loader(scope, block) }
    LaunchedEffect(loader) { loader.load() }
    return loader
}

/** Shows a spinner, an error with Retry, or [content] once the data has loaded. */
@Composable
fun <T> LoadContent(
    loader: Loader<T>,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
    when (val s = loader.state) {
        is Load.Loading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Brand)
        }
        is Load.Failed -> EmptyState(
            icon = Icons.Default.CloudOff,
            title = tr("Couldn't load this"),
            message = s.message,
            actionLabel = tr("Try again"),
            onAction = { loader.reload() },
            modifier = modifier
        )
        is Load.Ready -> content(s.data)
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconBadge(icon, tone = Tone.Neutral, size = 64.dp)
        Spacer(Modifier.height(Dimens.FieldGap))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = InkMuted, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(Dimens.SectionGap))
            PrimaryButton(actionLabel, onClick = onAction, modifier = Modifier.widthIn(max = 240.dp))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Errors
// ---------------------------------------------------------------------------------------------

/** Turns any API failure into a sentence a parent can act on. Uses the server's message when it sends one. */
fun friendlyError(e: Throwable): String = when (e) {
    is HttpException -> serverDetail(e)?.let { tr(it) } ?: when (e.code()) {
        401 -> tr("Your session has ended. Please sign in again.")
        403 -> tr("You don't have access to this.")
        404 -> tr("This item no longer exists.")
        409 -> tr("This conflicts with existing data.")
        422 -> tr("Some details look invalid. Please check and try again.")
        else -> tr("Something went wrong on our side ({0}). Please try again.", e.code())
    }
    is java.net.SocketTimeoutException, is java.net.ConnectException, is java.net.UnknownHostException ->
        tr("Can't reach the server. Check your internet connection and try again.")
    else -> e.localizedMessage ?: tr("Something went wrong. Please try again.")
}

private fun serverDetail(e: HttpException): String? = try {
    val body = e.response()?.errorBody()?.string() ?: return null
    val detail = JsonParser.parseString(body).asJsonObject.get("detail")
    when {
        detail == null -> null
        detail.isJsonPrimitive -> detail.asString
        detail.isJsonArray && detail.asJsonArray.size() > 0 ->
            detail.asJsonArray[0].asJsonObject.get("msg")?.asString?.removePrefix("Value error, ")
        else -> null
    }
} catch (_: Exception) {
    null
}

// ---------------------------------------------------------------------------------------------
// Dates
// ---------------------------------------------------------------------------------------------

/** Parses the server's ISO-8601 timestamps (e.g. 2026-12-08T10:42:05.123456Z or +00:00). */
fun parseServerTime(iso: String?): Date? {
    if (iso.isNullOrBlank()) return null
    return try {
        var s = iso.trim().replace("Z", "+00:00")
        // Drop fractional seconds; SimpleDateFormat can't handle microseconds.
        s = s.replace(Regex("\\.\\d+"), "")
        if (!Regex("[+-]\\d{2}:\\d{2}$").containsMatchIn(s)) s += "+00:00"
        s = s.substring(0, s.length - 3) + s.takeLast(2) // +00:00 -> +0000
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).parse(s)
    } catch (_: Exception) {
        null
    }
}

/** "Today, 10:42 AM", "Yesterday, 7:50 AM" or "Dec 8, 10:42 AM". */
fun formatServerTime(iso: String?): String {
    val date = parseServerTime(iso) ?: return ""
    val time = SimpleDateFormat("h:mm a", Language.locale).format(date)
    val then = Calendar.getInstance().apply { this.time = date }
    val today = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    fun Calendar.sameDay(o: Calendar) = get(Calendar.YEAR) == o.get(Calendar.YEAR) && get(Calendar.DAY_OF_YEAR) == o.get(Calendar.DAY_OF_YEAR)
    return when {
        then.sameDay(today) -> tr("Today, {0}", time)
        then.sameDay(yesterday) -> tr("Yesterday, {0}", time)
        else -> SimpleDateFormat("MMM d, h:mm a", Language.locale).format(date)
    }
}

/** For the middle of a sentence: "Arrived today, 10:42 AM". */
fun String.midSentence(): String =
    if (Regex("[^,]+, .+").matches(this) && !first().isDigit() && listOf(tr("Today, {0}"), tr("Yesterday, {0}")).any { startsWith(tr(it).substringBefore(',')) })
        replaceFirstChar { it.lowercase() } else this

/** "just now", "5 min ago", "2 h ago", or the date. */
fun formatAgo(iso: String?): String {
    val date = parseServerTime(iso) ?: return tr("never")
    val minutes = (System.currentTimeMillis() - date.time) / 60_000
    return when {
        minutes < 1 -> tr("just now")
        minutes < 60 -> tr("{0} min ago", minutes)
        minutes < 24 * 60 -> tr("{0} h ago", minutes / 60)
        else -> formatServerTime(iso)
    }
}

/** "45 s", "18 min", "1 h 5 min". */
fun formatDuration(seconds: Int): String = when {
    seconds < 60 -> tr("{0} s", seconds)
    seconds < 3600 -> tr("{0} min", (seconds + 30) / 60)
    else -> {
        val m = (seconds + 30) / 60
        if (m % 60 == 0) tr("{0} h", m / 60) else tr("{0} h {1} min", m / 60, m % 60)
    }
}

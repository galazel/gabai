package com.example.myapplication.ui

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.api_service.SessionManager
import com.example.myapplication.models.AlertDto
import com.example.myapplication.models.ProfileUpdate
import com.example.myapplication.notifications.AlertWatchService
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/** The languages of the app and of the glasses. [code] is what the server knows them by. */
enum class AppLanguage(val code: String, val label: String) {
    English("en", "English"), Tagalog("fil", "Tagalog"), Bisaya("ceb", "Bisaya");

    companion object {
        fun from(code: String?): AppLanguage? = entries.firstOrNull { it.code == code }
    }
}

/** The language the app is shown in. Screens change by themselves when it does. */
object Language {
    private const val PREFS = "gabai_settings"     // not in the session, so signing out keeps it
    private const val KEY = "language"

    var current by mutableStateOf(AppLanguage.English)
        private set

    /** For dates. Android has no reliable Bisaya month names, and the Tagalog ones are nearly the same. */
    val locale: Locale
        get() = if (current == AppLanguage.English) Locale.getDefault() else Locale("fil", "PH")

    private fun chosen(context: Context): AppLanguage? =
        AppLanguage.from(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    /** The language chosen before, or else the phone's own. */
    fun init(context: Context) {
        current = chosen(context) ?: when (Locale.getDefault().language) {
            "fil", "tl" -> AppLanguage.Tagalog
            "ceb" -> AppLanguage.Bisaya
            else -> AppLanguage.English
        }
    }

    fun choose(context: Context, language: AppLanguage) {
        current = language
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, language.code).apply()
        AlertWatchService.start(context)     // its notification is in this language too
    }

    /**
     * Keeps the account in the same language, which the AI uses to explain an alert. On a phone where
     * nobody chose one yet, the account's language is taken over instead.
     */
    suspend fun sync(context: Context) {
        if (!SessionManager.isLoggedIn(context)) return
        try {
            val saved = AppLanguage.from(RetrofitClient.api.getProfile().language) ?: return
            val here = chosen(context)
            if (here == null) {
                if (saved != AppLanguage.English) choose(context, saved)
                else if (current != saved) RetrofitClient.api.updateProfile(ProfileUpdate(language = current.code))
            } else if (here != saved) {
                RetrofitClient.api.updateProfile(ProfileUpdate(language = here.code))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Language", "Not saved to the account yet: ${e.message}")
        }
    }
}

/** [text] in the app's language, with {0}, {1}... replaced by [values]. */
fun tr(text: String, vararg values: Any?): String {
    val language = Language.current
    val found = if (language == AppLanguage.English) null else TRANSLATIONS[text]
    var shown = found?.let { if (language == AppLanguage.Tagalog) it.first else it.second } ?: text
    values.forEachIndexed { i, value -> shown = shown.replace("{$i}", value.toString()) }
    return shown
}

/** The server writes these in English; what the wearer said themselves stays as it is. */
val AlertDto.shownTitle: String get() = tr(title)

val AlertDto.shownDescription: String?
    get() {
        val text = description ?: return null
        for (pattern in listOf("{0} asked the glasses for help: {1}", "{0} asked you to call.")) {
            val match = Regex(Regex.escape(pattern).replace("{0}", "\\E(.+?)\\Q").replace("{1}", "\\E(.*)\\Q"), RegexOption.DOT_MATCHES_ALL)
                .matchEntire(text) ?: continue
            return tr(pattern, *match.groupValues.drop(1).toTypedArray())
        }
        return tr(text)
    }

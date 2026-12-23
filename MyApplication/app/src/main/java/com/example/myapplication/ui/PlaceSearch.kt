package com.example.myapplication.ui

import android.content.Context
import android.content.pm.PackageManager
import com.example.myapplication.models.GeoPoint
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.tasks.Task
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.model.RectangularBounds
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.FindAutocompletePredictionsRequest
import com.google.android.libraries.places.api.net.PlacesClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** One search result: a name, a short address and (once known) where it is. */
data class PlaceSuggestion(
    val name: String,
    val address: String?,
    val point: GeoPoint? = null,
    val placeId: String? = null,
    /** [name] is only what the user typed; the map may have found somewhere else. */
    val nameIsTyped: Boolean = false,
)

/**
 * Searches places as the user types, like the Google Maps search box.
 *
 * Uses Google Places Autocomplete when the Maps key allows it (Places API enabled), else falls
 * back to the phone's geocoder. Results are biased to Metro Cebu and limited to the Philippines.
 */
class PlaceSearch(private val context: Context) {
    private var places: PlacesClient? = null
    private var placesFailed = false
    private var session = AutocompleteSessionToken.newInstance()

    private fun client(): PlacesClient? {
        if (placesFailed) return null
        places?.let { return it }
        val key = runCatching {
            context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
                .metaData?.getString("com.google.android.geo.API_KEY")
        }.getOrNull()
        if (key.isNullOrBlank()) {
            placesFailed = true
            return null
        }
        if (!Places.isInitialized()) Places.initializeWithNewPlacesApiEnabled(context.applicationContext, key)
        return Places.createClient(context).also { places = it }
    }

    suspend fun search(query: String): List<PlaceSuggestion> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        client()?.let { c ->
            val request = FindAutocompletePredictionsRequest.builder()
                .setQuery(q)
                .setCountries("PH")
                .setLocationBias(RectangularBounds.newInstance(LatLng(10.15, 123.75), LatLng(10.50, 124.10)))
                .setSessionToken(session)
                .build()
            val task = c.findAutocompletePredictions(request)
            val result = task.awaitOrNull()
            if (result != null) {
                android.util.Log.d(TAG, "Places: ${result.autocompletePredictions.size} results for \"$q\"")
                return result.autocompletePredictions.take(8).map {
                    PlaceSuggestion(
                        name = it.getPrimaryText(null).toString(),
                        address = it.getSecondaryText(null).toString().ifBlank { null },
                        placeId = it.placeId,
                    )
                }
            }
            // e.g. Places API not enabled for this key: use the geocoder from now on.
            android.util.Log.w(TAG, "Places search unavailable, using the geocoder: ${task.exception?.message}")
            placesFailed = true
        }
        return geocodeAll(q)
    }

    /** Fills in the coordinates of a suggestion picked from the list. */
    suspend fun resolve(suggestion: PlaceSuggestion): PlaceSuggestion {
        if (suggestion.point != null) return suggestion
        val id = suggestion.placeId ?: return suggestion
        val c = client() ?: return suggestion
        @Suppress("DEPRECATION")
        val request = FetchPlaceRequest.builder(id, listOf(Place.Field.LAT_LNG)).setSessionToken(session).build()
        val place = c.fetchPlace(request).awaitOrNull()?.place
        session = AutocompleteSessionToken.newInstance() // a pick ends the search session
        @Suppress("DEPRECATION")
        val latLng = place?.latLng
        return if (latLng != null) suggestion.copy(point = GeoPoint(latLng.latitude, latLng.longitude))
        else suggestion.copy(point = geocode(context, listOfNotNull(suggestion.name, suggestion.address).joinToString(", ")))
    }

    private suspend fun geocodeAll(q: String): List<PlaceSuggestion> = withContext(Dispatchers.IO) {
        android.util.Log.d(TAG, "Geocoder search for \"$q\"")
        if (!android.location.Geocoder.isPresent()) return@withContext emptyList()
        try {
            @Suppress("DEPRECATION")
            android.location.Geocoder(context, java.util.Locale.getDefault())
                .getFromLocationName(q, 8, 4.5, 116.0, 21.5, 127.0).orEmpty()
                .map { a ->
                    val line = a.getAddressLine(0)
                    // The geocoder often names the road; keep the place the user typed instead.
                    val found = a.featureName
                        ?.takeIf { !it.contains('+') && it.any(Char::isLetter) && sharesWord(it, q) }
                    PlaceSuggestion(
                        name = found ?: q.split(' ').filter { it.isNotBlank() }
                                .joinToString(" ") { w -> w.replaceFirstChar { c -> c.uppercaseChar() } },
                        address = line,
                        point = GeoPoint(a.latitude, a.longitude),
                        nameIsTyped = found == null,
                    )
                }
                .distinctBy { it.address }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

private const val TAG = "PlaceSearch"

private fun sharesWord(a: String, b: String): Boolean {
    val words = b.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 2 }.toSet()
    return a.lowercase().split(Regex("[^a-z0-9]+")).any { it in words }
}

private suspend fun <T> Task<T>.awaitOrNull(): T? = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        cont.resume(if (task.isSuccessful) task.result else null)
    }
}

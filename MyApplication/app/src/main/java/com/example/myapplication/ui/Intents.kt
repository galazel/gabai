package com.example.myapplication.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Opens the phone's SMS app with a new message to [number]. */
fun openMessage(context: Context, number: String) {
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${number.filter { it.isDigit() || it == '+' }}"))
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, tr("No messaging app found"), Toast.LENGTH_SHORT).show()
    }
}

/** Opens the phone's dialler with [number] typed in; the person still has to press call. */
fun openDialler(context: Context, number: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, tr("This device can't make calls. Dial {0} on a phone.", number), Toast.LENGTH_LONG).show()
    }
}

/**
 * Opens turn-by-turn directions to a point in Google Maps, or any maps app if Google Maps
 * isn't installed.
 */
fun openDirections(context: Context, latitude: Double, longitude: Double, label: String) {
    val google = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$latitude,$longitude"))
        .setPackage("com.google.android.apps.maps")
    val any = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude(${Uri.encode(label)})"))
    for (intent in listOf(google, any)) {
        try {
            context.startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
        }
    }
    Toast.makeText(context, tr("No maps app found"), Toast.LENGTH_SHORT).show()
}

/**
 * Looks up an address or place name with the phone's geocoder, biased to the Philippines.
 * Returns null when nothing is found or there is no network; never throws.
 */
suspend fun geocode(context: Context, query: String): com.example.myapplication.models.GeoPoint? =
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (!android.location.Geocoder.isPresent()) return@withContext null
        try {
            val geocoder = android.location.Geocoder(context, java.util.Locale.getDefault())
            @Suppress("DEPRECATION") // the callback API needs API 33; this runs off the main thread
            val hit = geocoder.getFromLocationName(query, 1, 4.5, 116.0, 21.5, 127.0)?.firstOrNull()
                ?: @Suppress("DEPRECATION") geocoder.getFromLocationName(query, 1)?.firstOrNull()
            hit?.let { com.example.myapplication.models.GeoPoint(it.latitude, it.longitude) }
        } catch (_: Exception) {
            null
        }
    }

/** A short address for a point ("A.C. Cortes Ave, Mandaue City"), or null. Never throws. */
suspend fun reverseGeocode(context: Context, latitude: Double, longitude: Double): String? =
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (!android.location.Geocoder.isPresent()) return@withContext null
        try {
            @Suppress("DEPRECATION")
            val a = android.location.Geocoder(context, java.util.Locale.getDefault())
                .getFromLocation(latitude, longitude, 1)?.firstOrNull() ?: return@withContext null
            listOfNotNull(
                a.featureName?.takeIf { it != a.thoroughfare && !it.contains('+') }, // skip plus codes
                a.thoroughfare, a.locality
            ).distinct().joinToString(", ").ifBlank { a.getAddressLine(0) }
        } catch (_: Exception) {
            null
        }
    }

package com.example.navigation

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.location.Location
import android.net.Uri
import android.os.Build
import android.util.Log
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val LOC_TAG = "LocationPlacesService"

data class LocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val addressText: String
)

data class NearbyPlace(
    val name: String,
    val category: String,
    val latitude: Double,
    val longitude: Double,
    val distanceMeters: Int,
    val address: String
)

class LocationAndPlacesService(context: Context) {

    private val appContext = context.applicationContext
    private val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(): Result<LocationSnapshot> {
        return try {
            val tokenSource = CancellationTokenSource()
            val location: Location? = try {
                fusedClient.getCurrentLocation(
                    Priority.PRIORITY_HIGH_ACCURACY,
                    tokenSource.token
                ).await()
            } catch (_: Exception) {
                null
            } ?: fusedClient.lastLocation.await()

            if (location == null) {
                return Result.failure(
                    IllegalStateException("GPS location is currently unavailable. Please enable location services outdoors or near a window.")
                )
            }
            val address = reverseGeocode(location.latitude, location.longitude)
            Result.success(
                LocationSnapshot(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    addressText = address
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(LOC_TAG, "Location lookup failed", e)
            Result.failure(e)
        }
    }

    private suspend fun reverseGeocode(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        try {
            if (!Geocoder.isPresent()) {
                return@withContext formatCoords(lat, lon)
            }
            val geocoder = Geocoder(appContext, Locale.getDefault())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(lat, lon, 1) { addresses ->
                        val line = addresses.firstOrNull()?.getAddressLine(0)
                        if (cont.isActive) cont.resume(line ?: formatCoords(lat, lon))
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val list = geocoder.getFromLocation(lat, lon, 1)
                list?.firstOrNull()?.getAddressLine(0) ?: formatCoords(lat, lon)
            }
        } catch (e: Exception) {
            Log.w(LOC_TAG, "Reverse geocode fallback: ${e.message}")
            formatCoords(lat, lon)
        }
    }

    /**
     * Queries live OpenStreetMap Overpass API for real nearby hospitals, pharmacies, or bus stations.
     */
    suspend fun searchNearbyPlaces(
        lat: Double,
        lon: Double,
        category: String // "hospital", "pharmacy", "bus_station"
    ): Result<List<NearbyPlace>> = withContext(Dispatchers.IO) {
        try {
            val amenityTag = when (category.lowercase()) {
                "pharmacy", "chemist", "medical" -> "pharmacy"
                "bus", "bus_station", "bus stand" -> "bus_station"
                else -> "hospital"
            }
            val radiusMeters = 5000
            val query = """
                [out:json][timeout:12];
                (
                  node["amenity"="$amenityTag"](around:$radiusMeters,$lat,$lon);
                  way["amenity"="$amenityTag"](around:$radiusMeters,$lat,$lon);
                );
                out center 12;
            """.trimIndent()

            val body = FormBody.Builder().add("data", query).build()
            val req = Request.Builder()
                .url("https://overpass-api.de/api/interpreter")
                .header("User-Agent", "TrinetraAssistiveAndroid/1.0")
                .post(body)
                .build()

            httpClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Nearby place search returned HTTP ${response.code}.")
                    )
                }
                val raw = response.body?.string().orEmpty()
                val root = JSONObject(raw)
                val elements = root.optJSONArray("elements")
                val places = mutableListOf<NearbyPlace>()
                if (elements != null) {
                    for (i in 0 until elements.length()) {
                        val el = elements.optJSONObject(i) ?: continue
                        val tags = el.optJSONObject("tags") ?: continue
                        val name = tags.optString("name", "").trim()
                        if (name.isBlank()) continue
                        val center = el.optJSONObject("center")
                        val pLat = center?.optDouble("lat", Double.NaN)
                            ?: el.optDouble("lat", Double.NaN)
                        val pLon = center?.optDouble("lon", Double.NaN)
                            ?: el.optDouble("lon", Double.NaN)
                        if (pLat.isNaN() || pLon.isNaN()) continue
                        val dist = haversineMeters(lat, lon, pLat, pLon)
                        val street = tags.optString("addr:street", "").trim()
                        val city = tags.optString("addr:city", "").trim()
                        val addr = listOf(street, city).filter { it.isNotBlank() }.joinToString(", ")
                            .ifBlank { "Approximately ${formatDistance(dist)} away" }
                        places.add(
                            NearbyPlace(
                                name = name,
                                category = amenityTag,
                                latitude = pLat,
                                longitude = pLon,
                                distanceMeters = dist,
                                address = addr
                            )
                        )
                    }
                }
                Result.success(places.distinctBy { it.name.lowercase() }.sortedBy { it.distanceMeters }.take(8))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(LOC_TAG, "Overpass nearby search failed", e)
            Result.failure(e)
        }
    }

    fun launchTurnByTurnNavigation(context: Context, destinationQuery: String): Boolean {
        return try {
            val encoded = Uri.encode(destinationQuery)
            val gmmIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("google.navigation:q=$encoded&mode=w")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (gmmIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(gmmIntent)
                true
            } else {
                val geoIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("geo:0,0?q=$encoded")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(geoIntent)
                true
            }
        } catch (e: Exception) {
            Log.e(LOC_TAG, "Unable to launch map navigation intent", e)
            false
        }
    }

    fun launchNavigationToCoords(context: Context, lat: Double, lon: Double, label: String): Boolean {
        return try {
            val encodedLabel = Uri.encode(label)
            val intent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("geo:$lat,$lon?q=$lat,$lon($encodedLabel)")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(LOC_TAG, "Unable to launch coordinate navigation", e)
            false
        }
    }

    /**
     * Opens the system phone dialer pre-filled with India's 112 emergency number.
     * Uses ACTION_DIAL (zero-permission, Play Policy compliant).
     */
    fun openEmergencyDialer112(context: Context): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(LOC_TAG, "Unable to open 112 dialer", e)
            false
        }
    }

    fun openSmsComposerForSos(context: Context, phones: List<String>, message: String): Boolean {
        if (phones.isEmpty()) return false
        return try {
            val recipients = phones.joinToString(";")
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$recipients")).apply {
                putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(LOC_TAG, "Unable to open SMS composer", e)
            false
        }
    }

    companion object {
        fun formatCoords(lat: Double, lon: Double): String =
            "Latitude %.4f, Longitude %.4f".format(Locale.US, lat, lon)

        fun formatDistance(meters: Int): String =
            if (meters < 1000) "$meters meters"
            else "%.1f kilometers".format(Locale.US, meters / 1000.0)

        fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Int {
            val r = 6371000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return (r * c).toInt()
        }
    }
}

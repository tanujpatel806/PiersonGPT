package com.example.data.pricing

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

enum class LocationDetectionSource(val label: String) {
    DEVICE_GPS("Device Location"),
    IP_NETWORK("Live Network Location"),
    DEVICE_LOCALE("Device Locale")
}

data class DetectedUserLocation(
    val countryCode: String,
    val city: String?,
    val regionName: String?,
    val source: LocationDetectionSource
) {
    fun displayLabel(countryName: String): String {
        val place = listOfNotNull(city?.takeIf { it.isNotBlank() }, countryName)
            .distinct()
            .joinToString(", ")
        return "$place (${source.label})"
    }
}

/**
 * Resolves the user's real-time country for dynamic currency conversion.
 * Priority:
 * 1) Android Coarse Location + Geocoder (when user grants ACCESS_COARSE_LOCATION)
 * 2) Zero-permission live HTTPS IP geolocation (ipwho.is -> ipapi.co)
 * 3) Device Locale fallback
 */
object LocationCurrencyDetector {
    private const val TAG = "LocationCurrency"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    suspend fun detectLocation(
        context: Context? = null,
        preferDeviceLocation: Boolean = false
    ): DetectedUserLocation = withContext(Dispatchers.IO) {
        if (preferDeviceLocation && context != null) {
            resolveFromDeviceLocation(context)?.let { return@withContext it }
        }

        resolveFromIpWhoIs()?.let { return@withContext it }
        resolveFromIpApi()?.let { return@withContext it }

        val localeCode = DynamicPricingEngine.detectDeviceCountryCode()
        DetectedUserLocation(
            countryCode = localeCode,
            city = null,
            regionName = null,
            source = LocationDetectionSource.DEVICE_LOCALE
        )
    }

    @Suppress("MissingPermission")
    private suspend fun resolveFromDeviceLocation(context: Context): DetectedUserLocation? {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null

        return try {
            val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return null
            val providers = listOf(
                LocationManager.NETWORK_PROVIDER,
                LocationManager.GPS_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            val bestLocation: Location = providers
                .mapNotNull { provider ->
                    try {
                        locationManager.getLastKnownLocation(provider)
                    } catch (_: Exception) {
                        null
                    }
                }
                .maxByOrNull { it.time }
                ?: return null

            if (!Geocoder.isPresent()) return null
            val geocoder = Geocoder(context, Locale.US)
            val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(4_000L) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(
                            bestLocation.latitude,
                            bestLocation.longitude,
                            1
                        ) { addresses ->
                            if (cont.isActive) cont.resume(addresses.firstOrNull())
                        }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(bestLocation.latitude, bestLocation.longitude, 1)?.firstOrNull()
            }

            val code = address?.countryCode?.uppercase(Locale.US)?.takeIf { it.length == 2 }
                ?: return null
            DetectedUserLocation(
                countryCode = code,
                city = address.locality ?: address.subAdminArea,
                regionName = address.adminArea,
                source = LocationDetectionSource.DEVICE_GPS
            )
        } catch (e: Exception) {
            Log.w(TAG, "Device Geocoder location lookup failed: ${e.message}")
            null
        }
    }

    private fun resolveFromIpWhoIs(): DetectedUserLocation? {
        return try {
            val request = Request.Builder()
                .url("https://ipwho.is/")
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                if (!json.optBoolean("success", false)) return null
                val code = json.optString("country_code").uppercase(Locale.US)
                if (code.length != 2) return null
                DetectedUserLocation(
                    countryCode = code,
                    city = json.optString("city").takeIf { it.isNotBlank() },
                    regionName = json.optString("region").takeIf { it.isNotBlank() },
                    source = LocationDetectionSource.IP_NETWORK
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "ipwho.is lookup unavailable: ${e.message}")
            null
        }
    }

    private fun resolveFromIpApi(): DetectedUserLocation? {
        return try {
            val request = Request.Builder()
                .url("https://ipapi.co/json/")
                .header("Accept", "application/json")
                .header("User-Agent", "PiersonGPT-Android/1.0")
                .build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                val code = json.optString("country_code").uppercase(Locale.US)
                if (code.length != 2) return null
                DetectedUserLocation(
                    countryCode = code,
                    city = json.optString("city").takeIf { it.isNotBlank() },
                    regionName = json.optString("region").takeIf { it.isNotBlank() },
                    source = LocationDetectionSource.IP_NETWORK
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "ipapi.co lookup unavailable: ${e.message}")
            null
        }
    }
}

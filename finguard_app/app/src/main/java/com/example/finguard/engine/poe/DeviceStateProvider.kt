package com.example.finguard.engine.poe

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Queries real device state from Android system services.
 *
 * Provides the [DeviceState] snapshot used by POE patterns that need
 * environmental context:
 *  - **PublicWifiBankingPattern (#11)**: needs WiFi encryption status
 *  - **AtmStrangerPattern (#20)**: needs GPS location
 *  - **SimSwapPattern (#10)**: needs active call state
 *  - **ScreenSharingPattern (#6)**: needs active call state
 *
 * ## Permissions
 *  - `ACCESS_WIFI_STATE` — for WiFi security type (declared in manifest)
 *  - `ACCESS_FINE_LOCATION` — for GPS location (runtime permission, optional)
 *  - `READ_PHONE_STATE` — for active call detection (runtime permission, optional)
 *
 * All queries are best-effort: if a permission is denied, the corresponding
 * field in [DeviceState] falls back to a safe default (e.g., isOnPublicWifi = false).
 */
object DeviceStateProvider {

    private const val TAG = "DeviceStateProvider"

    /**
     * Build a [DeviceState] snapshot from current system services.
     *
     * This is a fast, synchronous call (~5ms). Safe to call from any thread.
     */
    fun capture(context: Context): DeviceState {
        return DeviceState(
            isOnPublicWifi = checkPublicWifi(context),
            isOnActiveCall = checkActiveCall(context),
            activeCallNumber = null, // Requires CallLog + active call inspection — not reliably available
            networkType = getNetworkType(context),
            lastKnownLatitude = getLastKnownLocation(context)?.latitude,
            lastKnownLongitude = getLastKnownLocation(context)?.longitude
        )
    }

    // ── WiFi Security Check ─────────────────────────────────────────────

    /**
     * Returns true if the device is connected to an open (unencrypted) WiFi network.
     *
     * On API 31+ uses `WifiInfo.getCurrentSecurityType()`.
     * On older APIs uses the deprecated `WifiInfo.getSupplicantState()` + capabilities string.
     */
    private fun checkPublicWifi(context: Context): Boolean {
        return try {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false

            val network = connectivityManager.activeNetwork ?: return false
            val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false

            // First check: are we even on WiFi?
            if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return false

            // Second check: is the WiFi open/unencrypted?
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return false

            @Suppress("DEPRECATION")
            val wifiInfo = wifiManager.connectionInfo ?: return false

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // API 31+: getCurrentSecurityType()
                try {
                    val securityType = wifiInfo.javaClass.getMethod("getCurrentSecurityType").invoke(wifiInfo) as Int
                    // SECURITY_TYPE_OPEN = 0
                    securityType == 0
                } catch (e: Exception) {
                    // Fallback: check RSSI as proxy — if connected to WiFi, check via scan results
                    checkWifiSecurityViaScans(wifiManager)
                }
            } else {
                // Pre-API 31: check scan results for the connected BSSID
                checkWifiSecurityViaScans(wifiManager)
            }
        } catch (e: Exception) {
            Log.w(TAG, "WiFi security check failed: ${e.message}")
            false
        }
    }

    /**
     * Fallback: check if current WiFi is open by matching BSSID against scan results.
     * Open networks have capabilities strings without WPA/WPA2/WPA3/WEP.
     */
    @Suppress("DEPRECATION")
    private fun checkWifiSecurityViaScans(wifiManager: WifiManager): Boolean {
        return try {
            val connectionInfo = wifiManager.connectionInfo
            val currentBssid = connectionInfo?.bssid ?: return false

            val scanResults = wifiManager.scanResults ?: return false
            val currentNetwork = scanResults.find { it.BSSID == currentBssid } ?: return false

            val capabilities = currentNetwork.capabilities ?: ""
            // Open networks have no security flags in capabilities
            !capabilities.contains("WPA") &&
            !capabilities.contains("WEP") &&
            !capabilities.contains("EAP")
        } catch (e: Exception) {
            false
        }
    }

    // ── Active Call Check ────────────────────────────────────────────────

    /**
     * Returns true if the device is currently in an active phone call.
     */
    private fun checkActiveCall(context: Context): Boolean {
        return try {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
                != PackageManager.PERMISSION_GRANTED) {
                return false
            }

            val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                ?: return false

            @Suppress("DEPRECATION")
            telephonyManager.callState == TelephonyManager.CALL_STATE_OFFHOOK
        } catch (e: Exception) {
            Log.w(TAG, "Active call check failed: ${e.message}")
            false
        }
    }

    // ── Network Type ────────────────────────────────────────────────────

    /**
     * Returns the current network type: "WIFI", "MOBILE", or "NONE".
     */
    private fun getNetworkType(context: Context): String {
        return try {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return "NONE"

            val network = connectivityManager.activeNetwork ?: return "NONE"
            val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return "NONE"

            when {
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "MOBILE"
                else -> "UNKNOWN"
            }
        } catch (e: Exception) {
            "UNKNOWN"
        }
    }

    // ── Location ────────────────────────────────────────────────────────

    /**
     * Returns the last known GPS location, or null if unavailable.
     *
     * Uses passive/last-known location to avoid battery drain — does NOT
     * request a fresh GPS fix. Used by AtmStrangerPattern to compare
     * the user's location vs ATM withdrawal location.
     */
    private fun getLastKnownLocation(context: Context): Location? {
        return try {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
                return null
            }

            val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return null

            // Try GPS first, then network, then passive
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
        } catch (e: Exception) {
            Log.w(TAG, "Location check failed: ${e.message}")
            null
        }
    }
}

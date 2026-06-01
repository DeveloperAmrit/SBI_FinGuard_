package com.example.finguard.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Lightweight connectivity helper used by pipeline workers to decide
 * whether to attempt network calls (Central API, Google Safe Browsing).
 *
 * All checks are synchronous and safe to call from any coroutine dispatcher.
 * No permissions beyond ACCESS_NETWORK_STATE are required.
 */
object ConnectivityHelper {

    /**
     * Returns true if the device currently has an active internet connection
     * (WiFi, cellular, or Ethernet) with INTERNET capability validated.
     *
     * Workers should call this before making any network request and
     * gracefully skip the request (advancing the pipeline offline) if false.
     */
    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
               caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

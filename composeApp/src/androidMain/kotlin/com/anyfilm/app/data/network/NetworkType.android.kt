package com.anyfilm.app.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.anyfilm.app.AnyFilmApp

/**
 * True when the active connection is cellular. Used for the "Auto" quality
 * (480p on cellular, 720p otherwise), mirroring the iOS WWAN flag check.
 */
actual fun isCellularNetwork(): Boolean = runCatching {
    val context = AnyFilmApp.appOrNull ?: return false
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return false
    val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
        !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
        !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
}.getOrDefault(false)

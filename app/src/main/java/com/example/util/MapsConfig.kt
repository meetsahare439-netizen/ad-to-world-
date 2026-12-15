package com.example.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.BuildConfig

object MapsConfig {
    private const val META_DATA_KEY = "com.google.android.geo.API_KEY"

    fun hasValidMapsKey(context: Context): Boolean {
        val buildKey = BuildConfig.MAPS_API_KEY.trim()
        if (!isLikelyGoogleMapsKey(buildKey)) return false

        val manifestKey = runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getApplicationInfo(
                    context.packageName,
                    PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getApplicationInfo(
                    context.packageName,
                    PackageManager.GET_META_DATA,
                )
            }
            appInfo.metaData?.getString(META_DATA_KEY)?.trim()
        }.getOrNull()

        return manifestKey != null && isLikelyGoogleMapsKey(manifestKey)
    }

    private fun isLikelyGoogleMapsKey(value: String): Boolean {
        if (value.isBlank()) return false
        if (value == "YOUR_GOOGLE_MAPS_API_KEY") return false
        return value.startsWith("AIza") && value.length >= 30
    }
}

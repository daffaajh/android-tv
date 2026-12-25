package com.anyfilm.app.data.backend

import android.content.pm.PackageManager
import android.os.Build

/** Runtime Leanback check: true on Android TV, false on phones/tablets. */
private val isAndroidTv: Boolean by lazy {
    com.anyfilm.app.AnyFilmApp.appOrNull
        ?.packageManager
        ?.hasSystemFeature(PackageManager.FEATURE_LEANBACK) == true
}

actual fun defaultDeviceName(): String {
    val model = Build.MODEL?.trim().orEmpty()
    return model.ifEmpty { if (isAndroidTv) "Android TV" else "Android" }
}

/** TV devices register as `androidtv` so mobile "Pindah perangkat" can target them. */
actual fun devicePlatform(): String = if (isAndroidTv) "androidtv" else "android"

actual fun deviceSupportsTv(): Boolean = isAndroidTv

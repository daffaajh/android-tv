package com.anyfilm.app.data.backend

import android.os.Build

actual fun defaultDeviceName(): String {
    val model = Build.MODEL?.trim().orEmpty()
    return model.ifEmpty { "Android" }
}

actual fun devicePlatform(): String = "android"

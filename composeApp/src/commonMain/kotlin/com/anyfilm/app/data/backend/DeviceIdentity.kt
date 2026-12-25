package com.anyfilm.app.data.backend

/** Default device name used when this device is first registered with the backend. */
expect fun defaultDeviceName(): String

/** Backend platform identifier for this build ("ios", "android", ...). */
expect fun devicePlatform(): String

/** Whether this device is a TV / handoff-capable target (false on phones). */
expect fun deviceSupportsTv(): Boolean

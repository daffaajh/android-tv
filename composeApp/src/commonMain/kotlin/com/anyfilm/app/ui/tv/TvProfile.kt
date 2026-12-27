package com.anyfilm.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.data.RealtimeEvent
import com.anyfilm.app.data.RealtimeHub
import com.anyfilm.app.data.SyncService
import com.anyfilm.app.data.backend.SharedBackendClient
import com.anyfilm.app.data.download.DownloadStorageManager
import com.anyfilm.app.data.download.StorageOption
import com.anyfilm.app.theme.Amber
import com.anyfilm.app.theme.AppFontFamily
import com.anyfilm.app.theme.EditorialType
import com.anyfilm.app.theme.Ink
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.LiveRed
import com.anyfilm.app.theme.Success
import com.anyfilm.app.theme.TvCinemaCard
import com.anyfilm.app.theme.TvCinemaCardRaised
import com.anyfilm.app.theme.TvCinemaCrimson
import com.anyfilm.app.theme.TvCinemaCrimsonSoft
import com.anyfilm.app.theme.TvCinemaInk
import com.anyfilm.app.theme.TvCinemaMuted
import com.anyfilm.app.theme.TvCinemaStroke
import com.anyfilm.app.theme.TvCinemaStrokeMed
import com.anyfilm.app.theme.TvCinemaSurface
import com.anyfilm.app.theme.TvFocusWhite
import com.anyfilm.app.ui.components.friendlyErrorMessage
import com.anyfilm.app.ui.formatBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

// 10-foot measures for the 1280x720dp STB canvas (720p at mdpi, no shrink).
private val TvProfileHPadding = 48.dp
private val TvAccountCardShape = RoundedCornerShape(20.dp)
private val TvDeviceRowShape = RoundedCornerShape(14.dp)
private val TvDeviceIconShape = RoundedCornerShape(12.dp)
private val TvCurrentRowFill = Color(0xFF261B1A)
private const val DEVICE_REFRESH_MS = 10_000L

// The TV top bar grabs the active tab ~80ms after composition; the account
// content requests its own focus slightly later so the remote lands inside the
// page and not only on the "Profile" tab.
private const val TV_PROFILE_INITIAL_FOCUS_MS = 160L
private const val TV_DIALOG_INITIAL_FOCUS_MS = 150L

/** One read-only row of the TV device list. */
private data class TvAccountDevice(
    val id: String,
    val name: String,
    val platform: String,
    val online: Boolean,
)

/**
 * TV-native account screen: the signed-in email, a read-only list of the
 * account's devices (with this TV highlighted and 10s presence refresh) and a
 * single session action, "Keluar" (per-device logout with confirmation).
 *
 * Deliberately absent on TV: change password, login/add account, logout on all
 * devices, delete account and pairing initiation. Those live on the phone; the
 * TV only shows what the account is connected to and lets it sign out here.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun TvProfileScreen(
    modifier: Modifier = Modifier,
    onOpenDownloads: (() -> Unit)? = null,
) {
    val email = SharedBackendClient.currentUser?.email.orEmpty().trim()
    val currentDeviceId = SharedBackendClient.currentDevice?.id
    val currentDeviceName = SharedBackendClient.currentDevice?.name
    val connected = SharedBackendClient.isLoggedIn

    var devices by remember { mutableStateOf(emptyList<TvAccountDevice>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }

    var confirmLogout by remember { mutableStateOf(false) }
    var loggingOut by remember { mutableStateOf(false) }
    var logoutError by remember { mutableStateOf<String?>(null) }

    var storageOptions by remember { mutableStateOf(emptyList<StorageOption>()) }
    var activeStorageId by remember { mutableStateOf("") }
    var storageRefreshKey by remember { mutableStateOf(0) }

    val refreshFocus = remember { FocusRequester() }
    val logoutFocus = remember { FocusRequester() }

    LaunchedEffect(storageRefreshKey) {
        if (DownloadStorageManager.isSupported) {
            storageOptions = runCatching { DownloadStorageManager.listOptions() }.getOrDefault(emptyList())
            activeStorageId = runCatching { DownloadStorageManager.selectedId() }.getOrDefault("")
        }
    }

    // A session revoked from another device clears the session in RealtimeHub;
    // stop the remaining background work right away (App.kt's login poll then
    // swaps this screen for the TV onboarding).
    LaunchedEffect(RealtimeHub.lastEvent) {
        val event = RealtimeHub.lastEvent ?: return@LaunchedEffect
        if (event.type == RealtimeEvent.Type.SessionRevoked) {
            SyncService.stop()
            RealtimeHub.stop()
        }
    }

    // Device list: loads on entry, on every manual refresh and every 10s so
    // online/offline presence follows the heartbeat (same cadence as the phone
    // AccountScreen). The old list stays visible while a refresh is in flight.
    LaunchedEffect(refreshKey) {
        if (!SharedBackendClient.isLoggedIn) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            devices = SharedBackendClient.listDevices().mapNotNull { device ->
                val id = device.id.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                TvAccountDevice(
                    id = id,
                    name = device.name.ifBlank { "Perangkat" },
                    platform = device.platform,
                    online = device.online,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            error = e.message?.takeIf { it.isNotBlank() } ?: "Gagal memuat perangkat."
        }
        loading = false
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(DEVICE_REFRESH_MS)
            refreshKey += 1
        }
    }

    // Initial remote focus: the "Muat ulang" pill, which is always composed
    // (also while loading or on error) so focus never has nowhere to land.
    LaunchedEffect(Unit) {
        delay(TV_PROFILE_INITIAL_FOCUS_MS)
        runCatching { refreshFocus.requestFocus() }
    }

    fun requestRefresh() {
        if (!loading) refreshKey += 1
    }

    /**
     * Confirmed logout: the same single-device path as the phone AccountScreen
     * (`SharedBackendClient.logout()`), followed by stopping sync/realtime and
     * clearing the last realtime event. Downloads are intentionally untouched;
     * App.kt's login poll notices the cleared session and returns to TV
     * onboarding, where a fresh QR pairing is required.
     */
    fun performLogout() {
        if (loggingOut) return
        loggingOut = true
        logoutError = null
        try {
            SharedBackendClient.logout()
        } catch (e: Exception) {
            logoutError = e.message?.takeIf { it.isNotBlank() } ?: "Gagal keluar dari akun."
            loggingOut = false
            return
        }
        SyncService.stop()
        RealtimeHub.stop()
        RealtimeHub.lastEvent = null
        confirmLogout = false
        loggingOut = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TvCinemaSurface)
            .drawBehind {
                // Static cinema ambience in the top-left corner; no animation.
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(TvCinemaCrimson.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width * 0.08f, 0f),
                        radius = size.width * 0.55f,
                    ),
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = TvProfileHPadding, end = TvProfileHPadding, top = 20.dp, bottom = 32.dp),
        ) {
            TvProfileHeader(email = email, connected = connected)
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalAlignment = Alignment.Top,
            ) {
                TvDevicesCard(
                    devices = devices,
                    loading = loading,
                    error = error,
                    currentDeviceId = currentDeviceId,
                    refreshFocus = refreshFocus,
                    onRefresh = { requestRefresh() },
                    modifier = Modifier.weight(1f),
                )
                TvSessionCard(
                    email = email,
                    deviceName = currentDeviceName,
                    loggingOut = loggingOut,
                    logoutFocus = logoutFocus,
                    onLogoutClick = {
                        if (!loggingOut) {
                            logoutError = null
                            confirmLogout = true
                        }
                    },
                    modifier = Modifier.width(360.dp),
                )
            }
            if (DownloadStorageManager.isSupported) {
                Spacer(Modifier.height(22.dp))
                TvStorageCard(
                    options = storageOptions,
                    selectedId = activeStorageId,
                    onRefresh = { storageRefreshKey += 1 },
                    onSelect = { option ->
                        if (DownloadStorageManager.select(option.id)) {
                            activeStorageId = DownloadStorageManager.selectedId()
                            storageRefreshKey += 1
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (confirmLogout) {
        TvLogoutDialog(
            busy = loggingOut,
            error = logoutError,
            onDismiss = {
                if (!loggingOut) {
                    confirmLogout = false
                    logoutError = null
                }
            },
            onConfirm = { performLogout() },
        )
    }
}

// ── Header ───────────────────────────────────────────────────────────────

@Composable
private fun TvProfileHeader(
    email: String,
    connected: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(colors = listOf(JazeeraOrange, Amber))),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = profileInitial(email),
                color = Ink,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 36.sp,
                lineHeight = 36.sp,
            )
        }
        Spacer(Modifier.width(22.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "PROFIL · ANYFILM",
                style = EditorialType.labelBlack.copy(fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 1.6.sp),
                color = TvCinemaCrimson,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Akun",
                color = TvFocusWhite,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 32.sp,
                lineHeight = 38.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = email.ifBlank { "Akun tanpa email" },
                color = TvFocusWhite.copy(alpha = 0.92f),
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 21.sp,
                lineHeight = 26.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Akun yang terhubung di TV ini",
                style = EditorialType.bodySm.copy(fontSize = 15.sp, lineHeight = 20.sp),
                color = TvCinemaMuted,
            )
        }
        Spacer(Modifier.width(16.dp))
        TvSessionBadge(connected = connected)
    }
}

/** Small static status chip on the right side of the header. */
@Composable
private fun TvSessionBadge(
    connected: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = if (connected) Success else TvCinemaMuted
    Row(
        modifier = modifier
            .clip(TvPillShape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.30f), TvPillShape)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(7.dp).background(accent, CircleShape))
        Text(
            text = if (connected) "TERHUBUNG" else "TIDAK TERHUBUNG",
            style = EditorialType.labelBlack.copy(fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.4.sp),
            color = if (connected) Success else TvCinemaMuted,
        )
    }
}

// ── Device list ──────────────────────────────────────────────────────────

@Composable
private fun TvDevicesCard(
    devices: List<TvAccountDevice>,
    loading: Boolean,
    error: String?,
    currentDeviceId: String?,
    refreshFocus: FocusRequester,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(TvAccountCardShape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStroke, TvAccountCardShape)
            .padding(horizontal = 22.dp, vertical = 20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Daftar Perangkat",
                    style = EditorialType.headlineSm.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
                    color = TvFocusWhite,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = when {
                        loading && devices.isEmpty() -> "Memuat perangkat…"
                        devices.isNotEmpty() -> "${devices.size} perangkat terdaftar"
                        error != null -> "Daftar perangkat belum tersedia"
                        else -> "Belum ada perangkat terdaftar"
                    },
                    style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 20.sp),
                    color = TvCinemaMuted,
                )
            }
            Spacer(Modifier.width(12.dp))
            TvRefreshPill(
                loading = loading,
                focusRequester = refreshFocus,
                onClick = onRefresh,
            )
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(TvCinemaStroke))
        Spacer(Modifier.height(14.dp))

        when {
            loading && devices.isEmpty() -> TvDevicesLoading()
            devices.isEmpty() && error != null -> TvDevicesError(message = error, onRetry = onRefresh)
            devices.isEmpty() -> TvDevicesEmpty()
            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    devices.forEach { device ->
                        key(device.id) {
                            TvDeviceRow(
                                device = device,
                                isCurrent = device.id == currentDeviceId,
                            )
                        }
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Gagal memperbarui daftar: ${friendlyErrorMessage(error)}",
                        style = EditorialType.bodySm.copy(fontSize = 13.sp, lineHeight = 18.sp),
                        color = LiveRed,
                    )
                }
            }
        }
    }
}

/** Focusable "Muat ulang" pill; its label doubles as the refresh busy state. */
@Composable
private fun TvRefreshPill(
    loading: Boolean,
    focusRequester: FocusRequester,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .focusRequester(focusRequester)
            .tvClickable(
                shape = TvPillShape,
                focusScale = 1.07f,
                glowColor = TvFocusWhite,
                role = Role.Button,
                onClickLabel = "Muat ulang daftar perangkat",
                onClick = onClick,
            )
            .clip(TvPillShape)
            .background(TvCinemaCardRaised)
            .border(1.dp, TvCinemaStrokeMed, TvPillShape)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (loading) "Memuat…" else "Muat ulang",
            style = EditorialType.bodySm.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
            color = if (loading) TvCinemaMuted else TvFocusWhite,
            maxLines = 1,
        )
    }
}

/**
 * Read-only device row: initial tile, name, platform and online/offline
 * presence. Focusable (and glowing) so D-pad down scrolls the list, but
 * selecting it does nothing — there is no rename, kick or add on TV.
 */
@Composable
private fun TvDeviceRow(
    device: TvAccountDevice,
    isCurrent: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .tvClickable(
                shape = TvDeviceRowShape,
                focusScale = 1.02f,
                glowColor = TvFocusWhite,
                onClick = {},
            )
            .clip(TvDeviceRowShape)
            .background(if (isCurrent) TvCurrentRowFill else TvCinemaCardRaised)
            .border(
                1.dp,
                if (isCurrent) TvCinemaCrimson.copy(alpha = 0.50f) else TvCinemaStroke,
                TvDeviceRowShape,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(TvDeviceIconShape)
                .background(if (isCurrent) TvCinemaCrimsonSoft else TvCinemaCard),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = deviceInitial(device.name),
                color = if (isCurrent) TvFocusWhite else TvFocusWhite.copy(alpha = 0.88f),
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 20.sp,
                lineHeight = 24.sp,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = device.name,
                    style = EditorialType.headlineSm.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
                    color = TvFocusWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isCurrent) TvCurrentBadge()
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = tvDevicePlatformLabel(device.platform),
                style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 18.sp),
                color = TvCinemaMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        TvPresencePill(online = device.online)
    }
}

/** Highlighted "TV ini" marker for the device that is running this screen. */
@Composable
private fun TvCurrentBadge(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(TvCinemaCrimsonSoft)
            .border(1.dp, TvCinemaCrimson.copy(alpha = 0.6f), shape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "TV INI",
            color = TvFocusWhite,
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Black,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.8.sp,
            maxLines = 1,
        )
    }
}

/** Online (green) / offline (gray) presence chip on the right of a row. */
@Composable
private fun TvPresencePill(
    online: Boolean,
    modifier: Modifier = Modifier,
) {
    val dotColor = if (online) Success else TvCinemaMuted
    val textColor = if (online) Success else TvCinemaMuted
    Row(
        modifier = modifier
            .clip(TvPillShape)
            .background(if (online) Success.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(8.dp).background(dotColor, CircleShape))
        Text(
            text = if (online) "Online" else "Offline",
            style = EditorialType.bodySm.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
            color = textColor,
            maxLines = 1,
        )
    }
}

/** Static placeholder rows while the first device fetch is in flight (no shimmer). */
@Composable
private fun TvDevicesLoading(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Memuat perangkat…",
            style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 20.sp),
            color = TvCinemaMuted,
        )
        repeat(2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(TvDeviceRowShape)
                    .background(TvCinemaCardRaised)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(48.dp).clip(TvDeviceIconShape).background(TvCinemaCard))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.4f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(TvCinemaCard),
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .fillMaxWidth(0.24f)
                            .height(11.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(TvCinemaCard.copy(alpha = 0.7f)),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(Modifier.width(88.dp).height(30.dp).clip(TvPillShape).background(TvCinemaCard.copy(alpha = 0.7f)))
            }
        }
    }
}

@Composable
private fun TvDevicesEmpty(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Belum ada perangkat",
            style = EditorialType.headlineSm.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
            color = TvFocusWhite,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Perangkat yang memakai akun ini akan muncul di sini.",
            style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 20.sp),
            color = TvCinemaMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun TvDevicesError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Gagal memuat perangkat",
            style = EditorialType.headlineSm.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
            color = TvFocusWhite,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = friendlyErrorMessage(message),
            style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 20.sp),
            color = TvCinemaMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .tvClickable(
                    shape = TvPillShape,
                    focusScale = 1.07f,
                    glowColor = TvFocusWhite,
                    role = Role.Button,
                    onClickLabel = "Coba muat ulang daftar perangkat",
                    onClick = onRetry,
                )
                .clip(TvPillShape)
                .background(TvFocusWhite)
                .padding(horizontal = 22.dp, vertical = 11.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Coba lagi",
                style = EditorialType.bodySm.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Black),
                color = TvCinemaInk,
                maxLines = 1,
            )
        }
    }
}

// ── Session card (single "Keluar" action) ────────────────────────────────

@Composable
private fun TvSessionCard(
    email: String,
    deviceName: String?,
    loggingOut: Boolean,
    logoutFocus: FocusRequester,
    onLogoutClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(TvAccountCardShape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStroke, TvAccountCardShape)
            .padding(horizontal = 22.dp, vertical = 20.dp),
    ) {
        Text(
            text = "SESI",
            style = EditorialType.labelBlack.copy(fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 1.5.sp),
            color = TvCinemaCrimson,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Keluar dari TV ini",
            style = EditorialType.headlineSm.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
            color = TvFocusWhite,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Akun tetap aktif di perangkat lain. Setelah keluar, TV ini perlu pairing QR lagi untuk masuk.",
            style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 21.sp),
            color = TvCinemaMuted,
        )
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(TvCinemaStroke))
        Spacer(Modifier.height(14.dp))
        Text(
            text = "MASUK SEBAGAI",
            style = EditorialType.labelBlack.copy(fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.3.sp),
            color = TvCinemaMuted,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = email.ifBlank { "Akun tanpa email" },
            style = EditorialType.bodySm.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
            color = TvFocusWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        deviceName?.takeIf { it.isNotBlank() }?.let { name ->
            Spacer(Modifier.height(2.dp))
            Text(
                text = name,
                style = EditorialType.bodySm.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = TvCinemaMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(logoutFocus)
                .tvClickable(
                    shape = TvPillShape,
                    enabled = !loggingOut,
                    focusScale = 1.05f,
                    glowColor = TvCinemaCrimson,
                    role = Role.Button,
                    onClickLabel = "Keluar dari akun di TV ini",
                    onClick = onLogoutClick,
                )
                .clip(TvPillShape)
                .background(TvCinemaCrimsonSoft)
                .border(1.5.dp, TvCinemaCrimson, TvPillShape)
                .padding(vertical = 15.dp, horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (loggingOut) "Keluar…" else "Keluar",
                style = EditorialType.bodySm.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
                color = if (loggingOut) TvCinemaMuted else TvFocusWhite,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Film yang sudah diunduh tetap tersimpan di TV ini.",
            style = EditorialType.bodySm.copy(fontSize = 13.sp, lineHeight = 18.sp),
            color = TvCinemaMuted,
        )
    }
}

// ── Storage management card (Internal + USB Flashdisk 1 & 2) ─────────────

@Composable
private fun TvStorageCard(
    options: List<StorageOption>,
    selectedId: String,
    onRefresh: () -> Unit,
    onSelect: (StorageOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(TvAccountCardShape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStroke, TvAccountCardShape)
            .padding(horizontal = 22.dp, vertical = 20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Kelola Memori (Unduhan)",
                    style = EditorialType.headlineSm.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
                    color = TvFocusWhite,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Pilih lokasi penyimpanan untuk film offline (Internal atau Flashdisk USB)",
                    style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 20.sp),
                    color = TvCinemaMuted,
                )
            }
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .tvClickable(
                        shape = TvPillShape,
                        focusScale = 1.07f,
                        glowColor = TvFocusWhite,
                        role = Role.Button,
                        onClickLabel = "Muat ulang daftar penyimpanan",
                        onClick = onRefresh,
                    )
                    .clip(TvPillShape)
                    .background(TvCinemaCardRaised)
                    .border(1.dp, TvCinemaStrokeMed, TvPillShape)
                    .padding(horizontal = 20.dp, vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Muat ulang",
                    style = EditorialType.bodySm.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
                    color = TvFocusWhite,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(TvCinemaStroke))
        Spacer(Modifier.height(14.dp))

        if (options.isEmpty()) {
            Text(
                text = "Memuat daftar penyimpanan…",
                style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = TvCinemaMuted,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                options.forEach { option ->
                    key(option.id) {
                        TvStorageRow(
                            option = option,
                            isSelected = option.id == selectedId && option.isWritable,
                            onSelect = { onSelect(option) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvStorageRow(
    option: StorageOption,
    isSelected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasCapacity = option.totalBytes > 0L && option.freeBytes >= 0L
    val usedFraction = if (hasCapacity) {
        ((option.totalBytes - option.freeBytes).toFloat() / option.totalBytes.toFloat())
            .coerceIn(0f, 1f)
    } else {
        0f
    }
    val tileCode = when {
        option.isPrimary -> "INT"
        option.label.contains("Flashdisk", ignoreCase = true) -> "USB"
        else -> "SD"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .tvClickable(
                shape = TvDeviceRowShape,
                focusScale = 1.02f,
                glowColor = if (isSelected) TvCinemaCrimson else TvFocusWhite,
                role = Role.Button,
                onClickLabel = "Pilih ${option.label}",
                onClick = { if (option.isWritable) onSelect() },
            )
            .clip(TvDeviceRowShape)
            .background(if (isSelected) TvCurrentRowFill else TvCinemaCardRaised)
            .border(
                width = 1.dp,
                color = when {
                    isSelected -> TvCinemaCrimson.copy(alpha = 0.60f)
                    option.isWritable -> TvCinemaStroke
                    else -> TvCinemaStroke.copy(alpha = 0.45f)
                },
                shape = TvDeviceRowShape,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(TvDeviceIconShape)
                .background(if (isSelected) TvCinemaCrimsonSoft else TvCinemaCard),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = tileCode,
                color = if (option.isWritable) TvFocusWhite else TvCinemaMuted,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                letterSpacing = 0.8.sp,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = option.label,
                    style = EditorialType.headlineSm.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
                    color = if (option.isWritable) TvFocusWhite else TvCinemaMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isSelected) {
                    val badgeShape = RoundedCornerShape(6.dp)
                    Box(
                        modifier = Modifier
                            .clip(badgeShape)
                            .background(TvCinemaCrimsonSoft)
                            .border(1.dp, TvCinemaCrimson.copy(alpha = 0.6f), badgeShape)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "AKTIF",
                            color = TvFocusWhite,
                            fontFamily = AppFontFamily,
                            fontWeight = FontWeight.Black,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            letterSpacing = 0.8.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = option.subtitle,
                style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 18.sp),
                color = TvCinemaMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (hasCapacity) {
                Spacer(Modifier.height(8.dp))
                val barColor = when {
                    usedFraction >= 0.90f -> LiveRed
                    isSelected -> TvCinemaCrimson
                    else -> TvFocusWhite.copy(alpha = 0.78f)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(TvCinemaStroke),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(usedFraction)
                            .height(6.dp)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(barColor),
                    )
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "${formatBytes(option.freeBytes)} bebas dari ${formatBytes(option.totalBytes)}",
                    style = EditorialType.bodySm.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = TvCinemaMuted,
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        val pillBg = when {
            isSelected -> TvCinemaCrimson
            option.isWritable -> Color.White.copy(alpha = 0.08f)
            else -> Color.White.copy(alpha = 0.04f)
        }
        val pillTextColor = when {
            isSelected -> TvFocusWhite
            option.isWritable -> TvFocusWhite
            else -> TvCinemaMuted
        }
        val pillLabel = when {
            isSelected -> "Aktif"
            option.isWritable -> "Pilih"
            else -> "Belum siap"
        }
        Box(
            modifier = Modifier
                .clip(TvPillShape)
                .background(pillBg)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = pillLabel,
                style = EditorialType.bodySm.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
                color = pillTextColor,
                maxLines = 1,
            )
        }
    }
}

// ── Confirmation dialog ──────────────────────────────────────────────────

/**
 * Destructive-action confirmation sized for 10 feet. "Batal" receives initial
 * remote focus so a stray OK press cannot sign the TV out; LEFT/RIGHT reaches
 * "Keluar" and BACK dismisses.
 */
@Composable
private fun TvLogoutDialog(
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    val confirmFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(TV_DIALOG_INITIAL_FOCUS_MS)
        runCatching { cancelFocus.requestFocus() }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        modifier = Modifier.width(520.dp),
        containerColor = TvCinemaCard,
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 0.dp,
        title = {
            Text(
                text = "Keluar dari akun di TV ini?",
                style = EditorialType.headlineMd.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
                color = TvFocusWhite,
            )
        },
        text = {
            Column {
                Text(
                    text = "Kamu perlu pairing QR lagi untuk masuk.",
                    style = EditorialType.body.copy(fontSize = 16.sp, lineHeight = 24.sp),
                    color = TvCinemaMuted,
                )
                if (error != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = friendlyErrorMessage(error),
                        style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 20.sp),
                        color = LiveRed,
                    )
                }
            }
        },
        confirmButton = {
            Box(
                modifier = Modifier
                    .focusRequester(confirmFocus)
                    .tvClickable(
                        shape = TvPillShape,
                        enabled = !busy,
                        focusScale = 1.06f,
                        glowColor = TvCinemaCrimson,
                        role = Role.Button,
                        onClickLabel = "Keluar",
                        onClick = onConfirm,
                    )
                    .clip(TvPillShape)
                    .background(TvCinemaCrimson)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (busy) "Keluar…" else "Keluar",
                    style = EditorialType.bodySm.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
                    color = TvFocusWhite,
                    maxLines = 1,
                )
            }
        },
        dismissButton = {
            Box(
                modifier = Modifier
                    .focusRequester(cancelFocus)
                    .tvClickable(
                        shape = TvPillShape,
                        enabled = !busy,
                        focusScale = 1.06f,
                        glowColor = TvFocusWhite,
                        role = Role.Button,
                        onClickLabel = "Batal",
                        onClick = onDismiss,
                    )
                    .clip(TvPillShape)
                    .background(TvCinemaCardRaised)
                    .border(1.dp, TvCinemaStrokeMed, TvPillShape)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Batal",
                    style = EditorialType.bodySm.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
                    color = TvFocusWhite,
                    maxLines = 1,
                )
            }
        },
    )
}

// ── Pure helpers ─────────────────────────────────────────────────────────

private fun tvDevicePlatformLabel(raw: String): String = when (raw.trim().lowercase()) {
    "androidtv", "android_tv", "android-tv", "tv" -> "Android TV"
    "android" -> "Android"
    "ios", "iphone", "ipad", "iphoneos" -> "iPhone/iPad"
    else -> raw.trim().ifBlank { "Perangkat" }
}

private fun profileInitial(email: String): String {
    val first = email.trim().firstOrNull { it.isLetterOrDigit() }
    return (first?.uppercaseChar() ?: 'A').toString()
}

private fun deviceInitial(name: String): String {
    val first = name.trim().firstOrNull { it.isLetterOrDigit() }
    return (first?.uppercaseChar() ?: 'P').toString()
}

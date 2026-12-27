package com.anyfilm.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.data.AppStorage
import com.anyfilm.app.data.Notifications
import com.anyfilm.app.data.Provider
import com.anyfilm.app.data.RealtimeEvent
import com.anyfilm.app.data.RealtimeHub
import com.anyfilm.app.data.SyncService
import com.anyfilm.app.data.WatchHistory
import com.anyfilm.app.data.backend.AppUpdateInfo
import com.anyfilm.app.data.backend.BackendException
import com.anyfilm.app.data.backend.SharedBackendClient
import com.anyfilm.app.data.download.DownloadStorageManager
import com.anyfilm.app.data.download.DownloadStore
import com.anyfilm.app.data.download.PlatformFiles
import com.anyfilm.app.data.download.StorageOption
import com.anyfilm.app.data.network.DOH_PROVIDER_STORAGE_KEY
import com.anyfilm.app.data.network.DohProvider
import com.anyfilm.app.data.network.dnsProviders
import com.anyfilm.app.data.provider.DEFAULT_REGION
import com.anyfilm.app.data.provider.REGION_STORAGE_KEY
import com.anyfilm.app.data.provider.appliedMovieBoxRegion
import com.anyfilm.app.theme.EditorialType
import com.anyfilm.app.theme.LiveRed
import com.anyfilm.app.theme.Slate
import com.anyfilm.app.data.backend.devicePlatform
import com.anyfilm.app.data.backend.deviceSupportsTv
import com.anyfilm.app.ui.tv.TvProfileScreen
import com.anyfilm.app.ui.tv.isTvUi
import com.anyfilm.app.ui.tv.tvClickable
import com.anyfilm.app.theme.Spacing
import com.anyfilm.app.theme.Success
import com.anyfilm.app.theme.TvCinemaCard
import com.anyfilm.app.theme.TvCinemaCardRaised
import com.anyfilm.app.theme.TvCinemaCrimson
import com.anyfilm.app.theme.TvCinemaCrimsonSoft
import com.anyfilm.app.theme.TvCinemaGlassLight
import com.anyfilm.app.theme.TvCinemaInk
import com.anyfilm.app.theme.TvCinemaMuted
import com.anyfilm.app.theme.TvCinemaStroke
import com.anyfilm.app.theme.TvCinemaStrokeMed
import com.anyfilm.app.theme.TvCinemaSurface
import com.anyfilm.app.theme.TvFocusWhite
import com.anyfilm.app.ui.components.ChoicePill
import com.anyfilm.app.ui.components.DarkPill
import com.anyfilm.app.ui.components.PairingDialog
import com.anyfilm.app.ui.components.friendlyErrorMessage
import com.anyfilm.app.ui.formatBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Preferences live in AppStorage (NSUserDefaults on iOS) so they survive
// restarts. Region and DNS keys come from the code that reads them, so the
// picker and its consumer can never drift apart.
private const val KEY_PROVIDER = "pref_active_provider"

/** Version of this build, compared with the backend's latest version. */
private const val CURRENT_APP_VERSION = "1.0.0"

/** Platform string stored for devices registered by this app. */
private val DEVICE_PLATFORM: String get() = devicePlatform()

/** APNs token kept by Notifications so it can be re-sent after login. */
private const val APNS_TOKEN_KEY = "apns_token"

/** One selectable preference: the persisted value plus its Indonesian label. */
private data class PrefOption(val value: String, val label: String)

private val ProviderChoices = listOf(
    PrefOption(Provider.MovieBox.name, "MovieBox"),
    PrefOption(Provider.AniFam.name, "AniFam"),
    PrefOption(Provider.Archive.name, "Archive"),
)

private val RegionChoices = listOf(
    PrefOption(DEFAULT_REGION, "Indonesia (ID)"),
    PrefOption("SG", "Singapura (SG)"),
    PrefOption("US", "Amerika Serikat (US)"),
    PrefOption("JP", "Jepang (JP)"),
)

private val DnsChoices = dnsProviders.map { provider ->
    PrefOption(provider.name, if (provider == DohProvider.Off) "Nonaktif" else provider.label)
}

/**
 * Profile hub, top to bottom: account (login form while signed out, only the
 * Gmail address while signed in - tapping it opens [AccountScreen]), then
 * Riwayat, Region & DNS, Player, Info Penyimpanan, Notifikasi and Tentang
 * Aplikasi. Every section uses the small black uppercase label + hairline.
 *
 * TV gets its own 10-foot layout ([TvProfileScreen]) instead of this phone
 * page. Pairing is never initiated from a phone: it lives in [AccountScreen]
 * under PERANGKAT and only scans the QR shown on the TV.
 */
@Composable
fun ProfileScreen(
    onOpenDownloads: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (isTvUi()) {
        TvProfileScreen(modifier = modifier, onOpenDownloads = onOpenDownloads)
        return
    }
    var loggedIn by remember { mutableStateOf(SharedBackendClient.isLoggedIn) }
    var accountEmail by remember { mutableStateOf(SharedBackendClient.currentUser?.email.orEmpty()) }
    var showAccount by remember { mutableStateOf(false) }
    var quickPairOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { DownloadStore.load() }
    val entries = DownloadStore.entries
    val active = DownloadStore.active
    val totalBytes = entries.sumOf { it.sizeBytes }
    val history = WatchHistory.entries
    var confirmClearDownloads by remember { mutableStateOf(false) }

    var freeBytes by remember { mutableStateOf(-1L) }
    var storageOptions by remember { mutableStateOf(emptyList<StorageOption>()) }
    var activeStorageId by remember { mutableStateOf("") }
    var storageRefreshKey by remember { mutableStateOf(0) }
    LaunchedEffect(entries.size, active.size, storageRefreshKey) {
        if (DownloadStorageManager.isSupported) {
            storageOptions = runCatching { DownloadStorageManager.listOptions() }.getOrDefault(emptyList())
            activeStorageId = runCatching { DownloadStorageManager.selectedId() }.getOrDefault("")
        }
        freeBytes = runCatching { PlatformFiles.freeSpace() }.getOrDefault(-1L)
    }

    var permissionStatus by remember { mutableStateOf("Memeriksa…") }
    var permissionChecks by remember { mutableStateOf(0) }
    LaunchedEffect(permissionChecks) {
        Notifications.authorizationStatus { permissionStatus = it }
        if (permissionChecks > 0) {
            // The iOS prompt answers asynchronously: re-read a few times
            // instead of guessing one delay after "Minta izin" was tapped.
            repeat(5) {
                delay(600)
                Notifications.authorizationStatus { permissionStatus = it }
            }
        }
    }

    // Keep the top account row in step with login/logout from any screen
    // (in-app form, account page, session-revoked pushed from another device).
    LaunchedEffect(Unit) {
        while (true) {
            val nowLoggedIn = SharedBackendClient.isLoggedIn
            val email = SharedBackendClient.currentUser?.email.orEmpty()
            if (nowLoggedIn != loggedIn) loggedIn = nowLoggedIn
            if (email != accountEmail) accountEmail = email
            if (!nowLoggedIn) showAccount = false
            delay(500)
        }
    }
    LaunchedEffect(RealtimeHub.lastEvent) {
        val event = RealtimeHub.lastEvent ?: return@LaunchedEffect
        if (event.type == RealtimeEvent.Type.SessionRevoked) {
            loggedIn = SharedBackendClient.isLoggedIn
            accountEmail = SharedBackendClient.currentUser?.email.orEmpty()
            showAccount = false
        }
    }

    if (showAccount && loggedIn) {
        AccountScreen(
            email = accountEmail,
            onBack = { showAccount = false },
            onLoggedOut = {
                loggedIn = SharedBackendClient.isLoggedIn
                accountEmail = SharedBackendClient.currentUser?.email.orEmpty()
                showAccount = false
            },
            modifier = modifier,
        )
        return
    }

    Column(
        modifier
            .fillMaxSize()
            .background(TvCinemaSurface)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TvCinemaInk)
                .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TvCinemaCrimson),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "AF",
                    style = EditorialType.headlineSm.copy(fontWeight = FontWeight.Black, fontSize = 18.sp),
                    color = TvFocusWhite,
                )
            }
            Spacer(Modifier.width(Spacing.md))
            Column {
                Text(
                    text = "ANYFILM",
                    style = EditorialType.headlineMd.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp),
                    color = TvFocusWhite,
                )
                Text("Streaming untuk Android", style = EditorialType.caption, color = TvCinemaMuted)
            }
        }
        HorizontalDivider(color = TvCinemaStroke)

        // ── Akun & Hubungkan TV ────────────────────────────────────────────
        if (!loggedIn) {
            LoginForm(
                onLoggedIn = {
                    loggedIn = SharedBackendClient.isLoggedIn
                    accountEmail = SharedBackendClient.currentUser?.email.orEmpty()
                },
            )
        } else {
            val cardShape = RoundedCornerShape(14.dp)
            Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
                // Account card
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(TvCinemaCard)
                        .border(1.dp, TvCinemaStroke, cardShape)
                        .tvClickable(shape = cardShape, focusScale = 1.01f, onClickLabel = "Buka halaman akun") { showAccount = true }
                        .padding(Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val initial = accountEmail.firstOrNull()?.uppercaseChar()?.toString() ?: "A"
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(TvCinemaCardRaised)
                            .border(1.dp, TvCinemaStrokeMed, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = initial,
                            style = EditorialType.headlineSm.copy(fontWeight = FontWeight.Bold),
                            color = TvFocusWhite,
                        )
                    }
                    Spacer(Modifier.width(Spacing.md))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = accountEmail.ifBlank { "Akun tanpa email" },
                            style = EditorialType.bodySm.copy(fontWeight = FontWeight.Bold),
                            color = TvFocusWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (RealtimeHub.lastEvent != null) Success else Slate),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Kelola akun & perangkat",
                                style = EditorialType.caption,
                                color = TvCinemaMuted,
                            )
                        }
                    }
                    Text("›", style = EditorialType.headlineSm, color = TvCinemaMuted)
                }

                Spacer(Modifier.height(Spacing.sm))

                // Prominent quick-access "Hubungkan TV (Scan QR)" card
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(TvCinemaCrimsonSoft)
                        .border(1.dp, TvCinemaCrimson.copy(alpha = 0.55f), cardShape)
                        .tvClickable(shape = cardShape, focusScale = 1.01f, onClickLabel = "Hubungkan TV") { quickPairOpen = true }
                        .padding(Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(TvCinemaCrimson),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "TV",
                            style = EditorialType.caption.copy(fontWeight = FontWeight.Black),
                            color = TvFocusWhite,
                        )
                    }
                    Spacer(Modifier.width(Spacing.md))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Hubungkan TV (Scan QR)",
                            style = EditorialType.bodySm.copy(fontWeight = FontWeight.Bold),
                            color = TvFocusWhite,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Scan QR di layar Android TV untuk masuk otomatis",
                            style = EditorialType.caption,
                            color = TvCinemaMuted,
                        )
                    }
                    Text("›", style = EditorialType.headlineSm, color = TvCinemaCrimson)
                }
            }
        }

        UpdateNotice()

        // ── Riwayat ────────────────────────────────────────────────────────
        SmallSectionLabel("Riwayat")
        SettingRow("Lanjutkan menonton", "${history.size} judul")
        history.take(3).forEach { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                        color = TvFocusWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${item.episodeLabel} · ${item.positionLabel}",
                        style = EditorialType.caption,
                        color = TvCinemaMuted,
                    )
                }
                Text(
                    text = "✕",
                    style = EditorialType.bodySm,
                    color = TvCinemaMuted,
                    modifier = Modifier
                        .tvClickable(focusScale = 1.15f) { WatchHistory.remove(item.key) }
                        .padding(horizontal = Spacing.xs, vertical = Spacing.sm),
                )
            }
            HorizontalDivider(color = TvCinemaStroke)
        }
        if (history.isNotEmpty()) {
            ActionRow("Hapus riwayat") { WatchHistory.clear() }
        }

        // ── Region & DNS ───────────────────────────────────────────────────
        SmallSectionLabel("Region & DNS")
        ChoiceSetting(
            label = "Region",
            storageKey = REGION_STORAGE_KEY,
            options = RegionChoices,
            default = DEFAULT_REGION,
            note = { selected ->
                if (selected != appliedMovieBoxRegion) "Berlaku setelah app dibuka ulang." else null
            },
        )
        ChoiceSetting(
            label = "DNS provider",
            storageKey = DOH_PROVIDER_STORAGE_KEY,
            options = DnsChoices,
            default = DohProvider.Cloudflare.name,
        )

        // ── Player ─────────────────────────────────────────────────────────
        SmallSectionLabel("Player")
        ChoiceSetting(
            label = "Provider aktif",
            storageKey = KEY_PROVIDER,
            options = ProviderChoices,
            default = Provider.MovieBox.name,
            note = {
                "Disimpan untuk fitur berikutnya; pencarian dan pemutaran saat ini " +
                    "tetap memilih sumber otomatis per judul."
            },
        )
        SettingRow("Pemutar", "Media3 ExoPlayer")
        SettingRow("Pindah perangkat", "Perangkat online · dukungan TV")

        // ── Kelola Memori ──────────────────────────────────────────────────
        if (DownloadStorageManager.isSupported) {
            SmallSectionLabel("Kelola Memori")
            StorageManagerSection(
                options = storageOptions,
                selectedId = activeStorageId,
                onRefresh = { storageRefreshKey += 1 },
                onSelect = { option ->
                    if (DownloadStorageManager.select(option.id)) {
                        activeStorageId = DownloadStorageManager.selectedId()
                        storageRefreshKey += 1
                    }
                },
            )
        }

        // ── Info Penyimpanan ───────────────────────────────────────────────
        SmallSectionLabel("Info Penyimpanan")
        SettingRow("Download tersimpan", "${entries.size} judul · ${formatBytes(totalBytes)}")
        if (active.isNotEmpty()) {
            SettingRow("Unduhan berjalan", "${active.size} aktif")
        }
        SettingRow(
            "Ruang bebas",
            if (freeBytes >= 0) formatBytes(freeBytes) else "Tidak tersedia",
        )
        ActionRow("Buka Downloads", onClick = onOpenDownloads)
        ActionRow(
            label = "Hapus semua download",
            enabled = entries.isNotEmpty() || active.isNotEmpty(),
        ) { confirmClearDownloads = true }

        // ── Notifikasi ─────────────────────────────────────────────────────
        SmallSectionLabel("Notifikasi")
        SettingRow("Status izin", permissionStatus)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            DarkPill("Minta izin") {
                Notifications.requestPermission()
                permissionStatus = "Memeriksa…"
                permissionChecks += 1
            }
            DarkPill("Kirim test") {
                Notifications.notify("AnyFilm", "Notifikasi uji dari halaman Profil.")
            }
        }
        if (permissionStatus == "Ditolak") {
            Text(
                text = "Izinkan lewat Pengaturan Android → Aplikasi → AnyFilm → Notifikasi.",
                style = EditorialType.caption,
                color = TvCinemaMuted,
                modifier = Modifier
                    .padding(horizontal = Spacing.lg)
                    .padding(bottom = Spacing.lg),
            )
        }
        HorizontalDivider(color = TvCinemaStroke)

        // ── Tentang Aplikasi ───────────────────────────────────────────────
        SmallSectionLabel("Tentang Aplikasi")
        SettingRow("Versi", "1.0 · M2")
        SettingRow("Minimum Android", "8.0")
        SettingRow("Dibuat dengan", "Compose Multiplatform")

        Spacer(Modifier.height(Spacing.xxl))
    }

    if (quickPairOpen) {
        PairingDialog(
            isTv = false,
            onDismiss = { quickPairOpen = false },
            onPaired = { quickPairOpen = false },
        )
    }

    if (confirmClearDownloads) {
        AlertDialog(
            onDismissRequest = { confirmClearDownloads = false },
            containerColor = TvCinemaCard,
            title = { Text("Hapus semua download?", style = EditorialType.headlineSm, color = TvFocusWhite) },
            text = {
                Text(
                    text = buildString {
                        append(
                            "Semua file offline (${entries.size} judul · ${formatBytes(totalBytes)}) " +
                                "akan dihapus dari perangkat.",
                        )
                        if (active.isNotEmpty()) append(" Unduhan yang sedang berjalan juga dibatalkan.")
                        append(" Tindakan ini tidak bisa dibatalkan.")
                    },
                    style = EditorialType.bodySm,
                    color = TvCinemaMuted,
                )
            },
            confirmButton = {
                Text(
                    text = "Hapus semua",
                    style = EditorialType.button,
                    color = LiveRed,
                    modifier = Modifier
                        .tvClickable(focusScale = 1.06f) {
                            DownloadStore.active.toList().forEach { it.cancel() }
                            DownloadStore.entries.toList().forEach { DownloadStore.delete(it) }
                            confirmClearDownloads = false
                        }
                        .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                )
            },
            dismissButton = {
                Text(
                    text = "Batal",
                    style = EditorialType.button,
                    color = TvCinemaMuted,
                    modifier = Modifier
                        .tvClickable(focusScale = 1.06f) { confirmClearDownloads = false }
                        .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                )
            },
        )
    }
}

/**
 * Signed-out account block: login with any email or register with a plain
 * @gmail.com address. A successful login starts sync + realtime immediately
 * (the shell only watches the login flag).
 */
@Composable
private fun LoginForm(onLoggedIn: () -> Unit) {
    val scope = rememberCoroutineScope()
    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var authBusy by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    /** The token may have arrived while signed out; after login the device can register it. */
    suspend fun resendApnsToken() {
        val token = AppStorage.getString(APNS_TOKEN_KEY)?.trim().orEmpty()
        if (token.isEmpty()) return
        try {
            SharedBackendClient.registerPushToken(token)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            println("[Profile] registerPushToken failed: ${error.message}")
        }
    }

    fun submitAuth(register: Boolean) {
        if (authBusy) return
        val email = emailInput.trim()
        if (email.isEmpty() || passwordInput.isEmpty()) {
            authError = "Email dan password wajib diisi."
            return
        }
        scope.launch {
            authBusy = true
            authError = null
            try {
                if (register) {
                    SharedBackendClient.register(email, passwordInput)
                } else {
                    SharedBackendClient.login(email, passwordInput)
                }
                emailInput = ""
                passwordInput = ""
                SyncService.start()
                RealtimeHub.start()
                resendApnsToken()
                onLoggedIn()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                authError = error.message ?: ""
            } finally {
                authBusy = false
            }
        }
    }

    val cardShape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.md)
            .clip(cardShape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStroke, cardShape)
            .padding(Spacing.md),
    ) {
        Text(
            text = "Masuk untuk menyinkronkan riwayat, watchlist, dan perangkat.",
            style = EditorialType.bodySm,
            color = TvCinemaMuted,
        )
        Spacer(Modifier.height(Spacing.lg))
        AccountTextField(
            value = emailInput,
            onValueChange = { emailInput = it },
            placeholder = "Email",
            keyboardType = KeyboardType.Email,
        )
        Spacer(Modifier.height(Spacing.md))
        AccountTextField(
            value = passwordInput,
            onValueChange = { passwordInput = it },
            placeholder = "Password",
            password = true,
            keyboardType = KeyboardType.Password,
        )
        Spacer(Modifier.height(Spacing.lg))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            DarkPill(if (authBusy) "Memproses…" else "Masuk") {
                if (!authBusy) submitAuth(register = false)
            }
            DarkPill("Daftar") {
                if (!authBusy) submitAuth(register = true)
            }
        }
        if (authBusy) {
            Spacer(Modifier.height(Spacing.md))
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(Spacing.xxs),
                color = TvCinemaCrimson,
                trackColor = TvCinemaStroke,
            )
        }
        val error = authError
        if (error != null) {
            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = friendlyErrorMessage(error),
                style = EditorialType.caption,
                color = LiveRed,
            )
        }
    }
}

// ── Halaman akun (dibuka dengan mengetuk alamat Gmail) ──────────────────

/** One row of the account device list, reduced to what the account page shows. */
private data class AccountDevice(
    val id: String,
    val name: String,
    val platform: String,
    val online: Boolean,
)

/**
 * Account page: active-device rename, every device of the account with
 * presence + per-device logout, change password, and the session actions
 * (keluar, keluar semua perangkat, hapus akun).
 */
@Composable
private fun AccountScreen(
    email: String,
    onBack: () -> Unit,
    onLoggedOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()

    var accountEmail by remember { mutableStateOf(email.ifBlank { SharedBackendClient.currentUser?.email.orEmpty() }) }
    var currentDeviceId by remember { mutableStateOf(SharedBackendClient.currentDevice?.id) }
    var deviceName by remember { mutableStateOf(SharedBackendClient.currentDevice?.name.orEmpty()) }

    var accountBusy by remember { mutableStateOf(false) }
    var accountError by remember { mutableStateOf<String?>(null) }
    var devicesLoading by remember { mutableStateOf(false) }
    var devicesError by remember { mutableStateOf<String?>(null) }
    var devices by remember { mutableStateOf(emptyList<AccountDevice>()) }
    var refreshKey by remember { mutableStateOf(0) }
    var confirmDeleteAccount by remember { mutableStateOf(false) }
    var pairDialogOpen by remember { mutableStateOf(false) }

    var currentPasswordInput by remember { mutableStateOf("") }
    var newPasswordInput by remember { mutableStateOf("") }
    var confirmPasswordInput by remember { mutableStateOf("") }
    var passwordBusy by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var passwordNotice by remember { mutableStateOf<String?>(null) }

    var backendOnline by remember {
        mutableStateOf(RealtimeHub.isConnected || RealtimeHub.lastEvent != null)
    }

    LaunchedEffect(RealtimeHub.lastEvent) {
        val event = RealtimeHub.lastEvent ?: return@LaunchedEffect
        if (event.type == RealtimeEvent.Type.SessionRevoked) {
            SyncService.stop()
            RealtimeHub.stop()
            backendOnline = false
            onLoggedOut()
        } else if (SharedBackendClient.isLoggedIn) {
            backendOnline = true
        }
    }

    fun syncAccountState() {
        accountEmail = SharedBackendClient.currentUser?.email.orEmpty()
        currentDeviceId = SharedBackendClient.currentDevice?.id
        deviceName = SharedBackendClient.currentDevice?.name.orEmpty()
    }

    /** A [BackendException] still means the server answered, so only network failures are offline. */
    fun updateBackendStatus(error: Exception? = null) {
        backendOnline = error == null || error is BackendException
    }

    fun startBackendServices() {
        SyncService.start()
        RealtimeHub.start()
    }

    fun stopBackendServices() {
        SyncService.stop()
        RealtimeHub.stop()
        RealtimeHub.lastEvent = null
        backendOnline = false
    }

    suspend fun resendApnsToken() {
        val token = AppStorage.getString(APNS_TOKEN_KEY)?.trim().orEmpty()
        if (token.isEmpty()) return
        try {
            SharedBackendClient.registerPushToken(token)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            println("[Profile] registerPushToken failed: ${error.message}")
        }
    }

    fun runAccountAction(action: suspend () -> Unit) {
        if (accountBusy) return
        scope.launch {
            accountBusy = true
            accountError = null
            try {
                action()
                syncAccountState()
                if (SharedBackendClient.isLoggedIn) {
                    startBackendServices()
                    updateBackendStatus()
                    resendApnsToken()
                    refreshKey += 1
                } else {
                    // Signed out (logout/logout-all/delete): tear the session
                    // down instead of leaving sync and realtime running.
                    stopBackendServices()
                    devices = emptyList()
                    devicesError = null
                    onLoggedOut()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                accountError = error.message ?: ""
                updateBackendStatus(error)
            } finally {
                accountBusy = false
            }
        }
    }

    fun submitPasswordChange() {
        if (passwordBusy) return
        val current = currentPasswordInput
        val new = newPasswordInput
        val validation = when {
            current.isEmpty() -> "Password lama wajib diisi."
            new.length < 6 -> "Password baru minimal 6 karakter."
            new != confirmPasswordInput -> "Konfirmasi password tidak sama."
            else -> null
        }
        if (validation != null) {
            passwordError = validation
            passwordNotice = null
            return
        }
        scope.launch {
            passwordBusy = true
            passwordError = null
            passwordNotice = null
            try {
                SharedBackendClient.changePassword(current, new)
                currentPasswordInput = ""
                newPasswordInput = ""
                confirmPasswordInput = ""
                passwordNotice = "Password berhasil diubah."
                syncAccountState()
                updateBackendStatus()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                passwordError = error.message ?: ""
                updateBackendStatus(error)
            } finally {
                passwordBusy = false
            }
        }
    }

    // Device list refreshes when an action completes and every 10s while the
    // page is open, so online/offline presence follows the heartbeat.
    LaunchedEffect(refreshKey) {
        if (!SharedBackendClient.isLoggedIn) return@LaunchedEffect
        if (devices.isEmpty()) devicesLoading = true
        devicesError = null
        try {
            devices = SharedBackendClient.listDevices().mapNotNull { device ->
                val id = device.id.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                AccountDevice(
                    id = id,
                    name = device.name.ifBlank { "Perangkat" },
                    platform = device.platform,
                    online = device.online,
                )
            }
            backendOnline = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            devicesError = error.message ?: ""
            updateBackendStatus(error)
        }
        devicesLoading = false
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(10_000)
            refreshKey += 1
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .background(TvCinemaSurface)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TvCinemaInk)
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "‹ Kembali",
                style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                color = TvFocusWhite,
                modifier = Modifier
                    .tvClickable(focusScale = 1.04f, onClick = onBack)
                    .padding(vertical = Spacing.xs),
            )
        }
        HorizontalDivider(color = TvCinemaStroke)

        Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.lg)) {
            Text("AKUN", style = EditorialType.labelBlack, color = TvCinemaCrimson)
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = accountEmail.ifBlank { "Akun tanpa email" },
                style = EditorialType.headlineMd.copy(fontWeight = FontWeight.Bold),
                color = TvFocusWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HorizontalDivider(color = TvCinemaStroke)

        val deviceId = currentDeviceId
        Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
            Text("Nama perangkat aktif", style = EditorialType.caption, color = TvCinemaMuted)
            Spacer(Modifier.height(Spacing.xs))
            AccountTextField(
                value = deviceName,
                onValueChange = { deviceName = it },
                placeholder = "Android",
            )
            Spacer(Modifier.height(Spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (deviceId == null) {
                    DarkPill("Daftarkan perangkat") {
                        if (!accountBusy) {
                            runAccountAction {
                                SharedBackendClient.registerDevice(
                                    deviceName.trim().ifBlank { "Android" },
                                    DEVICE_PLATFORM,
                                    supportsTv = deviceSupportsTv(),
                                )
                            }
                        }
                    }
                } else {
                    DarkPill("Simpan nama") {
                        if (!accountBusy) {
                            val name = deviceName.trim()
                            if (name.isEmpty()) {
                                accountError = "Nama perangkat tidak boleh kosong."
                            } else {
                                runAccountAction { SharedBackendClient.renameDevice(deviceId, name) }
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = TvCinemaStroke)

        Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
            Text("PERANGKAT", style = EditorialType.labelBlack, color = TvFocusWhite)
            Spacer(Modifier.height(Spacing.sm))
            // Pairing is TV-initiated: the phone only scans the QR shown on the
            // TV to attach that TV to this account.
            val pairCardShape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(pairCardShape)
                    .background(TvCinemaCrimsonSoft)
                    .border(1.dp, TvCinemaCrimson.copy(alpha = 0.55f), pairCardShape)
                    .tvClickable(shape = pairCardShape, focusScale = 1.02f, onClickLabel = "Hubungkan TV") { pairDialogOpen = true }
                    .padding(horizontal = Spacing.md, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Hubungkan TV (Scan QR)",
                        style = EditorialType.bodySm.copy(fontWeight = FontWeight.Bold),
                        color = TvFocusWhite,
                    )
                    Spacer(Modifier.height(Spacing.xxs))
                    Text(
                        text = "Scan QR yang tampil di layar TV untuk menghubungkan TV ke akun ini.",
                        style = EditorialType.caption,
                        color = TvCinemaMuted,
                    )
                }
                Spacer(Modifier.width(Spacing.sm))
                Text("›", style = EditorialType.headlineSm, color = TvCinemaCrimson)
            }
            Spacer(Modifier.height(Spacing.md))
            if (devicesLoading && devices.isEmpty()) {
                Text("Memuat perangkat…", style = EditorialType.caption, color = TvCinemaMuted)
            }
            val listError = devicesError
            if (listError != null) {
                Text(
                    text = friendlyErrorMessage(listError),
                    style = EditorialType.caption,
                    color = LiveRed,
                )
            }
            if (!devicesLoading && listError == null && devices.isEmpty()) {
                Text(
                    text = "Belum ada perangkat terdaftar.",
                    style = EditorialType.caption,
                    color = TvCinemaMuted,
                )
            }
            devices.forEach { device ->
                Spacer(Modifier.height(Spacing.sm))
                val isCurrent = device.id == deviceId
                AccountDeviceRow(
                    device = device,
                    isCurrent = isCurrent,
                    onLogout = if (isCurrent) null else {
                        {
                            if (!accountBusy) {
                                runAccountAction { SharedBackendClient.logoutDevice(device.id) }
                            }
                        }
                    },
                )
            }
        }
        HorizontalDivider(color = TvCinemaStroke)

        Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
            Text("UBAH PASSWORD", style = EditorialType.labelBlack, color = TvFocusWhite)
            Spacer(Modifier.height(Spacing.sm))
            AccountTextField(
                value = currentPasswordInput,
                onValueChange = { currentPasswordInput = it },
                placeholder = "Password lama",
                password = true,
                keyboardType = KeyboardType.Password,
            )
            Spacer(Modifier.height(Spacing.md))
            AccountTextField(
                value = newPasswordInput,
                onValueChange = { newPasswordInput = it },
                placeholder = "Password baru (min. 6 karakter)",
                password = true,
                keyboardType = KeyboardType.Password,
            )
            Spacer(Modifier.height(Spacing.md))
            AccountTextField(
                value = confirmPasswordInput,
                onValueChange = { confirmPasswordInput = it },
                placeholder = "Konfirmasi password baru",
                password = true,
                keyboardType = KeyboardType.Password,
            )
            Spacer(Modifier.height(Spacing.lg))
            DarkPill(if (passwordBusy) "Menyimpan…" else "Simpan") {
                if (!passwordBusy) submitPasswordChange()
            }
            if (passwordBusy) {
                Spacer(Modifier.height(Spacing.md))
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(Spacing.xxs),
                    color = TvCinemaCrimson,
                    trackColor = TvCinemaStroke,
                )
            }
            val changeError = passwordError
            if (changeError != null) {
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = friendlyErrorMessage(changeError),
                    style = EditorialType.caption,
                    color = LiveRed,
                )
            }
            val changeNotice = passwordNotice
            if (changeNotice != null) {
                Spacer(Modifier.height(Spacing.sm))
                Text(text = changeNotice, style = EditorialType.caption, color = Success)
            }
        }
        HorizontalDivider(color = TvCinemaStroke)

        SmallSectionLabel("Sesi")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            DarkPill("Keluar") {
                if (!accountBusy) runAccountAction { SharedBackendClient.logout() }
            }
            DarkPill("Keluar semua perangkat") {
                if (!accountBusy) runAccountAction { SharedBackendClient.logoutAll() }
            }
            DarkPill("Hapus akun") {
                if (!accountBusy) confirmDeleteAccount = true
            }
        }
        if (accountBusy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(Spacing.xxs),
                color = TvCinemaCrimson,
                trackColor = TvCinemaStroke,
            )
        }
        val actionError = accountError
        if (actionError != null) {
            Text(
                text = friendlyErrorMessage(actionError),
                style = EditorialType.caption,
                color = LiveRed,
                modifier = Modifier
                    .padding(horizontal = Spacing.lg)
                    .padding(bottom = Spacing.md),
            )
        }
        HorizontalDivider(color = TvCinemaStroke)

        BackendStatusRow(online = backendOnline)
        SettingRow("Server backend", SharedBackendClient.baseUrl)
        Spacer(Modifier.height(Spacing.xxl))
    }

    if (pairDialogOpen) {
        PairingDialog(
            isTv = false,
            onDismiss = { pairDialogOpen = false },
            onPaired = {
                pairDialogOpen = false
                refreshKey += 1
            },
        )
    }

    if (confirmDeleteAccount) {
        AlertDialog(
            onDismissRequest = { if (!accountBusy) confirmDeleteAccount = false },
            containerColor = TvCinemaCard,
            title = {
                Text("Hapus akun?", style = EditorialType.headlineSm, color = TvFocusWhite)
            },
            text = {
                Text(
                    text = "Akun ${accountEmail.ifBlank { "ini" }} beserta perangkat, riwayat, " +
                        "dan watchlist di server akan dihapus permanen. Tindakan ini tidak bisa dibatalkan.",
                    style = EditorialType.bodySm,
                    color = TvCinemaMuted,
                )
            },
            confirmButton = {
                Text(
                    text = "Hapus akun",
                    style = EditorialType.button,
                    color = LiveRed,
                    modifier = Modifier
                        .tvClickable(focusScale = 1.06f) {
                            confirmDeleteAccount = false
                            runAccountAction { SharedBackendClient.deleteAccount() }
                        }
                        .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                )
            },
            dismissButton = {
                Text(
                    text = "Batal",
                    style = EditorialType.button,
                    color = TvCinemaMuted,
                    modifier = Modifier
                        .tvClickable(focusScale = 1.06f) { confirmDeleteAccount = false }
                        .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                )
            },
        )
    }
}

/**
 * Selectable preference stored in AppStorage under [storageKey].
 */
@Composable
private fun ChoiceSetting(
    label: String,
    storageKey: String,
    options: List<PrefOption>,
    default: String,
    note: ((selected: String) -> String?)? = null,
) {
    val initial = remember(storageKey) {
        AppStorage.getString(storageKey)
            ?.takeIf { saved -> options.any { it.value == saved } }
            ?: default
    }
    var selected by remember(storageKey) { mutableStateOf(initial) }
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
            Text(label, style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold), color = TvFocusWhite)
            Spacer(Modifier.height(Spacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                options.forEach { option ->
                    ChoicePill(
                        text = option.label,
                        selected = option.value == selected,
                        onClick = {
                            selected = option.value
                            AppStorage.putString(storageKey, option.value)
                        },
                    )
                }
            }
            val noteText = note?.invoke(selected)
            if (noteText != null) {
                Spacer(Modifier.height(Spacing.sm))
                Text(text = noteText, style = EditorialType.caption, color = TvCinemaMuted)
            }
        }
        HorizontalDivider(color = TvCinemaStroke)
    }
}

/** One row of label + value; long values truncate instead of wrapping. */
@Composable
private fun SettingRow(label: String, value: String) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold), color = TvFocusWhite)
            Spacer(Modifier.width(Spacing.lg))
            Text(
                text = value,
                style = EditorialType.bodySm,
                color = TvCinemaMuted,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider(color = TvCinemaStroke)
    }
}

/** Tappable navigation row with a chevron; dims when disabled. */
@Composable
private fun ActionRow(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .tvClickable(enabled = enabled, focusScale = 1.01f, onClick = onClick)
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                color = if (enabled) TvFocusWhite else Slate,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "›",
                style = EditorialType.headlineSm,
                color = if (enabled) TvCinemaMuted else Slate,
            )
        }
        HorizontalDivider(color = TvCinemaStroke)
    }
}

/** Sub-section label with crimson accent bar. */
@Composable
private fun SmallSectionLabel(title: String) {
    Column(Modifier.padding(horizontal = Spacing.lg)) {
        Spacer(Modifier.height(Spacing.xl))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(3.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(TvCinemaCrimson),
            )
            Spacer(Modifier.width(Spacing.sm))
            Text(
                text = title.uppercase(),
                style = EditorialType.labelBlack,
                color = TvFocusWhite,
            )
        }
        Spacer(Modifier.height(Spacing.sm))
        HorizontalDivider(color = TvCinemaStroke)
    }
}

/**
 * Version notice from the backend.
 */
@Composable
private fun UpdateNotice() {
    var updateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
    LaunchedEffect(Unit) {
        updateInfo = try {
            SharedBackendClient.getUpdateInfo()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
    val info = updateInfo ?: return
    if (info.latestVersion.isBlank() || info.latestVersion == CURRENT_APP_VERSION) return
    Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
        Text(
            text = "Update tersedia: v${info.latestVersion}",
            style = EditorialType.bodySm.copy(fontWeight = FontWeight.Bold),
            color = TvCinemaCrimson,
        )
        if (info.message.isNotBlank()) {
            Spacer(Modifier.height(Spacing.xxs))
            Text(info.message, style = EditorialType.caption, color = TvCinemaMuted)
        }
        if (info.url.isNotBlank()) {
            Spacer(Modifier.height(Spacing.xxs))
            Text(info.url, style = EditorialType.caption, color = TvCinemaMuted)
        }
    }
    HorizontalDivider(color = TvCinemaStroke)
}

/** Backend connection indicator: green when the last call (or realtime event) succeeded. */
@Composable
private fun BackendStatusRow(online: Boolean) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(Spacing.sm)
                    .background(if (online) Success else Slate, CircleShape),
            )
            Spacer(Modifier.width(Spacing.sm))
            Text("Koneksi backend", style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold), color = TvFocusWhite)
            Spacer(Modifier.width(Spacing.lg))
            Text(
                text = if (online) "Terhubung" else "Offline",
                style = EditorialType.bodySm,
                color = if (online) Success else TvCinemaMuted,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider(color = TvCinemaStroke)
    }
}

/** Paired device card with online dot, TV/HP platform badge, and per-device logout. */
@Composable
private fun AccountDeviceRow(
    device: AccountDevice,
    isCurrent: Boolean,
    onLogout: (() -> Unit)?,
) {
    val isTvDevice = device.platform.contains("tv", ignoreCase = true)
    val cardShape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStroke, cardShape)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (device.online) Success else Slate),
        )
        Spacer(Modifier.width(Spacing.sm))
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = device.name.ifBlank { "Perangkat" },
                    style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = TvFocusWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (isTvDevice) TvCinemaCrimsonSoft else TvCinemaGlassLight)
                        .border(
                            1.dp,
                            if (isTvDevice) TvCinemaCrimson.copy(alpha = 0.5f) else TvCinemaStroke,
                            RoundedCornerShape(5.dp),
                        )
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = if (isTvDevice) "TV" else "HP",
                        style = EditorialType.caption.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                        color = if (isTvDevice) TvCinemaCrimson else TvFocusWhite,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildString {
                    if (isCurrent) append("Perangkat ini · ")
                    append(if (device.online) "Online" else "Offline")
                },
                style = EditorialType.caption,
                color = if (device.online) Success else TvCinemaMuted,
            )
        }
        if (onLogout != null) {
            Spacer(Modifier.width(Spacing.md))
            Text(
                text = "Keluar",
                style = EditorialType.button,
                color = LiveRed,
                modifier = Modifier
                    .tvClickable(focusScale = 1.08f, onClick = onLogout)
                    .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
            )
        }
    }
}

/** Obsidian input field used by the account form. */
@Composable
private fun AccountTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val fieldShape = RoundedCornerShape(10.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        textStyle = EditorialType.body.copy(color = TvFocusWhite),
        singleLine = true,
        cursorBrush = SolidColor(TvCinemaCrimson),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(fieldShape)
                    .background(TvCinemaCardRaised)
                    .border(1.dp, TvCinemaStroke, fieldShape)
                    .padding(horizontal = Spacing.md, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(placeholder, style = EditorialType.bodySm, color = TvCinemaMuted)
                }
                innerTextField()
            }
        },
    )
}

/**
 * Obsidian Cinema card section for picking where offline downloads are stored
 * (internal storage, MicroSD card, or USB flash drives).
 */
@Composable
private fun StorageManagerSection(
    options: List<StorageOption>,
    selectedId: String,
    onRefresh: () -> Unit,
    onSelect: (StorageOption) -> Unit,
) {
    val cardShape = RoundedCornerShape(14.dp)
    val itemShape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.md)
            .clip(cardShape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStroke, cardShape)
            .padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Penyimpanan Unduhan",
                    style = EditorialType.bodySm.copy(fontWeight = FontWeight.Bold),
                    color = TvFocusWhite,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Pilih memori untuk menyimpan film offline",
                    style = EditorialType.caption,
                    color = TvCinemaMuted,
                )
            }
            Spacer(Modifier.width(Spacing.sm))
            DarkPill("Muat ulang", onClick = onRefresh)
        }

        if (options.isEmpty()) {
            Text(
                text = "Memuat daftar penyimpanan…",
                style = EditorialType.caption,
                color = TvCinemaMuted,
                modifier = Modifier.padding(vertical = Spacing.xs),
            )
        } else {
            options.forEach { option ->
                val isSelected = option.id == selectedId && option.isWritable
                val hasCapacity = option.totalBytes > 0L && option.freeBytes >= 0L
                val usedFraction = if (hasCapacity) {
                    ((option.totalBytes - option.freeBytes).toFloat() / option.totalBytes.toFloat())
                        .coerceIn(0f, 1f)
                } else {
                    0f
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(itemShape)
                        .background(if (isSelected) TvCinemaCrimsonSoft else TvCinemaCardRaised)
                        .border(
                            width = 1.dp,
                            color = when {
                                isSelected -> TvCinemaCrimson.copy(alpha = 0.65f)
                                option.isWritable -> TvCinemaStroke
                                else -> TvCinemaStroke.copy(alpha = 0.5f)
                            },
                            shape = itemShape,
                        )
                        .tvClickable(
                            shape = itemShape,
                            enabled = option.isWritable,
                            focusScale = 1.01f,
                            onClickLabel = "Pilih ${option.label}",
                        ) {
                            if (option.isWritable) onSelect(option)
                        }
                        .padding(Spacing.md),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = option.label,
                                style = EditorialType.bodySm.copy(fontWeight = FontWeight.Bold),
                                color = if (option.isWritable) TvFocusWhite else TvCinemaMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = option.subtitle,
                                style = EditorialType.caption,
                                color = if (option.isWritable) TvCinemaMuted else Slate,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(Spacing.sm))
                        when {
                            isSelected -> {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(percent = 50))
                                        .background(TvCinemaCrimson)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = "Aktif",
                                        style = EditorialType.caption.copy(fontWeight = FontWeight.Bold),
                                        color = TvFocusWhite,
                                    )
                                }
                            }
                            !option.isWritable -> {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(percent = 50))
                                        .background(TvCinemaCard)
                                        .border(1.dp, TvCinemaStroke, RoundedCornerShape(percent = 50))
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = "Belum siap",
                                        style = EditorialType.caption.copy(fontWeight = FontWeight.SemiBold),
                                        color = TvCinemaMuted,
                                    )
                                }
                            }
                            else -> {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(percent = 50))
                                        .background(TvCinemaGlassLight)
                                        .border(1.dp, TvCinemaStrokeMed, RoundedCornerShape(percent = 50))
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = "Pilih",
                                        style = EditorialType.caption.copy(fontWeight = FontWeight.SemiBold),
                                        color = TvFocusWhite,
                                    )
                                }
                            }
                        }
                    }

                    if (hasCapacity) {
                        Spacer(Modifier.height(Spacing.sm))
                        val barColor = when {
                            usedFraction >= 0.90f -> LiveRed
                            isSelected -> TvCinemaCrimson
                            else -> TvFocusWhite.copy(alpha = 0.75f)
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
                        Spacer(Modifier.height(Spacing.xs))
                        Text(
                            text = "${formatBytes(option.freeBytes)} bebas dari ${formatBytes(option.totalBytes)}",
                            style = EditorialType.caption,
                            color = TvCinemaMuted,
                        )
                    }
                }
            }
        }
    }
}

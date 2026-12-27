package com.anyfilm.app.ui.tv

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.PlatformBackHandler
import com.anyfilm.app.data.backend.PairingInitiateResponse
import com.anyfilm.app.data.backend.SharedBackendClient
import com.anyfilm.app.theme.AppFontFamily
import com.anyfilm.app.theme.LiveRed
import com.anyfilm.app.theme.Spacing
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
import com.anyfilm.app.ui.components.QrCodeView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.time.TimeSource

private const val TV_PAIRING_POLL_MS = 3_000L
private const val TV_PAIRING_DONE_HOLD_MS = 1_200L
private const val TV_PAIRING_RENEW_DELAY_MS = 1_500L
private const val TV_PAIRING_MAX_AUTO_RENEWS = 3

private val QrCardSize = 328.dp
private val QrContentPadding = 20.dp

private const val MSG_INITIATE_FAILED =
    "Tidak bisa membuat QR. Periksa koneksi internet TV, lalu coba lagi."
private const val MSG_HANDOFF_INCOMPLETE = "Sesi dari HP tidak lengkap. Silakan coba lagi."
private const val MSG_PAIRING_FAILED = "Pairing gagal. Silakan coba lagi."
private const val MSG_QR_KEEP_EXPIRING =
    "QR terus kedaluwarsa. Periksa koneksi internet TV, lalu coba lagi."

/**
 * Full-screen 10-foot TV pairing surface — QR only.
 *
 * The TV shows a large, high-contrast QR that a signed-in phone scans from the
 * AnyFilm app. Nothing here ever renders a typeable code: the opaque token
 * only travels inside [PairingInitiateResponse.qrPayload] (or the fallback deep
 * link) and as the internal poll key.
 *
 * The screen polls the backend every 3 seconds with the private poll token,
 * adopts the handed-off account on `done` and reports the paired device name
 * through [onPaired]. Expired or nearly-expired QR sessions are renewed
 * automatically after a short delay. The flow is mandatory when [onBack] is
 * null (first-run setup).
 */
@Composable
fun TvPairingScreen(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onPaired: (deviceName: String?) -> Unit,
) {
    val client = SharedBackendClient
    val currentOnPaired by rememberUpdatedState(onPaired)
    var session by remember { mutableStateOf<PairingInitiateResponse?>(null) }
    var statusText by remember { mutableStateOf("Menyiapkan QR…") }
    var progress by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    var configuring by remember { mutableStateOf(false) }
    var doneName by remember { mutableStateOf<String?>(null) }
    var renewing by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    val retryFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }

    if (onBack != null) {
        // Swallow back during the brief "Terhubung" hold so the redirect to
        // Home is not interrupted once the handoff was already adopted.
        PlatformBackHandler(enabled = true) { if (!done) onBack() }
    }

    LaunchedEffect(attempt) {
        session = null
        error = null
        done = false
        configuring = false
        doneName = null
        renewing = false
        progress = 0
        statusText = "Menyiapkan QR…"
        var autoRenews = 0
        while (true) {
            if (autoRenews > 0) {
                // Auto-renew: never tight-loop, always wait before asking for
                // a fresh session and tell the viewer why the QR is changing.
                session = null
                configuring = false
                renewing = true
                progress = 0
                statusText = "QR kedaluwarsa — membuat QR baru…"
                delay(TV_PAIRING_RENEW_DELAY_MS)
            }
            val fresh = try {
                client.initiatePairing()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                renewing = false
                error = MSG_INITIATE_FAILED
                statusText = ""
                return@LaunchedEffect
            }
            session = fresh
            renewing = false
            statusText = "Menunggu HP scan QR…"

            val expiresIn = fresh.expiresInSeconds
            // Only track client-side near-expiry when the backend gives us a
            // sane TTL; otherwise we rely on the server reporting "expired".
            val renewMargin = if (expiresIn >= 30) (expiresIn / 6).coerceIn(5, 15) else 0
            val startedAt = TimeSource.Monotonic.markNow()
            var renewNeeded = false
            while (!renewNeeded) {
                delay(TV_PAIRING_POLL_MS)
                if (renewMargin > 0 && !configuring) {
                    val elapsed = startedAt.elapsedNow().inWholeSeconds
                    val remaining = expiresIn.toLong() - elapsed
                    if (remaining <= renewMargin.toLong()) {
                        renewNeeded = true
                        break
                    }
                }
                val status = try {
                    client.checkPairingStatus(fresh.qrToken, fresh.pollToken)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null // Transient network blip: keep the QR up and poll again.
                }
                if (status == null) continue
                progress = (status.progress ?: progress).coerceIn(0, 100)
                when (status.status) {
                    "done" -> {
                        val adopted = try {
                            client.adoptPairingHandoff(status.handoff)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            false
                        }
                        if (!adopted) {
                            session = null
                            configuring = false
                            error = MSG_HANDOFF_INCOMPLETE
                            statusText = ""
                            return@LaunchedEffect
                        }
                        configuring = false
                        progress = 100
                        doneName = status.completedByName ?: status.deviceName
                        statusText = "Terhubung"
                        done = true
                        delay(TV_PAIRING_DONE_HOLD_MS)
                        currentOnPaired(doneName)
                        return@LaunchedEffect
                    }
                    "configuring" -> {
                        configuring = true
                        statusText = "Menunggu konfirmasi nama TV dari HP…"
                        if (progress < 50) progress = 50
                    }
                    "expired" -> {
                        configuring = false
                        renewNeeded = true
                    }
                    "failed" -> {
                        session = null
                        configuring = false
                        error = MSG_PAIRING_FAILED
                        statusText = ""
                        return@LaunchedEffect
                    }
                    "confirmed" -> {
                        statusText = "Menyelesaikan…"
                        if (progress < 80) progress = 80
                    }
                    else -> {
                        configuring = false
                        statusText = "Menunggu HP scan QR…"
                    }
                }
            }
            if (renewNeeded) {
                autoRenews += 1
                if (autoRenews > TV_PAIRING_MAX_AUTO_RENEWS) {
                    session = null
                    renewing = false
                    error = MSG_QR_KEEP_EXPIRING
                    statusText = ""
                    return@LaunchedEffect
                }
            }
        }
    }

    // Remote focus: error → "Coba lagi" pill; otherwise the back pill when
    // present. Without [onBack] and without an error there is nothing to focus
    // (no focus trap) — the screen advances on its own once paired.
    LaunchedEffect(error, attempt) {
        delay(120)
        if (error != null) {
            runCatching { retryFocus.requestFocus() }
        } else if (onBack != null) {
            runCatching { backFocus.requestFocus() }
        }
    }

    val hasError = error != null

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TvCinemaInk)
            .drawBehind {
                // Subtle obsidian-cinema ambient vignette strictly BEHIND content
                // so the pure-white QR card is never tinted or dimmed.
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(TvCinemaCrimson.copy(alpha = 0.11f), Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.14f),
                        radius = size.width * 0.44f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(TvCinemaSurface.copy(alpha = 0.85f), Color.Transparent),
                        center = Offset(size.width * 0.28f, size.height * 0.54f),
                        radius = size.width * 0.42f,
                    ),
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 56.dp, vertical = 26.dp),
        ) {
            // Top strip: optional back pill + brand.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    Box(
                        modifier = Modifier
                            .focusRequester(backFocus)
                            .tvClickable(
                                shape = TvPillShape,
                                focusScale = 1.06f,
                                glowColor = TvFocusWhite,
                            ) { if (!done) onBack() }
                            .background(TvCinemaCardRaised, TvPillShape)
                            .border(1.dp, TvCinemaStroke, TvPillShape)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "← Kembali",
                            color = TvFocusWhite,
                            fontFamily = AppFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Spacer(Modifier.width(Spacing.lg))
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .background(TvCinemaCrimson, RoundedCornerShape(7.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "AF",
                        color = TvFocusWhite,
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 13.sp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "ANYFILM",
                    color = TvFocusWhite,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 16.sp,
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "·  PAIRING TV",
                    color = TvCinemaMuted,
                    fontFamily = AppFontFamily,
                    fontSize = 12.sp,
                    letterSpacing = 1.5.sp,
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .background(TvCinemaCardRaised, RoundedCornerShape(8.dp))
                        .border(1.dp, TvCinemaStroke, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "UNTUK TV",
                        color = TvCinemaMuted,
                        fontFamily = AppFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (configuring && !done && !hasError) {
                    TvSetupPanel()
                } else {
                    QrPanel(
                        session = session,
                        done = done,
                        failed = hasError,
                    )
                }
                Spacer(Modifier.width(52.dp))
                Column(modifier = Modifier.widthIn(min = 440.dp, max = 540.dp)) {
                    StatusChip(
                        done = done,
                        hasError = hasError,
                        label = when {
                            hasError -> "GAGAL"
                            done -> "TERHUBUNG"
                            configuring -> "SETUP DI HP"
                            renewing -> "MEMPERBARUI QR"
                            session == null -> "MENYIAPKAN QR"
                            else -> "MENUNGGU HP"
                        },
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = when {
                            done -> "Terhubung"
                            hasError -> "Koneksi terputus"
                            configuring -> "Menyiapkan TV…"
                            else -> "Pindai QR dari HP"
                        },
                        color = TvFocusWhite,
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 36.sp,
                        lineHeight = 42.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    when {
                        done -> {
                            Text(
                                text = doneName?.takeIf { it.isNotBlank() }
                                    ?.let { "$it terhubung. Membuka beranda…" }
                                    ?: "Akun kamu sudah aktif di TV ini. Membuka beranda…",
                                color = TvCinemaMuted,
                                fontFamily = AppFontFamily,
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                            )
                        }
                        hasError -> {
                            Text(
                                text = error.orEmpty(),
                                color = LiveRed,
                                fontFamily = AppFontFamily,
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                            )
                            Spacer(Modifier.height(20.dp))
                            TvActionPill(
                                text = "Coba lagi",
                                modifier = Modifier.focusRequester(retryFocus),
                                onClick = {
                                    error = null
                                    attempt += 1
                                },
                            )
                        }
                        configuring -> {
                            Text(
                                text = "HP sudah terhubung. Beri nama TV ini di HP Anda lalu ketuk Simpan untuk menyelesaikan.",
                                color = TvCinemaMuted,
                                fontFamily = AppFontFamily,
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                            )
                        }
                        else -> {
                            Text(
                                text = "Buka AnyFilm di HP yang sudah login, lalu pindai QR ini.",
                                color = TvCinemaMuted,
                                fontFamily = AppFontFamily,
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                            )
                            Spacer(Modifier.height(18.dp))
                            InstructionStep("1", "Buka AnyFilm di HP → ketuk email/akun → Perangkat")
                            InstructionStep("2", "Pilih “Pairing ke TV” lalu scan QR ini")
                            InstructionStep("3", "Beri nama TV di HP lalu ketuk Simpan")
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Pairing hanya bisa dari HP yang sudah login.",
                                color = TvCinemaMuted.copy(alpha = 0.85f),
                                fontFamily = AppFontFamily,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                            )
                        }
                    }

                    if (!hasError) {
                        Spacer(Modifier.height(20.dp))
                        PairingProgress(progress = progress, done = done)
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!done) {
                                PulsingDot()
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                text = statusText.ifBlank { if (done) "Terhubung" else "Menyiapkan QR…" },
                                color = if (done) Success else TvCinemaMuted,
                                fontFamily = AppFontFamily,
                                fontSize = 14.sp,
                                fontWeight = if (done) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Text(
                text = when {
                    hasError -> "Tekan OK pada “Coba lagi” untuk mengulang"
                    onBack != null -> "Tekan Kembali untuk keluar · OK untuk konfirmasi"
                    else -> "Layar ini akan lanjut otomatis setelah terhubung"
                },
                color = TvCinemaMuted.copy(alpha = 0.72f),
                fontFamily = AppFontFamily,
                fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Sleek obsidian cinema setup card shown on the TV once the phone has scanned
 * the QR and is naming the TV (`status == "configuring"`).
 */
@Composable
private fun TvSetupPanel() {
    val cardShape = RoundedCornerShape(24.dp)
    val transition = rememberInfiniteTransition(label = "tv-setup-ring")
    val outerScale by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "tv-setup-outer-scale",
    )
    val outerAlpha by transition.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.62f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "tv-setup-outer-alpha",
    )

    Box(
        modifier = Modifier
            .size(QrCardSize)
            .clip(cardShape)
            .background(TvCinemaCard)
            .border(1.5.dp, TvCinemaStrokeMed, cardShape)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(TvCinemaCrimson.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.44f),
                        radius = size.width * 0.56f,
                    ),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(152.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(144.dp)
                        .graphicsLayer {
                            scaleX = outerScale
                            scaleY = outerScale
                            alpha = outerAlpha
                        }
                        .border(2.dp, TvCinemaCrimson, CircleShape),
                )
                Box(
                    modifier = Modifier
                        .size(112.dp)
                        .border(1.5.dp, TvFocusWhite.copy(alpha = 0.35f), CircleShape)
                        .background(TvCinemaCardRaised, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .width(54.dp)
                                .height(34.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(2.dp, TvFocusWhite, RoundedCornerShape(6.dp))
                                .background(TvCinemaInk),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Success),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(TvFocusWhite.copy(alpha = 0.8f)),
                        )
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = "MODE SETUP",
                color = TvFocusWhite,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 15.sp,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Success),
                )
                Text(
                    text = "HP TERHUBUNG",
                    color = Success,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 1.2.sp,
                )
            }
        }
    }
}

/**
 * High-contrast QR tile: pure solid `#FFFFFF` card with generous quiet-zone
 * padding and pure `#000000` modules — zero overlays or scrims over the QR.
 */
@Composable
private fun QrPanel(session: PairingInitiateResponse?, done: Boolean, failed: Boolean) {
    val cardShape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .size(QrCardSize)
            .clip(cardShape)
            .background(Color.White)
            .border(2.dp, TvCinemaStrokeMed, cardShape)
            .padding(QrContentPadding),
        contentAlignment = Alignment.Center,
    ) {
        when {
            done -> DoneBadge()
            failed -> QrUnavailable()
            session == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = TvCinemaCrimson, strokeWidth = 3.dp)
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Menyiapkan QR…",
                    color = TvCinemaCard,
                    fontFamily = AppFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            else -> {
                QrCodeView(
                    data = pairingQrPayload(session),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/**
 * The QR payload. Prefers the backend-provided deep link; if it is blank we
 * build the same deep link shape the phone expects from the session fields.
 * The opaque token only ever appears inside the encoded QR, never as text.
 */
private fun pairingQrPayload(session: PairingInitiateResponse): String {
    val payload = session.qrPayload.trim()
    if (payload.isNotEmpty()) return payload
    return "anyfilm://pair?token=${session.qrToken}&server=${session.serverUrl}"
}

/** Shown inside the QR tile when a session failed and a retry is needed. */
@Composable
private fun QrUnavailable() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(LiveRed.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "!",
                color = LiveRed,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 34.sp,
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "QR belum tersedia",
            color = TvCinemaCard,
            fontFamily = AppFontFamily,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun StatusChip(done: Boolean, hasError: Boolean, label: String) {
    val color = when {
        hasError -> LiveRed
        done -> Success
        else -> TvCinemaCrimson
    }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.18f))
            .border(1.dp, color.copy(alpha = 0.42f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!done && !hasError) {
            PulsingDot(color)
        } else {
            Box(Modifier.size(8.dp).background(color, CircleShape))
        }
        Text(
            text = label,
            color = TvFocusWhite,
            fontFamily = AppFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.2.sp,
        )
    }
}

@Composable
private fun PulsingDot(color: Color = TvCinemaCrimson) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha = transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse-alpha",
    )
    Box(
        Modifier
            .size(8.dp)
            .graphicsLayer { this.alpha = alpha.value }
            .background(color, CircleShape),
    )
}

@Composable
private fun InstructionStep(number: String, text: String) {
    Row(
        modifier = Modifier.padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .background(TvCinemaCrimsonSoft, CircleShape)
                .border(1.dp, TvCinemaCrimson.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number,
                color = TvFocusWhite,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 13.sp,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = text,
            color = TvFocusWhite,
            fontFamily = AppFontFamily,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun PairingProgress(progress: Int, done: Boolean) {
    val fraction by animateFloatAsState(
        targetValue = (progress.coerceIn(0, 100)) / 100f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "pairing-progress",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(TvCinemaCardRaised),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(6.dp)
                .clip(CircleShape)
                .background(if (done) Success else TvCinemaCrimson),
        )
    }
}

/** Primary TV action pill: crisp white fill with obsidian ink text and white focus halo. */
@Composable
private fun TvActionPill(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .tvClickable(
                shape = TvPillShape,
                focusScale = 1.07f,
                glowColor = TvFocusWhite,
                onClick = onClick,
            )
            .background(TvFocusWhite, TvPillShape)
            .padding(horizontal = 34.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = TvCinemaInk,
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Black,
            fontSize = 17.sp,
            letterSpacing = 0.3.sp,
        )
    }
}

@Composable
private fun DoneBadge() {
    var popped by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { popped = true }
    val scale by animateFloatAsState(
        targetValue = if (popped) 1f else 0.4f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "tv-pairing-done",
    )
    Box(
        modifier = Modifier
            .size(112.dp)
            .scale(scale)
            .background(Success, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "✓",
            color = TvCinemaInk,
            fontWeight = FontWeight.Black,
            fontSize = 48.sp,
        )
    }
}

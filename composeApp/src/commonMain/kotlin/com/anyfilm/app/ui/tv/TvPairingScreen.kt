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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.PlatformBackHandler
import com.anyfilm.app.data.backend.PairingInitiateResponse
import com.anyfilm.app.data.backend.SharedBackendClient
import com.anyfilm.app.theme.AppFontFamily
import com.anyfilm.app.theme.CanvasDark
import com.anyfilm.app.theme.Graphite
import com.anyfilm.app.theme.Ink
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.LiveRed
import com.anyfilm.app.theme.Spacing
import com.anyfilm.app.theme.Success
import com.anyfilm.app.theme.TextHeadline
import com.anyfilm.app.theme.TextSecondary
import com.anyfilm.app.ui.components.QrCodeView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.time.TimeSource

private const val TV_PAIRING_POLL_MS = 3_000L
private const val TV_PAIRING_DONE_HOLD_MS = 1_200L
private const val TV_PAIRING_RENEW_DELAY_MS = 1_500L
private const val TV_PAIRING_MAX_AUTO_RENEWS = 3

private val QrCardSize = 320.dp
private val QrFrameWidth = 8.dp
private val QrContentPadding = 14.dp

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
 * AnyFilm app. Nothing here ever renders the pairing code as text: the code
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
                if (renewMargin > 0) {
                    val elapsed = startedAt.elapsedNow().inWholeSeconds
                    val remaining = expiresIn.toLong() - elapsed
                    if (remaining <= renewMargin.toLong()) {
                        renewNeeded = true
                        break
                    }
                }
                val status = try {
                    client.checkPairingStatus(fresh.pairingCode, fresh.pollToken)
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
                            error = MSG_HANDOFF_INCOMPLETE
                            statusText = ""
                            return@LaunchedEffect
                        }
                        progress = 100
                        doneName = status.completedByName ?: status.deviceName
                        statusText = "Terhubung"
                        done = true
                        delay(TV_PAIRING_DONE_HOLD_MS)
                        currentOnPaired(doneName)
                        return@LaunchedEffect
                    }
                    "expired" -> {
                        renewNeeded = true
                    }
                    "failed" -> {
                        session = null
                        error = MSG_PAIRING_FAILED
                        statusText = ""
                        return@LaunchedEffect
                    }
                    "confirmed" -> {
                        statusText = "Menyelesaikan…"
                        if (progress < 80) progress = 80
                    }
                    else -> statusText = "Menunggu HP scan QR…"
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
            .background(CanvasDark)
            .drawWithContent {
                drawContent()
                // Static warm ambience; drawn once per frame only when the
                // content itself redraws, never drives recomposition.
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF3A2410), Color(0x00000000)),
                        center = Offset(size.width * 0.30f, size.height * 0.52f),
                        radius = size.width * 0.46f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF2A1708), Color(0x00000000)),
                        center = Offset(size.width * 0.88f, size.height * 0.08f),
                        radius = size.width * 0.30f,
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
                            .tvClickable(shape = TvPillShape, focusScale = 1.06f) { if (!done) onBack() }
                            .background(Color.White.copy(alpha = 0.08f), TvPillShape)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "← Kembali",
                            color = TextHeadline,
                            fontFamily = AppFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.width(Spacing.lg))
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .background(JazeeraOrange, RoundedCornerShape(7.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "AF",
                        color = Ink,
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 13.sp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "ANYFILM",
                    color = TextHeadline,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 16.sp,
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "·  PAIRING TV",
                    color = TextSecondary,
                    fontFamily = AppFontFamily,
                    fontSize = 12.sp,
                    letterSpacing = 1.5.sp,
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "UNTUK TV",
                        color = TextSecondary,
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
                QrPanel(
                    session = session,
                    done = done,
                    failed = hasError,
                )
                Spacer(Modifier.width(52.dp))
                Column(modifier = Modifier.widthIn(min = 440.dp, max = 540.dp)) {
                    StatusChip(
                        done = done,
                        hasError = hasError,
                        label = when {
                            hasError -> "GAGAL"
                            done -> "TERHUBUNG"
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
                            else -> "Pindai QR dari HP"
                        },
                        color = TextHeadline,
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp,
                        lineHeight = 40.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    when {
                        done -> {
                            Text(
                                text = doneName?.takeIf { it.isNotBlank() }
                                    ?.let { "$it terhubung. Membuka beranda…" }
                                    ?: "Akun kamu sudah aktif di TV ini. Membuka beranda…",
                                color = TextSecondary,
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
                        else -> {
                            Text(
                                text = "Buka AnyFilm di HP yang sudah login, lalu pindai QR ini.",
                                color = TextSecondary,
                                fontFamily = AppFontFamily,
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                            )
                            Spacer(Modifier.height(18.dp))
                            InstructionStep("1", "Buka AnyFilm di HP → ketuk email/akun → Perangkat")
                            InstructionStep("2", "pilih “Pairing ke TV” lalu scan QR ini")
                            InstructionStep("3", "TV otomatis masuk ke beranda")
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Pairing hanya bisa dari HP yang sudah login.",
                                color = TextSecondary.copy(alpha = 0.85f),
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
                                color = if (done) Success else TextSecondary,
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
                color = TextSecondary.copy(alpha = 0.62f),
                fontFamily = AppFontFamily,
                fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * The QR "hero" tile: a breathing warm glow frame around a pure white card so
 * the black modules keep maximum contrast at TV distance.
 */
@Composable
private fun QrPanel(session: PairingInitiateResponse?, done: Boolean, failed: Boolean) {
    val cardShape = RoundedCornerShape(28.dp)
    val glowTransition = rememberInfiniteTransition(label = "qr-glow")
    val glowAlpha by glowTransition.animateFloat(
        initialValue = 0.70f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "qr-glow-alpha",
    )
    Box(
        modifier = Modifier
            .size(QrCardSize + QrFrameWidth * 2)
            .drawBehind {
                // Read in the draw phase only: a subtle breathing glow that
                // never triggers recomposition.
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            TvGlowColor.copy(alpha = 0.58f * glowAlpha),
                            JazeeraOrange.copy(alpha = 0.22f * glowAlpha),
                            TvGlowColor.copy(alpha = 0.46f * glowAlpha),
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    ),
                    cornerRadius = CornerRadius(36.dp.toPx(), 36.dp.toPx()),
                )
            }
            .padding(QrFrameWidth),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .shadow(
                    elevation = 24.dp,
                    shape = cardShape,
                    clip = false,
                    ambientColor = TvGlowColor,
                    spotColor = TvGlowColor,
                )
                .clip(cardShape)
                .background(Color.White)
                .padding(QrContentPadding),
            contentAlignment = Alignment.Center,
        ) {
            when {
                done -> DoneBadge()
                failed -> QrUnavailable()
                session == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = JazeeraOrange, strokeWidth = 3.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Menyiapkan QR…",
                        color = Color(0xFF444444),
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
                    QrCornerBrackets()
                }
            }
        }
    }
}

/**
 * The QR payload. Prefers the backend-provided deep link; if it is blank we
 * build the same deep link shape the phone expects from the session fields.
 * The pairing code only ever appears inside the encoded QR, never as text.
 */
private fun pairingQrPayload(session: PairingInitiateResponse): String {
    val payload = session.qrPayload.trim()
    if (payload.isNotEmpty()) return payload
    return "anyfilm://pair?code=${session.pairingCode}&server=${session.serverUrl}"
}

/** Static corner brackets drawn in the QR quiet zone; they never cover modules. */
@Composable
private fun QrCornerBrackets() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithContent {
                drawContent()
                val inset = 2.dp.toPx()
                val len = 20.dp.toPx()
                val sw = 3.dp.toPx()
                val c = JazeeraOrange
                val left = inset
                val top = inset
                val right = size.width - inset
                val bottom = size.height - inset
                drawLine(c, Offset(left, top), Offset(left + len, top), sw, StrokeCap.Round)
                drawLine(c, Offset(left, top), Offset(left, top + len), sw, StrokeCap.Round)
                drawLine(c, Offset(right, top), Offset(right - len, top), sw, StrokeCap.Round)
                drawLine(c, Offset(right, top), Offset(right, top + len), sw, StrokeCap.Round)
                drawLine(c, Offset(left, bottom), Offset(left + len, bottom), sw, StrokeCap.Round)
                drawLine(c, Offset(left, bottom), Offset(left, bottom - len), sw, StrokeCap.Round)
                drawLine(c, Offset(right, bottom), Offset(right - len, bottom), sw, StrokeCap.Round)
                drawLine(c, Offset(right, bottom), Offset(right, bottom - len), sw, StrokeCap.Round)
            },
    )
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
            color = Color(0xFF444444),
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
        else -> JazeeraOrange
    }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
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
            color = color,
            fontFamily = AppFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.2.sp,
        )
    }
}

@Composable
private fun PulsingDot(color: Color = JazeeraOrange) {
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
                .background(JazeeraOrange.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number,
                color = JazeeraOrange,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 13.sp,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = text,
            color = TextHeadline,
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
            .background(Graphite),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(6.dp)
                .clip(CircleShape)
                .background(if (done) Success else JazeeraOrange),
        )
    }
}

/** Primary TV action pill (same shape/language as the onboarding CTA). */
@Composable
private fun TvActionPill(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .tvClickable(shape = TvPillShape, focusScale = 1.06f, onClick = onClick)
            .background(JazeeraOrange, TvPillShape)
            .padding(horizontal = 34.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = Ink,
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
            color = Ink,
            fontWeight = FontWeight.Black,
            fontSize = 48.sp,
        )
    }
}

package com.anyfilm.app.ui.tv

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.anyfilm.app.theme.SurfaceDark
import com.anyfilm.app.theme.TextHeadline
import com.anyfilm.app.theme.TextSecondary
import com.anyfilm.app.ui.components.DarkPill
import com.anyfilm.app.ui.components.QrCodeView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private const val TV_PAIRING_POLL_MS = 3_000L
private const val TV_PAIRING_DONE_HOLD_MS = 1_500L
private val QrCardSize = 268.dp

/**
 * Full-screen 10-foot TV pairing surface.
 *
 * Shows a QR code (scanned by the phone), polls the backend every 3 seconds
 * with the private poll token, adopts the handed-off account on `done` and
 * reports the paired device name through [onPaired]. The flow is mandatory
 * when [onBack] is null (first-run setup).
 */
@Composable
fun TvPairingScreen(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onPaired: (deviceName: String?) -> Unit,
) {
    val client = SharedBackendClient
    var initiated by remember { mutableStateOf<PairingInitiateResponse?>(null) }
    var statusText by remember { mutableStateOf<String?>("Menyiapkan kode pairing…") }
    var progress by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    var doneName by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    val retryFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }

    if (onBack != null) {
        PlatformBackHandler(enabled = true) { onBack() }
    }

    LaunchedEffect(attempt) {
        initiated = null
        error = null
        done = false
        doneName = null
        progress = 0
        statusText = "Menyiapkan kode pairing…"
        try {
            val session = client.initiatePairing()
            initiated = session
            statusText = "Menunggu HP…"
            while (true) {
                delay(TV_PAIRING_POLL_MS)
                val status = try {
                    client.checkPairingStatus(session.pairingCode, session.pollToken)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null // transient network blip: keep polling
                }
                if (status == null) continue
                progress = (status.progress ?: progress).coerceIn(0, 100)
                when (status.status) {
                    "done" -> {
                        val adopted = client.adoptPairingHandoff(status.handoff)
                        if (!adopted) {
                            error = "Sesi dari HP tidak lengkap. Coba pairing ulang."
                            statusText = null
                            return@LaunchedEffect
                        }
                        progress = 100
                        doneName = status.completedByName ?: status.deviceName
                        statusText = "Terhubung"
                        done = true
                        delay(TV_PAIRING_DONE_HOLD_MS)
                        onPaired(doneName)
                        return@LaunchedEffect
                    }
                    "expired", "failed" -> {
                        error = status.error ?: if (status.status == "expired") {
                            "QR kedaluwarsa. Coba lagi."
                        } else {
                            "Pairing gagal. Coba lagi."
                        }
                        statusText = null
                        return@LaunchedEffect
                    }
                    "confirmed" -> {
                        statusText = "Menyelesaikan…"
                        if (progress < 80) progress = 80
                    }
                    else -> statusText = "Menunggu HP…"
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message?.takeIf { it.isNotBlank() } ?: "Tidak bisa memulai pairing."
            statusText = null
        }
    }

    // Remote focus: error → retry pill, otherwise the back pill when present.
    LaunchedEffect(error) {
        delay(120)
        if (error != null) {
            runCatching { retryFocus.requestFocus() }
        } else if (onBack != null) {
            runCatching { backFocus.requestFocus() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasDark)
            .drawWithContent {
                drawContent()
                // Warm ambience behind the QR panel; static, no per-frame cost.
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF3A2410), Color(0x00000000)),
                        center = Offset(size.width * 0.30f, size.height * 0.52f),
                        radius = size.width * 0.42f,
                    ),
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 56.dp, vertical = 28.dp),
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
                            .tvClickable(shape = TvPillShape, focusScale = 1.06f) { onBack() }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text("‹ Kembali", color = TextSecondary, fontSize = 14.sp, fontFamily = AppFontFamily)
                    }
                    Spacer(Modifier.width(Spacing.lg))
                }
                Box(
                    modifier = Modifier.size(28.dp).background(JazeeraOrange, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("AF", color = Ink, fontWeight = FontWeight.Black, fontSize = 12.sp)
                }
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = "ANYFILM",
                    color = TextHeadline,
                    fontWeight = FontWeight.Black,
                    fontSize = 15.sp,
                    letterSpacing = 1.sp,
                )
                Spacer(Modifier.width(Spacing.md))
                Text("·  PAIRING TV", color = TextSecondary, fontSize = 12.sp, letterSpacing = 1.5.sp)
            }

            Spacer(Modifier.weight(1f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                QrPanel(
                    session = initiated,
                    done = done,
                )
                Spacer(Modifier.width(56.dp))
                Column(
                    modifier = Modifier.widthIn(max = 520.dp),
                ) {
                    StatusChip(done = done, hasError = error != null)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = when {
                            done -> "Terhubung"
                            error != null -> "Pairing terputus"
                            else -> "Pindai QR dari HP"
                        },
                        color = TextHeadline,
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 30.sp,
                        lineHeight = 36.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    if (done) {
                        Text(
                            text = doneName?.takeIf { it.isNotBlank() }?.let { "$it terhubung. Membuka beranda…" }
                                ?: "Akun kamu sudah aktif di TV ini. Membuka beranda…",
                            color = TextSecondary,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                        )
                    } else if (error != null) {
                        Text(
                            text = error.orEmpty(),
                            color = LiveRed,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                        )
                        Spacer(Modifier.height(18.dp))
                        DarkPill(text = "Coba lagi", modifier = Modifier.focusRequester(retryFocus)) {
                            attempt += 1
                        }
                    } else {
                        Text(
                            text = "Buka AnyFilm di HP yang sudah login, lalu pilih “Hubungkan TV” untuk memindai QR ini.",
                            color = TextSecondary,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                        )
                        Spacer(Modifier.height(18.dp))
                        InstructionStep("1", "Buka aplikasi AnyFilm di HP")
                        InstructionStep("2", "Profil → Hubungkan TV → Pairing")
                        InstructionStep("3", "Scan QR ini dengan kamera HP")
                        initiated?.pairingCode?.takeIf { it.isNotBlank() }?.let { code ->
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Atau masukkan kode: ${code.chunked(3).joinToString(" ")}",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                letterSpacing = 1.5.sp,
                            )
                        }
                    }

                    Spacer(Modifier.height(22.dp))
                    PairingProgress(progress = progress, done = done)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!done && error == null) {
                            PulsingDot()
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = if (done) "Selesai" else statusText.orEmpty(),
                            color = if (done) Success else TextSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Text(
                text = "Gunakan remote untuk memilih · OK untuk konfirmasi",
                color = TextSecondary.copy(alpha = 0.6f),
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun QrPanel(session: PairingInitiateResponse?, done: Boolean) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .size(QrCardSize)
            .shadow(
                elevation = 26.dp,
                shape = shape,
                clip = false,
                ambientColor = TvGlowColor,
                spotColor = TvGlowColor,
            )
            .clip(shape)
            .background(Color.White)
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            done -> DoneBadge()
            session == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = JazeeraOrange, strokeWidth = 3.dp)
                Spacer(Modifier.height(12.dp))
                Text("Menyiapkan QR…", color = Color(0xFF555555), fontSize = 13.sp)
            }
            else -> {
                val payload = session.qrPayload.ifBlank { session.pairingCode }
                QrCodeView(
                    data = payload,
                    modifier = Modifier.size(QrCardSize - 32.dp),
                )
                QrScanOverlay()
            }
        }
    }
}

/** Animated scan line + corner brackets drawn over the QR (draw-phase only). */
@Composable
private fun QrScanOverlay() {
    val transition = rememberInfiniteTransition(label = "qr-scan")
    val scan = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
        ),
        label = "qr-scan-y",
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithContent {
                drawContent()
                val y = size.height * (0.06f + 0.88f * scan.value)
                drawLine(
                    color = JazeeraOrange,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                // Soft trailing band under the line.
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0x0038A43A).copy(alpha = 0f), JazeeraOrange.copy(alpha = 0.16f)),
                        startY = y - 26.dp.toPx(),
                        endY = y,
                    ),
                    topLeft = Offset(0f, y - 26.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(size.width, 26.dp.toPx()),
                )
                // Corner brackets.
                val len = 22.dp.toPx()
                val sw = 3.dp.toPx()
                val c = TvGlowColor
                val r = 0f
                drawLine(c, Offset(r, r), Offset(r + len, r), sw, StrokeCap.Round)
                drawLine(c, Offset(r, r), Offset(r, r + len), sw, StrokeCap.Round)
                drawLine(c, Offset(size.width - r, r), Offset(size.width - r - len, r), sw, StrokeCap.Round)
                drawLine(c, Offset(size.width - r, r), Offset(size.width - r, r + len), sw, StrokeCap.Round)
                drawLine(c, Offset(r, size.height), Offset(r + len, size.height), sw, StrokeCap.Round)
                drawLine(c, Offset(r, size.height), Offset(r, size.height - len), sw, StrokeCap.Round)
                drawLine(c, Offset(size.width - r, size.height), Offset(size.width - r - len, size.height), sw, StrokeCap.Round)
                drawLine(c, Offset(size.width - r, size.height), Offset(size.width - r, size.height - len), sw, StrokeCap.Round)
            },
    )
}

@Composable
private fun StatusChip(done: Boolean, hasError: Boolean) {
    val color = when {
        hasError -> LiveRed
        done -> Success
        else -> JazeeraOrange
    }
    val label = when {
        hasError -> "GAGAL"
        done -> "TERHUBUNG"
        else -> "MENUNGGU HP"
    }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!done && !hasError) PulsingDot(color) else Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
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
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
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
        modifier = Modifier.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(24.dp).background(Graphite, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(number, color = TextHeadline, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, color = TextHeadline, fontSize = 15.sp)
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

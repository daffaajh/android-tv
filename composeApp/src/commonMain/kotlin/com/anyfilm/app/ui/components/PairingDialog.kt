package com.anyfilm.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.data.backend.PairingInitiateResponse
import com.anyfilm.app.data.backend.SharedBackendClient
import com.anyfilm.app.theme.EditorialType
import com.anyfilm.app.theme.Graphite
import com.anyfilm.app.theme.HairlineDark
import com.anyfilm.app.theme.Ink
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.LiveRed
import com.anyfilm.app.theme.Spacing
import com.anyfilm.app.theme.Success
import com.anyfilm.app.theme.SurfaceDark
import com.anyfilm.app.theme.TextHeadline
import com.anyfilm.app.theme.TextPrimary
import com.anyfilm.app.theme.TextSecondary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How often the waiting side polls the backend for a pairing state change. */
private const val PAIRING_POLL_MS = 3_000L

/** How long the "Terhubung" success state stays before the dialog closes. */
private const val PAIRING_DONE_HOLD_MS = 1_400L

private enum class PairingMode { EnterCode, ShowCode }

/**
 * TV <-> mobile pairing dialog.
 *
 * - TV (or a signed-out device): creates a session, shows the QR + 6-character
 *   code, polls every 3s with its private poll token, adopts the account
 *   handoff on `done` and calls [onPaired].
 * - Signed-in phone: either types the code shown on the TV (`completePairing`)
 *   or shows its own code/QR for the other device to scan.
 */
@Composable
fun PairingDialog(
    isTv: Boolean,
    onDismiss: () -> Unit,
    onPaired: (deviceName: String?) -> Unit,
) {
    val client = SharedBackendClient
    val loggedIn = client.isLoggedIn
    var mode by remember { mutableStateOf(if (isTv || !loggedIn) PairingMode.ShowCode else PairingMode.EnterCode) }
    var initiated by remember { mutableStateOf<PairingInitiateResponse?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var codeInput by remember { mutableStateOf("") }
    var doneDeviceName by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    // Waiting side: create a session and poll until done/expired/failed.
    LaunchedEffect(mode, attempt) {
        if (mode != PairingMode.ShowCode) return@LaunchedEffect
        busy = true
        error = null
        initiated = null
        progress = 0
        statusText = "Membuat kode pairing…"
        try {
            val session = client.initiatePairing()
            initiated = session
            statusText = "Menunggu perangkat lain…"
            busy = false
            while (true) {
                delay(PAIRING_POLL_MS)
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
                        // Only a signed-out/TV device adopts the handed-off
                        // session; a signed-in phone keeps its own session.
                        if (isTv || !client.isLoggedIn) client.adoptPairingHandoff(status.handoff)
                        progress = 100
                        statusText = "Terhubung"
                        doneDeviceName = status.completedByName ?: status.deviceName
                        delay(PAIRING_DONE_HOLD_MS)
                        onPaired(doneDeviceName)
                        return@LaunchedEffect
                    }
                    "expired", "failed" -> {
                        error = status.error ?: if (status.status == "expired") {
                            "Kode pairing kedaluwarsa. Coba lagi."
                        } else {
                            "Pairing gagal. Coba lagi."
                        }
                        statusText = null
                        return@LaunchedEffect
                    }
                    "confirmed" -> statusText = "Dikonfirmasi, menyelesaikan…"
                    else -> statusText = "Menunggu perangkat lain…"
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message?.takeIf { it.isNotBlank() } ?: "Tidak bisa memulai pairing."
            statusText = null
        } finally {
            busy = false
        }
    }

    fun submitCode() {
        val code = codeInput.trim().uppercase()
        if (code.length < 4) {
            error = "Masukkan 6 karakter kode dari TV."
            return
        }
        if (busy) return
        busy = true
        error = null
        statusText = "Menghubungkan ke TV…"
        progress = 25
        scope.launch {
            try {
                val result = client.completePairing(code)
                progress = 100
                statusText = "Terhubung"
                doneDeviceName = result.deviceName
                delay(PAIRING_DONE_HOLD_MS)
                onPaired(doneDeviceName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message?.takeIf { it.isNotBlank() } ?: "Kode pairing tidak valid."
                statusText = null
                progress = 0
            } finally {
                busy = false
            }
        }
    }

    val done = doneDeviceName != null && progress >= 100 && error == null
    val title = when {
        done -> "Terhubung"
        isTv -> "Pairing TV"
        else -> "Hubungkan TV"
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = SurfaceDark,
        title = {
            Text(title, style = EditorialType.headlineSm, color = TextHeadline)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (done) {
                    DoneBadge()
                    Spacer(Modifier.height(Spacing.md))
                    Text(
                        text = doneDeviceName?.takeIf { it.isNotBlank() }?.let { "$it terhubung" }
                            ?: "Perangkat terhubung",
                        style = EditorialType.headlineSm,
                        color = TextHeadline,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(Spacing.xxs))
                    Text(
                        text = if (isTv) "Akun Anda sudah aktif di TV ini." else "TV siap menerima tontonan dari akun Anda.",
                        style = EditorialType.caption,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(Spacing.md))
                    PairingProgressBar(progress = 100)
                } else if (mode == PairingMode.ShowCode) {
                    val session = initiated
                    if (session != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(Spacing.sm))
                                .background(Color.White)
                                .padding(Spacing.xs),
                        ) {
                            QrCodeView(
                                data = session.qrPayload.ifBlank { session.pairingCode },
                                modifier = Modifier.size(190.dp),
                            )
                        }
                        Spacer(Modifier.height(Spacing.md))
                        Text(
                            text = session.pairingCode.chunked(3).joinToString(" "),
                            style = EditorialType.headlineMd,
                            color = TextHeadline,
                            letterSpacing = 4.sp,
                        )
                        Spacer(Modifier.height(Spacing.xs))
                        Text(
                            text = if (isTv) {
                                "Buka AnyFilm di HP → Profil → Hubungkan TV, lalu scan QR atau masukkan kode di atas."
                            } else {
                                "Scan QR atau masukkan kode ini di perangkat TV."
                            },
                            style = EditorialType.caption,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Spacing.md))
                        PairingProgressBar(progress = progress)
                        Spacer(Modifier.height(Spacing.xs))
                        statusText?.let { text ->
                            Text(text, style = EditorialType.caption, color = TextSecondary)
                        }
                    } else {
                        Text(
                            text = statusText ?: "Menyiapkan kode pairing…",
                            style = EditorialType.caption,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        PairingProgressBar(progress = progress)
                    }
                    error?.let { message ->
                        Spacer(Modifier.height(Spacing.sm))
                        Text(message, style = EditorialType.caption, color = LiveRed, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(Spacing.sm))
                        DarkPill("Coba lagi") { attempt += 1 }
                    }
                } else {
                    Text(
                        text = "Masukkan kode 6 karakter yang tampil di layar TV.",
                        style = EditorialType.caption,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(Spacing.md))
                    BasicTextField(
                        value = codeInput,
                        onValueChange = { raw ->
                            codeInput = raw.uppercase().filter { it.isLetterOrDigit() }.take(6)
                            error = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = EditorialType.headlineMd.copy(
                            color = TextHeadline,
                            letterSpacing = 6.sp,
                            textAlign = TextAlign.Center,
                        ),
                        singleLine = true,
                        cursorBrush = SolidColor(JazeeraOrange),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Done,
                        ),
                        decorationBox = { innerTextField ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(Spacing.sm))
                                        .background(Graphite)
                                        .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (codeInput.isEmpty()) {
                                        Text("ABC123", style = EditorialType.headlineMd, color = TextSecondary)
                                    }
                                    innerTextField()
                                }
                                Spacer(Modifier.height(Spacing.xs))
                                HorizontalDivider(color = HairlineDark)
                            }
                        },
                    )
                    error?.let { message ->
                        Spacer(Modifier.height(Spacing.sm))
                        Text(message, style = EditorialType.caption, color = LiveRed, textAlign = TextAlign.Center)
                    }
                    if (statusText != null) {
                        Spacer(Modifier.height(Spacing.md))
                        PairingProgressBar(progress = progress)
                        Spacer(Modifier.height(Spacing.xs))
                        Text(statusText.orEmpty(), style = EditorialType.caption, color = TextSecondary)
                    }
                    Spacer(Modifier.height(Spacing.md))
                    DarkPill(if (busy) "Menghubungkan…" else "Hubungkan") {
                        if (!busy) submitCode()
                    }
                }
            }
        },
        confirmButton = {
            Text(
                text = if (done) "Selesai" else "Tutup",
                style = EditorialType.button,
                color = TextSecondary,
                modifier = Modifier
                    .clickable(enabled = !busy) { if (done) onPaired(doneDeviceName) else onDismiss() }
                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
            )
        },
        dismissButton = if (!done && !isTv && loggedIn) {
            {
                Text(
                    text = if (mode == PairingMode.EnterCode) "Tampilkan kode" else "Masukkan kode",
                    style = EditorialType.button,
                    color = JazeeraOrange,
                    modifier = Modifier
                        .clickable(enabled = !busy) {
                            error = null
                            statusText = null
                            progress = 0
                            initiated = null
                            mode = if (mode == PairingMode.EnterCode) PairingMode.ShowCode else PairingMode.EnterCode
                        }
                        .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                )
            }
        } else {
            null
        },
    )
}

@Composable
private fun PairingProgressBar(progress: Int) {
    val fraction = (progress.coerceIn(0, 100)) / 100f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(CircleShape)
            .background(Graphite),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(4.dp)
                .clip(CircleShape)
                .background(if (fraction >= 1f) Success else JazeeraOrange),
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
        label = "pairing-done",
    )
    Box(
        modifier = Modifier
            .size(72.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(Success),
        contentAlignment = Alignment.Center,
    ) {
        Text("✓", style = EditorialType.headlineMd, color = Ink)
    }
}

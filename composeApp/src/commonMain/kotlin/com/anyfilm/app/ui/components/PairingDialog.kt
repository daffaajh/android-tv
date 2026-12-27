package com.anyfilm.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anyfilm.app.data.backend.BackendException
import com.anyfilm.app.data.backend.SharedBackendClient
import com.anyfilm.app.theme.EditorialType
import com.anyfilm.app.theme.Graphite
import com.anyfilm.app.theme.Ink
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.LiveRed
import com.anyfilm.app.theme.Spacing
import com.anyfilm.app.theme.Success
import com.anyfilm.app.theme.SurfaceDark
import com.anyfilm.app.theme.TextHeadline
import com.anyfilm.app.theme.TextSecondary
import com.anyfilm.app.ui.tv.tvClickable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long the "TV terhubung" success state stays before the dialog closes. */
private const val PAIRING_DONE_HOLD_MS = 1_200L

/** Deep-link prefix encoded inside the TV's QR payload. */
private const val PAIRING_URI_PREFIX = "anyfilm://pair"

/** Maximum TV name length accepted by the backend. */
private const val MAX_TV_NAME_LEN = 60

private val TV_NAME_PRESETS = listOf(
    "TV Ruang Tamu",
    "TV Kamar Tidur",
    "TV Keluarga",
    "STB TV",
)

private enum class PairingStep {
    Scan,
    Setup,
    Done,
}

/**
 * TV pairing dialog, phone side only.
 *
 * Pairing is always initiated on the TV: the TV displays its QR and this dialog
 * scans that QR with the camera, moves the TV into interactive setup mode via
 * [SharedBackendClient.scanPairing], lets the user name the TV, and finalizes
 * binding via [SharedBackendClient.completePairing].
 *
 * Strictly QR-only — NO option to type a pairing code.
 */
@Composable
fun PairingDialog(
    isTv: Boolean = false,
    onDismiss: () -> Unit,
    onPaired: (deviceName: String?) -> Unit,
) {
    val client = SharedBackendClient
    val loggedIn = client.isLoggedIn
    val scope = rememberCoroutineScope()

    var step by remember { mutableStateOf(PairingStep.Scan) }
    var busy by remember { mutableStateOf(false) }
    var scannedToken by remember { mutableStateOf<String?>(null) }
    var tvName by remember { mutableStateOf("TV Ruang Tamu") }
    var pairedName by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var scanResetKey by remember { mutableIntStateOf(0) }

    fun resetToScan() {
        step = PairingStep.Scan
        busy = false
        scannedToken = null
        error = null
        scanResetKey += 1
    }

    /** Step 1: Notify backend that QR was scanned so TV enters Setup mode. */
    fun beginSetup(qrToken: String) {
        if (busy || step != PairingStep.Scan) return
        val token = qrToken.trim()
        if (token.length !in 16..128) {
            error = "QR TV tidak valid. Scan ulang QR yang tampil di layar TV."
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                val result = client.scanPairing(token)
                if (result.status == "failed" || result.status == "expired") {
                    error = result.error?.takeIf { it.isNotBlank() } ?: if (result.status == "expired") {
                        "Sesi pairing sudah kedaluwarsa. Minta TV menampilkan QR baru."
                    } else {
                        "Pairing gagal. Coba lagi."
                    }
                } else {
                    scannedToken = token
                    tvName = result.deviceName
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?.take(MAX_TV_NAME_LEN)
                        ?: "TV Ruang Tamu"
                    step = PairingStep.Setup
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                error = when (e) {
                    is BackendException -> e.message?.takeIf { it.isNotBlank() } ?: "Gagal memindai QR TV. Coba lagi."
                    else -> friendlyErrorMessage(e.message.orEmpty())
                }
            } finally {
                busy = false
            }
        }
    }

    /** Step 2: Save custom TV name and complete pairing. */
    fun finalizePairing() {
        val token = scannedToken ?: return
        val cleanName = tvName.trim().take(MAX_TV_NAME_LEN)
        if (busy || step != PairingStep.Setup || cleanName.isEmpty()) return
        busy = true
        error = null
        scope.launch {
            try {
                val result = client.completePairing(token, tvName = cleanName)
                if (result.status == "failed" || result.status == "expired") {
                    error = result.error?.takeIf { it.isNotBlank() } ?: if (result.status == "expired") {
                        "Sesi pairing sudah kedaluwarsa. Scan ulang QR di TV."
                    } else {
                        "Gagal menyimpan nama TV. Coba lagi."
                    }
                } else {
                    pairedName = result.deviceName?.takeIf { it.isNotBlank() } ?: cleanName
                    step = PairingStep.Done
                    delay(PAIRING_DONE_HOLD_MS)
                    onPaired(pairedName)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                error = when (e) {
                    is BackendException -> e.message?.takeIf { it.isNotBlank() } ?: "Gagal menghubungkan TV. Coba lagi."
                    else -> friendlyErrorMessage(e.message.orEmpty())
                }
            } finally {
                busy = false
            }
        }
    }

    /** Handles one decoded QR payload from the camera. */
    fun handleScanned(payload: String) {
        if (busy || step != PairingStep.Scan || error != null) return
        val token = parsePairingQrToken(payload)
        if (token == null) {
            error = "QR yang dipindai bukan QR pairing AnyFilm. Scan QR yang tampil di layar TV."
            return
        }
        beginSetup(token)
    }

    val done = step == PairingStep.Done

    AlertDialog(
        onDismissRequest = {
            if (!busy) {
                if (done) onPaired(pairedName) else onDismiss()
            }
        },
        containerColor = SurfaceDark,
        title = {
            Text(
                text = when {
                    isTv -> "Pairing TV"
                    done -> "TV terhubung"
                    step == PairingStep.Setup -> "Siapkan TV"
                    else -> "Pairing ke TV"
                },
                style = EditorialType.headlineSm,
                color = TextHeadline,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when {
                    isTv -> {
                        Text(
                            text = "Pairing dimulai dari TV.",
                            style = EditorialType.headlineSm,
                            color = TextHeadline,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Spacing.xs))
                        Text(
                            text = "Tampilkan QR di layar TV, lalu scan dari HP yang sudah masuk ke akun ini. " +
                                "HP tidak bisa menampilkan kode pairing untuk perangkat lain.",
                            style = EditorialType.caption,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }

                    !loggedIn -> {
                        Text(
                            text = "Masuk ke akun terlebih dahulu untuk menghubungkan TV.",
                            style = EditorialType.bodySm,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }

                    done -> {
                        DoneBadge()
                        Spacer(Modifier.height(Spacing.md))
                        Text(
                            text = "TV '${pairedName ?: "TV"}' terhubung!",
                            style = EditorialType.headlineSm,
                            color = TextHeadline,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Spacing.xxs))
                        Text(
                            text = "TV sudah masuk dengan akun ini dan siap menerima tontonan.",
                            style = EditorialType.caption,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Spacing.md))
                        PairingProgressBar(progress = 100)
                    }

                    step == PairingStep.Setup -> {
                        // Confirmation pill
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Success.copy(alpha = 0.14f))
                                .border(1.dp, Success.copy(alpha = 0.4f), CircleShape)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Success),
                            )
                            Text(
                                text = "QR terhubung — TV dalam mode setup",
                                style = EditorialType.caption,
                                color = Success,
                            )
                        }

                        Spacer(Modifier.height(Spacing.md))
                        PairingProgressBar(progress = 50)
                        Spacer(Modifier.height(Spacing.md))

                        OutlinedTextField(
                            value = tvName,
                            onValueChange = { tvName = it.take(MAX_TV_NAME_LEN) },
                            label = { Text("Nama TV", style = EditorialType.caption) },
                            placeholder = { Text("Contoh: TV Ruang Tamu", style = EditorialType.bodySm) },
                            singleLine = true,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = TextHeadline,
                                unfocusedTextColor = TextHeadline,
                                disabledTextColor = TextSecondary,
                                focusedBorderColor = JazeeraOrange,
                                unfocusedBorderColor = Graphite,
                                focusedLabelColor = JazeeraOrange,
                                unfocusedLabelColor = TextSecondary,
                                cursorColor = JazeeraOrange,
                            ),
                        )

                        Spacer(Modifier.height(Spacing.sm))

                        // Quick 1-tap preset chips (2x2 grid)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TV_NAME_PRESETS.chunked(2).forEach { rowPresets ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowPresets.forEach { preset ->
                                        val selected = tvName.trim().equals(preset, ignoreCase = true)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    if (selected) JazeeraOrange.copy(alpha = 0.18f)
                                                    else Ink,
                                                )
                                                .border(
                                                    width = 1.dp,
                                                    color = if (selected) JazeeraOrange else Graphite,
                                                    shape = RoundedCornerShape(8.dp),
                                                )
                                                .tvClickable(enabled = !busy, focusScale = 1.03f) {
                                                    tvName = preset
                                                }
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = preset,
                                                style = EditorialType.caption,
                                                color = if (selected) TextHeadline else TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val setupError = error
                        if (setupError != null) {
                            Spacer(Modifier.height(Spacing.sm))
                            Text(
                                text = setupError,
                                style = EditorialType.caption,
                                color = LiveRed,
                                textAlign = TextAlign.Center,
                            )
                        }

                        Spacer(Modifier.height(Spacing.md))

                        Button(
                            onClick = { finalizePairing() },
                            enabled = !busy && tvName.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = JazeeraOrange,
                                contentColor = Ink,
                                disabledContainerColor = Graphite,
                                disabledContentColor = TextSecondary,
                            ),
                        ) {
                            Text(
                                text = if (busy) "Menyimpan…" else "Simpan & Hubungkan TV",
                                style = EditorialType.button,
                            )
                        }

                        Spacer(Modifier.height(Spacing.xs))

                        OutlinedButton(
                            onClick = { resetToScan() },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Graphite),
                        ) {
                            Text(
                                text = "Scan ulang",
                                style = EditorialType.button,
                                color = TextSecondary,
                            )
                        }
                    }

                    else -> {
                        Text(
                            text = "Scan QR yang tampil di layar TV",
                            style = EditorialType.bodySm,
                            color = TextHeadline,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .background(Ink),
                            contentAlignment = Alignment.Center,
                        ) {
                            key(scanResetKey) {
                                QrScannerView(
                                    modifier = Modifier.fillMaxSize(),
                                    onQrScanned = { payload -> handleScanned(payload) },
                                )
                            }
                            if (busy) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Ink.copy(alpha = 0.72f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        LinearProgressIndicator(
                                            modifier = Modifier.width(140.dp).height(Spacing.xxs),
                                            color = JazeeraOrange,
                                            trackColor = Graphite,
                                        )
                                        Spacer(Modifier.height(Spacing.sm))
                                        Text(
                                            text = "Menyiapkan TV…",
                                            style = EditorialType.bodySm,
                                            color = TextHeadline,
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(Spacing.sm))
                        val scanError = error
                        if (scanError != null) {
                            Text(
                                text = scanError,
                                style = EditorialType.caption,
                                color = LiveRed,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(Spacing.sm))
                            DarkPill("Scan lagi") {
                                resetToScan()
                            }
                        } else if (!busy) {
                            Text(
                                text = "Arahkan kamera ke QR di layar TV untuk mulai memberi nama dan menghubungkan TV.",
                                style = EditorialType.caption,
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                            )
                        }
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
                    .tvClickable(enabled = !busy, focusScale = 1.06f) {
                        if (done) onPaired(pairedName) else onDismiss()
                    }
                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
            )
        },
    )
}

/**
 * Extracts the opaque pairing token from a scanned TV QR payload:
 * `anyfilm://pair?token=<qrToken>&server=...`. The token is opaque and
 * case-sensitive: no uppercasing, no trimming of its characters.
 */
internal fun parsePairingQrToken(raw: String): String? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    if (!text.startsWith(PAIRING_URI_PREFIX, ignoreCase = true)) return null
    val query = text.substringAfter('?', missingDelimiterValue = "")
    if (query.isEmpty()) return null
    val token = query.split('&')
        .mapNotNull { part ->
            val separator = part.indexOf('=')
            if (separator <= 0) null
            else part.substring(0, separator).trim().lowercase() to part.substring(separator + 1).trim()
        }
        .firstOrNull { (key, _) -> key == "token" }
        ?.second
        ?: return null
    if (token.length !in 16..128) return null
    if (!token.all { it in QR_TOKEN_CHARS }) return null
    return token
}

/** Base64url alphabet plus the characters a QR scanner may deliver around it. */
private const val QR_TOKEN_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_="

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
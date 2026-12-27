package com.anyfilm.app.ui.tv

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.theme.AppFontFamily
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.TvCinemaCard
import com.anyfilm.app.theme.TvCinemaCrimson
import com.anyfilm.app.theme.TvCinemaCrimsonSoft
import com.anyfilm.app.theme.TvCinemaInk
import com.anyfilm.app.theme.TvCinemaMuted
import com.anyfilm.app.theme.TvCinemaStroke
import com.anyfilm.app.theme.TvCinemaSurface
import com.anyfilm.app.theme.TvFocusWhite

/**
 * First-run 10-foot welcome screen for a TV that is not signed in yet.
 *
 * Animated "not connected" signal + one big focusable "Hubungkan TV" pill that
 * leads straight into the QR-only pairing screen. Pairing is described as what
 * it is: scan a QR shown on the TV with the AnyFilm app on a signed-in phone.
 * Sized for a 1280x720dp canvas (centered column, max 880dp wide).
 */
@Composable
fun TvOnboarding(
    onConnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val connectFocus = remember { FocusRequester() }
    TvRequestInitialFocus(connectFocus)

    // One shared transition: a single pulse ring around the mark plus a soft
    // dot blink. All values are read in the draw phase (graphicsLayer) so the
    // animation never recomposes and stays cheap on TV boxes.
    val pulse = rememberInfiniteTransition(label = "tv-onboarding-pulse")
    val ringScale by pulse.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ring-scale",
    )
    val ringAlpha by pulse.animateFloat(
        initialValue = 0.5f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ring-alpha",
    )
    val dotAlpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dot-alpha",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(TvCinemaInk, TvCinemaSurface)))
            .drawBehind {
                // Static cinema crimson/warm vignette; zero per-frame cost.
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(TvCinemaCrimson.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.36f),
                        radius = size.width * 0.52f,
                    ),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 880.dp)
                .fillMaxWidth()
                .padding(horizontal = 40.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // "Signal waiting" mark: brand tile with one expanding pulse ring.
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(116.dp)
                        .graphicsLayer {
                            scaleX = ringScale
                            scaleY = ringScale
                            alpha = ringAlpha
                        }
                        .border(2.dp, TvCinemaCrimson, CircleShape),
                )
                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .background(TvCinemaCard, CircleShape)
                        .border(1.5.dp, TvCinemaStroke, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    TvOnboardingBrand(size = 48.dp, textSize = 19.sp)
                }
            }

            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier
                    .background(TvCinemaCrimsonSoft, CircleShape)
                    .border(1.dp, TvCinemaCrimson.copy(alpha = 0.35f), CircleShape)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .graphicsLayer { alpha = dotAlpha }
                        .background(TvCinemaCrimson, CircleShape),
                )
                Text(
                    text = "BELUM TERHUBUNG",
                    color = TvFocusWhite,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 13.sp,
                    letterSpacing = 1.5.sp,
                )
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = "Sambungkan TV kamu ke AnyFilm",
                color = TvFocusWhite,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 36.sp,
                lineHeight = 42.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Pairing lewat QR dari HP yang sudah login. Tekan tombol di bawah, lalu pindai QR di layar ini dengan aplikasi AnyFilm di HP. Akun, riwayat, dan lanjut menonton langsung tersinkron.",
                color = TvCinemaMuted,
                fontFamily = AppFontFamily,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 660.dp),
            )

            Spacer(Modifier.height(24.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OnboardingStep("1", "Buka AnyFilm di HP")
                OnboardingStep("2", "Ketuk akun → Perangkat")
                OnboardingStep("3", "Pairing ke TV → scan QR")
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = "Pairing hanya bisa dari HP yang sudah login.",
                color = TvCinemaMuted.copy(alpha = 0.8f),
                fontFamily = AppFontFamily,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(26.dp))

            Box(
                modifier = Modifier
                    .focusRequester(connectFocus)
                    .tvClickable(
                        shape = TvPillShape,
                        focusScale = 1.07f,
                        glowColor = TvFocusWhite,
                        onClick = onConnect,
                    )
                    .background(TvFocusWhite, TvPillShape)
                    .padding(horizontal = 42.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Hubungkan TV",
                    color = TvCinemaInk,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 19.sp,
                    letterSpacing = 0.3.sp,
                )
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = "Tekan OK di remote untuk mulai · kembali untuk keluar",
                color = TvCinemaMuted.copy(alpha = 0.68f),
                fontFamily = AppFontFamily,
                fontSize = 14.sp,
                letterSpacing = 0.2.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TvOnboardingBrand(size: Dp, textSize: TextUnit) {
    Box(
        modifier = Modifier
            .size(size)
            .background(JazeeraOrange, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "AF",
            color = TvCinemaInk,
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Black,
            fontSize = textSize,
            lineHeight = textSize,
            maxLines = 1,
        )
    }
}

@Composable
private fun OnboardingStep(number: String, label: String) {
    Row(
        modifier = Modifier
            .background(TvCinemaCard, RoundedCornerShape(14.dp))
            .border(1.dp, TvCinemaStroke, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(TvCinemaCrimsonSoft, CircleShape)
                .border(1.dp, TvCinemaCrimson.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number,
                color = TvFocusWhite,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 12.sp,
            )
        }
        Text(
            text = label,
            color = TvFocusWhite,
            fontFamily = AppFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

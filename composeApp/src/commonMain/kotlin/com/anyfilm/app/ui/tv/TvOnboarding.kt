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
import androidx.compose.foundation.layout.width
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
import com.anyfilm.app.theme.AppFontFamily
import com.anyfilm.app.theme.CanvasDark
import com.anyfilm.app.theme.Graphite
import com.anyfilm.app.theme.Ink
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.Spacing
import com.anyfilm.app.theme.TextHeadline
import com.anyfilm.app.theme.TextSecondary

/**
 * First-run 10-foot welcome screen for a TV that is not signed in yet.
 *
 * Animated "not connected" signal + one big focusable "Hubungkan TV" pill that
 * leads straight into the QR pairing screen. Sized for a 1280x720dp canvas
 * (centered column, max 860dp wide) so nothing looks stretched at 10 feet.
 */
@Composable
fun TvOnboarding(
    onConnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val connectFocus = remember { FocusRequester() }
    TvRequestInitialFocus(connectFocus)

    val pulse = rememberInfiniteTransition(label = "tv-onboarding-pulse")
    val ringScale by pulse.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ring-scale",
    )
    val ringAlpha by pulse.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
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
            .background(CanvasDark)
            .drawBehind {
                // Static warm vignette; drawn once per resize, zero per-frame cost.
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF2C1B0B), Color(0x00000000)),
                        center = Offset(size.width * 0.5f, size.height * 0.42f),
                        radius = size.width * 0.55f,
                    ),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 860.dp)
                .fillMaxWidth()
                .padding(horizontal = 40.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // "Signal lost" mark: brand block with one expanding pulse ring.
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(112.dp)
                        .graphicsLayer {
                            scaleX = ringScale
                            scaleY = ringScale
                            alpha = ringAlpha
                        }
                        .border(2.dp, JazeeraOrange, CircleShape),
                )
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .background(Graphite, CircleShape)
                        .border(2.dp, JazeeraOrange.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    TvOnboardingBrand(size = 44.dp, textSize = 17.sp)
                }
            }

            Spacer(Modifier.height(22.dp))

            Row(
                modifier = Modifier
                    .background(JazeeraOrange.copy(alpha = 0.14f), CircleShape)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .graphicsLayer { alpha = dotAlpha }
                        .background(JazeeraOrange, CircleShape),
                )
                Text(
                    text = "BELUM TERHUBUNG",
                    color = JazeeraOrange,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 12.sp,
                    letterSpacing = 1.6.sp,
                )
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = "Sambungkan TV kamu ke AnyFilm",
                color = TextHeadline,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 34.sp,
                lineHeight = 40.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Tampilkan QR di layar ini, lalu pindai dari aplikasi AnyFilm di HP. Akun, riwayat, dan lanjut menonton langsung tersinkron.",
                color = TextSecondary,
                fontFamily = AppFontFamily,
                fontSize = 16.sp,
                lineHeight = 23.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 640.dp),
            )

            Spacer(Modifier.height(24.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                OnboardingStep("1", "Buka AnyFilm di HP")
                OnboardingStep("2", "Pilih Hubungkan TV")
                OnboardingStep("3", "Scan QR di layar ini")
            }

            Spacer(Modifier.height(28.dp))

            Box(
                modifier = Modifier
                    .focusRequester(connectFocus)
                    .tvClickable(shape = TvPillShape, focusScale = 1.06f, onClick = onConnect)
                    .background(JazeeraOrange, TvPillShape)
                    .padding(horizontal = 40.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Hubungkan TV",
                    color = Ink,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 19.sp,
                    letterSpacing = 0.3.sp,
                )
            }

            Spacer(Modifier.height(18.dp))

            Text(
                text = "Tekan OK di remote untuk mulai · kembali untuk keluar",
                color = TextSecondary.copy(alpha = 0.65f),
                fontFamily = AppFontFamily,
                fontSize = 12.sp,
                letterSpacing = 0.4.sp,
            )
        }
    }
}

@Composable
private fun TvOnboardingBrand(size: androidx.compose.ui.unit.Dp, textSize: androidx.compose.ui.unit.TextUnit) {
    Box(
        modifier = Modifier.size(size).background(JazeeraOrange),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "AF",
            color = Ink,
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
            .background(Color.White.copy(alpha = 0.045f), RoundedCornerShape(14.dp))
            .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(JazeeraOrange.copy(alpha = 0.18f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number,
                color = JazeeraOrange,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 12.sp,
            )
        }
        Text(
            text = label,
            color = TextHeadline,
            fontFamily = AppFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

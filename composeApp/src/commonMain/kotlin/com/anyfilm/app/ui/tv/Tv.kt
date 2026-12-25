package com.anyfilm.app.ui.tv

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.anyfilm.app.theme.PillShape
import kotlinx.coroutines.delay

/**
 * 10-foot UI infrastructure shared by every TV adaptation.
 *
 * [LocalTvMode] is provided once at the root of [com.anyfilm.app.App] from
 * `deviceSupportsTv()`. Everything in this file is a no-op on phones, so the
 * same shared UI code keeps its mobile behaviour when the local is false.
 */
val LocalTvMode = staticCompositionLocalOf { false }

/** True while the UI is rendered for a TV (Android TV / Leanback) target. */
@Composable
fun isTvUi(): Boolean = LocalTvMode.current

/** Warm focus glow that follows the remote on TV. Brand orange, soft ring. */
val TvGlowColor: Color = Color(0xFFFFA43A)

/** Crisp ring drawn on the focused element itself. */
val TvFocusRingColor: Color = Color(0xFFFFF1DC)

/** Default shape for focus rings on plain rows / buttons. */
val TvDefaultShape: Shape = RoundedCornerShape(10.dp)

/**
 * Phone layouts are designed for a ~400dp wide screen. A TV reports far more
 * dp, so the same dp values read huge at 10 feet. TV layouts stay compact by
 * using TV-specific measures; this mild global scale tightens the leftover
 * phone-shaped chrome (dialogs, settings rows) without shrinking type below
 * the 10-foot readable floor.
 */
const val TV_DENSITY_FACTOR = 0.86f

/**
 * Applies the TV density factor on TV and leaves phone density untouched.
 * Uses the real window width so the shrink is consistent across TV densities.
 */
@Composable
fun TvDensityScale(content: @Composable () -> Unit) {
    if (!LocalTvMode.current) {
        content()
        return
    }
    val base = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The STB reports 1280x720 at 160dpi = 1280x720dp: already plenty of
        // room, shrinking further would make type unreadable at 10 feet. Only
        // phone-like TV densities (e.g. 540-960dp wide) are pulled toward
        // ~960dp so leftover phone chrome stops looking oversized.
        val widthDp = maxWidth.value
        val factor = if (widthDp >= 1000f) 1f else (960f / widthDp).coerceIn(0.62f, 1f)
        CompositionLocalProvider(
            LocalDensity provides Density(base.density * factor, base.fontScale),
            content = content,
        )
    }
}

/**
 * Remote-aware replacement for `Modifier.clickable`.
 *
 * - Phone: plain clickable clipped to [shape] (same as before).
 * - TV: removes the ripple, animates a focus ring + warm glow + subtle scale
 *   when the element owns D-pad focus, and keeps D-pad center/Enter click.
 */
@Composable
fun Modifier.tvClickable(
    shape: Shape = TvDefaultShape,
    enabled: Boolean = true,
    focusScale: Float = 1.0f,
    glowColor: Color = TvGlowColor,
    onClickLabel: String? = null,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier {
    if (!LocalTvMode.current) {
        return this
            .clip(shape)
            .clickable(enabled = enabled, onClickLabel = onClickLabel, role = role, onClick = onClick)
    }
    val interaction = remember { MutableInteractionSource() }
    return this
        .tvFocusVisual(interaction = interaction, shape = shape, focusScale = focusScale, glowColor = glowColor)
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onClick = onClick,
        )
}

/**
 * Remote-aware replacement for `Modifier.selectable` (tabs, filter pills).
 * Mirrors [tvClickable]'s focus visual while preserving selected semantics.
 */
@Composable
fun Modifier.tvSelectable(
    selected: Boolean,
    shape: Shape = TvDefaultShape,
    enabled: Boolean = true,
    focusScale: Float = 1.0f,
    glowColor: Color = TvGlowColor,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier {
    if (!LocalTvMode.current) {
        val indication = LocalIndication.current
        return this
            .clip(shape)
            .selectable(
                selected = selected,
                interactionSource = null,
                indication = indication,
                enabled = enabled,
                role = role,
                onClick = onClick,
            )
    }
    val interaction = remember { MutableInteractionSource() }
    return this
        .tvFocusVisual(interaction = interaction, shape = shape, focusScale = focusScale, glowColor = glowColor)
        .selectable(
            selected = selected,
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick,
        )
}

/**
 * Focus ring + glow + scale for any element that owns a focusable node backed
 * by [interaction]. Place it before the focusable/clickable modifier.
 */
@Composable
fun Modifier.tvFocusVisual(
    interaction: InteractionSource,
    shape: Shape = TvDefaultShape,
    focusScale: Float = 1.05f,
    glowColor: Color = TvGlowColor,
): Modifier {
    if (!LocalTvMode.current) return this
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val targetScale = when {
        !focused -> 1f
        pressed -> focusScale * 0.97f
        else -> focusScale
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
        label = "tvFocusScale",
    )
    val glow by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "tvFocusGlow",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .shadow(
            elevation = 18.dp * glow,
            shape = shape,
            clip = false,
            ambientColor = glowColor,
            spotColor = glowColor,
        )
        .border(
            width = 2.dp,
            color = TvFocusRingColor.copy(alpha = 0.95f * glow),
            shape = shape,
        )
}

/**
 * Focus ring for elements that are already clickable/focusable with their own
 * gesture handling (e.g. custom pointer input). Phone: no-op.
 */
@Composable
fun Modifier.tvFocusRingOnly(
    interaction: InteractionSource,
    shape: Shape = TvDefaultShape,
    focusScale: Float = 1.04f,
): Modifier = tvFocusVisual(interaction = interaction, shape = shape, focusScale = focusScale)

/** Gives [focusRequester] focus once on TV (after composition settles). */
@Composable
fun TvRequestInitialFocus(focusRequester: FocusRequester, key: Any? = Unit) {
    if (!LocalTvMode.current) return
    LaunchedEffect(key) {
        delay(80)
        runCatching { focusRequester.requestFocus() }
    }
}

/** Standard shape for a small TV pill button. */
val TvPillShape: Shape = PillShape

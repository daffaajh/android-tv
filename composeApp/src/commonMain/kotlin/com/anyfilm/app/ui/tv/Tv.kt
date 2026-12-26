package com.anyfilm.app.ui.tv

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
    focusScale: Float = 1.04f,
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
    focusScale: Float = 1.04f,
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
 * Focus ring + warm glow + subtle scale for any element that owns a focusable
 * node backed by [interaction]. Place it before the focusable/clickable modifier.
 *
 * The focus treatment is drawn explicitly with `drawWithCache` / `drawOutline`
 * instead of `Modifier.shadow`: coloured elevation shadows are unreliable (and
 * often invisible) on Android TV / API 28, while stroked outlines always
 * render on every API level. Two layers are drawn:
 *
 * - an outer halo of three widening strokes in [glowColor] that bleeds 2-10dp
 *   outside the element (clipped by scrolling parents, which is fine), and
 * - an inset treatment (crisp [TvFocusRingColor] ring + dark seam + soft inner
 *   warm glow) that lives entirely inside the element bounds, so focus stays
 *   obvious even when a parent clips the outer halo.
 *
 * Only the draw/layer phase is invalidated while the glow animates, so remote
 * navigation stays cheap on weak TV boxes.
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
    val scale = animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = 130, easing = FastOutSlowInEasing),
        label = "tvFocusScale",
    )
    val glow = animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "tvFocusGlow",
    )
    return this
        .graphicsLayer {
            val s = scale.value
            scaleX = s
            scaleY = s
            clip = false
        }
        .drawWithCache {
            // Resolve the shape outline and every glow layer once per size/shape
            // change; per-frame animation only varies the stroke alpha.
            val base = shape.createOutline(size, layoutDirection, this)

            val haloNearExpand = 1.5.dp.toPx()
            val haloMidExpand = 4.5.dp.toPx()
            val haloFarExpand = 8.dp.toPx()
            val haloNear = base.inflatedBy(haloNearExpand)
            val haloMid = base.inflatedBy(haloMidExpand)
            val haloFar = base.inflatedBy(haloFarExpand)

            val ringExpand = -1.25.dp.toPx()
            val seamExpand = -2.75.dp.toPx()
            val softNearExpand = -4.5.dp.toPx()
            val softFarExpand = -6.5.dp.toPx()
            val ring = base.inflatedBy(ringExpand)
            val seam = base.inflatedBy(seamExpand)
            val softNear = base.inflatedBy(softNearExpand)
            val softFar = base.inflatedBy(softFarExpand)

            val haloNearWidth = 4.dp.toPx()
            val haloMidWidth = 4.dp.toPx()
            val haloFarWidth = 3.5.dp.toPx()
            val ringWidth = 2.5.dp.toPx()
            val seamWidth = 1.5.dp.toPx()
            val softNearWidth = 2.dp.toPx()
            val softFarWidth = 2.5.dp.toPx()

            val haloColor = glowColor
            val ringColor = TvFocusRingColor
            val seamColor = Color.Black

            onDrawWithContent {
                val g = glow.value
                if (g > 0.005f) {
                    // Outer halo, behind the content so only the outward bleed shows.
                    drawFocusLayer(haloNear, haloNearExpand, haloColor, 0.55f * g, haloNearWidth)
                    drawFocusLayer(haloMid, haloMidExpand, haloColor, 0.30f * g, haloMidWidth)
                    drawFocusLayer(haloFar, haloFarExpand, haloColor, 0.14f * g, haloFarWidth)
                }
                drawContent()
                if (g > 0.005f) {
                    // Inset treatment, on top of the content and always inside bounds.
                    drawFocusLayer(softFar, softFarExpand, haloColor, 0.16f * g, softFarWidth)
                    drawFocusLayer(softNear, softNearExpand, haloColor, 0.40f * g, softNearWidth)
                    drawFocusLayer(seam, seamExpand, seamColor, 0.55f * g, seamWidth)
                    drawFocusLayer(ring, ringExpand, ringColor, g, ringWidth)
                }
            }
        }
}

/**
 * Returns a copy of this outline grown (or shrunk, for negative [delta]) by
 * [delta] pixels on every side. Rounded corners keep their curvature by growing
 * their radii by the same amount. Generic paths cannot be offset cheaply, so
 * [drawFocusLayer] widens the stroke instead.
 */
private fun Outline.inflatedBy(delta: Float): Outline = when (this) {
    is Outline.Rounded -> {
        val r = roundRect
        Outline.Rounded(
            RoundRect(
                left = r.left - delta,
                top = r.top - delta,
                right = r.right + delta,
                bottom = r.bottom + delta,
                topLeftCornerRadius = r.topLeftCornerRadius.grownBy(delta),
                topRightCornerRadius = r.topRightCornerRadius.grownBy(delta),
                bottomRightCornerRadius = r.bottomRightCornerRadius.grownBy(delta),
                bottomLeftCornerRadius = r.bottomLeftCornerRadius.grownBy(delta),
            ),
        )
    }
    is Outline.Rectangle -> Outline.Rectangle(
        Rect(
            left = rect.left - delta,
            top = rect.top - delta,
            right = rect.right + delta,
            bottom = rect.bottom + delta,
        ),
    )
    is Outline.Generic -> this
}

private fun CornerRadius.grownBy(delta: Float): CornerRadius = CornerRadius(
    (x + delta).coerceAtLeast(0f),
    (y + delta).coerceAtLeast(0f),
)

private fun DrawScope.drawFocusLayer(
    outline: Outline,
    expand: Float,
    color: Color,
    alpha: Float,
    strokeWidth: Float,
) {
    if (alpha <= 0.004f) return
    val style = if (outline is Outline.Generic) {
        // No cheap path inflation: widen the stroke so the generic shape still
        // gets an outer halo (positive expand) or an inset ring (negative).
        Stroke(
            width = (strokeWidth + expand * 2f).coerceAtLeast(1f),
            join = StrokeJoin.Round,
            cap = StrokeCap.Round,
        )
    } else {
        Stroke(width = strokeWidth, join = StrokeJoin.Round, cap = StrokeCap.Round)
    }
    drawOutline(outline, color, alpha = alpha, style = style)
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

/** Standard shape for a small TV pill button: a true stadium/capsule. */
val TvPillShape: Shape = RoundedCornerShape(percent = 50)

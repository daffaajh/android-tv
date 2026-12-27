package com.anyfilm.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.theme.AppFontFamily
import com.anyfilm.app.theme.Error
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.Success
import com.anyfilm.app.theme.TvCinemaCard
import com.anyfilm.app.theme.TvCinemaCrimson
import com.anyfilm.app.theme.TvCinemaGlass
import com.anyfilm.app.theme.TvCinemaInk
import com.anyfilm.app.theme.TvCinemaMuted
import com.anyfilm.app.theme.TvCinemaStroke
import com.anyfilm.app.theme.TvFocusWhite
import kotlinx.coroutines.delay

/** Tab labels shown in the TV top navigation; indices match App's Tabs list. */
private val TvTabs = listOf("Beranda", "Cari", "Unduhan", "Profil")
private const val DownloadsTab = 2

private val BarHeight = 60.dp
private val BarPadding = 36.dp
private val BadgeShape = RoundedCornerShape(percent = 50)

/**
 * 10-foot top navigation bar in the Netflix / Disney+ TV mould: brand wordmark
 * on the left, a row of large remote-driven tabs, and a compact connection
 * status on the right.
 *
 * Each tab is focusable with the shared TV focus visual (warm halo + crisp
 * ring + subtle scale). The active tab reads clearly even when unfocused:
 * white bold label, orange pill tint and an orange underline. A remote-focused
 * tab additionally gets a brighter pill background, halo and scale.
 *
 * [focusKey] re-requests focus on the active tab only when it changes after the
 * first composition (e.g. the caller restores a route). The very first focus
 * request belongs to the screen content (hero button, retry button, ...) so
 * the bar never fights the content for the remote on launch.
 */
@Composable
fun TvTopBar(
    activeIndex: Int,
    onSelect: (Int) -> Unit,
    online: Boolean,
    activeDownloads: Int,
    onReconnect: () -> Unit,
    modifier: Modifier = Modifier,
    focusKey: Any? = activeIndex,
) {
    val activeFocus = remember { FocusRequester() }
    val isTv = LocalTvMode.current
    val lastKey = remember { mutableStateOf(focusKey) }
    LaunchedEffect(isTv, focusKey) {
        if (!isTv) return@LaunchedEffect
        if (lastKey.value == focusKey) return@LaunchedEffect
        lastKey.value = focusKey
        // Wait for the new active tab to be composed and pick up the requester.
        delay(90)
        runCatching { activeFocus.requestFocus() }
    }

    Column(
        modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to TvCinemaInk,
                    0.75f to TvCinemaGlass,
                    1f to TvCinemaGlass.copy(alpha = 0.78f),
                ),
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(BarHeight)
                .padding(horizontal = BarPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Brand wordmark: crimson accent bar + white "ANY" + brand-orange "FILM".
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(20.dp)
                        .background(TvCinemaCrimson, BadgeShape),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "ANY",
                    color = TvFocusWhite,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 22.sp,
                    letterSpacing = 1.4.sp,
                    maxLines = 1,
                )
                Text(
                    text = "FILM",
                    color = JazeeraOrange,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 22.sp,
                    letterSpacing = 1.4.sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(38.dp))

            // Primary navigation tabs.
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvTabs.forEachIndexed { index, label ->
                    val active = index == activeIndex
                    TvTab(
                        label = label,
                        active = active,
                        badgeCount = if (index == DownloadsTab) activeDownloads else 0,
                        focusRequester = if (active) activeFocus else null,
                        onClick = { onSelect(index) },
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            // Connection status: subtle frosted pill, reconnect CTA when offline.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .background(TvCinemaCard.copy(alpha = 0.85f), TvPillShape)
                        .border(1.dp, TvCinemaStroke, TvPillShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(if (online) Success else Error, CircleShape),
                    )
                    Text(
                        text = if (online) "Online" else "Offline",
                        color = if (online) TvCinemaMuted else TvFocusWhite,
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                    )
                }
                if (!online) {
                    Box(
                        modifier = Modifier
                            .tvClickable(
                                shape = TvPillShape,
                                focusScale = 1.07f,
                                glowColor = TvFocusWhite,
                                onClickLabel = "Sambung ulang",
                                role = Role.Button,
                                onClick = onReconnect,
                            )
                            .background(TvFocusWhite, TvPillShape)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Sambung ulang",
                            color = TvCinemaInk,
                            fontFamily = AppFontFamily,
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(TvCinemaStroke))
    }
}

/**
 * One remote-focusable nav tab. The focus requester sits before
 * [tvSelectable] in the modifier chain so it binds to the focus target that
 * `selectable` creates (putting it after would attach to nothing and silently
 * fail to request focus).
 */
@Composable
private fun TvTab(
    label: String,
    active: Boolean,
    badgeCount: Int,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val pill = TvPillShape
    val pillColor = when {
        focused -> TvFocusWhite.copy(alpha = 0.18f)
        active -> TvFocusWhite.copy(alpha = 0.08f)
        else -> Color.Transparent
    }
    Column(
        modifier = Modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .tvSelectable(
                selected = active,
                shape = pill,
                focusScale = 1.06f,
                glowColor = TvFocusWhite,
                role = Role.Tab,
                onClick = onClick,
            )
            .background(pillColor, pill)
            .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                text = label,
                color = if (active || focused) TvFocusWhite else TvCinemaMuted,
                fontFamily = AppFontFamily,
                fontWeight = if (active || focused) FontWeight.Bold else FontWeight.Medium,
                fontSize = 16.sp,
                maxLines = 1,
            )
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                        .background(TvCinemaCrimson, BadgeShape)
                        .padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (badgeCount > 9) "9+" else badgeCount.toString(),
                        color = TvFocusWhite,
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        // Active-tab crimson underline keeps the current section readable from 3m
        // even when focus is down in the content.
        Box(
            modifier = Modifier
                .width(if (active) 26.dp else 0.dp)
                .height(3.dp)
                .background(if (active) TvCinemaCrimson else Color.Transparent, BadgeShape),
        )
    }
}

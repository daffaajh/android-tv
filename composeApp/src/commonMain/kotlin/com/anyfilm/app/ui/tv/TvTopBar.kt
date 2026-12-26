package com.anyfilm.app.ui.tv

import androidx.compose.foundation.background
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.theme.AppFontFamily
import com.anyfilm.app.theme.CanvasDark
import com.anyfilm.app.theme.Error
import com.anyfilm.app.theme.HairlineDark
import com.anyfilm.app.theme.Ink
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.Success
import com.anyfilm.app.theme.TextHeadline
import com.anyfilm.app.theme.TextSecondary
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

    Column(modifier.fillMaxWidth().background(CanvasDark)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(BarHeight)
                .padding(horizontal = BarPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Brand wordmark: white "ANY" + brand-orange "FILM".
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "ANY",
                    color = Color.White,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 21.sp,
                    letterSpacing = 1.2.sp,
                    maxLines = 1,
                )
                Text(
                    text = "FILM",
                    color = JazeeraOrange,
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 21.sp,
                    letterSpacing = 1.2.sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(38.dp))

            // Primary navigation tabs.
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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

            // Connection status: always visible, reconnect affordance only when offline.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(if (online) Success else Error, CircleShape),
                    )
                    Text(
                        text = if (online) "Online" else "Offline",
                        color = if (online) TextSecondary else TextHeadline,
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        maxLines = 1,
                    )
                }
                if (!online) {
                    Box(
                        modifier = Modifier
                            .tvClickable(
                                shape = TvPillShape,
                                focusScale = 1.05f,
                                onClickLabel = "Sambung ulang",
                                role = Role.Button,
                                onClick = onReconnect,
                            )
                            .background(JazeeraOrange, TvPillShape)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Sambung ulang",
                            color = Ink,
                            fontFamily = AppFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = HairlineDark)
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
        focused && active -> JazeeraOrange.copy(alpha = 0.24f)
        focused -> Color.White.copy(alpha = 0.11f)
        active -> Color.White.copy(alpha = 0.05f)
        else -> Color.Transparent
    }
    Column(
        modifier = Modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .tvSelectable(
                selected = active,
                shape = pill,
                focusScale = 1.05f,
                role = Role.Tab,
                onClick = onClick,
            )
            .background(pillColor, pill)
            .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                text = label,
                color = if (active) Color.White else TextSecondary.copy(alpha = 0.82f),
                fontFamily = AppFontFamily,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                fontSize = 17.sp,
                maxLines = 1,
            )
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                        .background(JazeeraOrange, BadgeShape)
                        .padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (badgeCount > 9) "9+" else badgeCount.toString(),
                        color = Ink,
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        // Active-tab underline keeps the current section readable from 3m
        // even when focus is down in the content.
        Box(
            modifier = Modifier
                .width(22.dp)
                .height(3.dp)
                .background(if (active) JazeeraOrange else Color.Transparent, BadgeShape),
        )
    }
}

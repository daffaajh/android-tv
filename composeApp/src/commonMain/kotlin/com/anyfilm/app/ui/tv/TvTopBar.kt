package com.anyfilm.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.theme.AppFontFamily
import com.anyfilm.app.theme.CanvasDark
import com.anyfilm.app.theme.HairlineDark
import com.anyfilm.app.theme.Ink
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.Slate
import com.anyfilm.app.theme.Spacing
import com.anyfilm.app.theme.Success
import com.anyfilm.app.theme.TextHeadline
import com.anyfilm.app.theme.TextSecondary

/** Tab labels shown in the TV top navigation; indices match App's Tabs list. */
private val TvTabs = listOf("Home", "Search", "Downloads", "Profile")
private const val DownloadsTab = 2

/**
 * 10-foot top navigation bar: brand mark, tab row driven by the remote
 * (LEFT/RIGHT to move, OK to open) with the shared focus glow, and a compact
 * connection / downloads status on the right.
 *
 * [focusKey] re-requests initial focus on the active tab whenever it changes
 * (route changes, returning from Detail/Player) so the remote always has a
 * visible focus target.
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
    TvRequestInitialFocus(activeFocus, focusKey)
    Column(modifier.fillMaxWidth().background(CanvasDark)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = Spacing.xxl),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Brand mark
            Box(
                modifier = Modifier.size(30.dp).background(JazeeraOrange),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "AF",
                    style = androidx.compose.material3.LocalTextStyle.current.copy(
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 13.sp,
                    ),
                    color = Ink,
                )
            }
            Spacer(Modifier.width(Spacing.sm))
            Text(
                text = "ANYFILM",
                color = TextHeadline,
                fontFamily = AppFontFamily,
                fontWeight = FontWeight.Black,
                fontSize = 16.sp,
                letterSpacing = 1.sp,
            )
            Spacer(Modifier.width(Spacing.xxl))

            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvTabs.forEachIndexed { index, label ->
                    val active = index == activeIndex
                    Column(
                        modifier = Modifier
                            .tvSelectable(
                                selected = active,
                                shape = TvDefaultShape,
                                focusScale = 1.06f,
                                role = Role.Tab,
                                onClick = { onSelect(index) },
                            )
                            .then(if (active) Modifier.focusRequester(activeFocus) else Modifier)
                            .padding(horizontal = Spacing.md, vertical = Spacing.xs),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            Text(
                                text = label,
                                color = if (active) TextHeadline else TextSecondary,
                                fontFamily = AppFontFamily,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 15.sp,
                            )
                            if (index == DownloadsTab && activeDownloads > 0) {
                                Box(
                                    modifier = Modifier.size(16.dp).background(JazeeraOrange, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = activeDownloads.toString(),
                                        color = Ink,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .width(if (active) 22.dp else 0.dp)
                                .height(2.dp)
                                .background(if (active) JazeeraOrange else Color.Transparent),
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Row(
                modifier = Modifier
                    .tvClickable(shape = CircleShape, focusScale = 1.06f, onClick = onReconnect)
                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(7.dp).background(if (online) Success else Slate, CircleShape))
                Text(
                    text = if (online) "Online" else "Offline",
                    color = TextSecondary,
                    fontFamily = AppFontFamily,
                    fontSize = 12.sp,
                )
            }
        }
        HorizontalDivider(color = HairlineDark)
    }
}

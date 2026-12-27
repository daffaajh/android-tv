package com.anyfilm.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.data.download.DownloadStatus
import com.anyfilm.app.data.download.DownloadStore
import com.anyfilm.app.theme.EditorialType
import com.anyfilm.app.theme.Spacing
import com.anyfilm.app.theme.TvCinemaCard
import com.anyfilm.app.theme.TvCinemaCrimson
import com.anyfilm.app.theme.TvCinemaInk
import com.anyfilm.app.theme.TvCinemaMuted
import com.anyfilm.app.theme.TvCinemaStroke
import com.anyfilm.app.theme.TvFocusWhite

private val Tabs = listOf("Home", "Search", "Downloads", "Profile")
private const val DownloadsTab = 2

/**
 * Global download strip above the tab bar, shown on every screen while a
 * download is active: thin crimson progress line, title and percent.
 */
@Composable
fun DownloadBanner(onOpenDownloads: () -> Unit, modifier: Modifier = Modifier) {
    val jobs = DownloadStore.active
    val job = jobs.firstOrNull { it.status == DownloadStatus.Running }
        ?: jobs.firstOrNull { it.status == DownloadStatus.Queued }
        ?: jobs.firstOrNull()
        ?: return
    val progress = job.progress.coerceIn(0f, 1f)

    Column(
        modifier
            .fillMaxWidth()
            .background(TvCinemaCard)
            .clickable(onClick = onOpenDownloads),
    ) {
        Box(Modifier.fillMaxWidth().height(2.5.dp).background(TvCinemaStroke)) {
            Box(
                Modifier
                    .fillMaxWidth(progress)
                    .height(2.5.dp)
                    .background(TvCinemaCrimson),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = job.title,
                style = EditorialType.caption,
                color = TvFocusWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(Spacing.sm))
            Text(
                text = "${(progress * 100).toInt()}%",
                style = EditorialType.caption.copy(fontWeight = FontWeight.Bold),
                color = TvCinemaCrimson,
            )
        }
    }
}

/** Obsidian cinema bottom bar: crimson active pill indicator, crisp white active label, live Downloads badge. */
@Composable
fun BottomBar(activeIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val activeDownloads = DownloadStore.active.count {
        it.status == DownloadStatus.Running || it.status == DownloadStatus.Queued
    }
    Column(modifier.fillMaxWidth().background(TvCinemaInk)) {
        HorizontalDivider(color = TvCinemaStroke)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.xs, bottom = Spacing.md),
        ) {
            Tabs.forEachIndexed { index, label ->
                val active = index == activeIndex
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelect(index) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .width(24.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(if (active) TvCinemaCrimson else Color.Transparent),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Text(
                            text = label,
                            style = EditorialType.caption.copy(
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (active) TvFocusWhite else TvCinemaMuted,
                        )
                        if (index == DownloadsTab && activeDownloads > 0) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(TvCinemaCrimson),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = activeDownloads.toString(),
                                    style = EditorialType.caption.copy(
                                        fontSize = 9.sp,
                                        lineHeight = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = TvFocusWhite,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

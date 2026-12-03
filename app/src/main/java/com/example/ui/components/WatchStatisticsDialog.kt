package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.HostProfile
import com.example.data.stats.WatchStatisticsAggregator
import com.example.data.stats.WatchStatisticsSnapshot
import com.example.data.stats.WatchStatsLabels
import com.example.data.stats.WatchStatsThemeConfig
import com.example.i18n.LocalAppStrings
import org.json.JSONObject
import java.util.Locale

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WatchStatisticsDialog(
    snapshot: WatchStatisticsSnapshot,
    profiles: List<HostProfile>,
    selectedProfileKey: String,
    onSelectProfileKey: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val cs = MaterialTheme.colorScheme

    val themeConfig = remember(cs) {
        WatchStatsThemeConfig(
            isDark = cs.background.luminance() < 0.5f,
            primaryHex = colorToHex(cs.primary),
            secondaryHex = colorToHex(cs.secondary),
            tertiaryHex = colorToHex(cs.tertiary),
            backgroundHex = colorToHex(cs.background),
            surfaceHex = colorToHex(cs.surface),
            surfaceVariantHex = colorToHex(cs.surfaceVariant),
            onSurfaceHex = colorToHex(cs.onSurface),
            onSurfaceVariantHex = colorToHex(cs.onSurfaceVariant),
            outlineHex = colorToHex(cs.outline)
        )
    }

    val labels = remember(s) {
        WatchStatsLabels(
            allProfiles = s.watchStatsAllProfiles,
            totalViewingTime = s.watchStatsTotalTime,
            genreBreakdown = s.watchStatsGenreBreakdown,
            frequentlyWatchedTimes = s.watchStatsFrequentTimes,
            dailyActivity = s.watchStatsDailyActivity,
            hourlyActivity = s.watchStatsHourlyActivity,
            weeklyHeatmap = s.watchStatsWeeklyHeatmap,
            profileComparison = s.watchStatsProfileComparison,
            sessionsLabel = s.watchStatsSessions,
            titlesWatchedLabel = s.watchStatsTitlesWatched,
            topGenreLabel = s.watchStatsTopGenre,
            peakTimeLabel = s.watchStatsPeakTime,
            noDataTitle = s.watchStatsEmptyTitle,
            noDataSubtitle = s.watchStatsEmptySubtitle,
            estimatedBaselineNote = s.watchStatsBaselineNote
        )
    }

    val payloadJson = remember(snapshot, themeConfig, labels) {
        snapshot.toJson(theme = themeConfig, labels = labels)
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isPageReady by remember { mutableStateOf(false) }

    LaunchedEffect(payloadJson, isPageReady, webViewRef) {
        val wv = webViewRef
        if (wv != null && isPageReady) {
            val jsCall = "window.renderWatchStats(${JSONObject.quote(payloadJson)});"
            wv.evaluateJavascript(jsCall, null)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler { onDismiss() }

        Surface(
            color = cs.background,
            shape = RoundedCornerShape(0.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("watch_statistics_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(cs.primary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.BarChart,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = s.watchStatsTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = cs.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = s.watchStatsSubtitle,
                                fontSize = 12.sp,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("watch_stats_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = s.closeAction,
                            tint = cs.onSurface
                        )
                    }
                }

                // Profile Selector Strip
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("watch_stats_profile_chips")
                ) {
                    item(key = WatchStatisticsAggregator.ALL_PROFILES_KEY) {
                        val isAll = selectedProfileKey == WatchStatisticsAggregator.ALL_PROFILES_KEY
                        FilterChip(
                            selected = isAll,
                            onClick = { onSelectProfileKey(WatchStatisticsAggregator.ALL_PROFILES_KEY) },
                            label = {
                                Text(
                                    text = s.watchStatsAllProfiles,
                                    fontWeight = if (isAll) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = cs.primary.copy(alpha = 0.2f),
                                selectedLabelColor = cs.primary
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (isAll) cs.primary else cs.outline.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("watch_stats_profile_all")
                        )
                    }

                    items(profiles, key = { it.compositeKey }) { profile ->
                        val isSelected = selectedProfileKey == profile.compositeKey
                        val dotColor = parseProfileHexColor(profile.avatarColorHex, cs.primary)
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectProfileKey(profile.compositeKey) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                            },
                            label = {
                                Text(
                                    text = "${profile.name} (${profile.maxRating.label})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = dotColor.copy(alpha = 0.2f),
                                selectedLabelColor = cs.onSurface
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) dotColor else cs.outline.copy(alpha = 0.55f)
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("watch_stats_profile_${profile.id}")
                        )
                    }
                }

                HorizontalDivider(color = cs.outline.copy(alpha = 0.35f))

                // Embedded D3.js Dashboard WebView
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("watch_stats_d3_webview"),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(cs.background.toArgb())
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = false
                            settings.allowFileAccess = true
                            settings.allowContentAccess = false
                            settings.builtInZoomControls = false
                            settings.displayZoomControls = false
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    // Lock navigation strictly to local assets
                                    return true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    isPageReady = true
                                    view?.evaluateJavascript(
                                        "window.renderWatchStats(${JSONObject.quote(payloadJson)});",
                                        null
                                    )
                                }
                            }
                            webViewRef = this
                            loadUrl("file:///android_asset/stats/watch_statistics.html")
                        }
                    },
                    update = { view ->
                        view.setBackgroundColor(cs.background.toArgb())
                        webViewRef = view
                    }
                )
            }
        }
    }
}

private fun colorToHex(color: Color): String {
    val rgb = color.toArgb() and 0xFFFFFF
    return String.format(Locale.US, "#%06X", rgb)
}

private fun parseProfileHexColor(hex: String, fallback: Color): Color {
    return try {
        val clean = hex.trim().removePrefix("#")
        if (clean.length == 6) {
            Color(android.graphics.Color.parseColor("#$clean"))
        } else {
            fallback
        }
    } catch (_: Exception) {
        fallback
    }
}

package com.example.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision

private val imdbResizePattern = Regex("""\._V1_[^/]*?(\.\w+)$""")
private val tmdbSizePattern = Regex("""^(https?://image\.tmdb\.org/t/p/)(original|w780|w1280)(/.+)$""", RegexOption.IGNORE_CASE)

/**
 * Rewrites remote IMDb / TMDb artwork URLs to card-appropriate resolutions so show posters
 * and episode stills download quickly without multi-megabyte full-resolution transfers.
 */
fun optimizeArtworkUrl(rawUrl: String, targetWidthPx: Int = 480): String {
    val trimmed = rawUrl.trim()
    if (trimmed.isBlank()) return ""
    if (trimmed.startsWith("content://") || trimmed.startsWith("file://") || trimmed.startsWith("/")) {
        return trimmed
    }

    val httpsUrl = if (trimmed.startsWith("http://", ignoreCase = true) &&
        (trimmed.contains("media-amazon.com", ignoreCase = true) ||
            trimmed.contains("imdb.com", ignoreCase = true) ||
            trimmed.contains("tmdb.org", ignoreCase = true) ||
            trimmed.contains("tvmaze.com", ignoreCase = true))
    ) {
        "https://${trimmed.substring(7)}"
    } else {
        trimmed
    }

    if (httpsUrl.contains("media-amazon.com", ignoreCase = true) || httpsUrl.contains("._V1_")) {
        val safeW = targetWidthPx.coerceIn(240, 720)
        return imdbResizePattern.replace(httpsUrl, "._V1_UX${safeW}_$1")
    }

    if (targetWidthPx <= 540) {
        val tmdbMatch = tmdbSizePattern.find(httpsUrl)
        if (tmdbMatch != null) {
            return "${tmdbMatch.groupValues[1]}w500${tmdbMatch.groupValues[3]}"
        }
    }

    return httpsUrl
}

@Composable
fun rememberOptimizedImageRequest(
    url: String,
    widthPx: Int = 480,
    heightPx: Int = 640
): Any? {
    val context = LocalContext.current
    val optimized = remember(url, widthPx) { optimizeArtworkUrl(url, widthPx) }
    return remember(context, optimized, widthPx, heightPx) {
        if (optimized.isBlank()) {
            null
        } else if (optimized.startsWith("content://") || optimized.startsWith("file://") || optimized.startsWith("/")) {
            optimized
        } else {
            ImageRequest.Builder(context)
                .data(optimized)
                .size(widthPx, heightPx)
                .precision(Precision.INEXACT)
                .allowRgb565(true)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .memoryCacheKey("${optimized}_${widthPx}x${heightPx}")
                .diskCacheKey(optimized)
                .build()
        }
    }
}

fun enqueueArtworkPrefetch(
    context: Context,
    urls: List<String>,
    widthPx: Int = 480,
    heightPx: Int = 640,
    limit: Int = 24
) {
    val loader = Coil.imageLoader(context)
    urls.asSequence()
        .map { optimizeArtworkUrl(it, widthPx) }
        .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
        .distinct()
        .take(limit)
        .forEach { optimized ->
            val request = ImageRequest.Builder(context)
                .data(optimized)
                .size(widthPx, heightPx)
                .precision(Precision.INEXACT)
                .allowRgb565(true)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .memoryCacheKey("${optimized}_${widthPx}x${heightPx}")
                .diskCacheKey(optimized)
                .build()
            loader.enqueue(request)
        }
}

package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.CollectionsFilter
import com.example.data.model.HostServerConfig
import com.example.data.model.MediaItem
import com.example.data.model.MediaSortOption
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.WatchStatus
import com.example.data.remote.LootStreamHostClient
import com.example.preferences.AppPreferences
import com.example.ui.MediaFilterEngine
import com.example.util.MediaBackupManager
import androidx.compose.ui.unit.dp
import com.example.ui.density.ScreenCategory
import com.example.ui.density.computeScreenDensityInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleUnitTest {

    @Test
    fun normalizeServerUrl_addsSchemeAndTrimsTrailingSlash() {
        assertEquals("https://media.example.com", LootStreamHostClient.normalizeServerUrl("https://media.example.com/"))
        assertEquals("http://192.168.1.50:8765", LootStreamHostClient.normalizeServerUrl("192.168.1.50:8765/"))
    }

    @Test
    fun parseLibraryJson_parsesHostPayloadIntoMediaItems() {
        val server = HostServerConfig(
            id = "srv_1",
            name = "Gaming PC",
            serverUrl = "http://192.168.1.42:8765",
            hostPlatform = "Windows",
            accessToken = "tok_123",
            deviceId = "dev_1"
        )
        val json = """
            {
              "serverId": "srv_1",
              "serverName": "Gaming PC",
              "items": [
                {
                  "id": "item_movie_1",
                  "title": "Cyber Drift",
                  "subtitle": "Movies",
                  "overview": "Sci-fi feature.",
                  "mediaType": "MOVIE",
                  "streamUrl": "/api/stream/item_movie_1",
                  "durationMs": 600000,
                  "playbackPositionMs": 120000,
                  "releaseYear": 2024,
                  "communityRating": 8.4,
                  "genres": ["Sci-Fi", "Action"],
                  "codecBadge": "MP4",
                  "isFavorite": true,
                  "watchStatus": "IN_PROGRESS",
                  "playCount": 1,
                  "fileSizeBytes": 104857600
                }
              ]
            }
        """.trimIndent()

        val items = LootStreamHostClient.parseLibraryJson(json, server)
        assertEquals(1, items.size)
        val item = items.first()
        assertEquals("host_srv_1_item_movie_1", item.id)
        assertEquals("item_movie_1", item.remoteItemId)
        assertEquals(MediaType.MOVIE, item.mediaType)
        assertEquals(MediaSourceType.PC_HOST, item.sourceType)
        assertEquals(600_000L, item.durationMs)
        assertEquals(120_000L, item.playbackPositionMs)
        assertEquals(WatchStatus.IN_PROGRESS, item.watchStatus)
        assertTrue(item.isFavorite)
        assertEquals("http://192.168.1.42:8765/api/stream/item_movie_1", item.streamUrl)
    }

    @Test
    fun filterEngine_filtersAndSortsMediaLibrary() {
        val sample = listOf(
            MediaItem(
                id = "1",
                title = "Beta Track",
                mediaType = MediaType.AUDIO,
                sourceType = MediaSourceType.LOCAL,
                streamUrl = "content://media/1",
                durationMs = 180_000L,
                isFavorite = true,
                watchStatus = WatchStatus.WATCHED
            ),
            MediaItem(
                id = "2",
                title = "Alpha Movie",
                mediaType = MediaType.MOVIE,
                sourceType = MediaSourceType.PC_HOST,
                streamUrl = "http://192.168.1.42:8765/api/stream/2",
                durationMs = 5_400_000L,
                communityRating = 9.1,
                watchStatus = WatchStatus.IN_PROGRESS
            )
        )

        val hostOnly = MediaFilterEngine.filterAndSort(
            items = sample,
            searchQuery = "alpha",
            sourceFilter = MediaSourceType.PC_HOST,
            mediaTypeFilter = MediaType.ALL,
            watchStatusFilter = null,
            sortOption = MediaSortOption.TITLE_ASC
        )
        assertEquals(1, hostOnly.size)
        assertEquals("2", hostOnly.first().id)

        val hostVault = MediaFilterEngine.filterCollections(
            items = sample,
            filter = CollectionsFilter.HOST_ONLY,
            searchQuery = ""
        )
        assertEquals(1, hostVault.size)
        assertEquals("2", hostVault.first().id)

        val favVault = MediaFilterEngine.filterCollections(
            items = sample,
            filter = CollectionsFilter.FAVORITES,
            searchQuery = ""
        )
        assertEquals(1, favVault.size)
        assertEquals("1", favVault.first().id)
    }

    @Test
    fun backupManager_roundTripsJsonPayload() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val prefs = AppPreferences(context)
        prefs.activeHostProfileKey = "srv_test_main"

        val server = HostServerConfig(
            id = "srv_test",
            name = "Test PC Host",
            serverUrl = "http://10.0.0.5:8765",
            hostPlatform = "Windows",
            accessToken = "secret_tok",
            deviceId = "d_1"
        )
        val media = MediaItem(
            id = "url_1",
            title = "Live Stream",
            mediaType = MediaType.LIVE_STREAM,
            sourceType = MediaSourceType.STREAM_URL,
            streamUrl = "https://example.com/live.m3u8",
            isFavorite = true
        )

        val json = MediaBackupManager.buildBackupJson(context, prefs, listOf(server), listOf(media))
        assertEquals(false, json.contains("secret_tok"))
        val parsed = MediaBackupManager.parseBackupJson(json)
        assertEquals("srv_test_main", parsed.preferencesObj?.optString("activeHostProfileKey"))
        assertEquals(1, parsed.servers.size)
        assertEquals("Test PC Host", parsed.servers.first().name)
        assertEquals("Windows", parsed.servers.first().hostPlatform)
        assertEquals("", parsed.servers.first().accessToken)
        assertEquals(1, parsed.items.size)
        assertEquals("https://example.com/live.m3u8", parsed.items.first().streamUrl)
        assertTrue(parsed.items.first().isFavorite)
    }

    @Test
    fun httpLoggingConfigurator_redactsSensitiveQueryParams() {
        val raw = "--> GET https://example.com/lookup?apikey=supersecret123&api_key=tmdb999&token=abc&title=Inception"
        val sanitized = com.example.data.remote.HttpLoggingConfigurator.sanitizeLogMessage(raw)
        assertEquals(false, sanitized.contains("supersecret123"))
        assertEquals(false, sanitized.contains("tmdb999"))
        assertEquals(false, sanitized.contains("=abc"))
        assertTrue(sanitized.contains("title=Inception"))
    }

    @Test
    fun parsePairQrPayload_handlesDeepLinkJsonAndInvalidInputs() {
        val deepLink = "lootstream://pair?url=http%3A%2F%2F192.168.1.42%3A8765&code=224312&name=Living%20Room%20PC"
        val parsed = LootStreamHostClient.parsePairQrPayload(deepLink)!!
        assertEquals("http://192.168.1.42:8765", parsed.url)
        assertEquals("224312", parsed.code)
        assertEquals("Living Room PC", parsed.name)

        val jsonQr = """{"url":"10.0.0.12:8765","quickCode":"654-321","name":"LinuxBox"}"""
        val parsedJson = LootStreamHostClient.parsePairQrPayload(jsonQr)!!
        assertEquals("http://10.0.0.12:8765", parsedJson.url)
        assertEquals("654321", parsedJson.code)
        assertEquals("LinuxBox", parsedJson.name)

        assertEquals(null, LootStreamHostClient.parsePairQrPayload("not-a-valid-qr-code"))
    }

    @Test
    fun zxingQrReader_decodesLootStreamPairUri() {
        val uri = "lootstream://pair?url=http%3A%2F%2F192.168.1.50%3A8765&code=839201&name=Desktop"
        val writer = com.google.zxing.qrcode.QRCodeWriter()
        val matrix = writer.encode(
            uri,
            com.google.zxing.BarcodeFormat.QR_CODE,
            240,
            240,
            mapOf(com.google.zxing.EncodeHintType.ERROR_CORRECTION to com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M)
        )
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                pixels[y * w + x] = if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        val source = com.google.zxing.RGBLuminanceSource(w, h, pixels)
        val bitmap = com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source))
        val decoded = com.google.zxing.qrcode.QRCodeReader().decode(bitmap).text
        assertEquals(uri, decoded)
    }

    @Test
    fun mediaTitleParser_extractsCleanTitleYearAndSeriesFlag() {
        val movie = MediaItem(
            id = "m1",
            title = "Dune.Part.Two.2024.2160p.WEB-DL.x265.mkv",
            mediaType = MediaType.MOVIE,
            streamUrl = "http://localhost/1"
        )
        val parsedMovie = com.example.data.remote.MediaTitleParser.parse(movie)
        assertEquals("Dune Part Two", parsedMovie.cleanTitle)
        assertEquals(2024, parsedMovie.year)
        assertEquals(false, parsedMovie.isSeries)

        val episode = MediaItem(
            id = "e1",
            title = "Breaking Bad - S02E05 - Breakage (1080p)",
            seriesName = "Breaking Bad",
            mediaType = MediaType.EPISODE,
            streamUrl = "http://localhost/2"
        )
        val parsedEpisode = com.example.data.remote.MediaTitleParser.parse(episode)
        assertEquals("Breaking Bad", parsedEpisode.cleanTitle)
        assertEquals(true, parsedEpisode.isSeries)

        val autoDetectedShow = MediaItem(
            id = "v1",
            title = "Severance.S01E01.1080p.WEBRip",
            mediaType = MediaType.VIDEO,
            streamUrl = "content://media/3"
        )
        val parsedShow = com.example.data.remote.MediaTitleParser.parse(autoDetectedShow)
        assertEquals("Severance", parsedShow.cleanTitle)
        assertEquals(true, parsedShow.isSeries)
    }

    @Test
    fun mediaMetadataEnricher_fetchesAndAppliesHostProxyMetadata() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        var capturedAuth: String? = null

        val fakeProxyApi = object : com.example.data.remote.LootStreamMetadataProxyApi {
            override suspend fun lookupMetadata(
                authorization: String?,
                title: String,
                year: Int?,
                type: String,
                dataSaver: Int,
                season: Int?,
                episode: Int?,
                imdbId: String?
            ) = retrofit2.Response.success(
                com.example.data.remote.HostMetadataLookupResponse(
                    providerConfigured = true,
                    matched = true,
                    metadata = com.example.data.remote.HostMetadataPayload(
                        posterUrl = "https://img.omdbapi.com/inception.jpg",
                        backdropUrl = "",
                        overview = "A thief steals corporate secrets through dream-sharing technology.",
                        releaseYear = 2010,
                        communityRating = 8.8,
                        genres = listOf("Action", "Adventure", "Sci-Fi"),
                        cast = listOf("Leonardo DiCaprio", "Joseph Gordon-Levitt", "Elliot Page"),
                        director = "Christopher Nolan",
                        imdbId = "tt1375666",
                        providerName = "TMDb"
                    )
                )
            ).also {
                capturedAuth = authorization
            }
        }

        val enricher = com.example.data.remote.MediaMetadataEnricher(
            context = context,
            proxyApiProvider = { fakeProxyApi }
        )

        val host = HostServerConfig(
            id = "srv_1",
            name = "Home Host",
            serverUrl = "http://192.168.1.42:8765",
            hostPlatform = "Linux",
            accessToken = "tok_private_abc",
            deviceId = "dev_1"
        )

        val rawItem = MediaItem(
            id = "mov_1",
            title = "Inception (2010) 1080p",
            overview = "Imported from device: Inception.mkv",
            mediaType = MediaType.MOVIE,
            streamUrl = "http://localhost/inception.mkv",
            serverId = "srv_1"
        )
        val outcome = enricher.fetchMetadataForItem(rawItem, listOf(host))
        assertTrue(outcome.anyHostReached)
        assertTrue(outcome.anyHostProviderConfigured)
        assertEquals("Bearer tok_private_abc", capturedAuth)

        val fetched = outcome.metadata!!
        assertEquals("https://img.omdbapi.com/inception.jpg", fetched.posterUrl)
        assertEquals("Christopher Nolan", fetched.director)
        assertEquals(listOf("Leonardo DiCaprio", "Joseph Gordon-Levitt", "Elliot Page"), fetched.cast)

        val enriched = com.example.data.remote.MediaMetadataEnricher.applyToItem(rawItem, fetched)
        assertEquals("https://img.omdbapi.com/inception.jpg", enriched.posterUrl)
        assertEquals("A thief steals corporate secrets through dream-sharing technology.", enriched.overview)
        assertEquals(listOf("Leonardo DiCaprio", "Joseph Gordon-Levitt", "Elliot Page"), enriched.cast)
        assertEquals("Christopher Nolan", enriched.director)
        assertEquals("tt1375666", enriched.imdbId)
        assertEquals(2010, enriched.releaseYear)
        assertEquals(8.8, enriched.communityRating!!, 0.01)

        // Search by cast actor & director works in MediaFilterEngine
        val byActor = MediaFilterEngine.filterAndSort(
            items = listOf(enriched),
            searchQuery = "dicaprio",
            sourceFilter = MediaSourceType.ALL,
            mediaTypeFilter = MediaType.ALL,
            watchStatusFilter = null,
            sortOption = MediaSortOption.TITLE_ASC
        )
        assertEquals(1, byActor.size)
    }

    @Test
    fun tailscaleUrlNormalization_preservesHttpsAndExplicitPorts() {
        assertEquals("https://my-pc.tailnet.ts.net", LootStreamHostClient.normalizeEndpointUrl("https://my-pc.tailnet.ts.net/"))
        assertEquals("http://100.64.12.34:8080", LootStreamHostClient.normalizeEndpointUrl("100.64.12.34:8080/"))
        assertEquals("http://100.64.12.34:8765", LootStreamHostClient.normalizeEndpointUrl("100.64.12.34"))
        assertEquals("http://my-pc.tailnet.ts.net:9090", LootStreamHostClient.normalizeEndpointUrl("http://my-pc.tailnet.ts.net:9090"))
    }

    @Test
    fun parsePairQrPayload_extractsDualLocalAndTailscaleUrls() {
        val jsonPayload = """
            {
              "url": "http://192.168.1.44:8765",
              "localIp": "192.168.1.44",
              "tailscaleIp": "100.99.42.10",
              "remoteIp": "100.99.42.10",
              "port": 8765,
              "code": "482910",
              "name": "Living Room PC"
            }
        """.trimIndent()
        val parsed = LootStreamHostClient.parsePairQrPayload(jsonPayload)!!
        assertEquals("http://192.168.1.44:8765", parsed.url)
        assertEquals("http://100.99.42.10:8765", parsed.remoteUrl)
        assertEquals("482910", parsed.code)
        assertEquals("Living Room PC", parsed.name)

        val deepLinkPayload = "lootstream://pair?url=http%3A%2F%2F192.168.1.44%3A8765&tailscaleIp=100.88.1.5&port=8765&code=123456"
        val parsedLink = LootStreamHostClient.parsePairQrPayload(deepLinkPayload)!!
        assertEquals("http://192.168.1.44:8765", parsedLink.url)
        assertEquals("http://100.88.1.5:8765", parsedLink.remoteUrl)
        assertEquals("123456", parsedLink.code)
    }

    @Test
    fun appPreferences_storesLocalRemoteAndToken() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val prefs = AppPreferences(context)
        prefs.localHostUrl = "http://192.168.1.50:8765"
        prefs.remoteTailscaleUrl = "http://100.70.20.30:8765"
        prefs.pairingToken = "tok_tailscale_xyz"
        prefs.isTailscaleRemoteEnabled = true

        assertEquals("http://192.168.1.50:8765", prefs.localHostUrl)
        assertEquals("http://100.70.20.30:8765", prefs.remoteTailscaleUrl)
        assertEquals("tok_tailscale_xyz", prefs.pairingToken)
        assertTrue(prefs.isTailscaleRemoteEnabled)
    }

    @Test
    fun screenDensityInfo_adaptsToDesktopAndWideDesktopWindows() {
        val phone = computeScreenDensityInfo(
            densityDpi = 420,
            densityScale = 2.625f,
            fontScale = 1.0f,
            widthPx = 1080,
            heightPx = 2400,
            widthDp = 411,
            heightDp = 914
        )
        assertEquals(ScreenCategory.STANDARD, phone.screenCategory)
        assertFalse(phone.isDesktopMode)
        assertFalse(phone.isWideDesktopMode)
        assertEquals(1, phone.gridColumns)
        assertEquals(600.dp, phone.maxContentWidth)
        assertEquals(520.dp, phone.maxDialogWidth)

        val foldable = computeScreenDensityInfo(
            densityDpi = 420,
            densityScale = 2.625f,
            fontScale = 1.0f,
            widthPx = 1837,
            heightPx = 2200,
            widthDp = 700,
            heightDp = 838
        )
        assertEquals(ScreenCategory.FOLDABLE, foldable.screenCategory)
        assertFalse(foldable.isDesktopMode)
        assertFalse(foldable.isWideDesktopMode)
        assertEquals(2, foldable.gridColumns)
        assertEquals(900.dp, foldable.maxContentWidth)
        assertEquals(580.dp, foldable.maxDialogWidth)

        val desktop = computeScreenDensityInfo(
            densityDpi = 160,
            densityScale = 1.0f,
            fontScale = 1.0f,
            widthPx = 1024,
            heightPx = 768,
            widthDp = 1024,
            heightDp = 768
        )
        assertEquals(ScreenCategory.TABLET, desktop.screenCategory)
        assertTrue(desktop.isDesktopMode)
        assertFalse(desktop.isWideDesktopMode)
        assertEquals(3, desktop.gridColumns)
        assertEquals(1240.dp, desktop.maxContentWidth)
        assertEquals(720.dp, desktop.maxDialogWidth)

        val wideDesktop = computeScreenDensityInfo(
            densityDpi = 160,
            densityScale = 1.0f,
            fontScale = 1.0f,
            widthPx = 1400,
            heightPx = 900,
            widthDp = 1400,
            heightDp = 900
        )
        assertEquals(ScreenCategory.TABLET, wideDesktop.screenCategory)
        assertTrue(wideDesktop.isDesktopMode)
        assertTrue(wideDesktop.isWideDesktopMode)
        assertEquals(4, wideDesktop.gridColumns)
        assertEquals(1440.dp, wideDesktop.maxContentWidth)
        assertEquals(720.dp, wideDesktop.maxDialogWidth)
    }
}

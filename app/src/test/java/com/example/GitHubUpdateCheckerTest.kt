package com.example

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.GitHubUpdateChecker
import com.example.preferences.AppPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GitHubUpdateCheckerTest {

    @Test
    fun semverParsingAndComparison_handlesPrefixesAndPatchVersions() {
        assertEquals(listOf(1, 0, 1), GitHubUpdateChecker.parseSemver("v1.0.1"))
        assertEquals(listOf(2, 3, 0), GitHubUpdateChecker.parseSemver("2.3"))
        assertNull(GitHubUpdateChecker.parseSemver("host-latest"))
        assertTrue(GitHubUpdateChecker.compareSemver("v1.0.1", "1.0.0") > 0)
        assertTrue(GitHubUpdateChecker.compareSemver("v1.2.0", "v1.1.9") > 0)
        assertEquals(0, GitHubUpdateChecker.compareSemver("v1.0.0", "1.0.0"))
        assertTrue(GitHubUpdateChecker.compareSemver("1.0.0", "1.0.1") < 0)
    }

    @Test
    fun findLatestAndroidRelease_ignoresDesktopOnlyHostLatestAndSameVersion() {
        val releasesJson = """
            [
              {
                "tag_name": "host-latest",
                "name": "Desktop Host Rolling Build",
                "body": "Windows and Linux host installers",
                "html_url": "https://github.com/BIGBKOG/LootStream/releases/tag/host-latest",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-11-30T10:00:00Z",
                "assets": [
                  {
                    "name": "LootStreamHost-Setup.exe",
                    "browser_download_url": "https://github.com/BIGBKOG/LootStream/releases/download/host-latest/LootStreamHost-Setup.exe"
                  },
                  {
                    "name": "LootStreamHost-Linux.deb",
                    "browser_download_url": "https://github.com/BIGBKOG/LootStream/releases/download/host-latest/LootStreamHost-Linux.deb"
                  }
                ]
              },
              {
                "tag_name": "v1.0.0",
                "name": "LootStream v1.0.0",
                "body": "Initial release",
                "html_url": "https://github.com/BIGBKOG/LootStream/releases/tag/v1.0.0",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-11-29T10:00:00Z",
                "assets": [
                  {
                    "name": "LootStream-v1.0.0.apk",
                    "browser_download_url": "https://github.com/BIGBKOG/LootStream/releases/download/v1.0.0/LootStream-v1.0.0.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val result = GitHubUpdateChecker.findLatestAndroidRelease(releasesJson, "1.0.0").getOrThrow()
        assertNull(result)
    }

    @Test
    fun findLatestAndroidRelease_picksNewestSemverIgnoringDraftsAndPrereleases() {
        val releasesJson = """
            [
              {
                "tag_name": "v2.0.0-rc1",
                "name": "LootStream v2.0.0 RC1",
                "html_url": "https://github.com/BIGBKOG/LootStream/releases/tag/v2.0.0-rc1",
                "draft": false,
                "prerelease": true,
                "assets": []
              },
              {
                "tag_name": "host-latest",
                "name": "Desktop Host Rolling Build",
                "html_url": "https://github.com/BIGBKOG/LootStream/releases/tag/host-latest",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {
                    "name": "LootStreamHost-Linux.run",
                    "browser_download_url": "https://github.com/BIGBKOG/LootStream/releases/download/host-latest/LootStreamHost-Linux.run"
                  }
                ]
              },
              {
                "tag_name": "v1.1.0",
                "name": "LootStream v1.1.0",
                "body": "Added auto-updater and cast search",
                "html_url": "https://github.com/BIGBKOG/LootStream/releases/tag/v1.1.0",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-11-30T12:00:00Z",
                "assets": [
                  {
                    "name": "LootStream-1.1.0-release.apk",
                    "browser_download_url": "https://github.com/BIGBKOG/LootStream/releases/download/v1.1.0/LootStream-1.1.0-release.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val latest = GitHubUpdateChecker.findLatestAndroidRelease(releasesJson, "1.0.0").getOrThrow()
        assertNotNull(latest)
        assertEquals("v1.1.0", latest!!.releaseTag)
        assertEquals("1.1.0", latest.latestVersion)
        assertTrue(latest.hasApkAsset)
        assertEquals(
            "https://github.com/BIGBKOG/LootStream/releases/download/v1.1.0/LootStream-1.1.0-release.apk",
            latest.apkDownloadUrl
        )
        assertEquals("https://github.com/BIGBKOG/LootStream/releases/tag/v1.1.0", latest.releaseUrl)
    }

    @Test
    fun appPreferences_updateFieldsPersistAndDefaultAutoCheckTrue() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val prefs = AppPreferences(context)
        assertTrue(prefs.autoCheckUpdates)
        prefs.autoCheckUpdates = false
        prefs.lastUpdateCheckMs = 123456789L
        prefs.dismissedUpdateVersion = "v1.1.0"
        assertFalse(prefs.autoCheckUpdates)
        assertEquals(123456789L, prefs.lastUpdateCheckMs)
        assertEquals("v1.1.0", prefs.dismissedUpdateVersion)
    }

    @Test
    fun trustedUrlAndApkZipValidation_enforceGitHubDomainAndZipSignature() {
        assertTrue(GitHubUpdateChecker.isTrustedGitHubDownloadUrl("https://github.com/BIGBKOG/LootStream/releases/download/v1.1.0/app.apk"))
        assertTrue(GitHubUpdateChecker.isTrustedGitHubDownloadUrl("https://objects.githubusercontent.com/github-production-release-asset/12345"))
        assertFalse(GitHubUpdateChecker.isTrustedGitHubDownloadUrl("https://evil.example.com/fake.apk"))
        assertFalse(GitHubUpdateChecker.isTrustedGitHubDownloadUrl("http://github.com/BIGBKOG/LootStream/app.apk"))

        val context = ApplicationProvider.getApplicationContext<Application>()
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val htmlFile = File(updatesDir, "bad.apk").apply {
            writeText("<html><body>404 Not Found</body></html>")
        }
        assertFalse(GitHubUpdateChecker.isValidApkZipHeader(htmlFile))

        val validZip = File(updatesDir, "valid.apk").apply {
            val bytes = ByteArray(2048)
            bytes[0] = 0x50
            bytes[1] = 0x4B
            bytes[2] = 0x03
            bytes[3] = 0x04
            writeBytes(bytes)
        }
        assertTrue(GitHubUpdateChecker.isValidApkZipHeader(validZip))

        val settingsIntent = GitHubUpdateChecker.createUnknownSourcesSettingsIntent(context)
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, settingsIntent.action)
        assertEquals("package:${context.packageName}", settingsIntent.dataString)

        val installIntent = GitHubUpdateChecker.createInstallApkIntent(context, validZip)
        assertEquals(Intent.ACTION_VIEW, installIntent.action)
        assertEquals("application/vnd.android.package-archive", installIntent.type)
        assertTrue(installIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }
}

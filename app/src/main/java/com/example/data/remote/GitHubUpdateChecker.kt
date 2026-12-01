package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class GitHubAppUpdateInfo(
    val latestVersion: String,
    val releaseTag: String,
    val releaseName: String,
    val releaseNotes: String,
    val releaseUrl: String,
    val apkDownloadUrl: String?,
    val hasApkAsset: Boolean,
    val publishedAt: String
)

object GitHubUpdateChecker {
    const val RELEASES_PAGE_URL = "https://github.com/BIGBKOG/LootStream/releases"
    const val RELEASES_API_URL = "https://api.github.com/repos/BIGBKOG/LootStream/releases?per_page=8"
    private const val GITHUB_WEB_PREFIX = "https://github.com/"
    private const val GITHUB_OBJECTS_PREFIX = "https://objects.githubusercontent.com/"
    private const val HOST_ROLLING_TAG = "host-latest"

    fun isTrustedGitHubDownloadUrl(url: String?): Boolean {
        val u = url?.trim() ?: return false
        return u.startsWith(GITHUB_WEB_PREFIX, ignoreCase = true) ||
            u.startsWith(GITHUB_OBJECTS_PREFIX, ignoreCase = true)
    }

    suspend fun checkLatestRelease(
        context: Context,
        currentVersionName: String
    ): Result<GitHubAppUpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val client = ApiClient.getNoCacheOkHttpClient(context)
            val request = Request.Builder()
                .url(RELEASES_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("GitHub returned HTTP ${response.code}")
                }
                val rawBody = response.body?.string().orEmpty()
                if (rawBody.isBlank()) {
                    error("Empty response from GitHub Releases")
                }
                findLatestAndroidRelease(rawBody, currentVersionName).getOrThrow()
            }
        }
    }

    suspend fun downloadApkUpdate(
        context: Context,
        release: GitHubAppUpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val apkUrl = release.apkDownloadUrl
            if (!isTrustedGitHubDownloadUrl(apkUrl)) {
                error("No trusted GitHub APK download URL found for ${release.releaseTag}")
            }

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { existing ->
                runCatching { existing.delete() }
            }

            val safeTag = release.releaseTag.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val tempFile = File(updatesDir, "LootStream_${safeTag}.apk.part")
            val finalFile = File(updatesDir, "LootStream_${safeTag}.apk")

            val client = ApiClient.getNoCacheOkHttpClient(context)
            val request = Request.Builder()
                .url(apkUrl!!)
                .header("Accept", "application/vnd.android.package-archive, application/octet-stream")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("APK download failed (HTTP ${response.code})")
                }
                val body = response.body ?: error("Empty APK response from GitHub")
                val totalBytes = body.contentLength()
                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, totalBytes)
                        }
                        output.flush()
                    }
                }
            }

            if (!isValidApkZipHeader(tempFile)) {
                runCatching { tempFile.delete() }
                error("Downloaded file is not a valid Android APK package")
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                error("Unable to finalize downloaded APK file")
            }
            finalFile
        }
    }

    fun isValidApkZipHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 1024L) return false
        return runCatching {
            file.inputStream().use { stream ->
                val header = ByteArray(4)
                val read = stream.read(header)
                read == 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
            }
        }.getOrDefault(false)
    }

    fun canInstallPackages(context: Context): Boolean {
        return runCatching {
            context.packageManager.canRequestPackageInstalls()
        }.getOrDefault(false)
    }

    fun createUnknownSourcesSettingsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createInstallApkIntent(context: Context, apkFile: File): Intent {
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun launchApkInstall(context: Context, apkFile: File): Result<Boolean> = runCatching {
        if (!apkFile.exists()) {
            error("Downloaded APK file no longer exists")
        }
        if (!canInstallPackages(context)) {
            return@runCatching false
        }
        context.startActivity(createInstallApkIntent(context, apkFile))
        true
    }

    fun parseSemver(raw: String): List<Int>? {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
        if (cleaned.isEmpty()) return null
        val parts = cleaned.split('.')
        if (parts.isEmpty() || parts.size > 4) return null
        val nums = mutableListOf<Int>()
        for (part in parts) {
            if (part.isEmpty() || !part.all { it.isDigit() }) return null
            val parsed = part.toIntOrNull() ?: return null
            nums.add(parsed)
        }
        while (nums.size < 3) nums.add(0)
        return nums.take(3)
    }

    fun compareSemver(a: String, b: String): Int {
        val pa = parseSemver(a) ?: return 0
        val pb = parseSemver(b) ?: return 0
        for (i in 0 until 3) {
            if (pa[i] != pb[i]) return pa[i].compareTo(pb[i])
        }
        return 0
    }

    fun findLatestAndroidRelease(
        releasesJson: String,
        currentVersionName: String
    ): Result<GitHubAppUpdateInfo?> = runCatching {
        val trimmed = releasesJson.trim()
        val array = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> JSONArray().apply { put(JSONObject(trimmed)) }
            else -> error("Invalid GitHub Releases payload")
        }

        val candidates = mutableListOf<GitHubAppUpdateInfo>()
        for (i in 0 until array.length()) {
            val rel = array.optJSONObject(i) ?: continue
            if (rel.optBoolean("draft", false) || rel.optBoolean("prerelease", false)) {
                continue
            }
            val tagName = rel.optString("tag_name", "").trim()
            if (tagName.isEmpty()) continue

            val releaseUrl = rel.optString("html_url", "")
                .trim()
                .takeIf { it.startsWith(GITHUB_WEB_PREFIX, ignoreCase = true) }
                ?: RELEASES_PAGE_URL

            val assets = rel.optJSONArray("assets")
            var apkUrl: String? = null
            if (assets != null) {
                for (j in 0 until assets.length()) {
                    val asset = assets.optJSONObject(j) ?: continue
                    val assetName = asset.optString("name", "").trim()
                    if (assetName.endsWith(".apk", ignoreCase = true)) {
                        val candidateUrl = asset.optString("browser_download_url", "").trim()
                        if (isTrustedGitHubDownloadUrl(candidateUrl)) {
                            apkUrl = candidateUrl
                            break
                        }
                    }
                }
            }

            val hasApkAsset = apkUrl != null
            val tagSemver = parseSemver(tagName)
            val isNewerSemver = tagSemver != null && compareSemver(tagName, currentVersionName) > 0

            // Ignore desktop-only rolling host-latest releases or releases not newer than current version
            if (tagName.equals(HOST_ROLLING_TAG, ignoreCase = true) && !hasApkAsset) {
                continue
            }
            if (tagSemver != null && !isNewerSemver) {
                continue
            }
            if (!isNewerSemver && !hasApkAsset) {
                continue
            }

            val cleanVersion = if (tagSemver != null) {
                tagName.removePrefix("v").removePrefix("V")
            } else {
                tagName
            }
            val releaseName = rel.optString("name", "").trim().ifEmpty { "LootStream $tagName" }
            val releaseNotes = rel.optString("body", "").trim()
            val publishedAt = rel.optString("published_at", "").trim()

            candidates.add(
                GitHubAppUpdateInfo(
                    latestVersion = cleanVersion,
                    releaseTag = tagName,
                    releaseName = releaseName,
                    releaseNotes = releaseNotes,
                    releaseUrl = releaseUrl,
                    apkDownloadUrl = apkUrl,
                    hasApkAsset = hasApkAsset,
                    publishedAt = publishedAt
                )
            )
        }

        if (candidates.isEmpty()) {
            null
        } else {
            candidates.maxWithOrNull { a, b ->
                val aSem = parseSemver(a.releaseTag)
                val bSem = parseSemver(b.releaseTag)
                when {
                    aSem != null && bSem != null -> {
                        val cmp = compareSemver(a.releaseTag, b.releaseTag)
                        if (cmp != 0) cmp else a.hasApkAsset.compareTo(b.hasApkAsset)
                    }
                    aSem != null -> 1
                    bSem != null -> -1
                    else -> a.publishedAt.compareTo(b.publishedAt)
                }
            }
        }
    }
}

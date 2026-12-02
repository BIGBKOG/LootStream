package com.example.emulator

import android.content.Context
import android.net.Uri
import com.example.data.model.HostServerConfig
import com.example.data.model.MediaItem
import com.example.data.model.MediaSourceType
import com.example.data.remote.ApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class LoadedRomData(
    val title: String,
    val system: RomSystem,
    val fileName: String,
    val bytes: ByteArray
)

data class InspectedLocalRom(
    val system: RomSystem,
    val entryName: String,
    val cleanTitle: String,
    val fileSizeBytes: Long
)

object RomStreamLoader {
    private val ROM_EXTENSIONS = setOf("nes", "sfc", "smc")

    fun cleanRomTitle(rawName: String): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('\\')
            .substringBeforeLast('.')
        return base
            .replace(Regex("\\s*[\\[(][^\\])]{1,40}[\\])]"), " ")
            .replace(Regex("[._]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { base.ifBlank { "Retro Cartridge" } }
    }

    fun systemFromExtension(fileName: String): RomSystem? {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "nes" -> RomSystem.NES
            "sfc", "smc" -> RomSystem.SNES
            else -> null
        }
    }

    private fun looksLikeZip(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 'P'.code.toByte() &&
            bytes[1] == 'K'.code.toByte() &&
            bytes[2] == 3.toByte() &&
            bytes[3] == 4.toByte()
    }

    private fun detectSystemByBytesOrName(nameHint: String, bytes: ByteArray, fallback: RomSystem): RomSystem {
        systemFromExtension(nameHint)?.let { return it }
        if (bytes.size >= 4 &&
            bytes[0] == 'N'.code.toByte() &&
            bytes[1] == 'E'.code.toByte() &&
            bytes[2] == 'S'.code.toByte() &&
            bytes[3] == 0x1A.toByte()
        ) {
            return RomSystem.NES
        }
        return fallback
    }

    private fun extractRomFromZipBytes(zipBytes: ByteArray): Pair<String, ByteArray>? {
        ByteArrayInputStream(zipBytes).use { bais ->
            ZipInputStream(bais).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name.substringAfterLast('/').substringAfterLast('\\')
                        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
                        if (ext in ROM_EXTENSIONS) {
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(16384)
                            while (true) {
                                val read = zis.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                            }
                            return name to out.toByteArray()
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        return null
    }

    suspend fun inspectLocalRomFromUri(
        context: Context,
        uri: Uri,
        displayName: String,
        sizeBytes: Long
    ): InspectedLocalRom? = withContext(Dispatchers.IO) {
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
        val directSys = systemFromExtension(displayName)
        if (directSys != null) {
            return@withContext InspectedLocalRom(
                system = directSys,
                entryName = displayName,
                cleanTitle = cleanRomTitle(displayName),
                fileSizeBytes = sizeBytes
            )
        }
        if (ext == "zip" || displayName.isBlank()) {
            val inspected = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    ZipInputStream(stream).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val entryName = entry.name.substringAfterLast('/').substringAfterLast('\\')
                                val sys = systemFromExtension(entryName)
                                if (sys != null) {
                                    return@runCatching InspectedLocalRom(
                                        system = sys,
                                        entryName = entryName,
                                        cleanTitle = cleanRomTitle(entryName.ifBlank { displayName }),
                                        fileSizeBytes = if (entry.size > 0L) entry.size else sizeBytes
                                    )
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
                null
            }.getOrNull()
            if (inspected != null) return@withContext inspected
        }
        null
    }

    suspend fun loadRomForPlay(
        context: Context,
        item: MediaItem,
        server: HostServerConfig?
    ): Result<LoadedRomData> = withContext(Dispatchers.IO) {
        runCatching {
            val fallbackSys = RomSystem.fromString(item.detectedRomSystem)

            when (item.sourceType) {
                MediaSourceType.PC_HOST, MediaSourceType.STREAM_URL -> {
                    val separator = if ('?' in item.streamUrl) "&" else "?"
                    val targetUrl = if (item.sourceType == MediaSourceType.PC_HOST) {
                        "${item.streamUrl}${separator}extract=rom"
                    } else {
                        item.streamUrl
                    }
                    val client = ApiClient.getNoCacheOkHttpClient(context).newBuilder()
                        .readTimeout(45, TimeUnit.SECONDS)
                        .build()
                    val builder = Request.Builder().url(targetUrl).get()
                    if (item.sourceType == MediaSourceType.PC_HOST && !server?.accessToken.isNullOrBlank()) {
                        builder.header("Authorization", "Bearer ${server!!.accessToken}")
                    }
                    client.newCall(builder.build()).execute().use { res ->
                        if (!res.isSuccessful) {
                            error("Failed to download ROM from host (HTTP ${res.code})")
                        }
                        var rawBytes = res.body?.bytes() ?: error("Host returned empty ROM payload")
                        var romNameHeader = res.header("X-LootStream-Rom-Name")
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                            ?: "${item.title}.${fallbackSys.romExt}"
                        val sysHeader = res.header("X-LootStream-Rom-System")?.trim()

                        if (looksLikeZip(rawBytes)) {
                            val extracted = extractRomFromZipBytes(rawBytes)
                                ?: error("Archive does not contain a .nes, .sfc, or .smc ROM")
                            romNameHeader = extracted.first
                            rawBytes = extracted.second
                        }

                        val resolvedSystem = when {
                            !sysHeader.isNullOrBlank() -> RomSystem.fromString(sysHeader)
                            else -> detectSystemByBytesOrName(romNameHeader, rawBytes, fallbackSys)
                        }

                        LoadedRomData(
                            title = item.title,
                            system = resolvedSystem,
                            fileName = romNameHeader,
                            bytes = rawBytes
                        )
                    }
                }

                MediaSourceType.LOCAL -> {
                    val parsedUri = Uri.parse(item.streamUrl)
                    var rawBytes = if (parsedUri.scheme.equals("file", ignoreCase = true) && parsedUri.path != null) {
                        File(parsedUri.path!!).readBytes()
                    } else {
                        context.contentResolver.openInputStream(parsedUri)?.use { it.readBytes() }
                            ?: error("Could not open local ROM file from storage")
                    }
                    var romName = parsedUri.lastPathSegment?.substringAfterLast('/')
                        ?: "${item.title}.${fallbackSys.romExt}"
                    if (looksLikeZip(rawBytes)) {
                        val extracted = extractRomFromZipBytes(rawBytes)
                            ?: error("ZIP archive does not contain a .nes, .sfc, or .smc ROM")
                        romName = extracted.first
                        rawBytes = extracted.second
                    }
                    val resolvedSystem = detectSystemByBytesOrName(romName, rawBytes, fallbackSys)
                    LoadedRomData(
                        title = item.title,
                        system = resolvedSystem,
                        fileName = romName,
                        bytes = rawBytes
                    )
                }

                MediaSourceType.ALL -> error("Unsupported media source for ROM playback")
            }
        }
    }
}

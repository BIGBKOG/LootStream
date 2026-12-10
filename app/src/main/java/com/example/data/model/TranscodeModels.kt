package com.example.data.model

enum class TranscodeMode(
    val apiValue: String,
    val label: String,
    val shortLabel: String
) {
    DIRECT("direct", "Direct Play", "Direct"),
    AUTO_HW("auto", "Auto GPU (Intel / AMD)", "Auto GPU"),
    INTEL("intel", "Intel (QSV / VA-API)", "Intel"),
    AMD("amd", "AMD (AMF / VA-API)", "AMD"),
    SOFTWARE("software", "Software (CPU)", "CPU");

    companion object {
        fun fromApiValue(value: String?): TranscodeMode =
            entries.firstOrNull { it.apiValue.equals(value?.trim(), ignoreCase = true) } ?: DIRECT
    }
}

enum class TranscodeQuality(
    val maxHeight: Int,
    val bitrate: String,
    val label: String,
    val shortLabel: String
) {
    ORIGINAL(0, "8M", "Original", "Orig"),
    P1080_8M(1080, "8M", "1080p HD (8 Mbps)", "1080p"),
    P720_4M(720, "4M", "720p (4 Mbps)", "720p"),
    P480_1_5M(480, "1500k", "480p Saver (1.5 Mbps)", "480p");

    companion object {
        fun fromHeight(height: Int): TranscodeQuality = when {
            height in 1..480 -> P480_1_5M
            height in 481..720 -> P720_4M
            height >= 721 -> P1080_8M
            else -> ORIGINAL
        }
    }
}

enum class TranscodeCodec(
    val apiValue: String,
    val label: String
) {
    H264("h264", "H.264"),
    HEVC("hevc", "HEVC (H.265)");

    companion object {
        fun fromApiValue(value: String?): TranscodeCodec =
            entries.firstOrNull { it.apiValue.equals(value?.trim(), ignoreCase = true) } ?: H264
    }
}

data class HostGpuDevice(
    val vendor: String,
    val device: String = "",
    val name: String
)

data class HostTranscodeCapabilities(
    val serverId: String,
    val ffmpegAvailable: Boolean = false,
    val intelAvailable: Boolean = false,
    val amdAvailable: Boolean = false,
    val intelEncoders: List<String> = emptyList(),
    val amdEncoders: List<String> = emptyList(),
    val softwareEncoders: List<String> = emptyList(),
    val gpuDevices: List<HostGpuDevice> = emptyList(),
    val activeBackendLabel: String = "",
    val preferredVendor: String = "auto",
    val preferredCodec: String = "h264",
    val defaultMaxHeight: Int = 1080,
    val defaultBitrate: String = "8M",
    val hwDecode: Boolean = true
) {
    val hasAnyHardwareGpu: Boolean get() = intelAvailable || amdAvailable

    val summaryBadge: String
        get() = when {
            !ffmpegAvailable -> "No FFmpeg"
            intelAvailable && amdAvailable -> "Intel + AMD GPU"
            intelAvailable -> {
                val enc = intelEncoders.firstOrNull().orEmpty()
                if (enc.contains("qsv", ignoreCase = true)) "Intel QSV"
                else if (enc.contains("vaapi", ignoreCase = true)) "Intel VA-API"
                else "Intel GPU"
            }
            amdAvailable -> {
                val enc = amdEncoders.firstOrNull().orEmpty()
                if (enc.contains("amf", ignoreCase = true)) "AMD AMF"
                else if (enc.contains("vaapi", ignoreCase = true)) "AMD VA-API"
                else "AMD GPU"
            }
            softwareEncoders.isNotEmpty() -> "CPU (${softwareEncoders.first()})"
            else -> "CPU Transcode"
        }
}

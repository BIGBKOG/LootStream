package com.example.data.model

import java.util.Locale

enum class ConnectionRouteType {
    LOCAL_LAN,
    TAILSCALE,
    REMOTE,
    UNKNOWN
}

enum class ConnectionQualityTier {
    EXCELLENT,
    GOOD,
    FAIR,
    SLOW,
    OFFLINE,
    CHECKING
}

data class HostConnectionHealth(
    val serverId: String,
    val serverName: String,
    val activeUrl: String = "",
    val routeType: ConnectionRouteType = ConnectionRouteType.UNKNOWN,
    val tier: ConnectionQualityTier = ConnectionQualityTier.CHECKING,
    val pingMs: Int? = null,
    val jitterMs: Int? = null,
    val speedMbps: Double? = null,
    val measuredAtMs: Long = System.currentTimeMillis(),
    val isTesting: Boolean = false,
    val errorMessage: String? = null
) {
    val isOnline: Boolean
        get() = tier != ConnectionQualityTier.OFFLINE && tier != ConnectionQualityTier.CHECKING

    val signalBars: Int
        get() = when (tier) {
            ConnectionQualityTier.EXCELLENT -> 4
            ConnectionQualityTier.GOOD -> 3
            ConnectionQualityTier.FAIR -> 2
            ConnectionQualityTier.SLOW -> 1
            ConnectionQualityTier.OFFLINE -> 0
            ConnectionQualityTier.CHECKING -> 2
        }

    val routeShortLabel: String
        get() = when (routeType) {
            ConnectionRouteType.LOCAL_LAN -> "Wi-Fi"
            ConnectionRouteType.TAILSCALE -> "Tailscale"
            ConnectionRouteType.REMOTE -> "Remote"
            ConnectionRouteType.UNKNOWN -> "Host"
        }

    val routeFullLabel: String
        get() = when (routeType) {
            ConnectionRouteType.LOCAL_LAN -> "Local Wi-Fi (LAN)"
            ConnectionRouteType.TAILSCALE -> "Tailscale VPN"
            ConnectionRouteType.REMOTE -> "Remote Direct"
            ConnectionRouteType.UNKNOWN -> "Host Connection"
        }

    val tierLabel: String
        get() = when (tier) {
            ConnectionQualityTier.EXCELLENT -> "Excellent"
            ConnectionQualityTier.GOOD -> "Good"
            ConnectionQualityTier.FAIR -> "Fair"
            ConnectionQualityTier.SLOW -> "Slow"
            ConnectionQualityTier.OFFLINE -> "Offline"
            ConnectionQualityTier.CHECKING -> "Testing"
        }

    val formattedSpeed: String?
        get() = speedMbps?.let { mbps ->
            when {
                mbps >= 100.0 -> "${mbps.toInt()} Mbps"
                mbps >= 10.0 -> String.format(Locale.US, "%.1f Mbps", mbps)
                else -> String.format(Locale.US, "%.2f Mbps", mbps)
            }
        }

    val compactBadgeText: String
        get() = when (tier) {
            ConnectionQualityTier.CHECKING -> "Testing..."
            ConnectionQualityTier.OFFLINE -> "Offline"
            else -> {
                val pingPart = pingMs?.let { "${it}ms" }
                val speedPart = formattedSpeed
                listOfNotNull(routeShortLabel, pingPart, speedPart).joinToString(" • ")
            }
        }

    val playerBadgeText: String
        get() = when (tier) {
            ConnectionQualityTier.CHECKING -> "Checking..."
            ConnectionQualityTier.OFFLINE -> "Host Offline"
            else -> {
                val route = if (routeType == ConnectionRouteType.TAILSCALE) "TS" else routeShortLabel
                val pingPart = pingMs?.let { "${it}ms" }
                val speedPart = speedMbps?.let {
                    if (it >= 10.0) "${it.toInt()}M" else String.format(Locale.US, "%.1fM", it)
                }
                listOfNotNull(route, pingPart, speedPart).joinToString(" ")
            }
        }

    val streamingAdvice: String
        get() = when (tier) {
            ConnectionQualityTier.EXCELLENT ->
                "Fast link — ready for 4K & high-bitrate Direct Play without buffering."
            ConnectionQualityTier.GOOD ->
                "Solid link — smooth 1080p HD Direct Play or hardware transcoding."
            ConnectionQualityTier.FAIR ->
                if (routeType == ConnectionRouteType.TAILSCALE) {
                    "Moderate Tailscale throughput — 720p or 4 Mbps transcode recommended if buffering occurs."
                } else {
                    "Moderate Wi-Fi throughput — 720p or 4 Mbps transcode recommended for large files."
                }
            ConnectionQualityTier.SLOW ->
                if (routeType == ConnectionRouteType.TAILSCALE) {
                    "Slow Tailscale connection (relay/DERP or cellular) — use 480p Saver or switch to local Wi-Fi."
                } else {
                    "Slow Wi-Fi signal to host — try 480p Saver quality or move closer to your router."
                }
            ConnectionQualityTier.OFFLINE ->
                errorMessage ?: "Cannot reach host — check that the host PC is awake and Wi-Fi / Tailscale is connected."
            ConnectionQualityTier.CHECKING ->
                "Measuring ping, jitter, and transfer speed to your host server..."
        }

    companion object {
        fun evaluateTier(
            pingMs: Int?,
            speedMbps: Double?,
            isOnline: Boolean
        ): ConnectionQualityTier {
            if (!isOnline) return ConnectionQualityTier.OFFLINE
            if (speedMbps != null) {
                val rtt = pingMs ?: 0
                return when {
                    speedMbps >= 25.0 && rtt <= 65 -> ConnectionQualityTier.EXCELLENT
                    speedMbps >= 10.0 && rtt <= 135 -> ConnectionQualityTier.GOOD
                    speedMbps >= 3.5 && rtt <= 260 -> ConnectionQualityTier.FAIR
                    else -> ConnectionQualityTier.SLOW
                }
            }
            val rtt = pingMs ?: return ConnectionQualityTier.GOOD
            return when {
                rtt <= 30 -> ConnectionQualityTier.EXCELLENT
                rtt <= 90 -> ConnectionQualityTier.GOOD
                rtt <= 185 -> ConnectionQualityTier.FAIR
                else -> ConnectionQualityTier.SLOW
            }
        }
    }
}

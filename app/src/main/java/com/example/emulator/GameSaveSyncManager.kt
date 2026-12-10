package com.example.emulator

import android.content.Context
import android.util.Base64
import com.example.data.model.HostServerConfig
import com.example.data.model.MediaItem
import com.example.data.remote.GameSavesBundlePayload
import com.example.data.remote.LootStreamHostClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class SaveSyncWinner {
    NONE,
    LOCAL_NEWER,
    HOST_NEWER,
    IN_SYNC
}

internal data class ReconciledGameSaves(
    val autoStateBase64: String = "",
    val sramBase64: String = "",
    val downloadedCount: Int = 0,
    val uploadedCount: Int = 0,
    val sourceLabel: String = ""
)

internal object GameSaveSyncManager {

    fun decideWinner(
        hasLocal: Boolean,
        localUpdatedAt: Long,
        hasHost: Boolean,
        hostUpdatedAt: Long
    ): SaveSyncWinner {
        return when {
            !hasLocal && !hasHost -> SaveSyncWinner.NONE
            hasHost && !hasLocal -> SaveSyncWinner.HOST_NEWER
            hasLocal && !hasHost -> SaveSyncWinner.LOCAL_NEWER
            hostUpdatedAt > localUpdatedAt -> SaveSyncWinner.HOST_NEWER
            localUpdatedAt > hostUpdatedAt -> SaveSyncWinner.LOCAL_NEWER
            else -> SaveSyncWinner.IN_SYNC
        }
    }

    suspend fun reconcileGameSaves(
        context: Context,
        server: HostServerConfig?,
        localItemId: String,
        remoteItemId: String,
        system: RomSystem,
        title: String,
        coreId: String = ""
    ): ReconciledGameSaves = withContext(Dispatchers.IO) {
        val meta = EmulatorSaveStore.registerGameContext(
            context = context,
            itemId = localItemId,
            system = system,
            title = title,
            remoteItemId = remoteItemId,
            serverId = server?.id.orEmpty(),
            coreId = coreId
        )

        val localAuto = EmulatorSaveStore.loadAutoSaveStateBytes(context, localItemId, system)
        val localSram = EmulatorSaveStore.loadSramBytes(context, localItemId, system)
        val localAutoTs = if (localAuto != null && localAuto.isNotEmpty()) meta.autoStateUpdatedAt else 0L
        val localSramTs = if (localSram != null && localSram.isNotEmpty()) meta.sramUpdatedAt else 0L

        if (server == null) {
            return@withContext ReconciledGameSaves(
                autoStateBase64 = localAuto?.takeIf { it.isNotEmpty() }?.let { Base64.encodeToString(it, Base64.NO_WRAP) }.orEmpty(),
                sramBase64 = localSram?.takeIf { it.isNotEmpty() }?.let { Base64.encodeToString(it, Base64.NO_WRAP) }.orEmpty(),
                sourceLabel = if (localAuto != null) "device cache" else ""
            )
        }

        val effectiveRemoteId = remoteItemId.ifBlank { meta.remoteItemId }.ifBlank { localItemId }
        val hostBundle = LootStreamHostClient.fetchGameSavesBundle(
            context = context,
            server = server,
            remoteItemId = effectiveRemoteId,
            syncKey = meta.syncKey
        )

        if (hostBundle == null) {
            val uploadSlots = mutableMapOf<Int, Pair<ByteArray, Long>>()
            for (slot in 0..3) {
                val sb = EmulatorSaveStore.loadStateBytes(context, localItemId, system, slot)
                val ts = meta.slotUpdatedAt[slot] ?: 0L
                if (sb != null && sb.isNotEmpty() && ts > 0L) {
                    uploadSlots[slot] = sb to ts
                }
            }
            var uploadedCount = 0
            if ((localAuto != null && localAuto.isNotEmpty()) || (localSram != null && localSram.isNotEmpty()) || uploadSlots.isNotEmpty()) {
                val ok = LootStreamHostClient.uploadGameSavesBundle(
                    context = context,
                    server = server,
                    remoteItemId = effectiveRemoteId,
                    syncKey = meta.syncKey,
                    title = title,
                    system = system.id,
                    coreId = coreId.ifBlank { meta.coreId },
                    stateBytes = localAuto,
                    stateUpdatedAt = localAutoTs,
                    sramBytes = localSram,
                    sramUpdatedAt = localSramTs,
                    slots = uploadSlots
                )
                if (ok) {
                    EmulatorSaveStore.markSyncedToHost(context, localItemId, system)
                    uploadedCount = (if (localAuto != null) 1 else 0) + (if (localSram != null) 1 else 0) + uploadSlots.size
                }
            }
            return@withContext ReconciledGameSaves(
                autoStateBase64 = localAuto?.takeIf { it.isNotEmpty() }?.let { Base64.encodeToString(it, Base64.NO_WRAP) }.orEmpty(),
                sramBase64 = localSram?.takeIf { it.isNotEmpty() }?.let { Base64.encodeToString(it, Base64.NO_WRAP) }.orEmpty(),
                uploadedCount = uploadedCount,
                sourceLabel = if (localAuto != null) "local save synced to host" else ""
            )
        }

        return@withContext mergeBundles(
            context = context,
            server = server,
            meta = meta,
            effectiveRemoteId = effectiveRemoteId,
            title = title,
            coreId = coreId,
            localAuto = localAuto,
            localAutoTs = localAutoTs,
            localSram = localSram,
            localSramTs = localSramTs,
            hostBundle = hostBundle
        )
    }

    private suspend fun mergeBundles(
        context: Context,
        server: HostServerConfig,
        meta: GameSaveSyncMeta,
        effectiveRemoteId: String,
        title: String,
        coreId: String,
        localAuto: ByteArray?,
        localAutoTs: Long,
        localSram: ByteArray?,
        localSramTs: Long,
        hostBundle: GameSavesBundlePayload
    ): ReconciledGameSaves {
        var downloaded = 0
        var finalAutoB64 = ""
        var finalSramB64 = ""
        var sourceLabel = ""

        var uploadAutoBytes: ByteArray? = null
        var uploadAutoTs = 0L
        var uploadSramBytes: ByteArray? = null
        var uploadSramTs = 0L
        val uploadSlots = mutableMapOf<Int, Pair<ByteArray, Long>>()

        val autoDecision = decideWinner(
            hasLocal = localAuto != null && localAuto.isNotEmpty(),
            localUpdatedAt = localAutoTs,
            hasHost = hostBundle.stateBase64.isNotBlank(),
            hostUpdatedAt = hostBundle.stateUpdatedAt
        )
        when (autoDecision) {
            SaveSyncWinner.HOST_NEWER -> {
                val bytes = runCatching { Base64.decode(hostBundle.stateBase64, Base64.DEFAULT) }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    EmulatorSaveStore.saveAutoSaveStateBytes(
                        context = context,
                        itemId = meta.itemId,
                        system = meta.system,
                        bytes = bytes,
                        updatedAt = hostBundle.stateUpdatedAt.coerceAtLeast(1L)
                    )
                    finalAutoB64 = hostBundle.stateBase64
                    sourceLabel = "host cloud sync"
                    downloaded++
                }
            }
            SaveSyncWinner.LOCAL_NEWER -> {
                finalAutoB64 = Base64.encodeToString(localAuto, Base64.NO_WRAP)
                uploadAutoBytes = localAuto
                uploadAutoTs = localAutoTs
                sourceLabel = "local save"
            }
            SaveSyncWinner.IN_SYNC -> {
                finalAutoB64 = Base64.encodeToString(localAuto, Base64.NO_WRAP)
                sourceLabel = "synced save"
            }
            SaveSyncWinner.NONE -> Unit
        }

        val sramDecision = decideWinner(
            hasLocal = localSram != null && localSram.isNotEmpty(),
            localUpdatedAt = localSramTs,
            hasHost = hostBundle.sramBase64.isNotBlank(),
            hostUpdatedAt = hostBundle.sramUpdatedAt
        )
        when (sramDecision) {
            SaveSyncWinner.HOST_NEWER -> {
                val bytes = runCatching { Base64.decode(hostBundle.sramBase64, Base64.DEFAULT) }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    EmulatorSaveStore.saveSramBytes(
                        context = context,
                        itemId = meta.itemId,
                        system = meta.system,
                        bytes = bytes,
                        updatedAt = hostBundle.sramUpdatedAt.coerceAtLeast(1L)
                    )
                    finalSramB64 = hostBundle.sramBase64
                    downloaded++
                }
            }
            SaveSyncWinner.LOCAL_NEWER -> {
                finalSramB64 = Base64.encodeToString(localSram, Base64.NO_WRAP)
                uploadSramBytes = localSram
                uploadSramTs = localSramTs
            }
            SaveSyncWinner.IN_SYNC -> {
                finalSramB64 = Base64.encodeToString(localSram, Base64.NO_WRAP)
            }
            SaveSyncWinner.NONE -> Unit
        }

        for (slot in 0..3) {
            val localSlotBytes = EmulatorSaveStore.loadStateBytes(context, meta.itemId, meta.system, slot)
            val localSlotTs = if (localSlotBytes != null && localSlotBytes.isNotEmpty()) (meta.slotUpdatedAt[slot] ?: 1L) else 0L
            val hostSlot = hostBundle.slots[slot]
            val slotDecision = decideWinner(
                hasLocal = localSlotBytes != null && localSlotBytes.isNotEmpty(),
                localUpdatedAt = localSlotTs,
                hasHost = hostSlot != null && hostSlot.stateBase64.isNotBlank(),
                hostUpdatedAt = hostSlot?.updatedAt ?: 0L
            )
            when (slotDecision) {
                SaveSyncWinner.HOST_NEWER -> {
                    val bytes = runCatching { Base64.decode(hostSlot!!.stateBase64, Base64.DEFAULT) }.getOrNull()
                    if (bytes != null && bytes.isNotEmpty()) {
                        EmulatorSaveStore.saveStateBytes(
                            context = context,
                            itemId = meta.itemId,
                            system = meta.system,
                            bytes = bytes,
                            slot = slot,
                            updatedAt = hostSlot!!.updatedAt.coerceAtLeast(1L)
                        )
                        downloaded++
                    }
                }
                SaveSyncWinner.LOCAL_NEWER -> {
                    uploadSlots[slot] = localSlotBytes!! to localSlotTs
                }
                else -> Unit
            }
        }

        var uploaded = 0
        if (uploadAutoBytes != null || uploadSramBytes != null || uploadSlots.isNotEmpty()) {
            val ok = LootStreamHostClient.uploadGameSavesBundle(
                context = context,
                server = server,
                remoteItemId = effectiveRemoteId,
                syncKey = meta.syncKey,
                title = title,
                system = meta.system.id,
                coreId = coreId.ifBlank { meta.coreId },
                stateBytes = uploadAutoBytes,
                stateUpdatedAt = uploadAutoTs,
                sramBytes = uploadSramBytes,
                sramUpdatedAt = uploadSramTs,
                slots = uploadSlots
            )
            if (ok) {
                EmulatorSaveStore.markSyncedToHost(context, meta.itemId, meta.system)
                uploaded = (if (uploadAutoBytes != null) 1 else 0) +
                    (if (uploadSramBytes != null) 1 else 0) +
                    uploadSlots.size
            }
        } else if (downloaded > 0) {
            EmulatorSaveStore.markSyncedToHost(context, meta.itemId, meta.system)
        }

        return ReconciledGameSaves(
            autoStateBase64 = finalAutoB64,
            sramBase64 = finalSramB64,
            downloadedCount = downloaded,
            uploadedCount = uploaded,
            sourceLabel = sourceLabel
        )
    }

    suspend fun syncServerGamesAutomatically(
        context: Context,
        server: HostServerConfig,
        hostGameItems: List<MediaItem>
    ): Int = withContext(Dispatchers.IO) {
        if (hostGameItems.isEmpty()) return@withContext 0
        val tracked = EmulatorSaveStore.listTrackedGames(context)
        val trackedByRemote = tracked.filter { it.remoteItemId.isNotBlank() }.associateBy { it.remoteItemId }
        val trackedByKey = tracked.groupBy { it.syncKey }

        var syncedSavesCount = 0
        val processedLocalKeys = mutableSetOf<String>()

        for (game in hostGameItems) {
            val remoteId = game.remoteItemId ?: game.id
            val sys = RomSystem.fromString(game.detectedRomSystem)
            val syncKey = EmulatorSaveStore.computeGameSyncKey(game.title, sys)

            // Prefer exact matching local record if this game was imported locally under another id
            val matchingTracked = trackedByRemote[remoteId]
                ?: trackedByKey[syncKey]?.maxByOrNull { it.maxSaveTimestamp }
            val localId = matchingTracked?.itemId ?: game.id
            processedLocalKeys.add("${localId}_${sys.id}")

            val res = runCatching {
                reconcileGameSaves(
                    context = context,
                    server = server,
                    localItemId = localId,
                    remoteItemId = remoteId,
                    system = sys,
                    title = game.title
                )
            }.getOrNull()
            if (res != null) {
                syncedSavesCount += res.downloadedCount + res.uploadedCount
            }
        }
        syncedSavesCount
    }
}

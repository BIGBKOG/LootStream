package com.example.emulator

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GameSyncAndBridgeTest {

    @Test
    fun computeGameSyncKey_normalizesTitlesAndStripsRegionTags() {
        val nesA = EmulatorSaveStore.computeGameSyncKey("Super Mario Bros. (USA) [Rev A]", RomSystem.NES)
        val nesB = EmulatorSaveStore.computeGameSyncKey("Super Mario Bros. (Europe) [!]", RomSystem.NES)
        assertEquals("nes_super_mario_bros", nesA)
        assertEquals(nesA, nesB)

        val snes = EmulatorSaveStore.computeGameSyncKey("The Legend of Zelda: A Link to the Past (U)", RomSystem.SNES)
        assertEquals("snes_the_legend_of_zelda_a_link_to_the_past", snes)
    }

    @Test
    fun decideWinner_resolvesNewestWinsConflictsAccurately() {
        assertEquals(
            SaveSyncWinner.NONE,
            GameSaveSyncManager.decideWinner(hasLocal = false, localUpdatedAt = 0L, hasHost = false, hostUpdatedAt = 0L)
        )
        assertEquals(
            SaveSyncWinner.HOST_NEWER,
            GameSaveSyncManager.decideWinner(hasLocal = false, localUpdatedAt = 0L, hasHost = true, hostUpdatedAt = 1000L)
        )
        assertEquals(
            SaveSyncWinner.LOCAL_NEWER,
            GameSaveSyncManager.decideWinner(hasLocal = true, localUpdatedAt = 1000L, hasHost = false, hostUpdatedAt = 0L)
        )
        assertEquals(
            SaveSyncWinner.HOST_NEWER,
            GameSaveSyncManager.decideWinner(hasLocal = true, localUpdatedAt = 1000L, hasHost = true, hostUpdatedAt = 2500L)
        )
        assertEquals(
            SaveSyncWinner.LOCAL_NEWER,
            GameSaveSyncManager.decideWinner(hasLocal = true, localUpdatedAt = 3000L, hasHost = true, hostUpdatedAt = 2500L)
        )
        assertEquals(
            SaveSyncWinner.IN_SYNC,
            GameSaveSyncManager.decideWinner(hasLocal = true, localUpdatedAt = 2500L, hasHost = true, hostUpdatedAt = 2500L)
        )
    }

    @Test
    fun emulatorSaveStore_persistsSyncMetaSlotsAutosaveAndSram() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val itemId = "test_game_zelda_${System.currentTimeMillis()}"

        val meta = EmulatorSaveStore.registerGameContext(
            context = context,
            itemId = itemId,
            system = RomSystem.SNES,
            title = "Legend of Zelda (USA)",
            remoteItemId = "pc_host_zelda",
            serverId = "srv_1",
            coreId = "snes9x"
        )
        assertEquals("snes_legend_of_zelda", meta.syncKey)

        val autoBytes = byteArrayOf(1, 2, 3, 4, 5)
        val sramBytes = byteArrayOf(9, 8, 7, 6)
        val slot2Bytes = byteArrayOf(11, 22, 33)

        assertTrue(EmulatorSaveStore.saveAutoSaveStateBytes(context, itemId, RomSystem.SNES, autoBytes, updatedAt = 5000L))
        assertTrue(EmulatorSaveStore.saveSramBytes(context, itemId, RomSystem.SNES, sramBytes, updatedAt = 6000L))
        assertTrue(EmulatorSaveStore.saveStateBytes(context, itemId, RomSystem.SNES, slot2Bytes, slot = 2, updatedAt = 7000L))

        val loadedMeta = EmulatorSaveStore.loadSyncMeta(context, itemId, RomSystem.SNES)
        assertEquals(5000L, loadedMeta.autoStateUpdatedAt)
        assertEquals(6000L, loadedMeta.sramUpdatedAt)
        assertEquals(7000L, loadedMeta.slotUpdatedAt[2])
        assertEquals(7000L, loadedMeta.maxSaveTimestamp)
        assertEquals(setOf(2), EmulatorSaveStore.getOccupiedSlots(context, itemId, RomSystem.SNES))
    }

    @Test
    fun buildPhoneControllerHtml_rendersNesVsSnesAndEscapesTitle() {
        val nesHtml = RemoteGamepadBridgeServer.buildPhoneControllerHtml(
            title = "Contra <NES> & More",
            system = RomSystem.NES,
            sessionId = "abc123"
        )
        assertTrue(nesHtml.contains("Contra &lt;NES&gt; &amp; More"))
        assertTrue(nesHtml.contains("data-btn=\"8\""))
        assertTrue(nesHtml.contains("data-btn=\"0\""))
        assertFalse(nesHtml.contains("data-btn=\"10\""))
        assertFalse(nesHtml.contains("data-btn=\"9\""))

        val snesHtml = RemoteGamepadBridgeServer.buildPhoneControllerHtml(
            title = "Chrono Trigger",
            system = RomSystem.SNES,
            sessionId = "xyz789"
        )
        assertTrue(snesHtml.contains("Chrono Trigger"))
        assertTrue(snesHtml.contains("data-btn=\"10\""))
        assertTrue(snesHtml.contains("data-btn=\"11\""))
        assertTrue(snesHtml.contains("data-btn=\"9\""))
        assertTrue(snesHtml.contains("data-btn=\"1\""))
    }

    @Test
    fun qrCodeGenerator_encodesAndDecodesControllerUrl() {
        val url = "http://192.168.1.42:49210/controller?s=0123456789abcdef&sys=snes"
        val bitmap = QrCodeGenerator.generateQrBitmap(url, sizePx = 256)
        assertNotNull(bitmap)
        val bmp = bitmap!!
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val source = RGBLuminanceSource(bmp.width, bmp.height, pixels)
        val decoded = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)))
        assertEquals(url, decoded.text)
    }
}

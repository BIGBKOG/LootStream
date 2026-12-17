package com.example.emulator

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MultiplayerControllerTest {

    @Before
    fun setUp() {
        ControllerInputDispatcher.resetAssignmentsForTesting()
    }

    @After
    fun tearDown() {
        ControllerInputDispatcher.resetAssignmentsForTesting()
    }

    @Test
    fun controllerDispatcher_assignsFirstControllerToP1AndSecondToP2() {
        val firstSlot = ControllerInputDispatcher.resolvePlayerIndexForDevice(101)
        val secondSlot = ControllerInputDispatcher.resolvePlayerIndexForDevice(202)
        assertEquals(0, firstSlot)
        assertEquals(1, secondSlot)
        // Re-resolving returns stable assignments
        assertEquals(0, ControllerInputDispatcher.resolvePlayerIndexForDevice(101))
        assertEquals(1, ControllerInputDispatcher.resolvePlayerIndexForDevice(202))

        // Manual override reassigns slot cleanly
        ControllerInputDispatcher.assignControllerToPlayer(101, 1)
        ControllerInputDispatcher.assignControllerToPlayer(202, 0)
        assertEquals(1, ControllerInputDispatcher.resolvePlayerIndexForDevice(101))
        assertEquals(0, ControllerInputDispatcher.resolvePlayerIndexForDevice(202))
    }

    @Test
    fun splitKeyboardDefaults_haveNoOverlapBetweenPlayer1AndPlayer2() {
        val p1Keys = EmuButton.defaultKeyBinds().values.toSet()
        val p2Keys = ControllerInputDispatcher.defaultPlayer2KeyBinds().values.toSet()
        assertEquals(EmuButton.values().size, p2Keys.size)
        assertTrue(
            "Expected Player 1 and Player 2 keyboard bindings to be completely disjoint",
            p1Keys.intersect(p2Keys).isEmpty()
        )
    }

    @Test
    fun remoteGamepadBridge_routesP1AndP2InputsAndServesLiveFrameMirror() {
        val received = CopyOnWriteArrayList<Triple<Int, Int, Boolean>>()
        val bridge = RemoteGamepadBridgeServer(
            gameTitle = "Super Mario World",
            system = RomSystem.SNES,
            defaultPlayerIndex = 1,
            onButtonState = { playerIdx, retroId, pressed ->
                received.add(Triple(playerIdx, retroId, pressed))
            },
            onRemoteAction = {}
        )
        try {
            val defaultUrl = bridge.start()
            assertTrue("Default QR URL should assign Player 2", defaultUrl.contains("p=2"))
            assertTrue(bridge.controllerUrlForPlayer(0).contains("p=1"))
            assertTrue(bridge.controllerUrlForPlayer(1).contains("p=2"))

            val port = bridge.listenPort
            val sid = bridge.sessionId

            // Post Player 2 button press (A = 8)
            val postP2 = (URL("http://127.0.0.1:$port/input").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 3000
                readTimeout = 3000
                setRequestProperty("Content-Type", "application/json")
            }
            val bodyP2 = """{"s":"$sid","cid":"phone-p2","player":1,"btn":8,"down":true}"""
            postP2.outputStream.use { it.write(bodyP2.toByteArray(Charsets.UTF_8)) }
            assertEquals(200, postP2.responseCode)
            postP2.disconnect()

            // Post Player 1 button release (B = 0)
            val postP1 = (URL("http://127.0.0.1:$port/input").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 3000
                readTimeout = 3000
                setRequestProperty("Content-Type", "application/json")
            }
            val bodyP1 = """{"s":"$sid","cid":"phone-p1","player":0,"btn":0,"down":false}"""
            postP1.outputStream.use { it.write(bodyP1.toByteArray(Charsets.UTF_8)) }
            assertEquals(200, postP1.responseCode)
            postP1.disconnect()

            assertEquals(
                listOf(Triple(1, 8, true), Triple(0, 0, false)),
                received.toList()
            )
            assertEquals(2, bridge.connectedPlayers.value.size)

            // Verify live JPEG frame mirror endpoint
            val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x42, 0x24, 0xFF.toByte(), 0xD9.toByte())
            bridge.updateLatestFrameJpeg(fakeJpeg)

            val frameConn = (URL("http://127.0.0.1:$port/frame.jpg?s=$sid").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3000
                readTimeout = 3000
            }
            assertEquals(200, frameConn.responseCode)
            val returnedBytes = frameConn.inputStream.use { it.readBytes() }
            frameConn.disconnect()
            assertArrayEquals(fakeJpeg, returnedBytes)
        } finally {
            bridge.stop()
        }
    }
}

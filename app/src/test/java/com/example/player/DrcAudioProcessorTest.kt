package com.example.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import com.example.data.model.AudioNightModeLevel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

@OptIn(UnstableApi::class)
class DrcAudioProcessorTest {

    private fun buildStereo16Buffer(frames: Int, amplitude: Float, sampleRate: Int = 48_000): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        val twoPiF = 2.0 * Math.PI * 440.0 / sampleRate
        for (i in 0 until frames) {
            val s = (sin(i * twoPiF) * amplitude * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
            buf.putShort(s)
            buf.putShort(s)
        }
        buf.flip()
        return buf
    }

    private fun buildStereoFloatBuffer(frames: Int, amplitude: Float, sampleRate: Int = 48_000): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
        val twoPiF = 2.0 * Math.PI * 440.0 / sampleRate
        for (i in 0 until frames) {
            val s = (sin(i * twoPiF) * amplitude).toFloat()
            buf.putFloat(s)
            buf.putFloat(s)
        }
        buf.flip()
        return buf
    }

    private fun peakAbs16(buf: ByteBuffer): Float {
        val dup = buf.duplicate().order(buf.order())
        var peak = 0f
        while (dup.remaining() >= 2) {
            val v = abs(dup.short.toInt() / 32768f)
            if (v > peak) peak = v
        }
        return peak
    }

    private fun peakAbsFloat(buf: ByteBuffer): Float {
        val dup = buf.duplicate().order(buf.order())
        var peak = 0f
        while (dup.remaining() >= 4) {
            val v = abs(dup.float)
            if (v > peak) peak = v
        }
        return peak
    }

    @Test
    fun offMode_bypassesPcm16BitExact() {
        val proc = DrcAudioProcessor(AudioNightModeLevel.OFF)
        proc.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        proc.flush()
        assertTrue(proc.isActive)

        val input = buildStereo16Buffer(frames = 480, amplitude = 0.25f)
        val expectedBytes = ByteArray(input.remaining()).also { input.duplicate().get(it) }

        proc.queueInput(input)
        val out = proc.output
        val actualBytes = ByteArray(out.remaining()).also { out.get(it) }

        assertArrayEquals(expectedBytes, actualBytes)
    }

    @Test
    fun nightMode_boostsQuietDialogueAndCompressesLoudPeaks_pcm16() {
        val proc = DrcAudioProcessor(AudioNightModeLevel.NIGHT)
        proc.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        proc.flush()

        // 1. Quiet speech around -32 dBFS (amplitude = 0.025) over 50ms (2400 frames)
        val quietInput = buildStereo16Buffer(frames = 2400, amplitude = 0.025f)
        proc.queueInput(quietInput)
        val quietOutPeak = peakAbs16(proc.output)
        assertTrue(
            "Expected Night Mode to boost quiet speech > 2.2x (was $quietOutPeak vs 0.025)",
            quietOutPeak > 0.055f
        )

        // 2. Loud explosion at -1 dBFS (amplitude = 0.89) over 100ms (4800 frames)
        val loudInput = buildStereo16Buffer(frames = 4800, amplitude = 0.89f)
        proc.queueInput(loudInput)
        val loudOut = proc.output
        // Skip first 40ms transient attack and inspect steady-state tail
        loudOut.position(2000 * 4)
        val loudSteadyPeak = peakAbs16(loudOut)
        val maxRatioBefore = 0.89f / 0.025f // ~35.6x (31 dB contrast)
        val actualRatioAfter = loudSteadyPeak / max(quietOutPeak, 1e-4f)

        assertTrue(
            "Expected Night Mode to clamp steady explosion well below raw peak ($loudSteadyPeak)",
            loudSteadyPeak < 0.50f
        )
        assertTrue(
            "Expected dynamic contrast ratio to drop sharply (before=$maxRatioBefore, after=$actualRatioAfter)",
            actualRatioAfter < 8.0f
        )
    }

    @Test
    fun balancedAndDynamicSwitching_worksForFloatPcmAndRespectsCeiling() {
        val proc = DrcAudioProcessor(AudioNightModeLevel.BALANCED)
        proc.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        proc.flush()

        // Quiet float signal at 0.03 amplitude
        proc.queueInput(buildStereoFloatBuffer(frames = 1920, amplitude = 0.03f))
        val balancedQuietPeak = peakAbsFloat(proc.output)
        assertTrue("Expected Balanced DRC to lift quiet signal above 0.045 (was $balancedQuietPeak)", balancedQuietPeak > 0.045f)

        // Full-scale float spike at 0.98 amplitude -> strictly safety-limited below 0 dBFS
        proc.queueInput(buildStereoFloatBuffer(frames = 2400, amplitude = 0.98f))
        val spikePeak = peakAbsFloat(proc.output)
        assertTrue("Expected safety limiter to prevent clipping (was $spikePeak)", spikePeak <= 0.86f)

        // Dynamic mid-stream switch to OFF -> exact passthrough
        proc.level = AudioNightModeLevel.OFF
        val rawFloat = buildStereoFloatBuffer(frames = 256, amplitude = 0.42f)
        val expected = ByteArray(rawFloat.remaining()).also { rawFloat.duplicate().get(it) }
        proc.queueInput(rawFloat)
        val out = proc.output
        val actual = ByteArray(out.remaining()).also { out.get(it) }
        assertArrayEquals(expected, actual)
    }
}

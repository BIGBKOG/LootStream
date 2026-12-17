package com.example.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.data.model.AudioNightModeLevel
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tanh

/**
 * Real-time software Dynamic Range Compressor (DRC) + Peak Safety Limiter AudioProcessor for Media3 ExoPlayer.
 *
 * - Lifts quiet dialogue / whispers using calibrated makeup gain
 * - Compresses loud explosions, gunfire, and commercials smoothly using a soft-knee linked-channel envelope follower
 * - Soft-limits final output strictly below [AudioNightModeLevel.limiterCeilingDb] to prevent digital clipping
 * - Supports instant glitch-free switching between OFF, BALANCED, and NIGHT mid-playback
 */
@UnstableApi
class DrcAudioProcessor(
    initialLevel: AudioNightModeLevel = AudioNightModeLevel.OFF
) : BaseAudioProcessor() {

    @Volatile
    var level: AudioNightModeLevel = initialLevel
        set(value) {
            if (field != value) {
                field = value
                if (value == AudioNightModeLevel.OFF) {
                    envelope = 0f
                    smoothedGainDb = 0f
                }
                recomputeCoefficients()
            }
        }

    private var envelope: Float = 0f
    private var smoothedGainDb: Float = 0f
    private var attackCoeff: Float = 0.05f
    private var releaseCoeff: Float = 0.001f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val enc = inputAudioFormat.encoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        if (inputAudioFormat.sampleRate <= 0 || inputAudioFormat.channelCount <= 0) {
            return AudioFormat.NOT_SET
        }
        recomputeCoefficients(inputAudioFormat.sampleRate)
        return inputAudioFormat
    }

    override fun isActive(): Boolean {
        return inputAudioFormat.sampleRate > 0 &&
            inputAudioFormat.channelCount > 0 &&
            (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
                inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT)
    }

    private fun recomputeCoefficients(sampleRate: Int = inputAudioFormat.sampleRate) {
        if (sampleRate <= 0) return
        val activeLevel = level
        val attackSec = max(0.001f, activeLevel.attackMs / 1000f)
        val releaseSec = max(0.02f, activeLevel.releaseMs / 1000f)
        attackCoeff = 1f - exp(-1f / (attackSec * sampleRate.toFloat()))
        releaseCoeff = 1f - exp(-1f / (releaseSec * sampleRate.toFloat()))
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val currentLevel = level
        val outBuffer = replaceOutputBuffer(remaining)

        if (currentLevel == AudioNightModeLevel.OFF) {
            // Fast bit-exact bypass when Night Mode / DRC is off
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }

        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val encoding = inputAudioFormat.encoding
        val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frameBytes = channels * bytesPerSample
        val frames = remaining / frameBytes
        if (frames <= 0) {
            inputBuffer.position(inputBuffer.limit())
            outBuffer.flip()
            return
        }

        val thresholdDb = currentLevel.thresholdDb
        val ratio = currentLevel.ratio.coerceAtLeast(1f)
        val slope = 1f - (1f / ratio)
        val makeupDb = currentLevel.makeupGainDb
        val kneeWidthDb = 6.0f
        val halfKneeDb = kneeWidthDb * 0.5f
        val ceilingLin = dbToLinear(currentLevel.limiterCeilingDb).coerceIn(0.1f, 0.99f)
        val kneeStartLin = ceilingLin * 0.82f
        val atk = attackCoeff
        val rel = releaseCoeff

        var env = envelope
        val pos = inputBuffer.position()

        if (encoding == C.ENCODING_PCM_16BIT) {
            val invScale = 1f / 32768f
            var readOffset = pos
            for (f in 0 until frames) {
                var framePeak = 0f
                for (ch in 0 until channels) {
                    val sampleNorm = abs(inputBuffer.getShort(readOffset + ch * 2).toInt() * invScale)
                    if (sampleNorm > framePeak) framePeak = sampleNorm
                }

                val coeff = if (framePeak > env) atk else rel
                env += (framePeak - env) * coeff

                val gainLin = computeFrameGainLinear(
                    envLinear = env,
                    thresholdDb = thresholdDb,
                    halfKneeDb = halfKneeDb,
                    kneeWidthDb = kneeWidthDb,
                    slope = slope,
                    makeupDb = makeupDb
                )

                for (ch in 0 until channels) {
                    val sNorm = inputBuffer.getShort(readOffset + ch * 2).toInt() * invScale
                    val limited = softLimitSample(sNorm * gainLin, kneeStartLin, ceilingLin)
                    val outShort = (limited * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                    outBuffer.putShort(outShort)
                }
                readOffset += frameBytes
            }
            // Handle any trailing fractional bytes safely
            inputBuffer.position(pos + frames * frameBytes)
            if (inputBuffer.hasRemaining()) {
                outBuffer.put(inputBuffer)
            }
        } else {
            // C.ENCODING_PCM_FLOAT
            var readOffset = pos
            for (f in 0 until frames) {
                var framePeak = 0f
                for (ch in 0 until channels) {
                    val sampleNorm = abs(inputBuffer.getFloat(readOffset + ch * 4))
                    if (sampleNorm > framePeak) framePeak = sampleNorm
                }

                val coeff = if (framePeak > env) atk else rel
                env += (framePeak - env) * coeff

                val gainLin = computeFrameGainLinear(
                    envLinear = env,
                    thresholdDb = thresholdDb,
                    halfKneeDb = halfKneeDb,
                    kneeWidthDb = kneeWidthDb,
                    slope = slope,
                    makeupDb = makeupDb
                )

                for (ch in 0 until channels) {
                    val sNorm = inputBuffer.getFloat(readOffset + ch * 4)
                    val limited = softLimitSample(sNorm * gainLin, kneeStartLin, ceilingLin)
                    outBuffer.putFloat(limited)
                }
                readOffset += frameBytes
            }
            inputBuffer.position(pos + frames * frameBytes)
            if (inputBuffer.hasRemaining()) {
                outBuffer.put(inputBuffer)
            }
        }

        envelope = env
        outBuffer.flip()
    }

    override fun onFlush() {
        envelope = 0f
        smoothedGainDb = 0f
    }

    override fun onReset() {
        envelope = 0f
        smoothedGainDb = 0f
    }

    internal companion object {
        private const val LN10_DIV_20 = 0.115129255f
        private const val LOG10_E = 0.43429448f

        fun linearToDb(linear: Float): Float {
            val safe = max(linear, 1e-6f)
            return 20f * (ln(safe) * LOG10_E)
        }

        fun dbToLinear(db: Float): Float {
            return 10f.pow(db / 20f)
        }

        fun computeFrameGainLinear(
            envLinear: Float,
            thresholdDb: Float,
            halfKneeDb: Float,
            kneeWidthDb: Float,
            slope: Float,
            makeupDb: Float
        ): Float {
            val envDb = linearToDb(envLinear)
            val diff = envDb - thresholdDb
            val reductionDb = when {
                diff <= -halfKneeDb -> 0f
                diff < halfKneeDb -> {
                    val x = diff + halfKneeDb
                    (slope * x * x) / (2f * kneeWidthDb)
                }
                else -> slope * diff
            }
            val totalGainDb = (makeupDb - reductionDb).coerceIn(-36f, 18f)
            return exp(totalGainDb * LN10_DIV_20)
        }

        fun softLimitSample(sample: Float, kneeStart: Float, ceiling: Float): Float {
            val mag = abs(sample)
            if (mag <= kneeStart) return sample
            val headroom = max(ceiling - kneeStart, 1e-4f)
            val excess = mag - kneeStart
            val compressed = kneeStart + headroom * tanh((excess / headroom).toDouble()).toFloat()
            val clamped = min(compressed, ceiling)
            return if (sample >= 0f) clamped else -clamped
        }
    }
}

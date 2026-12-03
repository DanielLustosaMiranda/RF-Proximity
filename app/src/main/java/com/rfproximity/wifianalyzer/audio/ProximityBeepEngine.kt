package com.rfproximity.wifianalyzer.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import android.util.Log
import com.rfproximity.wifianalyzer.domain.model.BeepParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class ProximityBeepEngine {

    private val audioDispatcher: ExecutorCoroutineDispatcher =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "ProximityBeepAudio").apply {
                priority = Thread.MAX_PRIORITY
                isDaemon = true
            }
        }.asCoroutineDispatcher()

    private val scope = CoroutineScope(SupervisorJob() + audioDispatcher)
    private val wakeupChannel = Channel<Unit>(Channel.CONFLATED)

    private val _beepPulseCount = MutableStateFlow(0L)
    val beepPulseCount: StateFlow<Long> = _beepPulseCount.asStateFlow()

    @Volatile
    private var enabled = false

    @Volatile
    private var currentParams = BeepParams(active = false, intervalMs = 0L, frequencyHz = 0f)

    @Volatile
    private var released = false

    private var loopJob: Job? = null
    private var audioTrack: AudioTrack? = null
    private var lastRenderedFreqHz = -1f
    private val pcmBuffer = ShortArray(TONE_SAMPLES + TAIL_SILENCE_SAMPLES)

    init {
        loopJob = scope.launch {
            runBeepLoop()
        }
    }

    fun setEnabled(shouldEnable: Boolean) {
        if (released) return
        if (enabled == shouldEnable) return
        enabled = shouldEnable
        wakeupChannel.trySend(Unit)
    }

    fun updateParams(params: BeepParams) {
        if (released) return
        val prev = currentParams
        currentParams = params
        // Wake immediately if transitioning from inactive -> active or cadence accelerated significantly.
        if ((!prev.active && params.active) || (params.active && params.intervalMs + 80L < prev.intervalMs)) {
            wakeupChannel.trySend(Unit)
        }
    }

    fun playTestTone() {
        if (released) return
        scope.launch {
            playSinglePulse(TEST_TONE_FREQ_HZ)
            _beepPulseCount.value = _beepPulseCount.value + 1L
            Log.d(TAG, "Test tone played (${TEST_TONE_FREQ_HZ}Hz)")
        }
    }

    fun release() {
        if (released) return
        released = true
        enabled = false
        currentParams = BeepParams(active = false, intervalMs = 0L, frequencyHz = 0f)
        wakeupChannel.close()
        loopJob?.cancel()
        scope.launch {
            releaseTrackSafely()
        }.invokeOnCompletion {
            audioDispatcher.close()
        }
        Log.i(TAG, "ProximityBeepEngine released")
    }

    private suspend fun runBeepLoop() {
        var lastBeepAtMs = 0L
        while (scope.isActive && !released) {
            val params = currentParams
            if (!enabled || !params.active) {
                pauseAndFlushTrack()
                wakeupChannel.receiveCatching()
                continue
            }

            val now = SystemClock.elapsedRealtime()
            val elapsed = now - lastBeepAtMs
            val remaining = params.intervalMs - elapsed

            if (remaining <= 0L) {
                playSinglePulse(params.frequencyHz)
                lastBeepAtMs = SystemClock.elapsedRealtime()
                val pulseIndex = _beepPulseCount.value + 1L
                _beepPulseCount.value = pulseIndex
                if (pulseIndex <= 5L || pulseIndex % 10L == 0L) {
                    Log.d(
                        TAG,
                        "Beep #$pulseIndex freq=${params.frequencyHz.roundToInt()}Hz interval=${params.intervalMs}ms"
                    )
                }
                val waitMs = currentParams.intervalMs.coerceAtLeast(MIN_WAIT_SLICE_MS)
                waitInterruptibly(waitMs)
            } else {
                waitInterruptibly(remaining.coerceAtMost(MAX_WAIT_SLICE_MS))
            }
        }
        releaseTrackSafely()
    }

    private suspend fun waitInterruptibly(durationMs: Long) {
        if (durationMs <= 0L) return
        withTimeoutOrNull(durationMs) {
            wakeupChannel.receiveCatching()
        }
        // Drain extra queued notifications without spinning.
        while (wakeupChannel.tryReceive().isSuccess) {
            // drained
        }
        delay(1L)
    }

    private fun playSinglePulse(frequencyHz: Float) {
        val track = ensureAudioTrack() ?: return
        renderPulseIfNeeded(frequencyHz)

        try {
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                track.play()
            }
            val written = track.write(pcmBuffer, 0, pcmBuffer.size, AudioTrack.WRITE_BLOCKING)
            if (written < 0) {
                Log.w(TAG, "AudioTrack write error=$written; recreating track")
                releaseTrackSafely()
            }
        } catch (e: IllegalStateException) {
            Log.e(TAG, "AudioTrack IllegalStateException during pulse", e)
            releaseTrackSafely()
        }
    }

    private fun renderPulseIfNeeded(frequencyHz: Float) {
        if (abs(frequencyHz - lastRenderedFreqHz) < 2f) return
        lastRenderedFreqHz = frequencyHz

        val twoPiFreqOverRate = 2.0 * PI * frequencyHz / SAMPLE_RATE
        for (i in 0 until TONE_SAMPLES) {
            val envelope = when {
                i < FADE_SAMPLES -> {
                    val phase = PI * i / FADE_SAMPLES
                    0.5 * (1.0 - cos(phase))
                }
                i >= TONE_SAMPLES - FADE_SAMPLES -> {
                    val idxFromEnd = TONE_SAMPLES - 1 - i
                    val phase = PI * idxFromEnd / FADE_SAMPLES
                    0.5 * (1.0 - cos(phase))
                }
                else -> 1.0
            }
            val sample = sin(twoPiFreqOverRate * i) * envelope * AMPLITUDE
            pcmBuffer[i] = sample.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        for (i in TONE_SAMPLES until pcmBuffer.size) {
            pcmBuffer[i] = 0
        }
    }

    private fun ensureAudioTrack(): AudioTrack? {
        audioTrack?.let { existing ->
            if (existing.state == AudioTrack.STATE_INITIALIZED) return existing
            releaseTrackSafely()
        }

        val minBufBytes = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBufBytes <= 0) {
            Log.e(TAG, "AudioTrack.getMinBufferSize failed: $minBufBytes")
            return null
        }

        val targetBufBytes = maxOf(minBufBytes, pcmBuffer.size * 2 * 2)
        val attributes = AudioAttributes.Builder()
            // Route through STREAM_MUSIC so proximity beeps remain audible even when ringer/notifications are muted.
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()

        return try {
            val created = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(targetBufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            if (created.state != AudioTrack.STATE_INITIALIZED) {
                Log.e(TAG, "AudioTrack failed to initialize (state=${created.state})")
                created.release()
                null
            } else {
                audioTrack = created
                created
            }
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed creating AudioTrack", e)
            null
        }
    }

    private fun pauseAndFlushTrack() {
        val track = audioTrack ?: return
        runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
            }
            track.flush()
        }
    }

    private fun releaseTrackSafely() {
        val track = audioTrack ?: return
        audioTrack = null
        runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
            track.release()
        }
    }

    companion object {
        private const val TAG = "ProximityBeep"
        private const val SAMPLE_RATE = 44_100
        private const val TONE_DURATION_MS = 65
        private const val TAIL_SILENCE_MS = 15
        private const val FADE_DURATION_MS = 6

        private const val TONE_SAMPLES = SAMPLE_RATE * TONE_DURATION_MS / 1000
        private const val TAIL_SILENCE_SAMPLES = SAMPLE_RATE * TAIL_SILENCE_MS / 1000
        private const val FADE_SAMPLES = SAMPLE_RATE * FADE_DURATION_MS / 1000
        private const val AMPLITUDE = 24_000.0

        private const val MIN_WAIT_SLICE_MS = 40L
        private const val MAX_WAIT_SLICE_MS = 150L
        private const val TEST_TONE_FREQ_HZ = 880f
    }
}

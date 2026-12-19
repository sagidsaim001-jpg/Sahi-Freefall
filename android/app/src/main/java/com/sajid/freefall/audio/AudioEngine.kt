package com.sajid.freefall.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import com.sajid.freefall.core.AudioMath
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

val MIC_SOURCES_PHONE = listOf(MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
/** On a TV the plain microphone sources work with remote and USB microphones where the communication one is often silent. */
val MIC_SOURCES_TV = listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_COMMUNICATION)

/**
 * 16 kHz mono PCM16 microphone stream in 40 ms chunks. Caller holds RECORD_AUDIO.
 * Sources are tried in order. A source that opens but delivers only digital silence (common on TVs when the
 * "communication" source is used with a remote or USB microphone) is dropped for the next one.
 */
class MicCapture(
    private val sources: List<Int> = MIC_SOURCES_PHONE,
    private val onChunk: (ByteArray, Float) -> Unit,
    private val onError: (String) -> Unit,
) {
    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread({ runSources() }, "jarvis-mic").also { it.start() }
    }

    @SuppressLint("MissingPermission")
    private fun runSources() {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        var lastProblem = "Microphone unavailable."
        for ((index, source) in sources.withIndex()) {
            if (!running) return
            val record = try {
                AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, CHUNK * 4))
            } catch (e: Exception) {
                lastProblem = "Microphone unavailable: ${e.message}"
                continue
            }
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                continue
            }
            val last = index == sources.lastIndex
            val echo = if (source == MediaRecorder.AudioSource.VOICE_COMMUNICATION && AcousticEchoCanceler.isAvailable())
                AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true } else null
            val noise = if (source == MediaRecorder.AudioSource.VOICE_COMMUNICATION && NoiseSuppressor.isAvailable())
                NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true } else null
            val buffer = ByteArray(CHUNK)
            var dead = false
            try {
                record.startRecording()
                var chunks = 0
                var heard = false
                while (running) {
                    val n = record.read(buffer, 0, buffer.size)
                    if (n > 0) {
                        val level = AudioMath.level(buffer, n)
                        if (level > 0f) heard = true
                        chunks++
                        // About 2 seconds of exact zeros means this source is not connected to a real microphone.
                        if (!heard && chunks >= SILENT_CHUNKS && !last) { dead = true; break }
                        onChunk(buffer.copyOf(n), level)
                    } else if (n < 0) {
                        lastProblem = "Microphone stopped (error $n)."
                        if (last || heard) { onError(lastProblem); return }
                        dead = true
                        break
                    }
                }
            } catch (e: Exception) {
                lastProblem = "Microphone error: ${e.message}"
                if (last) { onError(lastProblem); return }
                dead = true
            } finally {
                runCatching { record.stop() }
                echo?.release()
                noise?.release()
                record.release()
            }
            if (!dead) return
        }
        if (running) onError(lastProblem)
    }

    fun stop() {
        running = false
        thread?.join(300)
        thread = null
    }

    private companion object {
        const val RATE = 16_000
        const val CHUNK = 1280
        const val SILENT_CHUNKS = 50
    }
}

/** 24 kHz mono PCM16 playback with immediate flush for barge-in and Stop. */
class PcmPlayer(private val onLevel: (Float) -> Unit, private val onIdle: () -> Unit) {
    private val queue = LinkedBlockingQueue<ByteArray>()
    @Volatile private var running = true
    @Volatile private var epoch = 0
    @Volatile var speed = 1f
    private var appliedSpeed = 1f

    private val track: AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE / 5 * 2))
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()

    private val thread = Thread({
        var active = false
        while (running) {
            val chunk = queue.poll(150, TimeUnit.MILLISECONDS)
            if (chunk == null) {
                if (active) { active = false; onIdle() }
                continue
            }
            active = true
            val mine = epoch
            try {
                if (appliedSpeed != speed) {
                    appliedSpeed = speed
                    runCatching { track.playbackParams = track.playbackParams.setSpeed(appliedSpeed) }
                }
                track.play()
                // Small writes keep the interrupt latency low.
                var offset = 0
                while (offset < chunk.size && mine == epoch && running) {
                    val n = minOf(1920, chunk.size - offset)
                    onLevel(AudioMath.level(chunk.copyOfRange(offset, offset + n)))
                    val written = track.write(chunk, offset, n)
                    if (written <= 0) break
                    offset += written
                }
            } catch (_: IllegalStateException) {
                // Released while writing.
            }
        }
        runCatching { track.release() }
    }, "jarvis-speaker").also { it.start() }

    fun play(pcm: ByteArray) {
        queue.offer(pcm)
    }

    fun flush() {
        epoch++
        queue.clear()
        runCatching { track.pause(); track.flush() }
    }

    fun release() {
        flush()
        running = false
        thread.join(300)
    }

    private companion object {
        const val RATE = 24_000
    }
}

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

/** 16 kHz mono PCM16 microphone stream in 40 ms chunks. Caller holds RECORD_AUDIO. */
class MicCapture(private val onChunk: (ByteArray, Float) -> Unit, private val onError: (String) -> Unit) {
    @Volatile private var running = false
    private var thread: Thread? = null

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, CHUNK * 4))
        } catch (e: Exception) {
            onError("Microphone unavailable: ${e.message}")
            return
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            onError("Microphone unavailable.")
            return
        }
        running = true
        thread = Thread({
            val echo = if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true } else null
            val noise = if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true } else null
            val buffer = ByteArray(CHUNK)
            try {
                record.startRecording()
                while (running) {
                    val n = record.read(buffer, 0, buffer.size)
                    if (n > 0) onChunk(buffer.copyOf(n), AudioMath.level(buffer, n))
                    else if (n < 0) {
                        onError("Microphone stopped (error $n).")
                        break
                    }
                }
            } catch (e: Exception) {
                onError("Microphone error: ${e.message}")
            } finally {
                runCatching { record.stop() }
                echo?.release()
                noise?.release()
                record.release()
            }
        }, "jarvis-mic").also { it.start() }
    }

    fun stop() {
        running = false
        thread?.join(300)
        thread = null
    }

    private companion object {
        const val RATE = 16_000
        const val CHUNK = 1280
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

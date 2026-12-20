package com.apogee.game.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural audio: engine rumble (filtered brown noise), explosions (noise bursts with a falling
 * filter) and UI blips (short sine pings), all mixed on one thread into a streaming AudioTrack.
 */
class SoundEngine {
    private val rate = 22050
    @Volatile private var running = false
    @Volatile var muted = false
    @Volatile private var engineLevel = 0f
    @Volatile private var engineAir = 1f
    private var thread: Thread? = null

    private class Voice(var kind: Int, var t: Float, val len: Float, val gain: Float, val freq: Float)
    private val pending = java.util.concurrent.ConcurrentLinkedQueue<Voice>()

    fun start() {
        if (running) return
        running = true
        thread = Thread({ loop() }, "apogee-audio").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        thread?.join(300)
        thread = null
    }

    fun engine(level: Float, air: Float) { engineLevel = level; engineAir = air }
    fun boom(size: Float = 1f) { pending.add(Voice(0, 0f, 2.4f, size.coerceIn(0.2f, 1.2f), 0f)) }
    fun blip(freq: Float = 880f) { pending.add(Voice(1, 0f, 0.35f, 0.15f, freq)) }

    private fun loop() {
        val minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(minBuf, 2048) * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) { running = false; return }
        track.play()
        val n = 512
        val buf = ShortArray(n)
        val voices = ArrayList<Voice>()
        var brown = 0f
        var lp = 0f
        var gain = 0f
        var cutoff = 300f
        val boomLp = FloatArray(4)
        val dt = 1f / rate
        while (running) {
            while (true) voices.add(pending.poll() ?: break)
            val tgtGain = if (muted) 0f else engineLevel * (0.25f + 0.75f * engineAir) * 0.55f
            val tgtCut = 250f + 900f * engineLevel * (0.3f + 0.7f * engineAir)
            for (i in 0 until n) {
                gain += (tgtGain - gain) * 0.0008f
                cutoff += (tgtCut - cutoff) * 0.0008f
                val white = Random.nextFloat() * 2 - 1
                brown = (brown + 0.02f * white) / 1.02f
                val a = 1f - exp(-2f * PI.toFloat() * cutoff * dt)
                lp += (brown * 3.5f - lp) * a
                var s = lp * gain * 2.2f
                var vi = 0
                while (vi < voices.size) {
                    val v = voices[vi]
                    if (v.kind == 0) {
                        val env = exp(-v.t * 2.6f)
                        val fc = 900f * exp(-v.t * 1.2f) + 60f
                        val k = 1f - exp(-2f * PI.toFloat() * fc * dt)
                        boomLp[0] += ((Random.nextFloat() * 2 - 1) - boomLp[0]) * k
                        boomLp[1] += (boomLp[0] - boomLp[1]) * k
                        if (!muted) s += boomLp[1] * env * v.gain * 2.5f
                    } else {
                        val env = exp(-v.t * 12f)
                        if (!muted) s += sin(2 * PI.toFloat() * v.freq * v.t) * env * v.gain
                    }
                    v.t += dt
                    if (v.t >= v.len) voices.removeAt(vi) else vi++
                }
                buf[i] = (s.coerceIn(-1f, 1f) * 32000).toInt().toShort()
            }
            track.write(buf, 0, n)
        }
        try { track.stop() } catch (_: Exception) {}
        track.release()
    }
}

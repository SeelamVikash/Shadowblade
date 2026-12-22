package com.shadowblade.stealth.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

object AudioEngine {
    private const val SAMPLE_RATE = 22050
    private val pool = Executors.newFixedThreadPool(3)
    private var vibrator: Vibrator? = null
    private val sfxCache = HashMap<String, ShortArray>()

    @Volatile private var musicThread: Thread? = null
    @Volatile private var musicMode = "none" // none, menu, game, boss
    @Volatile private var musicRunning = false

    fun init(context: Context) {
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        pool.execute { synthesizeAll() }
    }

    private fun synthesizeAll() {
        sfxCache["stab"] = makeSweep(900f, 180f, 0.11f, noise = 0.35f, vol = 0.65f)
        sfxCache["shot"] = makeSweep(360f, 80f, 0.09f, noise = 0.55f, vol = 0.45f)
        sfxCache["shotgun"] = makeSweep(260f, 55f, 0.18f, noise = 0.8f, vol = 0.65f)
        sfxCache["sniper"] = makeSweep(1100f, 95f, 0.22f, noise = 0.65f, vol = 0.72f)
        sfxCache["hit"] = makeSweep(200f, 65f, 0.09f, noise = 0.3f, vol = 0.55f)
        sfxCache["shield_block"] = makeTone(620f, 0.08f, vol = 0.45f, secondFreq = 930f)
        sfxCache["glass"] = makeSweep(2600f, 700f, 0.2f, noise = 0.85f, vol = 0.5f)
        sfxCache["door"] = makeSweep(140f, 260f, 0.18f, noise = 0.25f, vol = 0.35f)
        sfxCache["cash"] = makeArp(floatArrayOf(880f, 1175f, 1568f), 0.12f, 0.35f)
        sfxCache["orb"] = makeArp(floatArrayOf(523f, 659f, 784f, 1046f), 0.22f, 0.4f)
        sfxCache["chest"] = makeArp(floatArrayOf(440f, 554f, 659f, 880f, 1108f), 0.32f, 0.48f)
        sfxCache["alarm"] = makeSweep(620f, 980f, 0.28f, noise = 0.05f, vol = 0.42f)
        sfxCache["bark"] = makeSweep(480f, 210f, 0.11f, noise = 0.45f, vol = 0.5f)
        sfxCache["explosion"] = makeSweep(160f, 32f, 0.38f, noise = 0.9f, vol = 0.75f)
        sfxCache["boss_roar"] = makeSweep(190f, 52f, 0.55f, noise = 0.45f, vol = 0.7f)
        sfxCache["click"] = makeTone(760f, 0.04f, vol = 0.28f)
        sfxCache["victory"] = makeArp(floatArrayOf(523f, 659f, 784f, 1046f, 1318f), 0.52f, 0.48f)
        sfxCache["fail"] = makeArp(floatArrayOf(330f, 277f, 220f, 165f), 0.45f, 0.42f)
        sfxCache["skill"] = makeSweep(320f, 1280f, 0.24f, noise = 0.2f, vol = 0.5f)
    }

    private fun makeTone(freq: Float, dur: Float, vol: Float, secondFreq: Float = 0f): ShortArray {
        val n = (SAMPLE_RATE * dur).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val env = exp((-t / (dur * 0.45f)).toDouble()).toFloat()
            var s = sin(2.0 * PI * freq * t)
            if (secondFreq > 0f) s = (s + sin(2.0 * PI * secondFreq * t)) * 0.5
            out[i] = (s * env * vol * 32000).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun makeSweep(f0: Float, f1: Float, dur: Float, noise: Float, vol: Float): ShortArray {
        val n = (SAMPLE_RATE * dur).toInt()
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val u = i.toFloat() / n
            val f = f0 + (f1 - f0) * u
            phase += 2.0 * PI * f / SAMPLE_RATE
            val env = (1f - u) * (1f - u * 0.35f)
            val nVal = (Random.nextFloat() * 2f - 1f) * noise
            val s = sin(phase).toFloat() * (1f - noise * 0.5f) + nVal
            out[i] = (s * env * vol * 30000).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun makeArp(notes: FloatArray, dur: Float, vol: Float): ShortArray {
        val n = (SAMPLE_RATE * dur).toInt()
        val out = ShortArray(n)
        val seg = n / notes.size
        for (i in 0 until n) {
            val ni = (i / seg).coerceAtMost(notes.lastIndex)
            val localT = (i % seg).toFloat() / SAMPLE_RATE
            val env = exp((-localT * 9f).toDouble()).toFloat()
            val s = sin(2.0 * PI * notes[ni] * (i.toFloat() / SAMPLE_RATE)).toFloat()
            out[i] = (s * env * vol * 30000).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    fun play(name: String) {
        if (!SaveManager.state.soundEnabled) return
        val pcm = sfxCache[name] ?: return
        pool.execute {
            try {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.size * 2)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep((pcm.size * 1000L / SAMPLE_RATE) + 40L)
                track.stop()
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    fun setMusicMode(mode: String) {
        musicMode = mode
        if (!SaveManager.state.musicEnabled || mode == "none") {
            stopMusic()
            return
        }
        if (musicRunning) return
        musicRunning = true
        musicThread = Thread {
            val bufLen = SAMPLE_RATE / 4
            val buf = ShortArray(bufLen)
            var track: AudioTrack? = null
            try {
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(bufLen * 4)
                    .build()
                track.play()
                var sampleIdx = 0L
                val menuBass = floatArrayOf(110f, 110f, 130.8f, 98f)
                val gameBass = floatArrayOf(98f, 98f, 103.8f, 82.4f, 98f, 116.5f, 110f, 82.4f)
                val bossBass = floatArrayOf(73.4f, 73.4f, 87.3f, 65.4f, 73.4f, 98f, 92.5f, 69.3f)
                while (musicRunning && SaveManager.state.musicEnabled) {
                    val m = musicMode
                    val seq = when (m) {
                        "boss" -> bossBass
                        "game" -> gameBass
                        else -> menuBass
                    }
                    val stepDur = when (m) {
                        "boss" -> 0.28f
                        "game" -> 0.42f
                        else -> 0.72f
                    }
                    val vol = if (m == "boss") 0.085f else 0.055f
                    for (i in 0 until bufLen) {
                        val t = sampleIdx.toFloat() / SAMPLE_RATE
                        val step = ((t / stepDur).toInt()) % seq.size
                        val localT = t % stepDur
                        val f = seq[step]
                        val pulse = exp((-localT * 6f).toDouble()).toFloat()
                        val w = sin(2.0 * PI * f * t).toFloat() * 0.7f +
                            sin(2.0 * PI * f * 1.5 * t).toFloat() * 0.2f * (if (m == "boss") 1f else 0.4f)
                        buf[i] = (w * pulse * vol * 32000).toInt().coerceIn(-32767, 32767).toShort()
                        sampleIdx++
                    }
                    track.write(buf, 0, bufLen)
                }
            } catch (_: Exception) {
            } finally {
                try { track?.stop(); track?.release() } catch (_: Exception) {}
                musicRunning = false
            }
        }.apply { isDaemon = true; start() }
    }

    fun stopMusic() {
        musicRunning = false
        musicThread = null
    }

    fun vibrate(ms: Long = 24L, amp: Int = 110) {
        if (!SaveManager.state.hapticsEnabled) return
        try {
            val v = vibrator ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, amp.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        } catch (_: Exception) {
        }
    }
}

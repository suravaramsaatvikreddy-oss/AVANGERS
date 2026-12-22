package com.squad.assemble

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

object AudioAlertManager {
    private val main = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private var player: MediaPlayer? = null
    private var boom: AudioTrack? = null
    private var tts: TextToSpeech? = null
    private var vibrator: Vibrator? = null
    private var audio: AudioManager? = null
    private var oldVolume: Int? = null

    fun start(context: Context) {
        val app = context.applicationContext
        main.post {
            stopNow()
            raiseVolume(app)
            vibrate(app)
            if (!playMp3(app)) playFallback(app)
            main.postDelayed(::stopNow, 30_000L)
        }
    }

    fun stop() {
        main.post { stopNow() }
    }

    private fun raiseVolume(app: Context) {
        try {
            val manager = app.getSystemService(AudioManager::class.java)
            audio = manager
            oldVolume = manager.getStreamVolume(AudioManager.STREAM_ALARM)
            manager.setStreamVolume(
                AudioManager.STREAM_ALARM, manager.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0
            )
        } catch (e: SecurityException) {
            // Some Do Not Disturb modes block volume changes.
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrate(app: Context) {
        vibrator = app.getSystemService(Vibrator::class.java)
        val pattern = longArrayOf(0, 700, 200, 700, 200, 1200, 400)
        vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0), attrs)
    }

    private fun playMp3(app: Context): Boolean = try {
        // Looked up by name so the build works without the file.
        val id = app.resources.getIdentifier("assemble_shout", "raw", app.packageName)
        if (id == 0) {
            false
        } else {
            val media = MediaPlayer()
            player = media
            media.setAudioAttributes(attrs)
            app.resources.openRawResourceFd(id).use {
                media.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }
            media.setOnCompletionListener { stopNow() }
            media.prepare()
            media.start()
            true
        }
    } catch (e: Exception) {
        player?.release()
        player = null
        false
    }

    private fun playFallback(app: Context) {
        try {
            val rate = 22050
            var noise = 0.0
            val samples = ShortArray(rate * 3 / 2) { i ->
                val t = i.toDouble() / rate
                noise = noise * 0.92 + (Random.nextDouble() * 2 - 1) * 0.08
                val tone = sin(2 * PI * (70 * t - 15 * t * t))
                ((tone * 0.8 + noise * 1.5) * exp(-2.5 * t)).coerceIn(-1.0, 1.0)
                    .times(Short.MAX_VALUE).toInt().toShort()
            }
            boom = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(rate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
                .also { it.write(samples, 0, samples.size); it.play() }
        } catch (e: Exception) {
            // The voice below still plays.
        }

        var engine: TextToSpeech? = null
        engine = TextToSpeech(app) { status ->
            main.postDelayed({
                val voice = engine
                if (status == TextToSpeech.SUCCESS && voice != null && voice === tts) shout(voice)
            }, 1200L)
        }
        tts = engine
    }

    private fun shout(voice: TextToSpeech) {
        voice.language = Locale.US
        voice.setAudioAttributes(attrs)
        voice.setPitch(0.7f)
        voice.setSpeechRate(0.8f)
        voice.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId == "last") main.post { if (voice === tts) stopNow() }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {}
        })
        voice.speak("Avengers,", TextToSpeech.QUEUE_FLUSH, Bundle(), "first")
        voice.speak("Assemble!", TextToSpeech.QUEUE_ADD, Bundle(), "last")
    }

    private fun stopNow() {
        main.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        boom?.release()
        boom = null
        tts?.shutdown()
        tts = null
        vibrator?.cancel()
        oldVolume?.let {
            try {
                audio?.setStreamVolume(AudioManager.STREAM_ALARM, it, 0)
            } catch (e: SecurityException) {
                // Leave the volume as it is.
            }
        }
        oldVolume = null
    }
}

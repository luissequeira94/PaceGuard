package dev.paceguard.app.wear.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.paceguard.shared.engine.AlertSignal
import dev.paceguard.shared.model.AlertType
import dev.paceguard.shared.model.BlockType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Spotify-safe Audio Ducking Chime + TextToSpeech + Distinct Haptic Waveform Engine.
 * Plays a crisp raised-cosine PCM16 chime before speaking so watch amplifiers/earbuds
 * wake cleanly and music ducks smoothly via AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK.
 */
@Singleton
class CoachingAudioHapticEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        vm.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    private var activeFocusRequest: AudioFocusRequest? = null
    private var safetyTimeoutJob: Job? = null
    private var speakJob: Job? = null
    @Volatile private var pendingSpeech: Pair<AlertSignal, BlockType>? = null
    @Volatile private var pendingSpeechAtMs: Long = 0L
    private val chimeCache = ConcurrentHashMap<ChimeSpec, ShortArray>()

    private val focusAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val chimeAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    fun initialize() {
        if (tts != null) return
        val preferredLocale = if (Locale.getDefault().language == "en") {
            Locale.getDefault()
        } else {
            Locale.US
        }
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                engine.language = preferredLocale
                selectBestLocalVoice(engine, preferredLocale)?.let { engine.voice = it }
                engine.setSpeechRate(0.92f)
                engine.setPitch(1.02f)
                engine.setAudioAttributes(focusAudioAttributes)
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        abandonFocus()
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        abandonFocus()
                    }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        abandonFocus()
                    }
                })
                ttsReady = true
                val pending = pendingSpeech
                val ageMs = System.currentTimeMillis() - pendingSpeechAtMs
                pendingSpeech = null
                if (pending != null && ageMs in 0..5_000L) {
                    scope.launch {
                        speakWithDucking(pending.first, pending.second)
                    }
                }
            }
        }
    }

    private fun selectBestLocalVoice(engine: TextToSpeech, locale: Locale): Voice? {
        val available = runCatching { engine.voices }.getOrNull() ?: return null
        return available
            .asSequence()
            .filter { voice ->
                voice.locale?.language == locale.language && !voice.isNetworkConnectionRequired
            }
            .sortedWith(
                compareByDescending<Voice> { it.locale?.country == locale.country }
                    .thenByDescending { it.quality }
                    .thenBy { it.latency }
            )
            .firstOrNull()
    }

    fun dispatchAlert(
        signal: AlertSignal,
        blockType: BlockType,
        voiceEnabled: Boolean,
        hapticsEnabled: Boolean,
        isVoiceMuted: Boolean
    ) {
        if (hapticsEnabled) {
            vibrateForSignal(signal.type, blockType)
        }
        if (voiceEnabled && !isVoiceMuted) {
            if (ttsReady) {
                speakWithDucking(signal, blockType)
            } else {
                pendingSpeech = signal to blockType
                pendingSpeechAtMs = System.currentTimeMillis()
            }
        }
    }

    fun vibrateForSignal(type: AlertType, blockType: BlockType) {
        val effect = when (type) {
            AlertType.INTERVAL_TRANSITION -> {
                if (blockType == BlockType.RUN || blockType == BlockType.WARMUP) {
                    // 2 crisp ascending pulses for Run block start
                    VibrationEffect.createWaveform(longArrayOf(0, 70, 80, 140), intArrayOf(0, 160, 0, 255), -1)
                } else {
                    // 1 long + 1 short descending pulse for Walk/Recovery/Cooldown start
                    VibrationEffect.createWaveform(longArrayOf(0, 260, 100, 80), intArrayOf(0, 220, 0, 130), -1)
                }
            }
            AlertType.PACE_TOO_FAST -> {
                // 3 rapid sharp taps ("Brake")
                VibrationEffect.createWaveform(longArrayOf(0, 60, 60, 60, 60, 60), intArrayOf(0, 255, 0, 255, 0, 255), -1)
            }
            AlertType.HR_CEILING_BREACH -> {
                // 2 heavy sustained pulses
                VibrationEffect.createWaveform(longArrayOf(0, 320, 140, 320), intArrayOf(0, 255, 0, 255), -1)
            }
            AlertType.PACE_TOO_SLOW, AlertType.CADENCE_LOW -> {
                VibrationEffect.createWaveform(longArrayOf(0, 110, 90, 110), intArrayOf(0, 180, 0, 180), -1)
            }
        }
        runCatching { vibrator.vibrate(effect) }
    }

    private fun speakWithDucking(signal: AlertSignal, blockType: BlockType) {
        val engine = tts ?: return
        speakJob?.cancel()
        abandonFocus()

        val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(focusAudioAttributes)
            .setAcceptsDelayedFocusGain(false)
            .build()

        val granted = audioManager.requestAudioFocus(focusRequest)
        if (granted == AudioManager.AUDIOFOCUS_REQUEST_GRANTED ||
            granted == AudioManager.AUDIOFOCUS_REQUEST_DELAYED
        ) {
            activeFocusRequest = focusRequest
        }

        speakJob = scope.launch {
            withContext(Dispatchers.IO) {
                playPreSpeechChime(signal.type, blockType)
            }
            delay(80L)

            val utteranceId = UUID.randomUUID().toString()
            val ttsParams = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            }
            engine.speak(signal.voiceText, TextToSpeech.QUEUE_FLUSH, ttsParams, utteranceId)

            safetyTimeoutJob?.cancel()
            safetyTimeoutJob = scope.launch {
                delay(8_000L)
                abandonFocus()
            }
        }
    }

    private fun playPreSpeechChime(type: AlertType, blockType: BlockType) {
        val spec = when (type) {
            AlertType.INTERVAL_TRANSITION -> {
                if (blockType == BlockType.RUN || blockType == BlockType.WARMUP) {
                    ChimeSpec(660.0, 85, 35, 880.0, 120)
                } else {
                    ChimeSpec(784.0, 95, 35, 523.0, 130)
                }
            }
            AlertType.HR_CEILING_BREACH -> ChimeSpec(1046.0, 80, 45, 1046.0, 110)
            AlertType.PACE_TOO_FAST -> ChimeSpec(880.0, 70, 35, 698.0, 95)
            AlertType.PACE_TOO_SLOW, AlertType.CADENCE_LOW -> ChimeSpec(587.0, 75, 35, 880.0, 100)
        }

        val sampleRate = 22_050
        val pcm = chimeCache.getOrPut(spec) {
            buildTwoToneChimePcm16(
                sampleRate = sampleRate,
                freq1Hz = spec.f1,
                dur1Ms = spec.d1,
                gapMs = spec.gapMs,
                freq2Hz = spec.f2,
                dur2Ms = spec.d2
            )
        }
        val bufferSize = pcm.size * 2

        runCatching {
            val track = AudioTrack.Builder()
                .setAudioAttributes(chimeAudioAttributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            try {
                track.write(pcm, 0, pcm.size)
                track.play()
                val totalMs = (spec.d1 + spec.gapMs + spec.d2).toLong() + 25L
                Thread.sleep(totalMs)
                track.stop()
            } finally {
                track.release()
            }
        }
    }

    private fun buildTwoToneChimePcm16(
        sampleRate: Int,
        freq1Hz: Double,
        dur1Ms: Int,
        gapMs: Int,
        freq2Hz: Double,
        dur2Ms: Int
    ): ShortArray {
        val n1 = (sampleRate * dur1Ms) / 1000
        val nGap = (sampleRate * gapMs) / 1000
        val n2 = (sampleRate * dur2Ms) / 1000
        val samples = ShortArray(n1 + nGap + n2)

        writeToneWithEnvelope(samples, offset = 0, count = n1, sampleRate = sampleRate, freqHz = freq1Hz)
        writeToneWithEnvelope(samples, offset = n1 + nGap, count = n2, sampleRate = sampleRate, freqHz = freq2Hz)
        return samples
    }

    private fun writeToneWithEnvelope(
        out: ShortArray,
        offset: Int,
        count: Int,
        sampleRate: Int,
        freqHz: Double
    ) {
        val fadeSamples = ((sampleRate * 8) / 1000).coerceAtLeast(1) // 8ms raised-cosine edge
        val maxAmp = Short.MAX_VALUE * 0.85
        for (i in 0 until count) {
            val env = when {
                i < fadeSamples -> 0.5 * (1.0 - cos(PI * i / fadeSamples))
                i >= count - fadeSamples -> 0.5 * (1.0 - cos(PI * (count - 1 - i) / fadeSamples))
                else -> 1.0
            }
            val sample = sin(2.0 * PI * freqHz * i / sampleRate) * env * maxAmp
            out[offset + i] = sample.roundToInt().toShort()
        }
    }

    private data class ChimeSpec(
        val f1: Double,
        val d1: Int,
        val gapMs: Int,
        val f2: Double,
        val d2: Int
    )

    private fun abandonFocus() {
        safetyTimeoutJob?.cancel()
        activeFocusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
            activeFocusRequest = null
        }
    }

    fun shutdown() {
        speakJob?.cancel()
        pendingSpeech = null
        abandonFocus()
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
        scope.cancel()
    }
}

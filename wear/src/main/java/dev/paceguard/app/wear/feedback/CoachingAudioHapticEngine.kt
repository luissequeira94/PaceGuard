package dev.paceguard.app.wear.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Spotify-safe Audio Ducking TextToSpeech + Distinct Haptic Waveform Engine.
 * Requests AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK right before speaking and abandons
 * focus in UtteranceProgressListener.onDone/onError so music smoothly ducks and recovers.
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
    private var ttsReady = false
    private var activeFocusRequest: AudioFocusRequest? = null
    private var safetyTimeoutJob: Job? = null

    private val focusAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    fun initialize() {
        if (tts != null) return
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                tts?.setAudioAttributes(focusAudioAttributes)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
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
            }
        }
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
        if (voiceEnabled && !isVoiceMuted && ttsReady) {
            speakWithDucking(signal.voiceText)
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

    private fun speakWithDucking(text: String) {
        val engine = tts ?: return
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

        val utteranceId = UUID.randomUUID().toString()
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)

        safetyTimeoutJob?.cancel()
        safetyTimeoutJob = scope.launch {
            delay(8_000L)
            abandonFocus()
        }
    }

    private fun abandonFocus() {
        safetyTimeoutJob?.cancel()
        activeFocusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
            activeFocusRequest = null
        }
    }

    fun shutdown() {
        abandonFocus()
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
        scope.cancel()
    }
}

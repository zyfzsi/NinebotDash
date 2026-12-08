package com.zyfzsi.ninebotdash.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import kotlin.math.max

/** Local Android TTS coach for turn-by-turn cycling guidance. */
class NavigationVoiceCoach(context: Context) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val tts = TextToSpeech(appContext, this)
    private var ready = false
    private var enabled = false
    private var focusRequest: AudioFocusRequest? = null
    private var lastManeuver = ""
    private var lastDistance = Double.POSITIVE_INFINITY
    private var spokenTurnThresholds = mutableSetOf<Int>()
    private var lastStatus = ""
    private var lastSpokenKey = ""
    private var lastSpokenAtMs = 0L
    private var voiceVolume = 0.8f

    private val thresholds = intArrayOf(300, 150, 50)

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        ready = true
        tts.language = Locale.SIMPLIFIED_CHINESE
        tts.setSpeechRate(1.02f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) { mainHandler.post { abandonAudioFocus() } }
            override fun onError(utteranceId: String?) { mainHandler.post { abandonAudioFocus() } }
        })
    }

    fun start() {
        enabled = true
        reset()
    }

    fun stop() {
        enabled = false
        mainHandler.post {
            tts.stop()
            abandonAudioFocus()
        }
        reset()
    }

    fun shutdown() {
        enabled = false
        mainHandler.post {
            tts.stop()
            tts.shutdown()
            abandonAudioFocus()
        }
    }

    fun reset() {
        lastManeuver = ""
        lastDistance = Double.POSITIVE_INFINITY
        spokenTurnThresholds.clear()
        lastStatus = ""
        lastSpokenKey = ""
        lastSpokenAtMs = 0L
    }

    fun onNavigationUpdate(
        status: String,
        maneuver: String,
        instruction: String,
        nextTurnDistanceMeters: Double,
        destinationName: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (!enabled || !ready) return
        val distance = if (nextTurnDistanceMeters.isFinite()) max(0.0, nextTurnDistanceMeters) else 0.0
        if (status == "ARRIVED") {
            speak("已到达${destinationName.ifBlank { "目的地" }}", "arrived", nowMs, 1500L)
            return
        }
        if (status == "REROUTING") {
            speak("已偏航，正在重新规划路线", "rerouting", nowMs, 8000L)
            lastStatus = status
            return
        }
        if (status != "NAVIGATING") {
            lastStatus = status
            return
        }

        val maneuverChanged = maneuver != lastManeuver
        if (maneuverChanged) spokenTurnThresholds.clear()
        for (threshold in thresholds) {
            val crossed = lastDistance > threshold && distance <= threshold && threshold !in spokenTurnThresholds
            if (crossed) {
                val key = "$threshold:$maneuver"
                val text = if (threshold >= 100) {
                    "前方${(distance / 10.0).toInt() * 10}米${maneuverText(maneuver)}"
                } else {
                    "前方${distance.toInt()}米${maneuverText(maneuver)}"
                }
                spokenTurnThresholds.add(threshold)
                speak(text, key, nowMs, 1200L)
                break
            }
        }
        if (instruction.isNotBlank() && maneuverChanged && lastStatus == "PLANNING") {
            speak("开始导航，${instruction.take(36)}", "start:$maneuver", nowMs, 1500L)
        }
        lastManeuver = maneuver
        lastDistance = distance
        lastStatus = status
    }

    private fun maneuverText(raw: String): String = when (raw) {
        "LEFT" -> "左转"
        "RIGHT" -> "右转"
        "SLIGHT_LEFT" -> "左前方"
        "SLIGHT_RIGHT" -> "右前方"
        "SHARP_LEFT" -> "向左后转"
        "SHARP_RIGHT" -> "向右后转"
        "U_TURN" -> "掉头"
        "ROUNDABOUT" -> "进入环岛"
        "ARRIVE" -> "到达目的地"
        else -> "直行"
    }

    private fun speak(text: String, key: String, nowMs: Long, cooldownMs: Long) {
        if (text.isBlank() || (key == lastSpokenKey && nowMs - lastSpokenAtMs < cooldownMs)) return
        lastSpokenKey = key
        lastSpokenAtMs = nowMs
        mainHandler.post {
            if (!enabled || !ready || !requestAudioFocus()) return@post
            val params = android.os.Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC.toString())
                // Keep the app setting as a relative multiplier; the phone volume keys
                // continue to control the system media stream.
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, voiceVolume)
            }
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, "ninebot-nav-$nowMs")
        }
    }

    private fun requestAudioFocus(): Boolean {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { }
            .build()
        focusRequest = request
        return audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
    }
}

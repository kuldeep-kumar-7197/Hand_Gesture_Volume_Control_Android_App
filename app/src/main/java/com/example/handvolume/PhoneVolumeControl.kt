package com.example.handvolume

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import kotlin.math.roundToInt

class PhoneVolumeControl(context: Context) {

    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val stream = AudioManager.STREAM_MUSIC
    private var lastAction = 0L

    // Same gesture thresholds and cooldown as Volume_Control.py.
    fun processDistance(dist: Float): String {
        val currentTime = SystemClock.elapsedRealtime()
        val direction = when {
            dist > 100f -> 1
            dist < 40f -> -1
            else -> 0
        }

        if (audioManager.isVolumeFixed) return "Fixed volume device"

        val current = audioManager.getStreamVolume(stream)
        val max = audioManager.getStreamMaxVolume(stream)
        val min = if (Build.VERSION.SDK_INT >= 28) {
            audioManager.getStreamMinVolume(stream)
        } else 0

        if (direction != 0 && currentTime - lastAction >= 200L) {
            val next = (current + direction).coerceIn(min, max)
            if (next != current) {
                try {
                    audioManager.setStreamVolume(stream, next, 0)
                } catch (_: SecurityException) {
                    return "Volume control restricted by Android"
                }
            }
            lastAction = currentTime
        }

        return when (direction) {
            1 -> if (audioManager.getStreamVolume(stream) >= max) "Maximum volume" else "Volume Up"
            -1 -> if (audioManager.getStreamVolume(stream) <= min) "Minimum volume" else "Volume Down"
            else -> "Volume Unchanged"
        }
    }

    fun volumePercent(): Int {
        val max = audioManager.getStreamMaxVolume(stream)
        return if (max > 0) {
            (100f * audioManager.getStreamVolume(stream) / max).roundToInt()
        } else 0
    }
}

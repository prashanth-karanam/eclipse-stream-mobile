package com.eclipsestream.mobile.ui.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * Vertical swipes on the player: left half changes screen brightness,
 * right half changes media volume. Taps still go to the video.
 */
class PlayerGestureController(
    private val activity: Activity,
    private val onHud: (label: String, percent: Float) -> Unit,
    private val onHudHide: () -> Unit,
) : View.OnTouchListener {
    private val audio = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var startY = 0f
    private var startValue = 0f
    private var dragging = false
    private var leftSide = true

    override fun onTouch(view: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startY = event.rawY
                dragging = false
                leftSide = event.x < view.width / 2f
            }

            MotionEvent.ACTION_MOVE -> {
                val dy = startY - event.rawY
                val slop = 14f * view.resources.displayMetrics.density
                if (!dragging && abs(dy) > slop) {
                    dragging = true
                    startValue = if (leftSide) readBrightness() else readVolume()
                }
                if (dragging) {
                    val fraction = dy / view.height.coerceAtLeast(1)
                    val next = (startValue + fraction).coerceIn(0f, 1f)
                    if (leftSide) applyBrightness(next) else applyVolume(next)
                    onHud(if (leftSide) "Brightness" else "Volume", next)
                    return true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    dragging = false
                    onHudHide()
                    return true
                }
            }
        }
        return false
    }

    private fun readBrightness(): Float {
        val current = activity.window.attributes.screenBrightness
        if (current >= 0f) return current
        val system = try {
            Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        } catch (_: Exception) {
            128
        }
        return (system / 255f).coerceIn(0.02f, 1f)
    }

    private fun applyBrightness(value: Float) {
        val params = activity.window.attributes
        params.screenBrightness = value.coerceIn(0.02f, 1f)
        activity.window.attributes = params
    }

    private fun readVolume(): Float {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    private fun applyVolume(value: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val index = (value * max).toInt().coerceIn(0, max)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
    }
}

package com.teamrizz.campuswhellie

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.runtime.withFrameNanos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Animated eyes. Everything drawn comes from the smooth "current" values below; the
 * "target" values are set by the AI (emotion, gaze) and by idle behaviour (blinks, wandering).
 * One frame loop (run()) eases the current values toward the targets, so motion never jumps.
 */
class EyeState {
    // current (read by the canvas)
    var gx by mutableFloatStateOf(0f)
    var gy by mutableFloatStateOf(0f)
    var open by mutableFloatStateOf(1f)
    var tilt by mutableFloatStateOf(0f)      // + angry, - sad
    var lidTop by mutableFloatStateOf(0f)    // 0..1 upper lid coverage
    var happy by mutableFloatStateOf(0f)     // 0..1 lower lid pushed up (smile)
    var scale by mutableFloatStateOf(1f)
    var alpha by mutableFloatStateOf(1f)
    var bob by mutableFloatStateOf(0f)
    var mouth by mutableFloatStateOf(0f)     // 0..1 how far the mouth is open

    @Volatile var speaking = false
    @Volatile var listening = false

    // targets
    private var tGx = 0f
    private var tGy = 0f
    private var tOpen = 1f
    private var tTilt = 0f
    private var tLid = 0f
    private var tHappy = 0f
    private var tScale = 1f
    private var tAlpha = 1f

    private var openBase = 1f
    private var emotion = "neutral"
    private var emotionUntilMs = 0L
    private var gazeHoldUntilMs = 0L
    private var blinkStartMs = -1L
    private var nowMs = 0L

    fun setEmotion(name: String, holdMs: Long = 9000L) {
        emotion = name.lowercase()
        emotionUntilMs = nowMs + holdMs
        applyEmotion()
    }

    private fun applyEmotion() {
        when (emotion) {
            "happy" -> set(0.92f, 0f, 0.05f, 0.55f, 1.03f)
            "excited" -> set(1.0f, -0.1f, 0f, 0.4f, 1.15f)
            "sad" -> set(0.85f, -0.7f, 0.22f, 0f, 0.97f)
            "angry" -> set(0.9f, 0.75f, 0.22f, 0f, 1.0f)
            "surprised" -> set(1.12f, 0f, 0f, 0f, 1.25f)
            "sleepy" -> set(0.35f, 0f, 0.25f, 0f, 0.98f)
            "thinking" -> {
                set(0.8f, 0.2f, 0.08f, 0f, 1.0f)
                lookAt(-0.55f, -0.6f, 5000L)
            }
            "love" -> set(0.8f, -0.15f, 0.05f, 0.6f, 1.12f)
            "curious" -> set(1.0f, -0.2f, 0f, 0f, 1.1f)
            else -> set(1.0f, 0f, 0f, 0f, 1.0f)
        }
    }

    private fun set(o: Float, tilt: Float, lid: Float, happy: Float, scale: Float) {
        tOpen = o; tTilt = tilt; tLid = lid; tHappy = happy; tScale = scale
    }

    fun lookAt(x: Float, y: Float, holdMs: Long = 4000L) {
        tGx = x.coerceIn(-1f, 1f)
        tGy = y.coerceIn(-1f, 1f)
        gazeHoldUntilMs = nowMs + holdMs
    }

    fun fadeOut() { tAlpha = 0f }
    fun fadeIn() { tAlpha = 1f }

    private fun ease(cur: Float, target: Float, k: Float, dt: Float): Float =
        cur + (target - cur) * (1f - exp(-k * dt))

    suspend fun run() {
        var last = withFrameNanos { it }
        nowMs = last / 1_000_000L
        var nextBlink = nowMs + 2500L
        var nextSaccade = nowMs + 1500L
        while (true) {
            val t = withFrameNanos { it }
            val dt = ((t - last) / 1_000_000_000f).coerceIn(0.001f, 0.1f)
            last = t
            nowMs = t / 1_000_000L

            if (nowMs >= nextBlink) {
                blinkStartMs = nowMs
                nextBlink = nowMs + if (Random.nextInt(5) == 0) 380L else Random.nextLong(2200L, 5600L)
            }
            if (nowMs > gazeHoldUntilMs && nowMs >= nextSaccade) {
                tGx = Random.nextFloat() * 0.5f - 0.25f
                tGy = Random.nextFloat() * 0.3f - 0.15f
                nextSaccade = nowMs + Random.nextLong(1200L, 3300L)
            }
            if (emotion != "neutral" && nowMs > emotionUntilMs) {
                emotion = "neutral"
                applyEmotion()
            }

            gx = ease(gx, tGx, 9f, dt)
            gy = ease(gy, tGy, 9f, dt)
            openBase = ease(openBase, tOpen, 14f, dt)
            tilt = ease(tilt, tTilt, 10f, dt)
            lidTop = ease(lidTop, tLid, 10f, dt)
            happy = ease(happy, tHappy, 10f, dt)
            val listenBoost = if (listening) 1.06f else 1f
            scale = ease(scale, tScale * listenBoost, 10f, dt)
            alpha = ease(alpha, tAlpha, 8f, dt)
            bob = if (speaking) sin(nowMs / 1000f * 10f) * 0.012f else ease(bob, 0f, 8f, dt)

            val talk = if (speaking) 0.25f + 0.75f * kotlin.math.abs(sin(nowMs / 90f) * sin(nowMs / 230f)) else 0f
            mouth = ease(mouth, talk, 25f, dt)

            val p = if (blinkStartMs < 0) 1f else (nowMs - blinkStartMs) / 190f
            val blink = when {
                p >= 1f -> 1f
                p < 0.4f -> 1f - p / 0.4f
                else -> (p - 0.4f) / 0.6f
            }
            open = openBase * blink
        }
    }
}

private val EyeTop = Color(0xFF7FF0FF)
private val EyeBottom = Color(0xFF18B8E0)

@Composable
fun EyesCanvas(state: EyeState, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val eyeW = min(w * 0.19f, h * 0.40f) * state.scale
        val eyeH = eyeW * 1.35f
        val gap = eyeW * 0.85f
        val cx = w / 2f + state.gx * w * 0.06f
        val cy = h / 2f + state.gy * h * 0.12f + state.bob * h
        val hh = (eyeH * state.open).coerceAtLeast(5f)
        val y0 = cy - hh / 2f
        val radius = min(eyeW * 0.42f, hh / 2f)
        val a = state.alpha.coerceIn(0f, 1f)
        val brush = Brush.verticalGradient(
            colors = listOf(EyeTop.copy(alpha = a), EyeBottom.copy(alpha = a)),
            startY = y0,
            endY = y0 + hh,
        )
        if (state.mouth > 0.02f) {
            val mw = eyeW * (0.9f - 0.25f * state.mouth)
            val mh = eyeW * (0.06f + 0.22f * state.mouth)
            drawRoundRect(
                color = EyeBottom.copy(alpha = a),
                topLeft = Offset(cx - mw / 2f, cy + eyeH * 0.66f - mh / 2f),
                size = Size(mw, mh),
                cornerRadius = CornerRadius(mh / 2f, mh / 2f),
            )
        }
        for (i in 0..1) {
            val x0 = if (i == 0) cx - gap / 2f - eyeW else cx + gap / 2f
            val cover = state.lidTop * hh
            val slant = state.tilt * hh * 0.45f
            val coverLeft = if (i == 0) cover - slant else cover + slant
            val coverRight = if (i == 0) cover + slant else cover - slant
            val topLid = Path().apply {
                moveTo(x0 - 4f, y0 - 4f)
                lineTo(x0 + eyeW + 4f, y0 - 4f)
                lineTo(x0 + eyeW + 4f, y0 + coverRight)
                lineTo(x0 - 4f, y0 + coverLeft)
                close()
            }
            val smileH = hh * 0.9f
            val smileTop = y0 + hh * (1f - state.happy)
            val smile = Path().apply {
                if (state.happy > 0.01f) {
                    addOval(
                        Rect(
                            x0 - eyeW * 0.2f, smileTop,
                            x0 + eyeW * 1.2f, smileTop + smileH * 2f,
                        )
                    )
                }
            }
            clipPath(topLid, clipOp = ClipOp.Difference) {
                clipPath(smile, clipOp = ClipOp.Difference) {
                    drawRoundRect(
                        brush = brush,
                        topLeft = Offset(x0, y0),
                        size = Size(eyeW, hh),
                        cornerRadius = CornerRadius(radius, radius),
                    )
                    if (hh > eyeH * 0.45f) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.85f * a),
                            radius = eyeW * 0.09f,
                            center = Offset(x0 + eyeW * 0.3f, y0 + hh * 0.24f),
                        )
                    }
                }
            }
        }
    }
}

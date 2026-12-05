package com.winteros.engine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.Choreographer
import android.view.View
import com.winteros.settings.WindDirection
import com.winteros.settings.WinterMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Transparent snow renderer used both by the overlay window and by the in-app preview.
 *
 * Design notes:
 *  - Flakes live in a fixed pool of primitive arrays (structure-of-arrays). Nothing is
 *    allocated per frame, so the garbage collector never causes stutter.
 *  - The simulation is time-based (delta time), so speed is identical at 24, 30 or 60 FPS.
 *  - Frames are scheduled with [Choreographer] and only while [start] is active. When
 *    stopped there is no timer, no callback and no CPU use at all.
 *  - Density changes only fade flakes in/out; nothing jumps when a slider moves.
 *  - Depth: every flake has a depth 0 (far) .. 1 (near) that scales size, speed, opacity
 *    and wind parallax. Far flakes are drawn first, near flakes on top.
 */
class SnowView(context: Context) : View(context) {

    private val sprites = SnowSprites()
    private val spritePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint()
    private val dst = RectF()
    private val matrix = Matrix()
    private val rng = java.util.Random()
    private val choreographer: Choreographer = Choreographer.getInstance()
    private val frameCallback = Choreographer.FrameCallback { onFrame(it) }

    // ---- flake pool (structure of arrays) ----
    private val px = FloatArray(MAX_FLAKES)
    private val py = FloatArray(MAX_FLAKES)
    private val velX = FloatArray(MAX_FLAKES)      // last computed velocity, used by streaks
    private val velY = FloatArray(MAX_FLAKES)
    private val fallBase = FloatArray(MAX_FLAKES)  // px/s before the user speed factor
    private val size = FloatArray(MAX_FLAKES)      // diameter in px
    private val alpha = FloatArray(MAX_FLAKES)
    private val phase = FloatArray(MAX_FLAKES)
    private val phaseSpeed = FloatArray(MAX_FLAKES)
    private val swayAmp = FloatArray(MAX_FLAKES)   // px/s
    private val drift = FloatArray(MAX_FLAKES)     // px/s
    private val depth = FloatArray(MAX_FLAKES)
    private val spin = FloatArray(MAX_FLAKES)
    private val rot = FloatArray(MAX_FLAKES)
    private val fade = FloatArray(MAX_FLAKES)
    private val twinkle = FloatArray(MAX_FLAKES)
    private val shape = IntArray(MAX_FLAKES)
    private val tint = IntArray(MAX_FLAKES)

    // ---- state ----
    private var cfg = SnowConfig()
    private val unit = resources.displayMetrics.density
    private var viewW = 0f
    private var viewH = 0f
    private var activeCount = 0
    private var qualityScale = 1f
    private var speedFactor = 1f
    private var targetSpeedFactor = 1f
    private var wind = 0f
    private var windTime = 0f
    private var time = 0f
    private var tilt = 0f
    private var tiltTarget = 0f
    private var shakeVx = 0f
    private var shakeVy = 0f
    private var hazeLevel = 0f
    private var running = false
    private var lastFrameNanos = 0L

    // automatic optimization (frame-rate monitor)
    private var monitorStart = 0L
    private var monitorFrames = 0
    private var goodWindows = 0

    private val vignettePaint = Paint()

    init {
        isClickable = false
        isFocusable = false
        targetSpeedFactor = speedFactorFor(cfg.speed)
        speedFactor = targetSpeedFactor
    }

    // ------------------------------------------------------------------ public API

    /** Applies new settings. Cheap; safe to call on every slider movement. */
    fun applyConfig(newConfig: SnowConfig) {
        val modeChanged = newConfig.mode != cfg.mode
        cfg = newConfig
        targetSpeedFactor = speedFactorFor(newConfig.speed)
        if (!newConfig.autoOptimize && qualityScale != 1f) qualityScale = 1f
        if (modeChanged) {
            rerollAll()
            updateBackdrop()
        }
        updateActiveCount()
        invalidate()
    }

    /** Starts the animation loop. Idempotent. */
    fun start() {
        if (running) return
        running = true
        lastFrameNanos = 0L
        monitorStart = 0L
        monitorFrames = 0
        goodWindows = 0
        choreographer.postFrameCallback(frameCallback)
    }

    /** Stops the animation loop completely (no pending callbacks remain). Idempotent. */
    fun stop() {
        if (!running) return
        running = false
        choreographer.removeFrameCallback(frameCallback)
    }

    /** Stops and frees the sprite bitmaps. The view must not be used afterwards. */
    fun release() {
        stop()
        sprites.release()
    }

    /** Gravity-like push from device tilt, -1 (left) .. 1 (right). */
    fun setTilt(value: Float) {
        tiltTarget = value.coerceIn(-1f, 1f)
    }

    /** One-off swirl from a shake. [strength] 0..1, direction components -1..1 (screen space, y down). */
    fun addShake(strength: Float, dirX: Float, dirY: Float) {
        val s = strength.coerceIn(0f, 1f)
        shakeVx = (shakeVx + dirX * s * 170f * unit).coerceIn(-260f * unit, 260f * unit)
        shakeVy = (shakeVy + dirY * s * 110f * unit).coerceIn(-170f * unit, 170f * unit)
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        viewW = w.toFloat()
        viewH = h.toFloat()
        updateBackdrop()
        updateActiveCount()
    }

    // ------------------------------------------------------------------ frame loop

    private fun onFrame(frameTimeNanos: Long) {
        if (!running) return
        val first = lastFrameNanos == 0L
        val elapsed = if (first) 1f / 60f else (frameTimeNanos - lastFrameNanos) / 1_000_000_000f
        // Skip vsyncs that arrive too soon (e.g. 90/120 Hz panels) to cap at the target rate.
        if (!first && elapsed < MIN_STEP_SECONDS) {
            choreographer.postFrameCallback(frameCallback)
            return
        }
        lastFrameNanos = frameTimeNanos
        if (viewW > 0f && viewH > 0f) {
            step(elapsed.coerceIn(0.001f, 0.05f))
            invalidate()
        }
        monitor(frameTimeNanos)
        val interval = cfg.targetFrameIntervalMs
        if (interval <= 17) {
            choreographer.postFrameCallback(frameCallback)
        } else {
            // Wake up shortly before the wanted slot instead of on every vsync.
            choreographer.postFrameCallbackDelayed(frameCallback, (interval - 10).toLong())
        }
    }

    /** Lowers/raises the flake count when the device cannot keep up (Automatic optimization). */
    private fun monitor(now: Long) {
        if (!cfg.autoOptimize) return
        if (monitorStart == 0L) {
            monitorStart = now
            monitorFrames = 0
            return
        }
        monitorFrames++
        val span = now - monitorStart
        if (span < 1_500_000_000L) return
        val fps = monitorFrames * 1_000_000_000f / span
        val target = 1000f / max(cfg.targetFrameIntervalMs, 16)
        val ratio = fps / target
        if (ratio < 0.8f) {
            goodWindows = 0
            if (qualityScale > 0.45f) {
                qualityScale = max(0.45f, qualityScale * 0.8f)
                updateActiveCount()
            }
        } else if (ratio > 0.95f) {
            if (++goodWindows >= 6 && qualityScale < 1f) {
                goodWindows = 0
                qualityScale = min(1f, qualityScale * 1.12f)
                updateActiveCount()
            }
        } else {
            goodWindows = 0
        }
        monitorStart = now
        monitorFrames = 0
    }

    // ------------------------------------------------------------------ simulation

    private fun step(dt: Float) {
        time += dt
        windTime += dt
        val mode = cfg.mode

        speedFactor += (targetSpeedFactor - speedFactor) * min(1f, dt * 4f)

        // Wind: direction * strength, with slow gusts. VARIABLE swings both ways.
        val dirFactor = when (cfg.windDirection) {
            WindDirection.LEFT -> -1f
            WindDirection.RIGHT -> 1f
            WindDirection.VARIABLE ->
                (sin(windTime * 0.31f) * 0.8f + sin(windTime * 0.113f + 1.3f) * 0.35f).coerceIn(-1f, 1f)
        }
        val intensity = cfg.windIntensity / 100f
        val modeWind = when (mode) {
            WinterMode.SOFT -> 0.45f
            WinterMode.BLIZZARD -> 1.5f
            WinterMode.NIGHT -> 0.8f
            WinterMode.MAGICAL -> 0.6f
            WinterMode.CLASSIC -> 1f
        }
        val baseWind = if (mode == WinterMode.BLIZZARD) 70f * unit else 0f
        val gustAmount = if (mode == WinterMode.BLIZZARD) 0.35f else 0.12f
        val gust = 1f + gustAmount * sin(windTime * 1.1f) * sin(windTime * 0.37f + 0.5f)
        val windTarget = dirFactor * (intensity * 150f * unit * modeWind + baseWind) * gust
        wind += (windTarget - wind) * min(1f, dt * 1.6f)
        hazeLevel = 0.5f + 0.5f * sin(windTime * 0.9f)

        tilt += (tiltTarget - tilt) * min(1f, dt * 5f)
        val tiltPush = tilt * 110f * unit
        val shakeDecayX = exp(-dt * 2.2f)
        val shakeDecayY = exp(-dt * 2.4f)
        shakeVx *= shakeDecayX
        shakeVy *= shakeDecayY

        val fadeStep = dt * 1.6f
        for (i in 0 until MAX_FLAKES) {
            var f = fade[i]
            if (i < activeCount) {
                if (f < 1f) {
                    if (f <= 0f) spawn(i, anywhere = true)   // wake up with fresh attributes
                    f = min(1f, f + fadeStep)
                }
            } else if (f > 0f) {
                f = max(0f, f - fadeStep)
            }
            fade[i] = f
            if (f <= 0f) continue

            val d = depth[i]
            phase[i] += phaseSpeed[i] * dt
            val sway = sin(phase[i]) * swayAmp[i]
            val parallax = 0.35f + 0.65f * d
            val vx = wind * parallax + tiltPush * (0.5f + 0.5f * d) + drift[i] + sway +
                shakeVx * (0.4f + 0.6f * d)
            val baseFall = fallBase[i] * speedFactor
            var vy = baseFall + shakeVy * (0.4f + 0.6f * d)
            if (mode == WinterMode.MAGICAL) vy += cos(phase[i] * 0.7f) * swayAmp[i] * 0.35f
            if (vy < baseFall * 0.2f) vy = baseFall * 0.2f   // snow never really floats upward

            velX[i] = vx
            velY[i] = vy
            px[i] += vx * dt
            py[i] += vy * dt
            rot[i] += spin[i] * dt

            if (py[i] - size[i] > viewH) {
                respawnAtTop(i)
            } else {
                // wrap sideways: flakes leaving one edge re-enter from the other
                val margin = size[i] + 20f * unit
                if (px[i] > viewW + margin) px[i] -= viewW + 2f * margin
                else if (px[i] < -margin) px[i] += viewW + 2f * margin
            }
        }
    }

    private fun respawnAtTop(i: Int) {
        spawn(i, anywhere = false)
        // Under strong wind, start flakes up-wind so the whole screen stays evenly covered.
        val slope = abs(wind) / (fallBase[i] * speedFactor + 1f)
        val span = min(slope * viewH, viewW * 2f)
        val r = rng.nextFloat() * (viewW + span)
        px[i] = if (wind > 0f) r - span else r
    }

    /** Re-rolls every attribute of flake [i] for the current mode. */
    private fun spawn(i: Int, anywhere: Boolean, keepPosition: Boolean = false) {
        val mode = cfg.mode
        val d = rng.nextDouble().pow(1.4).toFloat()   // more far flakes than near ones
        depth[i] = d
        val r = rng.nextFloat()
        val crystalsOk = cfg.allowCrystals && qualityScale > 0.7f

        var s: Int = SnowSprites.DOT
        var sizeDp = 4f
        var fall = 60f
        var sway = 8f
        var speedOfPhase = 1f
        var alphaMul = 1f
        when (mode) {
            WinterMode.CLASSIC -> {
                s = when {
                    d > 0.62f && crystalsOk && r < 0.4f -> pickCrystal()
                    d > 0.35f && r < 0.4f -> SnowSprites.SOFT
                    else -> SnowSprites.DOT
                }
                sizeDp = lerp(2.2f, 7f, d); fall = 62f; sway = 10f; speedOfPhase = 1f; alphaMul = 0.95f
            }
            WinterMode.SOFT -> {
                s = SnowSprites.SOFT
                sizeDp = lerp(5f, 13f, d); fall = 34f; sway = 6f; speedOfPhase = 0.6f; alphaMul = 0.6f
            }
            WinterMode.BLIZZARD -> {
                sizeDp = lerp(1.2f, 3.2f, d); fall = 150f; sway = 4f; speedOfPhase = 1.6f; alphaMul = 0.85f
            }
            WinterMode.NIGHT -> {
                s = when {
                    d > 0.7f && crystalsOk && r < 0.15f -> SnowSprites.HEX
                    r < 0.4f -> SnowSprites.SOFT
                    else -> SnowSprites.DOT
                }
                sizeDp = lerp(2f, 5.5f, d); fall = 42f; sway = 6f; speedOfPhase = 0.8f; alphaMul = 0.65f
            }
            WinterMode.MAGICAL -> {
                s = when {
                    r < 0.35f -> SnowSprites.SPARKLE
                    r < 0.7f -> SnowSprites.SOFT
                    else -> SnowSprites.DOT
                }
                sizeDp = lerp(3f, 9f, d); fall = 30f; sway = 16f; speedOfPhase = 0.8f; alphaMul = 0.9f
            }
        }
        sizeDp *= 0.8f + 0.4f * rng.nextFloat()
        if (SnowSprites.isRotating(s)) sizeDp *= if (s == SnowSprites.SPARKLE) 2.2f else 2.0f

        shape[i] = s
        size[i] = sizeDp * unit
        fallBase[i] = fall * lerp(0.55f, 1.35f, d) * (0.85f + 0.3f * rng.nextFloat()) * unit
        swayAmp[i] = sway * (0.4f + 0.9f * rng.nextFloat()) * unit
        phaseSpeed[i] = (0.7f + 1.3f * rng.nextFloat()) * speedOfPhase
        phase[i] = rng.nextFloat() * TWO_PI
        drift[i] = if (mode == WinterMode.BLIZZARD) 0f else (rng.nextFloat() - 0.5f) * 8f * unit
        alpha[i] = lerp(0.35f, 1f, d) * (0.75f + 0.25f * rng.nextFloat()) * alphaMul
        spin[i] = (rng.nextFloat() - 0.5f) * (if (s == SnowSprites.SPARKLE) 2.4f else 1.4f)
        rot[i] = rng.nextFloat() * TWO_PI
        twinkle[i] = 1.5f + 2.5f * rng.nextFloat()
        tint[i] = rng.nextInt(MAGIC_COLORS.size)

        if (!keepPosition) {
            px[i] = rng.nextFloat() * viewW
            py[i] = if (anywhere) rng.nextFloat() * viewH else -(size[i] + rng.nextFloat() * viewH * 0.12f)
        }
    }

    private fun pickCrystal(): Int = when (rng.nextInt(3)) {
        0 -> SnowSprites.CRYSTAL_A
        1 -> SnowSprites.CRYSTAL_B
        else -> SnowSprites.HEX
    }

    private fun rerollAll() {
        for (i in 0 until MAX_FLAKES) spawn(i, anywhere = false, keepPosition = true)
    }

    private fun updateActiveCount() {
        if (viewW <= 0f || viewH <= 0f) {
            activeCount = 0
            return
        }
        // Scale with screen area so the small preview does not look as crowded as a phone.
        val areaDp2 = (viewW * viewH) / (unit * unit)
        val areaScale = (areaDp2 / REFERENCE_AREA_DP2).coerceIn(0.3f, 1.6f)
        val base = 12f + cfg.density / 100f * 228f
        val modeMul = when (cfg.mode) {
            WinterMode.CLASSIC -> 1f
            WinterMode.SOFT -> 0.55f
            WinterMode.BLIZZARD -> 1.35f
            WinterMode.NIGHT -> 0.6f
            WinterMode.MAGICAL -> 0.7f
        }
        activeCount = (base * modeMul * areaScale * cfg.countFactor * qualityScale)
            .roundToInt().coerceIn(6, MAX_FLAKES)
    }

    private fun updateBackdrop() {
        if (viewW <= 0f || viewH <= 0f) return
        if (cfg.mode == WinterMode.NIGHT) {
            vignettePaint.shader = RadialGradient(
                viewW / 2f, viewH / 2f, hypot(viewW, viewH) / 2f,
                intArrayOf(0x1F0A1A38, 0x66040A18),
                floatArrayOf(0.15f, 1f), Shader.TileMode.CLAMP
            )
        } else {
            vignettePaint.shader = null
        }
    }

    // ------------------------------------------------------------------ drawing

    override fun onDraw(canvas: Canvas) {
        if (viewW <= 0f) return
        drawBackdrop(canvas)
        drawLayer(canvas, far = true)
        drawLayer(canvas, far = false)
    }

    private fun drawBackdrop(canvas: Canvas) {
        when (cfg.mode) {
            WinterMode.NIGHT -> canvas.drawRect(0f, 0f, viewW, viewH, vignettePaint)
            WinterMode.BLIZZARD -> if (cfg.allowExtras) {
                // A faint haze that thickens and thins with the gusts.
                fillPaint.color = argb(0.04f + 0.07f * hazeLevel, 0xE8F2FF)
                canvas.drawRect(0f, 0f, viewW, viewH, fillPaint)
            }
            else -> Unit
        }
    }

    private fun drawLayer(canvas: Canvas, far: Boolean) {
        val mode = cfg.mode
        val extras = cfg.allowExtras
        for (i in 0 until MAX_FLAKES) {
            val f = fade[i]
            if (f <= 0f) continue
            val d = depth[i]
            if ((d < 0.5f) != far) continue

            var a = alpha[i] * f
            var rgb = 0xFFFFFF
            when (mode) {
                WinterMode.CLASSIC -> rgb = 0xF4FAFF
                WinterMode.SOFT -> rgb = 0xEAF4FF
                WinterMode.BLIZZARD -> rgb = 0xFFFFFF
                WinterMode.NIGHT -> {
                    rgb = 0xC4DAFF
                    a *= 0.85f + 0.15f * sin(time * twinkle[i] + phase[i])
                }
                WinterMode.MAGICAL -> {
                    rgb = MAGIC_COLORS[tint[i]]
                    a *= 0.35f + 0.65f * (0.5f + 0.5f * sin(time * twinkle[i] + phase[i] * 2f))
                }
            }

            if (mode == WinterMode.BLIZZARD) {
                // Motion streak along the current velocity vector.
                linePaint.strokeWidth = size[i]
                linePaint.color = argb(a, rgb)
                canvas.drawLine(
                    px[i] - velX[i] * STREAK_SECONDS, py[i] - velY[i] * STREAK_SECONDS,
                    px[i], py[i], linePaint
                )
                continue
            }

            val s = shape[i]
            val bmp = sprites.get(s) ?: continue
            val half = size[i] * 0.5f

            // Cosmetic extras: a pale-blue halo keeps near flakes visible on white app
            // backgrounds, and sparkles get a soft glow behind them.
            if (extras && d >= 0.5f) {
                val halo = sprites.get(SnowSprites.SOFT)
                if (halo != null) {
                    val hh = half * 1.5f
                    spritePaint.color = argb(a * 0.16f, 0x5B7FA6)
                    dst.set(px[i] - hh, py[i] - hh, px[i] + hh, py[i] + hh)
                    canvas.drawBitmap(halo, null, dst, spritePaint)
                }
            }
            if (extras && s == SnowSprites.SPARKLE) {
                val glow = sprites.get(SnowSprites.GLOW)
                if (glow != null) {
                    val gh = half * 1.9f
                    spritePaint.color = argb(a * 0.55f, rgb)
                    dst.set(px[i] - gh, py[i] - gh, px[i] + gh, py[i] + gh)
                    canvas.drawBitmap(glow, null, dst, spritePaint)
                }
            }

            spritePaint.color = argb(a, rgb)
            if (SnowSprites.isRotating(s)) {
                val k = size[i] / SnowSprites.SIZE
                matrix.reset()
                matrix.postRotate(Math.toDegrees(rot[i].toDouble()).toFloat(), SnowSprites.SIZE / 2f, SnowSprites.SIZE / 2f)
                matrix.postScale(k, k)
                matrix.postTranslate(px[i] - half, py[i] - half)
                canvas.drawBitmap(bmp, matrix, spritePaint)
            } else {
                dst.set(px[i] - half, py[i] - half, px[i] + half, py[i] + half)
                canvas.drawBitmap(bmp, null, dst, spritePaint)
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun argb(a: Float, rgb: Int): Int =
        ((a.coerceIn(0f, 1f) * 255f).toInt() shl 24) or (rgb and 0xFFFFFF)

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** 0..100 slider to a 0.4x .. 2.2x speed multiplier (exponential so the middle feels natural). */
    private fun speedFactorFor(level: Int): Float = 0.4f * 5.5f.pow(level / 100f)

    private companion object {
        const val MAX_FLAKES = 320
        const val TWO_PI = (Math.PI * 2.0).toFloat()
        const val REFERENCE_AREA_DP2 = 360f * 780f
        const val MIN_STEP_SECONDS = 0.012f
        const val STREAK_SECONDS = 0.06f
        val MAGIC_COLORS = intArrayOf(0xBFE9FF, 0xD9C8FF, 0xFFD1F0, 0xFFF0B8, 0xC4FFF0)
    }
}

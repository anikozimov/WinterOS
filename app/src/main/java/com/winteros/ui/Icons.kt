package com.winteros.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

enum class IconKind {
    SNOWFLAKE, CLOUD, WIND, MOON, SPARKLE, DENSITY, SPEED, MOTION, BOLT, BATTERY,
    GEAR, PLAY, STOP, PAUSE, BACK, BELL, LAYERS
}

/**
 * Small vector icons drawn with Canvas on a 24x24 grid. This keeps the APK free of
 * icon libraries and lets the icons follow the theme color exactly.
 */
class IconDrawable(private val kind: IconKind, color: Int) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.8f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val oval = RectF()

    var color: Int = color
        set(value) {
            field = value
            invalidateSelf()
        }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.scale(b.width() / 24f, b.height() / 24f)
        paint.color = color
        paint.alpha = (paint.alpha * (alphaValue / 255f)).toInt()
        paint.style = Paint.Style.STROKE
        when (kind) {
            IconKind.SNOWFLAKE -> snowflake(canvas)
            IconKind.CLOUD -> {
                path.reset()
                path.moveTo(7f, 18f); path.quadTo(3f, 18f, 3f, 14.5f); path.quadTo(3f, 11f, 7f, 11f)
                path.quadTo(8f, 6f, 13f, 6f); path.quadTo(18f, 6f, 18.5f, 11f)
                path.quadTo(22f, 11.5f, 21.5f, 15f); path.quadTo(21f, 18f, 18f, 18f); path.close()
                canvas.drawPath(path, paint)
            }
            IconKind.WIND -> {
                path.reset()
                path.moveTo(3f, 9f); path.lineTo(14f, 9f)
                path.quadTo(17.5f, 9f, 17.5f, 6.5f); path.quadTo(17.5f, 4f, 15f, 4f)
                path.moveTo(3f, 13f); path.lineTo(18f, 13f)
                path.quadTo(21f, 13f, 21f, 15.5f); path.quadTo(21f, 18f, 18.5f, 18f)
                path.moveTo(3f, 17f); path.lineTo(10f, 17f)
                canvas.drawPath(path, paint)
            }
            IconKind.MOON -> {
                path.reset()
                val moon = Path().apply { addCircle(12f, 12f, 8f, Path.Direction.CW) }
                val cut = Path().apply { addCircle(16f, 9f, 7f, Path.Direction.CW) }
                path.op(moon, cut, Path.Op.DIFFERENCE)
                paint.style = Paint.Style.FILL
                canvas.drawPath(path, paint)
            }
            IconKind.SPARKLE -> {
                path.reset()
                path.moveTo(12f, 3f); path.quadTo(12f, 12f, 21f, 12f); path.quadTo(12f, 12f, 12f, 21f)
                path.quadTo(12f, 12f, 3f, 12f); path.quadTo(12f, 12f, 12f, 3f); path.close()
                paint.style = Paint.Style.FILL
                canvas.drawPath(path, paint)
            }
            IconKind.DENSITY -> {
                paint.style = Paint.Style.FILL
                val xs = floatArrayOf(6f, 12f, 18f)
                val ys = floatArrayOf(6f, 12f, 18f)
                for (yi in 0..2) for (xi in 0..2) {
                    val r = if ((xi + yi) % 2 == 0) 1.9f else 1.2f
                    canvas.drawCircle(xs[xi], ys[yi], r, paint)
                }
            }
            IconKind.SPEED -> {
                oval.set(3f, 6f, 21f, 24f)
                canvas.drawArc(oval, 180f, 180f, false, paint)
                canvas.drawLine(12f, 15f, 17f, 9.5f, paint)
                paint.style = Paint.Style.FILL
                canvas.drawCircle(12f, 15f, 1.6f, paint)
            }
            IconKind.MOTION -> {
                oval.set(8f, 3f, 16f, 21f)
                canvas.drawRoundRect(oval, 2f, 2f, paint)
                path.reset()
                path.moveTo(5f, 9f); path.quadTo(3f, 12f, 5f, 15f)
                path.moveTo(19f, 9f); path.quadTo(21f, 12f, 19f, 15f)
                canvas.drawPath(path, paint)
            }
            IconKind.BOLT -> {
                path.reset()
                path.moveTo(13f, 2f); path.lineTo(5f, 13.5f); path.lineTo(11f, 13.5f)
                path.lineTo(10f, 22f); path.lineTo(19f, 9.5f); path.lineTo(13f, 9.5f); path.close()
                canvas.drawPath(path, paint)
            }
            IconKind.BATTERY -> {
                oval.set(3f, 7f, 19f, 17f)
                canvas.drawRoundRect(oval, 2.5f, 2.5f, paint)
                paint.style = Paint.Style.FILL
                oval.set(19.8f, 10f, 21.8f, 14f)
                canvas.drawRoundRect(oval, 0.8f, 0.8f, paint)
                oval.set(5.5f, 9.5f, 11f, 14.5f)
                canvas.drawRoundRect(oval, 1f, 1f, paint)
            }
            IconKind.GEAR -> {
                canvas.drawCircle(12f, 12f, 3f, paint)
                canvas.drawCircle(12f, 12f, 6.8f, paint)
                for (i in 0 until 8) {
                    canvas.save(); canvas.rotate(45f * i, 12f, 12f)
                    canvas.drawLine(12f, 2.6f, 12f, 5f, paint)
                    canvas.restore()
                }
            }
            IconKind.PLAY -> {
                path.reset()
                path.moveTo(7f, 4.5f); path.lineTo(19f, 12f); path.lineTo(7f, 19.5f); path.close()
                paint.style = Paint.Style.FILL
                canvas.drawPath(path, paint)
            }
            IconKind.STOP -> {
                oval.set(6f, 6f, 18f, 18f)
                paint.style = Paint.Style.FILL
                canvas.drawRoundRect(oval, 2.5f, 2.5f, paint)
            }
            IconKind.PAUSE -> {
                paint.style = Paint.Style.FILL
                oval.set(6.5f, 5f, 10.5f, 19f); canvas.drawRoundRect(oval, 1.4f, 1.4f, paint)
                oval.set(13.5f, 5f, 17.5f, 19f); canvas.drawRoundRect(oval, 1.4f, 1.4f, paint)
            }
            IconKind.BACK -> {
                path.reset()
                path.moveTo(19f, 12f); path.lineTo(5f, 12f)
                path.moveTo(11f, 6f); path.lineTo(5f, 12f); path.lineTo(11f, 18f)
                canvas.drawPath(path, paint)
            }
            IconKind.BELL -> {
                path.reset()
                path.moveTo(5f, 17f); path.lineTo(19f, 17f); path.lineTo(17.5f, 15f); path.lineTo(17.5f, 10.5f)
                path.cubicTo(17.5f, 7f, 15f, 5f, 12f, 5f); path.cubicTo(9f, 5f, 6.5f, 7f, 6.5f, 10.5f)
                path.lineTo(6.5f, 15f); path.close()
                canvas.drawPath(path, paint)
                canvas.drawLine(10.3f, 20f, 13.7f, 20f, paint)
            }
            IconKind.LAYERS -> {
                oval.set(3f, 5f, 17f, 17f); canvas.drawRoundRect(oval, 2f, 2f, paint)
                oval.set(7f, 9f, 21f, 21f); canvas.drawRoundRect(oval, 2f, 2f, paint)
            }
        }
        canvas.restore()
    }

    private fun snowflake(canvas: Canvas) {
        for (i in 0 until 6) {
            canvas.save(); canvas.rotate(60f * i, 12f, 12f)
            canvas.drawLine(12f, 12f, 12f, 3f, paint)
            canvas.drawLine(12f, 6.6f, 10.2f, 4.8f, paint)
            canvas.drawLine(12f, 6.6f, 13.8f, 4.8f, paint)
            canvas.restore()
        }
    }

    private var alphaValue = 255

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

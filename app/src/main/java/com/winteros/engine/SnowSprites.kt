package com.winteros.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader

/**
 * Pre-rendered flake shapes. Drawing a small bitmap is far cheaper than building
 * paths every frame. All sprites are ALPHA_8 masks (4 KB each), tinted at draw
 * time through the Paint color, so one sprite serves every color and opacity.
 */
class SnowSprites {

    private var bitmaps: Array<Bitmap?> = arrayOfNulls(COUNT)

    init {
        bitmaps[SOFT] = render { c, p ->
            p.shader = RadialGradient(
                C, C, C - 1f,
                intArrayOf(0xFFFFFFFF.toInt(), 0xB3FFFFFF.toInt(), 0x00FFFFFF),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
            )
            c.drawCircle(C, C, C, p)
        }
        bitmaps[DOT] = render { c, p ->
            p.shader = RadialGradient(
                C, C, C - 2f,
                intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0x00FFFFFF),
                floatArrayOf(0f, 0.8f, 1f), Shader.TileMode.CLAMP
            )
            c.drawCircle(C, C, C - 2f, p)
        }
        bitmaps[GLOW] = render { c, p ->
            p.shader = RadialGradient(
                C, C, C - 1f,
                intArrayOf(0xFFFFFFFF.toInt(), 0x59FFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.22f, 1f), Shader.TileMode.CLAMP
            )
            c.drawCircle(C, C, C, p)
        }
        bitmaps[CRYSTAL_A] = render { c, p ->
            stroke(p, 3.2f)
            for (i in 0 until 6) {
                c.save(); c.rotate(60f * i, C, C)
                c.drawLine(C, C, C, 4f, p)
                // two pairs of side branches give the classic dendrite look
                c.drawLine(C, 20f, C - 7f, 13f, p); c.drawLine(C, 20f, C + 7f, 13f, p)
                c.drawLine(C, 13f, C - 5f, 8f, p); c.drawLine(C, 13f, C + 5f, 8f, p)
                c.restore()
            }
        }
        bitmaps[CRYSTAL_B] = render { c, p ->
            stroke(p, 3.4f)
            for (i in 0 until 6) {
                c.save(); c.rotate(60f * i, C, C)
                c.drawLine(C, C, C, 6f, p)
                // forked tip
                c.drawLine(C, 12f, C - 5.5f, 5.5f, p); c.drawLine(C, 12f, C + 5.5f, 5.5f, p)
                c.restore()
            }
            c.drawCircle(C, C, 7f, p)
        }
        bitmaps[HEX] = render { c, p ->
            val outer = hexagon(C, C, 27f)
            val inner = hexagon(C, C, 15f)
            outer.fillType = Path.FillType.EVEN_ODD
            outer.addPath(inner)
            p.style = Paint.Style.FILL
            c.drawPath(outer, p)
            c.drawCircle(C, C, 5f, p)
        }
        bitmaps[SPARKLE] = render { c, p ->
            val r = C - 2f
            val path = Path().apply {
                moveTo(C, C - r)
                quadTo(C, C, C + r, C)
                quadTo(C, C, C, C + r)
                quadTo(C, C, C - r, C)
                quadTo(C, C, C, C - r)
                close()
            }
            c.drawPath(path, p)
            c.drawCircle(C, C, 4f, p)
        }
    }

    /** Returns null after [release] so late draw calls are harmless. */
    fun get(index: Int): Bitmap? = bitmaps[index]

    fun release() {
        for (i in bitmaps.indices) {
            bitmaps[i]?.recycle()
            bitmaps[i] = null
        }
    }

    private fun stroke(p: Paint, width: Float) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = width
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
    }

    private fun hexagon(cx: Float, cy: Float, r: Float): Path {
        val path = Path()
        for (i in 0 until 6) {
            val a = Math.toRadians(60.0 * i - 90.0)
            val x = cx + (r * Math.cos(a)).toFloat()
            val y = cy + (r * Math.sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    /** Draws white artwork into a temporary bitmap and keeps only its alpha channel. */
    private fun render(draw: (Canvas, Paint) -> Unit): Bitmap {
        val argb = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        draw(Canvas(argb), paint)
        val mask = argb.extractAlpha()
        argb.recycle()
        return mask
    }

    companion object {
        const val SIZE = 64
        private const val C = SIZE / 2f

        const val SOFT = 0
        const val DOT = 1
        const val GLOW = 2
        const val CRYSTAL_A = 3
        const val CRYSTAL_B = 4
        const val HEX = 5
        const val SPARKLE = 6
        private const val COUNT = 7

        /** Shapes that are drawn with a rotation matrix. */
        fun isRotating(shape: Int) = shape >= CRYSTAL_A
    }
}

package com.winteros.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.PixelFormat
import android.graphics.ColorFilter
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/** Full-screen soft gradient with a few blurry blobs; the "frosted" backdrop for the glass cards. */
class AuroraBackground(context: Context, private val p: Palette) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f) return
        paint.shader = LinearGradient(0f, 0f, 0f, h, p.bgTop, p.bgBottom, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        blob(canvas, w * 0.85f, h * 0.12f, w * 0.75f, p.blobA)
        blob(canvas, w * 0.05f, h * 0.55f, w * 0.85f, p.blobB)
        blob(canvas, w * 0.9f, h * 0.95f, w * 0.7f, p.blobA)
    }

    private fun blob(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        paint.shader = RadialGradient(cx, cy, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, paint)
    }
}

/** Decorative snowy hills at the bottom of the preview card. */
class HillsDrawable : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f) return
        hill(canvas, w, h, 0.80f, 0.70f, 0x33FFFFFF)
        hill(canvas, w, h, 0.88f, 0.92f, 0x66FFFFFF)
    }

    private fun hill(canvas: Canvas, w: Float, h: Float, topFrac: Float, curve: Float, color: Int) {
        path.reset()
        path.moveTo(0f, h)
        path.lineTo(0f, h * (topFrac + 0.04f))
        path.quadTo(w * 0.3f, h * (topFrac - 0.05f * curve), w * 0.6f, h * topFrac)
        path.quadTo(w * 0.85f, h * (topFrac + 0.04f), w, h * (topFrac - 0.02f))
        path.lineTo(w, h)
        path.close()
        paint.color = color
        canvas.drawPath(path, paint)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** A rounded gradient button with an icon and a label; used for Start/Stop and Pause/Resume. */
class PillButton(context: Context, private val ui: Ui, private val heightDp: Int, private val textSp: Float) :
    LinearLayout(context) {

    private val iconView = ImageView(context)
    private val label = TextView(context)
    private var iconDrawable: IconDrawable? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
        label.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        label.letterSpacing = 0.02f
        addView(iconView, LayoutParams(ui.dp(22), ui.dp(22)).apply { rightMargin = ui.dp(10) })
        addView(label, LayoutParams(-2, -2))
        layoutParams = LayoutParams(-1, ui.dp(heightDp))
        ui.pressFeedback(this)
    }

    /** [start]/[end] null gives a glass look instead of a gradient. */
    fun setContent(text: CharSequence, icon: IconKind, start: Int?, end: Int?, foreground: Int) {
        label.text = text
        label.setTextColor(foreground)
        iconDrawable = IconDrawable(icon, foreground)
        iconView.setImageDrawable(iconDrawable)
        val radius = heightDp / 2f
        val fill: Drawable = if (start != null && end != null) {
            GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(start, end)).apply {
                cornerRadius = ui.dpf(radius)
            }
        } else ui.glass(radius)
        background = ui.ripple(fill, radius)
        contentDescription = text
    }
}

/** Builds the widgets of the control panel with a consistent look. */
class Ui(val context: Context, val p: Palette) {

    private val density = context.resources.displayMetrics.density

    fun dp(v: Int): Int = (v * density).toInt()
    fun dpf(v: Float): Float = v * density

    fun text(value: CharSequence, sp: Float, color: Int, style: String = "sans-serif"): TextView =
        TextView(context).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
            setTextColor(color)
            typeface = Typeface.create(style, Typeface.NORMAL)
            includeFontPadding = false
        }

    fun glass(radiusDp: Float): GradientDrawable = GradientDrawable().apply {
        setColor(p.cardFill)
        setStroke(dp(1), p.cardStroke)
        cornerRadius = dpf(radiusDp)
    }

    fun ripple(content: Drawable, radiusDp: Float): RippleDrawable {
        val mask = GradientDrawable().apply {
            setColor(0xFFFFFFFF.toInt())
            cornerRadius = dpf(radiusDp)
        }
        return RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, mask)
    }

    fun card(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = glass(26f)
        setPadding(dp(18), dp(18), dp(18), dp(18))
    }

    fun icon(kind: IconKind, sizeDp: Int, color: Int): ImageView = ImageView(context).apply {
        setImageDrawable(IconDrawable(kind, color))
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    fun cardTitle(textValue: CharSequence): TextView =
        text(textValue.toString().uppercase(), 12f, p.textSecondary, "sans-serif-medium").apply {
            letterSpacing = 0.12f
        }

    /** Round glass button holding one icon (settings / back). */
    fun iconButton(kind: IconKind, description: String, onClick: () -> Unit): FrameLayout =
        FrameLayout(context).apply {
            background = ripple(glass(22f), 22f)
            isClickable = true
            isFocusable = true
            contentDescription = description
            addView(
                icon(kind, 22, p.textPrimary),
                FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
            )
            setOnClickListener { onClick() }
            pressFeedback(this)
        }

    fun pressFeedback(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            }
            false
        }
    }

    /** Clips a view to rounded corners (used by the snow preview). */
    fun clipRounded(view: View, radiusDp: Float) {
        val r = dpf(radiusDp)
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, r)
            }
        }
        view.clipToOutline = true
    }

    /** Slides and fades a view in; used once when the screen opens. */
    fun enter(view: View, index: Int) {
        view.alpha = 0f
        view.translationY = dpf(22f)
        view.animate().alpha(1f).translationY(0f)
            .setStartDelay(60L * index).setDuration(380)
            .setInterpolator(DecelerateInterpolator(1.6f)).start()
    }

    // ------------------------------------------------------------------ composite rows

    class SliderRow(val root: LinearLayout, val seek: SeekBar, val value: TextView)

    fun sliderRow(kind: IconKind, label: String, initial: Int, onChange: (Int) -> Unit): SliderRow {
        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(icon(kind, 22, p.accentStart))
        val name = text(label, 15f, p.textPrimary, "sans-serif-medium")
        top.addView(name, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(12) })
        val valueText = text("$initial%", 14f, p.textSecondary)
        top.addView(valueText)
        root.addView(top)

        val seek = SeekBar(context).apply {
            max = 100
            progress = initial
            progressTintList = ColorStateList.valueOf(p.accentStart)
            progressBackgroundTintList = ColorStateList.valueOf(p.trackOff)
            thumbTintList = ColorStateList.valueOf(p.accentEnd)
            contentDescription = label
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                    valueText.text = "$progress%"
                    if (fromUser) onChange(progress)
                }
                override fun onStartTrackingTouch(s: SeekBar?) = Unit
                override fun onStopTrackingTouch(s: SeekBar?) = Unit
            })
        }
        root.addView(seek, LinearLayout.LayoutParams(-1, dp(36)).apply { topMargin = dp(4) })
        return SliderRow(root, seek, valueText)
    }

    class SwitchRow(val root: LinearLayout, val toggle: Switch, val subtitle: TextView)

    fun switchRow(kind: IconKind, title: String, subtitle: String, checked: Boolean,
                  onChange: (Boolean) -> Unit): SwitchRow {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(icon(kind, 22, p.accentStart))
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(title, 15f, p.textPrimary, "sans-serif-medium"))
        val sub = text(subtitle, 12.5f, p.textSecondary).apply { setLineSpacing(0f, 1.1f) }
        col.addView(sub, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(3) })
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(12); rightMargin = dp(10) })

        val toggle = Switch(context).apply {
            isChecked = checked
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            thumbTintList = ColorStateList(states, intArrayOf(p.accentEnd, p.textSecondary))
            trackTintList = ColorStateList(
                states,
                intArrayOf((p.accentStart and 0x00FFFFFF) or 0x99000000.toInt(), p.trackOff)
            )
            contentDescription = title
            setOnCheckedChangeListener { _, isOn -> onChange(isOn) }
        }
        row.addView(toggle)
        return SwitchRow(row, toggle, sub)
    }

    class Segmented(val root: LinearLayout, private val items: List<TextView>, private val ui: Ui) {
        fun select(index: Int) {
            items.forEachIndexed { i, tv ->
                val on = i == index
                tv.setTextColor(if (on) ui.p.onAccent else ui.p.textPrimary)
                tv.background = if (on) {
                    GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT,
                        intArrayOf(ui.p.accentStart, ui.p.accentEnd)
                    ).apply { cornerRadius = ui.dpf(14f) }
                } else null
            }
        }
    }

    fun segmented(labels: List<String>, selected: Int, onSelect: (Int) -> Unit): Segmented {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                setColor(p.chipFill)
                cornerRadius = dpf(16f)
            }
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        val views = labels.mapIndexed { index, label ->
            text(label, 13.5f, p.textPrimary, "sans-serif-medium").apply {
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setPadding(dp(6), dp(10), dp(6), dp(10))
            }
        }
        val seg = Segmented(root, views, this)
        views.forEachIndexed { index, tv ->
            root.addView(tv, LinearLayout.LayoutParams(0, -2, 1f))
            tv.setOnClickListener {
                seg.select(index)
                onSelect(index)
            }
        }
        seg.select(selected)
        return seg
    }

    /** A gentle looping glow used behind the Start button while snow is running. */
    fun pulse(view: View): ValueAnimator = ValueAnimator.ofFloat(0.55f, 1f).apply {
        duration = 1600
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { view.alpha = it.animatedValue as Float }
    }
}

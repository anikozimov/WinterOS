package com.winteros

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.winteros.engine.SnowView
import com.winteros.overlay.SnowOverlayService
import com.winteros.settings.LanguageChoice
import com.winteros.settings.ThemeChoice
import com.winteros.settings.WindDirection
import com.winteros.settings.WinterMode
import com.winteros.settings.WinterSettings
import com.winteros.ui.AuroraBackground
import com.winteros.ui.HillsDrawable
import com.winteros.ui.IconDrawable
import com.winteros.ui.IconKind
import com.winteros.ui.Palette
import com.winteros.ui.PillButton
import com.winteros.ui.SystemBars
import com.winteros.ui.Ui
import com.winteros.ui.descriptionRes
import com.winteros.ui.iconKind
import com.winteros.ui.labelRes
import com.winteros.util.LocaleHelper

/** Main control panel: preview, Start/Stop, mode picker, sliders and switches. */
class MainActivity : Activity() {

    private lateinit var settings: WinterSettings
    private lateinit var palette: Palette
    private lateinit var ui: Ui

    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var statusDot: View
    private lateinit var permissionCard: LinearLayout
    private lateinit var previewLabel: TextView
    private lateinit var startButton: PillButton
    private lateinit var pauseButton: PillButton
    private lateinit var modeDescription: TextView
    private lateinit var motionRow: Ui.SwitchRow
    private lateinit var preview: SnowView

    private class ModeChip(val mode: WinterMode, val root: LinearLayout, val icon: IconDrawable, val label: TextView)
    private val chips = ArrayList<ModeChip>()

    private var appliedTheme = ThemeChoice.SYSTEM
    private var appliedLanguage = LanguageChoice.SYSTEM
    private var pendingStart = false
    private var askedNotificationPermission = false
    private var pulseAnimator: android.animation.ValueAnimator? = null
    private var hasAccelerometer = true

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        // Pause/Resume/Stop can also happen from the notification while this screen is visible.
        if (key == WinterSettings.KEY_PAUSED || key == WinterSettings.KEY_ENABLED) runOnUiThread { refreshState() }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = WinterSettings(this)
        appliedTheme = settings.theme
        appliedLanguage = settings.language
        palette = Palette.resolve(this, appliedTheme)
        ui = Ui(this, palette)
        hasAccelerometer = (getSystemService(SENSOR_SERVICE) as? SensorManager)
            ?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null

        SystemBars.setup(this, palette.dark)
        buildContent(animate = savedInstanceState == null)
    }

    override fun onStart() {
        super.onStart()
        // Theme or language changed in Settings: rebuild this screen with the new resources.
        if (settings.theme != appliedTheme || settings.language != appliedLanguage) {
            recreate()
            return
        }
        settings.prefs.registerOnSharedPreferenceChangeListener(prefListener)
        SnowOverlayService.stateListener = { refreshState() }
        preview.applyConfig(settings.toSnowConfig(false))
        preview.start()
        recoverIfNeeded()
        refreshState()
    }

    override fun onResume() {
        super.onResume()
        // Back from the overlay-permission screen: continue what the user started.
        if (pendingStart && Settings.canDrawOverlays(this)) {
            pendingStart = false
            beginStart()
        } else if (pendingStart && !Settings.canDrawOverlays(this) && !askedNotificationPermission) {
            pendingStart = false
        }
        refreshState()
    }

    override fun onStop() {
        preview.stop()
        pulseAnimator?.cancel()
        settings.prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        SnowOverlayService.stateListener = null
        super.onStop()
    }

    override fun onDestroy() {
        if (::preview.isInitialized) preview.release()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ UI construction

    private fun buildContent(animate: Boolean) {
        val root = FrameLayout(this)
        root.addView(AuroraBackground(this, palette), FrameLayout.LayoutParams(-1, -1))

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(28))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            addView(content, FrameLayout.LayoutParams(-1, -2))
        }
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)

        val basePadding = intArrayOf(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(28))
        SystemBars.observeInsets(root) { l, t, r, b ->
            content.setPadding(basePadding[0] + l, basePadding[1] + t, basePadding[2] + r, basePadding[3] + b)
        }

        val blocks = ArrayList<View>()
        blocks += buildHeader()
        blocks += buildStatusRow()
        permissionCard = buildPermissionCard()
        blocks += permissionCard
        blocks += buildPreviewCard()
        blocks += buildActionButtons()
        blocks += buildModeCard()
        blocks += buildControlsCard()
        blocks += buildSwitchCard()
        blocks += buildFooter()

        blocks.forEachIndexed { index, view ->
            // keep a height the block already asked for (e.g. the 210dp preview)
            val lp = (view.layoutParams as? LinearLayout.LayoutParams) ?: LinearLayout.LayoutParams(-1, -2)
            lp.topMargin = if (index == 0) 0 else ui.dp(14)
            content.addView(view, lp)
            if (animate) ui.enter(view, index)
        }
    }

    private fun buildHeader(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(ui.icon(IconKind.SNOWFLAKE, 34, palette.accentStart))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = SpannableString("WinterOS").apply {
            setSpan(ForegroundColorSpan(palette.accentStart), 6, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        col.addView(ui.text(title, 28f, palette.textPrimary, "sans-serif-light").apply { letterSpacing = 0.04f })
        col.addView(
            ui.text(getString(R.string.tagline), 13f, palette.textSecondary),
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = ui.dp(3) }
        )
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = ui.dp(12) })
        val settingsButton = ui.iconButton(IconKind.GEAR, getString(R.string.cd_settings)) {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        row.addView(settingsButton, LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)))
        return row
    }

    private fun buildStatusRow(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusDot = View(this)
        row.addView(statusDot, LinearLayout.LayoutParams(ui.dp(9), ui.dp(9)).apply { rightMargin = ui.dp(8) })
        statusText = ui.text("", 13.5f, palette.textSecondary, "sans-serif-medium")
        row.addView(statusText)
        return row
    }

    private fun buildPermissionCard(): LinearLayout {
        val card = ui.card()
        card.addView(ui.text(getString(R.string.perm_title), 16f, palette.textPrimary, "sans-serif-medium"))
        card.addView(
            ui.text(getString(R.string.perm_body), 13.5f, palette.textSecondary).apply { setLineSpacing(0f, 1.15f) },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(6); bottomMargin = ui.dp(14) }
        )
        val grant = PillButton(this, ui, 48, 15f)
        grant.setContent(getString(R.string.perm_button), IconKind.LAYERS, palette.accentStart, palette.accentEnd, palette.onAccent)
        grant.setOnClickListener { openOverlaySettings() }
        card.addView(grant)
        return card
    }

    private fun buildPreviewCard(): View {
        val frame = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(palette.skyTop, palette.skyBottom)
            )
        }
        // hills sit between the sky and the snow
        frame.addView(View(this).apply { background = HillsDrawable() }, FrameLayout.LayoutParams(-1, -1))
        preview = SnowView(this)
        frame.addView(preview, FrameLayout.LayoutParams(-1, -1))

        val chip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(0x55000000)
                cornerRadius = ui.dpf(14f)
            }
            setPadding(ui.dp(10), ui.dp(5), ui.dp(12), ui.dp(5))
        }
        val dot = View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF7CF2B4.toInt()) }
        }
        chip.addView(dot, LinearLayout.LayoutParams(ui.dp(7), ui.dp(7)).apply { rightMargin = ui.dp(7) })
        previewLabel = ui.text("", 12f, Color.WHITE, "sans-serif-medium")
        chip.addView(previewLabel)
        frame.addView(chip, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = ui.dp(12); bottomMargin = ui.dp(12)
        })

        ui.clipRounded(frame, 26f)
        frame.layoutParams = LinearLayout.LayoutParams(-1, ui.dp(210))
        return frame
    }

    private fun buildActionButtons(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        startButton = PillButton(this, ui, 64, 18f)
        startButton.setOnClickListener { onStartStopClicked() }
        col.addView(startButton)

        pauseButton = PillButton(this, ui, 48, 15f)
        pauseButton.setOnClickListener { settings.paused = !settings.paused; refreshState() }
        col.addView(pauseButton, LinearLayout.LayoutParams(-1, ui.dp(48)).apply { topMargin = ui.dp(10) })
        return col
    }

    private fun buildModeCard(): View {
        val card = ui.card()
        card.addView(ui.cardTitle(getString(R.string.section_mode)))

        val scroller = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val rowLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (mode in WinterMode.values()) {
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setPadding(ui.dp(6), ui.dp(12), ui.dp(6), ui.dp(10))
            }
            val icon = IconDrawable(mode.iconKind(), palette.textPrimary)
            val iconView = ImageView(this).apply { setImageDrawable(icon) }
            chip.addView(iconView, LinearLayout.LayoutParams(ui.dp(26), ui.dp(26)))
            val label = ui.text(getString(mode.labelRes()), 12f, palette.textPrimary, "sans-serif-medium").apply {
                gravity = Gravity.CENTER
            }
            chip.addView(label, LinearLayout.LayoutParams(-2, -2).apply { topMargin = ui.dp(7) })
            chip.setOnClickListener { selectMode(mode) }
            ui.pressFeedback(chip)
            chip.contentDescription = getString(mode.labelRes())
            chips += ModeChip(mode, chip, icon, label)
            rowLayout.addView(chip, LinearLayout.LayoutParams(ui.dp(92), -2).apply { rightMargin = ui.dp(8) })
        }
        scroller.addView(rowLayout)
        card.addView(scroller, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(12) })

        modeDescription = ui.text("", 13f, palette.textSecondary).apply { setLineSpacing(0f, 1.15f) }
        card.addView(modeDescription, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(12) })
        refreshModeChips()
        return card
    }

    private fun buildControlsCard(): View {
        val card = ui.card()
        card.addView(ui.cardTitle(getString(R.string.section_controls)))

        val density = ui.sliderRow(IconKind.DENSITY, getString(R.string.ctl_density), settings.density) {
            settings.density = it; applyToPreview()
        }
        val speed = ui.sliderRow(IconKind.SPEED, getString(R.string.ctl_speed), settings.speed) {
            settings.speed = it; applyToPreview()
        }
        val wind = ui.sliderRow(IconKind.WIND, getString(R.string.ctl_wind), settings.windIntensity) {
            settings.windIntensity = it; applyToPreview()
        }
        for ((index, row) in listOf(density, speed, wind).withIndex()) {
            card.addView(row.root, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(if (index == 0) 14 else 12) })
        }

        card.addView(
            ui.text(getString(R.string.ctl_wind_dir), 15f, palette.textPrimary, "sans-serif-medium"),
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = ui.dp(18) }
        )
        val directions = WindDirection.values()
        val segmented = ui.segmented(
            listOf(getString(R.string.dir_left), getString(R.string.dir_variable), getString(R.string.dir_right)),
            settings.windDirection.ordinal
        ) { index ->
            settings.windDirection = directions[index]
            applyToPreview()
        }
        card.addView(segmented.root, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(10) })
        return card
    }

    private fun buildSwitchCard(): View {
        val card = ui.card()
        card.addView(ui.cardTitle(getString(R.string.section_effects)))

        motionRow = ui.switchRow(
            IconKind.MOTION, getString(R.string.sw_motion), getString(R.string.sw_motion_desc),
            settings.motionEnabled && hasAccelerometer
        ) {
            settings.motionEnabled = it; applyToPreview(); refreshMotionRow()
        }
        val perf = ui.switchRow(
            IconKind.BOLT, getString(R.string.sw_perf), getString(R.string.sw_perf_desc), settings.performanceMode
        ) { settings.performanceMode = it; applyToPreview() }
        val battery = ui.switchRow(
            IconKind.BATTERY, getString(R.string.sw_battery), getString(R.string.sw_battery_desc), settings.batterySaving
        ) { settings.batterySaving = it; applyToPreview(); refreshMotionRow() }

        for ((index, row) in listOf(motionRow, perf, battery).withIndex()) {
            card.addView(row.root, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(if (index == 0) 16 else 18) })
        }
        refreshMotionRow()
        return card
    }

    private fun buildFooter(): View =
        ui.text("WinterOS ${BuildConfig.VERSION_NAME}", 12f, palette.textSecondary).apply {
            gravity = Gravity.CENTER
            setPadding(0, ui.dp(6), 0, 0)
        }

    // ------------------------------------------------------------------ actions

    private fun selectMode(mode: WinterMode) {
        if (settings.mode == mode) return
        settings.mode = mode
        refreshModeChips()
        applyToPreview()
    }

    private fun applyToPreview() {
        preview.applyConfig(settings.toSnowConfig(false))
        refreshPreviewLabel()
    }

    private fun onStartStopClicked() {
        if (settings.enabled) stopSnow() else beginStart()
    }

    /** Checks permissions step by step, then launches the service. */
    private fun beginStart() {
        if (!Settings.canDrawOverlays(this)) {
            pendingStart = true
            Toast.makeText(this, R.string.toast_overlay_needed, Toast.LENGTH_LONG).show()
            openOverlaySettings()
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && !askedNotificationPermission &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askedNotificationPermission = true
            pendingStart = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
            return
        }
        launchService()
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_NOTIFICATIONS) return
        val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        if (!granted) Toast.makeText(this, R.string.toast_notif_denied, Toast.LENGTH_LONG).show()
        if (pendingStart) {
            pendingStart = false
            launchService()   // snow works without the notification; the user is only informed
        }
    }

    private fun launchService() {
        settings.paused = false
        settings.enabled = true
        try {
            startForegroundService(
                Intent(this, SnowOverlayService::class.java).setAction(SnowOverlayService.ACTION_START)
            )
        } catch (e: Exception) {
            settings.enabled = false
            Toast.makeText(this, R.string.toast_start_failed, Toast.LENGTH_LONG).show()
        }
        refreshState()
    }

    private fun stopSnow() {
        settings.enabled = false
        stopService(Intent(this, SnowOverlayService::class.java))
        refreshState()
    }

    /** If Android killed the service but the user still wants snow, bring it back. */
    private fun recoverIfNeeded() {
        if (!settings.enabled || SnowOverlayService.isRunning) return
        if (Settings.canDrawOverlays(this)) launchService() else settings.enabled = false
    }

    private fun openOverlaySettings() {
        val specific = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        try {
            startActivity(specific)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } catch (e2: Exception) {
                Toast.makeText(this, R.string.toast_settings_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    // ------------------------------------------------------------------ state rendering

    private fun refreshState() {
        if (!::startButton.isInitialized || !::statusText.isInitialized) return
        val permitted = Settings.canDrawOverlays(this)
        val on = settings.enabled
        val paused = settings.paused

        permissionCard.visibility = if (permitted) View.GONE else View.VISIBLE

        statusText.setText(
            when {
                !permitted -> R.string.status_permission
                on && paused -> R.string.status_paused
                on -> R.string.status_active
                else -> R.string.status_ready
            }
        )
        val dotColor = when {
            !permitted -> 0xFFFFB84D.toInt()
            on && !paused -> 0xFF4ADE80.toInt()
            on -> 0xFFFFD166.toInt()
            else -> palette.textSecondary
        }
        statusDot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(dotColor) }

        if (on) {
            startButton.setContent(getString(R.string.btn_stop), IconKind.STOP, palette.stopStart, palette.stopEnd, palette.onStop)
            pauseButton.visibility = View.VISIBLE
            pauseButton.setContent(
                getString(if (paused) R.string.btn_resume else R.string.btn_pause),
                if (paused) IconKind.PLAY else IconKind.PAUSE,
                null, null, palette.textPrimary
            )
            if (pulseAnimator == null) pulseAnimator = ui.pulse(statusDot)
            if (!paused && pulseAnimator?.isStarted != true) pulseAnimator?.start()
            if (paused) { pulseAnimator?.cancel(); statusDot.alpha = 1f }
        } else {
            startButton.setContent(getString(R.string.btn_start), IconKind.PLAY, palette.accentStart, palette.accentEnd, palette.onAccent)
            pauseButton.visibility = View.GONE
            pulseAnimator?.cancel()
            statusDot.alpha = 1f
        }
        refreshPreviewLabel()
        refreshMotionRow()
    }

    private fun refreshPreviewLabel() {
        previewLabel.text = "${getString(R.string.preview_live)} · ${getString(settings.mode.labelRes())}"
    }

    private fun refreshModeChips() {
        for (chip in chips) {
            val selected = chip.mode == settings.mode
            chip.root.background = if (selected) {
                GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(palette.accentStart, palette.accentEnd)
                ).apply { cornerRadius = ui.dpf(18f) }
            } else {
                GradientDrawable().apply {
                    setColor(palette.chipFill)
                    setStroke(ui.dp(1), palette.cardStroke)
                    cornerRadius = ui.dpf(18f)
                }
            }
            val fg = if (selected) palette.onAccent else palette.textPrimary
            chip.icon.color = fg
            chip.label.setTextColor(fg)
        }
        modeDescription.setText(settings.mode.descriptionRes())
    }

    /** Motion needs an accelerometer, and it is intentionally off while Battery saving is on. */
    private fun refreshMotionRow() {
        if (!::motionRow.isInitialized) return
        val battery = settings.batterySaving
        val enabled = hasAccelerometer && !battery
        motionRow.toggle.isEnabled = enabled
        motionRow.root.alpha = if (enabled) 1f else 0.55f
        motionRow.subtitle.setText(
            when {
                !hasAccelerometer -> R.string.sw_motion_unavailable
                battery -> R.string.sw_motion_battery
                else -> R.string.sw_motion_desc
            }
        )
    }

    private companion object {
        const val REQUEST_NOTIFICATIONS = 41
    }
}

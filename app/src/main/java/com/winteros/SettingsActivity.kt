package com.winteros

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.winteros.settings.LanguageChoice
import com.winteros.settings.ThemeChoice
import com.winteros.settings.WinterSettings
import com.winteros.ui.AuroraBackground
import com.winteros.ui.IconKind
import com.winteros.ui.Palette
import com.winteros.ui.PillButton
import com.winteros.ui.SystemBars
import com.winteros.ui.Ui
import com.winteros.util.LocaleHelper

/** Appearance, language, automatic optimization, permissions, reset and about. */
class SettingsActivity : Activity() {

    private lateinit var settings: WinterSettings
    private lateinit var palette: Palette
    private lateinit var ui: Ui
    private lateinit var overlayState: TextView
    private lateinit var notificationState: TextView

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = WinterSettings(this)
        palette = Palette.resolve(this, settings.theme)
        ui = Ui(this, palette)
        SystemBars.setup(this, palette.dark)
        build(animate = savedInstanceState == null)
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionRows()
    }

    private fun build(animate: Boolean) {
        val root = FrameLayout(this)
        root.addView(AuroraBackground(this, palette), FrameLayout.LayoutParams(-1, -1))
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(28))
        }
        root.addView(
            ScrollView(this).apply {
                isFillViewport = true
                overScrollMode = View.OVER_SCROLL_NEVER
                addView(content, FrameLayout.LayoutParams(-1, -2))
            },
            FrameLayout.LayoutParams(-1, -1)
        )
        setContentView(root)
        val base = intArrayOf(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(28))
        SystemBars.observeInsets(root) { l, t, r, b ->
            content.setPadding(base[0] + l, base[1] + t, base[2] + r, base[3] + b)
        }

        val blocks = listOf(
            header(), appearanceCard(), languageCard(), optimizationCard(),
            permissionsCard(), resetButton(), aboutCard()
        )
        blocks.forEachIndexed { index, view ->
            content.addView(view, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = if (index == 0) 0 else ui.dp(14)
            })
            if (animate) ui.enter(view, index)
        }
    }

    private fun header(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            ui.iconButton(IconKind.BACK, getString(R.string.cd_back)) { finish() },
            LinearLayout.LayoutParams(ui.dp(44), ui.dp(44))
        )
        row.addView(
            ui.text(getString(R.string.settings_title), 24f, palette.textPrimary, "sans-serif-light"),
            LinearLayout.LayoutParams(-2, -2).apply { leftMargin = ui.dp(14) }
        )
        return row
    }

    private fun appearanceCard(): View {
        val card = ui.card()
        card.addView(ui.cardTitle(getString(R.string.set_appearance)))
        val values = ThemeChoice.values()
        val seg = ui.segmented(
            listOf(getString(R.string.theme_system), getString(R.string.theme_light), getString(R.string.theme_dark)),
            settings.theme.ordinal
        ) { index ->
            if (settings.theme != values[index]) {
                settings.theme = values[index]
                recreate()   // rebuild this screen with the new palette; Main follows in onStart
            }
        }
        card.addView(seg.root, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(12) })
        return card
    }

    private fun languageCard(): View {
        val card = ui.card()
        card.addView(ui.cardTitle(getString(R.string.set_language)))
        val values = LanguageChoice.values()
        val seg = ui.segmented(
            listOf(getString(R.string.lang_system), getString(R.string.lang_english), getString(R.string.lang_uzbek)),
            settings.language.ordinal
        ) { index ->
            if (settings.language != values[index]) {
                settings.language = values[index]
                recreate()
            }
        }
        card.addView(seg.root, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(12) })
        return card
    }

    private fun optimizationCard(): View {
        val card = ui.card()
        val row = ui.switchRow(
            IconKind.BOLT, getString(R.string.set_smart), getString(R.string.set_smart_desc), settings.autoOptimize
        ) { settings.autoOptimize = it }
        card.addView(row.root)
        return card
    }

    private fun permissionsCard(): View {
        val card = ui.card()
        card.addView(ui.cardTitle(getString(R.string.set_permissions)))

        overlayState = ui.text("", 12.5f, palette.textSecondary)
        card.addView(
            permissionRow(IconKind.LAYERS, getString(R.string.perm_overlay_label), overlayState) { openOverlaySettings() },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(14) }
        )
        notificationState = ui.text("", 12.5f, palette.textSecondary)
        card.addView(
            permissionRow(IconKind.BELL, getString(R.string.perm_notif_label), notificationState) { openNotificationSettings() },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(14) }
        )

        card.addView(
            ui.text(getString(R.string.set_battery_hint), 12.5f, palette.textSecondary).apply { setLineSpacing(0f, 1.15f) },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(16) }
        )
        val appSettings = PillButton(this, ui, 46, 14.5f)
        appSettings.setContent(getString(R.string.btn_app_settings), IconKind.GEAR, null, null, palette.textPrimary)
        appSettings.setOnClickListener { openAppDetails() }
        card.addView(appSettings, LinearLayout.LayoutParams(-1, ui.dp(46)).apply { topMargin = ui.dp(12) })
        return card
    }

    private fun permissionRow(kind: IconKind, title: String, state: TextView, onOpen: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(ui.icon(kind, 22, palette.accentStart))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(ui.text(title, 15f, palette.textPrimary, "sans-serif-medium"))
        col.addView(state, LinearLayout.LayoutParams(-2, -2).apply { topMargin = ui.dp(3) })
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = ui.dp(12) })
        val open = ui.text(getString(R.string.btn_open), 13.5f, palette.accentStart, "sans-serif-medium").apply {
            setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10))
            background = ui.ripple(ui.glass(16f), 16f)
            isClickable = true
            isFocusable = true
            setOnClickListener { onOpen() }
        }
        row.addView(open)
        return row
    }

    private fun resetButton(): View {
        val button = PillButton(this, ui, 52, 15f)
        button.setContent(getString(R.string.set_reset), IconKind.SNOWFLAKE, null, null, palette.textPrimary)
        button.setOnClickListener { confirmReset() }
        return button
    }

    private fun aboutCard(): View {
        val card = ui.card()
        card.addView(ui.cardTitle(getString(R.string.set_about)))
        card.addView(
            ui.text(getString(R.string.about_body, BuildConfig.VERSION_NAME), 13f, palette.textSecondary)
                .apply { setLineSpacing(0f, 1.2f) },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(10) }
        )
        return card
    }

    // ------------------------------------------------------------------ actions

    private fun confirmReset() {
        val style = if (palette.dark) android.R.style.Theme_Material_Dialog_Alert
        else android.R.style.Theme_Material_Light_Dialog_Alert
        AlertDialog.Builder(this, style)
            .setTitle(R.string.reset_title)
            .setMessage(R.string.reset_body)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_reset) { _, _ ->
                settings.resetSnowSettings()
                Toast.makeText(this, R.string.toast_reset_done, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun refreshPermissionRows() {
        val overlay = Settings.canDrawOverlays(this)
        overlayState.setText(if (overlay) R.string.state_allowed else R.string.state_not_allowed)
        val notif = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        notificationState.setText(if (notif) R.string.state_allowed else R.string.state_not_allowed)
    }

    private fun openOverlaySettings() {
        launchSettings(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        )
    }

    private fun openNotificationSettings() {
        launchSettings(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
            appDetailsIntent()
        )
    }

    private fun openAppDetails() = launchSettings(appDetailsIntent(), Intent(Settings.ACTION_SETTINGS))

    private fun appDetailsIntent() =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

    private fun launchSettings(primary: Intent, fallback: Intent) {
        try {
            startActivity(primary)
        } catch (e: Exception) {
            try {
                startActivity(fallback)
            } catch (e2: Exception) {
                Toast.makeText(this, R.string.toast_settings_failed, Toast.LENGTH_LONG).show()
            }
        }
    }
}

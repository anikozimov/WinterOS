package com.winteros.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.Surface
import android.view.View
import android.view.WindowManager
import com.winteros.MainActivity
import com.winteros.R
import com.winteros.engine.SnowView
import com.winteros.settings.WinterSettings
import com.winteros.ui.labelRes
import com.winteros.util.LocaleHelper
import kotlin.math.sqrt

/**
 * Hosts the snow overlay window.
 *
 * Lifecycle rules that keep it stable and cheap:
 *  - Exactly one service instance and exactly one overlay view ([ensureOverlay] is idempotent).
 *  - Settings arrive through a SharedPreferences listener, never through repeated Intents.
 *  - The animation loop and the accelerometer run only while the overlay is visible:
 *    they stop when paused, when the screen turns off, and when the service is destroyed.
 *  - START_STICKY restarts are honoured only if the user still wants snow and the
 *    overlay permission is still granted.
 */
class SnowOverlayService : Service(), SensorEventListener {

    private lateinit var settings: WinterSettings
    private lateinit var windowManager: WindowManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var powerManager: PowerManager
    private var sensorManager: SensorManager? = null
    private var display: Display? = null

    private var snowView: SnowView? = null
    private var screenOn = true
    private var hidden = false              // overlay currently faded out because of Pause
    private var sensorRegistered = false
    private var lastNotificationPaused: Boolean? = null
    private var lastNotificationMode: Int = -1

    private val gravity = FloatArray(3)
    private var gravityReady = false
    private var lastShakeAt = 0L
    private var startFailed = false

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != WinterSettings.KEY_ENABLED) applyState()
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> screenOn = false
                Intent.ACTION_SCREEN_ON -> screenOn = true
            }
            applyState()   // also covers ACTION_POWER_SAVE_MODE_CHANGED
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        settings = WinterSettings(this)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        notificationManager = getSystemService(NotificationManager::class.java)
        powerManager = getSystemService(POWER_SERVICE) as PowerManager
        sensorManager = getSystemService(SENSOR_SERVICE) as? SensorManager
        display = (getSystemService(DISPLAY_SERVICE) as? DisplayManager)?.getDisplay(Display.DEFAULT_DISPLAY)
        screenOn = powerManager.isInteractive

        createChannel()
        try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            // Android refused to promote us to foreground (e.g. started from the background).
            settings.enabled = false
            startFailed = true
            stopSelf()
            return
        }

        settings.prefs.registerOnSharedPreferenceChangeListener(prefListener)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(systemReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(systemReceiver, filter)
        }
        isRunning = true
        stateListener?.invoke()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (startFailed) return START_NOT_STICKY
        when (intent?.action) {
            ACTION_STOP -> {
                settings.enabled = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> settings.paused = true
            ACTION_RESUME -> settings.paused = false
            else -> if (intent == null && !settings.enabled) {
                // System restart after the process was killed, but the user had stopped snow.
                stopSelf()
                return START_NOT_STICKY
            }
        }
        if (!Settings.canDrawOverlays(this) || !ensureOverlay()) {
            settings.enabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        applyState()
        return START_STICKY
    }

    // ------------------------------------------------------------------ overlay window

    private fun ensureOverlay(): Boolean {
        if (snowView != null) return true
        val view = SnowView(this)
        view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        hidden = settings.paused
        if (hidden) {
            view.alpha = 0f
            view.visibility = View.INVISIBLE
        }
        return try {
            windowManager.addView(view, overlayParams())
            snowView = view
            true
        } catch (e: Exception) {
            view.release()
            false
        }
    }

    private fun overlayParams(): WindowManager.LayoutParams {
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or      // taps pass straight through
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            // Windows added from a service are NOT hardware accelerated unless asked for.
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "WinterOS snow"
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    // ------------------------------------------------------------------ state

    /** Brings view, animation loop, sensor and notification in line with the current settings. */
    private fun applyState() {
        val view = snowView ?: return
        val config = settings.toSnowConfig(powerManager.isPowerSaveMode)
        view.applyConfig(config)

        val paused = settings.paused
        if (paused != hidden) {
            hidden = paused
            view.animate().cancel()
            if (paused) {
                view.animate().alpha(0f).setDuration(250)
                    .withEndAction { if (hidden) view.visibility = View.INVISIBLE }.start()
            } else {
                view.visibility = View.VISIBLE
                view.animate().alpha(1f).setDuration(350).start()
            }
        }

        val animate = !paused && screenOn
        if (animate) view.start() else view.stop()
        setSensorActive(animate && config.motionEnabled && !config.batterySaving)
        refreshNotification()
    }

    // ------------------------------------------------------------------ sensor

    private fun setSensorActive(active: Boolean) {
        val manager = sensorManager ?: return
        if (active && !sensorRegistered) {
            val sensor = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            gravityReady = false
            // ~16 Hz, delivered in small batches so the CPU can sleep between them.
            sensorRegistered = manager.registerListener(this, sensor, 60_000, 150_000)
        } else if (!active && sensorRegistered) {
            manager.unregisterListener(this)
            sensorRegistered = false
            snowView?.setTilt(0f)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val view = snowView ?: return
        val ax = event.values[0]
        val ay = event.values[1]
        val az = event.values[2]
        if (!gravityReady) {
            gravity[0] = ax; gravity[1] = ay; gravity[2] = az
            gravityReady = true
        } else {
            // Low-pass filter isolates gravity; what remains is movement (shake).
            gravity[0] = 0.85f * gravity[0] + 0.15f * ax
            gravity[1] = 0.85f * gravity[1] + 0.15f * ay
            gravity[2] = 0.85f * gravity[2] + 0.15f * az
        }
        val rotation = display?.rotation ?: Surface.ROTATION_0

        // Tilt: gravity pulls snow downhill, so tilting the left edge down drifts snow left.
        val tiltAxis = screenRight(gravity[0], gravity[1], rotation)
        view.setTilt(-tiltAxis / SensorManager.GRAVITY_EARTH)

        val lx = ax - gravity[0]
        val ly = ay - gravity[1]
        val lz = az - gravity[2]
        val magnitude = sqrt(lx * lx + ly * ly + lz * lz)
        val now = SystemClock.elapsedRealtime()
        if (magnitude > SHAKE_THRESHOLD && now - lastShakeAt > 300L) {
            lastShakeAt = now
            val strength = ((magnitude - SHAKE_THRESHOLD) / 12f).coerceIn(0.15f, 1f)
            // Snow lags behind the phone: it moves opposite to the phone's acceleration.
            val dirX = -screenRight(lx, ly, rotation) / magnitude
            val dirY = screenUp(lx, ly, rotation) / magnitude
            view.addShake(strength, dirX, dirY)
        }
    }

    /** Sensor axes are fixed to the device; convert to what the user sees on screen. */
    private fun screenRight(x: Float, y: Float, rotation: Int): Float = when (rotation) {
        Surface.ROTATION_90 -> -y
        Surface.ROTATION_180 -> -x
        Surface.ROTATION_270 -> y
        else -> x
    }

    private fun screenUp(x: Float, y: Float, rotation: Int): Float = when (rotation) {
        Surface.ROTATION_90 -> x
        Surface.ROTATION_180 -> -y
        Surface.ROTATION_270 -> -x
        else -> y
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    // ------------------------------------------------------------------ notification

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val paused = settings.paused
        val mode = settings.mode
        lastNotificationPaused = paused
        lastNotificationMode = mode.ordinal

        val immutable = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            immutable
        )
        val toggle = PendingIntent.getService(
            this, 1,
            Intent(this, SnowOverlayService::class.java).setAction(if (paused) ACTION_RESUME else ACTION_PAUSE),
            immutable
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, SnowOverlayService::class.java).setAction(ACTION_STOP), immutable
        )
        val actionIcon = Icon.createWithResource(this, R.drawable.ic_stat_snow)

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_snow)
            .setContentTitle(getString(if (paused) R.string.notif_title_paused else R.string.notif_title_active))
            .setContentText(getString(R.string.notif_text, getString(mode.labelRes())))
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .addAction(
                Notification.Action.Builder(
                    actionIcon,
                    getString(if (paused) R.string.notif_action_resume else R.string.notif_action_pause),
                    toggle
                ).build()
            )
            .addAction(
                Notification.Action.Builder(actionIcon, getString(R.string.notif_action_stop), stop).build()
            )
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    /** Re-posts the notification only when its text would actually change. */
    private fun refreshNotification() {
        if (lastNotificationPaused == settings.paused && lastNotificationMode == settings.mode.ordinal) return
        notificationManager.notify(NOTIFICATION_ID, buildNotification())
    }

    // ------------------------------------------------------------------ teardown

    override fun onDestroy() {
        settings.prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        runCatching { unregisterReceiver(systemReceiver) }
        setSensorActive(false)
        snowView?.let { view ->
            view.animate().cancel()
            view.stop()
            runCatching { windowManager.removeViewImmediate(view) }
            view.release()
        }
        snowView = null
        isRunning = false
        stateListener?.invoke()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.winteros.action.START"
        const val ACTION_STOP = "com.winteros.action.STOP"
        const val ACTION_PAUSE = "com.winteros.action.PAUSE"
        const val ACTION_RESUME = "com.winteros.action.RESUME"

        private const val CHANNEL_ID = "winteros_snow_overlay"
        private const val NOTIFICATION_ID = 731
        private const val SHAKE_THRESHOLD = 5.5f

        /** True while the service exists in this process (same process as the UI). */
        @Volatile
        var isRunning = false
            private set

        /** Called on the main thread when [isRunning] changes. Set by the visible Activity. */
        @Volatile
        var stateListener: (() -> Unit)? = null
    }
}

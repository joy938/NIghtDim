package com.joy.nightdim

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.WindowManager

class DimService : Service() {

    companion object {
        const val ACTION_START = "com.joy.nightdim.START"
        const val ACTION_UPDATE = "com.joy.nightdim.UPDATE"
        const val ACTION_STOP = "com.joy.nightdim.STOP"
        const val ACTION_STEP_DOWN = "com.joy.nightdim.STEP_DOWN"
        const val ACTION_STEP_UP = "com.joy.nightdim.STEP_UP"
        const val ACTION_SET_TIMER = "com.joy.nightdim.SET_TIMER"

        const val EXTRA_DIM = "dim"
        const val EXTRA_WARM = "warm"
        const val EXTRA_TIMER_MIN = "timer_min"

        const val PREFS_NAME = "nightdim_prefs"
        const val KEY_DIM = "dim_level"
        const val KEY_WARM = "warm_level"

        private const val CHANNEL_ID = "nightdim_channel"
        private const val NOTIF_ID = 4041

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var currentDim: Int = 45
            private set

        @Volatile
        var currentWarm: Int = 35
            private set

        @Volatile
        var timerSecondsLeft: Int = 0
            private set

        var onStatusChanged: (() -> Unit)? = null
    }

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private val handler = Handler(Looper.getMainLooper())

    private val timerTick = object : Runnable {
        override fun run() {
            if (timerSecondsLeft > 0) {
                timerSecondsLeft--
                if (timerSecondsLeft <= 0) {
                    timerSecondsLeft = 0
                    stopOverlayAndService()
                } else {
                    if (timerSecondsLeft % 30 == 0) updateNotification()
                    onStatusChanged?.invoke()
                    handler.postDelayed(this, 1000L)
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        currentDim = prefs.getInt(KEY_DIM, 45).coerceIn(5, 85)
        currentWarm = prefs.getInt(KEY_WARM, 35).coerceIn(0, 100)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopOverlayAndService()
                return START_NOT_STICKY
            }
            ACTION_STEP_DOWN -> {
                currentDim = (currentDim - 10).coerceIn(5, 85)
                savePrefs()
                applyOverlayColor()
                updateNotification()
                onStatusChanged?.invoke()
                return START_STICKY
            }
            ACTION_STEP_UP -> {
                currentDim = (currentDim + 10).coerceIn(5, 85)
                savePrefs()
                applyOverlayColor()
                updateNotification()
                onStatusChanged?.invoke()
                return START_STICKY
            }
            ACTION_SET_TIMER -> {
                val mins = intent.getIntExtra(EXTRA_TIMER_MIN, 0)
                setAutoOffTimer(mins)
                if (isRunning) updateNotification()
                onStatusChanged?.invoke()
                return START_STICKY
            }
            ACTION_UPDATE -> {
                if (intent.hasExtra(EXTRA_DIM)) {
                    currentDim = intent.getIntExtra(EXTRA_DIM, currentDim).coerceIn(5, 85)
                }
                if (intent.hasExtra(EXTRA_WARM)) {
                    currentWarm = intent.getIntExtra(EXTRA_WARM, currentWarm).coerceIn(0, 100)
                }
                savePrefs()
                if (isRunning) {
                    applyOverlayColor()
                    updateNotification()
                }
                onStatusChanged?.invoke()
                return START_STICKY
            }
            else -> {
                if (intent?.hasExtra(EXTRA_DIM) == true) {
                    currentDim = intent.getIntExtra(EXTRA_DIM, currentDim).coerceIn(5, 85)
                }
                if (intent?.hasExtra(EXTRA_WARM) == true) {
                    currentWarm = intent.getIntExtra(EXTRA_WARM, currentWarm).coerceIn(0, 100)
                }
                savePrefs()
                startOverlayAndForeground()
                return START_STICKY
            }
        }
    }

    private fun startOverlayAndForeground() {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        createNotificationChannel()
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        if (overlayView == null) {
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val view = View(this)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            try {
                windowManager?.addView(view, params)
                overlayView = view
            } catch (_: Exception) {
                stopOverlayAndService()
                return
            }
        }

        isRunning = true
        applyOverlayColor()
        updateNotification()
        onStatusChanged?.invoke()
    }

    private fun applyOverlayColor() {
        val alpha = ((currentDim / 100f) * 218f).toInt().coerceIn(12, 218)
        val warmRatio = currentWarm / 100f
        val r = (warmRatio * 155f).toInt().coerceIn(0, 255)
        val g = (warmRatio * 58f).toInt().coerceIn(0, 255)
        val b = 0
        overlayView?.setBackgroundColor(Color.argb(alpha, r, g, b))
    }

    private fun setAutoOffTimer(minutes: Int) {
        handler.removeCallbacks(timerTick)
        timerSecondsLeft = (minutes * 60).coerceAtLeast(0)
        if (timerSecondsLeft > 0) {
            handler.postDelayed(timerTick, 1000L)
        }
    }

    private fun savePrefs() {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_DIM, currentDim)
            .putInt(KEY_WARM, currentWarm)
            .apply()
    }

    private fun stopOverlayAndService() {
        handler.removeCallbacks(timerTick)
        timerSecondsLeft = 0
        overlayView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        overlayView = null
        isRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        onStatusChanged?.invoke()
    }

    private fun createNotificationChannel() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(
            CHANNEL_ID,
            "NightDim Overlay",
            NotificationManager.IMPORTANCE_LOW
        )
        mgr.createNotificationChannel(ch)
    }

    private fun updateNotification() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(NOTIF_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val downIntent = PendingIntent.getService(
            this, 1,
            Intent(this, DimService::class.java).setAction(ACTION_STEP_DOWN),
            PendingIntent.FLAG_IMMUTABLE
        )
        val upIntent = PendingIntent.getService(
            this, 2,
            Intent(this, DimService::class.java).setAction(ACTION_STEP_UP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 3,
            Intent(this, DimService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )

        val timerText = if (timerSecondsLeft > 0) {
            " • অফ হবে ${(timerSecondsLeft + 59) / 60} মি. পর"
        } else {
            ""
        }

        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("NightDim চালু আছে")
            .setContentText("ডিম: $currentDim% | ওয়ার্ম: $currentWarm%$timerText")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentIntent(openIntent)
            .addAction(Notification.Action.Builder(null, "-১০%", downIntent).build())
            .addAction(Notification.Action.Builder(null, "+১০%", upIntent).build())
            .addAction(Notification.Action.Builder(null, "বন্ধ করুন", stopIntent).build())
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(timerTick)
        overlayView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        overlayView = null
        isRunning = false
        super.onDestroy()
    }
}

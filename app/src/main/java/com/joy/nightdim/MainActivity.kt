package com.joy.nightdim

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var tvStatus: TextView
    private lateinit var btnToggle: Button
    private lateinit var permCard: LinearLayout

    private lateinit var tvDimValue: TextView
    private lateinit var seekDim: SeekBar
    private lateinit var tvWarmValue: TextView
    private lateinit var seekWarm: SeekBar

    private lateinit var tvTimerStatus: TextView
    private var dimLevel = 45
    private var warmLevel = 35
    private var selectedTimerMin = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences(DimService.PREFS_NAME, Context.MODE_PRIVATE)
        dimLevel = if (DimService.isRunning) DimService.currentDim else prefs.getInt(DimService.KEY_DIM, 45)
        warmLevel = if (DimService.isRunning) DimService.currentWarm else prefs.getInt(DimService.KEY_WARM, 35)

        buildUi()
        requestNotifPermissionIfNeeded()

        DimService.onStatusChanged = {
            runOnUiThread {
                if (DimService.isRunning) {
                    dimLevel = DimService.currentDim
                    warmLevel = DimService.currentWarm
                    seekDim.progress = dimLevel
                    seekWarm.progress = warmLevel
                }
                syncUi()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        syncUi()
    }

    override fun onDestroy() {
        DimService.onStatusChanged = null
        super.onDestroy()
    }

    private fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 201)
            }
        }
    }

    private fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(this)

    private fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
        Toast.makeText(this, "NightDim-এর জন্য Display over other apps অনুমতি দিন", Toast.LENGTH_LONG).show()
    }

    private fun toggleNightDim() {
        if (DimService.isRunning) {
            val stopIntent = Intent(this, DimService::class.java).setAction(DimService.ACTION_STOP)
            startService(stopIntent)
        } else {
            if (!hasOverlayPermission()) {
                openOverlayPermissionSettings()
                return
            }
            val startIntent = Intent(this, DimService::class.java).apply {
                action = DimService.ACTION_START
                putExtra(DimService.EXTRA_DIM, dimLevel)
                putExtra(DimService.EXTRA_WARM, warmLevel)
            }
            startForegroundService(startIntent)
            if (selectedTimerMin > 0) {
                val timerIntent = Intent(this, DimService::class.java).apply {
                    action = DimService.ACTION_SET_TIMER
                    putExtra(DimService.EXTRA_TIMER_MIN, selectedTimerMin)
                }
                startService(timerIntent)
            }
        }
    }

    private fun pushLiveUpdate() {
        getSharedPreferences(DimService.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(DimService.KEY_DIM, dimLevel)
            .putInt(DimService.KEY_WARM, warmLevel)
            .apply()

        if (DimService.isRunning) {
            val upd = Intent(this, DimService::class.java).apply {
                action = DimService.ACTION_UPDATE
                putExtra(DimService.EXTRA_DIM, dimLevel)
                putExtra(DimService.EXTRA_WARM, warmLevel)
            }
            startService(upd)
        }
    }

    private fun applyPreset(dim: Int, warm: Int) {
        dimLevel = dim
        warmLevel = warm
        seekDim.progress = dimLevel
        seekWarm.progress = warmLevel
        tvDimValue.text = "$dimLevel%"
        tvWarmValue.text = "$warmLevel%"
        pushLiveUpdate()
        if (!DimService.isRunning && hasOverlayPermission()) {
            toggleNightDim()
        }
    }

    private fun setAutoTimer(mins: Int) {
        selectedTimerMin = mins
        if (DimService.isRunning) {
            val timerIntent = Intent(this, DimService::class.java).apply {
                action = DimService.ACTION_SET_TIMER
                putExtra(DimService.EXTRA_TIMER_MIN, mins)
            }
            startService(timerIntent)
        }
        syncUi()
    }

    private fun syncUi() {
        permCard.visibility = if (hasOverlayPermission()) View.GONE else View.VISIBLE

        if (DimService.isRunning) {
            tvStatus.text = "স্ক্রিন ডিমার চালু আছে"
            tvStatus.setTextColor(Color.parseColor("#34D399"))
            btnToggle.text = "বন্ধ করুন"
            btnToggle.setTextColor(Color.parseColor("#FFFFFF"))
            btnToggle.background = roundBg("#EF4444", 18)
        } else {
            tvStatus.text = "ডিমার বন্ধ আছে"
            tvStatus.setTextColor(Color.parseColor("#94A3B8"))
            btnToggle.text = "চালু করুন"
            btnToggle.setTextColor(Color.parseColor("#0B1020"))
            btnToggle.background = roundBg("#FBBF24", 18)
        }

        tvDimValue.text = "$dimLevel%"
        tvWarmValue.text = "$warmLevel%"

        val left = DimService.timerSecondsLeft
        tvTimerStatus.text = when {
            left > 0 -> "অটো-অফ টাইমার: ${(left + 59) / 60} মি. বাকি"
            selectedTimerMin > 0 -> "চালু করলে $selectedTimerMin মি. পর অটো-অফ হবে"
            else -> "অটো-অফ টাইমার: বন্ধ"
        }
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B1020"))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(32), dp(18), dp(24))
        }

        // Header
        root.addView(makeText("🌙 NightDim", 24f, "#F8FAFC", bold = true))
        root.addView(makeText("রাতের চোখের আরামের জন্য এক্সট্রা স্ক্রিন ডিমার", 13f, "#94A3B8").apply {
            setPadding(0, dp(4), 0, dp(16))
        })

        // Permission Card
        permCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg("#2A1810", 16, "#F59E0B")
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        permCard.addView(makeText("অন্য অ্যাপের ওপর কাজ করার অনুমতি দিন", 14f, "#FDE68A", bold = true))
        permCard.addView(makeText("সব অ্যাপ ও ভিডিওর ওপর আলো কমাতে একবার 'Display over other apps' অন করুন।", 12f, "#FCD34D").apply {
            setPadding(0, dp(4), 0, dp(10))
        })
        val btnPerm = makeButton("অনুমতি দিন", "#F59E0B", "#0B1020") {
            openOverlayPermissionSettings()
        }
        permCard.addView(btnPerm)
        root.addView(permCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        // Main Power Card
        val powerCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg("#131B2E", 20, "#24304A")
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        val statusCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tvStatus = makeText("ডিমার বন্ধ আছে", 16f, "#94A3B8", bold = true)
        statusCol.addView(tvStatus)
        statusCol.addView(makeText("নিরাপদ সীমা: সর্বোচ্চ ৮৫% ডিম", 12f, "#64748B"))
        powerCard.addView(statusCol, LinearLayout.LayoutParams(0, -2, 1f))

        btnToggle = Button(this).apply {
            text = "চালু করুন"
            textSize = 14f
            isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(18), dp(10), dp(18), dp(10))
            setOnClickListener { toggleNightDim() }
        }
        powerCard.addView(btnToggle)
        root.addView(powerCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        // Sliders Card
        val sliderCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg("#131B2E", 20, "#24304A")
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val dimRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        dimRow.addView(makeText("আলো কমানো (Dim)", 14f, "#F1F5F9", bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        tvDimValue = makeText("$dimLevel%", 14f, "#FBBF24", bold = true)
        dimRow.addView(tvDimValue)
        sliderCard.addView(dimRow)

        seekDim = SeekBar(this).apply {
            max = 85
            progress = dimLevel
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p.coerceAtLeast(5)
                    dimLevel = v
                    tvDimValue.text = "$v%"
                    if (fromUser) pushLiveUpdate()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        sliderCard.addView(seekDim, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(6)
            bottomMargin = dp(16)
        })

        val warmRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        warmRow.addView(makeText("ওয়ার্ম ফিল্টার (নীল আলো কমায়)", 14f, "#F1F5F9", bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        tvWarmValue = makeText("$warmLevel%", 14f, "#FB923C", bold = true)
        warmRow.addView(tvWarmValue)
        sliderCard.addView(warmRow)

        seekWarm = SeekBar(this).apply {
            max = 100
            progress = warmLevel
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    warmLevel = p
                    tvWarmValue.text = "$p%"
                    if (fromUser) pushLiveUpdate()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        sliderCard.addView(seekWarm, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        root.addView(sliderCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        // Presets Card
        val presetCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg("#131B2E", 20, "#24304A")
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        presetCard.addView(makeText("কুইক প্রিসেট", 14f, "#F1F5F9", bold = true))

        val pRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        pRow1.addView(makePresetChip("হালকা (২৫%)") { applyPreset(25, 20) }, weightLp(1f, right = 6))
        pRow1.addView(makePresetChip("মাঝারি (৫০%)") { applyPreset(50, 35) }, weightLp(1f, right = 6))
        pRow1.addView(makePresetChip("গভীর রাত (৭৫%)") { applyPreset(75, 55) }, weightLp(1f))
        presetCard.addView(pRow1)

        val pRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        pRow2.addView(makePresetChip("রিডিং ওয়ার্ম (৪০% + ৭৫% ওয়ার্ম)") { applyPreset(40, 75) }, weightLp(1f))
        presetCard.addView(pRow2)
        root.addView(presetCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        // Auto-Off Timer Card
        val timerCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg("#131B2E", 20, "#24304A")
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        tvTimerStatus = makeText("অটো-অফ টাইমার: বন্ধ", 14f, "#F1F5F9", bold = true)
        timerCard.addView(tvTimerStatus)
        val tRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        tRow.addView(makePresetChip("অফ") { setAutoTimer(0) }, weightLp(1f, right = 6))
        tRow.addView(makePresetChip("৩০ মি.") { setAutoTimer(30) }, weightLp(1f, right = 6))
        tRow.addView(makePresetChip("১ ঘণ্টা") { setAutoTimer(60) }, weightLp(1f, right = 6))
        tRow.addView(makePresetChip("২ ঘণ্টা") { setAutoTimer(120) }, weightLp(1f))
        timerCard.addView(tRow)
        root.addView(timerCard)

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun weightLp(w: Float, right: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w).apply {
            rightMargin = dp(right)
        }

    private fun makePresetChip(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.parseColor("#E2E8F0"))
            background = roundBg("#1E293B", 14, "#334155")
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(dp(8), dp(10), dp(8), dp(10))
            setOnClickListener { onClick() }
        }
    }

    private fun makeButton(label: String, bg: String, fg: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 13f
            isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor(fg))
            background = roundBg(bg, 14)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener { onClick() }
        }
    }

    private fun makeText(txt: String, size: Float, colorHex: String, bold: Boolean = false): TextView {
        return TextView(this).apply {
            text = txt
            textSize = size
            setTextColor(Color.parseColor(colorHex))
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }
    }

    private fun roundBg(colorHex: String, radiusDp: Int, strokeHex: String? = null): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(colorHex))
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeHex != null) setStroke(dp(1), Color.parseColor(strokeHex))
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
}

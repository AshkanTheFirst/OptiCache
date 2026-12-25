// Copyright (c) 2026 AshkanTheFirst (https://github.com/AshkanTheFirst). All Rights Reserved.

package com.opticache.cleaner.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.opticache.cleaner.model.CleanProgress
import com.opticache.cleaner.util.ByteFormatter

/**
 * Lightweight native-View floating HUD pill shown only while cleaning is running
 * and SYSTEM_ALERT_WINDOW is granted. Zero Compose overhead inside the overlay window.
 */
class OverlayController(private val context: Context) {

    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var rootView: LinearLayout? = null
    private var titleText: TextView? = null
    private var subtitleText: TextView? = null
    private var progressBar: ProgressBar? = null

    fun show(onStopClicked: () -> Unit) {
        if (rootView != null) return
        if (!Settings.canDrawOverlays(context)) return

        val isFa = context.resources.configuration.locales[0]?.language == "fa"
        val dp = { v: Int ->
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                v.toFloat(),
                context.resources.displayMetrics,
            ).toInt()
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE141B24"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#4487CFF9"))
            }
            elevation = dp(10).toFloat()
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val textColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val title = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            text = if (isFa) "در حال پاک‌سازی کش..." else "OptiCache Cleaning..."
        }

        val subtitle = TextView(context).apply {
            setTextColor(Color.parseColor("#B0CADC"))
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            text = ""
        }

        textColumn.addView(title)
        textColumn.addView(subtitle)

        val stopButton = TextView(context).apply {
            setTextColor(Color.parseColor("#FFB4AB"))
            textSize = 13f
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#33FF5449"))
                cornerRadius = dp(12).toFloat()
            }
            text = if (isFa) "توقف" else "Stop"
            setOnClickListener { onStopClicked() }
        }

        topRow.addView(textColumn)
        topRow.addView(stopButton)

        val bar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            progress = 0
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(4),
            ).apply {
                topMargin = dp(8)
            }
        }

        container.addView(topRow)
        container.addView(bar)

        val params = WindowManager.LayoutParams(
            (context.resources.displayMetrics.widthPixels * 0.90f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // Keep at the bottom so APP INFO header and CLEAR CACHE buttons stay unobstructed.
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(24)
        }

        runCatching {
            windowManager.addView(container, params)
            rootView = container
            titleText = title
            subtitleText = subtitle
            progressBar = bar
        }
    }

    fun update(progress: CleanProgress) {
        val view = rootView ?: return
        val isFa = context.resources.configuration.locales[0]?.language == "fa"
        view.post {
            val pct = if (progress.totalCount > 0) {
                ((progress.currentIndex.toFloat() / progress.totalCount) * 100).toInt().coerceIn(0, 100)
            } else {
                0
            }
            progressBar?.progress = pct
            titleText?.text = if (isFa) {
                "(${progress.currentIndex}/${progress.totalCount}) ${progress.currentAppName}"
            } else {
                "Cleaning ${progress.currentIndex}/${progress.totalCount}: ${progress.currentAppName}"
            }
            val freed = ByteFormatter.format(progress.reclaimedBytes, isFa)
            subtitleText?.text = if (isFa) {
                "آزادشده تا این لحظه: $freed"
            } else {
                "Freed so far: $freed"
            }
        }
    }

    fun hide() {
        val view = rootView ?: return
        rootView = null
        titleText = null
        subtitleText = null
        progressBar = null
        runCatching {
            view.visibility = View.GONE
            windowManager.removeViewImmediate(view)
        }
    }
}

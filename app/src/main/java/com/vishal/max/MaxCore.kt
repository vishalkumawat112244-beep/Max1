package com.vishal.max

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs

// ---------------------------------------------------------------
// Settings aur memory store karne ke liye
// ---------------------------------------------------------------
object MaxPrefs {
    private const val PREFS = "max_prefs"

    const val USER_NAME = "user_name"
    const val GEMINI_KEY = "gemini_key"
    const val GEMINI_MODEL = "gemini_model"
    const val CARTESIA_KEY = "cartesia_key"
    const val CARTESIA_VOICE = "cartesia_voice"
    const val CARTESIA_MODEL = "cartesia_model"
    const val CARTESIA_VERSION = "cartesia_version"
    const val MEMORY = "memory"

    const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
    const val DEFAULT_CARTESIA_MODEL = "sonic-multilingual"
    const val DEFAULT_CARTESIA_VERSION = "2024-06-10"

    fun get(context: Context, key: String, fallback: String = ""): String {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return sp.getString(key, fallback) ?: fallback
    }

    fun put(context: Context, key: String, value: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, value).apply()
    }
}

// ---------------------------------------------------------------
// UI aur service ke beech live state
// ---------------------------------------------------------------
object MaxBus {
    val listening = MutableStateFlow(false)
    val level = MutableStateFlow(0f)
    val status = MutableStateFlow("Mic dabakar bolna shuru karein")
}

// ---------------------------------------------------------------
// App band ya background mein hone par floating orb bubble
// ---------------------------------------------------------------
object MaxBubble {
    private var view: View? = null
    private var wm: WindowManager? = null

    fun show(context: Context) {
        if (view != null) {
            return
        }
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(context)) {
            return
        }
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val sizePx = (64 * context.resources.displayMetrics.density).toInt()

        val orb = object : View(context) {
            override fun onDraw(canvas: android.graphics.Canvas) {
                super.onDraw(canvas)
                val cx = width / 2f
                val cy = height / 2f
                val r = (minOf(width, height) / 2f) - 4f

                val bgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    style = android.graphics.Paint.Style.FILL
                    shader = android.graphics.RadialGradient(
                        cx, cy, r,
                        intArrayOf(
                            android.graphics.Color.parseColor("#0D3B5E"),
                            android.graphics.Color.parseColor("#03101C")
                        ),
                        null,
                        android.graphics.Shader.TileMode.CLAMP
                    )
                }
                canvas.drawCircle(cx, cy, r, bgPaint)

                val ringPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    style = android.graphics.Paint.Style.STROKE
                    strokeWidth = 5f
                    color = android.graphics.Color.parseColor("#00E5FF")
                }
                canvas.drawCircle(cx, cy, r - 2f, ringPaint)

                val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE
                    textSize = r * 0.55f
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                }
                val textY = cy - ((textPaint.descent() + textPaint.ascent()) / 2f)
                canvas.drawText("M", cx, textY, textPaint)
            }
        }

        val container = FrameLayout(context)
        container.addView(orb, FrameLayout.LayoutParams(sizePx, sizePx))

        val type = if (Build.VERSION.SDK_INT >= 26) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 320
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moved = true
                    }
                    params.x = startX + dx
                    params.y = startY + dy
                    try {
                        windowManager.updateViewLayout(container, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val intent = Intent(context, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        context.startActivity(intent)
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager.addView(container, params)
            view = container
            wm = windowManager
        } catch (_: Exception) {
        }
    }

    fun hide(context: Context) {
        val v = view ?: return
        try {
            (wm ?: context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v)
        } catch (_: Exception) {
        }
        view = null
        wm = null
    }
}

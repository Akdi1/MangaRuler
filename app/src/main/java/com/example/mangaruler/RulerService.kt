package com.example.mangaruler

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.*
import android.widget.*
import kotlin.math.abs

class RulerService : Service() {

    companion object {
        const val SHOW = "SHOW"
        const val STOP = "STOP"
        const val TOGGLE_HIDDEN = "TOGGLE_HIDDEN"
        const val TOGGLE_LOCK = "TOGGLE_LOCK"
        const val SCREENSHOT = "SCREENSHOT"
        const val REFRESH = "com.example.mangaruler.REFRESH"
        private const val CHANNEL = "manga_ruler"
        private const val NOTIFICATION = 77

        /** Touches only pass through a window on Android 12+ when it is not more opaque than this. */
        private const val PASS_THROUGH_ALPHA = 0.8f
    }

    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private val guides = mutableListOf<View>()
    private val lines = mutableListOf<Pair<View, WindowManager.LayoutParams>>()
    private var toolbar: View? = null
    private var lockButton: ToolButton? = null
    private var hidden = false
    private var capturing = false

    private val prefs by lazy { getSharedPreferences("ruler", MODE_PRIVATE) }
    private val locked get() = prefs.getBoolean("locked", false)
    private val density get() = resources.displayMetrics.density

    private val receiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (i?.action == REFRESH) rebuild()
        }
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Manga Ruler", NotificationManager.IMPORTANCE_LOW)
            )
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, android.content.IntentFilter(REFRESH), RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(receiver, android.content.IntentFilter(REFRESH))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            removeViews()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION, notification())
        when (intent?.action) {
            TOGGLE_HIDDEN -> toggleHidden()
            TOGGLE_LOCK -> toggleLock()
            SCREENSHOT -> screenshot()
            // SHOW, or a restart by the system without an intent.
            else -> {
                hidden = false
                rebuild()
            }
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (toolbar != null) rebuild()
    }

    private fun toggleHidden() {
        if (toolbar == null) rebuild()
        hidden = !hidden
        applyVisibility()
        updateNotification()
    }

    private fun toggleLock() {
        prefs.edit().putBoolean("locked", !locked).apply()
        if (toolbar == null) rebuild()
        lines.forEach { (view, lp) ->
            applyLock(lp)
            wm.updateViewLayout(view, lp)
        }
        lockButton?.apply {
            active = locked
            invalidate()
        }
        Toast.makeText(this, if (locked) "الخطان مقفلان" else "الخطان قابلان للسحب", Toast.LENGTH_SHORT).show()
        updateNotification()
    }

    /** Hides every window, asks the system for a normal screenshot, then restores them. */
    private fun screenshot() {
        if (capturing) return
        if (Build.VERSION.SDK_INT < 28) {
            Toast.makeText(this, "لقطة الزر تحتاج أندرويد 9 أو أحدث.", Toast.LENGTH_LONG).show()
            return
        }
        if (!ScreenshotService.isEnabled) {
            Toast.makeText(this, "فعّل «Manga Ruler — لقطة نظيفة» من إمكانية الوصول.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        capturing = true
        applyVisibility()
        // Give the screen time to redraw without the overlays before and during the capture.
        handler.postDelayed({
            val taken = ScreenshotService.takeScreenshot()
            handler.postDelayed({
                capturing = false
                applyVisibility()
                if (!taken) Toast.makeText(this, "تعذر التقاط الشاشة.", Toast.LENGTH_SHORT).show()
            }, 1200)
        }, 300)
    }

    private fun applyVisibility() {
        guides.forEach { it.visibility = if (hidden || capturing) View.GONE else View.VISIBLE }
        toolbar?.visibility = if (capturing) View.GONE else View.VISIBLE
    }

    private fun applyLock(lp: WindowManager.LayoutParams) {
        if (locked) {
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            lp.alpha = PASS_THROUGH_ALPHA
        } else {
            lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            lp.alpha = 1f
        }
    }

    private fun params(width: Int, height: Int, gravity: Int): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= 26) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        return WindowManager.LayoutParams(
            width, height, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { this.gravity = gravity }
    }

    private fun rebuild() {
        removeViews()
        if (!Settings.canDrawOverlays(this)) return
        addLine("topY", 220)
        addLine("bottomY", 850)
        addScale()
        addToolbar()
        applyVisibility()
    }

    private fun addLine(key: String, initialY: Int) {
        val touchHeight = (34 * density).toInt()
        val color = prefs.getInt("color", Color.RED)
        val alpha = prefs.getInt("alpha", 90) * 255 / 100

        val root = FrameLayout(this)
        val line = View(this).apply { setBackgroundColor((color and 0x00FFFFFF) or (alpha shl 24)) }
        val thickness = (prefs.getInt("thickness", 2) * density).toInt().coerceAtLeast(1)
        root.addView(line, FrameLayout.LayoutParams(-1, thickness, Gravity.CENTER))

        fun maxY() = (resources.displayMetrics.heightPixels - touchHeight).coerceAtLeast(0)
        val lp = params(-1, touchHeight, Gravity.TOP or Gravity.LEFT)
        lp.y = prefs.getInt(key, initialY).coerceIn(0, maxY())
        applyLock(lp)

        var downY = 0f
        var startY = 0
        root.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    startY = lp.y
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.y = (startY + event.rawY - downY).toInt().coerceIn(0, maxY())
                    wm.updateViewLayout(root, lp)
                }
                MotionEvent.ACTION_UP -> prefs.edit().putInt(key, lp.y).apply()
            }
            true
        }

        wm.addView(root, lp)
        guides.add(root)
        lines.add(root to lp)
    }

    private fun addScale() {
        val view = ScaleView(this)
        val lp = params((54 * density).toInt(), -1, Gravity.RIGHT or Gravity.CENTER_VERTICAL)
        lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        lp.alpha = PASS_THROUGH_ALPHA
        wm.addView(view, lp)
        guides.add(view)
    }

    /** The floating bar: hide, lock, screenshot. Drag any of its buttons to move it. */
    private fun addToolbar() {
        val size = (prefs.getInt("buttonSize", 44).coerceIn(32, 64) * density).toInt()
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = size / 2f
                setColor(Color.rgb(24, 26, 32))
                setStroke(density.toInt().coerceAtLeast(1), Color.argb(90, 255, 255, 255))
            }
            alpha = prefs.getInt("buttonOpacity", 80).coerceIn(20, 100) / 100f
        }
        val lp = params(-2, -2, Gravity.RIGHT or Gravity.BOTTOM)
        lp.x = prefs.getInt("buttonX", (12 * density).toInt())
        lp.y = prefs.getInt("buttonY", (170 * density).toInt())

        fun add(button: ToolButton, description: String, action: () -> Unit) {
            button.contentDescription = description
            makeDraggable(button, bar, lp, action)
            bar.addView(button, LinearLayout.LayoutParams(size, size))
        }
        add(ToolButton(this, ToolButton.EYE), "إخفاء أو إظهار المسطرة") { toggleHidden() }
        val lock = ToolButton(this, ToolButton.LOCK).apply { active = locked }
        lockButton = lock
        add(lock, "قفل الخطين") { toggleLock() }
        add(ToolButton(this, ToolButton.CAMERA), "لقطة شاشة نظيفة") { screenshot() }

        wm.addView(bar, lp)
        toolbar = bar
    }

    private fun makeDraggable(button: View, bar: View, lp: WindowManager.LayoutParams, action: () -> Unit) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        button.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        val screen = resources.displayMetrics
                        lp.x = (startX - dx.toInt()).coerceIn(0, (screen.widthPixels - bar.width).coerceAtLeast(0))
                        lp.y = (startY - dy.toInt()).coerceIn(0, (screen.heightPixels - bar.height).coerceAtLeast(0))
                        wm.updateViewLayout(bar, lp)
                    }
                }
                MotionEvent.ACTION_UP ->
                    if (moved) prefs.edit().putInt("buttonX", lp.x).putInt("buttonY", lp.y).apply() else action()
            }
            true
        }
    }

    private fun serviceAction(action: String, code: Int): PendingIntent = PendingIntent.getService(
        this, code, Intent(this, RulerService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun notification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_menu_crop)
            .setContentTitle("Manga Ruler")
            .setContentText(if (locked) "الخطان مقفلان" else "مسطرة المانهوا تعمل")
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_view, if (hidden) "إظهار" else "إخفاء", serviceAction(TOGGLE_HIDDEN, 1))
            .addAction(android.R.drawable.ic_lock_lock, if (locked) "فتح القفل" else "قفل", serviceAction(TOGGLE_LOCK, 3))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "إيقاف", serviceAction(STOP, 2))
            .build()
    }

    private fun updateNotification() {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification())
    }

    private fun removeViews() {
        (guides + listOfNotNull(toolbar)).forEach {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        guides.clear()
        lines.clear()
        toolbar = null
        lockButton = null
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        removeViews()
        try {
            unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private class ToolButton(context: Context, private val kind: Int) : View(context) {
        companion object {
            const val EYE = 0
            const val LOCK = 1
            const val CAMERA = 2
        }

        var active = false

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            paint.color = if (active) Color.rgb(255, 198, 74) else Color.WHITE
            // Icons are drawn on a 24x24 grid centred in the button.
            val unit = minOf(width, height) / 40f
            canvas.save()
            canvas.translate(width / 2f - 12 * unit, height / 2f - 12 * unit)
            canvas.scale(unit, unit)
            paint.strokeWidth = 2f
            when (kind) {
                EYE -> {
                    val eye = Path().apply {
                        moveTo(2f, 12f)
                        cubicTo(7f, 4f, 17f, 4f, 22f, 12f)
                        cubicTo(17f, 20f, 7f, 20f, 2f, 12f)
                    }
                    canvas.drawPath(eye, paint)
                    canvas.drawCircle(12f, 12f, 3f, paint)
                }
                LOCK -> {
                    canvas.drawRoundRect(RectF(5f, 11f, 19f, 21f), 2f, 2f, paint)
                    val shackle = Path().apply {
                        moveTo(8f, 11f)
                        lineTo(8f, 7f)
                        cubicTo(8f, 1.5f, 16f, 1.5f, 16f, 7f)
                        if (active) lineTo(16f, 11f)
                    }
                    canvas.drawPath(shackle, paint)
                }
                CAMERA -> {
                    canvas.drawRoundRect(RectF(2f, 7f, 22f, 20f), 3f, 3f, paint)
                    canvas.drawLine(8f, 7f, 9.5f, 4f, paint)
                    canvas.drawLine(9.5f, 4f, 14.5f, 4f, paint)
                    canvas.drawLine(14.5f, 4f, 16f, 7f, paint)
                    canvas.drawCircle(12f, 13.5f, 3.5f, paint)
                }
            }
            canvas.restore()
        }
    }

    /** The vertical percentage scale: black, with a thin white edge so it stays readable on dark panels. */
    private class ScaleView(context: Context) : View(context) {

        private val density = resources.displayMetrics.density

        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(200, 255, 255, 255)
            strokeWidth = 2f * density
        }
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            strokeWidth = 1f * density
        }
        private val middle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(229, 9, 32)
            strokeWidth = 1.5f * density
        }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 11f * density
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        private val textEdge = Paint(text).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2.5f * density
        }

        private fun label(canvas: Canvas, value: String, x: Float, y: Float) {
            canvas.drawText(value, x, y, textEdge)
            canvas.drawText(value, x, y, text)
        }

        override fun onDraw(canvas: Canvas) {
            val h = height.toFloat()
            val x = width / 2f + 6 * density

            canvas.drawLine(x, 0f, x, h, edge)
            for (i in 0..100 step 5) {
                val y = h * i / 100f
                val half = (if (i % 10 == 0) 11f else 6f) * density
                canvas.drawLine(x - half, y, x + half, y, edge)
            }
            canvas.drawLine(x, 0f, x, h, line)
            for (i in 0..100 step 5) {
                val y = h * i / 100f
                val long = i % 10 == 0
                val half = (if (long) 11f else 6f) * density
                canvas.drawLine(x - half, y, x + half, y, if (i == 50) middle else line)
                if (long && i != 50) label(canvas, "$i", x - 22f * density, y.coerceIn(9 * density, h - 9 * density) + 4f * density)
            }
            canvas.drawCircle(x, h / 2f, 4f * density, middle)
            label(canvas, "50%", x - 24f * density, h / 2f + 4f * density)
        }
    }
}

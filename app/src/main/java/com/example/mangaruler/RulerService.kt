
package com.example.mangaruler

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.*
import android.widget.*
import kotlin.math.abs

class RulerService : Service() {

    companion object {
        const val SHOW = "SHOW"
        const val HIDE = "HIDE"
        const val HIDE_ALL = "HIDE_ALL"
        const val SHOW_ALL = "SHOW_ALL"
        const val STOP = "STOP"
        const val REFRESH = "com.example.mangaruler.REFRESH"
        const val CHANNEL = "manga_ruler"
        const val NOTIFICATION = 77
    }

    private lateinit var wm: WindowManager

    private val allViews = mutableListOf<View>()
    private val guideViews = mutableListOf<View>()

    private var hidden = false
    private var allHidden = false

    private val prefs by lazy {
        getSharedPreferences("ruler", MODE_PRIVATE)
    }

    private val receiver =
        object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                if (i?.action == REFRESH) rebuild()
            }
        }

    override fun onCreate() {
        super.onCreate()

        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL,
                "Manga Ruler",
                NotificationManager.IMPORTANCE_LOW
            )

            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }

        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                receiver,
                android.content.IntentFilter(REFRESH),
                RECEIVER_NOT_EXPORTED
            )
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(
                receiver,
                android.content.IntentFilter(REFRESH)
            )
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        when (intent?.action) {
            STOP -> {
                removeViews()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            HIDE -> {
                hidden = true
                updateGuideVisibility()
            }

            SHOW -> {
                hidden = false
                updateGuideVisibility()
            }

            HIDE_ALL -> {
                allHidden = true
                removeViews()
            }

            SHOW_ALL -> {
                allHidden = false
                rebuild()
            }

            REFRESH -> rebuild()
        }

        startForeground(NOTIFICATION, notification())
        return START_STICKY
    }

    private fun notification(): Notification {
        val action = if (allHidden) SHOW_ALL else HIDE_ALL
        val label = if (allHidden) "إظهار المسطرة" else "إخفاء المسطرة"

        val pi = PendingIntent.getService(
            this,
            1,
            Intent(this, RulerService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val stop = PendingIntent.getService(
            this,
            2,
            Intent(this, RulerService::class.java).setAction(STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val builder =
            if (Build.VERSION.SDK_INT >= 26) {
                Notification.Builder(this, CHANNEL)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(this)
            }

        return builder
            .setSmallIcon(android.R.drawable.ic_menu_crop)
            .setContentTitle("Manga Ruler")
            .setContentText("مسطرة المانهوا")
            .setOngoing(true)
            .addAction(
                android.R.drawable.ic_menu_view,
                label,
                pi
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "إيقاف",
                stop
            )
            .build()
    }

    private fun windowType(): Int {
        return if (Build.VERSION.SDK_INT >= 26) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun baseParams(
        width: Int,
        height: Int,
        gravity: Int,
        x: Int = 0,
        y: Int = 0
    ): WindowManager.LayoutParams {

        return WindowManager.LayoutParams(
            width,
            height,
            windowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            this.gravity = gravity
            this.x = x
            this.y = y
        }
    }

    private fun rebuild() {
        removeViews()

        if (allHidden) return

        addHorizontalRuler(
            "top",
            prefs.getInt("topY", 220)
        )

        addHorizontalRuler(
            "bottom",
            prefs.getInt("bottomY", 850)
        )

        addVerticalRuler()

        // زر التحكم العائم الوحيد
        addFloatingButton()
        
        updateGuideVisibility()
    }

    private fun addHorizontalRuler(
        key: String,
        initialY: Int
    ) {
        val density = resources.displayMetrics.density
        val touchHeight = (34 * density).toInt()

        val lineHeight = (
            prefs.getInt("thickness", 2) * density
        ).toInt().coerceAtLeast(1)

        val color = prefs.getInt("color", Color.RED)
        val alpha = prefs.getInt("alpha", 90) * 255 / 100

        val root = FrameLayout(this)

        val line = View(this).apply {
            setBackgroundColor(
                (color and 0x00FFFFFF) or (alpha shl 24)
            )
        }

        root.addView(
            line,
            FrameLayout.LayoutParams(
                -1,
                lineHeight,
                Gravity.CENTER
            )
        )

        val lp = baseParams(
            -1,
            touchHeight,
            Gravity.TOP or Gravity.START,
            y = initialY.coerceIn(
                0,
                resources.displayMetrics.heightPixels - touchHeight
            )
        )

        root.setOnTouchListener(object : View.OnTouchListener {
            private var downY = 0f
            private var startY = 0

            override fun onTouch(
                v: View?,
                event: MotionEvent
            ): Boolean {

                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downY = event.rawY
                        startY = lp.y
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        lp.y = (
                            startY + event.rawY - downY
                        ).toInt().coerceIn(
                            0,
                            resources.displayMetrics.heightPixels - touchHeight
                        )

                        wm.updateViewLayout(root, lp)
                        return true
                    }

                    MotionEvent.ACTION_UP -> {
                        prefs.edit()
                            .putInt(
                                if (key == "top") "topY" else "bottomY",
                                lp.y
                            )
                            .apply()
                        return true
                    }
                }

                return true
            }
        })

        wm.addView(root, lp)
        allViews.add(root)
        guideViews.add(root)
    }

    private fun addVerticalRuler() {
        val density = resources.displayMetrics.density
        val ruler = VerticalRulerView(this)

        val width = (54 * density).toInt()

        val lp = baseParams(
            width,
            -1,
            Gravity.END or Gravity.CENTER_VERTICAL,
            x = 0
        ).apply {
            flags = flags or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }

        wm.addView(ruler, lp)
        allViews.add(ruler)
        guideViews.add(ruler)
    }

    // إنشاء الزر الدائري العائم
    private fun addFloatingButton() {
        val density = resources.displayMetrics.density

        val sizeDp = prefs.getInt("buttonSize", 44)
            .coerceIn(32, 64)

        val opacity = prefs.getInt("buttonOpacity", 70)
            .coerceIn(10, 100)

        val size = (sizeDp * density).toInt()

        val button = ToggleIconView(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(42, 46, 55))
            }

            alpha = opacity / 100f
            contentDescription = "إخفاء أو إظهار المسطرة"
        }

        val lp = baseParams(
            size,
            size,
            Gravity.END or Gravity.BOTTOM,
            x = prefs.getInt(
                "buttonX",
                (12 * density).toInt()
            ),
            y = prefs.getInt(
                "buttonY",
                (170 * density).toInt()
            )
        )

        button.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var startX = 0
            private var startY = 0
            private var moved = false

            private val touchSlop =
                ViewConfiguration.get(this@RulerService)
                    .scaledTouchSlop

            override fun onTouch(
                v: View?,
                event: MotionEvent
            ): Boolean {

                when (event.action) {

                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        startX = lp.x
                        startY = lp.y
                        moved = false
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY

                        if (abs(dx) > touchSlop ||
                            abs(dy) > touchSlop) {
                            moved = true
                        }

                        if (moved) {
                            val maxX = (
                                resources.displayMetrics.widthPixels - size
                            ).coerceAtLeast(0)

                            val maxY = (
                                resources.displayMetrics.heightPixels - size
                            ).coerceAtLeast(0)

                            lp.x = (
                                startX - dx.toInt()
                            ).coerceIn(0, maxX)

                            lp.y = (
                                startY - dy.toInt()
                            ).coerceIn(0, maxY)

                            wm.updateViewLayout(button, lp)
                        }

                        return true
                    }

                    MotionEvent.ACTION_UP -> {
                        val duration =
                            event.eventTime - event.downTime

                        if (moved) {
                            prefs.edit()
                                .putInt("buttonX", lp.x)
                                .putInt("buttonY", lp.y)
                                .apply()

                        } else if (
                            duration >= ViewConfiguration.getLongPressTimeout()
                        ) {
                            openButtonSettings(button, lp)

                        } else {
                            hidden = !hidden
                            updateGuideVisibility()
                        }

                        return true
                    }

                    MotionEvent.ACTION_CANCEL -> return true
                }

                return true
            }
        })

        wm.addView(button, lp)
        allViews.add(button)
    }

    // إعدادات حجم الزر وشفافيته
    private fun openButtonSettings(
        button: View,
        lp: WindowManager.LayoutParams
    ) {
        val density = resources.displayMetrics.density

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                (20 * density).toInt(),
                (12 * density).toInt(),
                (20 * density).toInt(),
                (8 * density).toInt()
            )
        }

        val sizeLabel = TextView(this).apply {
            text = "حجم الزر: ${prefs.getInt("buttonSize", 44)}"
            textSize = 16f
        }

        val sizeSeek = SeekBar(this).apply {
            max = 32
            progress = prefs.getInt("buttonSize", 44) - 32
        }

        val opacityLabel = TextView(this).apply {
            text = "الشفافية: ${prefs.getInt("buttonOpacity", 70)}%"
            textSize = 16f
        }

        val opacitySeek = SeekBar(this).apply {
            max = 90
            progress = prefs.getInt("buttonOpacity", 70) - 10
        }

        layout.addView(sizeLabel)
        layout.addView(sizeSeek)
        layout.addView(opacityLabel)
        layout.addView(opacitySeek)

        sizeSeek.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    val value = progress + 32
                    sizeLabel.text = "حجم الزر: $value"

                    val px = (value * density).toInt()
                    lp.width = px
                    lp.height = px

                    try {
                        wm.updateViewLayout(button, lp)
                    } catch (_: Exception) {
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    prefs.edit()
                        .putInt("buttonSize", sizeSeek.progress + 32)
                        .apply()
                }
            }
        )

        opacitySeek.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    val value = progress + 10
                    opacityLabel.text = "الشفافية: $value%"
                    button.alpha = value / 100f
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    prefs.edit()
                        .putInt(
                            "buttonOpacity",
                            opacitySeek.progress + 10
                        )
                        .apply()
                }
            }
        )

        AlertDialog.Builder(this)
            .setTitle("إعدادات الزر العائم")
            .setView(layout)
            .setPositiveButton("حفظ") { _, _ ->
                prefs.edit()
                    .putInt("buttonSize", sizeSeek.progress + 32)
                    .putInt("buttonOpacity", opacitySeek.progress + 10)
                    .apply()
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun updateGuideVisibility() {
        guideViews.forEach {
            it.visibility =
                if (hidden) View.GONE else View.VISIBLE
        }
    }

    private fun removeViews() {
        allViews.forEach {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }

        allViews.clear()
        guideViews.clear()
    }

    override fun onDestroy() {
        removeViews()

        try {
            unregisterReceiver(receiver)
        } catch (_: Exception) {
        }

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // أيقونة العين داخل الزر الدائري
    private class ToggleIconView(context: Context) : View(context) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2.2f * resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private val pupilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val cx = width / 2f
            val cy = height / 2f
            val density = resources.displayMetrics.density

            val path = Path().apply {
                moveTo(cx - 12f * density, cy)
                cubicTo(
                    cx - 5f * density,
                    cy - 10f * density,
                    cx + 5f * density,
                    cy - 10f * density,
                    cx + 12f * density,
                    cy
                )
                cubicTo(
                    cx + 5f * density,
                    cy + 10f * density,
                    cx - 5f * density,
                    cy + 10f * density,
                    cx - 12f * density,
                    cy
                )
            }

            canvas.drawPath(path, paint)

            canvas.drawCircle(
                cx,
                cy,
                3.5f * density,
                pupilPaint
            )
        }
    }

    // المسطرة العمودية
    private class VerticalRulerView(context: Context) : View(context) {

        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeWidth = 2f
            alpha = 220
        }

        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 11f * resources.displayMetrics.density
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }

        private val middlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.YELLOW
            strokeWidth = 3f
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val density = resources.displayMetrics.density
            val w = width.toFloat()
            val h = height.toFloat()

            val centerX = w / 2f

            canvas.drawLine(
                centerX,
                0f,
                centerX,
                h,
                linePaint
            )

            for (i in 0..100 step 5) {
                val y = h * i / 100f
                val longTick = i % 10 == 0

                val tickLength =
                    if (longTick) 15f * density
                    else 7f * density

                val paint =
                    if (i == 50) middlePaint else linePaint

                canvas.drawLine(
                    centerX - tickLength,
                    y,
                    centerX + tickLength,
                    y,
                    paint
                )

                
                if (longTick) {
                    canvas.drawText(
                        "$i",
                        centerX - 22f * density,
                        y + 4f * density,
                        textPaint
                    )
                }
            }

            val middleY = h / 2f

            canvas.drawCircle(
                centerX,
                middleY,
                5f * density,
                middlePaint
            )

            canvas.drawText(
                "50%",
                centerX,
                middleY - 10f * density,
                textPaint
            )
        }
    }
}


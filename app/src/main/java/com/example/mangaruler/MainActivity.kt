package com.example.mangaruler

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {

    private val prefs by lazy { getSharedPreferences("ruler", MODE_PRIVATE) }
    private lateinit var overlayStatus: Button
    private lateinit var captureStatus: Button

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 41)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(16), dp(24), dp(16), dp(24))
        }
        root.addView(text("Manga Ruler", 28f).apply { typeface = Typeface.DEFAULT_BOLD })
        root.addView(text("مسطرة المانهوا", 15f, Color.LTGRAY))

        card(root, "1. الأذونات") { box ->
            overlayStatus = button("") {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            captureStatus = button("") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            box.addView(overlayStatus)
            box.addView(captureStatus)
        }

        card(root, "2. التشغيل") { box ->
            box.addView(button("تشغيل المسطرة", primary = true) { start() })
            box.addView(button("إيقاف المسطرة") {
                startService(Intent(this, RulerService::class.java).setAction(RulerService.STOP))
            })
        }

        card(root, "3. شكل الخطين") { box ->
            val colors = listOf(
                "أحمر" to 0xFFFF3B30.toInt(), "أسود" to Color.BLACK, "أخضر" to 0xFF00D084.toInt(),
                "أزرق" to 0xFF2196F3.toInt(), "أصفر" to 0xFFFFD600.toInt(), "أبيض" to Color.WHITE
            )
            colors.chunked(3).forEach { group ->
                val row = LinearLayout(this)
                group.forEach { (name, color) ->
                    val swatch = button(name) { prefs.edit().putInt("color", color).apply(); refresh() }
                    swatch.background = rounded(color, stroke = Color.GRAY)
                    swatch.setTextColor(if (color == Color.BLACK) Color.WHITE else Color.BLACK)
                    row.addView(swatch, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
                }
                box.addView(row)
            }
            slider(box, "سمك الخط", "thickness", 1, 8, 2)
            slider(box, "وضوح الخط %", "alpha", 10, 100, 90)
        }

        card(root, "4. الشريط العائم") { box ->
            slider(box, "حجم الأزرار", "buttonSize", 32, 64, 44)
            slider(box, "وضوح الشريط %", "buttonOpacity", 20, 100, 80)
        }

        card(root, "طريقة الاستعمال") { box ->
            box.addView(
                text(
                    "• اسحب الخطين إلى حدود الصورة.\n" +
                        "• 🔒 يقفلهما، ويمر اللمس من خلالهما إلى التطبيق.\n" +
                        "• 👁 يخفي المسطرة أو يظهرها.\n" +
                        "• 📷 يخفي كل شيء ويلتقط لقطة شاشة ثم يعيده.\n" +
                        "• لقطة الأصابع الثلاثة تُظهر الخطوط: استعمل زر الكاميرا، أو أخفِ المسطرة قبلها.",
                    14f, Color.LTGRAY
                )
            )
        }

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        val overlay = Settings.canDrawOverlays(this)
        overlayStatus.text = if (overlay) "✓ الظهور فوق التطبيقات مفعّل" else "تفعيل الظهور فوق التطبيقات"
        // The service connects shortly after returning from settings.
        captureStatus.postDelayed({
            captureStatus.text = if (ScreenshotService.isEnabled) "✓ زر الكاميرا مفعّل" else "تفعيل زر الكاميرا (إمكانية الوصول)"
        }, 300)
    }

    private fun start() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "فعّل إذن الظهور فوق التطبيقات أولاً", Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(this, RulerService::class.java).setAction(RulerService.SHOW)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
    }

    private fun text(value: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
    }

    private fun rounded(color: Int, stroke: Int? = null) = GradientDrawable().apply {
        cornerRadius = dp(12).toFloat()
        setColor(color)
        if (stroke != null) setStroke(dp(1), stroke)
    }

    private fun button(label: String, primary: Boolean = false, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = rounded(if (primary) 0xFFE50920.toInt() else 0xFF2B2E37.toInt())
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        setOnClickListener { action() }
    }

    private fun card(root: LinearLayout, title: String, content: (LinearLayout) -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(0xFF16181E.toInt())
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }
        box.addView(text(title, 17f).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.START })
        content(box)
        root.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
    }

    private fun slider(box: LinearLayout, title: String, key: String, min: Int, max: Int, default: Int) {
        val current = prefs.getInt(key, default).coerceIn(min, max)
        val label = text("$title: $current", 14f, Color.LTGRAY).apply { setPadding(0, dp(12), 0, 0) }
        val bar = SeekBar(this).apply {
            this.max = max - min
            progress = current - min
        }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                label.text = "$title: ${progress + min}"
                prefs.edit().putInt(key, progress + min).apply()
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}

            override fun onStopTrackingTouch(s: SeekBar?) = refresh()
        })
        box.addView(label)
        box.addView(bar)
    }

    private fun refresh() {
        sendBroadcast(Intent(RulerService.REFRESH).setPackage(packageName))
    }
}

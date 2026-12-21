package com.example.mangaruler

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("ruler", MODE_PRIVATE) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 41)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 28, 24, 24); setBackgroundColor(0xFFF7F7F7.toInt()) }
        root.addView(TextView(this).apply { text = "Manga Ruler — مسطرة المانهوا"; textSize = 22f; setTextColor(0xFF20242B.toInt()) })
        root.addView(TextView(this).apply { text = "خطّان أفقيان قابلان للسحب فوق Tachiyomi. اسحب الخط نفسه لتغيير مكانه."; textSize = 15f; setPadding(0, 12, 0, 20) })
        val permission = Button(this).apply { text = "السماح بالظهور فوق التطبيقات"; setOnClickListener { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) } }
        root.addView(permission)
        root.addView(TextView(this).apply { text = "لون الخط"; textSize = 16f; setPadding(0, 20, 0, 4) })
        val colors = listOf("أحمر" to 0xFFFF3B30.toInt(), "أخضر" to 0xFF00D084.toInt(), "أزرق" to 0xFF2196F3.toInt(), "أبيض" to 0xFFFFFFFF.toInt(), "أصفر" to 0xFFFFD600.toInt())
        val colorRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        colors.forEach { (name, color) -> colorRow.addView(Button(this).apply { text = name; setOnClickListener { prefs.edit().putInt("color", color).apply(); refresh() } }, LinearLayout.LayoutParams(0, -2, 1f)) }
        root.addView(colorRow)
        root.addView(TextView(this).apply { text = "سمك الخط"; textSize = 16f; setPadding(0, 18, 0, 4) })
        val thickness = SeekBar(this).apply { max = 8; progress = prefs.getInt("thickness", 2); setOnSeekBarChangeListener(object: SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { prefs.edit().putInt("thickness", p.coerceAtLeast(1)).apply(); refresh() }; override fun onStartTrackingTouch(s: SeekBar?) {}; override fun onStopTrackingTouch(s: SeekBar?) {} }) }
        root.addView(thickness)
        root.addView(TextView(this).apply { text = "شفافية الخط"; textSize = 16f; setPadding(0, 14, 0, 4) })
        val alpha = SeekBar(this).apply { max = 100; progress = prefs.getInt("alpha", 90); setOnSeekBarChangeListener(object: SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { prefs.edit().putInt("alpha", p.coerceIn(10,100)).apply(); refresh() }; override fun onStartTrackingTouch(s: SeekBar?) {}; override fun onStopTrackingTouch(s: SeekBar?) {} }) }
        root.addView(alpha)
        root.addView(Button(this).apply { text = "تشغيل / إظهار المسطرة"; setOnClickListener { if (!Settings.canDrawOverlays(this@MainActivity)) Toast.makeText(this@MainActivity, "امنح إذن الظهور فوق التطبيقات أولاً", Toast.LENGTH_LONG).show() else { val i = Intent(this@MainActivity, RulerService::class.java).setAction(RulerService.SHOW); if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i); Toast.makeText(this@MainActivity, "المسطرة تعمل. اسحب الخطين لتعديلهما.", Toast.LENGTH_LONG).show() } } })
        root.addView(Button(this).apply { text = "إيقاف المسطرة"; setOnClickListener { startService(Intent(this@MainActivity, RulerService::class.java).setAction(RulerService.STOP)) } })
        root.addView(TextView(this).apply { text = "لالتقاط صورة نظيفة: استخدم إشعار التطبيق واضغط «إخفاء الخطين»، ثم التقط الشاشة بأزرار الهاتف. بعد ذلك اضغط «إظهار الخطين» من الإشعار. لا تستخدم التصوير أثناء ظهور الخطين."; textSize = 14f; setPadding(0, 18, 0, 0) })
        setContentView(ScrollView(this).apply { addView(root) })
    }
    private fun refresh() { sendBroadcast(Intent(RulerService.REFRESH).setPackage(packageName)) }
}

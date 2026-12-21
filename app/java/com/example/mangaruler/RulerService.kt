package com.example.mangaruler

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.*
import android.widget.FrameLayout

class RulerService : Service() {
    companion object { const val SHOW="SHOW"; const val HIDE="HIDE"; const val STOP="STOP"; const val REFRESH="com.example.mangaruler.REFRESH"; const val CHANNEL="manga_ruler"; const val NOTIFICATION=77 }
    private lateinit var wm: WindowManager
    private val views = mutableListOf<View>()
    private var hidden = false
    private val prefs by lazy { getSharedPreferences("ruler", MODE_PRIVATE) }
    private val receiver = object: android.content.BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { if (i?.action == REFRESH) rebuild() } }
    override fun onCreate() { super.onCreate(); wm=getSystemService(WINDOW_SERVICE) as WindowManager; if (Build.VERSION.SDK_INT >= 26) { val ch=NotificationChannel(CHANNEL,"Manga Ruler",NotificationManager.IMPORTANCE_LOW); getSystemService(NotificationManager::class.java).createNotificationChannel(ch) }; registerRefreshReceiver() }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when(intent?.action) { STOP -> { removeViews(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY }; HIDE -> { hidden=true; removeViews() }; SHOW -> { hidden=false; rebuild() } }
        startForeground(NOTIFICATION, notification())
        return START_STICKY
    }
    @Suppress("DEPRECATION")
    private fun registerRefreshReceiver() {
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, android.content.IntentFilter(REFRESH), RECEIVER_NOT_EXPORTED)
        else registerReceiver(receiver, android.content.IntentFilter(REFRESH))
    }
    private fun notification(): Notification {
        val action = if (hidden) SHOW else HIDE
        val label = if (hidden) "إظهار الخطين" else "إخفاء الخطين للتصوير"
        val pi = PendingIntent.getService(this, if(hidden) 2 else 1, Intent(this,RulerService::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 3, Intent(this,RulerService::class.java).setAction(STOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        builder.setSmallIcon(android.R.drawable.ic_menu_crop).setContentTitle("Manga Ruler").setContentText(if(hidden) "الخطّان مخفيان — التقط لقطة الشاشة الآن" else "المسطرة ظاهرة فوق التطبيق").setOngoing(true).addAction(android.R.drawable.ic_menu_view,label,pi).addAction(android.R.drawable.ic_menu_close_clear_cancel,"إيقاف",stop)
        return builder.build()
    }
    private fun rebuild() { removeViews(); if(hidden) return; addRuler("top", prefs.getInt("topY", 220)); addRuler("bottom", prefs.getInt("bottomY", 850)); getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification()) }
    private fun addRuler(key:String, initialY:Int) {
        val density=resources.displayMetrics.density
        val touchH=(34*density).toInt(); val lineH=(prefs.getInt("thickness",2)*density).toInt().coerceAtLeast(1)
        val color=prefs.getInt("color", Color.RED); val alpha=(prefs.getInt("alpha",90)*255/100)
        val root=FrameLayout(this)
        val line=View(this).apply { setBackgroundColor((color and 0x00FFFFFF) or (alpha shl 24)) }
        root.addView(line, FrameLayout.LayoutParams(-1,lineH,Gravity.CENTER))
        val type=if(Build.VERSION.SDK_INT>=26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val lp=WindowManager.LayoutParams(-1,touchH,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply { gravity=Gravity.TOP or Gravity.START; y=initialY.coerceIn(0,resources.displayMetrics.heightPixels-touchH) }
        root.setOnTouchListener(object: View.OnTouchListener { var down=0f; var start=0; override fun onTouch(v:View,e:MotionEvent):Boolean { when(e.action) { MotionEvent.ACTION_DOWN -> { down=e.rawY; start=lp.y; return true }; MotionEvent.ACTION_MOVE -> { lp.y=(start+(e.rawY-down)).toInt().coerceIn(0,resources.displayMetrics.heightPixels-touchH); wm.updateViewLayout(root,lp); return true }; MotionEvent.ACTION_UP -> { prefs.edit().putInt(if(key=="top") "topY" else "bottomY",lp.y).apply(); return true } }; return true } })
        wm.addView(root,lp); views.add(root)
    }
    private fun removeViews() { views.forEach { try { wm.removeView(it) } catch (_:Exception) {} }; views.clear() }
    override fun onDestroy() { removeViews(); try { unregisterReceiver(receiver) } catch (_:Exception) {}; super.onDestroy() }
    override fun onBind(intent:Intent?):IBinder?=null
}

package com.example.mangaruler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class RulerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        context.startService(Intent(context, RulerService::class.java).setAction(action))
    }
}

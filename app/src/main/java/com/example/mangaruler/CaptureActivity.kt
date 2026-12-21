
package com.example.mangaruler

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast

class CaptureActivity : Activity() {

    companion object {
        private const val REQUEST_CAPTURE = 501
        const val EXTRA_RESULT_CODE = "capture_result_code"
        const val EXTRA_DATA = "capture_data"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val manager = getSystemService(
            MEDIA_PROJECTION_SERVICE
        ) as MediaProjectionManager

        startActivityForResult(
            manager.createScreenCaptureIntent(),
            REQUEST_CAPTURE
        )
    }

    @Deprecated("Using activity result for MediaProjection")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode != REQUEST_CAPTURE) return

        if (resultCode == RESULT_OK && data != null) {

            val serviceIntent = Intent(
                this,
                CaptureService::class.java
            ).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA, data)
            }

            try {
                if (Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(serviceIntent)
                } else {
                    startService(serviceIntent)
                }
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    "تعذر بدء التصوير: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()

                startService(
                    Intent(this, RulerService::class.java)
                        .setAction(RulerService.SHOW_ALL)
                )
            }

        } else {
            Toast.makeText(
                this,
                "تم إلغاء التصوير",
                Toast.LENGTH_SHORT
            ).show()

            startService(
                Intent(this, RulerService::class.java)
                    .setAction(RulerService.SHOW_ALL)
            )
        }

        finish()
    }
}

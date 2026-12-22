package com.squad.assemble

import android.animation.ObjectAnimator
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import com.squad.assemble.databinding.ActivityAlertBinding

class AlertActivity : AppCompatActivity() {
    private lateinit var ui: ActivityAlertBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ui = ActivityAlertBinding.inflate(layoutInflater)
        setContentView(ui.root)
        showCaller(intent)

        ui.omw.setOnClickListener { reply("I'm On My Way") }
        ui.suiting.setOnClickListener { reply("Suiting Up") }
        ui.dismiss.setOnClickListener { close() }

        ObjectAnimator.ofFloat(ui.shaker, View.TRANSLATION_X, 0f, 18f, -18f, 12f, -12f, 0f).apply {
            duration = 450
            repeatCount = 12
            start()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        showCaller(intent)
    }

    private fun showCaller(source: Intent) {
        ui.caller.text = getString(R.string.calling, source.getStringExtra("sender") ?: "Someone")
    }

    private fun reply(status: String) {
        Ntfy.send(this, "REPLY", status)
        close()
    }

    private fun close() {
        AudioAlertManager.stop()
        getSystemService(NotificationManager::class.java).cancel(2)
        finish()
    }
}

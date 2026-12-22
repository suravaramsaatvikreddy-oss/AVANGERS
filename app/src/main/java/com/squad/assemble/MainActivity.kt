package com.squad.assemble

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.squad.assemble.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var ui: ActivityMainBinding
    private lateinit var prefs: SquadPrefs
    private var lastCall = -10_000L
    private val notifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) toast("Allow notifications, or alerts can't appear.")
        }
    private val watcher = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        runOnUiThread { render() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityMainBinding.inflate(layoutInflater)
        setContentView(ui.root)
        prefs = SquadPrefs(this)
        ui.callsign.setText(prefs.callsign)
        ui.code.setText(prefs.code)
        showSetup(!prefs.configured)

        ui.save.setOnClickListener { save() }
        ui.edit.setOnClickListener { showSetup(true) }
        ui.assemble.setOnClickListener {
            if (SystemClock.elapsedRealtime() - lastCall < 10_000L) {
                toast("Wait a few seconds before calling again.")
            } else {
                lastCall = SystemClock.elapsedRealtime()
                Ntfy.send(this, "ASSEMBLE")
            }
        }
        ui.omw.setOnClickListener { Ntfy.send(this, "REPLY", "I'm On My Way") }
        ui.suiting.setOnClickListener { Ntfy.send(this, "REPLY", "Suiting Up") }
        ui.battery.setOnClickListener { requestBattery() }
        ui.fullscreen.setOnClickListener {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri()))
            }
        }

        if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        if (prefs.configured) SquadListenerService.start(this)
    }

    override fun onResume() {
        super.onResume()
        prefs.store.registerOnSharedPreferenceChangeListener(watcher)
        render()
    }

    override fun onPause() {
        prefs.store.unregisterOnSharedPreferenceChangeListener(watcher)
        super.onPause()
    }

    private fun save() {
        val name = ui.callsign.text.toString().trim()
        val code = ui.code.text.toString().trim()
        if (name.isEmpty() || SquadPrefs.sanitize(code).length < 8) {
            toast("Enter a callsign and a squad code of 8+ letters or numbers.")
            return
        }
        if (SquadPrefs.sanitize(code) != SquadPrefs.sanitize(prefs.code)) prefs.lastId = null
        prefs.callsign = name
        prefs.code = code
        showSetup(false)
        SquadListenerService.start(this, reconnect = true)
        render()
    }

    private fun showSetup(show: Boolean) {
        ui.setup.visibility = if (show) View.VISIBLE else View.GONE
        ui.hud.visibility = if (show) View.GONE else View.VISIBLE
    }

    private fun render() {
        ui.status.text = if (prefs.online) "Linked as ${prefs.callsign}" else "Reconnecting…"
        ui.status.setTextColor(getColor(if (prefs.online) R.color.cyan else R.color.red))
        ui.log.text = prefs.log.ifBlank { getString(R.string.empty_log) }
        val blocked = Build.VERSION.SDK_INT >= 34 &&
            !getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        ui.fullscreen.visibility = if (blocked) View.VISIBLE else View.GONE
        val exempt = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        ui.battery.visibility = if (exempt) View.GONE else View.VISIBLE
    }

    @SuppressLint("BatteryLife")
    private fun requestBattery() {
        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri()))
    }

    private fun packageUri() = Uri.parse("package:$packageName")

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}

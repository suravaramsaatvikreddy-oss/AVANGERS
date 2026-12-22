package com.squad.assemble

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class SquadPrefs(context: Context) {
    val store = context.applicationContext.getSharedPreferences("squad", Context.MODE_PRIVATE)

    var callsign: String
        get() = store.getString("callsign", "") ?: ""
        set(v) { store.edit().putString("callsign", v).apply() }
    var code: String
        get() = store.getString("code", "") ?: ""
        set(v) { store.edit().putString("code", v).apply() }
    var lastId: String?
        get() = store.getString("lastId", null)
        set(v) { store.edit().putString("lastId", v).apply() }
    var online: Boolean
        get() = store.getBoolean("online", false)
        set(v) { store.edit().putBoolean("online", v).apply() }
    val log: String get() = store.getString("log", "") ?: ""

    /** Stable per install, so a phone ignores its own messages. */
    val deviceId: String
        get() = store.getString("device", null) ?: UUID.randomUUID().toString().also {
            store.edit().putString("device", it).apply()
        }

    val configured get() = callsign.isNotBlank() && code.isNotBlank()
    val topic get() = "assemble-" + sanitize(code)

    @Synchronized
    fun addLog(line: String) {
        val stamp = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val lines = listOf("$stamp  $line") + log.lines().filter { it.isNotBlank() }
        store.edit().putString("log", lines.take(40).joinToString("\n")).apply()
    }

    companion object {
        fun sanitize(raw: String) = raw.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9_-]+"), "-").trim('-').take(55)
    }
}

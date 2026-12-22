package com.squad.assemble

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

object Ntfy {
    const val BASE = "https://ntfy.sh"
    private val client = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()

    fun send(context: Context, type: String, status: String? = null) {
        val app = context.applicationContext
        val prefs = SquadPrefs(app)
        val body = JSONObject()
            .put("type", type)
            .put("sender", prefs.callsign)
            .put("ts", System.currentTimeMillis())
            .put("from", prefs.deviceId)
        if (status != null) body.put("status", status)
        val request = Request.Builder().url("$BASE/${prefs.topic}")
            .post(body.toString().toRequestBody()).build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = report("Send failed. Check your internet.")
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (it.isSuccessful) {
                        prefs.addLog(if (status == null) "You called the squad" else "You: $status")
                    } else {
                        report("ntfy.sh refused the message (${it.code}).")
                    }
                }
            }
            private fun report(text: String) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(app, text, Toast.LENGTH_LONG).show()
                }
            }
        })
    }
}

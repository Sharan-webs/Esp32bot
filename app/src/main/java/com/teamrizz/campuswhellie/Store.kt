package com.teamrizz.campuswhellie

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate

/** App-private settings: keys, models, preferences and the robot's memory. */
object Store {
    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        if (!::sp.isInitialized) {
            sp = ctx.applicationContext.getSharedPreferences("campuswhellie", Context.MODE_PRIVATE)
        }
    }

    private fun get(key: String, def: String): String = sp.getString(key, def) ?: def
    private fun put(key: String, value: String) = sp.edit().putString(key, value).apply()

    // Groq and Gemini keep the v4 names, so saved keys carry over
    private fun keyName(p: Provider) = p.name.lowercase() + "Key"

    fun key(p: Provider): String = get(keyName(p), "")
    fun setKey(p: Provider, v: String) = put(keyName(p), v.trim())
    fun models(p: Provider): String = get(p.name.lowercase() + "Models", p.defaultModels)
    fun setModels(p: Provider, v: String) =
        put(p.name.lowercase() + "Models", v.trim().ifEmpty { p.defaultModels })

    var localUrl: String
        get() = get("localUrl", Provider.LOCAL.url)
        set(v) = put("localUrl", v.trim().ifEmpty { Provider.LOCAL.url })

    var voiceLang: String
        get() = get("voiceLang", "en-IN")
        set(v) = put("voiceLang", v.trim().ifEmpty { "en-IN" })

    var voiceName: String
        get() = get("voiceName", "")
        set(v) = put("voiceName", v)

    var ownerName: String
        get() = get("ownerName", "")
        set(v) = put("ownerName", v.trim())

    var phoneEars: Boolean
        get() = sp.getBoolean("phoneEars", true)
        set(v) = sp.edit().putBoolean("phoneEars", v).apply()

    var reflex: Boolean
        get() = sp.getBoolean("reflex", true)
        set(v) = sp.edit().putBoolean("reflex", v).apply()

    var gestures: Boolean
        get() = sp.getBoolean("gestures", false)
        set(v) = sp.edit().putBoolean("gestures", v).apply()

    var curious: Boolean
        get() = sp.getBoolean("curious", false)
        set(v) = sp.edit().putBoolean("curious", v).apply()

    var lastDeviceAddress: String
        get() = get("lastDeviceAddress", "")
        set(v) = put("lastDeviceAddress", v)

    var lastDeviceName: String
        get() = get("lastDeviceName", "")
        set(v) = put("lastDeviceName", v)

    var memory: String
        get() = get("brainMemory", "{}")
        set(v) = put("brainMemory", v)

    fun requestsToday(): Int =
        if (get("countDay", "") == LocalDate.now().toString()) sp.getInt("count", 0) else 0

    fun countRequest() {
        val n = requestsToday() + 1
        put("countDay", LocalDate.now().toString())
        sp.edit().putInt("count", n).apply()
    }
}

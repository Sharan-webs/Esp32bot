package com.teamrizz.campuswhellie

import android.content.Context
import android.content.SharedPreferences

/** Small app-private settings store (API keys, model names, last ESP32, AI memory). */
object Store {
    const val DEFAULT_GROQ_MODEL = "qwen/qwen3.8-27b"
    const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"

    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        if (!::sp.isInitialized) {
            sp = ctx.applicationContext.getSharedPreferences("campuswhellie", Context.MODE_PRIVATE)
        }
    }

    private fun get(key: String, def: String): String = sp.getString(key, def) ?: def
    private fun put(key: String, value: String) {
        sp.edit().putString(key, value).apply()
    }

    var groqKey: String
        get() = get("groqKey", "")
        set(v) = put("groqKey", v.trim())

    var groqModel: String
        get() = get("groqModel", DEFAULT_GROQ_MODEL)
        set(v) = put("groqModel", v.trim().ifEmpty { DEFAULT_GROQ_MODEL })

    var geminiKey: String
        get() = get("geminiKey", "")
        set(v) = put("geminiKey", v.trim())

    var geminiModel: String
        get() = get("geminiModel", DEFAULT_GEMINI_MODEL)
        set(v) = put("geminiModel", v.trim().ifEmpty { DEFAULT_GEMINI_MODEL })

    var voiceLang: String
        get() = get("voiceLang", "en-IN")
        set(v) = put("voiceLang", v.trim().ifEmpty { "en-IN" })

    var lastDeviceAddress: String
        get() = get("lastDeviceAddress", "")
        set(v) = put("lastDeviceAddress", v)

    var lastDeviceName: String
        get() = get("lastDeviceName", "")
        set(v) = put("lastDeviceName", v)

    /** The AI's rolling conversation memory (JSON array), shared by Groq and Gemini. */
    var memory: String
        get() = get("memory", "[]")
        set(v) = put("memory", v)
}

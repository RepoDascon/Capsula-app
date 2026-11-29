package com.capsula.app

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

class CapsulaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                getSharedPreferences("crash", MODE_PRIVATE).edit()
                    .putString("last", java.util.Date().toString() + "\n" + e.stackTraceToString().take(4000))
                    .commit()
            } catch (_: Throwable) {
            }
            prev?.uncaughtException(t, e)
        }
    }
}

/** Um código salvo pelo usuário. format = "QR" ou "BAR" (Code 128). */
data class Code(val name: String, val content: String, val format: String)

data class Config(
    val enabled: Boolean = true,
    val offsetX: Int = 0,
    val offsetY: Int = 8,
    val width: Int = 110,
    val height: Int = 34,
    val expandedWidth: Int = 340,
    val bgStyle: String = "BLACK",
    val showMedia: Boolean = true,
    val showNotifications: Boolean = true,
    val showCharging: Boolean = true,
    val showDevices: Boolean = true,
    val lowBatteryAlert: Boolean = true,
    val hideLandscape: Boolean = true,
    val haptics: Boolean = true,
    val popupSeconds: Int = 4,
    val tapAction: String = Action.EXPAND.name,
    val tapApp: String = "",
    val doubleAction: String = Action.MEDIA_PLAY_PAUSE.name,
    val doubleApp: String = "",
    val longAction: String = Action.FLASHLIGHT.name,
    val longApp: String = "",
    val shape: String = "PILL",          // PILL, CIRCLE, ROUNDED
    val border: String = "NONE",         // NONE, YOU, ALBUM, RAINBOW
    val albumColor: Boolean = true,
    val realVisualizer: Boolean = true,
    val hideFullscreen: Boolean = true,
    val hideGames: Boolean = true,
    val hideApps: List<String> = emptyList(),
    val shortcuts: List<String> = emptyList(),
    val codes: List<Code> = emptyList(),
)

object Prefs {
    private var sp: SharedPreferences? = null
    val config = MutableStateFlow(Config())

    fun init(ctx: Context) {
        if (sp != null) return
        val p = ctx.applicationContext.getSharedPreferences("capsula", Context.MODE_PRIVATE)
        sp = p
        config.value = try {
            p.getString("config", null)?.let { fromJson(it) } ?: Config()
        } catch (e: Exception) {
            Config()
        }
    }

    fun update(change: (Config) -> Config) {
        val n = change(config.value)
        config.value = n
        sp?.edit()?.putString("config", toJson(n))?.apply()
    }

    private fun toJson(c: Config): String = JSONObject().apply {
        put("enabled", c.enabled)
        put("offsetX", c.offsetX)
        put("offsetY", c.offsetY)
        put("width", c.width)
        put("height", c.height)
        put("expandedWidth", c.expandedWidth)
        put("bgStyle", c.bgStyle)
        put("showMedia", c.showMedia)
        put("showNotifications", c.showNotifications)
        put("showCharging", c.showCharging)
        put("showDevices", c.showDevices)
        put("lowBatteryAlert", c.lowBatteryAlert)
        put("hideLandscape", c.hideLandscape)
        put("haptics", c.haptics)
        put("popupSeconds", c.popupSeconds)
        put("tapAction", c.tapAction)
        put("tapApp", c.tapApp)
        put("doubleAction", c.doubleAction)
        put("doubleApp", c.doubleApp)
        put("longAction", c.longAction)
        put("longApp", c.longApp)
        put("shape", c.shape)
        put("border", c.border)
        put("albumColor", c.albumColor)
        put("realVisualizer", c.realVisualizer)
        put("hideFullscreen", c.hideFullscreen)
        put("hideGames", c.hideGames)
        put("hideApps", JSONArray(c.hideApps))
        put("shortcuts", JSONArray(c.shortcuts))
        put("codes", JSONArray().apply {
            c.codes.forEach {
                put(JSONObject().put("name", it.name).put("content", it.content).put("format", it.format))
            }
        })
    }.toString()

    private fun fromJson(s: String): Config {
        val o = JSONObject(s)
        val d = Config()
        val sc = o.optJSONArray("shortcuts")
        val cd = o.optJSONArray("codes")
        val ha = o.optJSONArray("hideApps")
        return Config(
            enabled = o.optBoolean("enabled", d.enabled),
            offsetX = o.optInt("offsetX", d.offsetX),
            offsetY = o.optInt("offsetY", d.offsetY),
            width = o.optInt("width", d.width),
            height = o.optInt("height", d.height),
            expandedWidth = o.optInt("expandedWidth", d.expandedWidth),
            bgStyle = o.optString("bgStyle", d.bgStyle),
            showMedia = o.optBoolean("showMedia", d.showMedia),
            showNotifications = o.optBoolean("showNotifications", d.showNotifications),
            showCharging = o.optBoolean("showCharging", d.showCharging),
            showDevices = o.optBoolean("showDevices", d.showDevices),
            lowBatteryAlert = o.optBoolean("lowBatteryAlert", d.lowBatteryAlert),
            hideLandscape = o.optBoolean("hideLandscape", d.hideLandscape),
            haptics = o.optBoolean("haptics", d.haptics),
            popupSeconds = o.optInt("popupSeconds", d.popupSeconds),
            tapAction = o.optString("tapAction", d.tapAction),
            tapApp = o.optString("tapApp", d.tapApp),
            doubleAction = o.optString("doubleAction", d.doubleAction),
            doubleApp = o.optString("doubleApp", d.doubleApp),
            longAction = o.optString("longAction", d.longAction),
            longApp = o.optString("longApp", d.longApp),
            shape = o.optString("shape", d.shape),
            border = o.optString("border", d.border),
            albumColor = o.optBoolean("albumColor", d.albumColor),
            realVisualizer = o.optBoolean("realVisualizer", d.realVisualizer),
            hideFullscreen = o.optBoolean("hideFullscreen", d.hideFullscreen),
            hideGames = o.optBoolean("hideGames", d.hideGames),
            hideApps = if (ha == null) emptyList() else List(ha.length()) { ha.getString(it) },
            shortcuts = if (sc == null) emptyList() else List(sc.length()) { sc.getString(it) },
            codes = if (cd == null) emptyList() else List(cd.length()) {
                val j = cd.getJSONObject(it)
                Code(j.optString("name"), j.optString("content"), j.optString("format", "QR"))
            },
        )
    }
}

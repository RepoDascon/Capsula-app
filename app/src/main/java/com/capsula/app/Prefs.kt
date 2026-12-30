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
        Alarms.init(this)
        Clock.init(this)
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

/** Regra de automação: quando [trigger] acontecer (com [triggerApp] se for de app), faça [action]. */
data class Rule(
    val trigger: String,
    val triggerApp: String,
    val action: String,
    val actionApp: String,
    val enabled: Boolean = true,
    /** true = modo sobreposição (sem Acessibilidade, compatível com bancos). */
    val overlayMode: Boolean = false,
)

val DEFAULT_LIVE_APPS = listOf(
    "br.com.brainweb.ifood",       // iFood
    "com.ubercab",                 // Uber
    "com.ubercab.eats",            // Uber Eats
    "com.taxis99",                 // 99
    "com.grability.rappi",         // Rappi
    "com.mercadolibre",            // Mercado Livre
    "com.google.android.apps.maps", // Google Maps (navegação)
    "com.waze",                    // Waze
)

data class Config(
    val enabled: Boolean = true,
    /** true = modo sobreposição (sem Acessibilidade, compatível com bancos). */
    val overlayMode: Boolean = false,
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
    val budsDetail: Boolean = true,
    val hideLandscape: Boolean = true,
    val haptics: Boolean = true,
    val popupSeconds: Int = 4,
    val tapAction: String = Action.EXPAND.name,
    val tapApp: String = "",
    val doubleAction: String = Action.MEDIA_PLAY_PAUSE.name,
    val doubleApp: String = "",
    val longAction: String = Action.FLASHLIGHT.name,
    val longApp: String = "",
    val swipeLeft: String = Action.MEDIA_NEXT.name,
    val swipeLeftApp: String = "",
    val swipeRight: String = Action.MEDIA_PREV.name,
    val swipeRightApp: String = "",
    val swipeDown: String = Action.EXPAND.name,
    val swipeDownApp: String = "",
    val swipeUp: String = Action.DISMISS.name,
    val swipeUpApp: String = "",
    val shape: String = "PILL",          // PILL, CIRCLE, ROUNDED
    val border: String = "NONE",         // NONE, YOU, ALBUM, RAINBOW
    val albumColor: Boolean = true,
    val realVisualizer: Boolean = true,
    val hideFullscreen: Boolean = true,
    val hideGames: Boolean = true,
    val hideApps: List<String> = emptyList(),
    val shortcuts: List<String> = emptyList(),
    val codes: List<Code> = emptyList(),
    // música
    val showLyrics: Boolean = true,
    val volumeHud: Boolean = false,
    // atividades ao vivo
    val liveEnabled: Boolean = true,
    val liveApps: List<String> = DEFAULT_LIVE_APPS,
    val split: Boolean = true,
    val showNextAlarm: Boolean = true,
    // avisos do sistema
    val showLock: Boolean = true,
    val showRinger: Boolean = true,
    val fullChargeAlert: Boolean = true,
    val tempAlert: Boolean = true,
    val showConnections: Boolean = true,
    val showSpeed: Boolean = false,
    // informação fixa dos lados da câmera, quando a cápsula está parada (tipos de SideType)
    val sideLeft: String = "NONE",
    val sideRight: String = "NONE",
    // visual
    val edgeLighting: Boolean = false,
    val idleDecor: String = "NONE",     // NONE, EYES
    // privacidade
    val privacyLock: Boolean = true,
    // produtividade
    val notes: List<String> = emptyList(),
    val rules: List<Rule> = emptyList(),
    // Galaxy Buds: o que o "toque e segure" faz normalmente e em cada app (chaves de TouchPreset)
    val touchDefault: String = "NOISE",
    val touchApps: Map<String, String> = emptyMap(),
    // apps em que os toques do fone rolam a tela (Reels, TikTok…)
    val scrollApps: List<String> = emptyList(),
    // controle da música pelo PC (dock do Windows), com código de pareamento
    val pcLink: Boolean = false,
    val pcCode: String = "",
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

    private fun strings(l: List<String>) = JSONArray(l)
    private fun strings(a: JSONArray?, def: List<String>) =
        if (a == null) def else List(a.length()) { a.getString(it) }

    private fun toJson(c: Config): String = JSONObject().apply {
        put("enabled", c.enabled)
        put("overlayMode", c.overlayMode)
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
        put("budsDetail", c.budsDetail)
        put("hideLandscape", c.hideLandscape)
        put("haptics", c.haptics)
        put("popupSeconds", c.popupSeconds)
        put("tapAction", c.tapAction)
        put("tapApp", c.tapApp)
        put("doubleAction", c.doubleAction)
        put("doubleApp", c.doubleApp)
        put("longAction", c.longAction)
        put("longApp", c.longApp)
        put("swipeLeft", c.swipeLeft)
        put("swipeLeftApp", c.swipeLeftApp)
        put("swipeRight", c.swipeRight)
        put("swipeRightApp", c.swipeRightApp)
        put("swipeDown", c.swipeDown)
        put("swipeDownApp", c.swipeDownApp)
        put("swipeUp", c.swipeUp)
        put("swipeUpApp", c.swipeUpApp)
        put("shape", c.shape)
        put("border", c.border)
        put("albumColor", c.albumColor)
        put("realVisualizer", c.realVisualizer)
        put("hideFullscreen", c.hideFullscreen)
        put("hideGames", c.hideGames)
        put("hideApps", strings(c.hideApps))
        put("shortcuts", strings(c.shortcuts))
        put("codes", JSONArray().apply {
            c.codes.forEach {
                put(JSONObject().put("name", it.name).put("content", it.content).put("format", it.format))
            }
        })
        put("showLyrics", c.showLyrics)
        put("volumeHud", c.volumeHud)
        put("liveEnabled", c.liveEnabled)
        put("liveApps", strings(c.liveApps))
        put("split", c.split)
        put("showNextAlarm", c.showNextAlarm)
        put("showLock", c.showLock)
        put("showRinger", c.showRinger)
        put("fullChargeAlert", c.fullChargeAlert)
        put("tempAlert", c.tempAlert)
        put("showConnections", c.showConnections)
        put("showSpeed", c.showSpeed)
        put("edgeLighting", c.edgeLighting)
        put("sideLeft", c.sideLeft)
        put("sideRight", c.sideRight)
        put("idleDecor", c.idleDecor)
        put("privacyLock", c.privacyLock)
        put("notes", strings(c.notes))
        put("touchDefault", c.touchDefault)
        put("touchApps", JSONObject().apply { c.touchApps.forEach { (k, v) -> put(k, v) } })
        put("scrollApps", strings(c.scrollApps))
        put("pcLink", c.pcLink)
        put("pcCode", c.pcCode)
        put("rules", JSONArray().apply {
            c.rules.forEach {
                put(
                    JSONObject().put("trigger", it.trigger).put("triggerApp", it.triggerApp)
                        .put("action", it.action).put("actionApp", it.actionApp).put("enabled", it.enabled)
                )
            }
        })
    }.toString()

    private fun fromJson(s: String): Config {
        val o = JSONObject(s)
        val d = Config()
        val cd = o.optJSONArray("codes")
        val rl = o.optJSONArray("rules")
        return Config(
            enabled = o.optBoolean("enabled", d.enabled),
            overlayMode = o.optBoolean("overlayMode", d.overlayMode),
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
            budsDetail = o.optBoolean("budsDetail", d.budsDetail),
            hideLandscape = o.optBoolean("hideLandscape", d.hideLandscape),
            haptics = o.optBoolean("haptics", d.haptics),
            popupSeconds = o.optInt("popupSeconds", d.popupSeconds),
            tapAction = o.optString("tapAction", d.tapAction),
            tapApp = o.optString("tapApp", d.tapApp),
            doubleAction = o.optString("doubleAction", d.doubleAction),
            doubleApp = o.optString("doubleApp", d.doubleApp),
            longAction = o.optString("longAction", d.longAction),
            longApp = o.optString("longApp", d.longApp),
            swipeLeft = o.optString("swipeLeft", d.swipeLeft),
            swipeLeftApp = o.optString("swipeLeftApp", d.swipeLeftApp),
            swipeRight = o.optString("swipeRight", d.swipeRight),
            swipeRightApp = o.optString("swipeRightApp", d.swipeRightApp),
            swipeDown = o.optString("swipeDown", d.swipeDown),
            swipeDownApp = o.optString("swipeDownApp", d.swipeDownApp),
            swipeUp = o.optString("swipeUp", d.swipeUp),
            swipeUpApp = o.optString("swipeUpApp", d.swipeUpApp),
            shape = o.optString("shape", d.shape),
            border = o.optString("border", d.border),
            albumColor = o.optBoolean("albumColor", d.albumColor),
            realVisualizer = o.optBoolean("realVisualizer", d.realVisualizer),
            hideFullscreen = o.optBoolean("hideFullscreen", d.hideFullscreen),
            hideGames = o.optBoolean("hideGames", d.hideGames),
            hideApps = strings(o.optJSONArray("hideApps"), d.hideApps),
            shortcuts = strings(o.optJSONArray("shortcuts"), d.shortcuts),
            codes = if (cd == null) emptyList() else List(cd.length()) {
                val j = cd.getJSONObject(it)
                Code(j.optString("name"), j.optString("content"), j.optString("format", "QR"))
            },
            showLyrics = o.optBoolean("showLyrics", d.showLyrics),
            volumeHud = o.optBoolean("volumeHud", d.volumeHud),
            liveEnabled = o.optBoolean("liveEnabled", d.liveEnabled),
            liveApps = strings(o.optJSONArray("liveApps"), d.liveApps),
            split = o.optBoolean("split", d.split),
            showNextAlarm = o.optBoolean("showNextAlarm", d.showNextAlarm),
            showLock = o.optBoolean("showLock", d.showLock),
            showRinger = o.optBoolean("showRinger", d.showRinger),
            fullChargeAlert = o.optBoolean("fullChargeAlert", d.fullChargeAlert),
            tempAlert = o.optBoolean("tempAlert", d.tempAlert),
            showConnections = o.optBoolean("showConnections", d.showConnections),
            showSpeed = o.optBoolean("showSpeed", d.showSpeed),
            edgeLighting = o.optBoolean("edgeLighting", d.edgeLighting),
            // quem usava as cápsulas extras passa a ver a mesma informação ao lado da câmera
            sideLeft = o.optString("sideLeft", o.optString("extra1", d.sideLeft)),
            sideRight = o.optString("sideRight", o.optString("extra2", d.sideRight)),
            idleDecor = o.optString("idleDecor", d.idleDecor),
            privacyLock = o.optBoolean("privacyLock", d.privacyLock),
            notes = strings(o.optJSONArray("notes"), d.notes),
            touchDefault = o.optString("touchDefault", d.touchDefault),
            touchApps = o.optJSONObject("touchApps")?.let { j -> j.keys().asSequence().associateWith { j.getString(it) } } ?: d.touchApps,
            scrollApps = strings(o.optJSONArray("scrollApps"), d.scrollApps),
            pcLink = o.optBoolean("pcLink", d.pcLink),
            pcCode = o.optString("pcCode", d.pcCode),
            rules = if (rl == null) emptyList() else List(rl.length()) {
                val j = rl.getJSONObject(it)
                Rule(
                    j.optString("trigger"), j.optString("triggerApp"),
                    j.optString("action"), j.optString("actionApp"), j.optBoolean("enabled", true),
                )
            },
        )
    }
}

package com.capsula.alwayson

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Umbrella
import androidx.compose.material.icons.filled.WbCloudy
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Clima atual e do dia. code = código WMO usado pelo Open-Meteo. */
data class WeatherNow(
    val temp: Int,
    val code: Int,
    val isDay: Boolean,
    val max: Int,
    val min: Int,
    val place: String,
    val time: Long,
)

/**
 * Clima pelo Open-Meteo (gratuito, sem cadastro, open-meteo.com). Só as coordenadas
 * aproximadas (ou o nome da cidade digitada) são enviadas. Atualiza no máximo a cada 30 min,
 * e só quando o Always On abre — nada roda em segundo plano.
 */
object Weather {
    val now = MutableStateFlow<WeatherNow?>(null)
    /** Último problema, para mostrar nos ajustes ("sem localização", "sem internet"…). */
    val problem = MutableStateFlow<String?>(null)

    private const val FRESH_MS = 30 * 60_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loading = false

    fun hasLocation(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Carrega o último clima salvo (aparece na hora, mesmo sem internet). */
    fun loadCached(ctx: Context) {
        if (now.value != null) return
        val s = ctx.getSharedPreferences("weather", Context.MODE_PRIVATE).getString("last", null) ?: return
        try {
            val o = JSONObject(s)
            now.value = WeatherNow(
                o.getInt("temp"), o.getInt("code"), o.getBoolean("isDay"),
                o.getInt("max"), o.getInt("min"), o.optString("place"), o.getLong("time"),
            )
        } catch (_: Exception) {
        }
    }

    /** Atualiza se o dado estiver velho (ou sempre, com [force]). */
    fun refresh(ctx: Context, force: Boolean = false) {
        val cfg = Prefs.config.value
        if (!cfg.weather || loading) return
        loadCached(ctx)
        val last = now.value
        val sameSource = last != null && (cfg.weatherCity.isBlank() || last.place.equals(cfg.weatherCity, true))
        if (!force && sameSource && System.currentTimeMillis() - last!!.time < FRESH_MS) return
        loading = true
        val app = ctx.applicationContext
        scope.launch {
            try {
                fetch(app, cfg.weatherCity.trim())?.let { w ->
                    now.value = w
                    problem.value = null
                    save(app, w)
                }
            } catch (_: Throwable) {
                problem.value = "Sem internet agora — mostrando o último clima"
            } finally {
                loading = false
            }
        }
    }

    private fun save(ctx: Context, w: WeatherNow) {
        val o = JSONObject().put("temp", w.temp).put("code", w.code).put("isDay", w.isDay)
            .put("max", w.max).put("min", w.min).put("place", w.place).put("time", w.time)
        ctx.getSharedPreferences("weather", Context.MODE_PRIVATE).edit().putString("last", o.toString()).apply()
    }

    private suspend fun fetch(ctx: Context, city: String): WeatherNow? {
        val (lat, lon, place) = if (city.isNotBlank()) {
            geocode(city) ?: run {
                problem.value = "Não encontrei a cidade \"$city\""
                return null
            }
        } else {
            if (!hasLocation(ctx)) {
                problem.value = "Permita a localização aproximada ou digite sua cidade"
                return null
            }
            val loc = location(ctx) ?: run {
                problem.value = "Não consegui a localização — digite sua cidade"
                return null
            }
            Triple(loc.latitude, loc.longitude, placeName(ctx, loc))
        }
        val url = "https://api.open-meteo.com/v1/forecast?latitude=%.3f&longitude=%.3f".format(Locale.US, lat, lon) +
            "&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min" +
            "&timezone=auto&forecast_days=1"
        val o = JSONObject(get(url) ?: return null)
        val cur = o.getJSONObject("current")
        val daily = o.getJSONObject("daily")
        return WeatherNow(
            temp = cur.getDouble("temperature_2m").roundToInt(),
            code = cur.getInt("weather_code"),
            isDay = cur.optInt("is_day", 1) == 1,
            max = daily.getJSONArray("temperature_2m_max").getDouble(0).roundToInt(),
            min = daily.getJSONArray("temperature_2m_min").getDouble(0).roundToInt(),
            place = place,
            time = System.currentTimeMillis(),
        )
    }

    /** Cidade digitada → coordenadas (busca do próprio Open-Meteo). */
    private fun geocode(city: String): Triple<Double, Double, String>? {
        val q = URLEncoder.encode(city, "UTF-8")
        val o = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=1&language=pt&format=json") ?: return null)
        val r = o.optJSONArray("results")?.optJSONObject(0) ?: return null
        return Triple(r.getDouble("latitude"), r.getDouble("longitude"), r.optString("name", city))
    }

    @Suppress("MissingPermission")
    private suspend fun location(ctx: Context): Location? {
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        // a última posição conhecida (de qualquer app) costuma bastar para o clima
        val known = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            .mapNotNull { p -> try { lm.getLastKnownLocation(p) } catch (_: Exception) { null } }
            .maxByOrNull { it.time }
        if (known != null && System.currentTimeMillis() - known.time < 6 * 3_600_000L) return known
        // senão, pede uma posição nova (aproximada) com limite de tempo
        if (Build.VERSION.SDK_INT >= 30 && lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            val fresh = withTimeoutOrNull(10_000) {
                suspendCancellableCoroutine<Location?> { cont ->
                    try {
                        lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, null, ctx.mainExecutor) { cont.resume(it) }
                    } catch (_: Exception) {
                        cont.resume(null)
                    }
                }
            }
            if (fresh != null) return fresh
        }
        return known
    }

    @Suppress("DEPRECATION")
    private fun placeName(ctx: Context, loc: Location): String = try {
        val a = Geocoder(ctx, Locale("pt", "BR")).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()
        a?.locality ?: a?.subAdminArea ?: a?.adminArea ?: ""
    } catch (_: Exception) {
        ""
    }

    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "AlwaysOn/1.0 (Android)")
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }
}

/** Ícone e descrição em português do código de clima WMO. */
fun weatherLook(code: Int, isDay: Boolean): Pair<ImageVector, String> = when (code) {
    0 -> (if (isDay) Icons.Filled.WbSunny else Icons.Filled.NightsStay) to "Céu limpo"
    1, 2 -> (if (isDay) Icons.Filled.WbCloudy else Icons.Filled.NightsStay) to "Parcialmente nublado"
    3 -> Icons.Filled.Cloud to "Nublado"
    45, 48 -> Icons.Filled.Cloud to "Neblina"
    in 51..57 -> Icons.Filled.Grain to "Garoa"
    in 61..67 -> Icons.Filled.Umbrella to "Chuva"
    in 71..77, 85, 86 -> Icons.Filled.AcUnit to "Neve"
    in 80..82 -> Icons.Filled.Umbrella to "Pancadas de chuva"
    in 95..99 -> Icons.Filled.FlashOn to "Tempestade"
    else -> Icons.Filled.Cloud to "Nublado"
}

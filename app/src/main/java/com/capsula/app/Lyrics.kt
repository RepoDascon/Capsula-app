package com.capsula.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Linha da letra: início em ms e texto. */
data class LyricLine(val time: Long, val text: String)

/**
 * Busca letras sincronizadas no LRCLIB (serviço gratuito e aberto, lrclib.net).
 * Só o nome da música, artista e duração são enviados.
 */
object Lyrics {
    /** Letra da música atual, ou null se não houver / não encontrada. */
    val lines = MutableStateFlow<List<LyricLine>?>(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cache = HashMap<String, List<LyricLine>?>()
    private var currentKey = ""
    private var job: Job? = null

    fun request(title: String, artist: String, durationMs: Long) {
        if (!Prefs.config.value.showLyrics || title.isBlank()) {
            currentKey = ""
            lines.value = null
            return
        }
        val key = "$artist|$title"
        if (key == currentKey) return
        currentKey = key
        lines.value = null
        if (cache.containsKey(key)) {
            lines.value = cache[key]
            return
        }
        job?.cancel()
        job = scope.launch {
            val result = try {
                fetch(title, artist, durationMs)
            } catch (_: Throwable) {
                null
            }
            synchronized(cache) {
                if (cache.size > 40) cache.clear()
                cache[key] = result
            }
            if (currentKey == key) lines.value = result
        }
    }

    /** Linha que deve aparecer em [posMs], ou null antes da primeira. */
    fun lineAt(list: List<LyricLine>, posMs: Long): LyricLine? {
        var found: LyricLine? = null
        for (l in list) {
            if (l.time <= posMs + 250) found = l else break
        }
        return found
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 6000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "Capsula/1.0 (Android)")
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    private fun fetch(title: String, artist: String, durationMs: Long): List<LyricLine>? {
        val cleanTitle = title.replace(Regex("\\s*[\\(\\[].*?(remaster|ao vivo|live|version|versão|feat|ft\\.).*?[\\)\\]]", RegexOption.IGNORE_CASE), "").trim()
        // 1) busca exata
        if (artist.isNotBlank()) {
            val dur = if (durationMs > 0) "&duration=${durationMs / 1000}" else ""
            get("https://lrclib.net/api/get?track_name=${enc(cleanTitle)}&artist_name=${enc(artist)}$dur")?.let {
                parse(JSONObject(it).optString("syncedLyrics"))?.let { l -> return l }
            }
        }
        // 2) busca aproximada
        val q = enc("$cleanTitle $artist".trim())
        val arr = get("https://lrclib.net/api/search?q=$q")?.let { JSONArray(it) } ?: return null
        for (i in 0 until minOf(arr.length(), 8)) {
            parse(arr.getJSONObject(i).optString("syncedLyrics"))?.let { return it }
        }
        return null
    }

    private val tag = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?]")

    fun parse(lrc: String?): List<LyricLine>? {
        if (lrc.isNullOrBlank() || lrc == "null") return null
        val out = ArrayList<LyricLine>()
        lrc.lineSequence().forEach { raw ->
            val tags = tag.findAll(raw).toList()
            if (tags.isEmpty()) return@forEach
            val text = raw.substring(tags.last().range.last + 1).trim()
            tags.forEach { m ->
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                val ms = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.take(3).toLong()
                }
                out += LyricLine(min * 60_000 + sec * 1000 + ms, text)
            }
        }
        out.sortBy { it.time }
        return out.ifEmpty { null }
    }
}

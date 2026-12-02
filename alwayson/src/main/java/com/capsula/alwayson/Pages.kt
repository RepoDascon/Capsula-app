package com.capsula.alwayson

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import android.provider.MediaStore
import android.util.Size
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ---------- permissões ----------

val PHOTO_PERMISSION: String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

fun hasPhotos(ctx: Context) = ctx.checkSelfPermission(PHOTO_PERMISSION) == PackageManager.PERMISSION_GRANTED
fun hasCalendar(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

// ---------- fotos ----------

/** Fotos recentes da galeria (as 300 mais novas), embaralhadas. */
private fun recentPhotos(ctx: Context): List<Uri> = try {
    val out = ArrayList<Uri>()
    ctx.contentResolver.query(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.Images.Media._ID),
        null, null,
        "${MediaStore.Images.Media.DATE_ADDED} DESC",
    )?.use { c ->
        val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
        while (c.moveToNext() && out.size < 300) {
            out += ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol))
        }
    }
    out.shuffled()
} catch (_: Exception) {
    emptyList()
}

private fun loadPhoto(ctx: Context, uri: Uri): Bitmap? = try {
    ctx.contentResolver.loadThumbnail(uri, Size(1440, 1440), null)
} catch (_: Exception) {
    null
}

/**
 * Slideshow das fotos da galeria, trocando a cada 12 s com um zoom lento.
 * Um relógio pequeno fica no canto.
 */
@Composable
fun PhotosPage(time: String, date: String, night: Boolean, fg: Color) {
    val ctx = LocalContext.current
    if (!hasPhotos(ctx)) {
        PageMessage("Permita o acesso às fotos nas configurações do Always On", fg)
        return
    }
    var photos by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    var current by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(Unit) {
        photos = withContext(Dispatchers.IO) { recentPhotos(ctx) }
    }
    LaunchedEffect(photos) {
        if (photos.isEmpty()) return@LaunchedEffect
        while (true) {
            val bmp = withContext(Dispatchers.IO) { loadPhoto(ctx, photos[index % photos.size]) }
            if (bmp != null) current = bmp.asImageBitmap()
            delay(12_000)
            index++
        }
    }
    val zoom by rememberInfiniteTransition(label = "kenburns").animateFloat(
        1f, 1.08f, infiniteRepeatable(tween(12_000, easing = LinearEasing), RepeatMode.Reverse), label = "zoom",
    )

    Box(Modifier.fillMaxSize()) {
        Crossfade(current, animationSpec = tween(1500), label = "photo") { img ->
            if (img != null) {
                Image(
                    img, null,
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                    },
                    contentScale = ContentScale.Crop,
                    alpha = if (night) 0.25f else 0.85f,
                )
            }
        }
        if (photos.isEmpty() && current == null) PageMessage("Nenhuma foto encontrada na galeria", fg)
        // escurece embaixo para o relógio ficar legível
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))
            )
        )
        Column(Modifier.align(Alignment.BottomStart).padding(28.dp)) {
            Text(
                time,
                color = fg,
                style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Light,
            )
            Text(date, color = fg.copy(alpha = 0.75f), style = MaterialTheme.typography.titleMedium)
        }
    }
}

// ---------- calendário ----------

private data class Event(val title: String, val begin: Long, val allDay: Boolean, val color: Int)

/** Próximos compromissos (hoje e amanhã), de todas as agendas visíveis. */
private fun upcomingEvents(ctx: Context): List<Event> = try {
    val now = System.currentTimeMillis()
    val end = now + 2 * 24 * 3_600_000L
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, now - 3_600_000L)
        ContentUris.appendId(it, end)
    }.build()
    val out = ArrayList<Event>()
    ctx.contentResolver.query(
        uri,
        arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.DISPLAY_COLOR,
        ),
        "${CalendarContract.Instances.VISIBLE} = 1",
        null,
        "${CalendarContract.Instances.BEGIN} ASC",
    )?.use { c ->
        while (c.moveToNext() && out.size < 4) {
            val endT = c.getLong(2)
            if (endT < now) continue
            out += Event(c.getString(0) ?: "(sem título)", c.getLong(1), c.getInt(3) == 1, c.getInt(4))
        }
    }
    out
} catch (_: Exception) {
    emptyList()
}

/** Calendário do mês com o dia de hoje destacado e os próximos compromissos ao lado. */
@Composable
fun CalendarPage(now: Long, landscape: Boolean, accent: Color, fg: Color, chip: Color) {
    val ctx = LocalContext.current
    val today = remember(now / 3_600_000) { Calendar.getInstance() }
    var events by remember { mutableStateOf<List<Event>>(emptyList()) }
    LaunchedEffect(now / 300_000) {
        if (hasCalendar(ctx)) events = withContext(Dispatchers.IO) { upcomingEvents(ctx) }
    }

    val month: @Composable () -> Unit = { MonthGrid(today, accent, fg) }
    val list: @Composable () -> Unit = { EventList(events, hasCalendar(ctx), fg, chip) }

    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        if (landscape) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                Box(Modifier.weight(1f)) { month() }
                Box(Modifier.weight(1f)) { list() }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(32.dp)) {
                month()
                list()
            }
        }
    }
}

@Composable
private fun MonthGrid(today: Calendar, accent: Color, fg: Color) {
    val br = Locale("pt", "BR")
    val title = remember(today.get(Calendar.MONTH)) {
        SimpleDateFormat("MMMM yyyy", br).format(today.time).replaceFirstChar { it.uppercase() }
    }
    val first = (today.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
    val offset = first.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY // domingo primeiro
    val days = today.getActualMaximum(Calendar.DAY_OF_MONTH)
    val day = today.get(Calendar.DAY_OF_MONTH)
    Column(Modifier.widthIn(max = 380.dp)) {
        Text(title, color = accent, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("D", "S", "T", "Q", "Q", "S", "S").forEach {
                Text(it, Modifier.weight(1f), color = fg.copy(alpha = 0.5f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
            }
        }
        val cells = offset + days
        val rows = (cells + 6) / 7
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                for (c in 0 until 7) {
                    val n = r * 7 + c - offset + 1
                    Box(Modifier.weight(1f).height(34.dp), contentAlignment = Alignment.Center) {
                        if (n in 1..days) {
                            val isToday = n == day
                            Box(
                                Modifier.size(32.dp).clip(CircleShape)
                                    .background(if (isToday) accent else Color.Transparent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "$n",
                                    color = if (isToday) Color.Black else fg.copy(alpha = if (n < day) 0.4f else 0.85f),
                                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EventList(events: List<Event>, permitted: Boolean, fg: Color, chip: Color) {
    val br = Locale("pt", "BR")
    Column(Modifier.widthIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Próximos compromissos", color = fg.copy(alpha = 0.7f), style = MaterialTheme.typography.titleMedium)
        when {
            !permitted -> Text("Permita o acesso à agenda nas configurações do Always On", color = fg.copy(alpha = 0.6f))
            events.isEmpty() -> Text("Nada hoje nem amanhã 🎉", color = fg.copy(alpha = 0.6f))
            else -> events.forEach { e ->
                val cal = Calendar.getInstance().apply { timeInMillis = e.begin }
                val isToday = Calendar.getInstance().get(Calendar.DAY_OF_YEAR) == cal.get(Calendar.DAY_OF_YEAR)
                val whenText = when {
                    e.allDay -> if (isToday) "Hoje, dia todo" else "Amanhã, dia todo"
                    isToday -> SimpleDateFormat("HH:mm", br).format(Date(e.begin))
                    else -> "Amanhã " + SimpleDateFormat("HH:mm", br).format(Date(e.begin))
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(chip).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(4.dp).height(34.dp).clip(RoundedCornerShape(2.dp)).background(Color(e.color or 0xFF000000.toInt())))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(e.title, color = fg, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(whenText, color = fg.copy(alpha = 0.65f), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun PageMessage(text: String, fg: Color) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = fg.copy(alpha = 0.6f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
    }
}

package com.capsula.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.delay

// ======================================================================
// Utilidades
// ======================================================================

/** Anel de bateria desenhado como imagem (widgets não desenham arcos sozinhos). */
private fun ringBitmap(level: Int, color: Color, track: Color, size: Int = 144): Bitmap {
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val stroke = size * 0.1f
    val r = RectF(stroke / 2, stroke / 2, size - stroke / 2, size - stroke / 2)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
    }
    p.color = track.toArgb()
    c.drawArc(r, 0f, 360f, false, p)
    if (level > 0) {
        p.color = color.toArgb()
        c.drawArc(r, -90f, 360f * level.coerceIn(0, 100) / 100f, false, p)
    }
    return bmp
}

private fun levelColor(level: Int) = when {
    level <= 10 -> Color(0xFFFF453A)
    level <= 20 -> Color(0xFFFF9F0A)
    else -> Color(0xFF34C759)
}

/** Bateria do celular lida na hora (funciona mesmo com o serviço parado). */
private fun phoneBattery(ctx: Context): Pair<Int, Boolean> {
    val known = Bus.battery.value
    if (known.level >= 0) return known.level to known.charging
    val i = try {
        ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    } catch (_: Exception) {
        null
    } ?: return -1 to false
    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
    return (if (level >= 0) level * 100 / scale else -1) to (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
}

private val openApp get() = actionStartActivity<MainActivity>()

/** Atualiza os widgets quando os dados mudam (chamado pela cápsula). */
object WidgetUpdater {
    suspend fun battery(ctx: Context) = try { BatteryWidget().updateAll(ctx) } catch (_: Exception) {}
    suspend fun music(ctx: Context) = try { MusicWidget().updateAll(ctx) } catch (_: Exception) {}
    suspend fun noise(ctx: Context) = try { NoiseWidget().updateAll(ctx) } catch (_: Exception) {}
}

// ======================================================================
// Baterias
// ======================================================================

private data class BattItem(val label: String, val level: Int, val icon: Int, val charging: Boolean = false)

private fun batteryItems(ctx: Context): List<BattItem> {
    val out = ArrayList<BattItem>()
    val (lvl, chg) = phoneBattery(ctx)
    out += BattItem("Celular", lvl, R.drawable.ic_w_phone, chg)
    val head = BtHub.devices.value.firstOrNull { it.kind == "HEAD" }
    val buds = head?.let { BudsBattery.levels.value[it.address] }
    when {
        buds != null -> {
            if (buds.left >= 0) out += BattItem("Esquerdo", buds.left, R.drawable.ic_w_headphones)
            if (buds.right >= 0) out += BattItem("Direito", buds.right, R.drawable.ic_w_headphones)
            if (buds.case >= 0) out += BattItem("Estojo", buds.case, R.drawable.ic_w_case)
        }
        head != null && head.level >= 0 -> out += BattItem("Fones", head.level, R.drawable.ic_w_headphones)
    }
    BtHub.devices.value.firstOrNull { it.kind == "WATCH" && it.level >= 0 }?.let {
        if (out.size < 4) out += BattItem("Relógio", it.level, R.drawable.ic_w_watch)
    }
    return out
}

class BatteryWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Prefs.init(context)
        val items = batteryItems(context)
        provideContent { GlanceTheme { BatteryContent(items) } }
    }
}

class BatteryWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BatteryWidget()
}

@Composable
private fun BatteryContent(items: List<BattItem>) {
    val track = Color(0x33888888)
    Row(
        GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(24.dp)
            .background(GlanceTheme.colors.widgetBackground).padding(10.dp).clickable(openApp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items.forEach { it ->
            Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(contentAlignment = Alignment.Center) {
                    Image(
                        ImageProvider(ringBitmap(it.level, if (it.charging) Color(0xFF34C759) else levelColor(it.level), track)),
                        null, GlanceModifier.size(52.dp),
                    )
                    Image(
                        ImageProvider(it.icon), null, GlanceModifier.size(20.dp),
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurface),
                    )
                }
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    if (it.level >= 0) "${it.level}%" else "—",
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                )
                Text(it.label, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp), maxLines = 1)
            }
        }
    }
}

// ======================================================================
// Música
// ======================================================================

class MusicWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Prefs.init(context)
        val m = MediaHub.info.value
        val tint = albumColor(m?.art)
        provideContent { GlanceTheme { MusicContent(m, tint) } }
    }
}

class MusicWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MusicWidget()
}

@Composable
private fun MusicContent(m: MediaInfo?, tint: Color?) {
    // fundo na cor da capa (escurecida); sem capa, cor do tema
    val bg = tint?.let { ColorProvider(lerp(Color.Black, it, 0.42f)) } ?: GlanceTheme.colors.widgetBackground
    val fg = if (tint != null) ColorProvider(Color.White) else GlanceTheme.colors.onSurface
    val soft = if (tint != null) ColorProvider(Color(0xCCFFFFFF)) else GlanceTheme.colors.onSurfaceVariant
    Row(
        GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(24.dp).background(bg).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (m == null) {
            Image(ImageProvider(R.drawable.ic_w_music), null, GlanceModifier.size(36.dp), colorFilter = ColorFilter.tint(fg))
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text("Nada tocando", style = TextStyle(color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Text("Toque play no seu app de música", style = TextStyle(color = soft, fontSize = 12.sp))
            }
            return@Row
        }
        val art = m.art
        if (art != null) {
            Image(ImageProvider(art), m.title, GlanceModifier.size(72.dp).cornerRadius(16.dp))
        } else {
            Box(GlanceModifier.size(72.dp).cornerRadius(16.dp).background(ColorProvider(Color(0x33FFFFFF))), contentAlignment = Alignment.Center) {
                Image(ImageProvider(R.drawable.ic_w_music), null, GlanceModifier.size(32.dp), colorFilter = ColorFilter.tint(fg))
            }
        }
        Spacer(GlanceModifier.width(12.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(m.title, style = TextStyle(color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Text(m.artist, style = TextStyle(color = soft, fontSize = 12.sp), maxLines = 1)
            Spacer(GlanceModifier.height(6.dp))
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                WidgetButton(R.drawable.ic_w_prev, fg, actionRunCallback<PrevAction>(), 36)
                Spacer(GlanceModifier.width(8.dp))
                Box(
                    GlanceModifier.size(44.dp).cornerRadius(22.dp).background(ColorProvider(Color(0xF2FFFFFF)))
                        .clickable(actionRunCallback<PlayPauseAction>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        ImageProvider(if (m.playing) R.drawable.ic_w_pause else R.drawable.ic_w_play), "Play/Pause",
                        GlanceModifier.size(26.dp), colorFilter = ColorFilter.tint(ColorProvider(Color.Black)),
                    )
                }
                Spacer(GlanceModifier.width(8.dp))
                WidgetButton(R.drawable.ic_w_next, fg, actionRunCallback<NextAction>(), 36)
            }
        }
    }
}

@Composable
private fun WidgetButton(icon: Int, tint: ColorProvider, action: androidx.glance.action.Action, size: Int) {
    Box(GlanceModifier.size(size.dp).cornerRadius((size / 2).dp).clickable(action), contentAlignment = Alignment.Center) {
        Image(ImageProvider(icon), null, GlanceModifier.size((size * 0.66f).dp), colorFilter = ColorFilter.tint(tint))
    }
}

/** Garante a conexão com o player (o app pode ter acabado de abrir pelo widget). */
private suspend fun ensureMedia(ctx: Context) {
    if (MediaHub.info.value == null) {
        MediaHub.attach(ctx)
        delay(600)
    }
}

class PlayPauseAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        ensureMedia(context)
        MediaHub.playPause()
        delay(400)
        MusicWidget().updateAll(context)
    }
}

class NextAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        ensureMedia(context)
        MediaHub.next()
    }
}

class PrevAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        ensureMedia(context)
        MediaHub.prev()
    }
}

// ======================================================================
// Controle de ruído dos Galaxy Buds
// ======================================================================

class NoiseWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Prefs.init(context)
        val addr = BudsBattery.currentAddress()
        val head = BtHub.devices.value.firstOrNull { it.address == addr } ?: BtHub.devices.value.firstOrNull { it.kind == "HEAD" }
        val mode = addr?.let { BudsBattery.levels.value[it]?.noise } ?: -1
        provideContent { GlanceTheme { NoiseContent(head?.name, mode) } }
    }
}

class NoiseWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NoiseWidget()
}

@Composable
private fun NoiseContent(name: String?, mode: Int) {
    Column(
        GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(24.dp)
            .background(GlanceTheme.colors.widgetBackground).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.clickable(openApp)) {
            Image(
                ImageProvider(R.drawable.ic_w_headphones), null, GlanceModifier.size(20.dp),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
            )
            Spacer(GlanceModifier.width(8.dp))
            Text(
                name ?: "Fones desconectados",
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.height(10.dp))
        Row(GlanceModifier.fillMaxWidth()) {
            listOf(
                BudsBattery.NOISE_OFF to "Desligado",
                BudsBattery.NOISE_AMBIENT to "Ambiente",
                BudsBattery.NOISE_ANC to "Cancelar",
            ).forEachIndexed { i, (m, label) ->
                if (i > 0) Spacer(GlanceModifier.width(6.dp))
                val sel = m == mode
                Box(
                    GlanceModifier.defaultWeight().height(40.dp).cornerRadius(20.dp)
                        .background(if (sel) GlanceTheme.colors.primary else GlanceTheme.colors.secondaryContainer)
                        .clickable(actionRunCallback<NoiseAction>(actionParametersOf(NoiseAction.MODE to m))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = TextStyle(
                            color = if (sel) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSecondaryContainer,
                            fontSize = 12.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

class NoiseAction : ActionCallback {
    companion object {
        val MODE = ActionParameters.Key<Int>("mode")
    }

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Prefs.init(context)
        val mode = parameters[MODE] ?: return
        if (BtHub.devices.value.isEmpty()) {
            BtHub.start(context)
            delay(1500)
        }
        BudsBattery.setNoise(context, mode)
        delay(300)
        NoiseWidget().updateAll(context)
    }
}

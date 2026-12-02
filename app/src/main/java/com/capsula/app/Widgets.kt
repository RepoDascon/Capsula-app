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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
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
private fun ringBitmap(level: Int, color: Color, track: Color, size: Int = 160): Bitmap {
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val stroke = size * 0.11f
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

/** Reduz a capa: imagens grandes estouram o limite de tamanho dos widgets. */
private fun shrink(bmp: Bitmap, max: Int = 300): Bitmap {
    val big = maxOf(bmp.width, bmp.height)
    if (big <= max) return bmp
    val k = max.toFloat() / big
    return Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt().coerceAtLeast(1), (bmp.height * k).toInt().coerceAtLeast(1), true)
}

/**
 * Fundo do widget de música: a capa do álbum desfocada e escurecida.
 * (Reduzir para poucos pixels e ampliar de volta dá um desfoque suave e leve.)
 */
private fun blurredBackground(art: Bitmap, tint: Color?): Bitmap {
    val small = Bitmap.createScaledBitmap(art, 10, 10, true)
    val out = Bitmap.createScaledBitmap(small, 200, 200, true).copy(Bitmap.Config.ARGB_8888, true)
    val overlay = lerp(Color.Black, tint ?: Color.Black, 0.25f).copy(alpha = 0.55f)
    Canvas(out).drawColor(overlay.toArgb())
    return out
}

/** Bateria do celular lida na hora (funciona mesmo com a cápsula parada). */
private fun phoneBattery(ctx: Context): BatteryInfo {
    val known = Bus.battery.value
    if (known.level >= 0) return known
    val i = try {
        ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    } catch (_: Exception) {
        null
    } ?: return known
    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
    return BatteryInfo(if (level >= 0) level * 100 / scale else -1, i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
}

private val openApp get() = actionStartActivity<MainActivity>()

private fun txt(color: ColorProvider, size: Int, bold: Boolean = false) =
    TextStyle(color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)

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

private fun batteryItems(phone: BatteryInfo, devices: List<BtDevice>, buds: Map<String, BudsLevels>): List<BattItem> {
    val out = ArrayList<BattItem>()
    out += BattItem("Celular", phone.level, R.drawable.ic_w_phone, phone.charging)
    val head = devices.firstOrNull { it.kind == "HEAD" }
    val b = head?.let { buds[it.address] }
    when {
        b != null && (b.left >= 0 || b.right >= 0) -> {
            if (b.left >= 0) out += BattItem("Esquerdo", b.left, R.drawable.ic_w_headphones)
            if (b.right >= 0) out += BattItem("Direito", b.right, R.drawable.ic_w_headphones)
            if (b.case >= 0) out += BattItem("Estojo", b.case, R.drawable.ic_w_case)
        }
        head != null && head.level >= 0 -> out += BattItem("Fones", head.level, R.drawable.ic_w_headphones)
    }
    devices.firstOrNull { it.kind == "WATCH" && it.level >= 0 }?.let {
        out += BattItem("Relógio", it.level, R.drawable.ic_w_watch)
    }
    return out
}

class BatteryWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Prefs.init(context)
        val initialPhone = phoneBattery(context)
        provideContent {
            // dados ao vivo: o widget muda junto com a bateria e os fones
            val phone by Bus.battery.collectAsState()
            val devices by BtHub.devices.collectAsState()
            val buds by BudsBattery.levels.collectAsState()
            val p = if (phone.level >= 0) phone else initialPhone
            GlanceTheme { BatteryContent(batteryItems(p, devices, buds)) }
        }
    }
}

class BatteryWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BatteryWidget()
}

@Composable
private fun BatteryContent(all: List<BattItem>) {
    val size = LocalSize.current
    // cabem ~76 dp por aparelho
    val max = (size.width.value / 76f).toInt().coerceIn(1, 5)
    val items = all.take(max)
    val tall = size.height >= 150.dp
    val ring: Dp = if (tall) 58.dp else 44.dp
    val track = Color(0x30888888)
    val green = Color(0xFF34C759)
    Column(
        GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(26.dp)
            .background(GlanceTheme.colors.widgetBackground).padding(8.dp).clickable(openApp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tall) {
            Text("Baterias", GlanceModifier.padding(start = 8.dp, top = 2.dp, bottom = 8.dp), style = txt(GlanceTheme.colors.onSurfaceVariant, 13, true))
        }
        Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { i, it ->
                if (i > 0) Spacer(GlanceModifier.width(6.dp))
                Column(
                    GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(20.dp)
                        .background(GlanceTheme.colors.secondaryContainer).padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            ImageProvider(ringBitmap(it.level, if (it.charging) green else levelColor(it.level), track)),
                            null, GlanceModifier.size(ring),
                        )
                        Image(
                            ImageProvider(if (it.charging) R.drawable.ic_w_bolt else it.icon), null,
                            GlanceModifier.size(ring * 0.42f),
                            colorFilter = ColorFilter.tint(
                                if (it.charging) ColorProvider(green) else GlanceTheme.colors.onSecondaryContainer
                            ),
                        )
                    }
                    Spacer(GlanceModifier.height(4.dp))
                    Text(
                        if (it.level >= 0) "${it.level}%" else "—",
                        style = txt(GlanceTheme.colors.onSecondaryContainer, if (tall) 17 else 14, true),
                    )
                    Text(it.label, style = txt(GlanceTheme.colors.onSecondaryContainer, 11), maxLines = 1)
                }
            }
        }
    }
}

// ======================================================================
// Música
// ======================================================================

class MusicWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Prefs.init(context)
        MediaHub.attach(context)
        provideContent {
            // dados ao vivo: muda junto com a música e o play/pause
            val m by MediaHub.info.collectAsState()
            val raw = m?.art
            val art = remember(raw) { raw?.let { shrink(it) } }
            val tint = remember(raw) { albumColor(raw) }
            val bg = remember(raw) { art?.let { blurredBackground(it, tint) } }
            GlanceTheme { MusicContent(m, art, tint, bg) }
        }
    }
}

class MusicWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MusicWidget()
}

@Composable
private fun MusicContent(m: MediaInfo?, art: Bitmap?, tint: Color?, bg: Bitmap?) {
    val size = LocalSize.current
    val white = ColorProvider(Color.White)
    val soft = ColorProvider(Color(0xCCFFFFFF))
    Box(
        GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(26.dp)
            .background(ColorProvider(if (tint != null) lerp(Color.Black, tint, 0.35f) else Color(0xFF1E1D23))),
    ) {
        if (bg != null) {
            Image(ImageProvider(bg), null, GlanceModifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        if (m == null) {
            Row(GlanceModifier.fillMaxSize().padding(16.dp).clickable(openApp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    GlanceModifier.size(52.dp).cornerRadius(16.dp).background(ColorProvider(Color(0x26FFFFFF))),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(ImageProvider(R.drawable.ic_w_music), null, GlanceModifier.size(26.dp), colorFilter = ColorFilter.tint(white))
                }
                Spacer(GlanceModifier.width(14.dp))
                Column {
                    Text("Nada tocando", style = txt(white, 16, true))
                    Text("Dê play no seu app de música", style = txt(soft, 12))
                }
            }
        } else if (size.height >= 170.dp && size.width >= 160.dp) {
            // alto: capa grande em cima, textos e controles embaixo
            Column(GlanceModifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val artSize = minOf(size.height - 124.dp, size.width - 28.dp).coerceAtLeast(56.dp)
                Art(art, m.title, artSize, 20.dp)
                Spacer(GlanceModifier.height(8.dp))
                Text(m.title, style = txt(white, 15, true), maxLines = 1)
                Text(m.artist, style = txt(soft, 12), maxLines = 1)
                Spacer(GlanceModifier.defaultWeight())
                Controls(m.playing, white, 46)
            }
        } else {
            // largo: capa à esquerda, textos e controles à direita
            Row(GlanceModifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(art, m.title, (size.height - 24.dp).coerceIn(48.dp, 120.dp), 18.dp)
                Spacer(GlanceModifier.width(12.dp))
                Column(GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    Text(m.title, style = txt(white, 15, true), maxLines = 1)
                    Text(m.artist, style = txt(soft, 12), maxLines = 1)
                    Spacer(GlanceModifier.height(8.dp))
                    Controls(m.playing, white, if (size.height >= 110.dp) 44 else 36)
                }
            }
        }
    }
}

@Composable
private fun Art(art: Bitmap?, title: String, size: Dp, radius: Dp) {
    if (art != null) {
        Image(ImageProvider(art), title, GlanceModifier.size(size).cornerRadius(radius), contentScale = ContentScale.Crop)
    } else {
        Box(
            GlanceModifier.size(size).cornerRadius(radius).background(ColorProvider(Color(0x26FFFFFF))),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                ImageProvider(R.drawable.ic_w_music), null, GlanceModifier.size(size * 0.45f),
                colorFilter = ColorFilter.tint(ColorProvider(Color.White)),
            )
        }
    }
}

@Composable
private fun Controls(playing: Boolean, fg: ColorProvider, play: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RoundButton(R.drawable.ic_w_prev, fg, actionRunCallback<PrevAction>(), play - 8)
        Spacer(GlanceModifier.width(10.dp))
        Box(
            GlanceModifier.size(play.dp).cornerRadius((play / 2).dp).background(ColorProvider(Color(0xF2FFFFFF)))
                .clickable(actionRunCallback<PlayPauseAction>()),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                ImageProvider(if (playing) R.drawable.ic_w_pause else R.drawable.ic_w_play), "Play/Pause",
                GlanceModifier.size((play * 0.56f).dp), colorFilter = ColorFilter.tint(ColorProvider(Color.Black)),
            )
        }
        Spacer(GlanceModifier.width(10.dp))
        RoundButton(R.drawable.ic_w_next, fg, actionRunCallback<NextAction>(), play - 8)
    }
}

@Composable
private fun RoundButton(icon: Int, tint: ColorProvider, action: Action, size: Int) {
    Box(
        GlanceModifier.size(size.dp).cornerRadius((size / 2).dp).background(ColorProvider(Color(0x26FFFFFF))).clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Image(ImageProvider(icon), null, GlanceModifier.size((size * 0.6f).dp), colorFilter = ColorFilter.tint(tint))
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
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Prefs.init(context)
        if (BtHub.devices.value.isEmpty()) BtHub.start(context)
        provideContent {
            // dados ao vivo: o botão selecionado acompanha o modo atual
            val devices by BtHub.devices.collectAsState()
            val levels by BudsBattery.levels.collectAsState()
            val addr = BudsBattery.currentAddress()
            val head = devices.firstOrNull { it.address == addr }
                ?: devices.firstOrNull { it.kind == "HEAD" && it.name.contains("Buds", true) }
                ?: devices.firstOrNull { it.kind == "HEAD" }
            val lv = (addr ?: head?.address)?.let { levels[it] }
            GlanceTheme { NoiseContent(head, lv) }
        }
    }
}

class NoiseWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NoiseWidget()
}

@Composable
private fun NoiseContent(head: BtDevice?, lv: BudsLevels?) {
    val size = LocalSize.current
    val mode = lv?.noise ?: -1
    val showLabels = size.width >= 230.dp
    Column(
        GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(26.dp)
            .background(GlanceTheme.colors.widgetBackground).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(GlanceModifier.fillMaxWidth().clickable(openApp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                GlanceModifier.size(34.dp).cornerRadius(17.dp).background(GlanceTheme.colors.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    ImageProvider(R.drawable.ic_w_headphones), null, GlanceModifier.size(18.dp),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                )
            }
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(head?.name ?: "Fones desconectados", style = txt(GlanceTheme.colors.onSurface, 14, true), maxLines = 1)
                val parts = if (lv == null) emptyList() else listOfNotNull(
                    if (lv.left >= 0) "E ${lv.left}%" else null,
                    if (lv.right >= 0) "D ${lv.right}%" else null,
                    if (lv.case >= 0) "Estojo ${lv.case}%" else null,
                )
                val sub = when {
                    head == null -> "Conecte os Galaxy Buds"
                    parts.isNotEmpty() -> parts.joinToString(" · ")
                    head.level >= 0 -> "Bateria ${head.level}%"
                    else -> "Toque num modo para trocar"
                }
                Text(sub, style = txt(GlanceTheme.colors.onSurfaceVariant, 11), maxLines = 1)
            }
        }
        Spacer(GlanceModifier.height(10.dp))
        // seletor segmentado
        Row(
            GlanceModifier.fillMaxWidth().defaultWeight().cornerRadius(22.dp)
                .background(GlanceTheme.colors.surfaceVariant).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                Triple(BudsBattery.NOISE_OFF, "Desligado", R.drawable.ic_w_noise_off),
                Triple(BudsBattery.NOISE_AMBIENT, "Ambiente", R.drawable.ic_w_ambient),
                Triple(BudsBattery.NOISE_ANC, "Cancelar", R.drawable.ic_w_anc),
            ).forEach { (m, label, icon) ->
                val sel = m == mode
                val fg = if (sel) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSurfaceVariant
                Row(
                    GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(18.dp)
                        .background(if (sel) GlanceTheme.colors.primary else ColorProvider(Color.Transparent))
                        .clickable(actionRunCallback<NoiseAction>(actionParametersOf(NoiseAction.MODE to m))),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(ImageProvider(icon), label, GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(fg))
                    if (showLabels) {
                        Spacer(GlanceModifier.width(4.dp))
                        Text(label, style = txt(fg, 12, sel), maxLines = 1)
                    }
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
        // o modo escolhido aparece na hora, antes mesmo de os fones confirmarem
        BudsBattery.setNoise(context, mode)
        NoiseWidget().updateAll(context)
    }
}

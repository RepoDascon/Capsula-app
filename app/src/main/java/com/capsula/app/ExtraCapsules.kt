package com.capsula.app

import android.content.Intent
import android.os.Build
import android.provider.AlarmClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Tipos de cápsula extra. */
enum class ExtraType(val label: String) {
    NONE("Nenhuma"),
    BATTERY("Bateria"),
    TEMP("Temperatura"),
    BUDS("Fones"),
    DATE("Data"),
    ALARM("Próximo alarme"),
    SPEED("Internet"),
    ;

    companion object {
        fun of(n: String) = entries.firstOrNull { it.name == n } ?: NONE
    }
}

/** Conteúdo de uma cápsula extra: ícone, texto e cor; null se não há nada para mostrar. */
private data class ExtraContent(val icon: ImageVector, val text: String, val tint: Color? = null)

@Composable
fun ExtraCapsule(slot: Int) {
    val ctx = LocalContext.current
    val cfg by Prefs.config.collectAsState()
    val hidden by Bus.hidden.collectAsState()
    val expanded by Bus.expanded.collectAsState()
    val batt by Bus.battery.collectAsState()
    val buds by BudsBattery.levels.collectAsState()
    val devices by BtHub.devices.collectAsState()
    val nextAlarm by Sys.nextAlarm.collectAsState()
    val speed by Sys.speed.collectAsState()
    val type = ExtraType.of(if (slot == 0) cfg.extra1 else cfg.extra2)
    val mainW by Bus.mainWidth.collectAsState()
    // some quando a cápsula principal cresce até onde esta está (avisos largos)
    val x = if (slot == 0) cfg.extra1X else cfg.extra2X
    val blocked = kotlin.math.abs(x) - 40 < mainW / 2 + 4
    val minuteTick = ticker(30_000)

    val content: ExtraContent? = when (type) {
        ExtraType.NONE -> null
        ExtraType.BATTERY -> if (batt.level < 0) null else ExtraContent(
            when {
                batt.charging -> Icons.Filled.BatteryChargingFull
                batt.level > 80 -> Icons.Filled.BatteryFull
                batt.level > 20 -> Icons.Filled.BatteryStd
                else -> Icons.Filled.BatteryAlert
            },
            "${batt.level}%",
            if (batt.charging) Green else levelColor(batt.level),
        )
        ExtraType.TEMP -> if (batt.temp <= 0f) null else ExtraContent(
            Icons.Filled.Thermostat,
            "${batt.temp.toInt()}°",
            if (batt.temp >= 42f) Color(0xFFFF453A) else null,
        )
        ExtraType.BUDS -> {
            val head = devices.firstOrNull { it.kind == "HEAD" }
            val b = head?.let { buds[it.address] }
            when {
                b != null -> {
                    val parts = listOfNotNull(
                        if (b.left >= 0) "E${b.left}" else null,
                        if (b.right >= 0) "D${b.right}" else null,
                    )
                    val low = listOf(b.left, b.right).filter { it >= 0 }.minOrNull() ?: 100
                    ExtraContent(Icons.Filled.Headphones, parts.joinToString(" "), levelColor(low))
                }
                head != null && head.level >= 0 -> ExtraContent(Icons.Filled.Headphones, "${head.level}%", levelColor(head.level))
                else -> null
            }
        }
        ExtraType.DATE -> {
            val txt = remember(minuteTick) {
                SimpleDateFormat("EEE d", Locale("pt", "BR")).format(Date()).replace(".", "")
            }
            ExtraContent(Icons.Filled.CalendarToday, txt)
        }
        ExtraType.ALARM -> if (nextAlarm <= System.currentTimeMillis()) null else {
            val txt = remember(nextAlarm) { SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date(nextAlarm)) }
            ExtraContent(Icons.Filled.Alarm, txt, Orange)
        }
        ExtraType.SPEED -> if (speed.second > speed.first * 2 && speed.second > 20_000) {
            ExtraContent(Icons.Filled.ArrowUpward, fmtSpeed(speed.second))
        } else {
            ExtraContent(Icons.Filled.ArrowDownward, fmtSpeed(speed.first))
        }
    }

    val scheme = if (Build.VERSION.SDK_INT >= 31) dynamicDarkColorScheme(ctx) else darkColorScheme()
    val bg = when (cfg.bgStyle) {
        "YOU" -> scheme.primaryContainer
        "GRAY" -> Color(0xFF202124)
        "GLASS" -> Color(0xC7141414)
        else -> Color.Black
    }
    val fg = if (cfg.bgStyle == "YOU") scheme.onPrimaryContainer else Color.White
    val shape = RoundedCornerShape(if (cfg.shape == "ROUNDED") minOf(cfg.height / 2, 12).dp else (cfg.height / 2).dp)
    val borderMod = when (cfg.border) {
        "YOU", "ALBUM", "RAINBOW" -> Modifier.border(1.5.dp, scheme.primary, shape)
        else -> Modifier
    }

    MaterialTheme(colorScheme = scheme) {
        AnimatedVisibility(
            visible = content != null && cfg.enabled && !hidden && !expanded && !blocked,
            enter = scaleIn(spring(dampingRatio = 0.6f, stiffness = 500f)) + fadeIn(),
            exit = scaleOut() + fadeOut(),
        ) {
            val c = content ?: return@AnimatedVisibility
            Row(
                Modifier
                    .height(cfg.height.dp)
                    .clip(shape)
                    .background(bg)
                    .then(borderMod)
                    .clickable { onExtraClick(ctx, type) }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(c.icon, null, Modifier.size(16.dp), tint = c.tint ?: fg)
                AnimatedContent(c.text, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "extra") { t ->
                    Text(t, color = fg, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

private fun onExtraClick(ctx: android.content.Context, type: ExtraType) {
    when (type) {
        ExtraType.ALARM -> try {
            ctx.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
        ExtraType.DATE -> try {
            ctx.startActivity(
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
        else -> {
            Bus.page.value = 1
            Bus.expanded.value = true
        }
    }
}

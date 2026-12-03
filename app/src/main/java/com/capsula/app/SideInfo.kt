package com.capsula.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Informação fixa nos lados da câmera quando a cápsula está parada
 * (substitui as antigas cápsulas extras, que eram janelas separadas).
 */
enum class SideType(val label: String) {
    NONE("Nada"),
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

/** O que aparece num lado: ícone, texto e cor (null = cor normal). */
data class SideContent(val icon: ImageVector, val text: String, val tint: Color? = null)

/** Conteúdo atual de um lado, ou null se não há nada para mostrar agora. */
@Composable
fun sideContent(type: String): SideContent? {
    return when (SideType.of(type)) {
        SideType.NONE -> null
        SideType.BATTERY -> {
            val batt by Bus.battery.collectAsState()
            if (batt.level < 0) null else SideContent(
                when {
                    batt.charging -> Icons.Filled.BatteryChargingFull
                    batt.level > 80 -> Icons.Filled.BatteryFull
                    batt.level > 20 -> Icons.Filled.BatteryStd
                    else -> Icons.Filled.BatteryAlert
                },
                "${batt.level}%",
                if (batt.charging) Green else if (batt.level <= 20) levelColor(batt.level) else null,
            )
        }
        SideType.TEMP -> {
            val batt by Bus.battery.collectAsState()
            if (batt.temp <= 0f) null else SideContent(
                Icons.Filled.Thermostat,
                "${batt.temp.toInt()}°",
                if (batt.temp >= 42f) Color(0xFFFF453A) else null,
            )
        }
        SideType.BUDS -> {
            val buds by BudsBattery.levels.collectAsState()
            val devices by BtHub.devices.collectAsState()
            val head = devices.firstOrNull { it.kind == "HEAD" }
            val b = head?.let { buds[it.address] }
            when {
                b != null && (b.left >= 0 || b.right >= 0) -> {
                    val parts = listOfNotNull(
                        if (b.left >= 0) "E${b.left}" else null,
                        if (b.right >= 0) "D${b.right}" else null,
                    )
                    val low = listOf(b.left, b.right).filter { it >= 0 }.minOrNull() ?: 100
                    SideContent(Icons.Filled.Headphones, parts.joinToString(" "), if (low <= 20) levelColor(low) else null)
                }
                head != null && head.level >= 0 ->
                    SideContent(Icons.Filled.Headphones, "${head.level}%", if (head.level <= 20) levelColor(head.level) else null)
                else -> null
            }
        }
        SideType.DATE -> {
            val tick = ticker(60_000)
            val txt = remember(tick / 600_000) {
                SimpleDateFormat("EEE d", Locale("pt", "BR")).format(Date()).replace(".", "")
            }
            SideContent(Icons.Filled.CalendarToday, txt)
        }
        SideType.ALARM -> {
            val next by Sys.nextAlarm.collectAsState()
            if (next <= System.currentTimeMillis()) null else {
                val txt = remember(next) { SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date(next)) }
                SideContent(Icons.Filled.Alarm, txt, Orange)
            }
        }
        SideType.SPEED -> {
            val sp by Sys.speed.collectAsState()
            if (sp.second > sp.first * 2 && sp.second > 20_000) SideContent(Icons.Filled.ArrowUpward, fmtSpeed(sp.second))
            else SideContent(Icons.Filled.ArrowDownward, fmtSpeed(sp.first))
        }
    }
}

/** Largura aproximada (dp) que um lado precisa para caber sem cortar. */
fun sideWidthDp(c: SideContent?): Int = if (c == null) 0 else 16 + 5 + c.text.length * 8 + 12

/** Cápsula parada com informação à esquerda e/ou à direita da câmera. */
@Composable
fun SidesPill(cfg: Config, idleW: Int, sideW: Int, left: SideContent?, right: SideContent?) {
    Row(
        Modifier.height(cfg.height.dp).width((idleW + sideW * 2).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(sideW.dp).padding(start = 10.dp), contentAlignment = Alignment.CenterStart) {
            left?.let { SideChip(it) }
        }
        Spacer(Modifier.width(idleW.dp))
        Box(Modifier.width(sideW.dp).padding(end = 10.dp), contentAlignment = Alignment.CenterEnd) {
            right?.let { SideChip(it) }
        }
    }
}

@Composable
private fun SideChip(c: SideContent) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(c.icon, null, Modifier.size(16.dp), tint = c.tint ?: LocalContentColor.current)
        AnimatedContent(c.text, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "side") { t ->
            Text(
                t,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                color = c.tint ?: LocalContentColor.current,
            )
        }
    }
}

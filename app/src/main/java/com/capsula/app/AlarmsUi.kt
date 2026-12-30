package com.capsula.app

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// ---------- aba "Alarmes" do painel ----------

@Composable
fun AlarmsPage(svc: CapsuleHost) {
    val ctx = LocalContext.current
    val alarms by Alarms.list.collectAsState()
    val snoozeAt by Alarms.snoozeAt.collectAsState()
    val clock by Alarms.clockNotif.collectAsState()
    val sysNext by Sys.nextAlarm.collectAsState()
    var editing by remember { mutableStateOf<CapAlarm?>(null) }
    val tick = ticker(30_000)

    editing?.let { a ->
        AlarmEditor(a, isNew = alarms.none { it.id == a.id }, onClose = { editing = null })
        return
    }

    Column(Modifier.fillMaxWidth().heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
        // app Relógio do celular
        val ours = remember(tick, alarms, snoozeAt) { Alarms.upcoming()?.second ?: 0L }
        val clockNext = if (sysNext > 0 && kotlin.math.abs(sysNext - ours) > 60_000) sysNext else 0L
        if (clock != null || clockNext > 0) {
            SectionTitle("Relógio do celular")
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val c = clock
                if (c != null) {
                    Text(c.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (c.text.isNotBlank()) Text(c.text, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                } else {
                    Text("Próximo: " + whenText(clockNext), fontWeight = FontWeight.SemiBold)
                    Text("em " + fmtMinutes(((clockNext - System.currentTimeMillis()) / 60_000).toInt().coerceAtLeast(0)), style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    c?.actions?.take(3)?.forEach { (label, pi) ->
                        Chip(label) { try { pi.send() } catch (_: Exception) {} }
                    }
                    Chip("Abrir Relógio") { svc.collapse(); Alarms.openClockAlarms(ctx) }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // alarmes da Cápsula
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Alarmes da Cápsula", Modifier.weight(1f))
            IconButton({
                val c = Calendar.getInstance().apply { add(Calendar.HOUR_OF_DAY, 1) }
                editing = CapAlarm(Alarms.newId(), c.get(Calendar.HOUR_OF_DAY), 0)
            }) { Icon(Icons.Filled.Add, "Novo alarme") }
        }
        if (snoozeAt > System.currentTimeMillis()) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp))
                    .background(Orange.copy(alpha = 0.18f)).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Snooze, null, Modifier.size(18.dp), tint = Orange)
                Spacer(Modifier.width(8.dp))
                Text("Soneca até " + hm(snoozeAt), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton({ Alarms.cancelSnooze() }) { Text("Cancelar", color = Orange) }
            }
        }
        if (alarms.isEmpty()) {
            EmptyText("Toque em + para criar um alarme")
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                alarms.forEach { a ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { editing = a }
                            .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "%02d:%02d".format(a.hour, a.minute),
                                fontSize = 26.sp, fontWeight = FontWeight.Medium,
                                color = if (a.enabled) Color.Unspecified else Color.White.copy(alpha = 0.45f),
                            )
                            val sub = listOf(a.label, Alarms.daysText(a.days)).filter { it.isNotBlank() }.joinToString(" · ")
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = if (a.enabled) 0.75f else 0.4f))
                        }
                        Switch(
                            a.enabled, { Alarms.setEnabled(a.id, it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }
            val next = remember(tick, alarms, snoozeAt) { Alarms.upcoming() }
            if (next != null) {
                Text(
                    "Próximo em " + fmtMinutes(((next.second - System.currentTimeMillis()) / 60_000).toInt().coerceAtLeast(0)),
                    Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f),
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(start = 4.dp, bottom = 6.dp), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.65f))
}

@Composable
private fun Chip(label: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) { Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
}

@Composable
private fun AlarmEditor(start: CapAlarm, isNew: Boolean, onClose: () -> Unit) {
    var hour by remember { mutableIntStateOf(start.hour) }
    var minute by remember { mutableIntStateOf(start.minute) }
    var days by remember { mutableIntStateOf(start.days) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (isNew) "Novo alarme" else "Editar alarme", style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Stepper("%02d".format(hour), { hour = (hour + 1) % 24 }, { hour = (hour + 23) % 24 })
            Text(":", fontSize = 40.sp, modifier = Modifier.padding(horizontal = 4.dp))
            Stepper("%02d".format(minute), { minute = (minute + 1) % 60 }, { minute = (minute + 59) % 60 })
        }
        // atalhos de minuto
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 15, 30, 45).forEach { m -> Chip(":%02d".format(m)) { minute = m } }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("D", "S", "T", "Q", "Q", "S", "S").forEachIndexed { i, l ->
                val on = days and (1 shl i) != 0
                Box(
                    Modifier.size(34.dp).clip(CircleShape)
                        .background(if (on) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.10f))
                        .clickable { days = days xor (1 shl i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(l, color = if (on) MaterialTheme.colorScheme.onPrimary else Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Text(
            Alarms.daysText(days) + " · toca " + whenText(Alarms.nextTrigger(CapAlarm(0, hour, minute, days))),
            Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f),
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (!isNew) IconButton({ Alarms.delete(start.id); onClose() }) { Icon(Icons.Filled.Delete, "Apagar") }
            Spacer(Modifier.weight(1f))
            TextButton(onClose) { Text("Cancelar", color = Color.White) }
            Button({
                Alarms.upsert(start.copy(hour = hour, minute = minute, days = days, enabled = true))
                onClose()
            }) { Text("Salvar") }
        }
    }
}

/** Número grande com setas; segurar a seta repete. */
@Composable
private fun Stepper(text: String, up: () -> Unit, down: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        RepeatIcon(Icons.Filled.KeyboardArrowUp, up)
        Text(text, fontSize = 40.sp, fontWeight = FontWeight.Medium)
        RepeatIcon(Icons.Filled.KeyboardArrowDown, down)
    }
}

@Composable
private fun RepeatIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, action: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val act by rememberUpdatedState(action)
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        delay(450)
        while (true) {
            act()
            delay(90)
        }
    }
    Box(
        Modifier.size(44.dp, 30.dp).clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .clickable(src, null) { act() },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null) }
}

private fun hm(t: Long) = SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(t)

/** "hoje, 06:30", "amanhã, 06:30" ou "qua, 06:30". */
fun whenText(t: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = t }
    val today = Calendar.getInstance()
    val days = ((c.apply { set(Calendar.HOUR_OF_DAY, 12) }.timeInMillis -
        today.apply { set(Calendar.HOUR_OF_DAY, 12) }.timeInMillis) / 86_400_000L).toInt()
    val day = when (days) {
        0 -> "hoje"
        1 -> "amanhã"
        else -> SimpleDateFormat("EEE", Locale("pt", "BR")).format(t).trimEnd('.')
    }
    return day + ", " + hm(t)
}

// ---------- tela do alarme tocando (acende a tela e aparece por cima do bloqueio) ----------

class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        Alarms.init(this)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val ringing by Clock.ringing.collectAsState()
            LaunchedEffect(ringing) { if (!ringing) finish() }
            val cfg by Prefs.config.collectAsState()
            val base = if (Build.VERSION.SDK_INT >= 31) dynamicDarkColorScheme(this) else darkColorScheme()
            MaterialTheme(colorScheme = base) { AlarmScreen(cfg) }
        }
    }
}

@Composable
private fun AlarmScreen(cfg: Config) {
    val label by Clock.ringLabel.collectAsState()
    val isAlarm = Clock.ringAlarmId.collectAsState().value >= 0
    val tick = ticker(1_000)
    val now = remember(tick) { hm(System.currentTimeMillis()) }
    val bg = when (cfg.bgStyle) {
        "YOU" -> MaterialTheme.colorScheme.primaryContainer
        "GRAY" -> Color(0xFF202124)
        else -> Color.Black
    }
    val fg = if (cfg.bgStyle == "YOU") MaterialTheme.colorScheme.onPrimaryContainer else Color.White
    Box(
        Modifier.fillMaxSize().background(bg.copy(alpha = 0.96f))
            .clickable(remember { MutableInteractionSource() }, null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Alarm, null, Modifier.size(48.dp), tint = Orange)
            Spacer(Modifier.height(12.dp))
            Text(now, fontSize = 72.sp, fontWeight = FontWeight.Light, color = fg)
            Text(label, style = MaterialTheme.typography.titleMedium, color = fg.copy(alpha = 0.8f))
            Spacer(Modifier.height(48.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (isAlarm) {
                    Button(
                        { Alarms.snooze(10) },
                        Modifier.height(56.dp).width(150.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = fg.copy(alpha = 0.15f), contentColor = fg),
                    ) { Text("Soneca 10 min") }
                }
                Button(
                    { Clock.stopAlarm() },
                    Modifier.height(56.dp).width(150.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Color.Black),
                ) { Text("Parar", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

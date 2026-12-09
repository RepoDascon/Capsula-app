package com.capsula.alwayson

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val tick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            val scheme = when {
                Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(this)
                Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(this)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialTheme(colorScheme = scheme) { SettingsScreen(tick.intValue) }
        }
    }

    override fun onResume() {
        super.onResume()
        tick.intValue++
        if (Prefs.config.value.enabled) AodService.start(this)
    }
}

private fun open(ctx: Context, intent: Intent) {
    try {
        ctx.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(ctx, "Não consegui abrir essa tela", Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen(tick: Int) {
    val ctx = LocalContext.current
    val cfg by Prefs.config.collectAsState()
    val overlayOn = remember(tick) { Settings.canDrawOverlays(ctx) }
    val notifOn = remember(tick) { NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName) }
    val postLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var micOn by remember(tick) { mutableStateOf(AudioLevel.hasPermission(ctx)) }
    var photosOn by remember(tick) { mutableStateOf(hasPhotos(ctx)) }
    var calendarOn by remember(tick) { mutableStateOf(hasCalendar(ctx)) }
    val photosLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        photosOn = ok
        if (ok) Prefs.update { it.copy(pagePhotos = true) }
    }
    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        calendarOn = ok
        if (ok) Prefs.update { it.copy(pageCalendar = true) }
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        micOn = ok
        if (ok) Prefs.update { it.copy(ambientPulse = true) }
    }

    val upd by Updater.state.collectAsState()
    val ready = cfg.enabled && overlayOn
    val styleName = CLOCK_STYLES.firstOrNull { it.first == cfg.clockStyle }?.second ?: "Fino"
    val groups = listOf(
        SettingsGroup("Tela", listOf(
            SettingsPage("clock", "Relógio", "$styleName · ${clockColorName(cfg)}" + if (cfg.seconds) " · segundos" else "", Icons.Filled.Schedule, 0),
            SettingsPage(
                "look", "Tela e conteúdo",
                "Brilho ${cfg.brightness}%" + (if (cfg.ambient) " · ambilight" else "") +
                    listOfNotNull(if (cfg.pagePhotos) "fotos" else null, if (cfg.pageCalendar) "calendário" else null)
                        .joinToString("") { " · $it" },
                Icons.Filled.Palette, 0,
            ),
        )),
        SettingsGroup("Sistema", listOf(
            SettingsPage("perms", "Permissões e ajuda", if (overlayOn && notifOn) "Tudo pronto · gestos e quando aparece" else "Falta permitir algo", Icons.Filled.Shield, 2),
            SettingsPage(
                "update", "Atualização",
                when (val u = upd) {
                    is Updater.State.Available -> "Nova versão ${u.release.version} disponível!"
                    Updater.State.UpToDate -> "Versão mais recente"
                    else -> "Versão ${Updater.currentVersion(ctx)}"
                },
                Icons.Filled.SystemUpdate, 2,
            ),
        )),
    )

    SettingsNav(
        appTitle = "Always On",
        groups = groups,
        hero = {
            HeroCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // prévia: telinha preta com o relógio
                    Box(
                        Modifier.size(width = 84.dp, height = 56.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            java.text.SimpleDateFormat("HH:mm", java.util.Locale("pt", "BR")).format(java.util.Date()),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Light,
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Always On", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            when {
                                !cfg.enabled -> "Desligado"
                                !overlayOn -> "Falta a permissão de sobreposição"
                                else -> "Pronto: apague a tela carregando"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                    Switch(checked = cfg.enabled, onCheckedChange = { v ->
                        Prefs.update { it.copy(enabled = v) }
                        if (v) AodService.start(ctx) else ctx.stopService(Intent(ctx, AodService::class.java))
                    })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ AlwaysOn.show(ctx, manual = true) }) { Text("Ver agora") }
                    if (!overlayOn) {
                        FilledTonalButton({
                            open(ctx, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                        }) { Text("Permitir sobreposição") }
                    }
                }
                if (upd is Updater.State.Available) {
                    Text("🎉 Nova versão disponível — veja em Atualização", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                if (!ready) Spacer(Modifier.height(0.dp))
            }
        },
        detail = { key ->
            when (key) {
                "clock" -> {
                    item {
                        Section("Estilo") {
                            ChipsItem("Escolha o visual do relógio", CLOCK_STYLES, cfg.clockStyle) { k -> Prefs.update { it.copy(clockStyle = k) } }
                        }
                    }
                    item {
                        Section("Cor") {
                            ClockColorPicker(cfg)
                        }
                    }
                    item {
                        Section("Segundos") {
                            SwitchRow("Mostrar segundos", cfg.seconds) { v -> Prefs.update { it.copy(seconds = v) } }
                            if (cfg.seconds && cfg.clockStyle != "ANALOG") {
                                ChipsItem("Posição", SECONDS_POSITIONS, cfg.secondsPos) { k -> Prefs.update { it.copy(secondsPos = k) } }
                                LabeledSlider("Tamanho", cfg.secondsScale, 25..100, "%") { v -> Prefs.update { it.copy(secondsScale = v) } }
                            }
                        }
                    }
                }
                "look" -> {
                    item {
                        Section("Tela") {
                            LabeledSlider("Brilho", cfg.brightness, 1..40, "%") { v -> Prefs.update { it.copy(brightness = v) } }
                            SwitchRow("Girar sozinho (mesmo com a rotação do celular bloqueada)", cfg.autoRotate) { v ->
                                Prefs.update { it.copy(autoRotate = v) }
                            }
                            SwitchRow("Modo noturno vermelho (22h às 6h)", cfg.nightRed) { v -> Prefs.update { it.copy(nightRed = v) } }
                        }
                    }
                    item {
                        Section("Ambilight") {
                            SwitchRow("Bordas com as cores da capa do álbum", cfg.ambient) { v -> Prefs.update { it.copy(ambient = v) } }
                            if (cfg.ambient) {
                                SwitchRow("Pulsar com a música", cfg.ambientPulse && micOn) { v ->
                                    if (v && !micOn) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    else Prefs.update { it.copy(ambientPulse = v) }
                                }
                                Text(
                                    "Para pulsar, o Android pede a permissão de \"Microfone\". Nada é gravado: só o volume do som que está tocando é lido.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                if (cfg.ambientPulse && micOn) {
                                    val ctx = LocalContext.current
                                    val result = remember { AudioLevel.lastResult(ctx) }
                                    Text(
                                        when (result) {
                                            true -> "Funcionando: pulsa no ritmo da música."
                                            false -> "Seu celular não entregou o som da música (comum com fones Bluetooth). " +
                                                "Nesses casos o ambilight pulsa num ritmo simulado; com o som no alto-falante, segue a batida."
                                            null -> "Toque uma música com o Always On aberto: aqui vai aparecer se ele consegue seguir a batida."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (result == false) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                    item {
                        Section("O que mostrar") {
                            SwitchRow("Controles da música", cfg.media) { v -> Prefs.update { it.copy(media = v) } }
                            SwitchRow("Próximo alarme", cfg.showAlarm) { v -> Prefs.update { it.copy(showAlarm = v) } }
                            SwitchRow("Ícones das notificações pendentes", cfg.notifIcons) { v -> Prefs.update { it.copy(notifIcons = v) } }
                        }
                    }
                    item {
                        Section("Clima") {
                            WeatherSettings(cfg)
                        }
                    }
                    item {
                        Section("Páginas extras (deslize para o lado)") {
                            SwitchRow("Fotos da galeria (slideshow)", cfg.pagePhotos) { v ->
                                if (v && !photosOn) photosLauncher.launch(PHOTO_PERMISSION)
                                else Prefs.update { it.copy(pagePhotos = v) }
                            }
                            if (cfg.pagePhotos && !photosOn) {
                                FilledTonalButton({ photosLauncher.launch(PHOTO_PERMISSION) }) { Text("Permitir acesso às fotos") }
                            }
                            SwitchRow("Calendário e próximos compromissos", cfg.pageCalendar) { v ->
                                if (v && !calendarOn) calendarLauncher.launch(Manifest.permission.READ_CALENDAR)
                                else Prefs.update { it.copy(pageCalendar = v) }
                            }
                            if (cfg.pageCalendar && !calendarOn) {
                                FilledTonalButton({ calendarLauncher.launch(Manifest.permission.READ_CALENDAR) }) { Text("Permitir acesso à agenda") }
                            }
                        }
                    }
                }
                "perms" -> {
                    item {
                        Section("Necessárias") {
                            PermRow("Sobrepor a outros apps", "Para abrir sozinho com a tela apagada", overlayOn) {
                                open(ctx, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                            }
                            PermRow("Acesso a notificações", "Música e ícones das notificações (o conteúdo não é lido)", notifOn) {
                                open(ctx, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            }
                        }
                    }
                    item {
                        Section("Opcionais") {
                            if (Build.VERSION.SDK_INT >= 33) {
                                Text("Notificações: mostra o aviso \"Always On pronto\" (pode ficar minimizado).", style = MaterialTheme.typography.bodySmall)
                                FilledTonalButton({ postLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Permitir notificações") }
                            }
                            Text(
                                "Se o Android disser \"Configuração restrita\": Informações do app → menu ⋮ → \"Permitir configurações restritas\", e tente de novo.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    item {
                        Section("Quando aparece") {
                            Text(
                                "Ao apagar a tela com o celular carregando. Some ao tirar do carregador ou desbloquear.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    item {
                        Section("Gestos") {
                            Text(
                                "• Deslize para cima: desbloquear\n" +
                                    "• Deslize para o lado: trocar de página\n" +
                                    "• Um toque: aumenta o brilho por alguns segundos\n" +
                                    "• Dois toques ou botão de ligar: apagar (só volta ao desbloquear ou reconectar)",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                "update" -> item { Section("Atualização") { UpdateCardContent() } }

            }
        },
    )
}

@Composable
private fun LabeledSlider(label: String, value: Int, range: IntRange, unit: String, onChange: (Int) -> Unit) {
    SliderItem(label, value, range, unit, onChange)
}

@Composable
private fun PermRow(title: String, sub: String, ok: Boolean, onClick: () -> Unit) {
    PermItem(title, sub, ok, onClick)
}

@Composable
private fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    SwitchItem(label, value, onChange = onChange)
}


/** Escolha da cor do relógio: automáticas, cores prontas e um tom livre. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClockColorPicker(cfg: AodConfig) {
    val system = MaterialTheme.colorScheme.primary
    val preview = resolveClockColor(cfg, system, null)
    Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
        // amostra
        Box(
            Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date()),
                color = preview, fontSize = 52.sp, fontWeight = FontWeight.Light,
            )
            if (cfg.clockColor == "ALBUM") {
                Text(
                    "Muda com a capa da música", color = Color.White.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Automáticas", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = cfg.clockColor == "SYSTEM",
                onClick = { Prefs.update { it.copy(clockColor = "SYSTEM") } },
                label = { Text("Do sistema") },
                leadingIcon = { Box(Modifier.size(14.dp).clip(CircleShape).background(system)) },
            )
            FilterChip(
                selected = cfg.clockColor == "ALBUM",
                onClick = { Prefs.update { it.copy(clockColor = "ALBUM") } },
                label = { Text("Do álbum tocando") },
                leadingIcon = { Icon(Icons.Filled.MusicNote, null, Modifier.size(16.dp)) },
            )
        }
        Spacer(Modifier.height(14.dp))
        Text("Cores", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CLOCK_COLORS.forEach { (key, name, color) ->
                Swatch(color, cfg.clockColor == key, name) { Prefs.update { it.copy(clockColor = key) } }
            }
            // tom livre
            Swatch(
                Brush.sweepGradient(List(7) { hueColor(it * 60) }), cfg.clockColor == "CUSTOM", "Personalizada",
            ) { Prefs.update { it.copy(clockColor = "CUSTOM") } }
        }
        if (cfg.clockColor == "CUSTOM") {
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.fillMaxWidth().height(14.dp).clip(CircleShape)
                    .background(Brush.horizontalGradient(List(13) { hueColor(it * 30) })),
            )
            Slider(
                value = cfg.clockHue.toFloat(),
                onValueChange = { v -> Prefs.update { it.copy(clockHue = v.toInt()) } },
                valueRange = 0f..360f,
                colors = SliderDefaults.colors(thumbColor = hueColor(cfg.clockHue), activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent),
            )
        }
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, name: String, onClick: () -> Unit) =
    Swatch(SolidColor(color), selected, name, onClick)

@Composable
private fun Swatch(brush: Brush, selected: Boolean, name: String, onClick: () -> Unit) {
    val ring = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent
    Box(
        Modifier.size(44.dp).clip(CircleShape).border(2.5.dp, ring, CircleShape).padding(5.dp)
            .clip(CircleShape).background(brush).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Filled.Check, name, Modifier.size(18.dp), tint = Color.Black.copy(alpha = 0.75f))
    }
}


/** Clima: ligar, usar a localização aproximada ou digitar a cidade. */
@Composable
private fun WeatherSettings(cfg: AodConfig) {
    val ctx = LocalContext.current
    var locOn by remember { mutableStateOf(Weather.hasLocation(ctx)) }
    val w by Weather.now.collectAsState()
    val problem by Weather.problem.collectAsState()
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        locOn = ok
        if (ok) Weather.refresh(ctx, force = true)
    }
    var city by remember(cfg.weatherCity) { mutableStateOf(cfg.weatherCity) }
    SwitchItem("Mostrar o clima embaixo da data", cfg.weather) { v ->
        Prefs.update { it.copy(weather = v) }
        if (v) Weather.refresh(ctx, force = true)
    }
    if (!cfg.weather) return
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        w?.let {
            val (icon, label) = weatherLook(it.code, it.isDay)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    "${it.temp}° · $label" + if (it.place.isNotBlank()) " · ${it.place}" else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        problem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (cfg.weatherCity.isBlank() && !locOn) {
            FilledTonalButton({ locLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) {
                Text("Usar minha localização aproximada")
            }
        }
        OutlinedTextField(
            city, { city = it },
            Modifier.fillMaxWidth(),
            label = { Text("Cidade (opcional)") },
            placeholder = { Text("Vazio = localização do celular") },
            singleLine = true,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton({
                Prefs.update { it.copy(weatherCity = city.trim()) }
                Weather.refresh(ctx, force = true)
            }) { Text("Salvar e atualizar") }
            if (cfg.weatherCity.isNotBlank()) {
                TextButton({
                    city = ""
                    Prefs.update { it.copy(weatherCity = "") }
                    Weather.refresh(ctx, force = true)
                }) { Text("Usar localização") }
            }
        }
        Text(
            "Dados do Open-Meteo (gratuito). Atualiza só quando o Always On está aberto, no máximo a cada 30 minutos.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

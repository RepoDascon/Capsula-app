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

    Scaffold(topBar = { LargeTopAppBar(title = { Text("Always On") }) }) { pad ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = pad.calculateTopPadding(),
                bottom = pad.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Section("Como funciona") {
                    Text(
                        "Ao apagar a tela com o celular carregando, mostra relógio, data, bateria, " +
                            "próximo alarme e os controles da música, com brilho baixo (estilo StandBy).\n\n" +
                            "• Some ao tirar do carregador ou desbloquear\n" +
                            "• Deslize para cima para desbloquear\n" +
                            "• Toque duas vezes ou aperte o botão de ligar para apagar\n" +
                            "• Um toque aumenta o brilho por alguns segundos\n" +
                            "• Deitado: relógio à esquerda e música (ou bateria) à direita",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    val status = when {
                        !cfg.enabled -> "⏸️ Desligado"
                        !overlayOn -> "⚠️ Falta a permissão \"Sobrepor a outros apps\""
                        else -> "✅ Pronto: apague a tela com o celular carregando"
                    }
                    Text(status, style = MaterialTheme.typography.titleSmall)
                }
            }

            item { Section("Atualização") { UpdateCardContent() } }

            item {
                Section("Permissões") {
                    PermRow("Sobrepor a outros apps", "Necessária para abrir sozinho com a tela apagada", overlayOn) {
                        open(ctx, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                    }
                    PermRow("Acesso a notificações", "Para mostrar e controlar a música (nada é lido)", notifOn) {
                        open(ctx, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }
                    if (Build.VERSION.SDK_INT >= 33) {
                        Text(
                            "Opcional: permitir notificações mostra o aviso \"Always On pronto\" (pode ficar minimizado).",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        FilledTonalButton({ postLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                            Text("Permitir notificações")
                        }
                    }
                    Text(
                        "Se o Android disser \"Configuração restrita\": Informações do app → menu ⋮ → " +
                            "\"Permitir configurações restritas\", e tente de novo.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            item {
                Section("Páginas (deslize para o lado)") {
                    Text(
                        "Além do relógio, o Always On pode ter outras telas. Deslize para o lado para trocar.",
                        style = MaterialTheme.typography.bodySmall,
                    )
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

            item {
                Section("Opções") {
                    SwitchRow("Abrir ao apagar a tela carregando", cfg.enabled) { v ->
                        Prefs.update { it.copy(enabled = v) }
                        if (v) AodService.start(ctx) else ctx.stopService(Intent(ctx, AodService::class.java))
                    }
                    SwitchRow("Controles da música", cfg.media) { v -> Prefs.update { it.copy(media = v) } }
                    SwitchRow("Ícones das notificações pendentes", cfg.notifIcons) { v -> Prefs.update { it.copy(notifIcons = v) } }
                    SwitchRow("Mostrar segundos", cfg.seconds) { v -> Prefs.update { it.copy(seconds = v) } }
                    SwitchRow("Girar sozinho (mesmo com a rotação do celular bloqueada)", cfg.autoRotate) { v ->
                        Prefs.update { it.copy(autoRotate = v) }
                    }
                    SwitchRow("Modo noturno vermelho (22h às 6h)", cfg.nightRed) { v -> Prefs.update { it.copy(nightRed = v) } }
                    SwitchRow("Fundo ambilight com as cores do álbum", cfg.ambient) { v -> Prefs.update { it.copy(ambient = v) } }
                    if (cfg.ambient) {
                        SwitchRow("Ambilight pulsa com a música", cfg.ambientPulse && micOn) { v ->
                            if (v && !micOn) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            else Prefs.update { it.copy(ambientPulse = v) }
                        }
                        Text(
                            "Para pulsar, o Android pede a permissão de \"Microfone\". Nada é gravado: só o volume do som que está tocando é lido.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text("Estilo do relógio", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CLOCK_STYLES.forEach { (k, l) ->
                            FilterChip(
                                selected = cfg.clockStyle == k,
                                onClick = { Prefs.update { it.copy(clockStyle = k) } },
                                label = { Text(l) },
                            )
                        }
                    }
                    if (cfg.seconds && cfg.clockStyle != "ANALOG") {
                        Text("Posição dos segundos", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SECONDS_POSITIONS.forEach { (k, l) ->
                                FilterChip(
                                    selected = cfg.secondsPos == k,
                                    onClick = { Prefs.update { it.copy(secondsPos = k) } },
                                    label = { Text(l) },
                                )
                            }
                        }
                        Column {
                            Row {
                                Text("Tamanho dos segundos", Modifier.weight(1f))
                                Text("${cfg.secondsScale}%")
                            }
                            Slider(
                                value = cfg.secondsScale.toFloat(),
                                onValueChange = { v -> Prefs.update { it.copy(secondsScale = v.roundToInt()) } },
                                valueRange = 25f..100f,
                            )
                        }
                    }
                    Column {
                        Row {
                            Text("Brilho", Modifier.weight(1f))
                            Text("${cfg.brightness}%")
                        }
                        Slider(
                            value = cfg.brightness.toFloat(),
                            onValueChange = { v -> Prefs.update { it.copy(brightness = v.roundToInt()) } },
                            valueRange = 1f..40f,
                        )
                    }
                    Button({ AlwaysOn.show(ctx, manual = true) }, Modifier.fillMaxWidth()) { Text("Ver agora") }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun PermRow(title: String, sub: String, ok: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(title)
            Text(sub, style = MaterialTheme.typography.bodySmall)
        }
        if (ok) Icon(Icons.Filled.CheckCircle, "Ativo", tint = MaterialTheme.colorScheme.primary)
        else FilledTonalButton(onClick) { Text("Ativar") }
    }
}

@Composable
private fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = onChange)
    }
}

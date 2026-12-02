package com.capsula.app

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeliveryDining
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import kotlin.math.max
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
        OverlayService.startIfWanted(this)
    }
}

private fun isAccessibilityOn(ctx: Context): Boolean {
    if (CapsuleService.instance != null) return true
    val s = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    val me = ComponentName(ctx, CapsuleService::class.java)
    return s.split(':').any { ComponentName.unflattenFromString(it) == me }
}

private fun open(ctx: Context, intent: Intent) {
    try {
        ctx.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(ctx, "Não consegui abrir essa tela", Toast.LENGTH_SHORT).show()
    }
}

private fun calibrate(ctx: Context, view: View) {
    val rect = view.rootWindowInsets?.displayCutout?.boundingRects?.minByOrNull { it.top }
    if (rect == null || rect.isEmpty) {
        Toast.makeText(ctx, "Não detectei a câmera. Ajuste pelos controles abaixo.", Toast.LENGTH_LONG).show()
        return
    }
    val dm = ctx.resources.displayMetrics
    val d = dm.density
    val h = (rect.height() / d + 10).roundToInt().coerceIn(24, 70)
    val x = ((rect.exactCenterX() - dm.widthPixels / 2f) / d).roundToInt()
    val y = (rect.exactCenterY() / d - h / 2f).roundToInt()
    Prefs.update { it.copy(offsetX = x, offsetY = y, height = h, width = max(it.width, h + 40)) }
    Toast.makeText(ctx, "Cápsula encaixada na câmera!", Toast.LENGTH_SHORT).show()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(tick: Int) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val cfg by Prefs.config.collectAsState()
    var picker by remember { mutableStateOf<((String) -> Unit)?>(null) }
    var addCode by remember { mutableStateOf(false) }
    var addRule by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val accOn = remember(tick) { isAccessibilityOn(ctx) }
    val notifOn = remember(tick) { NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName) }
    val writeOn = remember(tick) { Settings.System.canWrite(ctx) }
    var btOn by remember(tick) { mutableStateOf(BtHub.hasPermission(ctx)) }
    val btLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        btOn = ok
        if (ok) BtHub.start(ctx)
        else open(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
    }
    var micOn by remember(tick) { mutableStateOf(AudioViz.hasPermission(ctx)) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        micOn = ok
        if (ok) Prefs.update { it.copy(realVisualizer = true) }
        else open(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
    }

    val running = CapsuleHost.instance != null
    val reason by Bus.hideReason.collectAsState()
    val upd by Updater.state.collectAsState()
    val groups = listOf(
        SettingsGroup("Cápsula", listOf(
            SettingsPage("look", "Aparência", "Formato, fundo, borda, cores e cápsula parada", Icons.Filled.Palette, 0),
            SettingsPage("position", "Posição e tamanho", "Encaixe na câmera, largura e altura", Icons.Filled.OpenWith, 0),
            SettingsPage("extras", "Cápsulas extras", "Até duas cápsulas pequenas ao lado", Icons.Filled.Widgets, 0),
        )),
        SettingsGroup("O que aparece", listOf(
            SettingsPage("show", "Avisos e notificações", "Música, alarme, notificações, carga, fones e testes", Icons.Filled.Visibility, 1),
            SettingsPage("music", "Música", "Letra sincronizada e barra de volume", Icons.Filled.MusicNote, 1),
            SettingsPage("live", "Atividades ao vivo", "Pedidos, corridas e navegação", Icons.Filled.DeliveryDining, 1),
            SettingsPage("system", "Avisos do sistema", "Bloqueio, silencioso, conexões e internet", Icons.Filled.NotificationsActive, 1),
        )),
        SettingsGroup("Interação", listOf(
            SettingsPage("gestures", "Gestos", "Toques e deslizes na cápsula", Icons.Filled.TouchApp, 2),
            SettingsPage("shortcuts", "Atalhos e códigos", "Apps no painel, QR Codes e códigos de barras", Icons.Filled.Apps, 2),
            SettingsPage("auto", "Automações", if (cfg.rules.isEmpty()) "Nenhuma regra" else "${cfg.rules.size} regra(s)", Icons.Filled.AutoAwesome, 2),
        )),
        SettingsGroup("Comportamento", listOf(
            SettingsPage("hide", "Ocultar automaticamente", "Tela cheia, jogos e apps escolhidos", Icons.Filled.VisibilityOff, 0),
            SettingsPage("privacy", "Privacidade", "Notificações com o celular bloqueado", Icons.Filled.Lock, 0),
        )),
        SettingsGroup("Sistema", listOf(
            SettingsPage("mode", "Modo e permissões", if (cfg.overlayMode) "Sobreposição (compatível com bancos)" else "Acessibilidade (completo)", Icons.Filled.Tune, 1),
            SettingsPage(
                "update", "Atualização",
                when (val u = upd) {
                    is Updater.State.Available -> "Nova versão ${u.release.version} disponível!"
                    Updater.State.UpToDate -> "Versão mais recente"
                    else -> "Versão ${Updater.currentVersion(ctx)}"
                },
                Icons.Filled.SystemUpdate, 1,
            ),
            SettingsPage("status", "Status e diagnóstico", "Bateria lida, fones, erros e testes", Icons.Filled.Info, 1),
        )),
    )

    SettingsNav(
        appTitle = "Cápsula",
        groups = groups,
        hero = {
            HeroCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // prévia da cápsula
                    Box(
                        Modifier.size(width = 92.dp, height = 30.dp).clip(RoundedCornerShape(15.dp)).background(androidx.compose.ui.graphics.Color.Black),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(androidx.compose.ui.graphics.Color(0xFF2B2B33)))
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Cápsula", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            when {
                                !cfg.enabled -> "Desligada"
                                running && reason != null -> "Escondida agora: $reason"
                                running -> if (cfg.overlayMode) "Funcionando · modo sobreposição" else "Funcionando · modo Acessibilidade"
                                cfg.overlayMode -> "Parada: falta permissão de sobreposição"
                                else -> "Parada: ative a Acessibilidade"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                    Switch(checked = cfg.enabled, onCheckedChange = { v -> Prefs.update { it.copy(enabled = v) } })
                }
                if (!running && cfg.enabled) {
                    FilledTonalButton({
                        if (cfg.overlayMode) open(ctx, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                        else open(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }) { Text(if (cfg.overlayMode) "Permitir sobreposição" else "Abrir Acessibilidade") }
                }
                if (upd is Updater.State.Available) {
                    Text("🎉 Nova versão disponível — veja em Atualização", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        },
        detail = { key ->
            when (key) {
                "look" -> {
                    item {
                        Section("Aparência") {
                            ChipGroup(
                                "Formato",
                                listOf("PILL" to "Cápsula", "CIRCLE" to "Círculo", "ROUNDED" to "Arredondado"),
                                cfg.shape,
                            ) { k -> Prefs.update { it.copy(shape = k) } }
                            ChipGroup(
                                "Fundo",
                                listOf("BLACK" to "Preto", "GLASS" to "Vidro", "GRAY" to "Grafite", "YOU" to "Material You"),
                                cfg.bgStyle,
                            ) { k -> Prefs.update { it.copy(bgStyle = k) } }
                            ChipGroup(
                                "Borda",
                                listOf("NONE" to "Nenhuma", "YOU" to "Material You", "ALBUM" to "Cor do álbum", "RAINBOW" to "Arco-íris"),
                                cfg.border,
                            ) { k -> Prefs.update { it.copy(border = k) } }
                            ChipGroup(
                                "Cápsula parada",
                                listOf("NONE" to "Lisa", "EYES" to "Olhos animados"),
                                cfg.idleDecor,
                            ) { k -> Prefs.update { it.copy(idleDecor = k) } }
                            SwitchRow("Iluminação nas bordas ao chegar notificação", cfg.edgeLighting) { v -> Prefs.update { it.copy(edgeLighting = v) } }
                            SwitchRow("Cor acompanha a capa do álbum", cfg.albumColor) { v -> Prefs.update { it.copy(albumColor = v) } }
                            SwitchRow("Barras reagem ao som", cfg.realVisualizer && micOn) { v ->
                                if (v && !micOn) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                else Prefs.update { it.copy(realVisualizer = v) }
                            }
                        }
                    }
                }
                "position" -> {
                    item {
                        Section("Posição e tamanho") {
                            SwitchRow("Mostrar cápsula", cfg.enabled) { v -> Prefs.update { it.copy(enabled = v) } }
                            Button({ calibrate(ctx, view) }, Modifier.fillMaxWidth()) { Text("Encaixar na câmera automaticamente") }
                            NumSlider("Horizontal", cfg.offsetX, -300..300) { v -> Prefs.update { it.copy(offsetX = v) } }
                            NumSlider("Vertical", cfg.offsetY, -40..300) { v -> Prefs.update { it.copy(offsetY = v) } }
                            NumSlider("Largura", cfg.width, 30..300) { v -> Prefs.update { it.copy(width = v) } }
                            NumSlider("Altura", cfg.height, 20..90) { v -> Prefs.update { it.copy(height = v) } }
                            NumSlider("Largura do painel aberto", cfg.expandedWidth, 260..440) { v -> Prefs.update { it.copy(expandedWidth = v) } }
                        }
                    }
                }
                "extras" -> {
                    item {
                        Section("Cápsulas extras") {
                            Text(
                                "Até duas cápsulas pequenas ao lado da principal. Ajuste a posição para não cobrir o relógio e os ícones.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            val types = ExtraType.entries.map { it.name to it.label }
                            ChipGroup("Cápsula da esquerda", types, cfg.extra1) { k -> Prefs.update { it.copy(extra1 = k) } }
                            if (cfg.extra1 != "NONE") {
                                NumSlider("Posição da esquerda", cfg.extra1X, -220..220) { v -> Prefs.update { it.copy(extra1X = v) } }
                            }
                            ChipGroup("Cápsula da direita", types, cfg.extra2) { k -> Prefs.update { it.copy(extra2 = k) } }
                            if (cfg.extra2 != "NONE") {
                                NumSlider("Posição da direita", cfg.extra2X, -220..220) { v -> Prefs.update { it.copy(extra2X = v) } }
                            }
                        }
                    }
                }
                "show" -> {
                    item {
                        Section("O que mostrar") {
                            SwitchRow("Música tocando", cfg.showMedia) { v -> Prefs.update { it.copy(showMedia = v) } }
                            SwitchRow("Próximo alarme (à noite, das 21h às 6h)", cfg.showNextAlarm) { v -> Prefs.update { it.copy(showNextAlarm = v) } }
                            SwitchRow("Pop-up de notificações", cfg.showNotifications) { v -> Prefs.update { it.copy(showNotifications = v) } }
                            SwitchRow("Aviso de carregamento", cfg.showCharging) { v -> Prefs.update { it.copy(showCharging = v) } }
                            SwitchRow("Bateria dos fones ao conectar", cfg.showDevices) { v -> Prefs.update { it.copy(showDevices = v) } }
                            SwitchRow("Aviso de bateria fraca do fone", cfg.lowBatteryAlert) { v -> Prefs.update { it.copy(lowBatteryAlert = v) } }
                            SwitchRow("Galaxy Buds: bateria de cada fone e do estojo", cfg.budsDetail) { v -> Prefs.update { it.copy(budsDetail = v) } }
                            if (cfg.budsDetail) Text(
                                "Lê a bateria pelo canal da Samsung por alguns segundos. Se o Galaxy Wearable reclamar de conexão, desative.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            SwitchRow("Vibrar no toque longo", cfg.haptics) { v -> Prefs.update { it.copy(haptics = v) } }
                            NumSlider("Duração do pop-up (segundos)", cfg.popupSeconds, 2..10) { v -> Prefs.update { it.copy(popupSeconds = v) } }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton({
                                    Bus.notif.value = NotifEvent(System.currentTimeMillis(), ctx.packageName, "Cápsula", "Este é um aviso de teste", null, null)
                                }) { Text("Testar aviso") }
                                OutlinedButton({
                                    scope.launch {
                                        listOf("Ana" to "Bom dia!", "Grupo da família" to "Foto nova", "Banco" to "Pix recebido").forEach { (t, m) ->
                                            Bus.notif.value = NotifEvent(System.currentTimeMillis(), ctx.packageName, t, m, null, null)
                                            delay(400)
                                        }
                                    }
                                }) { Text("Testar fila (3 avisos)") }
                                OutlinedButton({ Bus.chargeEvent.value = System.currentTimeMillis() }) { Text("Testar carga") }
                                OutlinedButton({
                                    BudsBattery.levels.value = BudsBattery.levels.value +
                                        ("teste" to BudsLevels(72, 85, 64, 1, 1, System.currentTimeMillis()))
                                    BtHub.event.value = BtEvent(System.currentTimeMillis(), BtDevice("teste", "Galaxy Buds FE", 72, "HEAD"), false)
                                }) { Text("Testar fone") }
                                OutlinedButton({ Clock.startTimer(5_000) }) { Text("Testar timer (5 s)") }
                                OutlinedButton({ Sys.unlockEvent.value = System.currentTimeMillis() }) { Text("Testar desbloqueio") }
                                OutlinedButton({ Sys.post("DND_ON", "Não perturbe ativado", color = 0xFFBF5AF2) }) { Text("Testar aviso do sistema") }
                                OutlinedButton({
                                    val svc = CapsuleHost.instance
                                    if (svc == null) Toast.makeText(ctx, "Ative a Acessibilidade primeiro", Toast.LENGTH_SHORT).show()
                                    else svc.flashEdge(androidx.compose.ui.graphics.Color(0xFF0A84FF))
                                }) { Text("Testar bordas") }
                            }
                        }
                    }
                }
                "music" -> {
                    item {
                        Section("Música") {
                            SwitchRow("Letra sincronizada na cápsula", cfg.showLyrics) { v -> Prefs.update { it.copy(showLyrics = v) } }
                            Text(
                                "As letras vêm do LRCLIB (gratuito). Nem toda música tem letra sincronizada.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            SwitchRow("Barra de volume na cápsula", cfg.volumeHud) { v -> Prefs.update { it.copy(volumeHud = v) } }
                            Text(
                                "Substitui a barra de volume do Android pela cápsula. Em ligações o Android continua controlando. " +
                                    "Pode atrapalhar o atalho de captura com botões (ligar + volume). Se não funcionar, desative e ative o Cápsula em Acessibilidade.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                "live" -> {
                    item {
                        Section("Atividades ao vivo") {
                            SwitchRow("Pedidos, corridas e navegação", cfg.liveEnabled) { v -> Prefs.update { it.copy(liveEnabled = v) } }
                            SwitchRow("Duas atividades ao mesmo tempo", cfg.split) { v -> Prefs.update { it.copy(split = v) } }
                            Text("Apps acompanhados", style = MaterialTheme.typography.labelLarge)
                            cfg.liveApps.forEach { pkg ->
                                val info = remember(pkg) { AppInfo.load(ctx, pkg) }
                                // mostra só os apps instalados
                                if (info.first != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Image(info.first!!, null, Modifier.size(32.dp))
                                        Spacer(Modifier.width(12.dp))
                                        Text(info.second, Modifier.weight(1f))
                                        IconButton({ Prefs.update { it.copy(liveApps = it.liveApps - pkg) } }) {
                                            Icon(Icons.Filled.Delete, "Remover")
                                        }
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton({
                                    picker = { p -> Prefs.update { if (p in it.liveApps) it else it.copy(liveApps = it.liveApps + p) } }
                                }) {
                                    Icon(Icons.Filled.Add, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Adicionar app")
                                }
                                TextButton({ Prefs.update { it.copy(liveApps = DEFAULT_LIVE_APPS) } }) { Text("Restaurar") }
                            }
                        }
                    }
                }
                "system" -> {
                    item {
                        Section("Avisos do sistema") {
                            SwitchRow("Cadeado ao bloquear e desbloquear", cfg.showLock) { v -> Prefs.update { it.copy(showLock = v) } }
                            SwitchRow("Modo silencioso, vibrar e Não perturbe", cfg.showRinger) { v -> Prefs.update { it.copy(showRinger = v) } }
                            SwitchRow("Aviso de bateria cheia", cfg.fullChargeAlert) { v -> Prefs.update { it.copy(fullChargeAlert = v) } }
                            SwitchRow("Aviso de bateria quente (acima de 42 °C)", cfg.tempAlert) { v -> Prefs.update { it.copy(tempAlert = v) } }
                            SwitchRow("Wi-Fi, VPN, roteador e modo avião", cfg.showConnections) { v -> Prefs.update { it.copy(showConnections = v) } }
                            SwitchRow("Velocidade da internet durante downloads", cfg.showSpeed) { v -> Prefs.update { it.copy(showSpeed = v) } }
                        }
                    }
                }
                "gestures" -> {
                    item {
                        Section("Gestos na cápsula") {
                            GestureRow("Toque", cfg.tapAction, cfg.tapApp,
                                onAction = { a -> Prefs.update { it.copy(tapAction = a) } },
                                onPickApp = { picker = { p -> Prefs.update { it.copy(tapApp = p) } } })
                            GestureRow("Toque duplo", cfg.doubleAction, cfg.doubleApp,
                                onAction = { a -> Prefs.update { it.copy(doubleAction = a) } },
                                onPickApp = { picker = { p -> Prefs.update { it.copy(doubleApp = p) } } })
                            GestureRow("Toque longo", cfg.longAction, cfg.longApp,
                                onAction = { a -> Prefs.update { it.copy(longAction = a) } },
                                onPickApp = { picker = { p -> Prefs.update { it.copy(longApp = p) } } })
                            GestureRow("Deslizar para a esquerda", cfg.swipeLeft, cfg.swipeLeftApp,
                                onAction = { a -> Prefs.update { it.copy(swipeLeft = a) } },
                                onPickApp = { picker = { p -> Prefs.update { it.copy(swipeLeftApp = p) } } })
                            GestureRow("Deslizar para a direita", cfg.swipeRight, cfg.swipeRightApp,
                                onAction = { a -> Prefs.update { it.copy(swipeRight = a) } },
                                onPickApp = { picker = { p -> Prefs.update { it.copy(swipeRightApp = p) } } })
                            GestureRow("Deslizar para baixo", cfg.swipeDown, cfg.swipeDownApp,
                                onAction = { a -> Prefs.update { it.copy(swipeDown = a) } },
                                onPickApp = { picker = { p -> Prefs.update { it.copy(swipeDownApp = p) } } })
                            GestureRow("Deslizar para cima", cfg.swipeUp, cfg.swipeUpApp,
                                onAction = { a -> Prefs.update { it.copy(swipeUp = a) } },
                                onPickApp = { picker = { p -> Prefs.update { it.copy(swipeUpApp = p) } } })
                            Text(
                                "Num aviso: deslizar para cima dispensa; para o lado limpa a fila inteira.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                "shortcuts" -> {
                    item {
                        Section("Atalhos de apps") {
                            if (cfg.shortcuts.isEmpty()) Text("Nenhum atalho ainda.", style = MaterialTheme.typography.bodySmall)
                            cfg.shortcuts.forEach { pkg ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val info = remember(pkg) { AppInfo.load(ctx, pkg) }
                                    val icon = info.first
                                    if (icon != null) Image(icon, null, Modifier.size(36.dp)) else Spacer(Modifier.size(36.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Text(info.second, Modifier.weight(1f))
                                    IconButton({ Prefs.update { it.copy(shortcuts = it.shortcuts - pkg) } }) {
                                        Icon(Icons.Filled.Delete, "Remover")
                                    }
                                }
                            }
                            OutlinedButton({
                                picker = { p -> Prefs.update { if (p in it.shortcuts) it else it.copy(shortcuts = it.shortcuts + p) } }
                            }) {
                                Icon(Icons.Filled.Add, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Adicionar app")
                            }
                        }
                    }
                    item {
                        Section("Códigos (QR e de barras)") {
                            if (cfg.codes.isEmpty()) Text(
                                "Salve aqui seu Pix, Wi-Fi, carteirinha, cartão fidelidade…",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            cfg.codes.forEachIndexed { i, c ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(if (c.format == "BAR") Icons.Filled.ViewWeek else Icons.Filled.QrCode2, null)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(c.name, fontWeight = FontWeight.SemiBold)
                                        Text(c.content, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton({ Prefs.update { it.copy(codes = it.codes.filterIndexed { j, _ -> j != i }) } }) {
                                        Icon(Icons.Filled.Delete, "Remover")
                                    }
                                }
                            }
                            OutlinedButton({ addCode = true }) {
                                Icon(Icons.Filled.Add, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Adicionar código")
                            }
                        }
                    }
                }
                "auto" -> {
                    item {
                        Section("Automações") {
                            if (cfg.rules.isEmpty()) Text(
                                "Ex.: ao conectar o fone → abrir o Spotify; ao abrir um jogo → ligar Não perturbe.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            cfg.rules.forEachIndexed { i, rule ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        remember(rule) { Automations.describe(rule, ctx) },
                                        Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Switch(checked = rule.enabled, onCheckedChange = { v ->
                                        Prefs.update { c -> c.copy(rules = c.rules.mapIndexed { j, r -> if (j == i) r.copy(enabled = v) else r }) }
                                    })
                                    IconButton({ Prefs.update { c -> c.copy(rules = c.rules.filterIndexed { j, _ -> j != i }) } }) {
                                        Icon(Icons.Filled.Delete, "Remover")
                                    }
                                }
                            }
                            OutlinedButton({ addRule = true }) {
                                Icon(Icons.Filled.Add, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Nova automação")
                            }
                        }
                    }
                }
                "hide" -> {
                    item {
                        Section("Ocultar automaticamente") {
                            SwitchRow("Em tela cheia (vídeos, fotos)", cfg.hideFullscreen) { v -> Prefs.update { it.copy(hideFullscreen = v) } }
                            SwitchRow("Em jogos", cfg.hideGames) { v -> Prefs.update { it.copy(hideGames = v) } }
                            SwitchRow("Com o celular deitado", cfg.hideLandscape) { v -> Prefs.update { it.copy(hideLandscape = v) } }
                            Text("Apps onde a cápsula some", style = MaterialTheme.typography.labelLarge)
                            cfg.hideApps.forEach { pkg ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val info = remember(pkg) { AppInfo.load(ctx, pkg) }
                                    val icon = info.first
                                    if (icon != null) Image(icon, null, Modifier.size(32.dp)) else Spacer(Modifier.size(32.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Text(info.second, Modifier.weight(1f))
                                    IconButton({ Prefs.update { it.copy(hideApps = it.hideApps - pkg) } }) {
                                        Icon(Icons.Filled.Delete, "Remover")
                                    }
                                }
                            }
                            OutlinedButton({
                                picker = { p -> Prefs.update { if (p in it.hideApps) it else it.copy(hideApps = it.hideApps + p) } }
                            }) {
                                Icon(Icons.Filled.Add, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Adicionar app")
                            }
                        }
                    }
                }
                "privacy" -> {
                    item {
                        Section("Privacidade") {
                            SwitchRow("Esconder conteúdo das notificações com o celular bloqueado", cfg.privacyLock) { v ->
                                Prefs.update { it.copy(privacyLock = v) }
                            }
                        }
                    }
                }
                "mode" -> {
                    item {
                        Section("Modo de funcionamento") {
                            ChipGroup(
                                "Como a cápsula roda",
                                listOf("ACC" to "Acessibilidade (completo)", "OVERLAY" to "Sobreposição (bancos)"),
                                if (cfg.overlayMode) "OVERLAY" else "ACC",
                            ) { k ->
                                val overlay = k == "OVERLAY"
                                Prefs.update { it.copy(overlayMode = overlay) }
                                if (overlay) {
                                    if (!OverlayService.canDraw(ctx)) {
                                        open(ctx, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                                    } else {
                                        OverlayService.startIfWanted(ctx)
                                    }
                                } else {
                                    OverlayService.stop(ctx)
                                }
                            }
                            if (cfg.overlayMode) {
                                Text(
                                    "Compatível com apps de banco. Sem captura de tela, bloquear, voltar, barra de volume " +
                                        "e sem cápsula na tela de bloqueio. Mantém uma notificação fixa discreta.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                if (accOn) {
                                    Text(
                                        "⚠️ Desligue o Cápsula em Acessibilidade para o modo sobreposição assumir (e o banco liberar).",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    TextButton({ open(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Abrir Acessibilidade") }
                                }
                            } else {
                                Text(
                                    "Todas as funções. Alguns apps de banco bloqueiam enquanto a Acessibilidade está ligada.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                    item {
                        Section("Permissões") {
                            if (cfg.overlayMode) {
                                PermRow("Sobrepor a outros apps", "Desenha a cápsula", OverlayService.canDraw(ctx)) {
                                    open(ctx, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                                }
                                PermRow("Acesso ao uso", "Ocultar em apps (ex.: no banco) e automações por app", OverlayService.hasUsageAccess(ctx)) {
                                    open(ctx, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                }
                            } else {
                                PermRow("Acessibilidade", "Desenha a cápsula e executa as ações", accOn) {
                                    open(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                }
                            }
                            PermRow("Acesso a notificações", "Música tocando e pop-up de avisos", notifOn) {
                                open(ctx, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            }
                            PermRow("Modificar configurações", "Controle de brilho no painel", writeOn) {
                                open(ctx, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                            }
                            PermRow("Dispositivos por perto", "Bateria dos fones Bluetooth", btOn) {
                                if (Build.VERSION.SDK_INT >= 31) btLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                            }
                            PermRow("Áudio (visualizador)", "O Android chama de \"Microfone\", mas nada é gravado", micOn) {
                                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                            if (!accOn || !notifOn) {
                                Text(
                                    "Se aparecer \"Configuração restrita\": toque no botão abaixo, depois no menu ⋮ do canto superior e em \"Permitir configurações restritas\". Volte e ative de novo.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                TextButton({
                                    open(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                                }) { Text("Abrir informações do app") }
                            }
                        }
                    }
                }
                "update" -> {
                    item { Section("Atualização") { UpdateCardContent() } }
                }
                "status" -> {
                    item { StatusCard(tick, accOn) }
                }
            }
        },
    )

    picker?.let { cb ->
        AppPickerDialog(onDismiss = { picker = null }, onPick = { cb(it); picker = null })
    }
    if (addRule) {
        AddRuleDialog(onDismiss = { addRule = false }, onAdd = { r ->
            Prefs.update { it.copy(rules = it.rules + r) }
            addRule = false
        })
    }
    if (addCode) {
        AddCodeDialog(onDismiss = { addCode = false }, onAdd = { c ->
            Prefs.update { it.copy(codes = it.codes + c) }
            addCode = false
        })
    }
}

@Composable
private fun StatusCard(tick: Int, accOn: Boolean) {
    val ctx = LocalContext.current
    val reason by Bus.hideReason.collectAsState()
    val fsOk by Bus.fullscreenSupported.collectAsState()
    var crash by remember(tick) {
        mutableStateOf(ctx.getSharedPreferences("crash", Context.MODE_PRIVATE).getString("last", null))
    }
    val running = CapsuleHost.instance != null
    Section("Status") {
        val (icon, text) = when {
            running && reason != null -> "🙈" to "Escondida agora: $reason."
            running && reason == null -> "✅" to (if (CapsuleService.instance != null) "Funcionando e visível (modo Acessibilidade)." else "Funcionando e visível (modo sobreposição).")
            !running && Prefs.config.value.overlayMode && !OverlayService.canDraw(ctx) ->
                "⚠️" to "Modo sobreposição: permita \"Sobrepor a outros apps\" abaixo."
            !running && Prefs.config.value.overlayMode -> "⚠️" to "Modo sobreposição parado. Desligue o Cápsula em Acessibilidade ou reabra este app."
            !accOn -> "⚠️" to "Desligada: ative a Acessibilidade abaixo, ou use o modo sobreposição."
            !running -> "⚠️" to "A Acessibilidade está ligada, mas o serviço não está rodando. Desative e ative de novo."
            reason != null -> "🙈" to "Escondida agora: $reason."
            else -> "✅" to "Funcionando e visível."
        }
        Text("$icon  $text")
        if (running && !fsOk && Prefs.config.value.hideFullscreen) {
            Text(
                "Este celular não informa quando um app está em tela cheia. Para esconder em vídeos, adicione o app em \"Apps onde a cápsula some\".",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        val batt by Bus.battery.collectAsState()
        val budsStatus by BudsBattery.status.collectAsState()
        val bt by BtHub.devices.collectAsState()
        if (running) {
            Text(
                "Bateria lida: " + if (batt.level >= 0) "${batt.level}% · ${"%.1f".format(batt.temp).replace('.', ',')} °C" else "ainda não",
                style = MaterialTheme.typography.bodySmall,
            )
            val head = bt.firstOrNull { it.kind == "HEAD" }
            Text(
                "Fones: " + (head?.name ?: "nenhum conectado") +
                    if (head != null && Prefs.config.value.budsDetail) "\n$budsStatus" else "",
                style = MaterialTheme.typography.bodySmall,
            )
            if (head != null && Prefs.config.value.budsDetail) {
                OutlinedButton({ BudsBattery.fetch(ctx, head.address) }) { Text("Ler fones agora") }
            }
            if (!BtHub.hasPermission(ctx)) {
                Text(
                    "Sem a permissão \"Dispositivos por perto\", a cápsula não vê os fones.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        crash?.let { log ->
            Text("O app travou da última vez. Se puder, copie o erro e me envie:", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({
                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("erro", log))
                    Toast.makeText(ctx, "Erro copiado", Toast.LENGTH_SHORT).show()
                }) { Text("Copiar erro") }
                TextButton({
                    ctx.getSharedPreferences("crash", Context.MODE_PRIVATE).edit().remove("last").apply()
                    crash = null
                }) { Text("Limpar") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipGroup(label: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (k, l) ->
            FilterChip(selected = selected == k, onClick = { onSelect(k) }, label = { Text(l) })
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

@Composable
private fun NumSlider(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Column {
        Row {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text("$value", style = MaterialTheme.typography.bodyMedium)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
        )
    }
}

@Composable
private fun GestureRow(label: String, action: String, app: String, onAction: (String) -> Unit, onPickApp: () -> Unit) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val current = Action.of(action)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            Box {
                OutlinedButton({ open = true }) { Text(current.label) }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    Action.entries.forEach { a ->
                        DropdownMenuItem(text = { Text(a.label) }, onClick = {
                            onAction(a.name)
                            open = false
                            if (a == Action.OPEN_APP) onPickApp()
                        })
                    }
                }
            }
        }
        if (current == Action.OPEN_APP) {
            val name = remember(app) { if (app.isBlank()) "" else AppInfo.load(ctx, app).second }
            TextButton(onPickApp) { Text(if (name.isBlank()) "Escolher app" else "App: $name (trocar)") }
        }
    }
}

@Composable
private fun AppPickerDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    val apps = remember {
        val pm = ctx.packageManager
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase() }
    }
    var q by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDismiss) { Text("Fechar") } },
        title = { Text("Escolher app") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text("Buscar") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.height(380.dp)) {
                    items(apps.filter { it.first.contains(q, ignoreCase = true) }, key = { it.second }) { (label, pkg) ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(pkg) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val icon = remember(pkg) { AppInfo.load(ctx, pkg).first }
                            if (icon != null) Image(icon, null, Modifier.size(36.dp)) else Spacer(Modifier.size(36.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(label)
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun AddRuleDialog(onDismiss: () -> Unit, onAdd: (Rule) -> Unit) {
    val ctx = LocalContext.current
    var trigger by remember { mutableStateOf(Trigger.HEAD_ON) }
    var action by remember { mutableStateOf(RuleAction.OPEN_APP) }
    var tApp by remember { mutableStateOf("") }
    var aApp by remember { mutableStateOf("") }
    var pickFor by remember { mutableStateOf(0) } // 1 = gatilho, 2 = ação
    val ok = (!trigger.needsApp || tApp.isNotBlank()) && (!action.needsApp || aApp.isNotBlank())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nova automação") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quando…", style = MaterialTheme.typography.labelLarge)
                EnumMenu(trigger.label, Trigger.entries.map { it to it.label }) { trigger = it }
                if (trigger.needsApp) {
                    TextButton({ pickFor = 1 }) {
                        Text(if (tApp.isBlank()) "Escolher app" else "App: ${AppInfo.load(ctx, tApp).second}")
                    }
                }
                Text("Fazer…", style = MaterialTheme.typography.labelLarge)
                EnumMenu(action.label, RuleAction.entries.map { it to it.label }) { action = it }
                if (action.needsApp) {
                    TextButton({ pickFor = 2 }) {
                        Text(if (aApp.isBlank()) "Escolher app" else "App: ${AppInfo.load(ctx, aApp).second}")
                    }
                }
                if (action == RuleAction.DND_ON || action == RuleAction.DND_OFF || action == RuleAction.RING_SILENT) {
                    Text(
                        "Precisa do Acesso a notificações ativo.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton({ onAdd(Rule(trigger.name, tApp, action.name, aApp)) }, enabled = ok) { Text("Salvar") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
    if (pickFor != 0) {
        AppPickerDialog(onDismiss = { pickFor = 0 }, onPick = {
            if (pickFor == 1) tApp = it else aApp = it
            pickFor = 0
        })
    }
}

@Composable
private fun <T> EnumMenu(current: String, options: List<Pair<T, String>>, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) { Text(current) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    onPick(value)
                    open = false
                })
            }
        }
    }
}

@Composable
private fun AddCodeDialog(onDismiss: () -> Unit, onAdd: (Code) -> Unit) {
    var name by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var format by remember { mutableStateOf("QR") }
    val ok = name.isNotBlank() && content.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Novo código") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nome (ex.: Pix, Wi-Fi)") }, singleLine = true)
                OutlinedTextField(content, { content = it }, Modifier.fillMaxWidth(), label = { Text("Conteúdo (texto, link, chave…)") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = format == "QR", onClick = { format = "QR" }, label = { Text("QR Code") })
                    FilterChip(selected = format == "BAR", onClick = { format = "BAR" }, label = { Text("Código de barras") })
                }
            }
        },
        confirmButton = {
            TextButton({ onAdd(Code(name.trim(), content.trim(), format)) }, enabled = ok) { Text("Salvar") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}

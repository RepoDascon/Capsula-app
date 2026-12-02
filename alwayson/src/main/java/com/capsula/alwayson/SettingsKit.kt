package com.capsula.alwayson

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Uma categoria das configurações. */
data class SettingsPage(
    val key: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    /** 0 = primária, 1 = secundária, 2 = terciária (cor do ícone). */
    val tone: Int = 0,
)

data class SettingsGroup(val title: String, val pages: List<SettingsPage>)

/**
 * Navegação das configurações: tela inicial com cartão de destaque e categorias agrupadas;
 * cada categoria abre sua própria tela (com "voltar" do sistema e animação de deslize).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsNav(
    appTitle: String,
    groups: List<SettingsGroup>,
    hero: @Composable () -> Unit,
    detail: LazyListScope.(key: String) -> Unit,
) {
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = page != null) { page = null }
    val all = groups.flatMap { it.pages }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    AnimatedContent(
        targetState = page,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            // eixo horizontal compartilhado (Material): desloca pouco e cruza com fade
            if (targetState != null) {
                (slideInHorizontally(tween(320)) { it / 8 } + fadeIn(tween(220, delayMillis = 60))) togetherWith
                    (slideOutHorizontally(tween(320)) { -it / 8 } + fadeOut(tween(120)))
            } else {
                (slideInHorizontally(tween(320)) { -it / 8 } + fadeIn(tween(220, delayMillis = 60))) togetherWith
                    (slideOutHorizontally(tween(320)) { it / 8 } + fadeOut(tween(120)))
            }
        },
        label = "settings",
    ) { p ->
        val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        val current = all.firstOrNull { it.key == p }
        Scaffold(
            modifier = Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                LargeTopAppBar(
                    title = { Text(current?.title ?: appTitle, fontWeight = FontWeight.SemiBold) },
                    navigationIcon = {
                        if (current != null) {
                            IconButton({ page = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                        }
                    },
                    scrollBehavior = scroll,
                )
            },
        ) { pad ->
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = pad.calculateTopPadding() + 4.dp,
                    bottom = pad.calculateBottomPadding() + 40.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (current == null) {
                    item { hero() }
                    groups.forEach { g ->
                        item { GroupCard(g) { page = it } }
                    }
                } else {
                    item { DetailHeader(current) }
                    detail(current.key)
                }
            }
        }
    }
    }
}

/** Cabeçalho de cada categoria: ícone grande e descrição. */
@Composable
private fun DetailHeader(p: SettingsPage) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (p.tone) {
        1 -> cs.secondaryContainer to cs.onSecondaryContainer
        2 -> cs.tertiaryContainer to cs.onTertiaryContainer
        else -> cs.primaryContainer to cs.onPrimaryContainer
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(17.dp)).background(bg), contentAlignment = Alignment.Center) {
            Icon(p.icon, null, Modifier.size(28.dp), tint = fg)
        }
        Spacer(Modifier.width(14.dp))
        Text(p.subtitle, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun GroupCard(group: SettingsGroup, onOpen: (String) -> Unit) {
    Column {
        Text(
            group.title,
            Modifier.padding(start = 12.dp, bottom = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
        )
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            group.pages.forEachIndexed { i, p ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                CategoryRow(p) { onOpen(p.key) }
            }
        }
    }
}

@Composable
private fun CategoryRow(p: SettingsPage, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (p.tone) {
        1 -> cs.secondaryContainer to cs.onSecondaryContainer
        2 -> cs.tertiaryContainer to cs.onTertiaryContainer
        else -> cs.primaryContainer to cs.onPrimaryContainer
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(bg), contentAlignment = Alignment.Center) {
            Icon(p.icon, null, Modifier.size(22.dp), tint = fg)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, style = MaterialTheme.typography.titleMedium)
            if (p.subtitle.isNotBlank()) Text(
                p.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = cs.onSurfaceVariant)
    }
}

/** Cartão de destaque do topo (gradiente com as cores do sistema). */
@Composable
fun HeroCard(content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Card(shape = RoundedCornerShape(30.dp), colors = CardDefaults.cardColors(containerColor = Color.Transparent)) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer)))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** Bloco de opções dentro de uma categoria. */
@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                title, Modifier.padding(start = 4.dp, bottom = 4.dp),
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
            )
            content()
        }
    }
}


// ---------- componentes de opção ----------

/** Linha com interruptor; a linha inteira é tocável. */
@Composable
fun SwitchItem(label: String, value: Boolean, description: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .toggleable(value = value, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (description != null) Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = value,
            onCheckedChange = null,
            thumbContent = if (value) {
                { Icon(Icons.Filled.Check, null, Modifier.size(SwitchDefaults.IconSize)) }
            } else null,
        )
    }
}

/** Barra deslizante com o valor destacado num selo. */
@Composable
fun SliderItem(label: String, value: Int, range: IntRange, unit: String = "", onChange: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(
                "$value$unit",
                Modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(kotlin.math.round(it).toInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
        )
    }
}

/** Grupo de escolhas com ✓ na selecionada. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipsItem(label: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (k, l) ->
                val sel = selected == k
                FilterChip(
                    selected = sel,
                    onClick = { onSelect(k) },
                    label = { Text(l) },
                    leadingIcon = if (sel) {
                        { Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
                    } else null,
                )
            }
        }
    }
}

/** Permissão com ícone de status e botão para ativar. */
@Composable
fun PermItem(title: String, sub: String, ok: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(if (ok) Color(0xFF34C759).copy(alpha = 0.18f) else cs.errorContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (ok) Icons.Filled.Check else Icons.Filled.PriorityHigh, null, Modifier.size(20.dp),
                tint = if (ok) Color(0xFF2E9E4F) else cs.onErrorContainer,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        if (!ok) FilledTonalButton(onClick) { Text("Ativar") }
    }
}

/** Seletor com cara de menu (▾). */
@Composable
fun SelectorButton(text: String, onClick: () -> Unit) {
    FilledTonalButton(onClick) {
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Filled.ArrowDropDown, null)
    }
}

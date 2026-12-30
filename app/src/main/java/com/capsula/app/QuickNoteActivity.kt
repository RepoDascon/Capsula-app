package com.capsula.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Janelinha de nota rápida, aberta pela cápsula por cima de qualquer app, no mesmo visual da cápsula. */
class QuickNoteActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        setContent {
            val cfg by Prefs.config.collectAsState()
            // a cápsula é sempre escura; a nota segue o mesmo esquema
            val base = if (Build.VERSION.SDK_INT >= 31) dynamicDarkColorScheme(this) else darkColorScheme()
            val bg = when (cfg.bgStyle) {
                "YOU" -> base.primaryContainer
                "GRAY" -> Color(0xFF202124)
                "GLASS" -> Color(0xEB141414)
                else -> Color.Black
            }
            val fg = if (cfg.bgStyle == "YOU") base.onPrimaryContainer else Color.White
            val accent = if (cfg.bgStyle == "YOU") base.onPrimaryContainer else base.primary
            val scheme = base.copy(
                surface = bg, onSurface = fg, surfaceVariant = bg, onSurfaceVariant = fg.copy(alpha = 0.7f),
                primary = accent, onPrimary = if (accent.luminance() > 0.5f) Color.Black else Color.White,
                outline = fg.copy(alpha = 0.35f),
            )
            val shape = RoundedCornerShape(if (cfg.shape == "ROUNDED") 18.dp else 28.dp)
            val border = when (cfg.border) {
                "YOU", "ALBUM" -> BorderStroke(1.5.dp, base.primary)
                "RAINBOW" -> BorderStroke(2.dp, Brush.linearGradient(Rainbow))
                else -> if (cfg.bgStyle == "BLACK" || cfg.bgStyle == "GLASS") BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)) else null
            }
            val index = intent.getIntExtra("index", -1)
            val original = intent.getStringExtra("text")
            MaterialTheme(colorScheme = scheme) { QuickNote(bg, fg, shape, border, index, original) { finish() } }
        }
    }
}

@Composable
private fun QuickNote(
    bg: Color, fg: Color, shape: Shape, border: BorderStroke?,
    index: Int, original: String?, onDone: () -> Unit,
) {
    val editing = original != null
    var text by remember { mutableStateOf(TextFieldValue(original ?: "", TextRange((original ?: "").length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(150)
        try { focus.requestFocus() } catch (_: Exception) {}
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(remember { MutableInteractionSource() }, null) { onDone() }
    ) {
        Surface(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 72.dp, start = 16.dp, end = 16.dp)
                .fillMaxWidth()
                .clickable(remember { MutableInteractionSource() }, null) {},
            shape = shape, color = bg, contentColor = fg, border = border, shadowElevation = 8.dp,
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (editing) "Editar nota" else "Nota rápida", style = MaterialTheme.typography.titleMedium, color = fg)
                OutlinedTextField(
                    text, { text = it },
                    Modifier.fillMaxWidth().focusRequester(focus),
                    placeholder = { Text("Escreva aqui…") },
                    minLines = 3,
                    maxLines = 10,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = fg, unfocusedTextColor = fg, cursorColor = fg,
                        focusedBorderColor = fg.copy(alpha = 0.6f), unfocusedBorderColor = fg.copy(alpha = 0.25f),
                        focusedPlaceholderColor = fg.copy(alpha = 0.5f), unfocusedPlaceholderColor = fg.copy(alpha = 0.5f),
                        focusedContainerColor = fg.copy(alpha = 0.06f), unfocusedContainerColor = fg.copy(alpha = 0.06f),
                    ),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (editing) {
                        IconButton({
                            Prefs.update { c -> c.copy(notes = replaceNote(c.notes, index, original!!, null)) }
                            onDone()
                        }) { Icon(Icons.Filled.Delete, "Apagar", tint = fg) }
                        Spacer(Modifier.weight(1f))
                    }
                    TextButton(onDone, colors = ButtonDefaults.textButtonColors(contentColor = fg)) { Text("Cancelar") }
                    Button(
                        {
                            val t = text.text.trim()
                            if (t.isNotEmpty()) Prefs.update { c ->
                                c.copy(notes = if (editing) replaceNote(c.notes, index, original!!, t) else listOf(t) + c.notes)
                            }
                            onDone()
                        },
                        enabled = text.text.isNotBlank() && text.text.trim() != original,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = fg, contentColor = bg,
                            disabledContainerColor = fg.copy(alpha = 0.15f), disabledContentColor = fg.copy(alpha = 0.4f),
                        ),
                    ) { Text("Salvar") }
                }
            }
        }
    }
}

/** Troca (ou apaga, com [new] nulo) a nota que estava em [index]; se a lista mudou, procura pelo texto. */
private fun replaceNote(notes: List<String>, index: Int, original: String, new: String?): List<String> {
    val i = if (notes.getOrNull(index) == original) index else notes.indexOf(original)
    if (i < 0) return if (new != null) listOf(new) + notes else notes
    return notes.toMutableList().apply { if (new == null) removeAt(i) else set(i, new) }
}

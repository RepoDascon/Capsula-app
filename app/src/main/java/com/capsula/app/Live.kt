package com.capsula.app

import android.app.PendingIntent
import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow

/** Atividade ao vivo vinda de uma notificação contínua (pedido, corrida, navegação). */
data class LiveItem(
    val key: String,
    val pkg: String,
    val title: String,
    val text: String,
    val icon: Bitmap?,
    /** 0–100, ou -1 se o app não informa progresso. */
    val progress: Int,
    val intent: PendingIntent?,
    val time: Long,
)

object Live {
    val items = MutableStateFlow<List<LiveItem>>(emptyList())
    /** Disparado quando o texto de uma atividade muda (ex.: "Saiu para entrega"). */
    val update = MutableStateFlow<LiveItem?>(null)

    fun upsert(item: LiveItem) {
        val list = items.value
        val old = list.firstOrNull { it.key == item.key }
        items.value = if (old != null) list.map { if (it.key == item.key) item else it } else list + item
        if (old == null || old.title != item.title || old.text != item.text) update.value = item
    }

    fun remove(key: String) {
        items.value = items.value.filterNot { it.key == key }
    }
}

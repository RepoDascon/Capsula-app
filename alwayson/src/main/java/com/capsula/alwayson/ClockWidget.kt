package com.capsula.alwayson

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Widget de relógio da tela inicial, no mesmo estilo escolhido no Always On.
 * Usa o relógio nativo dos widgets (TextClock/AnalogClock), que se atualiza sozinho
 * a cada minuto sem acordar o app nem gastar bateria.
 */
class ClockWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, views(context)) }
    }

    companion object {
        private fun layoutFor(style: String) = when (style) {
            "BOLD" -> R.layout.widget_clock_bold
            "NEON" -> R.layout.widget_clock_neon
            "SERIF" -> R.layout.widget_clock_serif
            "MONO" -> R.layout.widget_clock_mono
            "STACKED" -> R.layout.widget_clock_stacked
            "ANALOG" -> R.layout.widget_clock_analog
            // "Contorno" não existe em widgets do Android: usa o fino
            else -> R.layout.widget_clock_thin
        }

        fun views(ctx: Context): RemoteViews {
            Prefs.init(ctx)
            val rv = RemoteViews(ctx.packageName, layoutFor(Prefs.config.value.clockStyle))
            val open = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            rv.setOnClickPendingIntent(R.id.root, open)
            return rv
        }

        /** Redesenha os widgets (ex.: quando o estilo do relógio muda). */
        fun refresh(ctx: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(ctx)
                val ids = mgr.getAppWidgetIds(ComponentName(ctx, ClockWidget::class.java))
                if (ids.isNotEmpty()) {
                    val v = views(ctx)
                    ids.forEach { mgr.updateAppWidget(it, v) }
                }
            } catch (_: Exception) {
            }
        }
    }
}

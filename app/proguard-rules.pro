-dontwarn com.google.zxing.**

# Widgets (Glance): o Glance identifica cada widget pelo nome da classe.
# Sem isso o R8 funde BatteryWidget/MusicWidget/NoiseWidget numa só classe
# e uma atualização de um widget é desenhada em todos.
-keep class * extends androidx.glance.appwidget.GlanceAppWidget
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
-keep class * extends androidx.glance.appwidget.action.ActionCallback { <init>(); }

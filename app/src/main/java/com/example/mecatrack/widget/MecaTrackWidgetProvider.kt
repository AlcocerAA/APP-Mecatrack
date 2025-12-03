package com.example.mecatrack.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.mecatrack.MainActivity
import com.example.mecatrack.R

class MecaTrackWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (widgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, widgetId)
        }
    }

    private fun updateAppWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_mecatrack)

        val prefs = context.getSharedPreferences("mecatrack_prefs", Context.MODE_PRIVATE)
        val todayCount = prefs.getInt("widget_todayCount", 0)
        val isConnected = prefs.getBoolean("widget_isConnected", false)

        views.setTextViewText(R.id.tvAlerts, "Alertas hoy: $todayCount")
        views.setTextViewText(
            R.id.tvStatus,
            if (isConnected) "Conectado" else "Desconectado"
        )

        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }
}

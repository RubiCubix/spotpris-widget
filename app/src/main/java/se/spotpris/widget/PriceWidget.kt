package se.spotpris.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import androidx.work.*
import java.time.Instant
import java.util.concurrent.TimeUnit

class PriceWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        super.onUpdate(context,manager,ids)
        schedule(context)
        PriceWorker.renderCached(context, ids)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SELECT_START) {
            super.onReceive(context,intent)
            return
        }
        val uri = intent.data ?: return
        if (uri.scheme != "spotpris" || uri.authority != "select") return
        val parts = uri.pathSegments
        if (parts.size != 2) return
        val id = parts[0].toIntOrNull() ?: return
        val epoch = parts[1].toLongOrNull() ?: return
        val manager = AppWidgetManager.getInstance(context)
        if (id !in manager.getAppWidgetIds(ComponentName(context,PriceWidget::class.java))) return
        val start = PriceLogic.quarterStart(Instant.now()).epochSecond
        if (epoch >= start && epoch < start + PriceLogic.CHART_SLOTS * PriceLogic.SLOT_SECONDS &&
            epoch % PriceLogic.SLOT_SECONDS == 0L) {
            context.getSharedPreferences("chart_selection", Context.MODE_PRIVATE)
                .edit().putLong("selected_$id",epoch).apply()
        }
        PriceWorker.renderCached(context,intArrayOf(id))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val editor = context.getSharedPreferences("chart_selection",Context.MODE_PRIVATE).edit()
        appWidgetIds.forEach { editor.remove("selected_$it") }
        editor.apply()
        super.onDeleted(context,appWidgetIds)
    }

    companion object {
        const val SELECT_START = "se.spotpris.widget.SELECT_START"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<PriceWorker>(15,TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("price_sync",ExistingPeriodicWorkPolicy.KEEP,request)
        }
    }
}

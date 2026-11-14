package se.spotpris.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import androidx.work.*
import java.util.concurrent.TimeUnit

class PriceWidget : AppWidgetProvider() {
 override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
  super.onUpdate(context,manager,ids)
  schedule(context)
  PriceWorker.renderCached(context)
 }
 companion object {
  fun schedule(context: Context) {
   val request=PeriodicWorkRequestBuilder<PriceWorker>(15,TimeUnit.MINUTES).build()
   WorkManager.getInstance(context).enqueueUniquePeriodicWork("price_sync",ExistingPeriodicWorkPolicy.KEEP,request)
  }
 }
}

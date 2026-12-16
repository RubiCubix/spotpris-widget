package se.spotpris.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.widget.RemoteViews
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

class PriceWorker(context: Context, params: WorkerParameters): Worker(context,params) {
    override fun doWork(): Result {
        val area = applicationContext.getSharedPreferences("settings",Context.MODE_PRIVATE)
            .getString("area","SE3") ?: "SE3"
        return try {
            val connection = (URL("https://www.spotpris.nu/api/$area.json").openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("Accept","application/json")
            }
            val data = try { connection.inputStream.bufferedReader().use { it.readText() } }
                finally { connection.disconnect() }
            JSONObject(data).getJSONObject("currencies").getJSONObject("SEK").getJSONArray("prices")
            applicationContext.getSharedPreferences("cache",Context.MODE_PRIVATE).edit()
                .putString("json",data).putString("area",area)
                .putLong("fetched",System.currentTimeMillis()).apply()
            renderCached(applicationContext)
            Result.success()
        } catch (e: Exception) {
            renderCached(applicationContext)
            Result.retry()
        }
    }

    companion object {
        private val stockholm = ZoneId.of("Europe/Stockholm")
        private val timeFmt = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.forLanguageTag("sv-SE")).withZone(stockholm)
        private val tickFmt = DateTimeFormatter.ofPattern("HH:mm").withZone(stockholm)
        private val green = Color.rgb(139, 239, 177)
        private val amber = Color.rgb(255, 190, 82)
        private val bg = Color.rgb(23,32,45)

        private fun readPrices(json: String?): Map<Instant, Double> {
            if (json == null) return emptyMap()
            return try {
                val arr = JSONObject(json).getJSONObject("currencies").getJSONObject("SEK").getJSONArray("prices")
                buildMap {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val value = item.optDouble("price")
                        if (!value.isFinite()) continue
                        val time = runCatching { OffsetDateTime.parse(item.getString("time")).toInstant() }.getOrNull() ?: continue
                        if (time == PriceLogic.quarterStart(time)) put(time, value)
                    }
                }
            } catch (e: Exception) { emptyMap() }
        }

        @Synchronized
        fun renderCached(context: Context, onlyIds: IntArray? = null) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = onlyIds ?: manager.getAppWidgetIds(ComponentName(context, PriceWidget::class.java))
            if (ids.isEmpty()) return
            val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            val area = settings.getString("area", "SE3") ?: "SE3"
            val duration = settings.getInt("duration",120).coerceIn(15,360) / 15 * 15
            val cache = context.getSharedPreferences("cache", Context.MODE_PRIVATE)
            val prices = if (cache.getString("area","") == area) readPrices(cache.getString("json",null)) else emptyMap()
            val now = Instant.now()
            val start = PriceLogic.quarterStart(now)
            val end = start.plusSeconds(PriceLogic.CHART_SLOTS * PriceLogic.SLOT_SECONDS)
            val top = PriceLogic.topThree(prices,duration,now)
            val current = prices[start]
            val stale = System.currentTimeMillis() - cache.getLong("fetched",0) > 45*60*1000
            val header = if (current == null) "$area · Inget aktuellt pris"
                else "$area · "+current.roundToInt()+" öre/kWh"+(if(stale) " · äldre data" else "")
            val message = if (top.isEmpty()) "Inga kompletta perioder inom 24 h"
                else top.mapIndexed { index, p -> (index+1).toString()+". "+timeFmt.format(p.start)+" · "+p.average.roundToInt()+" öre/kWh" }
                    .joinToString("\n") + "\nSnittpris · $duration min"

            val selections = context.getSharedPreferences("chart_selection", Context.MODE_PRIVATE)
            for (id in ids) {
                val epoch = selections.getLong("selected_$id", Long.MIN_VALUE)
                val selected = if (epoch == Long.MIN_VALUE) null else Instant.ofEpochSecond(epoch).takeIf { it >= start && it < end }
                if (epoch != Long.MIN_VALUE && selected == null) selections.edit().remove("selected_$id").apply()
                val rv = RemoteViews(context.packageName,R.layout.widget)
                rv.setTextViewText(R.id.header,header)
                rv.setTextViewText(R.id.recommendation,message)
                val selectionText = if (selected == null) "Tryck på grafen för valfri starttid"
                    else {
                        val spot = prices[selected]?.let { it.roundToInt().toString()+" öre/kWh" } ?: "pris saknas"
                        val avg = PriceLogic.averageAt(prices, selected, duration)
                        "Vald "+timeFmt.format(selected)+" · "+spot+"\n$duration min: " +
                            (avg?.let { it.roundToInt().toString()+" öre/kWh i snitt" } ?: "ej fullständiga prisdata")
                    }
                rv.setTextViewText(R.id.selected_price, selectionText)
                rv.setTextColor(R.id.selected_price, if (selected == null) Color.rgb(190,201,212) else amber)
                rv.setImageViewBitmap(R.id.chart, drawChart(prices, start, top, selected, duration))
                // RemoteViews cannot deliver raw touch coordinates. Each transparent column
                // covers one quarter-hour, with its own immutable intent.
                for (i in SLOT_IDS.indices) {
                    val time = start.plusSeconds(i * PriceLogic.SLOT_SECONDS)
                    val intent = Intent(context,PriceWidget::class.java).apply {
                        action = PriceWidget.SELECT_START
                        data = Uri.Builder().scheme("spotpris").authority("select")
                            .appendPath(id.toString()).appendPath(time.epochSecond.toString()).build()
                    }
                    val pending = PendingIntent.getBroadcast(context,0,intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    rv.setOnClickPendingIntent(SLOT_IDS[i], pending)
                    val priceLabel = prices[time]?.let { it.roundToInt().toString()+" öre/kWh" } ?: "pris saknas"
                    rv.setContentDescription(SLOT_IDS[i], timeFmt.format(time)+" · "+priceLabel)
                }
                manager.updateAppWidget(id,rv)
            }
        }

        private fun drawChart(prices: Map<Instant, Double>, start: Instant,
                              top: List<PriceLogic.Period>, selected: Instant?, minutes: Int): Bitmap {
            val w = 720
            val h = 240
            val bitmap = Bitmap.createBitmap(w,h,Bitmap.Config.RGB_565)
            val c = Canvas(bitmap)
            c.drawColor(bg)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val values = (0 until PriceLogic.CHART_SLOTS).mapNotNull { prices[start.plusSeconds(it * PriceLogic.SLOT_SECONDS)] }
            val lo = min(0.0, values.minOrNull() ?: 0.0)
            val hi = max(lo + 1.0, max(0.0, values.maxOrNull() ?: 0.0))
            val chartTop = 34f
            val bottom = h - 32f
            fun x(time: Instant): Float = (w.toDouble() * (time.epochSecond - start.epochSecond) /
                (PriceLogic.SLOT_SECONDS * PriceLogic.CHART_SLOTS)).toFloat().coerceIn(0f,w.toFloat())
            fun y(v: Double) = (bottom - (v-lo)/(hi-lo)*(bottom-chartTop)).toFloat()

            top.firstOrNull()?.let {
                paint.color = Color.rgb(39,70,57)
                c.drawRect(x(it.start),chartTop,x(it.start.plusSeconds(minutes*60L)),bottom,paint)
            }
            paint.color = Color.rgb(62,76,92)
            paint.strokeWidth = 1f
            c.drawLine(0f,y(0.0),w.toFloat(),y(0.0),paint)
            for (i in 0..4) {
                val xx = w*i/4f
                c.drawLine(xx,chartTop,xx,bottom,paint)
            }
            // Step chart represents the real interval price, with gaps for unpublished data.
            paint.color = Color.rgb(86,208,166)
            paint.strokeWidth = 3f
            var previous: Double? = null
            for (i in 0 until PriceLogic.CHART_SLOTS) {
                val time = start.plusSeconds(i * PriceLogic.SLOT_SECONDS)
                val value = prices[time]
                if (value != null) {
                    val left = x(time)
                    val right = x(time.plusSeconds(PriceLogic.SLOT_SECONDS))
                    c.drawLine(left,y(value),right,y(value),paint)
                    previous?.let { c.drawLine(left,y(it),left,y(value),paint) }
                }
                previous = value
            }
            paint.color = green
            paint.strokeWidth = 4f
            top.forEach { period -> c.drawLine(x(period.start),chartTop,x(period.start),bottom,paint) }
            if (selected != null) {
                val xx = x(selected)
                paint.color = amber
                paint.strokeWidth = 3f
                paint.pathEffect = DashPathEffect(floatArrayOf(9f,5f),0f)
                c.drawLine(xx,chartTop,xx,bottom,paint)
                paint.pathEffect = null
            }
            paint.textSize = 23f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textAlign = Paint.Align.CENTER
            top.forEachIndexed { index, period ->
                val xx = x(period.start).coerceIn(10f,w-10f)
                paint.color = green
                c.drawText((index+1).toString(),xx,if (index%2==0) 24f else 42f,paint)
            }
            if (selected != null) {
                paint.color = amber
                val xx = x(selected).coerceIn(11f,w-11f)
                c.drawCircle(xx,bottom-5f,6f,paint)
            }
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 21f
            paint.color = Color.rgb(196,207,218)
            for (i in 0..4) {
                paint.textAlign = when(i) { 0 -> Paint.Align.LEFT; 4 -> Paint.Align.RIGHT; else -> Paint.Align.CENTER }
                c.drawText(tickFmt.format(start.plusSeconds(i*6*3600L)),w*i/4f,h-6f,paint)
            }
            if (values.isEmpty()) {
                paint.textAlign = Paint.Align.CENTER
                c.drawText("Inga prisdata",w/2f,h/2f,paint)
            }
            return bitmap
        }

        private val SLOT_IDS = intArrayOf(
            R.id.slot_0, R.id.slot_1, R.id.slot_2, R.id.slot_3, R.id.slot_4, R.id.slot_5, R.id.slot_6, R.id.slot_7,
            R.id.slot_8, R.id.slot_9, R.id.slot_10, R.id.slot_11, R.id.slot_12, R.id.slot_13, R.id.slot_14, R.id.slot_15,
            R.id.slot_16, R.id.slot_17, R.id.slot_18, R.id.slot_19, R.id.slot_20, R.id.slot_21, R.id.slot_22, R.id.slot_23,
            R.id.slot_24, R.id.slot_25, R.id.slot_26, R.id.slot_27, R.id.slot_28, R.id.slot_29, R.id.slot_30, R.id.slot_31,
            R.id.slot_32, R.id.slot_33, R.id.slot_34, R.id.slot_35, R.id.slot_36, R.id.slot_37, R.id.slot_38, R.id.slot_39,
            R.id.slot_40, R.id.slot_41, R.id.slot_42, R.id.slot_43, R.id.slot_44, R.id.slot_45, R.id.slot_46, R.id.slot_47,
            R.id.slot_48, R.id.slot_49, R.id.slot_50, R.id.slot_51, R.id.slot_52, R.id.slot_53, R.id.slot_54, R.id.slot_55,
            R.id.slot_56, R.id.slot_57, R.id.slot_58, R.id.slot_59, R.id.slot_60, R.id.slot_61, R.id.slot_62, R.id.slot_63,
            R.id.slot_64, R.id.slot_65, R.id.slot_66, R.id.slot_67, R.id.slot_68, R.id.slot_69, R.id.slot_70, R.id.slot_71,
            R.id.slot_72, R.id.slot_73, R.id.slot_74, R.id.slot_75, R.id.slot_76, R.id.slot_77, R.id.slot_78, R.id.slot_79,
            R.id.slot_80, R.id.slot_81, R.id.slot_82, R.id.slot_83, R.id.slot_84, R.id.slot_85, R.id.slot_86, R.id.slot_87,
            R.id.slot_88, R.id.slot_89, R.id.slot_90, R.id.slot_91, R.id.slot_92, R.id.slot_93, R.id.slot_94, R.id.slot_95
        )
    }
}

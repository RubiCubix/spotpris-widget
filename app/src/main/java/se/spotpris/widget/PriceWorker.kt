package se.spotpris.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.*
import android.widget.RemoteViews
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.*

class PriceWorker(context: Context, params: WorkerParameters): Worker(context,params) {
 override fun doWork(): Result {
  val area=applicationContext.getSharedPreferences("settings",Context.MODE_PRIVATE).getString("area","SE3") ?: "SE3"
  return try {
   val connection=(URL("https://www.spotpris.nu/api/$area.json").openConnection() as HttpURLConnection).apply { connectTimeout=10000; readTimeout=10000; setRequestProperty("Accept","application/json") }
   val data=try { connection.inputStream.bufferedReader().use { it.readText() } } finally { connection.disconnect() }
   JSONObject(data).getJSONObject("currencies").getJSONObject("SEK").getJSONArray("prices")
   applicationContext.getSharedPreferences("cache",Context.MODE_PRIVATE).edit().putString("json",data).putString("area",area).putLong("fetched",System.currentTimeMillis()).apply()
   renderCached(applicationContext); Result.success()
  } catch (e:Exception) { renderCached(applicationContext); Result.retry() }
 }
 companion object {
  data class Price(val time:Instant,val value:Double)
  fun renderCached(context:Context) {
   val manager=AppWidgetManager.getInstance(context)
   val ids=manager.getAppWidgetIds(ComponentName(context,PriceWidget::class.java))
   if(ids.isEmpty()) return
   val settings=context.getSharedPreferences("settings",Context.MODE_PRIVATE)
   val area=settings.getString("area","SE3") ?: "SE3"
   val cache=context.getSharedPreferences("cache",Context.MODE_PRIVATE)
   val json=cache.getString("json",null)
   val points=try {
    if(json==null || cache.getString("area","")!=area) emptyList() else {
     val arr=JSONObject(json).getJSONObject("currencies").getJSONObject("SEK").getJSONArray("prices")
     (0 until arr.length()).mapNotNull { i -> val o=arr.getJSONObject(i); if(o.isNull("price")) null else Price(OffsetDateTime.parse(o.getString("time")).toInstant(),o.getDouble("price")) }
      .filter { it.time >= Instant.now().minusSeconds(15*60) && it.time < Instant.now().plusSeconds(24*3600) }.sortedBy { it.time }
    }
   } catch(e:Exception) { emptyList() }
   val duration=settings.getInt("duration",120)
   val now=Instant.now()
   val top=findTopThree(points,duration,now)
   val best=top.firstOrNull()
   val current=points.lastOrNull { it.time<=Instant.now() } ?: points.firstOrNull()
   val stale=System.currentTimeMillis()-cache.getLong("fetched",0)>45*60*1000
   val timeFmt=DateTimeFormatter.ofPattern("EEE HH:mm").withZone(ZoneId.of("Europe/Stockholm"))
   val header=if(current==null) "$area · Inga prisdata" else "$area · ${current.value.roundToInt()} öre/kWh${if(stale) " · äldre data" else ""}"
   val message=if(top.isEmpty()) "Inga kompletta ${duration}-minutersperioder inom 24 h" else top.mapIndexed { index, period -> "${index+1}. ${timeFmt.format(period.first)} · ${period.second.roundToInt()} öre/kWh" }.joinToString("\n") + "\nSnittpris · ${duration} min"
   for(id in ids) {
    val rv=RemoteViews(context.packageName,R.layout.widget)
    rv.setTextViewText(R.id.header,header)
    rv.setTextViewText(R.id.recommendation,message)
    rv.setImageViewBitmap(R.id.chart,drawChart(points,best?.first,duration))
    manager.updateAppWidget(id,rv)
   }
  }
  fun findTopThree(points:List<Price>,minutes:Int,now:Instant=Instant.now()):List<Pair<Instant,Double>> {
   val slots=minutes/15
   if(slots<1 || points.size<slots) return emptyList()
   val horizon=now.plusSeconds(24*3600)
   val candidates=mutableListOf<Pair<Instant,Double>>()
   for(i in 0..points.size-slots) {
    val window=points.subList(i,i+slots)
    val start=window.first().time
    if(start<now || start.plusSeconds(minutes*60L)>horizon) continue
    if(window.zipWithNext().any { (a,b)-> b.time.epochSecond-a.time.epochSecond!=900L }) continue
    candidates.add(start to window.map { it.value }.average())
   }
   val selected=mutableListOf<Pair<Instant,Double>>()
   for(candidate in candidates.sortedWith(compareBy<Pair<Instant,Double>> { it.second }.thenBy { it.first })) {
    val end=candidate.first.plusSeconds(minutes*60L)
    if(selected.none { other ->
      val otherEnd=other.first.plusSeconds(minutes*60L)
      candidate.first<otherEnd && other.first<end
    }) selected.add(candidate)
    if(selected.size==3) break
   }
   return selected
  }
  fun drawChart(points:List<Price>,best:Instant?,minutes:Int):Bitmap {
   val w=680; val h=210
   val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.RGB_565)
   val c=Canvas(bitmap); c.drawColor(Color.rgb(23,32,45))
   if(points.isEmpty()) return bitmap
   val paint=Paint(3)
   val values=points.map { it.value }; val lo=min(0.0,values.min()); val hi=max(lo+1.0,values.max())
   val left=10f; val right=w-10f; val top=12f; val bottom=h-30f
   fun x(i:Int)=left+(right-left)*i/max(1,points.size-1)
   fun y(v:Double)=(bottom-(v-lo)/(hi-lo)*(bottom-top)).toFloat()
   if(best!=null) {
    val start=points.indexOfFirst { it.time==best }; val end=start+minutes/15
    if(start>=0) { paint.color=Color.rgb(39,79,64); c.drawRect(x(start),top,x(min(end,points.size-1)),bottom,paint) }
   }
   paint.color=Color.rgb(70,83,99); paint.strokeWidth=1f
   c.drawLine(left,bottom,right,bottom,paint)
   val path=Path(); points.forEachIndexed { i,p -> if(i==0) path.moveTo(x(i),y(p.value)) else path.lineTo(x(i),y(p.value)) }
   paint.color=Color.rgb(86,208,166);paint.style=Paint.Style.STROKE;paint.strokeWidth=4f;c.drawPath(path,paint);paint.style=Paint.Style.FILL
   paint.textSize=22f;paint.color=Color.WHITE
   val fmt=DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Europe/Stockholm"))
   c.drawText(fmt.format(points.first().time),left,h-4f,paint)
   val last=fmt.format(points.last().time);c.drawText(last,right-paint.measureText(last),h-4f,paint)
   return bitmap
  }
 }
}

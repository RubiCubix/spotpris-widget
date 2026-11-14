package se.spotpris.widget

import android.app.Activity
import android.os.Bundle
import android.widget.*
import androidx.work.*

class MainActivity : Activity() {
 override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState)
  val prefs = getSharedPreferences("settings", MODE_PRIVATE)
  val layout = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(36,48,36,20) }
  layout.addView(TextView(this).apply { text="Spotpriswidget · SE3"; textSize=24f })
  layout.addView(TextView(this).apply { text="Elområde" })
  val areas=arrayOf("SE1","SE2","SE3","SE4")
  val spinner=Spinner(this).apply { adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,areas); setSelection(areas.indexOf(prefs.getString("area","SE3"))) }
  layout.addView(spinner)
  layout.addView(TextView(this).apply { text="Diskprogram (minuter)" })
  val duration=EditText(this).apply { inputType=2; setText(prefs.getInt("duration",120).toString()) }
  layout.addView(duration)
  val button=Button(this).apply { text="Spara och uppdatera"; setOnClickListener {
   val mins=((duration.text.toString().toIntOrNull()?.coerceIn(15,360) ?: 120) / 15) * 15
   prefs.edit().putString("area",spinner.selectedItem.toString()).putInt("duration",mins).apply()
   PriceWidget.schedule(this@MainActivity)
   val req=OneTimeWorkRequestBuilder<PriceWorker>().build()
   WorkManager.getInstance(this@MainActivity).enqueue(req)
   Toast.makeText(this@MainActivity,"Inställningar sparade. Lägg till widgeten på hemskärmen.",Toast.LENGTH_LONG).show()
  } }
  layout.addView(button)
  layout.addView(TextView(this).apply { text="Priserna är spotpris utan moms, skatt, nätavgifter och elhandlarpåslag. Rekommendationen är baserad på genomsnittspriset under hela programmet." })
  setContentView(layout); PriceWidget.schedule(this)
 }
}

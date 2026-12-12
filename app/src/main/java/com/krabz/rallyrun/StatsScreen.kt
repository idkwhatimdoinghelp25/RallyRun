package com.krabz.rallyrun

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import java.util.Locale

object StatsText {
    fun distance(m: Double, imperial: Boolean) = String.format(Locale.getDefault(),"%.2f %s",m/(if (imperial) 1609.344 else 1000.0),if (imperial) "mi" else "km")
    fun speed(mps: Double?, imperial: Boolean) = mps?.let { String.format(Locale.getDefault(),"%.1f %s",it*(if (imperial) 2.236936 else 3.6),if (imperial) "mph" else "km/h") } ?: "Not enough GPS data"
    fun duration(ms: Long): String {
        val seconds = ms/1000
        return String.format(Locale.ROOT,"%02d:%02d:%02d",seconds/3600,(seconds/60)%60,seconds%60)
    }
    fun date(t: TripSummary) = java.text.SimpleDateFormat("d MMM yyyy · HH:mm",Locale.getDefault()).format(java.util.Date(t.startedAt))
    fun detail(t: TripSummary, imperial: Boolean) = "${t.title}\n${date(t)}\n\n"+
        "Trip distance · ${distance(t.metres,imperial)}\nTrip duration · ${duration(t.durationMs)}\n"+
        "Average speed · ${speed(t.averageMps,imperial)}\nHighest recorded speed · ${speed(t.peakMps,imperial)}\n\n"+
        "Overall safety score · Not rated\nGPS alone cannot establish safe driving, road conditions or compliance with speed limits.\n\n"+
        "GPS estimates, not route-preview distance. Duration is foreground recording time, including stops; background time is paused. Average uses that duration. Missing GPS can undercount distance and average speed. Highest speed is a conservative two-fix filtered peak, not a certified measurement.\n\n"+
        "${t.fixes} accepted GPS fixes · ${t.rejected} rejected · ${t.gaps} GPS gaps · ${t.pauses} recording interruptions\n"+
        "${if (t.fixes < 2) "Insufficient GPS: distance is not a reliable trip measurement.\n" else ""}"+
        "Private on this device. No location-sharing service or online post."
    fun content(host: Activity, text: String): ScrollView {
        val look = Appearance(host)
        return ScrollView(host).apply {
            addView(TextView(host).apply {
                this.text = text; textSize = 15f; setTextColor(look.text); typeface = look.font(false)
                val pad = (20*resources.displayMetrics.density).toInt(); setPadding(pad,pad,pad,pad)
            }); setBackgroundColor(look.background)
        }
    }
}

class StatsScreen(private val host: Activity, private val routeNotes: () -> Unit) : Dialog(host,android.R.style.Theme_Material_NoActionBar) {
    private var detail: Dialog? = null
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val look = Appearance(host)
        val imperial = host.getSharedPreferences("rallyrun",Activity.MODE_PRIVATE).getBoolean("imperial",false)
        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(look.background)
            setOnApplyWindowInsetsListener { v,i -> v.setPadding(i.systemWindowInsetLeft+16,i.systemWindowInsetTop+12,i.systemWindowInsetRight+16,i.systemWindowInsetBottom+12); i }
        }
        val header = LinearLayout(host).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(host).apply { text="Your Stats"; textSize=24f; setTextColor(look.text) },LinearLayout.LayoutParams(0,-2,1f))
        header.addView(Button(host).apply { text="Back"; setOnClickListener { dismiss() } })
        root.addView(header)
        val trips = try { TripStore(host).read().saved.sortedByDescending { it.startedAt } }
        catch (_: Exception) {
            root.addView(StatsText.content(host,"Saved stats couldn't be read. Existing data was left untouched."))
            setContentView(root); return
        }
        val total = trips.sumOf { it.metres }; val time = trips.sumOf { it.durationMs }
        root.addView(TextView(host).apply {
            text="${trips.size} saved trips · ${StatsText.distance(total,imperial)}\n${StatsText.duration(time)} recorded · private on this phone\nOnly trips you choose to save appear here."
            textSize=14f; setTextColor(look.muted); setPadding(8,16,8,16)
        })
        root.addView(Button(host).apply { text="Route notes & sharing"; setOnClickListener { dismiss(); routeNotes() } })
        val list = ListView(host)
        list.adapter = object : ArrayAdapter<TripSummary>(host,android.R.layout.simple_list_item_1,trips) {
            override fun getView(p: Int, old: View?, parent: android.view.ViewGroup): View = ((old as? TextView) ?: TextView(host)).apply {
                val t = getItem(p)!!
                text="${t.title}\n${StatsText.date(t)}\n${StatsText.distance(t.metres,imperial)} · ${StatsText.duration(t.durationMs)}"
                textSize=16f; setTextColor(look.text); setPadding(12,20,12,20)
            }
        }
        list.setOnItemClickListener { _,_,p,_ -> detail = AlertDialog.Builder(host).setTitle("Saved trip")
            .setView(StatsText.content(host,StatsText.detail(trips[p],imperial))).setPositiveButton("Close",null).show() }
        val frame = FrameLayout(host)
        val empty = TextView(host).apply { text="No saved trips yet.\nPreview a route → Start trip → End trip → Save to Stats."; gravity=Gravity.CENTER; textSize=17f; setTextColor(look.muted) }
        frame.addView(list,FrameLayout.LayoutParams(-1,-1));frame.addView(empty,FrameLayout.LayoutParams(-1,-1));list.emptyView=empty
        root.addView(frame,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root);window?.setLayout(-1,-1);root.requestApplyInsets()
    }
    override fun dismiss() { detail?.dismiss();super.dismiss() }
}
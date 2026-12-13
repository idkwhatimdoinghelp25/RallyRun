package com.krabz.rallyrun

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import android.graphics.drawable.GradientDrawable
import android.graphics.Color
import android.net.Uri
import android.content.Intent
import java.util.Locale

object StatsText {
    fun distance(m: Double, imperial: Boolean) = String.format(Locale.getDefault(),"%.2f %s",m/(if (imperial) 1609.344 else 1000.0),if (imperial) "mi" else "km")
    fun speed(mps: Double?, imperial: Boolean) = mps?.let { String.format(Locale.getDefault(),"%.1f %s",it*(if (imperial) 2.236936 else 3.6),if (imperial) "mph" else "km/h") } ?: "Not enough GPS data"
    fun duration(ms: Long): String {
        val seconds = ms/1000
        return String.format(Locale.ROOT,"%02d:%02d:%02d",seconds/3600,(seconds/60)%60,seconds%60)
    }
    fun date(t: TripSummary) = java.text.SimpleDateFormat("d MMM yyyy · HH:mm",Locale.getDefault()).format(java.util.Date(t.startedAt))
    fun detail(t: TripSummary, imperial: Boolean) = "${t.title}\n${date(t)}\n${if(t.activity=="walk") "Activity · Walk\nSteps · ${t.steps?.toString() ?: "Unavailable / waiting for sensor"}" else "Car · ${t.car.ifBlank { "Not specified" }}"}\n\n"+
        "Trip distance · ${distance(t.metres,imperial)}\nTrip duration · ${duration(t.durationMs)}\n"+
        "Average speed · ${speed(t.averageMps,imperial)}\nHighest recorded speed · ${speed(t.peakMps,imperial)}\n\n"+
        "Overall safety score · Not rated\nGPS alone cannot establish safe driving, road conditions or compliance with speed limits.\n\n"+
        (if(t.activity=="walk") "GPS estimates, not a walking route. Duration includes stops and screen-off/background recording while the walking service runs. Interrupted intervals are excluded, not guessed. Hardware steps count only during the recording session; sensor/permission interruptions may leave a partial count. Missing GPS, short turns and drift filtering can undercount distance. Average uses total recorded time, including stops. Highest speed is a filtered GPS estimate.\n\n"
        else "GPS estimates, not route-preview distance. Duration is foreground recording time, including stops; background time is paused. Average uses that duration. Missing GPS can undercount distance and average speed. Highest speed is a conservative two-fix filtered peak, not a certified measurement.\n\n")+
        "${t.fixes} accepted GPS fixes · ${t.rejected} rejected · ${t.gaps} GPS gaps · ${t.pauses} recording interruptions\n"+
        "${if (t.fixes < 2) "Insufficient GPS: distance is not a reliable trip measurement.\n" else ""}"+
        "Summary only: no full GPS track, audio or video recording. Private on this device; no online post."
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

class StatsScreen(private val host: Activity, private val routeNotes: () -> Unit,
    private val chooseMedia: (String,Boolean) -> Unit, private val initialTrip: String? = null
) : Dialog(host,android.R.style.Theme_Material_NoActionBar) {
    private val look get() = Appearance(host)
    private val imperial get() = host.getSharedPreferences("rallyrun",Activity.MODE_PRIVATE).getBoolean("imperial",false)
    private val images = TripImages(host)
    private var detail: Dialog? = null
    private var editor: Dialog? = null
    private var confirmation: Dialog? = null
    private fun dp(n: Int) = (host.resources.displayMetrics.density*n).toInt()
    private fun text(value: String, size: Float=14f, muted: Boolean=false) = TextView(host).apply {
        text=value;textSize=size;setTextColor(if (muted) look.muted else look.text);typeface=look.font(size>=20)
        setPadding(0,dp(4),0,dp(4))
    }
    private fun shape(colour: Int, radius: Int=18) = GradientDrawable().apply { setColor(colour);cornerRadius=dp(radius).toFloat();setStroke(dp(1),look.border) }
    private fun button(value: String, action: () -> Unit) = Button(host).apply {
        text=value;isAllCaps=false;textSize=13f;setTextColor(look.accentText);backgroundTintList=android.content.res.ColorStateList.valueOf(look.accent);setOnClickListener { action() }
    }
    private fun column() = LinearLayout(host).apply { orientation=LinearLayout.VERTICAL }
    private fun page(title: String, back: () -> Unit): LinearLayout = column().apply {
        background=look.backdrop()
        setOnApplyWindowInsetsListener { v,i -> v.setPadding(dp(16)+i.systemWindowInsetLeft,dp(8)+i.systemWindowInsetTop,dp(16)+i.systemWindowInsetRight,dp(8)+i.systemWindowInsetBottom); i }
        addView(LinearLayout(host).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(text(title,23f).apply { maxLines=2 },LinearLayout.LayoutParams(0,-2,1f))
            addView(button("Back",back),LinearLayout.LayoutParams(dp(76),dp(48)))
        })
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state);refresh()
        initialTrip?.let { id -> window?.decorView?.post { if (isShowing) openTrip(id) } }
    }
    private fun cover(uri: String, height: Int=156): FrameLayout = FrameLayout(host).apply {
        background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(look.secondary,look.background,look.button)).apply { cornerRadius=dp(18).toFloat() }
        clipToOutline=true
        addView(text("RALLYRUN\nTHE ROADBOOK",24f).apply {
            gravity=Gravity.CENTER;setTextColor(look.muted);letterSpacing=.1f
        },FrameLayout.LayoutParams(-1,-1))
        addView(ImageView(host).apply { scaleType=ImageView.ScaleType.CENTER_CROP;contentDescription="Drive cover";images.load(this,uri) },FrameLayout.LayoutParams(-1,-1))
        layoutParams=LinearLayout.LayoutParams(-1,dp(height))
    }
    fun refresh() {
        val root=page("Trips · Your roadbook") { dismiss() }
        val trips=try { TripStore(host).read().saved.sortedByDescending { it.startedAt } }
        catch (_: Exception) { root.addView(text("Trips couldn't be read. Existing summaries were left untouched."));setContentView(root);return }
        val list=ListView(host).apply { divider=null;dividerHeight=dp(12);setPadding(0,0,0,dp(20));clipToPadding=false }
        val heading=column().apply {
            addView(text("RALLYRUN  /  PRIVATE ROADBOOK",11f,true).apply { letterSpacing=.12f })
            addView(text("Every outing has a story.",28f))
            addView(text("Your local summary cards, not full-trip recordings. Only cards you choose and confirm in Friends are uploaded for your Ring.",13f,true))
            addView(LinearLayout(host).apply {
                for ((label,value) in listOf("OUTINGS" to "${trips.size}","DISTANCE" to StatsText.distance(trips.sumOf { it.metres },imperial),"RECORDED TIME" to StatsText.duration(trips.sumOf { it.durationMs }))) {
                    addView(column().apply {
                        background=shape(look.surface,12);setPadding(dp(10),dp(12),dp(8),dp(12))
                        addView(text(label,10f,true));addView(text(value,16f))
                    },LinearLayout.LayoutParams(0,-1,1f).apply { setMargins(dp(2),dp(10),dp(2),dp(10)) })
                }
            })
            val memories=trips.flatMap { t -> t.memories.map { t to it } }.take(8)
            if (memories.isNotEmpty()) {
                addView(text("Recent memories",20f))
                addView(HorizontalScrollView(host).apply {
                    isHorizontalScrollBarEnabled=false
                    addView(LinearLayout(host).apply {
                        for ((trip,memory) in memories) addView(column().apply {
                            background=shape(look.surface);setPadding(dp(6),dp(6),dp(6),dp(6))
                            addView(FrameLayout(host).apply {
                                addView(text(if (memory.mime.startsWith("video/")) "▶  VIDEO" else "PHOTO",15f).apply { gravity=Gravity.CENTER },FrameLayout.LayoutParams(-1,-1))
                                addView(ImageView(host).apply { scaleType=ImageView.ScaleType.CENTER_CROP;images.load(this,memory.uri,memory.mime.startsWith("video/")) },FrameLayout.LayoutParams(-1,-1))
                                if (memory.mime.startsWith("video/")) addView(text("▶",26f).apply { setTextColor(Color.WHITE);setShadowLayer(4f,1f,1f,Color.BLACK);gravity=Gravity.CENTER },FrameLayout.LayoutParams(-1,-1))
                            },LinearLayout.LayoutParams(-1,dp(90)))
                            addView(text(trip.title,12f).apply { maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END })
                            setOnClickListener { openMemory(memory) }
                        },LinearLayout.LayoutParams(dp(168),-2).apply { rightMargin=dp(10) })
                    })
                })
            }
            addView(text("Drive history",22f).apply { setPadding(0,dp(16),0,dp(8)) })
            if (trips.isEmpty()) addView(text("Your first card starts here.\nPreview a route → Start trip → End trip → Save to Trips.",16f,true))
        }
        list.addHeaderView(heading,null,false)
        list.adapter=object : ArrayAdapter<TripSummary>(host,android.R.layout.simple_list_item_1,trips) {
            override fun getView(p: Int, old: View?, parent: android.view.ViewGroup): View {
                val trip=getItem(p)!!
                return column().apply {
                    background=shape(look.surface);clipToOutline=true
                    addView(cover(trip.coverUri))
                    addView(column().apply {
                        setPadding(dp(16),dp(12),dp(16),dp(14))
                        addView(text(trip.title,23f).apply { maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END })
                        addView(text(StatsText.date(trip),12f,true))
                        addView(text(if(trip.activity=="walk") "WALK  ·  ${trip.steps?.let { "$it steps" } ?: "Steps unavailable"}" else "CAR  ·  ${trip.car.ifBlank { "Not specified" }}",13f,true))
                        addView(text("DURATION  ${StatsText.duration(trip.durationMs)}     •     ${StatsText.distance(trip.metres,imperial)}",14f))
                        addView(text("AVG  ${StatsText.speed(trip.averageMps,imperial)}\nPEAK  ${StatsText.speed(trip.peakMps,imperial)}",14f).apply { setTextColor(look.accentInk) })
                        addView(text("${trip.memories.size} memories  ·  ${if (trip.notes.isBlank()) "Add your story" else "Notes saved"}  ·  Tap to open",12f,true))
                    })
                }
            }
        }
        list.setOnItemClickListener { _,_,position,_ -> trips.getOrNull(position-list.headerViewsCount)?.let { openTrip(it.id) } }
        root.addView(list,LinearLayout.LayoutParams(-1,0,1f))
        root.addView(button("Route notes & destination sharing") { dismiss();routeNotes() })
        setContentView(root);window?.setLayout(-1,-1);root.requestApplyInsets()
    }
    fun mediaUpdated(id: String) { refresh();openTrip(id) }
    private fun openTrip(id: String) {
        val trip=try { TripStore(host).read().saved.firstOrNull { it.id==id } } catch (_: Exception) { null } ?: return
        detail?.dismiss()
        val dialog=Dialog(host,android.R.style.Theme_Material_NoActionBar);detail=dialog
        val root=page(if(trip.activity=="walk") "Walk details" else "Drive details") { dialog.dismiss() }
        val body=column().apply {
            addView(cover(trip.coverUri,210));addView(text(trip.title,27f));addView(text(StatsText.date(trip),13f,true))
            addView(text("${if(trip.activity=="walk") "Walk · ${trip.steps?.let { "$it steps" } ?: "Steps unavailable"}" else trip.car.ifBlank { "Car not specified" }}  ·  ${StatsText.duration(trip.durationMs)}",17f))
            addView(button("Edit name, car, cover & memories") { editTrip(trip) })
            addView(text("Your story",21f));addView(text(trip.notes.ifBlank { "Add a note about this drive." },16f,trip.notes.isBlank()))
            addView(text("Photos & videos",21f))
            addView(text("Linked originals, not copied into RallyRun. Tap to open with a viewer on your phone.",12f,true))
            for (memory in trip.memories) addView(button("${if (memory.mime.startsWith("video/")) "▶" else "▧"}  ${memory.name}") { openMemory(memory) })
            addView(text("Measurements & recording details",21f));addView(text(StatsText.detail(trip,imperial),14f,true))
            addView(button("Delete trip…") {
                confirmation=DeleteCollectionItem.show(host,"trip",trip.id,trip.title,
                    { TripStore(host).removeSaved(trip.id) },
                    { editor?.dismiss();dialog.dismiss();refresh() })
            })
        }
        root.addView(ScrollView(host).apply { addView(body) },LinearLayout.LayoutParams(-1,0,1f))
        dialog.setContentView(root);dialog.show();dialog.window?.setLayout(-1,-1);root.requestApplyInsets()
    }
    private fun openMemory(memory: TripMemory) {
        try { host.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(memory.uri),memory.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
        catch (_: Exception) { Toast.makeText(host,"This linked file is unavailable, or no viewer is installed. Its original has not been changed.",Toast.LENGTH_LONG).show() }
    }
    private fun editTrip(original: TripSummary) {
        editor?.dismiss()
        val dialog=Dialog(host,android.R.style.Theme_Material_NoActionBar);editor=dialog
        val root=page("Edit drive") { dialog.dismiss() }
        val body=column()
        fun field(label: String, value: String, max: Int, multiline: Boolean=false): EditText {
            body.addView(text(label,14f,true))
            return EditText(host).apply {
                setText(value);setTextColor(look.text);setHintTextColor(look.muted);isSingleLine=!multiline
                if (multiline) { minLines=4;gravity=Gravity.TOP;inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
                filters=arrayOf(android.text.InputFilter.LengthFilter(max));body.addView(this,LinearLayout.LayoutParams(-1,-2))
            }
        }
        val name=field("Drive name",original.title,120)
        val car=field("Car you were in",original.car,80)
        val notes=field("Notes / memorable moments",original.notes,8000,true)
        fun saveText(): Boolean = try {
            TripStore(host).updateSaved(original.id) { TripEdits.apply(it,title=name.text.toString(),car=car.text.toString(),notes=notes.text.toString(),carAsked=true) };true
        } catch (e: Exception) { Toast.makeText(host,e.message ?: "Couldn't save edits.",Toast.LENGTH_LONG).show();false }
        body.addView(text("Measurements and date stay as recorded. Text changes save when you tap Save changes or choose media.",12f,true))
        body.addView(button("Save changes") { if (saveText()) { dialog.dismiss();refresh();openTrip(original.id) } })
        body.addView(button(if (original.coverUri.isBlank()) "Choose cover image" else "Replace cover image") {
            if (saveText()) { dialog.dismiss();chooseMedia(original.id,true) }
        })
        body.addView(button("Link photos / videos · ${original.memories.size}/${TripEdits.MAX_MEMORIES}") {
            if (saveText()) { dialog.dismiss();chooseMedia(original.id,false) }
        })
        body.addView(text("No photos or videos are captured automatically. Original files aren't copied or deleted. Keep them accessible on this phone; moved/deleted files may need re-linking. Current links are local-only, not ready for public sharing.",13f,true))
        if (original.coverUri.isNotBlank()) body.addView(button("Remove cover link…") {
            confirmation=AlertDialog.Builder(host).setTitle("Remove this cover link?").setMessage("Only this drive's cover link is removed. The original image on your phone is NOT deleted.")
                .setNegativeButton("Cancel",null).setPositiveButton("Remove link") { _,_ ->
                    if (saveText()) try {
                        TripStore(host).updateSaved(original.id) { TripEdits.apply(it,cover="") };dialog.dismiss();refresh();openTrip(original.id)
                    } catch (e: Exception) { Toast.makeText(host,e.message,Toast.LENGTH_LONG).show() }
                }.show()
        })
        for (memory in original.memories) body.addView(button("Remove link: ${memory.name}") {
            confirmation=AlertDialog.Builder(host).setTitle("Remove this memory link?").setMessage("Remove the link from this drive only? The original photo/video is NOT deleted.")
                .setNegativeButton("Cancel",null).setPositiveButton("Remove link") { _,_ ->
                    if (saveText()) try {
                        TripStore(host).updateSaved(original.id) { TripEdits.apply(it,memories=it.memories.filter { m -> m.uri!=memory.uri }) };dialog.dismiss();refresh();openTrip(original.id)
                    } catch (e: Exception) { Toast.makeText(host,e.message,Toast.LENGTH_LONG).show() }
                }.show()
        })
        root.addView(ScrollView(host).apply { addView(body) },LinearLayout.LayoutParams(-1,0,1f))
        dialog.setContentView(root);dialog.show();dialog.window?.setLayout(-1,-1);root.requestApplyInsets()
    }
    override fun dismiss() { confirmation?.dismiss();editor?.dismiss();detail?.dismiss();images.close();super.dismiss() }
}
package com.krabz.rallyrun

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.*
import org.json.JSONObject

/** Read-only counterpart of Profile/Garage/Trips, with the same card typography and measurements. */
class RingCardViews(private val host: Activity,private val images: RingImages) {
    private val look get()=Appearance(host)
    private val imperial get()=host.getSharedPreferences("rallyrun",Activity.MODE_PRIVATE).getBoolean("imperial",false)
    private fun dp(n: Int)=(host.resources.displayMetrics.density*n).toInt()
    private fun text(value: String,size: Float=14f,muted: Boolean=false)=TextView(host).apply {
        text=value;textSize=size;setTextColor(if(muted) look.muted else look.text);typeface=look.font(size>=20)
        setPadding(0,dp(6),0,dp(6));setTextIsSelectable(true)
    }
    private fun shape()=GradientDrawable().apply { setColor(look.surface);cornerRadius=dp(18).toFloat();setStroke(dp(1),look.border) }
    private fun image(id: String?,height: Int,label: String,open: (String) -> Unit,circle: Boolean=false)=FrameLayout(host).apply {
        background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(look.secondary,look.background,look.button)).apply {
            if(circle) shape=GradientDrawable.OVAL else cornerRadius=dp(18).toFloat()
        };clipToOutline=true
        addView(text(if(id==null) label else "Loading shared photo…",18f,true).apply { gravity=Gravity.CENTER },FrameLayout.LayoutParams(-1,-1))
        addView(ImageView(host).apply {
            scaleType=ImageView.ScaleType.CENTER_CROP;contentDescription=label
            if(id!=null) { images.load(this,id);setOnClickListener { open(id) } }
        },FrameLayout.LayoutParams(-1,-1))
        layoutParams=LinearLayout.LayoutParams(-1,dp(height))
    }
    fun profileHeader(profile: RingProfileHeader,options: android.view.View?=null,open: (String) -> Unit)=LinearLayout(host).apply {
        orientation=LinearLayout.VERTICAL;background=shape();setPadding(dp(16),dp(14),dp(16),dp(16))
        layoutParams=LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(16) }
        if(options!=null) addView(LinearLayout(host).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(text("Friend",13f,true),LinearLayout.LayoutParams(0,-2,1f))
            addView(options,LinearLayout.LayoutParams(dp(48),dp(48)))
        },LinearLayout.LayoutParams(-1,-2))
        addView(LinearLayout(host).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(text(profile.name,30f).apply { setPadding(0,0,dp(16),0) },LinearLayout.LayoutParams(0,-2,1f))
            addView(image(profile.avatarId,88,if(profile.avatarId==null) profile.name.take(1).uppercase() else "Profile picture",open,true)
                .apply { contentDescription="Profile picture for ${profile.name}" },LinearLayout.LayoutParams(dp(88),dp(88)))
            setPadding(0,0,0,dp(16))
        })
        addView(image(profile.bannerId,156,"No shared banner yet",open))
        if(profile.hidden) addView(text("PRIVATE PREVIEW · profile hidden from friends",12f,true))
        if(profile.tagline.isNotBlank()) addView(text(profile.tagline,18f))
        if(profile.location.isNotBlank()) addView(text(profile.location,13f,true))
        if(profile.bio.isNotBlank()) addView(text(profile.bio,16f))
        if(profile.legacy) addView(text("Older shared profile · its owner can update it to include their current pictures and details.",12f,true))
    }
    fun card(post: JSONObject,detail: Boolean,allowed: Set<String>,open: (String) -> Unit): LinearLayout {
        val kind=post.getString("kind");val document=RingCards.decode(post.getString("body"),kind)
        return LinearLayout(host).apply {
            orientation=LinearLayout.VERTICAL;background=shape();clipToOutline=true
            layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(14);bottomMargin=dp(10) }
            val refs=document?.let { RingCards.media(it) }.orEmpty().filter { it.optString("id") in allowed }
            val cover=refs.firstOrNull { it.optString("role") in listOf("cover","banner") }?.optString("id")
            if(document!=null) addView(image(cover,if(detail) 220 else if(kind=="car") 170 else 156,if(kind=="car") "YOUR BUILD" else "No cover image",open))
            addView(LinearLayout(host).apply {
                orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(12),dp(16),dp(14))
                if(!post.getBoolean("is_shared")) addView(text("HIDDEN · only you",12f,true))
                addView(text(post.getString("title"),if(detail) 27f else 23f))
                try {
                    if(document==null) {
                        addView(text(post.getString("body"),14f,true).apply { if(!detail) { maxLines=4;ellipsize=android.text.TextUtils.TruncateAt.END } })
                        addView(text("Older shared copy · owner can update it to include the current cover and full card.",12f,true))
                    } else when(kind) {
                        "trip" -> {
                            val t=RingCards.trip(document,post.getString("source_id"))
                            addView(text(StatsText.date(t),12f,true))
                            addView(text(if(t.activity=="walk") "WALK  ·  ${t.steps?.let { "$it steps" } ?: "Steps unavailable"}" else "CAR  ·  ${t.car.ifBlank { "Not specified" }}",13f,true))
                            addView(text("DURATION  ${StatsText.duration(t.durationMs)}     •     ${StatsText.distance(t.metres,imperial)}",14f))
                            addView(text("AVG  ${StatsText.speed(t.averageMps,imperial)}\nPEAK  ${StatsText.speed(t.peakMps,imperial)}",14f).apply { setTextColor(look.accentInk) })
                            addView(text("${document.getJSONObject("details").optInt("memory_count")} memories · ${if(t.notes.isBlank()) "No story yet" else "Notes saved"}${if(detail) "" else " · Tap to open"}",12f,true))
                            if(detail) {
                                addView(text("Your story",21f));addView(text(t.notes.ifBlank { "No story added." },16f))
                                addView(text("Measurements & recording details",21f))
                                addView(text(StatsText.detail(t,imperial).replace("Private on this device; no online post.","Shared read-only with accepted Ring friends."),14f,true))
                            }
                        }
                        "car" -> {
                            val c=RingCards.car(document,post.getString("source_id"))
                            if(detail) {
                                for((key,label) in GarageFields.labels) c.fields[key]?.takeIf { it.isNotBlank() }?.let {
                                    addView(text(label,12f,true).apply { setPadding(0,dp(18),0,dp(2)) });addView(text(it,16f))
                                }
                            } else {
                                val subtitle=listOfNotNull(c.fields["year"],c.fields["make"],c.fields["model"],c.fields["submodel"]).joinToString(" · ")
                                if(subtitle.isNotBlank()) addView(text(subtitle,14f,true))
                                c.fields["info"]?.let { addView(text(it,14f).apply { maxLines=3;ellipsize=android.text.TextUtils.TruncateAt.END }) }
                                val count=document.getJSONObject("details").optInt("memory_count")
                                if(count>0) addView(text("$count photos / videos",12f,true))
                            }
                        }
                        "profile" -> {
                            val d=document.getJSONObject("details")
                            refs.firstOrNull { it.optString("role")=="avatar" }?.let { addView(image(it.getString("id"),104,"Profile picture",open)) }
                            for((key,size) in listOf("tagline" to 17f,"location" to 13f,"bio" to 16f)) d.optString(key).takeIf { it.isNotBlank() }?.let { addView(text(it,size,key=="location")) }
                        }
                    }
                } catch (_: Exception) { addView(text("This shared card could not be displayed. Ask its owner to update it.",14f,true)) }
                if(detail) {
                    val memories=refs.filter { it.optString("role")=="memory" }
                    if(memories.isNotEmpty()) addView(text("Photos & videos",23f))
                    for(ref in memories) {
                        if(kind=="car" && ref.optString("mime")=="image/jpeg") addView(image(ref.getString("id"),184,"PHOTO",open))
                        addView(Button(host).apply {
                            text="Open ${ref.optString("label","memory")}";isAllCaps=false;setTextColor(look.accentText);backgroundTintList=android.content.res.ColorStateList.valueOf(look.accent)
                            setOnClickListener { open(ref.getString("id")) }
                        })
                    }
                }
            })
        }
    }
}
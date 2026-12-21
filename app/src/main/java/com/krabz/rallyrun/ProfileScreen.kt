package com.krabz.rallyrun

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import java.util.UUID

/** Local creative space. Blank fields stay invisible on the presented profile/car pages. */
class ProfileScreen(private val host: Activity, private val trips: () -> Unit,
    private val chooseMedia: (Int,String?) -> Unit, private val initialCar: String? = null
) : Dialog(host,android.R.style.Theme_Material_NoActionBar) {
    private val look get() = Appearance(host)
    private val store=PersonalStore(host)
    private val images=TripImages(host)
    private var editor: Dialog?=null
    private var confirmation: Dialog?=null
    private var vinDecoder: GarageVinDialog?=null
    private var ring: MyRingScreen?=null
    private fun dp(n: Int)=(host.resources.displayMetrics.density*n).toInt()
    private fun column()=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL }
    private fun text(value: String, size: Float=15f, muted: Boolean=false)=TextView(host).apply {
        text=value;textSize=size;setTextColor(if (muted) look.muted else look.text);typeface=look.font(size>=20)
        setPadding(0,dp(5),0,dp(5));setTextIsSelectable(true)
    }
    private fun shape(colour: Int, radius: Int=18)=GradientDrawable().apply {
        setColor(colour);cornerRadius=dp(radius).toFloat();setStroke(dp(1),look.border)
    }
    private fun button(value: String, action: () -> Unit)=Button(host).apply {
        text=value;isAllCaps=false;textSize=14f;setTextColor(look.accentText)
        backgroundTintList=android.content.res.ColorStateList.valueOf(look.accent)
        setOnClickListener { action() }
    }
    private fun page(title: String, back: () -> Unit)=column().apply {
        background=look.backdrop()
        setOnApplyWindowInsetsListener { v,i -> v.setPadding(dp(16)+i.systemWindowInsetLeft,dp(8)+i.systemWindowInsetTop,dp(16)+i.systemWindowInsetRight,dp(8)+i.systemWindowInsetBottom);i }
        addView(LinearLayout(host).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(text(title,24f),LinearLayout.LayoutParams(0,-2,1f))
            addView(button("Back",back),LinearLayout.LayoutParams(dp(76),dp(48)))
        })
    }
    private fun display(root: LinearLayout, body: View) {
        root.addView(ScrollView(host).apply { isFillViewport=true;addView(body) },LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root);window?.setLayout(-1,-1);root.requestApplyInsets()
    }
    private fun safely(action: () -> Unit): Boolean = try { action();true }
        catch (e: Exception) { Toast.makeText(host,e.message ?: "Couldn't save. Existing data was kept.",Toast.LENGTH_LONG).show();false }
    private fun state(): PersonalState? = try { store.read() } catch (_: Exception) {
        val root=page("Profile & garage") { dismiss() }
        root.addView(text("Your profile/garage couldn't be read. Existing data was left untouched. No empty replacement was saved."))
        setContentView(root);null
    }
    override fun onCreate(state: Bundle?) { super.onCreate(state);mediaUpdated(initialCar) }
    fun mediaUpdated(carId: String?) {
        editor?.dismiss()
        if (carId == null) profile() else car(carId)
    }
    private fun picture(uri: String, label: String, height: Int, video: Boolean=false)=FrameLayout(host).apply {
        background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(look.secondary,look.background,look.button)).apply { cornerRadius=dp(18).toFloat() }
        clipToOutline=true
        addView(text(label,21f,true).apply { gravity=Gravity.CENTER;setTextIsSelectable(false) },FrameLayout.LayoutParams(-1,-1))
        addView(ImageView(host).apply { scaleType=ImageView.ScaleType.CENTER_CROP;contentDescription=label;images.load(this,uri,video) },FrameLayout.LayoutParams(-1,-1))
        if (video) addView(text("▶",30f).apply { gravity=Gravity.CENTER;setTextColor(Color.WHITE);setShadowLayer(4f,1f,1f,Color.BLACK);setTextIsSelectable(false) },FrameLayout.LayoutParams(-1,-1))
        layoutParams=LinearLayout.LayoutParams(-1,dp(height))
    }
    private fun profile() {
        val s=state() ?: return;val p=s.profile
        val root=page("Profile") { dismiss() };val body=column()
        body.addView(text("YOUR SPACE  /  ON THIS PHONE",11f,true).apply { letterSpacing=.12f })
        body.addView(FrameLayout(host).apply {
            addView(picture(p.banner,"Your canvas",174),FrameLayout.LayoutParams(-1,dp(174)))
            addView(FrameLayout(host).apply {
                background=shape(look.surface,60);clipToOutline=true;setPadding(dp(4),dp(4),dp(4),dp(4))
                addView(text(p.name.take(1).uppercase().ifBlank { "+" },32f).apply { gravity=Gravity.CENTER;setTextIsSelectable(false) },FrameLayout.LayoutParams(-1,-1))
                addView(ImageView(host).apply { scaleType=ImageView.ScaleType.CENTER_CROP;contentDescription="Profile picture";images.load(this,p.avatar) },FrameLayout.LayoutParams(-1,-1))
            },FrameLayout.LayoutParams(dp(104),dp(104),Gravity.BOTTOM or Gravity.START).apply { leftMargin=dp(18);bottomMargin=dp(2) })
        },LinearLayout.LayoutParams(-1,dp(228)))
        if (p.name.isNotBlank()) body.addView(text(p.name,29f))
        if (p.tagline.isNotBlank()) body.addView(text(p.tagline,17f))
        if (p.location.isNotBlank()) body.addView(text(p.location,13f,true))
        if (p.bio.isNotBlank()) body.addView(text(p.bio,16f))
        if (p.name.isBlank() && p.tagline.isBlank() && p.bio.isBlank()) {
            body.addView(text("Make it yours.",27f))
            body.addView(text("A nickname, a photo, a story—or keep it simple. You choose what belongs here.",15f,true))
        }
        body.addView(button("Edit profile · photos & info") { editProfile() })
        body.addView(button("Ring setup · account, nickname & invite code") { ring?.dismiss();ring=MyRingScreen(host,true).also { it.show() } })
        body.addView(text("Your collection",22f))
        body.addView(button("Trips  →  Your roadbook") { trips() })
        body.addView(button("Garage  →  ${s.cars.size} ${if (s.cars.size==1) "car" else "cars"}") { garage() })
        body.addView(button("Sh!tbox Shed  →  Private diagnostics") { host.startActivity(Intent(host,ShedActivity::class.java)) })
        body.addView(text("These are your local originals. Friends on the map lets you share a selected full profile/car/trip card, including its displayed details, cover and supported linked photos/MP4s, after a preview and confirmation. Signing in alone uploads nothing. Shared copies do not auto-sync; choose Update shared card after local edits.",12f,true))
        display(root,body)
    }
    private fun garage() {
        pauseRingMedia()
        val s=state() ?: return
        val root=page("Garage") { profile() };val body=column()
        body.addView(text("YOUR CARS. YOUR WAY.",12f,true).apply { letterSpacing=.1f })
        body.addView(text("Daily. Project. Pride & joy.",27f))
        body.addView(text("Name it, tell its story, show your build. Every detail is optional; blank fields stay off the car's page.",14f,true))
        body.addView(button("+ Add a car") { editCar(null) })
        if (s.cars.isEmpty()) body.addView(text("An empty garage is a blank canvas. Add as little or as much as you like.",17f,true))
        val list=ListView(host).apply { divider=null;dividerHeight=dp(14);clipToPadding=false;setPadding(0,0,0,dp(20)) }
        list.addHeaderView(body,null,false)
        list.adapter=object : ArrayAdapter<GarageCar>(host,android.R.layout.simple_list_item_1,s.cars) {
            override fun getView(position: Int, old: View?, parent: android.view.ViewGroup): View {
                val c=getItem(position)!!
                return column().apply {
                    background=shape(look.surface);setPadding(dp(12),dp(12),dp(12),dp(12))
                    addView(picture(c.cover,"YOUR BUILD",170));addView(text(c.title,24f))
                    val subtitle=listOfNotNull(c.fields["year"],c.fields["make"],c.fields["model"],c.fields["submodel"]).joinToString(" · ")
                    if (subtitle.isNotBlank()) addView(text(subtitle,14f,true))
                    c.fields["info"]?.let { addView(text(it,14f).apply { maxLines=3;ellipsize=android.text.TextUtils.TruncateAt.END }) }
                    if (c.memories.isNotEmpty()) addView(text("${c.memories.size} photos / videos",12f,true))
                    addView(button("Open ${c.title}") { car(c.id) })
                }
            }
        }
        root.addView(list,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root);window?.setLayout(-1,-1);root.requestApplyInsets()
    }
    fun pauseRingMedia() { ring?.dismiss();ring=null }
    private fun car(id: String) {
        val s=state() ?: return;val c=s.cars.firstOrNull { it.id==id } ?: run { garage();return }
        val root=page("Your car") { garage() };val body=column()
        body.addView(picture(c.cover,"YOUR BUILD",220));body.addView(text(c.title,30f))
        body.addView(button("Edit car · details, cover & media") { editCar(c) })
        body.addView(button("Decode VIN · review vehicle setup") { editCar(c,true) }.apply { tag="garage_decode_vin" })
        body.addView(button("Sh!tbox Shed · this car") { ShedStore(host).selectCar(c.id);host.startActivity(Intent(host,ShedActivity::class.java)) })
        for ((key,label) in GarageFields.labels) c.fields[key]?.takeIf { it.isNotBlank() }?.let { value ->
            body.addView(text(label,12f,true).apply { setPadding(0,dp(18),0,dp(2)) });body.addView(text(value,16f))
        }
        if (c.memories.isNotEmpty()) {
            body.addView(text("Photos & videos",23f))
            body.addView(text("Tap to open the linked original. Files aren't copied into RallyRun.",12f,true))
            for (m in c.memories) {
                body.addView(picture(m.uri,if (m.mime.startsWith("video/")) "VIDEO" else "PHOTO",184,m.mime.startsWith("video/")).apply {
                    isFocusable=true;contentDescription="Open ${m.name}";setOnClickListener { openMedia(m) }
                },LinearLayout.LayoutParams(-1,dp(184)).apply { topMargin=dp(12) })
                body.addView(button("${if (m.mime.startsWith("video/")) "▶" else "▧"}  ${m.name}") { openMedia(m) })
            }
        }
        if (c.fields.isEmpty() && c.memories.isEmpty()) body.addView(text("No spec sheet needed. Add a story or some photos whenever you feel like it.",15f,true))
        body.addView(button("Delete car…") {
            confirmation=DeleteCollectionItem.show(host,"car",c.id,c.title,
                { store.removeCar(c.id) },{ editor?.dismiss();pauseRingMedia();garage() })
        })
        display(root,body)
    }
    private fun openMedia(m: TripMemory) {
        try { host.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(m.uri),m.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
        catch (_: Exception) { Toast.makeText(host,"This linked file is unavailable, or no viewer is installed. Its original wasn't changed.",Toast.LENGTH_LONG).show() }
    }
    private fun field(body: LinearLayout,label: String,value: String,max: Int,multiline: Boolean=false): EditText {
        body.addView(text(label,13f,true))
        return EditText(host).apply {
            setText(value);hint="Optional";setTextColor(look.text);setHintTextColor(look.muted);isSingleLine=!multiline
            if (multiline) { minLines=4;gravity=Gravity.TOP;inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
            filters=arrayOf(android.text.InputFilter.LengthFilter(max));body.addView(this,LinearLayout.LayoutParams(-1,-2))
        }
    }
    private fun editDialog(title: String, setup: (LinearLayout,Dialog) -> Unit) {
        editor?.dismiss();val dialog=Dialog(host,android.R.style.Theme_Material_NoActionBar);editor=dialog
        dialog.setOnDismissListener { vinDecoder?.dismiss();vinDecoder=null }
        val root=page(title) { dialog.dismiss() };val body=column()
        setup(body,dialog)
        root.addView(ScrollView(host).apply { addView(body) },LinearLayout.LayoutParams(-1,0,1f))
        dialog.setContentView(root);dialog.show();dialog.window?.setLayout(-1,-1);root.requestApplyInsets()
    }
    private fun confirmUnlink(message: String, action: () -> Unit) {
        confirmation=AlertDialog.Builder(host).setTitle("Remove this link?")
            .setMessage("$message\n\nOnly the app's reference is removed. The original file is NOT deleted.")
            .setNegativeButton("Cancel",null).setPositiveButton("Remove link") { _,_ -> action() }.show()
    }
    private fun editProfile() {
        val p=state()?.profile ?: return
        editDialog("Edit profile") { body,dialog ->
            body.addView(text("Every field is optional. Only what you fill in appears on your profile.",14f,true))
            val name=field(body,"Name / nickname",p.name,120)
            val tagline=field(body,"Tagline",p.tagline,240)
            val location=field(body,"Location (whatever you want to show)",p.location,240)
            val bio=field(body,"About you",p.bio,16000,true)
            fun save()=safely { store.profile { it.copy(name=name.text.toString(),tagline=tagline.text.toString(),location=location.text.toString(),bio=bio.text.toString()) } }
            body.addView(text("Save changes—or choose a picture to save your text before opening the picker. Back closes without saving unsaved text.",12f,true))
            body.addView(button("Save profile") { if (save()) { dialog.dismiss();profile() } })
            body.addView(button("Choose / replace profile picture") { if (save()) { dialog.dismiss();chooseMedia(PersonalMedia.AVATAR,null) } })
            body.addView(button("Choose / replace banner picture") { if (save()) { dialog.dismiss();chooseMedia(PersonalMedia.BANNER,null) } })
            if (p.avatar.isNotBlank()) body.addView(button("Remove profile picture link…") {
                confirmUnlink("Remove your profile picture?") { if (save() && safely { store.profile { it.copy(avatar="") } }) { dialog.dismiss();profile() } }
            })
            if (p.banner.isNotBlank()) body.addView(button("Remove banner link…") {
                confirmUnlink("Remove your banner?") { if (save() && safely { store.profile { it.copy(banner="") } }) { dialog.dismiss();profile() } }
            })
        }
    }
    private fun editCar(original: GarageCar?,decodeVin:Boolean=false) {
        val draft=original ?: GarageCar(UUID.randomUUID().toString());var saved=original != null
        editDialog(if (saved) "Edit car" else "Add a car") { body,dialog ->
            body.addView(text("Nothing is required—not a VIN, a year, or even a formal model name. Blank fields won't appear on the car's page.",15f,true))
            val name=field(body,"Car name / nickname (e.g. vx commy)",draft.name,120)
            // Story and mods are first so a simple entry doesn't need to scroll past a spec sheet.
            val inputs=linkedMapOf<String,EditText>()
            for (key in listOf("info","mods")) inputs[key]=field(body,GarageFields.labels.getValue(key),draft.fields[key].orEmpty(),GarageFields.limit(key),true)
            fun save(): Boolean = safely {
                val fields=inputs.mapValues { it.value.text.toString() }
                if (!saved) { store.add(draft.copy(name=name.text.toString(),fields=fields));saved=true }
                else store.car(draft.id) { it.copy(name=name.text.toString(),fields=fields) }
            }
            body.addView(button("Save car") { if (save()) { dialog.dismiss();car(draft.id) } })
            body.addView(button("Choose / replace cover image") { if (save()) { dialog.dismiss();chooseMedia(PersonalMedia.CAR_COVER,draft.id) } })
            body.addView(button("Link photos / videos · ${draft.memories.size}/${PersonalEdits.MAX_MEDIA}") { if (save()) { dialog.dismiss();chooseMedia(PersonalMedia.CAR_MEMORIES,draft.id) } })
            body.addView(text("Text saves before opening the picker. Original media is linked, not copied or deleted. Back closes without saving unsaved text.",12f,true))
            val extras=column().apply { visibility=View.GONE }
            fun openDecoder() {
                vinDecoder?.dismiss()
                vinDecoder=GarageVinDialog(host,inputs.mapValues { it.value.text.toString() }) { reviewed ->
                    reviewed.forEach { (key,value) -> inputs[key]?.setText(value) }
                    extras.visibility=View.VISIBLE
                    Toast.makeText(host,"Selected details applied to this draft. Review, then Save car details.",Toast.LENGTH_LONG).show()
                }.apply { show() }
            }
            body.addView(button("Decode VIN · review before autofill") { openDecoder() })
            body.addView(button("Optional spec sheet · show / hide") { extras.visibility=if (extras.visibility==View.VISIBLE) View.GONE else View.VISIBLE })
            for ((key,label) in GarageFields.labels) if (key !in listOf("info","mods")) inputs[key]=field(extras,label,draft.fields[key].orEmpty(),GarageFields.limit(key))
            extras.addView(button("Save car details") { if (save()) { dialog.dismiss();car(draft.id) } })
            body.addView(extras)
            if(decodeVin) body.post { if(dialog.isShowing) openDecoder() }
            if (draft.cover.isNotBlank()) body.addView(button("Remove cover link…") {
                confirmUnlink("Remove this car's cover?") { if (save() && safely { store.car(draft.id) { it.copy(cover="") } }) { dialog.dismiss();car(draft.id) } }
            })
            for (m in draft.memories) body.addView(button("Remove media link: ${m.name}") {
                confirmUnlink("Unlink ${m.name} from this car?") { if (save() && safely { store.car(draft.id) { it.copy(memories=it.memories.filter { item -> item.uri!=m.uri }) } }) { dialog.dismiss();car(draft.id) } }
            })
        }
    }
    override fun dismiss() { vinDecoder?.dismiss();ring?.dismiss();confirmation?.dismiss();editor?.dismiss();images.close();super.dismiss() }
}
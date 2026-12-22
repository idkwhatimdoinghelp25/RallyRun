package com.krabz.rallyrun

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/** Parked-only, local diagnostic workspace. No cloud/model/scanner calls and no social publication path. */
class ShedActivity: Activity() {
    private val look get()=Appearance(this)
    private val store by lazy { ShedStore(this) }
    private val personal by lazy { PersonalStore(this) }
    private val sessionStore by lazy { ShedSessionStore(this) }
    private val packRoot get()=File(noBackupFilesDir,"shed-packs")
    private val worker=Executors.newSingleThreadExecutor()
    private lateinit var catalog: JSONObject
    private lateinit var diagnosticSources:ShedDiagnosticSources
    private val codeIndexes=mutableMapOf<String,ShedCodeIndex>()
    private val manualRegisters=mutableMapOf<String,ShedManualRegister>()
    private val engineScopes=mutableMapOf<String,ShedEngineScope>()
    private val manualSearchIndexes=mutableMapOf<String,ShedManualSearch>()
    private var manualQuery=""
    private var resultOffset=0
    private var selected: String?=null
    private var input=""
    private var screen="home"
    private var lastCode=""
    private var sessionId:String?=null
    private var pageView: ShedPageView?=null
    private var generation=0
    private var importing=false
    private var prompt: AlertDialog?=null
    private fun dp(n: Int)=(resources.displayMetrics.density*n).toInt()
    private fun column()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun text(value: String,size: Float=15f,muted: Boolean=false)=TextView(this).apply {
        text=value;textSize=size;setTextColor(if(muted) look.muted else look.text);typeface=look.font(size>=20)
        setPadding(0,dp(6),0,dp(6));setTextIsSelectable(true)
    }
    private fun button(value: String,action: ()->Unit)=Button(this).apply {
        text=value;isAllCaps=false;textSize=14f;minHeight=dp(48);setTextColor(look.accentText)
        backgroundTintList=android.content.res.ColorStateList.valueOf(look.accent)
        setOnClickListener { safely(action) }
    }
    private fun safely(action: ()->Unit) { try { action() } catch(e: Exception) { message(e.message ?: "Couldn't open this. Existing data was kept.") } }
    private fun message(value: String) { if(!isFinishing && !isDestroyed) Toast.makeText(this,value,Toast.LENGTH_LONG).show() }
    private fun root(title: String,back: ()->Unit): LinearLayout {
        generation++;pageView?.release();pageView=null
        return column().apply {
            background=look.backdrop()
            setOnApplyWindowInsetsListener { v,i -> v.setPadding(dp(16)+i.systemWindowInsetLeft,dp(8)+i.systemWindowInsetTop,dp(16)+i.systemWindowInsetRight,dp(8)+i.systemWindowInsetBottom);i }
            addView(LinearLayout(this@ShedActivity).apply {
                gravity=Gravity.CENTER_VERTICAL
                addView(text(title,23f),LinearLayout.LayoutParams(0,-2,1f))
                addView(button("Back",back),LinearLayout.LayoutParams(dp(78),-2))
            })
            val active=runCatching { activePack() }.getOrNull()
            if(active!=null && selected!=null) addView(text("${car()?.title.orEmpty().take(32)} · Holden ${active.model}\n"+
                (ShedEngineScope.title(active.model,engine(active)) ?: "Choose engine")+" · "+ShedSystemScope.title(system(active)),13f).apply {
                tag="shed_reference_strip";minHeight=dp(48);setPadding(dp(8),dp(6),dp(8),dp(6));setBackgroundColor(look.surface)
                setTextIsSelectable(false);isFocusable=true;isClickable=true;contentDescription="Selected reference. Tap to change engine or system. $text"
                setOnClickListener { safely { referencePicker() } }
            })
        }
    }
    private fun display(root: LinearLayout,body: LinearLayout) {
        root.addView(ScrollView(this).apply { isFillViewport=true;addView(body) },LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root);root.requestApplyInsets()
    }
    private fun car()=personal.read().cars.firstOrNull { it.id==selected }
    private fun details()=selected?.let { store.read(it) } ?: ShedDetails()
    private fun activePack()=ShedPackSelection.resolve(store.activePackId(),store.installedPacks())
    private fun system(active:ShedInstalledPack?=activePack())=active?.let { store.system(selected,it.model) } ?: ShedSystemScope.ALL
    private fun engine(active:ShedInstalledPack?=activePack()):String? = active?.let {
        if(it.legacy) ShedEngineScope.NA else store.engine(selected,it.model)
    }
    private fun engineScope(active:ShedInstalledPack?=activePack()):ShedEngineScope? {
        if(active==null || active.legacy) return null
        return engineScopes.getOrPut(active.id) {
            assets.open("shed/model-${active.model.lowercase(java.util.Locale.ROOT)}.json").bufferedReader()
                .use { ShedEngineScope(JSONObject(it.readText())) }
        }
    }
    private fun scopedEntries(register:ShedManualRegister,code:String)=register.entries(code).filter {
        engineScope()?.allows(it,engine())==true && ShedSystemScope.allows(system(),it)
    }
    private fun scopedPages(library:ShedCodeIndex,code:String)=library.pages(code).filter {
        engineScope()?.allows(it.document,engine())==true && engineScope()?.allowsSystem(it.document,system())==true
    }
    private fun hasV6Map()=ShedPackSelection.hasCodeMap(activePack()) && engine()==ShedEngineScope.NA && system() in listOf(ShedSystemScope.ALL,ShedSystemScope.POWERTRAIN)
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        try {
            val trip=TripStore(this).read()
            if(trip.active!=null || trip.pending!=null || WalkingService.running || WalkingStore(this).read()!=null) {
                message("Finish and review your drive/walk before using diagnostics while parked.");finish();return
            }
            catalog=assets.open("shed/catalog.json").bufferedReader().use { JSONObject(it.readText()) }
            val vx=assets.open("shed/model-vx.json").bufferedReader().use { JSONObject(it.readText()) }
            diagnosticSources=ShedDiagnosticSources(catalog,vx)
            selected=saved?.getString("car") ?: store.selectedCar();input=saved?.getString("codes").orEmpty()
            sessionId=saved?.getString("session_id")
            manualQuery=saved?.getString("manual_query").orEmpty()
            home()
        } catch(e: Exception) {
            val body=column();body.addView(text("Diagnostic data couldn't be read. Your Garage and private saved data were not replaced."))
            display(root("Sh!tbox Shed") { finish() },body)
        }
    }
    private fun home() {
        screen="home"
        val cars=personal.read().cars
        if(cars.none { it.id==selected }) selected=cars.firstOrNull()?.id
        val root=root("Sh!tbox Shed") { finish() };val body=column()
        body.addView(text("FACTORY SOURCES · YOUR EXISTING GARAGE",11f,true))
        body.addView(text("Use while parked, with the vehicle secured. A code is not a failed-part verdict. No live vehicle connection or automatic repair decisions.",14f,true))
        if(cars.isEmpty()) {
            body.addView(text("Add your car in Profile → Garage first. This feature reuses that car; it doesn't create a second garage."))
            body.addView(button("Browse model packs") { modelPacks() })
            body.addView(button("Return to RallyRun") { finish() });display(root,body);return
        }
        val names=cars.map { it.title }
        val spinner=Spinner(this).apply { adapter=ArrayAdapter(this@ShedActivity,android.R.layout.simple_spinner_dropdown_item,names);setSelection(cars.indexOfFirst { it.id==selected }.coerceAtLeast(0)) }
        body.addView(text("Garage car",13f,true));body.addView(spinner)
        spinner.onItemSelectedListener=object: AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?,view: View?,position: Int,id: Long) {
                if(selected!=cars[position].id) { selected=cars[position].id;store.selectCar(selected!!);input="";manualQuery="";sessionId=null;home() }
            }
        }
        val c=car()!!;val d=details();val fields=ShedRules.effective(c,d);val match=ShedRules.match(fields)
        val active=activePack()
        body.addView(text(c.title,24f));body.addView(text(when {
            active==null -> "Choose your active source pack below. Garage details do not choose or switch it."
            hasV6Map() && match=="candidate" -> "Selected pack has a candidate VX naturally aspirated V6 source-family match. Exact build/calibration remains unverified."
            engine(active)==null -> "Choose this car's engine under Model packs before looking up engine-specific codes. No engine is guessed from Garage text or a scanner menu."
            else -> "Selected reference: Holden ${active.model} · ${ShedEngineScope.title(active.model,engine(active))}. Other engine families are not used to fill missing entries. Check series, equipment and each chapter's conditions."
        },14f,true))
        if(!d.confirmed) body.addView(text("Vehicle applicability UNCONFIRMED. Scanner menu selection is not confirmation.",14f))
        val missing=ShedRules.missing(c,d)
        if(missing.isNotEmpty()) body.addView(text("Optional missing details: "+missing.joinToString { ShedRules.labels[it].orEmpty() }+". VIN is never required.",13f,true))
        body.addView(button("Private diagnostic details · add / review") { editDetails() })
        body.addView(text("These supplements, optional VIN, codes and observations stay on this phone. They are not copied into Garage sharing, Friends, cloud records or publication previews. Existing shares are unchanged. Don't paste private identifiers into shared stories/mods.",12f,true))
        body.addView(button("Model packs") { modelPacks() })
        body.addView(button("Saved diagnostic sessions · private") { savedSessions() }.apply { tag="shed_sessions" })
        if(active!=null) {
            body.addView(text("Engine: "+(ShedEngineScope.title(active.model,engine(active)) ?: "Choose an engine"),18f).apply { tag="active_engine_heading" })
            if(!active.legacy) body.addView(button("Choose / change engine") { modelPacks(active.model,true) }.apply { tag="shed_change_engine" })
            body.addView(button("Choose system · ${ShedSystemScope.title(system(active))}") { referencePicker() }.apply { tag="shed_change_system" })
        }
        body.addView(text("Active pack",17f))
        val installed=store.installedPacks()
        val packSpinner=Spinner(this).apply {
            tag="active_pack_selector"
            adapter=object:ArrayAdapter<String>(this@ShedActivity,android.R.layout.simple_spinner_dropdown_item,
                listOf("Select an installed pack…")+installed.map { it.title }) {
                override fun isEnabled(position:Int)=position>0
            }
            setSelection(installed.indexOfFirst { it.id==active?.id }.let { if(it<0) 0 else it+1 })
        }
        body.addView(packSpinner)
        packSpinner.onItemSelectedListener=object:AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent:AdapterView<*>?) {}
            override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long) {
                if(position>0 && installed[position-1].id!=store.activePackId()) safely {
                    store.selectActivePack(installed[position-1].id);sessionId=null;home()
                }
            }
        }
        body.addView(text(when {
            installed.isEmpty() -> "No packs installed. Download/import one under Model packs; existing imports are preserved."
            active==null -> "${installed.size} installed pack(s). Choose one; no other pack is substituted automatically."
            else -> "Using ${active.title}. Code descriptions come only from this selected manual pack. No outside definitions or another pack's coverage are substituted. Manual audit remains incomplete."
        },14f,true).apply { tag="active_pack_status" })
        body.addView(button("Manage installed packs / import") { packs() })
        body.addView(text("Search selected manuals",20f))
        body.addView(text("Factory-source page matches only—not generated answers or verified exact-part specifications. Check the original page's series, equipment and conditions.",13f,true))
        body.addView(EditText(this).apply {
            tag="manual_search_input";setText(manualQuery);hint="Radio harness wiring diagram · spark plug gap…"
            setTextColor(look.text);setHintTextColor(look.muted);minLines=2
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            filters=arrayOf(InputFilter.LengthFilter(180))
            addTextChangedListener(object:android.text.TextWatcher {
                override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
                override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { manualQuery=s.toString() }
                override fun afterTextChanged(s:android.text.Editable?) {}
            })
        })
        body.addView(button("Search manuals · pages & original diagrams") { manualSearchResults(0) }.apply { tag="manual_search_go" })
        if(active==null || active.legacy || engine(active)==null) body.addView(text("Search needs an installed full VT/VX/VY reference library and an explicit engine choice. No other pack or engine is substituted.",13f,true).apply { tag="manual_search_setup" })
        body.addView(text("Codes or pasted report text",16f))
        val entry=EditText(this).apply {
            tag="shed_codes";setText(input);hint="P0101, P0012, DTC 31…";setTextColor(look.text);setHintTextColor(look.muted)
            minLines=3;gravity=Gravity.TOP;inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            filters=arrayOf(InputFilter.LengthFilter(100000))
            addTextChangedListener(object: android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?,start: Int,count: Int,after: Int) {}
                override fun onTextChanged(s: CharSequence?,start: Int,before: Int,count: Int) { input=s.toString() }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        body.addView(entry,LinearLayout.LayoutParams(-1,-2))
        body.addView(button("Look up codes & factory sources") { resultOffset=0;results() }.apply { tag="shed_find_codes" })
        if(active!=null && !active.legacy && engine(active)!=null) body.addView(button("Browse selected-engine code register · audit incomplete") { manualRegister(0) }.apply { tag="manual_register_open" })
        body.addView(button("Import text report (.txt, .log, .csv)") { choose(82) })
        body.addView(text("This Android preview extracts code tokens from text only. PDF report text extraction, CTV decoding, live-reading assessment and automatic Yes/No branching are not implemented. The original factory PDF pages DO open below.",12f,true))
        body.addView(button("No code? Browse functional checks & sources") { sources() })
        display(root,body)
        if((missing.isNotEmpty() || !d.confirmed) && !store.prompted()) {
            store.markPrompted()
            prompt=AlertDialog.Builder(this).setTitle("Optional diagnostic setup")
                .setMessage("Your existing Garage car needs a few details before reliable pack matching. Add them privately, or skip and select a manual pack yourself. VIN is optional. Nothing will be shared automatically.")
                .setNegativeButton("Skip for now",null).setPositiveButton("Review private details") { _,_ -> safely { editDetails() } }.show()
        }
    }
    private fun manualSearchResults(offset:Int) {
        val active=activePack() ?: error("Select an installed full reference library first.")
        require(!active.legacy) { "Manual search needs the full model library, not the legacy VX preview." }
        val selectedEngine=engine(active) ?: error("Choose your engine under Model packs before searching manuals.")
        val selectedSystem=system(active);val query=manualQuery.trim()
        ShedManualSearchQuery.groups(query)
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(currentFocus?.windowToken,0)
        screen="manual_search";val root=root("Manual search") { home() };val body=column()
        body.addView(text(query,21f))
        body.addView(text("SOURCE-PAGE MATCHES · not verified answers. Selected manual copies only; no web, model-generated specifications or outside dictionary. Word expansion helps find pages, not establish applicability.",13f,true).apply { tag="manual_search_notice" })
        body.addView(text("Confirm the exact series, body, transmission, fuel system and fitted equipment on the original page. A wiring-library hit may be a connector/location page. Aftermarket parts need their own manufacturer's instructions; factory bolts are not aftermarket studs.",13f,true))
        val loading=text("Searching this selected library offline…");body.addView(loading);display(root,body)
        val token=generation
        worker.execute {
            val outcome=runCatching {
                val index=manualSearchIndexes.getOrPut(active.id) { ShedManualSearchAssets.load(this,active.model) }
                require(index.accepts(active))
                index to index.search(query,selectedEngine,selectedSystem)
            }
            runOnUiThread {
                if(token!=generation || isFinishing || isDestroyed) return@runOnUiThread
                if(activePack()!=active || engine(active)!=selectedEngine || system(active)!=selectedSystem) {
                    loading.text="Reference selection changed. Return and repeat the search.";return@runOnUiThread
                }
                outcome.fold({ (index,hits) ->
                    loading.text="${hits.size} candidate PDF pages · ${active.title}. Search uses extracted words and labelled wiring-directory metadata, not image OCR. Missing text/diagrams may not be found."
                    loading.tag="manual_search_count"
                    if(hits.isEmpty()) body.addView(text("Not established in this selected manual search. Try a shorter component name or review your engine/system. No other engine, model or outside specification is used.").apply { tag="manual_search_empty" })
                    for(hit in hits.drop(offset).take(10)) {
                        body.addView(text(hit.title.take(220),17f))
                        body.addView(text("${hit.group}\n${hit.source}\nPDF page ${hit.page} · "+(if(hit.contents) "contents/index reference" else if(hit.diagramDirectory) "original wiring-library page" else "text match")+" · applicability unconfirmed",12f,true))
                        body.addView(button("Open original PDF · page ${hit.page}") {
                            require(activePack()==active && engine(active)==selectedEngine && system(active)==selectedSystem) { "Selection changed. Repeat the search." }
                            index.requirePage(active,query,selectedEngine,selectedSystem,hit.document,hit.page)
                            startActivity(Intent(this,ShedModelActivity::class.java).putExtra("car_id",selected)
                                .putExtra("pack_model",active.model).putExtra("source_pack_id",active.id)
                                .putExtra("source_engine",selectedEngine).putExtra("source_system",selectedSystem)
                                .putExtra("source_kind","manual_search").putExtra("source_query",query)
                                .putExtra("source_document",hit.document).putExtra("source_page",hit.page)
                                .putExtra("diagnostic_session",currentSession()?.id))
                        }.apply { tag="search_page_${hit.document}_${hit.page}" })
                    }
                    if(hits.isNotEmpty()) body.addView(text("Pages ${offset+1}–${minOf(offset+10,hits.size)} of ${hits.size}"))
                    body.addView(button("Previous matches") { manualSearchResults(offset-10) }.apply { tag="manual_search_previous";isEnabled=offset>0 })
                    body.addView(button("Next matches") { manualSearchResults(offset+10) }.apply { tag="manual_search_next";isEnabled=offset+10<hits.size })
                    body.addView(button("Change search") { home() }.apply { tag="manual_search_edit" })
                },{ failure -> loading.text="Search unavailable: "+(failure.message ?: "Could not validate this library.")+" No substitute source was searched." })
            }
        }
    }
    private fun editDetails() {
        val c=car() ?: return;val d=details();val effective=ShedRules.effective(c,d)
        screen="edit";val root=root("Private · ${c.title}") { home() };val body=column()
        body.addView(text("Only this phone. Saving here does not edit the shared Garage spec sheet or republish anything. Fields are optional; blank supplements fall back to your existing Garage values.",14f,true))
        val entries=linkedMapOf<String,EditText>()
        for((key,label) in ShedRules.labels) {
            body.addView(text(label,13f,true))
            if(key=="series") body.addView(text("Enter the actual vehicle series; don't infer it from the scanner menu or change it to match a pack.",12f,true))
            if(key=="engine") body.addView(text("Examples: 3.8 V6 naturally aspirated / Ecotec L36. Supercharged V6 and V8 need different references.",12f,true))
            val entry=EditText(this).apply {
                setText(effective[key].orEmpty());hint="Optional";setTextColor(look.text);setHintTextColor(look.muted)
                isSingleLine=true;filters=arrayOf(InputFilter.LengthFilter(500))
                inputType=if(key=="vin") InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT
            }
            entries[key]=entry;body.addView(entry,LinearLayout.LayoutParams(-1,-2))
        }
        body.addView(CheckBox(this).apply { text="Show optional VIN on this screen";setTextColor(look.muted)
            setOnCheckedChangeListener { _,checked -> entries.getValue("vin").transformationMethod=if(checked) null else android.text.method.PasswordTransformationMethod.getInstance() } })
        val confirmed=CheckBox(this).apply { text="I checked the actual vehicle, engine and build—not just the scanner's selected menu.";setTextColor(look.text);isChecked=d.confirmed }
        body.addView(confirmed)
        body.addView(button("Save private details") {
            val fields=entries.mapValues { it.value.text.toString().trim() }.filter { (k,v) -> v.isNotBlank() && v!=c.fields[k] }
            val same=fields==d.fields
            store.write(c.id,d.copy(fields=fields,confirmed=confirmed.isChecked,pack=if(same) d.pack else ""));home()
        })
        body.addView(button("Skip · keep existing details") { home() });display(root,body)
    }
    private fun referencePicker() {
        val active=activePack() ?: error("Select an installed pack first.")
        val carId=selected ?: error("Select your Garage car first.")
        val previous=if(screen=="results") "results" else "home"
        screen="reference";val root=root("Vehicle & system") { if(previous=="results") results() else home() };val body=column()
        body.addView(text("The actual reporting module matters. Unknown? Keep All systems and read each entry's module context. No DTC prefix is used to guess a module.",14f,true))
        val selector=Spinner(this).apply {
            tag="shed_system_selector";adapter=ArrayAdapter(this@ShedActivity,android.R.layout.simple_spinner_dropdown_item,ShedSystemScope.choices.map { it.second })
            setSelection(ShedSystemScope.choices.indexOfFirst { it.first==system(active) })
        }
        body.addView(selector)
        body.addView(button("Apply system") {
            store.selectSystem(carId,active.model,ShedSystemScope.choices[selector.selectedItemPosition].first)
            if(previous=="results") results() else home()
        }.apply { tag="shed_system_apply" })
        if(!active.legacy) body.addView(button("Change engine / model reference") { modelPacks(active.model,true) })
        body.addView(text("This only filters references. It does not confirm fitted equipment, calibration, series or procedure applicability.",13f,true))
        display(root,body)
    }
    private fun currentSession():ShedSession? {
        val carId=selected ?: return null;val id=sessionId ?: return null;val active=activePack() ?: return null
        return sessionStore.get(carId,id)?.takeIf { it.packId==active.id && it.model==active.model && it.engine==engine(active) && it.system==system(active) }
    }
    private fun saveSession() {
        val carId=selected ?: error("Choose your Garage car first.")
        val active=activePack() ?: error("Select an installed reference first.")
        val chosen=engine(active) ?: error("Choose your engine before saving a diagnostic session.")
        val old=currentSession();screen="session_edit"
        val root=root("Private diagnostic session") { results() };val body=column()
        body.addView(text("Stored only on this phone. No automatic sharing, deletion or expiry. Changing reference family creates a new session instead of relabelling old bookmarks.",14f,true))
        val title=EditText(this).apply { tag="session_title";setText(old?.title ?: (ShedCodeQuery.codes(input).take(3).joinToString(", ").ifBlank { "Diagnostic notes" }));setTextColor(look.text);filters=arrayOf(InputFilter.LengthFilter(120));hint="Session name" }
        body.addView(text("Session name"));body.addView(title)
        body.addView(text("Symptoms & observations · private"))
        val notes=EditText(this).apply { tag="session_notes";setText(old?.observations.orEmpty());setTextColor(look.text);minLines=4;gravity=Gravity.TOP;inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE;filters=arrayOf(InputFilter.LengthFilter(12000)) }
        body.addView(notes)
        body.addView(text("Codes and selected vehicle/engine/system are saved with these notes. Bookmarks retain exact source identity and PDF page.",13f,true))
        body.addView(button(if(old==null) "Save new session" else "Save session changes") {
            require(activePack()==active && engine(active)==chosen) { "Reference changed. Reopen the session editor." }
            val now=maxOf(System.currentTimeMillis(),old?.created ?: 1L)
            val value=if(old!=null) old.copy(title=title.text.toString().trim(),codes=input,observations=notes.text.toString(),updated=now)
                else ShedSession(title=title.text.toString().trim(),model=active.model,packId=active.id,engine=chosen,system=system(active),codes=input,observations=notes.text.toString(),created=now)
            sessionStore.save(carId,value);sessionId=value.id
            message("Saved privately on this phone.");results()
        }.apply { tag="session_save" })
        body.addView(button("Cancel · keep saved sessions unchanged") { results() })
        display(root,body)
    }
    private fun savedSessions(offset:Int=0) {
        val carId=selected ?: error("Choose your Garage car first.")
        val sessions=sessionStore.read(carId).sortedByDescending { it.updated }
        screen="sessions";val root=root("Saved sessions · private") { home() };val body=column()
        body.addView(text("${car()?.title.orEmpty()} · ${sessions.size}/20 saved sessions. Only this phone; not part of Garage sharing or Ring.",14f,true))
        if(sessions.isEmpty()) body.addView(text("Look up codes, then choose Save diagnostic session to keep symptoms, notes and exact-page bookmarks."))
        for(value in sessions.drop(offset).take(5)) {
            body.addView(text(value.title,21f));body.addView(text("Holden ${value.model} · ${ShedEngineScope.title(value.model,value.engine)}\n${ShedSystemScope.title(value.system)} · ${value.bookmarks.size} bookmarks",13f,true))
            body.addView(button("Open session · ${value.title}") {
                val pack=ShedPackSelection.resolve(value.packId,store.installedPacks()) ?: error("This session's manual pack is not installed. Install that exact model; no other pack is substituted.")
                require(pack.model==value.model)
                store.selectEngine(carId,value.model,value.engine);store.selectSystem(carId,value.model,value.system);store.selectActivePack(value.packId)
                sessionId=value.id;input=value.codes;resultOffset=0;results()
            }.apply { tag="session_open_${value.id}" })
        }
        if(offset>0) body.addView(button("Previous sessions") { savedSessions(offset-5) })
        if(offset+5<sessions.size) body.addView(button("Next sessions") { savedSessions(offset+5) })
        display(root,body)
    }
    private fun bookmarks() {
        val value=currentSession() ?: error("Open or save a session for this reference first.")
        val active=activePack() ?: return
        screen="bookmarks";val root=root("Session bookmarks") { results() };val body=column()
        body.addView(text(value.title,21f));body.addView(text("Exact source pages, not instructions to perform a repair. Source identity and selection are checked again when opening. Bookmarks use the full-model PDF reader; legacy-preview PDFs are not supported.",13f,true))
        if(value.bookmarks.isEmpty()) body.addView(text("Open a factory PDF and tap Bookmark page to save its current page to this session."))
        for(mark in value.bookmarks) body.addView(button("${mark.label} · PDF ${mark.page}") {
            startActivity(Intent(this,ShedModelActivity::class.java).putExtra("car_id",selected)
                .putExtra("pack_model",active.model).putExtra("source_pack_id",active.id).putExtra("source_engine",engine(active))
                .putExtra("source_system",system(active)).putExtra("source_kind","bookmark").putExtra("source_document",mark.document)
                .putExtra("source_page",mark.page).putExtra("diagnostic_session",value.id).putExtra("bookmark_id",mark.id))
        }.apply { tag="bookmark_open_${mark.id}" })
        display(root,body)
    }
    private fun packs() {
        screen="packs";val root=root("Manual packs") { home() };val body=column()
        body.addView(button("Model packs") { modelPacks() })
        body.addView(text("Legacy VX diagnostic preview",21f));body.addView(text(catalog.getString("title")))
        body.addView(text("Partial V6 powertrain pack, not the full Holden library. Series II wiring is conditional. No ABS/BCM coverage is claimed. Later bulletins, calibration and cross-referenced chapters may be missing.",14f,true))
        body.addView(text("Import the original ~9 MB diagnostic-preview ZIP here. Full model libraries are under Model packs → manufacturer → model, with optional account-based downloads. No GitHub token or Forge credentials are stored in the app. Workshop PDFs are not in the public repository/APK.",14f,true))
        body.addView(button(if(importing) "Import in progress…" else "Choose offline manual-pack ZIP") { if(!importing) choose(81) })
        if(store.installedFolder()!=null) body.addView(button("Select legacy VX preview as active pack…") {
            val c=car() ?: return@button;val d=details();val matched=ShedRules.match(ShedRules.effective(c,d))=="candidate"
            AlertDialog.Builder(this).setTitle(if(matched) "Use candidate pack?" else "Reference-only selection")
                .setMessage(if(matched) "This is a source-family match, not verified exact applicability. Check build/calibration and every procedure's prerequisites." else "This pack does not match confirmed vehicle details. You may browse it only as an explicitly UNVERIFIED reference; it is not a procedure recommendation for your car.")
                .setNegativeButton("Cancel",null).setPositiveButton("Use as reference") { _,_ -> safely { store.selectActivePack(ShedRules.PACK);home() } }.show()
        })
        body.addView(text("The importer accepts only the nine exact indexed PDFs, checks their size and SHA-256, and never executes PDF links or launches. No arbitrary ZIP paths are extracted.",12f,true))
        display(root,body)
    }
    private fun modelPacks(model:String?=null,chooseEngine:Boolean=false) {
        startActivityForResult(Intent(this,ShedModelActivity::class.java).putExtra("car_id",selected).apply {
            if(model!=null) putExtra("pack_model",model)
            putExtra("choose_engine",chooseEngine)
            putExtra("diagnostic_session",currentSession()?.id)
        },83)
    }
    private fun choose(code: Int) {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE);type="*/*";putExtra(Intent.EXTRA_LOCAL_ONLY,true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        },code)
    }
    override fun onActivityResult(requestCode: Int,resultCode: Int,data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==83) { safely { if(screen=="results") results() else home() };return }
        val uri=data?.data ?: return
        if(resultCode!=RESULT_OK || requestCode !in listOf(81,82)) return
        if(requestCode==81) {
            if(importing) return;importing=true;message("Checking and importing the offline pack…")
            worker.execute {
                val result=runCatching {
                    val docs=catalog.getJSONObject("documents")
                    val expected=docs.keys().asSequence().map { id -> val d=docs.getJSONObject(id);ShedPackDocument(id,d.getLong("size"),d.getString("sha256")) }.toList()
                    val stream=contentResolver.openInputStream(uri) ?: error("Couldn't open that file.")
                    val output=stream.use { ShedPackImport.install(it,packRoot,expected) }
                    store.installed(output.name)
                }
                runOnUiThread { importing=false;if(!isFinishing && !isDestroyed) { result.fold({ message("Offline pack verified and installed.");safely { home() } },{ message(it.message ?: "Pack could not be installed. Previous selection was kept.") }) } }
            }
        } else {
            worker.execute {
                val result=runCatching {
                    val bytes=contentResolver.openInputStream(uri)?.use { stream ->
                        val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
                        while(true) { val n=stream.read(buffer);if(n<0) break;require(out.size()+n<=1048576) { "Choose a text report smaller than 1 MiB." };out.write(buffer,0,n) };out.toByteArray()
                    } ?: error("Couldn't read the text report.")
                    require(!bytes.take(5).toByteArray().contentEquals("%PDF-".toByteArray()) && !bytes.contains(0.toByte())) { "Use a UTF-8 text export. Android PDF-report extraction and CTV decoding are not implemented." }
                    val decoder=Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    ShedCodeQuery.codes(decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString()).joinToString("\n")
                }
                runOnUiThread { if(!isFinishing && !isDestroyed) result.fold({ input=it;safely { home() };if(it.isEmpty()) message("No supported code tokens found. This does not establish that the car has no faults.") },{ message(it.message ?: "Couldn't import this text report.") }) }
            }
        }
    }
    private fun selectedPack(): Boolean {
        if(activePack()==null) { message("Choose an installed Active pack first. Nothing was downloaded or replaced.");home();return false }
        return true
    }
    private fun sourceAvailable(doc:String):Boolean {
        val active=activePack() ?: return false
        if(!hasV6Map()) return false
        return active.legacy || (ShedPackSelection.canUseVxLibrary(active) && diagnosticSources.modelDocument(doc)!=null)
    }
    private fun sourceFile(doc:String):File {
        val active=activePack() ?: error("Choose an installed Active pack first.")
        return diagnosticSources.resolve(packRoot,active,doc)
    }
    private fun warning(body: LinearLayout) {
        val c=car() ?: return;val d=details()
        val active=activePack()
        body.addView(text("Active source: "+(active?.let { "Holden ${it.model} · "+(ShedEngineScope.title(it.model,engine(it)) ?: "engine not selected") } ?: "None"),13f,true).apply { tag="active_source_heading" })
        body.addView(text(if(hasV6Map() && d.confirmed && ShedRules.match(ShedRules.effective(c,d))=="candidate") "Candidate source family for ${c.title}. Exact calibration/bulletins remain unverified; read all precautions and conditions." else "REFERENCE ONLY · Check series, module and equipment. A code is not a failed-part verdict.",13f))
    }
    private fun codeIndex(active:ShedInstalledPack?):ShedCodeIndex? {
        if(active==null || active.legacy) return null
        return codeIndexes.getOrPut(active.id) {
            val model=active.model.lowercase(java.util.Locale.ROOT)
            val library=assets.open("shed/model-$model.json").bufferedReader().use { JSONObject(it.readText()) }
            val data=assets.open("shed/codes-$model.json").bufferedReader().use { JSONObject(it.readText()) }
            ShedCodeIndex(library,data).also { require(it.accepts(active)) }
        }
    }
    private fun results() {
        val active=activePack();val library=codeIndex(active)
        val register=manualRegister(active)
        screen="results";val root=root("Code lookup") { home() };val body=column();warning(body)
        val codes=ShedCodeQuery.codes(input)
        body.addView(text("MANUALS ONLY · Extracted source descriptions. Audit incomplete; not a validated repair path.",13f,true).apply { tag="manual_code_scope" })
        if(active!=null && engine(active)!=null) {
            body.addView(button(if(currentSession()==null) "Save diagnostic session · private" else "Session notes · ${currentSession()!!.title}") { saveSession() }.apply { tag="lookup_save_session" })
            if(currentSession()!=null) body.addView(button("Bookmarked manual pages · ${currentSession()!!.bookmarks.size}") { bookmarks() }.apply { tag="lookup_bookmarks" })
        }
        if(active!=null && !active.legacy) body.addView(button(if(engine(active)==null) "Choose engine to narrow results" else "Change engine") { modelPacks(active.model,true) }.apply { tag="lookup_change_engine" })
        val coverage=text(when {
            library!=null && register!=null -> "${active!!.title}: ${library.documentsScanned} PDFs / ${library.pagesScanned} pages text-indexed for mentions only. ${register.codes.size} extracted code/slot entries across ${register.entryCount} source contexts; ${register.tablePages} detected table pages. ${register.rowsWithoutHeading} extracted table rows have no matched heading. ${library.pagesScanned-library.textPages} pages lack substantial text. Table detection, context and procedure reconciliation still need review; these counts do not establish complete coverage. No other pack is substituted."
            active?.legacy==true -> "Legacy VX NA V6 preview: existing 61-code source map only. Select an installed full VT/VX/VY library for its wider page index; nothing switches automatically."
            else -> "No factory pack selected. Choose an installed Active pack for manual-derived descriptions. No outside meaning or substitute pack is supplied."
        },13f,true).apply { tag="pack_code_coverage" }
        val audit=column().apply { visibility=View.GONE;addView(coverage) }
        body.addView(CheckBox(this).apply { text="Library coverage & audit details";setTextColor(look.muted);minHeight=dp(48);setOnCheckedChangeListener { _,checked -> audit.visibility=if(checked) View.VISIBLE else View.GONE } })
        body.addView(audit)
        val procedures=catalog.getJSONObject("procedures")
        if(codes.isEmpty()) body.addView(text("No supported code tokens found. This is not a clean bill of health; use functional checks for symptoms without codes."))
        if(resultOffset !in codes.indices) resultOffset=0
        for(code in codes.drop(resultOffset).take(5)) {
            body.addView(text(code,24f))
            val entries=register?.let { scopedEntries(it,code) }.orEmpty()
            body.addView(text(if(entries.isEmpty()) "Not found in this selected manual register. Check the engine, reporting module and exact code." else
                entries.map { it.description }.distinct().take(6).joinToString("\n")).apply { tag="code_meaning_$code" })
            if(entries.isNotEmpty()) {
                body.addView(text("${entries.size} source ${if(entries.size==1) "entry" else "entries"} · selected engine / shared systems · check module",12f,true))
                body.addView(button(if(entries.size==1) "Open manual page" else "Open manual entries · ${entries.size}") {
                    val row=entries.singleOrNull()
                    if(row!=null) openManualPage(row.document,row.headingPages.firstOrNull() ?: row.tablePage)
                    else manualEntries(code,0)
                }.apply { tag="manual_entries_$code" })
            }
            val more=column().apply { visibility=View.GONE }
            body.addView(CheckBox(this).apply { text="Source details & text mentions";setTextColor(look.muted);minHeight=dp(48);tag="code_details_$code";setOnCheckedChangeListener { _,checked -> more.visibility=if(checked) View.VISIBLE else View.GONE } })
            if(entries.isNotEmpty()) more.addView(button("Source descriptions, contexts & exact pages") { manualEntries(code,0) })
            else more.addView(text("No entry was established for this vehicle/engine/system selection. This does not prove the code is invalid or that no fault exists. Another engine, module or outside dictionary is never used as a substitute.",13f,true))
            if(hasV6Map() && procedures.has(code)) {
                val p=procedures.getJSONObject(code)
                more.addView(button(if(p.getBoolean("reviewed")) "Reviewed V6 source links" else "V6 source links · repair links not reviewed") { procedure(code) }.apply { tag="reviewed_code_$code" })
            }
            val pages=library?.let { scopedPages(it,code) }.orEmpty()
            if(pages.isNotEmpty()) {
                more.addView(text("Factory text matches: ${pages.size} page(s) in ${pages.map { it.document }.distinct().size} selected-engine/shared chapter(s). Passing mentions are not diagnostic definitions or confirmed engine applicability.",14f,true).apply { tag="factory_matches_$code" })
                more.addView(button("Search text mentions · ${pages.size} pages") { codeSources(code,0) }.apply { tag="code_sources_$code" })
            } else more.addView(text(if(library!=null) "No exact $code text match found in the selected engine/shared reference chapters. This does not invalidate the code or mean no fault. Unknown chapter applicability is separate; no other engine or factory procedure link is substituted." else "No full-library page matches are available for this selection.",14f,true).apply { tag="factory_matches_$code" })
            body.addView(more)
        }
        if(codes.size>5) {
            body.addView(text("Codes ${resultOffset+1}–${minOf(resultOffset+5,codes.size)} of ${codes.size}. Up to 100 distinct entries are processed."))
            body.addView(button("Previous codes") { resultOffset=(resultOffset-5).coerceAtLeast(0);results() }.apply { isEnabled=resultOffset>0 })
            body.addView(button("Next codes") { resultOffset+=5;results() }.apply { isEnabled=resultOffset+5<codes.size })
        }
        if(register!=null && engine(active)!=null) body.addView(button("Browse selected-engine code register · audit incomplete") { manualRegister(0) }.apply { tag="manual_register_open" })
        if(active!=null) body.addView(button("Browse factory source chapters") { sources() })
        display(root,body)
    }
    private fun manualRegister(active:ShedInstalledPack?):ShedManualRegister? {
        if(active==null || active.legacy) return null
        return manualRegisters.getOrPut(active.id) {
            val model=active.model.lowercase(java.util.Locale.ROOT)
            val library=assets.open("shed/model-$model.json").bufferedReader().use { JSONObject(it.readText()) }
            val data=assets.open("shed/dtc-$model.json").bufferedReader().use { JSONObject(it.readText()) }
            ShedManualRegister(library,data)
        }
    }
    private fun manualRegister(offset:Int,tableIndex:Int?=null) {
        val register=manualRegister(activePack()) ?: error("Choose an installed full manual pack.")
        val table=tableIndex?.let { register.tables[it] }
        val sourceRows=table?.let { register.tableEntries(it).filter { row -> engineScope()?.allows(row,engine())==true && ShedSystemScope.allows(system(),row) } }
        val codes=sourceRows?.map { it.code } ?: register.codes.filter { scopedEntries(register,it).isNotEmpty() }
        require(offset==0 || offset in codes.indices)
        screen="manual_register";val root=root("Manual code register") { results() };val body=column();warning(body)
        body.addView(text("AUDIT INCOMPLETE · Source-table and heading extraction only. Missing entries, ambiguous context, grouped headings and procedure cross-references still need first-to-last review. A matched heading is not a reviewed procedure.",14f,true).apply { tag="manual_audit_status" })
        if(table!=null) body.addView(text("${table.context}\nPDF table page ${table.page} · ${codes.size} extracted rows in source order",14f))
        else body.addView(text("${codes.size} code/slot values in selected-engine / shared contexts. ${if(codes.isNotEmpty()) "First ${codes.first()} · last ${codes.last()}." else "No reconciled entries for this selection."} Other engines and unresolved row context are not substituted. Not an exhaustive manual inventory.",14f))
        body.addView(button("Browse detected tables in manual order") { manualTables(0) }.apply { tag="manual_tables_open" })
        for(i in offset until minOf(offset+5,codes.size)) {
            val code=codes[i]
            val rows=if(sourceRows!=null) listOf(sourceRows[i]) else scopedEntries(register,code)
            body.addView(text(code,23f))
            body.addView(text(rows.joinToString("\n") { "${it.description} · ${it.context}\n${it.contextWarning}" },14f).apply { tag="register_code_$code" })
            body.addView(button("$code · source entries & PDF pages") { manualEntries(code,0) })
        }
        body.addView(text("Entries ${if(codes.isEmpty()) 0 else offset+1}–${minOf(offset+5,codes.size)} of ${codes.size}").apply { tag="manual_register_position" })
        body.addView(button("First entries") { manualRegister(0,tableIndex) }.apply { isEnabled=offset>0;tag="manual_register_first" })
        body.addView(button("Previous entries") { manualRegister(offset-5,tableIndex) }.apply { isEnabled=offset>0;tag="manual_register_previous" })
        body.addView(button("Next entries") { manualRegister(offset+5,tableIndex) }.apply { isEnabled=offset+5<codes.size;tag="manual_register_next" })
        body.addView(button("Last entries") { manualRegister((codes.size-1)/5*5,tableIndex) }.apply { isEnabled=offset+5<codes.size;tag="manual_register_last" })
        display(root,body)
    }
    private fun manualTables(offset:Int) {
        val register=manualRegister(activePack()) ?: error("Choose an installed full manual pack.")
        val indices=register.tables.indices.filter { i -> register.tableEntries(register.tables[i]).any { engineScope()?.allows(it,engine())==true && ShedSystemScope.allows(system(),it) } }
        require(offset==0 || offset in indices.indices)
        screen="manual_tables";val root=root("Detected source tables") { manualRegister(0) };val body=column();warning(body)
        body.addView(text("AUDIT INCOMPLETE · ${indices.size} detected table pages with selected-engine/shared entries; not proof every manual table has been found. Original PDF tables can contain additional variants. Check the actual row and conditions.",14f,true))
        for(i in indices.drop(offset).take(6)) {
            val table=register.tables[i]
            body.addView(text("${table.context}\nPDF page ${table.page} · ${table.codes.size} extracted rows · ${table.codes.first()} to ${table.codes.last()}",14f))
            body.addView(button("Table ${i+1} · first-to-last rows") { manualRegister(0,i) }.apply { tag="manual_table_$i" })
            body.addView(button("Table ${i+1} · original PDF page ${table.page}") { openManualPage(table.document,table.page) })
        }
        body.addView(button("Previous tables") { manualTables(offset-6) }.apply { isEnabled=offset>0 })
        body.addView(button("Next tables") { manualTables(offset+6) }.apply { isEnabled=offset+6<indices.size })
        display(root,body)
    }
    private fun manualEntries(code:String,offset:Int) {
        val register=manualRegister(activePack()) ?: error("Choose an installed full manual pack.")
        val entries=scopedEntries(register,code);require(offset in entries.indices)
        screen="manual_entries";val root=root("$code · manual entries") { results() };val body=column();warning(body)
        body.addView(text("SOURCE EXTRACTION · pending review. Entries are not merged across engines/modules. Table slots marked Not Used remain Not Used. A heading match is not proof the complete procedure or every required cross-reference is present.",14f,true))
        for(row in entries.drop(offset).take(4)) {
            body.addView(text(row.description,20f));body.addView(text("${row.context}\n${row.group}\n${row.source}",13f,true))
            if(row.contextWarning.isNotBlank()) body.addView(text("UNRESOLVED CONTEXT: ${row.contextWarning}",14f))
            if(row.tablePage>0) body.addView(button("$code · source table · PDF page ${row.tablePage}") { openManualPage(row.document,row.tablePage) }.apply { tag="manual_page_${row.document}_${row.tablePage}" })
            body.addView(text(if(row.headingPages.isEmpty()) "UNRESOLVED: no matching explicit DTC heading extracted in this chapter. Read the source table; no procedure has been invented." else "Extracted heading pages below; not a reviewed repair path.",13f,true))
            for(page in row.headingPages) body.addView(button("$code · heading · PDF page $page") { openManualPage(row.document,page) }.apply { tag="manual_page_${row.document}_$page" })
        }
        body.addView(text("Source entries ${offset+1}–${minOf(offset+4,entries.size)} of ${entries.size}"))
        body.addView(button("Previous source entries") { manualEntries(code,offset-4) }.apply { isEnabled=offset>0 })
        body.addView(button("Next source entries") { manualEntries(code,offset+4) }.apply { isEnabled=offset+4<entries.size })
        display(root,body)
    }
    private fun openManualPage(document:String,page:Int) {
        val active=activePack() ?: error("Select the source pack again.")
        val register=manualRegister(active) ?: error("Select a full reference library.")
        register.requirePage(active,document,page)
        require(engineScope(active)?.allows(document,engine(active))==true) { "Engine selection changed; repeat the lookup." }
        startActivity(Intent(this,ShedModelActivity::class.java).putExtra("car_id",selected)
            .putExtra("pack_model",active.model).putExtra("source_pack_id",active.id)
            .putExtra("source_engine",engine(active))
            .putExtra("source_system",system(active)).putExtra("diagnostic_session",currentSession()?.id)
            .putExtra("source_kind","manual_entry").putExtra("source_document",document).putExtra("source_page",page))
    }
    private fun codeSources(code:String,offset:Int) {
        val active=activePack() ?: error("Select the source pack again.")
        val library=codeIndex(active) ?: error("Select a full reference library.")
        val pages=scopedPages(library,code)
        require(offset in pages.indices)
        screen="code_sources";val root=root("$code · source matches") { results() };val body=column();warning(body)
        body.addView(text("${pages.size} exact text matches · ${active.title}. DTC-labelled pages are ranked before passing mentions; index/contents pages rank last. None is automatically a reviewed repair procedure. Original PDF page numbers, not printed section numbers.",13f,true))
        for(hit in pages.drop(offset).take(12)) {
            body.addView(text("${hit.group}\n${hit.title.take(220)}\n${hit.source}",13f,true))
            body.addView(button("$code · PDF page ${hit.page} · "+if(hit.labelled) "DTC-labelled text" else "text mention") {
                library.requirePage(active,hit.document,hit.page)
                require(activePack()==active) { "Active pack changed; repeat the lookup." }
                startActivity(Intent(this,ShedModelActivity::class.java).putExtra("car_id",selected)
                    .putExtra("pack_model",active.model).putExtra("source_pack_id",active.id)
                    .putExtra("source_engine",engine(active))
                    .putExtra("source_system",system(active)).putExtra("diagnostic_session",currentSession()?.id)
                    .putExtra("source_document",hit.document).putExtra("source_page",hit.page))
            }.apply { tag="code_page_${hit.document}_${hit.page}" })
        }
        body.addView(text("Matches ${offset+1}–${minOf(offset+12,pages.size)} of ${pages.size}"))
        body.addView(button("Previous matches") { codeSources(code,offset-12) }.apply { isEnabled=offset>0;tag="code_matches_previous" })
        body.addView(button("Next matches") { codeSources(code,offset+12) }.apply { isEnabled=offset+12<pages.size;tag="code_matches_next" })
        display(root,body)
    }
    private fun procedure(code: String) {
        if(!hasV6Map()) { results();return }
        lastCode=code;screen="procedure";val root=root(code+" · factory sources") { results() };val body=column();warning(body)
        val p=catalog.getJSONObject("procedures").getJSONObject(code);body.addView(text(p.getString("title"),20f))
        body.addView(text("Follow the factory OBD starting sequence, conditions and test branches. This app does not select the next Yes/No branch or tell you to replace a part.",14f,true))
        val groups=p.getJSONArray("groups");val c=car()!!;val d=details();val fields=ShedRules.effective(c,d)
        for(i in 0 until groups.length()) {
            val group=groups.getJSONObject(i);val doc=group.getString("doc")
            if(doc=="wiring_vx2" && !(fields["series"].orEmpty().equals("VX Series II",true) && d.confirmed && ShedRules.match(fields)=="candidate")) continue
            val pages=group.getJSONArray("pages");val list=(0 until pages.length()).map { pages.getInt(it) }
            body.addView(button(group.getString("title")+" · "+list.joinToString(", ")) { viewer(doc,list,0,group.optString("note")) }.apply { isEnabled=sourceAvailable(doc) })
            if(!sourceAvailable(doc)) body.addView(text("This cross-referenced PDF is not in the selected pack. Re-downloading VX will not add it. The original legacy preview contains it; select that pack explicitly if installed. Nothing is borrowed from another pack.",12f,true))
            if(group.optString("note").isNotBlank()) body.addView(text(group.getString("note"),12f,true))
        }
        body.addView(text("Private observations · $code",17f))
        val notes=EditText(this).apply { setText(d.notes[code].orEmpty());setTextColor(look.text);minLines=3;gravity=Gravity.TOP;filters=arrayOf(InputFilter.LengthFilter(8000));inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE }
        body.addView(notes,LinearLayout.LayoutParams(-1,-2))
        body.addView(button("Save observations on this phone") { val latest=details();store.write(c.id,latest.copy(notes=latest.notes+(code to notes.text.toString())));message("Saved privately. No diagnosis or replacement decision was made.") })
        display(root,body)
    }
    private fun sources() {
        if(!selectedPack()) return
        val active=activePack() ?: return
        if(!active.legacy) { modelPacks(active.model);return }
        lastCode=""
        screen="sources";val root=root("Factory library") { home() };val body=column();warning(body)
        body.addView(button("No-code diagnosis & conditioned scan references") { viewer("diagnosis",listOf(24,25,26,27,28),0,"Typical scan values are not hard healthy thresholds. Operating conditions and vehicle applicability matter.") })
        val docs=catalog.getJSONObject("documents")
        for(id in docs.keys()) {
            val d=docs.getJSONObject(id)
            body.addView(button(d.getString("title")) { viewer(id,listOf(1),0,if(id=="wiring_vx2") "SERIES II ONLY. Browsing a source is not confirmation it applies to this car." else catalog.getString("notice")) }.apply { isEnabled=sourceAvailable(id) })
            if(!sourceAvailable(id)) body.addView(text("Not included in the selected pack. Select the legacy preview explicitly if installed; no other pack is used automatically.",12f,true))
        }
        display(root,body)
    }
    private fun viewer(doc: String,pages: List<Int>,index: Int,note: String) {
        val previous=if(screen=="viewer") if(lastCode.isNotBlank()) "procedure" else "sources" else screen
        screen="viewer";val root=root("Factory PDF · page ${pages[index]}") { if(previous=="procedure" && lastCode.isNotBlank()) procedure(lastCode) else sources() }
        val entry=catalog.getJSONObject("documents").getJSONObject(doc)
        root.addView(text(entry.getString("title"),13f,true))
        root.addView(text(note.ifBlank { "Read conditions, cross-references and precautions. Replacement is conditional." },12f,true).apply { maxLines=4;ellipsize=android.text.TextUtils.TruncateAt.END;setOnClickListener { AlertDialog.Builder(this@ShedActivity).setMessage(note).setPositiveButton("Close",null).show() } })
        val image=ShedPageView(this);pageView=image;root.addView(image,LinearLayout.LayoutParams(-1,0,1f))
        val controls=LinearLayout(this)
        fun control(title: String,action: ()->Unit) { controls.addView(button(title,action),LinearLayout.LayoutParams(0,dp(48),1f)) }
        control("−") { image.magnify(1/1.5f) };control("Fit") { image.fit() };control("+") { image.magnify(1.5f) }
        control("Page…") {
            val page=EditText(this).apply { inputType=InputType.TYPE_CLASS_NUMBER;hint="1–${entry.getInt("pages")}" }
            AlertDialog.Builder(this).setTitle("PDF page number").setView(page).setNegativeButton("Cancel",null).setPositiveButton("Open") { _,_ -> safely {
                val n=page.text.toString().toIntOrNull() ?: error("Enter a PDF page number.");require(n in 1..entry.getInt("pages"));viewer(doc,listOf(n),0,note)
            } }.show()
        }
        root.addView(controls)
        val nav=LinearLayout(this)
        nav.addView(button("← Previous") { if(index>0) viewer(doc,pages,index-1,note) else if(pages.size==1 && pages[0]>1) viewer(doc,listOf(pages[0]-1),0,note) }.apply { isEnabled=index>0 || pages.size==1 && pages[0]>1 },LinearLayout.LayoutParams(0,dp(48),1f))
        nav.addView(button("Next →") { if(index<pages.lastIndex) viewer(doc,pages,index+1,note) else if(pages.size==1 && pages[0]<entry.getInt("pages")) viewer(doc,listOf(pages[0]+1),0,note) }.apply { isEnabled=index<pages.lastIndex || pages.size==1 && pages[0]<entry.getInt("pages") },LinearLayout.LayoutParams(0,dp(48),1f))
        root.addView(nav);setContentView(root);root.requestApplyInsets();val token=generation
        worker.execute {
            val rendered=runCatching {
                val file=sourceFile(doc)
                ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { pdf ->
                    require(pages[index] in 1..pdf.pageCount)
                    pdf.openPage(pages[index]-1).use { page ->
                        val factor=minOf(2200f/page.width,3200f/page.height)
                        val bitmap=Bitmap.createBitmap((page.width*factor).toInt().coerceAtLeast(1),(page.height*factor).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE);page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);bitmap
                    }
                } }
            }
            runOnUiThread {
                rendered.fold({ bitmap -> if(token==generation && !isDestroyed && !isFinishing) image.replace(bitmap) else bitmap.recycle() },{ if(token==generation) message(it.message ?: "Couldn't render this factory page.") })
            }
        }
    }
    @Deprecated("Legacy Android navigation")
    override fun onBackPressed() { safely { when(screen) { "home" -> finish();"viewer" -> if(lastCode.isNotBlank()) procedure(lastCode) else sources();"procedure","code_sources","manual_entries","manual_register","session_edit","bookmarks" -> results();"manual_tables" -> manualRegister(0);else -> home() } } }
    override fun onSaveInstanceState(outState: Bundle) { outState.putString("car",selected);outState.putString("codes",input);outState.putString("session_id",sessionId);outState.putString("screen",screen);outState.putString("manual_query",manualQuery);super.onSaveInstanceState(outState) }
    override fun onDestroy() { generation++;prompt?.dismiss();pageView?.release();worker.shutdownNow();super.onDestroy() }
}
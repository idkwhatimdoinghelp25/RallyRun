package com.krabz.rallyrun

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.text.InputType
import android.view.Gravity
import android.widget.*
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/** Model-separated reference browser. Only an explicit download uses account/network access. */
class ShedModelActivity: Activity() {
    private val look get()=Appearance(this)
    private val store by lazy { ShedStore(this) }
    private val packRoot get()=File(noBackupFilesDir,"shed-packs")
    private val worker=Executors.newSingleThreadExecutor()
    private var manufacturer:String?=null
    private var model:String?=null
    private var index:JSONObject?=null
    private var group:Int?=null
    private var choosingEngine=false
    private var browsingEngine:String?=null
    private var showUnresolved=false
    private var offset=0
    private var showingPdf=false
    private var linkedSource=false
    private var viewingDocument:String?=null
    private var viewingPage=1
    private var generation=0
    private var importing=false
    private var operationProgress=ShedPackProgress(ShedPackPhase.ACCOUNT)
    private var progressView:ShedPackProgressView?=null
    @Volatile private var downloadCancelled=false
    @Volatile private var downloadActive=false
    private var pendingModel:String?=null
    private var pageView:ShedPageView?=null
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun column()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun text(value:String,size:Float=15f)=TextView(this).apply {
        text=value;textSize=size;setTextColor(look.text);typeface=look.font(size>=20)
        setPadding(0,dp(7),0,dp(7));setTextIsSelectable(true)
    }
    private fun message(value:String) { if(!isFinishing && !isDestroyed) Toast.makeText(this,value,Toast.LENGTH_LONG).show() }
    private fun safely(action:()->Unit) { try { action() } catch(e:Exception) { message(e.message ?: "Could not open this source. Nothing was replaced.") } }
    private fun button(value:String,action:()->Unit)=Button(this).apply {
        text=value;isAllCaps=false;minHeight=dp(48);setTextColor(look.accentText)
        backgroundTintList=android.content.res.ColorStateList.valueOf(look.accent)
        setOnClickListener { safely(action) }
    }
    private fun root(title:String,back:()->Unit):LinearLayout {
        generation++;pageView?.release();pageView=null
        progressView=null
        return column().apply {
            background=look.backdrop()
            setOnApplyWindowInsetsListener { v,i -> v.setPadding(dp(16)+i.systemWindowInsetLeft,dp(8)+i.systemWindowInsetTop,dp(16)+i.systemWindowInsetRight,dp(8)+i.systemWindowInsetBottom);i }
            addView(LinearLayout(this@ShedModelActivity).apply {
                gravity=Gravity.CENTER_VERTICAL
                addView(text(title,22f),LinearLayout.LayoutParams(0,-2,1f))
                addView(button("Back") { if(downloadActive) downloadCancelled=true;back() },LinearLayout.LayoutParams(dp(80),-2))
            })
            if(importing) {
                val status=ShedPackProgressView(this@ShedModelActivity).apply { update(operationProgress) }
                progressView=status;addView(status)
            }
            if(downloadActive) addView(button("Cancel private download") {
                downloadCancelled=true;message("Stopping download. Existing packs are unchanged; inactive staging files remain private.")
            })
        }
    }
    private fun display(root:LinearLayout,body:LinearLayout) {
        root.addView(ScrollView(this).apply { addView(body) },LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root);root.requestApplyInsets()
    }
    private fun reportProgress(value:ShedPackProgress) {
        runOnUiThread {
            if(importing && !isFinishing && !isDestroyed && !downloadCancelled) {
                operationProgress=value;progressView?.update(value)
            }
        }
    }
    private fun fields():Map<String,String> {
        val id=intent.getStringExtra("car_id") ?: return emptyMap()
        val car=PersonalStore(this).read().cars.firstOrNull { it.id==id } ?: return emptyMap()
        return ShedRules.effective(car,store.read(id))
    }
    private fun selectedEngine():String?=model?.let { store.engine(intent.getStringExtra("car_id"),it) } ?: browsingEngine
    private fun selectedSystem():String=model?.let { store.system(intent.getStringExtra("car_id"),it) } ?: ShedSystemScope.ALL
    override fun onCreate(saved:Bundle?) {
        super.onCreate(saved)
        val trip=TripStore(this).read()
        if(trip.active!=null || trip.pending!=null || WalkingService.running || WalkingStore(this).read()!=null) {
            message("Finish and review your drive/walk before browsing manuals while parked.");finish();return
        }
        pendingModel=saved?.getString("pending_model")
        safely {
            val initial=saved?.getString("model") ?: intent.getStringExtra("pack_model")
            val requested=if(saved!=null) saved.getString("viewer_document") else intent.getStringExtra("source_document")
            if(initial!=null) {
                manufacturer="holden";openModel(initial)
                if(requested==null && selectedEngine()!=null && !intent.getBooleanExtra("choose_engine",false) && saved?.getBoolean("engine_picker")!=true) library()
                if(requested!=null) {
                    val data=index!!;val docs=data.getJSONArray("documents")
                    val doc=(0 until docs.length()).map { docs.getJSONObject(it) }.singleOrNull { it.getString("id")==requested }
                        ?: error("This chapter is not in the selected model library.")
                    val sourceLink=saved?.getBoolean("linked_source") ?: intent.hasExtra("source_document")
                    if(sourceLink) {
                        val active=ShedPackSelection.resolve(store.activePackId(),store.installedPacks())
                            ?: error("Select the source pack again before opening this match.")
                        require(active.id==intent.getStringExtra("source_pack_id") && active.model==initial && !active.legacy)
                        require(active.folder==store.modelFolder(initial))
                        intent.getStringExtra("source_engine")?.let { engine ->
                            require(engine==store.engine(intent.getStringExtra("car_id"),initial)) { "Engine selection changed; repeat the lookup." }
                            require(ShedEngineScope(data).allows(requested,engine)) { "This chapter is not in the selected engine reference." }
                        }
                        intent.getStringExtra("source_system")?.let { system ->
                            require(system==selectedSystem() && ShedEngineScope(data).allowsSystem(requested,system)) { "System selection changed or this chapter belongs to another system. Repeat the lookup." }
                        }
                        require(requested==intent.getStringExtra("source_document"))
                        val kind=intent.getStringExtra("source_kind")
                        require(kind==null || kind=="manual_entry" || kind=="bookmark" || kind=="manual_search")
                        if(kind=="manual_search") {
                            requireNotNull(intent.getStringExtra("car_id"))
                            val engine=requireNotNull(intent.getStringExtra("source_engine"))
                            val system=requireNotNull(intent.getStringExtra("source_system"))
                            val query=requireNotNull(intent.getStringExtra("source_query"))
                            ShedManualSearchAssets.load(this,initial).requirePage(active,query,engine,system,requested,intent.getIntExtra("source_page",0))
                        } else if(kind=="bookmark") {
                            val carId=requireNotNull(intent.getStringExtra("car_id"))
                            val session=ShedSessionStore(this).get(carId,requireNotNull(intent.getStringExtra("diagnostic_session"))) ?: error("Saved session is unavailable; no substitute source was opened.")
                            val mark=session.bookmarks.singleOrNull { it.id==intent.getStringExtra("bookmark_id") } ?: error("Saved bookmark is unavailable.")
                            require(session.packId==active.id && session.model==initial && session.engine==selectedEngine() && session.system==selectedSystem())
                            require(mark.document==requested && mark.page==intent.getIntExtra("source_page",0) && mark.sha256==doc.getString("sha256")) { "Bookmarked source identity changed; original bookmark was kept." }
                            require(ShedEngineScope(data).allows(requested,session.engine) && ShedEngineScope(data).allowsSystem(requested,session.system))
                        } else {
                            val asset=if(kind=="manual_entry") "dtc" else "codes"
                            val codes=assets.open("shed/$asset-${initial.lowercase(java.util.Locale.ROOT)}.json").bufferedReader().use { JSONObject(it.readText()) }
                            if(kind=="manual_entry") ShedManualRegister(data,codes).requirePage(active,requested,intent.getIntExtra("source_page",0))
                            else ShedCodeIndex(data,codes).requirePage(active,requested,intent.getIntExtra("source_page",0))
                        }
                    }
                    require(store.modelFolder(initial)!=null) { "This source library is not installed." }
                    linkedSource=sourceLink
                    viewer(doc,if(saved!=null) saved.getInt("viewer_page",1) else intent.getIntExtra("source_page",0))
                }
            } else home()
        }
    }
    private fun home() {
        manufacturer=null;model=null;index=null;group=null;showingPdf=false;offset=0
        val root=root("Model packs") { finish() };val body=column()
        body.addView(text("Choose a manufacturer",24f))
        body.addView(text("Browse reference libraries by manufacturer, then model. Downloads are optional; installed packs remain available offline."))
        for(make in ShedPackCatalog.manufacturers) {
            val available=ShedPackCatalog.availableModels(make.id)
            body.addView(button(make.name) { manufacturerHome(make.id) }.apply {
                tag="pack_manufacturer_${make.id}"
                isEnabled=available.isNotEmpty()
                if(!isEnabled) alpha=0.55f
            })
            body.addView(text(if(available.isEmpty()) "Coming soon · no model packs available yet" else "${available.size} model packs available"))
        }
        display(root,body)
    }
    private fun manufacturerHome(id:String) {
        val make=ShedPackCatalog.manufacturer(id)
        manufacturer=id
        model=null;index=null;group=null;showingPdf=false;offset=0
        val root=root(make.name+" model packs") { home() };val body=column()
        val matched=ShedModelRules.model(fields())
        body.addView(text("Choose your model, then engine",24f))
        body.addView(text("Keep one installed library; choose N/A V6, supercharged V6 or your V8 family to narrow chapters and code lookup. Engine choices stay private on this phone."))
        body.addView(text(if(matched!=null) "Garage model: $matched. Matching is local; VIN is not needed or uploaded." else "No unambiguous model match. Review your private make/model/series details; no pack is guessed."))
        body.addView(text("These are factory-source reference libraries, not complete-coverage promises or automatic diagnosis. Check series, engine, body, transmission and each chapter's conditions. Use while parked."))
        for(value in make.models) {
            if(value !in ShedModelRules.available) {
                body.addView(text("${make.name} $value · Coming soon",20f))
                body.addView(text("A dedicated workshop-manual set is not available in the supplied library. Accessory/police references are not substituted."))
            } else {
                val catalog=readIndex(value);val installed=store.modelFolder(value)!=null
                body.addView(text("${make.name} $value"+if(value==matched) " · model match" else "",21f))
                val megabytes=catalog.getLong("archive_bytes")/1_000_000.0
                body.addView(text("${catalog.getJSONArray("documents").length()} source PDFs · ${String.format(java.util.Locale.ROOT,"%.1f",megabytes)} MB download · "+if(installed) "Installed" else "Not installed"))
                store.engine(intent.getStringExtra("car_id"),value)?.let { engine ->
                    body.addView(text("Selected: ${ShedEngineScope.title(value,engine)}",15f))
                }
                body.addView(button("$value · choose engine") {
                    if(ShedModelRules.compatible(fields(),value)) openModel(value)
                    else AlertDialog.Builder(this).setTitle("$value reference only")
                        .setMessage("This is not a model match for the selected Garage car. No vehicle-specific diagnosis is offered. Browse another model only as an explicitly unverified reference.")
                        .setNegativeButton("Cancel",null).setPositiveButton("Browse reference") { _,_ -> safely { openModel(value) } }.show()
                }.apply { tag="pack_model_$value" })
            }
        }
        body.addView(text("Your confirmed RallyRun sharing (Ring) account gives access to VT, VX and VY reference downloads when the delivery service is enabled. No separate pack approval is needed. Nothing downloads automatically. Manual ZIP import and installed chapters remain available offline. No repository token or manuals ship in the APK."))
        display(root,body)
    }
    private fun readIndex(value:String):JSONObject {
        ShedModelRules.requireAvailable(value)
        return assets.open("shed/model-${value.lowercase(java.util.Locale.ROOT)}.json").bufferedReader().use { JSONObject(it.readText()) }.also {
            require(it.getInt("schema_version")==1 && it.getString("model")==value && it.getString("status")=="reference")
        }
    }
    private fun openModel(value:String) {
        ShedPackCatalog.requireAvailable(manufacturer ?: "holden",value)
        manufacturer=manufacturer ?: "holden"
        if(model!=value) browsingEngine=null
        ShedModelRules.requireAvailable(value);model=value;index=readIndex(value);group=null;offset=0;enginePicker()
    }
    private fun enginePicker() {
        choosingEngine=true;showingPdf=false;linkedSource=false;viewingDocument=null;group=null;offset=0;showUnresolved=false
        val value=model ?: return
        val root=root("$value · engine choice") { manufacturerHome(manufacturer ?: "holden") };val body=column()
        body.addView(text("Which engine do you use?",24f))
        body.addView(text("Choose the actual engine, not a scanner menu. This narrows the reference family; series, transmission and equipment still need checking. No other engine is used to fill missing code entries."))
        val carId=intent.getStringExtra("car_id")
        val car=PersonalStore(this).read().cars.firstOrNull { it.id==carId }
        body.addView(text(if(car!=null) "Saved separately for ${car.title} · Holden $value. Garage and sharing details are not changed." else "Browsing only. Open Model packs from your selected Garage car in the Shed to save an engine choice."))
        val current=selectedEngine()
        for(choice in ShedEngineScope.choices(value)) {
            body.addView(button(choice.title+if(choice.id==current) " · selected" else "") {
                if(car!=null) {
                    store.selectEngine(car.id,value,choice.id)
                    if(store.modelFolder(value)!=null) store.selectActivePack(ShedPackSelection.modelId(value))
                } else browsingEngine=choice.id
                library()
            }.apply { tag="pack_engine_${choice.id}" })
        }
        body.addView(text("${if(store.modelFolder(value)!=null) "Library already installed. No download needed." else "Download or import the model library after choosing an engine."} Changing engine does not remove or replace any PDFs."))
        display(root,body)
    }
    private fun library() {
        if(selectedEngine()==null) { enginePicker();return }
        choosingEngine=false
        showingPdf=false;linkedSource=false;viewingDocument=null
        val value=model ?: return;val data=index ?: return
        val scope=ShedEngineScope(data);val engine=selectedEngine()
        val root=root("$value reference library") { if(group!=null) { group=null;offset=0;library() } else enginePicker() }
        val body=column()
        body.addView(text("Holden $value · ${ShedEngineScope.title(value,engine)}",21f).apply { tag="pack_engine_heading" })
        body.addView(text("System: ${ShedSystemScope.title(selectedSystem())}. Change it in the Shed's vehicle/system strip.",13f))
        body.addView(button("Change engine") { enginePicker() }.apply { tag="pack_change_engine" })
        body.addView(text("Showing this engine family and shared-system reference chapters. Shared chapters may contain other variants: check the actual subsection. Unknown chapter applicability is kept separate. Manual audit incomplete.",14f))
        body.addView(text(if(ShedModelRules.compatible(fields(),value)) "$value MODEL FAMILY ONLY. Exact variant applicability is unverified." else "OTHER MODEL — UNVERIFIED REFERENCE ONLY.",17f))
        body.addView(text(data.getString("notice")))
        val installed=store.modelFolder(value)!=null
        if(installed) body.addView(text("$value pack installed · chapters are available offline. You do not need to download it again for code lookup."))
        body.addView(button(if(importing) "Pack operation in progress…" else if(installed) "$value · download again…" else "$value · request private download") {
            if(!importing) {
                if(!RingClient(this).signedIn()) message("Sign in with your confirmed email under Profile → Ring setup and finish Ring setup first. Your sharing account is your pack access; local imports do not require sign-in.")
                else AlertDialog.Builder(this).setTitle("Download $value reference pack?")
                    .setMessage((if(installed) "This pack is already installed. Downloading it again will not change vehicle matching or add diagnostic coverage.\n\n" else "")+"Download about ${ShedDownloadRules.trusted(value).bytes/1_000_000} MB using your connection. Your confirmed sharing account and download limit are checked; no separate model approval, VIN, Garage details or diagnostics are required. The ZIP and every PDF must match this app's index before installation.\n\nKeep this screen open while parked. Leaving stops activation. A time-limited download link is used privately; installed offline copies cannot be recalled. Failed/interrupted staging files are retained privately and consume storage; no automatic deletion is performed.")
                    .setNegativeButton("Not now",null).setPositiveButton("Download") { _,_ -> safely { downloadModel(value) } }.show()
            }
        })
        body.addView(button(if(importing) "Import in progress…" else "$value · import verified model ZIP") {
            if(!importing) {
                pendingModel=value
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE);type="*/*";putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },91)
            }
        })
        if(store.modelFolder(value)==null) body.addView(text("Import this model's ZIP to open its chapters. Importing cannot activate another model's archive or replace the old VX diagnostic preview."))
        val groups=data.getJSONArray("groups")
        val rows=data.getJSONArray("documents")
        val allDocs=(0 until rows.length()).map { rows.getJSONObject(it) }
        val eligible=allDocs.filter { scope.allows(it.getString("id"),engine) && scope.allowsSystem(it.getString("id"),selectedSystem()) }
        if(group==null) {
            for(i in 0 until groups.length()) {
                val row=groups.getJSONObject(i)
                val count=eligible.count { it.getInt("group")==row.getInt("id") }
                body.addView(button(row.getString("title")+" · $count chapters") { group=row.getInt("id");offset=0;showUnresolved=false;library() }.apply { isEnabled=count>0 })
            }
            val unknown=allDocs.count { scope.unresolved(it.getString("id")) }
            if(unknown>0) body.addView(button("Unresolved chapter applicability · $unknown · reference only") { showUnresolved=true;group=-1;offset=0;library() })
        } else {
            body.addView(text(if(showUnresolved) "Unresolved applicability · not confirmed for your engine" else groups.getJSONObject(group!!).getString("title"),20f))
            val docs=if(showUnresolved) allDocs.filter { scope.unresolved(it.getString("id")) } else eligible.filter { it.getInt("group")==group }
            for(doc in docs.drop(offset).take(35)) {
                body.addView(button(doc.getString("source")+"\n"+doc.getString("title")) {
                    if(store.modelFolder(value)==null) message("Import the $value model ZIP first.") else viewer(doc,1)
                })
            }
            body.addView(text("Chapters ${if(docs.isEmpty()) 0 else offset+1}–${minOf(offset+35,docs.size)} of ${docs.size}. Original PDF index links are not executed; use this chapter list."))
            if(offset>0) body.addView(button("Previous chapters") { offset=(offset-35).coerceAtLeast(0);library() })
            if(offset+35<docs.size) body.addView(button("Next chapters") { offset+=35;library() })
        }
        display(root,body)
    }
    override fun onActivityResult(requestCode:Int,resultCode:Int,result:Intent?) {
        super.onActivityResult(requestCode,resultCode,result)
        if(requestCode!=91 || resultCode!=RESULT_OK || importing) return
        val uri=result?.data ?: return;val target=pendingModel ?: return
        importing=true;downloadCancelled=false
        operationProgress=ShedPackProgress(ShedPackPhase.INSTALL,0,readIndex(target).getJSONArray("documents").length().toLong())
        library()
        worker.execute {
            val outcome=runCatching {
                val rows=readIndex(target).getJSONArray("documents")
                val expected=(0 until rows.length()).map { rows.getJSONObject(it).let { d -> ShedPackDocument(d.getString("id"),d.getLong("size"),d.getString("sha256")) } }
                packRoot.mkdirs()
                require(packRoot.usableSpace>expected.sumOf { it.size }+20_000_000) { "Not enough phone storage for this model pack. Existing packs were kept." }
                val stream=contentResolver.openInputStream(uri) ?: error("Could not open this ZIP.")
                val directory=stream.use { ShedPackImport.install(it,packRoot,expected,progress={done,total ->
                    reportProgress(ShedPackProgress(ShedPackPhase.INSTALL,done.toLong(),total.toLong()))
                }) }
                check(!Thread.currentThread().isInterrupted) { "Installation stopped. Previous packs were kept." }
                reportProgress(ShedPackProgress(ShedPackPhase.ACTIVATE))
                store.installModel(target,directory.name)
                if(store.engine(intent.getStringExtra("car_id"),target)!=null) store.selectActivePack(ShedPackSelection.modelId(target))
            }
            runOnUiThread { importing=false;if(!isFinishing && !isDestroyed) {
                outcome.fold({ message("$target model pack verified and installed.");safely { openModel(target) } },{ message(it.message ?: "Model import failed; existing packs were kept.") })
            } }
        }
    }
    private fun downloadModel(value:String) {
        check(!importing)
        val trip=TripStore(this).read()
        check(trip.active==null && trip.pending==null && !WalkingService.running && WalkingStore(this).read()==null) { "Finish and review your drive/walk first." }
        importing=true;downloadActive=true;downloadCancelled=false
        operationProgress=ShedPackProgress(ShedPackPhase.ACCOUNT)
        library()
        worker.execute {
            val outcome=runCatching {
                val rows=readIndex(value).getJSONArray("documents")
                val expected=(0 until rows.length()).map { rows.getJSONObject(it).let { d -> ShedPackDocument(d.getString("id"),d.getLong("size"),d.getString("sha256")) } }
                val archive=ShedPackDownload(this).fetch(value,expected.sumOf { it.size },cancelled={ downloadCancelled },progress={ reportProgress(it) })
                check(!downloadCancelled) { "Download stopped. Previous packs were kept." }
                val directory=archive.inputStream().use { ShedPackImport.install(it,packRoot,expected,cancelled={ downloadCancelled },progress={done,total ->
                    reportProgress(ShedPackProgress(ShedPackPhase.INSTALL,done.toLong(),total.toLong()))
                }) }
                check(!downloadCancelled && !Thread.currentThread().isInterrupted) { "Installation stopped. Previous packs were kept." }
                reportProgress(ShedPackProgress(ShedPackPhase.ACTIVATE))
                store.installModel(value,directory.name)
                if(store.engine(intent.getStringExtra("car_id"),value)!=null) store.selectActivePack(ShedPackSelection.modelId(value))
            }
            runOnUiThread {
                importing=false;downloadActive=false
                if(!isFinishing && !isDestroyed) {
                    if(downloadCancelled) { message("Download stopped. Existing packs were kept.");safely { home() } }
                    else outcome.fold(
                        { message("$value verified and installed for offline reference.");safely { openModel(value) } },
                        { failure ->
                            safely { openModel(value) }
                            AlertDialog.Builder(this).setTitle("Download unavailable")
                                .setMessage(ShedDownloadRules.failureMessage(failure.message))
                                .setPositiveButton("OK",null).show()
                        })
                }
            }
        }
    }
    private fun viewer(doc:JSONObject,page:Int) {
        val value=model ?: return
        require(page in 1..doc.getInt("pages"));showingPdf=true
        viewingDocument=doc.getString("id");viewingPage=page
        val root=root("$value · page $page / ${doc.getInt("pages")}") { if(linkedSource) finish() else library() }
        root.tag="factory_pdf_${doc.getString("id")}_$page"
        root.addView(text("Holden $value · ${ShedEngineScope.title(value,selectedEngine()) ?: "engine unselected"}\n${ShedSystemScope.title(selectedSystem())}",12f).apply { tag="manual_reference_strip" })
        root.addView(text("REFERENCE ONLY · "+doc.getString("source"),12f))
        root.addView(text("Check this chapter's actual model, series, engine and equipment. A pack/model match is not procedure applicability.",12f))
        val carId=intent.getStringExtra("car_id");val sessionId=intent.getStringExtra("diagnostic_session")
        val bookmarkButton=button(if(sessionId==null) "Bookmark: save a diagnostic session first" else "Bookmark this PDF page") {
            require(carId!=null && sessionId!=null) { "Save a private session in code lookup, then reopen this manual page." }
            val sessions=ShedSessionStore(this);val session=sessions.get(carId,sessionId) ?: error("Saved session could not be read.")
            require(session.packId==ShedPackSelection.modelId(value) && session.engine==selectedEngine() && session.system==selectedSystem()) { "Session reference changed. No bookmark was added." }
            require(ShedEngineScope(index!!).allows(doc.getString("id"),session.engine) && ShedEngineScope(index!!).allowsSystem(doc.getString("id"),session.system)) { "This is not a confirmed-family chapter for the session. No bookmark was added." }
            require(page in 1..doc.getInt("pages") && store.modelFolder(value)!=null)
            val exists=session.bookmarks.any { it.document==doc.getString("id") && it.page==page && it.sha256==doc.getString("sha256") }
            if(!exists) sessions.save(carId,session.copy(updated=maxOf(System.currentTimeMillis(),session.created),bookmarks=session.bookmarks+
                ShedBookmark(document=doc.getString("id"),page=page,sha256=doc.getString("sha256"),label=doc.getString("title").take(100))))
            message(if(exists) "This page is already bookmarked in the session." else "Exact page bookmarked privately.")
        }.apply { tag="manual_bookmark_page";isEnabled=false }
        root.addView(bookmarkButton)
        val image=ShedPageView(this);pageView=image;root.addView(image,LinearLayout.LayoutParams(-1,0,1f))
        val controls=LinearLayout(this)
        fun control(label:String,action:()->Unit) { controls.addView(button(label,action),LinearLayout.LayoutParams(0,dp(48),1f)) }
        control("−") { image.magnify(1/1.5f) };control("Fit") { image.fit() };control("+") { image.magnify(1.5f) }
        control("Page…") {
            val entry=EditText(this).apply { inputType=InputType.TYPE_CLASS_NUMBER;hint="1–${doc.getInt("pages")}" }
            AlertDialog.Builder(this).setTitle("PDF page").setView(entry).setNegativeButton("Cancel",null)
                .setPositiveButton("Open") { _,_ -> safely { viewer(doc,entry.text.toString().toIntOrNull() ?: error("Enter a page number.")) } }.show()
        }
        root.addView(controls)
        val navigation=LinearLayout(this)
        navigation.addView(button("Previous") { viewer(doc,page-1) }.apply { isEnabled=page>1 },LinearLayout.LayoutParams(0,dp(48),1f))
        navigation.addView(button("Next") { viewer(doc,page+1) }.apply { isEnabled=page<doc.getInt("pages") },LinearLayout.LayoutParams(0,dp(48),1f))
        root.addView(navigation);setContentView(root);root.requestApplyInsets();val token=generation
        worker.execute {
            val rendered=runCatching {
                val file=ShedPackImport.resolve(packRoot,store.modelFolder(value),doc.getString("id"))
                ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { pdf ->
                    require(pdf.pageCount==doc.getInt("pages"))
                    pdf.openPage(page-1).use { source ->
                        val scale=minOf(2200f/source.width,3200f/source.height)
                        Bitmap.createBitmap((source.width*scale).toInt().coerceAtLeast(1),(source.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(Color.WHITE);source.render(it,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                } }
            }
            runOnUiThread { rendered.fold({ bitmap -> if(token==generation && !isFinishing && !isDestroyed) {
                image.replace(bitmap);bookmarkButton.isEnabled=sessionId!=null
            } else bitmap.recycle() },{ if(token==generation) message(it.message ?: "Could not render this page.") }) }
        }
    }
    @Deprecated("Legacy Android navigation")
    override fun onBackPressed() { if(downloadActive) downloadCancelled=true;safely { when { showingPdf && linkedSource -> finish();showingPdf -> library();group!=null -> { group=null;offset=0;library() };model!=null && !choosingEngine -> enginePicker();model!=null -> manufacturerHome(manufacturer ?: "holden");manufacturer!=null -> home();else -> finish() } } }
    override fun onSaveInstanceState(saved:Bundle) {
        saved.putString("pending_model",pendingModel);saved.putString("model",model)
        saved.putBoolean("engine_picker",choosingEngine)
        saved.putString("viewer_document",viewingDocument);saved.putInt("viewer_page",viewingPage)
        saved.putBoolean("linked_source",linkedSource);super.onSaveInstanceState(saved)
    }
    override fun onPause() { if(downloadActive) downloadCancelled=true;super.onPause() }
    override fun onDestroy() { generation++;pageView?.release();worker.shutdownNow();super.onDestroy() }
}
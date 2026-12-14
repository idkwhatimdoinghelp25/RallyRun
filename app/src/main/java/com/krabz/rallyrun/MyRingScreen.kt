package com.krabz.rallyrun

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors

/** Explicit opt-in cloud surface, isolated from every local write path. */
class MyRingScreen(private val host: Activity,private val setupOnly: Boolean=false): Dialog(host,android.R.style.Theme_Material_NoActionBar) {
    private val client=RingClient(host)
    private val covers=RingImages(host,client)
    private val localImages=TripImages(host)
    private val worker=Executors.newSingleThreadExecutor()
    private val look get()=Appearance(host)
    private lateinit var body: LinearLayout
    private lateinit var status: TextView
    private var busy=false
    private var closed=false
    private var prompt: Dialog?=null
    private var mediaViewer: RingMediaViewer?=null
    private var friendMenu: PopupMenu?=null
    private var selectedOwner: String?=null
    private var selectedCategory: String?=null
    private var selectedPost: String?=null
    private var collectionPage=0
    private fun dp(n: Int)=(n*host.resources.displayMetrics.density).toInt()
    private fun text(value: String,small: Boolean=false)=TextView(host).apply {
        text=value;textSize=if (small) 13f else 17f;setTextColor(if (small) look.muted else look.text)
        setPadding(0,dp(8),0,dp(8));setTextIsSelectable(true)
    }
    private fun button(label: String,action: () -> Unit)=Button(host).apply {
        text=label;isAllCaps=false;setTextColor(look.accentText)
        backgroundTintList=android.content.res.ColorStateList.valueOf(look.accent)
        setOnClickListener { if (!busy) action() }
    }
    private fun page(title: String) {
        friendMenu?.dismiss();friendMenu=null
        covers.nextPage()
        val root=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL;background=look.backdrop()
            setPadding(dp(16),dp(16),dp(16),dp(16))
            setOnApplyWindowInsetsListener { v,i -> v.setPadding(dp(16)+i.systemWindowInsetLeft,dp(8)+i.systemWindowInsetTop,dp(16)+i.systemWindowInsetRight,dp(8)+i.systemWindowInsetBottom);i }
        }
        root.addView(LinearLayout(host).apply { gravity=Gravity.CENTER_VERTICAL
            addView(text(title),LinearLayout.LayoutParams(0,-2,1f));addView(button("Close") { dismiss() })
        })
        root.addView(text("RallyRun Next · v${host.packageManager.getPackageInfo(host.packageName,0).versionName}",true))
        status=text("",true).apply {
            visibility=android.view.View.GONE
            addTextChangedListener(object: android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?,start: Int,count: Int,after: Int) {}
                override fun onTextChanged(s: CharSequence?,start: Int,before: Int,count: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    visibility=if(s.isNullOrEmpty()) android.view.View.GONE else android.view.View.VISIBLE
                }
            })
        };root.addView(status)
        body=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL }
        root.addView(ScrollView(host).apply { addView(body) },LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root);window?.setLayout(-1,-1);root.requestApplyInsets()
    }
    private fun field(label: String,limit: Int=120,password: Boolean=false)=EditText(host).apply {
        hint=label;setTextColor(look.text);setHintTextColor(look.muted);isSingleLine=true
        filters=arrayOf(InputFilter.LengthFilter(limit))
        inputType=if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT
        if (password) {
            setSaveEnabled(false)
            if (android.os.Build.VERSION.SDK_INT>=26) importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        }
        body.addView(this)
    }
    private fun <T> work(message: String,job: () -> T,done: (T) -> Unit) {
        if (busy || closed) return
        busy=true;status.text=message
        worker.execute {
            val result=runCatching(job)
            host.runOnUiThread {
                busy=false
                if (!closed && !host.isFinishing && !host.isDestroyed) {
                    result.fold(onSuccess={ value -> status.text="";done(value) },onFailure={ error ->
                        status.text=error.message ?: "Could not connect. Your local data is unchanged."
                    })
                }
            }
        }
    }
    private fun confirm(title: String,message: String,positive: String,action: () -> Unit) {
        prompt?.dismiss()
        prompt=AlertDialog.Builder(host).setTitle(title)
            .setView(ScrollView(host).apply { addView(text(message).apply { setPadding(dp(20),dp(8),dp(20),dp(8)) }) })
            .setNegativeButton("Cancel",null).setPositiveButton(positive) { _,_ -> if (!busy && !closed) action() }.show()
    }
    override fun onCreate(saved: Bundle?) { super.onCreate(saved);if (client.signedIn()) { page(if(setupOnly) "Ring setup" else "Friends");reload() } else auth() }
    private fun auth() {
        client.clearRecovery()
        page("My Ring · account")
        body.addView(text("Optional accounts. RallyRun still works locally without one."))
        body.addView(text("Email and sign-in traffic go to this app's Supabase project in Singapore. No Garage, Trips, photos or location are uploaded by signing in. Never reuse your database password.",true))
        val email=field("Email",254).apply { inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS }
        val password=field("Password · at least 8 characters",256,true)
        body.addView(button("Create account") {
            val e=email.text.toString();val p=password.text.toString();password.text.clear()
            work("Creating account…",{ client.signUp(e,p) }) {
                status.text="If registration is available for this email, check your inbox and spam for confirmation. Confirm it, then return here and sign in."
            }
        })
        body.addView(button("Sign in") {
            val e=email.text.toString();val p=password.text.toString();password.text.clear()
            work("Signing in…",{ client.signIn(e,p) }) { reload() }
        })
        body.addView(button("Forgot password? · reset by email") {
            password.text.clear();resetPassword(email.text.toString())
        })
        body.addView(text("Friends sharing is optional. Local files stay local unless you explicitly publish text or select a photo/MP4 attachment. Account deletion is not in this preview.",true))
    }
    private fun resetPassword(initialEmail: String) {
        client.clearRecovery()
        page("Reset password")
        body.addView(text("1. Enter your account email and request ONE reset email.\n2. In the email, long-press the Reset password link and Copy link.\n3. Return here and paste the ORIGINAL link below, then verify it.",true))
        body.addView(text("Do not open the link first: the current email redirect may open a localhost error page and consume the one-use link. Never send your reset link to another person or paste it in chat. Email sending limits still apply; this does not change your email settings.",true))
        val email=field("Account email",254).apply {
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setText(initialEmail)
        }
        val send=button("Send password reset email") {
            val address=email.text.toString()
            confirm("Send reset email?","Uses the project's limited email allowance. Request only once, then check inbox and spam. Sending a reset email does not sign you out or change your password.","Send email") {
                work("Requesting reset email…",{ client.requestPasswordReset(address) }) {
                    status.text="If this address can receive account recovery, a reset email has been sent. Check inbox/spam, then copy its ORIGINAL reset link below. Delivery is not guaranteed."
                }
            }
        }
        body.addView(send)
        val link=field("Paste original email reset link here",4096,true)
        body.addView(button("Verify pasted reset link") {
            val address=email.text.toString();val copied=link.text.toString();link.text.clear()
            work("Verifying recovery link…",{ client.verifyRecoveryLink(copied,address) }) { verified ->
                page("Choose new password")
                body.addView(text("Recovery verified for $verified. Saving will change this account's password and sign this phone into it. Local Garage/Trips are unchanged.",true))
                val password=field("New password · 8–256 characters",256,true)
                val again=field("Repeat new password",256,true)
                body.addView(button("Save new password & sign in") {
                    val p=password.text.toString();val c=again.text.toString()
                    password.text.clear();again.text.clear()
                    work("Updating password…",{ client.finishPasswordReset(p,c) }) {
                        page("Password updated")
                        body.addView(text("Your password was changed and sign-in was saved securely. Your existing account, invite code and local items remain."))
                        body.addView(button(if(setupOnly) "Continue to Ring setup" else "Continue to Friends") { reload() })
                    }
                })
                body.addView(button("Cancel · return to sign in") {
                    password.text.clear();again.text.clear();auth()
                })
            }
        })
        body.addView(button("Back to sign in") { link.text.clear();auth() })
    }
    private data class Snapshot(val me: String,val accounts: JSONArray,val profiles: JSONArray,val connections: JSONArray,val posts: JSONArray,val media: JSONArray,val mediaReady: Boolean)
    private fun reload() {
        // Also leaves a recovery path if secure session storage is invalidated.
        if (!::body.isInitialized) page("My Ring")
        if (body.childCount==0) body.addView(button("Sign in again") { auth() })
        work("Refreshing My Ring…",{
            val me=client.me()
            var mediaReady=true
            val media=if(setupOnly) JSONArray() else try { client.rows("ring_media","limit=1601&order=id") } catch(e: Exception) {
                if(e.message?.contains("not installed yet")!=true) throw e
                mediaReady=false;JSONArray()
            }
            Snapshot(me,client.rows("ring_accounts"),client.rows("ring_profiles"),
                client.rows("ring_connections","limit=201"),client.rows("ring_posts","limit=201&order=id"),media,mediaReady)
        }) { show(it) }
    }
    private fun items(a: JSONArray)=(0 until a.length()).map { a.getJSONObject(it) }
    private fun show(s: Snapshot) {
        if(!setupOnly) { if(selectedOwner==null) friends(s) else shared(s);return }
        page("Ring setup")
        body.addView(text("Set up your optional account here. Open Friends beside Profile on the map to view friends and share items.",true))
        body.addView(button("Refresh") { reload() })
        body.addView(button("Sign in again / use another account") { auth() })
        body.addView(button("Forgot password? · reset by email") { resetPassword("") })
        body.addView(button("Sign out · keep local data") {
            work("Signing out…",{ client.signOut() }) { auth() }
        })
        val nickname=field("Your Ring nickname · visible to requests",80)
        nickname.setText(items(s.profiles).firstOrNull { it.getString("user_id")==s.me }?.getString("display_name").orEmpty())
        body.addView(button("Save Ring nickname") {
            val name=nickname.text.toString()
            work("Saving nickname…",{ client.rpc("ring_setup",JSONObject().put("nickname",name)) }) { reload() }
        })
        val account=items(s.accounts).firstOrNull()
        if (account==null) { body.addView(text("Save a nickname first to create your private invite code. Your local profile is not copied."));return }
        if(!account.has("invite_alias")) body.addView(text("Friends/media database upgrade is not installed. The owner must run the COMPLETE new migration before assigning code 1; the assignment command alone cannot install it.",true))
        val code=RingInvites.display(account.getString("invite_code"),account.optString("invite_alias"))
        body.addView(text("Your invite code\n$code"))
        body.addView(button("Copy invite code") {
            (host.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("RallyRun invite",code))
            status.text="Copied. Send privately to a mate. It allows a request—not access to your shared items."
        })
    }
    private fun invite(s: Snapshot) {
        val account=items(s.accounts).firstOrNull()
        if(account==null) { status.text="Open Profile → Ring setup and save a nickname first.";return }
        val code=RingInvites.display(account.getString("invite_code"),account.optString("invite_alias"))
        val input=EditText(host).apply { hint="Mate's invite code";isSingleLine=true;filters=arrayOf(InputFilter.LengthFilter(36)) }
        val view=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(8),dp(20),dp(8));addView(text("Your invite: $code\nRequests require acceptance before sharing."));addView(input) }
        prompt=AlertDialog.Builder(host).setTitle("Invite a friend").setView(view).setNegativeButton("Cancel",null)
            .setPositiveButton("Send request",null).create()
        prompt?.show()
        (prompt as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val target=RingInvites.normalize(input.text.toString())
            if(target==null) input.error="Paste the full code, or the reserved code 1." else {
                prompt?.dismiss()
                work("Sending request…",{ client.rpc(RingInvites.endpoint(target),JSONObject().put("code",target)) }) { reload() }
            }
        }
    }
    private fun friends(s: Snapshot) {
        page("Friends")
        body.addView(text("Tap an accepted friend to see only what they've shared. Requests alone grant no access.",true))
        body.addView(button("Refresh") { reload() })
        body.addView(button("Invite a friend…") { invite(s) })
        body.addView(button("My shared collection · publish / manage") { openCollection(s.me) })
        if(s.accounts.length()==0) body.addView(text("First open Profile → Ring setup, sign in and save your nickname.",true))
        if(!s.mediaReady) body.addView(text("Database upgrade required: run the COMPLETE Friends/media migration in Supabase first, THEN assign founder code 1. The short assignment query does not install the upgrade. Existing text sharing still works.",true))
        val names=items(s.profiles).associate { it.getString("user_id") to it.getString("display_name") }
        body.addView(text("Your friends & requests"))
        val connections=items(s.connections).filter { it.getString("status")!="removed" }
        if (connections.isEmpty()) body.addView(text("No connections yet. Both people must agree before sharing access.",true))
        for (c in connections.take(200)) {
            val id=c.getString("id");val incoming=c.getString("recipient")==s.me
            val other=c.getString(if (incoming) "requester" else "recipient");val state=c.getString("status")
            val label=names[other] ?: "Friend ${other.take(8)}"
            val description=when(state) { "accepted" -> "Friend · tap to view profile";"pending" -> if(incoming) "Incoming request" else "Request sent";"blocked" -> "Blocked";else -> state }
            val open: (() -> Unit)?=if(state=="accepted") ({ if(!busy && !closed) openCollection(other) }) else null
            val accept: (() -> Unit)?=if(state=="pending" && incoming) ({
                if(!busy && !closed) confirm("Accept connection?","This person will be able to read every text item and photo/video you currently share, including future items you publish. Local-only items remain private.","Accept") { respondConnection(id,"accept") }
            }) else null
            val more: ((android.view.View) -> Unit)?=if(state!="blocked") ({ anchor -> connectionOptions(anchor,id,label,state) }) else null
            body.addView(RingFriendViews(host).card(label,description,open,accept,more))
        }
        if (s.connections.length()>200) body.addView(text("Showing up to 200 connections; pagination is not in this preview.",true))
    }
    private fun respondConnection(id: String,action: String)=work("Updating connection…",{
        client.rpc("ring_respond",JSONObject().put("connection_id",id).put("action",action))
    }) {
        if(action!="accept") { selectedOwner=null;selectedCategory=null;selectedPost=null;pauseMedia() }
        reload()
    }
    private fun connectionOptions(anchor: android.view.View,id: String,name: String,state: String) {
        if(busy || closed || state=="blocked") return
        friendMenu?.dismiss()
        friendMenu=PopupMenu(host,anchor).apply {
            menu.add(0,1,0,if(state=="pending") "Decline / cancel request…" else "Remove friend…")
            menu.add(0,2,1,"Block friend…")
            setOnMenuItemClickListener { item ->
                if(!busy && !closed) when(item.itemId) {
                    1 -> confirm("Remove $name?","This stops future authorized access to shared items. It cannot recall copies already downloaded. No local items will be removed.","Remove") { respondConnection(id,"remove") }
                    2 -> confirm("Block $name?","Stops sharing and further requests between these accounts. Unblocking is not available in this preview. Existing downloaded copies cannot be recalled.","Block") { respondConnection(id,"block") }
                }
                true
            }
            show()
        }
    }
    private fun openCollection(owner: String) {
        selectedOwner=owner;selectedCategory=null;selectedPost=null;collectionPage=0;pauseMedia();reload()
    }
    private fun shared(s: Snapshot) {
        val owner=selectedOwner ?: return
        val own=owner==s.me
        val accepted=own || items(s.connections).any { it.getString("status")=="accepted" && setOf(it.getString("requester"),it.getString("recipient"))==setOf(s.me,owner) }
        val nickname=items(s.profiles).firstOrNull { it.getString("user_id")==owner }?.getString("display_name").orEmpty()
        val name=if(own) "My shared collection" else nickname.ifBlank { "Friend" }
        page(selectedCategory?.let { "$name · ${RingCards.category(it)}" } ?: name)
        body.addView(button(if(selectedPost!=null) "← ${RingCards.category(selectedCategory.orEmpty())}" else if(selectedCategory!=null) "← $name" else "← Friends") {
            pauseMedia()
            when { selectedPost!=null -> selectedPost=null;selectedCategory!=null -> { selectedCategory=null;collectionPage=0 };else -> selectedOwner=null }
            show(s)
        })
        if(!accepted) { body.addView(text("This friendship is no longer active. Nothing is available to open."));return }
        val ownerPosts=items(s.posts).filter { it.getString("owner_id")==owner && (own || it.getBoolean("is_shared")) }
        val posts=CollectionActions.shared(ownerPosts,owner)
        if(selectedCategory==null) {
            val profile=RingProfilePage.header(owner,own,nickname,ownerPosts,items(s.media))
            val connection=if(own) null else items(s.connections).firstOrNull { it.getString("status")=="accepted" && setOf(it.getString("requester"),it.getString("recipient"))==setOf(s.me,owner) }
            val options=connection?.let { c -> RingFriendViews(host).overflow(name) { anchor -> connectionOptions(anchor,c.getString("id"),name,"accepted") } }
            body.addView(RingCardViews(host,covers).profileHeader(profile,options) { openSharedMedia(it) })
            val collections=LinearLayout(host).apply { orientation=LinearLayout.HORIZONTAL }
            for(kind in RingProfilePage.collections) collections.addView(button("${RingCards.category(kind)}\n${posts.count { it.getString("kind")==kind }} ${if(own) "items" else "shared"}") {
                selectedCategory=kind;selectedPost=null;collectionPage=0;pauseMedia();reload()
            },LinearLayout.LayoutParams(0,dp(72),1f).apply {
                if(kind=="car") marginEnd=dp(6) else marginStart=dp(6)
            })
            body.addView(collections)
            if(own) {
                body.addView(text("This is the profile your friends open by tapping your name. Only explicitly shared details and pictures appear; local changes need Update.",true))
                val profilePost=RingProfilePage.post(owner,true,ownerPosts)
                if(profilePost==null) body.addView(button("Share my profile with friends…") { choosePublication("profile") })
                else ownerCardControls(profilePost,s)
                body.addView(button("Update shared cards from this phone…") { updateSharedCards(posts.filter { it.getBoolean("is_shared") }) })
            } else if(profile.postId==null) {
                body.addView(text("This friend hasn’t shared their profile pictures or bio yet. Their shared Garage and Trips are still available.",true))
            }
            body.addView(button("Refresh profile & sharing") { pauseMedia();reload() })
            return
        }
        body.addView(button("Refresh sharing access") { pauseMedia();reload() })
        val matching=posts.filter { it.getString("kind")==selectedCategory }
        if(selectedPost!=null) {
            val chosen=matching.firstOrNull { it.getString("id")==selectedPost }
            if(chosen==null) { body.addView(text("This item is no longer available. Go back and refresh."));return }
            renderSharedCard(chosen,s,true)
            if(own) ownerCardControls(chosen,s)
            return
        }
        if(own) body.addView(button("Share ${when(selectedCategory) { "trip" -> "a trip";"car" -> "a car";else -> "my profile" }}…") { choosePublication(selectedCategory) })
        if(matching.isEmpty()) body.addView(text("No shared ${RingCards.category(selectedCategory.orEmpty()).lowercase()} yet.",true))
        val lastPage=maxOf(0,(matching.size-1)/12);collectionPage=collectionPage.coerceIn(0,lastPage)
        for(p in matching.drop(collectionPage*12).take(12)) renderSharedCard(p,s,false)
        if(collectionPage>0) body.addView(button("← Previous page") { collectionPage--;show(s) })
        if(collectionPage<lastPage) body.addView(button("Next page →") { collectionPage++;show(s) })
        if(matching.size>12) body.addView(text("Page ${collectionPage+1} / ${lastPage+1}",true))
    }
    private fun openSharedMedia(id: String) {
        if(busy || closed) return
        work("Checking access & opening private media…",{ client.downloadMedia(id) }) { media ->
            runCatching { mediaViewer?.dismiss();mediaViewer=RingMediaViewer(host,media).also { it.show() } }
                .onFailure { status.text="This media cannot be displayed on this phone." }
        }
    }
    private fun renderSharedCard(p: JSONObject,s: Snapshot,detail: Boolean) {
        val allowed=items(s.media).filter { it.getString("post_id")==p.getString("id") && it.getBoolean("is_shared") }.map { it.getString("id") }.toSet()
        body.addView(RingCardViews(host,covers).card(p,detail,allowed) { openSharedMedia(it) })
        if(!detail) body.addView(button("Open ${p.getString("title")}") {
            selectedPost=p.getString("id");pauseMedia();reload()
        })
        if(detail && RingCards.decode(p.getString("body"),p.getString("kind"))==null) {
            for(m in items(s.media).filter { it.getString("post_id")==p.getString("id") && it.getBoolean("is_shared") }) body.addView(button("Open previously shared ${if(m.getString("mime")=="video/mp4") "video" else "photo"}") { openSharedMedia(m.getString("id")) })
        }
    }
    private fun ownerCardControls(p: JSONObject,s: Snapshot) {
        if(s.mediaReady) body.addView(button("${if(p.getBoolean("is_shared")) "Update" else "Share"} ${if(p.getString("kind")=="profile") "my profile" else "full card"} from this phone…") {
            previewFullCard(RingPublication(p.getString("kind"),p.getString("source_id"),p.getString("title"),p.getString("body")))
        })
        if(p.getBoolean("is_shared")) body.addView(button("Stop sharing ${if(p.getString("kind")=="profile") "my profile" else "this item"}…") {
            confirm("Stop sharing?","Removes this item from your shared collection and stops friends' authorized access. It stays in your local Trips or Garage. Private cloud files stay; downloaded copies cannot be recalled.","Stop sharing") {
                work("Stopping sharing…",{ client.hide(p.getString("id")) }) { selectedPost=null;collectionPage=0;pauseMedia();reload() }
            }
        })
    }
    private fun previewFullCard(base: RingPublication) {
        try {
            val local=PersonalStore(host).read();val trips=TripStore(host).read().saved
            val p=RingCards.publication(base,local,trips);val sources=RingCards.sources(p,local,trips)
            val preview=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(8),dp(18),dp(8)) }
            for(source in sources.filter { it.role!="memory" }) preview.addView(ImageView(host).apply {
                scaleType=ImageView.ScaleType.CENTER_CROP;contentDescription=source.choice.label
                layoutParams=LinearLayout.LayoutParams(-1,dp(if(source.role=="avatar") 104 else 180));localImages.load(this,source.choice.uri)
            })
            preview.addView(text("${p.title}\n\n${RingCards.preview(p)}"))
            preview.addView(text("Includes ${sources.distinctBy { it.choice.uri }.size} linked cover/photos/MP4s: ${sources.joinToString { it.choice.label }}.\n\nALL accepted Ring friends can read/download this card. Trip dates and AVG/PEAK speeds are included. Car fields include VIN and registration if entered. Photos lose EXIF. MP4 audio/video is copied without re-encoding into a fresh container; source GPS/device/date tags and extra data/subtitle tracks are not copied, container timestamps are cleared. Picture, voices and any information embedded in the encoded recording remain. MP4 source AND prepared copy must each fit 6 MiB; unsupported clips stop sharing rather than upload unchanged. No compression or trimming. Originals stay untouched. Uploads use Supabase quota. Copies cannot be recalled. Local edits require Update shared card; nothing auto-syncs.",true))
            prompt?.dismiss()
            prompt=AlertDialog.Builder(host).setTitle("Share the displayed card?").setView(ScrollView(host).apply { addView(preview) })
                .setNegativeButton("Cancel",null).setPositiveButton("Share full card") { _,_ ->
                    if(!busy && !closed) publishFullCards(listOf(p to sources))
                }.show()
        } catch(e: Exception) { status.text=e.message ?: "Could not prepare this card. Nothing was uploaded." }
    }
    private fun updateSharedCards(posts: List<JSONObject>) {
        try {
            if(posts.isEmpty()) { status.text="No currently shared cards to update. Share an item first.";return }
            val local=PersonalStore(host).read();val trips=TripStore(host).read().saved
            val cards=posts.map { old ->
                val p=RingCards.publication(RingPublication(old.getString("kind"),old.getString("source_id"),old.getString("title"),old.getString("body")),local,trips)
                p to RingCards.sources(p,local,trips)
            }
            confirm("Update ${cards.size} shared cards?",cards.joinToString("\n") { it.first.title }+"\n\nUploads current covers and ALL linked supported photos/MP4s for these already-shared items, plus their displayed details including trip dates/speeds and car VIN/registration if entered. All accepted friends can download them. Photos lose EXIF; MP4s get a fresh audio/video-only container with source GPS/device/date tags omitted and container timestamps cleared. Images, voices and encoded-stream information remain. Source/prepared MP4 limit stays 6 MiB; no compression or trimming, and originals stay untouched. Unsupported clips stop that card rather than upload unchanged. Uses storage/bandwidth quota. Hidden items stay hidden; local-only items stay local. Old uploaded files/downloaded copies are not erased or scrubbed retroactively. No automatic sync. If one item fails, earlier completed updates remain.","Update shared cards") { publishFullCards(cards) }
        } catch(e: Exception) { status.text=e.message ?: "Could not prepare shared cards; nothing was uploaded." }
    }
    private fun publishFullCards(cards: List<Pair<RingPublication,List<RingCardSource>>>) {
        work("Preparing covers/media & updating shared cards…",{
            var completed=0
            for((p,sources) in cards) {
                try {
                    val preparedByUri=sources.distinctBy { it.choice.uri }.associate { it.choice.uri to RingMediaPreparation.read(host,it.choice) }
                    val prepared=sources.map { PreparedRingCardMedia(it,preparedByUri.getValue(it.choice.uri)) }
                    client.publishCard(p,prepared);completed++
                } catch(e: Exception) { error("Updated $completed/${cards.size} cards. ${p.title}: ${e.message ?: "Upload failed"}. Refresh to see completed changes. No local originals were changed.") }
            }
            completed
        }) { count ->
            selectedPost=null
            page("Shared cards updated")
            body.addView(text("$count full cards updated, with verified covers/media and displayed details. Friends tap your name for your profile, then open Garage or Trips."))
            body.addView(button("View my shared collection") { selectedCategory=null;reload() })
        }
    }
    private fun choosePublication(kind: String?=null) {
        try {
            val local=PersonalStore(host).read();val trips=TripStore(host).read().saved
            val choices=(listOf(RingPublications.profile(local.profile))+local.cars.map { RingPublications.car(it) }+trips.map { RingPublications.trip(it) }).filter { kind==null || it.kind==kind }
            if(choices.isEmpty()) { status.text="There are no local items in this collection yet.";return }
            if(kind=="profile") { previewFullCard(choices.first());return }
            prompt=AlertDialog.Builder(host).setTitle("Share the full displayed card")
                .setItems(choices.map { "${it.kind}: ${it.title}" }.toTypedArray()) { _,which ->
                    previewFullCard(choices[which])
                }.setNegativeButton("Cancel",null).show()
        } catch (_: Exception) { status.text="Could not read local items. Nothing was uploaded or overwritten." }
    }
    fun pauseMedia() { mediaViewer?.dismiss();mediaViewer=null }
    override fun dismiss() { closed=true;friendMenu?.dismiss();pauseMedia();covers.close();localImages.close();prompt?.dismiss();worker.shutdown();super.dismiss() }
}
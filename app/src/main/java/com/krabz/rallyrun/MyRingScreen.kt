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
    private val worker=Executors.newSingleThreadExecutor()
    private val look get()=Appearance(host)
    private lateinit var body: LinearLayout
    private lateinit var status: TextView
    private var busy=false
    private var closed=false
    private var prompt: Dialog?=null
    private var mediaViewer: RingMediaViewer?=null
    private var selectedOwner: String?=null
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
        val root=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL;background=look.backdrop()
            setPadding(dp(16),dp(16),dp(16),dp(16))
            setOnApplyWindowInsetsListener { v,i -> v.setPadding(dp(16)+i.systemWindowInsetLeft,dp(8)+i.systemWindowInsetTop,dp(16)+i.systemWindowInsetRight,dp(8)+i.systemWindowInsetBottom);i }
        }
        root.addView(LinearLayout(host).apply { gravity=Gravity.CENTER_VERTICAL
            addView(text(title),LinearLayout.LayoutParams(0,-2,1f));addView(button("Close") { dismiss() })
        })
        root.addView(text("RallyRun Next · v${host.packageManager.getPackageInfo(host.packageName,0).versionName}",true))
        status=text("",true);root.addView(status)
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
        body.addView(button("My shared items · publish / manage") { selectedOwner=s.me;show(s) })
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
            if(state=="accepted") body.addView(button("$label  →  Shared items") { selectedOwner=other;show(s) })
            else body.addView(text("$label · ${if(state=="pending") if(incoming) "incoming request" else "request sent" else state}"))
            fun respond(action: String)=work("Updating connection…",{
                client.rpc("ring_respond",JSONObject().put("connection_id",id).put("action",action))
            }) { reload() }
            if (state=="pending" && incoming) body.addView(button("Accept request") {
                    confirm("Accept connection?","This person will be able to read every text item and photo/video you currently share, including future items you publish. Local-only items remain private.","Accept") { respond("accept") }
            })
            if (state!="blocked") {
                body.addView(button(if (state=="pending") "Decline / cancel request…" else "Remove connection…") {
                    confirm("Remove connection?","This stops future authorized access to shared items. It cannot recall copies already downloaded. No local items will be removed.","Remove") { respond("remove") }
                })
                body.addView(button("Block connection…") {
                    confirm("Block connection?","Stops sharing and further requests between these accounts. Unblocking is not available in this preview. Existing downloaded copies cannot be recalled.","Block") { respond("block") }
                })
            }
        }
        if (s.connections.length()>200) body.addView(text("Showing up to 200 connections; pagination is not in this preview.",true))
    }
    private fun shared(s: Snapshot) {
        val owner=selectedOwner ?: return
        val own=owner==s.me
        val accepted=own || items(s.connections).any { it.getString("status")=="accepted" && setOf(it.getString("requester"),it.getString("recipient"))==setOf(s.me,owner) }
        page(if(own) "My shared items" else items(s.profiles).firstOrNull { it.getString("user_id")==owner }?.getString("display_name") ?: "Friend")
        body.addView(button("← Friends") { selectedOwner=null;show(s) })
        body.addView(button("Refresh sharing access") { pauseMedia();reload() })
        if(!accepted) { body.addView(text("This friendship is no longer active. Nothing is available to open."));return }
        if(own) {
            body.addView(text("All accepted friends can read shared items. Publish text first, then attach only the media you select. Nothing auto-syncs; private local originals stay unchanged.",true))
            body.addView(button("Choose profile / car / trip to share…") { choosePublication() })
        }
        val posts=items(s.posts).filter { it.getString("owner_id")==owner }
        if (posts.isEmpty()) body.addView(text("No visible shared items yet.",true))
        for (p in posts.take(200)) {
            body.addView(text("${p.getString("title")}${if (!p.getBoolean("is_shared")) " · hidden" else ""}"))
            body.addView(text(p.getString("body"),true))
            val attachments=items(s.media).filter { it.getString("post_id")==p.getString("id") }
            if(own && s.mediaReady && p.getBoolean("is_shared")) body.addView(button("Attach a linked photo / short MP4… · ${attachments.size}/8") { chooseAttachment(p,attachments.size) })
            for((index,m) in attachments.withIndex()) {
                val id=m.getString("id");val visible=m.getBoolean("is_shared")
                body.addView(button("${if(m.getString("mime").startsWith("video/")) "▶ Video" else "▧ Photo"} ${index+1}${if(!visible) " · hidden / incomplete" else ""} · open") {
                    work("Checking access & downloading private media…",{ client.downloadMedia(id) }) { media ->
                        if(!closed) runCatching { mediaViewer?.dismiss();mediaViewer=RingMediaViewer(host,media).also { it.show() } }.onFailure { status.text="This media cannot be displayed on this phone." }
                    }
                })
                if(own && visible) body.addView(button("Hide attachment ${index+1}…") {
                    confirm("Hide attachment?","Stops future authorized downloads. The private cloud file is retained and downloaded copies cannot be recalled.","Hide") {
                        work("Hiding attachment…",{ client.hideMedia(id) }) { pauseMedia();reload() }
                    }
                })
            }
            if (own && p.getBoolean("is_shared")) body.addView(button("Stop sharing this item…") {
                confirm("Stop sharing?","This hides the cloud copy from your connections. Your local original and the owner's cloud copy stay. Previously downloaded copies cannot be recalled.","Stop sharing") {
                    work("Stopping sharing…",{ client.hide(p.getString("id")) }) { pauseMedia();reload() }
                }
            })
        }
        if (posts.size>200) body.addView(text("Showing the first 200 accessible items; pagination is not in this preview.",true))
    }
    private fun choosePublication() {
        try {
            val local=PersonalStore(host).read();val trips=TripStore(host).read().saved
            val choices=listOf(RingPublications.profile(local.profile))+local.cars.map { RingPublications.car(it) }+trips.map { RingPublications.trip(it) }
            prompt=AlertDialog.Builder(host).setTitle("Choose one item · text only")
                .setItems(choices.map { "${it.kind}: ${it.title}" }.toTypedArray()) { _,which ->
                    val p=choices[which]
                    confirm("Publish to Friends?","ALL accepted friends can read this.\n\n${p.title}\n\n${p.body}\n\nOnly the text above is uploaded now. Existing attachments on a previously hidden item become accessible again when republished. Local edits do not auto-sync.","Publish text") {
                        work("Publishing chosen text…",{ client.publish(p) }) { reload() }
                    }
                }.setNegativeButton("Cancel",null).show()
        } catch (_: Exception) { status.text="Could not read local items. Nothing was uploaded or overwritten." }
    }
    private fun chooseAttachment(post: JSONObject,count: Int) {
        if(count>=RingMediaRules.MAX_PER_POST) { status.text="Eight attachment slots are used, including hidden/incomplete ones. Cloud cleanup is not in this preview.";return }
        try {
            val p=RingPublication(post.getString("kind"),post.getString("source_id"),post.getString("title"),post.getString("body"))
            val choices=RingMediaRules.choices(p,PersonalStore(host).read(),TripStore(host).read().saved)
            if(choices.isEmpty()) { status.text="Link a local photo or MP4 to this profile/car/trip first. No supported linked media was found.";return }
            prompt=AlertDialog.Builder(host).setTitle("Choose ONE attachment · max 6 MiB")
                .setItems(choices.map { "${it.label} · ${if(it.mime=="video/mp4") "MP4" else "photo"}" }.toTypedArray()) { _,which ->
                    val choice=choices[which]
                    work("Preparing selected attachment locally…",{ RingMediaPreparation.read(host,choice) }) { prepared ->
                        mediaViewer?.dismiss();mediaViewer=RingMediaViewer(host,prepared) {
                            confirm("Upload this selected attachment?","${choice.label} · ${prepared.bytes.size/1024} KiB\n\nALL accepted friends can download a cloud copy. Nothing else is uploaded. Photos are resized/re-encoded without EXIF metadata. MP4 is uploaded unchanged and MAY CONTAIN LOCATION, date, device metadata, faces, plates and audio. Only share media you have permission to share. Copies cannot be recalled. Storage and bandwidth use your Supabase project's quota.","Upload & share") {
                                pauseMedia()
                                work("Uploading & verifying selected media…",{ client.publishMedia(post.getString("id"),prepared) }) { reload() }
                            }
                        }.also { it.show() }
                    }
                }.setNegativeButton("Cancel",null).show()
        } catch(e: Exception) { status.text=e.message ?: "Could not read local attachments. Nothing was uploaded." }
    }
    fun pauseMedia() { mediaViewer?.dismiss();mediaViewer=null }
    override fun dismiss() { closed=true;pauseMedia();prompt?.dismiss();worker.shutdown();super.dismiss() }
}
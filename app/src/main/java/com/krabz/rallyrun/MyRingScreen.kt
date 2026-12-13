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
class MyRingScreen(private val host: Activity): Dialog(host,android.R.style.Theme_Material_NoActionBar) {
    private val client=RingClient(host)
    private val worker=Executors.newSingleThreadExecutor()
    private val look get()=Appearance(host)
    private lateinit var body: LinearLayout
    private lateinit var status: TextView
    private var busy=false
    private var closed=false
    private var prompt: Dialog?=null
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
    override fun onCreate(saved: Bundle?) { super.onCreate(saved);if (client.signedIn()) { page("My Ring");reload() } else auth() }
    private fun auth() {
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
        body.addView(text("Preview v1: direct connections and text sharing only. Photos/video remain local. Account recovery and account deletion are not in this preview; keep using local-only mode if you need those features now.",true))
    }
    private data class Snapshot(val me: String,val accounts: JSONArray,val profiles: JSONArray,val connections: JSONArray,val posts: JSONArray)
    private fun reload() {
        // Also leaves a recovery path if secure session storage is invalidated.
        if (!::body.isInitialized) page("My Ring")
        if (body.childCount==0) body.addView(button("Sign in again") { auth() })
        work("Refreshing My Ring…",{
            val me=client.me()
            Snapshot(me,client.rows("ring_accounts"),client.rows("ring_profiles"),
                client.rows("ring_connections","limit=201"),client.rows("ring_posts","limit=201&order=id"))
        }) { show(it) }
    }
    private fun items(a: JSONArray)=(0 until a.length()).map { a.getJSONObject(it) }
    private fun show(s: Snapshot) {
        page("My Ring")
        body.addView(text("Accepted direct connections can read all your currently shared items. They cannot edit them or see each other's content through you.",true))
        body.addView(button("Refresh") { reload() })
        body.addView(button("Sign in again / use another account") { auth() })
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
        val code=account.getString("invite_code")
        body.addView(text("Your invite code\n$code"))
        body.addView(button("Copy invite code") {
            (host.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("RallyRun invite",code))
            status.text="Copied. Send privately to a mate. It allows a request—not access to your shared items."
        })
        val invite=field("Paste your mate's invite code",36)
        body.addView(button("Send connection request") {
            val target=runCatching { UUID.fromString(invite.text.toString().trim()).toString() }.getOrNull()
            if (target==null) status.text="Paste the full invite code." else
                work("Sending request…",{ client.rpc("ring_request",JSONObject().put("code",target)) }) { reload() }
        })
        val names=items(s.profiles).associate { it.getString("user_id") to it.getString("display_name") }
        body.addView(text("Connections & requests"))
        val connections=items(s.connections).filter { it.getString("status")!="removed" }
        if (connections.isEmpty()) body.addView(text("No connections yet. Both people must agree before sharing access.",true))
        for (c in connections.take(200)) {
            val id=c.getString("id");val incoming=c.getString("recipient")==s.me
            val other=c.getString(if (incoming) "requester" else "recipient");val state=c.getString("status")
            body.addView(text("${names[other] ?: "Connection ${other.take(8)}"} · $state"))
            fun respond(action: String)=work("Updating connection…",{
                client.rpc("ring_respond",JSONObject().put("connection_id",id).put("action",action))
            }) { reload() }
            if (state=="pending" && incoming) body.addView(button("Accept request") {
                confirm("Accept connection?","This person will be able to read every item you currently share with My Ring, including future items you publish. Local-only items remain private.","Accept") { respond("accept") }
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
        body.addView(text("Publish from this phone"))
        body.addView(text("Each button opens the exact text preview before uploading. No automatic sync. Photos, videos, VIN, registration, speed and GPS tracks are excluded. Check free-text notes for personal information yourself.",true))
        body.addView(button("Choose profile / car / trip to share…") { choosePublication() })
        body.addView(text("Shared items · latest fetched snapshot"))
        val posts=items(s.posts)
        if (posts.isEmpty()) body.addView(text("No visible shared items yet.",true))
        for (p in posts.take(200)) {
            val own=p.getString("owner_id")==s.me
            body.addView(text("${p.getString("title")} · ${if (own) "you" else names[p.getString("owner_id")] ?: "connection"}${if (!p.getBoolean("is_shared")) " · hidden" else ""}"))
            body.addView(text(p.getString("body"),true))
            if (own && p.getBoolean("is_shared")) body.addView(button("Stop sharing this item…") {
                confirm("Stop sharing?","This hides the cloud copy from your connections. Your local original and the owner's cloud copy stay. Previously downloaded copies cannot be recalled.","Stop sharing") {
                    work("Stopping sharing…",{ client.hide(p.getString("id")) }) { reload() }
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
                    confirm("Publish to My Ring?","ALL accepted direct connections can read this.\n\n${p.title}\n\n${p.body}\n\nOnly the text above is uploaded. This is a snapshot; local edits do not sync automatically.","Publish text") {
                        work("Publishing chosen text…",{ client.publish(p) }) { reload() }
                    }
                }.setNegativeButton("Cancel",null).show()
        } catch (_: Exception) { status.text="Could not read local items. Nothing was uploaded or overwritten." }
    }
    override fun dismiss() { closed=true;prompt?.dismiss();worker.shutdown();super.dismiss() }
}
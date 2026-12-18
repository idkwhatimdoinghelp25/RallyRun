package com.krabz.rallyrun

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Public GitHub releases only. Never sends a GitHub/Supabase token or personal data. */
class AppUpdates(private val host: Activity,private val safeToPrompt: () -> Boolean,private val onOffer: (UpdateOffer?) -> Unit) {
    private val prefs=host.getSharedPreferences("rallyrun_updates",Activity.MODE_PRIVATE)
    private val worker=Executors.newSingleThreadExecutor()
    private var busy=false
    private var closed=false
    private var processChecked=false
    private var prompt: AlertDialog?=null
    private var available: UpdateOffer?=null
    private val installers=UpdateInstallers(host,safeToPrompt)
    private val installedCode: Long
        get() { val p=host.packageManager.getPackageInfo(host.packageName,0);return if (Build.VERSION.SDK_INT>=28) p.longVersionCode else p.versionCode.toLong() }
    @Suppress("DEPRECATION")
    private fun certificates(): Set<String> {
        val flags=if (Build.VERSION.SDK_INT>=28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val info=host.packageManager.getPackageInfo(host.packageName,flags)
        val signatures=if (Build.VERSION.SDK_INT>=28) info.signingInfo?.apkContentsSigners else info.signatures
        return signatures.orEmpty().map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) } }.toSet()
    }
    private fun validate(raw: String,pointer: UpdatePointer): UpdateOffer? =
        UpdatePolicy.offer(raw,pointer,installedCode,host.packageName,certificates(),Build.VERSION.SDK_INT)
    private fun fetch(initial: String,limit: Int): String {
        var address=initial
        repeat(5) {
            val url=URL(address)
            require(url.protocol=="https" && url.userInfo==null && url.port in listOf(-1,443))
            require(url.host in setOf("api.github.com","github.com","release-assets.githubusercontent.com","objects.githubusercontent.com"))
            val c=url.openConnection() as HttpURLConnection
            try {
                c.connectTimeout=8000;c.readTimeout=8000;c.instanceFollowRedirects=false;c.useCaches=false
                c.setRequestProperty("Cache-Control","no-cache")
                c.setRequestProperty("User-Agent","RallyRun-Next-Update-Check")
                c.setRequestProperty("Accept",if (url.host=="api.github.com") "application/vnd.github+json" else "application/json")
                val code=c.responseCode
                if (code in listOf(301,302,303,307,308)) {
                    address=URL(url,c.getHeaderField("Location") ?: error("Missing update redirect")).toString()
                } else {
                    check(code==200) { if (code==403 || code==429) "GitHub update checks are temporarily rate-limited. Try again later." else "Update service unavailable (HTTP $code). Try again later." }
                    return c.inputStream.use { stream ->
                        val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(4096)
                        while (true) { val n=stream.read(buffer);if (n<0) break;check(out.size()+n<=limit) { "Update metadata too large." };out.write(buffer,0,n) }
                        out.toString("UTF-8")
                    }
                }
            } finally { c.disconnect() }
        }
        error("Too many update redirects.")
    }
    private fun notifyOffer(offer: UpdateOffer?,manual: Boolean) {
        available=offer
        if (safeToPrompt()) {
            if (manual) {
                if (offer==null) Toast.makeText(host,"No newer compatible published debug build found. CI artifacts are not update releases.",Toast.LENGTH_LONG).show()
                else showDetails()
            } else onOffer(offer?.takeIf { it.code>prefs.getLong("skip_code",0) })
        }
    }
    fun startup() {
        installers.startup()
        if (closed || !prefs.getBoolean("automatic",true)) return
        if (available!=null && safeToPrompt()) onOffer(available?.takeIf { it.code>prefs.getLong("skip_code",0) })
        if (processChecked) return
        processChecked=true
        check(false)
    }
    fun check(manual: Boolean=true) {
        if (closed || busy) return
        if (manual && !safeToPrompt()) { Toast.makeText(host,"End the trip and check updates while parked.",Toast.LENGTH_LONG).show();return }
        busy=true
        if (manual) { available=null;prompt?.dismiss();prompt=null;onOffer(null) }
        if (manual) Toast.makeText(host,"Checking published debug updates…",Toast.LENGTH_SHORT).show()
        worker.execute {
            val result=runCatching {
                val now=System.currentTimeMillis()
                if (!manual && !UpdatePolicy.due(now,prefs.getLong("last_check",0))) {
                    val raw=prefs.getString("cached_manifest",null)
                    val tag=prefs.getString("cached_tag",null)
                    if (raw!=null && tag!=null) UpdatePolicy.pointer(tag)?.let { validate(raw,it) } else null
                } else {
                    // GitHub defaults to newest-created releases. Scan two bounded pages.
                    val candidates=JSONArray()
                    for (page in 1..2) {
                        val releases=JSONArray(fetch("https://api.github.com/repos/idkwhatimdoinghelp25/RallyRun/releases?per_page=20&page=$page",512*1024))
                        for (i in 0 until releases.length()) candidates.put(releases.get(i))
                        if (releases.length()<20) break
                    }
                    val best=UpdatePolicy.newest(candidates,{ p -> fetch(p.manifestUrl,16384) },
                        installedCode,host.packageName,certificates(),Build.VERSION.SDK_INT)
                    val edit=prefs.edit().putLong("last_check",now)
                    if (best!=null) edit.putString("cached_manifest",best.raw).putString("cached_tag",best.pointer.tag)
                    else edit.remove("cached_manifest").remove("cached_tag")
                    edit.apply()
                    best
                }
            }
            host.runOnUiThread {
                busy=false
                if (!closed && !host.isDestroyed && !host.isFinishing) result.fold(
                    onSuccess={ notifyOffer(it,manual) },
                    onFailure={ if (manual && safeToPrompt()) Toast.makeText(host,"Could not confirm the latest update. No older download substituted. Check your connection and try again; your app still works offline.",Toast.LENGTH_LONG).show() }
                )
            }
        }
    }
    fun details() {
        // The banner may contain yesterday's offer: refresh before opening any download.
        check(true)
    }
    private fun showDetails() {
        val offer=available ?: return
        if (!safeToPrompt()) return
        prompt?.dismiss()
        prompt=AlertDialog.Builder(host).setTitle("RallyRun Next ${offer.pointer.version} available")
            .setMessage("Latest compatible debug build found · version code ${offer.code}\n\nUpdate directly to ${offer.pointer.version}; intermediate versions are not required. Download ${offer.pointer.apkName} privately inside RallyRun Next, not into browser Downloads. We check the complete APK's SHA-256, package, version and signing identity before offering it to Android. Keep the existing app installed; Android still asks before updating. You may need to allow installs from RallyRun Next.\n\nAfter a successful update, older verified installers in the app's private update folder are automatically removed (disable in Settings if desired). Current/newer installers stay. Browser downloads require a separate selection and deletion confirmation under Settings → Clean old APK downloads. No broad storage access.\n\nPublished debug releases in the newest 40 feed entries only, not unfinished CI builds.\n\nAPK SHA-256:\n${offer.sha256}")
            .setPositiveButton("Download update") { _,_ ->
                installers.download(offer)
            }.setNeutralButton("Later",null).setNegativeButton("Skip this version") { _,_ ->
                prefs.edit().putLong("skip_code",offer.code).apply();onOffer(null)
            }.show()
    }
    fun cleanupDownloads()=installers.pickOldDownloads()
    fun installerResult(requestCode: Int,resultCode: Int,data: android.content.Intent?): Boolean {
        if(requestCode!=UpdateInstallers.PICK_OLD_APKS) return false
        if(resultCode==Activity.RESULT_OK) host.window.decorView.post { installers.selection(data) }
        return true
    }
    fun pause() { prompt?.dismiss();prompt=null;installers.pause() }
    fun close() { closed=true;pause();installers.close();worker.shutdown() }
}
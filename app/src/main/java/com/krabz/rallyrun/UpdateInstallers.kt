package com.krabz.rallyrun

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Local-only installer storage/cleanup. No broad storage access, background installs or uploads. */
class UpdateInstallers(private val host: Activity,private val safe: () -> Boolean) {
    companion object { const val PICK_OLD_APKS=84 }
    private val worker=Executors.newSingleThreadExecutor()
    private val prefs=host.getSharedPreferences("rallyrun_updates",Activity.MODE_PRIVATE)
    private val directory get()=File(host.filesDir,"updates")
    @Volatile private var closed=false
    private var busy=false
    private var cleaned=false
    private var prompt: AlertDialog?=null
    // Some Android 9/10 archive parsers populate only the legacy certificate
    // field. Request both and retain exact signer-set matching, never guess.
    private val flags get()=PackageManager.GET_SIGNATURES or
        (if(Build.VERSION.SDK_INT>=28) PackageManager.GET_SIGNING_CERTIFICATES else 0)
    @Suppress("DEPRECATION")
    private fun identity(info: PackageInfo): InstallerIdentity {
        val modern=if(Build.VERSION.SDK_INT>=28) info.signingInfo?.apkContentsSigners else null
        val signatures=if(modern.isNullOrEmpty()) info.signatures else modern
        val signers=signatures.orEmpty().map { sha(it.toByteArray()) }.toSet()
        return InstallerIdentity(info.packageName,if(Build.VERSION.SDK_INT>=28) info.longVersionCode else info.versionCode.toLong(),signers)
    }
    fun installed()=identity(host.packageManager.getPackageInfo(host.packageName,flags))
    fun archive(file: File): InstallerIdentity?=runCatching {
        host.packageManager.getPackageArchiveInfo(file.absolutePath,flags)?.let { identity(it) }
    }.getOrNull()
    private fun sha(bytes: ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun digest(file: File): String {
        val hash=MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer=ByteArray(64*1024)
            while(true) { val n=input.read(buffer);if(n<0) break;check(!closed);hash.update(buffer,0,n) }
        }
        return hash.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    private fun ui(action: () -> Unit) { host.runOnUiThread { if(!closed && !host.isDestroyed && !host.isFinishing) action() } }
    private fun message(text: String) { Toast.makeText(host,text,Toast.LENGTH_LONG).show() }
    fun startup() {
        if(closed || cleaned || busy || !prefs.getBoolean("cleanup_managed",true)) return
        cleaned=true;busy=true
        worker.execute {
            val result=runCatching { ManagedInstallerStore(directory,::installed,::archive).cleanupOlder() }
            ui {
                busy=false
                result.getOrNull()?.let {
                    if(safe() && (it.removed>0 || it.failed>0)) message("Removed ${it.removed} older managed installers. ${it.failed} could not be removed. Current/newer APKs and other files kept.")
                }
            }
        }
    }
    private fun validate(file: File,offer: UpdateOffer) {
        check(file.length() in 1..InstallerCleanupPolicy.MAX_BYTES) { "Invalid installer size." }
        check(digest(file)==offer.sha256) { "Installer checksum mismatch. Nothing installed." }
        val current=installed();val apk=archive(file)
        check(apk!=null && current.packageName==UpdatePolicy.PACKAGE && apk.packageName==current.packageName &&
            apk.code==offer.code && apk.code>current.code && apk.signers==current.signers && current.signers.isNotEmpty()) {
            "Installer package, version or signing identity did not match. Nothing installed."
        }
    }
    private fun fetchApk(offer: UpdateOffer,target: File) {
        check(offer.pointer==UpdatePolicy.pointer(offer.pointer.tag) && Regex("[0-9a-f]{64}").matches(offer.sha256))
        var address=offer.pointer.apkUrl
        repeat(6) {
            check(!closed)
            val url=URL(address)
            check(url.protocol=="https" && url.userInfo==null && url.port in listOf(-1,443) &&
                url.host in setOf("github.com","release-assets.githubusercontent.com","objects.githubusercontent.com")) { "Unexpected installer download address." }
            val connection=url.openConnection() as HttpURLConnection
            try {
                connection.connectTimeout=10000;connection.readTimeout=15000;connection.instanceFollowRedirects=false
                connection.setRequestProperty("User-Agent","RallyRun-Next-Updater")
                connection.setRequestProperty("Accept","application/octet-stream")
                val code=connection.responseCode
                if(code in listOf(301,302,303,307,308)) {
                    address=URL(url,connection.getHeaderField("Location") ?: error("Missing download redirect")).toString()
                } else {
                    check(code==200) { "Installer download failed (HTTP $code). Try again later." }
                    check(connection.contentLength.toLong()<=InstallerCleanupPolicy.MAX_BYTES) { "Installer exceeds 128 MiB." }
                    connection.inputStream.use { input -> target.outputStream().use { output ->
                        val buffer=ByteArray(64*1024);var bytes=0L
                        while(true) {
                            check(!closed)
                            val n=input.read(buffer);if(n<0) break
                            bytes+=n;check(bytes<=InstallerCleanupPolicy.MAX_BYTES) { "Installer exceeds 128 MiB." }
                            output.write(buffer,0,n)
                        }
                    } }
                    validate(target,offer)
                    return
                }
            } finally { connection.disconnect() }
        }
        error("Too many installer download redirects.")
    }
    fun download(offer: UpdateOffer) {
        if(closed || busy || !safe()) { if(!closed) message("Wait for the current installer task and stay parked.");return }
        busy=true;message("Downloading and checking the installer. No copy will be added to Downloads.")
        worker.execute {
            val result=runCatching {
                check(directory.mkdirs() || directory.isDirectory)
                val target=File(directory,offer.pointer.apkName)
                if(target.exists()) validate(target,offer)
                else {
                    val partial=File(directory,"download.part")
                    try {
                        fetchApk(offer,partial)
                        check(partial.renameTo(target)) { "Could not keep the verified installer." }
                    } finally { partial.delete() }
                }
                target
            }
            ui {
                busy=false
                result.fold(onSuccess={ file -> if(safe()) showInstall(file,offer) else message("Installer ready. Check updates again while parked to install; it will reuse this copy.") },
                    onFailure={ message(it.message ?: "Download failed. Nothing installed; try again later.") })
            }
        }
    }
    private fun showInstall(file: File,offer: UpdateOffer) {
        if(!safe()) return
        prompt?.dismiss()
        prompt=AlertDialog.Builder(host).setTitle("Verified update ready")
            .setMessage("Install RallyRun Next ${offer.pointer.version}? Keep the app installed to preserve your data. Android still asks before updating. Older managed installers will be cleaned on a later app launch, once a newer version is actually installed. Current/newer APKs are kept.")
            .setNegativeButton("Later",null).setPositiveButton("Install") { _,_ ->
                if(!safe()) return@setPositiveButton
                try {
                    if(Build.VERSION.SDK_INT>=26 && !host.packageManager.canRequestPackageInstalls()) {
                        message("Allow installs from RallyRun Next, then return and check updates again. The downloaded copy will be reused.")
                        host.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:${host.packageName}")))
                    } else {
                        // The private file cannot be changed by another app. Android verifies the APK signature again.
                        check(file.isFile && (archive(file)?.code ?: 0)>installed().code)
                        val uri=FileProvider.getUriForFile(host,host.packageName+".installers",file)
                        host.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }
                } catch(_: Exception) { message("Could not open Android's installer. Nothing was removed; check updates to retry.") }
            }.show()
    }
    fun pickOldDownloads() {
        if(closed || busy || !safe()) { if(!closed) message("Finish the current task and clean installers while parked.");return }
        prompt?.dismiss()
        prompt=AlertDialog.Builder(host).setTitle("Clean old browser downloads")
            .setMessage("Android does not let this app silently scan your Downloads folder. Select older RallyRun Next APKs in the file picker (up to 40). We will check their package, signer and version locally, then show the exact list for confirmation. Current/newer, unrelated and unreadable files are kept. No folder access or uploads.")
            .setNegativeButton("Cancel",null).setPositiveButton("Choose APKs") { _,_ ->
                try {
                    host.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE);type="application/vnd.android.package-archive"
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    },PICK_OLD_APKS)
                } catch(_: Exception) { message("No compatible Android file picker is available. Remove old APKs with your Files app instead.") }
            }.show()
    }
    private data class Selected(val uri: Uri,val name: String,val code: Long,val hash: String)
    private fun inspect(uri: Uri): Selected? {
        if(uri.scheme!="content" || !DocumentsContract.isDocumentUri(host,uri)) return null
        val name=host.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use { cursor ->
            if(!cursor.moveToFirst()) return@use null
            val sizeIndex=cursor.getColumnIndex(OpenableColumns.SIZE)
            if(sizeIndex>=0 && !cursor.isNull(sizeIndex) && cursor.getLong(sizeIndex)>InstallerCleanupPolicy.MAX_BYTES) return@use null
            cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
        } ?: return null
        if(!InstallerCleanupPolicy.recognized(name)) return null
        val temp=File.createTempFile("installer-scan-",".apk",host.cacheDir)
        try {
            host.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { output ->
                val buffer=ByteArray(64*1024);var bytes=0L
                while(true) {
                    check(!closed)
                    val n=input.read(buffer);if(n<0) break
                    bytes+=n;check(bytes<=InstallerCleanupPolicy.MAX_BYTES)
                    output.write(buffer,0,n)
                }
            } } ?: return null
            val apk=archive(temp)
            if(!InstallerCleanupPolicy.older(name,apk,installed())) return null
            return Selected(uri,name,apk!!.code,digest(temp))
        } finally { temp.delete() }
    }
    fun selection(data: Intent?) {
        if(closed || busy || !safe() || data==null) return
        val uris=mutableListOf<Uri>()
        data.data?.let { uris+=it }
        data.clipData?.let { clip -> for(i in 0 until minOf(clip.itemCount,InstallerCleanupPolicy.MAX_SELECTION+1)) uris+=clip.getItemAt(i).uri }
        val selected=uris.distinct()
        if(selected.size>InstallerCleanupPolicy.MAX_SELECTION) { message("Select at most 40 APKs at a time. Nothing removed.");return }
        busy=true;message("Checking selected installers locally…")
        worker.execute {
            val candidates=selected.mapNotNull { runCatching { inspect(it) }.getOrNull() }
            ui {
                busy=false
                if(safe()) confirmSelected(candidates,selected.size-candidates.size)
            }
        }
    }
    private fun confirmSelected(candidates: List<Selected>,skipped: Int) {
        if(candidates.isEmpty()) { message("No verified older RallyRun Next APKs found. All selected files kept.");return }
        prompt?.dismiss()
        val detail=candidates.joinToString("\n") { "${it.name} · version code ${it.code}" }
        val scroll=android.widget.ScrollView(host).apply {
            addView(android.widget.TextView(host).apply {
                text="Permanently delete these ${candidates.size} older installers? This cannot be undone. Your installed app and saved data are not affected.\n\n$detail\n\n$skipped other selected files will be kept."
                setPadding(24,16,24,16)
            })
        }
        prompt=AlertDialog.Builder(host).setTitle("Delete older APKs?").setView(scroll)
            .setNegativeButton("Keep files",null).setPositiveButton("Delete ${candidates.size} APKs") { _,_ ->
                if(!safe() || busy) return@setPositiveButton
                busy=true
                worker.execute {
                    var removed=0
                    candidates.forEach { candidate ->
                        // Re-read before deletion: never delete a URI whose bytes/name/version changed after preview.
                        if(!closed && runCatching {
                            inspect(candidate.uri)==candidate && DocumentsContract.deleteDocument(host.contentResolver,candidate.uri)
                        }.getOrDefault(false)) removed++
                    }
                    ui { busy=false;message("Removed $removed older APKs. ${candidates.size-removed+skipped} selected files kept (ineligible, changed or deletion not allowed).") }
                }
            }.show()
    }
    fun pause() { prompt?.dismiss();prompt=null }
    fun close() { closed=true;pause();worker.shutdown() }
}
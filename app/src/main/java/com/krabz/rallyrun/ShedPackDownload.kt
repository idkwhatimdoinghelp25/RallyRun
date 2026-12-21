package com.krabz.rallyrun

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.security.MessageDigest
import java.util.UUID

/** User-initiated private staging. No token/URL logging, redirects, shared storage or automatic activation. */
class ShedPackDownload(context:Context) {
    private val app=context.applicationContext
    fun fetch(model:String,expandedBytes:Long,cancelled:()->Boolean,progress:(ShedPackProgress)->Unit={}):File {
        fun active() { check(!cancelled() && !Thread.currentThread().isInterrupted) { "Download stopped. Existing packs were kept." } }
        val expected=ShedDownloadRules.trusted(model)
        require(expandedBytes in 1..805306368)
        val root=File(app.noBackupFilesDir,"shed-downloads").apply { mkdirs() }
        require(root.usableSpace>expected.bytes+expandedBytes+30_000_000) { "Not enough private phone storage for the ZIP and installed PDFs. Existing packs were kept." }
        active()
        progress(ShedPackProgress(ShedPackPhase.ACCOUNT))
        val ticket=RingClient(app).shedPackTicket(model)
        ShedDownloadRules.verifyTicket(model,ticket.getString("model"),ticket.getInt("version"),ticket.getLong("bytes"),ticket.getString("sha256"))
        val uri=ShedDownloadRules.signedUrl(ticket.getString("url"))
        active()
        val connection=uri.toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout=15000;connection.readTimeout=30000
            connection.instanceFollowRedirects=false;connection.useCaches=false
            connection.setRequestProperty("Accept-Encoding","identity")
            connection.setRequestProperty("Cache-Control","no-store")
            // Deliberately no Authorization, apikey, cookie or account identifier here.
            require(connection.responseCode==200) { "Private download expired or is unavailable. Retry while parked; existing packs were kept." }
            val length=connection.getHeaderField("Content-Length")?.toLongOrNull()
            require(length==null || length==expected.bytes) { "Private pack size differs from this app's approved ZIP." }
            val file=File(root,"staging-${UUID.randomUUID()}.zip")
            val digest=MessageDigest.getInstance("SHA-256");var count=0L
            val deadline=android.os.SystemClock.elapsedRealtime()+30*60*1000
            var lastProgress=0L
            progress(ShedPackProgress(ShedPackPhase.DOWNLOAD,0,expected.bytes))
            connection.inputStream.use { input -> file.outputStream().use { output ->
                val buffer=ByteArray(32768)
                while(true) {
                    active();check(android.os.SystemClock.elapsedRealtime()<deadline) { "Download timed out; existing packs were kept." }
                    val n=input.read(buffer);if(n<0) break
                    count+=n;require(count<=expected.bytes) { "Private pack exceeds its approved size." }
                    digest.update(buffer,0,n);output.write(buffer,0,n)
                    val now=android.os.SystemClock.elapsedRealtime()
                    if(now-lastProgress>=150 || count==expected.bytes) {
                        lastProgress=now;progress(ShedPackProgress(ShedPackPhase.DOWNLOAD,count,expected.bytes))
                    }
                }
            } }
            active()
            progress(ShedPackProgress(ShedPackPhase.ZIP_CHECK))
            val hash=digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            require(count==expected.bytes && hash==expected.sha256) { "Private pack checksum failed. It was not installed; existing packs were kept." }
            return file
        } finally { connection.disconnect() }
    }
}
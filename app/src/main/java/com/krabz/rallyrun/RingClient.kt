package com.krabz.rallyrun

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Only a publishable key ships in the APK. Passwords are never persisted. */
class RingClient(context: Context) {
    companion object {
        private const val BASE="https://bhbbxauphhvgimbwclga.supabase.co"
        private const val KEY="sb_publishable_ozW02u2T60VJBF2NyGbZSg_AK_C4ADU"
        private const val ALIAS="rallyrun_ring_session_v1"
        private val lock=Any()
    }
    private val prefs=context.applicationContext.getSharedPreferences("rallyrun_ring_auth",Context.MODE_PRIVATE)
    // Recovery credentials remain in this dialog's memory until password update succeeds.
    private var recovery: JSONObject?=null
    private var recoveryVerifiedAt=0L
    private fun key(): SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS,null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun stored(): JSONObject? {
        val raw=prefs.getString("encrypted_session",null) ?: return null
        try {
            val parts=raw.split(":");require(parts.size==2)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)))
            return JSONObject(String(cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),Charsets.UTF_8))
        } catch (_: Exception) { error("Saved sign-in could not be opened. Sign in again; your local data is untouched.") }
    }
    private fun save(data: JSONObject) {
        val clean=JSONObject().put("access_token",data.getString("access_token"))
            .put("refresh_token",data.getString("refresh_token")).put("user_id",data.getJSONObject("user").getString("id"))
            .put("expires_at",System.currentTimeMillis()/1000+data.getLong("expires_in"))
        val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key())
        val encrypted=cipher.doFinal(clean.toString().toByteArray(Charsets.UTF_8))
        check(prefs.edit().putString("encrypted_session",Base64.encodeToString(cipher.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(encrypted,Base64.NO_WRAP)).commit()) { "Could not save sign-in securely. Please retry." }
    }
    private fun request(path: String, method: String="GET", body: JSONObject?=null, token: String?=null, prefer: String?=null): String {
        val c=URL(BASE+path).openConnection() as HttpURLConnection
        try {
            c.connectTimeout=15000;c.readTimeout=20000;c.instanceFollowRedirects=false;c.useCaches=false;c.requestMethod=method
            c.setRequestProperty("apikey",KEY);c.setRequestProperty("Content-Type","application/json")
            token?.let { c.setRequestProperty("Authorization","Bearer $it") }
            prefer?.let { c.setRequestProperty("Prefer",it) }
            if (body!=null) { c.doOutput=true;c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) } }
            val code=c.responseCode
            val bytes=(if (code in 200..299) c.inputStream else c.errorStream)?.use { stream ->
                val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(4096)
                while (true) { val n=stream.read(buffer);if (n<0) break;check(out.size()+n<=8_388_608) { "Response too large; try fewer shared items." };out.write(buffer,0,n) };out.toByteArray()
            } ?: byteArrayOf()
            val raw=String(bytes,Charsets.UTF_8)
            if (code !in 200..299) {
                val detail=runCatching { JSONObject(raw) }.getOrNull()
                if (detail?.optString("code") in listOf("PGRST205","PGRST202","42P01")) error("Ring database upgrade is missing. The owner must run the complete Friends/media SQL migration first, not just the founder assignment. Do not rerun the old setup or live fixture tests.")
                if (path.startsWith("/auth/") && code==429 && raw.contains("email",true)) error("This project's email-sending limit is reached. Wait before retrying; another phone or emulator will not reset it. Already confirmed? Use Sign in.")
                error((detail?.optString("msg")?.takeIf { it.isNotBlank() } ?: detail?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: detail?.optString("error_description")?.takeIf { it.isNotBlank() } ?: "Request failed (HTTP $code). Please retry.").take(240))
            }
            return raw
        } finally { c.disconnect() }
    }
    private fun session(): JSONObject {
        var s=stored() ?: error("Sign in first.")
        if (s.getLong("expires_at")<=System.currentTimeMillis()/1000+60) {
            save(JSONObject(request("/auth/v1/token?grant_type=refresh_token","POST",JSONObject().put("refresh_token",s.getString("refresh_token")))))
            s=stored()!!
        }
        return s
    }
    fun signedIn(): Boolean=synchronized(lock) { prefs.contains("encrypted_session") }
    fun signUp(email: String,password: String)=synchronized(lock) {
        require(email.isNotBlank() && password.length>=8) { "Enter your email and a password of at least 8 characters." }
        request("/auth/v1/signup","POST",JSONObject().put("email",email.trim()).put("password",password));Unit
    }
    fun signIn(email: String,password: String)=synchronized(lock) {
        save(JSONObject(request("/auth/v1/token?grant_type=password","POST",JSONObject().put("email",email.trim()).put("password",password))))
    }
    fun clearRecovery()=synchronized(lock) { recovery=null;recoveryVerifiedAt=0L }
    fun requestPasswordReset(email: String)=synchronized(lock) {
        require(RingRecovery.validEmail(email)) { "Enter your account email address first." }
        clearRecovery()
        request("/auth/v1/recover","POST",JSONObject().put("email",email.trim()));Unit
    }
    fun verifyRecoveryLink(link: String,email: String): String=synchronized(lock) {
        clearRecovery()
        require(RingRecovery.validEmail(email)) { "Enter the email address you requested recovery for." }
        val hash=RingRecovery.tokenHash(link) ?: error("Copy the ORIGINAL reset link from the email (long-press → Copy link), not the browser's localhost address. Only this app's Supabase recovery links are accepted.")
        val data=JSONObject(request("/auth/v1/verify","POST",JSONObject().put("token_hash",hash).put("type","recovery")))
        val verifiedEmail=data.getJSONObject("user").getString("email")
        require(verifiedEmail.equals(email.trim(),true)) { "That reset link belongs to a different email address. Request a fresh link for your account." }
        require(data.getString("access_token").isNotBlank() && data.getString("refresh_token").isNotBlank()) { "Recovery verification did not return a session. Request a fresh link." }
        recovery=data;recoveryVerifiedAt=System.currentTimeMillis()/1000
        verifiedEmail
    }
    fun finishPasswordReset(password: String,confirmation: String)=synchronized(lock) {
        require(RingRecovery.validPassword(password,confirmation)) { "Use matching passwords of 8–256 characters." }
        val data=recovery ?: error("Verify the reset link first.")
        val elapsed=System.currentTimeMillis()/1000-recoveryVerifiedAt
        val remaining=data.getLong("expires_in")-elapsed
        check(remaining>30) { "Recovery session expired. Request a new email and verify its link." }
        val user=JSONObject(request("/auth/v1/user","PUT",JSONObject().put("password",password),data.getString("access_token")))
        // Do not overwrite an existing sign-in until the server accepts the new password.
        data.put("user",user).put("expires_in",remaining)
        try { save(data) } catch (_: Exception) {
            error("Password changed, but sign-in could not be saved securely. Return to Sign in and use your NEW password. Local items are unchanged.")
        } finally { clearRecovery() }
        Unit
    }
    fun signOut()=synchronized(lock) {
        val s=session();request("/auth/v1/logout?scope=local","POST",JSONObject(),s.getString("access_token"))
        check(prefs.edit().remove("encrypted_session").commit()) { "Could not clear the saved session. Please retry." }
    }
    fun rpc(name: String,data: JSONObject)=synchronized(lock) {
        val s=session();request("/rest/v1/rpc/$name","POST",data,s.getString("access_token"));Unit
    }
    fun rows(table: String,query: String=""): JSONArray=synchronized(lock) {
        require(table in listOf("ring_accounts","ring_profiles","ring_connections","ring_posts","ring_media"))
        val s=session();JSONArray(request("/rest/v1/$table?select=*&$query",token=s.getString("access_token")))
    }
    fun me(): String=synchronized(lock) { session().getString("user_id") }
    /** Account token goes only to the existing account origin, never to GitHub/CDN. */
    fun shedPackTicket(model: String): JSONObject=synchronized(lock) {
        ShedModelRules.requireAvailable(model)
        val s=session()
        JSONObject(request("/functions/v1/shed-pack-ticket","POST",JSONObject().put("model",model),s.getString("access_token")))
    }
    fun publishMedia(postId: String,media: PreparedRingMedia): Unit=synchronized(lock) {
        val s=session();java.util.UUID.fromString(postId)
        require(RingMediaRules.validSize(media.bytes.size.toLong()))
        val id=java.util.UUID.randomUUID().toString()
        val owner=s.getString("user_id");val path=RingMediaRules.path(owner,id,media.mime)
        val metadata=JSONObject().put("id",id).put("post_id",postId).put("owner_id",owner)
            .put("mime",media.mime).put("byte_size",media.bytes.size).put("sha256",media.digest).put("object_path",path).put("is_shared",false)
        request("/rest/v1/ring_media","POST",metadata,s.getString("access_token"),"return=representation")
        // An interrupted upload leaves hidden metadata; it never grants a friend a partial file.
        storage(path,"POST",s.getString("access_token"),media.bytes,media.mime)
        val readback=storage(path,"GET",s.getString("access_token"))
        check(readback.contentEquals(media.bytes)) { "Could not verify media upload. It remains hidden; refresh before retrying." }
        request("/rest/v1/ring_media?id=eq.$id&owner_id=eq.$owner","PATCH",JSONObject().put("is_shared",true),s.getString("access_token"),"return=representation")
        val confirmed=JSONArray(request("/rest/v1/ring_media?select=*&id=eq.$id",token=s.getString("access_token")))
        check(confirmed.length()==1 && confirmed.getJSONObject(0).getBoolean("is_shared")) { "Could not verify media publication. Refresh before retrying." }
    }
    fun hideMedia(id: String)=synchronized(lock) {
        java.util.UUID.fromString(id);val s=session()
        val result=JSONArray(request("/rest/v1/ring_media?id=eq.$id&owner_id=eq.${s.getString("user_id")}","PATCH",JSONObject().put("is_shared",false),s.getString("access_token"),"return=representation"))
        check(result.length()==1 && !result.getJSONObject(0).getBoolean("is_shared")) { "Could not verify the attachment was hidden." }
        val confirmed=JSONArray(request("/rest/v1/ring_media?select=is_shared&id=eq.$id",token=s.getString("access_token")))
        check(confirmed.length()==1 && !confirmed.getJSONObject(0).getBoolean("is_shared")) { "Refresh before retrying." }
    }
    fun downloadMedia(id: String): PreparedRingMedia=synchronized(lock) {
        java.util.UUID.fromString(id);val s=session()
        val m=JSONArray(request("/rest/v1/ring_media?select=*&id=eq.$id",token=s.getString("access_token"))).optJSONObject(0)
            ?: error("This media is no longer shared with you.")
        val path=RingMediaRules.path(m.getString("owner_id"),m.getString("id"),m.getString("mime"))
        check(path==m.getString("object_path") && RingMediaRules.validSize(m.getLong("byte_size")))
        val bytes=storage(path,"GET",s.getString("access_token"))
        val prepared=PreparedRingMedia(bytes,m.getString("mime"))
        check(bytes.size.toLong()==m.getLong("byte_size") && prepared.digest==m.getString("sha256")) { "Media integrity check failed." }
        prepared
    }
    private fun storage(path: String,method: String,token: String,body: ByteArray?=null,mime: String?=null): ByteArray {
        require(Regex("[0-9a-f-]{36}/[0-9a-f-]{36}\\.(jpg|mp4)").matches(path))
        val prefix=if(method=="GET") "/storage/v1/object/authenticated/" else "/storage/v1/object/"
        val c=URL(BASE+prefix+RingMediaRules.BUCKET+"/"+path).openConnection() as HttpURLConnection
        try {
            c.connectTimeout=15000;c.readTimeout=60000;c.instanceFollowRedirects=false;c.useCaches=false;c.requestMethod=method
            c.setRequestProperty("apikey",KEY);c.setRequestProperty("Authorization","Bearer $token")
            c.setRequestProperty("Cache-Control","no-store")
            if(body!=null) { c.setRequestProperty("Content-Type",mime);c.setRequestProperty("x-upsert","false");c.doOutput=true;c.setFixedLengthStreamingMode(body.size);c.outputStream.use { it.write(body) } }
            val code=c.responseCode
            if(code !in 200..299) error("Private media request failed (HTTP $code). Check the media migration, sign-in and sharing access; uploads are limited to 6 MiB. Nothing local was changed.")
            return c.inputStream.use { input ->
                val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
                while(true) { val n=input.read(buffer);if(n<0) break;check(out.size()+n<=RingMediaRules.MAX_BYTES) { "Media response too large." };out.write(buffer,0,n) };out.toByteArray()
            }
        } finally { c.disconnect() }
    }
    /** Upload all prepared media first; reuse immutable bytes instead of burning slots on refresh. */
    fun publishCard(p: RingPublication,prepared: List<PreparedRingCardMedia>)=synchronized(lock) {
        val card=RingCards.decode(p.body,p.kind) ?: error("Invalid shared card.")
        val s=session();val owner=s.getString("user_id")
        val query="owner_id=eq.$owner&kind=eq.${p.kind}&source_id=eq.${java.net.URLEncoder.encode(p.sourceId,"UTF-8")}" 
        var posts=JSONArray(request("/rest/v1/ring_posts?select=*&$query",token=s.getString("access_token")))
        if(posts.length()==0) {
            // A failed first upload leaves only an owner-visible hidden placeholder.
            posts=JSONArray(request("/rest/v1/ring_posts","POST",JSONObject().put("owner_id",owner).put("kind",p.kind)
                .put("source_id",p.sourceId).put("title",p.title).put("body",p.body).put("is_shared",false),s.getString("access_token"),"return=representation"))
        }
        val post=posts.getJSONObject(0).getString("id");java.util.UUID.fromString(post)
        val existing=JSONArray(request("/rest/v1/ring_media?select=*&post_id=eq.$post&owner_id=eq.$owner&limit=9",token=s.getString("access_token")))
        val rows=(0 until existing.length()).map { existing.getJSONObject(it) }.toMutableList()
        val unique=prepared.distinctBy { it.source.choice.uri }
        val missing=unique.filter { item -> rows.none { it.getString("sha256")==item.media.digest && it.getString("mime")==item.media.mime && it.getLong("byte_size")==item.media.bytes.size.toLong() } }.distinctBy { it.media.digest to it.media.mime }
        check(rows.size+missing.size<=RingMediaRules.MAX_PER_POST) { "This item has no room for its current media (eight slots, including old/hidden uploads). Existing shared card was kept. Cloud cleanup is not available yet." }
        // Validate final body length before any upload, with maximum-size UUID references.
        val refs=JSONArray()
        for(item in prepared) refs.put(JSONObject().put("id","00000000-0000-0000-0000-000000000000").put("role",item.source.role).put("label",item.source.choice.label.take(160)).put("mime",item.media.mime))
        card.put("media",refs)
        check(card.toString().length<=20000) { "Full card exceeds the cloud text limit; nothing was truncated." }
        for(item in unique) {
            val media=item.media
            var row=rows.firstOrNull { it.getString("sha256")==media.digest && it.getString("mime")==media.mime && it.getLong("byte_size")==media.bytes.size.toLong() }
            if(row==null) {
                val id=java.util.UUID.randomUUID().toString();val path=RingMediaRules.path(owner,id,media.mime)
                row=JSONObject().put("id",id).put("post_id",post).put("owner_id",owner).put("mime",media.mime)
                    .put("byte_size",media.bytes.size).put("sha256",media.digest).put("object_path",path).put("is_shared",false)
                request("/rest/v1/ring_media","POST",row,s.getString("access_token"),"return=representation")
                storage(path,"POST",s.getString("access_token"),media.bytes,media.mime)
                rows.add(row)
            }
            // Also detect incomplete old rows; never publish a cover whose object is missing.
            val path=RingMediaRules.path(owner,row.getString("id"),media.mime)
            check(row.getString("object_path")==path && storage(path,"GET",s.getString("access_token")).contentEquals(media.bytes)) { "Could not verify a card photo/video. Existing card was kept; refresh before retrying." }
        }
        val actual=JSONArray()
        for(item in prepared) {
            val row=rows.first { it.getString("sha256")==item.media.digest && it.getString("mime")==item.media.mime }
            val id=row.getString("id")
            if(!row.getBoolean("is_shared")) {
                val changed=JSONArray(request("/rest/v1/ring_media?id=eq.$id&owner_id=eq.$owner","PATCH",JSONObject().put("is_shared",true),s.getString("access_token"),"return=representation"))
                check(changed.length()==1 && changed.getJSONObject(0).getBoolean("is_shared")) { "Could not enable a card attachment. Refresh before retrying." }
                row.put("is_shared",true)
            }
            actual.put(JSONObject().put("id",id).put("role",item.source.role).put("label",item.source.choice.label.take(160)).put("mime",item.media.mime))
        }
        card.put("media",actual)
        publish(p.copy(body=card.toString()))
        val currentIds=RingCards.media(card).map { it.getString("id") }.toSet()
        // Refresh means today's displayed media, not every photo ever attached to this item.
        // Hiding is reversible metadata only; immutable private files are retained.
        for(old in rows.filter { it.getBoolean("is_shared") && it.getString("id") !in currentIds }) hideMedia(old.getString("id"))
        val verify=JSONArray(request("/rest/v1/ring_media?select=*&post_id=eq.$post&owner_id=eq.$owner&limit=9",token=s.getString("access_token")))
        val verified=(0 until verify.length()).map { verify.getJSONObject(it) }
        for(ref in RingCards.media(card)) check(verified.any { it.getString("id")==ref.getString("id") && it.getBoolean("is_shared") }) { "Card media readback did not verify. Refresh before retrying." }
        check(verified.none { it.getBoolean("is_shared") && it.getString("id") !in currentIds }) { "A previous attachment could not be hidden. Refresh before retrying." }
        Unit
    }
    fun publish(p: RingPublication)=synchronized(lock) {
        val s=session()
        val result=request("/rest/v1/ring_posts?on_conflict=owner_id,kind,source_id","POST",JSONObject()
            .put("owner_id",s.getString("user_id")).put("kind",p.kind).put("source_id",p.sourceId)
            .put("title",p.title).put("body",p.body).put("is_shared",true),s.getString("access_token"),"resolution=merge-duplicates,return=representation")
        val id=JSONArray(result).getJSONObject(0).getString("id");java.util.UUID.fromString(id)
        val confirmed=JSONArray(request("/rest/v1/ring_posts?select=*&id=eq.$id",token=s.getString("access_token"))).getJSONObject(0)
        check(confirmed.getString("title")==p.title && confirmed.getString("body")==p.body && confirmed.getBoolean("is_shared")) { "Could not verify publication. Refresh before retrying." }
    }
    /** Called only from the confirmed combined-delete action, before local removal. */
    fun stopSharingSource(kind: String, sourceId: String)=synchronized(lock) {
        require(kind in listOf("trip","car"));java.util.UUID.fromString(sourceId)
        val owner=me()
        val query="owner_id=eq.$owner&kind=eq.$kind&source_id=eq.$sourceId&is_shared=eq.true"
        val before=rows("ring_posts",query)
        val matches=CollectionActions.matching((0 until before.length()).map { before.getJSONObject(it) },owner,kind,sourceId)
        for(post in matches) hide(post.getString("id"))
        check(rows("ring_posts",query).length()==0 && me()==owner) { "Could not verify sharing stopped. Your local entry was kept." }
    }
    fun hide(id: String)=synchronized(lock) {
        val s=session();java.util.UUID.fromString(id)
        val result=request("/rest/v1/ring_posts?id=eq.$id&owner_id=eq.${s.getString("user_id")}","PATCH",JSONObject().put("is_shared",false),s.getString("access_token"),"return=representation")
        check(JSONArray(result).length()==1) { "Shared item was not changed. Refresh and try again." }
        val confirmed=JSONArray(request("/rest/v1/ring_posts?select=is_shared&id=eq.$id",token=s.getString("access_token")))
        check(confirmed.length()==1 && !confirmed.getJSONObject(0).getBoolean("is_shared")) { "Could not verify sharing stopped. Refresh before retrying." }
    }
}
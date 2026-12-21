package com.krabz.rallyrun

import android.content.Context
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipInputStream

/** No account client, uploader, analytics or reference from any Ring publication path. */
class ShedStore(context: Context) {
    private val prefs=context.getSharedPreferences("rallyrun_shed_private",Context.MODE_PRIVATE)
    private fun key(id: String): String { require(id.isNotBlank() && id.length<=80);return "car:$id" }
    fun read(id: String)=prefs.getString(key(id),null)?.let { ShedRules.decode(it) } ?: ShedDetails()
    fun write(id: String,details: ShedDetails) {
        val encoded=ShedRules.encode(details)
        val storageKey=key(id);val prior=prefs.getString(storageKey,null)
        if(!prefs.edit().putString(storageKey,encoded).commit()) {
            prefs.edit().putString(storageKey,prior).commit()
            error("Couldn't save private diagnostic details. Existing data was kept; please retry.")
        }
        check(prefs.getString(storageKey,null)==encoded) { "Couldn't verify private diagnostic details." }
    }
    fun selectedCar()=prefs.getString("selected_car",null)
    fun selectCar(id: String) { key(id);prefs.edit().putString("selected_car",id).apply() }
    fun installedFolder()=prefs.getString("installed_folder",null)
    fun activePackId()=prefs.getString("active_pack_id",null)
    fun system(carId:String?,model:String):String {
        if(carId==null) return ShedSystemScope.ALL
        key(carId);ShedModelRules.requireAvailable(model)
        return prefs.getString("system_profile_v1:$carId:$model",null)?.also { ShedSystemScope.requireValid(it) } ?: ShedSystemScope.ALL
    }
    fun selectSystem(carId:String,model:String,system:String) {
        key(carId);ShedModelRules.requireAvailable(model);ShedSystemScope.requireValid(system)
        val name="system_profile_v1:$carId:$model";val prior=prefs.getString(name,null)
        if(!prefs.edit().putString(name,system).commit()) {
            prefs.edit().putString(name,prior).commit();error("Could not save the system choice; previous selection was kept.")
        }
        check(prefs.getString(name,null)==system)
    }
    private fun engineKey(carId:String,model:String):String {
        key(carId);ShedModelRules.requireAvailable(model)
        return "engine_profile_v1:$carId:$model"
    }
    fun engine(carId:String?,model:String):String? {
        if(carId==null) return null
        val value=prefs.getString(engineKey(carId,model),null)
        return value?.takeIf { id -> ShedEngineScope.choices(model).any { it.id==id } }
    }
    fun selectEngine(carId:String,model:String,engine:String) {
        require(ShedEngineScope.choices(model).any { it.id==engine }) { "Choose an engine for this model." }
        val name=engineKey(carId,model);val prior=prefs.getString(name,null)
        if(!prefs.edit().putString(name,engine).commit()) {
            prefs.edit().putString(name,prior).commit()
            error("Could not save the engine choice; previous selection was kept.")
        }
        check(prefs.getString(name,null)==engine) { "Could not verify the engine choice." }
    }
    fun selectActivePack(id:String) {
        require(installedPacks().any { it.id==id }) { "Select an installed pack." }
        val prior=prefs.getString("active_pack_id",null)
        if(!prefs.edit().putString("active_pack_id",id).commit()) {
            prefs.edit().putString("active_pack_id",prior).commit()
            error("Could not save active pack; previous selection was kept.")
        }
        check(prefs.getString("active_pack_id",null)==id)
    }
    fun installedPacks():List<ShedInstalledPack> {
        val packs=mutableListOf<ShedInstalledPack>()
        for(model in ShedModelRules.models.filter { it in ShedModelRules.available }) {
            modelFolder(model)?.let { folder -> packs.add(ShedInstalledPack(
                ShedPackSelection.modelId(model),"Holden $model · full reference library",model,folder,
                diagnosticMap=if(model=="VX") ShedPackSelection.VX_MAP else null)) }
        }
        installedFolder()?.let { packs.add(ShedInstalledPack(ShedRules.PACK,
            "Holden VX NA V6 · legacy diagnostic preview","VX",it,ShedPackSelection.VX_MAP,legacy=true)) }
        return packs
    }
    fun modelFolder(model: String): String? { ShedModelRules.requireAvailable(model);return prefs.getString("model_folder_$model",null) }
    fun installModel(model: String,folder: String) {
        ShedModelRules.requireAvailable(model)
        require(folder.matches(Regex("pack-[a-f0-9-]{36}")))
        val key="model_folder_$model";val prior=prefs.getString(key,null)
        if(!prefs.edit().putString(key,folder).commit()) {
            prefs.edit().putString(key,prior).commit();error("Could not activate this model pack; previous selection was kept.")
        }
        check(prefs.getString(key,null)==folder)
    }
    fun installed(folder: String) {
        val prior=prefs.getString("installed_folder",null)
        if(!prefs.edit().putString("installed_folder",folder).commit()) {
            prefs.edit().putString("installed_folder",prior).commit();error("Couldn't activate the pack. Previous selection was kept.")
        }
    }
    fun prompted()=prefs.getBoolean("setup_prompt_v1",false)
    fun markPrompted() { prefs.edit().putBoolean("setup_prompt_v1",true).apply() }
}

data class ShedPackDocument(val id: String,val size: Long,val sha256: String)

/** Exact allowlist + per-file byte limit and digest; no path from the ZIP is used as a filesystem path. */
object ShedPackImport {
    fun install(input: InputStream, root: File, expected: List<ShedPackDocument>,cancelled:()->Boolean={false},progress:(Int,Int)->Unit={_,_->}): File {
        fun active() { check(!cancelled() && !Thread.currentThread().isInterrupted) { "Installation stopped. Previous packs were kept." } }
        active()
        require(expected.isNotEmpty() && expected.size<=1000)
        require(expected.all { it.id.matches(Regex("[a-z0-9_]{1,80}")) && it.size in 1..67108864 && it.sha256.matches(Regex("[a-f0-9]{64}")) })
        require(expected.sumOf { it.size }<=805306368) { "Model pack is too large." }
        require(expected.map { it.id }.distinct().size==expected.size) { "Duplicate document in the trusted pack index." }
        root.mkdirs();val output=File(root,"pack-"+UUID.randomUUID().toString())
        check(output.mkdir()) { "Couldn't create private manual-pack storage." }
        val docs=expected.associateBy { it.id+".pdf" };require(docs.size==expected.size)
        val seen=mutableSetOf<String>();val buffer=ByteArray(32768)
        progress(0,expected.size)
        ZipInputStream(input).use { zip ->
            while(true) {
                active()
                val entry=zip.nextEntry ?: break
                val doc=docs[entry.name] ?: error("Not the supported manual pack. Unexpected document; nothing was activated.")
                require(!entry.isDirectory && seen.add(entry.name)) { "Duplicate/invalid document in pack." }
                var length=0L;val digest=MessageDigest.getInstance("SHA-256")
                File(output,doc.id+".pdf").outputStream().use { file ->
                    while(true) {
                        active()
                        val count=zip.read(buffer);if(count<0) break
                        length+=count;require(length<=doc.size) { "Manual document is too large; pack was not activated." }
                        digest.update(buffer,0,count);file.write(buffer,0,count)
                    }
                }
                val hash=digest.digest().joinToString("") { "%02x".format(it) }
                require(length==doc.size && hash==doc.sha256) { "Manual differs from the indexed source version; pack was not activated." }
                zip.closeEntry()
                progress(seen.size,expected.size)
            }
        }
        require(seen.size==expected.size) { "Manual pack is incomplete; previous selection is unchanged." }
        active()
        return output
    }
    fun resolve(root: File,folder: String?,doc: String): File {
        require(folder!=null && folder.matches(Regex("pack-[a-f0-9-]{36}"))) { "Import the offline manual pack first." }
        require(doc.matches(Regex("[a-z0-9_]+")))
        val file=File(File(root,folder),"$doc.pdf")
        require(file.canonicalFile.parentFile?.parentFile==root.canonicalFile && file.isFile) { "Mapped PDF is missing. Import the manual pack again." }
        return file
    }
}
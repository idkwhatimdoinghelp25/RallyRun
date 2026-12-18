package com.krabz.rallyrun

data class InstallerIdentity(val packageName: String,val code: Long,val signers: Set<String>)

/** A filename is a filter, never proof that an APK belongs to this app. */
object InstallerCleanupPolicy {
    const val MAX_BYTES=128L*1024*1024
    const val MAX_SELECTION=40
    private val name=Regex("RallyRun-Next-debug-v[0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,5}(?: \\([0-9]{1,5}\\))?\\.apk")
    fun recognized(fileName: String)=name.matches(fileName)
    fun older(fileName: String,archive: InstallerIdentity?,installed: InstallerIdentity): Boolean =
        recognized(fileName) && archive!=null && installed.packageName==UpdatePolicy.PACKAGE &&
            archive.packageName==installed.packageName && installed.signers.isNotEmpty() &&
            archive.signers==installed.signers && archive.code>0 && archive.code<installed.code
}
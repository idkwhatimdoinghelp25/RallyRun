package com.krabz.rallyrun

import java.io.File

data class InstallerCleanupResult(val removed: Int,val failed: Int)

/** Never walks Downloads or any user-selected directory. Only our private update folder. */
class ManagedInstallerStore(private val directory: File,
    private val installed: () -> InstallerIdentity,
    private val identify: (File) -> InstallerIdentity?) {
    fun cleanupOlder(): InstallerCleanupResult {
        val current=installed()
        var removed=0;var failed=0
        val root=directory.canonicalFile
        directory.listFiles().orEmpty().take(200).forEach { file ->
            val eligible=runCatching {
                file.isFile && file.canonicalFile==File(root,file.name) &&
                    file.length() in 1..InstallerCleanupPolicy.MAX_BYTES &&
                    InstallerCleanupPolicy.recognized(file.name) &&
                    InstallerCleanupPolicy.older(file.name,identify(file),current)
            }.getOrDefault(false)
            if(eligible) {
                if(runCatching { file.delete() }.getOrDefault(false)) removed++ else failed++
            }
        }
        return InstallerCleanupResult(removed,failed)
    }
}
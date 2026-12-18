package com.krabz.rallyrun

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class InstallerCleanupTest {
    private val installed=InstallerIdentity(UpdatePolicy.PACKAGE,29,setOf("known-signer"))
    private val old=installed.copy(code=28)
    private val name="RallyRun-Next-debug-v0.28.0.apk"
    @Test fun oldMatchingNextInstallerIsEligible() { assertTrue(InstallerCleanupPolicy.older(name,old,installed)) }
    @Test fun currentAndNewerInstallersAreKept() {
        assertFalse(InstallerCleanupPolicy.older(name,installed,installed))
        assertFalse(InstallerCleanupPolicy.older(name,installed.copy(code=30),installed))
    }
    @Test fun actualVersionCodeWinsOverMisleadingFilename() {
        assertFalse(InstallerCleanupPolicy.older("RallyRun-Next-debug-v0.1.0.apk",installed,installed))
        assertTrue(InstallerCleanupPolicy.older("RallyRun-Next-debug-v9.99.0.apk",old,installed))
    }
    @Test fun previewAndOtherPackagesAreKept() {
        assertFalse(InstallerCleanupPolicy.older(name,old.copy(packageName="com.krabz.rallyrun"),installed))
        assertFalse(InstallerCleanupPolicy.older(name,old.copy(packageName="another.app"),installed))
        assertFalse(InstallerCleanupPolicy.older(name,old,installed.copy(packageName="another.app")))
    }
    @Test fun wrongMissingAndMultipleSignersAreKept() {
        listOf(emptySet(),setOf("other-signer"),setOf("known-signer","other")).forEach {
            assertFalse(InstallerCleanupPolicy.older(name,old.copy(signers=it),installed))
        }
        assertFalse(InstallerCleanupPolicy.older(name,old,installed.copy(signers=emptySet())))
    }
    @Test fun corruptUnidentifiedAndZeroCodeFilesAreKept() {
        assertFalse(InstallerCleanupPolicy.older(name,null,installed))
        assertFalse(InstallerCleanupPolicy.older(name,old.copy(code=0),installed))
    }
    @Test fun browserDuplicateSuffixIsRecognized() {
        assertTrue(InstallerCleanupPolicy.recognized("RallyRun-Next-debug-v0.27.0 (11).apk"))
    }
    @Test fun arbitraryNamesTraversalAndNonApksAreRejected() {
        listOf("other.apk","RallyRun-Next-debug-v0.28.0.apk.zip","../$name","/tmp/$name",
            "RallyRun-Next-debug-v0.28.0.apk?test", "photo.jpg", "download.part").forEach {
            assertFalse(it,InstallerCleanupPolicy.recognized(it))
        }
    }
    private fun storeTest(test: (File,File) -> Unit) {
        val root=Files.createTempDirectory("rallyrun-installer-test").toFile()
        val managed=File(root,"updates").apply { mkdir() }
        try { test(root,managed) } finally { root.deleteRecursively() }
    }
    @Test fun storeDeletesOnlyEligibleTopLevelApks()=storeTest { root,managed ->
        val older=File(managed,name).apply { writeText("old") }
        val current=File(managed,"RallyRun-Next-debug-v0.29.0.apk").apply { writeText("current") }
        val newer=File(managed,"RallyRun-Next-debug-v0.30.0.apk").apply { writeText("newer") }
        val unrelated=File(managed,"trip.json").apply { writeText("trip data") }
        val nested=File(managed,"nested").apply { mkdir() }.let { File(it,name).apply { writeText("nested") } }
        val outside=File(root,name).apply { writeText("browser download") }
        val store=ManagedInstallerStore(managed,{ installed }) { file ->
            when(file) { older -> old;current -> installed;newer -> installed.copy(code=30);else -> error("Must not inspect unrelated data") }
        }
        assertEquals(InstallerCleanupResult(1,0),store.cleanupOlder())
        assertFalse(older.exists())
        listOf(current,newer,unrelated,nested,outside).forEach { assertTrue(it.name,it.exists()) }
        assertEquals(InstallerCleanupResult(0,0),store.cleanupOlder())
    }
    @Test fun failedInspectionNeverDeletesFile()=storeTest { _,managed ->
        val apk=File(managed,name).apply { writeText("unreadable") }
        assertEquals(InstallerCleanupResult(0,0),ManagedInstallerStore(managed,{installed}) { error("bad APK") }.cleanupOlder())
        assertTrue(apk.exists())
    }
    @Test fun symlinksDoNotDeleteOrExposeFilesOutsideManagedFolder()=storeTest { root,managed ->
        val outside=File(root,"private-trip.json").apply { writeText("preserve") }
        val link=File(managed,name)
        Files.createSymbolicLink(link.toPath(),outside.toPath())
        assertEquals(InstallerCleanupResult(0,0),ManagedInstallerStore(managed,{installed}) { old }.cleanupOlder())
        assertTrue(link.exists());assertEquals("preserve",outside.readText())
    }
    @Test fun emptyAndNonexistentFoldersAreSafe()=storeTest { root,managed ->
        assertEquals(InstallerCleanupResult(0,0),ManagedInstallerStore(managed,{installed}) { old }.cleanupOlder())
        assertEquals(InstallerCleanupResult(0,0),ManagedInstallerStore(File(root,"missing"),{installed}) { old }.cleanupOlder())
    }
}
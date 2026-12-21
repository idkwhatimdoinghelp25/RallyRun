package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ShedPackProgressTest {
    @Test fun byteProgressHasHonestPercentAndReadableUnits() {
        val p=ShedPackProgress(ShedPackPhase.DOWNLOAD,25000000,100000000)
        assertEquals(25,p.percent);assertTrue(p.label.contains("25.0 / 100.0 MB"))
    }
    @Test fun transferFinishDoesNotPretendInstallationFinished() {
        assertEquals(100,ShedPackProgress(ShedPackPhase.DOWNLOAD,100,100).percent)
        assertNull(ShedPackProgress(ShedPackPhase.ZIP_CHECK).percent)
        assertEquals(50,ShedPackProgress(ShedPackPhase.INSTALL,2,4).percent)
        assertNull(ShedPackProgress(ShedPackPhase.ACTIVATE).percent)
    }
    @Test(expected=IllegalArgumentException::class) fun overshootCannotBeDisplayedAsValidProgress() {
        ShedPackProgress(ShedPackPhase.DOWNLOAD,101,100)
    }
    private fun fixture():Pair<ByteArray,List<ShedPackDocument>> {
        val data="%PDF-synthetic-progress-test".toByteArray()
        val hash=MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        val docs=listOf("one","two").map { ShedPackDocument(it,data.size.toLong(),hash) }
        val out=ByteArrayOutputStream()
        ZipOutputStream(out).use { zip -> for(d in docs) {
            zip.putNextEntry(ZipEntry(d.id+".pdf"));zip.write(data);zip.closeEntry()
        } }
        return out.toByteArray() to docs
    }
    @Test fun importerReportsOnlyVerifiedDocumentsAndLeavesPriorDataAlone() {
        val (zip,docs)=fixture();val root=Files.createTempDirectory("shed-progress").toFile()
        val prior=java.io.File(root,"prior-data").apply { writeText("keep") }
        val progress=mutableListOf<Pair<Int,Int>>()
        val installed=ShedPackImport.install(ByteArrayInputStream(zip),root,docs,progress={done,total -> progress.add(done to total)})
        assertEquals(listOf(0 to 2,1 to 2,2 to 2),progress)
        assertTrue(java.io.File(installed,"two.pdf").isFile);assertEquals("keep",prior.readText())
    }
    @Test fun cancellationStopsDuringImportWithoutReturningAnActivatableFolder() {
        val (zip,docs)=fixture();var stop=false;var returned=false
        try {
            ShedPackImport.install(ByteArrayInputStream(zip),Files.createTempDirectory("shed-cancel").toFile(),docs,
                cancelled={stop},progress={done,_ -> if(done==1) stop=true})
            returned=true
        } catch(e:IllegalStateException) { assertTrue(e.message!!.contains("stopped")) }
        assertFalse(returned)
    }
}
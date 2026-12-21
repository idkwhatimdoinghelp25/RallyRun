package com.krabz.rallyrun

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.UUID

class ShedDiagnosticSourcesTest {
    private fun preview()=JSONObject().put("documents",JSONObject().put("tables",JSONObject()
        .put("size",10).put("pages",2).put("sha256","a".repeat(64))))
    private fun row()=JSONObject().put("id","doc_tables").put("size",10).put("pages",2).put("sha256","a".repeat(64))
    private fun vx(rows:JSONArray=JSONArray().put(row()))=JSONObject().put("model","VX").put("status","reference").put("documents",rows)
    @Test fun fullVxCanReuseOnlyExactlyMatchingPdfIdentity() {
        assertEquals("doc_tables",ShedDiagnosticSources(preview(),vx()).modelDocument("tables"))
        for((key,value) in listOf("size" to 11,"pages" to 3,"sha256" to "b".repeat(64))) {
            assertNull(ShedDiagnosticSources(preview(),vx(JSONArray().put(row().put(key,value)))).modelDocument("tables"))
        }
    }
    @Test(expected=IllegalArgumentException::class) fun anotherModelsIdenticalLookingDocCannotBeUsed() {
        ShedDiagnosticSources(preview(),vx().put("model","VT"))
    }
    @Test fun absentAndDuplicatePdfMappingsAreUnavailableNotGuessed() {
        assertNull(ShedDiagnosticSources(preview(),vx(JSONArray())).modelDocument("tables"))
        assertNull(ShedDiagnosticSources(preview(),vx(JSONArray().put(row()).put(row().put("id","duplicate")))).modelDocument("tables"))
    }
    @Test fun selectedFolderOnlyIsUsedEvenWhenAnotherPackContainsTheRequestedPdf() {
        val root=Files.createTempDirectory("shed-selected-source").toFile()
        val full=File(root,"pack-"+UUID.randomUUID()).apply { mkdir() }
        val legacy=File(root,"pack-"+UUID.randomUUID()).apply { mkdir() }
        File(full,"doc_tables.pdf").writeText("full fixture")
        File(legacy,"tables.pdf").writeText("legacy fixture")
        File(legacy,"extra.pdf").writeText("must not borrow")
        val mapping=ShedDiagnosticSources(preview(),vx())
        val pack=ShedInstalledPack("vx","VX","VX",full.name,ShedPackSelection.VX_MAP)
        assertEquals(File(full,"doc_tables.pdf"),mapping.resolve(root,pack,"tables"))
        assertEquals(File(legacy,"tables.pdf"),mapping.resolve(root,pack.copy(folder=legacy.name,legacy=true),"tables"))
        var rejected=false
        try { mapping.resolve(root,pack,"extra") } catch(_:IllegalStateException) { rejected=true }
        assertTrue(rejected)
    }
}
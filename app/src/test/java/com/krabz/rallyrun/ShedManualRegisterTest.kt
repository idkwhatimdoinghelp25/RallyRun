package com.krabz.rallyrun

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ShedManualRegisterTest {
    private fun asset(name:String):JSONObject {
        val folder=File("src/main/assets/shed").takeIf { it.isDirectory } ?: File("app/src/main/assets/shed")
        return JSONObject(File(folder,name).readText())
    }
    private fun catalog(model:String)=asset("model-${model.lowercase()}.json")
    private fun data(model:String)=asset("dtc-${model.lowercase()}.json")
    private fun register(model:String)=ShedManualRegister(catalog(model),data(model))
    private fun pack(model:String)=ShedInstalledPack(ShedPackSelection.modelId(model),"Holden $model",model,"pack-test")
    private fun rejected(action:()->Unit) {
        var failed=false
        try { action() } catch(_:IllegalArgumentException) { failed=true }
        assertTrue("Invalid register or source link must be rejected",failed)
    }
    @Test fun allRegistersRemainExplicitlyIncompleteAndHaveRealSourceRows() {
        for(model in listOf("VT","VX","VY")) {
            val register=register(model)
            assertEquals("extracted_pending_review",data(model).getString("audit_status"))
            assertTrue(register.codes.size>150);assertTrue(register.entryCount>register.codes.size)
            assertTrue(register.rowsWithoutHeading>0);assertTrue(register.tableRowCount>100)
        }
    }
    @Test fun p0012KeepsTheActualV6ManualMeaningRatherThanAnOutsideCamshaftMeaning() {
        val row=register("VX").entries("P0012").single()
        assertEquals("No revolutions per minute signal – normal when engine is not running",row.description)
        assertEquals(27,row.tablePage);assertTrue(row.source.endsWith("sect6v6/6c12a.pdf"))
        assertTrue(row.headingPages.isEmpty())
    }
    @Test fun samePCodeKeepsV6AndV8SourceMeaningsSeparate() {
        val rows=register("VX").entries("P0101")
        assertTrue(rows.any { it.source.contains("sect6v6/") && it.description=="Mass Air Flow (MAF) Sensor Out of Range" && 105 in it.headingPages })
        assertTrue(rows.any { it.source.contains("sect6v8/") && it.description=="MAF Sensor Performance" && it.tablePage==45 })
    }
    @Test fun numericCodesKeepTheirModuleSpecificMeanings() {
        val rows=register("VY").entries("31")
        assertTrue(rows.any { it.description=="Theft Deterrent Signal Missing" })
        assertTrue(rows.any { it.description=="Rear Right Wheel Speed Sensor Incorrect Signal" })
        val wheelRows=rows.filter { it.description=="Rear Right Wheel Speed Sensor Incorrect Signal" }
        assertTrue(wheelRows.map { it.context }.distinct().size>=2)
    }
    @Test fun duplicateCodeRowsStayInSourceOrderAndDoNotGetGuessedEngineProcedureLinks() {
        val register=register("VY")
        val table=register.tables.single { it.page==84 && it.context.contains("ABS/TCS DIAGNOSTIC") }
        val rows=register.tableEntries(table).filter { it.code=="73" }
        assertEquals(2,rows.size)
        assertTrue(rows[0].description.startsWith("Spark Retard"))
        assertTrue(rows[1].description.startsWith("Requested Torque"))
        assertTrue(rows.all { it.headingPages.isEmpty() && it.contextWarning.contains("multiple rows") })
        assertEquals(table.codes,register.tableEntries(table).map { it.code })
    }
    @Test fun sourceTablesKeepContinuationPagesAndFirstToLastSourceOrder() {
        val register=register("VX")
        val document=register.entries("P0012").single().document
        val tables=register.tables.filter { it.document==document }
        assertEquals(listOf(27,28),tables.map { it.page })
        assertEquals(listOf(39,24),tables.map { it.codes.size })
        assertEquals("P0012",tables.first().codes.first());assertEquals("P1870",tables.last().codes.last())
        assertEquals("12",register.codes.first());assertEquals("P1870",register.codes.last())
    }
    @Test fun unusedSlotsStayUnusedEvenWithoutAnOldTextOccurrence() {
        val register=register("VY");val row=register.entries("94").first { it.description.contains("Not Used") }
        assertEquals(27,row.tablePage)
        register.requirePage(pack("VY"),row.document,row.tablePage)
    }
    @Test fun manualLinksRejectWrongPackLegacyUnknownDocumentsAndZeroPages() {
        val register=register("VX");val row=register.entries("P0012").single()
        register.requirePage(pack("VX"),row.document,row.tablePage)
        rejected { register.requirePage(pack("VT"),row.document,row.tablePage) }
        rejected { register.requirePage(pack("VX").copy(legacy=true),row.document,row.tablePage) }
        rejected { register.requirePage(pack("VX"),"missing",27) }
        rejected { register.requirePage(pack("VX"),row.document,0) }
    }
    @Test fun changedPdfIdentityAndCrossModelRegistersAreRejected() {
        val changed=catalog("VX");changed.getJSONArray("documents").getJSONObject(0).put("sha256","a".repeat(64))
        rejected { ShedManualRegister(changed,data("VX")) }
        rejected { ShedManualRegister(catalog("VT"),data("VX")) }
    }
    @Test fun skippedTableRowsAndUnfoundedCompletionClaimsAreRejected() {
        val skipped=data("VX");val rows=skipped.getJSONArray("entries")
        val i=(0 until rows.length()).first { rows.getJSONObject(it).getString("evidence")=="table" };rows.remove(i)
        rejected { ShedManualRegister(catalog("VX"),skipped) }
        rejected { ShedManualRegister(catalog("VX"),data("VX").put("audit_status","complete")) }
        val reordered=data("VX");val entry=reordered.getJSONArray("entries").getJSONObject(i)
        entry.put("source_row",999999)
        rejected { ShedManualRegister(catalog("VX"),reordered) }
    }
    @Test fun outOfRangeTablePagesAndHeadingPagesAreRejected() {
        val table=data("VX");table.getJSONArray("entries").getJSONObject(0).put("table_page",999999)
        rejected { ShedManualRegister(catalog("VX"),table) }
        val heading=data("VX");heading.getJSONArray("entries").getJSONObject(0).getJSONArray("heading_pages").put(999999)
        rejected { ShedManualRegister(catalog("VX"),heading) }
    }
}
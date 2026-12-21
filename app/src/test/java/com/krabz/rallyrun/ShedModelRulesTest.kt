package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ShedModelRulesTest {
    private fun fields(model:String)=mapOf("make" to "Holden","model" to model)
    @Test fun modelsHaveTheirOwnSelectionIncludingComingSoonVs() {
        assertEquals(listOf("VT","VX","VY","VS"),ShedModelRules.models)
        assertEquals(setOf("VT","VX","VY"),ShedModelRules.available)
        assertFalse("VS" in ShedModelRules.available)
    }
    @Test fun modelMatchingNeverSubstitutesVxForVtOrVy() {
        for(model in ShedModelRules.models) {
            assertEquals(model,ShedModelRules.model(fields("Commodore $model")))
            for(other in ShedModelRules.models.filter { it!=model }) assertFalse(ShedModelRules.compatible(fields(model),other))
        }
    }
    @Test fun trimAndPrivateVinDoNotChangeTheModelMatch() {
        assertEquals("VT",ShedModelRules.model(fields("VT Series I Executive")))
        assertEquals("VX",ShedModelRules.model(fields("VX Series II Acclaim")+("vin" to "SYNTHETIC_PRIVATE_VIN")))
    }
    @Test fun ambiguousConflictingAndNonHoldenModelsAreNotGuessed() {
        assertNull(ShedModelRules.model(fields("Commodore")))
        assertNull(ShedModelRules.model(fields("VT VX")))
        assertNull(ShedModelRules.model(fields("VT")+("series" to "VX Series II")))
        assertNull(ShedModelRules.model(fields("VT")+("make" to "Other")))
        assertNull(ShedModelRules.model(fields("VTX")))
    }
    @Test(expected=IllegalArgumentException::class) fun vsCannotInstallAnAccessoryOnlySubstitute() { ShedModelRules.requireAvailable("VS") }
    @Test fun modelMatchingDoesNotExpandLegacyVxDiagnosticCoverage() {
        for(model in listOf("VT","VY","VS")) assertEquals("unsupported",ShedRules.match(fields(model)+("engine" to "L36 V6")))
    }
    private fun hash(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    @Test fun sourceLibraryImporterSupportsMoreThanTwentyExactDocuments() {
        val content="%PDF-synthetic-model-pack-test".toByteArray()
        val expected=(1..25).map { ShedPackDocument("doc_$it",content.size.toLong(),hash(content)) }
        val archive=ByteArrayOutputStream().also { bytes -> ZipOutputStream(bytes).use { zip ->
            for(doc in expected) { zip.putNextEntry(ZipEntry(doc.id+".pdf"));zip.write(content);zip.closeEntry() }
        } }.toByteArray()
        val root=Files.createTempDirectory("model-pack-test").toFile()
        val installed=ShedPackImport.install(ByteArrayInputStream(archive),root,expected)
        assertEquals(25,installed.listFiles()!!.size)
    }
    @Test(expected=IllegalArgumentException::class) fun totalExpandedSizeHasAHardLimit() {
        ShedPackImport.install(ByteArrayInputStream(byteArrayOf()),Files.createTempDirectory("model-pack-cap").toFile(),
            (1..13).map { ShedPackDocument("doc_$it",67108864,"0".repeat(64)) })
    }
}
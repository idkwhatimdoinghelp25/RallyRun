package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ShedRulesTest {
    private val car=GarageCar("dave","Daily",mapOf("make" to "Holden","model" to "Commodore VX","engine" to "3.8 V6 naturally aspirated","year" to "2002"))
    @Test fun vxNaV6IsOnlyACandidateNeverIdentityProof() { assertEquals("candidate",ShedRules.match(car.fields)) }
    @Test fun incompleteV6DoesNotGuessNaturallyAspirated() { assertEquals("incomplete",ShedRules.match(car.fields+("engine" to "V6"))) }
    @Test fun wrongModelsAndEnginesAreNotMatched() {
        for(engine in listOf("Supercharged V6 L67","V8 LS1","Turbo V6")) assertEquals("unsupported",ShedRules.match(car.fields+("engine" to engine)))
        assertEquals("unsupported",ShedRules.match(car.fields+("model" to "VZ")))
        assertEquals("unsupported",ShedRules.match(car.fields+("year" to "2010")))
        assertEquals("unsupported",ShedRules.match(car.fields+("series" to "VZ Series I")))
    }
    @Test fun vinIsOptionalAndNeverInMissingFieldPrompt() {
        assertFalse(ShedRules.missing(car,ShedDetails()).contains("vin"))
        assertEquals(ShedRules.match(car.fields),ShedRules.match(car.fields+("vin" to "PRIVATE")))
    }
    @Test fun privateSupplementsDoNotEditGarageOrPublication() {
        val original=car.copy(fields=car.fields+("vin" to "GARAGE_PRIVATE_VIN"))
        val before=RingPublications.car(original)
        val privateDetails=ShedDetails(mapOf("vin" to "DIAGNOSTIC_PRIVATE_VIN","engine" to "L36 V6","calibration" to "PRIVATE_CALIBRATION"),true,ShedRules.PACK,mapOf("P0101" to "PRIVATE_READING"))
        val effective=ShedRules.effective(original,privateDetails)
        assertEquals("DIAGNOSTIC_PRIVATE_VIN",effective["vin"])
        assertEquals("GARAGE_PRIVATE_VIN",original.fields["vin"])
        assertEquals(before,RingPublications.car(original))
        assertFalse(RingPublications.car(original).body.contains("PRIVATE"))
        assertFalse(PersonalCodec.encode(PersonalState(cars=listOf(original))).contains("DIAGNOSTIC_PRIVATE_VIN"))
    }
    @Test fun privateDetailsRoundTripWithoutRawReports() {
        val original=ShedDetails(mapOf("vin" to "PRIVATE_VIN","series" to "VX Series II"),true,ShedRules.PACK,mapOf("P0101" to "Ignition off"))
        assertEquals(original,ShedRules.decode(ShedRules.encode(original)))
    }
    @Test(expected=IllegalArgumentException::class) fun unsupportedPrivateVersionIsNotSilentlyReset() { ShedRules.decode("{\"version\":99}") }
    @Test(expected=IllegalArgumentException::class) fun unknownPrivateFieldsRejected() { ShedRules.validate(ShedDetails(mapOf("public_sync" to "yes"))) }
    @Test(expected=IllegalArgumentException::class) fun oversizeNotesRejected() { ShedRules.validate(ShedDetails(notes=mapOf("P0101" to "x".repeat(8001)))) }
    @Test fun codeEntryFindsP0101WithoutDescriptionOrLinePrefix() {
        assertEquals(listOf("P0101","P0405","C0035"),ShedRules.codes("codes: p0101, P0405; P0101 and c0035"))
        assertTrue(ShedRules.codes("no DTC text here").isEmpty())
        assertTrue(ShedRules.codes("XP0101ZZ").isEmpty())
    }
    private fun zip(vararg entries: Pair<String,ByteArray>): ByteArray {
        val bytes=ByteArrayOutputStream()
        ZipOutputStream(bytes).use { out -> for((name,data) in entries) { out.putNextEntry(ZipEntry(name));out.write(data);out.closeEntry() } }
        return bytes.toByteArray()
    }
    private val pdf="%PDF-synthetic-test-fixture".toByteArray()
    private fun doc(size: Long=pdf.size.toLong(),hash: String=MessageDigest.getInstance("SHA-256").digest(pdf).joinToString("") { "%02x".format(it) })=ShedPackDocument("tables",size,hash)
    @Test fun exactPackImportsIntoNewIsolatedDirectory() {
        val root=Files.createTempDirectory("shed-test-").toFile()
        val first=ShedPackImport.install(ByteArrayInputStream(zip("tables.pdf" to pdf)),root,listOf(doc()))
        val second=ShedPackImport.install(ByteArrayInputStream(zip("tables.pdf" to pdf)),root,listOf(doc()))
        assertNotEquals(first,second)
        assertArrayEquals(pdf,ShedPackImport.resolve(root,first.name,"tables").readBytes())
    }
    @Test(expected=IllegalArgumentException::class) fun alteredPdfCannotActivate() {
        ShedPackImport.install(ByteArrayInputStream(zip("tables.pdf" to pdf.reversedArray())),Files.createTempDirectory("shed-test-").toFile(),listOf(doc()))
    }
    @Test(expected=IllegalArgumentException::class) fun oversizedExpandedFileRejected() {
        ShedPackImport.install(ByteArrayInputStream(zip("tables.pdf" to pdf)),Files.createTempDirectory("shed-test-").toFile(),listOf(doc(size=1)))
    }
    @Test(expected=IllegalStateException::class) fun archiveTraversalEntryIsNotExtracted() {
        ShedPackImport.install(ByteArrayInputStream(zip("../outside.pdf" to pdf)),Files.createTempDirectory("shed-test-").toFile(),listOf(doc()))
    }
    @Test(expected=IllegalArgumentException::class) fun incompletePackCannotActivate() {
        ShedPackImport.install(ByteArrayInputStream(zip()),Files.createTempDirectory("shed-test-").toFile(),listOf(doc()))
    }
}
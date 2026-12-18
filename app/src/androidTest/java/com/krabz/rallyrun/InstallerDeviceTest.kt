package com.krabz.rallyrun

import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InstallerDeviceTest {
    @Test fun realSignedCurrentApkIsIdentifiedAndKept() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val installers=UpdateInstallers(activity) { true }
                try {
                    val installed=installers.installed()
                    val archive=installers.archive(File(activity.applicationInfo.sourceDir))
                    assertEquals(installed,archive)
                    assertEquals(UpdatePolicy.PACKAGE,installed.packageName)
                    assertFalse(installed.signers.isEmpty())
                    assertFalse("Never remove the currently installed version",InstallerCleanupPolicy.older("RallyRun-Next-debug-v0.1.0.apk",archive,installed))
                    val corrupt=File.createTempFile("bad-installer-",".apk",activity.cacheDir)
                    try { corrupt.writeText("not an APK");assertNull(installers.archive(corrupt)) } finally { corrupt.delete() }
                } finally { installers.close() }
            }
        }
    }
    @Test fun fileProviderExposesOnlyManagedInstallersWithoutBroadStoragePermissions() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val authority=context.packageName+".installers"
        val provider=context.packageManager.resolveContentProvider(authority,0)!!
        assertFalse(provider.exported);assertTrue(provider.grantUriPermissions)
        @Suppress("DEPRECATION")
        val permissions=context.packageManager.getPackageInfo(context.packageName,PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
        assertTrue(permissions.contains("android.permission.REQUEST_INSTALL_PACKAGES"))
        listOf("android.permission.MANAGE_EXTERNAL_STORAGE","android.permission.READ_EXTERNAL_STORAGE","android.permission.WRITE_EXTERNAL_STORAGE").forEach {
            assertFalse("Must not request broad storage access: $it",permissions.contains(it))
        }
        val directory=File(context.filesDir,"updates").apply { mkdirs() }
        val fixture=File.createTempFile("provider-fixture-",".apk",directory)
        try {
            fixture.writeText("provider scope fixture")
            val uri=FileProvider.getUriForFile(context,authority,fixture)
            assertEquals("content",uri.scheme)
            assertEquals("provider scope fixture",context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() })
            listOf(File(context.filesDir,"trip-data.json"),File(context.cacheDir,"private-media.jpg")).forEach {
                var rejected=false
                try { FileProvider.getUriForFile(context,authority,it) } catch(_: IllegalArgumentException) { rejected=true }
                assertTrue("Private non-installer files must never be exposed",rejected)
            }
        } finally { fixture.delete() }
    }
}
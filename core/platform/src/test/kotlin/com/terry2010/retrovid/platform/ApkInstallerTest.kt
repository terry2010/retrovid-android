package com.terry2010.retrovid.platform

import android.app.Application
import android.content.BroadcastReceiver
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.terry2010.retrovid.platform.update.ApkArchiveInfo
import com.terry2010.retrovid.platform.update.ApkInstaller
import com.terry2010.retrovid.platform.update.InstallOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class ApkInstallerTest {
    private fun app(): Application = ApplicationProvider.getApplicationContext()

    private fun validInfo(
        packageName: String,
        code: Long,
    ): PackageInfo =
        PackageInfo().apply {
            this.packageName = packageName
            longVersionCode = code
            versionName = "2.3.4"
        }

    @Test
    fun validationPermissionInstallCallbackAndFallbackFailure() {
        val app = app()
        val installer = ApkInstaller(app)
        val spm = shadowOf(app.packageManager)
        val root = Files.createTempDirectory("apk-installer").toFile()
        try {
            val apk = File(root, "update.apk").apply { writeBytes(ByteArray(128) { 5 }) }
            val current = installer.currentVersionCode()
            val valid = validInfo(app.packageName, current + 1)
            spm.setPackageArchiveInfo(apk.absolutePath, valid)
            val info = installer.archiveInfo(apk)
            assertNotNull(info)
            assertEquals(ApkArchiveInfo(app.packageName, current + 1, "2.3.4"), info)
            assertEquals(InstallOutcome.Started, installer.validateApk(apk))

            spm.setPackageArchiveInfo(apk.absolutePath, validInfo("com.other.pkg", current + 10))
            val mismatch = installer.validateApk(apk)
            assertTrue(mismatch is InstallOutcome.Failed)
            assertTrue((mismatch as InstallOutcome.Failed).reason.contains("Package name mismatch"))

            spm.setPackageArchiveInfo(apk.absolutePath, validInfo(app.packageName, current))
            val notNewer = installer.validateApk(apk)
            assertTrue(notNewer is InstallOutcome.Failed)
            assertTrue((notNewer as InstallOutcome.Failed).reason.contains("not newer"))

            // Valid APK but unknown-sources permission disabled.
            spm.setPackageArchiveInfo(apk.absolutePath, valid)
            spm.setCanRequestPackageInstalls(false)
            assertFalse(installer.canInstallPackages())
            assertEquals(InstallOutcome.NeedsPermission, installer.install(apk))

            // Permission enabled: full PackageInstaller session path.
            spm.setCanRequestPackageInstalls(true)
            assertTrue(installer.canInstallPackages())
            assertEquals(InstallOutcome.Started, installer.install(apk))

            val wrapper =
                shadowOf(app)
                    .getRegisteredReceivers()
                    .lastOrNull { it.intentFilter.hasAction(ApkInstaller.ACTION_INSTALL_RESULT) }
            assertNotNull(wrapper)
            val receiver = wrapper!!.broadcastReceiver
            val nonce = installer.installNonce
            assertNotNull(nonce)
            val confirm = Intent("com.terry2010.retrovid.CONFIRM_INSTALL")
            val pending =
                Intent(ApkInstaller.ACTION_INSTALL_RESULT)
                    .setPackage(app.packageName)
                    .putExtra(ApkInstaller.EXTRA_INSTALL_NONCE, nonce)
                    .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
                    .putExtra(Intent.EXTRA_INTENT, confirm)
            // Spoofed/stale broadcasts without the current nonce are ignored.
            val spoofed =
                Intent(ApkInstaller.ACTION_INSTALL_RESULT)
                    .setPackage(app.packageName)
                    .putExtra(ApkInstaller.EXTRA_INSTALL_NONCE, "wrong")
                    .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
                    .putExtra(Intent.EXTRA_INTENT, confirm)
            receiver.onReceive(app, spoofed)
            assertNull(shadowOf(app).nextStartedActivity)
            receiver.onReceive(app, pending)
            val started = shadowOf(app).nextStartedActivity
            assertNotNull(started)
            assertEquals(confirm.action, started.action)
            assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)

            // Non-action statuses and null intent are ignored safely.
            val failure =
                Intent(ApkInstaller.ACTION_INSTALL_RESULT)
                    .putExtra(ApkInstaller.EXTRA_INSTALL_NONCE, nonce)
                    .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            receiver.onReceive(app, failure)
            receiver.onReceive(app, null)

            // Second install exercises unregister/re-register of the result receiver.
            assertEquals(InstallOutcome.Started, installer.install(apk))

            // A directory passes size/archive validation but inputStream fails, triggering
            // the system-installer fallback (which fails without a registered FileProvider).
            val directoryApk = File(root, "dir.apk").apply { mkdirs() }
            spm.setPackageArchiveInfo(directoryApk.absolutePath, validInfo(app.packageName, current + 2))
            val fallback = installer.install(directoryApk)
            assertTrue("directory APK should fail fallback, got $fallback", fallback is InstallOutcome.Failed)
            assertTrue((fallback as InstallOutcome.Failed).reason.contains("fallback failed"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun fallbackSystemInstallerSuccessViaCachedFileProviderStrategy() {
        val app = app()
        val root = Files.createTempDirectory("apk-fallback-ok").toFile()
        val authority = "${app.packageName}.fileprovider"
        val cacheField = FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }

        @Suppress("UNCHECKED_CAST")
        val cache = cacheField.get(null) as MutableMap<String, Any>
        val strategyInterface = FileProvider::class.java.declaredClasses.first { it.simpleName == "PathStrategy" }
        val strategy =
            Proxy.newProxyInstance(strategyInterface.classLoader, arrayOf(strategyInterface)) { _, method, args ->
                when (method.name) {
                    "getUriForFile" -> Uri.fromFile(args[0] as File)
                    "getFileForUri" -> File((args[0] as Uri).path!!)
                    else -> null
                }
            }
        cache[authority] = strategy
        try {
            val installer = ApkInstaller(app)
            val apk = File(root, "fallback.apk").apply { writeText("apk") }
            val method =
                ApkInstaller::class.java
                    .getDeclaredMethod("fallbackInstaller", File::class.java, String::class.java)
                    .apply { isAccessible = true }
            val outcome = method.invoke(installer, apk, "installer boom") as InstallOutcome
            assertEquals(InstallOutcome.Started, outcome)
            val started = shadowOf(app).nextStartedActivity
            assertNotNull(started)
            assertEquals(Intent.ACTION_VIEW, started.action)
            assertEquals("application/vnd.android.package-archive", started.type)
            assertTrue(started.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        } finally {
            cache.remove(authority)
            root.deleteRecursively()
        }
    }

    @Test
    fun receiverRegistrationAndUnregistrationFailuresAreSwallowed() {
        val app = app()
        val spm = shadowOf(app.packageManager)
        val root = Files.createTempDirectory("apk-receiver-fail").toFile()
        var throwRegister = false
        var throwUnregister = false
        val faulty =
            object : ContextWrapper(app) {
                override fun registerReceiver(
                    receiver: BroadcastReceiver?,
                    filter: IntentFilter?,
                    flags: Int,
                ): Intent? {
                    if (throwRegister) throw SecurityException("register blocked")
                    return super.registerReceiver(receiver, filter, flags)
                }

                override fun unregisterReceiver(receiver: BroadcastReceiver?) {
                    if (throwUnregister) throw SecurityException("unregister blocked")
                    super.unregisterReceiver(receiver)
                }
            }
        try {
            val installer = ApkInstaller(faulty)
            val apk = File(root, "update.apk").apply { writeBytes(ByteArray(64) { 2 }) }
            val current = installer.currentVersionCode()
            spm.setPackageArchiveInfo(apk.absolutePath, validInfo(app.packageName, current + 5))
            spm.setCanRequestPackageInstalls(true)
            throwRegister = true
            assertEquals(InstallOutcome.Started, installer.install(apk))
            throwRegister = false
            assertEquals(InstallOutcome.Started, installer.install(apk))
            throwUnregister = true
            assertEquals(InstallOutcome.Started, installer.install(apk))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun packageManagerExceptionInCanInstallReturnsFalse() {
        val app = app()
        val broken =
            object : ContextWrapper(app) {
                override fun getPackageManager(): PackageManager = throw RuntimeException("pm unavailable")
            }
        assertFalse(ApkInstaller(broken).canInstallPackages())
    }

    @Test
    @Config(sdk = [27])
    fun legacySdkBranchesCurrentVersionArchiveInfoFlagsAndReceiver() {
        val app = app()
        val installer = ApkInstaller(app)
        val spm = shadowOf(app.packageManager)
        val root = Files.createTempDirectory("apk-legacy").toFile()
        try {
            val current = installer.currentVersionCode()
            val apk = File(root, "legacy.apk").apply { writeBytes(ByteArray(64) { 3 }) }
            val info =
                PackageInfo().apply {
                    packageName = app.packageName
                    @Suppress("DEPRECATION")
                    versionCode = (current + 1).toInt()
                    versionName = "legacy"
                }
            spm.setPackageArchiveInfo(apk.absolutePath, info)
            val archive = installer.archiveInfo(apk)
            assertNotNull(archive)
            assertEquals(current + 1, archive!!.versionCode)
            assertEquals("legacy", archive.versionName)
            spm.setCanRequestPackageInstalls(true)
            assertEquals(InstallOutcome.Started, installer.install(apk))
            val wrapper =
                shadowOf(app)
                    .getRegisteredReceivers()
                    .lastOrNull { it.intentFilter.hasAction(ApkInstaller.ACTION_INSTALL_RESULT) }
            assertNotNull(wrapper)
            val confirm = Intent("legacy.CONFIRM")
            val pending =
                Intent(ApkInstaller.ACTION_INSTALL_RESULT)
                    .putExtra(ApkInstaller.EXTRA_INSTALL_NONCE, installer.installNonce)
                    .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
                    .putExtra(Intent.EXTRA_INTENT, confirm)
            wrapper!!.broadcastReceiver.onReceive(app, pending)
            val started = shadowOf(app).nextStartedActivity
            assertNotNull(started)
            assertEquals("legacy.CONFIRM", started.action)
        } finally {
            root.deleteRecursively()
        }
    }
}

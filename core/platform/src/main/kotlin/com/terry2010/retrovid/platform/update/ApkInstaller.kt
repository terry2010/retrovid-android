package com.terry2010.retrovid.platform.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

sealed interface InstallOutcome {
    data object Started : InstallOutcome

    data object NeedsPermission : InstallOutcome

    data class Failed(
        val reason: String,
    ) : InstallOutcome
}

data class ApkArchiveInfo(
    val packageName: String,
    val versionCode: Long,
    val versionName: String?,
)

class ApkInstaller(
    private val context: Context,
) {
    private var receiver: BroadcastReceiver? = null

    /** Per-install nonce echoed back inside the mutable PackageInstaller result PendingIntent. */
    internal var installNonce: String? = null
        private set

    fun canInstallPackages(): Boolean =
        try {
            context.packageManager.canRequestPackageInstalls()
        } catch (e: Exception) {
            false
        }

    fun unknownSourcesSettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun appDetailsSettingsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun currentVersionCode(): Long {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) {
            pi.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pi.versionCode.toLong()
        }
    }

    fun archiveInfo(apk: File): ApkArchiveInfo? {
        val info = context.packageManager.getPackageArchiveInfo(apk.absolutePath, 0) ?: return null
        val code =
            if (Build.VERSION.SDK_INT >= 28) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        return ApkArchiveInfo(info.packageName ?: "", code, info.versionName)
    }

    /** Validates package name match and strictly newer versionCode (no downgrade). */
    fun validateApk(apk: File): InstallOutcome {
        if (!apk.exists() || apk.length() == 0L) return InstallOutcome.Failed("APK file missing")
        val info = archiveInfo(apk) ?: return InstallOutcome.Failed("Invalid APK")
        if (info.packageName != context.packageName) return InstallOutcome.Failed("Package name mismatch")
        if (info.versionCode <= currentVersionCode()) return InstallOutcome.Failed("APK version is not newer")
        return InstallOutcome.Started
    }

    fun install(apk: File): InstallOutcome {
        val v = validateApk(apk)
        if (v !is InstallOutcome.Started) return v
        if (!canInstallPackages()) return InstallOutcome.NeedsPermission
        val pm = context.packageManager
        val installer = pm.packageInstaller
        return try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setSize(apk.length())
            val sessionId = installer.createSession(params)
            val nonce = UUID.randomUUID().toString()
            installNonce = nonce
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { input -> input.copyTo(out) }
                    session.fsync(out)
                }
                val intent =
                    Intent(ACTION_INSTALL_RESULT)
                        .setPackage(context.packageName)
                        .putExtra(EXTRA_INSTALL_NONCE, nonce)
                val flags =
                    if (Build.VERSION.SDK_INT >= 31) {
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    } else {
                        PendingIntent.FLAG_UPDATE_CURRENT
                    }
                val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
                registerReceiver(nonce) { statusIntent ->
                    val status = statusIntent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                    if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                        val confirm: Intent? =
                            if (Build.VERSION.SDK_INT >= 33) {
                                statusIntent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                            } else {
                                @Suppress("DEPRECATION")
                                statusIntent.getParcelableExtra(Intent.EXTRA_INTENT)
                            }
                        if (confirm != null) {
                            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(confirm)
                        }
                    }
                }
                session.commit(pending.intentSender)
            }
            InstallOutcome.Started
        } catch (e: SecurityException) {
            InstallOutcome.NeedsPermission
        } catch (e: Exception) {
            // Fallback to system installer via FileProvider (OEM variance).
            fallbackInstaller(apk, e.message ?: "installer failed")
        }
    }

    private fun registerReceiver(
        nonce: String,
        onResult: (Intent) -> Unit,
    ) {
        unregisterReceiver()
        val r =
            object : BroadcastReceiver() {
                override fun onReceive(
                    ctx: Context?,
                    intent: Intent?,
                ) {
                    // On API < 33 a protected broadcast flag is unavailable, so only
                    // accept the result carrying this install's unguessable nonce.
                    if (intent == null || intent.action != ACTION_INSTALL_RESULT) return
                    if (intent.getStringExtra(EXTRA_INSTALL_NONCE) != nonce) return
                    onResult(intent)
                }
            }
        val filter = IntentFilter(ACTION_INSTALL_RESULT)
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(r, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(r, filter)
            }
            receiver = r
        } catch (_: Exception) {
        }
    }

    private fun unregisterReceiver() {
        receiver?.let {
            try {
                context.unregisterReceiver(it)
            } catch (_: Exception) {
            }
        }
        receiver = null
    }

    private fun fallbackInstaller(
        apk: File,
        why: String,
    ): InstallOutcome =
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
            val view =
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            context.startActivity(view)
            InstallOutcome.Started
        } catch (e: Exception) {
            InstallOutcome.Failed("$why; fallback failed: ${e.message}")
        }

    companion object {
        const val ACTION_INSTALL_RESULT = "com.terry2010.retrovid.INSTALL_RESULT"
        internal const val EXTRA_INSTALL_NONCE = "com.terry2010.retrovid.extra.INSTALL_NONCE"
    }
}

package dev.xarchives.manager.core

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import dev.xarchives.manager.BuildConfig
import dev.xarchives.manager.data.ApkInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.zip.ZipFile

enum class SafetyVerdict(val label: String) {
    SAFE("SAFE TO INSTALL"),
    CAUTION("CAUTION • REVIEW"),
    HIGH_RISK("HIGH RISK")
}

enum class UpdateCompat(val label: String) {
    FRESH_INSTALL("Fresh Install"),
    SEAMLESS_UPDATE("Seamless Update — No Uninstall Needed"),
    SIGNATURE_MISMATCH("Different Signing Key — Old Version Conflict"),
    DOWNGRADE("Older Version (Downgrade Blocked)"),
    ALREADY_SAME("Same Version Already Installed")
}

data class SelfSecurityInfo(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val certSha256: String,
    val certSubject: String,
    val isOfficialReleaseKey: Boolean,
    val isDebugCert: Boolean
)

data class ApkSafetyReport(
    val apkSha256: String,
    val certSha256: String,
    val certSubject: String,
    val isDebugCert: Boolean,
    val isOfficialXArchives: Boolean,
    val isSigned: Boolean,
    val riskScore: Int, // 0 (safest) .. 100 (highest risk)
    val verdict: SafetyVerdict,
    val updateCompat: UpdateCompat,
    val dexCount: Int,
    val nativeLibCount: Int,
    val suspiciousAssets: List<String>,
    val flaggedPermissions: List<Pair<String, String>>, // perm short name -> reason
    val notes: List<String>
)

/**
 * SafetyLock — real on-device pre-install APK scanner & self-verification engine!
 * Inspects full-file SHA-256, signing certificate, update compatibility (prevents
 * unexpected signature conflicts), dangerous permissions, and suspicious archive entries.
 */
object SafetyScanner {

    private val HIGH_RISK_PERMS = mapOf(
        "BIND_ACCESSIBILITY_SERVICE" to "Can read screen & perform taps automatically",
        "BIND_DEVICE_ADMIN" to "Can lock/wipe device or block uninstall",
        "READ_SMS" to "Can read SMS & OTP codes",
        "RECEIVE_SMS" to "Can intercept incoming OTP/SMS messages",
        "SEND_SMS" to "Can send SMS messages (possible charges)",
        "READ_CALL_LOG" to "Can read call history",
        "PROCESS_OUTGOING_CALLS" to "Can intercept outgoing calls",
        "SYSTEM_ALERT_WINDOW" to "Can draw overlays above other apps"
    )

    private val CAUTION_PERMS = mapOf(
        "REQUEST_INSTALL_PACKAGES" to "Can prompt to install other APK files",
        "MANAGE_EXTERNAL_STORAGE" to "Full device file access (normal for file managers)",
        "READ_CONTACTS" to "Can read saved contacts",
        "RECORD_AUDIO" to "Can record microphone audio",
        "CAMERA" to "Can access camera",
        "ACCESS_FINE_LOCATION" to "Precise GPS location access",
        "QUERY_ALL_PACKAGES" to "Can list all installed apps",
        "INSTALL_PACKAGES" to "System-level package installer permission"
    )

    private fun sha256Bytes(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun extractFirstCert(pi: PackageInfo): Pair<String, String>? {
        val rawCerts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pi.signingInfo?.let { si ->
                if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
            }
        } else {
            @Suppress("DEPRECATION")
            pi.signatures
        }
        val sig = rawCerts?.firstOrNull() ?: return null
        val bytes = sig.toByteArray()
        val digest = sha256Bytes(bytes)
        val subject = runCatching {
            val cf = CertificateFactory.getInstance("X.509")
            val cert = cf.generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate
            cert.subjectX500Principal?.name ?: cert.subjectDN?.name ?: "Unknown"
        }.getOrDefault("Unknown")
        return digest to subject
    }

    @Suppress("DEPRECATION")
    private fun sigFlags(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES
    } else {
        PackageManager.GET_SIGNATURES
    }

    fun inspectSelf(context: Context): SelfSecurityInfo {
        val pm = context.packageManager
        val pi = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(sigFlags().toLong()))
            } else {
                pm.getPackageInfo(context.packageName, sigFlags())
            }
        }.getOrNull()
        val cert = pi?.let { extractFirstCert(it) }
        val sha = cert?.first.orEmpty()
        val subj = cert?.second ?: "Unknown"
        val isOfficial = sha.equals(BuildConfig.OFFICIAL_CERT_SHA256, ignoreCase = true)
        val isDebug = subj.contains("Android Debug", ignoreCase = true)
        val verCode = pi?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode else it.versionCode.toLong()
        } ?: BuildConfig.VERSION_CODE.toLong()
        return SelfSecurityInfo(
            packageName = context.packageName,
            versionName = BuildConfig.VERSION_NAME,
            versionCode = verCode,
            certSha256 = sha.ifBlank { "Unavailable" },
            certSubject = subj,
            isOfficialReleaseKey = isOfficial,
            isDebugCert = isDebug
        )
    }

    suspend fun scanApk(context: Context, apkFile: File, info: ApkInfo): ApkSafetyReport = withContext(Dispatchers.IO) {
        val notes = mutableListOf<String>()
        var risk = 0

        // 1. Full-file SHA-256 hash
        val apkSha = runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(apkFile).use { inp ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val r = inp.read(buf)
                    if (r <= 0) break
                    md.update(buf, 0, r)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrDefault("Error")

        // 2. Signing certificate & update compatibility check
        val pm = context.packageManager
        val archivePi = runCatching { pm.getPackageArchiveInfo(apkFile.absolutePath, sigFlags()) }.getOrNull()
        val certPair = archivePi?.let { extractFirstCert(it) }
        val certSha = certPair?.first.orEmpty()
        val certSubject = certPair?.second ?: "Unsigned / Unreadable"
        val isSigned = certSha.isNotBlank()
        val isDebug = certSubject.contains("Android Debug", ignoreCase = true)
        val isOfficialXa = info.packageName == BuildConfig.APPLICATION_ID &&
            certSha.equals(BuildConfig.OFFICIAL_CERT_SHA256, ignoreCase = true)

        if (!isSigned) {
            risk += 60
            notes.add("APK appears unsigned or signature could not be read.")
        } else if (isOfficialXa) {
            notes.add("Verified official X-ARCHIVES release key (TryXOxD / Aditya Burbande).")
        } else if (isDebug) {
            risk += 24
            notes.add("Signed with a temporary Android Debug key — updates may conflict later.")
        }

        val installedPi = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(info.packageName, PackageManager.PackageInfoFlags.of(sigFlags().toLong()))
            } else {
                pm.getPackageInfo(info.packageName, sigFlags())
            }
        }.getOrNull()

        val updateCompat = if (installedPi == null) {
            UpdateCompat.FRESH_INSTALL
        } else {
            val installedCert = extractFirstCert(installedPi)?.first.orEmpty()
            val installedVer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) installedPi.longVersionCode
            else @Suppress("DEPRECATION") installedPi.versionCode.toLong()
            when {
                certSha.isNotBlank() && installedCert.isNotBlank() && !certSha.equals(installedCert, ignoreCase = true) -> {
                    risk += 18
                    notes.add("Signing key differs from the installed version — Android requires uninstalling the old version first.")
                    UpdateCompat.SIGNATURE_MISMATCH
                }
                info.versionCode < installedVer -> {
                    risk += 12
                    notes.add("This APK is older than the installed version ($installedVer).")
                    UpdateCompat.DOWNGRADE
                }
                info.versionCode == installedVer -> {
                    notes.add("Same version ($installedVer) is already installed.")
                    UpdateCompat.ALREADY_SAME
                }
                else -> {
                    notes.add("Compatible update! Installs right over v${installedPi.versionName} without uninstalling.")
                    UpdateCompat.SEAMLESS_UPDATE
                }
            }
        }

        // 3. Dangerous permissions inspection
        val flagged = mutableListOf<Pair<String, String>>()
        info.permissions.forEach { full ->
            val short = full.substringAfterLast('.')
            HIGH_RISK_PERMS[short]?.let { reason ->
                flagged.add(short to reason)
                risk += 20
            } ?: CAUTION_PERMS[short]?.let { reason ->
                flagged.add(short to reason)
                // Don't overly penalize official X-ARCHIVES for its own expected file-manager perms
                if (!isOfficialXa) risk += 7
            }
        }
        if (flagged.isEmpty()) notes.add("No high-risk permissions declared.")

        // 4. ZIP / DEX / suspicious embedded binaries check
        var dexCount = 0
        var libCount = 0
        val suspicious = mutableListOf<String>()
        runCatching {
            ZipFile(apkFile).use { zip ->
                val en = zip.entries()
                var scanned = 0
                while (en.hasMoreElements() && scanned < 4000) {
                    scanned++
                    val e = en.nextElement()
                    val nm = e.name.lowercase()
                    if (nm.endsWith(".dex") && !nm.contains("/")) dexCount++
                    if (nm.startsWith("lib/") && nm.endsWith(".so")) libCount++
                    if ((nm.startsWith("assets/") || nm.startsWith("res/raw/")) &&
                        (nm.endsWith(".apk") || nm.endsWith(".dex") || nm.endsWith(".sh") || nm.endsWith(".elf"))
                    ) {
                        suspicious.add(e.name)
                    }
                }
            }
        }
        if (suspicious.isNotEmpty() && !isOfficialXa) {
            risk += 22
            notes.add("Contains ${suspicious.size} embedded executable/APK payload(s) inside assets/res.")
        }
        if (info.packageName == BuildConfig.APPLICATION_ID && !isOfficialXa && isSigned) {
            risk += 45
            notes.add("WARNING: Same package name as X-ARCHIVES but NOT signed with the official key (possible repack/mod)!")
        }

        val clampedRisk = risk.coerceIn(0, 100)
        val verdict = when {
            isOfficialXa && !isDebug -> SafetyVerdict.SAFE
            clampedRisk >= 50 || !isSigned -> SafetyVerdict.HIGH_RISK
            clampedRisk >= 20 -> SafetyVerdict.CAUTION
            else -> SafetyVerdict.SAFE
        }

        ApkSafetyReport(
            apkSha256 = apkSha,
            certSha256 = certSha.ifBlank { "None" },
            certSubject = certSubject,
            isDebugCert = isDebug,
            isOfficialXArchives = isOfficialXa,
            isSigned = isSigned,
            riskScore = clampedRisk,
            verdict = verdict,
            updateCompat = updateCompat,
            dexCount = dexCount,
            nativeLibCount = libCount,
            suspiciousAssets = suspicious.take(6),
            flaggedPermissions = flagged.take(10),
            notes = notes
        )
    }
}

package com.zenkai.recorder.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.zenkai.recorder.App
import com.zenkai.recorder.BuildConfig
import com.zenkai.recorder.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinates GitHub Releases update checks, downloads, verification, and Android system installation.
 * Zero background services/polling: network access occurs only when the user opens the Support tab
 * (cached for 12h) or explicitly taps check/download.
 */
object UpdateManager {
    const val CACHE_TTL_MS: Long = 12L * 60L * 60L * 1000L
    const val ERROR_RETRY_COOLDOWN_MS: Long = 30L * 1000L
    private const val PREF_NAME = "zenkai_update_cache"
    private const val KEY_LAST_CHECKED_MS = "last_checked_ms"
    private const val KEY_LAST_UP_TO_DATE_CODE = "last_uptodate_code"

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val busy = AtomicBoolean(false)
    private val cancelFlag = AtomicBoolean(false)
    private var activeJob: Job? = null
    @Volatile
    private var lastCheckedAtMs: Long = 0L

    private fun updateDir(ctx: Context): File = File(ctx.cacheDir, "updates").apply { mkdirs() }
    private fun apkFile(ctx: Context): File = File(updateDir(ctx), "zenkai_update.apk")

    private fun hydrateCacheIfNeeded(ctx: Context) {
        if (lastCheckedAtMs > 0L || _state.value !is UpdateState.Idle) return
        val sp = runCatching { ctx.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE) }.getOrNull() ?: return
        val savedAt = sp.getLong(KEY_LAST_CHECKED_MS, 0L)
        val savedCode = sp.getLong(KEY_LAST_UP_TO_DATE_CODE, -1L)
        val currentCode = ApkVerifier.installedVersionCode(ctx)
        if (savedAt > 0L && savedCode == currentCode) {
            lastCheckedAtMs = savedAt
            if ((System.currentTimeMillis() - savedAt) < CACHE_TTL_MS) {
                _state.value = UpdateState.UpToDate(null, checkedAtMs = savedAt)
            }
        }
    }

    private fun persistUpToDate(ctx: Context, checkedAtMs: Long, installedCode: Long) {
        runCatching {
            ctx.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
                .putLong(KEY_LAST_CHECKED_MS, checkedAtMs)
                .putLong(KEY_LAST_UP_TO_DATE_CODE, installedCode)
                .apply()
        }
    }

    private fun clearPersistedUpToDate(ctx: Context) {
        runCatching {
            ctx.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().clear().apply()
        }
    }

    /** Pure decision helper for whether opening the Support tab should trigger a cached update check. */
    internal fun shouldAutoCheck(
        current: UpdateState,
        lastCheckedAtMs: Long,
        nowMs: Long,
        ttlMs: Long = CACHE_TTL_MS,
        errorCooldownMs: Long = ERROR_RETRY_COOLDOWN_MS,
    ): Boolean = when (current) {
        is UpdateState.Idle -> true
        is UpdateState.UpToDate, is UpdateState.UpdateAvailable ->
            lastCheckedAtMs <= 0L || (nowMs - lastCheckedAtMs) >= ttlMs
        is UpdateState.Error ->
            lastCheckedAtMs <= 0L || (nowMs - lastCheckedAtMs) >= errorCooldownMs
        is UpdateState.Checking,
        is UpdateState.Downloading,
        is UpdateState.Verifying,
        is UpdateState.ReadyToInstall,
        is UpdateState.InstallRequested -> false
    }

    private const val DOWNLOAD_NOTIF_ID = 4249
    private const val AVAILABLE_NOTIF_ID = 4250
    private const val KEY_NOTIFIED_TAG = "last_notified_tag"
    private const val MIN_FREE_SPACE_MARGIN_BYTES = 32L * 1024 * 1024 // 32 MiB

    @Volatile
    var source: UpdateSource = GitHubUpdateSource

    /**
     * Silent automatic release check (the ONLY self-initiated network call in the app, strictly
     * against allowlisted GitHub Releases HTTPS URLs). Respects [CACHE_TTL_MS] and NEVER
     * downloads or installs an APK without explicit user confirmation.
     */
    fun checkAutoIfNeeded(ctx: Context) {
        val appCtx = ctx.applicationContext
        hydrateCacheIfNeeded(appCtx)
        if (shouldAutoCheck(_state.value, lastCheckedAtMs, System.currentTimeMillis())) {
            check(appCtx, silent = true)
        }
    }

    /** Hydrates cache and runs a TTL-gated silent check when opening the Support tab. */
    fun checkOnSupportOpen(ctx: Context) {
        checkAutoIfNeeded(ctx)
    }

    /** Cleans up any leftover `.part` downloads from a previous interrupted session. */
    fun cleanStalePartials(ctx: Context) {
        runCatching {
            updateDir(ctx).listFiles()?.filter { it.name.endsWith(".part") }?.forEach { it.delete() }
        }
    }

    private fun maybeNotifyUpdateAvailable(ctx: Context, release: ReleaseInfo) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 33 &&
                ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) return
            val sp = ctx.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            if (sp.getString(KEY_NOTIFIED_TAG, null) == release.tagName) return
            val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return
            val openIntent = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                ?: return
            val pi = android.app.PendingIntent.getActivity(
                ctx,
                AVAILABLE_NOTIF_ID,
                openIntent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
            )
            val n = androidx.core.app.NotificationCompat.Builder(ctx, App.CH_TOOL)
                .setSmallIcon(R.drawable.ic_stat_rec)
                .setContentTitle(ctx.getString(R.string.upd_available_title, release.tagName))
                .setContentText(ctx.getString(R.string.upd_subtitle))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(AVAILABLE_NOTIF_ID, n)
            sp.edit().putString(KEY_NOTIFIED_TAG, release.tagName).apply()
        }
    }

    private fun showDownloadNotification(ctx: Context, tagName: String, downloaded: Long, total: Long) {
        runCatching {
            val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return
            val cancelIntent = Intent(ctx, UpdateCancelReceiver::class.java).setAction(UpdateCancelReceiver.ACTION_CANCEL_UPDATE)
            val cancelPending = android.app.PendingIntent.getBroadcast(
                ctx,
                4249,
                cancelIntent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
            )
            val builder = androidx.core.app.NotificationCompat.Builder(ctx, App.CH_TOOL)
                .setSmallIcon(R.drawable.ic_stat_rec)
                .setContentTitle(ctx.getString(R.string.upd_downloading, tagName))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(0, ctx.getString(R.string.cancel), cancelPending)
            if (total > 0L) {
                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                builder.setProgress(100, pct, false)
            } else {
                builder.setProgress(0, 0, true)
            }
            nm.notify(DOWNLOAD_NOTIF_ID, builder.build())
        }
    }

    private fun dismissDownloadNotification(ctx: Context) {
        runCatching {
            ctx.getSystemService(android.app.NotificationManager::class.java)?.cancel(DOWNLOAD_NOTIF_ID)
        }
    }

    /** Refreshes state after returning from system installer or unknown-sources settings. */
    fun refreshAfterResume(ctx: Context) {
        val cur = _state.value
        if (cur is UpdateState.InstallRequested) {
            val installedNow = ApkVerifier.installedVersionCode(ctx)
            if (installedNow >= cur.apk.versionCode) {
                runCatching { cur.apk.file.delete() }
                _state.value = UpdateState.UpToDate(cur.release)
            } else {
                _state.value = UpdateState.ReadyToInstall(cur.release, cur.apk)
            }
        }
    }

    /** Checks official GitHub Releases. When [silent] is true, network errors do not disrupt existing UI state. */
    fun check(ctx: Context, silent: Boolean = false) {
        if (!busy.compareAndSet(false, true)) return
        val appCtx = ctx.applicationContext
        val previousState = _state.value
        cancelFlag.set(false)
        if (!silent) _state.value = UpdateState.Checking
        activeJob = App.app.scope.launch(Dispatchers.IO) {
            try {
                cleanStalePartials(appCtx)
                val ua = "Zenkai/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})"
                val rel = source.fetchLatestRelease(ua)
                val installedCode = ApkVerifier.installedVersionCode(appCtx)
                if (rel == null) {
                    val now = System.currentTimeMillis()
                    _state.value = UpdateState.UpToDate(null, checkedAtMs = now)
                    persistUpToDate(appCtx, now, installedCode)
                    return@launch
                }
                val installedName = ApkVerifier.installedVersionName(appCtx).ifEmpty { BuildConfig.VERSION_NAME }
                val advCode = rel.advertisedVersionCode
                if (advCode != null) {
                    when (UpdateSecurity.compareVersionCode(advCode, installedCode)) {
                        UpdateSecurity.VersionComparison.UPGRADE -> {
                            clearPersistedUpToDate(appCtx)
                            _state.value = UpdateState.UpdateAvailable(rel, versionConfirmed = true)
                            maybeNotifyUpdateAvailable(appCtx, rel)
                        }
                        UpdateSecurity.VersionComparison.SAME, UpdateSecurity.VersionComparison.DOWNGRADE -> {
                            val now = System.currentTimeMillis()
                            _state.value = UpdateState.UpToDate(rel, checkedAtMs = now)
                            persistUpToDate(appCtx, now, installedCode)
                        }
                    }
                } else {
                    val cmp = UpdateSecurity.compareSemVer(rel.tagName, installedName)
                    if (cmp > 0) {
                        clearPersistedUpToDate(appCtx)
                        _state.value = UpdateState.UpdateAvailable(rel, versionConfirmed = false)
                        maybeNotifyUpdateAvailable(appCtx, rel)
                    } else {
                        val now = System.currentTimeMillis()
                        _state.value = UpdateState.UpToDate(rel, checkedAtMs = now)
                        persistUpToDate(appCtx, now, installedCode)
                    }
                }
            } catch (e: UpdateClient.HttpError) {
                if (silent) {
                    _state.value = previousState
                } else {
                    val res = when (e.code) {
                        403, 429 -> R.string.upd_err_rate_limit
                        404 -> R.string.upd_err_not_found
                        else -> R.string.upd_err_server
                    }
                    _state.value = UpdateState.Error(res)
                }
            } catch (_: UpdateClient.UntrustedUrl) {
                _state.value = if (silent) previousState else UpdateState.Error(R.string.upd_err_untrusted)
            } catch (_: Throwable) {
                _state.value = if (silent) previousState else UpdateState.Error(R.string.upd_err_network)
            } finally {
                lastCheckedAtMs = System.currentTimeMillis()
                busy.set(false)
            }
        }
    }

    /**
     * Pure production ECDSA P-256 signed manifest verification cross-checked against [release]
     * and the cryptographically verified [apk]. Blocks installation on any missing or mismatched field.
     */
    internal fun verifyManifestPayload(
        manifestJson: String,
        release: ReleaseInfo,
        apk: VerifiedApk,
        trustedKeys: Map<String, String> = UpdateManifest.TRUSTED_PUBLIC_KEYS,
    ): UpdateManifest.Payload {
        val payload = try {
            UpdateManifest.parse(manifestJson)
        } catch (t: Throwable) {
            throw ApkVerifier.VerificationException(ApkVerifier.Reason.SIGNATURE_MISMATCH, "Invalid signed manifest JSON: ${t.message}")
        }
        if (!UpdateManifest.verifySignature(payload, trustedKeys)) {
            throw ApkVerifier.VerificationException(ApkVerifier.Reason.SIGNATURE_MISMATCH, "Signed manifest ECDSA P-256 signature rejected")
        }
        if (payload.applicationId != apk.packageName) {
            throw ApkVerifier.VerificationException(ApkVerifier.Reason.WRONG_PACKAGE, "Manifest applicationId mismatch")
        }
        if (payload.versionCode != apk.versionCode) {
            throw ApkVerifier.VerificationException(ApkVerifier.Reason.SIGNATURE_MISMATCH, "Manifest versionCode mismatch")
        }
        if (payload.apkName != release.assetName) {
            throw ApkVerifier.VerificationException(ApkVerifier.Reason.SIGNATURE_MISMATCH, "Manifest apkName mismatch")
        }
        if (payload.apkSize != apk.file.length()) {
            throw ApkVerifier.VerificationException(ApkVerifier.Reason.DIGEST_MISMATCH, "Manifest apkSize mismatch")
        }
        if (!payload.apkSha256.equals(apk.computedSha256, ignoreCase = true)) {
            throw ApkVerifier.VerificationException(ApkVerifier.Reason.DIGEST_MISMATCH, "Manifest apkSha256 mismatch")
        }
        if (!payload.apkCertSha256.equals(UpdateSecurity.OFFICIAL_RELEASE_CERT_SHA256, ignoreCase = true)) {
            throw ApkVerifier.VerificationException(ApkVerifier.Reason.SIGNATURE_MISMATCH, "Manifest apkCertSha256 mismatch")
        }
        return payload
    }

    /** Manually downloads and cryptographically verifies the selected release APK + ECDSA manifest. */
    fun download(ctx: Context, release: ReleaseInfo) {
        if (!busy.compareAndSet(false, true)) return
        val appCtx = ctx.applicationContext
        cancelFlag.set(false)
        _state.value = UpdateState.Downloading(release, 0L, release.assetSize)
        activeJob = App.app.scope.launch(Dispatchers.IO) {
            val target = apkFile(appCtx)
            try {
                val manifestUrl = release.manifestUrl
                    ?: throw ApkVerifier.VerificationException(
                        ApkVerifier.Reason.SIGNATURE_MISMATCH,
                        "Release is missing signed ECDSA manifest asset",
                    )
                val free = appCtx.cacheDir.usableSpace
                val need = (release.assetSize.coerceAtLeast(0L)) + MIN_FREE_SPACE_MARGIN_BYTES
                if (free > 0L && free < need) {
                    throw java.io.IOException("insufficient storage space")
                }
                showDownloadNotification(appCtx, release.tagName, 0L, release.assetSize)
                val ua = "Zenkai/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})"
                val manifestJson = source.fetchSignedManifest(manifestUrl, ua)
                if (cancelFlag.get()) throw UpdateClient.Cancelled()
                source.downloadApk(
                    release = release,
                    destFile = target,
                    userAgent = ua,
                    cancelled = { cancelFlag.get() },
                    onProgress = { got, total ->
                        _state.value = UpdateState.Downloading(release, got, total)
                        showDownloadNotification(appCtx, release.tagName, got, total)
                    },
                )
                _state.value = UpdateState.Verifying(release)
                val verified = ApkVerifier.verify(appCtx, target, release)
                verifyManifestPayload(manifestJson, release, verified)
                _state.value = UpdateState.ReadyToInstall(release, verified)
            } catch (_: UpdateClient.Cancelled) {
                target.delete()
                cleanStalePartials(appCtx)
                _state.value = UpdateState.UpdateAvailable(release, versionConfirmed = release.advertisedVersionCode != null)
            } catch (e: ApkVerifier.VerificationException) {
                target.delete()
                cleanStalePartials(appCtx)
                val res = when (e.reason) {
                    ApkVerifier.Reason.DIGEST_MISMATCH -> R.string.upd_err_digest
                    ApkVerifier.Reason.SIGNATURE_MISMATCH, ApkVerifier.Reason.UNVERIFIABLE_SIGNATURE -> R.string.upd_err_signature
                    ApkVerifier.Reason.WRONG_PACKAGE -> R.string.upd_err_package
                    ApkVerifier.Reason.DOWNGRADE_OR_SAME -> R.string.upd_err_downgrade
                    ApkVerifier.Reason.INCOMPATIBLE_SDK -> R.string.upd_err_sdk
                    ApkVerifier.Reason.CORRUPT_OR_TRUNCATED -> R.string.upd_err_corrupt
                }
                _state.value = UpdateState.Error(res, release = release)
            } catch (_: UpdateClient.TooLarge) {
                target.delete()
                cleanStalePartials(appCtx)
                _state.value = UpdateState.Error(R.string.upd_err_too_large, release = release)
            } catch (_: UpdateClient.UntrustedUrl) {
                target.delete()
                cleanStalePartials(appCtx)
                _state.value = UpdateState.Error(R.string.upd_err_untrusted, release = release)
            } catch (_: Throwable) {
                target.delete()
                cleanStalePartials(appCtx)
                _state.value = UpdateState.Error(R.string.upd_err_download, release = release)
            } finally {
                dismissDownloadNotification(appCtx)
                busy.set(false)
            }
        }
    }

    /**
     * Immediately cancels an active download by disconnecting the underlying HTTP socket so
     * blocking `input.read()` exits at once; `.part` cleanup happens after I/O unwinds.
     */
    fun cancel(ctx: Context) {
        val appCtx = ctx.applicationContext
        cancelFlag.set(true)
        UpdateClient.abortActiveDownload()
        activeJob?.cancel()
        dismissDownloadNotification(appCtx)
        if (!busy.get()) {
            cleanStalePartials(appCtx)
            runCatching { apkFile(appCtx).delete() }
        }
    }

    /** Returns true when Android allows this app to launch the system package installer. */
    fun canInstallPackages(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 26) ctx.packageManager.canRequestPackageInstalls() else true

    /** Opens Android's "Install unknown apps" permission screen specifically for Zenkai. */
    fun openInstallPermissionSettings(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { ctx.startActivity(intent) }
        }
    }

    /** Hands a verified APK to the Android system package installer via FileProvider content URI. */
    fun launchInstaller(ctx: Context, release: ReleaseInfo, apk: VerifiedApk): Boolean {
        if (!apk.file.isFile) {
            _state.value = UpdateState.Error(R.string.upd_err_corrupt, release = release)
            return false
        }
        return runCatching {
            val contentUri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk.file)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(contentUri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
            _state.value = UpdateState.InstallRequested(release, apk)
            true
        }.getOrElse {
            _state.value = UpdateState.Error(R.string.upd_err_install_launch, release = release)
            false
        }
    }
}

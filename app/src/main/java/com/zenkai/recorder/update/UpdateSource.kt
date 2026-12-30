package com.zenkai.recorder.update

import java.io.File

/** Supported distribution channels. Only GitHub is implemented in this release. */
enum class DistributionChannel {
    GITHUB,
}

/**
 * Abstraction over an update distribution source.
 * Keeps architecture extensible without exposing unfinished store stubs in UI.
 */
interface UpdateSource {
    val channel: DistributionChannel
    fun fetchLatestRelease(userAgent: String): ReleaseInfo?
    fun fetchSignedManifest(manifestUrl: String, userAgent: String): String
    fun downloadApk(
        release: ReleaseInfo,
        destFile: File,
        userAgent: String,
        cancelled: () -> Boolean,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): File
}

/** Official GitHub Releases implementation for `treeplaceofficial/Zenkai`. */
object GitHubUpdateSource : UpdateSource {
    override val channel: DistributionChannel = DistributionChannel.GITHUB

    override fun fetchLatestRelease(userAgent: String): ReleaseInfo? =
        UpdateClient.fetchLatestRelease(userAgent)

    override fun fetchSignedManifest(manifestUrl: String, userAgent: String): String =
        UpdateClient.fetchText(manifestUrl, userAgent, accept = "application/json")

    override fun downloadApk(
        release: ReleaseInfo,
        destFile: File,
        userAgent: String,
        cancelled: () -> Boolean,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): File = UpdateClient.downloadApk(release, destFile, userAgent, cancelled, onProgress)
}

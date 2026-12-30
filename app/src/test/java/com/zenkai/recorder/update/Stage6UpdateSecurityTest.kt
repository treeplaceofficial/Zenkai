package com.zenkai.recorder.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class Stage6UpdateSecurityTest {
    @Test
    fun manifestEcdsaP256SignatureVerifiesAndRejectsTamperingOrUnknownKey() {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)
        val keyId = "zenkai-manifest-ec256-v1"

        val base = UpdateManifest.Payload(
            formatVersion = 1,
            applicationId = "com.zenkai.recorder",
            versionName = "1.5.0",
            versionCode = 11000L,
            apkName = "Zenkai-1.5.0.apk",
            apkSha256 = "a".repeat(64),
            apkSize = 12_345_678L,
            apkCertSha256 = "09516d4e1c6202cad61c0cece479a6694017b68e142246b103556185b2631f40",
            keyId = keyId,
            signatureBase64 = "",
        )
        val signer = Signature.getInstance(UpdateManifest.SIGNATURE_ALGORITHM)
        signer.initSign(kp.private)
        signer.update(UpdateManifest.canonicalBytes(base))
        val sigB64 = Base64.getEncoder().encodeToString(signer.sign())

        val signed = base.copy(signatureBase64 = sigB64)
        val pinned = mapOf(keyId to pubB64)

        assertTrue(UpdateManifest.verifySignature(signed, pinned))
        // Tampered versionCode must fail
        assertFalse(UpdateManifest.verifySignature(signed.copy(versionCode = 11001L), pinned))
        // Unknown keyId must be rejected unconditionally
        assertFalse(UpdateManifest.verifySignature(signed.copy(keyId = "unknown-key"), pinned))
    }

    @Test
    fun signingLineageValidatesRotationAndRejectsBlindSwap() {
        val certOld = "1".repeat(64)
        val certNew = "2".repeat(64)
        val certEvil = "3".repeat(64)

        // Same key
        assertTrue(UpdateSecurity.signingLineageMatches(listOf(certOld), listOf(certOld)))
        // Valid v3 rotation lineage: old -> new
        assertTrue(UpdateSecurity.signingLineageMatches(listOf(certOld), listOf(certOld, certNew)))
        // Blind key swap without lineage history must fail
        assertFalse(UpdateSecurity.signingLineageMatches(listOf(certOld), listOf(certNew)))
        // Unrelated key must fail
        assertFalse(UpdateSecurity.signingLineageMatches(listOf(certOld), listOf(certEvil, certNew)))
    }

    @Test
    fun productionManifestCrossCheckAcceptsValidAndRejectsMismatch() {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)
        val keyId = "zenkai-manifest-ec256-v1"
        val tmpFile = java.io.File.createTempFile("zenkai_manifest_test", ".apk").apply {
            writeBytes(ByteArray(1024) { 0x42 })
            deleteOnExit()
        }
        val sha = "b".repeat(64)
        val base = UpdateManifest.Payload(
            formatVersion = 1,
            applicationId = "com.zenkai.recorder",
            versionName = "1.7.0",
            versionCode = 10919L,
            apkName = "Zenkai-1.7.0.apk",
            apkSha256 = sha,
            apkSize = tmpFile.length(),
            apkCertSha256 = UpdateSecurity.OFFICIAL_RELEASE_CERT_SHA256,
            keyId = keyId,
            signatureBase64 = "",
        )
        val signer = Signature.getInstance(UpdateManifest.SIGNATURE_ALGORITHM)
        signer.initSign(kp.private)
        signer.update(UpdateManifest.canonicalBytes(base))
        val sigB64 = Base64.getEncoder().encodeToString(signer.sign())
        val json = """
            {
              "formatVersion": 1,
              "applicationId": "${base.applicationId}",
              "versionName": "${base.versionName}",
              "versionCode": ${base.versionCode},
              "apkName": "${base.apkName}",
              "apkSha256": "${base.apkSha256}",
              "apkSize": ${base.apkSize},
              "apkCertSha256": "${base.apkCertSha256}",
              "keyId": "${base.keyId}",
              "signature": "$sigB64"
            }
        """.trimIndent()
        val release = ReleaseInfo(
            tagName = "v1.7.0",
            title = "Zenkai 1.7.0",
            releaseNotes = "",
            publishedAt = "",
            htmlUrl = "https://github.com/treeplaceofficial/Zenkai/releases/tag/v1.7.0",
            assetName = "Zenkai-1.7.0.apk",
            downloadUrl = "https://github.com/treeplaceofficial/Zenkai/releases/download/v1.7.0/Zenkai-1.7.0.apk",
            assetSize = tmpFile.length(),
            expectedSha256 = sha,
            advertisedVersionCode = 10919L,
            manifestUrl = "https://github.com/treeplaceofficial/Zenkai/releases/download/v1.7.0/Zenkai-1.7.0.manifest.json",
        )
        val apk = VerifiedApk(
            file = tmpFile,
            packageName = "com.zenkai.recorder",
            versionName = "1.7.0",
            versionCode = 10919L,
            computedSha256 = sha,
            digestVerified = true,
            signatureVerified = true,
        )
        val pinned = mapOf(keyId to pubB64)
        val verified = UpdateManager.verifyManifestPayload(json, release, apk, pinned)
        org.junit.Assert.assertEquals(10919L, verified.versionCode)

        // Mismatched SHA-256 must throw VerificationException
        var rejected = false
        try {
            UpdateManager.verifyManifestPayload(json, release, apk.copy(computedSha256 = "c".repeat(64)), pinned)
        } catch (_: ApkVerifier.VerificationException) {
            rejected = true
        }
        assertTrue("Expected manifest cross-check to reject SHA-256 mismatch", rejected)
    }
}

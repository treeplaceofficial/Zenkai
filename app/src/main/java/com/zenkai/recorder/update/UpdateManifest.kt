package com.zenkai.recorder.update

import org.json.JSONObject
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Signed update manifest parser & verifier (`SHA256withECDSA` on P-256 / secp256r1).
 *
 * Canonical signed payload (UTF-8, LF-separated, fixed field order):
 *   v1
 *   applicationId=<applicationId>
 *   versionName=<versionName>
 *   versionCode=<versionCode>
 *   apkName=<apkName>
 *   apkSha256=<64-hex lowercase>
 *   apkSize=<bytes>
 *   apkCertSha256=<64-hex lowercase>
 *   keyId=<keyId>
 *
 * Public keys are pinned by `keyId` inside the app binary; unknown keys are always rejected
 * (no automatic trust of server-supplied keys). See `docs/UPDATE_MANIFEST.md` for rotation rules.
 */
object UpdateManifest {
    const val SUPPORTED_FORMAT_VERSION = 1
    const val SIGNATURE_ALGORITHM = "SHA256withECDSA"

    data class Payload(
        val formatVersion: Int,
        val applicationId: String,
        val versionName: String,
        val versionCode: Long,
        val apkName: String,
        val apkSha256: String,
        val apkSize: Long,
        val apkCertSha256: String,
        val keyId: String,
        val signatureBase64: String,
    )

    /**
     * Pinned trusted manifest public keys (`keyId` -> X.509 SPKI DER in Base64).
     * Populated when the repository owner provisions `ZENKAI_MANIFEST_PRIVATE_KEY_PEM` in CI.
     */
    val TRUSTED_PUBLIC_KEYS: Map<String, String> = mapOf(
        "zenkai-manifest-ec256-v1" to "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE5oo3NMEb0nrLtyIRgHpHLdewwWILMHMs9OX6EymYlK9NuzuiarmT1WzJS7GwiUfxkCur2p1btgtOF0UY43vOXw==",
    )

    fun canonicalBytes(p: Payload): ByteArray = buildString {
        append("v").append(p.formatVersion).append('\n')
        append("applicationId=").append(p.applicationId).append('\n')
        append("versionName=").append(p.versionName).append('\n')
        append("versionCode=").append(p.versionCode).append('\n')
        append("apkName=").append(p.apkName).append('\n')
        append("apkSha256=").append(p.apkSha256.lowercase()).append('\n')
        append("apkSize=").append(p.apkSize).append('\n')
        append("apkCertSha256=").append(p.apkCertSha256.lowercase()).append('\n')
        append("keyId=").append(p.keyId).append('\n')
    }.toByteArray(Charsets.UTF_8)

    fun parse(jsonText: String): Payload {
        val obj = JSONObject(jsonText)
        val formatVersion = obj.optInt("formatVersion", -1)
        require(formatVersion == SUPPORTED_FORMAT_VERSION) { "Unsupported manifest formatVersion: $formatVersion" }
        val appId = obj.optString("applicationId").trim()
        val versionName = obj.optString("versionName").trim()
        val versionCode = obj.optLong("versionCode", -1L)
        val apkName = obj.optString("apkName").trim()
        val apkSha = UpdateSecurity.parseSha256Digest(obj.optString("apkSha256"))
            ?: error("Invalid apkSha256 in manifest")
        val apkSize = obj.optLong("apkSize", -1L)
        val certSha = UpdateSecurity.parseSha256Digest(obj.optString("apkCertSha256"))
            ?: error("Invalid apkCertSha256 in manifest")
        val keyId = obj.optString("keyId").trim()
        val sig = obj.optString("signature").trim()
        require(appId.isNotEmpty() && versionName.isNotEmpty() && versionCode > 0L && apkName.isNotEmpty() && apkSize > 0L && keyId.isNotEmpty() && sig.isNotEmpty()) {
            "Incomplete signed manifest fields"
        }
        return Payload(
            formatVersion = formatVersion,
            applicationId = appId,
            versionName = versionName,
            versionCode = versionCode,
            apkName = apkName,
            apkSha256 = apkSha,
            apkSize = apkSize,
            apkCertSha256 = certSha,
            keyId = keyId,
            signatureBase64 = sig,
        )
    }

    /** Verifies manifest ECDSA P-256 signature against pinned [trustedKeys] map (never accepts unknown keyId). */
    fun verifySignature(
        payload: Payload,
        trustedKeys: Map<String, String> = TRUSTED_PUBLIC_KEYS,
    ): Boolean {
        val spkiBase64 = trustedKeys[payload.keyId] ?: return false
        return runCatching {
            val keyBytes = Base64.getDecoder().decode(spkiBase64.trim())
            val pubKey: PublicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(keyBytes))
            val sigBytes = Base64.getDecoder().decode(payload.signatureBase64.trim())
            val verifier = Signature.getInstance(SIGNATURE_ALGORITHM)
            verifier.initVerify(pubKey)
            verifier.update(canonicalBytes(payload))
            verifier.verify(sigBytes)
        }.getOrDefault(false)
    }
}

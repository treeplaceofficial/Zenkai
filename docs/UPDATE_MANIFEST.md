# Signed Update Manifest Specification

Zenkai uses a detached, cryptographically signed update manifest (`Zenkai-<versionName>.manifest.json`) published alongside the signed release APK on official GitHub Releases (`treeplaceofficial/Zenkai`).

## Trust Model
1. **First installation:** Users verify the downloaded APK externally using the published SHA-256 checksum and the official signing certificate fingerprint (`09516d4e1c6202cad61c0cece479a6694017b68e142246b103556185b2631f40`).
2. **Subsequent updates:** The installed Zenkai binary verifies:
   - HTTPS-only static host allowlist and manual validation of every redirect hop (`301`/`302`/`307`/`308`);
   - Signed manifest signature (`SHA256withECDSA` on NIST P-256 / `secp256r1`) against pinned `keyId` public keys;
   - Exact `applicationId` (`com.zenkai.recorder`), strict `versionCode` growth (no downgrade or same-version replay), file size, free space, and streaming SHA-256;
   - Android APK v2/v3 signature and ordered `signingCertificateHistory` lineage (`UpdateSecurity.signingLineageMatches`).
3. **Key loss notice:** If the APK signing keystore is permanently lost, Android will refuse in-place updates over existing installations; a fresh uninstall/reinstall under a new key would be required. The private repository `treeplaceofficial/zenkai-keystore-backup` does **not** replace an encrypted offline backup and is never automatically readable by public GitHub Actions.

## Manifest Format (`formatVersion = 1`)
```json
{
  "formatVersion": 1,
  "applicationId": "com.zenkai.recorder",
  "versionName": "1.4.5",
  "versionCode": 10911,
  "apkName": "Zenkai-1.4.5.apk",
  "apkSha256": "<64-char lowercase hex>",
  "apkSize": 12345678,
  "apkCertSha256": "09516d4e1c6202cad61c0cece479a6694017b68e142246b103556185b2631f40",
  "keyId": "zenkai-manifest-ec256-v1",
  "signature": "<Base64 DER ECDSA-P256-SHA256>"
}
```

## Canonical Signed Payload
To eliminate JSON whitespace or escaping ambiguity, the ECDSA P-256 signature is computed over the exact UTF-8, LF-terminated canonical text:
```text
v1
applicationId=<applicationId>
versionName=<versionName>
versionCode=<versionCode>
apkName=<apkName>
apkSha256=<apkSha256>
apkSize=<apkSize>
apkCertSha256=<apkCertSha256>
keyId=<keyId>
```

## Key Separation & Rotation
- The manifest signing private key (`ZENKAI_MANIFEST_PRIVATE_KEY_PEM`) is stored separately from the Android APK keystore in GitHub Actions Secrets and never committed to the repository or build artifacts.
- Public keys are pinned by `keyId` inside `UpdateManifest.TRUSTED_PUBLIC_KEYS`. Unknown `keyId` values are unconditionally rejected (never auto-accepted from the server).
- To rotate the manifest key: (1) ship a signed release containing both the old and new `keyId` public keys, (2) switch CI to sign with the new `keyId`, (3) retire the old `keyId` in a subsequent release.

<p align="right"><strong>English</strong> | <a href="README.ru.md">Русский</a></p>

<p align="center"><img src="docs/img/icon.svg" width="112" alt="Zenkai Screen Recorder"></p>

<h1 align="center">Zenkai Screen Recorder</h1>

<p align="center">
  Offline open-source Android screen recorder built for file crash safety and smooth 120 Hz UI.<br>
  No ads, no analytics, no telemetry, no accounts · 25 built-in languages · GNU GPL-3.0-or-later.
</p>

<p align="center">
  <a href="https://github.com/treeplaceofficial/Zenkai/releases/latest"><img src="https://img.shields.io/github/v/release/treeplaceofficial/Zenkai?label=Release&color=E53935&style=flat-square" alt="Latest Release"></a>
  <a href="https://github.com/treeplaceofficial/Zenkai/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/treeplaceofficial/Zenkai/ci.yml?branch=main&label=CI&style=flat-square" alt="CI Status"></a>
  <a href="https://github.com/treeplaceofficial/Zenkai/actions/workflows/codeql.yml"><img src="https://img.shields.io/github/actions/workflow/status/treeplaceofficial/Zenkai/codeql.yml?branch=main&label=CodeQL&style=flat-square" alt="CodeQL Status"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0--or--later-blue?style=flat-square" alt="License GPL-3.0-or-later"></a>
  <a href="#android-compatibility"><img src="https://img.shields.io/badge/Android-8.0%E2%80%9317%20(API%2026%E2%80%9337)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0-17"></a>
  <a href="#built-in-languages"><img src="https://img.shields.io/badge/Languages-25%20built--in-6C63FF?style=flat-square" alt="25 Built-in Languages"></a>
</p>

<p align="center">
  <b><a href="https://github.com/treeplaceofficial/Zenkai/releases/latest">Download APK</a></b> ·
  <a href="CHANGELOG.md">Changelog</a> ·
  <a href="docs/ARCHITECTURE.md">Architecture</a> ·
  <a href="docs/TESTING.md">Testing</a> ·
  <a href="SECURITY.md">Security</a> ·
  <a href="CONTRIBUTING.md">Contributing</a>
</p>

---

## Overview

**Zenkai Screen Recorder** (`com.zenkai.recorder`) is a local Android screen recorder designed around file reliability, honest hardware telemetry, and a smooth Jetpack Compose interface.

- **Author & Maintainer:** Raitorinkus
- **Official Repository:** https://github.com/treeplaceofficial/Zenkai
- **License:** [GNU GPL-3.0-or-later](LICENSE) with Section 7(b) attribution notice ([`NOTICE`](NOTICE))

---

## Network Policy & Privacy

**All core screen-recording, editing, and library features work 100% offline.**

Internet access is used **exclusively** for checking and downloading updates from official stable [GitHub Releases](https://github.com/treeplaceofficial/Zenkai/releases):

- Zero background network services, periodic workers, startup checks, telemetry, analytics, ads, accounts, or remote configs.
- **Strictly user-initiated updates:** Zenkai makes zero network requests on launch or while browsing tabs. GitHub Releases API is contacted **only when you explicitly tap Check for updates** (and APK download/installation runs strictly on explicit user tap). An active user-started download displays a cancellable system notification and removes partial files immediately on cancel or failure.
- **Honest Bug Reports:** diagnostic reports are assembled locally with full preview and optional user note, and shared only via the system Share/Copy sheet with explicit consent (no automatic upload to GitHub Issues without a configured backend).
- **Local-only storage:** `android:allowBackup="false"` and `<cloud-backup>` exclusion ensure preferences, local logs, recordings, and screenshots are never uploaded to cloud backup.
- Every request and redirect (`301`/`302`/`307`/`308`) is manually validated against a static HTTPS-only GitHub host allowlist.
- Before handing an APK to the Android system installer, Zenkai verifies the **ECDSA P-256 signed update manifest** ([`docs/UPDATE_MANIFEST.md`](docs/UPDATE_MANIFEST.md)), **V2/V3 signing certificate lineage**, `applicationId`, strict `versionCode` growth (anti-downgrade), `minSdk`, free space, and **SHA-256** checksum.

See [`SECURITY.md`](SECURITY.md) for the full threat model and verification rules.

---

## Implemented Features

### Video & Encoding
- Real hardware capability discovery via `DeviceCapabilitiesRepository` (7-state capability model, independent **AV1 Encoder** & **AV1 Decoder** probing, `isSizeSupported()` / `isSizeAndRateSupported()`) plus a user-triggered device codec test (**What this phone holds**).
- Resolution (native screen, standard presets, custom dimensions, 16 px macroblock alignment), 12 aspect ratios + custom ratio, fit/crop modes.
- Hardware **H.264 / AVC**, **H.265 / HEVC**, and **AV1** (when supported by the device encoder) in an 8-bit SDR BT.709 pipeline.
- Quality profiles with a **persistent Own profile** (manual resolution, FPS, bitrate, codec, bitrate mode, and engine settings are remembered and restored whenever you return to **Own**, regardless of preset switches in between), manual FPS up to display refresh rate (60 / 90 / 120 FPS), bitrate, `VBR` / `CBR` / `CQ`, and keyframe interval (1–5 s).
- Unified monotonic `MediaClock` (`CLOCK_BOOTTIME`), real-time encoder/audio threads (`THREAD_PRIORITY_URGENT_AUDIO`), dedicated `ZenkaiMuxWriterThread` with GOP-safe bounded `SampleQueue` (`32 MiB` / `512` samples, pooled byte buffers), standalone GOP-aware `ReplayBuffer`, monotonic `PTS`, and timeout-safe finalization.
- Rotation & foldable handling without losing previously recorded segments, `PARTIAL_WAKE_LOCK` background survival, plus smooth 6-step thermal (`≥ 5 s` hysteresis) and free-space monitoring.

### Audio
- Modes: mute, microphone, internal audio (`AudioPlaybackCapture`, Android 10+; gracefully degraded on Android 8–9), or both — mixed into one track or saved as **two separate audio tracks**.
- **Studio DSP (`AudioDsp`):** voice-triggered **Auto-Ducking** (~−10 dB smooth app-audio dip while speaking), hysteresis **Noise Gate**, and **soft-knee peak limiter** preventing voice clipping even at up to 300% gain.
- **Real-time volume balance:** live click-free microphone & app-sound sliders available both in Settings and inside the expanded Zenkai Dynamic Island during recording.
- Microphone input selector (built-in, wired, USB), sample rate, bitrate, codec (`AAC-LC` / `HE-AAC`), deterministic sample-counter `AudioPtsClock`, and **live microphone VU meter** before recording with dB level and silence/clipping/busy-mic warnings.

### UI, Overlays & Navigation
- **Opaque Push/Pop nested navigation (`NavHost`)** with `-25%` parallax + black scrim over the entire root screen (including `NavigationBar`/`NavigationRail`), **MD3 + Glass floating navigation dock** synced 1-to-1 with a single shared `HorizontalPager` (`beyondViewportPageCount = 3`), horizontal finger **scrubbing** with tick haptics, edge-to-edge landscape `NavigationRail`, and unified `ZenkaiOverlayHost` for all dialogs and bottom sheets (`alpha = 1.0f`, `translationY = 0f`, API 31+ `RenderEffect` blur, zero system `Dialog`/`AlertDialog`).
- 4 tabs (**Videos**, **Screenshots**, **Settings**, **Support**), two-state **Auto-rotate** (`ON` follows device orientation / `OFF` locks current orientation while keeping the system rotation button available), Light / Dark / pure AMOLED / Material You Dynamic Color themes, and adaptive app icons.
- **Zenkai Dynamic Island:** floating pill with live micro-waveform, timer, timeline, `FPS · codec` telemetry, live audio balance sliders, hide-without-stopping, and accidental-stop confirmation.
- System notification and **Android 16+ Live Updates**, Quick Settings Tiles, facecam overlay, logo/text watermark, screen drawing, and timestamp markers.

### Reliability, Player & Tools
- Atomic crash recovery (`RecoveryJournal` with `fd.sync()` + `.bak` backup) across `MediaStore`, SAF (`TREE`), and legacy `FILE` storage (Android 8–9), plus automatic recovery of pending screenshots.
- Two-tier RAM + disk thumbnail cache (`Thumbs`, `RGB_565`, bounded decoder pool, in-flight deduplication, look-ahead prefetch) + **Baseline & Startup Profiles** for smooth 120 Hz library scrolling.
- Built-in Media3 video player (`TextureView` with seamless `16:9 ↔ Fit` shared-bounds transition and swipe-down dismiss, OEM-neutral frosted-glass `VideoTimelineBar` scrubber with floating scrub preview and mark ticks, 3.5 s auto-hiding HUD, priority gestures, VFR frame-by-frame stepping, real audio track selector) and 1x–5x screenshot viewer.
- Trimming in two modes: **Fast Remux** (GOP-aligned lossless) and **Exact Re-encode** (`Media3 Transformer` with MP4 edit-list trimming disabled and post-export physical sample verification), plus **Merge**, **M4A audio extraction**, **Frame Grab**, and **GIF** export.
- Interactive **OEM Readiness Wizard** (`OemReadinessWizard`) with live checks for battery restrictions, Doze, Battery Saver, overlays, notifications, and OEM-specific autostart/background screens (HyperOS, One UI, ColorOS/OxygenOS/realme UI, OriginOS, MagicOS).

---

## Android Compatibility

Built with `minSdk = 26`, `targetSdk = 37`, `compileSdk = 37` ([`app/build.gradle.kts`](app/build.gradle.kts)).

| Android Version | API Level | Support & Capabilities |
| :--- | :---: | :--- |
| **Android 8.0–9** | 26–28 | Full screen recording (H.264 / H.265), microphone audio, lossless tools, legacy `FILE` storage + `RecoveryJournal`, 25 languages. Internal audio (`AudioPlaybackCapture`) is not available on API < 29. |
| **Android 10–11** | 29–30 | Adds `AudioPlaybackCapture` (internal audio & dual-track recording), Scoped Storage (`MediaStore` + SAF), and hardware codec telemetry. |
| **Android 12–13** | 31–33 | Adds Material You Dynamic Color, per-app language sync (`LocaleManager` on API 33+), `POST_NOTIFICATIONS` runtime check, and granular media permissions. |
| **Android 14–15** | 34–35 | Adds `MediaProjection` foreground service compliance, enhanced `SEGMENT_FREQUENT_TICK` haptics on dock scrubbing, and AV1 hardware encoding where supported by SoC. |
| **Android 16–17** | 36–37 | Adds system **Live Updates** (`POST_PROMOTED_NOTIFICATIONS`) status-bar / OEM island integration and full API 37 target compliance. |

> **Platform limitations:** `FLAG_SECURE` / DRM screens and voice calls cannot be captured per Android OS security policy. On aggressive OEM skins (HyperOS, ColorOS, OriginOS, One UI), disabling battery restrictions may be needed for long background sessions. See [`docs/COMPATIBILITY.md`](docs/COMPATIBILITY.md).

---

## Built-in Languages

All **25 languages** (including **RTL** for Arabic, Urdu, and Persian) are bundled directly inside the APK (`app/src/main/res/values*`), switchable in-app under **Settings → Appearance → Language**, and work 100% offline:

| | | | | |
| :---: | :---: | :---: | :---: | :---: |
| **English**<br>`en` | **中文 (简体)**<br>`zh-CN` | **हिन्दी**<br>`hi` | **Español**<br>`es` | **العربية** *(RTL)*<br>`ar` |
| **Français**<br>`fr` | **বাংলা**<br>`bn` | **Português (BR)**<br>`pt-BR` | **Bahasa Indonesia**<br>`id` | **اردو** *(RTL)*<br>`ur` |
| **Русский**<br>`ru` | **Deutsch**<br>`de` | **日本語**<br>`ja` | **ਪੰਜਾਬੀ**<br>`pa-IN` | **मराठी**<br>`mr` |
| **Italiano**<br>`it` | **Türkçe**<br>`tr` | **한국어**<br>`ko` | **Tiếng Việt**<br>`vi` | **ไทย**<br>`th` |
| **Nederlands**<br>`nl` | **فارسی** *(RTL)*<br>`fa` | **Қазақша**<br>`kk` | **Oʻzbekcha**<br>`uz` | **Polski**<br>`pl` |

See [`docs/LOCALIZATION.md`](docs/LOCALIZATION.md) for localization verification rules.

---

## Installation & Verification

1. Download **`Zenkai-<version>.apk`** from the [latest stable GitHub Release](https://github.com/treeplaceofficial/Zenkai/releases/latest).
2. Install the APK on your device. Recordings are saved to `Movies/Zenkai`, screenshots to `Pictures/Zenkai`, and extracted audio to `Music/Zenkai`.
3. Update in-app via **Support → Updates** or manually over an existing installation.

### APK Signature Verification (V2 + V3)

All official **Zenkai** releases are signed with the same release certificate (**SHA-256**):

```text
09:51:6D:4E:1C:62:02:CA:D6:1C:0C:EC:E4:79:A6:69:40:17:B6:8E:14:22:46:B1:03:55:61:85:B2:63:1F:40
```

```bash
apksigner verify --print-certs Zenkai-<version>.apk
```

---

## Android Permissions

| Permission | Purpose |
| :--- | :--- |
| `FOREGROUND_SERVICE*` | Reliable screen, microphone, camera, and floating-button foreground execution |
| `POST_NOTIFICATIONS` / `POST_PROMOTED_NOTIFICATIONS` | Recording controls notification and Android 16+ Live Updates |
| `RECORD_AUDIO` | Microphone and internal audio capture (`AudioPlaybackCapture`) |
| `CAMERA` | Only when the facecam overlay is explicitly enabled |
| `SYSTEM_ALERT_WINDOW` | Zenkai Dynamic Island, screen drawing, and facecam overlays |
| `READ_MEDIA_VIDEO` / `READ_MEDIA_IMAGES` (and legacy storage on API ≤ 32) | Listing and saving recordings and screenshots in the library |
| `INTERNET` | **Strictly** for cached release checks (12h TTL) and user-initiated downloads of verified APKs from official GitHub Releases |
| `REQUEST_INSTALL_PACKAGES` | Requested **only** when installing a downloaded and verified update |

`ACCESS_NETWORK_STATE` from transitive libraries is stripped (`tools:node="remove"`) and blocked in CI.

---

## Building from Source

Requires **JDK 17+** and **Android SDK 37** (`compileSdk 37`, `build-tools 37.0.0`).

```bash
./gradlew testDebugUnitTest            # unit tests
./gradlew lintDebug                    # Android lint
./gradlew assembleDebug                # debug APK (com.zenkai.recorder.debug)
./gradlew assembleRelease              # release APK (com.zenkai.recorder)
bash scripts/check_secrets.sh          # secret & forbidden-permission scan
python3 scripts/verify_repo.py         # repo, 25-locale, manifest & license gate
bash scripts/verify_apk.sh --mode debug app/build/outputs/apk/debug/app-debug.apk
```

GitHub Actions workflows (all SHA-pinned):
- [`.github/workflows/ci.yml`](.github/workflows/ci.yml) — repo, 25-locale, license, secret, unit-test, lint, build & APK checks.
- [`.github/workflows/release.yml`](.github/workflows/release.yml) — signed `Zenkai-<version>.apk` + `.sha256` + ECDSA P-256 `.manifest.json` draft release with V2/V3 cert verification.
- [`.github/workflows/codeql.yml`](.github/workflows/codeql.yml) — Kotlin/Android CodeQL security analysis.
- [`.github/workflows/dependency-review.yml`](.github/workflows/dependency-review.yml) — dependency vulnerability and license review.

---

## Documentation & Feedback

- **Architecture:** [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- **Android Compatibility:** [`docs/COMPATIBILITY.md`](docs/COMPATIBILITY.md)
- **Localization (25 languages & RTL):** [`docs/LOCALIZATION.md`](docs/LOCALIZATION.md)
- **Testing:** [`docs/TESTING.md`](docs/TESTING.md)
- **Releasing:** [`docs/RELEASING.md`](docs/RELEASING.md)
- **Security:** [`SECURITY.md`](SECURITY.md)
- **Support & Discussions:** [`SUPPORT.md`](SUPPORT.md) · [GitHub Discussions](https://github.com/treeplaceofficial/Zenkai/discussions)
- **Issues:** [Bug Report](https://github.com/treeplaceofficial/Zenkai/issues/new?template=bug_report.yml) · [Feature Request](https://github.com/treeplaceofficial/Zenkai/issues/new?template=feature_request.yml)
- **Contributing & Conduct:** [`CONTRIBUTING.md`](CONTRIBUTING.md) · [`CODE_OF_CONDUCT.md`](CODE_OF_CONDUCT.md)

---

## Authors & Contributors

We transparently credit everyone who contributed to building Zenkai:

| Contributor | Role & Contribution |
| :--- | :--- |
| **Raitorinkus** ([`@treeplaceofficial`](https://github.com/treeplaceofficial)) | Project author, repository owner, product direction, requirements, real-device testing, and release management |
| **Antigravity** *(Google DeepMind)* | AI engineering contributor: reliability audits (P0/P1), `RecoveryJournal`, `SampleQueue`, `Mux`/`CaptureService`, 25-language localization, MD3 + Glass UI & 120 Hz optimization, CI/CD, and security |
| **Claude** *(Anthropic)* | AI engineering contributor: early prototype, foundational components, and codebase iterations |

---

## License

Copyright © 2026 **Raitorinkus**.

Licensed under **GNU General Public License v3.0 or later ([`LICENSE`](LICENSE))** with an additional Section 7(b) attribution notice requiring preservation of author credit and original repository link ([`NOTICE`](NOTICE)).

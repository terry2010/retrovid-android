# RetroVid Android

[![Android CI](https://github.com/terry2010/retrovid-android/actions/workflows/android-ci.yml/badge.svg)](https://github.com/terry2010/retrovid-android/actions/workflows/android-ci.yml)
[![Release](https://img.shields.io/github/v/release/terry2010/retrovid-android?display_name=tag)](https://github.com/terry2010/retrovid-android/releases/latest)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Android-8.0%2B%20arm64-3ddc84.svg)](#requirements)
[![Website](https://img.shields.io/badge/website-terry2010.github.io%2Fretrovid--android-0f766e.svg)](https://terry2010.github.io/retrovid-android/)

**RetroVid Android turns an Android phone into a media converter, LAN HLS streaming server and online-video relay for retro handhelds — Nintendo 3DS / 2DS, PSP and PS Vita.** Convert local videos to battery-friendly 3DS/PSP/Vita formats, stream HLS over Wi‑Fi with automatic stereoscopic 3D detection (SBS / HSBS / OU / HOU), relay YouTube and Bilibili links to handheld browsers, burn or mux subtitles, and pair with a QR code. No root, no homebrew required on New 3DS/2DS or PS Vita.

English · [简体中文](README.zh-CN.md) · [日本語](README.ja.md) · [Website](https://terry2010.github.io/retrovid-android/) · [FAQ](FAQ.md) · [Download latest APK](https://github.com/terry2010/retrovid-android/releases/latest)

---

## Why RetroVid Android?

| Use case | What RetroVid does |
|---|---|
| **Watch on Nintendo 3DS / 2DS** | Stream local or online video from your phone browser-style: Enter the LAN URL on New 3DS/2DS, or convert files for the 3DS Camera / Home Menu player. Automatic stereoscopic 3D (SBS/HSBS/OU/HOU) detection and 3DS-compatible 400×240 / 800×240 HLS output. |
| **PS Vita / PSP playback** | Device-aware pages and HLS/faststart MP4 outputs for PS Vita and PSP browsers or media players. 2D sources stay 2D — never forced into 3D. |
| **Local conversion queue** | Presets compatible with the desktop RetroVid project: 3DS SBS 3D / 3DS 2D / Old 3DS 2D / Old 3DS SBS / PS Vita / PSP / 3D Format Converter. Queue, retry, cancel, preview, and publish to `Movies/RetroVid/`. |
| **Online relay** | Paste a YouTube or Bilibili URL. RetroVid resolves the title, formats and subtitles, bridges media through a loopback HTTP range bridge and streams HLS to the handheld without downloading the full video first. |
| **Subtitles** | Embedded or external SRT/ASS subtitles: convert to WebVTT for streaming, burn into video with libass, or soft-mux into MKV. |
| **No PC required** | The phone is the converter and server. Bundled FFmpeg 9.1 (arm64) runs entirely on-device. |

## Features

- **Three modes in one app:** local file conversion, LAN HLS streaming, online video relay (YouTube / Bilibili → handheld).
- **Automatic 3D detection:** metadata (Matroska stereo mode), filename tokens and pixel-content voting; manual override per job.
- **Device-aware HLS:** 3DS / Vita / PSP pages, watch-gated transcoding (SIGSTOP/SIGCONT freeze on idle), admission cap and frozen-producer cap, seek-driven restart with position-preserving cache rebuild.
- **3DS stereoscopic signaling:** frame-packing SEI for streaming, MKV `stereo_mode` metadata for 3D files, SBS SAR 1:2 handling.
- **Modern Android storage:** SAF import, MediaStore publish, Media3 ExoPlayer preview, Room queue, DataStore settings.
- **Foreground services & recovery:** conversion and streaming services with notifications, queue interruption recovery, optional self-update for sideload builds (system installer confirmation).
- **Trilingual UI:** English, 简体中文, 日本語.
- **No telemetry:** settings, queue, logs and settings stay on device. Online requests go to the selected site / configured proxy.

## Download & install

1. Open **[Releases](https://github.com/terry2010/retrovid-android/releases/latest)** and download `RetroVid-<version>-android.apk`.
2. On Android, allow installing unknown apps for your browser/file manager, then open the APK.
3. Android 8.0+ (API 26+), **arm64-v8a** only. Release APKs are built and signed by GitHub Actions; SHA-256 checksums are published with every release.

> The `play` flavor (no self-update / no `REQUEST_INSTALL_PACKAGES`) is also built in CI for store-style distribution. The sideload APK supports optional in-app update checks.

## Quick start

1. **Local conversion:** Add videos → pick the linked preset (e.g. `3DS (SBS 3D)` / `3DS (2D)` / `PSP`) → tap **Convert**. Output is saved to `Movies/RetroVid/`.
2. **LAN streaming:** Open **Stream**, start the server, connect the handheld to the same Wi‑Fi/hotspot, and scan the QR code or type the shown URL in the handheld browser.
3. **Online video:** On the Stream page open YouTube or Bilibili, paste a URL (or share text containing a URL) → tap the result to stream. Online sessions are ephemeral and expire automatically.
4. **3DS playback:** New 3DS/2DS can play the HLS stream directly in its browser; the app sends 3DS-safe pages and auto-enables 3D when content is stereoscopic.

## Requirements

| Item | Requirement |
|---|---|
| OS | Android 8.0+ (API 26), target/compile API 36 |
| ABI | arm64-v8a |
| Build | JDK 17+, Android SDK 36, Gradle 8.11.1 wrapper |
| Native | Bundled FFmpeg 9.1 + ffprobe in `app/src/main/jniLibs/arm64-v8a/` (no NDK needed for normal Gradle builds) |

## Build from source

```bash
git clone https://github.com/terry2010/retrovid-android.git
cd retrovid-android
./gradlew test detekt ktlintCheck lint
./gradlew :app:assembleSideloadRelease
```

Release signing reads `keystore.properties` (ignored by git; never commit keystores or passwords). CI injects the keystore via repository secrets. See [CONTRIBUTING.md](CONTRIBUTING.md) and [docs/10-testing.md](docs/10-testing.md).

## Architecture

```
app/          Android UI (Jetpack Compose Material 3), services, AppContainer, i18n
core/model    Job / Preset / Stereo / Remote / Settings domain models
core/engine   CommandBuilder, FFmpeg argument generation, probe parser, stereo detect, subtitles
core/data     Room queue, DataStore settings, presets, subtitle pipeline, local/remote prep
core/platform process supervisor, MediaStore publisher, APK installer, network/power helpers
core/relay    Kotlin resolver for Bilibili/YouTube, upstream range bridge, proxy policy
core/server   Ktor HLS/streaming server, session manager, 3DS/Vita/PSP pages
core/update   update protocol and downloader/downloader
native/ffmpeg FFmpeg build script, manifest, pinned source archives and license notices
docs/         Full design and verification documentation
site/         Static SEO/GEO/AEO landing page (GitHub Pages)
```

## Testing & quality

- 279 JVM/Robolectric test executions across model, engine, data, platform, relay, server, update and app modules.
- Core `core:*` line coverage **91.67%** (all 7 core modules ≥ 90%): model 98.86%, engine 90.89%, data 90.78%, platform 90.50%, relay 94.72%, server 90.08%, update 91.88%.
- Compose instrumentation suite (`DeviceE2ETest` + `UiRegressionTest`) on an Android 16 arm64 emulator: 11/11 passing.
- CI enforces `test detekt ktlintCheck lint` on pushes and PRs; tagged releases run tests and publish signed APKs.

## FAQ

<details>
<summary><strong>Does RetroVid Android need root or homebrew?</strong></summary>

No. New 3DS/2DS and PS Vita use the built-in browser to play HLS/faststart streams; old 3DS and PSP can play converted files copied to their SD card. Root/homebrew is not required on the phone or handheld.
</details>

<details>
<summary><strong>Which Android devices are supported?</strong></summary>

Android 8.0+ (API 26+) on arm64-v8a phones/tablets. Release APKs currently ship only the arm64-v8a native FFmpeg binaries.
</details>

<details>
<summary><strong>Why is the APK large (~30 MB)?</strong></summary>

It bundles static FFmpeg + ffprobe 9.1 binaries with libx264, libass, fontconfig, HarfBuzz, FriBidi, zimg, libvorbis and zlib so conversion and streaming work offline on-device without downloading binaries.
</details>

<details>
<summary><strong>Can RetroVid force 2D videos into 3D?</strong></summary>

No. 2D sources always resolve to 2D output (`Mono2D`), even when an SBS 3D preset is selected. Stereo inputs can be converted to SBS/OU/anaglyph formats using the 3D Format Converter preset.
</details>

<details>
<summary><strong>Are YouTube/Bilibili videos downloaded permanently?</strong></summary>

No. Online relay uses ephemeral cache directories and loopback range bridging; session artifacts evaporate after the configured idle TTL and are swept at startup. Use it only for content you may legally access.
</details>

<details>
<summary><strong>Does the app collect analytics?</strong></summary>

No telemetry or device identifiers. The optional update check sends only app version, OS, ABI, language and a random install ID, signed with the update protocol key.
</details>

<details>
<summary><strong>How do I update the app?</strong></summary>

Download the latest APK from Releases and install it over the old version (same signing key). Sideload builds can also check for updates in Settings.
</details>

<details>
<summary><strong>What license applies?</strong></summary>

The RetroVid Android source code is **Apache-2.0**. Bundled FFmpeg/x264 native binaries are GPL-family and distributed with their corresponding source archives and build scripts in `native/ffmpeg/` — see [NOTICE](NOTICE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
</details>

## SEO / GEO / AEO resources

- [Website / landing page](https://terry2010.github.io/retrovid-android/) — with structured data, FAQ and sitemap.
- [llms.txt](llms.txt) — concise machine-readable project overview for AI answer engines.
- [FAQ.md](FAQ.md) — detailed question/answer reference.
- [CITATION.cff](CITATION.cff) — citation metadata.
- [docs/](docs/) — architecture, streaming, online relay, testing and roadmap documents.
- [Desktop companion](https://github.com/terry2010/retrovid) — macOS/Windows/Linux version.

## License

- Application source: **[Apache License 2.0](LICENSE)**.
- Bundled native FFmpeg/x264 and other libraries: their respective licenses; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Corresponding native sources are in `native/ffmpeg/src/` with `native/ffmpeg/build_all.sh` and `native/ffmpeg/manifest.json`.
- RetroVid Android is an independent project and is not affiliated with Nintendo, Sony, YouTube or Bilibili. All trademarks belong to their owners.

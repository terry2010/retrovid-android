# RetroVid Android

[![Android CI](https://github.com/terry2010/retrovid-android/actions/workflows/android-ci.yml/badge.svg)](https://github.com/terry2010/retrovid-android/actions/workflows/android-ci.yml)
[![Release](https://img.shields.io/github/v/release/terry2010/retrovid-android?display_name=tag)](https://github.com/terry2010/retrovid-android/releases/latest)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](https://github.com/terry2010/retrovid-android/blob/main/LICENSE)
[![Platform](https://img.shields.io/badge/Android-8.0%2B%20arm64-3ddc84.svg)](#requirements)
[![Website](https://img.shields.io/badge/website-terry2010.github.io%2Fretrovid--android-0f766e.svg)](https://terry2010.github.io/retrovid-android/)

**RetroVid Android turns an Android phone into a media converter, LAN HLS streaming server and online-video relay for retro handhelds — Nintendo 3DS / 2DS, PSP and PS Vita.** Convert local videos to 3DS/PSP/Vita formats, stream HLS over Wi‑Fi with automatic stereoscopic 3D detection (SBS / HSBS / OU / HOU), relay YouTube and Bilibili links to handheld browsers, burn or mux subtitles, and pair with a QR code. No root on the phone and no homebrew required for browser streaming on New 3DS/2DS or PS Vita.

English · [简体中文](https://github.com/terry2010/retrovid-android/blob/main/README.zh-CN.md) · [日本語](https://github.com/terry2010/retrovid-android/blob/main/README.ja.md) · [Website](https://terry2010.github.io/retrovid-android/) · [FAQ](https://github.com/terry2010/retrovid-android/blob/main/FAQ.md) · [Download latest APK](https://github.com/terry2010/retrovid-android/releases/latest)

> **Prefer a desktop app?** Use **[RetroVid Desktop](https://terry2010.github.io/retrovid/)** ([GitHub](https://github.com/terry2010/retrovid)) for macOS, Windows and Linux — the sibling project with the same conversion, LAN streaming and YouTube/Bilibili relay workflow on a PC. Choose Desktop for a large-screen batch workflow; choose RetroVid Android when you want no PC at all.

## RetroVid Android vs RetroVid Desktop

| | **RetroVid Android** (this repository) | **[RetroVid Desktop](https://github.com/terry2010/retrovid)** |
|---|---|---|
| Runs on | Android 8.0+ phone/tablet (arm64-v8a) | macOS, Windows, Linux |
| Best for | Portable/no-PC use, phone hotspot, on-device conversion | Large-screen batch conversion and desktop workflow |
| Conversion engine | Bundled FFmpeg 9.1 on-device (arm64) | Bundled static FFmpeg on PC |
| Shared behavior | Same 3DS/PSP/Vita presets, 3D detection, HLS streaming, subtitle and online-relay model | Same feature set, behavior baseline for Android |
| License | Apache-2.0 | Apache-2.0 |
| Download | [Android APK releases](https://github.com/terry2010/retrovid-android/releases/latest) | [Desktop releases](https://github.com/terry2010/retrovid/releases/latest) |
| Source | [terry2010/retrovid-android](https://github.com/terry2010/retrovid-android) | [terry2010/retrovid](https://github.com/terry2010/retrovid) |

## Quick answers

- **What is RetroVid Android?** An open-source Android app (`com.terry2010.retrovid`) that converts videos and streams HLS to Nintendo 3DS/2DS, PSP and PS Vita, and relays YouTube/Bilibili links to their browsers.
- **Does it need a PC or homebrew?** No PC is required. New 3DS/2DS and PS Vita browser streaming needs no homebrew; old 3DS file playback needs a homebrew 3DS player; PSP streaming uses the homebrew Tilefinch browser.
- **Does it force 2D into 3D?** No — 2D sources always remain 2D (`Mono2D`). Stereo sources follow the selected output format.
- **Are online videos downloaded?** No — online sessions are ephemeral and expire after the idle TTL. Use it only for content you may legally access.
- **License?** App source is Apache-2.0; bundled FFmpeg/x264 native binaries are GPL-family with corresponding source archives and build scripts under `native/ffmpeg/`.

## Why RetroVid Android?

| Use case | What RetroVid does |
|---|---|
| **Watch on Nintendo 3DS / 2DS** | Stream local or online video from your phone to the New 3DS/2DS browser, or convert files for homebrew 3DS players such as topos / Video player for 3DS. Automatic stereoscopic 3D (SBS/HSBS/OU/HOU) detection and 3DS-compatible 400×240 / 800×240 output. |
| **PS Vita / PSP playback** | Device-aware pages and HLS/faststart MP4 outputs for PS Vita and PSP browsers or media players. 2D sources stay 2D — never forced into 3D. |
| **Local conversion queue** | Presets compatible with RetroVid Desktop: 3DS SBS 3D / 3DS 2D / Old 3DS 2D / Old 3DS SBS / PS Vita / PSP / 3D Format Converter. Queue, retry, cancel, preview, and publish to `Movies/RetroVid/`. |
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
- **No telemetry:** settings, queue and logs stay on device. Online requests go to the selected site or configured proxy.

## Download & install

1. Open **[Releases](https://github.com/terry2010/retrovid-android/releases/latest)** and download `RetroVid-<version>-android.apk`.
2. On Android, allow installing unknown apps for your browser/file manager, then open the APK.
3. Android 8.0+ (API 26+), **arm64-v8a** only. Release APKs are built and signed by GitHub Actions; SHA-256 checksums are published with every release.

> Only the self-updating sideload APK is published in GitHub Releases; there is no Play Store build. The sideload APK supports optional in-app update checks.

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

Release signing reads `keystore.properties` (ignored by git; never commit keystores or passwords). CI injects the keystore via repository secrets. See [CONTRIBUTING.md](https://github.com/terry2010/retrovid-android/blob/main/CONTRIBUTING.md) and [docs/10-testing.md](https://github.com/terry2010/retrovid-android/blob/main/docs/10-testing.md).

## Architecture

```
app/          Android UI (Jetpack Compose Material 3), services, AppContainer, i18n
core/model    Job / Preset / Stereo / Remote / Settings domain models
core/engine   CommandBuilder, FFmpeg argument generation, probe parser, stereo detect, subtitles
core/data     Room queue, DataStore settings, presets, subtitle pipeline, local/remote prep
core/platform process supervisor, MediaStore publisher, APK installer, network/power helpers
core/relay    Kotlin resolver for Bilibili/YouTube, upstream range bridge, proxy policy
core/server   Ktor HLS/streaming server, session manager, 3DS/Vita/PSP pages
core/update   update protocol and downloader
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

### Does RetroVid Android need root or homebrew?

No root is needed on the Android phone. New 3DS/2DS and PS Vita stream in their built-in browsers without homebrew. Old 3DS cannot stream in its stock browser (no HTML5 video) and PSP streaming uses the homebrew Tilefinch browser; converted files on 3DS require a homebrew player such as topos / Video player for 3DS, and PSP file playback requires a compatible player.

### Which Android devices are supported?

Android 8.0+ (API 26+) on arm64-v8a phones/tablets. Release APKs currently ship only the arm64-v8a native FFmpeg binaries.

### Why is the APK large (~30 MB)?

It bundles static FFmpeg + ffprobe 9.1 binaries with libx264, libass, fontconfig, HarfBuzz, FriBidi, zimg, libvorbis and zlib so conversion and streaming work offline on-device without downloading binaries.

### Can RetroVid force 2D videos into 3D?

No. 2D sources always resolve to 2D output (`Mono2D`), even when an SBS 3D preset is selected. Stereo inputs can be converted to SBS/OU/anaglyph formats using the 3D Format Converter preset.

### Are YouTube/Bilibili videos downloaded permanently?

No. Online relay uses ephemeral cache directories and loopback range bridging; session artifacts evaporate after the configured idle TTL and are swept at startup. Use it only for content you may legally access.

### Does the app collect analytics?

No telemetry. The optional update check sends only app version, OS, ABI, system language and a stable install ID derived from Android ID by one-way hash, signed with the update protocol key. The raw Android ID is never sent; reinstalling on the same device keeps the ID.

### How do I update the app?

Download the latest APK from Releases and install it over the old version (same signing key). Sideload builds can also check for updates in Settings.

### Is RetroVid Android the same as RetroVid Desktop?

They are sibling apps in the same RetroVid family: Android is a separate Kotlin/Jetpack Compose implementation for phones (Apache-2.0), while [RetroVid Desktop](https://github.com/terry2010/retrovid) is the Rust/egui macOS/Windows/Linux app (Apache-2.0). They share presets, device profiles and streaming behavior; choose Android for a no-PC workflow and Desktop for a PC workflow.

### What license applies?

The RetroVid Android source code is **Apache-2.0** ([LICENSE](https://github.com/terry2010/retrovid-android/blob/main/LICENSE)). Bundled FFmpeg/x264 native binaries are GPL-family and distributed with their corresponding source archives and build scripts in `native/ffmpeg/` — see [NOTICE](https://github.com/terry2010/retrovid-android/blob/main/NOTICE) and [THIRD_PARTY_NOTICES.md](https://github.com/terry2010/retrovid-android/blob/main/THIRD_PARTY_NOTICES.md).

## SEO / GEO / AEO resources

- [Website / landing page](https://terry2010.github.io/retrovid-android/) — with structured data, FAQ and sitemap.
- [llms.txt](https://github.com/terry2010/retrovid-android/blob/main/llms.txt) — concise machine-readable project overview for AI answer engines.
- [FAQ.md](https://github.com/terry2010/retrovid-android/blob/main/FAQ.md) — detailed question/answer reference.
- [CITATION.cff](https://github.com/terry2010/retrovid-android/blob/main/CITATION.cff) — citation metadata.
- [docs/](https://github.com/terry2010/retrovid-android/tree/main/docs) — architecture, streaming, online relay, testing and roadmap documents.
- [RetroVid Desktop website](https://terry2010.github.io/retrovid/) — landing page, FAQ, install guide and structured data.
- [RetroVid Desktop companion project](https://github.com/terry2010/retrovid) — macOS/Windows/Linux version.
- [RetroVid Desktop llms.txt](https://github.com/terry2010/retrovid/blob/main/llms.txt) — machine-readable desktop overview.

## License

- Application source: **[Apache License 2.0](https://github.com/terry2010/retrovid-android/blob/main/LICENSE)**.
- Bundled native FFmpeg/x264 and other libraries: their respective licenses; see [THIRD_PARTY_NOTICES.md](https://github.com/terry2010/retrovid-android/blob/main/THIRD_PARTY_NOTICES.md). Corresponding native sources are in `native/ffmpeg/src/` with `native/ffmpeg/build_all.sh` and `native/ffmpeg/manifest.json`.
- RetroVid Android is an independent project and is not affiliated with Nintendo, Sony, YouTube or Bilibili. All trademarks belong to their owners.

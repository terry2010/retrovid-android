# RetroVid Android — Frequently Asked Questions (FAQ)

> Short, factual answers for users and answer engines. See also [README.md](README.md) and [llms.txt](llms.txt).

## General

### What is RetroVid Android?
RetroVid Android (`com.terry2010.retrovid`) is an open-source Android app that converts videos to retro handheld formats, serves LAN HLS streams for Nintendo 3DS/2DS, PSP and PS Vita, and relays YouTube/Bilibili links to those devices without requiring a PC.

### Is RetroVid Android the same as RetroVid Desktop?
They are sibling projects in the same RetroVid family. RetroVid Android is an independent Kotlin/Jetpack Compose implementation for Android phones (Apache-2.0). [RetroVid Desktop](https://github.com/terry2010/retrovid) is the Rust/egui app for macOS, Windows and Linux (BSL-1.1, converting to Apache-2.0 four years after each release). They share presets, device profiles and streaming behavior. Choose Android for a no-PC workflow; choose Desktop for a PC-based batch/desktop workflow.

### Which version should I use?
Use **RetroVid Android** if you want to convert and stream entirely from an Android 8+ arm64 phone or use the phone as a portable hotspot/server. Use **[RetroVid Desktop](https://github.com/terry2010/retrovid)** if you prefer macOS/Windows/Linux, a larger screen, and desktop batch conversion.

### Is RetroVid Android free and open source?
Yes. The Android source code is licensed under Apache-2.0. Bundled FFmpeg/x264 native binaries are GPL-family and distributed with corresponding source archives and build scripts under `native/ffmpeg/`.

### Does it need root or homebrew?
No root is needed on Android. New 3DS/2DS and PS Vita can play HLS streams in their built-in browsers without homebrew. Old 3DS cannot stream in its stock browser (no HTML5 video) and needs a homebrew player for converted files; PSP streaming uses the homebrew Tilefinch browser, and PSP file playback needs a compatible player. Converted files can be copied to SD cards.

### Which Android versions and CPUs are supported?
Android 8.0 (API 26) and newer on arm64-v8a devices. Release APKs are arm64-only and target/compile Android API 36.

## Installation & updates

### Where do I download the APK?
From [GitHub Releases](https://github.com/terry2010/retrovid-android/releases/latest). Every release includes `RetroVid-<version>-android.apk`, an optional Play-style APK and `SHA256SUMS.txt`.

### Why does Android warn about unknown apps?
Sideload releases are self-signed (not distributed via Google Play), so Android asks you to allow installing unknown apps for your browser/file manager.

### How do updates work?
Install the newer APK over the old one; the same signing key preserves app data. Sideload builds also include an optional update check in Settings.

## Features & compatibility

### What video formats can it convert?
Anything the bundled FFmpeg 9.1 can decode (H.264/H.265/VP9/AV1 software decode, AAC/MP3/AC3/DTS/FLAC/Vorbis/Opus, and more) to presets for 3DS (SBS 3D / 2D / Old 3DS), PS Vita, PSP, or 3D Format Converter.

### How does 3D detection work?
Three layers: container metadata (stereo_mode), filename tokens (SBS/HSBS/OU/HOU/anaglyph), and pixel-content voting across sampled frames. Manual override always wins. 2D sources never get forced into 3D output.

### Does streaming transcode continuously?
No. Streaming is watch-gated: transcoding starts on demand, freezes after idle time (SIGSTOP on Unix/Android), wakes on the next request, and has admission/frozen caps. Completed cache entries are reused.

### Are online YouTube/Bilibili videos saved?
No. Online relay keeps ephemeral session directories that expire after the idle TTL and are swept at startup. The app uses a local loopback HTTP range bridge so FFmpeg only talks to localhost.

### Is there telemetry or tracking?
No analytics or advertising SDKs. The optional update check sends only version, OS, ABI, system language and a stable install ID derived from Android ID by one-way hash under the signed update protocol; the raw Android ID is never sent, and reinstalling on the same device keeps the ID.

## Troubleshooting

### The handheld cannot open the URL
Ensure the phone and handheld are on the same Wi‑Fi/hotspot, the stream server is running, and the selected address is reachable from the handheld's network. VPN interfaces are excluded from advertised LAN addresses; if the phone uses a VPN, enable split tunneling or disable it for local streaming.

### A conversion failed
Open the job detail to see the error and log tail. Check free storage, ensure the input is not corrupt, and try a different preset. Logs & diagnostics in Settings can export details.

### Where are converted files saved?
On Android 10+ they are published through MediaStore to `Movies/RetroVid/<preset subfolder>/`; on Android 8–9 they go to the public Movies directory and are media-scanned.

## License

### What license applies to the app vs FFmpeg?
RetroVid Android Kotlin/Java source: Apache-2.0. Bundled FFmpeg/x264 and other native libraries: their own licenses (GPL/LGPL/BSD/MIT-family). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for source archives, versions and build scripts. RetroVid Desktop uses BSL-1.1 and converts each release to Apache-2.0 after four years.

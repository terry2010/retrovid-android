# Third-Party Notices

RetroVid Android's own source code is licensed under **Apache License 2.0** (see [LICENSE](LICENSE)).
The release APK also contains third-party software under its own terms. This file summarizes the
components and where their corresponding source and license texts are available.

## Bundled native executables (GPL family)

The APK packages two executable native binaries built from the following sources and shipped in
`app/src/main/jniLibs/arm64-v8a/` as `libffmpeg.so` and `libffprobe.so`:

| Component | Version | Upstream license | Source archive in this repository |
|---|---|---|---|
| FFmpeg (`--enable-gpl`, includes libx264/libass/freetype/fontconfig/libvorbis/zimg/zlib) | 9.1 | GPL v2+ (GPL components built without `--enable-version3`) | `native/ffmpeg/src/ffmpeg-9.1.tar.xz` |
| x264 | master snapshot (SVE/SVE2 disabled) | GPL v2+ | `native/ffmpeg/src/master.tar.gz` |
| zlib | 1.3.1 | zlib License | `native/ffmpeg/src/zlib-1.3.1.tar.gz` |
| libogg | 1.3.5 | BSD 3-Clause | `native/ffmpeg/src/libogg-1.3.5.tar.xz` |
| libvorbis | 1.3.7 | BSD 3-Clause | `native/ffmpeg/src/libvorbis-1.3.7.tar.xz` |
| expat | 2.6.4 | MIT | `native/ffmpeg/src/expat-2.6.4.tar.gz` |
| FreeType | 2.13.3 | FreeType License / GPL v2 | `native/ffmpeg/src/VER-2-13-3.tar.gz` |
| FriBidi | 1.0.16 | LGPL v2.1+ | `native/ffmpeg/src/fribidi-1.0.16.tar.xz` |
| HarfBuzz | 10.2.0 | MIT | `native/ffmpeg/src/harfbuzz-10.2.0.tar.xz` |
| libunibreak | 6.1 | MIT / zlib-style | `native/ffmpeg/src/libunibreak-6.1.tar.gz` |
| fontconfig | 2.15.0 | MIT-style | `native/ffmpeg/src/fontconfig-2.15.0.tar.xz` |
| libass | 0.17.3 | ISC | `native/ffmpeg/src/libass-0.17.3.tar.xz` |
| zimg | 3.0.5 | LGPL v2.1 / WTFPL (upstream terms) | `native/ffmpeg/src/release-3.0.5.tar.gz` |

- Exact artifact hashes, toolchain (NDK 30.0.16248370), configure notes, and versions are recorded in
  [`native/ffmpeg/manifest.json`](native/ffmpeg/manifest.json).
- Build/rebuild script: [`native/ffmpeg/build_all.sh`](native/ffmpeg/build_all.sh).
- Source archive SHA-256 checksums: [`native/ffmpeg/SOURCES.sha256`](native/ffmpeg/SOURCES.sha256).
- The GPL native binaries are executed as separate subprocesses (`libffmpeg.so`, `libffprobe.so`)
  for media conversion, probing and streaming; they are not linked into the Kotlin application code.
  RetroVid Android's Kotlin/Java source is distributed under Apache-2.0. The complete corresponding
  source for the bundled native binaries is provided in `native/ffmpeg/src/` together with the build
  script and manifest in this repository. If you redistribute the APK, keep these sources, notices
  and license texts available and comply with GPL v2+ and LGPL obligations.

## Android / Kotlin dependencies

The app uses libraries under their respective licenses, including AndroidX / Jetpack Compose /
Media3 / Room / DataStore / WorkManager (Apache-2.0), Kotlin and kotlinx libraries (Apache-2.0),
Ktor (Apache-2.0), OkHttp / Okio (Apache-2.0), kotlinx.serialization (Apache-2.0), and ZXing
(Apache-2.0). Build dependencies are listed in `gradle/libs.versions.toml`; each artifact's license
is available from its Maven/GitHub distribution.

## Trademarks and content

Nintendo 3DS, Nintendo 2DS, PlayStation Portable, PlayStation Vita, YouTube and Bilibili are
trademarks of their respective owners. RetroVid Android is an independent project and is not
affiliated with or endorsed by any of them. You are responsible for using the app only with content
you are legally entitled to access and in compliance with applicable terms and laws.

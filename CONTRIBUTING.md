# Contributing to RetroVid Android

Contributions are welcome! Please read this short guide first.

## Development setup

- JDK 17+ and Android SDK 36 (`platforms;android-36`, `build-tools;36.0.0`).
- Use the Gradle wrapper (`./gradlew`), not a system Gradle.
- The bundled FFmpeg/ffprobe binaries in `app/src/main/jniLibs/arm64-v8a/` are checked in; no NDK is required for Android builds.

## Before opening a PR

```bash
./gradlew ktlintFormat
./gradlew test detekt ktlintCheck lint
./gradlew :app:assembleSideloadDebug
```

- Keep changes scoped and explain user-visible behavior changes.
- Add/update tests for bug fixes and features. Coverage gate target: core modules line coverage ≥90%.
- UI strings must be added in English, Simplified Chinese and Japanese (see `app/src/main/kotlin/com/terry2010/retrovid/i18n/I18n.kt`).
- Do not commit keystores, `keystore.properties`, APKs, build outputs, or signing passwords.
- Never include telemetry or background automatic transcoding: conversions only start from explicit user action.

## Native FFmpeg changes

If you change `app/src/main/jniLibs/arm64-v8a/*.so`, update `native/ffmpeg/manifest.json` (versions, sizes, SHA-256) and corresponding sources/build scripts under `native/ffmpeg/` with license notices. Preserve 16 KiB page alignment (`-Wl,-z,max-page-size=16384`) and `libass` support.

## License

By contributing, you agree your contributions are licensed under the Apache License 2.0 (see `LICENSE`).

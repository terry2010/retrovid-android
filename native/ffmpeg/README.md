# Native FFmpeg toolchain

The Android release APK ships prebuilt, statically linked executable binaries at:

- `app/src/main/jniLibs/arm64-v8a/libffmpeg.so`
- `app/src/main/jniLibs/arm64-v8a/libffprobe.so`

These are FFmpeg/ffprobe 9.1 builds (arm64-v8a, Android API 26+, 16 KiB page aligned) with x264,
libass, FreeType, fontconfig, HarfBuzz, FriBidi, libvorbis, zimg and zlib enabled and without
OpenSSL. Gradle/Android packaging does not need the NDK to build the APK because the binaries are
checked into `jniLibs`.

## Reproducible source

The pinned upstream source archives are stored in [`src/`](src/) and their SHA-256 hashes are in
[`SOURCES.sha256`](SOURCES.sha256). Version and build metadata plus artifact hashes live in
[`manifest.json`](manifest.json). [`build_all.sh`](build_all.sh) documents the exact cross-compile
steps (currently macOS host + Android NDK 30.0.16248370); it builds all static dependencies in
order and installs them into a private prefix before linking FFmpeg/ffprobe.

```bash
# One-time: extract the pinned archives into native/ffmpeg/extracted/ (structure expected by build_all.sh)
# then run the full build from this directory:
bash build_all.sh all
```

The build outputs are copied over `app/src/main/jniLibs/arm64-v8a/libffmpeg.so` and
`libffprobe.so`; the checked-in binaries match `manifest.json`:

```
e8266061a67b068af861c44ee4d41db2275c86ecf2efe1c5993fd4568bca9c03  libffmpeg.so
550a9d257a7e850dfb506c8e3cc8cd71a1b5947978e9ad2e09693840989c4385  libffprobe.so
```

See [`../../THIRD_PARTY_NOTICES.md`](../../THIRD_PARTY_NOTICES.md) for licensing details
(GPL/LGPL components; app source is Apache-2.0).

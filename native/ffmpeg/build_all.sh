#!/usr/bin/env bash
# Cross-compile FFmpeg 9.1 + static deps for Android arm64-v8a (API 26) with 16KB page alignment.
# Output: app/src/main/jniLibs/arm64-v8a/libffmpeg.so + libffprobe.so
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
SRC="$ROOT/src"
EXT="$ROOT/extracted"
BUILD="$ROOT/build"
PREFIX="$ROOT/prefix"
SHIM="$ROOT/shim"
NDK="${ANDROID_NDK_HOME:-$HOME/Library/Android/sdk/ndk/30.0.16248370}"
HOST_TAG="darwin-x86_64"
TC="$NDK/toolchains/llvm/prebuilt/$HOST_TAG"
BIN="$TC/bin"
SYSROOT="$TC/sysroot"
API=26
JOBS="$(sysctl -n hw.ncpu 2>/dev/null || echo 8)"

mkdir -p "$BUILD" "$PREFIX" "$SHIM"
# ---- shim tools with unversioned names expected by autotools/x264 ----
wrap() { printf '#!/bin/sh\nexec "%s" "$@"\n' "$2" > "$SHIM/$1"; chmod +x "$SHIM/$1"; }
wrap aarch64-linux-android-gcc "$BIN/aarch64-linux-android${API}-clang"
wrap aarch64-linux-android-cc "$BIN/aarch64-linux-android${API}-clang"
wrap aarch64-linux-android-clang "$BIN/aarch64-linux-android${API}-clang"
wrap aarch64-linux-android-g++ "$BIN/aarch64-linux-android${API}-clang++"
wrap aarch64-linux-android-cxx "$BIN/aarch64-linux-android${API}-clang++"
wrap aarch64-linux-android-clang++ "$BIN/aarch64-linux-android${API}-clang++"
wrap aarch64-linux-android-as "$BIN/aarch64-linux-android${API}-clang"
wrap aarch64-linux-android-ar "$BIN/llvm-ar"
wrap aarch64-linux-android-ranlib "$BIN/llvm-ranlib"
wrap aarch64-linux-android-strip "$BIN/llvm-strip"
wrap aarch64-linux-android-nm "$BIN/llvm-nm"
wrap aarch64-linux-android-ld "$BIN/ld.lld"
wrap aarch64-linux-android-strings "$BIN/llvm-strings"
wrap aarch64-linux-android-objcopy "$BIN/llvm-objcopy"
wrap aarch64-linux-android-objdump "$BIN/llvm-objdump"
wrap aarch64-linux-android-readelf "$BIN/llvm-readelf"
wrap aarch64-linux-android-size "$BIN/llvm-size"

export CC="$SHIM/aarch64-linux-android-clang"
export CXX="$SHIM/aarch64-linux-android-clang++"
export AR="$BIN/llvm-ar"
export RANLIB="$BIN/llvm-ranlib"
export STRIP="$BIN/llvm-strip"
export NM="$BIN/llvm-nm"
export PATH="$TC/bin:$PATH"
export PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig"
export PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig"
COMMON_CFLAGS="-O2 -fPIC -I$PREFIX/include"
COMMON_LDFLAGS="-L$PREFIX/lib -Wl,-z,max-page-size=16384"

cat > "$BUILD/cross.meson" <<EOF
[binaries]
c = '$CC'
cpp = '$CXX'
ar = '$AR'
strip = '$STRIP'
ranlib = '$RANLIB'
nm = '$NM'
pkgconfig = '/opt/homebrew/bin/pkg-config'
[host_machine]
system = 'android'
cpu_family = 'aarch64'
cpu = 'aarch64'
endian = 'little'
[properties]
needs_exe_wrapper = true
[built-in options]
c_args = ['-O2', '-fPIC', '-I$PREFIX/include']
cpp_args = ['-O2', '-fPIC', '-I$PREFIX/include']
c_link_args = ['-L$PREFIX/lib', '-Wl,-z,max-page-size=16384']
cpp_link_args = ['-L$PREFIX/lib', '-Wl,-z,max-page-size=16384', '-static-libstdc++']
EOF

step_done() { [ -f "$BUILD/$1.done" ]; }
mark_done() { touch "$BUILD/$1.done"; }

build_zlib() {
  step_done zlib && return 0
  echo "=== zlib ==="
  rm -rf "$BUILD/zlib"; cp -R "$EXT/zlib-1.3.1" "$BUILD/zlib"
  (cd "$BUILD/zlib" && CC="$CC" CFLAGS="$COMMON_CFLAGS" ./configure --static --prefix="$PREFIX" >/dev/null \
    && make -j"$JOBS" AR="$AR" ARFLAGS="rcs" RANLIB="$RANLIB" libz.a \
    && mkdir -p "$PREFIX/lib" "$PREFIX/include" && cp libz.a "$PREFIX/lib/" && cp zlib.h zconf.h "$PREFIX/include/") >"$BUILD/zlib.log" 2>&1
  mark_done zlib
}

build_x264() {
  step_done x264 && return 0
  echo "=== x264 ==="
  rm -rf "$BUILD/x264"; mkdir -p "$BUILD/x264"
  (cd "$EXT/x264-master" && CC="$CC" CXX="$CXX" AR="$AR" RANLIB="$RANLIB" STRIP="$STRIP" \
    ./configure --prefix="$PREFIX" --host=aarch64-linux-android --cross-prefix="$SHIM/aarch64-linux-android-" \
      --sysroot="$SYSROOT" --enable-static --enable-pic --disable-cli --disable-opencl \
      --extra-cflags="$COMMON_CFLAGS" >"$BUILD/x264.log" 2>&1 \
    && sed -i '' 's/#define HAVE_SVE 1/#define HAVE_SVE 0/' config.h \
    && sed -i '' 's/#define HAVE_SVE2 1/#define HAVE_SVE2 0/' config.h \
    && make clean >>"$BUILD/x264.log" 2>&1 \
    && make -j"$JOBS" >>"$BUILD/x264.log" 2>&1 && make install >>"$BUILD/x264.log" 2>&1)
  mark_done x264
}

build_ogg() {
  step_done ogg && return 0
  echo "=== libogg ==="
  rm -rf "$BUILD/ogg"; mkdir -p "$BUILD/ogg"
  (cd "$BUILD/ogg" && "$EXT/libogg-1.3.5/configure" --host=aarch64-linux-android --prefix="$PREFIX" \
      --disable-shared --enable-static CFLAGS="$COMMON_CFLAGS" LDFLAGS="$COMMON_LDFLAGS" >"$BUILD/ogg.log" 2>&1 \
      && make -j"$JOBS" >>"$BUILD/ogg.log" 2>&1 && make install >>"$BUILD/ogg.log" 2>&1)
  mark_done ogg
}

build_vorbis() {
  step_done vorbis && return 0
  echo "=== libvorbis ==="
  rm -rf "$BUILD/vorbis"; mkdir -p "$BUILD/vorbis"
  (cd "$BUILD/vorbis" && "$EXT/libvorbis-1.3.7/configure" --host=aarch64-linux-android --prefix="$PREFIX" \
      --disable-shared --enable-static --disable-docs --disable-examples --disable-oggtest \
      CFLAGS="$COMMON_CFLAGS" LDFLAGS="$COMMON_LDFLAGS" >"$BUILD/vorbis.log" 2>&1 \
      && make -j"$JOBS" >>"$BUILD/vorbis.log" 2>&1 && make install >>"$BUILD/vorbis.log" 2>&1)
  mark_done vorbis
}

build_expat() {
  step_done expat && return 0
  echo "=== expat ==="
  rm -rf "$BUILD/expat"; mkdir -p "$BUILD/expat"
  (cd "$BUILD/expat" && "$EXT/expat-2.6.4/configure" --host=aarch64-linux-android --prefix="$PREFIX" \
      --disable-shared --enable-static --without-docbook --without-xmlwf --without-examples \
      CFLAGS="$COMMON_CFLAGS" LDFLAGS="$COMMON_LDFLAGS" >"$BUILD/expat.log" 2>&1 \
      && make -j"$JOBS" >>"$BUILD/expat.log" 2>&1 && make install >>"$BUILD/expat.log" 2>&1)
  mark_done expat
}

build_freetype() {
  step_done freetype && return 0
  echo "=== freetype ==="
  rm -rf "$BUILD/freetype"; mkdir -p "$BUILD/freetype"
  (cd "$BUILD/freetype" && "$EXT/freetype-VER-2-13-3/configure" --host=aarch64-linux-android --prefix="$PREFIX" \
      --disable-shared --enable-static --without-zlib --without-png --without-bzip2 --without-brotli --without-harfbuzz \
      CFLAGS="$COMMON_CFLAGS" LDFLAGS="$COMMON_LDFLAGS" >"$BUILD/freetype.log" 2>&1 \
      && make -j"$JOBS" >>"$BUILD/freetype.log" 2>&1 && make install >>"$BUILD/freetype.log" 2>&1)
  mark_done freetype
}

meson_build() {
  local name="$1" srcdir="$2"; shift 2
  step_done "$name" && return 0
  echo "=== $name ==="
  rm -rf "$BUILD/$name"
  (meson setup "$BUILD/$name" "$srcdir" --cross-file "$BUILD/cross.meson" --prefix "$PREFIX" \
     --default-library static --buildtype release "$@" >"$BUILD/$name.log" 2>&1 \
     && meson compile -C "$BUILD/$name" -j "$JOBS" >>"$BUILD/$name.log" 2>&1 \
     && meson install -C "$BUILD/$name" >>"$BUILD/$name.log" 2>&1)
  mark_done "$name"
}

build_fribidi() { meson_build fribidi "$EXT/fribidi-1.0.16" -Ddocs=false -Dtests=false; }
build_harfbuzz() { meson_build harfbuzz "$EXT/harfbuzz-10.2.0" -Dglib=disabled -Dgobject=disabled -Dfreetype=enabled -Dicu=disabled -Dcairo=disabled -Dtests=disabled -Ddocs=disabled -Dutilities=disabled -Dgraphite2=disabled -Dintrospection=disabled; }

build_zimg() {
  step_done zimg && return 0
  echo "=== zimg ==="
  rm -rf "$BUILD/zimg"; cp -R "$EXT/zimg-release-3.0.5" "$BUILD/zimg"
  (cd "$BUILD/zimg" && LIBTOOLIZE=/opt/homebrew/bin/glibtoolize autoreconf -i >/dev/null 2>&1 \
    && CC="$CC" CXX="$CXX" AR="$AR" RANLIB="$RANLIB" STRIP="$STRIP" \
       ./configure --host=aarch64-linux-android --prefix="$PREFIX" --enable-static --disable-shared \
       --disable-testapp --disable-example \
       CFLAGS="$COMMON_CFLAGS" CXXFLAGS="$COMMON_CFLAGS -std=c++14" LDFLAGS="$COMMON_LDFLAGS" \
       >"$BUILD/zimg.log" 2>&1 \
    && make -j"$JOBS" >>"$BUILD/zimg.log" 2>&1 \
    && make install >>"$BUILD/zimg.log" 2>&1)
  mark_done zimg
}

build_unibreak() {
  step_done unibreak && return 0
  echo "=== libunibreak ==="
  rm -rf "$BUILD/unibreak"; mkdir -p "$BUILD/unibreak"
  (cd "$BUILD/unibreak" && "$EXT/libunibreak-6.1/configure" --host=aarch64-linux-android --prefix="$PREFIX" \
      --disable-shared --enable-static CFLAGS="$COMMON_CFLAGS" LDFLAGS="$COMMON_LDFLAGS" >"$BUILD/unibreak.log" 2>&1 \
      && make -j"$JOBS" >>"$BUILD/unibreak.log" 2>&1 && make install >>"$BUILD/unibreak.log" 2>&1)
  mark_done unibreak
}

build_fontconfig() {
  step_done fontconfig && return 0
  echo "=== fontconfig ==="
  rm -rf "$BUILD/fontconfig"; mkdir -p "$BUILD/fontconfig"
  (cd "$BUILD/fontconfig" && "$EXT/fontconfig-2.15.0/configure" --host=aarch64-linux-android --prefix="$PREFIX" \
      --disable-shared --enable-static --disable-docs --disable-cache-build --disable-nls \
      --with-expat="$PREFIX" --with-expat-includes="$PREFIX/include" --with-expat-lib="$PREFIX/lib" \
      CFLAGS="$COMMON_CFLAGS" LDFLAGS="$COMMON_LDFLAGS" >"$BUILD/fontconfig.log" 2>&1 \
      && make -j"$JOBS" >>"$BUILD/fontconfig.log" 2>&1 && make install >>"$BUILD/fontconfig.log" 2>&1)
  mark_done fontconfig
}

build_libass() {
  step_done libass && return 0
  echo "=== libass ==="
  rm -rf "$BUILD/libass"; mkdir -p "$BUILD/libass"
  (cd "$BUILD/libass" && "$EXT/libass-0.17.3/configure" --host=aarch64-linux-android --prefix="$PREFIX" \
      --disable-shared --enable-static --enable-fontconfig --enable-harfbuzz --enable-fribidi \
      CFLAGS="$COMMON_CFLAGS" LDFLAGS="$COMMON_LDFLAGS" >"$BUILD/libass.log" 2>&1 \
      && make -j"$JOBS" >>"$BUILD/libass.log" 2>&1 && make install >>"$BUILD/libass.log" 2>&1)
  mark_done libass
}

build_ffmpeg() {
  step_done ffmpeg && return 0
  echo "=== ffmpeg ==="
  rm -rf "$BUILD/ffmpeg"; mkdir -p "$BUILD/ffmpeg"
  (cd "$BUILD/ffmpeg" && PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig" PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig" \
    "$EXT/ffmpeg-9.1/configure" \
      --prefix="$PREFIX" --target-os=android --arch=aarch64 --cpu=armv8-a --enable-cross-compile \
      --cc="$CC" --cxx="$CXX" --ar="$AR" --ranlib="$RANLIB" --strip="$STRIP" --nm="$NM" \
      --sysroot="$SYSROOT" --enable-pic --disable-autodetect \
      --disable-shared --enable-static --disable-doc --disable-debug --disable-symver --disable-ffplay --disable-sve --disable-sve2 --disable-sme --disable-sme-i16i64 --disable-sme2 \
      --enable-gpl --enable-libx264 --enable-libass --enable-libfreetype --enable-fontconfig \
      --enable-libharfbuzz --enable-libfribidi --enable-libvorbis --enable-libzimg --enable-zlib \
      --pkg-config-flags=--static \
      --extra-cflags="$COMMON_CFLAGS" \
      --extra-ldflags="$COMMON_LDFLAGS -static-libstdc++" \
      --extra-libs="-lm -lc++_static -lc++abi" >"$BUILD/ffmpeg-config.log" 2>&1 \
    && make -j"$JOBS" >"$BUILD/ffmpeg.log" 2>&1 \
    && mkdir -p "$PREFIX/bin" && cp ffmpeg ffprobe "$PREFIX/bin/")
  mark_done ffmpeg
}

case "${1:-all}" in
  zlib) build_zlib;; x264) build_x264;; ogg) build_ogg;; vorbis) build_vorbis;; expat) build_expat;;
  freetype) build_freetype;; fribidi) build_fribidi;; harfbuzz) build_harfbuzz;; zimg) build_zimg;;
  unibreak) build_unibreak;; fontconfig) build_fontconfig;; libass) build_libass;; ffmpeg) build_ffmpeg;;
  all)
    build_zlib; build_x264; build_ogg; build_vorbis; build_expat; build_freetype; build_fribidi
    build_harfbuzz; build_zimg; build_unibreak; build_fontconfig; build_libass; build_ffmpeg;;
  *) echo "unknown step $1"; exit 1;;
esac
echo "STEP ${1:-all} OK"

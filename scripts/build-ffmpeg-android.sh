#!/usr/bin/env bash
# Builds FFmpeg (with libx264) for Android arm64 as a program, packaged as libffmpeg.so.
# Output: app/src/main/jniLibs/arm64-v8a/libffmpeg.so
set -euxo pipefail
API=29
NDK="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:?no NDK}}"
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
ROOT="$PWD"
PREFIX="$ROOT/ffbuild/prefix"
mkdir -p "$PREFIX" ffbuild
export PATH="$TC/bin:$PATH"
export CC="$TC/bin/aarch64-linux-android${API}-clang"
export CXX="$TC/bin/aarch64-linux-android${API}-clang++"
export AR="$TC/bin/llvm-ar" RANLIB="$TC/bin/llvm-ranlib" STRIP="$TC/bin/llvm-strip" NM="$TC/bin/llvm-nm"

cd ffbuild
# ---- x264
git clone --depth 1 https://code.videolan.org/videolan/x264.git x264
cd x264
./configure --prefix="$PREFIX" --host=aarch64-linux-android --cross-prefix="$TC/bin/llvm-" \
  --enable-static --enable-pic --disable-cli --disable-opencl --extra-cflags="-fPIC"
make -j"$(nproc)"
make install
cd ..

# ---- FFmpeg
git clone --depth 1 --branch n7.1 https://github.com/FFmpeg/FFmpeg.git ffmpeg
cd ffmpeg
export PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig"
export PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig"
./configure --prefix="$PREFIX/ff" --target-os=android --arch=aarch64 --cpu=armv8-a --enable-cross-compile \
  --cc="$CC" --cxx="$CXX" --ar="$AR" --ranlib="$RANLIB" --strip="$STRIP" --nm="$NM" \
  --sysroot="$TC/sysroot" \
  --enable-gpl --enable-libx264 --enable-static --disable-shared --enable-pic \
  --disable-doc --disable-ffplay --disable-ffprobe --disable-avdevice --disable-network --disable-debug --disable-autodetect \
  --extra-cflags="-I$PREFIX/include -fPIE" --extra-ldflags="-L$PREFIX/lib -pie -Wl,-z,max-page-size=16384" \
  --pkg-config=pkg-config --pkg-config-flags=--static
make -j"$(nproc)"
mkdir -p "$ROOT/app/src/main/jniLibs/arm64-v8a"
"$STRIP" -o "$ROOT/app/src/main/jniLibs/arm64-v8a/libffmpeg.so" ffmpeg
ls -la "$ROOT/app/src/main/jniLibs/arm64-v8a/"
file "$ROOT/app/src/main/jniLibs/arm64-v8a/libffmpeg.so" || true

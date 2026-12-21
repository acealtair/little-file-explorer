#!/bin/bash
# Builds the JPEG XL decoder (libjxl, decoder only) for the three ABIs with modern clang aimed at the old
# NDK's sysroots (GCC 4.9 is too old for libjxl), and copies its headers.
set -e
NDK="$PWD/android-ndk-r10e"
OUT="$PWD/app/src/main/cpp"
SHIM="$PWD/tools/jxl-shim.h"
GX="$NDK/sources/cxx-stl/gnu-libstdc++/4.9"
rm -rf libjxl
git clone --depth 1 --branch v0.8.2 --recurse-submodules --shallow-submodules https://github.com/libjxl/libjxl.git
mkdir -p "$OUT/jxlheaders/jxl"
cp libjxl/lib/include/jxl/*.h "$OUT/jxlheaders/jxl/"

build() {
  abi="$1"; target="$2"; platform="$3"; arch="$4"; flags="$5"
  SR="$NDK/platforms/$platform/arch-$arch"
  F="--target=$target $flags --sysroot=$SR -fPIC -O2 -isystem $GX/include -isystem $GX/libs/$abi/include -DHWY_COMPILE_ONLY_EMU128 -D__STDC_FORMAT_MACROS -D__STDC_LIMIT_MACROS -isystem $PWD/tools/stubinc -include $SHIM"
  mkdir -p "build-jxl-$abi"
  (cd "build-jxl-$abi" && cmake ../libjxl -DCMAKE_SYSTEM_NAME=Linux -DCMAKE_SYSTEM_PROCESSOR="$arch" \
    -DCMAKE_C_COMPILER=clang -DCMAKE_CXX_COMPILER=clang++ -DCMAKE_TRY_COMPILE_TARGET_TYPE=STATIC_LIBRARY \
    -DCMAKE_C_FLAGS="$F" -DCMAKE_CXX_FLAGS="$F -nostdinc++ -std=c++11" \
    -DBUILD_TESTING=OFF -DJPEGXL_ENABLE_TOOLS=OFF -DJPEGXL_ENABLE_BENCHMARK=OFF -DJPEGXL_ENABLE_EXAMPLES=OFF \
    -DJPEGXL_ENABLE_MANPAGES=OFF -DJPEGXL_ENABLE_DOXYGEN=OFF -DJPEGXL_ENABLE_JNI=OFF -DJPEGXL_ENABLE_SJPEG=OFF \
    -DJPEGXL_ENABLE_OPENEXR=OFF -DJPEGXL_ENABLE_PLUGINS=OFF -DJPEGXL_ENABLE_VIEWERS=OFF -DJPEGXL_ENABLE_JPEGLI=OFF \
    -DJPEGXL_ENABLE_TCMALLOC=OFF -DJPEGXL_FORCE_SYSTEM_BROTLI=OFF -DJPEGXL_STATIC=ON -DJPEGXL_ENABLE_SKCMS=ON \
    -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5 > cmake.log 2>&1 \
    || { tail -40 cmake.log; exit 1; })
  make -C "build-jxl-$abi" -j4 -s jxl_dec-static > "build-jxl-$abi/make.log" 2>&1 || { grep -E "error|\*\*\*" "build-jxl-$abi/make.log" | head -40; exit 1; }
  mkdir -p "$OUT/jxllibs/$abi"
  cp "build-jxl-$abi/lib/libjxl_dec.a" "build-jxl-$abi/third_party/highway/libhwy.a" "$OUT/jxllibs/$abi/"
  cp "build-jxl-$abi/third_party/brotli/libbrotlidec-static.a" "$OUT/jxllibs/$abi/libbrotlidec.a"
  cp "build-jxl-$abi/third_party/brotli/libbrotlicommon-static.a" "$OUT/jxllibs/$abi/libbrotlicommon.a"
  cp build-jxl-$abi/lib/include/jxl/*.h "$OUT/jxlheaders/jxl/" 2>/dev/null || true
}

build armeabi armv5te-linux-androideabi android-3 arm "-march=armv5te -mfloat-abi=soft"
build armeabi-v7a armv7-linux-androideabi android-3 arm "-march=armv7-a -mfloat-abi=softfp -mfpu=vfpv3-d16"
build arm64-v8a aarch64-linux-android android-21 arm64 ""
ls -l "$OUT"/jxllibs/*/*.a

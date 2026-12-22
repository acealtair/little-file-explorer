#!/bin/bash
# Builds the AV1 decoder (libaom with its encoder, plain C) for the three ABIs with the old NDK toolchains,
# and copies its public headers, so the native library can link libavif against it.
set -e
NDK="$PWD/android-ndk-r10e"
export ANDROID_NDK_ROOT="$NDK"
OUT="$PWD/app/src/main/cpp"
rm -rf aom
git clone --depth 1 --branch v1.0.0 https://aomedia.googlesource.com/aom
mkdir -p "$OUT/aomheaders/aom"
cp aom/aom/*.h "$OUT/aomheaders/aom/"

build() {
  abi="$1"; toolchain="$2"; platform="$3"; arch="$4"; prefix="$5"; cpu="$6"; flags="$7"
  "$NDK/build/tools/make-standalone-toolchain.sh" --ndk-dir="$NDK" --toolchain="$toolchain" \
    --platform="$platform" --arch="$arch" --install-dir="$PWD/tc-$abi"
  mkdir -p "build-$abi"
  (cd "build-$abi" && cmake ../aom -DCMAKE_SYSTEM_NAME=Linux -DCMAKE_SYSTEM_PROCESSOR="$cpu" \
    -DCMAKE_C_COMPILER="$PWD/../tc-$abi/bin/$prefix-gcc" -DCMAKE_CXX_COMPILER="$PWD/../tc-$abi/bin/$prefix-g++" \
    -DCMAKE_C_FLAGS="$flags -fPIC -O2" -DAOM_TARGET_CPU=generic -DCONFIG_AV1_ENCODER=1 \
    -DCONFIG_MULTITHREAD=0 -DCONFIG_RUNTIME_CPU_DETECT=0 -DENABLE_DOCS=0 -DENABLE_EXAMPLES=0 \
    -DENABLE_TESTS=0 -DENABLE_TOOLS=0 -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5 > cmake.log 2>&1 \
    || { tail -40 cmake.log; exit 1; })
  make -C "build-$abi" -j4 aom > "build-$abi/make.log" 2>&1 || { tail -40 "build-$abi/make.log"; exit 1; }
  mkdir -p "$OUT/aomlibs/$abi"
  cp "build-$abi/libaom.a" "$OUT/aomlibs/$abi/"
}

build armeabi arm-linux-androideabi-4.9 android-3 arm arm-linux-androideabi arm "-march=armv5te -mfloat-abi=soft"
build armeabi-v7a arm-linux-androideabi-4.9 android-3 arm arm-linux-androideabi arm "-march=armv7-a -mfloat-abi=softfp -mfpu=vfpv3-d16"
build arm64-v8a aarch64-linux-android-4.9 android-21 arm64 aarch64-linux-android aarch64 ""
ls -l "$OUT"/aomlibs/*/libaom.a

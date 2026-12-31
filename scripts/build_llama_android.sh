#!/usr/bin/env bash
# Linux, Android NDK r27d, CMake and Ninja. No server, network runtime or GPU backends.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
ndk="${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME}"
bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
tools="$root/build/llama-tools"
rev=7b923e60af99239b876f33c192b736623ab573cf # llama.cpp v1.2.0
digest=f9de435f3b356d0be32198a3db551c100dcf2f6a4c85afb9c0f69a986a422fc0
src="$tools/llama.cpp-$rev"
mkdir -p "$tools"
if [[ ! -f "$tools/$rev.tar.gz" ]]; then
    curl -fsSL --retry 3 "https://codeload.github.com/ggml-org/llama.cpp/tar.gz/$rev" -o "$tools/$rev.tar.gz.part"
    mv "$tools/$rev.tar.gz.part" "$tools/$rev.tar.gz"
fi
echo "$digest  $tools/$rev.tar.gz" | sha256sum -c -
tar -xzf "$tools/$rev.tar.gz" -C "$tools"
cp "$src/LICENSE" "$root/shared/src/commonMain/composeResources/files/llama.cpp-LICENSE"
for abi in arm64-v8a x86_64; do
    out="$tools/$rev-$abi"
    cmake -S "$src" -B "$out" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_static \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DBUILD_SHARED_LIBS=OFF \
        -DLLAMA_BUILD_COMMON=OFF -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_TOOLS=OFF \
        -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_BUILD_SERVER=OFF -DLLAMA_BUILD_APP=OFF -DLLAMA_OPENSSL=OFF \
        -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF -DGGML_CPU_ARM_ARCH=armv8-a \
        -DGGML_AVX=OFF -DGGML_AVX2=OFF -DGGML_FMA=OFF -DGGML_F16C=OFF -DGGML_BMI2=OFF
    cmake --build "$out" --target llama --parallel "${JOBS:-4}"
    target=x86_64-linux-android
    if [[ "$abi" == arm64-v8a ]]; then target=aarch64-linux-android; fi
    name=libapagar_llama.so
    dest="$root/androidApp/src/main/jniLibs/$abi"
    symbols="$tools/symbols/$abi"
    mkdir -p "$dest" "$symbols"
    "$bin/${target}26-clang++" -std=c++17 -O2 -g -shared -fPIC -static-libstdc++ \
        -I"$src/include" -I"$src/ggml/include" "$root/androidApp/src/main/cpp/llama_jni.cpp" \
        -Wl,--start-group "$out/src/libllama.a" "$out"/ggml/src/libggml*.a -Wl,--end-group \
        -ldl -lm -llog -Wl,--build-id=sha1,--exclude-libs,ALL,--gc-sections,-z,defs,-z,max-page-size=16384,-soname,"$name" \
        -o "$symbols/$name"
    "$bin/llvm-strip" --strip-unneeded -o "$dest/$name" "$symbols/$name"
done

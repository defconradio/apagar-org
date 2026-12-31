#!/usr/bin/env bash
# Rebuild the bundled JNI libraries on Linux. Requires Rust with both Android targets and NDK r27d.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
rev=c2e03f26442ab2e4b9e14c3919a85eede2f86d84
tools="$root/build/voice-tools"
src="$tools/tinyasr-$rev"
bin="${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/linux-x86_64/bin"
if [[ ! -f "$src/src/lib.rs" ]]; then
    mkdir -p "$tools"
    git clone --filter=blob:none --no-checkout https://github.com/defconradio/tinyasr.git "$src"
    git -C "$src" restore --source="$rev" --worktree -- Cargo.toml src include LICENSE
fi
for target in aarch64-linux-android x86_64-linux-android; do
    abi=x86_64
    if [[ "$target" == aarch64-linux-android ]]; then abi=arm64-v8a; fi
    dest="$root/androidApp/src/main/jniLibs/$abi"
    symbols="$tools/symbols/$abi"
    mkdir -p "$dest" "$symbols"
    cargo build --manifest-path "$src/Cargo.toml" --features c-api --target "$target" --profile dev \
        --config 'profile.dev.opt-level=2' --config 'profile.dev.debug=1' --config 'profile.dev.panic="abort"'
    "$bin/${target}26-clang" -g -shared -fPIC -I"$src/include" "$root/androidApp/src/main/cpp/tinyasr_jni.c" \
        "$src/target/$target/debug/libtinyasr.a" -ldl -lm -llog \
        -Wl,--build-id=sha1,--exclude-libs,ALL,--gc-sections,-z,defs,-z,max-page-size=16384,-soname,libtinyasr.so \
        -o "$symbols/libtinyasr.so"
    "$bin/llvm-strip" --strip-unneeded -o "$dest/libtinyasr.so" "$symbols/libtinyasr.so"
done

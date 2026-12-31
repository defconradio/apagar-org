#!/usr/bin/env bash
# Called by the Android release task. Never put unstripped libraries in jniLibs.
set -euo pipefail
export LC_ALL=C
root="$(cd "$(dirname "$0")/.." && pwd)"
bin="${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/linux-x86_64/bin"
out="${1:?Expected a debug metadata directory}"

prepare() {
    local abi=$1 runtime=$2 name=$3
    local full="$root/build/$runtime-tools/symbols/$abi/$name"
    local shipped="$root/androidApp/src/main/jniLibs/$abi/$name"
    local debug="$out/$abi/$name.dbg"
    if [[ ! -s "$full" ]]; then
        echo "Missing $full. Run scripts/build_${runtime}_android.sh before packaging." >&2
        exit 1
    fi
    # A rebuild from the same revision can still have different addresses.
    if ! "$bin/llvm-strip" --strip-unneeded -o - "$full" | cmp -s - "$shipped"; then
        echo "Stale symbols: $full does not match $shipped" >&2
        exit 1
    fi
    mkdir -p "$out/$abi"
    "$bin/llvm-objcopy" --only-keep-debug "$full" "$debug"
    local id
    id=$(readelf -n "$shipped" | awk '/Build ID:/ {print $3}')
    if [[ -z "$id" ]] || ! readelf -n "$debug" | grep -F "Build ID: $id" >/dev/null ||
        ! readelf -SW "$debug" | grep -F '.debug_info' >/dev/null; then
        echo "Missing debug information or mismatched ELF build ID: $debug" >&2
        exit 1
    fi
    echo "$abi/$name: $id"
}

for abi in arm64-v8a x86_64; do
    prepare "$abi" voice libtinyasr.so
    prepare "$abi" llama libapagar_llama.so
done

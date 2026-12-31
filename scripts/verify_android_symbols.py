#!/usr/bin/env python3
"""Verify that a Play bundle and its standalone symbols resolve the same JNI builds."""

import argparse
import os
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile


METADATA = "BUNDLE-METADATA/com.android.tools.build.debugsymbols/"
MACHINES = {"arm64-v8a": "AArch64", "x86_64": "Advanced Micro Devices X86-64"}
SOURCES = {"libtinyasr.so": "tinyasr_jni.c", "libapagar_llama.so": "llama_jni.cpp"}


def run(*args):
    return subprocess.check_output(args, text=True, env={**os.environ, "LC_ALL": "C"})


def build_id(path, abi):
    header = run("readelf", "-hn", path)
    machine = re.search(r"Machine:\s+(.+)", header)
    if not machine or machine[1].strip() != MACHINES[abi]:
        raise SystemExit(f"Unexpected ELF machine for {abi}: {path}")
    match = re.search(r"Build ID: ([0-9a-f]+)", header)
    if not match:
        raise SystemExit(f"Missing build ID: {path}")
    return match[1]


def verify(bundle, symbols, work):
    expected = {f"{abi}/{name}.dbg" for abi in MACHINES for name in SOURCES}
    embedded = [n[len(METADATA):] for n in bundle.namelist() if n.startswith(METADATA)]
    if sorted(expected) != sorted(embedded) or sorted(expected) != sorted(symbols.namelist()):
        raise SystemExit(f"Unexpected metadata: AAB={embedded}, ZIP={symbols.namelist()}")
    for name in bundle.namelist():
        if name.startswith("base/lib/") and name.endswith(".so"):
            headers = run("readelf", "-lW", bundle.extract(name, work))
            loads = [line.split() for line in headers.splitlines() if line.strip().startswith("LOAD ")]
            if not loads or any(int(load[-1], 16) < 16384 for load in loads):
                raise SystemExit(f"ELF segment not aligned for 16 KiB pages: {name}")
    for entry in sorted(expected):
        abi = entry.split("/")[0]
        lib = Path(work, "base/lib", entry.removesuffix(".dbg"))
        debug = Path(symbols.extract(entry, work))
        if debug.read_bytes() != bundle.read(METADATA + entry):
            raise SystemExit(f"ZIP differs from embedded symbols: {entry}")
        identity = build_id(lib, abi)
        if identity != build_id(debug, abi) or ".debug_info" in run("readelf", "-SW", lib):
            raise SystemExit(f"Build ID mismatch or unstripped library: {entry}")
        # Check actual symbolication, not just metadata filenames and build IDs.
        symbol = re.search(r"^([0-9a-f]+) T Java_org_apagar_\w+_close$", run("nm", "-D", lib), re.M)
        if not symbol:
            raise SystemExit(f"Missing JNI close function: {entry}")
        frame = run("addr2line", "-e", debug, "0x" + symbol[1]).strip()
        if not re.search(re.escape(SOURCES[lib.name]) + r":[1-9]\d*", frame):
            raise SystemExit(f"Unresolved JNI frame: {entry}: {frame}")
        print(entry, identity, Path(frame).name)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("bundle", type=Path)
    parser.add_argument("symbols", type=Path)
    args = parser.parse_args()
    with zipfile.ZipFile(args.bundle) as aab, zipfile.ZipFile(args.symbols) as archive:
        with tempfile.TemporaryDirectory() as directory:
            verify(aab, archive, directory)

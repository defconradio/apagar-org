# Android native diagnostics (Alpha 7)

Keep both shipped JNI libraries stripped. Preserve their unstripped twins with
ELF build IDs in ignored build directories. Release preparation must fail on
missing or stale symbols rather than uploading a plausible but incorrect ZIP.

- Match each ARM64 and x86-64 library against the release input, use the NDK
  to extract debug metadata, and include it only as Play metadata. Ordinary
  development builds must still work from a checkout without Rust or the NDK.
- Verify the separate ZIP against the packaged libraries and symbolicate a
  JNI frame from each. Retain the ZIP alongside the matching release off Git.
- Check upstream LiteRT-LM and AndroidX binaries separately. Do not fabricate
  vendor symbols. Remove only redundant ABI-specific libraries, retaining
  AndroidX and all currently supported devices.
- Compare per-device downloads to Alpha 6 without modifying or publishing it.

## Local validation

The [release procedure](../local-ai-devices.md#native-release-symbols) produced
four matching `.so.dbg` files in the unsigned AAB and standalone ZIP. Both
JNI `close` functions resolved to source lines on both ABIs. Missing and
wrong-ABI symbol inputs failed preparation. All 20 packaged ELF libraries
passed the 16 KiB segment check. `zipalign -c -P 16 4` passed for both
64-bit APK splits generated with bundletool 1.18.3.

The LiteRT-LM Android 0.21.0 AAR has a JNI bridge only for ARM64 and x86-64.
The shipped build IDs are `f97be468bdad99fc3641a48cdfd3fe77` and
`60b168ba60f2693276aa1a06f7f4f4d4` respectively. Its AAR and
[upstream release](https://github.com/google-ai-edge/LiteRT-LM/releases/tag/v0.21.0)
contain no matching symbols. Re-stripping produced two small `.dbg` files
without source lines or a symbol table; the build now avoids this.

Removing only the three ARMv7 LiteRT support libraries reduced the estimated
minimum ARMv7 download from 10.63 MB to 5.78 MB versus Alpha 6. AndroidX
remains on all four ABIs. RMX3921 increased from 16.84 MB to 19.04 MB with
llama.cpp included. These are estimated device downloads, not bundle sizes.
No version bump, Play submission or signed Alpha 7 verification was performed.

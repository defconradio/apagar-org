# Install all compatible Android chat models

- Offer a compact action in chat settings only when the file engine provides
  batch installation. Preview missing files and usable storage locally; require
  confirmation, including disclosure of experimental editions.
- Count each compatible LiteRT-LM and GGUF file once, subtract resumable bytes,
  and recheck free space before starting and between downloads. Use exact pins.
  Leave TinyASR and system-managed Nano alone.
- Reuse the existing downloader sequentially without selecting or loading each
  model. Keep progress and pause available outside settings. On retry, skip
  complete files. Preserve the chat, draft, and backend preferences.
- Test with temporary files and local fixtures, not the user's installed models.

## Web parity

Use the same settings control for compatible CPU and WebGPU files. Compare
estimated origin quota minus usage with the pending files before starting
and between transfers. Fail closed when unavailable. Use a fresh worker per
file, keep the selected model and backend, and retain completed downloads.
Show the disabled action on both platforms when nothing is pending.

Use one Kotlin GGUF parser and batch queue. Platform adapters only enumerate
files, report usable space and transfer bytes. The shared trash action lists
installed app-owned backend files and sizes, asks for confirmation, then uses
the existing per-file removal paths; exclude system and voice models.

Browser estimates are not device free space. Firefox can raise the site's
quota on a user-approved persistence request; Chromium can report a rolling
10 GiB allowance. When the total exceeds the estimate, explain this before
confirmation, request persistence only on confirmation, then check each
file against a fresh estimate. Stop before a file that does not fit. Keep
the whole-queue free-space requirement on Android.

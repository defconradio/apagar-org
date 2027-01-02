# Changelog

## v0.1.0-alpha.10 - Unreleased

- Android build `9` and web use dark text on cream dialogs and a consistent style for the global prompt and chat transcript. The selected chat context count now appears in bold on a light blue background.
- The website's Google Play badge explains how to join the tester group, opt into the closed test and install Apagar. Existing testers can skip to installation. Android still opens the Play Store directly.
- The website declares its light color scheme to browsers to reduce automatic recoloring.

## v0.1.0-alpha.9

- Android build `8` and web show four fictional community posts on the home screen. Swipe or use the arrows to advance one post at a time. The layout fits one, two or three cards depending on screen width.
- In chat settings, choose how many previous exchanges to include (0–4 pairs). The default is two. Choose zero to send independent questions without prior messages.
- Two simulated MedGemma cases include their own instructions and four response fields. The app highlights a single severity color explicitly returned in a matching reply. It does not infer urgency, fill in missing fields or provide a clinical assessment.

## v0.1.0-alpha.8

- Android build `7` and web restore **Detectar y recordar**. After a successful microphone dictation, the next recording reuses the detected language. Select **Detectar y recordar** again to repeat detection.
- Manual language selection, microphone buffering and independent audio/video attachment detection are unchanged.

## v0.1.0-alpha.7

### Models and storage

- Android build `6` adds **CPU · llama.cpp** on supported 64-bit devices. Gemma 3 1B is now directly below Gemma 4 E2B in the Android and web pickers. Experimental community editions are separate downloads; standard editions remain the default.
- **Descargar todos** skips installed files. If browser storage is limited, the app requests persistent storage after confirmation, downloads the smallest files first and keeps completed downloads. Retry to finish when more space is available.
- The trash icon previews the file count and storage used before **Eliminar todos** removes downloaded chat models. It leaves Gemini Nano, voice files and settings intact.

### Chat and voice

- Follow-up questions use separate user and assistant turns across Android and web. Switching away from Chrome Gemini Nano cancels pending work and waits for session cleanup before loading the next model.
- Automatic microphone language detection waits for stronger evidence before remembering Spanish or English. Audio and video attachments still detect their language independently.

### Android packaging

- Release builds with `-PnativeSymbols` include matching TinyASR and llama.cpp crash symbols for Google Play. These symbols are not installed on the device. The app no longer packages three unused ARMv7 LiteRT libraries.

## v0.1.0-alpha.6 - 2026-12-31

### Dictate or transcribe on your device

- Tap the microphone in **AI local** to dictate in Spanish or English. Long-press to choose a language or **Detectar y recordar**. The first download adds about 68 MiB of speech models. You can use them without downloading a chatbot.
- Tap the paperclip to transcribe an audio recording or the audio track of a video. Each file detects its own language without changing the microphone setting. The opening words are buffered during detection.
- Review and edit the transcript before sending. Cancel to keep your previous draft. Apagar does not upload the file or analyze video frames. Only text goes to the local chatbot.

### Chat and models

- New chats start on Gemma 3 270M where supported. Opening chat or selecting a model does not start a download. Switching models starts a fresh conversation.
- Follow-up questions can use the last two completed exchanges, up to 1,024 estimated history tokens. **Nuevo chat** clears that context without removing downloads.
- Try Qwen3 1.7B alongside 0.6B, or opt into the experimental, text-only MedGemma 2 E4B. MedGemma is not a medical device or a substitute for professional advice.
- Supported models have a **Thinking** switch. A pulsing indicator and timer show the wait for a reply. Android now loads models on a separate screen.
- On the web, choose **Automático**, **CPU** or **WebGPU** in **Modelos locales** for Qwen3 0.6B and Gemma 4 E2B. Switching only the backend keeps the conversation and draft. You can remove each download separately.

### Updating and known limits

- Android build `5` (Android 8.0+, target API 36). Update through the same installation channel as before. Speech recognition requires a supported 64-bit device. Chat and speech weights are optional downloads.
- Browser CPU inference now uses Wllama and GGUF. Previous ONNX files cannot be reused or removed automatically. CPU and WebGPU downloads are separate.
- File support depends on the device's audio codecs. Detection chooses one language per file. Keep the app visible during transcription and check the text, especially names and numbers, before sending. See the [device guide](docs/local-ai-devices.md#transcribe-a-file).

## v0.1.0-alpha.5 - 2026-12-28

- Open local chat from the floating home-screen button on Android and web, or use the existing drawer shortcut.
- Android and web share the same home buttons and invoice dialogs. Tap outside the chat or an invoice to dismiss it.
- Android reports expired sign-in links and missing confirmation information, including when returning to an open app. Cancelling the Google account picker still returns to sign-in.
- Google sign-in now distinguishes an interrupted request, a network issue and a rejected sign-in. The browser remains available when native Google sign-in is unavailable.
- Local chat prefers an available Google model over a saved Qwen selection when opened. Manual model selection remains available. The ticker keeps moving while chat is open.
- Android build `4` (API 36, Android 8.0+). Update through the same channel as your previous installation. Model downloads are optional and not bundled.

## v0.1.0-alpha.4 - 2026-12-24

- Fixed an Android crash after sign-in when the home screen displayed a saved invoice. All 18 country flags now use PNGs instead of unsupported SVG drawables.
- Android now distinguishes a saved session from a new Google sign-in callback. A rejected saved session (401/403) returns to sign-in; temporary failures keep the saved account for retry.
- Android build `3`, targeting API 36. Updates Alpha 3 in place.

**APK SHA-256:** `bd95ec88da3fc4102658d3bfc51ea2c46206dc1fbb9a0277e6c3d94716eac4be`

## v0.1.0-alpha.3 - 2026-12-24

- **Eliminar mis datos** now asks you to confirm the account email before permanently deleting your app account and saved invoices. This does not delete your Google or GitHub account.
- Targets Android 16 (API 36). Requires Android 8.0 or later. Android displays `0.1.0-alpha.3` (build `2`).

Downloaded models stay on your device. **Known issue:** Loading large local models can temporarily freeze the interface on some GPUs.

**APK:** `apagar-org-release.apk`

**SHA-256:** `acf0083050ef8b0bcadcd0c1c39a16d9546488ea09ebb31746676d59d57f9002`

## v0.1.0-alpha.2 - 2026-12-24

- **Continuar con Google** now opens the native Android account picker. If the picker is unavailable, sign-in falls back to the browser. Cancelling returns to the login form.
- The sign-in screen links to the Spanish privacy policy and terms of service.

Install this signed APK over alpha.1 without uninstalling. Both releases display `0.1` (build `1`) in Android. Requires Android 8.0 or later.

**Known issue:** Loading large local models can temporarily freeze the interface on some GPUs.

**APK:** `apagar-org-release.apk`

**SHA-256:** `c88b39ac3ed7a094d5fac454348d187c476a6175b1342bd0235c440a2824b504`

## v0.1.0-alpha.1 - 2026-12-24

First signed Android alpha for testing. Requires Android 8.0 or later. Android displays version `0.1` (build `1`).

### Highlights

- Explore public debt estimates and download optional on-device chat models: Gemma 4 E2B, Qwen3 0.6B INT4 or Gemma 3 270M. Model files are not bundled in the APK.
- Each chat request includes only the current question and optional global prompt. Previous messages stay visible but are not sent again.
- Model switching and loading now show elapsed time, including when system animations are disabled.

**Known issue:** Loading large models can briefly freeze the interface on some GPUs. Wait for loading to finish before switching again. AI answers can be inaccurate.

**APK:** `apagar-org-release.apk`

**SHA-256:** `3ea6ff08f6a0312ce054c5a17ef23ebcbf8f740163fd55a0c86db24d944dfd0d`

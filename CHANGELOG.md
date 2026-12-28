# Changelog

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

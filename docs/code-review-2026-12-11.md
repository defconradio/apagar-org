# Code & Security Hardening Proposal (2026-12-11)

Baseline commit: `87ac23ddf64b88feed88088db74b835607151386` (`master`)

## Summary of Changes

1. **Database access control & constraints (`supabase/migrations/20261211000000_security_review_hardening.sql`)**
   - Enabled forced row-level security on `public.invoices`, dropped direct `authenticated` insert/select policies, and revoked table privileges from `public`, `anon`, and `authenticated` so reads and writes stay mediated by the `apagar-invoice` Edge Function (`service_role`).
   - Added `NOT VALID` check constraints enforcing bounded `invoice_id` / `invoice_number` / `country_name_es` lengths, ISO-style `country_code`, finite non-negative amounts, and bounded `line_items` JSON arrays (max 50 entries, 16 KB serialized).
   - Added `(user_id, created_at desc)` index to support the `latest_invoice` lookup.

2. **Edge Function hardening (`supabase/functions/apagar-invoice/index.ts`)**
   - Bounded JSON body reads to 32 KB (returning HTTP `413` when exceeded).
   - Validated and normalized all invoice fields, checking finite non-negative USD totals (`<= 1e12`), strict `invoice_id` format (`^[A-Za-z0-9._-]+$`), 2-3 letter uppercase `country_code`, and normalized `line_items` entries (stripping unexpected keys).
   - Verified ownership on `invoice_id` and `invoice_number` collisions: returns HTTP `200 { saved: false, duplicate: true }` only when owned by the caller, and HTTP `409` on cross-account conflict.
   - Logged database error codes server-side and returned generic client-safe messages instead of raw Postgres error text.
   - Omitted `Access-Control-Allow-Origin` for unrecognized origins and added `Cache-Control: no-store` and `X-Content-Type-Options: nosniff`.

3. **Web & deployment configuration (`vercel.json`, `scripts/`)**
   - Added `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer`, `Permissions-Policy`, and `Strict-Transport-Security` headers in `vercel.json` alongside existing `COOP`/`COEP`.
   - `scripts/deploy_edge_function.sh`: defaulted `verify_jwt` to `true` (overridable with `VERIFY_JWT=false`, validated to `true|false`).
   - `scripts/migrate_supabase.py`: removed the hardcoded `aws-2-us-east-1.pooler.supabase.com` fallback, passed migration filenames via `psql -v` (`:'migration_name'`) instead of string interpolation, gated destructive `--reset` behind `--yes`, and avoided restoring broad default `grant all` permissions to `anon` and `authenticated`.
   - `scripts/verify_supabase_invoices.sh`: replaced developer-local default env path (`/home/blackbox/...`) with `.env` and used a `mktemp` file removed via `trap` instead of a fixed `/tmp` path.
   - `scripts/serve_wasm.py`: defaulted `--host` to `127.0.0.1` instead of `0.0.0.0` and added `X-Content-Type-Options` / `Referrer-Policy` headers.

4. **Shared client authentication, session & error handling (`shared/src/`)**
   - Added `HttpStatusGuard.kt` and replaced raw `response.bodyAsText()` errors in `SupabaseInvoiceRepository.kt` with mapped Spanish messages preserving the HTTP status code. Also propagated `CancellationException` cleanly and checked Supabase config before sending requests.
   - Added `signOut(accessToken: String)` to `AuthRepository` and implemented `POST /auth/v1/logout` in `SupabaseAuthRepository`, checked HTTP success status before accepting auth/user payloads, URL-encoded the OAuth `provider` parameter, propagated `CancellationException`, and stopped returning raw exception text to the UI.
   - Updated `AuthViewModel.signOutActiveAccount()` to revoke the outgoing session token asynchronously and remain signed out instead of silently switching to another saved account.
   - Updated `InvoiceReceiptViewModel.clearLatestInvoice()` to also reset `savedInvoiceNumber` and `saveState` to `Idle` on sign-out, account switch, or quiz reset.
   - Updated `AuthBrowser.wasmJs.kt` to allow only `https://` or loopback `http://localhost` / `http://127.0.0.1` redirect targets, URL-decode callback `access_token` values safely, clear `sb_access_token` when switching to an unknown account, and stay signed out on `signOutActiveAccount()`.

5. **Android security defaults & repo hygiene (`androidApp/`, `.gitignore`)**
   - Wired `allowBackup="false"`, `fullBackupContent`, `dataExtractionRules`, and `networkSecurityConfig` in `AndroidManifest.xml`, excluded `sharedpref` and `database` from backups and device transfers, disabled cleartext HTTP traffic (`cleartextTrafficPermitted="false"`), and removed the three duplicate unreferenced XML files placed directly under `androidApp/src/main/res/`.
   - Untracked `iosApp/Frameworks/Shared.xcframework` (~64 MB compiled binaries) and `scripts/__pycache__/serve_wasm.cpython-312.pyc`, and added matching ignore patterns to `.gitignore`.

## Deferred Follow-Up Items
- Migrate web OAuth from URL-hash implicit tokens stored in `localStorage` to Authorization Code + PKCE (and add native Android/iOS OAuth + Keystore/Keychain storage).
- Add and browser-test a `Content-Security-Policy` header in `vercel.json` compatible with Compose Wasm and Chrome Prompt API.
- Recompute debt invoices server-side inside `apagar-invoice` from quiz answers if invoices become more than informational receipts.
- Move the default fallback `SUPABASE_URL` / `SUPABASE_PUBLISHABLE_KEY` in `AppModule.kt` to build-time configuration if deploying multiple environments.
- Compress `shared/src/commonMain/composeResources/drawable/hero.png` (1.59 MB) and pin GitHub Actions workflow versions to full commit SHAs.
- Confirm whether `android:label="Aguacate"` in `AndroidManifest.xml` should be renamed to `apagar.org`.

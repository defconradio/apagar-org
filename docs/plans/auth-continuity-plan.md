# Authentication continuity

Keep Supabase email confirmation enabled and retain the existing link template.
Do not change production redirects, SMTP, suppression lists or Edge Functions.

1. Separate provider sign-in from password registration. Make pending, failed
   and unconfirmed sign-in states actionable, including on small screens.
2. Complete provider callbacks once on Android and Wasm. Do not let a cached
   session hide a failed redirect, or a resend replace an in-flight verifier.
3. Test the password grant, provider callback and confirmation transitions
   using fakes and Ktor MockEngine. Verify KMP builds and checks on the PR.
4. Test a real provider round trip only on an allowed origin with a test account.
   Inspect historical delivery failures without sending messages.

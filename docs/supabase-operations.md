# Supabase Operations Runbook (`apagar-org`)

> Project ref: `jdoemiefndhijmonsypn` · No Supabase CLI required (uses `psql` via Python + `curl`).
> Never commit `.env`, `*.scp`, or any API keys/tokens.

---

## 0. Security Model (read this first)

**Layering.** Instructions guide, tool lists limit, hooks intercept, workflows validate, rulesets
enforce, audit logs record. No single control is trusted.

**What must never reach git:** the Supabase service-role/secret keys, the database password, the
`SUPABASE_ACCESS_TOKEN`, the JWT secret, the Vercel token, and `GOOGLE_SECRET`. All of them live only
in `.env`, which is gitignored (`.env`, `.env.*`, `*.env`, `vercel.env`).

**What is deliberately public** (the same as the reference `medicina-vial` repo):

| Value | Where | Why it's safe |
|---|---|---|
| Project URL `https://<ref>.supabase.co` | `AppModule.kt` default + `.env` | Not a secret; it is in every deployed bundle |
| Publishable/anon key `sb_publishable_…` | `AppModule.kt` default + `.env` | Client key; all access is gated by RLS |
| Project ref | `AppModule.kt`, `sec_todo.md` | Identifies the project, grants nothing |

**The real exposure surface is broader than `.env`.** Three things to keep in mind:

1. **`.env` is gitignored but present in local agent checkpoint refs.** The file was captured in
   `refs/agents/<session-id>/checkpoints/turn/*` commits. Those refs are **not on any remote** and
   `master`'s history never contained `.env` — but they must never be pushed. Verify with:
   `git log --all --oneline -- .env` and `git branch -r --contains <sha>` (expect "no branch").
2. **`sec_todo.md` is tracked and not ignored** (the `*.scp` rule does not match `.md`). Keep secrets
   out of it.
3. **RLS is the only thing protecting client-reachable data.** The publishable key is in the bundle,
   so every table needs RLS enabled with explicit policies. Anything the anon key can reach is
   effectively public.

**If a secret is exposed:** rotate first, then clean up. Reset the database password
(Database → Reset database password), rotate the publishable/secret keys (Settings → API Keys), and
regenerate the access token (Account → Access Tokens). A git history rewrite is not a substitute.

---

## 1. Required `.env` Variables (local only, gitignored)

```bash
SUPABASE_PROJECT_REF="jdoemiefndhijmonsypn"
SUPABASE_URL="https://jdoemiefndhijmonsypn.supabase.co"
NEXT_PUBLIC_SUPABASE_URL="https://jdoemiefndhijmonsypn.supabase.co"
NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY="sb_publishable_..."   # client-safe
SUPABASE_ANON_KEY="eyJ..."                                   # legacy client key
SUPABASE_SECRET_KEY="sb_secret_..."                          # SERVER ONLY
SUPABASE_SERVICE_ROLE_KEY="eyJ..."                           # SERVER ONLY, bypasses RLS
SUPABASE_JWT_SECRET="..."                                    # SERVER ONLY
SUPABASE_ACCESS_TOKEN="sbp_..."                              # account PAT for Edge deploys + secrets
POSTGRES_HOST="db.jdoemiefndhijmonsypn.supabase.co"
POSTGRES_USER="postgres"
POSTGRES_PASSWORD="..."                                      # SERVER ONLY
POSTGRES_DATABASE="postgres"
POSTGRES_POOLER_HOST="aws-2-us-east-1.pooler.supabase.com"
POSTGRES_URL="postgres://postgres.<ref>:<pw>@<pooler>:6543/postgres?sslmode=require"
POSTGRES_URL_NON_POOLING="postgres://postgres.<ref>:<pw>@<pooler>:5432/postgres?sslmode=require"
GOOGLE_ID="..."                                              # OAuth client id (not secret)
GOOGLE_SECRET="GOCSPX-..."                                   # OAuth client secret (SERVER ONLY)
VERCEL_TOKEN="..."                                           # matches the GitHub Actions secret
RESEND_API_KEY="re_..."                                      # Resend sending key for apagar.org (SERVER ONLY)
```

`RESEND_API_KEY` is used for two independent paths, and the same key covers both:

- **Auth confirmation** — GoTrue sends it over SMTP from `smtp.resend.com` (see section 5b).
- **Invoice email** — the `apagar-invoice` Edge Function sends it through the Resend HTTP API.

---

## 2. Database Migrations (`supabase/migrations/*.sql`)

All schema changes live in `supabase/migrations/` with timestamped filenames
(`YYYYMMDDHHMMSS_description.sql`). Applied migrations are recorded in
`supabase_migrations.schema_migrations`, so re-running is safe and idempotent. Each file runs inside a
single transaction and rolls back on failure.

```bash
# 1. Dry run — list applied [x] and pending [ ] migrations without modifying the DB
python3 scripts/migrate_supabase.py

# 2. Apply all pending migrations
python3 scripts/migrate_supabase.py --apply

# 3. Verify live tables, views, functions, RLS, and REST health
python3 scripts/migrate_supabase.py --verify

# 4. DESTROY public schema + ledger, then re-apply every migration (dev only)
python3 scripts/migrate_supabase.py --reset
```

Connection resolution: the runner tries the **pooler** first
(`aws-2-us-east-1.pooler.supabase.com`, pooled user `postgres.<ref>`, port 5432 for session mode) and
falls back to the direct host. Keys/host/password come from `.env` — never from CLI args or source.

`--reset` drops `public` **and** `supabase_migrations`, then restores the default grants for
`postgres`/`anon`/`authenticated`/`service_role`. The `auth` schema is **not** touched, so
`auth.users` (and existing logins) survive.

### Verified run (2026-12-10)

| Step | Command | Result |
|---|---|---|
| Dry run | `python3 scripts/migrate_supabase.py` | 1 total, 0 applied, 1 pending |
| Apply | `... --apply` | `applied: 20261129000000_create_invoices_table.sql`, `tables=1 rls_on=1` |
| Destroy + re-migrate | `... --reset` | schema recreated, migration re-applied, `REST: HTTP 200 on /invoices` |
| Idempotency | `... ` (re-run) | 1 applied, 0 pending |
| Health | `... --verify` | `tables=1 views=0 fns=0 rls_on=1`, `REST: HTTP 200` |
| Policies | `select policyname, cmd from pg_policies` | `INSERT` + `SELECT` policies present |
| Existing verifier | `./scripts/verify_supabase_invoices.sh` | schema matches, `HTTP 200` |

### Creating a new migration

1. Add `supabase/migrations/YYYYMMDDHHMMSS_my_change.sql`.
2. Never edit an already-applied migration expecting it to re-run — always create a new timestamped file.
3. Run the dry run, then `--apply`.

---

## 3. Edge Function Deploy Model (`supabase/functions/<slug>/index.ts`)

The reference repo keeps all server-authoritative logic in an Edge Function so that no
service-role/secret key ever ships in the Wasm bundle: the browser sends its user JWT, and the
function verifies it with `admin.auth.getUser(token)` before touching the database.

**Shop-floor pattern to copy (`medicina-vial`):**

- `Deno.serve` handler with an explicit `ALLOWED_ORIGINS` allow-list and a `corsHeadersFor(origin)` helper.
- Secrets read from `Deno.env` (`SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY`, plus feature secrets).
- Deployed with **curl only** — `scripts/deploy_edge_function.sh` posts the file to
  `POST /v1/projects/$SUPABASE_PROJECT_REF/functions/deploy?slug=<slug>` with `verify_jwt: true`
  (the gateway rejects unauthenticated calls before the function runs), then asserts a
  `HTTP/2 200` `OPTIONS` preflight.
- Feature secrets pushed via `POST /v1/projects/$ref/secrets` with the PAT — never committed.

**Status in this repo: implemented.** `supabase/functions/apagar-invoice/index.ts` is the
server-authoritative invoice endpoint. The browser sends its user JWT, the function verifies it with
`admin.auth.getUser(token)`, and all database access goes through the service-role client. The
`invoices` table has `force row level security` with **no** client policies, so PostgREST cannot be
used to read or write it directly — the Edge Function is the only path.

Deploy and secrets:

```bash
# Deploy the function (curl only, no Supabase CLI)
bash scripts/deploy_edge_function.sh

# Push the Resend key as an Edge Function secret — never committed
curl -s -X POST "https://api.supabase.com/v1/projects/$SUPABASE_PROJECT_REF/secrets" \
  -H "Authorization: Bearer $SUPABASE_ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d "[{\"name\":\"RESEND_API_KEY\",\"value\":\"$RESEND_API_KEY\"}]"
```

The function sends the invoice email after the invoice is persisted, so a mail failure can never
fail the save. The outcome is recorded on the invoice row (`invoice_email_sent_at`,
`invoice_email_error`) so a failed send is auditable and can be retried. The response reports
`emailed: true|false`.

---

## 4. Vercel Deploy Model

Never connect the repository in the Vercel dashboard — Vercel's build image has no Java/Gradle, so
its own builds fail. Instead `.github/workflows/deploy-vercel.yml` builds on a GitHub runner
(JDK 21 + Gradle) and pushes the **prebuilt** output:

```
build-and-test-wasm  →  vercel pull → vercel build --prod → vercel deploy --prebuilt --prod
      ├── deploy-preview     (push to non-master)
      └── deploy-production  (push to master, environment: production)
```

Required GitHub Actions secrets: `VERCEL_TOKEN`, `VERCEL_ORG_ID`, `VERCEL_PROJECT_ID` (the latter two
come from `.vercel/project.json`, created by `vercel link`). Production is gated on the
`production` GitHub Environment with required reviewers, and preview deploys stay scoped to
non-`master` pushes — do not weaken either control to unblock a PR.

---

## 5. Google OAuth

The app never talks to Google directly: `redirect_to` is the browser origin, and Supabase brokers the
handshake.

- **Google Cloud Console — Authorized JavaScript origins:** `https://apagar.org`, `http://localhost:8080`
- **Google Cloud Console — Authorized redirect URIs:**
  `https://jdoemiefndhijmonsypn.supabase.co/auth/v1/callback` (exactly one; Google only ever
  redirects to Supabase)
- **Supabase → Authentication → Providers → Google:** paste `GOOGLE_ID` + `GOOGLE_SECRET`
- **Supabase → Authentication → URL Configuration:** `site_url = https://apagar.org`, redirect
  allow-list includes `http://localhost:8080`, `http://localhost:8080/**`, `https://apagar.org`,
  `https://apagar.org**`

Rotating the Google client requires updating Supabase in the same sitting, or sign-in breaks.

---

## 5b. Email Confirmation (GoTrue SMTP → Resend)

This project has **no custom SMTP** (`smtp_host` is `null`), so Supabase uses its built-in email
provider. That provider is not a production mail service: it only allows **2 emails per hour**
(`rate_limit_email_sent = 2`) and only delivers to project team members. A confirmation email
sent to a real user from this project is therefore likely to be dropped.

`mailer_autoconfirm` is set to **`false`**: signup returns a session only after the user clicks
the confirmation link, and that link is delivered through Resend over SMTP.

| Setting | Value |
|---|---|
| `smtp_host` | `smtp.resend.com` |
| `smtp_port` | `587` |
| `smtp_user` | `resend` |
| `smtp_pass` | value of `RESEND_API_KEY` |
| `smtp_admin_email` | `no-reply@apagar.org` |
| `smtp_sender_name` | `Apagar` |
| `mailer_autoconfirm` | `false` |
| `rate_limit_email_sent` | `30` |

`apagar.org` is a **verified** sending domain on Resend, so the apex can be used directly for
sending. The `rate_limit_email_sent` quota only applies to the built-in provider — it is raised to
30 here so a burst of signups is not throttled.

```bash
# Inspect
curl -s -H "Authorization: Bearer $SUPABASE_ACCESS_TOKEN" \
  "https://api.supabase.com/v1/projects/$SUPABASE_PROJECT_REF/config/auth" \
  | python3 -c 'import json,sys; c=json.load(sys.stdin); print(c["smtp_host"], c["smtp_port"], c["smtp_admin_email"], c["mailer_autoconfirm"], c["rate_limit_email_sent"])'

# Apply
curl -s -X PATCH -H "Authorization: Bearer $SUPABASE_ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d "{\"smtp_host\":\"smtp.resend.com\",\"smtp_port\":\"587\",\"smtp_user\":\"resend\",\"smtp_pass\":\"$RESEND_API_KEY\",\"smtp_admin_email\":\"no-reply@apagar.org\",\"smtp_sender_name\":\"Apagar\",\"mailer_autoconfirm\":false,\"rate_limit_email_sent\":30}" \
  "https://api.supabase.com/v1/projects/$SUPABASE_PROJECT_REF/config/auth"
```

Two traps, both producing confusing failures:

- **`smtp_admin_email` must be on a domain verified in Resend.** An unverified domain fails with
  `550 The <domain> is not verified`, which GoTrue reports as an opaque
  `500 Error sending confirmation email`.
- **The API types differ per field:** `smtp_port` is a string, `smtp_max_frequency` is a number.
  The opposite is rejected with `Invalid input: expected string, received number`.

```bash
# Inspect
curl -s -H "Authorization: Bearer $SUPABASE_ACCESS_TOKEN" \
  "https://api.supabase.com/v1/projects/$SUPABASE_PROJECT_REF/config/auth" \
  | python3 -c 'import json,sys; print(json.load(sys.stdin)["mailer_autoconfirm"])'

# Change (set false to require confirmation again)
curl -s -X PATCH -H "Authorization: Bearer $SUPABASE_ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"mailer_autoconfirm": false}' \
  "https://api.supabase.com/v1/projects/$SUPABASE_PROJECT_REF/config/auth"
```

**Do not disable SMTP while `mailer_autoconfirm` is `false`.** With confirmation required and no
working mailer, a signup is accepted but the confirmation mail is never delivered, and the user is
stranded on the confirmation screen with no way forward.

### If custom SMTP is added later

Point Supabase at a real provider and raise the quota in the same change:

| Setting | Before | Now |
|---|---|---|
| `smtp_host` / `smtp_port` / `smtp_user` / `smtp_pass` | `null` | Resend credentials |
| `rate_limit_email_sent` | `2` (built-in quota) | `30` |
| `mailer_autoconfirm` | `true` | `false` |

If the provider ever changes, update `smtp_host`, `smtp_port`, `smtp_user` and `smtp_pass` in the
same change, and keep `smtp_admin_email` on a domain that provider has verified.

---

## 6. Health Checks

```bash
# 1. Auth providers enabled
source .env && curl -s -H "apikey: $NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY" \
  "$SUPABASE_URL/auth/v1/settings" | python3 -m json.tool | grep -E '"(google|email)"'

# 2. Anon key reaches the invoices table (RLS applied)
source .env && curl -s -o /dev/null -w '%{http_code}\n' \
  "$SUPABASE_URL/rest/v1/invoices?select=*&limit=1" \
  -H "apikey: $NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY"

# 3. Full schema + REST verification
python3 scripts/migrate_supabase.py --verify
./scripts/verify_supabase_invoices.sh
```

---

## 7. Flushing Test Data (Dev / Staging Only)

```bash
python3 scripts/migrate_supabase.py --reset   # drops public + ledger, re-applies migrations
```

Or, to clear rows while keeping schema:

```sql
truncate table public.invoices;
```

---

## 8. Accountability

- Migrations and deploys are recorded in `supabase_migrations.schema_migrations`, GitHub Actions logs,
  and workflow artifacts — not in hidden session context.
- The agent audit trail is appended to `temp/agent-audit.log` locally (ignored) and
  `$GITHUB_STEP_SUMMARY` in CI. No Vercel token, Supabase key, or `local.properties` value is ever
  written there.
- Pushes to `master` are denied by `scripts/pre_tool_policy.py`; changes land through a PR that
  passes `build`, `build-and-test-wasm`, `quality-gate / quality-gate`, and `ios-compile`.

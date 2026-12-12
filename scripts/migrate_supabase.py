#!/usr/bin/env python3
"""Apply Supabase migrations from supabase/migrations/*.sql using a local .env file.

Keys/host/password come from an env file (default: .env at repo root), never from
CLI args or source code.

Usage:
    python3 scripts/migrate_supabase.py              # dry run: show pending migrations
    python3 scripts/migrate_supabase.py --apply      # apply every pending migration
    python3 scripts/migrate_supabase.py --verify     # post-apply checks only
    python3 scripts/migrate_supabase.py --reset      # DESTROY public schema + ledger, then apply
    python3 scripts/migrate_supabase.py --env path   # use a different env file

Env file keys (KEY=value or KEY="value"):
    POSTGRES_HOST, POSTGRES_USER, POSTGRES_PASSWORD, POSTGRES_DATABASE, SUPABASE_PROJECT_REF
    SUPABASE_URL, NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY     (optional, for REST check)

Each migration runs in ONE transaction; a failure rolls it back and aborts the run.
Applied versions are recorded in supabase_migrations.schema_migrations (the same
schema the Supabase CLI uses), so re-running is safe and only pending files execute.
"""

from __future__ import annotations

import argparse
import os
import re
import subprocess
import sys
import urllib.error
import urllib.request
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
MIGRATIONS_DIR = REPO / "supabase" / "migrations"
LEDGER_DDL = """
create schema if not exists supabase_migrations;
create table if not exists supabase_migrations.schema_migrations (
    name text primary key,
    applied_at timestamptz not null default now()
);
"""


def load_env(path: Path) -> dict[str, str]:
    if not path.is_file():
        sys.exit(f"Missing environment file: {path}")
    env: dict[str, str] = {}
    for raw in path.read_text().splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        m = re.match(r'^([A-Za-z_][A-Za-z0-9_]*)\s*=\s*"?([^"]*)"?\s*$', line)
        if m:
            env[m.group(1)] = m.group(2)
    return env


def build_psql_env(env: dict[str, str]) -> dict[str, str]:
    """Prefer the pooler (IPv4-reachable) with a tenant-qualified user; fall back to direct."""
    ref = env.get("SUPABASE_PROJECT_REF", "")
    direct_host = env.get("POSTGRES_HOST", "")
    pooler_host = env.get("POSTGRES_POOLER_HOST", "").strip()
    user = env.get("POSTGRES_USER", "")

    candidates: list[tuple[str, str]] = []
    if pooler_host:
        # tenant-qualified username is required by the Supabase pooler
        candidates.append(
            (pooler_host, f"postgres.{ref}" if ref and not user.startswith("postgres.") else user)
        )
    if direct_host:
        candidates.append((direct_host, user))
    if not candidates:
        sys.exit("Neither POSTGRES_HOST nor POSTGRES_POOLER_HOST found in env file.")

    # Pooler port 5432 = session mode (keeps a stable session, required for DDL).
    pg = dict(os.environ)
    pg["PGPASSWORD"] = env.get("POSTGRES_PASSWORD", "")
    pg["PGDATABASE"] = env.get("POSTGRES_DATABASE", "postgres")
    pg["PGSSLMODE"] = "require"
    pg["PGCONNECT_TIMEOUT"] = "20"

    for host, pguser in candidates:
        probe = dict(pg, PGHOST=host, PGUSER=pguser, PGPORT="5432")
        r = subprocess.run(
            ["psql", "-tAc", "select 1"],
            env=probe, capture_output=True, text=True, timeout=30,
        )
        if r.returncode == 0:
            print(f"connected: host={host} user={pguser} db={pg['PGDATABASE']}")
            return probe
    sys.exit("Could not connect with any host/user combination:\n  "
             + "\n  ".join(f"{h} / {u}" for h, u in candidates))


def psql(pg: dict[str, str], *args: str, input_text: str | None = None) -> subprocess.CompletedProcess:
    return subprocess.run(
        ["psql", "-X", "-v", "ON_ERROR_STOP=1", *args],
        env=pg, capture_output=True, text=True, input=input_text, timeout=300,
    )


def applied_set(pg: dict[str, str]) -> set[str]:
    r = psql(pg, "-tAc", "select name from supabase_migrations.schema_migrations")
    if r.returncode != 0:
        return set()  # ledger does not exist yet
    return {line.strip() for line in r.stdout.splitlines() if line.strip()}


def apply_migration(pg: dict[str, str], path: Path) -> None:
    # ledger DDL + migration in the same transaction => all-or-nothing
    sql = (
        LEDGER_DDL
        + "\n\\echo applying :migration_name\n"
        + path.read_text(encoding="utf-8")
        + "\ninsert into supabase_migrations.schema_migrations (name) values (:'migration_name');\n"
    )
    r = psql(pg, "--single-transaction", "-v", f"migration_name={path.name}", "-f", "-", input_text=sql)
    if r.returncode != 0:
        sys.exit(f"FAILED {path.name} (rolled back):\n{r.stderr}")
    print(f"applied: {path.name}")


def reset(pg: dict[str, str]) -> None:
    """Destroy every object in the public schema plus the migration ledger.

    The `auth` schema (and therefore auth.users) is deliberately left intact.
    """
    print("== reset: dropping and recreating schema public + ledger ==")
    r = psql(pg, "-c",
             "drop schema if exists public cascade;"
             "create schema public;"
             "drop schema if exists supabase_migrations cascade;")
    if r.returncode != 0:
        sys.exit(f"reset FAILED:\n{r.stderr}")
    r = psql(pg, "-c",
             "grant usage on schema public to anon, authenticated;"
             "grant all on schema public to postgres, service_role;"
             "alter default privileges in schema public "
             "grant all on tables to postgres, service_role;"
             "alter default privileges in schema public "
             "grant all on functions to postgres, service_role;"
             "alter default privileges in schema public "
             "grant all on sequences to postgres, service_role;")
    if r.returncode != 0:
        sys.exit(f"reset grants FAILED:\n{r.stderr}")
    print("reset: public schema is empty and grants restored")


def verify(pg: dict[str, str], env: dict[str, str]) -> None:
    print("\n== objects ==")
    r = psql(pg, "-tAc",
             "select 'tables=' || (select count(*) from pg_tables where schemaname='public')"
             " || ' views=' || (select count(*) from pg_views where schemaname='public')"
             " || ' fns=' || (select count(*) from pg_proc p join pg_namespace n on n.oid=p.pronamespace"
             "  where n.nspname='public' and p.prokind='f')"
             " || ' rls_on=' || (select count(*) from pg_class where relnamespace='public'::regnamespace and relrowsecurity)")
    print(r.stdout.strip() or r.stderr.strip())

    print("\n== migrations recorded ==")
    r = psql(pg, "-tAc",
             "select name || ' @ ' || applied_at from supabase_migrations.schema_migrations order by name")
    print(r.stdout.strip() or "(none)")

    # REST smoke test mirrors scripts/verify_supabase_invoices.sh
    url = env.get("SUPABASE_URL") or env.get("NEXT_PUBLIC_SUPABASE_URL")
    key = env.get("NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY")
    if url and key:
        r = psql(pg, "-tAc",
                 "select string_agg(tablename, ',') from pg_tables where schemaname='public'")
        existing = [t.strip() for t in r.stdout.replace(" ", "").split(",") if t.strip()]
        probe = existing[0] if existing else "invoices"
        req = urllib.request.Request(
            f"{url.rstrip('/')}/rest/v1/{probe}?select=*&limit=1",
            headers={"apikey": key, "Authorization": f"Bearer {key}"},
        )
        try:
            with urllib.request.urlopen(req, timeout=15) as resp:
                print(f"\nREST: HTTP {resp.status} on /{probe} (anon key accepted)")
        except urllib.error.HTTPError as e:
            print(f"\nREST: HTTP {e.code} {e.reason} on /{probe}")
    else:
        print("\nREST: skipped (SUPABASE_URL or publishable key missing)")


def main() -> None:
    ap = argparse.ArgumentParser(description="Apply Supabase migrations from a local .env")
    ap.add_argument("--env", default=str(REPO / ".env"), help="env file (default: .env)")
    ap.add_argument("--apply", action="store_true", help="apply pending migrations (default: dry run)")
    ap.add_argument("--verify", action="store_true", help="run verification checks only")
    ap.add_argument("--reset", action="store_true",
                    help="DESTROY all public objects + ledger, then apply every migration (requires --yes)")
    ap.add_argument("--yes", action="store_true",
                    help="confirm destructive --reset operation")
    args = ap.parse_args()

    env = load_env(Path(args.env))
    pg = build_psql_env(env)

    if args.verify:
        verify(pg, env)
        return

    files = sorted(MIGRATIONS_DIR.glob("*.sql"))
    if not files:
        sys.exit(f"No *.sql migrations in {MIGRATIONS_DIR}")

    if args.reset:
        if not args.yes:
            sys.exit("Refusing to run destructive --reset without --yes confirmation flag.")
        reset(pg)
        print()
        for f in files:
            apply_migration(pg, f)
        print()
        verify(pg, env)
        return

    psql(pg, "-c", LEDGER_DDL)  # ensure ledger exists for the dry-run comparison
    done = applied_set(pg)
    pending = [f for f in files if f.name not in done]

    print(f"\nmigrations: {len(files)} total, {len(done)} applied, {len(pending)} pending")
    for f in files:
        print(f"  [{'x' if f.name in done else ' '}] {f.name}")

    if not pending:
        print("\nNothing to do.")
    elif not args.apply:
        print("\nDry run — re-run with --apply to execute the pending migrations.")
    else:
        print()
        for f in pending:
            apply_migration(pg, f)
        verify(pg, env)


if __name__ == "__main__":
    main()

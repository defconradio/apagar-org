-- Security & integrity hardening for public.invoices.
-- All browser and mobile reads/writes go through the `apagar-invoice` Edge Function
-- using the service-role client after validating the caller's Supabase JWT.

alter table public.invoices enable row level security;
alter table public.invoices force row level security;

-- Prevent clients from bypassing Edge Function validation via direct PostgREST inserts.
drop policy if exists "Authenticated users can insert own invoices" on public.invoices;
drop policy if exists "Authenticated users can view own invoices" on public.invoices;

revoke all on table public.invoices from public, anon, authenticated;
grant select, insert, update, delete on table public.invoices to service_role;

-- Defensive integrity bounds enforced on all new/updated rows (NOT VALID avoids failing
-- migrations if legacy development rows predate these constraints).
do $$
begin
  if not exists (
    select 1 from pg_constraint
    where conname = 'invoices_invoice_id_len_chk'
      and conrelid = 'public.invoices'::regclass
  ) then
    alter table public.invoices
      add constraint invoices_invoice_id_len_chk
      check (
        invoice_id is not null
        and char_length(btrim(invoice_id)) between 1 and 128
      ) not valid;
  end if;

  if not exists (
    select 1 from pg_constraint
    where conname = 'invoices_invoice_number_len_chk'
      and conrelid = 'public.invoices'::regclass
  ) then
    alter table public.invoices
      add constraint invoices_invoice_number_len_chk
      check (char_length(btrim(invoice_number)) between 1 and 64) not valid;
  end if;

  if not exists (
    select 1 from pg_constraint
    where conname = 'invoices_country_code_fmt_chk'
      and conrelid = 'public.invoices'::regclass
  ) then
    alter table public.invoices
      add constraint invoices_country_code_fmt_chk
      check (country_code ~ '^[A-Z]{2,3}$') not valid;
  end if;

  if not exists (
    select 1 from pg_constraint
    where conname = 'invoices_country_name_len_chk'
      and conrelid = 'public.invoices'::regclass
  ) then
    alter table public.invoices
      add constraint invoices_country_name_len_chk
      check (char_length(country_name_es) <= 100) not valid;
  end if;

  if not exists (
    select 1 from pg_constraint
    where conname = 'invoices_amounts_finite_nonneg_chk'
      and conrelid = 'public.invoices'::regclass
  ) then
    alter table public.invoices
      add constraint invoices_amounts_finite_nonneg_chk
      check (
        base_per_capita_usd >= 0
        and base_per_capita_usd < 'infinity'::double precision
        and base_per_capita_usd <> 'NaN'::double precision
        and total_payable_usd >= 0
        and total_payable_usd < 'infinity'::double precision
        and total_payable_usd <> 'NaN'::double precision
        and monthly_installment_40_years_usd >= 0
        and monthly_installment_40_years_usd < 'infinity'::double precision
        and monthly_installment_40_years_usd <> 'NaN'::double precision
      ) not valid;
  end if;

  if not exists (
    select 1 from pg_constraint
    where conname = 'invoices_line_items_bounds_chk'
      and conrelid = 'public.invoices'::regclass
  ) then
    alter table public.invoices
      add constraint invoices_line_items_bounds_chk
      check (
        jsonb_typeof(line_items) = 'array'
        and jsonb_array_length(line_items) <= 50
        and octet_length(line_items::text) <= 16384
      ) not valid;
  end if;
end $$;

-- Support the Edge Function's latest_invoice query without full-table scans.
create index if not exists invoices_user_id_created_at_idx
  on public.invoices (user_id, created_at desc);

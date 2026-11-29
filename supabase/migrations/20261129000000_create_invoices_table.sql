create table if not exists public.invoices (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  invoice_number text not null unique,
  country_code text not null,
  country_name_es text not null,
  base_per_capita_usd double precision not null,
  line_items jsonb not null,
  total_payable_usd double precision not null,
  monthly_installment_40_years_usd double precision not null,
  created_at timestamptz not null default now()
);

alter table public.invoices enable row level security;

create policy "Authenticated users can insert own invoices"
on public.invoices
for insert
to authenticated
with check (auth.uid() = user_id);

create policy "Authenticated users can view own invoices"
on public.invoices
for select
to authenticated
using (auth.uid() = user_id);

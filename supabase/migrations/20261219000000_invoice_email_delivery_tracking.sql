-- Tracks whether the invoice email was delivered, so a failed send is auditable and can be
-- retried instead of being silently lost. Written by the `apagar-invoice` Edge Function through
-- the service-role client after dispatching through Resend.

alter table public.invoices add column if not exists invoice_email_sent_at timestamptz;
alter table public.invoices add column if not exists invoice_email_error text;

-- An invoice with no delivery timestamp and a recorded error has not been delivered yet.
-- Kept as a partial index so the retry query stays cheap as the table grows.
create index if not exists invoices_email_pending_idx
  on public.invoices (created_at)
  where invoice_email_sent_at is null and invoice_email_error is not null;

-- The error string comes from a fixed internal vocabulary, never from user input.
do $$
begin
  if not exists (
    select 1 from pg_constraint
    where conname = 'invoices_email_error_len_chk'
      and conrelid = 'public.invoices'::regclass
  ) then
    alter table public.invoices
      add constraint invoices_email_error_len_chk
      check (
        invoice_email_error is null
        or char_length(btrim(invoice_email_error)) <= 100
      ) not valid;
  end if;
end $$;

begin;

-- The confirmation identifies the account shown in the UI, never the deletion target.
create or replace function public.delete_my_account(p_confirm_user_id uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  caller uuid := auth.uid();
begin
  if caller is null or caller is distinct from p_confirm_user_id then
    raise exception 'Account confirmation required' using errcode = '42501';
  end if;

  -- invoices.user_id references auth.users(id) ON DELETE CASCADE.
  delete from auth.users where id = caller;
  if not found then
    raise exception 'Account no longer available' using errcode = '42501';
  end if;
  return true;
end;
$$;

revoke all on function public.delete_my_account(uuid) from public, anon, authenticated;
grant execute on function public.delete_my_account(uuid) to authenticated;

commit;

-- Sharing-account membership is approval for reference packs.
-- Apply AFTER 202612210001. No accounts, grants, files or tables are deleted.
begin;
create or replace function public.shed_claim_download(pack_model text) returns boolean
language plpgsql security definer set search_path = '' as $$
declare
  me uuid := auth.uid();
  stamp timestamptz;
  usage_row shed_private.download_windows%rowtype;
begin
  if me is null or pack_model is null or pack_model not in ('VT','VX','VY') then return false; end if;
  -- A real, confirmed email identity is required even for direct RPC calls.
  if not exists (
    select 1 from auth.users u where u.id=me
      and u.email is not null and u.email<>'' and u.email_confirmed_at is not null
      and coalesce(u.is_anonymous,false)=false
  ) then return false; end if;
  -- Existing Ring setup is the approval. Lock that user's row to serialize
  -- first claims as well as repeated claims; different users remain independent.
  perform 1 from public.ring_accounts a where a.user_id=me for update;
  if not found then return false; end if;
  stamp := clock_timestamp();
  select * into usage_row from shed_private.download_windows
    where user_id=me and model=pack_model for update;
  if not found then
    insert into shed_private.download_windows values(me,pack_model,stamp,1);
  elsif usage_row.window_start<=stamp-interval '1 hour' then
    update shed_private.download_windows set window_start=stamp,attempts=1
      where user_id=me and model=pack_model;
  elsif usage_row.attempts>=5 then
    return false;
  else
    update shed_private.download_windows set attempts=attempts+1
      where user_id=me and model=pack_model;
  end if;
  return true;
end;
$$;
revoke all on function public.shed_claim_download(text) from public, anon, authenticated;
grant execute on function public.shed_claim_download(text) to authenticated;
-- The former per-model pack_access table is retained privately and untouched;
-- it is no longer consulted. No separate pack allowlist is required.
commit;
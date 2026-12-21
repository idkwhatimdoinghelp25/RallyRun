-- Additive, owner-applied migration. Never run fixture tests on production.
-- Access is opt-in per user/model. No existing account gets a grant automatically.
begin;
create schema shed_private;
revoke all on schema shed_private from public, anon, authenticated;

create table shed_private.pack_access (
  user_id uuid not null references auth.users(id) on delete cascade,
  model text not null check (model in ('VT','VX','VY')),
  expires_at timestamptz,
  revoked_at timestamptz,
  primary key(user_id,model)
);
create table shed_private.download_windows (
  user_id uuid not null references auth.users(id) on delete cascade,
  model text not null check (model in ('VT','VX','VY')),
  window_start timestamptz not null,
  attempts integer not null check (attempts between 1 and 5),
  primary key(user_id,model)
);
alter table shed_private.pack_access enable row level security;
alter table shed_private.download_windows enable row level security;
revoke all on all tables in schema shed_private from public, anon, authenticated;

create function public.shed_claim_download(pack_model text) returns boolean
language plpgsql security definer set search_path = '' as $$
declare
  me uuid := auth.uid();
  stamp timestamptz := clock_timestamp();
  allowance shed_private.pack_access%rowtype;
  usage_row shed_private.download_windows%rowtype;
begin
  if me is null or pack_model is null or pack_model not in ('VT','VX','VY') then return false; end if;
  -- Serializes claims and revocation against the same user/model grant.
  select * into allowance from shed_private.pack_access
    where user_id=me and model=pack_model for update;
  if not found or allowance.revoked_at is not null
      or (allowance.expires_at is not null and allowance.expires_at<=stamp) then return false; end if;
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
commit;
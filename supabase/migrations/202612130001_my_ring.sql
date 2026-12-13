-- RallyRun My Ring v1. Run once in the project's SQL Editor as its administrator.
-- Additive migration: does not touch auth settings or existing app/local data.
begin;
create schema if not exists ring_private;
revoke all on schema ring_private from public, anon, authenticated;
grant usage on schema ring_private to authenticated;

create table public.ring_accounts (
  user_id uuid primary key references auth.users(id) on delete cascade,
  invite_code uuid not null unique default gen_random_uuid()
);
create table public.ring_profiles (
  user_id uuid primary key references public.ring_accounts(user_id) on delete cascade,
  display_name text not null check (char_length(display_name) between 1 and 80)
);
create table public.ring_connections (
  id uuid primary key default gen_random_uuid(),
  requester uuid not null references public.ring_accounts(user_id) on delete cascade,
  recipient uuid not null references public.ring_accounts(user_id) on delete cascade,
  status text not null default 'pending' check (status in ('pending','accepted','removed','blocked')),
  blocked_by uuid references public.ring_accounts(user_id),
  check (requester <> recipient),
  check ((status = 'blocked' and blocked_by is not null and blocked_by in (requester,recipient)) or (status <> 'blocked' and blocked_by is null))
);
create unique index ring_one_pair on public.ring_connections (least(requester,recipient), greatest(requester,recipient));
create index ring_requester on public.ring_connections(requester,status);
create index ring_recipient on public.ring_connections(recipient,status);
create table public.ring_posts (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references public.ring_accounts(user_id) on delete cascade,
  kind text not null check (kind in ('profile','car','trip')),
  source_id text not null check (char_length(source_id) between 1 and 80),
  title text not null check (char_length(title) between 1 and 120),
  body text not null check (char_length(body) <= 20000),
  is_shared boolean not null default true,
  unique(owner_id,kind,source_id)
);
create index ring_post_owner on public.ring_posts(owner_id);

alter table public.ring_accounts enable row level security;
alter table public.ring_profiles enable row level security;
alter table public.ring_connections enable row level security;
alter table public.ring_posts enable row level security;
revoke all on public.ring_accounts, public.ring_profiles, public.ring_connections, public.ring_posts from public, anon, authenticated;
grant select on public.ring_accounts, public.ring_profiles, public.ring_connections to authenticated;
grant select, insert, update on public.ring_posts to authenticated;

create function ring_private.connected(target uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select (select auth.uid()) is not null and (
    target = (select auth.uid()) or exists (
      select 1 from public.ring_connections c where c.status = 'accepted'
      and ((c.requester = (select auth.uid()) and c.recipient = target)
        or (c.recipient = (select auth.uid()) and c.requester = target))
    )
  );
$$;
revoke all on function ring_private.connected(uuid) from public, anon, authenticated;
grant execute on function ring_private.connected(uuid) to authenticated;

create policy ring_own_invite on public.ring_accounts for select to authenticated using (user_id = (select auth.uid()));
create policy ring_participants on public.ring_connections for select to authenticated
using (requester = (select auth.uid()) or recipient = (select auth.uid()));
create policy ring_profile_read on public.ring_profiles for select to authenticated using (
  user_id = (select auth.uid()) or exists (
    select 1 from public.ring_connections c where c.status in ('pending','accepted')
      and ((c.requester = (select auth.uid()) and c.recipient = user_id)
        or (c.recipient = (select auth.uid()) and c.requester = user_id))
  )
);
create policy ring_post_read on public.ring_posts for select to authenticated
using (owner_id = (select auth.uid()) or (is_shared and ring_private.connected(owner_id)));
create policy ring_post_insert on public.ring_posts for insert to authenticated with check (owner_id = (select auth.uid()));
create policy ring_post_update on public.ring_posts for update to authenticated
using (owner_id = (select auth.uid())) with check (owner_id = (select auth.uid()));

create function public.ring_setup(nickname text) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := auth.uid();
begin
  if me is null then raise exception 'Sign in first'; end if;
  if nickname is null or char_length(trim(nickname)) not between 1 and 80 then raise exception 'Nickname: 1–80 characters'; end if;
  insert into public.ring_accounts(user_id) values (me) on conflict(user_id) do nothing;
  insert into public.ring_profiles(user_id,display_name) values (me,trim(nickname))
    on conflict(user_id) do update set display_name=excluded.display_name;
end;
$$;

create function public.ring_request(code uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := auth.uid(); other uuid; existing public.ring_connections%rowtype;
begin
  if me is null then raise exception 'Sign in first'; end if;
  if not exists(select 1 from public.ring_accounts where user_id=me) then raise exception 'Save your Ring nickname first'; end if;
  select user_id into other from public.ring_accounts where invite_code=code;
  if other is null or other=me then raise exception 'Invite unavailable'; end if;
  -- Serialize both directions, including the first request, without locking users globally.
  perform pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(least(me,other)::text || greatest(me,other)::text,0));
  select * into existing from public.ring_connections
    where least(requester,recipient)=least(me,other) and greatest(requester,recipient)=greatest(me,other) for update;
  if found then
    if existing.status <> 'removed' then raise exception 'Invite unavailable or a connection already exists'; end if;
    update public.ring_connections set requester=me,recipient=other,status='pending',blocked_by=null where id=existing.id;
  else
    insert into public.ring_connections(requester,recipient) values(me,other);
  end if;
end;
$$;

create function public.ring_respond(connection_id uuid, action text) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := auth.uid(); c public.ring_connections%rowtype;
begin
  if me is null then raise exception 'Sign in first'; end if;
  select * into c from public.ring_connections where id=connection_id for update;
  if not found or me not in (c.requester,c.recipient) then raise exception 'Connection unavailable'; end if;
  if c.status='blocked' then raise exception 'Connection unavailable'; end if;
  if action='accept' and me=c.recipient and c.status='pending' then
    update public.ring_connections set status='accepted' where id=c.id;
  elsif action='remove' and c.status in ('pending','accepted') then
    update public.ring_connections set status='removed' where id=c.id;
  elsif action='block' then
    update public.ring_connections set status='blocked',blocked_by=me where id=c.id;
  else raise exception 'Action unavailable';
  end if;
end;
$$;

revoke all on function public.ring_setup(text), public.ring_request(uuid), public.ring_respond(uuid,text) from public, anon, authenticated;
grant execute on function public.ring_setup(text), public.ring_request(uuid), public.ring_respond(uuid,text) to authenticated;
commit;
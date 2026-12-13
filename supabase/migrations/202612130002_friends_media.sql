-- Run AFTER 202612130001_my_ring.sql. Additive: no local/auth data changes.
begin;
alter table public.ring_accounts add column invite_alias text unique check (invite_alias is null or invite_alias='1');

-- Administrator only, security-invoker: never exposed as an app-side claim action.
create function ring_private.assign_founder(original_invite uuid) returns text
language plpgsql set search_path='' as $$
declare target uuid;
begin
  select user_id into target from public.ring_accounts where invite_code=original_invite;
  if target is null then raise exception 'Original invite not found; no alias was assigned'; end if;
  if exists(select 1 from public.ring_accounts where invite_alias='1' and user_id<>target) then
    raise exception 'Alias 1 already belongs to another account; no reassignment performed';
  end if;
  update public.ring_accounts set invite_alias='1' where user_id=target;
  if not exists(select 1 from public.ring_accounts where user_id=target and invite_alias='1' and invite_code=original_invite) then
    raise exception 'Alias assignment did not verify';
  end if;
  return 'Founder invite assigned: 1 (original code unchanged)';
end $$;
revoke all on function ring_private.assign_founder(uuid) from public,anon,authenticated;

create function public.ring_request_code(code text) returns void
language plpgsql security definer set search_path='' as $$
declare target uuid;
begin
  if auth.uid() is null then raise exception 'Sign in first'; end if;
  if trim(code)='1' then
    select invite_code into target from public.ring_accounts where invite_alias='1';
  elsif trim(code) ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then
    target:=trim(code)::uuid;
  end if;
  if target is null then raise exception 'Invite unavailable'; end if;
  perform public.ring_request(target);
end $$;
revoke all on function public.ring_request_code(text) from public,anon,authenticated;
grant execute on function public.ring_request_code(text) to authenticated;

-- The bucket must stay private. Do not adopt a pre-existing public bucket.
do $$ begin
  if exists(select 1 from storage.buckets where id='ring-media') then
    raise exception 'ring-media already exists; inspect its policies before applying this migration';
  end if;
  if exists(select 1 from pg_catalog.pg_policies where schemaname='storage' and tablename='objects') then
    raise exception 'Existing Storage object policies need review before enabling private Friends media; migration rolled back';
  end if;
end $$;
insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
 values('ring-media','ring-media',false,6291456,array['image/jpeg','video/mp4']);

create table public.ring_media (
  id uuid primary key,
  post_id uuid not null references public.ring_posts(id) on delete cascade,
  owner_id uuid not null references public.ring_accounts(user_id) on delete cascade,
  mime text not null check(mime in ('image/jpeg','video/mp4')),
  byte_size bigint not null check(byte_size between 1 and 6291456),
  sha256 text not null check(sha256 ~ '^[0-9a-f]{64}$'),
  object_path text not null unique,
  is_shared boolean not null default true,
  check(object_path=owner_id::text||'/'||id::text||case when mime='image/jpeg' then '.jpg' else '.mp4' end)
);
create index ring_media_post on public.ring_media(post_id);
alter table public.ring_media enable row level security;
revoke all on public.ring_media from public,anon,authenticated;
grant select,insert on public.ring_media to authenticated;
-- Only this column can be edited. Identity/path/digest cannot be reassigned.
grant update(is_shared) on public.ring_media to authenticated;
create policy ring_media_read on public.ring_media for select to authenticated using (
 owner_id=(select auth.uid()) or (is_shared and exists(
   select 1 from public.ring_posts p where p.id=post_id and p.owner_id=ring_media.owner_id and p.is_shared and ring_private.connected(p.owner_id)
 ))
);
create policy ring_media_insert on public.ring_media for insert to authenticated with check (
 owner_id=(select auth.uid()) and exists(select 1 from public.ring_posts p where p.id=post_id and p.owner_id=(select auth.uid()))
);
create policy ring_media_edit on public.ring_media for update to authenticated using(owner_id=(select auth.uid())) with check(owner_id=(select auth.uid()));

-- Serialize inserts per post to enforce the attachment cap under concurrency.
create function ring_private.media_limit() returns trigger language plpgsql security definer set search_path='' as $$
begin
  perform 1 from public.ring_posts where id=new.post_id for update;
  if (select count(*) from public.ring_media where post_id=new.post_id)>=8 then
    raise exception 'Maximum eight attachments per shared item';
  end if;
  return new;
end $$;
revoke all on function ring_private.media_limit() from public,anon,authenticated;
create trigger ring_media_limit before insert on public.ring_media for each row execute function ring_private.media_limit();

-- No public URLs or signed URLs are used by the app. JWT reads re-check RLS.
create policy ring_storage_insert on storage.objects for insert to authenticated with check (
 bucket_id='ring-media' and exists (
   select 1 from public.ring_media m where m.object_path=name and m.owner_id=(select auth.uid())
 )
);
create policy ring_storage_read on storage.objects for select to authenticated using (
 bucket_id='ring-media' and exists(select 1 from public.ring_media m where m.object_path=name)
);
-- No overwrite or delete policy. Hiding is reversible; bytes remain private in storage.
notify pgrst,'reload schema';
commit;
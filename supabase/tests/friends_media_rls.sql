-- Disposable CI fixture suite; byte upload/playback still needs real Storage/device tests.
begin;
insert into auth.users(id,email) values
 ('b2000000-0000-0000-0000-000000000001','friends-a@example.invalid'),
 ('b2000000-0000-0000-0000-000000000002','friends-b@example.invalid'),
 ('b2000000-0000-0000-0000-000000000003','friends-c@example.invalid');
insert into public.ring_accounts(user_id,invite_code) values
 ('b2000000-0000-0000-0000-000000000001','b2000000-0000-0000-0000-000000000101'),
 ('b2000000-0000-0000-0000-000000000002','b2000000-0000-0000-0000-000000000102'),
 ('b2000000-0000-0000-0000-000000000003','b2000000-0000-0000-0000-000000000103');
insert into public.ring_profiles(user_id,display_name) select id,'Fixture' from auth.users where id::text like 'b2000000-%';
select ring_private.assign_founder('b2000000-0000-0000-0000-000000000101');
do $$ begin
 if not exists(select 1 from public.ring_accounts where invite_alias='1' and invite_code='b2000000-0000-0000-0000-000000000101') then raise exception 'FAIL: alias assignment';end if;
 begin perform ring_private.assign_founder('b2000000-0000-0000-0000-000000000102');raise exception 'FAIL: alias reassigned';
 exception when raise_exception then if sqlerrm='FAIL: alias reassigned' then raise;end if;end;
 if exists(select 1 from public.ring_accounts where invite_code='b2000000-0000-0000-0000-000000000102' and invite_alias is not null) then raise exception 'FAIL: normal invite changed';end if;
 if not exists(select 1 from storage.buckets where id='ring-media' and not public and file_size_limit=6291456) then raise exception 'FAIL: bucket not private/bounded';end if;
end $$;

set local role anon;
do $$ begin
 begin perform public.ring_request_code('1');raise exception 'FAIL: anonymous alias request';exception when insufficient_privilege then null;end;
 begin perform * from public.ring_media;raise exception 'FAIL: anonymous metadata';exception when insufficient_privilege then null;end;
 if (select count(*) from storage.objects where bucket_id='ring-media')<>0 then raise exception 'FAIL: anonymous storage';end if;
end $$;
set local role authenticated;
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000001',true);
do $$ begin
 begin update public.ring_accounts set invite_alias='1';raise exception 'FAIL: client alias claim';exception when insufficient_privilege then null;end;
 begin perform ring_private.assign_founder('b2000000-0000-0000-0000-000000000102');raise exception 'FAIL: client founder RPC';exception when insufficient_privilege then null;end;
 begin perform public.ring_request_code('1');raise exception 'FAIL: self request';exception when raise_exception then if sqlerrm='FAIL: self request' then raise;end if;end;
end $$;
insert into public.ring_posts(id,owner_id,kind,source_id,title,body,is_shared) values
 ('b2000000-0000-0000-0000-000000002001',auth.uid(),'car','shared','Shared car','body',true),
 ('b2000000-0000-0000-0000-000000002002',auth.uid(),'car','hidden','Hidden car','body',false);
insert into public.ring_media(id,post_id,owner_id,mime,byte_size,sha256,object_path,is_shared) values
 ('b2000000-0000-0000-0000-000000003001','b2000000-0000-0000-0000-000000002001',auth.uid(),'image/jpeg',4,repeat('a',64),auth.uid()::text||'/b2000000-0000-0000-0000-000000003001.jpg',true),
 ('b2000000-0000-0000-0000-000000003002','b2000000-0000-0000-0000-000000002001',auth.uid(),'video/mp4',4,repeat('a',64),auth.uid()::text||'/b2000000-0000-0000-0000-000000003002.mp4',false),
 ('b2000000-0000-0000-0000-000000003003','b2000000-0000-0000-0000-000000002002',auth.uid(),'image/jpeg',4,repeat('a',64),auth.uid()::text||'/b2000000-0000-0000-0000-000000003003.jpg',true);
insert into storage.objects(bucket_id,name) select 'ring-media',object_path from public.ring_media;
do $$ begin
 begin insert into storage.objects(bucket_id,name) values('ring-media',auth.uid()::text||'/unregistered.jpg');raise exception 'FAIL: unregistered upload';exception when insufficient_privilege then null;end;
 begin update public.ring_media set object_path='spoof';raise exception 'FAIL: path mutable';exception when insufficient_privilege then null;end;
 begin insert into public.ring_media(id,post_id,owner_id,mime,byte_size,sha256,object_path) values(gen_random_uuid(),'b2000000-0000-0000-0000-000000002001',auth.uid(),'image/jpeg',6291457,repeat('a',64),'invalid');raise exception 'FAIL: oversize metadata';exception when check_violation then null;end;
end $$;

-- Stranger and pending requester cannot list/download metadata or storage rows.
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000002',true);
select public.ring_request_code('1');
do $$ begin
 if (select count(*) from public.ring_media)<>0 or (select count(*) from storage.objects where bucket_id='ring-media')<>0 then raise exception 'FAIL: pending media access';end if;
 begin insert into storage.objects(bucket_id,name) values('ring-media','b2000000-0000-0000-0000-000000000001/b2000000-0000-0000-0000-000000003099.jpg');raise exception 'FAIL: cross-owner upload';exception when insufficient_privilege then null;end;
 begin insert into public.ring_media(id,post_id,owner_id,mime,byte_size,sha256,object_path) values('b2000000-0000-0000-0000-000000003099','b2000000-0000-0000-0000-000000002001',auth.uid(),'image/jpeg',4,repeat('a',64),auth.uid()::text||'/b2000000-0000-0000-0000-000000003099.jpg');raise exception 'FAIL: foreign post attachment';exception when insufficient_privilege then null;end;
end $$;
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000001',true);
select public.ring_respond((select id from public.ring_connections where recipient=auth.uid()),'accept');
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000002',true);
do $$ declare n integer;begin
 if (select count(*) from public.ring_media)<>1 or (select count(*) from storage.objects where bucket_id='ring-media')<>1 then raise exception 'FAIL: accepted visibility or hidden media leaked';end if;
 update public.ring_media set is_shared=false;get diagnostics n=row_count;if n<>0 then raise exception 'FAIL: friend edited media';end if;
 update storage.objects set name=name where bucket_id='ring-media';get diagnostics n=row_count;if n<>0 then raise exception 'FAIL: storage overwrite permitted';end if;
end $$;
-- A second accepted friend of B still cannot read A's files transitively.
select public.ring_request_code('b2000000-0000-0000-0000-000000000103');
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000003',true);
select public.ring_respond((select id from public.ring_connections where recipient=auth.uid()),'accept');
do $$ begin
 if (select count(*) from public.ring_media)<>0 or (select count(*) from storage.objects where bucket_id='ring-media')<>0 then raise exception 'FAIL: transitive media';end if;
end $$;
-- Hiding parent immediately revokes new reads; owner retains files.
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000001',true);
update public.ring_posts set is_shared=false where source_id='shared';
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000002',true);
do $$ begin
 if (select count(*) from public.ring_media)<>0 or (select count(*) from storage.objects where bucket_id='ring-media')<>0 then raise exception 'FAIL: hidden parent did not revoke';end if;
end $$;
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000001',true);
update public.ring_posts set is_shared=true where source_id='shared';
update public.ring_media set is_shared=false where id='b2000000-0000-0000-0000-000000003001';
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000002',true);
do $$ begin
 if (select count(*) from storage.objects where bucket_id='ring-media')<>0 then raise exception 'FAIL: hidden attachment did not revoke';end if;
end $$;
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000001',true);
update public.ring_media set is_shared=true where id='b2000000-0000-0000-0000-000000003001';
select public.ring_respond((select id from public.ring_connections where requester='b2000000-0000-0000-0000-000000000002' and recipient=auth.uid()),'remove');
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000002',true);
do $$ begin if (select count(*) from storage.objects where bucket_id='ring-media')<>0 then raise exception 'FAIL: removed friend download';end if;end $$;
-- Original UUID still works after assigning alias 1; block cannot be bypassed by alias.
select public.ring_request('b2000000-0000-0000-0000-000000000101');
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000001',true);
select public.ring_respond((select id from public.ring_connections where requester='b2000000-0000-0000-0000-000000000002' and recipient=auth.uid()),'block');
do $$ begin
 if (select count(*) from storage.objects where bucket_id='ring-media')<>3 then raise exception 'FAIL: owner lost files';end if;
end $$;
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000002',true);
do $$ begin
 if (select count(*) from storage.objects where bucket_id='ring-media')<>0 then raise exception 'FAIL: blocked friend download';end if;
 begin perform public.ring_request_code('1');raise exception 'FAIL: alias bypassed block';exception when raise_exception then if sqlerrm='FAIL: alias bypassed block' then raise;end if;end;
end $$;
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000001',true);
insert into public.ring_media(id,post_id,owner_id,mime,byte_size,sha256,object_path)
 select ('b2000000-0000-0000-0000-'||lpad(n::text,12,'0'))::uuid,'b2000000-0000-0000-0000-000000002001',auth.uid(),'image/jpeg',4,repeat('a',64),auth.uid()::text||'/b2000000-0000-0000-0000-'||lpad(n::text,12,'0')||'.jpg' from generate_series(4001,4006) n;
do $$ begin
 begin
  insert into public.ring_media(id,post_id,owner_id,mime,byte_size,sha256,object_path) values('b2000000-0000-0000-0000-000000004007','b2000000-0000-0000-0000-000000002001',auth.uid(),'image/jpeg',4,repeat('a',64),auth.uid()::text||'/b2000000-0000-0000-0000-000000004007.jpg');
  raise exception 'FAIL: ninth attachment accepted';
 exception when raise_exception then if sqlerrm='FAIL: ninth attachment accepted' then raise;end if;end;
end $$;
reset role;
rollback;
select 'Friends/media alias and RLS fixture checks passed; fixtures rolled back.' as result;
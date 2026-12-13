-- Permission regression tests. Run only after the migration, as administrator.
-- All fixture changes are rolled back. Any ERROR means stop: do not publish data.
begin;
insert into auth.users(id,email) values
 ('a1000000-0000-0000-0000-000000000001','ring-a@example.invalid'),
 ('a1000000-0000-0000-0000-000000000002','ring-b@example.invalid'),
 ('a1000000-0000-0000-0000-000000000003','ring-c@example.invalid'),
 ('a1000000-0000-0000-0000-000000000004','ring-d@example.invalid');
insert into public.ring_accounts(user_id) select id from auth.users where email in
 ('ring-a@example.invalid','ring-b@example.invalid','ring-c@example.invalid','ring-d@example.invalid');
insert into public.ring_profiles(user_id,display_name)
 select user_id,'Test driver' from public.ring_accounts where user_id::text like 'a1000000-%';
select set_config('test.b_code',(select invite_code::text from public.ring_accounts where user_id='a1000000-0000-0000-0000-000000000002'),true);
select set_config('test.c_code',(select invite_code::text from public.ring_accounts where user_id='a1000000-0000-0000-0000-000000000003'),true);

set local role anon;
do $$ begin
  begin perform * from public.ring_posts;raise exception 'FAIL: anonymous reads permitted';
  exception when insufficient_privilege then null;end;
  begin perform public.ring_setup('Intruder');raise exception 'FAIL: anonymous RPC permitted';
  exception when insufficient_privilege then null;end;
end $$;

set local role authenticated;
select set_config('request.jwt.claim.sub','a1000000-0000-0000-0000-000000000001',true);
select public.ring_setup('Owner A');
insert into public.ring_posts(owner_id,kind,source_id,title,body,is_shared) values
 (auth.uid(),'car','test-car','A shared','A shared body',true),
 (auth.uid(),'trip','test-trip','A private','A private body',false);
select public.ring_request(current_setting('test.b_code')::uuid);
select public.ring_request(current_setting('test.c_code')::uuid);
do $$ begin
 if (select count(*) from public.ring_accounts)<>1 then raise exception 'FAIL: invite codes leaked';end if;
 begin
   perform public.ring_respond((select id from public.ring_connections where recipient='a1000000-0000-0000-0000-000000000002'),'accept');
   raise exception 'FAIL: requester self-accepted';
 exception when raise_exception then if sqlerrm='FAIL: requester self-accepted' then raise;end if;end;
end $$;

select set_config('request.jwt.claim.sub','a1000000-0000-0000-0000-000000000002',true);
do $$ begin
 if (select count(*) from public.ring_posts)<>0 then raise exception 'FAIL: pending request can read';end if;
end $$;
select public.ring_respond((select id from public.ring_connections where recipient=auth.uid()),'accept');
insert into public.ring_posts(owner_id,kind,source_id,title,body) values(auth.uid(),'car','b-car','B shared','B body');
do $$ declare n integer;begin
 if (select count(*) from public.ring_posts where owner_id<>'a1000000-0000-0000-0000-000000000002')<>1 then raise exception 'FAIL: accepted scope or hidden item';end if;
 update public.ring_posts set body='attacker' where owner_id='a1000000-0000-0000-0000-000000000001';get diagnostics n=row_count;
 if n<>0 then raise exception 'FAIL: connection edits owner';end if;
 begin
   insert into public.ring_posts(owner_id,kind,source_id,title,body) values('a1000000-0000-0000-0000-000000000001','car','spoof','spoof','spoof');
   raise exception 'FAIL: spoofed owner accepted';
 exception when insufficient_privilege then null;end;
 begin
   update public.ring_connections set status='accepted';raise exception 'FAIL: direct membership mutation';
 exception when insufficient_privilege then null;end;
end $$;

select set_config('request.jwt.claim.sub','a1000000-0000-0000-0000-000000000003',true);
select public.ring_respond((select id from public.ring_connections where recipient=auth.uid()),'accept');
do $$ begin
 if (select count(*) from public.ring_posts)<>1 then raise exception 'FAIL: transitive sharing B to C';end if;
 if exists(select 1 from public.ring_profiles where user_id='a1000000-0000-0000-0000-000000000002') then raise exception 'FAIL: transitive profile visibility';end if;
end $$;
select public.ring_respond((select id from public.ring_connections where recipient=auth.uid()),'remove');
do $$ begin
 if (select count(*) from public.ring_posts)<>0 then raise exception 'FAIL: removal did not revoke';end if;
end $$;

select set_config('request.jwt.claim.sub','a1000000-0000-0000-0000-000000000002',true);
select public.ring_respond((select id from public.ring_connections where recipient=auth.uid()),'block');
do $$ begin
 if (select count(*) from public.ring_posts)<>1 then raise exception 'FAIL: block did not revoke owner A';end if;
end $$;
select set_config('request.jwt.claim.sub','a1000000-0000-0000-0000-000000000001',true);
do $$ begin
 if (select count(*) from public.ring_posts)<>2 then raise exception 'FAIL: reverse block access';end if;
 begin
   perform public.ring_request(current_setting('test.b_code')::uuid);raise exception 'FAIL: blocked request succeeded';
 exception when raise_exception then if sqlerrm='FAIL: blocked request succeeded' then raise;end if;end;
end $$;

select set_config('request.jwt.claim.sub','a1000000-0000-0000-0000-000000000004',true);
do $$ begin
 if (select count(*) from public.ring_posts)<>0 or (select count(*) from public.ring_profiles)<>1 then raise exception 'FAIL: stranger visibility';end if;
end $$;
reset role;
rollback;
select 'My Ring permission tests passed; fixtures rolled back.' as result;
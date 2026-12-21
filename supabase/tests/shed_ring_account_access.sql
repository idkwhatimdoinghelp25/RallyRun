-- DISPOSABLE CI DATABASE ONLY. Never run fixtures on production.
begin;
insert into auth.users(id,email,email_confirmed_at,is_anonymous) values
 ('c3000000-0000-0000-0000-000000000001','ring@example.invalid',now(),false),
 ('c3000000-0000-0000-0000-000000000002','no-ring@example.invalid',now(),false),
 ('c3000000-0000-0000-0000-000000000003','unconfirmed@example.invalid',null,false),
 ('c3000000-0000-0000-0000-000000000004','anonymous@example.invalid',now(),true);
insert into public.ring_accounts(user_id) values
 ('c3000000-0000-0000-0000-000000000001'),
 ('c3000000-0000-0000-0000-000000000003'),
 ('c3000000-0000-0000-0000-000000000004');
set local role anon;
do $$ begin
 begin perform public.shed_claim_download('VT');raise exception 'FAIL: anonymous RPC permission';
 exception when insufficient_privilege then null;end;
end $$;
set local role authenticated;
select set_config('request.jwt.claim.sub','',true);
do $$ begin if public.shed_claim_download('VT') then raise exception 'FAIL: missing identity';end if;end $$;
select set_config('request.jwt.claim.sub','c3000000-0000-0000-0000-000000000002',true);
do $$ begin if public.shed_claim_download('VT') then raise exception 'FAIL: Auth-only without Ring setup';end if;end $$;
select set_config('request.jwt.claim.sub','c3000000-0000-0000-0000-000000000003',true);
do $$ begin if public.shed_claim_download('VT') then raise exception 'FAIL: unconfirmed Ring member';end if;end $$;
select set_config('request.jwt.claim.sub','c3000000-0000-0000-0000-000000000004',true);
do $$ begin if public.shed_claim_download('VT') then raise exception 'FAIL: anonymous Ring member';end if;end $$;
select set_config('request.jwt.claim.sub','c3000000-0000-0000-0000-000000000001',true);
do $$ declare n integer; begin
 if public.shed_claim_download('VS') or public.shed_claim_download(null) then raise exception 'FAIL: unsupported model';end if;
 -- No pack_access rows exist: Ring membership alone is sufficient.
 for n in 1..5 loop
  if not public.shed_claim_download('VT') then raise exception 'FAIL: Ring member denied %',n;end if;
 end loop;
 if public.shed_claim_download('VT') then raise exception 'FAIL: sixth request allowed';end if;
 if not public.shed_claim_download('VX') or not public.shed_claim_download('VY') then raise exception 'FAIL: independent model access';end if;
 begin perform * from shed_private.download_windows;raise exception 'FAIL: quota enumeration';
 exception when insufficient_privilege then null;end;
 begin
  insert into shed_private.pack_access(user_id,model) values(auth.uid(),'VT');raise exception 'FAIL: private-table write';
 exception when insufficient_privilege then null;end;
end $$;
reset role;
update shed_private.download_windows set window_start=clock_timestamp()-interval '61 minutes'
 where user_id='c3000000-0000-0000-0000-000000000001' and model='VT';
set local role authenticated;
do $$ begin if not public.shed_claim_download('VT') then raise exception 'FAIL: window reset';end if;end $$;
reset role;
-- Confirm loss of verified identity denies further requests immediately.
update auth.users set email_confirmed_at=null where id='c3000000-0000-0000-0000-000000000001';
set local role authenticated;
do $$ begin if public.shed_claim_download('VY') then raise exception 'FAIL: confirmation removed';end if;end $$;
reset role;
rollback;
select 'Confirmed Ring membership grants VT/VX/VY, with private quotas and no separate allowlist.' as result;
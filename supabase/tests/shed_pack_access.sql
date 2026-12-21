-- DISPOSABLE CI DATABASE ONLY. Fixtures roll back; never run on production.
begin;
insert into auth.users(id,email) values
 ('b2000000-0000-0000-0000-000000000001','pack-owner@example.invalid'),
 ('b2000000-0000-0000-0000-000000000002','pack-stranger@example.invalid');
insert into shed_private.pack_access(user_id,model) values
 ('b2000000-0000-0000-0000-000000000001','VT'),
 ('b2000000-0000-0000-0000-000000000001','VX');
set local role anon;
do $$ begin
 begin perform public.shed_claim_download('VT');raise exception 'FAIL: anonymous claim';
 exception when insufficient_privilege then null;end;
end $$;
set local role authenticated;
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000002',true);
do $$ begin
 if public.shed_claim_download('VT') then raise exception 'FAIL: stranger grant';end if;
 begin
  insert into shed_private.pack_access(user_id,model) values(auth.uid(),'VT');raise exception 'FAIL: self grant';
 exception when insufficient_privilege then null;end;
 begin perform * from shed_private.pack_access;raise exception 'FAIL: grant enumeration';
 exception when insufficient_privilege then null;end;
end $$;
select set_config('request.jwt.claim.sub','b2000000-0000-0000-0000-000000000001',true);
do $$ declare n integer; begin
 if public.shed_claim_download('VY') or public.shed_claim_download('VS') or public.shed_claim_download(null) then raise exception 'FAIL: absent/unsupported model grant';end if;
 for n in 1..5 loop
  if not public.shed_claim_download('VT') then raise exception 'FAIL: approved request % denied',n;end if;
 end loop;
 if public.shed_claim_download('VT') then raise exception 'FAIL: quota bypass';end if;
 if not public.shed_claim_download('VX') then raise exception 'FAIL: model quota not isolated';end if;
end $$;
reset role;
update shed_private.download_windows set window_start=clock_timestamp()-interval '61 minutes' where model='VT';
set local role authenticated;
do $$ begin if not public.shed_claim_download('VT') then raise exception 'FAIL: window did not reset';end if;end $$;
reset role;
update shed_private.pack_access set revoked_at=clock_timestamp() where model='VT';
update shed_private.pack_access set expires_at=clock_timestamp()-interval '1 second' where model='VX';
set local role authenticated;
do $$ begin
 if public.shed_claim_download('VT') then raise exception 'FAIL: revoked grant';end if;
 if public.shed_claim_download('VX') then raise exception 'FAIL: expired grant';end if;
end $$;
reset role;
rollback;
select 'Private pack permissions, quotas, expiry and revocation passed; fixtures rolled back.' as result;
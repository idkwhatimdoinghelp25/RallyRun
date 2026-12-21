import test from 'node:test';
import assert from 'node:assert/strict';
import {handle,signedAssetUrl,assetConfig} from './core.mjs';

const hash='a'.repeat(64);
const config={asset_id:123,bytes:100,sha256:hash,name:'rallyrun-holden-vt-reference-v1.zip'};
const env={PACK_DOWNLOADS_ENABLED:'true',SUPABASE_URL:'https://fixture.supabase.co',SUPABASE_ANON_KEY:'publishable-fixture',PACK_GITHUB_REPOSITORY:'fixture/private-packs.',PACK_GITHUB_TOKEN:'synthetic-server-only',PACK_ASSET_MANIFEST:JSON.stringify({VT:config})};
const signed='https://release-assets.githubusercontent.com/fixture/pack.zip?signature=synthetic';
function request(body={model:'VT'},options={}) {return new Request('https://fixture.supabase.co/functions/v1/shed-pack-ticket',{
  method:'POST',headers:{'Content-Type':'application/json',Authorization:'Bearer '+'x'.repeat(40)},body:JSON.stringify(body),...options});}
function fixture(changes={}) {
  const calls=[];
  const fetcher=async(url,options)=>{
    calls.push({url,options});
    assert.equal(options.redirect,'manual');
    if(url.endsWith('/auth/v1/user')) return Response.json(changes.user ?? {id:'a1000000-0000-0000-0000-000000000001',email_confirmed_at:'2026-01-01'}, {status:changes.authStatus ?? 200});
    if(url.endsWith('/rest/v1/rpc/shed_claim_download')) return Response.json(changes.grant ?? true);
    assert.equal(options.headers.Authorization,'Bearer synthetic-server-only');
    assert.equal(new URL(url).hostname,'api.github.com');
    if(url.endsWith('/repos/fixture/private-packs.')) return Response.json({full_name:'fixture/private-packs.',private:changes.private ?? true});
    if(options.headers.Accept==='application/octet-stream') return new Response(null,{status:302,headers:{Location:changes.location ?? signed}});
    return Response.json({id:123,size:100,name:config.name,state:'uploaded',digest:`sha256:${changes.hash ?? hash}`});
  };
  return {calls,fetcher};
}
test('disabled and wrong-method requests do not make upstream calls',async()=>{
  let calls=0; const fetcher=async()=>{calls++;throw Error();};
  assert.equal((await handle(request(),{...env,PACK_DOWNLOADS_ENABLED:'false'},fetcher)).status,503);
  assert.equal((await handle(new Request('https://fixture.invalid'),env,fetcher)).status,405);
  assert.equal(calls,0);
});
test('missing bearer token fails before upstream',async()=>{
  const f=fixture();assert.equal((await handle(request({model:'VT'},{headers:{'Content-Type':'application/json'}}),env,f.fetcher)).status,401);assert.equal(f.calls.length,0);
});
test('unknown models, user-selected asset IDs and oversized bodies are rejected',async()=>{
  for(const body of [{model:'VS'},{model:'VT',asset_id:456},{model:'VT',vin:'x'.repeat(300)}]) {
    const f=fixture();assert.equal((await handle(request(body),env,f.fetcher)).status,400);assert.equal(f.calls.length,0);
  }
});
test('expired sessions, unconfirmed and anonymous accounts cannot request assets',async()=>{
  for(const changes of [{authStatus:401},{user:{id:'a1000000-0000-0000-0000-000000000001'}},{user:{id:'a1000000-0000-0000-0000-000000000001',email_confirmed_at:'yes',is_anonymous:true}}]) {
    const f=fixture(changes);assert.ok([401,403].includes((await handle(request(),env,f.fetcher)).status));assert.equal(f.calls.length,1);
  }
});
test('missing Ring setup or exhausted quota makes no GitHub call',async()=>{
  const f=fixture({grant:false});const result=await handle(request(),env,f.fetcher);
  assert.equal(result.status,403);assert.equal(f.calls.length,2);
  assert.match((await result.json()).message,/No separate pack approval/);
});
test('repository must remain private on every request',async()=>{
  const f=fixture({private:false});assert.equal((await handle(request(),env,f.fetcher)).status,503);assert.equal(f.calls.length,3);
});
test('changed upstream asset digest fails closed',async()=>{
  const f=fixture({hash:'b'.repeat(64)});assert.equal((await handle(request(),env,f.fetcher)).status,503);assert.equal(f.calls.length,4);
});
test('signed destination cannot be an arbitrary origin, userinfo or port',()=>{
  for(const url of ['http://release-assets.githubusercontent.com/a?x=1','https://evil.invalid/a?x=1','https://release-assets.githubusercontent.com.evil.invalid/a?x=1','https://token@release-assets.githubusercontent.com/a?x=1','https://release-assets.githubusercontent.com:444/a?x=1','https://release-assets.githubusercontent.com/a?x=1#fragment']) assert.throws(()=>signedAssetUrl(url));
  assert.equal(signedAssetUrl(signed),signed);
});
test('redirect attack cannot leak secrets through the response',async()=>{
  const f=fixture({location:'https://evil.invalid/?secret=synthetic-server-only'});
  const result=await handle(request(),env,f.fetcher);assert.equal(result.status,503);assert.ok(!(await result.text()).includes('synthetic-server-only'));
});
test('success returns pinned metadata and capability, never account or GitHub credentials',async()=>{
  const f=fixture();const result=await handle(request(),env,f.fetcher);
  assert.equal(result.status,200);assert.equal(result.headers.get('Cache-Control'),'no-store');
  const body=await result.json();assert.deepEqual(body,{model:'VT',version:1,bytes:100,sha256:hash,url:signed});
  for(const call of f.calls.filter(c=>new URL(c.url).hostname==='api.github.com')) assert.ok(!JSON.stringify(call).includes('x'.repeat(40)));
  assert.equal(f.calls.length,5);
});
test('invalid operator asset configuration is rejected',()=>{
  for(const extra of [{bytes:300000001},{asset_id:-1},{name:'other.zip'},{sha256:'bad'}]) assert.throws(()=>assetConfig(JSON.stringify({VT:{...config,...extra}}),'VT'));
});
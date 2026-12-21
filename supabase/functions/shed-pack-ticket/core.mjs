// No environment reads, logging or SDK side effects: dependency-injected for tests.
export const MODELS = ["VT", "VX", "VY"];
const HEADERS = { "Content-Type": "application/json", "Cache-Control": "no-store", "Pragma": "no-cache" };
const reply = (status, message) => new Response(JSON.stringify({message}), {status, headers: HEADERS});

export function signedAssetUrl(value) {
  const url = new URL(value);
  if (url.protocol !== "https:" || url.hostname !== "release-assets.githubusercontent.com" ||
      url.username || url.password || url.port || url.hash || !url.search || url.pathname === "/") {
    throw new Error("Invalid asset destination");
  }
  return url.href;
}

export function assetConfig(value, model) {
  const config = JSON.parse(value)[model];
  if (!config || !Number.isSafeInteger(config.asset_id) || config.asset_id <= 0 ||
      !Number.isSafeInteger(config.bytes) || config.bytes < 1 || config.bytes > 300_000_000 ||
      !/^[a-f0-9]{64}$/.test(config.sha256) ||
      config.name !== `rallyrun-holden-${model.toLowerCase()}-reference-v1.zip`) {
    throw new Error("Invalid asset configuration");
  }
  return config;
}

async function boundedJson(response, limit = 16384) {
  if (!response.body) throw new Error("Missing body");
  const reader = response.body.getReader();
  const chunks = []; let bytes = 0;
  try {
    while (true) {
      const {done,value} = await reader.read(); if (done) break;
      bytes += value.length; if (bytes > limit) throw new Error("Oversized response");
      chunks.push(value);
    }
  } finally { await reader.cancel(); }
  const data = new Uint8Array(bytes); let offset = 0;
  for (const chunk of chunks) { data.set(chunk,offset); offset += chunk.length; }
  return JSON.parse(new TextDecoder().decode(data));
}

export async function handle(request, env, fetcher = fetch) {
  if (request.method !== "POST") return reply(405,"Use POST.");
  // Explicit owner enable switch; configuration/deployment alone cannot grant access.
  if (env.PACK_DOWNLOADS_ENABLED !== "true") return reply(503,"Private downloads are not enabled. Use your existing offline pack.");
  const authorization = request.headers.get("Authorization") || "";
  if (!/^Bearer [A-Za-z0-9._~-]{20,8192}$/.test(authorization)) return reply(401,"Sign in again to request pack access.");
  let body;
  try {
    if (!request.headers.get("Content-Type")?.startsWith("application/json")) return reply(400,"Send a model request.");
    body = await boundedJson(request,256);
    if (!body || Object.keys(body).length !== 1 || !MODELS.includes(body.model)) return reply(400,"Choose VT, VX or VY.");
  } catch { return reply(400,"Invalid model request."); }
  try {
    const origin = new URL(env.SUPABASE_URL);
    if (origin.protocol !== "https:" || !/^[a-z0-9]+\.supabase\.co$/.test(origin.hostname) || origin.username || origin.password || origin.port || origin.pathname !== "/" || origin.search || origin.hash) throw new Error("Invalid account origin");
    const repo = env.PACK_GITHUB_REPOSITORY;
    if (!/^[A-Za-z0-9_-]+\/[A-Za-z0-9_.-]+$/.test(repo)) throw new Error("Invalid repository");
    const config = assetConfig(env.PACK_ASSET_MANIFEST,body.model);
    const userHeaders = {apikey:env.SUPABASE_ANON_KEY, Authorization:authorization};
    const remote = (url, options) => fetcher(url,{...options,redirect:"manual",signal:AbortSignal.timeout(15000)});
    const auth = await remote(`${origin.origin}/auth/v1/user`,{headers:userHeaders});
    if (auth.status !== 200) { await auth.body?.cancel(); return reply(401,"Sign in again to request pack access."); }
    const user = await boundedJson(auth);
    if (!/^[a-f0-9-]{36}$/.test(user.id || "") || !user.email_confirmed_at || user.is_anonymous === true) return reply(403,"Sign in with your confirmed RallyRun sharing account.");
    const grant = await remote(`${origin.origin}/rest/v1/rpc/shed_claim_download`,{
      method:"POST",headers:{...userHeaders,"Content-Type":"application/json"},body:JSON.stringify({pack_model:body.model})});
    if (grant.status !== 200) { await grant.body?.cancel(); return reply(503,"Pack access service is unavailable. Existing packs are unchanged."); }
    if (await boundedJson(grant) !== true) return reply(403,"Complete Ring setup with your confirmed email, or try later if your download limit was reached. No separate pack approval is needed.");
    // User input never selects a repository, asset ID, network origin or upstream URL.
    const githubHeaders = {Authorization:`Bearer ${env.PACK_GITHUB_TOKEN}`,Accept:"application/vnd.github+json","X-GitHub-Api-Version":"2022-11-28","User-Agent":"RallyRun-private-packs"};
    const repository = await remote(`https://api.github.com/repos/${repo}`,{headers:githubHeaders});
    if (repository.status !== 200) throw new Error("Repository unavailable");
    const repositoryInfo = await boundedJson(repository,32768);
    if (repositoryInfo.private !== true || repositoryInfo.full_name !== repo) throw new Error("Repository is not private");
    const address = `https://api.github.com/repos/${repo}/releases/assets/${config.asset_id}`;
    const metadata = await remote(address,{headers:githubHeaders});
    if (metadata.status !== 200) throw new Error("Asset unavailable");
    const asset = await boundedJson(metadata);
    if (asset.id !== config.asset_id || asset.name !== config.name || asset.size !== config.bytes ||
        asset.state !== "uploaded" || asset.digest !== `sha256:${config.sha256}`) throw new Error("Asset differs");
    const download = await remote(address,{headers:{...githubHeaders,Accept:"application/octet-stream"}});
    if (download.status !== 302) { await download.body?.cancel(); throw new Error("Missing signed download"); }
    const url = signedAssetUrl(download.headers.get("Location"));
    await download.body?.cancel();
    // Link is an ephemeral bearer capability. Never persist/log it or promise instant revocation.
    return new Response(JSON.stringify({model:body.model,version:1,bytes:config.bytes,sha256:config.sha256,url}),{status:200,headers:HEADERS});
  } catch {
    // No upstream response body, token, signed URL or user identifier is reflected.
    return reply(503,"Private download service is unavailable. Existing packs are unchanged.");
  }
}
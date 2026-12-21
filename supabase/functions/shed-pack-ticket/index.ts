import { handle } from "./core.mjs";

// Managed by the owner in Supabase function secrets; never commit real values.
Deno.serve((request: Request) => handle(request, {
  SUPABASE_URL: Deno.env.get("SUPABASE_URL"),
  SUPABASE_ANON_KEY: Deno.env.get("SUPABASE_ANON_KEY"),
  PACK_DOWNLOADS_ENABLED: Deno.env.get("PACK_DOWNLOADS_ENABLED"),
  PACK_GITHUB_TOKEN: Deno.env.get("PACK_GITHUB_TOKEN"),
  PACK_GITHUB_REPOSITORY: Deno.env.get("PACK_GITHUB_REPOSITORY"),
  PACK_ASSET_MANIFEST: Deno.env.get("PACK_ASSET_MANIFEST"),
}));
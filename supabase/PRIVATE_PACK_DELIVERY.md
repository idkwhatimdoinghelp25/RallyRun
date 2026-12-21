# Private model-pack delivery — v0.32 sharing-account access

## Deployment status

This directory is implementation source, NOT evidence of a deployed service.
Deployment is owner-managed; this source does not establish live backend state.
`PACK_DOWNLOADS_ENABLED` must be exactly `true`; otherwise all ticket requests fail
closed. Existing manual imports and installed references continue offline.
No changes to sign-up, SMTP, friend visibility, live users or existing stores.

## Trust boundary

1. Parked user explicitly selects one model and confirms download/storage cost.
2. Android sends only the model and existing account session to its fixed
   Supabase account origin. Session refresh/storage use the existing Keystore path.
3. The function verifies the session against Auth's user endpoint and requires
   confirmed, non-anonymous email identity. No client-provided user ID is accepted.
4. The SQL RPC uses `auth.uid()`, a confirmed non-anonymous email identity in
   Auth and an existing `ring_accounts` row from normal sharing setup. That
   sharing account IS approval for VT/VX/VY; no separate model allowlist exists.
   It enforces an atomic five-request-per-user/model window anchored to the
   first admitted request in an hour. Friendship is irrelevant; typing someone
   else's email in a request cannot establish identity or authorize downloads.
   Failed upstream GitHub requests still consume an admission; no auto-retries.
5. Server-only configuration identifies the repository and immutable asset IDs.
   The repository must still be private; asset name/size/digest must match.
6. Server exchanges its repository-scoped token for GitHub's signed CDN redirect.
   Neither the account token nor repository token goes to the other service.
7. App accepts only the exact HTTPS release-assets host, sends no auth headers to
   it, refuses redirects, streams to no-backup private storage, caps time/bytes,
   and checks the complete app-pinned ZIP SHA-256. Changed server metadata is not
   sufficient to authorize a different ZIP.
8. Existing importer validates every expected PDF's ID/size/SHA-256 before
   activating only that model. Leaving the download screen stops activation.
   Manual import remains separate and does not need a Ring account.

No VIN, Garage fields, report text, location or diagnostic observations are sent.
Model choice necessarily reaches the account service and GitHub sees the server's
asset requests; CDN sees the downloading client's IP. No URL/token/user logging
is added by this code. Platform access logs still need operator review/redaction.

## Important limits and rollout gates

- A signed CDN URL is a bearer capability for GitHub's validity period. Do not log
  it, put it in analytics or persist it in preferences. This implementation cannot
  shorten GitHub's validity period or recall an issued URL, in-flight transfer or
  offline PDF. Do not claim immediate revocation or DRM.
- Per-account/model quotas are not global spend protection. Monitor usage and
  bandwidth costs. All existing and future confirmed sharing accounts qualify;
  account signup, shared accounts or links can multiply usage. There is no
  claim of a project-wide spending cap or per-person restriction.
- ZIPs/staging PDFs are not automatically deleted, including failed or cancelled
  operations. A complete download temporarily keeps both ZIP and extracted PDFs.
  Cleanup requires a separate, explicit user-confirmed design; never clear storage
  or uninstall to upgrade. Private app data/old installations are not replaced
  until successful activation.
- This is reference delivery, not a diagnosis engine. VS stays Coming soon.
  Owner must establish rights and permitted recipients before approving accounts.
- SQL fixtures model Auth/Storage, not the live Supabase environment. Mock HTTP
  tests do not certify Deno deployment, live gateway JWT behavior, GitHub draft
  asset redirects, physical-phone lifecycle, slow-network or download progress UX.
  The owner has requested normal in-app testing; physical-phone and live service
  behavior still need that test and are not certified by CI.

## Owner-only setup (not executed by CI or the app)

1. Fresh installations apply `migrations/202612210001_shed_pack_access.sql`, then
   `migrations/202612210002_shed_ring_account_access.sql` as database owner.
   If 001 already exists, apply ONLY 002. The second migration replaces the RPC
   policy with confirmed sharing-account membership. Former `pack_access` tables
   and rows are retained untouched but no longer consulted. No manual grants are
   required. Stop on errors; never drop/reset anything to make it install.
2. In Supabase function secrets, set `PACK_DOWNLOADS_ENABLED=false`,
   `PACK_GITHUB_REPOSITORY` (exact owner/repository, including any trailing dot),
   `PACK_GITHUB_TOKEN` (a separate, fine-grained token with Contents READ ONLY for
   that one repository), and `PACK_ASSET_MANIFEST` (JSON below). Use the platform's
   existing SUPABASE_URL / SUPABASE_ANON_KEY. No service-role key is required.
   Never put secret values in source, app assets, CLI history or chat.
3. `PACK_ASSET_MANIFEST` maps VT/VX/VY to `asset_id` (integer), `name` (the exact
   `rallyrun-holden-{model}-reference-v1.zip`), `bytes` and `sha256`. Use the verified
   private release's GitHub asset API metadata. Do not use filenames alone or
   mutable latest-release lookups. Current app-approved ZIPs are pinned in
   `ShedDownloadRules.kt`; per-PDF indexes independently pin all original PDFs.
4. Deploy `supabase/functions/shed-pack-ticket/index.ts` using the owner's normal
   Supabase Edge Function deployment. Keep the gateway's JWT validation enabled;
   the handler performs a second live Auth check. Do not change project-wide Auth
   settings, RLS or exposed schemas. Do not expose `shed_private` through PostgREST.
5. No per-model account grants: the existing confirmed sharing account is approval.
   Sign in and complete normal Ring setup if needed. Never manually confirm an
   unverified email, invent account IDs or require sharing a profile to qualify.
   The global safety switch disables future ticket issuance without deleting data;
   old per-model grant expiry/revocation fields no longer control eligibility.
6. Enable `PACK_DOWNLOADS_ENABLED=true` for the requested normal app test.
   Check unauthorized/anonymous/unconfirmed/non-Ring accounts fail, a Ring member gets
   exactly the expected bytes, no secrets appear in logs, leaving/cancelling never
   activates a pack, VT/VX/VY have independent quotas, and VS stays unavailable.
   Test offline use and disable-switch behavior too.
   Monitor request/egress cost. Set the switch back to false on any failure.
7. Validate upgrades over the existing Next install on a parked physical phone:
   Garage/trips/music remain, manual import still works, model libraries stay
   isolated, errors preserve the previous installed pack, and VS remains unavailable.
8. The owner explicitly requested publication to the existing debug update channel.
   Publish only through the same-commit Android and permission CI gates; retain
   normal Android installation confirmation. Main and stable releases stay untouched.

## Automated tests

- `node --test supabase/functions/shed-pack-ticket/core.test.mjs`
- `supabase/tests/shed_pack_access.sql` on the disposable CI database ONLY.
- `ShedDownloadRulesTest` plus the existing JVM and Android emulator regressions.
- Existing My Ring and Friends/media permission suites still run unchanged.
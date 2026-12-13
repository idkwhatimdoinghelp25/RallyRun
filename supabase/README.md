# Email capacity and truthful counters (v0.20 investigation)

No live email configuration is changed by this release. As checked against the
official Supabase Auth docs, the built-in sender allows only **2 Auth emails per
hour per project on every plan**, and only to project-team addresses. A paid
Supabase upgrade does not lift that built-in limit. Custom SMTP or the Send Email
hook is supported on the Free plan; the chosen sender has its own quota and
sender/domain verification requirements. Free email-provider service does not
necessarily include a free sending domain.

For roughly ten new users/hour, configure a suitable sender first, retain email
confirmation, then set Authentication's email rate limit high enough for signup
confirmations **plus recovery, resends and other Auth emails**. Ten outgoing
emails/hour is not a guarantee of ten successful signups/hour. Dashboard SMTP
setup currently defaults to 30 messages/hour; verify the actual setting rather
than assuming it. No credentials should go into the APK, repository or chat.

A truthful shared UI counter needs a server-authoritative event ledger and
aggregate status endpoint. Public Supabase Auth does not expose a live remaining
email-quota/reset counter to the mobile client. Logging only this phone's Create
account taps is not a project counter and will be wrong after another phone,
resend, recovery request, network retry or failed delivery.

Choose whether the desired policy counts signup attempts, accepted new users,
or accepted outgoing email requests. Implement that policy at the trusted server
boundary (for example a verified Send Email hook for email admission), including
atomic reservation, retry/idempotency handling and non-double-counting failures.
Expose only aggregate counts and server timestamps, never email addresses or
admin credentials, to the unauthenticated status screen. Distinguish this app's
admission budget from the provider's independent limits and actual delivery.
Use **Next slot available in …** for rolling windows; do not imply that every
slot resets at the top of an hour. Unknown/unavailable status must not become a
made-up `10 left` or one-hour countdown. No such counter/backend is installed yet.

References:
- https://supabase.com/docs/guides/auth/auth-smtp
- https://supabase.com/docs/guides/auth/rate-limits

# v0.19 shared cards — no new database migration

If the v0.17 Friends/media migration and founder alias already succeeded, leave
them alone. v0.19 stores a versioned display-card JSON string inside the existing
`ring_posts.body` column and UUID references to existing `ring_media` rows.
No schema, policy, email, auth or account-setting changes are required.

Update both phones. Open **Friends → My shared collection → Update shared cards
from this phone** to replace existing shared text copies with current covers,
displayed details (including dates/speeds and VIN/registration if entered) and
linked supported media. This is explicitly confirmed; private/hidden items do
not become shared. Friends browse Trips, Garage or Profile separately. Full-card
validation refuses unsupported/missing/oversized content instead of silently
omitting it. No automatic synchronization or raw route upload.

Cloud limits remain eight media rows per item (including hidden/old uploads),
6 MiB per object and 20,000 characters per post body. Matching immutable bytes
are reused and read back; former attachments not in the current card are hidden,
not deleted. Storage bandwidth/quota applies. Multi-request publication is not
atomic: failures can leave hidden rows/bytes or earlier completed updates.
Permanent cloud cleanup and full two-device upload/layout certification remain
outstanding. Never disable RLS or remove policies to work around a failed upload.

# Password recovery (v0.18+ APK)

**Profile → Ring setup → Forgot password?**, also available on the sign-in page.
Request one email. In the email, long-press **Reset password → Copy link** without
opening it. Return to RallyRun, paste/verify the original link, then choose and
confirm a new password. The default localhost redirect is not used. Do not post
the link/password in chat. Email quotas and default-sender recipient restrictions
still apply; this revision changes no SMTP, domain, email or Auth settings.
If the link was opened, expired or consumed by email scanning, request a fresh
one after the quota permits. The full remote flow still needs a real-device test.

# v0.17 Friends/media upgrade (also required by v0.18; existing v0.15 backend)

**`function ring_private.assign_founder(uuid) does not exist` means the upgrade
has not completed in this project.** The short founder query cannot install it.
Run the complete migration below first. If it fails, stop and read its FIRST
error: the transaction rolls back, including the helper function. No password
reset, sign-out or APK reinstall can install a missing SQL function.

1. Keep the existing migration/data. **Do not rerun v0.15 or reset the database.**
2. In the Supabase SQL Editor, run all of
   `migrations/202612130002_friends_media.sql` once (also provided as
   `friends-media-upgrade.sql` on v0.18+ debug releases). It adds the reserved alias,
   an admin-only assignment helper, `ring_media`, a private 6 MiB bucket, RLS and
   an eight-slot attachment cap. It refuses to adopt a pre-existing bucket or
   existing Storage object policies: if that guard fails, stop and review the
   existing policies rather than weakening it. The whole migration rolls back.
3. To assign alias **1**, use SQL Editor as administrator:

   ```sql
   select ring_private.assign_founder('YOUR_EXISTING_INVITE_CODE'::uuid);
   select invite_code, invite_alias from public.ring_accounts
   where invite_code='YOUR_EXISTING_INVITE_CODE'::uuid;
   ```

   Replace that placeholder with the owner's *current* code. Do not publish real
   account IDs/codes/emails in source or use the first signup/nickname as owner
   identity. The helper verifies the match and refuses to take `1` from someone
   else; the original code remains unchanged. No app user can call the helper
   or directly edit aliases. Do not paste passwords or email confirmation URLs.
4. Install v0.18 (or newer) over Next. Refresh **Profile → Ring setup** to see the alias.
   **Friends → Invite a friend** accepts `1` and standard UUID codes. v0.16 and
   older APKs still only accept the original UUID; they need an update for `1`.
5. Under **Friends → My shared items**, publish a text item, then attach one of
   its locally linked photos/MP4s. Preview before confirmation; cloud copy only,
   no automatic upload. Photos are re-encoded without EXIF. Original MP4s can
   still contain GPS/date/device/audio metadata: the UI warns explicitly.

## v0.17 permission and phone checks

- CI uses an isolated Supabase-compatible SQL fixture, including simplified
  `storage.buckets`/`storage.objects`. It runs old and new permission tests and
  rolls fixtures back. `tests/friends_media_rls.sql` is for the disposable CI
  database only (alias `1` is assigned to a fake user). Do not run that fixture
  suite against a live project where alias `1` may already belong to someone.
- Real Supabase Storage upload/download HTTP behavior and Android image/video
  behavior are **not certified by those fixtures**. Test using non-sensitive
  media and two test accounts first. Do not disable confirmations globally just
  to work around the built-in sender's email limits.
- Stranger/pending account: no post/media bytes. Recipient must accept before
  either can download. Open one friend's page: no combined feed of other friends.
- Upload a small photo and MP4 <=6 MiB; recipient opens each. Images should be
  correctly oriented with metadata stripped. Check actual video codecs/audio on
  both phones. Other video containers are not offered; MP4 is not transcoded.
- Hide an attachment or parent / remove / block: a new recipient download must
  fail. Existing downloads can remain visible in memory until closed; screenshots
  and copies cannot be recalled. Backgrounding closes Friends and its player.
- Interrupt an upload: metadata is initially hidden, becomes shared only after
  upload byte readback succeeds, and an interrupted slot may remain private.
- Storage files/metadata are immutable except `is_shared`; no overwrite/delete
  policies are granted. Hiding does not free storage or attachment slots. Eight
  total slots per item includes hidden/incomplete rows. Cleanup/quota dashboards
  and per-user storage/rate quotas are not implemented; authenticated abuse can
  consume the project's quota. Monitor usage before broad public rollout.
- Supabase project storage/egress quotas apply. No new paid plan, domain, SMTP
  provider or email/auth setting is provisioned or changed by this revision.

# My Ring v1 — debug preview

This is **text-only**, not a finished photo-sharing release. No production Supabase
database changes are applied by GitHub Actions or by the app.

## One-time backend setup (project owner)

1. Open the Supabase dashboard for project `bhbbxauphhvgimbwclga`.
2. Open **SQL Editor**, start a new query, paste the entire contents of
   `migrations/202612130001_my_ring.sql`, then Run once. It creates only the
   `ring_*` tables and `ring_private` helper schema. If you get an error, stop
   and share the error, not a password. Do not add broad grants to fix it.
3. Start another query. Run `tests/my_ring_rls.sql`. It uses four fake accounts
   in a transaction and rolls all fixture changes back. Expect the final
   result `My Ring permission tests passed; fixtures rolled back.` Any error
   means stop and investigate before sharing real information. Do not run
   only the first half of the test file.
4. In Authentication, check email confirmation and the Site URL/redirect
   settings for an address you control. This preview has no Android deep-link
   handler: confirm email in the browser, then manually return and sign in.
   Do not disable email confirmation just to work around a redirect problem.
5. Install the debug APK from the matching successful **Build Android APK**
   workflow run. Keep the existing application ID/signing identity. Do not
   uninstall an existing app: doing so can remove its local data.

No administrator, database or `service_role` credentials belong in the app.
The bundled publishable key is intentionally a client identifier. Tables have
explicit grants plus RLS; connection mutations use restricted RPCs that derive
the actor from `auth.uid()`, never a client-supplied actor ID.

## What to test on two or three phones (while parked)

- Existing local profile, Garage, Trips and media links survive the update.
- Sign up using test email accounts, confirm email and sign in. No local item
  is uploaded automatically. Save a separate Ring nickname to get an invite.
- Send an invite code privately. A pending request cannot read shared items.
- Publish one **non-sensitive test item** using the exact preview. Accept on
  the second phone. Both people can now see the direct connection's shares.
- Add a third person to the first person's Ring. The second and third must not
  see each other's profile/posts unless they separately connect.
- Test owner-only edits, stop-sharing, removal and blocking. Refresh on the
  other phone to make a new request; already fetched text cannot be recalled.
- Sign out. Existing local items must remain. Restart and re-open My Ring to
  confirm encrypted session persistence/refresh and expired-session recovery.

## Privacy and limitations

- All accepted direct connections see all currently shared items and future
  publications. A new acceptance grants access to earlier still-shared items.
- Ring nicknames are visible to direct pending requests and accepted connections.
  The app has no public directory and never exposes invite codes to other users.
- This is snapshot sharing. Editing a local original does not update its cloud
  snapshot until you preview and publish it again. Stop-sharing retains a cloud
  owner-only copy; it is not permanent cloud deletion.
- Profile preview includes its text/location if filled in. Car preview excludes
  dedicated VIN and registration fields. Trip preview excludes date/speed/GPS.
  Free text can still contain sensitive information: the owner must review it.
- Bodies are capped at 20,000 characters; the exact truncated text is previewed.
- No photo, video, content URI, file name, GPS track, speed or automatic contact
  upload. No storage buckets or public media URLs are created in this slice.
- Passwords are not persisted. Sessions use Android Keystore AES-GCM encryption
  in a separate private preference store, excluded from Android backup by the
  existing manifest. Device-level behavior still requires phone testing.
- No account recovery/deletion, unblock, public search, pagination, background
  sync or abuse-reporting controls in this preview. Up to 200 visible records
  are displayed. These gaps block a public release.
- Block is deliberately not reversible from the preview UI. Both sides lose
  future sharing access. Previously fetched/downloaded copies are not recalled.
- Hosted in Singapore. Supabase sees authentication/sharing traffic and network
  metadata. Signing in creates cloud account data even if nothing is published.

## Automated checks

`RingPublicationsTest` checks the upload allowlist, exclusions, bounds and lack
of local-model mutation. Existing Android unit tests still run in the APK build.
The separate **My Ring permission tests** workflow installs the migration in a
disposable Postgres 17 database with a minimal `auth.uid()`/users fixture. It
tests RLS/grants/RPC semantics, not the full hosted Supabase Auth stack, network,
Android Keystore, or real email flows. Run the same SQL permission tests in the
actual project before real use, and complete the phone checks above.
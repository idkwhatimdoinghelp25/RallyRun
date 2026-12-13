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
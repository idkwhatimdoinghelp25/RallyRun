# v0.39.0 — private diagnostic workflow

- A fixed vehicle/model/engine/system strip remains above the Shed's scrolling
  content. Tap to choose a reporting system; All systems is explicit, not a
  guessed module. Selected-system code rows, table browsing, mentions and
  chapters do not fall back to another system or outside dictionary.
- Save named diagnostic sessions with scanner input and symptom/observation
  notes. Reopen them from the Shed with their original reference selection.
  Full-model PDF pages can be bookmarked to the active saved session, retaining
  exact document SHA-256 and page. Stale/changed references fail closed.
  Legacy-preview PDFs do not yet support bookmarks.
- Sessions and system choices are private per car on this phone, separate from
  Garage/Ring publication. No automatic expiry, deletion or eviction; limits
  reject new data rather than silently trimming existing sessions. Keep up to
  20 sessions per car, 100 bookmarks per session and 12,000 observation characters.
  There is no cloud sync or export in this increment.
- Garage car pages have direct Decode VIN access, still through an unsaved
  editor with explicit field review and Save car. Existing fields stay protected.
- A reproducible automated audit reconciled 1,535 source descriptions, all 51
  currently detected table pages in row order, and 2,143 heading links against
  SHA-bound cached text. **Manual applicability/procedure audit is incomplete**;
  288 table rows still lack matched headings. This is not visual PDF review or
  proof all tables/conditions were discovered. See `docs/MANUAL_AUDIT_REPORT.json`.
- Six additional emulator tests cover this increment (46 required total), along
  with session/system unit tests and the existing privacy/upgrade gates. No
  manual PDFs, pack identities, source rows or backend schema are changed.

# v0.38.0 — choose the engine in Model packs

- Model packs → Holden → VT / VX / VY → choose naturally aspirated V6,
  supercharged V6 or Gen III V8. VT also separates the original non-Gen III V8.
  The choice is saved privately per Garage car and model, not inferred from
  scanner text, copied to Garage or shared.
- An installed model library is reused unchanged: no re-download, uninstall,
  storage clearing or backend migration. Choosing an engine in an installed
  library explicitly selects that model as the active reference.
- Code descriptions, register/table browsing, source mentions and chapter
  browsing narrow to the selected engine family and identified shared systems.
  No other engine or outside dictionary fills gaps. Unset choices fail closed;
  unknown chapter applicability is separate and unresolved table rows are
  withheld from confirmed-family lookup. Shared chapters still require checking
  the original subsection, series, equipment and transmission.
- Results show compact manual descriptions and one main source action. Original
  contexts, audit counts, legacy V6 links and text mentions are secondary details.
  Unreviewed repair links are not labelled as reviewed tests/diagrams. Legacy
  VX N/A source links are unavailable for supercharged/V8 selections.
- The manual audit remains **incomplete**. No PDFs or register evidence are
  removed; this is reference-family filtering, not validation of every row or
  a claim of complete diagnostic coverage. Existing privacy/signature/upgrade
  gates remain, with five additional engine-flow emulator tests (40 total).

# v0.37.0 — manual-only DTC register; audit explicitly incomplete

- **Correction:** v0.36's outside/community definitions were not derived from
  the workshop manuals. That dictionary and its lookup path are removed, with
  no outside fallback when a pack or definition is missing. Code-string search
  is not a complete manual-derived DTC database.
- Descriptions now quote explicit DTC tables/headings in the selected manuals,
  retaining engine/module context, original document and exact PDF pages. For
  example VX V6 P0012 is **No revolutions per minute signal – normal when engine
  is not running**, not the unrelated outside camshaft definition. V6/V8 P0101
  entries stay separate. Numeric codes do not acquire a universal meaning.
- The extracted register currently has VT **468 source entries / 203 code or
  slot values / 22 table pages**, VX **401 / 233 / 10**, and VY **666 / 259 / 19**.
  These are candidate extraction counts, **not a complete first-to-last audit**.
  Respectively **93 / 22 / 173** table rows have no matched explicit heading.
  Context, omitted/grouped entries and procedure cross-references still need
  review. Table slots marked Not Used remain Not Used.
- Browse the register first/previous/next/last, or open a detected source table
  and its rows in source order. Every extracted row links to its table and/or
  heading pages. VX V6's 39-row table and 24-row continuation are both included.
  An extracted heading is not a reviewed procedure or complete repair path.
  Repeated code rows retain their original row order. VY ABS/TCS code 73's two
  source descriptions remain separate with engine/procedure mapping unresolved;
  no procedure link is guessed from the code number alone.
- Existing whole-library text matches remain a **secondary mentions search**,
  not a definition source. Existing reviewed VX NA V6 links remain separate.
  No manual entry is invented for P0300; missing text does not prove invalidity,
  absence of a fault, or absence of relevant diagnosis in the original manuals.
- No manual re-download, backend migration, uninstall or storage clearing is
  required. Existing private data and pack selection remain unchanged. Only
  short DTC headings/descriptions and factual source links are bundled; full
  workshop PDFs, full extracted text, tokens and private locations stay out.
  Seven lookup emulator tests (two new) supplement all prior release gates.
  See [scope, audit gaps and rebuild instructions](docs/CODE_LOOKUP.md).

## v0.36.0 — superseded lookup approach

The outside P0/P2 dictionary in that release was not an acceptable substitute for
the supplied manuals. v0.37 removes it. Earlier claims of complete manual-backed
coverage are withdrawn; whole-library code-string indexing establishes only
text matches, not an audited DTC inventory.

# v0.35.0 — offline Garage VIN review/autofill

- Garage → add/edit car → **Decode VIN · review before autofill**. Verified VT/VX
  and domestic VY sedan/wagon tables suggest make/model, model year, factory
  engine and Berlina/Calais where supported. Exact K-family trim stays unknown;
  V8, supercharged or restraint codes do not prove S/SS/Executive badges.
- Optional full build-plate MODEL checks the series/body/luxury family against
  the VIN. Unverified pack suffixes do not resolve trim. Conflicts or unsupported
  inputs offer no apply action. VB–VL/VN–VS/VU/VZ/VE/VF/ZB decoding is not added.
- Review each field. Existing entries are unchecked by default. Apply changes
  only the unsaved editor draft; Save car is still required. Cancel changes
  nothing. No backend, storage format, reference-pack or automatic share changes.
- Lookup is entirely offline. A later explicit Ring share/update may include
  the ordinary Garage VIN/details, under the existing confirmation flow.
- See [source scope, exclusions and phone checks](docs/VIN_DECODER.md). Existing
  release gates remain; three additional emulator tests are required. No
  uninstall, storage clearing, SQL migration or main-channel promotion.

# v0.34.0 — choose the active source pack; visible download/install progress

- The highlighted legacy installation block is replaced by an **Active pack**
  dropdown containing installed packs, not Garage cars or server download offers.
  Selection persists separately from Garage/private vehicle details. No stale or
  missing selection silently chooses the first pack, VX, or a different brand.
- Codes and source pages use only the selected pack's capabilities. Current full
  VX can reuse eight exactly matching diagnostic-preview PDFs by SHA-256, byte
  size and page count. The ninth legacy VT transmission reference is not in the
  full VX library and is not borrowed from another installed pack. It requires
  explicitly selecting the separately installed legacy preview.
- VT/VY have reference chapters but no implemented code map. No VX definitions
  are shown as their codes. Choosing a pack does not confirm applicability to a
  Garage car: source browsing carries the vehicle/engine warnings, and Series II
  wiring remains conditional. Incomplete details no longer force a download or
  block explicitly selected reference-index browsing.
- The selection resolver accepts any number of distinct installed identities;
  there is no one-pack-per-brand rule. Actual installable content remains the
  existing VT/VX/VY packs and legacy preview. Ford/Toyota are still Coming soon.
  System-data checking is **not implemented**; no checker results are fabricated.
- Inline progress shows access check, transferred MB/percent, ZIP checksum,
  verified PDF count and activation as different stages. Import cancellation is
  checked inside the extraction loop. Installed packs are labelled and repeat
  downloads warn that they cannot change code coverage or vehicle applicability.
- Existing stored packs, private notes, Garage data, archive pins and release
  gates are preserved. No uninstall/reset, secret changes or automatic deletion.
  Added unit/device tests cover selection persistence, many-pack selection,
  cross-pack isolation, exact mapping, progress and cancellation. Passing CI does
  not establish real-phone lifecycle or live-network behavior.

# v0.33.0 — manufacturer-first Model packs

- The entry is simply **Model packs** → manufacturer → model. Holden has the
  separate VT/VX/VY reference libraries and VS Coming soon. Ford and Toyota are
  marked Coming soon and cannot open or inherit Holden packs.
- Original chapter/wiring groups, private pack identities, offline installations,
  Garage data and the legacy reviewed VX diagnostic preview are unchanged.
- Failed downloads show a persistent dialog rather than only a toast. The exact
  disabled-delivery response identifies a server setting; the app never bypasses
  it. In the deployed Supabase function secrets, `PACK_DOWNLOADS_ENABLED` must be
  exactly lowercase `true` (no quotes or `NAME=` prefix). Changing the app alone
  cannot enable server delivery. Keep GitHub credentials server-only.
- Adds manufacturer-routing unit/device coverage; retains all existing release
  gates and stall diagnostics. Live backend and phone downloads remain separately
  verifiable behavior, not inferred from a passing build.

# v0.32.0 — private model downloads for RallyRun sharing accounts

User-confirmed, per-model downloads through the existing confirmed-email
Ring sharing account. Completing Ring setup is approval for VT/VX/VY; no
separate owner-managed pack grants are required. Repository credentials
stay server-side. App-pinned ZIP checksums and the existing per-PDF allowlist must
both pass before a model is activated. No VIN, Garage details or reports are sent.
Offline imports/browsing remain; VS remains Coming soon. Downloads and Android
update installation always require the user's explicit action.

**Backend setup:** apply both new migrations in order; deployments that already
applied `202612210001` need only `202612210002_shed_ring_account_access.sql`.
Deploy the Edge Function with server-only secrets and enable the delivery switch
deliberately. Never rerun old Ring migrations or reset data. This source is not
evidence that the live backend has been updated. See
[`supabase/PRIVATE_PACK_DELIVERY.md`](supabase/PRIVATE_PACK_DELIVERY.md) for setup,
security boundaries, staging-storage costs, revocation limits and rollout gates.
Existing ZIPs and failed staging files are not automatically removed.

# v0.31.0 — separate Holden model reference packs

- **VT**, **VX**, and **VY** each have their own model pack, original-source chapter
  index, isolated installation slot, and local static PDF reader. **VS: Coming soon**.
- Source references: VT 286 PDFs, VX 463 PDFs, VY 678 PDFs. These counts do not
  certify completeness or applicability to every engine, body, trim or calibration.
  Combined-model and variant-specific source folders remain explicitly labelled.
- Model matching uses private Garage supplements locally. No VIN is required or
  sent to a service. A conflicting model/series is never guessed. Browsing another
  model requires an explicit reference-only warning.
- These larger model reference packs are separate from the original nine-PDF VX
  diagnostic preview. Reviewed VX code links are not reused as VT/VY/VS diagnoses.
  Model-specific guided code maps beyond that preview are coming soon.
- Full model imports are streamed, require the exact app-indexed original PDFs,
  check byte lengths/SHA-256, cap documents and expanded size, and activate only
  after complete verification. Existing packs and Garage data are not deleted.
- **Private automatic downloads are not connected yet.** This build imports model
  ZIPs supplied privately by the owner. No token, PDFs, private source-artifact path,
  or working private download URL is bundled in this public repository or APK.
  The private GitHub destination must be verified before any manual upload; an
  authenticated delivery backend is still required for access by ordinary app users.
- No automatic release or updater promotion from the feature branch. Validate the
  build in CI and on a parked physical phone before wider use. Do not uninstall or
  clear storage to upgrade RallyRun Next.

# RallyRun — Android prototype

## Version 0.30 integration preview — Sh!tbox Shed

Feature branch based on the current v0.29 debug app, not the older main branch.
Adds **Sh!tbox Shed** beside Profile/Friends/Settings and inside the existing Garage.
Uses the SAME Garage car IDs, application ID, signing pipeline and local stores.
Do not uninstall or clear storage. No production promotion or automatic publishing
is enabled for this feature branch; CI produces a test APK after its existing gates.

- On first use after updating, existing Garage owners get an optional, skippable
  setup prompt while no trip/walk is active or pending. No VIN is required.
- Diagnostic supplements, optional VIN and observations live in a new, app-private
  local store keyed by the existing car ID. They never alter Garage fields or enter
  social publication models, previews, account requests or backend records. The
  existing dedicated Garage VIN/registration fields remain excluded from sharing.
  This is not general redaction: identifiers pasted into a shared story/mods field
  can still be shared through the user's explicit existing publication flow.
- Conservative source-family suggestion for explicitly identified VX naturally
  aspirated V6s. Build/series, engine, calibration and transmission still need
  checking. Unsupported or incomplete vehicles are not silently treated as VX.
  Users can explicitly select the installed pack as **unverified reference only**.
- Import the separately supplied ~9 MB private Holden pack ZIP through Android's
  document picker. Nine exact original PDFs are size/SHA-256 checked before the
  pack becomes active. No workshop PDFs, personal reports, credentials or downloaded
  manuals are in this public repository or APK. The pack must currently be obtained
  manually; no automatic licensed-manual fetching/VIN service is implemented.
- 61 V6 powertrain code sections indexed by their factory headings, including
  P0101 (PDF pages 105–107). Seven codes have reviewed service links. Other sections
  are labelled automatically indexed, not reviewed repair recommendations. Unknown
  codes produce a coverage explanation, not a false “no fault” result.
- Original PDF page images with pinch/pan and zoom buttons, source chapter/page
  selection, OBD starting sequence, no-code functional references and private notes.
  PDF embedded scripts/actions are never executed. Series II-specific mapped wiring
  appears only for a confirmed candidate Series II car; explicit source browsing
  retains a Series II warning and is not an applicability assertion.
- Input is manual code entry or UTF-8 text-report import (1 MiB). Android PDF report
  extraction, CTV decoding, live-reading assessment, scanner connectivity, automatic
  Yes/No branch selection and complete ABS/body/other-vehicle coverage are NOT added.
  No new network calls/permissions, paid services, AI model calls or backend changes.
  Failed pack imports never activate incomplete/changed files; partial staging files
  remain private and inactive rather than deleting user files or prior packs.

Parked handset acceptance: update over Next, confirm existing Garage/trips/music,
skip setup, add private VIN without changing the existing publication preview,
import the pack, open P0101 diagrams/tests, check zoom/page navigation, switch cars,
verify unknown/unsupported handling, then test offline. Automated tests are not
certification of diagnosis, applicability or real-phone layout/upgrade behavior.

## Version 0.29 debug — managed updates and old-installer cleanup

- **Future in-app downloads:** Check for updates → Download update stores one
  verified installer per release in this app's private `updates/` folder instead
  of browser Downloads. Download size is capped at 128 MiB; HTTPS hosts/redirects
  are restricted. SHA-256, package, version and signing identity must match before
  offering Android's installer. Android still asks before installation; Android
  8+ may first require allowing installs from RallyRun Next. After allowing it,
  check updates again: the verified private copy is reused, not downloaded again.
- On app launch, remove only older RallyRun Next APKs in that private folder,
  checked against the **actually installed version code and signer**, not the
  latest offered/downloaded version. Current/newer, corrupt, unknown and unrelated
  files stay. Canceling an install does not trigger removal of the current APK.
  Disable **Remove older managed APKs after updates** in Settings if desired.
- **Existing browser downloads:** Settings → **Clean old APK downloads** → select
  APKs using Android's file picker (up to 40) → review the verified older copies
  → explicitly confirm permanent deletion. Names alone are insufficient: the
  package, signer and actual version must match the older-Next policy. Selected
  files are rechecked before deletion; changed, current/newer, unrelated or
  undeletable documents stay. Unreadable files are not guessed at. No uploads,
  Downloads-folder scan, broad storage permission or persistent folder access.
- This version must still be downloaded using the previous updater/browser.
  Existing browser copies cannot be silently cleaned; the picker is required.
  Keep the installed app: APK cleanup does not uninstall it or change trip data.
- Twelve new unit tests cover cleanup eligibility, real isolated fixture removal,
  idempotence, corrupt files, current/newer retention and symlink isolation. Two
  added emulator tests cover real signed APK identity and FileProvider scope;
  all 18 emulator tests are required before release. Real-phone picker/install
  permission and cancellation flows still need handset checks.
- No backend/SQL, GPS maths, trip-format or main-branch change. This is still a
  test-signed debug distribution, not a Google Play release.

## Version 0.28 debug — unclutter the map while recording a drive

- Starting either a planned drive or **Just drive** hides branding, search,
  destination details, Plan/Replay and Profile/Friends/Settings until the drive
  ends. The route and destination stay intact for when you are parked again.
- A compact footer retains **End trip** (distance/time), **Re-centre**, **Follow**
  and **Music**. Live guidance, speed and relevant road warnings remain; the top
  card disappears entirely when it has nothing relevant to show.
- Map padding follows the visible panels, including an entirely hidden top card,
  without reintroducing the MapLibre layout feedback loop.
- Two additional emulator tests gate the release: portrait and short landscape
  windows, reachable controls, usable map space and restoration of parked UI.
  Existing summary, friend-card and video tests stay required (16 total).
- Install over RallyRun Next without uninstalling or clearing storage. No new
  SQL migration, recording maths, trip format or permissions change.

## Version 0.27 debug — clearer friend cards and three-dot options

- Each friend/request has its own bordered card with spacing between entries.
  Accepted friends have a tappable name/status area to open their shared profile.
  Names wrap with the phone's font size rather than crowding a fixed-width button.
- Remove and Block are in an accessible, 48dp three-dot menu inside each card.
  The same menu is available inside an accepted friend's profile card. Both actions
  still require confirmation; opening a menu changes nothing. Incoming requests
  retain a separate Accept action; blocked entries have no management menu.
- No backend, SQL, access-policy, friend-data or local-recording changes. Includes
  the v0.26 summary layout fix. Two additional emulator UI tests are release gates
  alongside all previous tests and signing/upgrade checks. Handset testing remains
  required. Install over RallyRun Next without uninstalling or clearing storage.

## Version 0.26 debug — responsive walking and trip summaries

- Active/recovered walks and finished trip/walk summaries share a window-bounded
  dialog. Long text scrolls separately from Save/End and secondary actions. Width
  follows the current window (capped on tablets); height respects system bars,
  cutouts and keyboard insets. Font scaling and live window resizing are preserved,
  not worked around by shrinking text. On unusually short windows the action area
  can scroll too. Accuracy/privacy explanations remain available in the body.
- Finished summaries have **Later**. This leaves the pending outing on this phone,
  returns to the map and suppresses automatic review for that activity session.
  Use **Review finished trip** or Profile → Trips to return. A new launch can still
  reopen a pending save decision; this is recovery, not a lost trip or new recording.
  Save and Don't save retain their existing explicit actions and failure handling.
- Six Android emulator tests cover small/landscape/large-font/tablet windows,
  resizing one open dialog, and Later retaining pending data with manual review.
  The six video-privacy tests, JVM tests, permission checks and prior-update signing
  compatibility remain required. Real Samsung/OEM screen and font settings still
  need handset testing. Update over the installed Next app; do not uninstall.
- No trip/walk schema, GPS maths, sensor/service, cloud policy, SQL or main changes.

## Version 0.24 debug — Get steppin’: background walks and hardware steps

- **Get steppin’** beside Just drive starts a separate walking recorder after
  confirmation and Android permissions. A location foreground service, ongoing
  notification and partial wake lock keep a walk recording when the screen is
  off or another app is open. Driving retains its foreground-only behavior.
- Walks record GPS distance, elapsed time (including stops), average/peak GPS
  speed and session step-counter deltas when the phone supports that sensor.
  Precise location is required; physical activity and notification permissions
  are requested where applicable. Without the step sensor/permission, GPS stats
  still work and steps are unavailable, not fabricated from distance. Denied
  notifications can hide the normal drawer controls; end from the app instead.
- End using **End & keep summary** in the notification, or **Walk → End &
  review** in the app. Review, Save to Trips / Don't save, editing, opt-in
  sharing and confirmed deletion use existing flows. Walks are labelled and
  do not ask for a car. Existing trips decode as drives; no history is reset.
- Active walking checkpoints live separately from drive runtime. Ending walks
  uses a verified, idempotent handoff into pending review; a drive or unrelated
  pending summary cannot be overwritten. Only one recording may start at once.
- A restarted service resumes saved totals with a new GPS/step baseline. Missing
  interruption time, distance and steps are not invented. Force-stop, reboot,
  permission revocation, battery restrictions and OS/OEM policy can interrupt
  any recorder. Reopen and use Recover walk to resume or end the saved portion.
  Checkpoints are normally about 10 seconds apart; the latest unsaved portion
  can be lost after a hard kill. No boot auto-start, GPS track or automatic upload.
- Background recording uses more battery. GPS drift filtering/short turns can
  undercount walking distance; step counters are estimates and may be partial
  after interruptions. Routing remains car-only, not hiking navigation.
- Device acceptance required: start with allowed/denied optional permissions,
  walk at least 10 minutes with screen locked and another app open, check time,
  GPS distance and steps, end from notification, reopen/save, restart/recovery,
  denied precise permission, GPS off and a phone with no step-counter sensor.
  Unit/static checks do not certify real-device background continuity.
- No SQL, uninstall, main branch or Auth/email changes.

## Version 0.23 debug — destination typing stays visible

- The map's bottom action card is removed from layout while the keyboard is
  visible, so it cannot rise over the destination field on resized screens.
  It returns on keyboard dismissal, including Android Back while focus remains.
  Actual IME visibility is used on Android 11+; older Android uses the visible
  window frame. Search text is not cleared by keyboard visibility changes.
- Modern system-bar padding is kept separate from IME insets. Map overlay
  padding updates when the action card hides/returns or the root resizes;
  replay's intentionally hidden panel state remains respected.
- Walking: Just drive has no minimum driving speed. GPS distance and foreground
  elapsed time can record walks, but this is not a background/pocket fitness
  tracker. Locking/backgrounding pauses recording and excludes that interval.
  Stops count in foreground time. GPS gaps, poor accuracy, short turns and the
  drift filter can undercount walking distance. Routing is still car-only.
  Added idealized walking simulations; these do not certify field accuracy.
- No recording algorithm, local data, schema, main or email-setting changes.
  Keyboard open/close, search submit, orientation, music-row and large-font
  layouts still need device checks, including the reported handset.

## Version 0.22 debug — a way out for Trips and Garage

- Stopping sharing removes a trip or car from your own shared collection and
  its counts as well as stopping friends' authorized access. Existing hidden
  entries are filtered out automatically; local originals remain available.
- **Trips → open trip → Delete trip…** and **Profile → Garage → open car →
  Delete car…** use the same confirmation with Cancel, Delete from phone, and
  Stop sharing & delete. No deletion happens merely by opening a page/dialog.
- Delete from phone is permanently local-only and works offline; it does not
  claim to stop cloud sharing. The combined action requires the Friends account
  that shared the item, stops and verifies sharing for that exact owner/kind/
  source ID, then deletes the local entry. Failed cloud verification keeps the
  local entry for retry. If the later local write fails, sharing remains stopped
  and local deletion can be retried. Other accounts/devices and downloaded
  copies cannot be recalled. Hidden cloud records/files are retained, not erased.
- Original photos/videos are never deleted. Other trips/cars, the profile,
  pending and active trips are preserved. Deleting a garage entry does not edit
  the recorded car text in old trips. Local commits retain disk-failure rollback.
- No SQL, uninstall, main-branch or Auth/email changes. Confirm/cancel, offline
  failure/retry, app restart and two-phone sharing still require device checks.

## Version 0.21 debug — a friend's name opens their actual shared profile

- Accepted friend rows show their name. Tapping it opens a profile header with
  the shared name, circular avatar, banner and nonempty tagline/location/bio,
  followed by **Garage** and **Trips** buttons side by side. There is no separate
  redundant Profile collection button or profile-card list to click through.
- The header reads the existing explicitly shared profile snapshot and private
  authorized image references. Missing photos have neutral placeholders; when
  no profile is shared the Ring nickname still appears and Garage/Trips remain
  usable. Private local data is not automatically published or inferred.
- Owners use **Friends → My shared collection → Share my profile with friends**
  once, review the existing full-profile/photo confirmation, and publish. The
  same page then offers Update my profile / Stop sharing my profile. Existing
  shared profiles appear inline without republishing; old plain-text profiles
  retain their bio and can be updated to add images. Use Update after edits.
- Hidden profiles cannot render for friends. Image references must match the
  profile post, owner, shared metadata and JPEG type. Reads remain authenticated
  and subject to the existing server RLS; nothing becomes public.
- No SQL, local-store, Auth/SMTP or main changes. The v0.20 direct-update fix is
  retained. Automated model/privacy tests and APK upgrade checks do not replace
  real two-phone visual checks, especially landscape and long profile text.

## Version 0.20 debug — refresh before offering an update

- Both the map update banner and **Settings → Check for updates now** perform a
  fresh, cache-bypassed release check before opening an offer. Previously the
  banner could reopen its saved offer without discovering a newer release.
- Compare all complete debug releases in the newest 40 GitHub feed entries by
  their verified compatible `version_code`, not just the first four manifests
  or GitHub's ordering. A compatible old install can skip intermediate versions.
  Startup checks remain throttled for 15 minutes; a manual check ignores that.
- Failed checks do not open a previously cached download or record a successful
  check. Incomplete/draft/stable releases remain ineligible. Android still asks
  before installation; package/signer/minimum-Android checks remain mandatory.
- No SQL or authentication/email-setting changes. A genuine shared signup/email
  counter is **not implemented**: Supabase's public Auth API does not supply
  remaining-email allowance/reset statistics. Never substitute a per-phone
  guess. See `supabase/README.md` for the sender/counter prerequisites.
- The former 16 → 17 → 18 sequence cannot be retrospectively attributed to one
  cause without phone check times. Releases were published separately and the
  old banner could retain an earlier offer; no sequential-upgrade requirement
  exists in the update policy. Use this debug APK directly if an older updater
  still presents a stale download. Keep the app installed and its storage intact.

## Version 0.19 debug — full shared cards, Trips and Garage collections

- **Friends → friend → Trips / Garage / Profile** is a collection menu, not a
  mixed wall of shared text. Each collection has cover-first cards and an Open
  button for its read-only detail page. Twelve cards per page bound image memory.
- Trips retain the local title, cover, date/time, selected car, exact recorded
  duration/distance, average/peak speed, notes and recording-quality details.
  Garage retains cover and the displayed field values (including VIN and
  registration if entered), notes and supported linked memories. Profile keeps
  its displayed text, banner and avatar. The share confirmation warns about the
  newly included identifiers, dates, speeds and media. No raw GPS route geometry
  or local content URIs are sent. Formatting uses the viewer's unit preference.
- **Share full card** previews the details/cover, then prepares all linked
  photos/MP4s together. Owners no longer have to publish text and attach the
  cover separately. Unsupported/missing links, >8 unique files or >20,000
  characters of final structured body fail explicitly; no silent truncation or
  missing-photo success. Source photos <=32 MiB are sampled and re-encoded
  without EXIF to <=6 MiB. MP4s now pass through MediaExtractor/MediaMuxer into
  a fresh audio/video-only container without re-encoding: source container GPS,
  device, descriptive and recording-date tags are not copied; output container
  creation/modification timestamps and generated names are cleared. Rotation is
  preserved. Extra data/subtitle tracks are omitted. Both source and prepared
  MP4 must still fit 6 MiB. Originals/files/stores are unchanged.
- **Friends → My shared collection → Update shared cards from this phone**
  refreshes only currently shared items, after confirmation. This brings old
  text copies up to the new format. Local-only and hidden items are not added.
  A source missing on this phone stops preparation instead of replacing it with
  an empty card. No auto-sync: use Update after local edits. Both viewing phones
  need v0.19+; old APKs may show structured JSON instead of a rich card.
- Existing immutable media with the same bytes/MIME are verified and reused.
  Uploads start hidden; new items stay hidden until media have been uploaded and
  read back. Once the card is published, previous unreferenced attachments are
  hidden (not deleted). Text/metadata/Storage requests are **not one database
  transaction**; network interruption may leave hidden slots or an earlier
  completed update. Refresh after an error. Old/hidden slots still count toward
  eight and consume quota; permanent cleanup is not implemented. Replacing a
  cover repeatedly can eventually fill slots, at which point updating fails.
- Thumbnails use authenticated private downloads with fresh metadata/RLS and
  digest/size verification, bounded in-memory decoding and no public links or
  disk cache. Backgrounding closes the screen/player. Already-viewed copies
  cannot be recalled. Test two accounts and real image/video/layout behavior
  before treating this as device-certified.
- **No new SQL, auth/email changes, founder reassignment or main promotion.**
  Keep the v0.17/v0.18 backend and alias. Install over Next using its debug updater.
  Earlier feature descriptions below document their original versions; v0.19
  replaces the text-only/individually-attached sharing UI described there.

## Version 0.18 debug — password recovery and clearer database setup

- **Forgot password?** is available on the sign-in screen and under **Profile →
  Ring setup**, including while signed in. Request one reset email, long-press
  and copy its **original** reset link (do not open it), paste/verify it in the
  app, then choose and confirm a new password. The current localhost redirect
  does not need to change. No SMTP, domain, auth/email settings or paid services
  are changed. Built-in email limits/delivery restrictions still apply.
- Only HTTPS recovery links from this app's Supabase project are accepted;
  pasted URLs are never opened/followed. Signup links, other projects, duplicate
  tokens and browser landing URLs are rejected. The token hash is exchanged
  with Supabase; account email must match. Passwords/links are not logged or
  stored. The recovery session stays in memory until password update succeeds,
  then normal encrypted sign-in storage is used. Closing/backgrounding the
  screen may require a fresh email; used/expired/scanner-consumed links fail.
- Recovery verification and password updates must be tested on a real account
  and device. Pure parser/validation unit tests do not certify email delivery,
  provider settings or the complete remote recovery flow. No live recovery
  email is sent automatically by CI or by publishing an update.
- Account/Friends screens show their installed version. Missing Friends/media
  schema now explains that the **complete migration** must run before the
  founder assignment. Releases include **friends-media-upgrade.sql**, identical
  to the v0.17 migration. If already successfully installed, do not rerun it.
  The APK, CI and this revision do not modify the hosted database.
- Install over RallyRun Next through the debug updater; never uninstall/clear
  storage. Main and existing regular releases are unchanged.

## Version 0.17 debug — Friends, founder invite alias and private media

- **Friends** is now a top-level map button beside Profile and Settings, on a
  separate navigation row so labels do not get squeezed on narrow phones.
  It lists accepted friends and pending requests. Tap one friend to see only
  that person's shared items. **My shared items** manages your own publications.
- **Profile → Ring setup** retains account/sign-in, nickname and invite-code
  setup. The administrator can assign reserved alias **1** to one existing
  account; its UUID code still works. The APK cannot claim/reassign this alias.
- Explicit attachment sharing: first publish a profile/car/trip text snapshot,
  then choose one of that item's locally linked photos or MP4s, preview it and
  confirm **Share → Upload & share**. Nothing auto-uploads or auto-syncs. Only
  supported local content links are offered; original filenames/URIs are not
  uploaded as metadata. Eight attachment slots per item, including hidden or
  interrupted ones; source/prepared files must each be <=6 MiB. No resumable
  upload or large-video support in this preview.
- Photos are bounded to 2048-pixel decode samples, orientation-adjusted and
  re-encoded to JPEG without EXIF metadata. MP4s are losslessly remuxed from an
  allowlist of H.264/H.265 video and optional AAC audio, with source container
  tags omitted and output timestamps cleared. Faces, plates, voices, burned-in
  dates and information embedded in encoded streams remain; this is not content
  anonymization. Unsupported/encrypted/corrupt/oversized clips fail closed, never
  upload unchanged. Temporary muxer files are app-private and cleaned in a
  finally block; process termination can leave cache files until cache cleanup.
  Existing cloud files/downloaded copies are not scrubbed retroactively. No
  compression, duration limit, expiry, new SQL or storage-limit change. A warning
  requires explicit confirmation. Animated photos become a still JPEG.
- Media uses the private `ring-media` bucket and JWT-authorized downloads, not
  public/signed URLs. Owner/friend/post/attachment access is checked on new
  downloads. Removing/blocking a friend or hiding an item revokes future
  authorized reads, not already downloaded/in-memory copies. Previews are
  memory-only; video is tap-to-play, and Friends dialogs/playback close on
  backgrounding. Friends cannot open during a recorded/pending trip.
- **Apply the new additive backend migration first** (see supabase/README.md).
  The app remains usable for text if it is missing, but alias/media features
  require it. No auth/email settings are changed; no administrator key ships.
  Uploads and downloads consume your Supabase storage/bandwidth quotas. Private
  hidden/orphan files are retained; permanent cloud cleanup is not implemented.
- Debug publication now also waits for **same-commit SQL permission checks**.
  Main and its v0.16 release remain unchanged. Update only through this debug
  feed until the owner explicitly requests another main promotion.

Automated SQL fixtures test aliases, spoofing, strangers, pending/accepted and
transitive access, hidden parents/media, removal/block and storage boundaries.
They do not replace real Storage HTTP, photo conversion, video-codec, lifecycle,
network interruption or two-phone tests. Device testing remains required.

## Version 0.16 debug — startup update checks

The map checks this public repository's **published debug releases**, in the
background on startup (15-minute cache/throttle). A newer matching package,
current signing certificate and supported Android version produces a non-modal
banner, hidden during recorded/pending trips. It never forces an install or
blocks offline use. Settings includes a force-check button and automatic-check
switch. GitHub sees update-request network metadata, never account tokens,
profiles, Garage, Trips or GPS. The first install of v0.16 still needs a manual
download; older versions cannot check retroactively.

Only `debug-vX.Y.Z` prereleases with complete `update.json` and APK assets count.
CI publishes them only after tests/signature/upgrade checks and artifact upload
succeed. It refuses to overwrite an existing release and never promotes main.
Future debug revisions must bump both versionCode and versionName. The client
scans up to 40 recent releases / four complete debug candidates. Failed checks
are silent automatically; Settings can retry. Android remains responsible for
actual APK signature/package/installation checks. The app displays the expected
SHA-256 but does **not** download/hash an APK or silently install it.

Choose **Later** or **Skip this version**; a future higher version is still
eligible. Downloads use only this repository's exact GitHub APK URL. The updater
uses no GitHub credential and cannot access private builds. The same Next app ID,
signing identity and local stores are retained; CI now also checks upgrade
compatibility against v0.15/debug23. Do not uninstall or clear storage to update.

Email confirmation still redirects to the Supabase project's configured Site URL.
If that is localhost, confirmation can succeed before the browser shows a failed
redirect. Return to the app and sign in. Do not share the full redirect URL: it can
contain auth tokens. A hosted confirmation landing page/deep link is not added by
this revision, and no Supabase settings/migrations are changed.

## Version 0.15 debug — My Ring text-sharing preview

Debug branch only; `main` and its release are unchanged. Optional email accounts,
private invite-code requests, mutual acceptance, remove/block and explicit
preview-before-publish text snapshots. Existing local stores, package ID and
signing identity are unchanged. No automatic sync and no photo/video uploads.
Dedicated VIN/registration fields, GPS tracks, speed and media URIs are excluded.
Each accepted direct connection can read all currently shared items; there is
no transitive access. This is not a public-release-ready social feature.

**Backend setup is required:** see [supabase/README.md](supabase/README.md) for the
additive SQL migration, permission tests, known limitations and parked phone
checks. The APK never applies database migrations or includes administrator keys.

Map-first driving companion. Source namespace `com.krabz.rallyrun`, Android 6/API 23+.
Version 0.14 debug installs as **RallyRun Next**, app ID `com.krabz.rallyrun.next`,
alongside RallyRun Preview/debug5 without removing it or its data. This separate
install is an explicit signing migration: CI proved the persistent repository key
does not match debug4/debug5. Their private signing identities are not available
for making an in-place update. Existing preferences/notes are not auto-migrated.

## Install
Main snapshots are available as APKs under **GitHub → Releases**. They still use
the persistent test signing identity (preview, not Google Play production).
Open **Actions → Build Android APK → latest successful run → Artifacts** while
signed into GitHub. Download and extract `RallyRun-debug-…`, then install
`app-debug.apk` on Android. Grant installation permission only to a trusted file
manager and disable it afterward. No paid developer account is needed.

This is a DEBUG build, not a production release. The repository's
`ANDROID_DEBUG_KEYSTORE_BASE64` Actions secret supplies a consistent test signing
identity for preview builds. Never commit or publish that key. If building a fork,
configure your own key; otherwise clean CI runners may sign incompatible updates.
CI now fails if that key is absent and selects its path explicitly in Gradle.
Each build includes a `build-compatibility.txt` comparison with debug4/debug5
while their artifacts remain available. Do not uninstall an existing app just
because an update fails: preserve its notes/settings and check compatibility first.
Subsequent Next builds must retain the `.next` application ID and repository key.
CI also compares against debug7–13, the main v0.10.0 build (debug14), and debug15 and refuses to publish a known-incompatible Next
update. Version 0.12 is intended to update those versions, preserving preferences and music folders.

## Version 0.14 debug: Just drive, live planned-route cues and GPS speed bubble
- Debug only; main/published v0.13.0 stays unchanged until approved. No iOS work.
- **Just drive** is available without a destination or route preview. The same
  recorder measures real foreground GPS distance, duration, average/confirmed
  peak speed and offers the existing car prompt and Save to Trips flow. A route
  displayed on the map does not enable callouts for a Just drive session.
- **Start planned trip** uses the planned geometry and router maneuvers plus
  approximate map bends for experimental live GPS-matched cues. Requires fresh
  satellite fixes (up to 2s old for speech, accuracy <=25m), successive forward fixes,
  usable reported GPS speed and unambiguous route projection. Off-route,
  ambiguity, wrong direction, jumps, GPS gaps or stale location mute speech.
  Cues too late to announce are dropped; no backlog, no automatic rerouting,
  no speed-limit guidance, 1–6 corner grades, hazards or road survey. Pause
  messages and visual cues are shown above the map. Respect signs/conditions.
- Calls are once per cue, with distance in metres/feet. Navigation audio uses
  transient ducking focus and stops on backgrounding/end/GPS suspension. Audio
  unavailable/busy is reported rather than claiming a cue was spoken. Routes
  over 25,000 vertices or 1,000km don't enable this matcher; stats still work.
- App background/lock pauses stats AND speech. In-process resume reacquires
  GPS/direction; long gaps or large progress discontinuities can require safely
  ending/replanning. The route is intentionally not persisted. After process
  death/recreation, a recovery stats summary can continue but live callouts
  cannot: end/replan while parked. Changing a planned destination/start or
  replanning is blocked during a planned session. No saved GPS point track.
- **Co-driver personality, accent & voice:** four first-pass script profiles
  (Stage professional, Road-trip mate, Calm guide, Minimal), installed-language/
  accent filtering, actual voice audition and existing rate/pitch controls.
  These change phrasing, not the underlying synthesizer. No new recordings or
  generated character packs, and no claim that pitch creates male/female voices.
  Android doesn't reliably expose gender; audition the engine's actual speakers.
  Available accents/speakers require installed engine support. Online voices
  may send cue text to that provider. Same profiles apply to replay and driving.
- **GPS speed bubble:** during trips by default, or off/always on map; left/right,
  three sizes, circle/soft square, three fonts, theme-following or custom opaque
  background/text/border hex colours. Uses the app's km/h/mph preference. Missing,
  stale (over 5s), inaccurate or unreliable GPS speed shows a dash, not a false zero.
  In-app only, hidden in replay, no overlay permission. It's an estimate, NOT
  a speed limit, compliance indicator or calibrated vehicle speedometer.
- GPS stats storage/signing/package are unchanged. Incremented versionCode 14;
  CI directly compares against main v0.13.0. New logic tests are deterministic;
  no on-road, device, lifecycle or accessibility certification is claimed.

### Parked/passenger-led phone checks before promoting
1. Fresh open: Just drive without selecting a destination; permission/GPS
   denial paths; end, choose car, save and reopen Trips. Confirm existing trips.
2. Choose a short familiar route while parked; start planned trip. Passenger
   checks the bubble, cue timing and displayed pause reasons. Do not operate
   controls while driving. Compare against signs, not assumed pace-note grades.
3. Off-route/poor GPS: speech must stop; no false rerouting. Background/lock:
   recording and speech pause, stale speed never remains frozen as live.
4. Replay never adds real stats or appears as live speed; Just drive stays silent
   even with a planned route still displayed. Ended trips never continue talking.
5. Audition installed speakers/accents and four scripts while parked; verify
   music duck/recovery, audio off, custom bubble styles and both speed units.
6. Process recreation/permissions revoked mid-session: no stale route speech;
   recovery summary preserved, replan instruction shown. Verify update over v0.13.

## Version 0.13 debug: explicit hex formats and non-wave textures
- Debug branch only (`aria/map-first`); main and its v0.12.0 release stay unchanged.
  The iOS plan is parked; this change adds no iOS or web application.
- Custom colour input now defaults to six-digit RGB or eight-digit **RRGGBBAA**.
  Choose **AARRGGBB / Android alpha first** explicitly for Android-style input.
  Eight-digit order cannot be guessed reliably: `#FF0000AA` is red in RGBA,
  but blue in ARGB. The selected interpretation is shown live before Apply.
  The saved preference is always six-digit opaque RGB; alpha is reported and
  discarded, not blended. Existing saved RGB preferences keep their values.
- `#150D15AA` → `#150D15` (near-black purple); `#5E0303AA` → `#5E0303`
  (deep red); `#FF0000AA` → `#FF0000` (red). `#692500` remains brown-orange.
  Game/paint names don't change a hex value, and flat RGB doesn't reproduce a
  glossy, metallic or colour-shifting material. Seven-digit A/F suffixes aren't
  supported. An eight-digit suffix is interpreted only in the selected format.
- Four new **static renderer styles**, not just more wave colours: **Carbon**
  crossing fibres, **Brushed** metal-style lines/sheens, **Grid** instrument
  lines, and **Prism** straight-edged facets. Eight presets: Carbon ice,
  Candy crimson carbon, Brushed titanium, Brushed copper, Night grid mint,
  Night grid violet, Wine-cut prism and Glacier prism. Settings → Appearance →
  Dashboard style → Textures & geometry. Each style also takes custom colours.
- All 12 old presets remain, for 20 total. No new permissions, animation,
  assets, remote dependencies or data migrations. Decoration uses bounded
  low-opacity geometry behind content; custom combinations still need checking
  for legibility. Automated palette checks aren't accessibility certification
  or on-device rendering tests.
- Same Next package/test signing key and increasing version code; CI includes
  a direct upgrade comparison against the main v0.12 build (debug17).

## Version 0.12: eight more wave moods
- Adds **Ocean glass**, **Northern lights**, **Amethyst drift**, **Ember glow**,
  **Rose quartz**, **Moonlight silver**, **Neon skyline** and **Solar gold** wave
  palettes under Settings → Dashboard style → More wave moods.
- Keeps Midnight wave, Purple haze wave, both existing two-tone presets, solid
  mode and all custom colour/font controls. Cards now show palette swatches and
  mark the selected exact palette. Choosing one changes only primary, secondary,
  accent and skin preferences—not font, route colour, units, media or profile data.
- These are original static console-inspired colours using the existing wave
  renderer: no added animation, downloads, branded console assets or permissions.
- The main v0.12 release also promotes the already-approved Profile/Trips/Garage
  milestone from debug15. Ongoing debug work remains on `aria/map-first`.
- Automated tests and signing/package/version checks still run. No additional
  phone test was requested for the palette additions; automated colour checks
  are not a device or accessibility certification.

## Debug milestone: Profile, Trips and Garage
- Originally introduced on debug15 (`aria/map-first`), then approved for the
  main v0.12 preview alongside the extra palettes. The old v0.10.0 release remains
  available unchanged. New experiments continue separately on the debug branch.
- Map controls now show **Profile** instead of Stats. **Trips** (renamed Stats)
  and **Garage** live inside Profile, not as duplicate map buttons. Trips retain
  their original storage, recorded measurements and editing/media behaviour;
  end-of-trip wording is now **Save to Trips**.
- Profile is a local creative canvas with optional nickname, tagline, location,
  biography, profile picture and banner behind an overlapping avatar. Empty
  descriptive fields don't appear on the presented profile. No signup or required
  identity fields. No account, public posting, backend, automatic location on the
  profile or upload. This is not yet an online social profile.
- Garage has cover-image car cards and individual car pages with linked photos
  and videos. Only populated fields appear on car pages. A name alone, a story
  alone, or even an unnamed entry is valid. A fallback **Untitled car** is a UI
  label, not a required name. Duplicate nicknames are allowed; internal IDs differ.
- Name, about/car story and mods are the simple editor. A folded optional spec
  sheet offers make, model, year, submodel/trim, colour, colour code, VIN,
  registration, engine, transmission and wheels/tyres. All are optional free
  text: no VIN-format check or required numeric year. VIN/registration aren't
  collected automatically or shared. Leaving a field blank hides it on the car
  page. Clearing all descriptive fields remains valid.
- Storage limits: 200 cars; 24 unique photo/video links per car; 120-character
  nickname; 240 characters per short spec; 16,000-character car story/profile bio;
  32,000-character mods list. No automatic pruning, no delete-car feature.
- Profile photos/banners/car covers use the document picker; car memories allow
  multiple photos/videos. Persistent read grants, not copies; thumbnails use the
  existing bounded memory-only loader. Android/provider limits still apply; the
  app stops acquiring new grants at 450 total (including music/trips). Removing
  a link requires confirmation and never deletes the original file. Existing
  shared grants aren't automatically revoked. Moved/deleted originals or revoked
  access can break links. Files can be opened in installed viewers.
- Text saves before opening media selection; cancellation preserves those text
  edits. Pending picker target survives activity recreation; unsaved editor text
  isn't a saved draft. Back closes an editor without saving its unsaved text.
- Profile/garage metadata uses a separate versioned local preference store, not
  the trip-history keys. Invalid/unsupported saved data is reported and left
  untouched rather than silently replaced with a blank profile. Garage nicknames
  join previous trip-car names as optional end-of-trip suggestions; trips aren't
  automatically bound to a garage car, so renaming a car doesn't rewrite history.
- Same Next application ID/signing key: this debug build updates the current app,
  not a second side-by-side installation. Source branches are separate, app data
  is not. Phone appearance, picker providers and lifecycle still need device testing.

## What works in this milestone
- **Your roadbook** redesign of Stats, inspired by a game-history profile rather
  than a plain measurements list: cover-image drive cards, name, date, car, duration,
  distance and average/peak speeds; a garage-style total-drives/distance/seat-time
  header; and a horizontal recent-memories strip. Uses the app's theme/colours/fonts,
  original RallyRun styling, not Xbox assets. Cards open a drive's details and story.
  End trip asks **What car were you in?** with suggestions from previous entries
  or Skip, followed by the existing Save to Trips / Don't save choice.
  - Saved drives can be renamed, assigned a car and cover image, given notes
    (up to 8,000 characters), and linked to up to 12 selected photos/videos. Edits
    change presentation only: measured numbers, trip identity and date stay intact.
    Car names are free text, not a vehicle database or telemetry integration.
  - Android's document picker grants read access to chosen originals. The app saves
    their content-URI references, not copied image/video files; no capture, automatic
    media recording, uploads or public profiles. Covers are images; memories can
    be photos/videos and open in an installed viewer. Thumbnails are sampled on
    workers with an 8 MB in-memory cache, not a persistent disk cache. Video preview
    thumbnails use Android 10+; older devices show a video placeholder. File-provider
    support and permissions vary; inaccessible images show a fallback. Moved/deleted
    originals or revoked permissions can break links and require re-selection.
    Cover orientation/format display depends on device decoding. The app conservatively
    stops requesting new persistent grants at 450 total grants (including music).
    Removing a cover/memory link asks for confirmation and NEVER deletes its original;
    it does not revoke permissions potentially used by other drives/music.
  - A multi-hour drive does NOT create a growing GPS log or audio/video recording.
    Only constant-size running aggregates and a last in-memory position/speed are
    retained for calculations. There is no raw trip recording to delete afterward.
    Optional written notes/media references are the only added saved metadata.
    Earlier summary-only saves remain readable; drafts migrate without becoming
    saved Trips entries. Existing saved trip measurements are preserved.
  - This remains local-only. Future online profiles require a backend, access controls,
    privacy choices and explicit media uploads; local file links aren't public URLs.
- Trip stats: preview a route, then **Start trip · GPS stats**. **End trip** asks
  for confirmation and opens a summary: measured GPS distance, active-app duration
  including stops, average speed and a conservative filtered peak speed. Choose
  **Save to Trips** or **Don't save**. **Profile → Trips** opens saved trips,
  trip details and totals; old route-note/sharing tools remain available there.
  This is local saving, not an online post. Sharing opt-in is unrelated: no crew
  feature or backend is required. No leaderboards, personal locations or GPS tracks
  are stored/uploaded by the trip recorder. Destination name and aggregate numbers
  are stored privately on this device only.
  - Screen stays awake during recording. Background/screen-lock pauses recording
    and its timer; returning resumes with a new GPS anchor. This is NOT background
    tracking or turn-by-turn navigation. End only while parked; arrival is not
    detected automatically. Changing a preview does not reset the active trip.
  - GPS-provider fixes only: fresh within 10 s, accuracy ≤25 m. Network/replay fixes
    never count. Distance is estimated from accepted coordinates with a drift
    threshold; gaps over 15 s and implausible jumps are not joined. Missing GPS,
    coarse sampling and filtering can undercount distance/average speed. Peak speed
    needs two consecutive GPS speed readings within 10 s (the lower is used);
    available speed uncertainty must be ≤3 m/s. Missing speed is not invented.
    Average is recorded distance divided by foreground duration, including stops
    and in-app GPS gaps. It is not a moving-only average or certified measurement.
  - **Overall safety score: Not rated.** GPS alone cannot establish speed-limit
    compliance, road conditions or safe driving. No fabricated safety percentage.
  - A small recovery summary is checkpointed about every 10 s and when the app
    backgrounds, without coordinates. Relaunch recovers the trip or pending end
    summary; uncheckpointed work may be lost after an abrupt kill. Pending summaries
    stay private until the user chooses Save or Don't save; only Save adds to Trips.
    Don't save explicitly discards only that pending trip, never earlier saved trips.
    Up to 1,000 saved trips; no automatic pruning or deletion. No device testing yet.
- Full-screen MapLibre map with charcoal floating panels, lime controls, purple
  routes, pan/zoom and visible map attribution.
- Explicit address/place search using Android's Geocoder (device availability varies).
- Requests location permission on first launch. Your current location is the
  default route start; no separate start-selection step is needed. Permission
  refusal is respected on later launches. Manual start is available in Settings.
- Search or long-press to choose a destination, then Preview route.
- One-shot road-route preview with distance and estimated travel time.
- Foreground GPS location with opt-in follow mode; stop tracking in the background.
- Metric/imperial display preference, locally saved trip notes, Android share sheet.
- Full-screen, scrollable settings, with separate sections instead of nested alerts.
- Dark/light/system appearance, recoloured night map, ten accent and route colours,
  and three built-in UI font families. Preferences persist; appearance changes do
  not restart the activity or discard the currently loaded route. Map label fonts
  stay defined by the map style.
- Two-tone and original console-inspired static wave dashboard presets, independently
  editable primary/secondary colours, colour spectrum, RGB sliders and exact opaque
  `#RRGGBB` / `#FFRRGGBB` input for dashboard, accent and route colours.
- Local audio through Android's document picker (multi-select), with Media3 play/pause,
  previous/next, seeking, an on-map mini player, background music and Android media
  controls. Only selected file URIs/titles are saved locally; no library-wide storage
  permission or audio upload. The queue is restored without auto-playing on launch.
  Moved/deleted files or providers without persistent access may need reselecting.
- Add folder uses Android's folder picker and scans that folder and all subfolders
  on a separate worker. Add each music folder once; tree grants and the library are
  remembered. Rescan adds newly found tracks without deleting existing entries or
  interrupting current playback. Overlapping folder grants deduplicate by document
  identity when the provider exposes stable IDs. Limits: 10,000 tracks, 5,000 folders,
  100,000 examined entries per scan. Only granted folders are accessed. Android 11+
  may prohibit storage roots/Downloads; choose the actual music subfolder instead.
  Media codecs depend on the device. Removed files remain in the queue and may need
  to be skipped; this release does not provide library cleanup.
- Music shuffle/loop controls and reserved Android notification previous/next slots.
  Android enables these actions only when the queue/repeat mode permits skipping;
  a one-song, non-looping queue has no next song. OEM compact layouts can differ.
- Browse beside the map mini-player's Play/Pause, also available inside Music:
  alphabetical, scrollable list of the entire current music queue, search by title/
  filename (case/accent insensitive, all search words required), Clear and song counts.
  Tap any result to play that actual queue item, not its filtered position. The queue
  is not replaced/reordered and shuffle stays unchanged. Folder scans refresh an open
  list. Filtering runs on a worker; older search results are discarded. Files are not
  uploaded and no additional permissions are requested. Browse while parked.
- Route replay after a successful preview: play/pause, seek, 1×/5×/20× virtual playback,
  moving simulated marker, multi-scale gentle/broad bend cues, selectable Balanced/
  Detailed sensitivity, and routing-engine maneuver instructions. Roundabout exit
  numbers are used only when provided by the router, never guessed from geometry.
  Geometry cues are suppressed near maneuver/roundabout instructions. Far-away
  cues display as 'Road continues' rather than an imminent turn. Optional replay-only speech
  uses the device's installed TTS engine (availability/network use vary by engine).
  Speech requests transient audio focus so music can duck during instructions.
  Replay closes when the app is backgrounded and does not create GPS trip recordings.
- Co-driver voice selection from the installed Android TTS engine, preview, speech
  rate and pitch; Android voice settings link for installing/enabling more voices.
  Online/offline labels are supplied by the engine. There is no voice cloning,
  recording or bundled paid/cloud speech provider.
- Plain/Rally wording, default Rally: 'Easy left', 'Junction, turn right', and 'into'
  for nearby opposite bends. This is wording, not validated 1–6 pace-note grading.
- Explicit router maneuvers can now say 'Stay straight', 'Veer slightly left/right',
  'Stay straight at the fork', directional merges/ramps/exits, and U-turns. A road-name
  change alone does not trigger repeated straight calls. Missing/unknown directions
  are not defaulted to right. Crests, hills, dips, jumps, don't-cut and visibility/
  surface hazards are not detected: the route has no verified road-surface elevation
  or surveyed pace notes. Flat geometry cannot supply a real rally co-driver's notes.
- Supplied `download (1).jpg` is used for launcher artwork, padded to fit Android
  icon masks. Supplied `ezgif.com-gif-maker.gif` (73 frames / 5.32 seconds) is the
  animated splash, transcoded to a bundled silent H.264 video (25 fps, original
  1344×756 aspect ratio, final hold preserved). No network download or audio;
  tap to skip. It fits rather than crops/stretches. Completion opens the map;
  errors skip safely and an 8-second timeout prevents decoder hangs. Backgrounding
  pauses playback. `download (2).jpg` remains a decoder-loading fallback.
  Android 12+ may first show its system-managed app-icon splash.
- Camera notes foundation: Settings → Camera notes, or long-press the map → save
  a camera/temporary roadside-check note at that point (destination pinning remains
  another long-press option). Camera notes persist; temporary check notes stop being
  active after two hours. Amber map dots = cameras, blue = temporary checks. Expired
  notes remain stored for review/removal; removing any note requires confirmation.
- Opt-in 500 m proximity banner and separately optional short notification-volume
  chime, with a ten-minute per-point cooldown. Foreground only, never simulated
  replay positions; requires a real location fix ≤15 seconds old and accuracy ≤75 m.
  Stale/inaccurate fixes suppress warnings. Straight-line proximity is not route/
  direction matching: parallel or opposite roads can warn. Notes are unverified,
  not evidence of active enforcement. No notes/no warning does NOT mean a clear road.
- Import explicitly camera-tagged GeoJSON Point features through Android's local
  file picker. Max file 2 MB, 10,000 input features, 2,000 saved notes in total.
  Expected collection type: FeatureCollection; coordinates [longitude, latitude].
  Accepted properties: alert_type=camera/speed_camera/red_light_camera, OSM
  highway=speed_camera, or enforcement=maxspeed/traffic_signals. Optional name.
  Other geometry/unlabelled POIs are not guessed to be cameras. Same imported
  coordinates deduplicate to six decimal places; imports append, never clear the
  library. Parsing happens on a worker; labels/source remain local. No automatic
  external camera requests or location upload. Respect the source's licence.
- Optional Australia download/refresh under Camera notes queries OSM fixed-camera
  nodes (`highway=speed_camera`) through Private.coffee Overpass. Explicit consent
  only, no automatic polling or GPS/personal-note upload. The provider sees your IP.
  Two-minute retry cooldown, 6 MB response limit, 10,000-node cap; oversized results,
  HTTP/error HTML, partial-query remarks and empty results never replace the cache.
  Success stores an atomic, separate offline snapshot, not the 2,000-note personal
  library. Refresh replaces only that downloaded snapshot, never personal/imported notes.
  The screen shows download date, OSM database timestamp, node count and age warning.
  Database time does not prove individual cameras are current/active. Source data:
  © OpenStreetMap contributors, [ODbL](https://www.openstreetmap.org/copyright).
  That licence applies to the downloaded camera database, separately from app code.
  Attribution is displayed on the map whenever the snapshot is loaded.
  **The live service returned a database error during development; no national
  snapshot or actual Australian point count was obtained.** Parser/failure tests
  do not establish a successful live download. This is an unverified on-demand
  downloader, not a claim of populated, complete Australia-wide coverage.
  It does not include separate enforcement relations/average-speed zones or an
  authoritative red-light-camera register. Downloads/refreshes should be made parked.
- This release ships NO bundled camera dataset, live police/community feed, radar/laser
  sensing, background camera alerts or route-matched camera coverage. A phone does
  not detect enforcement radar/laser by itself. Follow applicable warning-device laws.

**Not yet implemented:** live turn-by-turn navigation, live corner callouts, rerouting,
offline regions, background tracking, accounts/private crews, cloud sync or track
timing. Route preview is not live navigation and must not be treated as such.
Set routes while parked. Map geometry is not evidence of a safe cornering speed.
Replay cues use heading changes over fixed-distance samples, not a road survey.
They can include junctions, miss bends or merge adjacent bends; they do not classify
safe speed, visibility, road width, traction, corner severity or traffic conditions.
Virtual replay speed is arbitrary, not suggested driving speed. This milestone
lets us inspect and test geometry before implementing any live guidance.

## Quick test checklist
1. Install **RallyRun Next** alongside Preview. Confirm Preview remains available;
   Next starts with its own settings. Do not uninstall Preview to install Next.
2. Open Settings while the search keyboard is visible: keyboard should close.
3. Try light/dark/system, accent colour, route colour, and each font; return to map.
4. Preview a short route, open Settings, change appearance: route should remain.
5. Tap Replay route; play, pause, seek, and change playback multiplier, then close.
6. Optionally enable replay speech in Settings; availability depends on installed TTS.
7. Background during replay: playback/audio should stop. No live navigation is provided.
8. While parked, tap Music, add local MP3s, play/pause/skip/seek and lock the screen.
   Music should continue; unplugging wired headphones should pause playback. Check
   Bluetooth/media controls and audio ducking during spoken replay on the device.
9. Try each dashboard preset and exact hex/RGB values; check readable text after restart.
10. Preview a route through a known roundabout and verify the exit count against the map;
    unknown exit metadata must say unavailable, not invent a count.

Artwork originals are retained in `app/src/main/res/drawable-nodpi/brand_*.jpg`.
Future animated splash work can replace the static placeholder without changing
the application ID or music/appearance preferences.

## Network and privacy
Internet is currently required. Map style/tiles use OpenFreeMap
(`https://tiles.openfreemap.org/styles/liberty`, OpenStreetMap-derived data).
Explicit route requests send start/destination coordinates to the public OSRM
demo (`https://router.project-osrm.org`). These are development services, with
no availability or production-capacity guarantee. No automatic route polling,
tile prefetching or offline bulk downloads are performed. Search terms are
passed to the device's Android geocoding provider; that provider varies by device.
Location tracking runs only while this screen is in the foreground, after
permission is granted. Approximate location is supported but may affect routing.
Location is kept in memory; only a trip note explicitly saved by the user is
stored locally. Sharing opens the system share sheet and requires user action.
Selected music stays on the device. Android document providers and TTS engines
may have their own network behavior; prefer local storage and an installed offline voice.
No analytics, accounts, model API calls or embedded API credentials.

Before public release: review current provider terms/attribution, use an
appropriate production routing/search service or self-host, test older devices,
add instrumentation tests and validate guidance on closed-course/replay data.

## Build
Open this folder in Android Studio and use its bundled/configured JDK 17+ compatible
with Gradle 8.11.1. CI installs Gradle 8.11.1 explicitly. There is no checked-in
Gradle wrapper yet; use installed Gradle 8.11.1 or generate a wrapper using
`gradle wrapper --gradle-version 8.11.1`. Build with `gradle :app:assembleDebug`.

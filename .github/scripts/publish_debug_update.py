"""Publish only verified debug builds. Never overwrite an existing release or main."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import urllib.error
import urllib.parse
import urllib.request

REPO = 'idkwhatimdoinghelp25/RallyRun'
API = 'https://api.github.com/repos/' + REPO

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

def api(method, path, body=None, content_type='application/json'):
    url = path if path.startswith('https://') else API + path
    parsed = urllib.parse.urlsplit(url)
    assert parsed.scheme == 'https' and parsed.hostname in ('api.github.com','uploads.github.com') and parsed.username is None
    assert parsed.path.startswith('/repos/' + REPO + '/')
    data = body if isinstance(body, bytes) else None if body is None else json.dumps(body).encode()
    request = urllib.request.Request(url, data=data, method=method, headers={
        'Authorization': 'Bearer ' + os.environ['GH_TOKEN'],
        'Accept': 'application/vnd.github+json', 'Content-Type': content_type,
        'User-Agent': 'RallyRun-Debug-Publisher'})
    try:
        with urllib.request.build_opener(NoRedirect).open(request,timeout=90) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        if method == 'GET' and error.code == 404:
            return None
        raise RuntimeError(f'GitHub {method} failed: HTTP {error.code}') from None

def main():
    assert os.environ['GITHUB_REPOSITORY'] == REPO
    assert os.environ['GITHUB_REF'] == 'refs/heads/aria/map-first'
    sha = os.environ['GITHUB_SHA']
    assert re.fullmatch('[0-9a-f]{40}',sha)
    main_before = api('GET','/git/ref/heads/main')['object']['sha']
    tools = Path(os.environ['ANDROID_HOME']) / 'build-tools/35.0.0'
    apk = Path('app/build/outputs/apk/debug/app-debug.apk')
    cert_text = subprocess.check_output([str(tools/'apksigner'),'verify','--print-certs',str(apk)],text=True)
    certs = re.findall(r'Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})',cert_text)
    assert len(certs) == 1, 'Expected one known APK signer'
    badging = subprocess.check_output([str(tools/'aapt'),'dump','badging',str(apk)],text=True)
    package = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'",badging)
    assert package and package.group(1) == 'com.krabz.rallyrun.next'
    code = int(package.group(2)); version = package.group(3)
    assert re.fullmatch(r'[0-9]{1,5}\.[0-9]{1,5}\.[0-9]{1,5}',version)
    minimum = int(re.search(r"sdkVersion:'(\d+)'",badging).group(1))
    tag = 'debug-v' + version
    apk_name = 'RallyRun-Next-' + tag + '.apk'
    apk_bytes = apk.read_bytes()
    manifest = {
        'schema':1,'channel':'debug','release_tag':tag,
        'application_id':package.group(1),'version_code':code,'version_name':version,
        'minimum_sdk':minimum,'signing_cert_sha256':certs[0].lower(),
        'apk_name':apk_name,'apk_url':f'https://github.com/{REPO}/releases/download/{tag}/{apk_name}',
        'apk_sha256':hashlib.sha256(apk_bytes).hexdigest(),'source_commit':sha,
    }
    assets = {
        apk_name:(apk_bytes,'application/vnd.android.package-archive'),
        'update.json':((json.dumps(manifest,indent=2)+'\n').encode(),'application/json'),
        'SHA256SUMS.txt':((manifest['apk_sha256']+'  '+apk_name+'\n').encode(),'text/plain'),
        'build-compatibility.txt':((apk.parent/'build-compatibility.txt').read_bytes(),'text/plain'),
        'friends-media-upgrade.sql':(Path('supabase/migrations/202612130002_friends_media.sql').read_bytes(),'text/plain'),
    }
    # Publishing happens after test/signature/compatibility and artifact steps succeed.
    release = next((r for r in api('GET','/releases?per_page=100') if r['tag_name']==tag),None)
    if release:
        assert release['target_commitish'] == sha, 'Version already belongs to another commit: bump versionCode/versionName'
    else:
        release = api('POST','/releases',{
            'tag_name':tag,'target_commitish':sha,'name':'RallyRun Next '+version+' — Debug preview',
            'draft':True,'prerelease':True,'make_latest':'false',
            'body':f'''Debug channel only. Main and its releases are unchanged.

## New in v0.39: selected reference, private sessions and direct VIN review

A fixed Shed strip keeps the selected Garage car, model, engine and system in
view. Tap it to filter by reporting system, or leave All systems when unknown.
Missing manual entries have a short message; extra context stays expandable.

Save named diagnostic sessions with code input and symptom/observation notes,
then reopen them from the Shed. The full-model PDF reader can bookmark exact
pages into the open session. Bookmarks retain document SHA-256/page identity;
stale model/engine/system or changed sources cannot silently substitute another
reference. Sessions are private on this phone, separate from Garage/Ring sharing,
with no automatic expiry or deletion. Limits reject rather than evict old data.
Legacy-preview PDFs do not yet support bookmarks. No source pack is redownloaded.

Garage car pages now open Decode VIN directly, still into an unsaved draft with
field-by-field review and an explicit Save car step. No automatic Garage edit.

An automated, SHA-bound extraction reconciliation checked all 1,535 existing
descriptions, 51 detected table pages and 2,143 heading links. All matched the
cached source text/order; 288 table rows still have no heading match. This is
not independent visual PDF review, full table discovery or a completed repair,
cross-reference or applicability audit. The audit remains explicitly incomplete.
Six more emulator checks are required by the release gate (46 total).

## Previous v0.38: model then engine; focused diagnostic results

Choose N/A V6, supercharged V6 or Gen III V8 under Model packs. VT also separates
the original non-Gen III V8 family. The explicit choice is saved privately for
each Garage car/model and activates the installed model reference. No existing
library needs downloading again, and Garage/sharing fields and notes stay intact.

Manual descriptions, register/table browsing, text matches and chapters narrow
to that engine family and identified shared systems. Unset engines do not guess;
missing entries do not borrow another engine or outside definitions. Unknown
chapter applicability is separate, and unresolved table rows are not promoted
to confirmed-family matches. Shared PDFs still require checking the actual
subsection, series, transmission and equipment. Manual audit remains incomplete.

Code results have a compact description and main manual-source action. Coverage,
source contexts, correctly labelled legacy V6 links and text mentions are
secondary details. V6 N/A legacy links cannot appear for supercharged/V8 choices.
Five extra emulator tests cover the engine flow (40 total); existing signature,
upgrade, permission and privacy checks remain in place. No manual assets change.

## Previous v0.37: manual-only register; audit explicitly incomplete

The outside/community dictionary used in v0.36 was not manual-derived. It is
removed from the app and lookup, with no outside fallback for missing entries.
Earlier claims of complete manual-backed coverage are withdrawn: code-string
search is not an audited DTC database.

Descriptions now come from explicit tables/headings in the selected manuals,
retaining engine/module context, original chapter and exact PDF pages. VX V6
P0012 keeps the source meaning: No revolutions per minute signal – normal when
engine is not running. It does not get the unrelated outside camshaft meaning.
V6/V8 P0101 and same-number module codes stay separate. Not Used slots stay so.

The extracted register has VT 468 source entries / 203 code or slot values /
22 detected table pages, VX 401 / 233 / 10, and VY 666 / 259 / 19. These are
candidate extraction counts, NOT complete coverage or reviewed repair paths.
Respectively 93 / 22 / 173 table rows have no matched explicit DTC heading.
Grouped/differently formatted entries, context and cross-references need review.
AUDIT INCOMPLETE is displayed; no completed audit status is claimed.

Browse first/previous/next/last, or inspect detected tables in manual order and
their rows in source order. Source entries link to exact table/heading pages.
Both VX V6 table pages (39 + 24 rows) are included. Repeated rows such as VY
ABS/TCS code 73 retain source order and both meanings, with engine/procedure
mapping unresolved and no guessed heading links. Existing whole-library text
matches remain secondary mentions, not definitions. Existing reviewed
VX NA V6 links remain separate. No manual definition is invented for P0300.

No manual re-download, backend/storage migration, automatic sharing or main
promotion. Only short source DTC quotations and factual links are bundled;
full PDFs, full extracted text, tokens and private source locations stay out.
Seven lookup emulator tests, including two new manual-register/reader tests,
supplement all prior release gates. Install over RallyRun Next without
uninstalling or clearing storage; existing private data and packs are preserved.

## New in v0.35: offline Garage VIN review and selected-field autofill

Garage → add/edit car → Decode VIN · review before autofill. Verified VT/VX
and domestic VY sedan/wagon tables suggest make/model, model year and factory
engine. Supported L/X luxury families can suggest Berlina/Calais. Exact K-family
trim remains unknown: a V8, supercharged engine or restraint code does not prove
Executive/S/SS/SV8 trim. No unverified universal build-plate suffix table is used.
An optional full MODEL entry checks the series/body/luxury family; conflicting
entries block suggestions. Other eras, utes, export/HSV variants and Monaro/V2
remain unsupported. Paint/transmission/options are not guessed. VY check-digit
calculation is not validated; this is a lookup, not identity authentication.

Each suggested field is reviewed with its evidence. Existing fields start
unchecked, so custom trim, engine swaps and other details survive by default.
Apply changes only the editor draft; Save car is still required. Cancel changes
nothing. Lookup is offline with no identifier upload. Ordinary Garage VIN and
details may enter a later explicit Ring share/update under its existing preview.
No automatic share, data migration, backend, pack-selection or main change.
Three additional emulator tests are required alongside every previous gate.
Real-phone review/cancel/save, large fonts and landscape still need testing.
Install over RallyRun Next; do not uninstall or clear storage.

## New in v0.34: active pack selection and visible download progress

Sh!tbox Shed now has an Active pack dropdown listing installed reference packs
and the legacy diagnostic preview separately. The explicit selection persists
across restarts; the Garage car does not pick it. A missing/stale selection never
falls back to VX or another installed pack. Selected VT/VY libraries do not
inherit VX code meanings. The full VX library can reuse eight byte-identical
PDFs from the existing NA V6 code index without another download or preview import.
The legacy VT transmission cross-reference is not present in the full VX pack:
it stays unavailable there, even if another installed pack contains it. Select
the legacy preview explicitly if installed to access its own sources.

Vehicle details remain separate applicability warnings, not pack selection.
Incomplete details no longer block explicitly selected source-index browsing;
this does not turn reference pages into vehicle-specific advice or confirm an engine.
Only the existing partial VX NA V6 code map is implemented. Other code maps,
system-data checking, live-value assessment and automatic diagnosis are not added.
The selector has no per-manufacturer selection cap; currently installable packs
are still the three verified Holden libraries plus the existing legacy preview.
Ford/Toyota packs are not supplied by this update.

Downloads show access checking, transferred MB/percentage, ZIP checksum checking,
per-PDF verification/install progress and activation separately. Cancellation is
checked during extraction too; unfinished work cannot activate a partial pack.
No manuals, tokens, backend credentials or account details enter the public APK/repo.
No storage clearing, uninstall, data reset or automatic file deletion is required.
All previous release gates and test deadlines remain in place.

## Manufacturer-first Model packs (v0.33)

The pack entry is now simply Model packs. Browse manufacturer first, then
model: Holden → VT / VX / VY / VS. Ford and Toyota are explicitly Coming soon;
they do not expose or substitute Holden content. VS remains Coming soon.
Existing model installations, original PDF groups (including wiring), verified
archive identities and legacy diagnostic-preview imports are unchanged.
Download failures remain visible in a dialog. A server-disabled response now
clearly identifies a delivery setting, not a sign-in or ZIP problem. This APK
cannot enable the server: PACK_DOWNLOADS_ENABLED must be exactly true in the
deployed function secrets. No token rotation, SQL reset or data deletion needed.

## Private VT/VX/VY reference downloads (v0.32)

Your existing confirmed-email RallyRun sharing (Ring) account IS approval.
No separate owner allowlist, per-model grant or friendship is required.
Choose a model in Sh!tbox Shed, select its private download and confirm.
VT, VX and VY stay separate reference-only libraries; VS stays Coming soon.
The backend must have the sharing-account migration (202612210002) applied
and PACK_DOWNLOADS_ENABLED=true. The APK cannot change server settings.
Private GitHub credentials remain server-side and manuals are not in this APK
or public repository. Complete ZIP SHA-256 and every PDF are verified before
activation. Existing manual imports and installed offline references remain.
Five ticket requests per account/model/hour; failed upstream attempts count.
There is no global bandwidth/spending cap. Downloads are explicit, never automatic.
Staging files are retained; cancellation/leaving prevents activation. Issued
download links and offline copies cannot be recalled. No DRM claim.
The normal phone test is still required; CI does not certify live service or
handset lifecycle behavior. An earlier same-feature emulator attempt crashed
in native bitmap cleanup; its unchanged rerun passed, but cause was not proven.
No clearing storage, uninstalling, resetting data or live Auth changes required.

## Installation and previous feature notes

Download **{apk_name}**, not a source-code archive. Install over RallyRun Next;
do not uninstall or clear app storage. Older Preview installs remain separate.

Passed Android unit tests, APK signature verification and the upgrade baselines
listed in build-compatibility.txt. These are automated checks, not full device
or on-road certification. Test-signed preview, not a Google Play release.

Installer cleanup (v0.29): future updates downloaded inside the app are stored
privately, checked against the complete APK SHA-256/package/version/signer, and
handed to Android for explicit installation. Android 8+ may ask you to allow
installs from RallyRun Next; after allowing it, check updates again to reuse the
verified copy. No silent installs or extra copies in browser Downloads.
On app launch, automatically remove only verified older Next installers in that
private update folder, compared with the actually installed version. Current/newer,
unknown and unrelated files are kept. Optional Settings toggle disables cleanup.
For existing browser downloads use Settings → Clean old APK downloads: choose
APKs, review the checked older Next list, explicitly confirm permanent deletion.
No broad storage access, directory scan, uploads or trip/media deletion. Changed,
unreadable, current/newer and deletion-denied documents are kept. The Android
picker and installation permissions still need real-phone checks. This initial
v0.29 download still uses the previous updater/browser. No SQL migration needed.

Compact trip map: starting a planned trip or Just drive now hides the branding,
destination search/details, planning/replay buttons and Profile/Friends/Settings.
Keep End trip with distance/time, Re-centre, Follow and a compact Music shortcut.
Live route guidance, speed estimates and nearby-road warnings remain available;
an empty top panel disappears. End the trip while parked to restore planning.
The destination and route are preserved, not cleared. Two added emulator tests
check portrait/landscape map space and the recording-to-parked state transition.
No recording maths, stored-trip format or backend/SQL changes in this update.

Responsive summaries: active/recovered walks and finished walks/trips now use a
window-bounded layout with a scrolling body and separate reachable controls.
Sizing follows the current app window, system-bar/cutout/keyboard insets and
font scaling, with capped tablet width. Unusually short windows can scroll the
controls too. The accuracy/privacy explanations are retained, not hidden.
Later leaves the unsaved summary on this phone and returns to the map. Use
Review finished trip or Profile → Trips to return; a new launch may still
restore the pending save decision. Save/Don't save remain explicit operations.
Six emulator layout/recovery tests cover small/landscape/large-font/tablet and
resizing windows. Samsung/OEM font/display settings still need handset checks.
No trip-data migration, GPS calculation, recording service, SQL or main change.

Video privacy: before an explicitly confirmed share/update, MP4s are locally
remuxed with Android MediaExtractor/MediaMuxer into a fresh A/V-only container.
Compressed picture/audio samples are copied without re-encoding. Source GPS,
device, descriptive and recording-date container tags and extra data/subtitle
tracks are omitted. Output container creation/modification times and generated
handler/compressor names are cleared without shifting media offsets. Display
rotation is preserved. Source and prepared MP4 must STILL each fit 6 MiB.
Unsupported/encrypted/corrupt/oversized clips stop that card; never raw fallback.
Original local files remain untouched. No compression, new duration limit,
expiry, automatic deletion, storage-limit or SQL change. Existing cloud uploads
and downloaded copies are not scrubbed retroactively. Faces, plates, voices,
burned-in text and information inside encoded streams remain; not anonymization.
App-private muxer scratch files are cleaned on normal/error completion; abrupt
process termination can leave private cache residue. New synthetic tagged-video
Android emulator tests check packet hashes, decode, rotation and metadata removal;
manufacturer-specific camera formats/playback still need a handset share test.

Get steppin’: a separate walking mode beside Just drive. Start after confirming
and granting precise location. A location foreground service, ongoing notification
and partial wake lock record GPS distance, elapsed time, average/peak speed and
supported hardware steps with the screen off or another app open. Physical
activity permission and a step-counter sensor are optional; missing steps show
unavailable, not a GPS-derived guess. Grant notification permission for drawer
controls; otherwise end from the app. Background recording uses extra battery.

End & keep summary from the notification, or Walk → End & review in the app.
Review and Save to Trips / Don't save use the existing flow. Walks have their
own label, no car prompt, optional existing sharing and confirmed deletion.
Old trips remain drives. Walking runtime is separate; verified/idempotent ending
cannot overwrite an active drive or unrelated pending summary. GPS/step baselines
reset after service interruption without inventing missing time/distance/steps.
Force-stop, reboot, permission revocation and OS/OEM battery policy can still
interrupt recording. Reopen Recover walk to resume or end the saved portion.
Checkpoints are normally about 10 seconds apart; hard kills can lose that latest
portion. No boot auto-start, full GPS track or automatic upload. Car routing is
unchanged. Screen-off/app-switch continuity, notification stopping, permission
denial, recovery and step accuracy MUST still be tested on the actual handset.
Automated unit/static checks are not a real-device background recording guarantee.

Friends list: each friend/request now has a separate, spaced card. Tap an accepted
friend's name to open their shared profile. The three-dot menu inside each list
card and accepted friend's profile holds Remove/Block, still behind confirmation.
Names wrap for larger fonts; request acceptance stays separate. No friend-data,
SQL or access-policy changes. Two additional emulator friend-card tests are required.

Destination keyboard fix: the bottom action card now hides while the keyboard
is visible instead of rising over the destination field. It returns when the
keyboard closes, including Back-to-dismiss. Search text is preserved. Android
11+ uses native IME visibility; older versions use the visible window frame.
System-bar padding remains separate on modern Android; map overlay padding
updates when the panel hides/returns. Replay panel visibility is respected.
Typing/closing/submitting, large fonts and landscape still need device checks.

Just drive remains foreground-only and pauses on lock/app switching. For a
screen-off walk use Get steppin’, not Just drive. Drift filtering, poor GPS and
short turns can undercount distance in either mode; routing remains car-only.

Trips AND Garage now have confirmed deletion: open a saved trip/car, scroll to
Delete trip / Delete car. Cancel keeps everything; Delete from phone removes
only this local entry; Stop sharing & delete first verifies sharing stopped
for this exact item in the current Friends account, then deletes locally.
Cloud failures keep the local entry. Local-only deletion does NOT stop sharing.
Neither option deletes original photos/videos, other entries, the profile or
active/pending trips. Historical trips keep their car text when a car is deleted.
Stopped/previously hidden trips and cars now leave your own shared collection
and its counts too, not just friends' access. Re-share from the local item using
Share a trip/car. Hidden cloud files remain private, not erased; downloaded
copies and sharing from other accounts/devices cannot be recalled. No new SQL.
Confirmation/cancel, restart, offline retry and two-phone behavior need device checks.

Profile-first friends: tap a friend's name to see their shared name, circular
profile picture, banner and nonempty bio/info immediately, with Garage and Trips
buttons beneath. No redundant Profile button or extra profile-card page. Missing
shared pictures use placeholders rather than accessing private local data.
If your profile has never been shared, use Friends → My shared collection →
Share my profile with friends, review and confirm once. Already-shared profiles
appear inline automatically; use Update my profile after local edits. No SQL.
Only explicitly shared owner/post-matched JPEG references are used. Owner previews
of hidden profiles are marked private. Email/SMTP settings and main are unchanged.
Profile layout, long bios, private media and two-account access need device checks.

Updater: map update banner and Settings checks now refresh published metadata
before offering a download, bypass HTTP caches, and compare every complete debug
release in the newest 40 feed entries rather than only four manifests. Compatible
older Next installs can update directly to this version; no intermediate APKs
are required. Failed checks never substitute a cached older download. Startup
checks remain throttled for 15 minutes; manual checks bypass that throttle.
Use this APK directly if an old updater still shows an older download.
No new SQL is required. No live Auth/SMTP settings are changed. The requested
shared signup quota/countdown is NOT yet implemented: it needs a chosen email
sender and server-authoritative tracking, not per-phone guesses. Supabase's
built-in sender is limited to two Auth emails/hour; configured custom SMTP uses
your dashboard/provider limits instead. This APK changes neither setting.

Full shared cards: Friends → a friend's profile → Garage / Trips. No mixed feed
of item bodies on the friend's landing page. Trips show cover, date, car,
hh:mm:ss duration, distance and local-model AVG/PEAK speeds; Garage shows cover
and the displayed car fields, including VIN/registration if entered. Detail
pages are read-only and include notes/linked photos/MP4s. Units follow the viewer.
Share full card includes its linked media after confirmation, not separate
text-then-attach actions. For existing copies use Friends → My shared collection
→ Update shared cards from this phone. Only already-shared items are refreshed.
Both phones need v0.19+ to display structured cards rather than raw JSON.
Install v0.21+ for the profile-first layout described above.
There is no new SQL migration if the Friends/media backend is already installed.
Do not rerun that migration or the founder assignment just for this APK.
No automatic sync; choose Update again after local edits. Full items exceeding
eight media slots, supported formats or text limits fail visibly, not silently
drop content. Photos may be <=32 MiB locally and are re-encoded <=6 MiB for
upload; MP4 source/prepared copies stay <=6 MiB and are privacy-remuxed. Existing immutable uploads consume slots;
matching bytes are reused, old unreferenced attachments become hidden, not
deleted. Real two-account uploads, playback and visual layout need device checks.

Password recovery: Profile → Ring setup → Forgot password (also on sign-in).
Request one email, long-press/copy its ORIGINAL reset link without opening it,
paste/verify it in RallyRun, then choose and confirm a new password. This avoids
the currently configured localhost redirect without changing email settings.
Your configured sender's limits still apply. Never post a recovery link or password in chat.
The entire password-reset email/delivery flow still needs a real-device check.

ONLY IF STILL MISSING THE v0.17 BACKEND: download friends-media-upgrade.sql from
this release. Run ALL of it once in Supabase SQL Editor, BEFORE calling ring_private.assign_founder.
The assignment query alone does not create that function. Do not rerun the old
setup, reset your database or run disposable CI fixture tests on the live project.
If the upgrade reports an error, stop and inspect it; the migration rolls back.

See README and supabase/README.md at commit `{sha}` for features and limitations.
Friends now has a top-level button and per-friend shared-item views. Account setup
stays in Profile. Explicit photo / short MP4 attachments need the new friends/media
Supabase migration; originals are never automatically uploaded. Photos are
re-encoded without EXIF; MP4 source container tags are scrubbed and sharing still requires confirmation.
Attachments are limited to 6 MiB each, eight slots per item, in a private bucket.
Read README and supabase/README.md before enabling media. SQL permission tests for
this same commit must also pass before publishing this update. Founder alias 1
needs a separate administrator assignment; the APK cannot claim it.
The app checks published debug release metadata through GitHub; installation is
always manual and Android-controlled. CI artifacts alone are not update offers.

Build: https://github.com/{REPO}/actions/runs/{os.environ['GITHUB_RUN_ID']}
''',
        })
    rid = release['id']
    upload = release['upload_url'].split('{')[0]
    existing = api('GET',f'/releases/{rid}/assets')
    for name,(content,mime) in assets.items():
        digest = 'sha256:' + hashlib.sha256(content).hexdigest()
        prior = next((a for a in existing if a['name']==name),None)
        if prior:
            assert prior['state']=='uploaded' and prior['size']==len(content) and prior.get('digest')==digest, 'Existing release asset differs; refusing to overwrite'
        else:
            assert release['draft'], 'Published release is incomplete; refusing to mutate it'
            api('POST',upload+'?'+urllib.parse.urlencode({'name':name}),content,mime)
    verified_assets = api('GET',f'/releases/{rid}/assets')
    for name,(content,_) in assets.items():
        a = next(a for a in verified_assets if a['name']==name)
        assert a['state']=='uploaded' and a['size']==len(content) and a.get('digest')=='sha256:'+hashlib.sha256(content).hexdigest()
    if release['draft']:
        api('PATCH',f'/releases/{rid}',{'draft':False,'prerelease':True,'make_latest':'false'})
    published = api('GET','/releases/tags/'+tag)
    assert published and not published['draft'] and published['prerelease']
    assert api('GET','/git/ref/tags/'+tag)['object']['sha']==sha
    assert api('GET','/git/ref/heads/main')['object']['sha']==main_before
    print('::notice title=Published debug update::'+published['html_url'])
    with open(os.environ['GITHUB_STEP_SUMMARY'],'a') as summary:
        summary.write(f'## Debug update published\n[{apk_name}]({manifest["apk_url"]})\n\n[{tag}]({published["html_url"]})\n')

if __name__=='__main__':
    main()
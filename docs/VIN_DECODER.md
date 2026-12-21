# Garage VIN helper — v0.35

Garage → add/edit car → **Decode VIN · review before autofill**. Offline,
table-driven, with no VIN API, LLM call, telemetry or identifier upload.
VIN/details entered into the ordinary Garage fields may be included in a later,
explicit Ring share/update, under the existing sharing preview and confirmation.
The optional build-plate MODEL is temporary input, not persisted or published.

## Review and storage contract

- Decoding only constructs suggestions. Blank fields are checked for review;
  nonblank fields are unchecked. Explicitly selecting an existing field permits
  replacing that one field in the editor draft.
- Apply does not save. The existing Save car/Save car details action is required.
  Back/cancel in the helper has no editor/store/sharing side effects. Existing car
  identity, nickname, story, modifications, photos and unrelated fields are kept.
- Year means **model year**, not the build/compliance date. Factory engine means
  encoded original specification, not inspection of the present vehicle.
- No automatic pack selection, diagnosis, calibration or service applicability.
  No schema migration, backend change, data reset, file deletion or main promotion.

## Verified sources and deliberate limits

Derived lookup facts, not bundled manual pages. Checked against the supplied
factory general-information chapters (PDF page numbers below):

| Source | Pages | SHA-256 of reviewed source PDF |
|---|---|---|
| VT Series I, Section 0A, 8.5 | 14–15 | `d8901a9b9624c633ac974a013c68824d8bfc6ef65452faa89481983ea8464918` |
| VT Series II, Section 0A, 6.4 | 10 | `40c1869052be3ec89a81a394aabc42b9d471fe625556a3a6d4432dcdc3b162fb` |
| VX, Section 0A, 8.3 and 8.5 | 10, 12 | `87298f053984d92db915f52c53fe4b6934c4f2a0e1f6e84f134854da2b8b37d4` |
| VY, Section 0A, domestic model availability and 9.5 | 4, 18 | `20b04ce0a461198944e344a8df5825f520987e48a8b695ab9e63f5424fe77002` |
| MY04 VY Series II, Section 0A, 10.5 | 23 | `1772d115997013dc3806cfba3282a19e897bc260e7ea205b5b8adca8a3ceb532` |

Supported scope is **VT/VX and domestic VY sedans/wagons with Elizabeth plant
code L**. Standard GM model-year codes are bounded to VT 1997–2000, VX
2000–2002 and VY 2003–2004. No build month or series phase is inferred from year.
VT 5.0/5.7 engine transition boundaries are checked conservatively; the helper
does not establish a precise build date. VY's check-digit position is required
syntactically but its calculation is explicitly **not validated**. This is not
vehicle authentication or a vehicle-history service.

The VT table's S means **supercharged 3.8 V6**, not S badge. VX F means **5.7 V8**,
not SS badge. VY R means **supercharged 3.8 V6**, not proof of S badge. VY
restraint 3 describes a driver frontal inflatable restraint, not Executive trim.
The model-availability table lists multiple variants in luxury family K; exact
K trim is deliberately absent from suggestions. L/X identify Berlina/Calais
within the supported domestic sedan/wagon scope. Calais wagon is not accepted.

The VX body/option-plate section describes mechanical and smart-pack information
and directs the reader to model-specific spare-parts information. It does **not**
establish the proposed universal -114/-314/-714/-814 mappings across VT–VE.
Those mappings are not shipped. A full optional MODEL entry is checked against
the VIN's series, body and luxury family; conflicts block all suggestions. A
matching suffix does not earn a “Confirmed via Build Plate” label or invent trim.

Short input is identified as a possible body/model identifier, **not assumed to
be a pre-1989 Holden**. Prefix routing recognises candidate later formats for an
unsupported explanation only. VB–VL, VN–VS, VU, VZ, VE, VF, ZB, Monaro/V2,
utes, export/HSV variants and other manufacturers have no enabled decode rules.
Their era-specific factory tables must be reviewed before adding coverage.
Paint, transmission, body-plate option codes and special editions remain manual.

## Release checks

20 deterministic unit tests cover factory examples, era isolation, engine/trim
distinction, malformed identifiers, mismatched plates, unverified suffixes and
non-destructive selected-field application. Three additional Android device
tests exercise the actual helper's review/apply, back/cancel and rejection UI.
The release gate requires all 28 emulator tests plus existing unit, permission,
signing and upgrade-compatibility checks. Passing CI is not a handset test.

Parked-phone checks: add and edit existing cars; verify only checked fields
change, custom trim/swapped engine survive by default, Cancel changes nothing,
Apply still needs Save, restart retains saved details, and large font/landscape
leave every control reachable. Install over RallyRun Next; never uninstall or
clear storage just to test the helper. Do not publish a real VIN in bug reports.
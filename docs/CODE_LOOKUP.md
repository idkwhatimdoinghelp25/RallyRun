# Diagnostic lookup evidence and source scope

The lookup uses the **selected manuals only**. It does not diagnose a vehicle.
The old outside dictionary has been removed from both code and app assets.

## Engine choice (v0.38)

Select the engine at Model packs → Holden → model. The choice is private and
per Garage car/model, and explicitly activates an already-installed model pack.
It never changes Garage fields, sharing, PDFs, pack identities or notes. There
is no automatic engine inference or migration to a guessed default. The legacy
VX naturally aspirated preview retains its explicit N/A-only source identity.

`ShedEngineScope` narrows source descriptions, tables/register navigation,
chapter browsing and text mentions to the selected engine reference family.
VX's separate factory V6, supercharged V6 and Gen III V8 directories are kept
separate. VT's base V6 powertrain chapter contains both V6 variants/conditions;
original VT V8 and Gen III V8 chapters remain distinct. Other classification
uses explicit chapter-heading engine wording, or identified shared-system
headings. Missing engine wording alone is not proof of shared applicability.
Unclassified chapters are available separately as unresolved references. Rows
with existing unresolved-context warnings do not become normal engine matches.

This is a **chapter/reference-family filter, not a completed applicability
audit**. Shared original PDFs may cover multiple engines, equipment levels,
series and body variants. Read the actual subsection before a procedure. The
complete unfiltered extracted evidence remains in the assets for future audit;
the app does not replace a missing engine-specific definition with another one.

Results now separate the main manual source action from expandable source
contexts, legacy source links and secondary text-mention search. Audit counts
remain available, explicitly for the full installed library, not filtered
coverage. New diagnostic reader links carry and revalidate the engine choice.

## Manual register — extraction pending review

### Reproducible automated evidence check (v0.39)

`tools/audit_manual_register.py --text-cache PRIVATE_CACHE --report docs/MANUAL_AUDIT_REPORT.json`
reconciles the checked-in register with its SHA-bound extraction cache. The
report pins both catalog/register file digests and lists each detected source
table's PDF page, original PDF SHA-256 and row count. The latest run checked
all **1,535 descriptions**, **51 detected table pages in source order**, and
**2,143 heading-page links**, across **32 documents containing register evidence**.
All passed these automated extraction checks. **288 table rows still have no
matched procedure heading** (93 VT, 22 VX, 173 VY); none were assigned guessed
links. The report does not include the private full-text cache or manual PDFs.

This is not independent PDF/image/OCR verification, complete table discovery,
human applicability review or procedure/cross-reference validation. All existing
`extracted_pending_review` statuses remain unchanged. Asset-integrity tests pin
the report to the actual source register, so stale evidence cannot pass CI.

### System filters, sessions and bookmarks (v0.39)

The fixed Shed strip exposes the saved car/model/engine and explicit reporting
system. All systems is the default; a DTC prefix never selects a module. The
system filter uses original heading/context labels and is a reference aid,
not confirmation that this vehicle has that module or a validated repair path.

Named sessions store raw code input and observations in a separate private
on-phone store, with no Ring/garage publication, automatic eviction or expiry.
Reopening restores the exact saved model/pack/engine/system, without changing
Garage details. Missing/unreadable records are not replaced with an empty store.
Changing a session's reference requires saving a new session. Per-car limits:
20 sessions, 100 bookmarks per session, 100,000 input and 12,000 observation
characters, and 4,000,000 serialized characters. Reaching a limit rejects the
write without deleting older sessions. No sync/export is implemented here.

The full-model reader enables bookmarking only after successful page rendering.
Bookmarks retain document identity, PDF SHA-256 and the actual current page;
opening rechecks the saved session and current model/engine/system, source hash,
installed pack and page bounds. A bookmark is not a reviewed procedure or proof
of applicability. Legacy-preview PDFs do not support bookmarking yet.

`dtc-{vt,vx,vy}.json` contains short descriptions from explicit DTC tables and
uppercase headings, with source document, engine/module chapter context, table
page and matched heading pages. Where a page distinguishes ABS from ABS/TCS,
its table label is preserved. Different source contexts are never collapsed
into a universal definition. Not Used slots are preserved, not filled in.

| Library | Source entries | Distinct code/slot values | Detected table pages | Table rows with no heading match |
|---|---:|---:|---:|---:|
| VT | 468 | 203 | 22 | 93 |
| VX | 401 | 233 | 10 | 22 |
| VY | 666 | 259 | 19 | 173 |

**These counts are not a complete DTC inventory.** Every register carries
`audit_status=extracted_pending_review`; the app displays AUDIT INCOMPLETE.
Table detection, grouped or differently formatted headings, exact subsection
applicability and cross-reference reconciliation still require source review.
The runtime reconciles every *detected* table row against its generated entry;
this prevents silent asset row loss, not missed table detection or wrong PDF
text extraction. A heading match is not a reviewed diagnostic procedure.
The generator also requires each short description to occur on its exact source
page after whitespace/CONTINUED normalization. All 1,535 current descriptions
pass that quotation check; this does not verify their applicability or repair path.

Repeated code rows preserve their original row positions. VY ABS/TCS table page
84 lists code 73 twice; both descriptions remain separate, with no guessed
engine-specific heading links. Tables whose note uses bold type to distinguish
engines carry an explicit unresolved-context warning directing users to the PDF.

The register supports first/previous/next/last browsing. Detected tables are
listed in original catalog/page order; their rows retain extracted source order.
All code entries retain exact source-page links. VX V6's table on PDF pages
27–28 includes 39 + 24 rows, including its actual P0012 wording: “No revolutions
per minute signal – normal when engine is not running.” It must not be replaced
with an outside camshaft-timing definition. V6 and V8 P0101 descriptions also
remain distinct. No selection or missing entry ever triggers outside fallback.

### Completing the first-to-last audit

1. Inventory each original chapter's contents, diagnostic summaries, continued
   tables, grouped codes and module/engine/series subsections. Regex candidates
   are a starting list, never evidence all tables have been found.
2. Reconcile every source row from first to last, including Not Used slots and
   source-specific descriptions. Check wrap/column extraction against the PDF.
3. Verify actual procedure starts/ranges, test conditions, diagrams and every
   cross-referenced chapter; record missing sources rather than borrowing them.
4. Record per-table/per-entry review evidence and unresolved reasons before
   introducing any reviewed/completed status. The current register deliberately
   has no such completed status. Existing legacy reviewed links remain separate.

## Factory PDF text occurrences

| Selected library | PDFs | PDF pages | Pages with >=10 extracted characters | Distinct matched strings |
|---|---:|---:|---:|---:|
| VT | 286 | 8,084 | 8,079 | 236 |
| VX | 463 | 4,447 | 4,447 | 244 |
| VY | 678 | 12,726 | 12,725 | 299 |

These are **text-occurrence counts**, not validated DTC inventories. A code-shaped
token can be an incidental identifier. A DTC-labelled page may be a cross-reference
or a contents list, not a diagnostic definition/test. Results preserve chapter
title, original path and catalog group; chapters must be checked for actual
engine/system/series/build applicability. Combined-model supplements are not
silently converted into base-model instructions.

The generator verifies PDF size, SHA-256 and page count before extraction. The
occurrence index contains only factual code/document/page mappings and a digest of
the pinned document identities, not manual prose or PDFs. Runtime checks reject
wrong model/pack identity, changed PDF identities, unknown documents, invalid
page bounds, duplicates and labels not backed by actual indexed occurrences.
Only the explicitly selected pack is searched. A legacy-preview selection keeps
its existing smaller map; it does not silently turn into the full VX library.

The index scans all extractable text, including cross-references. It does not
OCR diagrams/scans, infer missing definitions or follow absent manuals/bulletins.
**P0300 has no exact extracted-text match in any supplied VT/VX/VY library.** No
manual-register definition or procedure is invented for it. Missing matches do
not mean an invalid code, no fault or a need to re-download an unchanged pack.

Numeric legacy codes are accepted as numeric-only input/lists, or when explicitly
DTC-labelled in mixed report text. Numbers such as mileage or voltages in a report
are not treated as codes. Results are bounded to 100 unique input entries, five
codes per result page and twelve source matches per source-list page.

## Rebuilding

Use an authorized **local** source root whose children match each catalog's
`source` paths. No downloader, account identifiers or credential is part of this
tool. Install `pypdf` in the build environment, not in the Android app.

```sh
python tools/build_diagnostic_indexes.py factory --model VX \
  --source-root /path/to/authorized/source-root --cache /path/to/private/index-cache
# Repeat bounded batches until complete. VT and VY are independent runs.
# A fully populated verified cache can be assembled without opening PDFs:
python tools/build_diagnostic_indexes.py factory --model VX \
  --cache /path/to/private/index-cache --assemble

# Build the private full-page cache in bounded batches, outside the repository:
python tools/build_manual_register.py --model VX \
  --source-root /path/to/authorized/source-root --text-cache /path/to/private/page-text
# Once the cache is populated, only rebuild short source-heading/table entries:
python tools/build_manual_register.py --model VX --text-cache /path/to/private/page-text
python tools/test_manual_register.py
```

Keep source PDFs and caches outside the public repository. Commit only generated
assets, provenance, implementation and tests. The register intentionally bundles
short source DTC quotations, not complete procedure prose. Full source text must
not be committed. A cache is a trusted local
build intermediate; delete/replace a corrupt cache only with appropriate approval,
or use a new empty cache directory to re-extract without altering existing data.

## Verification

Unit tests cover all actual bundled indexes, source identities/page bounds,
separate V8/supercharged references, no cross-pack/outside fallback, actual P0012,
unused slots, numeric report parsing, detected-row reconciliation and invalid
audit/identity/page rejection. Sixteen Python tests cover parser and asset
regressions. Seven lookup emulator tests require the manual-only UI, ordered
register/table pagination, stale-selection behavior and both occurrence and
manual-entry PDF links with recreation. The existing selected-pack test also
also requires VT's own index and rejects borrowing the VX reviewed map.

The full factory PDFs are **not** in emulator fixtures or the APK. Existing
synthetic-PDF rendering/zoom tests remain; actual installed-manual render and
hardware/lifecycle testing on the user's phone is still required. Suggested
checks: P0012, P0300 (no invented description), P0101 (V6 and V8 chapters),
DTC 31 (separate module contexts), P1100 (no outside fallback), unused slots,
source-table first/last rows, stale selection, reader page jump,
rotation, large fonts, offline use and preservation of private observations.
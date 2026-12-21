# Diagnostic lookup evidence and source scope

The lookup combines two independent evidence layers. Neither is a diagnosis.

## General code reference

`general-obd.json` is a filtered subset of `codes.json` from
[fabiovila/OBDIICodes](https://github.com/fabiovila/OBDIICodes), pinned at
`a146d475305727f83cd64d0db97c39d6ca7ad534`. The bundled MIT licence and attribution
are readable through **Reference attribution & licence** in the lookup.

Only exactly formed P0/P2 entries with nonempty, non-reserved, unambiguous
descriptions are retained: 1,970 entries. Malformed rows, reserved entries,
manufacturer-specific ranges and conflicting duplicates are not repaired by
guessing. This is a community reference, not a licensed official SAE definition
database or proof of applicability to the selected vehicle. B/C/U and numeric
codes may still have exact factory text matches, but this dataset supplies no
universal meanings for them. A fresh third-party dataset is not automatically
trusted: source review, licensing, filtering and regression checks precede use.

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
bundled index contains only factual code/document/page mappings and a digest of
the pinned document identities, not manual prose or PDFs. Runtime checks reject
wrong model/pack identity, changed PDF identities, unknown documents, invalid
page bounds, duplicates and labels not backed by actual indexed occurrences.
Only the explicitly selected pack is searched. A legacy-preview selection keeps
its existing smaller map; it does not silently turn into the full VX library.

The index scans all extractable text, including cross-references. It does not
OCR diagrams/scans, infer missing definitions or follow absent manuals/bulletins.
**P0300 has no exact extracted-text match in any supplied VT/VX/VY library.** It
gets its general meaning without a fabricated source link. Missing matches do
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

python tools/build_diagnostic_indexes.py generic --source /path/to/upstream/codes.json \
  --revision a146d475305727f83cd64d0db97c39d6ca7ad534
```

Keep source PDFs and caches outside the public repository. Commit only generated
assets, provenance, licence, implementation and tests. A cache is a trusted local
build intermediate; delete/replace a corrupt cache only with appropriate approval,
or use a new empty cache directory to re-extract without altering existing data.

## Verification

Unit tests cover all actual bundled indexes, source identities/page bounds,
separate V8/supercharged references, no cross-pack fallback, general-reference
scope, P0300, numeric report parsing and bad-index rejection. Five additional
emulator tests require the new lookup UI, pagination/back, stale-selection
behavior and validated/recreated PDF links. The existing selected-pack test now
also requires VT's own index and rejects borrowing the VX reviewed map.

The full factory PDFs are **not** in emulator fixtures or the APK. Existing
synthetic-PDF rendering/zoom tests remain; actual installed-manual render and
hardware/lifecycle testing on the user's phone is still required. Suggested
checks: P0300, P0101 (V6 and V8 chapters), DTC 31 (supercharged sources), P1100
(no unscoped general meaning), a module code, stale selection, reader page jump,
rotation, large fonts, offline use and preservation of private observations.
# Offline manual page search — implementation draft

This increment adds a **Search selected manuals** field above code input in Shed.
It is separate from DTC interpretation. It searches only the explicitly selected,
installed full VT, VX or VY library and current engine/system filters. Legacy VX
preview packs are not substituted for full libraries.

## What a match means

- A candidate page contains the search concepts, with small, fixed word expansions
  such as radio/audio and bulb/globe. All concepts must match; there is no broad
  fallback to another model, engine or source.
- Wiring-directory metadata supplies the words `wiring` and `diagram` for those
  source pages. This is not OCR or proof that a particular page is the requested
  circuit. Captions, connector references and location pages may match.
- Results carry the source document path and exact PDF page number. Opening a
  result revalidates the query, pack, engine, system and page against the index,
  then reuses the existing original-PDF reader and its document checks.
- Shared/non-engine chapters remain references, not proof of a car's exact fitted
  equipment. Series, trim, body, fuel system, transmission, procedure conditions
  and other applicability qualifiers must be checked on the original page.

## Deliberately not included

No generated answers, copied specification snippets, automatic numeric extraction,
redrawn diagrams, web/forum sources, live model calls or exact-part certification.
The existing manual-copy collection has not gained independent publisher provenance
verification or a completed visual audit merely by adding search.

Factory bolts are not interchangeable with aftermarket studs. Stud queries do not
expand into bolt queries. For aftermarket parts, use the part manufacturer's exact
instructions. A failed search means **not established by this search**, not that
the specification or original diagram does not exist.

## Index construction and checks

`tools/build_manual_search.py --text-cache <verified-page-cache>` builds deterministic
gzip assets using catalog SHA-256 identities and page counts. Each asset contains
word-to-page postings, page flags and a digest of the ordered document identities;
it contains no ordered source prose, PDFs, diagrams or private cache paths.

| Library | Documents | Indexed PDF pages | Compressed index bytes |
| --- | ---: | ---: | ---: |
| VT | 286 | 8,084 | 668,165 |
| VX | 463 | 4,447 | 362,586 |
| VY | 678 | 12,726 | 925,829 |

Run `python tools/test_manual_search.py` for source-index integrity checks and
`python tools/test_manual_register.py` for existing manual-register regressions.
`ShedManualSearchTest` adds JVM coverage for filtering, identity checks, bounded
queries, original-page examples and rejection of invalid reader links.

**Status:** source changes and local Python/static checks only. Android compilation,
JVM execution, emulator regression tests, release-version/gate updates and publishing
remain required before claiming an installable tested release. No release or
existing user manual/session data is replaced by this draft.
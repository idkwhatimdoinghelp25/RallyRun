"""Build manual-only DTC entries from verified private page-text caches.

No outside code dictionary and no inferred generic meanings. Source quotations
are limited to explicit DTC headings / code-table descriptions; full source text
and extraction caches stay private. Every accepted row retains its PDF page.
This is extraction evidence, NOT a completed human audit or validated repair.
"""
import argparse
import concurrent.futures
import gzip
import hashlib
import json
import pathlib
import re

ASSETS = pathlib.Path(__file__).resolve().parents[1] / 'app/src/main/assets/shed'
CODE = r'(?:[PBCU][0-3][0-9A-F]{3}|[0-9]{1,3})'
HEADING = re.compile(r'^(?:(?:GEN III V8|V6(?: S/C)?) PCM\s*[-–]?\s*)?DTC\s+(' + CODE + r')\b(.*)$')
ROW = re.compile(r'^(' + CODE + r')\s+([A-Z0-9][^\n]*)$')
TABLE = re.compile(r'\bDTC(?:\s+CODE)?\s+DESCRIPTION\b', re.I)
CONTINUED_TABLE = re.compile(r'(?m)^[^\n]*DIAGNOSTIC TROUBLE CODES[^\n]*CONTINUED[^\n]*$', re.I)
STOP = re.compile(r'^(?:CIRCUIT DESCRIPTION|TEST DESCRIPTION|DIAGNOSTIC AIDS|STEP\b|CONDITIONS|ACTION TAKEN|DTC\b|Figure\b|NOTE\b|IMPORTANT\b|[0-9]+\.[0-9]+\b)')
BAD = re.compile(r'\b(?:HISTORY DATA|WILL SETS? IF|WILL SET:|IS SET|ARE SET|HAS SET|WAS SET|IS PRESENT|IS CURRENT|CURRENT OR HISTORY|TABLE FIRST)\b')


def clean(value):
    return ' '.join(value.split()).strip(' -–—:')


def quotation(value):
    return ' '.join(re.sub(r'\s*\(CONTINUED\)', '', value).split())


def order(code):
    return (0, int(code), code) if code.isdigit() else (1, code)


def title_for(pages, fallback):
    text = pages[0].strip()
    text = re.split(r'\b(?:IMPORTANT|CONTENTS|CAUTION)\b', text)[0]
    return clean(text)[:260] or fallback[:260]


def headings(text):
    lines = []
    for raw in text.splitlines():
        line = clean(raw)
        if line:
            # Split paired headings only when the line itself starts as a DTC heading.
            # 'NO SERIAL DATA ... DTC P0012' is a symptom title, not a P0012 definition.
            lines.extend(re.split(r'\s+(?=DTC\s+' + CODE + r'\b)', line) if HEADING.match(line) else [line])
    found = []
    for n, line in enumerate(lines):
        match = HEADING.match(line)
        if not match:
            continue
        code, tail = match.groups()
        # A body sentence beginning 'DTC ...' is not a definition.
        if any(c.islower() for c in tail) or BAD.search(tail):
            continue
        parts = [tail]
        for following in lines[n + 1:n + 4]:
            if STOP.match(following) or HEADING.match(following) or any(c.islower() for c in following):
                break
            if len(re.sub('[^A-Z]', '', following)) < 4 or re.match(r'^[0-9]', following):
                break
            parts.append(following)
        description = clean(' '.join(parts))
        description = re.sub(r'\s*\(CONTINUED\)', '', description)
        # A module label on its own does not supply a meaning.
        if len(re.sub('[^A-Z]', '', description)) < 9 or BAD.search(description):
            continue
        if description in ['V6 PCM', 'V6 S/C PCM', 'GEN III V8 PCM']:
            continue
        found.append({'code': code, 'description': description[:400], 'line': n})
    return found


def table_rows(text):
    marker = TABLE.search(text[:1800]) or CONTINUED_TABLE.search(text[:1800])
    if marker is None or 'STEP ACTION' in text:
        return []
    # A trailing '-' can be genuine source punctuation at a wrapped line break.
    lines = [' '.join(line.split()) for line in text[marker.end():].splitlines() if line.strip()]
    rows = []
    for n, line in enumerate(lines):
        # Alarm-trigger history lists are NOT DTCs, even when printed on the same page.
        if re.search(r'ALARM (?:TRIGGER|CODES?\b)|ALARM HISTORY', line, re.I):
            break
        match = ROW.match(line)
        if not match:
            continue
        code, description = match.groups()
        if not re.search(r'[A-Za-z]{3}', description):
            continue
        for following in lines[n + 1:n + 4]:
            if re.search(r'\b(?:Yes|No)\s*$', description) or re.match(r'^(?:There are|The |If |Refer |For |NOTE)', following):
                break
            if ROW.match(following) or re.match(r'^' + CODE + r'\b', following) or STOP.match(following):
                break
            if following in ['Yes', 'No', 'None'] or following.startswith(('•', 'Figure')):
                break
            description += ' ' + following
        # Preserve source wording, but not adjacent lamp/default-action columns.
        description = re.split(r'\s+(?:Yes|No)\b', description)[0]
        description = re.split(r'\s*•|\s+The PCM\b|\s*[-–—]\s*sets\b|\. The DTC\b|\. Each\b', description, flags=re.I)[0]
        description = description.split('. ', 1)[0]
        description = clean(description)
        if description and len(description) <= 400:
            rows.append({'code': code, 'description': description})
    return rows if len(rows) >= 2 else []


def page_context(text, fallback):
    marker = TABLE.search(text[:1800])
    if marker:
        labels = [clean(line) for line in text[:marker.start()].splitlines()
                  if 'DIAGNOSTIC TROUBLE CODES' in line and line.upper() == line]
        if labels:
            return (fallback + ' · ' + labels[-1])[:260]
    return fallback


def build(model, cache):
    catalog = json.loads((ASSETS / f'model-{model.lower()}.json').read_text())
    documents = catalog['documents']
    entries = []
    tables = []
    for doc in documents:
        with gzip.open(cache / (doc['sha256'] + '.json.gz'), 'rt', encoding='utf8') as source:
            saved = json.load(source)
        assert saved['sha256'] == doc['sha256'] and len(saved['pages']) == doc['pages']
        pages = saved['pages']
        context = title_for(pages, doc['title'])
        candidates = []
        for page, text in enumerate(pages, 1):
            hs = headings(text)
            contents = '/index/' in doc['source'].lower() or bool(re.search(r'(?m)^\s*CONTENTS\s*$', text))
            # Multi-heading lists at chapter start are contents, not procedure pages.
            if page <= 4 and len(hs) >= 4 and 'CIRCUIT DESCRIPTION' not in text:
                contents = True
            for heading in hs:
                candidates.append({**heading, 'page': page, 'contents': contents})
            if not contents:
                rs = table_rows(text)
                if rs:
                    table_context = page_context(text, context)
                    tables.append({'doc': doc['id'], 'page': page, 'context': table_context,
                                   'codes': [r['code'] for r in rs]})
                    for row_number, row in enumerate(rs, 1):
                        heading_pages = sorted({h['page'] for h in candidates if not h['contents'] and h['code'] == row['code']})
                        entries.append({**row, 'doc': doc['id'], 'context': table_context,
                                        'table_page': page, 'source_row': row_number,
                                        'context_warning': ('Original table distinguishes engine applicability using bold text. Read the source PDF; engine mapping is unresolved.' if 'bold text' in text else ''),
                                        'heading_pages': heading_pages, 'evidence': 'table'})
        # Resolve each table row against ALL later heading pages in the same chapter.
        for entry in [e for e in entries if e['doc'] == doc['id']]:
            entry['heading_pages'] = sorted({h['page'] for h in candidates if not h['contents'] and h['code'] == entry['code']})
            duplicates = [e for e in entries if e['doc'] == doc['id'] and e['table_page'] == entry['table_page'] and e['code'] == entry['code']]
            if len(duplicates) > 1:
                entry['heading_pages'] = []
                entry['context_warning'] = 'Same code has multiple rows in this source table. Engine-specific meaning and procedure mapping require review; no heading link is assigned.'
        table_codes = {e['code'] for e in entries if e['doc'] == doc['id']}
        seen = set()
        for heading in candidates:
            key = (heading['code'], heading['description'])
            if heading['contents'] or heading['code'] in table_codes or key in seen:
                continue
            seen.add(key)
            entries.append({'code': heading['code'], 'description': heading['description'], 'doc': doc['id'],
                            'context': context, 'table_page': 0, 'heading_pages': sorted({h['page'] for h in candidates if not h['contents'] and (h['code'], h['description']) == key}),
                            'source_row': 0, 'context_warning': '', 'evidence': 'heading'})
        # Fail closed if extraction changes or combines wording not on its exact source page.
        for entry in (e for e in entries if e['doc'] == doc['id']):
            source_pages = [entry['table_page']] if entry['table_page'] else entry['heading_pages']
            assert any(quotation(entry['description']) in quotation(pages[n-1]) for n in source_pages), (doc['source'], entry['code'])
    entries.sort(key=lambda e: (order(e['code']), e['doc'], e['table_page'], e['description']))
    identity = '\n'.join(d['id'] + ':' + d['sha256'] for d in documents)
    output = {'schema': 1, 'pack_id': catalog['id'], 'model': model,
              'documents_sha256': hashlib.sha256(identity.encode()).hexdigest(),
              'documents_processed': len(documents), 'audit_status': 'extracted_pending_review',
              'tables': tables, 'entries': entries}
    (ASSETS / f'dtc-{model.lower()}.json').write_text(json.dumps(output, separators=(',', ':')) + '\n')
    codes = sorted({e['code'] for e in entries}, key=order)
    print(model, len(entries), 'source entries;', len(codes), 'codes;', len(tables), 'table pages;', codes[0], 'to', codes[-1],
          '; table rows without a heading:', sum(e['evidence'] == 'table' and not e['heading_pages'] for e in entries))


def extract_private_page_text(task):
    from pypdf import PdfReader
    doc, source, cache = task
    raw = source.read_bytes()
    assert len(raw) == doc['size'] and hashlib.sha256(raw).hexdigest() == doc['sha256'], doc['source']
    reader = PdfReader(source)
    assert len(reader.pages) == doc['pages'], doc['source']
    data = {'sha256': doc['sha256'], 'pages': [page.extract_text() or '' for page in reader.pages]}
    with gzip.open(cache, 'wt', encoding='utf8') as output:
        json.dump(data, output)
    return doc['source']


def cache_private_text(args):
    catalog = json.loads((ASSETS / f'model-{args.model.lower()}.json').read_text())
    root = args.source_root.resolve()
    args.text_cache.mkdir(parents=True, exist_ok=True)
    tasks = []
    for doc in catalog['documents']:
        destination = args.text_cache / (doc['sha256'] + '.json.gz')
        if destination.exists():
            continue
        source = (root / doc['source']).resolve()
        assert source.is_relative_to(root)
        tasks.append((doc, source, destination))
    with concurrent.futures.ProcessPoolExecutor(max_workers=args.workers) as pool:
        for source in pool.map(extract_private_page_text, tasks[:args.limit]):
            print('Cached private source:', source, flush=True)
    remaining = sum(not (args.text_cache / (d['sha256'] + '.json.gz')).exists() for d in catalog['documents'])
    print('Remaining private PDFs:', remaining, flush=True)
    return remaining


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--model', required=True, choices=['VT', 'VX', 'VY'])
    p.add_argument('--text-cache', required=True, type=pathlib.Path)
    p.add_argument('--source-root', type=pathlib.Path, help='Optionally populate the private cache from authorized original PDFs.')
    p.add_argument('--limit', type=int, default=100)
    p.add_argument('--workers', type=int, default=4)
    args = p.parse_args()
    assert not args.text_cache.resolve().is_relative_to(ASSETS.parents[4]), 'Keep full-text caches outside the repository.'
    assert args.limit>0 and 0<args.workers<=16
    if args.source_root and cache_private_text(args):
        return
    build(args.model, args.text_cache)


if __name__ == '__main__':
    main()
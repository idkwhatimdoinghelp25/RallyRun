"""Rebuild offline factual indexes; never copy manual text or PDFs into the app.

Factory: provide an authorized local source root whose children match catalog
`source` paths. Every PDF is verified against the app-pinned catalog. Extraction
requires pypdf; caches make bounded batches resumable. No network or credentials.
Generic: supply upstream codes.json and its pinned Git commit; reserved, malformed,
manufacturer-specific and conflicting entries are omitted, never guessed/fixed.
"""
import argparse
import concurrent.futures
import hashlib
import json
import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets/shed'
CODE = re.compile(r'\b[PBCU][0-9A-F]{4}\b', re.I)
NUMERIC = re.compile(r'\b(?:DTC|DIAGNOSTIC\s+TROUBLE\s+CODE)\s*[:#-]?\s*\(?([0-9]{1,3})\)?\b', re.I)
DIRECT = re.compile(r'\b(?:DTC|DIAGNOSTIC\s+TROUBLE\s+CODE)\s*[:#-]?\s*\(?([PBCU][0-9A-F]{4}|[0-9]{1,3})\)?\b', re.I)


def write(path, value):
    path.write_text(json.dumps(value, separators=(',', ':'), ensure_ascii=True) + '\n', encoding='utf-8')


def extract(task):
    from pypdf import PdfReader
    doc, source, cache = task
    raw = source.read_bytes()
    assert len(raw) == doc['size'] and hashlib.sha256(raw).hexdigest() == doc['sha256'], doc['source']
    reader = PdfReader(source)
    assert len(reader.pages) == doc['pages'], doc['source']
    codes = {}
    text_pages = 0
    for number, page in enumerate(reader.pages, 1):
        text = page.extract_text() or ''
        text_pages += int(len(text.strip()) >= 10)
        found = {m.group(0).upper() for m in CODE.finditer(text)} | {m.group(1) for m in NUMERIC.finditer(text)}
        direct = {m.group(1).upper() for m in DIRECT.finditer(text)}
        for code in sorted(found):
            entry = codes.setdefault(code, {'pages': [], 'labelled': []})
            entry['pages'].append(number)
            if code in direct:
                entry['labelled'].append(number)
    write(cache, {'sha256': doc['sha256'], 'pages': len(reader.pages), 'text_pages': text_pages, 'codes': codes})
    return doc['source']


def factory(args):
    catalog = json.loads((ASSETS / f'model-{args.model.lower()}.json').read_text())
    docs = catalog['documents']
    args.cache.mkdir(parents=True, exist_ok=True)
    if not args.assemble:
        assert args.source_root, '--source-root is required for extraction'
        root = args.source_root.resolve()
        tasks = []
        for doc in docs:
            cache = args.cache / (doc['sha256'] + '.json')
            if cache.exists():
                continue
            source = (root / doc['source']).resolve()
            assert source.is_relative_to(root)
            tasks.append((doc, source, cache))
        with concurrent.futures.ProcessPoolExecutor(max_workers=args.workers) as pool:
            for source in pool.map(extract, tasks[:args.limit]):
                print('Indexed', source, flush=True)
        remaining = sum(not (args.cache / (d['sha256'] + '.json')).exists() for d in docs)
        print('Remaining PDFs:', remaining)
        if remaining:
            return
    codes = {}
    text_pages = 0
    for doc in docs:
        cached = json.loads((args.cache / (doc['sha256'] + '.json')).read_text())
        assert cached['sha256'] == doc['sha256'] and cached['pages'] == doc['pages']
        text_pages += cached['text_pages']
        for code, value in cached['codes'].items():
            codes.setdefault(code, []).append({'doc': doc['id'], 'pages': value['pages'], 'labelled': value['labelled']})
    identity = '\n'.join(d['id'] + ':' + d['sha256'] for d in docs)
    output = {'schema': 1, 'pack_id': catalog['id'], 'model': args.model,
              'documents_sha256': hashlib.sha256(identity.encode()).hexdigest(),
              'documents_scanned': len(docs), 'pages_scanned': sum(d['pages'] for d in docs),
              'text_pages': text_pages, 'codes': dict(sorted(codes.items()))}
    write(ASSETS / f'codes-{args.model.lower()}.json', output)
    print(args.model, len(codes), 'matched code strings;', len(docs), 'verified PDFs')


def generic(args):
    assert re.fullmatch('[0-9a-f]{40}', args.revision)
    source = json.loads(args.source.read_text())
    # Also accepts the local pinned-download envelope, never its credentials/URL.
    if isinstance(source, dict):
        assert source['commit'] == args.revision
        source = source['data']
    candidates = {}
    for row in source:
        code, description = row['Code'], row['Description'].strip()
        if re.fullmatch(r'P[02][0-9A-F]{3}', code) and description and len(description) <= 500 and 'reserved' not in description.lower():
            candidates.setdefault(code, set()).add(description)
    meanings = {code: next(iter(values)) for code, values in sorted(candidates.items()) if len(values) == 1}
    write(ASSETS / 'general-obd.json', {'schema': 1, 'source': 'fabiovila/OBDIICodes',
                                    'revision': args.revision, 'codes': meanings})
    print(len(meanings), 'general P0/P2 reference entries; no inferred manufacturer codes')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='kind', required=True)
    f = sub.add_parser('factory')
    f.add_argument('--model', required=True, choices=['VT', 'VX', 'VY'])
    f.add_argument('--source-root', type=pathlib.Path)
    f.add_argument('--cache', type=pathlib.Path, required=True)
    f.add_argument('--workers', type=int, default=4)
    f.add_argument('--limit', type=int, default=100)
    f.add_argument('--assemble', action='store_true')
    g = sub.add_parser('generic')
    g.add_argument('--source', type=pathlib.Path, required=True)
    g.add_argument('--revision', required=True)
    args = parser.parse_args()
    factory(args) if args.kind == 'factory' else generic(args)


if __name__ == '__main__':
    main()
"""Build offline word-to-PDF-page references from the existing private text cache.

No generated answers, ordered manual prose, diagrams, PDFs or private paths are
bundled. Diagram-directory metadata is explicitly marked, not inferred image OCR.
"""
import argparse
import collections
import gzip
import hashlib
import json
import pathlib
import re

ASSETS=pathlib.Path(__file__).resolve().parents[1]/'app/src/main/assets/shed'
TOKEN=re.compile(r'\b[a-z0-9]{2,32}\b')

def tokens(text):
    return set(TOKEN.findall(text.lower()))

def build(model,cache):
    catalog=json.loads((ASSETS/f'model-{model.lower()}.json').read_text())
    postings=collections.defaultdict(list);pages=[];text_pages=0
    for number,doc in enumerate(catalog['documents']):
        with gzip.open(cache/(doc['sha256']+'.json.gz'),'rt',encoding='utf8') as stream:
            data=json.load(stream)
        assert data['sha256']==doc['sha256'] and len(data['pages'])==doc['pages']
        diagram='/wiadiag/' in ('/'+doc['source'].lower())
        for page,text in enumerate(data['pages'],1):
            words=tokens(text);flags=0
            if len(text.strip())>=10:flags|=1;text_pages+=1
            if '/index/' in doc['source'].lower() or re.search(r'(?m)^\s*CONTENTS\s*$',text):flags|=2
            if diagram:flags|=4;words.update(('wiring','diagram'))
            if re.search(r'\bSPECIFICATIONS?\b',text,re.I):flags|=8
            index=len(pages);pages.append([number,page,flags])
            for word in words:postings[word].append(index)
    encoded={}
    for word,indices in sorted(postings.items()):
        previous=0;deltas=[]
        for index in indices:deltas.append(str(index-previous));previous=index
        encoded[word]=','.join(deltas)
    identity='\n'.join(d['id']+':'+d['sha256'] for d in catalog['documents'])
    output={'schema':1,'model':model,'pack_id':catalog['id'],'status':'source_page_matches_not_verified_answers',
            'documents_sha256':hashlib.sha256(identity.encode()).hexdigest(),
            'documents_scanned':len(catalog['documents']),'pages_scanned':len(pages),'text_pages':text_pages,
            'pages':pages,'terms':encoded}
    raw=(json.dumps(output,separators=(',',':'))+'\n').encode()
    destination=ASSETS/f'search-{model.lower()}.json.gz'
    destination.write_bytes(gzip.compress(raw,mtime=0))
    print(model,'documents',len(catalog['documents']),'pages',len(pages),'terms',len(encoded),'bytes',destination.stat().st_size,flush=True)

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--text-cache',type=pathlib.Path,required=True)
    args=parser.parse_args()
    for model in ('VT','VX','VY'):build(model,args.text_cache)
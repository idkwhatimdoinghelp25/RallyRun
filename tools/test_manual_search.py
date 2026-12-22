"""Offline source-index integrity checks; no model calls, PDFs or network required."""
import gzip
import hashlib
import json
import pathlib
import unittest

ASSETS=pathlib.Path(__file__).resolve().parents[1]/'app/src/main/assets/shed'

def load(model):
    catalog=json.loads((ASSETS/f'model-{model.lower()}.json').read_text())
    with gzip.open(ASSETS/f'search-{model.lower()}.json.gz','rt',encoding='utf8') as stream:
        data=json.load(stream)
    return catalog,data

def positions(data,word):
    result=[];position=0
    for delta in data['terms'].get(word,'').split(','):
        if not delta:continue
        position+=int(delta);result.append(position)
    return result

class ManualSearchTests(unittest.TestCase):
    def test_every_document_page_is_present_in_catalog_order_and_hash_identity_matches(self):
        for model in ('VT','VX','VY'):
            with self.subTest(model=model):
                catalog,data=load(model);documents=catalog['documents']
                identity='\n'.join(doc['id']+':'+doc['sha256'] for doc in documents)
                self.assertEqual(hashlib.sha256(identity.encode()).hexdigest(),data['documents_sha256'])
                self.assertEqual(data['status'],'source_page_matches_not_verified_answers')
                self.assertEqual(data['model'],model);self.assertEqual(data['pack_id'],catalog['id'])
                self.assertEqual(data['documents_scanned'],len(documents));self.assertEqual(data['schema'],1)
                expected=[(number,page) for number,doc in enumerate(documents) for page in range(1,doc['pages']+1)]
                self.assertEqual([(row[0],row[1]) for row in data['pages']],expected)
                self.assertEqual(data['pages_scanned'],len(expected))
                self.assertEqual(data['text_pages'],sum(bool(row[2]&1) for row in data['pages']))
                for number,page,flags in data['pages']:
                    self.assertTrue(0<=flags<=15)
                    self.assertEqual(bool(flags&4),'/wiadiag/' in ('/'+documents[number]['source'].lower()))
    def test_postings_are_bounded_unique_and_strictly_increasing(self):
        for model in ('VT','VX','VY'):
            _,data=load(model)
            for word in data['terms']:
                self.assertRegex(word,r'^[a-z0-9]{2,32}$')
                values=positions(data,word)
                self.assertTrue(values);self.assertEqual(values,sorted(set(values)))
                self.assertGreaterEqual(values[0],0);self.assertLess(values[-1],len(data['pages']))
    def test_vx_plug_gap_source_retains_whole_page_including_both_engine_variants(self):
        catalog,data=load('VX')
        matches=set(positions(data,'spark'))&set(positions(data,'plug'))&set(positions(data,'gap'))
        refs={(catalog['documents'][data['pages'][i][0]]['source'],data['pages'][i][1]) for i in matches}
        self.assertIn(('vxcomm/sect6v6/6d1-3.pdf',2),refs)
    def test_wiring_directory_metadata_provides_only_documented_retrieval_tags(self):
        catalog,data=load('VX')
        for word in ('wiring','diagram'):
            values=set(positions(data,word))
            for i,row in enumerate(data['pages']):
                if row[2]&4:self.assertIn(i,values)
        audio=set(positions(data,'radio'))|set(positions(data,'audio'))|set(positions(data,'stereo'))
        harness=set(positions(data,'harness'))|set(positions(data,'connector'))
        matches=audio&harness&set(positions(data,'wiring'))&set(positions(data,'diagram'))
        self.assertTrue(any(data['pages'][i][2]&4 for i in matches))
    def test_indexes_have_no_ordered_prose_answers_or_private_paths(self):
        expected={'schema','model','pack_id','status','documents_sha256','documents_scanned','pages_scanned','text_pages','pages','terms'}
        for model in ('VT','VX','VY'):
            _,data=load(model)
            self.assertEqual(set(data),expected)
            self.assertTrue(all(isinstance(v,str) and all(c in '0123456789,' for c in v) for v in data['terms'].values()))

if __name__=='__main__':unittest.main(verbosity=2)
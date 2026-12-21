"""Synthetic parser regressions and checked-in manual-register integrity checks."""
import importlib.util
import json
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location('manual_register', ROOT / 'tools/build_manual_register.py')
manual = importlib.util.module_from_spec(spec)
spec.loader.exec_module(manual)


class ManualParserTest(unittest.TestCase):
    def test_table_rows_preserve_numeric_description_and_stop_default_columns(self):
        rows = manual.table_rows('DTC DESCRIPTION\nP1635 5 Volt Reference #1 Circuit Yes\nP1870 Transmission Slipping No\n')
        self.assertEqual(rows, [{'code': 'P1635', 'description': '5 Volt Reference #1 Circuit'},
                                {'code': 'P1870', 'description': 'Transmission Slipping'}])

    def test_continuation_table_does_not_need_a_repeated_column_header(self):
        rows = manual.table_rows('PCM V6 ENGINE AND TRANSMISSION DIAGNOSTIC TROUBLE CODES (DTC) (CONTINUED)\nP0712 Fluid Temperature Low No\nP1870 Transmission Slipping No\n')
        self.assertEqual([r['code'] for r in rows], ['P0712', 'P1870'])

    def test_alarm_history_on_same_page_is_not_a_dtc_table(self):
        rows = manual.table_rows('DTC CODE DESCRIPTION\n1 Serial Data Fault\n2 Sensor Circuit Fault\nALARM CODE DESCRIPTION\n3 Alarm Trigger\n4 Other Trigger\n')
        self.assertEqual([r['code'] for r in rows], ['1', '2'])

    def test_engine_speed_body_number_is_not_a_dtc(self):
        rows = manual.table_rows('DTC DESCRIPTION\n1 Sensor Fault\n2 Module Fault\n500 rpm is the idle threshold\n')
        self.assertEqual([r['code'] for r in rows], ['1', '2'])

    def test_adjacent_body_paragraph_is_not_part_of_the_last_definition(self):
        rows = manual.table_rows('DTC DESCRIPTION\nB2002 Signal Fault\nB2009 EEPROM Checksum Error\nThere are twenty other codes.\n')
        self.assertEqual(rows[-1]['description'], 'EEPROM Checksum Error')

    def test_wrapped_description_keeps_qualifier(self):
        rows = manual.table_rows('DTC DESCRIPTION\nP0012 No revolutions per minute signal – normal when engine is not\nrunning\nNo\nP0101 Mass Air Flow Out Of Range Yes\n')
        self.assertEqual(rows[0]['description'], 'No revolutions per minute signal – normal when engine is not running')

    def test_wrapped_source_hyphen_is_preserved_and_set_conditions_are_not_truncated_definitions(self):
        rows = manual.table_rows('DTC DESCRIPTION\n3 Power steering Open Circuit -\nsets when the feedback is low\n4 Power Steering Short Circuit\n')
        self.assertEqual(rows[0]['description'], 'Power steering Open Circuit')
        rows = manual.table_rows('DTC DESCRIPTION\n67 Torque Converter Clutch Enable Solenoid Circuit -\nFault\nYes\n69 Converter Clutch Stuck On No\n')
        self.assertEqual(rows[0]['description'], 'Torque Converter Clutch Enable Solenoid Circuit - Fault')

    def test_body_mentions_are_not_heading_definitions(self):
        self.assertEqual(manual.headings('DTC P0101 will set if the voltage is low.\n'), [])
        self.assertEqual(manual.headings('DTC 82 WILL SETS IF\n'), [])
        self.assertEqual(manual.headings('TABLE A-2 NO SERIAL DATA, WILL NOT FLASH DTC P0012, LAMP ON STEADY\n'), [])

    def test_adjacent_dtc_headings_stay_separate(self):
        rows = manual.headings('DTC P0351 IGNITION CONTROL #1 CIRCUIT DTC P0352 IGNITION CONTROL #2 CIRCUIT\nCIRCUIT DESCRIPTION\n')
        self.assertEqual([r['code'] for r in rows], ['P0351', 'P0352'])
        self.assertNotIn('P0352', rows[0]['description'])

    def test_chart_column_headers_are_not_heading_descriptions(self):
        rows = manual.headings('DTC P1351 IGNITION ELECTRONIC SPARK TIMING CIRCUIT FAULT\nSTEP VALUE YES NO\n')
        self.assertNotIn('STEP', rows[0]['description'])

    def test_abs_and_tcs_table_context_is_kept_separate(self):
        self.assertNotEqual(manual.page_context('ABS DIAGNOSTIC TROUBLE CODES\nDTC CODE DESCRIPTION\n', 'Brakes'),
                            manual.page_context('ABS/TCS DIAGNOSTIC TROUBLE CODES\nDTC CODE DESCRIPTION\n', 'Brakes'))

    def test_numeric_code_order_is_not_lexicographic(self):
        self.assertEqual(sorted(['P0101', '12', '1', 'P0012', '9'], key=manual.order), ['1', '9', '12', 'P0012', 'P0101'])


class ManualAssetsTest(unittest.TestCase):
    def load(self, name):
        return json.loads((manual.ASSETS / name).read_text())

    def test_automated_audit_report_is_bound_to_current_assets_and_does_not_claim_completion(self):
        import hashlib
        report=json.loads((ROOT / 'docs/MANUAL_AUDIT_REPORT.json').read_text())
        self.assertEqual(report['audit_status'],'incomplete')
        self.assertEqual(report['method'],'automated_cached_text_reconciliation')
        self.assertEqual([r['model'] for r in report['models']],['VT','VX','VY'])
        for record in report['models']:
            model=record['model'].lower()
            for kind in ['catalog','register']:
                name=('model-' if kind=='catalog' else 'dtc-')+model+'.json'
                self.assertEqual(record[kind+'_sha256'],hashlib.sha256((manual.ASSETS/name).read_bytes()).hexdigest())
            data=self.load('dtc-'+model+'.json')
            self.assertEqual(record['descriptions_quoted_on_source_page'],len(data['entries']))
            self.assertEqual(record['heading_links_reconciled'],sum(len(r['heading_pages']) for r in data['entries']))
            self.assertEqual(record['table_pages_reconciled'],len(data['tables']))
            self.assertEqual(record['table_rows_without_procedure_heading'],sum(r['evidence']=='table' and not r['heading_pages'] for r in data['entries']))
            self.assertEqual(sum(t['rows'] for t in record['detected_tables']),sum(len(t['codes']) for t in data['tables']))
            self.assertTrue(all(t['applicability_review']=='pending' for t in record['detected_tables']))

    def test_every_detected_table_row_has_an_entry_and_every_page_is_in_its_pdf(self):
        from collections import Counter
        for model in ['vt', 'vx', 'vy']:
            data = self.load('dtc-' + model + '.json')
            docs = {d['id']: d for d in self.load('model-' + model + '.json')['documents']}
            self.assertEqual(data['audit_status'], 'extracted_pending_review')
            expected = Counter((t['doc'], t['page'], c) for t in data['tables'] for c in t['codes'])
            actual = Counter((r['doc'], r['table_page'], r['code']) for r in data['entries'] if r['evidence'] == 'table')
            self.assertEqual(expected, actual)
            for table in data['tables']:
                rows = sorted((r for r in data['entries'] if r['doc'] == table['doc'] and r['table_page'] == table['page']), key=lambda r: r['source_row'])
                self.assertEqual([r['source_row'] for r in rows], list(range(1, len(table['codes'])+1)))
                self.assertEqual([r['code'] for r in rows], table['codes'])
            for row in data['entries']:
                doc = docs[row['doc']]
                self.assertNotIn('/index/', doc['source'].lower())
                self.assertTrue(row['table_page'] or row['heading_pages'])
                for page in ([row['table_page']] if row['table_page'] else []) + row['heading_pages']:
                    self.assertTrue(1 <= page <= doc['pages'])

    def test_vx_v6_both_table_pages_are_inventoried(self):
        data = self.load('dtc-vx.json')
        doc = next(d for d in self.load('model-vx.json')['documents'] if d['source'] == 'vxcomm/sect6v6/6c12a.pdf')
        tables = [t for t in data['tables'] if t['doc'] == doc['id']]
        self.assertEqual([(t['page'], len(t['codes'])) for t in tables], [(27, 39), (28, 24)])
        rows = [r for r in data['entries'] if r['doc'] == doc['id']]
        self.assertTrue(any(r['code'] == 'P0012' and 'normal when engine is not running' in r['description'] for r in rows))

    def test_unknowns_and_unused_slots_are_not_filled_from_outside_sources(self):
        for model in ['vt', 'vx', 'vy']:
            rows = self.load('dtc-' + model + '.json')['entries']
            self.assertFalse(any(r['code'] == 'P0300' for r in rows))
        self.assertTrue(any(r['code'] == '94' and 'Not Used' in r['description'] for r in self.load('dtc-vy.json')['entries']))

    def test_duplicate_source_code_rows_keep_order_without_invented_engine_links(self):
        rows = sorted((r for r in self.load('dtc-vy.json')['entries'] if r['code']=='73' and r['table_page']==84), key=lambda r: r['source_row'])
        self.assertEqual(len(rows), 2)
        self.assertTrue(rows[0]['description'].startswith('Spark Retard'))
        self.assertTrue(rows[1]['description'].startswith('Requested Torque'))
        self.assertTrue(all(not r['heading_pages'] and 'multiple rows' in r['context_warning'] for r in rows))


if __name__ == '__main__':
    unittest.main()
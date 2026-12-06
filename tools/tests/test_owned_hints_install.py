"""Installation and lexical provenance gates after the runtime subset conversion."""
import copy
import json
from pathlib import Path
import tempfile
import unittest
from tools import build_owned_hints as owned
from tools.owned_hints import sha
from tools.tests.short15_history import copy_historical_data

class OwnedHintsInstallTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.historical = Path(temporary.name)
        copy_historical_data(self.historical, ('words.txt', 'campaign.json', 'manifest.json'))

    def test_categories_and_both_t6_pools_remain_independent_of_runtime_texts(self):
        copy_historical_data(self.historical, ('words.txt', 'campaign.json', 'manifest.json'),
                             profile='short15-all-stars-v1')
        candidate, index, metadata, _ = owned.inputs(self.historical)
        campaign = json.loads((self.historical / 'campaign.json').read_text())
        tasks = [task for level in campaign['levels'] for task in level['tasks'] if task['type'] == 'T6']
        self.assertEqual([('animals', 2, 25), ('professions', 4, 18)],
                         [(t['category'], t['n'], len(t['words'])) for t in tasks])
        for task in tasks:
            self.assertTrue(all(metadata[word]['category'] == task['category'] for word in task['words']))
        self.assertEqual('CC-BY-SA-4.0', index['license'])
        self.assertEqual([], index['screening']['suspicious_matches'])
        self.assertEqual(68, len(candidate['entries']))

    def test_missing_leaking_or_changed_source_is_rejected(self):
        source=json.loads(owned.CANDIDATE.read_text())
        for mode in ('missing','leak','changed'):
            value=copy.deepcopy(source);entry=next(e for e in value['entries'] if any(r['type']=='T4' for r in e['roles']))
            if mode=='missing':value['entries'].remove(entry)
            else:entry['hint']=entry['word'] if mode=='leak' else 'Новый синтетический текст без разрешения.'
            with tempfile.TemporaryDirectory() as temp:
                p=Path(temp)/'owned_hints.json';p.write_text(json.dumps(value,ensure_ascii=False))
                with self.assertRaises(ValueError):owned.inputs(self.historical,p)

    def test_lexical_index_cannot_carry_hidden_prose_or_changed_sources(self):
        index=json.loads(owned.INDEX.read_text())
        altered=copy.deepcopy(index);altered['hidden_prose']='Посторонний текст.'
        free=copy.deepcopy(index);free['word_metadata']['артист']['category_source']='Синтетическое чужое описание.'
        for value in (altered,free):
            with tempfile.TemporaryDirectory() as temp:
                p=Path(temp)/'index.json';p.write_text(json.dumps(value,ensure_ascii=False))
                with self.assertRaises(ValueError):owned.inputs(self.historical,index_path=p)

    def test_reduced_campaign_cannot_reduce_historical_contract_coverage(self):
        campaign = json.loads((self.historical / 'campaign.json').read_bytes())
        level = next(row for row in campaign['levels'] if any(t['type'] == 'T4' for t in row['tasks']))
        level['tasks'] = [task for task in level['tasks'] if task['type'] != 'T4']
        with tempfile.TemporaryDirectory() as temp:
            directory = Path(temp)
            (directory / 'campaign.json').write_bytes(owned.encoded(campaign))
            manifest = json.loads((self.historical / 'manifest.json').read_bytes())
            manifest['campaign_source']['sha256'] = sha(directory / 'campaign.json')
            (directory / 'manifest.json').write_bytes(owned.encoded(manifest))
            with self.assertRaisesRegex(ValueError, 'differ from approved contract'):
                owned.verify(directory)

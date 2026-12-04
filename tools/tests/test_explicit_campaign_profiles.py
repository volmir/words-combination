"""Shared Python/JVM campaign vectors and editorial assembly checks."""
from copy import deepcopy
from pathlib import Path
import json
import sys
import tempfile
import unittest

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
import campaign_profiles
import campaign_review_import
import validate_campaign


class ExplicitCampaignTest(unittest.TestCase):
    def setUp(self):
        self.vectors = json.loads((TOOLS / 'campaign_explicit_vectors.json').read_text(encoding='utf-8'))
        self.campaign = self.vectors['campaign']
        self.profile = campaign_profiles.get(self.vectors['profile'])
        self.words = self.vectors['dictionary']
        self.category_words = self.vectors['categoryWords']
        self.familiar = self.vectors['familiar']

    def validate(self, campaign):
        return validate_campaign.validate_editorial_campaign(
            campaign, self.profile, self.words, self.category_words, self.familiar)

    def test_shared_runtime_vectors_and_distinct_witness(self):
        report = self.validate(self.campaign)
        self.assertEqual(len(self.campaign['levels']), report['r_combinations_checked'])
        self.assertEqual(self.vectors['expectedAnswers'], report['levels'][0]['answers'])
        rows = {task['id']: task for level in report['levels'] for task in level['tasks']}
        for key, expected in self.vectors['expectedTasks'].items():
            with self.subTest(task=key):
                self.assertEqual(expected, {field: rows[key][field] for field in expected})
        t9 = rows['l2-t9']
        self.assertEqual(5, t9['coverage'])
        self.assertGreater(len(t9['accepted']), t9['coverage'])
        self.assertEqual(self.vectors['expectedT9Witness'], t9['witness'])

    def test_shared_negative_vectors(self):
        for example in self.vectors['negative']:
            with self.subTest(example=example):
                campaign = deepcopy(self.campaign)
                row = campaign['levels'][example['level'] - 1]
                if 'task' in example:
                    row = next(task for task in row['tasks'] if task['id'] == example['task'])
                row[example['field']] = example['value']
                with self.assertRaisesRegex(ValueError, example['pythonError']):
                    self.validate(campaign)

    def test_editorial_contracts(self):
        campaign = deepcopy(self.campaign)
        campaign['introductions'][0]['levelNumber'] = 2
        with self.assertRaisesRegex(ValueError, 'first occurrence'):
            self.validate(campaign)

        campaign = deepcopy(self.campaign)
        campaign['levels'][0].pop('initialHintBudget')
        with self.assertRaisesRegex(ValueError, 'explicit integer initialHintBudget'):
            self.validate(campaign)

        campaign = deepcopy(self.campaign)
        campaign['levels'][2]['tasks'][3]['excludedWords'] = ['ка']
        with self.assertRaisesRegex(ValueError, 'invalid excludedWords'):
            self.validate(campaign)

        campaign = deepcopy(self.campaign)
        campaign['levels'][2]['excludedHintTargets'] = ['рак', 'кот']
        with self.assertRaisesRegex(ValueError, 'excluded assigned target'):
            self.validate(campaign)

        self.category_words['animals'].append('ток')
        with self.assertRaisesRegex(ValueError, 'complete eligible local list'):
            self.validate(self.campaign)
        self.category_words['animals'].remove('ток')

        self.familiar.pop()
        with self.assertRaisesRegex(ValueError, '6 answers including 4 familiar'):
            self.validate(self.campaign)

    def test_groups_do_not_change_budgets_or_answer_pools(self):
        campaign = deepcopy(self.campaign)
        campaign['stages'] = [
            dict(number=4, firstLevel=1, lastLevel=4, titleKey='stage_warmup'),
            dict(number=11, firstLevel=5, lastLevel=10, titleKey='stage_master'),
        ]
        campaign['levels'][0]['stage'] = 4
        self.assertEqual(self.validate(self.campaign), self.validate(campaign))
        campaign['stages'][1]['firstLevel'] = 4
        with self.assertRaisesRegex(ValueError, 'ordered and contiguous'):
            self.validate(campaign)

    def test_registry_and_legacy_generator_boundary(self):
        self.assertEqual(
            {'short10-all-stars-v1': 10, 'normal15-all-stars-v1': 15, 'long20-all-stars-v1': 20},
            {name: campaign_profiles.get(name)['levels'] for name in campaign_profiles.names()
             if name not in campaign_profiles.legacy_names()})
        with self.assertRaisesRegex(ValueError, 'campaign_review_import.py --candidate'):
            campaign_profiles.selection_config_for(self.profile['id'], {})
        self.assertEqual(49, campaign_profiles.get('short15-release-v1')['max_stars'])

    def test_cli_stages_deterministically_with_a_noninstallable_report(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = deepcopy(self.campaign)
            source.pop('introductions')
            source.pop('stages')
            (root / 'source.json').write_text(json.dumps(source), encoding='utf-8')
            (root / 'words.txt').write_text('\n'.join(self.words) + '\n', encoding='utf-8')
            (root / 'categories.json').write_text(json.dumps(self.category_words), encoding='utf-8')
            (root / 'familiarity.txt').write_text(
                ''.join('2\n' if word in self.familiar else '0\n' for word in self.words), encoding='utf-8')
            args = ['--root', str(root), '--candidate', 'source.json', '--profile', self.profile['id'],
                    '--words', 'words.txt', '--category-words', 'categories.json',
                    '--familiarity', 'familiarity.txt', '--output', 'review']
            self.assertEqual(0, campaign_review_import.main(args))
            candidate_path = root / 'review/campaign.candidate.json'
            report_path = root / 'review/campaign_validation.json'
            previous = (candidate_path.read_bytes(), report_path.read_bytes())
            expected = {**self.campaign, 'maxStars': sum(len(level['tasks']) for level in self.campaign['levels'])}
            self.assertEqual(expected, json.loads(previous[0]))
            report = json.loads(previous[1])
            self.assertIs(report['installable'], False)
            self.assertEqual(campaign_review_import.sha256_file(candidate_path), report['candidate_sha256'])
            self.assertEqual(0, campaign_review_import.main(args))
            self.assertEqual(previous, (candidate_path.read_bytes(), report_path.read_bytes()))

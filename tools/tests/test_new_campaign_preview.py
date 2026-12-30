import copy
import json
from pathlib import Path
import sys
import unittest

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))

import campaign_profiles as profiles
from multi_campaign_package import IDS
import preview_new_campaigns as preview
from validate_campaign import first_introductions, validate_editorial_campaign


class NewCampaignPreviewTest(unittest.TestCase):
    def setUp(self):
        fixture = TOOLS.parent / 'app/src/androidTest/assets/nc01-single-task.json'
        self.trials = json.loads(fixture.read_text(encoding='utf-8'))['campaign']
        self.trials_profile = profiles.get_preview('trials9-all-stars-v1')
        self.themes_profile = profiles.get_preview('themes10-all-stars-v1')
        topics = ('animals', 'birds', 'fish', 'insects', 'plants', 'fruits',
                  'vegetables', 'food', 'drinks', 'cooking')
        levels = [
            dict(number=i, word=f'акртода{letter}', requiredStars=1, initialHintBudget=4,
                 tasks=[dict(type='T6', id=f'theme-{i}', category=topic, n=1, words=[f'а{letter}р'])])
            for i, (topic, letter) in enumerate(zip(topics, 'бвгежзийкл', strict=True), 1)
        ]
        self.themes = dict(version=2, countMinLength=4, stages=[], maxStars=10, levels=levels)
        self.themes['introductions'] = first_introductions(self.themes)

    def test_approved_specialized_profiles_match_preview_profiles(self):
        self.assertEqual(('short10', 'normal15', 'long20'), tuple(IDS))
        for profile in (self.themes_profile, self.trials_profile):
            with self.subTest(profile=profile['id']):
                self.assertIn(profile['id'], profiles.names())
                self.assertEqual(profile, profiles.get(profile['id']))
                with self.assertRaises(ValueError):
                    profiles.legacy_only(profile)
                self.assertFalse(profile['require_t1_progression'])
                self.assertTrue(preview.diagnostic_bands(profile))
        self.assertTrue(profiles.get('short10-all-stars-v1')['require_t1_progression'])
        self.assertFalse(profiles.get('normal15-all-stars-v1')['require_t1_progression'])
        self.assertTrue(profiles.get('long20-all-stars-v1')['require_t1_progression'])

    def test_both_shapes_work_without_stages_or_first_level_t1(self):
        self.assertEqual([], self.trials['stages'])
        self.assertEqual(9, preview.validate_structure(self.trials, self.trials_profile))
        self.assertEqual(10, preview.validate_structure(self.themes, self.themes_profile))
        categories = {task['category']: task['words'] for level in self.themes['levels'] for task in level['tasks']}
        words = [level['word'] for level in self.themes['levels']] + [word for pool in categories.values() for word in pool]
        report = validate_editorial_campaign(self.themes, self.themes_profile, words, categories)
        self.assertEqual(10, report['r_combinations_checked'])
        self.assertTrue(all(len(row['witness']) == 1 for row in report['levels']))

    def test_generic_validation_still_checks_stage_reference_and_required_stars(self):
        campaign = copy.deepcopy(self.trials)
        campaign['levels'][0]['stage'] = 1
        with self.assertRaisesRegex(ValueError, 'Inconsistent visual group'):
            preview.validate_structure(campaign, self.trials_profile)
        del campaign['levels'][0]['stage']
        campaign['levels'][0]['requiredStars'] = 0
        with self.assertRaisesRegex(ValueError, 'R=M'):
            preview.validate_structure(campaign, self.trials_profile)

    def test_t5_rejects_repeated_exclusions(self):
        level = next(level for level in self.trials['levels'] if level['tasks'][0]['type'] == 'T5')
        task, = level['tasks']
        excluded_word = level['word'][:-1]
        task['excludedWords'] = [excluded_word]
        self.assertEqual(9, preview.validate_structure(self.trials, self.trials_profile))
        task['excludedWords'].append(excluded_word)
        with self.assertRaisesRegex(ValueError, 'invalid excludedWords'):
            preview.validate_structure(self.trials, self.trials_profile)

    def test_rejects_lost_task_type_and_an_extra_task_at_r_equals_m(self):
        campaign = copy.deepcopy(self.trials)
        campaign['levels'][1]['tasks'][0]['type'] = 'T1'
        campaign['introductions'] = first_introductions(campaign)
        with self.assertRaisesRegex(ValueError, 'expected task counts'):
            preview.validate_structure(campaign, self.trials_profile)

        campaign = copy.deepcopy(self.themes)
        campaign['levels'][0]['tasks'].append(dict(type='T1', id='extra', n=1))
        campaign['levels'][0]['requiredStars'] = 2
        campaign['maxStars'] = 11
        campaign['introductions'] = first_introductions(campaign)
        with self.assertRaisesRegex(ValueError, 'exactly one task'):
            preview.validate_structure(campaign, self.themes_profile)

    def test_profile_requires_matching_size_and_full_diagnostic_bands(self):
        with self.assertRaisesRegex(ValueError, 'Expected 10 levels'):
            preview.validate_structure(self.trials, self.themes_profile)
        del self.trials_profile['diagnostic_bands_by_type']['T9']
        with self.assertRaisesRegex(ValueError, 'entire profile'):
            preview.diagnostic_bands(self.trials_profile)


if __name__ == '__main__':
    unittest.main()

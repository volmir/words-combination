"""Проверки одиночных заданий и действующих профилей на общей фикстуре."""
import json
from pathlib import Path
import sys
import unittest

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
import campaign_profiles
from campaign_rules import TASK_TYPES, task_accepted, task_coverage, task_needed
from validate_campaign import answers_for, first_introductions, validate_editorial_campaign, validate_explicit_structure


class SingleTaskCampaignTest(unittest.TestCase):
    def setUp(self):
        path = TOOLS.parent / 'app/src/androidTest/assets/nc01-single-task.json'
        with path.open(encoding='utf-8') as file:
            self.fixture = json.load(file)
        self.campaign = self.fixture['campaign']

    def test_each_single_task_reaches_its_threshold_on_the_shared_route(self):
        self.assertEqual([], self.campaign['stages'])
        self.assertEqual(9, len(self.campaign['levels']))
        self.assertEqual(first_introductions(self.campaign), self.campaign['introductions'])
        self.assertEqual(TASK_TYPES, {level['tasks'][0]['type'] for level in self.campaign['levels']})
        for level, route in zip(self.campaign['levels'], self.fixture['routes'], strict=True):
            task, = level['tasks']
            with self.subTest(task=task['type']):
                self.assertEqual(1, level['requiredStars'])
                answers = answers_for(level['word'], self.fixture['dictionary'])
                self.assertLessEqual(set(route['words']), answers)
                accepted = task_accepted(task, answers)
                counts = [task_coverage(task, accepted.intersection(route['words'][:end]))
                          for end in range(1, len(route['words']) + 1)]
                self.assertEqual(route['counts'], counts)
                self.assertTrue(all(count < task_needed(task) for count in counts[:-1]))
                self.assertEqual(task_needed(task), counts[-1])

    def test_t1_and_fixed_counts_belong_to_installed_profiles(self):
        for profile in ('short10-all-stars-v1', 'normal15-all-stars-v1', 'long20-all-stars-v1'):
            with self.subTest(profile=profile), self.assertRaisesRegex(ValueError, 'Expected [0-9]+ levels'):
                validate_explicit_structure(self.campaign, campaign_profiles.get(profile))

        # Fit the ordinary profile's count while retaining the nine fixture levels verbatim.
        # The added levels are only here to exercise the existing profile gates without registration.
        extras = ['крокодил', 'блокировка', 'восьмилетка', 'балалайка', 'скакалка', 'марафонец']
        levels = self.campaign['levels'] + [
            dict(number=number, word=word, requiredStars=1, initialHintBudget=4,
                 tasks=[dict(type='T1', id=f'padding-{number}', n=1)])
            for number, word in enumerate(extras, 10)
        ]
        candidate = dict(self.campaign, levels=levels, maxStars=len(levels))
        normal = campaign_profiles.get('normal15-all-stars-v1')
        self.assertEqual(15, validate_explicit_structure(candidate, normal))

        short = campaign_profiles.get('short10-all-stars-v1')
        with self.assertRaisesRegex(ValueError, 'L1: T1 is required'):
            validate_explicit_structure(dict(candidate, levels=levels[:10], maxStars=10), short)

        # The actual editorial witness and category checks still run for all 15 levels.
        extra_answers = ['кролик', 'скалка', 'фараон', 'кабала', 'метла']
        dictionary = self.fixture['dictionary'] + extras + extra_answers
        category = {'animals': ['кот', 'крот', 'рак']}
        result = validate_editorial_campaign(candidate, normal, dictionary, category, dictionary)
        self.assertEqual(15, result['r_combinations_checked'])
        self.assertEqual(15, result['max_stars'])

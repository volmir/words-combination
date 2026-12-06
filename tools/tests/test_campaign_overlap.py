import itertools
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import campaign_joint_witness as joint
import campaign_overlap as overlap
from campaign_rules import task_accepted, task_coverage, task_needed, task_witness
from validate_campaign import BANNED, answers_for


def task(kind, **fields):
    return dict(type=kind, id=kind.lower(), **fields)


def example(source, dictionary, tasks, *, excluded=()):
    level = dict(number=9, word=source, tasks=tasks, excludedHintTargets=list(excluded))
    answers = answers_for(source, dictionary)
    scores = dict.fromkeys(answers, 3)
    pools = [task_accepted(item, answers) for item in tasks]
    accepted = []
    for item, pool in zip(tasks, pools):
        hint = task_coverage(item, pool - set(excluded) - BANNED)
        accepted.append(dict(id=item['id'], needed=task_needed(item), accepted=sorted(pool),
                             coverage=task_coverage(item, pool), hint_coverage=hint,
                             familiar_hint_coverage=hint))
    witness = sorted(set().union(*(task_witness(item, pool) for item, pool in zip(tasks, pools))))
    texts = {word: 'Авторская загадка' for item in tasks if item['type'] == 'T4' for word in item['targets']}
    return overlap.level_report(level, dict(answers=sorted(answers), witness=witness, tasks=accepted),
                                scores, 4, texts, 'short10')


class CampaignOverlapTest(unittest.TestCase):
    def test_fixed_t4_has_priority_over_anchor_t3_and_t1_is_background(self):
        row = example('альтернатива', ['тень', 'талант', 'талер', 'вена'], [
            task('T1', n=2), task('T2', n=2, letter='т'),
            task('T3', minLength=6, hintTarget='талант'), task('T4', targets=['тень']),
        ])
        self.assertIn('t1', next(role for role in row['fixed_roles'] if role['word'] == 'тень')['other_task_ids'])
        self.assertEqual({('тень', 'fixed_t4', 'blocking'), ('талант', 'anchor_t3', 'investigate')},
                         {(item['words'][0], item['code'], item['priority']) for item in row['findings']
                          if item['code'] in {'fixed_t4', 'anchor_t3'}})
        self.assertEqual(['тень'], [item['words'][0] for item in row['findings'] if item['priority'] == 'blocking'])
        self.assertEqual(2, row['joint']['exact'])

    def test_t4_t5_t6_direct_triple_and_min_length(self):
        dictionary = ['котик', 'кот', 'скот', 'ротик']
        tasks = [task('T4', targets=['котик', 'кот']), task('T5', n=1, minLength=5, ending='тик'),
                 task('T6', n=1, category='animals', words=['кот', 'котик', 'скот'])]
        row = example('котировщик', dictionary, tasks)
        self.assertEqual(['котик'], row['triples'][0]['words'])
        self.assertEqual(1, row['triples'][0]['contributions'][0]['forced_towards_threshold'])
        fixed = {(item['words'][0], item['tasks'][1]['type']) for item in row['findings']
                 if item['priority'] == 'blocking'}
        self.assertEqual({('котик', 'T5'), ('котик', 'T6'), ('кот', 'T6')}, fixed)
        self.assertTrue(any(item['code'] == 'theme_letter_or_ending' for item in row['findings']))
        length = example('котировщик', dictionary, [
            task('T4', targets=['кот']), task('T5', n=1, minLength=4, ending='от'),
        ])
        self.assertEqual([], length['pairs'][0]['words'])
        self.assertEqual([], length['findings'])

    def test_t5_suffix_and_t2_initial_can_visibly_imply_t7(self):
        row = example('котировщик', ['котик', 'кот', 'ротик'], [
            task('T2', n=1, letter='к'), task('T5', n=2, minLength=5, ending='тик'),
            task('T7', n=1, letter='к'),
        ])
        self.assertEqual({('T2', 'T7'), ('T5', 'T7')},
                         {tuple(item['type'] for item in finding['tasks']) for finding in row['findings']
                          if finding['code'] == 'visible_implication'})

    def test_t9_uses_distinct_initials_and_no_conflict(self):
        row = example('котировщик', ['котик', 'кот', 'ротик', 'кит', 'рот', 'ко'], [
            task('T1', n=1), task('T4', targets=['кот', 'котик']), task('T9', n=2),
        ], excluded=['кит'])
        result = row['tasks'][2]
        self.assertEqual((5, 2, 0, 4, 2), tuple(result[key] for key in
                         ('accepted_size', 'coverage', 'reserve', 'hint_target_size', 'hint_coverage')))
        t9 = row['t9_initial_coverage']
        self.assertEqual(['к'], t9['fixed_initials'])
        self.assertEqual(['к', 'р'], t9['witness_initials'])
        self.assertEqual(1, t9['remaining_after_fixed'])
        self.assertEqual(3, row['joint']['exact'])
        self.assertEqual([], row['findings'])

    def test_normalization_and_t3_exclusions_leave_general_acceptance_intact(self):
        row = example('КОВЁР ГИГАНТ', ['КОВЁР', 'Ковёр', 'КОРГИ', 'КРОВ', 'КО'], [
            task('T1', n=1), task('T2', n=1, letter='к'),
            task('T3', minLength=5, hintTarget='корги', excludedWords=['ковер']),
        ], excluded=['ковер'])
        self.assertEqual(['ковер', 'корги', 'кров'], row['tasks'][0]['accepted'])
        self.assertEqual(['корги', 'кров'], row['tasks'][0]['hint_targets'])
        self.assertEqual(['корги'], row['tasks'][2]['accepted'])
        self.assertEqual(['корги'], row['pairs'][2]['words'])

    def test_empty_pools_have_no_ratio_or_feasible_witness(self):
        row = example('котировщик', ['кот'], [task('T2', n=1, letter='р'), task('T5', n=1, minLength=4, ending='ик')])
        pair = row['pairs'][0]
        self.assertIsNone(pair['containment'])
        self.assertIsNone(pair['jaccard'])
        self.assertEqual('empty_pool', pair['containment_reason'])
        self.assertEqual('empty_pool', pair['jaccard_reason'])
        self.assertIsNone(pair['contributions'][0]['forced_towards_threshold'])
        self.assertEqual('unreachable', row['joint']['status'])

    def test_t3_exclusion_prevents_a_visible_implication(self):
        row = example('ковергитар', ['КОВЁР', 'Ковёр', 'корги'], [
            task('T8', n=1, minLength=5),
            task('T3', minLength=5, hintTarget='корги', excludedWords=['ковер']),
        ])
        implications = [tuple(task['type'] for task in item['tasks']) for item in row['findings']
                        if item['code'] == 'visible_implication']
        self.assertEqual([('T3', 'T8')], implications)

    def test_exact_owner_exception_and_historical_diagnostic(self):
        row = example('котировщик', ['котик', 'кот'], [task('T4', targets=['котик']), task('T2', n=1, letter='к')])
        inputs = dict(slot='short10', candidate='a' * 64, words='c' * 64)
        historical = overlap.apply_policy([row], inputs, baseline=True, decision=None)
        self.assertEqual('investigate', historical['diagnostic_status'])
        self.assertEqual([], historical['accepted_exceptions'])
        pending = overlap.apply_policy([row], inputs, baseline=False, decision=None)
        self.assertEqual('blocked', pending['diagnostic_status'])
        key, = pending['unaccepted_blocking']
        decision = dict(schema=overlap.DECISION_SCHEMA, decision='approved', approved_on='2026-12-06',
                        scope=pending['scope'], exceptions={key: dict(reason='Причина', alternatives='Варианты',
                                                                      decision_ref='Решение владельца')})
        self.assertEqual('accepted', overlap.apply_policy([row], inputs, baseline=False,
                                                          decision=decision)['diagnostic_status'])
        with self.assertRaisesRegex(ValueError, 'exact'):
            overlap.apply_policy([row], dict(inputs, words='d' * 64), baseline=False, decision=decision)
        with self.assertRaisesRegex(ValueError, 'stale'):
            overlap.apply_policy([dict(row, findings=[])], inputs, baseline=False, decision=decision)
        with self.assertRaisesRegex(ValueError, 'Historical'):
            overlap.apply_policy([row], inputs, baseline=True, decision=decision)

    def test_budgeted_joint_solver_matches_brute_force_and_keeps_bounds(self):
        words = ['бак', 'банка', 'балка', 'барс', 'табак', 'рак', 'краб', 'кабан']
        familiar = {'бак', 'банка', 'табак', 'рак'}
        tasks = [task('T1', n=3), task('T2', n=2, letter='б'), task('T9', n=3),
                 task('T4', targets=['балка', 'бак'])]
        pools = [task_accepted(item, words) for item in tasks]
        needed = tuple(map(task_needed, tasks))
        routes = [route for n in range(len(words) + 1) for route in itertools.combinations(words, n)
                  if all(have >= need for have, need in zip(joint.coverage(tasks, pools, route), needed))]
        length, rare_at_shortest = min((len(route), len(set(route) - familiar)) for route in routes)
        rare = min(len(set(route) - familiar) for route in routes)
        result = joint.bounds(tasks, pools, words, familiar)
        self.assertEqual(length, result['exact'])
        self.assertEqual(rare_at_shortest, result['min_unfamiliar_at_shortest'])
        self.assertEqual(rare, result['min_unfamiliar']['exact'])
        bounded = joint.bounds(tasks, pools, words, familiar, limit=1)
        self.assertLessEqual(bounded['lower'], length)
        self.assertLessEqual(length, bounded['upper'])
        self.assertTrue(bounded['search_limited'])
        self.assertIsNone(bounded['exact'])


if __name__ == '__main__':
    unittest.main()

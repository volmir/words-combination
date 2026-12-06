"""Synthetic BAL inputs and Python/JVM result contract."""
import copy
from pathlib import Path
import hashlib
import json
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import campaign_balance_metrics as metrics
import evaluate_campaign as evaluation
import simulate_campaign as legacy


class CampaignBalanceTest(unittest.TestCase):
    def setUp(self):
        self.config = evaluation.load_config(evaluation.CONFIG)

    def test_seed_vectors_disjoint_and_independent_of_position(self):
        key = metrics.board_key('short10', 'самолетка')
        self.assertEqual(17667317442116374081, metrics.trial_seed(2026120601, key, 0))
        used = set()
        plan = self.config['seed_plan']
        for slot in ('short10', 'normal15'):
            for source in ('самолетка', 'синтетика'):
                for root in plan['comparison'] + plan['verification']:
                    metrics.seed_fingerprint(slot, source, root, 500, used)
        self.assertEqual(8000, len(used))
        with self.assertRaisesRegex(ValueError, 'collision'):
            metrics.seed_fingerprint('short10', 'самолетка', 2026120601, 500, used)

    def test_matrix_has_one_factor_sensitivity(self):
        cells = list(evaluation.scenarios(self.config))
        self.assertEqual(30, len({cell['id'] for cell in cells}))
        ordinary = [cell for cell in cells if cell['sensitivity'] is None]
        self.assertEqual(18, len({(cell['cohort'], cell['strategy'], cell['hint_mode']) for cell in ordinary}))
        self.assertTrue(all(cell['policy'] == self.config['policy'] for cell in ordinary))
        with tempfile.TemporaryDirectory() as directory:
            frequency = Path(directory) / 'frequency.txt'
            words = ['лак', 'лес', 'рак']
            frequency.write_text('лак 20\nлес 1000\nрак 100\n', encoding='utf-8')
            probabilities, evidence = evaluation.calibrate(words, '2\n3\n2\n', frequency, self.config)
            self.assertEqual(1, len({row['pool_sha256'] for row in evidence.values()}))
            self.assertAlmostEqual(.45, evidence['middle/flatter']['mean'])
            self.assertLess(probabilities['lower']['лес'], probabilities['upper']['лес'])
            self.assertLess(probabilities['middle/flatter']['лес'], probabilities['middle/steeper']['лес'])

    def test_bad_config_and_riddle_hash_fail(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'input.json'
            for apply in (
                lambda config: config['policy'].update(inputs=True),
                lambda config: config['diagnostics']['thresholds']['short10'].update(final=[.9, .8]),
                lambda config: config['seed_plan'].update(verification=config['seed_plan']['comparison']),
                lambda config: config['knowledge']['means'].update(middle=2),
                lambda config: config['sensitivity'].update(mixed=dict(views=24, riddle_scale=.4)),
            ):
                candidate = copy.deepcopy(self.config)
                apply(candidate)
                path.write_text(json.dumps(candidate), encoding='utf-8')
                with self.assertRaises(ValueError):
                    evaluation.load_config(path)

            text = 'Лесное дерево с иглами.'
            document = dict(schema='campaign-balance-riddle-ratings-v1', ratings={'елка': {
                'text_sha256': hashlib.sha256(text.encode()).hexdigest(),
                'axes': dict(clarity=2, uniqueness=2, accessibility=2, no_leak=0)}})
            path.write_text(json.dumps(document, ensure_ascii=False), encoding='utf-8')
            probabilities, result = evaluation.riddle_probabilities({'елка': text}, path, self.config)
            self.assertEqual(.18, probabilities['елка'])
            self.assertEqual(0, result['елка']['rating']['axes']['no_leak'])
            with self.assertRaisesRegex(ValueError, 'changed text'):
                evaluation.riddle_probabilities({'елка': text + '?'}, path, self.config)
            self.assertEqual(.12, evaluation.riddle_probabilities({'елка': text}, None, self.config)[0]['елка'])

    def test_thresholds_intervals_and_action_units(self):
        p = metrics.probability(100, 100)
        self.assertEqual(1.0, p['wilson95'][1])
        self.assertEqual(0.0, metrics.probability(0, 100)['wilson95'][0])
        self.assertIsNone(metrics.signal(p, 'too_easy', 1.0))
        self.assertFalse(metrics.signal(p, 'too_easy', .99)['entire_interval'])
        self.assertTrue(metrics.signal(p, 'too_easy', .9)['entire_interval'])
        self.assertIsNone(metrics.signal(metrics.probability(8, 10), 'too_hard', .8))
        self.assertEqual(['early', 'middle', 'late', 'final'], [evaluation.zone(i, 10) for i in (3, 6, 9, 10)])

        win = [0, 7, 4, 2, 1, 4, 3, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, [0], 0, [1, 0], [0, 0], [0, 0]]
        loss = [1, 9, 6, -1, 0, 6, 5, 1, 3, 0, 2, 2, 1, 0, 1, 1, 0, 0, [1], -1, [0, 0], [2, 0], [0, 0]]
        result = metrics.session_metrics([win, loss], ['initials'])
        self.assertEqual((1, 2), (result['p_no_hints']['successes'], result['p_no_hints']['runs']))
        self.assertEqual(1, result['censored'])
        self.assertEqual(1, result['tasks'][0]['only_unfinished'])
        self.assertEqual(2, result['actions']['losses']['paid_units']['p90'])
        self.assertEqual(5, result['actions']['losses']['found_3plus']['p50'])
        self.assertIsNone(result['actions']['losses']['first_star_attempt']['p50'])
        self.assertIsNone(metrics.session_metrics([loss], ['initials'])['actions']['wins']['paid_units']['p90'])

    def test_reserve_t9_initials_t4_fixed_words(self):
        level = dict(tasks=[dict(id='abc', type='T9', n=2), dict(id='riddle', type='T4', targets=['лапа'])],
                     excludedHintTargets=['лак'])
        rows = [dict(needed=2, accepted=['лак', 'лапа', 'рак'], coverage=2, hint_coverage=2, familiar_hint_coverage=1),
                dict(needed=1, accepted=['лапа'], coverage=1, hint_coverage=1, familiar_hint_coverage=1)]
        initial, riddle = evaluation.reserves(level, {'tasks': rows}, {'лак', 'лапа'})
        self.assertEqual(('initial', 3, 2, 0, -1), tuple(initial[key] for key in
                         ('unit', 'accepted', 'coverage', 'reserve', 'familiar_reserve')))
        self.assertEqual(dict(accepted=2, familiar=2, hint=1, familiar_hint=1), initial['initials']['л'])
        self.assertEqual(('word', 0), (riddle['unit'], riddle['reserve']))

    def test_intervals_do_not_pair_independent_models(self):
        old, new = metrics.probability(10, 100), metrics.probability(90, 100)
        diff = metrics.independent_delta(old, new)
        self.assertAlmostEqual(.8, diff['delta'])
        self.assertLess(0, diff['interval95'][0])
        changes = [[0, 1, 0, 0] * 25, [0, 0, -1, 1] * 25]
        a = metrics.paired_delta(changes, 2000, 71)
        self.assertEqual(a, metrics.paired_delta(changes, 2000, 71))
        self.assertEqual(.125, a['delta'])
        self.assertEqual(200, a['pairs'])
        self.assertEqual([0, 0], metrics.paired_delta([[0, 0]], 10, 1)['interval95'])

    def test_legacy_config_and_row_shape(self):
        config = legacy.load_config()
        self.assertEqual('campaign-simulation-v1', config['schema'])
        self.assertEqual((20261111, 500), (config['seed'], config['runs']))
        level = dict(number=1, word='самолетка', requiredStars=1, tasks=[dict(type='T1', n=1)])
        report = legacy.summarize(level, [400, 100], {'attempts': 600}, config)
        self.assertEqual({'level', 'word', 'M', 'R', 'runs', 'p_required', 'p_master',
                          'stars_histogram', 'mean_actions', 'targets', 'deviations'}, report.keys())
        self.assertEqual(dict(attempts=1.2), report['mean_actions'])

    def test_jvm_trace_rejects_wrong_root_or_seed(self):
        root = 2026120601
        cells = [dict(id='middle/targeted/economy')]
        source = 'самолетка'
        levels = [dict(number=1, word=source)]
        header = dict(schema=metrics.JVM_SCHEMA, seed_version=metrics.SEED_VERSION,
                      metrics=metrics.METRICS, stops=metrics.STOPS)
        fingerprint = metrics.seed_fingerprint('short10', source, root, 1, set())
        session = [0, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 1, [0], 0, [0, 0], [0, 0], [0, 0]]
        row = dict(level=1, source=source, root=root, scenario=cells[0]['id'], seed_sha256=fingerprint,
                   sessions=[session])
        def read(block):
            stream = iter(map(json.dumps, (header, block)))
            return list(evaluation.verify_trace(stream, levels, cells, [root], 1, 'short10', [root]))
        self.assertEqual([(source, {cells[0]['id']: {root: [session]}})], read(row))
        with self.assertRaisesRegex(ValueError, 'Python/JVM'):
            read(dict(row, seed_sha256='0' * 64))
        with self.assertRaisesRegex(ValueError, 'Incomplete JVM'):
            read(dict(row, sessions=[]))


if __name__ == '__main__':
    unittest.main()

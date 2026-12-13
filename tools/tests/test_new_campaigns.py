import hashlib
import json
from pathlib import Path
import shutil
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from check_new_campaigns import (PACKAGE_INDEXES, PHASES, REVIEW_DIR, ROOT, build_manifest,
                                 check_approval, check_baseline)
from research_new_campaigns import (check_candidates, load_scores, reservations, sample_pools,
                                    select_sources, source_bounds)
from pick_level_words import MultisetIndex
from validate_campaign import answers_for


def candidate(source, task, excluded=()):
    return {'levels': [dict(number=1, word=source, tasks=[dict(id='first', **task)],
                            excludedHintTargets=list(excluded))]}


class CandidateTest(unittest.TestCase):
    scores = dict.fromkeys(('елкарост', 'млекарос', 'елка', 'лес', 'карст', 'лето', 'рак', 'ас'), 2)
    bounds = (8, 13)

    def test_preexisting_registry_includes_historical_roles(self):
        registry = reservations(ROOT / 'data')
        self.assertIn('levels.json/L7/source', registry['велосипед'])
        self.assertTrue(any(origin.endswith('/excludedWords') for origin in registry['проблема']))
        self.assertTrue(any(origin.endswith('/excludedHintTargets') for origin in registry['проблема']))
        self.assertTrue(any(origin.startswith('owned_riddles') for origin in registry['ракета']))
        self.assertTrue(any(origin.startswith('categories_') for origin in registry['белка']))
        scores = {**self.scores, 'велосипед': 2}
        with self.assertRaisesRegex(ValueError, 'велосипед.*levels.json'):
            check_candidates({'new': candidate('велосипед', dict(type='T1', n=1))},
                             scores, registry, self.bounds)

    def test_normalization_and_collisions_across_campaigns_and_roles(self):
        first = candidate('елкарост', dict(type='T3', hintTarget='елка', minLength=4))
        second = candidate('млекарос', dict(type='T6', category='plants', words=['ёлка'], n=1))
        with self.assertRaisesRegex(ValueError, r'campaign_b.*повтор елка.*campaign_a'):
            check_candidates({'campaign_a': first, 'campaign_b': second}, self.scores, {}, self.bounds)
        with self.assertRaisesRegex(ValueError, 'елка.*зарезервировано'):
            check_candidates({'campaign_a': first}, self.scores, {'елка': ['old/T4']}, self.bounds)
        with self.assertRaisesRegex(ValueError, 'повтор елкарост'):
            check_candidates({'campaign_a': first, 'campaign_b': first}, self.scores, {}, self.bounds)

        longer_source = 'елкаростм'
        riddle = candidate(longer_source, dict(type='T4', targets=['елкарост']))
        with self.assertRaisesRegex(ValueError, 'повтор елкарост'):
            check_candidates({'campaign_a': first, 'campaign_b': riddle},
                             {**self.scores, longer_source: 2}, {}, self.bounds)

    def test_t3_open_normal_answers_and_repeated_exclusions(self):
        first = candidate('елкарост', dict(type='T3', hintTarget='елка', minLength=4,
                                           excludedWords=['лето']), ['лес'])
        second = candidate('млекарос', dict(type='T7', letter='л', n=1), ['лес'])
        third = candidate('елкаростм', dict(type='T3', hintTarget='елка', minLength=4,
                                            excludedWords=['лето']))
        # Use another hint target on the third level. Reusing the T3 exclusion is allowed.
        third['levels'][0]['tasks'][0]['hintTarget'] = 'карст'
        result = check_candidates({'first': first, 'second': second, 'third': third},
                                  {**self.scores, 'елкаростм': 2}, {'лес': ['old/T6'], 'лето': ['old/T4']},
                                  self.bounds)
        first_row, = result['campaigns']['first']
        second_row, = result['campaigns']['second']
        first_task, = first_row['tasks']
        second_task, = second_row['tasks']
        self.assertEqual(['елка', 'карст'], first_task['accepted'])
        self.assertEqual(['елка'], first_task['assigned'])
        self.assertIn('карст', first_task['hint_words'])
        self.assertIn('лето', first_row['answers'])
        self.assertIn('лето', first_row['hint_words'])
        self.assertIn('ас', first_row['answers'])
        for row in (first_row, second_row):
            self.assertIn('лес', row['answers'])
            self.assertNotIn('лес', row['hint_words'])
        self.assertIn('елка', second_task['accepted'])
        self.assertIn('лес', second_task['accepted'])

    def test_invalid_assignments(self):
        for task, excluded, expected in (
                (dict(type='T6', category='plants', words=['лес'], n=1), ['лес'], 'Assigned target is excluded'),
                (dict(type='T3', minLength=4, hintTarget='елка', excludedWords=['елка']), [], 'Assigned target is excluded'),
                (dict(type='T4', targets=['мрак']), [], 'недопустимая цель'),
                (dict(type='T4', targets=['ас']), [], 'недопустимая цель'),
                (dict(type='T4', targets=['елкарост']), [], 'повтор елкарост'),
                (dict(type='T3', minLength=5, hintTarget='елка'), [], 'недопустимая цель')):
            with self.subTest(task=task), self.assertRaisesRegex(ValueError, expected):
                check_candidates({'new': candidate('елкарост', task, excluded)}, self.scores, {}, self.bounds)
        with self.assertRaisesRegex(ValueError, 'неверную длину'):
            check_candidates({'new': candidate('елка', dict(type='T1', n=1))}, self.scores, {}, self.bounds)

    def test_category_pool_keeps_reserved_targets_visible(self):
        theme = {'plants': {'елка', 'лес'}}
        registry = {'лес': ['old/T6']}
        row, = sample_pools(MultisetIndex(self.scores), self.scores, ['елкарост'], registry, theme)
        self.assertEqual(['елка', 'лес'], row['categories']['plants']['words'])
        self.assertEqual(['лес'], row['categories']['plants']['reserved_targets'])
        for words, expected in ((['елка'], 'полный допустимый список'), (['елка', 'лес'], 'зарезервировано')):
            with self.subTest(words=words), self.assertRaisesRegex(ValueError, expected):
                campaign = candidate('елкарост', dict(type='T6', category='plants', words=words, n=1))
                check_candidates({'new': campaign}, self.scores, registry, self.bounds, theme)

    def test_t9_reports_actual_initials_in_accepted_and_hint_pools(self):
        trial = candidate('елкарост', dict(type='T9', n=4), ['карст'])
        row, = check_candidates({'trial': trial}, self.scores, {}, self.bounds)['campaigns']['trial']
        task, = row['tasks']
        self.assertEqual(['е', 'к', 'л', 'р'], task['initials'])
        self.assertEqual(['е', 'л', 'р'], task['hint_initials'])
        self.assertEqual((4, 3), (task['coverage'], task['hint_coverage']))

    def test_reproducible_sampling_and_independent_pool_recount(self):
        data = ROOT / 'data'
        scores, registry, bounds = load_scores(data), reservations(data), source_bounds()
        sources, count = select_sources(scores, registry, bounds, 20261212, 3, ['кинофестиваль'])
        self.assertEqual((sources, count), select_sources(dict(reversed(scores.items())), registry,
                                                          bounds, 20261212, 3, ['КИНОФЕСТИВАЛЬ']))
        self.assertEqual('кинофестиваль', sources[0])
        self.assertEqual(4, len(sources))
        self.assertGreater(count, len(sources))
        for row in sample_pools(MultisetIndex(scores), scores, sources, registry, None):
            self.assertEqual(answers_for(row['source'], scores), set(row['answers']))


class BaselineTest(unittest.TestCase):
    def test_original_files_and_source_hashes(self):
        check_baseline(ROOT)

    def test_baseline_rejects_changes_to_old_data_and_external_source_hash(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary).resolve()
            (root / REVIEW_DIR).mkdir(parents=True)
            data = root / 'data'
            shutil.copytree(ROOT / 'data', data)
            for name in ('NC-01-data.sha256', 'NC-02-sources.json'):
                shutil.copyfile(ROOT / REVIEW_DIR / name, root / REVIEW_DIR / name)
            for name in PACKAGE_INDEXES - {'data/manifest.json'}:
                (root / name).write_bytes(b'updated package index')
            (data / 'campaign_themes10.json').write_bytes(b'new campaign')
            check_baseline(root)
            for name in ('campaign.json', 'words.txt', 'word_sources.jsonl.gz', 'levels.json'):
                path = data / name
                original = path.read_bytes()
                path.write_bytes(original + b'\n')
                with self.subTest(name=name), self.assertRaisesRegex(ValueError, name):
                    check_baseline(root)
                path.write_bytes(original)
            manifest_path = data / 'manifest.json'
            manifest = json.loads(manifest_path.read_bytes())
            manifest['word_familiarity']['frequency_source']['sha256'] = '0' * 64
            manifest_path.write_text(json.dumps(manifest), encoding='utf-8')
            with self.assertRaisesRegex(ValueError, 'первичных словарных источников'):
                check_baseline(root)


class ApprovalTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name).resolve()
        (self.root / REVIEW_DIR).mkdir(parents=True)
        self.artifact = 'candidate.json'
        (self.root / self.artifact).write_bytes(b'{}\n')

    def make_manifest(self, phase):
        report = str(REVIEW_DIR / f'{phase.upper()}.md')
        (self.root / report).write_text('Decision report', encoding='utf-8')
        manifest = build_manifest(self.root, phase, [report, self.artifact])
        path = self.root / REVIEW_DIR / f'{phase}_manifest.json'
        path.write_text(json.dumps(manifest), encoding='utf-8')
        decision = dict(decision='approved', phase=phase, reviewer='Synthetic reviewer', date='2026-01-01',
                        manifest_sha256=hashlib.sha256(path.read_bytes()).hexdigest())
        return path, decision

    def check_with_decision(self, phase, decision):
        # Supply synthetic decision bytes in memory. No approval file is created.
        approval = self.root / REVIEW_DIR / f'approval_{phase}.json'
        is_file, read_bytes = Path.is_file, Path.read_bytes

        def is_test_file(path):
            return path == approval or is_file(path)

        def read_test_bytes(path):
            return json.dumps(decision).encode() if path == approval else read_bytes(path)

        with patch.object(Path, 'is_file', is_test_file), patch.object(Path, 'read_bytes', read_test_bytes):
            return check_approval(self.root, phase)

    def test_each_phase_checks_exact_manifest_bytes_and_owner_fields(self):
        for phase in PHASES:
            path, decision = self.make_manifest(phase)
            self.assertEqual(decision['manifest_sha256'], self.check_with_decision(phase, decision))
            for field, value in (('manifest_sha256', '0' * 64), ('decision', 'revoked'),
                                 ('phase', 'wrong'), ('reviewer', ' '), ('date', None)):
                with self.subTest(phase=phase, field=field), self.assertRaisesRegex(ValueError, 'согласование'):
                    self.check_with_decision(phase, {**decision, field: value})
            path.write_bytes(path.read_bytes() + b'\n')
            with self.assertRaisesRegex(ValueError, 'согласование'):
                self.check_with_decision(phase, decision)

    def test_missing_manifest_approval_artifacts_and_changed_artifact(self):
        with self.assertRaisesRegex(ValueError, 'preliminary_manifest.json'):
            check_approval(self.root, 'preliminary')
        _, decision = self.make_manifest('preliminary')
        with self.assertRaisesRegex(ValueError, 'approval_preliminary.json'):
            check_approval(self.root, 'preliminary')
        artifact = self.root / self.artifact
        artifact.write_bytes(b'changed')
        with self.assertRaisesRegex(ValueError, 'SHA-256 изменился.*candidate.json'):
            self.check_with_decision('preliminary', decision)
        artifact.unlink()
        with self.assertRaisesRegex(ValueError, 'candidate.json'):
            self.check_with_decision('preliminary', decision)

    def test_inventory_rejects_unordered_duplicate_unsafe_and_control_paths(self):
        path, decision = self.make_manifest('final')
        manifest = json.loads(path.read_bytes())
        entries = manifest['files']
        self.assertEqual(sorted(row['path'] for row in entries), [row['path'] for row in entries])
        for files in (entries[::-1], [entries[0], *entries], [entries[0]]):
            path.write_text(json.dumps({**manifest, 'files': files}), encoding='utf-8')
            with self.assertRaises(ValueError):
                self.check_with_decision('final', decision)
        report = str(REVIEW_DIR / 'FINAL.md')
        for bad in ('../candidate.json', '/candidate.json', './candidate.json',
                    str(REVIEW_DIR / 'final_manifest.json'), str(REVIEW_DIR / 'approval_final.json')):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                build_manifest(self.root, 'final', [report, bad])
        (self.root / 'alias.json').symlink_to(self.artifact)
        with self.assertRaisesRegex(ValueError, 'alias.json'):
            build_manifest(self.root, 'final', [report, 'alias.json'])

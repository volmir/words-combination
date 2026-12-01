"""Independent GEN-04 checks on synthetic words and definitions only."""
from copy import deepcopy
from contextlib import redirect_stdout
from itertools import islice, permutations
import io
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import build_campaign as generation
import campaign_profiles as profiles
import validate_campaign as audit


def fixture():
    words = ['кот', 'ток', 'рак', 'карта', 'катер', 'тетка', 'крот', 'тара', 'тора', 'кара',
             'токток', 'тетет', 'картотека', 'картотекаа']
    tasks = [dict(id='count', type='T1', n=2), dict(id='initial', type='T2', n=1, letter='к'),
             dict(id='long', type='T3', minLength=5, hintTarget='катер'),
             dict(id='riddle', type='T4', targets=['карта']),
             dict(id='ending', type='T5', minLength=4, ending='ра')]
    campaign = dict(version=2, countMinLength=4,
                    stages=[dict(number=1, firstLevel=1, lastLevel=2)], levels=[
                        dict(number=1, stage=1, word='картотека', requiredStars=2, tasks=tasks),
                        dict(number=2, stage=1, word='картотекаа', requiredStars=1, tasks=[
                            dict(id='theme', type='T6', category='objects', n=1, words=[]),
                            dict(id='letter', type='T7', letter='р', n=2)])])
    payload = dict(words={w: dict(noun=True, labels=[], category='objects',
                         category_source='rules:synthetic', observed_frequency=dict(frequency=100, freq_rank=100)) for w in words},
                   assessments=[dict(word=w, role=r, assessment=dict(status='suitable'))
                                for w in words for r in ('source', 'target')], profiles={})
    hints = {w: dict(forms=[w], related=[], definitions=['Предмет для хранения небольших вещей.']) for w in words}
    hints['карта'] = dict(forms=['карта', 'карты'], related=['карточный'],
                         definitions=['Карта — карточный предмет для хранения небольших вещей.'])
    campaign['levels'][1]['tasks'][0]['words'] = sorted(audit.answers_for('картотекаа', words))
    return campaign, words, payload, hints


def short15_fixture():
    """Synthetic 15-level campaign; tags make recognizable answer sets disjoint."""
    profile = profiles.get('short15-release-v1')
    core = 'картотеканис'
    tags = [ch for ch in audit.ALPHABET if ch not in core][:15]
    counts = [42, 44, 54, 73, 80, 103, 112, 116, 134, 156, 168, 190, 199, 221, 215]
    endings = {11: 'ок', 12: 'ка', 13: 'ние', 14: 'ик', 15: 'ист'}
    prefixes = {
        'ок': ['рт', 'тр'], 'ка': ['ртое', 'тоер'], 'ние': ['рт', 'тр'],
        'ик': ['рата', 'тара'], 'ист': ['рток', 'трок'],
    }
    plan = generation.schedule(generation.load_config(), profile)
    sources = [core + tag for tag in tags]
    levels, dictionary, metadata = [], [], {}
    hints = {}
    target_pool = {}

    def words_for(tag, count, ending):
        normal = list(dict.fromkeys(tag + ''.join(p) for p in permutations(core, 4)))
        long_words = list(dict.fromkeys(tag + ''.join(p) for p in islice(permutations(core, 8), 200)))[:3]
        ending_words = [tag + prefix + ending for prefix in prefixes[ending]] if ending else []
        pool = list(dict.fromkeys(long_words + ending_words + normal))
        if len(pool) < count:
            raise AssertionError('synthetic short15 pool is too small')
        return pool[:count], long_words[0]

    for number, source in enumerate(sources, 1):
        plan_row = plan[number - 1]
        tag = tags[number - 1]
        ending = endings.get(number)
        pool, long_target = words_for(tag, counts[number - 1], ending)
        target_pool[number] = [w for w in pool if len(w) <= 6 and w not in pool[:3]]
        dictionary.extend(pool)
        for word in pool:
            metadata[word] = dict(noun=True, labels=[],
                                  category='professions' if number == 14 else 'objects',
                                  category_source='rules:synthetic',
                                  observed_frequency=dict(frequency=100, freq_rank=100))
            hints[word] = dict(forms=[word], related=[], definitions=['Предмет для хранения небольших вещей.'])
        tasks = []
        t4_index = 0
        for planned in plan_row['tasks']:
            kind, key = planned['type'], planned['id']
            if kind == 'T1':
                task = dict(id=key, type=kind, n=planned['n'])
            elif kind == 'T2':
                task = dict(id=key, type=kind, n=planned['n'], letter=tag)
            elif kind == 'T3':
                task = dict(id=key, type=kind, minLength=planned['minLength'], hintTarget=long_target)
            elif kind == 'T4':
                selected = target_pool[number][t4_index:t4_index + planned['targetCount']]
                t4_index += planned['targetCount']
                task = dict(id=key, type=kind, targets=selected)
            elif kind == 'T5':
                task = dict(id=key, type=kind, minLength=planned['minLength'], ending=ending)
            elif kind == 'T6':
                task = dict(id=key, type=kind, category='professions', n=planned['n'], words=sorted(pool))
            elif kind == 'T7':
                task = dict(id=key, type=kind, n=planned['n'], letter=tag)
            else:
                raise AssertionError(kind)
            tasks.append(task)
        levels.append(dict(number=number, stage=plan_row['stage'], word=source,
                           requiredStars=plan_row['requiredStars'], tasks=tasks))
    for source in sources:
        metadata[source] = dict(noun=True, labels=[], category='objects',
                                category_source='rules:synthetic',
                                observed_frequency=dict(frequency=100, freq_rank=100))
        hints[source] = dict(forms=[source], related=[], definitions=['Предмет для хранения небольших вещей.'])
    vocabulary = sorted(set(dictionary) | set(sources))
    payload = dict(words=metadata,
                   assessments=[dict(word=w, role=role, assessment=dict(status='suitable'))
                                for w in vocabulary for role in ('source', 'target')],
                   profiles={})
    campaign = dict(version=2, countMinLength=4,
                    stages=profiles.expected_stages(profile), levels=levels)
    return campaign, dictionary, payload, hints, sources[:3]


class IndependentCampaignValidationTest(unittest.TestCase):
    def setUp(self):
        self.campaign, self.words, self.payload, self.hints = fixture()

    def run_audit(self, production=False):
        return audit.validate(self.campaign, self.words, self.payload, self.hints,
                              previous=['картотека'], production=production)

    def assert_issue(self, report, code, level=None, task=None):
        rows = report['unreachable'] + report['balance_deviations'] + report['parity_deviations']
        self.assertTrue(any(r['code'] == code and (level is None or r['level'] == level)
                            and (task is None or r['task'] == task) and r['reason'] for r in rows), rows)
        self.assertFalse(report['installable'])

    def test_valid_and_ignores_generator_flags_and_pools(self):
        self.payload['profiles'] = {'картотека': dict(source_eligible=False, answers=[],
                                    recognizable_answers=[], assigned_targets=[], riddle_targets=[])}
        self.campaign['installable'] = False
        report = self.run_audit()
        self.assertTrue(report['installable'], report)
        self.assertEqual(12, report['r_combinations_checked'])
        self.assertNotIn('картотека', report['levels'][0]['answers'])

    def test_shared_jvm_fixture_and_masked_t4_definition(self):
        vectors = json.loads((Path(audit.__file__).parent / 'campaign_validation_vectors.json').read_text())
        self.assertEqual(self.campaign, vectors['campaign'])
        self.assertEqual(self.words, vectors['dictionary'])
        self.assertEqual(self.hints, vectors['hintInputs'])
        hint = audit.prepared_hint('карта', self.hints['карта'])
        self.assertEqual('*** — *** предмет для хранения небольших вещей.', hint)

    def test_jaccard_uses_recognizable_answers_without_generator_metrics(self):
        self.payload['assessments'] = [r for r in self.payload['assessments'] if r['word'] != 'картотека']
        result = self.run_audit()
        self.assertEqual(1.0, result['jaccard']['mean'])
        self.assertEqual(10, result['jaccard']['pairs'][0]['union'])

    def test_t7_does_not_count_repeated_letter_occurrences_as_words(self):
        task = dict(id='repeat', type='T7', n=3, letter='т')
        accepted = audit.task_answers(task, {'тетка'}, lambda _: None)
        self.assertEqual({'тетка'}, accepted)
        self.assertLess(len(accepted), task['n'])

    def test_repeated_letters_and_three_letter_counter_boundary(self):
        report = self.run_audit()
        answers = report['levels'][0]['answers']
        self.assertNotIn('токток', answers)
        self.assertNotIn('тетет', answers)
        self.assertIn('кот', answers)
        tasks = {t['id']: t for t in report['levels'][0]['tasks']}
        self.assertNotIn('кот', tasks['count']['accepted'])
        self.assertNotIn('кот', tasks['initial']['accepted'])
        self.assertIn('рак', report['levels'][1]['tasks'][1]['accepted'])
        self.assertEqual(['кара', 'тара', 'тора'], tasks['ending']['accepted'])
        self.assertIn('тетка', tasks['long']['accepted'])

    def test_individual_unreachable_even_when_r_remains_possible(self):
        self.campaign['levels'][0]['tasks'][1]['letter'] = 'я'
        report = self.run_audit()
        self.assert_issue(report, 'unreachable_task', 1, 'initial')
        self.assert_issue(report, 'letter', 1, 'initial')

    def test_missing_and_invalid_parameters_keep_task_address(self):
        del self.campaign['levels'][0]['tasks'][1]['letter']
        self.assert_issue(self.run_audit(), 'task_schema', 1, 'initial')
        self.setUp()
        self.campaign['levels'][0]['tasks'][3]['targets'] = 'карта'
        self.assert_issue(self.run_audit(), 'task_schema', 1, 'riddle')

    def test_not_dictionary_target_and_overused_letters(self):
        for target in ('токток', 'абракадабра', 'картотека'):
            with self.subTest(target=target):
                self.campaign['levels'][0]['tasks'][3]['targets'] = [target]
                self.assert_issue(self.run_audit(), 'assigned_target', 1, 'riddle')

    def test_duplicate_normalized_targets_types_ids_categories_and_endings(self):
        for key, changed, code in [
            ('targets', ['катёр'], 'unique_target'),
            ('id', 'long', 'task_id'), ('type', 'T3', 'task_types')]:
            with self.subTest(key=key):
                self.setUp()
                self.campaign['levels'][0]['tasks'][3][key] = changed
                if key == 'type':
                    self.campaign['levels'][0]['tasks'][3].update(minLength=5, hintTarget='карта')
                self.assert_issue(self.run_audit(), code, 1, 'long' if key == 'id' else None)
        for kind, params, code in [('T5', dict(ending='ра', minLength=4), 'unique_ending'),
                                    ('T6', dict(category='objects', n=1, words=[]), 'unique_category')]:
            self.setUp()
            self.campaign['levels'][1]['tasks'].append(dict(id='duplicate', type=kind, **params))
            self.campaign['levels'][0]['tasks'][4] = dict(id='first', type=kind, **params)
            self.assert_issue(self.run_audit(), code, 2, 'duplicate')

    def test_full_category_membership_and_unknown_category(self):
        self.campaign['levels'][1]['tasks'][0]['words'].pop()
        self.assert_issue(self.run_audit(), 'category_membership', 2, 'theme')
        self.campaign['levels'][1]['tasks'][0]['category'] = 'other'
        self.assert_issue(self.run_audit(), 'category', 2, 'theme')

    def test_bad_riddle_definition_not_useful_flag(self):
        self.payload['hints'] = {'карта': dict(useful=True)}
        self.hints['карта']['definitions'] = ['карта']
        self.assert_issue(self.run_audit(), 'riddle_hint', 1, 'riddle')

    def test_t3_hint_target_requires_useful_definition(self):
        self.hints['катер']['definitions'] = ['катер']
        self.assert_issue(self.run_audit(), 'hint_target', 1, 'long')

    def test_t3_and_level_exclusions_apply_to_scoring_and_assignments(self):
        t3 = dict(id='long', type='T3', minLength=5, hintTarget='катер', excludedWords=['катер'])
        self.assertEqual({'тетка'}, audit.task_answers(t3, {'катер', 'тетка'}, None))
        t6 = dict(id='theme', type='T6', category='objects', n=1)
        self.assertEqual(set(), audit.task_answers(t6, {'карта'}, lambda _: 'objects',
                                                   excluded_hint_targets={'карта'}))
        self.campaign['levels'][0]['excludedHintTargets'] = ['карта']
        self.assert_issue(self.run_audit(), 'excluded_target', 1, 'riddle')
        self.setUp()
        self.campaign['levels'][0]['excludedHintTargets'] = ['катер']
        self.assert_issue(self.run_audit(), 'excluded_target', 1, 'long')
        self.setUp()
        self.campaign['levels'][0]['tasks'][2]['excludedWords'] = ['катер']
        self.assert_issue(self.run_audit(), 'excluded_target', 1, 'long')
        self.setUp()
        self.campaign['levels'][0]['tasks'][2]['excludedWords'] = ['катер', 'катер']
        self.assert_issue(self.run_audit(), 'excludedWords', 1, 'long')

    def test_reserve_shortage_separate_from_reachability(self):
        self.payload['assessments'] = [r for r in self.payload['assessments'] if r['word'] != 'кара']
        report = self.run_audit()
        self.assert_issue(report, 'recognizable_reserve', 1, 'ending')
        self.assertFalse(any(r['task'] == 'ending' for r in report['unreachable']))

    def test_forbidden_source_target_and_hard_labels(self):
        self.campaign['levels'][0]['word'] = 'праймериз'
        self.assert_issue(self.run_audit(), 'source', 1)
        self.setUp()
        self.campaign['levels'][0]['tasks'][2]['hintTarget'] = 'праймериз'
        self.assert_issue(self.run_audit(), 'assigned_target', 1, 'long')
        self.setUp()
        self.payload['words']['карта']['labels'] = ['productive_diminutive']
        self.assert_issue(self.run_audit(), 'assigned_target', 1, 'riddle')

    def test_all_stars_profile_generates_and_checks_thresholds_from_task_count(self):
        campaign, words, payload, hints, previous = short15_fixture()
        profile = profiles.get(profiles.ALL_STARS_PROFILE)
        plan = generation.schedule(generation.load_config(), profile)
        self.assertEqual([len(row['tasks']) for row in plan], [row['requiredStars'] for row in plan])
        endings = json.loads((Path(audit.__file__).parent / 'campaign_config.json').read_text())['endings']
        categories = json.loads((Path(audit.__file__).parent / 'categories.json').read_text())

        def verify():
            return audit.validate(campaign, words, payload, hints, previous,
                                  endings=endings, categories=categories, profile=profile)

        self.assertEqual(list(range(9, 16)), [row['level'] for row in verify()['unreachable']
                                              if row['code'] == 'required_stars'])
        for level in campaign['levels']:
            level['requiredStars'] = len(level['tasks'])
        result = verify()
        self.assertTrue(result['installable'], result['unreachable'] + result['balance_deviations'])
        self.assertEqual(15, result['r_combinations_checked'])
        self.assertEqual(sum(len(level['tasks']) for level in campaign['levels']),
                         result['profile']['max_stars'])

    def test_short15_profile_is_checked_explicitly_and_old_30_is_not_its_shape(self):
        campaign, words, payload, hints, previous = short15_fixture()
        profile = profiles.get('short15-release-v1')
        endings = json.loads((Path(audit.__file__).parent / 'campaign_config.json').read_text())['endings']
        categories = json.loads((Path(audit.__file__).parent / 'categories.json').read_text())
        report = audit.validate(campaign, words, payload, hints, previous, production=True,
                                endings=endings, categories=categories, profile=profile)
        self.assertTrue(report['installable'], report)
        self.assertEqual(15, len(report['levels']))
        self.assertEqual(49, sum(len(level['tasks']) for level in campaign['levels']))
        self.assertEqual(105, len(report['jaccard']['pairs']))
        self.assertEqual(0.0, report['jaccard']['mean'])
        self.assertEqual(3, report['retained_sources'])
        self.assertEqual(profile['id'], report['profile']['id'])
        # Old 30/100 остаётся доступен тем же validator без profile.
        old = audit.validate(campaign, words, payload, hints, previous, production=True)
        self.assertFalse(old['installable'])
        self.assertTrue(any(row['code'] == 'campaign_size' for row in old['balance_deviations']))
        # Чужая короткая/длинная кампания с профилем отклоняется без падения.
        tiny, tiny_words, tiny_payload, tiny_hints = fixture()
        foreign = audit.validate(tiny, tiny_words, tiny_payload, tiny_hints, previous,
                                 production=True, profile=profile)
        self.assertFalse(foreign['installable'])
        self.assertTrue(any(row['code'] == 'campaign_size' for row in foreign['balance_deviations']))

    def test_short15_t4_quality_rejects_unfrequent_target(self):
        campaign, words, payload, hints, previous = short15_fixture()
        profile = profiles.get('short15-release-v1')
        endings = json.loads((Path(audit.__file__).parent / 'campaign_config.json').read_text())['endings']
        categories = json.loads((Path(audit.__file__).parent / 'categories.json').read_text())
        target = next(t['targets'][0] for level in campaign['levels']
                      for t in level['tasks'] if t['type'] == 'T4')
        payload['words'][target]['observed_frequency']['freq_rank'] = 6000
        report = audit.validate(campaign, words, payload, hints, previous, production=True,
                                endings=endings, categories=categories, profile=profile)
        self.assertFalse(report['installable'])
        self.assertIn('t4_quality', {row['code'] for row in report['balance_deviations']})

    def test_short15_t4_quality_rejects_service_stopword(self):
        campaign, words, payload, hints, previous = short15_fixture()
        target = 'така'
        words.append(target)
        payload['words'][target] = dict(
            noun=True, labels=[], category='objects', category_source='rules:synthetic',
            observed_frequency=dict(frequency=100, freq_rank=100))
        payload['assessments'] += [dict(word=target, role=role, assessment=dict(status='suitable'))
                                   for role in ('source', 'target')]
        hints[target] = dict(forms=[target], related=[],
                             definitions=['Служебное слово для примера.'])
        next(t for level in campaign['levels'] for t in level['tasks']
             if t['type'] == 'T4')['targets'] = [target]
        report = audit.validate(campaign, words, payload, hints, previous, production=True,
                                profile=profiles.get('short15-release-v1'))
        self.assertFalse(report['installable'])
        self.assertTrue(any(row['code'] == 't4_quality'
                            and 'function/suspicious' in row['reason']
                            for row in report['balance_deviations']))

    def test_short15_t5_rejects_ending_outside_profile(self):
        campaign, words, payload, hints, previous = short15_fixture()
        profile = profiles.get('short15-release-v1')
        endings = json.loads((Path(audit.__file__).parent / 'campaign_config.json').read_text())['endings']
        categories = json.loads((Path(audit.__file__).parent / 'categories.json').read_text())
        task = next(t for level in campaign['levels'] for t in level['tasks'] if t['type'] == 'T5')
        task['ending'] = 'ра'
        report = audit.validate(campaign, words, payload, hints, previous, production=True,
                                endings=endings, categories=categories, profile=profile)
        self.assertFalse(report['installable'])
        self.assertIn('t5_ending', {row['code'] for row in report['balance_deviations']})

    def test_short15_final_t3_requires_several_legal_answers(self):
        campaign, words, payload, hints, previous = short15_fixture()
        profile = profiles.get('short15-release-v1')
        endings = json.loads((Path(audit.__file__).parent / 'campaign_config.json').read_text())['endings']
        categories = json.loads((Path(audit.__file__).parent / 'categories.json').read_text())
        final = next(level for level in campaign['levels'] if level['number'] == 15)
        next(t for t in final['tasks'] if t['type'] == 'T3')['minLength'] = len(final['word'])
        report = audit.validate(campaign, words, payload, hints, previous, production=True,
                                endings=endings, categories=categories, profile=profile)
        self.assertFalse(report['installable'])
        self.assertIn('t3_final_anchor_only',
                      {row['code'] for row in report['balance_deviations']})

    def test_short_repeat_metric_weights_short_words_without_changing_jaccard(self):
        report = self.run_audit()
        repeats = report['short_repeats']
        self.assertEqual({'3': 3, '4': 2, 'longer': 1}, repeats['weights'])
        self.assertEqual(20, repeats['weighted_adjacent'])
        self.assertEqual(17, repeats['short_weighted_adjacent'])
        self.assertEqual(2, repeats['top20'][0]['levels'])
        self.assertEqual('кот', repeats['top20'][0]['word'])

    def test_production_size_schedule_bounds_alphabet_and_retention(self):
        self.campaign['levels'][0]['requiredStars'] = 4
        self.campaign['levels'][0]['tasks'][0]['n'] = 23
        report = self.run_audit(production=True)
        for code in ('campaign_size', 'schedule', 'parameter_curve', 'alphabet', 'retained_sources', 'answer_band'):
            self.assert_issue(report, code)

    def test_cli_invalid_input_fails_and_removes_stale_validated_copy(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            (directory / 'validated_campaign.json').write_text('stale')
            candidate = directory / 'bad.json'
            candidate.write_text('{broken')
            result = subprocess.run([sys.executable, str(Path(audit.__file__)), '--campaign', str(candidate),
                                     '--output', tmp], capture_output=True, text=True)
            self.assertNotEqual(0, result.returncode)
            self.assertFalse((directory / 'validated_campaign.json').exists())
            self.assertFalse(json.loads((directory / 'validation_report.json').read_text())['installable'])

    def test_cli_corrupt_candidate_never_emits_validated_artifact(self):
        self.campaign['levels'][0]['tasks'][1]['letter'] = 'я'
        report = self.run_audit()
        report['jvm_checked'] = True
        with tempfile.TemporaryDirectory() as tmp:
            target = Path(tmp) / 'validated_campaign.json'
            target.write_text('old success')
            with patch.object(sys, 'argv', ['validate_campaign.py', '--output', tmp]), \
                    patch.object(audit, 'run', return_value=(self.campaign, report)), redirect_stdout(io.StringIO()):
                self.assertEqual(2, audit.main())
            self.assertFalse(target.exists())

    def test_python_only_success_cannot_emit_validated_artifact(self):
        report = self.run_audit()
        self.assertTrue(report['installable'])
        self.assertFalse(report['jvm_checked'])
        with tempfile.TemporaryDirectory() as tmp:
            with patch.object(sys, 'argv', ['validate_campaign.py', '--output', tmp]), \
                    patch.object(audit, 'run', return_value=(self.campaign, report)), redirect_stdout(io.StringIO()):
                self.assertEqual(2, audit.main())
            self.assertFalse((Path(tmp) / 'validated_campaign.json').exists())

    def test_runtime_is_mandatory_and_bad_per_word_counts_are_fatal(self):
        report = self.run_audit()
        jvm = dict(alphabet=audit.ALPHABET, levels=deepcopy(report['levels']), hints={})
        for level in jvm['levels']:
            for task in level['tasks']:
                task.update(target=task['needed'], singleton_progress=dict.fromkeys(task['accepted'], 1))
        jvm['levels'][1]['tasks'][1]['singleton_progress']['тара'] = 2
        audit.compare_jvm(report, jvm, {})
        self.assert_issue(report, 'jvm_progress', 2, 'letter')

    def test_hint_mismatch_keeps_t4_level_and_task_address(self):
        report = self.run_audit()
        report['levels'][0]['tasks'][3]['riddle_comparison_words'] = ['карта']
        jvm = dict(alphabet=audit.ALPHABET, levels=deepcopy(report['levels']), hints={'карта': None})
        audit.compare_jvm(report, jvm, {'карта': self.hints['карта']})
        self.assert_issue(report, 'jvm_hint', 1, 'riddle')

    def test_kotlin_mismatch_is_fatal_with_task_address(self):
        report = self.run_audit()
        jvm = dict(alphabet=audit.ALPHABET, levels=deepcopy(report['levels']), hints={w: audit.prepared_hint(w, data)
                                                          for w, data in self.hints.items()})
        for level in jvm['levels']:
            for task in level['tasks']:
                task.update(target=task['needed'], singleton_progress=dict.fromkeys(task['accepted'], 1))
        jvm['levels'][0]['tasks'][0]['accepted'].append('кот')
        audit.compare_jvm(report, jvm, self.hints)
        self.assert_issue(report, 'jvm_task_answers', 1, 'count')


if __name__ == '__main__':
    unittest.main()

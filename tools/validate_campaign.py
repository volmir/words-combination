#!/usr/bin/env python3
"""GEN-04: independent dictionary recount and JVM parity; never installs into data/."""
import argparse
import lexical_json
from collections import Counter
import gzip
import hashlib
from itertools import combinations
import json
from pathlib import Path
import shlex
import subprocess
import sys
import tempfile

from hint_text import prepare
import campaign_profiles
from campaign_rules import (ALPHABET, COUNT_MIN_LENGTH, MAX_WORD_LENGTH, MIN_HINT_TARGET_LENGTH,
                            MIN_INPUT_LENGTH, MIN_TASK_LENGTH, T8_DEFAULT_MIN_LENGTH, TASK_TYPES,
                            normalize, t3_accepts, task_accepted, task_coverage, task_needed,
                            task_witness, valid_exclusions)

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
BANNED = {'прелюбодейка', 'брудершафт', 'праймериз'}
PREFERRED = {'хлопкопункт', 'реввоенсовет', 'селитроварня'}
HARD_LABELS = {'offensive', 'proper_name', 'productive_diminutive'}
PREFERRED_LABELS = {'rare', 'historical', 'obsolete', 'restricted_usage', 'abbreviation', 'specialist'}
CURVES = {'T1': (6, 22), 'T2': (3, 7), 'T3': (5, 9), 'T5': (5, 8), 'T6': (3, 5), 'T7': (3, 5)}
BANDS = [(40, 300), (70, 380), (100, 460), (130, 540), (160, 620), (250, 700)]


def digest(value):
    return hashlib.sha256(json.dumps(value, ensure_ascii=False, sort_keys=True,
                                      separators=(',', ':')).encode()).hexdigest()


def file_hash(path):
    h = hashlib.sha256()
    with Path(path).open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()


def answers_for(source, dictionary, minimum=MIN_INPUT_LENGTH):
    """Counter subtraction, independent of GEN-01 index and GEN-03 predicates."""
    source = normalize(source)
    counts = Counter(source)
    return {w for raw in dictionary if minimum <= len(w := normalize(raw)) <= MAX_WORD_LENGTH
            and w != source and not (Counter(w) - counts)}


def prepared_hint(word, row):
    return next((text for definition in row.get('definitions', [])
                 if (text := prepare(word, definition, row.get('forms', []), row.get('related', []))) is not None), None)


def task_answers(task, answers, category=None, count_min_length=COUNT_MIN_LENGTH, excluded_hint_targets=()):
    """Historical GEN-04 independently recounts T6 via its lexical category provider."""
    kind = task['type']
    if category is not None and kind == 'T6':
        task = {**task, 'words': [word for word in answers if category(word) == task['category']
                                 and word not in excluded_hint_targets]}
    elif category is not None and kind == 'T4':
        task = {**task, 'targets': list(map(normalize, task['targets']))}
    return task_accepted(task, answers, count_min_length)


def issue(report, bucket, code, reason, level=None, task=None):
    report[bucket].append(dict(code=code, level=level, task=task, reason=reason))
    report['installable'] = False


def check_exclusions(report, level, answers):
    def fail(code, reason, task=None):
        issue(report, 'unreachable', code, reason, level['number'], task)

    excluded = level.get('excludedHintTargets', [])
    if not valid_exclusions(excluded, answers):
        fail('excludedHintTargets', 'Expected unique canonical buildable dictionary words')
        return False
    valid = True
    for task in level['tasks']:
        kind = task['type']
        if kind in {'T3', 'T5'} and not valid_exclusions(task.get('excludedWords', []), answers):
            fail('excludedWords', 'Expected unique canonical buildable dictionary words', task['id'])
            valid = False
            continue
        assigned = ([task['hintTarget']] if kind == 'T3' else
                    task['targets'] if kind == 'T4' else task['words'] if kind == 'T6' else [])
        conflicts = set(assigned).intersection(excluded)
        if kind == 'T3' and task['hintTarget'] in task.get('excludedWords', ()):
            conflicts.add(task['hintTarget'])
        if conflicts:
            fail('excluded_target', 'Assigned target is excluded: ' + ', '.join(sorted(conflicts)), task['id'])
    return valid


def validate(campaign, dictionary, payload, hints, previous, production=True, endings=None,
             categories=None, profile=None):
    """Only lexical observations/assessments are evidence; profile pools are ignored.

    При profile — явная проверка версионированного профиля: 15 уровней,
    этапы [3,2,3,2,3,2], число звёзд по составу заданий, минимумы
    T1/T2, длины T3/T5, тема профессий T6, n=10 для T7, Jaccard 0.07/0.30 на
    105 парах, сохранение 3..5 старых исходников, покрытие букв отчётное без
    требования 32/32. Без профиля действует прежний 30/100-контракт.
    """
    if isinstance(profile, str):
        profile = campaign_profiles.get(profile)
    campaign_profiles.legacy_only(profile)
    report = dict(schema='campaign-validation-v1', installable=True, unreachable=[],
                  balance_deviations=[], parity_deviations=[], levels=[], r_combinations_checked=0,
                  jvm_checked=False, t4_quality=[], t6_quality=[])
    if profile is not None:
        report['profile'] = dict(id=profile['id'], digest=campaign_profiles.digest(profile),
                                 levels=profile['levels'], max_stars=profile['max_stars'],
                                 alphabet_required=profile['alphabet_required'],
                                 threshold_source=dict(
                                     min_length=profile['thresholds']['source_min_length'],
                                     max_length=profile['thresholds']['source_max_length']),
                                 threshold_target=dict(
                                     answer_min_length=profile['thresholds']['answer_min_length'],
                                     counted_min_length=profile['thresholds']['counted_min_length'],
                                     min_observed_occurrences=profile['thresholds']['min_observed_occurrences']))
    fields = {'T1': {'n': int}, 'T2': {'n': int, 'letter': str},
              'T3': {'minLength': int, 'hintTarget': str}, 'T4': {'targets': list},
              'T5': {'minLength': int, 'ending': str},
              'T6': {'category': str, 'n': int, 'words': list}, 'T7': {'n': int, 'letter': str}}
    for level in campaign['levels']:
        for task in level['tasks']:
            key, kind = task.get('id', '<missing>'), task.get('type', '<missing>')
            required = {'id': str, 'type': str, **fields.get(kind, {})}
            malformed = [name for name, expected in required.items() if type(task.get(name)) is not expected]
            malformed += [name for name in ('targets', 'words') if name in task
                          and (not isinstance(task[name], list) or any(type(w) is not str for w in task[name]))]
            if malformed:
                issue(report, 'unreachable', 'task_schema', 'Missing/invalid fields: ' + ', '.join(malformed),
                      level.get('number'), str(key))
    if not report['installable']:
        return report
    metadata = payload['words']
    assessments = {(row['word'], row['role']): row['assessment']['status'] for row in payload['assessments']}

    def suitable(word, role):
        m = metadata.get(word, {})
        labels = set(m.get('labels', []))
        bypass = role == 'source' and word in PREFERRED and labels <= PREFERRED_LABELS
        return (word not in BANNED and m.get('noun', False) and not labels & HARD_LABELS
                and assessments.get((word, role)) == 'suitable'
                and (bypass or m.get('observed_frequency', {}).get('frequency', 0) >= 10))

    def category(word):
        m = metadata.get(word, {})
        key = m.get('category')
        return key if key and key != 'other' and not m.get('category_source', 'unknown:').startswith('unknown:') else None

    words = {normalize(w) for w in dictionary}
    counted_min_length = profile['thresholds']['counted_min_length'] if profile is not None else 4
    source_min_length = profile['thresholds']['source_min_length'] if profile is not None else 8
    source_max_length = profile['thresholds']['source_max_length'] if profile is not None else 13
    category_global_min = profile['category_global_min'] if profile is not None else 40
    familiar = {w for w in words if suitable(w, 'target')}
    useful = {w for w in familiar if prepared_hint(w, hints.get(w, {})) is not None}
    t4_policy = campaign_profiles.t4_policy(profile) if profile is not None else {}
    t4_allowed = set(t4_policy.get('allowed_targets') or [])
    t5_profile_endings = (set(campaign_profiles.t5_endings(profile))
                          if profile is not None else None)
    t6_reserve = (campaign_profiles.t6_reserve(profile) if profile is not None else None)
    frequencies = Counter(''.join(sorted(words)))
    levels = campaign['levels']
    bad = lambda code, reason, n=None, t=None: issue(report, 'balance_deviations', code, reason, n, t)
    impossible = lambda code, reason, n=None, t=None: issue(report, 'unreachable', code, reason, n, t)
    if campaign.get('version') != 2 or campaign.get('countMinLength') != 4:
        bad('version', 'Expected version=2 and countMinLength=4')
    expected_stages = [dict(number=n, firstLevel=n * 5 - 4, lastLevel=n * 5) for n in range(1, 7)]
    if profile is not None:
        expected_stages = campaign_profiles.expected_stages(profile)
    if profile is not None:
        if len(levels) != profile['levels'] or campaign['stages'] != expected_stages:
            bad('campaign_size', f"Expected {profile['levels']} levels and profile stages ({profile['id']})")
        total_stars = sum(len(l['tasks']) for l in levels)
        if profile['id'] == campaign_profiles.ALL_STARS_PROFILE:
            report['profile']['max_stars'] = total_stars
        if campaign.get('maxStars') not in (None, total_stars):
            bad('max_stars', f'maxStars must equal sum of tasks ({total_stars})')
        if len(levels) != profile['levels']:
            # Не разбирает чужую 30-уровневую кампанию профильными индексами.
            return report
    elif production and (len(levels) != 30 or sum(len(l['tasks']) for l in levels) != 100
                         or campaign['stages'] != expected_stages):
        bad('campaign_size', 'Expected 30 levels, 6 five-level stages, 100 tasks/stars')
    if not levels:
        impossible('empty_campaign', 'No path to finale')
    sources = [normalize(l['word']) for l in levels]
    retained = len(set(sources) & {normalize(w) for w in previous})
    report['retained_sources'] = retained
    if profile is not None:
        if not profile['retain']['min'] <= retained <= profile['retain']['max']:
            bad('retained_sources', f"Expected {profile['retain']['min']}..{profile['retain']['max']} "
                f'old sources, got {retained}')
        report['alphabet_required'] = profile['alphabet_required']
    elif production and not 8 <= retained <= 15:
        bad('retained_sources', f'Expected 8..15 old sources, got {retained} (owner amendment)')
    missing = sorted(set(ALPHABET) - set(''.join(sources)))
    report['missing_letters'] = missing
    # Покрытие 32/32 остаётся обязательным только в 30-профиле; short15 сообщает
    # реальное покрытие букв без требования полноты (известный ориентир 24/32).
    if profile is None and production and missing:
        bad('alphabet', 'Missing letters: ' + ''.join(missing))
    if len(set(sources)) != len(sources):
        bad('unique_source', 'Source words repeat after normalization')
    totals = Counter(t['type'] for l in levels for t in l['tasks'])
    seen = Counter()
    targets, used_endings, used_categories, ids = set(), set(), set(), set()
    previous_initial = None
    master_rows, recognizable_sets = [], []
    for position, level in enumerate(levels, 1):
        n, source, tasks = level['number'], level['word'], level['tasks']
        if profile is not None:
            stage = campaign_profiles.stage_of(profile, position)
        else:
            stage = (position - 1) // 5 + 1
        r = level['requiredStars']
        if n != position:
            bad('level_number', f'Expected ordered level {position}', n)
        if (source != normalize(source) or not source_min_length <= len(source) <= source_max_length
                or not suitable(source, 'source')):
            bad('source', f'Noncanonical, prohibited or unsuitable source '
                f'(expected length {source_min_length}..{source_max_length})', n)
        if not tasks or len(tasks) > 5 or type(r) is not int or not 1 <= r <= len(tasks):
            impossible('threshold', 'M must be 1..5, R must be 1..M', n)
        if (profile is not None and profile['id'] == campaign_profiles.ALL_STARS_PROFILE
                and not campaign_profiles.has_all_stars(level)):
            impossible('required_stars', 'R must equal task count (M)', n)
        if profile is not None:
            if level['stage'] != stage:
                bad('schedule', f'Expected stage={stage}', n)
        elif production:
            expected_r = 4 if n == 30 else [1, 1, 2, 2, 3, 3][min(stage, 6) - 1]
            if level['stage'] != stage or len(tasks) != min(stage, 5) or r != expected_r:
                bad('schedule', f'Expected stage={stage} M={min(stage, 5)} R={expected_r}', n)
        kinds = [t['type'] for t in tasks]
        if len(set(kinds)) != len(kinds):
            bad('task_types', 'Types must be different within a level', n)
        if profile is None and production and stage < 6 and set(kinds) != {f'T{i}' for i in range(1, stage + 1)}:
            bad('task_types', 'Unexpected types for stage', n)
        if stage == 6:
            master_rows.append(set(kinds))
        answers = answers_for(source, words, minimum=MIN_TASK_LENGTH)
        if not check_exclusions(report, level, answers):
            continue
        excluded = set(level.get('excludedHintTargets', ()))
        safe = answers & familiar
        recognizable_sets.append(safe)
        if profile is not None:
            lower, upper = campaign_profiles.band_of(profile, position)
        else:
            lower, upper = BANDS[min(stage, 6) - 1]
        if (profile is not None or production) and not lower <= len(safe) <= upper:
            bad('answer_band', f'Recognizable={len(safe)}, expected {[lower, upper]}', n)
        row = dict(number=n, answers=sorted(answers), recognizable_count=len(safe), tasks=[])
        report['levels'].append(row)
        for task in tasks:
            kind, key = task['type'], task['id']
            def fail(code, reason):
                bad(code, reason, n, key)
            if not isinstance(key, str) or not key.strip() or key != key.strip() or key in ids:
                fail('task_id', 'Expected globally unique nonblank ID')
            ids.add(key)
            if kind not in {f'T{i}' for i in range(1, 8)}:
                fail('task_type', 'Unknown type: ' + str(kind))
                continue
            needed = task_needed(task)
            param = task.get('minLength' if kind in ('T3', 'T5') else 'n')
            if profile is None and kind != 'T4':
                start, end = CURVES[kind]
                expected = start + (end - start) * seen[kind] // max(1, totals[kind] - 1)
                if production and param != expected:
                    fail('parameter_curve', f'Expected appearance {seen[kind] + 1}: {expected}, got {param}')
            if kind != 'T4':
                if type(param) is not int or param <= 0 or (kind in ('T3', 'T5') and not 3 <= param <= len(source)):
                    fail('parameter_bounds', 'Invalid n/minLength')
                    continue
            seen[kind] += 1
            if type(needed) is not int or needed <= 0:
                fail('parameter_bounds', 'Task must require at least one answer')
                continue
            if kind == 'T4' and profile is None and production:
                riddles = {4: 1, 5: 2, 6: 3}.get(stage)
                if riddles is not None and len(task['targets']) != riddles:
                    fail('riddle_count', f'Expected {riddles} riddle targets in stage {stage}')
            if kind in ('T2', 'T7'):
                letter = task['letter']
                if len(letter) != 1 or letter not in ALPHABET or letter not in source:
                    fail('letter', 'Expected canonical letter present in source')
                if kind == 'T2':
                    if letter == previous_initial:
                        fail('initial_rotation', 'Consecutive T2 appearances repeat initial')
                    previous_initial = letter
            assigned = [task['hintTarget']] if kind == 'T3' else task['targets'] if kind == 'T4' else []
            for target in assigned:
                normalized = normalize(target)
                if normalized in targets:
                    fail('unique_target', 'T3/T4 target repeats after normalization: ' + target)
                targets.add(normalized)
                if target != normalized or target not in answers or target not in familiar or (
                        kind == 'T3' and not t3_accepts(task, target)):
                    fail('assigned_target', 'Not a canonical, distinct, buildable, recognizable target: ' + target)
                if kind == 'T4' and target not in useful:
                    fail('riddle_hint', 'No useful safely masked definition: ' + target)
                if kind == 'T4' and profile is not None:
                    meta = metadata.get(target, {})
                    observed = meta.get('observed_frequency') or {}
                    text = prepared_hint(target, hints.get(target, {})) or ''
                    if not meta.get('noun', False):
                        fail('t4_quality', 'Riddle target is not a noun: ' + target)
                    if target in campaign_profiles.T4_STOPWORDS:
                        fail('t4_quality', 'Riddle target is a function/suspicious word: ' + target)
                    if len(target) < int(t4_policy.get('min_length', 4)):
                        fail('t4_quality', 'Riddle target is too short: ' + target)
                    if observed.get('freq_rank', 10**9) > int(t4_policy.get('max_frequency_rank', 5000)):
                        fail('t4_quality', 'Riddle target is not frequent enough: ' + target)
                    if len(text) < int(t4_policy.get('min_hint_length', 20)):
                        fail('t4_quality', 'Riddle hint is too short: ' + target)
                    if normalize(target) in normalize(text):
                        fail('t4_quality', 'Riddle hint reveals the answer: ' + target)
                if kind == 'T3' and target not in useful:
                    fail('hint_target', 'No useful safely masked definition for hint target: ' + target)
            if kind == 'T4':
                report['t4_quality'].append(dict(
                    level=n, task=key, targets=[
                        dict(word=target,
                             frequency_rank=metadata.get(target, {}).get('observed_frequency', {}).get('freq_rank'),
                             length=len(target),
                             hint_length=len(prepared_hint(target, hints.get(target, {})) or ''),
                             noun=bool(metadata.get(target, {}).get('noun', False)),
                             allowed=(target in t4_allowed if t4_allowed else None))
                        for target in task['targets']]))
            if kind == 'T5':
                ending = task['ending']
                if ending in used_endings:
                    fail('unique_ending', 'Ending repeats: ' + ending)
                used_endings.add(ending)
                if ending != normalize(ending) or not 2 <= len(ending) <= 4 or (endings is not None and ending not in endings):
                    fail('ending', 'Expected meaningful canonical ending from configured inventory')
                if t5_profile_endings is not None and ending not in t5_profile_endings:
                    fail('t5_ending', 'Ending is outside the short15 15K inventory: ' + ending)
            if kind == 'T6':
                theme = task['category']
                if theme in used_categories:
                    fail('unique_category', 'Category repeats: ' + theme)
                used_categories.add(theme)
                if (not theme or theme == 'other' or (categories is not None and theme not in categories)
                        or not any(category(w) == theme for w in words)):
                    fail('category', 'Unknown/non-thematic category: ' + theme)
                if profile is not None and type(task.get('n')) is not int:
                    fail('t6_n', 'T6 n must be an integer')
                expected_words = {w for w in answers if category(w) == theme} - excluded
                if set(task['words']) != expected_words or len(task['words']) != len(set(task['words'])):
                    fail('category_membership', 'T6 words must equal complete independently recounted local set')
                global_count = sum(category(w) == theme for w in familiar)
                if (profile is not None or production) and global_count < category_global_min:
                    fail('category_global_reserve',
                         f'Global recognizable category={global_count}, need {category_global_min}')
                if profile is not None:
                    local_safe = sorted(expected_words & familiar)
                    report['t6_quality'].append(dict(
                        level=n, task=key, category=theme, n=task.get('n'),
                        local_words=sorted(w for w in answers if category(w) == theme),
                        local_recognizable=local_safe, local_recognizable_count=len(local_safe),
                        reserve_min=t6_reserve, global_recognizable=global_count))
            accepted = task_answers(task, answers, category, counted_min_length, excluded)
            if profile is not None and kind == 'T3' and n == profile['levels'] and len(accepted) < 2:
                fail('t3_final_anchor_only',
                     f'Final T3 needs several legal answers, got {len(accepted)}')
            # T4 reserve is measured BEFORE assigning fixed targets, not just targets themselves.
            if kind == 'T4':
                pool = (safe & useful) - excluded
            elif kind == 'T3':
                # T3 awards the star for any legal long answer; the assigned
                # hint anchor is only one of several accepted words.
                pool = accepted
            else:
                pool = safe & accepted
            if profile is not None:
                numerator, denominator = campaign_profiles.reserve_fraction(profile, n, kind)
            else:
                numerator, denominator = (3, 1) if n <= 10 else (5, 2) if n <= 20 else (2, 1)
            minimum = (t6_reserve if kind == 'T6' and t6_reserve is not None
                       else (needed * numerator + denominator - 1) // denominator)
            if len(accepted) < needed:
                impossible('unreachable_task', f'Only {len(accepted)} legal answers; need {needed}', n, key)
            if len(pool) < minimum:
                fail('recognizable_reserve', f'Recognizable reserve={len(pool)}, need {minimum}')
            if kind == 'T7':
                choices = [ch for ch in set(source) if sum(ch in w for w in safe) >= minimum]
                rarest = min(choices, key=lambda ch: (frequencies[ch], ch), default=None)
                if task['letter'] != rarest:
                    fail('rare_letter', f'Expected rarest feasible letter={rarest}, got {task["letter"]}')
            row['tasks'].append(dict(id=key, accepted=sorted(accepted), needed=needed,
                                     reserve=sorted(pool), reserve_required=minimum,
                                     witness=task_witness(task, accepted)))
        # Monotone predicates: union of individual witnesses completes ANY chosen R;
        # simultaneous completions are allowed, so exact equality to R is not required.
        if type(r) is int and 1 <= r <= len(row['tasks']):
            for chosen in combinations(row['tasks'], r):
                found = set().union(*(set(t['witness']) for t in chosen))
                report['r_combinations_checked'] += 1
                for t in chosen:
                    if len(found & set(t['accepted'])) < t['needed']:
                        impossible('r_chain', 'R subset cannot unlock next level/finale', n, t['id'])
    if profile is None and production and (len(master_rows) != 5 or len({tuple(sorted(s)) for s in master_rows}) < 2
                                             or not {'T6', 'T7'} <= set().union(set(), *master_rows)):
        bad('master_rotation', 'Need five master levels with rotation including T6 and T7')
    collisions = [dict(left=i + 1, right=j + 1, intersection=len(a & b), union=len(a | b),
                       jaccard=len(a & b) / len(a | b) if a | b else 0.0)
                  for i, a in enumerate(recognizable_sets) for j, b in enumerate(recognizable_sets) if i < j]
    mean = sum(p['jaccard'] for p in collisions) / max(1, len(collisions))
    maximum = max((p['jaccard'] for p in collisions), default=0.0)
    report['jaccard'] = dict(basis='independently recounted recognizable answer sets',
                             mean=mean, maximum=maximum, pairs=collisions)
    # Отдельная метрика повторяемости обычных коротких слов; raw Jaccard выше
    # не меняется. Вес 3 для длины 3, 2 для длины 4 и 1 для более длинных слов
    # (ориентир 15K — 605); short_weighted считает только слова длины 3-4.
    weight = lambda word: 3 if len(word) == 3 else 2 if len(word) == 4 else 1
    short_weight = lambda word: 3 if len(word) == 3 else 2 if len(word) == 4 else 0
    adjacent = []
    for index, (left, right) in enumerate(zip(recognizable_sets, recognizable_sets[1:])):
        shared = sorted(left & right)
        short = [w for w in shared if 3 <= len(w) <= 4]
        adjacent.append(dict(
            left=sources[index], right=sources[index + 1],
            words=short, weighted=sum(weight(w) for w in shared),
            short_weighted=sum(short_weight(w) for w in shared)))
    repeats = Counter(word for group in recognizable_sets for word in group if 3 <= len(word) <= 4)
    top_short = [dict(word=word, levels=count, weighted=count * weight(word))
                 for word, count in sorted(repeats.items(), key=lambda row: (-row[1], -weight(row[0]), row[0]))[:20]]
    report['short_repeats'] = dict(
        basis='adjacent recognizable answer sets; 3/4-letter words weighted 3/2, longer words 1',
        weights={'3': 3, '4': 2, 'longer': 1},
        weighted_adjacent=sum(row['weighted'] for row in adjacent),
        short_weighted_adjacent=sum(row['short_weighted'] for row in adjacent),
        adjacent_pairs=adjacent,
        repeated_on_at_least_5_levels=sorted(
            (dict(word=word, levels=count) for word, count in repeats.items() if count >= 5),
            key=lambda row: (-row['levels'], row['word'])),
        top20=top_short)
    if profile is not None:
        if len(collisions) != profile['jaccard']['pairs']:
            bad('jaccard_pairs', f"Expected {profile['jaccard']['pairs']} pairs, got {len(collisions)}")
        if mean > profile['jaccard']['mean_max'] or maximum > profile['jaccard']['max_max']:
            bad('jaccard', f"Mean={mean:.8f} (max {profile['jaccard']['mean_max']}), "
                f"maximum={maximum:.8f} (max {profile['jaccard']['max_max']})")
    elif production and (mean > 0.03 or maximum > 0.15):
        bad('jaccard', f'Mean={mean:.8f} (max .03), maximum={maximum:.8f} (max .15)')
    report['preferred_sources'] = sorted(set(sources) & PREFERRED)
    return report


def compare_jvm(report, jvm, hint_inputs):
    def mismatch(code, reason, n=None, task=None):
        issue(report, 'parity_deviations', code, reason, n, task)
    for error in jvm.get('errors', []):
        mismatch('jvm_contract', error['reason'], error.get('level'), error.get('task'))
    report['jvm'] = {key: jvm.get(key) for key in ('r_combinations_checked', 'all_answer_stars', 'finale_reached', 'runtime')}
    if (jvm.get('r_combinations_checked') != report['r_combinations_checked'] or
            jvm.get('all_answer_stars') != sum(len(l['tasks']) for l in report['levels']) or
            jvm.get('finale_reached') is not True):
        mismatch('jvm_chain', 'JVM did not confirm every R subset, full M and finale')
    if jvm.get('alphabet') != ALPHABET:
        mismatch('jvm_alphabet', 'Python/JVM alphabets differ')
    rows = {l['number']: l for l in jvm['levels']}
    if set(rows) != {l['number'] for l in report['levels']}:
        mismatch('jvm_levels', 'Python/JVM level sets differ')
    for level in report['levels']:
        other = rows.get(level['number'], {})
        if level['answers'] != other.get('answers'):
            mismatch('jvm_answers', 'WordIndex/Python legal answer sets differ', level['number'])
        tasks = {t['id']: t for t in other.get('tasks', [])}
        if set(tasks) != {t['id'] for t in level['tasks']}:
            mismatch('jvm_tasks', 'Python/JVM task sets differ', level['number'])
        for task in level['tasks']:
            if task['accepted'] != tasks.get(task['id'], {}).get('accepted'):
                mismatch('jvm_task_answers', 'TaskRules/Python accepted sets differ', level['number'], task['id'])
            runtime = tasks.get(task['id'], {})
            if (runtime.get('target') != task['needed'] or
                    runtime.get('singleton_progress') != dict.fromkeys(task['accepted'], 1)):
                mismatch('jvm_progress', 'Python/JVM target or per-answer progress differs', level['number'], task['id'])
    for word, row in hint_inputs.items():
        if word not in jvm['hints'] or prepared_hint(word, row) != jvm['hints'].get(word):
            # Preserve the task address for every assigned T4; reserve-only words use no task.
            addresses = [(l['number'], t['id']) for l in report['levels'] for t in l['tasks']
                         if word in t.get('riddle_comparison_words', t.get('riddle_targets', []))]
            for n, key in addresses or [(None, None)]:
                mismatch('jvm_hint', 'DefinitionHint/Python text or suitability differs: ' + word, n, key)
    report['jvm_checked'] = True


def load_hint_inputs(database, words):
    """Read-only JSON; full texts exist only in temporary JVM input, never in reports."""
    result = {w: dict(forms=[w], related=[], definitions=[]) for w in words}
    document = lexical_json.read(database)
    for word, info in document['word_metadata'].items():
        if word in result:
            result[word].update(forms=info['forms'], related=info['related'])
    for row in document['definitions']:
        if row['word'] in result and row['word'] not in BANNED:
            result[row['word']]['definitions'].append(row['text'])
    return result


def run(args):
    candidate = json.loads(args.campaign.read_text(encoding='utf-8'))
    profile_path = args.profiles or Path(json.loads((ROOT / 'build/reports/level_profiles/summary.json').read_text())['cache_path'])
    with gzip.open(profile_path, 'rt', encoding='utf-8') as stream:
        document = json.load(stream)
    if document['payload_sha256'] != digest(document['payload']):
        raise ValueError('Corrupted lexical snapshot')
    manifest = json.loads(args.manifest.read_text(encoding='utf-8'))
    actual = dict(words=file_hash(args.words), database=file_hash(args.database),
                  levels=file_hash(args.previous_levels), manifest=file_hash(args.manifest))
    if any(document['inputs'].get(k) != v for k, v in actual.items()):
        raise ValueError('Stale lexical snapshot: words/database/old levels/manifest hash mismatch')
    if actual['words'] != manifest['sha256_words_txt'] or actual['database'] != manifest['definitions']['sha256']:
        raise ValueError('Dictionary/database disagree with manifest')
    # The lexical snapshot stores observations, not an independent semantic accuracy audit.
    words = args.words.read_text(encoding='utf-8').splitlines()
    if len(words) != len(set(words)) or any(w != normalize(w) or not 3 <= len(w) <= 30 for w in words):
        raise ValueError('Noncanonical/duplicate dictionary entries')
    previous = [l['word'] for l in json.loads(args.previous_levels.read_text(encoding='utf-8'))]
    hints = load_hint_inputs(args.database, words)
    endings = json.loads((ROOT / 'tools/campaign_config.json').read_text(encoding='utf-8'))['endings']
    categories = json.loads((ROOT / 'tools/categories.json').read_text(encoding='utf-8'))
    profile = campaign_profiles.get(args.profile) if getattr(args, 'profile', None) else None
    report = validate(candidate, words, document['payload'], hints, previous,
                      endings=endings, categories=categories, profile=profile)
    report['inputs'] = dict(**actual, candidate=file_hash(args.campaign), lexical_snapshot=file_hash(profile_path),
                            validator=file_hash(Path(__file__)),
                            campaign_rules=file_hash(Path(__file__).with_name('campaign_rules.py')))
    if profile is not None:
        # Воспроизводимость: реестр профилей и его digest фиксируются в отчёте,
        # а сам профиль целиком передаётся JVM-валидатору тем же байт-объектом.
        report['profile'].update(
            alphabet_required=profile['alphabet_required'],
            source_sha256=campaign_profiles.source_hashes(
                words=args.words, levels=args.previous_levels,
                manifest=args.manifest, lexical_data=args.database),
            campaign_profiles_sha256=campaign_profiles.profiles_file_sha256())
        report['inputs']['campaign_profiles_sha256'] = campaign_profiles.profiles_file_sha256()
    report['inputs']['core_processors'] = {name: file_hash(ROOT / 'core/src/main/kotlin/com/example/sostavslova/core' / name)
        for name in ('Alphabet.kt', 'WordIndex.kt', 'GameState.kt', 'Campaign.kt', 'TaskRules.kt', 'CampaignRules.kt',
                     'CampaignValidator.kt', 'DefinitionHint.kt', 'HintText.kt', 'HintRules.kt', 'HintLadder.kt')}
    report['inputs']['jvm_audit'] = file_hash(ROOT / 'core/src/test/kotlin/com/example/sostavslova/core/CampaignDatasetAudit.kt')
    # Compare every possible T4 reserve definition, not only the lucky assigned targets.
    relevant = set()
    for level, evidence in zip(candidate['levels'], report['levels']):
        for task, row in zip(level['tasks'], evidence['tasks']):
            if task['type'] == 'T4':
                row['riddle_targets'] = task['targets']
                row['riddle_comparison_words'] = evidence['answers']
                relevant.update(evidence['answers'])
            elif task['type'] == 'T3':
                row['riddle_targets'] = [task['hintTarget']]
                relevant.add(task['hintTarget'])
    hint_inputs = {w: hints[w] for w in sorted(relevant)}
    with tempfile.TemporaryDirectory(prefix='campaign-audit-') as tmp:
        bundle, output = Path(tmp) / 'input.json', Path(tmp) / 'output.json'
        bundle_payload = dict(campaign=candidate, dictionary=words, production=True,
                              hintInputs=hint_inputs)
        if profile is not None:
            # Тот же профиль, что проверяет Python: JVM получает его целиком.
            bundle_payload['profile'] = profile
        bundle.write_text(json.dumps(bundle_payload, ensure_ascii=False), encoding='utf-8')
        command = ([args.java, '-cp', args.jvm_classpath,
                    'com.example.sostavslova.core.CampaignDatasetAudit', str(bundle), str(output)]
                   if args.jvm_classpath else
                   ['bash', str(ROOT / 'gradlew'), '--offline', ':core:auditCampaign', '--console=plain',
                    '--args=' + shlex.join([str(bundle), str(output)])])
        result = subprocess.run(command, cwd=ROOT, capture_output=True, text=True)
        if not output.exists():
            issue(report, 'parity_deviations', 'jvm_execution',
                  'JVM audit failed/unavailable: ' + (result.stdout + result.stderr)[-4000:])
        else:
            compare_jvm(report, json.loads(output.read_text(encoding='utf-8')), hint_inputs)
            if result.returncode:
                issue(report, 'parity_deviations', 'jvm_execution', 'JVM returned nonzero exit code')
    return candidate, report


def validate_installed(args):
    """Validate runtime data without the historical, removed definition database.

    This checks legal answer reserves, not the historical recognizability audit.
    The original GEN-04 mode and its semantic checks remain separate.
    """
    campaign = json.loads(args.campaign.read_text(encoding='utf-8'))
    from tools.multi_campaign_package import PAYLOAD
    if (args.manifest.parent / PAYLOAD).is_file():
        profile = campaign_profiles.get(args.profile)
        if not campaign_profiles.is_explicit(profile):
            raise ValueError('Multi-campaign payload requires an explicit profile')
        return validate_explicit_runtime(args, profile, approved_payload=True)
    manifest = json.loads(args.manifest.read_text(encoding='utf-8'))
    words = args.words.read_text(encoding='utf-8').splitlines()
    profile = campaign_profiles.get(args.profile)
    if campaign_profiles.is_explicit(profile):
        return validate_explicit_runtime(args, profile, manifest)
    manifest_profile = manifest['campaign_source'].get('profile')
    if (campaign_profiles.ALL_STARS_PROFILE in (args.profile, manifest_profile)
            and manifest_profile != args.profile):
        raise ValueError('Strict staged/installed validation requires matching all-stars profiles')
    if (words != sorted(set(words)) or any(w != normalize(w) or not 3 <= len(w) <= 30 for w in words)
            or len(words) != manifest['words'] or file_hash(args.words) != manifest['sha256_words_txt']
            or file_hash(args.campaign) != manifest['campaign_source']['sha256']):
        raise ValueError('Installed dictionary/campaign integrity mismatch')
    riddles_path = args.manifest.parent / 'owned_riddles.json'
    if file_hash(riddles_path) != manifest['owned_riddles']['sha256']:
        raise ValueError('Owned riddles checksum mismatch')
    from tools.build_owned_hints import STRICT_CONTRACT, production_contract, t4_tasks, verify
    from tools.owned_hints_rights import read_json
    riddles = read_json(riddles_path)['riddles']
    expected_keys = {word for task in t4_tasks(campaign) for word in task['targets']}
    contract = getattr(args, 'owned_hints_contract', None)
    runtime_preview = getattr(args, 'runtime_preview', False)
    if runtime_preview and (args.profile != campaign_profiles.ALL_STARS_PROFILE
                            or args.manifest.resolve() == ROOT / 'data/manifest.json' or contract is not None):
        if args.profile != campaign_profiles.ALL_STARS_PROFILE:
            raise ValueError('Strict staged/installed validation requires matching all-stars profiles')
        raise ValueError('Runtime preview requires separate staging without a rights contract')
    if args.manifest.resolve() == ROOT / 'data/manifest.json':
        contract = production_contract(contract)
    elif (args.profile == campaign_profiles.ALL_STARS_PROFILE and contract is None
            and not runtime_preview):
        contract = STRICT_CONTRACT
    if contract is not None:
        directory = args.manifest.parent
        for path, name in ((args.campaign, 'campaign.json'), (args.words, 'words.txt'),
                           (args.manifest, 'manifest.json')):
            if path.resolve() != (directory / name).resolve():
                raise ValueError('Approved runtime validation requires a single staged package directory')
        verify(directory, contract_path=contract, profile=args.profile)
    preview = args.profile == campaign_profiles.ALL_STARS_PROFILE and contract is None
    report = dict(schema='campaign-validation-v1', mode='runtime-preview' if preview else 'installed-runtime',
                  installable=not preview, jvm_checked=False, unreachable=[], balance_deviations=[],
                  parity_deviations=[], levels=[])
    if extra_keys := sorted(set(riddles) - expected_keys):
        issue(report, 'unreachable', 'extra_riddles', 'Unexpected runtime T4 texts: ' + ', '.join(extra_keys))
    if any(not isinstance(text, str) or not text.strip() for text in riddles.values()):
        raise ValueError('Runtime T4 texts must be nonempty strings')
    hints = {w: dict(forms=[w], related=[], definitions=[text]) for w, text in riddles.items()}
    dictionary = set(words)
    for level in campaign['levels']:
        if args.profile == campaign_profiles.ALL_STARS_PROFILE and not campaign_profiles.has_all_stars(level):
            issue(report, 'unreachable', 'required_stars', 'R must equal task count (M)', level['number'])
        answers = answers_for(level['word'], dictionary, minimum=MIN_TASK_LENGTH)
        if not check_exclusions(report, level, answers):
            continue
        row = dict(number=level['number'], answers=sorted(answers), tasks=[])
        report['levels'].append(row)
        for task in level['tasks']:
            accepted = task_accepted(task, answers, campaign['countMinLength'])
            needed = task_needed(task)
            numerator, denominator = campaign_profiles.reserve_fraction(profile, level['number'], task['type'])
            minimum = ((needed * numerator + denominator - 1) // denominator)
            if task['type'] == 'T4':
                # Runtime has fixed authored targets, not a pool of definitions.
                minimum = needed
                if not set(task['targets']) <= set(riddles):
                    issue(report, 'unreachable', 'missing_riddle', 'T4 target lacks owned text', level['number'], task['id'])
            elif task['type'] == 'T6':
                minimum = campaign_profiles.t6_reserve(profile)
                if not set(task['words']) <= answers:
                    issue(report, 'unreachable', 't6_words', 'T6 contains unavailable words', level['number'], task['id'])
            elif task['type'] == 'T3' and task['hintTarget'] not in accepted:
                issue(report, 'unreachable', 'hint_target', 'T3 target is unavailable', level['number'], task['id'])
            if len(accepted) < max(needed, minimum):
                issue(report, 'unreachable', 'runtime_reserve', f'Pool={len(accepted)}, required={minimum}', level['number'], task['id'])
            row['tasks'].append(dict(id=task['id'], accepted=sorted(accepted), needed=needed,
                                     reserve=sorted(accepted), reserve_required=minimum))
    with tempfile.TemporaryDirectory(prefix='installed-campaign-audit-') as temporary:
        bundle, output = Path(temporary) / 'input.json', Path(temporary) / 'output.json'
        bundle.write_text(json.dumps(dict(campaign=campaign, dictionary=words, production=True,
                                         profile=profile, hintInputs=hints), ensure_ascii=False), encoding='utf-8')
        command = ['bash', str(ROOT / 'gradlew'), '--offline', ':core:auditCampaign', '--console=plain',
                   '--args=' + shlex.join([str(bundle), str(output)])]
        result = subprocess.run(command, cwd=ROOT, capture_output=True, text=True)
        if result.returncode or not output.exists():
            issue(report, 'parity_deviations', 'jvm_execution', (result.stdout + result.stderr)[-4000:])
        else:
            jvm = json.loads(output.read_text(encoding='utf-8'))
            report['jvm_checked'] = True
            report['jvm'] = {key: jvm[key] for key in ('r_combinations_checked', 'all_answer_stars', 'finale_reached')}
            for error in jvm['errors']:
                issue(report, 'parity_deviations', 'jvm_error', error['reason'], error.get('level'), error.get('task'))
            if len(jvm['levels']) != len(report['levels']):
                issue(report, 'parity_deviations', 'level_count', 'JVM/Python level count differs')
            for python_level, jvm_level in zip(report['levels'], jvm['levels']):
                if (python_level['number'] != jvm_level['number']
                        or python_level['answers'] != jvm_level['answers']
                        or len(python_level['tasks']) != len(jvm_level['tasks'])):
                    issue(report, 'parity_deviations', 'answers', 'JVM/Python answers differ', python_level['number'])
                for python_task, jvm_task in zip(python_level['tasks'], jvm_level['tasks']):
                    if (python_task['id'] != jvm_task['id'] or python_task['accepted'] != jvm_task['accepted']
                            or python_task['needed'] != jvm_task['target']):
                        issue(report, 'parity_deviations', 'task_answers', 'JVM/Python task differs', python_level['number'], python_task['id'])
    report['inputs'] = dict(words=file_hash(args.words), candidate=file_hash(args.campaign),
                            manifest=file_hash(args.manifest), riddles=file_hash(riddles_path))
    if contract is not None:
        report['inputs']['owned_hints_contract'] = file_hash(contract)
    report['runtime_valid'] = runtime_valid(report)
    return campaign, report


def first_introductions(campaign):
    seen = set()
    result = []
    for level in campaign['levels']:
        for task in level['tasks']:
            kind = task['type']
            if kind not in seen:
                result.append(dict(type=kind, taskId=task['id'], levelNumber=level['number']))
                seen.add(kind)
    return result


def _integer_in(value, low, high):
    return type(value) is int and low <= value <= high


def _role_words(values, source):
    return (isinstance(values, list) and all(
        isinstance(word, str) and word == normalize(word) for word in values)
        and valid_exclusions(values, answers_for(source, values, minimum=MIN_HINT_TARGET_LENGTH)))


def validate_explicit_structure(campaign, profile):
    """Validate the JSON contract of an editorial candidate before loading its dictionary."""
    campaign_profiles.validate_profile(profile)
    levels, stages = campaign['levels'], campaign['stages']
    if not _integer_in(campaign.get('version'), 2, 2) or not _integer_in(
            campaign.get('countMinLength'), COUNT_MIN_LENGTH, COUNT_MIN_LENGTH):
        raise ValueError(f'Expected version=2 and countMinLength={COUNT_MIN_LENGTH}')
    if not isinstance(levels, list) or len(levels) != profile['levels']:
        raise ValueError(f"Expected {profile['levels']} levels")
    if not isinstance(stages, list):
        raise ValueError('stages must be an array')
    stage_numbers, stage_at = set(), {}
    next_level = 1
    for stage in stages:
        number, first, last = stage['number'], stage['firstLevel'], stage['lastLevel']
        title = stage.get('titleKey')
        if type(number) is not int or number <= 0 or number in stage_numbers:
            raise ValueError('Expected unique positive stage number')
        if not _integer_in(first, next_level, next_level) or not _integer_in(last, first, len(levels)):
            raise ValueError('Expected ordered and contiguous visual groups')
        if not isinstance(title, str) or not title.strip():
            raise ValueError('Expected nonblank stage titleKey')
        stage_numbers.add(number)
        stage_at.update((position, number) for position in range(first, last + 1))
        next_level = last + 1
    if stages and next_level != len(levels) + 1:
        raise ValueError('Visual groups must cover every level')

    sources, ids, targets, endings, categories = set(), set(), set(), set(), set()
    minimum = profile['thresholds']['source_min_length']
    maximum = profile['thresholds']['source_max_length']
    for position, level in enumerate(levels, 1):
        def fail(reason):
            raise ValueError(f'L{position}: {reason}')

        source, tasks = level['word'], level['tasks']
        if not _integer_in(level.get('number'), position, position):
            fail('Expected ordered level number')
        if (not isinstance(source, str) or source != normalize(source) or source in sources
                or source in BANNED or not minimum <= len(source) <= maximum):
            fail(f'Expected unique permitted canonical source of length {minimum}..{maximum}')
        sources.add(source)
        if 'stage' in level and (type(level['stage']) is not int or level['stage'] != stage_at.get(position)):
            fail('Inconsistent visual group')
        if not _integer_in(level.get('initialHintBudget'), 3, 5):
            fail('Expected explicit integer initialHintBudget in 3..5')
        if not isinstance(tasks, list) or not 1 <= len(tasks) <= 5 or not campaign_profiles.has_all_stars(level):
            fail('Expected 1..5 tasks and R=M')
        excluded = level.get('excludedHintTargets', [])
        if not _role_words(excluded, source):
            fail('Invalid excludedHintTargets')
        kinds = set()
        for task in tasks:
            key, kind = task.get('id'), task.get('type')
            if not isinstance(key, str) or not key or key != key.strip() or key in ids:
                fail('Expected globally unique nonblank task ID')
            if not isinstance(kind, str) or kind not in TASK_TYPES or kind in kinds:
                fail(f'{key}: unknown or repeated task type {kind}')
            ids.add(key)
            kinds.add(kind)
            if kind in {'T1', 'T2', 'T6', 'T7', 'T8', 'T9'}:
                count = task.get('n')
                if type(count) is not int or count <= 0:
                    fail(f'{key}: expected a positive integer n')
            if kind in {'T2', 'T7'}:
                letter = task.get('letter')
                if not isinstance(letter, str) or len(letter) != 1 or letter not in source:
                    fail(f'{key}: expected a canonical letter from the source')
            if kind in {'T3', 'T5'} and not _integer_in(task.get('minLength'), MIN_TASK_LENGTH, len(source)):
                fail(f'{key}: invalid minLength')
            if kind == 'T8' and not _integer_in(task.get('minLength', T8_DEFAULT_MIN_LENGTH), 5, 6):
                fail(f'{key}: T8 minLength must be 5 or 6')
            if kind == 'T9' and task['n'] > len(set(source)):
                fail(f'{key}: T9 n exceeds the number of distinct source letters')

            assigned = []
            if kind in {'T3', 'T5'} and not _role_words(task.get('excludedWords', []), source):
                fail(f'{key}: invalid excludedWords')
            if kind == 'T3':
                assigned = [task.get('hintTarget')]
            elif kind in {'T4', 'T6'}:
                assigned = task.get('targets' if kind == 'T4' else 'words')
                if not assigned:
                    fail(f'{key}: expected a nonempty list of assigned words')
            if not _role_words(assigned, source) or set(assigned) & (BANNED | set(excluded)):
                fail(f'{key}: invalid or excluded assigned target')
            if kind in {'T3', 'T4'}:
                if targets.intersection(assigned):
                    fail(f'{key}: repeated assigned T3/T4 target')
                targets.update(assigned)
            if kind == 'T3' and not t3_accepts(task, assigned[0]):
                fail(f'{key}: T3 hintTarget is shorter than minLength or excluded')
            if kind == 'T5':
                needed, ending = task_needed(task), task.get('ending')
                if not _integer_in(needed, 1, 2):
                    fail(f'{key}: T5 n must be 1 or 2')
                if (not isinstance(ending, str) or ending != normalize(ending)
                        or not 1 <= len(ending) <= len(source) or ending in endings
                        or (needed == 2 and not 2 <= len(ending) <= 3)):
                    fail(f'{key}: invalid or repeated T5 ending')
                endings.add(ending)
            if kind == 'T6':
                theme = task.get('category')
                if (not isinstance(theme, str) or not theme or theme != theme.strip()
                        or theme in categories):
                    fail(f'{key}: missing or repeated category')
                categories.add(theme)
                if task['n'] > len(assigned):
                    fail(f'{key}: T6 n exceeds its local list')
        if profile['require_t1_progression'] and ('T1' not in kinds or (position == 1 and kinds != {'T1'})):
            fail('T1 is required on all levels and must be alone on the first level')

    introductions = campaign.get('introductions')
    if (introductions != first_introductions(campaign)
            or any(type(entry['levelNumber']) is not int for entry in introductions)):
        raise ValueError('introductions must match the first occurrence of each task type')
    total = sum(len(level['tasks']) for level in levels)
    if 'maxStars' in campaign and not _integer_in(campaign['maxStars'], total, total):
        raise ValueError(f'maxStars must equal sum of tasks ({total})')
    return total


def validate_editorial_campaign(campaign, profile, dictionary, category_words=None, familiar=()):
    """Recount candidate pools against explicit, read-only editorial inputs."""
    total = validate_explicit_structure(campaign, profile)
    words = set(dictionary)
    if any(not isinstance(word, str) or word != normalize(word)
           or not MIN_INPUT_LENGTH <= len(word) <= MAX_WORD_LENGTH for word in words):
        raise ValueError('Noncanonical words or wrong dictionary word lengths')
    known_categories = json.loads(campaign_profiles.CATEGORIES.read_text(encoding='utf-8'))
    category_words = {} if category_words is None else category_words
    if not isinstance(category_words, dict):
        raise ValueError('Category membership must be a JSON object')
    for theme, members in category_words.items():
        if (theme not in known_categories or theme == 'other' or not isinstance(members, list)
                or not all(isinstance(word, str) and word in words for word in members)
                or len(members) != len(set(members))):
            raise ValueError(f'Invalid dictionary membership for T6 category {theme}')
    familiar = set(familiar)
    report = dict(profile=profile['id'], max_stars=total, levels=[], r_combinations_checked=0)
    for level in campaign['levels']:
        source, number = level['word'], level['number']
        if source not in words:
            raise ValueError(f'L{number}: source is missing from the dictionary')
        answers = answers_for(source, words)
        excluded = level.get('excludedHintTargets', [])
        hint_pool = {word for word in answers if len(word) >= MIN_HINT_TARGET_LENGTH} - BANNED - set(excluded)
        if not valid_exclusions(excluded, answers):
            raise ValueError(f'L{number}: excludedHintTargets contains a word missing from the dictionary')
        row = dict(number=number, answers=sorted(answers), tasks=[])
        for task in level['tasks']:
            kind, key = task['type'], task['id']
            address = f'L{number}/{key}'
            if kind in {'T3', 'T5'} and not valid_exclusions(task.get('excludedWords', []), answers):
                raise ValueError(f'{address}: unavailable excludedWords')
            if kind == 'T3':
                if task['hintTarget'] not in hint_pool:
                    raise ValueError(f'{address}: unavailable T3 hintTarget')
            elif kind == 'T4':
                if not set(task['targets']) <= hint_pool - campaign_profiles.T4_STOPWORDS:
                    raise ValueError(f'{address}: invalid T4 target role')
            elif kind == 'T6':
                theme = task['category']
                if theme not in category_words or set(task['words']) != hint_pool.intersection(category_words[theme]):
                    raise ValueError(f'{address}: T6 requires the complete eligible local list for {theme}')
            accepted = task_answers(task, answers)
            coverage, needed = task_coverage(task, accepted), task_needed(task)
            if coverage < needed:
                raise ValueError(f'{address}: unreachable {kind}: coverage {coverage} < {needed}')
            if kind == 'T5' and needed == 2 and (coverage < 6 or len(accepted & familiar) < 4):
                raise ValueError(f'{address}: T5 n=2 requires 6 answers including 4 familiar')
            row['tasks'].append(dict(id=key, accepted=sorted(accepted), coverage=coverage, needed=needed,
                                     hint_coverage=task_coverage(task, accepted & hint_pool),
                                     familiar_hint_coverage=task_coverage(task, accepted & hint_pool & familiar),
                                     witness=task_witness(task, accepted)))
        # R=M gives exactly one combination. The union can satisfy overlapping tasks.
        witness = set().union(*(set(task['witness']) for task in row['tasks']))
        for task, result in zip(level['tasks'], row['tasks']):
            if task_coverage(task, witness.intersection(result['accepted'])) < result['needed']:
                raise ValueError(f'L{number}/{task["id"]}: all-star witness does not reach the threshold')
        row['witness'] = sorted(witness)
        prefix = set()
        row['witness_progress'] = []
        for word in row['witness']:
            prefix.add(word)
            row['witness_progress'].append([
                min(result['needed'], task_coverage(task, prefix.intersection(result['accepted'])))
                for task, result in zip(level['tasks'], row['tasks'])
            ])
        lower = max(task['needed'] for task in row['tasks'])
        row['witness_bounds'] = dict(lower=lower, upper=len(witness),
                                     exact=(lower if len(witness) == lower else None))
        report['levels'].append(row)
        report['r_combinations_checked'] += 1
    return report


def runtime_valid(report):
    return report['jvm_checked'] and not any(report[key] for key in
        ('unreachable', 'balance_deviations', 'parity_deviations'))


def run_jvm_audit(document, classpath=None, java='java'):
    with tempfile.TemporaryDirectory(prefix='campaign-runtime-audit-') as temporary:
        bundle, output = Path(temporary) / 'input.json', Path(temporary) / 'output.json'
        bundle.write_text(json.dumps(document, ensure_ascii=False), encoding='utf-8')
        paths = [str(bundle), str(output)]
        command = ([java, '-cp', classpath, 'com.example.sostavslova.core.CampaignDatasetAudit', *paths]
                   if classpath else
                   ['bash', str(ROOT / 'gradlew'), '--offline', ':core:auditCampaign', '--console=plain',
                    '--args=' + shlex.join(paths)])
        process = subprocess.run(command, cwd=ROOT, capture_output=True, text=True)
        result = json.loads(output.read_text(encoding='utf-8')) if output.is_file() else None
        return result, process.returncode, (process.stdout + process.stderr)[-4000:]


def validate_explicit_runtime(args, profile, manifest=None, *, approved_payload=False):
    """Audit the same gameplay in both modes. Only the installed path verifies rights."""
    from build_dictionary import manifest_min_length
    from tools.build_owned_hints import encoded, t4_tasks, verify
    from tools.owned_hints_rights import exact, read_json
    from tools.install_short15_package import verify_familiarity

    strict = approved_payload or manifest is not None
    campaign = read_json(args.campaign)
    words = args.words.read_text(encoding='utf-8').splitlines()
    if not words or words != sorted(set(words)):
        raise ValueError('Expected a nonempty sorted dictionary without duplicates')
    category_path = getattr(args, 'category_words', None)
    paths = dict(candidate=args.campaign, words=args.words, familiarity=args.familiarity, riddles=args.riddles)
    if category_path is not None:
        paths['category_words'] = category_path
    inputs = {name: file_hash(path) for name, path in paths.items()}
    if approved_payload:
        from tools.multi_campaign_package import strict_runtime
        directory = args.manifest.parent
        if getattr(args, 'runtime_preview', False):
            raise ValueError('Preview cannot validate an approved payload')
        item = strict_runtime(directory, getattr(args, 'owned_hints_contract', None), profile['id'])
        expected_paths = dict(candidate=item.campaign_path, words=directory / 'words.txt',
                              familiarity=directory / 'word_familiarity.txt', riddles=item.riddles,
                              category_words=directory / item.entry['category_words']['path'])
        if ({name: path.resolve() for name, path in paths.items()}
                != {name: path.resolve() for name, path in expected_paths.items()}
                or any(inputs[name] != item.inputs[name] for name in paths)):
            raise ValueError('Strict runtime paths must come from the approved payload')
        inputs = item.inputs
    elif strict:
        contract = getattr(args, 'owned_hints_contract', None)
        if getattr(args, 'runtime_preview', False) or contract is None:
            raise ValueError('Strict explicit runtime requires an approved owned-hints contract')
        directory = args.manifest.parent
        if any(path.resolve() != (directory / name).resolve() for path, name in (
                (args.campaign, 'campaign.json'), (args.words, 'words.txt'),
                (args.riddles, 'owned_riddles.json'), (args.familiarity, 'word_familiarity.txt'))):
            raise ValueError('Strict runtime requires campaign, dictionary, riddles and familiarity in one staging directory')
        source = manifest['campaign_source']
        minimum = manifest_min_length(manifest) if 'minLen' in manifest else MIN_INPUT_LENGTH
        if (source['profile'] != profile['id'] or source['sha256'] != inputs['candidate']
                or not exact(manifest['words'], len(words)) or manifest['sha256_words_txt'] != inputs['words']
                or any(len(word) < minimum for word in words)
                or manifest['owned_riddles']['sha256'] != inputs['riddles']
                or manifest['source']['license'] != 'CC-BY-SA-4.0'):
            raise ValueError('Strict runtime dictionary, campaign or riddles integrity mismatch')
        verify_familiarity(directory, manifest, len(words))
        verify(directory, contract_path=contract, profile=profile['id'])
        inputs.update(manifest=file_hash(args.manifest), owned_hints_contract=file_hash(contract))
    scores = args.familiarity.read_text(encoding='utf-8').splitlines()
    if len(scores) != len(words) or set(scores) - {'0', '1', '2', '3'}:
        raise ValueError('Familiarity scores 0–3 must align with the dictionary')
    familiar = {word for word, score in zip(words, scores) if score in {'2', '3'}}
    category_words = read_json(category_path) if category_path is not None else None
    report = validate_editorial_campaign(campaign, profile, words, category_words, familiar)
    riddles = read_json(args.riddles)
    texts = riddles['riddles']
    targets = {word for task in t4_tasks(campaign) for word in task['targets']}
    if (not exact({k: v for k, v in riddles.items() if k != 'riddles'},
                  dict(schema='owned-riddles', version=1, license='CC0-1.0'))
            or not isinstance(texts, dict) or set(texts) != targets
            or any(not isinstance(text, str) or not text.strip() for text in texts.values())
            or args.riddles.read_bytes() != encoded(riddles)):
        raise ValueError('Expected canonical riddle payload with exactly the campaign T4 texts')
    hints = {word: dict(forms=[word], related=[], definitions=[text]) for word, text in texts.items()}
    if any(prepared_hint(word, hints[word]) != text for word, text in texts.items()):
        raise ValueError('T4 texts must pass masking and formatting as actually displayed')
    witnesses = [dict(number=row['number'], source=level['word'], words=row['witness'])
                 for level, row in zip(campaign['levels'], report['levels'])]
    report.update(schema='campaign-validation-v1', mode='installed-runtime' if strict else 'candidate-preview',
                  installable=False, jvm_checked=False, unreachable=[], balance_deviations=[],
                  parity_deviations=[], inputs=inputs, witnesses=witnesses,
                  profile_sha256=campaign_profiles.digest(profile))
    bundle = dict(campaign=campaign, dictionary=words, profile=profile['id'], hintInputs=hints, witnesses=witnesses)
    jvm, code, detail = run_jvm_audit(bundle)
    if jvm is not None:
        compare_jvm(report, jvm, hints)
        report['jvm']['witness_stars'] = jvm.get('witness_stars')
        if jvm.get('witness_stars') != report['max_stars']:
            issue(report, 'parity_deviations', 'jvm_witness', 'Witness did not reach all stars')
        for row, other in zip(report['levels'], jvm['levels']):
            if (other.get('witness_stars') != len(row['tasks']) or other.get('witness_no_hints') is not True
                    or other.get('witness_progress') != row['witness_progress']
                    or [task['coverage'] for task in row['tasks']] != [task.get('coverage') for task in other['tasks']]):
                issue(report, 'parity_deviations', 'jvm_coverage', 'JVM/Python witness or coverage differs', row['number'])
    if code or jvm is None:
        issue(report, 'parity_deviations', 'jvm_execution', detail)
    if any(file_hash(path) != inputs[name] for name, path in paths.items()):
        raise ValueError('Runtime audit inputs changed during validation')
    report['runtime_valid'] = runtime_valid(report)
    report['installable'] = strict and report['runtime_valid']
    return campaign, report


def check_candidate_structure(path, profile_id=campaign_profiles.ALL_STARS_PROFILE, registry=campaign_profiles.CONFIG):
    """Strict structural preflight before dictionary/riddle evidence is available."""
    content = path.read_bytes()
    candidate = json.loads(content)
    levels = candidate['levels']
    profile = campaign_profiles.get(profile_id, registry)
    if campaign_profiles.is_explicit(profile):
        validate_explicit_structure(candidate, profile)
    if not levels or any(not campaign_profiles.has_all_stars(level) for level in levels):
        raise ValueError('Each level must have R equal to its positive task count (M)')
    total = sum(len(level['tasks']) for level in levels)
    if 'maxStars' in candidate and (type(candidate['maxStars']) is not int or candidate['maxStars'] != total):
        raise ValueError(f'maxStars must equal sum of tasks ({total})')
    with tempfile.TemporaryDirectory(prefix='campaign-structure-') as temporary:
        bundle, output = Path(temporary) / 'input.json', Path(temporary) / 'output.json'
        bundle.write_text(json.dumps(dict(campaign=candidate, profile=profile_id,
                                         structureOnly=True), ensure_ascii=False), encoding='utf-8')
        command = ['bash', str(ROOT / 'gradlew'), '--offline', ':core:auditCampaign', '--console=plain',
                   '--args=' + shlex.join([str(bundle), str(output)])]
        result = subprocess.run(command, cwd=ROOT, capture_output=True, text=True)
        if result.returncode or not output.exists():
            detail = output.read_text(encoding='utf-8') if output.exists() else (result.stdout + result.stderr)[-4000:]
            raise ValueError('JVM structural check failed: ' + detail)
        if json.loads(output.read_text(encoding='utf-8'))['errors']:
            raise ValueError('JVM structural errors: ' + output.read_text(encoding='utf-8'))
    return dict(profile=profile_id, levels=len(levels),
                required_stars=total, max_stars=total, sha256=hashlib.sha256(content).hexdigest())


def main():
    from tools.multi_campaign_package import PAYLOAD
    from tools.multi_campaign_owned_hints import CAMPAIGN_FILES

    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--installed-data', action='store_true',
                        help='Validate historical short15 installed runtime pools and JVM parity without the definition DB')
    mode.add_argument('--candidate-structure', action='store_true',
                      help='Strict Python/JVM structural validation before reachability and rights checks')
    mode.add_argument('--candidate-preview', action='store_true',
                      help='Audit explicit candidate gameplay before approval; always non-installable')
    parser.add_argument('--campaign', type=Path)
    parser.add_argument('--profile', choices=campaign_profiles.names(),
                        help='Версионированный профиль кампании (например, short15-release-v1); '
                             'без него проверяется 30/100-контракт')
    parser.add_argument('--profiles', type=Path,
                        help='Historical GEN-01 cache, or profile registry JSON with --candidate-structure')
    rights = parser.add_mutually_exclusive_group()
    rights.add_argument('--owned-hints-contract', type=Path,
                        help='Bind approved all-stars evidence to the installed-data validation report')
    rights.add_argument('--runtime-preview', action='store_true',
                        help='Audit all-stars reachability before approval, without producing installable evidence')
    parser.add_argument('--words', type=Path)
    parser.add_argument('--riddles', type=Path, help='Canonical T4 payload for explicit runtime audit')
    parser.add_argument('--familiarity', type=Path, help='Dictionary-aligned familiarity scores for explicit runtime audit')
    parser.add_argument('--category-words', type=Path, help='Editorial category-to-words JSON for T6')
    parser.add_argument('--previous-levels', type=Path, default=ROOT / 'data/levels.json')
    parser.add_argument('--database', type=Path, default=ROOT / 'data/lexical_data.json')
    parser.add_argument('--manifest', type=Path, default=ROOT / 'data/manifest.json')
    parser.add_argument('--output', type=Path, default=ROOT / 'build/reports/campaign_validation')
    parser.add_argument('--jvm-classpath', help='Optional freshly compiled core+audit runtime classpath; JVM check remains mandatory')
    parser.add_argument('--java', default='java', help='Java executable for --jvm-classpath')
    args = parser.parse_args()
    directory = args.manifest.parent
    multi = args.installed_data and (directory / PAYLOAD).is_file()
    args.words = args.words or (directory / 'words.txt' if multi else ROOT / 'data/words.txt')
    if multi:
        if args.output.resolve().is_relative_to(directory.resolve()):
            parser.error('Write strict reports outside the approved payload directory')
        if args.profile not in campaign_profiles.EXPLICIT_LEVEL_COUNTS:
            parser.error('Multi-campaign payload requires an explicit --profile')
        key = args.profile.removesuffix('-all-stars-v1')
        campaign, riddles = CAMPAIGN_FILES[key]
        args.campaign = args.campaign or directory / campaign
        args.riddles = args.riddles or directory / riddles
        args.category_words = args.category_words or directory / f'categories_{key}.json'
    elif args.installed_data and args.manifest.resolve() == ROOT / 'data/manifest.json':
        if args.profile not in (None, campaign_profiles.ALL_STARS_PROFILE) or args.runtime_preview:
            parser.error('Production data requires the approved all-stars profile')
        args.profile = campaign_profiles.ALL_STARS_PROFILE
    if args.campaign is None:
        args.campaign = (args.manifest.parent / 'campaign.json' if args.installed_data
                         else ROOT / 'build/reports/campaign/campaign.json')
    if args.installed_data and args.profile is None:
        parser.error('--installed-data outside production data requires --profile')
    if args.owned_hints_contract is not None and not args.installed_data:
        parser.error('--owned-hints-contract requires --installed-data')
    if args.runtime_preview and (not args.installed_data or args.profile != campaign_profiles.ALL_STARS_PROFILE):
        parser.error('--runtime-preview requires --installed-data and the all-stars profile')
    if args.candidate_structure:
        profile_id = args.profile or campaign_profiles.ALL_STARS_PROFILE
        if profile_id not in {campaign_profiles.ALL_STARS_PROFILE, *campaign_profiles.EXPLICIT_LEVEL_COUNTS}:
            parser.error('--candidate-structure requires an all-stars profile')
        try:
            print(json.dumps(check_candidate_structure(
                args.campaign, profile_id, args.profiles or campaign_profiles.CONFIG), ensure_ascii=False))
            return 0
        except (OSError, ValueError, KeyError, TypeError, IndexError, AttributeError) as error:
            print(str(error), file=sys.stderr)
            return 2
    explicit = args.profile in campaign_profiles.EXPLICIT_LEVEL_COUNTS
    if explicit and args.jvm_classpath is not None:
        parser.error('Explicit runtime checks use the repository Gradle audit')
    if args.candidate_preview and (not explicit or args.riddles is None or args.familiarity is None):
        parser.error('--candidate-preview requires an explicit --profile, --riddles and --familiarity')
    if explicit and not (args.candidate_preview or args.installed_data):
        parser.error('Explicit profiles require --candidate-preview, --installed-data or --candidate-structure')
    if explicit and args.installed_data:
        if args.owned_hints_contract is None:
            parser.error('Strict explicit --installed-data requires --owned-hints-contract')
        args.riddles = args.riddles or args.manifest.parent / 'owned_riddles.json'
        args.familiarity = args.familiarity or args.manifest.parent / 'word_familiarity.txt'
    args.output.mkdir(parents=True, exist_ok=True)
    target = args.output / 'validated_campaign.json'
    # Remove old success BEFORE parsing or starting JVM. A failed rerun is fail-closed.
    target.unlink(missing_ok=True)
    if explicit:
        (args.output / 'witnesses.json').unlink(missing_ok=True)
    try:
        if args.candidate_preview:
            candidate, report = validate_explicit_runtime(args, campaign_profiles.get(args.profile))
        else:
            candidate, report = validate_installed(args) if args.installed_data else run(args)
    except (OSError, ValueError, KeyError, TypeError, IndexError, AttributeError) as error:
        candidate = None
        report = dict(schema='campaign-validation-v1', installable=False, jvm_checked=False,
                      unreachable=[dict(code='input_error', level=None, task=None, reason=str(error))],
                      balance_deviations=[], parity_deviations=[])
    if args.candidate_preview:
        report['mode'] = 'candidate-preview'
        report['installable'] = False
    passed = report.get('runtime_valid', report['installable'] and report['jvm_checked'])
    report['status'] = 'valid' if passed else 'invalid'
    report['installable'] = passed and report['installable']
    (args.output / 'validation_report.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    for name in ('unreachable', 'balance_deviations', 'parity_deviations'):
        (args.output / (name + '.json')).write_text(json.dumps(report[name], ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    if report['installable']:
        # This is a checked COPY in build/, not an application installation.
        target.write_text(json.dumps(candidate, ensure_ascii=False, sort_keys=True, indent=2) + '\n', encoding='utf-8')
    if 'witnesses' in report and passed:
        (args.output / 'witnesses.json').write_text(
            json.dumps(report['witnesses'], ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(json.dumps({k: report[k] for k in ('status', 'installable', 'jvm_checked', 'unreachable',
                                           'balance_deviations', 'parity_deviations')}, ensure_ascii=False))
    return 0 if report['status'] == 'valid' else 2


if __name__ == '__main__':
    raise SystemExit(main())

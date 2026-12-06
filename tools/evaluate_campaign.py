#!/usr/bin/env python3
"""Read-only BAL evaluation of an installed slot or a staged explicit campaign."""
import argparse
from collections import Counter
import gzip
import hashlib
import json
from pathlib import Path
import platform
import shlex
import shutil
import statistics
import subprocess
import sys
import tempfile
from types import SimpleNamespace

import campaign_balance_metrics as metrics
import campaign_overlap as overlap
import campaign_profiles
from campaign_rules import MIN_HINT_TARGET_LENGTH, task_coverage
from game_data_providers import atomic_json
from prepare_frequency import validate as validate_frequency
import rebalance_campaign as legacy
import simulate_campaign as simulation
import validate_campaign as validation

ROOT = validation.ROOT
CONFIG = Path(__file__).with_name('campaign_balance_config.json')
REPORT_SCHEMA = 'campaign-balance-evaluation-report-v1'
POLICY_FIELDS = {'views', 'inputs', 'shows', 'focus_every', 'riddle_retries', 'riddle_scale', 'mask_boost'}
STRATEGIES = ('uniform', 'targeted')
MODES = ('no_letters', 'free_t4', 'economy')
ZONES = ('early', 'middle', 'late', 'final')
SLOTS = ('short10', 'normal15', 'long20')


def integer(value, low=0, high=2**31 - 1):
    return type(value) is int and low <= value <= high


def number(value, low=0., high=1.):
    return type(value) in (float, int) and low <= value <= high


def check_policy(policy):
    if (set(policy) != POLICY_FIELDS or not all(integer(policy[key]) for key in ('views', 'inputs', 'shows', 'riddle_retries'))
            or not integer(policy['focus_every'], 2) or not number(policy['mask_boost'])
            or not number(policy['riddle_scale'], 0, 100)):
        raise ValueError('Invalid BAL player limits or policy')


def load_config(path):
    config = json.loads(path.read_text(encoding='utf-8'))
    if config['schema'] != 'campaign-balance-evaluation-v1' or not isinstance(config['revision'], str) or not config['revision']:
        raise ValueError('Unknown BAL config schema or missing revision')
    if tuple(config['strategies']) != STRATEGIES or tuple(config['hint_modes']) != MODES:
        raise ValueError('Expected both strategies and all three hint modes')
    check_policy(config['policy'])
    knowledge = config['knowledge']
    if (knowledge['curve'] != 'bounded_logistic_log1p_frequency'
            or knowledge['pool'] != 'familiar_dictionary_headwords_3plus'
            or not number(knowledge['floor']) or not number(knowledge['ceiling'])
            or not number(knowledge['slope'], 0, 100)
            or set(knowledge['means']) != {'lower', 'middle', 'upper'}):
        raise ValueError('Invalid BAL knowledge model')
    lower, middle, upper = [knowledge['means'][key] for key in ('lower', 'middle', 'upper')]
    if (not all(number(mean) for mean in (lower, middle, upper))
            or not knowledge['floor'] < lower < middle < upper < knowledge['ceiling']):
        raise ValueError('Cohort means must be ordered within the knowledge curve bounds')
    plan = config['seed_plan']
    roots = plan['comparison'] + plan['verification']
    if (plan['version'] != metrics.SEED_VERSION or any(len(plan[key]) < 2 for key in ('comparison', 'verification'))
            or not all(integer(root, 0, 2**32-1) for root in roots) or len(roots) != len(set(roots))
            or not integer(plan['runs_per_root'], 1) or not integer(plan['bootstrap_repeats'], 1)
            or not integer(plan['bootstrap_seed'], 0, 2**32-1)):
        raise ValueError('Invalid or overlapping BAL seed plan')
    if (set(config['riddle_probability']) != {'unclear', 'unrated_or_mixed', 'clear'}
            or not all(number(value) for value in config['riddle_probability'].values())):
        raise ValueError('Invalid T4 probabilities')
    thresholds = config['diagnostics']['thresholds']
    if (config['diagnostics']['classification'] != 'proposed_diagnostic'
            or not number(config['diagnostics']['neighbor_delta'])
            or set(thresholds) != set(SLOTS)
            or any(set(table) != set(ZONES) for table in thresholds.values())
            or any(len(pair) != 2 or not all(map(number, pair)) or pair[0] > pair[1]
                   for table in thresholds.values() for pair in table.values())):
        raise ValueError('Invalid BAL diagnostic ranges')
    for key, override in config['sensitivity'].items():
        fields = set(override)
        if fields == {'slope'} and number(override['slope'], 0, 100):
            continue
        if fields not in ({'views', 'inputs', 'shows'}, {'riddle_scale'}):
            raise ValueError(f'Invalid sensitivity override {key}')
        check_policy(config['policy'] | override)
    return config


def scenarios(config):
    for cohort in config['knowledge']['means']:
        for strategy in config['strategies']:
            for mode in config['hint_modes']:
                yield dict(id=f'{cohort}/{strategy}/{mode}', cohort=cohort, strategy=strategy,
                           hint_mode=mode, sensitivity=None, policy=config['policy'])
    for name, override in config['sensitivity'].items():
        cohort = f'middle/{name}' if 'slope' in override else 'middle'
        policy = config['policy'] if 'slope' in override else config['policy'] | override
        for mode in ('free_t4', 'economy'):
            yield dict(id=f'middle/targeted/{mode}/{name}', cohort=cohort, strategy='targeted',
                       hint_mode=mode, sensitivity=name, policy=policy)


def calibrate(words, familiarity, frequency, config):
    # Reuse the explicit production calibration pool and lexical curve. Read
    # frequencies once and vary only the parameters declared in this revision.
    settings = dict(config['knowledge'], baseline_mean=config['knowledge']['means']['middle'])
    middle = legacy.calibrate_explicit_knowledge(words, familiarity, frequency, {'knowledge': settings})
    metadata = {word: {'observed_frequency': {'frequency': value}} for word, value in middle.frequencies.items()}
    pool = {word for word, tier in zip(words, familiarity.splitlines())
            if len(word) >= MIN_HINT_TARGET_LENGTH and tier in {'2', '3'}
            and word not in validation.BANNED and middle.frequencies[word] > 0}
    models = {'middle': middle}
    for key, mean in settings['means'].items():
        if key != 'middle':
            models[key] = simulation.Knowledge(metadata, pool, dict(settings, baseline_mean=mean))
    for key, override in config['sensitivity'].items():
        if 'slope' in override:
            models[f'middle/{key}'] = simulation.Knowledge(metadata, pool, settings | override)
    if {curve.pool_sha256 for curve in models.values()} != {middle.pool_sha256}:
        raise ValueError('BAL cohorts must share the same calibration pool')
    probabilities = {key: {word: curve(word) for word in words} for key, curve in models.items()}
    evidence = {key: dict(intercept=curve.intercept, mean=curve.mean, slope=curve.config['slope'],
                          pool_size=curve.pool_size, pool_sha256=curve.pool_sha256) for key, curve in models.items()}
    return probabilities, evidence


def riddle_probabilities(texts, path, config):
    ratings = {}
    if path is not None:
        document = json.loads(path.read_text(encoding='utf-8'))
        ratings = document['ratings']
        if document['schema'] != 'campaign-balance-riddle-ratings-v1' or set(ratings) - texts.keys():
            raise ValueError('Invalid BAL T4 rubric input or unknown target')
    values, evidence = {}, {}
    for answer, text in texts.items():
        text_sha = hashlib.sha256(text.encode()).hexdigest()
        row = ratings.get(answer)
        grade = 'unrated_or_mixed'
        if row is not None:
            axes = row['axes']
            fields = ('clarity', 'uniqueness', 'accessibility', 'no_leak')
            if (row['text_sha256'] != text_sha or set(axes) != set(fields)
                    or not all(integer(score, 0, 2) for score in axes.values())):
                raise ValueError(f'Invalid BAL T4 axes or changed text: {answer}')
            semantic = [axes[key] for key in fields[:3]]
            grade = 'unclear' if 0 in semantic else 'clear' if min(semantic) == 2 else grade
        values[answer] = config['riddle_probability'][grade]
        evidence[answer] = dict(text_sha256=text_sha, rating=row, inference=grade if row else 'unrated',
                                probability=values[answer])
    return values, evidence


def zone(number, count):
    if number == count:
        return 'final'
    if number <= count // 3:
        return 'early'
    return 'middle' if number <= 2 * count // 3 else 'late'


def reserves(level, audit, familiar):
    result = []
    for task, row in zip(level['tasks'], audit['tasks']):
        accepted = set(row['accepted'])
        known = accepted & familiar
        item = dict(task=task, unit='initial' if task['type'] == 'T9' else 'word',
                    needed=row['needed'], accepted=len(accepted), accepted_familiar=len(known),
                    coverage=row['coverage'], reserve=row['coverage'] - row['needed'],
                    familiar_coverage=task_coverage(task, known), hint_coverage=row['hint_coverage'],
                    familiar_hint_coverage=row['familiar_hint_coverage'])
        item['familiar_reserve'] = item['familiar_coverage'] - item['needed']
        if task['type'] == 'T9':
            hint = accepted - validation.BANNED - set(level.get('excludedHintTargets', []))
            known_counts, hint_counts, both_counts = (Counter(word[0] for word in pool)
                                                        for pool in (known, hint, hint & known))
            item['initials'] = {key: dict(accepted=total, familiar=known_counts[key],
                                         hint=hint_counts[key], familiar_hint=both_counts[key])
                                for key, total in sorted(Counter(word[0] for word in accepted).items())}
        result.append(item)
    return result


def launch_jvm(bundle, work):
    path, raw = work / 'input.json', work / 'trace.jsonl'
    atomic_json(path, bundle)
    command = ['bash', str(ROOT / 'gradlew'), '--offline', ':core:evaluateCampaignBalance', '--console=plain',
               '--args=' + shlex.join([str(path), str(raw)])]
    process = subprocess.run(command, cwd=ROOT, capture_output=True, text=True)
    if process.returncode or not raw.is_file():
        raise ValueError('BAL JVM evaluation failed: ' + (process.stdout + process.stderr)[-4000:])
    return raw


def verify_trace(stream, levels, cells, roots, runs, slot, all_roots):
    header = json.loads(next(stream, 'null'))
    if header != dict(schema=metrics.JVM_SCHEMA, seed_version=metrics.SEED_VERSION,
                      metrics=list(metrics.METRICS), stops=list(metrics.STOPS)):
        raise ValueError('Unsupported BAL JVM trace schema')
    used = set()
    for level in sorted(levels, key=lambda row: row['word']):
        source = level['word']
        fingerprints = {root: metrics.seed_fingerprint(slot, source, root, runs, used) for root in all_roots}
        gathered = {cell['id']: {} for cell in cells}
        for root in roots:
            for cell in cells:
                row = json.loads(next(stream, 'null'))
                if (row is None or (row['level'], row['source'], row['root'], row['scenario'], row['seed_sha256'])
                        != (level['number'], source, root, cell['id'], fingerprints[root])):
                    raise ValueError(f'Python/JVM BAL seed or trace mismatch: {slot}/{source}/{root}/{cell["id"]}')
                sessions = row['sessions']
                if len(sessions) != runs:
                    raise ValueError(f'Incomplete JVM session set: {slot}/{source}/{root}/{cell["id"]}')
                gathered[cell['id']][root] = sessions
        yield source, gathered
    if next(stream, None) is not None:
        raise ValueError('Unexpected trailing JVM session rows')


def run_aggregate(gathered, task_ids, root_sets, cells, thresholds, reference, seed_plan):
    output = []
    for cell in cells:
        cell_id = cell['id']
        samples = gathered[cell_id]
        other = reference[cell_id] if reference is not None else None
        row = dict(id=cell_id, roots={}, by_phase={})
        for root, sessions in samples.items():
            won = sum(session[0] == 0 for session in sessions)
            no_paid = sum(session[0] == 0 and session[metrics.COLUMN['paid_shows']] == 0 for session in sessions)
            row['roots'][str(root)] = dict(p_win=metrics.probability(won, len(sessions)),
                                           p_no_hints=metrics.probability(no_paid, len(sessions)))
        for phase, roots in root_sets.items():
            phase_result = metrics.session_metrics([row for root in roots for row in samples[root]], task_ids)
            direction = {'economy': 'too_hard', 'free_t4': 'too_easy'}.get(cell['hint_mode'])
            if cell['id'] in ('middle/targeted/economy', 'middle/targeted/free_t4'):
                threshold = thresholds[0 if direction == 'too_hard' else 1]
                signal = metrics.signal(phase_result['p_win'], direction, threshold)
                if signal:
                    signal['roots_supporting'] = [root for root in roots if metrics.signal(
                        row['roots'][str(root)]['p_win'], direction, threshold)]
                    signal['each_root_supports'] = len(signal['roots_supporting']) == len(roots)
                phase_result['diagnostic'] = signal
            if other is not None:
                def won(session, *, independent):
                    return session[0] == 0 and (not independent or session[metrics.COLUMN['paid_shows']] == 0)

                phase_result['paired'] = {}
                for metric in ('p_win', 'p_no_hints'):
                    independent = metric == 'p_no_hints'
                    pairs = [[int(won(after, independent=independent)) - int(won(before, independent=independent))
                              for before, after in zip(other[root], samples[root])] for root in roots]
                    phase_result['paired'][metric] = metrics.paired_delta(
                        pairs, seed_plan['bootstrap_repeats'], seed_plan['bootstrap_seed'])
            row['by_phase'][phase] = phase_result
        output.append(row)
    return output


def campaign_summary(levels, phases, threshold):
    def primary(row):
        return next(item['by_phase'] for item in row['model'] if item['id'] == 'middle/targeted/economy')

    summary = {}
    for phase in phases:
        sides = {direction: [row['level']['number'] for row in levels if any(
            cell['by_phase'][phase].get('diagnostic', {}).get('rule') == direction
            for cell in row['model'] if cell['by_phase'][phase].get('diagnostic'))]
                 for direction in ('too_easy', 'too_hard')}
        neighbors = []
        for before, after in zip(levels, levels[1:]):
            old, new = (primary(row)[phase] for row in (before, after))
            delta = metrics.independent_delta(old['p_win'], new['p_win'])
            neighbors.append(dict(previous=before['level']['number'], next=after['level']['number'],
                                  p_win=delta, review=abs(delta['delta']) >= threshold,
                                  medians={metric: [item['actions']['all'][metric]['p50'] for item in (old, new)]
                                           for metric in ('attempts', 'found_3plus', 'paid_units')}))
        zones = {}
        for current in ZONES:
            rows = [primary(row)[phase] for row in levels if row['level']['zone'] == current]
            if rows:
                zones[current] = dict(p_win_median=statistics.median(row['p_win']['probability'] for row in rows),
                                      medians={metric: statistics.median(row['actions']['all'][metric]['p50']
                                                                         for row in rows)
                                               for metric in ('attempts', 'found_3plus', 'paid_units')})
        summary[phase] = dict(findings=sides, neighbors=neighbors, zones=zones)
    return summary


def reference_input(directory, metadata, campaign, cells, roots, all_roots, root_sets):
    report = json.loads((directory / 'report.json').read_text(encoding='utf-8'))
    fixed = ('config_sha256', 'frequency', 'words', 'familiarity', 'profile_sha256', 'processors')
    if (report['schema'] != REPORT_SCHEMA or report['slot'] != metadata['slot']
            or any(report['inputs'][name] != metadata['inputs'][name] for name in fixed)
            or not set(root_sets) <= set(report['root_sets'])
            or not set(roots) <= {root for group in report['root_sets'].values() for root in group}
            or sorted(level['word'] for level in campaign['levels']) != sorted(report['campaign']['sources'])):
        raise ValueError('BAL reference has different slot, model, input dictionary, sources or roots')
    path = directory / 'sessions.jsonl.gz'
    if validation.file_hash(path) != report['artifacts'][path.name]:
        raise ValueError('BAL reference session SHA mismatch')
    level_keys = [dict(word=word, number=number) for number, word in enumerate(report['campaign']['sources'], 1)]
    with gzip.open(path, 'rt', encoding='utf-8') as stream:
        chosen = [root for group in report['root_sets'].values() for root in group]
        yield from verify_trace(stream, level_keys, cells, chosen, metadata['runs_per_root'], metadata['slot'], all_roots)


def ensure_output(args):
    out = args.output.resolve()
    forbidden = [ROOT / 'data', ROOT / 'app', ROOT / 'orchestrator']
    if args.installed_data is not None:
        forbidden.append(args.installed_data.resolve())
    if any(out.is_relative_to(path) for path in forbidden):
        raise ValueError('Choose a staging output outside the installed/runtime/protected inputs')
    # A report is published only after validation, simulation and SHA checks.
    if out.exists():
        raise ValueError(f'BAL output already exists: {out}')
    out.parent.mkdir(parents=True, exist_ok=True)
    return out


def check_overlap(args, campaign, audit, profile, paths, words, familiarity, texts, out):
    from tools.owned_hints_rights import decode_json

    scores = dict(zip(words, map(int, familiarity.splitlines()), strict=True))
    rows = [overlap.level_report(level, row, scores, campaign['countMinLength'], texts, args.slot)
            for level, row in zip(campaign['levels'], audit['levels'], strict=True)]
    inputs = dict(audit['inputs'], slot=args.slot, runtime_profile=profile['id'],
                  runtime_profile_sha256=audit['profile_sha256'])
    decision_path = getattr(args, 'overlap_owner_decision', None)
    decision_bytes = decision_path.read_bytes() if decision_path is not None else None
    decision = decode_json(decision_bytes, str(decision_path)) if decision_bytes is not None else None
    if decision_path is not None and not isinstance(decision, dict):
        raise ValueError('Expected an overlap owner decision object')

    report = overlap.apply_policy(rows, inputs, baseline=args.installed_data is not None, decision=decision)
    if decision_bytes is not None:
        report['owner_decision_sha256'] = hashlib.sha256(decision_bytes).hexdigest()
    bundle = dict(schema=overlap.JVM_SCHEMA, campaign=campaign, dictionary=words, profile=profile['id'],
                  witnesses=[dict(level=row['level'], source=row['source'],
                                  routes=[row['joint']['witness'], row['joint']['min_unfamiliar']['witness']])
                             for row in rows])
    with tempfile.TemporaryDirectory(prefix='.bal-overlap-', dir=out.parent) as temp:
        runtime = launch_jvm(bundle, Path(temp))
        with runtime.open(encoding='utf-8') as stream:
            overlap.compare_jvm(report, [json.loads(line) for line in stream])
    report['checks'] = dict(runtime_task_parity='pass', runtime_hint_parity='pass', joint_witness_replay='pass')
    if (any(validation.file_hash(path) != inputs[key] for key, path in (
            ('candidate', paths.campaign), ('words', paths.words), ('familiarity', paths.familiarity),
            ('riddles', paths.riddles), ('category_words', paths.category_words)) if path is not None)
            or (decision_path is not None and validation.file_hash(decision_path) != report['owner_decision_sha256'])):
        raise ValueError('Overlap inputs changed during evaluation')
    return report


def evaluate(args):
    from tools.multi_campaign_package import PAYLOAD, strict_runtime, verify
    from tools.owned_hints_rights import read_json

    out = ensure_output(args)
    profile = campaign_profiles.get(f'{args.slot}-all-stars-v1')

    package = args.installed_data
    history = None
    if package is not None:
        verify(package, args.owned_hints_contract, production=package.resolve() == ROOT / 'data')
        item = strict_runtime(package, args.owned_hints_contract, profile['id'])
        expected_frequency = read_json(package / PAYLOAD)['dictionary']['selection']['frequency_source']['sha256']
        paths = SimpleNamespace(campaign=item.campaign_path, words=package / 'words.txt',
                                familiarity=package / 'word_familiarity.txt', riddles=item.riddles,
                                category_words=package / item.entry['category_words']['path'],
                                manifest=package / 'manifest.json', owned_hints_contract=args.owned_hints_contract)
        history_path = package / f'quality_{args.slot}.json'
        history_sha = validation.file_hash(history_path)
        history = read_json(history_path)
        campaign, audit = validation.validate_explicit_runtime(paths, profile, approved_payload=True)
    else:
        expected_frequency = None
        paths = SimpleNamespace(campaign=args.candidate_preview, words=args.words, familiarity=args.familiarity,
                                riddles=args.riddles, category_words=args.category_words)
        campaign, audit = validation.validate_explicit_runtime(paths, profile)
    if not audit['runtime_valid']:
        raise ValueError(f"BAL prerequisite JVM parity/audit failed: {audit['parity_deviations']}")
    if args.expect_campaign_sha256 is not None and args.expect_campaign_sha256 != audit['inputs']['candidate']:
        raise ValueError('Campaign SHA differs from the frozen variant')
    words = paths.words.read_text(encoding='utf-8').splitlines()
    familiarity = paths.familiarity.read_text(encoding='utf-8')
    texts = read_json(paths.riddles)['riddles']
    overlap_only = getattr(args, 'overlap_only', False)
    overlap_report = None
    if overlap_only or package is None:
        overlap_report = check_overlap(args, campaign, audit, profile, paths, words, familiarity, texts, out)
        if overlap_only or overlap_report['diagnostic_status'] == 'blocked':
            out.mkdir()
            atomic_json(out / 'overlap_report.json', overlap_report)
            return overlap_report

    extra_paths = dict(config=args.config, frequency=args.frequency_list)
    if args.riddle_ratings is not None:
        extra_paths['riddle_ratings'] = args.riddle_ratings
    extra_hashes = {name: validation.file_hash(path) for name, path in extra_paths.items()}
    config_sha = extra_hashes['config']
    config = load_config(args.config)
    plan = config['seed_plan']
    selected_phases = ('comparison', 'verification') if args.phase == 'all' else (args.phase,)
    root_sets = {phase: plan[phase] for phase in selected_phases}
    roots = [root for group in root_sets.values() for root in group]
    all_roots = plan['comparison'] + plan['verification']
    frequency_sha = validate_frequency(args.frequency_list, expected_frequency)
    if frequency_sha != extra_hashes['frequency']:
        raise ValueError('Frequency input changed before validation')
    familiar = {word for word, tier in zip(words, familiarity.splitlines()) if tier in {'2', '3'}}
    probabilities, knowledge = calibrate(words, familiarity, args.frequency_list, config)
    riddles, rubric = riddle_probabilities(texts, args.riddle_ratings, config)
    cells = list(scenarios(config))
    bundle = dict(schema=metrics.JVM_SCHEMA, seed_version=metrics.SEED_VERSION, slot=args.slot,
                  profile=profile['id'], campaign=campaign, dictionary=words, familiarity=familiarity,
                  knowledge=probabilities, riddle_probabilities=riddles, roots=roots,
                  runs=plan['runs_per_root'], scenarios=cells)
    audits = ROOT / 'core/src/test/kotlin/com/example/sostavslova/core'
    processors = {path.name: validation.file_hash(path) for path in (
        Path(__file__), Path(metrics.__file__), ROOT / 'core/build.gradle.kts',
        audits / 'CampaignBalanceAudit.kt', audits / 'CampaignBalancePlayer.kt')}
    processors.update(legacy.runtime_processors())
    inputs = dict(audit['inputs'], config_sha256=config_sha, frequency=frequency_sha, processors=processors,
                  method_sha256=validation.file_hash(ROOT / 'docs/campaign_balance/EVALUATION.md'),
                  profile_sha256=audit['profile_sha256'])
    if args.riddle_ratings is not None:
        inputs['riddle_ratings'] = extra_hashes['riddle_ratings']
    if history is not None:
        inputs['historical_quality'] = history_sha
        inputs['manifest'] = validation.file_hash(paths.manifest)
    sources = [level['word'] for level in campaign['levels']]
    report = dict(schema=REPORT_SCHEMA, slot=args.slot, installable=False, status='measured',
                  inputs=inputs, config=config, root_sets=root_sets, knowledge=knowledge,
                  runs_per_root=plan['runs_per_root'], scenarios=cells,
                  checkout_inputs={name: str(path) for name, path in (vars(paths) | extra_paths).items()
                                   if path is not None},
                  environment=dict(python=platform.python_version(), gradle=(
                      ROOT / 'gradle/wrapper/gradle-wrapper.properties').read_text().split('gradle-')[1].split('-')[0],
                      kotlin=next(line.split('"')[1] for line in (ROOT / 'gradle/libs.versions.toml').read_text().splitlines()
                                  if line.startswith('kotlin = '))),
                  campaign=dict(sources=sources, levels=len(sources), stars=audit['max_stars'],
                                groups=len(campaign['stages']), riddles=len(texts), dictionary=len(words),
                                finale_reached=audit['jvm']['finale_reached'],
                                task_types=dict(Counter(task['type'] for level in campaign['levels']
                                                        for task in level['tasks']))),
                  notes=dict(t6='general_search_without_an_independent_association_source',
                             t4='rubric_probability_proxy; unrated uses configured fallback',
                             lexical='buildable dictionary pool; no model for invalid ordinary input'))
    if overlap_report is not None:
        report['overlap_profile'] = overlap_report['profile']
        report['overlap_diagnostic_status'] = overlap_report['diagnostic_status']
    if args.compare_to is not None:
        report['comparison'] = dict(report_sha256=validation.file_hash(args.compare_to / 'report.json'),
                                    name=str(args.compare_to), method='paired_by_slot_source_root_session')
    audit_by_source = {level['word']: (level, row) for level, row in zip(campaign['levels'], audit['levels'])}
    historical_rows = {row['word']: row for row in history['levels']} if history else {}
    with tempfile.TemporaryDirectory(prefix='.bal-', dir=out.parent) as temp:
        work = Path(temp)
        raw = launch_jvm(bundle, work)
        reference = (reference_input(args.compare_to, report, campaign, cells, roots, all_roots, root_sets)
                     if args.compare_to else {})
        levels = []
        with raw.open(encoding='utf-8') as stream:
            for source, gathered in verify_trace(stream, campaign['levels'], cells, roots, plan['runs_per_root'],
                                                 args.slot, all_roots):
                before_source, before = next(reference) if args.compare_to else (source, None)
                if before_source != source:
                    raise ValueError('BAL reference source order mismatch')
                level, row = audit_by_source[source]
                number = level['number']
                current_zone = zone(number, len(sources))
                tasks = reserves(level, row, familiar)
                analysis = run_aggregate(gathered, [task['id'] for task in level['tasks']], root_sets, cells,
                                         config['diagnostics']['thresholds'][args.slot][current_zone], before, plan)
                level_report = dict(schema='campaign-balance-level-v1', slot=args.slot,
                                    campaign_sha256=inputs['candidate'],
                                    level=dict(source=source, number=number, zone=current_zone, group=level.get('stage'),
                                               R=level['requiredStars'], M=len(tasks),
                                               initial_hint_budget=level['initialHintBudget'],
                                               excluded_hint_targets=level.get('excludedHintTargets', []),
                                               composition=dict(Counter(f"{len(word)}/{int(word in familiar)}"
                                                                        for word in row['answers']))),
                                    reserves=tasks, joint=dict(row['witness_bounds'], witness=row['witness'],
                                                               progress=row['witness_progress']),
                                    editorial={word: rubric[word] for task in level['tasks'] if task['type'] == 'T4'
                                               for word in task['targets']},
                                    manual=dict(status='not_run'), model=analysis)
                if historical_rows:
                    old = historical_rows[source]
                    now = next(cell['by_phase'] for cell in analysis if cell['id'] == 'middle/targeted/economy')
                    level_report['historical_v1'] = {
                        **{metric: old[metric] for metric in ('p_required', 'p_no_hints', 'mean_actions', 'deviations')},
                        'difference': {phase: dict(pass_rate=metrics.independent_delta(old['p_required'], new['p_win']),
                                                   independent_rate=metrics.independent_delta(old['p_no_hints'],
                                                                                              new['p_no_hints']))
                                       for phase, new in now.items()}}
                levels.append(level_report)
        if args.compare_to and next(reference, None) is not None:
            raise ValueError('Unexpected trailing reference levels')
        levels.sort(key=lambda row: row['level']['number'])
        report['summary'] = campaign_summary(levels, selected_phases, config['diagnostics']['neighbor_delta'])
        report['checks'] = dict(runtime_witness_parity='pass', seed_stream_parity='pass',
                                rubric_manual='not_run', android_manual='not_run')
        report['sessions'] = len(levels) * len(cells) * len(roots) * plan['runs_per_root']
        if (any(validation.file_hash(path) != extra_hashes[name] for name, path in extra_paths.items())
                or any(validation.file_hash(path) != inputs[key] for key, path in (
                    ('candidate', paths.campaign), ('words', paths.words), ('familiarity', paths.familiarity),
                    ('riddles', paths.riddles), ('category_words', paths.category_words)) if path is not None)
                or (package is not None and (validation.file_hash(history_path) != history_sha
                    or validation.file_hash(paths.manifest) != inputs['manifest']
                    or validation.file_hash(package / PAYLOAD) != inputs['payload_sha256']))):
            raise ValueError('BAL inputs changed during evaluation')
        with raw.open('rb') as source, (work / 'sessions.jsonl.gz').open('wb') as destination:
            with gzip.GzipFile(filename='', mode='wb', fileobj=destination, mtime=0, compresslevel=3) as compressed:
                shutil.copyfileobj(source, compressed)
        raw.unlink()
        (work / 'input.json').unlink()
        with (work / 'levels.jsonl').open('w', encoding='utf-8') as stream:
            for row in levels:
                stream.write(json.dumps(row, ensure_ascii=False, sort_keys=True, separators=(',', ':')) + '\n')
        atomic_json(work / 'validation_report.json', audit)
        if overlap_report is not None:
            atomic_json(work / 'overlap_report.json', overlap_report)
        report['artifacts'] = {path.name: validation.file_hash(path) for path in sorted(work.iterdir())}
        atomic_json(work / 'report.json', report)
        # Recheck the no-overwrite contract before publishing the artifacts.
        out.mkdir()
        for path in work.iterdir():
            path.replace(out / path.name)
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument('--installed-data', type=Path)
    source.add_argument('--candidate-preview', type=Path)
    parser.add_argument('--slot', required=True, choices=SLOTS)
    parser.add_argument('--config', type=Path, default=CONFIG)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--frequency-list', type=Path)
    parser.add_argument('--overlap-only', action='store_true', help='Check overlaps without running the difficulty model')
    parser.add_argument('--overlap-owner-decision', type=Path, help='Exact owner decision for staged overlap exceptions')
    parser.add_argument('--owned-hints-contract', type=Path)
    parser.add_argument('--words', type=Path)
    parser.add_argument('--familiarity', type=Path)
    parser.add_argument('--riddles', type=Path)
    parser.add_argument('--category-words', type=Path)
    parser.add_argument('--riddle-ratings', type=Path)
    parser.add_argument('--phase', choices=('comparison', 'verification', 'all'), default='comparison')
    parser.add_argument('--expect-campaign-sha256')
    parser.add_argument('--compare-to', type=Path)
    args = parser.parse_args()
    explicit = (args.words, args.familiarity, args.riddles, args.category_words)
    if not args.overlap_only and args.frequency_list is None:
        parser.error('Difficulty evaluation requires --frequency-list')
    if args.installed_data is not None and args.overlap_owner_decision is not None:
        parser.error('Overlap exceptions apply only to candidate previews')
    if args.installed_data is not None and (args.owned_hints_contract is None or any(explicit)):
        parser.error('--installed-data requires its rights contract and uses its own package files')
    if args.candidate_preview is not None and (not all(explicit[:3]) or args.owned_hints_contract is not None):
        parser.error('--candidate-preview requires words, familiarity and riddles; T6 also needs category words')
    if args.candidate_preview is not None and args.phase != 'comparison' and not args.expect_campaign_sha256:
        parser.error('Verification requires --expect-campaign-sha256 for a frozen candidate')
    try:
        report = evaluate(args)
    except (OSError, ValueError, KeyError, TypeError, IndexError, AttributeError) as error:
        parser.exit(2, f'BAL: {error}\n')
    if report['schema'] == overlap.REPORT_SCHEMA:
        fields = ('slot', 'profile', 'enforcement', 'diagnostic_status', 'counts', 'installable')
    else:
        fields = ('slot', 'status', 'sessions', 'overlap_diagnostic_status', 'installable')
    print(json.dumps({key: report[key] for key in fields if key in report}, ensure_ascii=False))
    return 2 if report.get('diagnostic_status') == 'blocked' else 0


if __name__ == '__main__':
    sys.exit(main())

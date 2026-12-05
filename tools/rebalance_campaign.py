#!/usr/bin/env python3
"""GEN-05: bounded reallocation + mandatory fresh GEN-04 for every candidate."""
import argparse
from copy import deepcopy
import json
from pathlib import Path
from types import SimpleNamespace

import build_campaign as generation
from build_game_data import frequencies
import campaign_profiles
from campaign_rules import MIN_HINT_TARGET_LENGTH
from game_data_providers import atomic_json
from prepare_frequency import validate as validate_frequency
import simulate_campaign as simulation
import validate_campaign as validation

ROOT = Path(__file__).resolve().parents[1]
JVM_PACKAGE = 'com.example.sostavslova.core'


def calibrate_knowledge(document, words, config):
    metadata = document['payload']['words']
    suitable = {row['word'] for row in document['payload']['assessments']
                if row['role'] == 'target' and row['assessment']['status'] == 'suitable'}
    pool = {word for word in suitable.intersection(words) - validation.BANNED
            if metadata[word]['noun'] and not set(metadata[word]['labels']) & validation.HARD_LABELS
            and metadata[word]['observed_frequency']['frequency'] >= 10}
    return simulation.Knowledge(metadata, pool, config['knowledge'])


def calibrate_explicit_knowledge(words, familiarity, frequency, config):
    observed = frequencies(dict.fromkeys(words, dict(eligible=True, forms=[])), frequency_list=frequency)['words']
    metadata = {word: dict(observed_frequency=value) for word, value in observed.items()}
    pool = {word for word, tier in zip(words, familiarity.splitlines())
            if len(word) >= MIN_HINT_TARGET_LENGTH and tier in {'2', '3'}
            and word not in validation.BANNED and observed[word]['frequency'] > 0}
    config['knowledge']['pool'] = 'familiar_dictionary_headwords_3plus'
    return simulation.Knowledge(metadata, pool, config['knowledge'])


def models(candidate, builder, hints, categories):
    data = {}
    for word, metadata in builder.metadata.items():
        row = hints.get(word, {})
        category = builder.category(word)
        theme = simulation.safe_theme(word, categories[category], row.get('forms', []), row.get('related', [])) if category in categories else None
        data[word] = dict(category=category, theme=theme, definition=validation.prepared_hint(word, row))
    return [simulation.LevelModel(level, builder.answers(level['word']), builder.metadata,
                                  builder.familiar, data, candidate['countMinLength']) for level in candidate['levels']]


def assignment_alternatives(candidate, row, builder, knowledge, limit, profile=None):
    """Change only allowed assignments; numeric appearance curves stay untouched.

    В профиле short15 тема T6 закреплена (профессии), поэтому её нельзя
    перебирать как обычную категорию 30-профиля.
    """
    number = row['level']
    level = candidate['levels'][number - 1]
    local = builder.local(number, level['word'])
    harden = any(d['rule'] == 'max' for d in row['deviations'])
    used_targets = {w for l in candidate['levels'] for t in l['tasks']
                    for w in ([t['hintTarget']] if t['type'] == 'T3' else t.get('targets', []))}
    used_endings = {t['ending'] for l in candidate['levels'] for t in l['tasks'] if t['type'] == 'T5'}
    used_themes = {t['category'] for l in candidate['levels'] for t in l['tasks'] if t['type'] == 'T6'}
    options = []
    for index, task in enumerate(level['tasks']):
        kind = task['type']
        eligible = local[kind]['eligible']
        variants = []
        if kind == 'T2':
            appearances = [t for l in candidate['levels'] for t in l['tasks'] if t['type'] == 'T2']
            position = next(i for i, t in enumerate(appearances) if t['id'] == task['id'])
            neighbors = {appearances[i]['letter'] for i in (position-1, position+1) if 0 <= i < len(appearances)}
            for letter, pool in eligible.items():
                if letter != task['letter'] and letter not in neighbors:
                    variants.append((dict(task, letter=letter), sum(map(knowledge, pool))/task['n']))
        elif kind in ('T3', 'T4'):
            # Never introduce a non-vetted riddle target or a conflicting T3
            # anchor: the reserve pool and the assignment pool are different.
            pool = local[kind].get('assignment_pool',
                                   eligible.get('length' if kind == 'T3' else 'riddles', []))
            for word in pool:
                if word in used_targets:
                    continue
                if kind == 'T3':
                    variants.append((dict(task, hintTarget=word), knowledge(word)))
                else:
                    for position, old in enumerate(task['targets']):
                        targets = task['targets'].copy()
                        targets[position] = word
                        variants.append((dict(task, targets=targets), knowledge(word) - knowledge(old)))
        elif kind == 'T5':
            for ending, pool in eligible.items():
                if ending not in used_endings:
                    variants.append((dict(task, ending=ending), sum(map(knowledge, pool))))
        elif kind == 'T6' and profile is None:
            for category, pool in eligible.items():
                if category not in used_themes:
                    words = [w for w in builder.answers(level['word']) if builder.category(w) == category]
                    variants.append((dict(task, category=category, words=words), sum(map(knowledge, pool))/task['n']))
        # Prioritize predicates that can change success; T3 changes hint selection only.
        for changed, proxy in variants:
            options.append((kind == 'T3', proxy if harden else -proxy, index, changed))
    options.sort(key=lambda o: (o[0], o[1], o[2], validation.digest(o[3])))
    for _, _, index, changed in options[:limit]:
        result = deepcopy(candidate)
        result['levels'][number - 1]['tasks'][index] = changed
        yield result, dict(kind='assignment', level=number, task=changed['id'], parameters=changed)


def source_alternatives(candidate, row, builder, knowledge, limit, profile=None):
    if isinstance(profile, str):
        profile = campaign_profiles.get(profile)
    number = row['level']
    stage = candidate['levels'][number-1]['stage']
    lower, upper = (campaign_profiles.band_of(profile, number)
                    if profile is not None else validation.BANDS[stage-1])
    selected = [l['word'] for l in candidate['levels']]
    harden = any(d['rule'] == 'max' for d in row['deviations'])
    options = []
    for source, profile in sorted(builder.payload['profiles'].items()):
        recognizable = profile['recognizable_answers']
        if (source in selected or not profile['source_eligible'] or not lower <= len(recognizable) <= upper
                or any(not info['eligible'] for info in builder.local(number, source).values())):
            continue
        proxy = sum(map(knowledge, recognizable)) / len(recognizable)
        options.append((proxy if harden else -proxy, source))
    for _, source in sorted(options)[:limit]:
        changed = selected.copy()
        changed[number-1] = source
        # Reallocate all global namespaces, rather than borrowing a conflicting target.
        result, report = builder.attempt(changed)
        if result is not None:
            yield result, dict(kind='source_slot', level=number, old=selected[number-1], new=source)


def score(rows):
    return sum(d['gap'] for row in rows for d in row['deviations'])


def valid(report):
    return report['installable'] and report['jvm_checked']


def search(candidate, config, evaluate, alternatives):
    """The evaluator ALWAYS runs GEN-04, including rejected balance alternatives.

    Dependency injection makes the budget, fail-closed and revalidation contracts
    testable on small synthetic fixtures without launching Gradle.
    """
    visited, trace, best = set(), [], None
    pending = (candidate, dict(kind='initial'))
    for attempt in range(config['rebalance']['max_candidates']):
        if pending is None:
            break
        current, change = pending
        visited.add(validation.digest(current))
        rows, audit = evaluate(current, attempt)
        entry = dict(attempt=attempt, change=change, candidate_sha256=validation.digest(current),
                     gen04_valid=valid(audit), balance_gap=score(rows),
                     failing_levels=[r['level'] for r in rows if r['deviations']],
                     validation_errors={k: len(audit[k]) for k in ('unreachable', 'balance_deviations', 'parity_deviations')})
        trace.append(entry)
        rank = (not valid(audit), score(rows), sum(entry['validation_errors'].values()))
        if best is None or rank < best[0]:
            best = rank, current, rows, audit, attempt
        if valid(audit) and score(rows) == 0:
            return dict(status='balanced', installable=True, campaign=current, levels=rows,
                        validation=audit, selected_attempt=attempt, attempts=trace)
        _, chosen, chosen_rows, _, _ = best
        # Alternate parameter reallocation and source-slot rebuilding.
        pending = next(((c, reason) for c, reason in alternatives(chosen, chosen_rows, attempt)
                        if validation.digest(c) not in visited), None)
    _, chosen, rows, audit, selected_attempt = best
    return dict(status='exhausted', installable=False, campaign=chosen, levels=rows, validation=audit,
                selected_attempt=selected_attempt, attempts=trace,
                exhaustion='candidate_budget' if len(trace) == config['rebalance']['max_candidates'] else 'admissible_alternatives')


def markdown(report):
    lines = ['# CAMPAIGN_REPORT — GEN-05', '',
             'Это оценки фиксированной модели, не измерения аудитории. Лимиты симуляции не ограничивают игрока.', '',
             f"Статус: **{report['status']}**, installable={report['installable']}. "
             f"Режим: {report['mode']}. Проверено кандидатов: {len(report['attempts'])}; выбран №{report['selected_attempt']}.", '',
             'Модель, бюджеты и правило сравнения: [CAMPAIGN_SIMULATION.md](CAMPAIGN_SIMULATION.md), '
             '[конфиг](../tools/campaign_simulation_config.json).', '',
             f"Seed {report['config']['seed']}; {report['config']['runs']} прогонов на уровень/кандидат; "
             '95% интервалы Уилсона (поточечные, без поправки на множественные сравнения). '
             'Сравнение включительное по точечной оценке; интервалы показывают неопределённость, а не меняют пороги.', '',
             f"Калибровочный пул: {report['knowledge']['pool_size']} слов; среднее p={report['knowledge']['mean']:.6f}; "
             f"intercept={report['knowledge']['intercept']:.12f}; SHA-256 пула `{report['knowledge']['pool_sha256']}`.", '',
             f"Входной кандидат SHA-256 `{report['inputs']['campaign']}`; "
             f"выбранный (канонический JSON) `{validation.digest(report['campaign'])}`.", '',
             '| № | Исходник | M/R | Прогоны | P(≥R), 95% ДИ | P(=M), 95% ДИ | Цели: ≥R мин.; M мин.–макс. | Отклонения |',
             '|---|---|---|---|---|---|---|---|']
    def probability(item):
        lo, hi = item['wilson95']
        return f"{item['probability']:.1%} [{lo:.1%}; {hi:.1%}]"
    for row in report['levels']:
        target = row['targets']
        target_label = f"{target['required_min']:.2%}" if target else 'не заданы'
        if (target and 'master_min' in target
                and report['config'].get('profile', {}).get('id') != campaign_profiles.ALL_STARS_PROFILE):
            target_label += f"; {target['master_min']:.2%}–{target['master_max']:.2%}"
        deviation = '; '.join(f"{d['metric']} {d['actual']:.1%}: {d['rule']} {d['target']:.1%}" for d in row['deviations']) or 'нет'
        lines.append(f"| {row['level']} | {row['word']} | {row['M']}/{row['R']} | {row['runs']} | "
                     f"{probability(row['p_required'])} | {probability(row['p_master'])} | "
                     f"{target_label} | {deviation} |")
    reserve_label = ('Резерв T4 измеряется до назначения.' if report['mode'] == 'legacy-diagnostic'
                     else 'Пул T4 состоит из заданных авторских загадок.')
    lines += ['', '## Задания и независимо пересчитанные резервы', '', reserve_label, '',
              '| № | Тип / ID | Параметры | Резерв / минимум |', '|---|---|---|---|']
    evidence = {r['number']: r for r in report['validation']['levels']}
    for level in report['campaign']['levels']:
        by_id = {t['id']: t for t in evidence.get(level['number'], {}).get('tasks', [])}
        for task in level['tasks']:
            params = {k: v for k, v in task.items() if k not in ('id', 'type', 'words')}
            if 'words' in task:
                params['words_count'] = len(task['words'])
                params['words_sha256'] = validation.digest(task['words'])
            row = by_id.get(task['id'])
            reserve = ('не проверен' if row is None else f"{row['coverage']} / {row['needed']}"
                       if 'coverage' in row else f"{len(row['reserve'])} / {row['reserve_required']}")
            lines.append(f"| {level['number']} | {task['type']} / {task['id']} | {json.dumps(params, ensure_ascii=False)} | {reserve} |")
    lines += ['', '## Перебалансировка', '', '| Кандидат | Изменение | GEN-04 | Сумма отклонений | Уровни вне целей |', '|---|---|---|---|---|']
    for entry in report['attempts']:
        reason = {k: v for k, v in entry['change'].items() if k != 'parameters'}
        lines.append(f"| {entry['attempt']} | {json.dumps(reason, ensure_ascii=False)} | {entry['gen04_valid']} | "
                     f"{entry['balance_gap']:.6f} | {entry['failing_levels']} |")
    lines += ['', '## Отказ GEN-04', '']
    for key in ('unreachable', 'balance_deviations', 'parity_deviations'):
        for error in report['validation'][key]:
            lines.append(f"- {key}: уровень {error['level']}, задание {error['task']}, {error['code']}: {error['reason']}")
    lines += ['', 'При исчерпании бюджета модель знания, целевые вероятности и проверки не меняются. '
              'Кандидат не установлен в data/; release и аудит прав этим отчётом не разрешаются.', '']
    return '\n'.join(lines)


def simulate_runtime(args, candidate, words, familiarity, knowledge, config):
    bundle = dict(simulateRuntime=True, campaign=candidate, dictionary=words, familiarity=familiarity,
                  knowledge={word: knowledge(word) for word in words}, player=config['player'],
                  runs=config['runs'], seed=config['seed'], profile=config['profile']['id'])
    result, code, detail = validation.run_jvm_audit(bundle, getattr(args, 'jvm_classpath', None), getattr(args, 'java', 'java'))
    if code or result is None:
        raise ValueError('Симуляция игровыми правилами JVM не выполнена: ' + detail)
    stats = result['levels']
    if [row['level'] for row in stats] != [level['number'] for level in candidate['levels']]:
        raise ValueError('Симуляция JVM не покрыла все уровни кампании')
    rows = []
    for level, row in zip(candidate['levels'], stats):
        histogram = row['histogram']
        if (len(histogram) != len(level['tasks']) + 1 or sum(histogram) != config['runs']
                or any(type(count) is not int or count < 0 for count in histogram)):
            raise ValueError(f"Неверная гистограмма симуляции уровня {level['number']}")
        no_hints = row['no_hints']
        if type(no_hints) is not int or not 0 <= no_hints <= sum(histogram[level['requiredStars']:]):
            raise ValueError(f"Неверный счётчик NO_HINTS уровня {level['number']}")
        rows.append(dict(simulation.summarize(level, histogram, row['actions'], config),
                         p_no_hints=simulation.estimate(no_hints, config['runs'])))
    return rows


def run_runtime(args, *, preview):
    from install_short15_package import verify_familiarity
    from tools.multi_campaign_package import PAYLOAD, strict_runtime

    profile = campaign_profiles.get(getattr(args, 'profile', None) or campaign_profiles.ALL_STARS_PROFILE)
    explicit = campaign_profiles.is_explicit(profile)
    targets = getattr(args, 'runtime_targets', None)
    if not preview and getattr(args, 'owned_hints_contract', None) is None:
        raise ValueError('Approved runtime requires an owned-hints contract')
    if explicit and getattr(args, 'frequency_list', None) is None:
        raise ValueError('Explicit runtime requires a local --frequency-list')
    if explicit and getattr(args, 'jvm_classpath', None) is not None:
        raise ValueError('Explicit runtime checks use the repository Gradle audit')
    multi = not preview and (args.approved_package / PAYLOAD).is_file()
    if multi:
        package = args.approved_package
        item = strict_runtime(package, args.owned_hints_contract, profile['id'])
        approved_targets = package / item.entry['runtime_targets']['path']
        approved_categories = package / item.entry['category_words']['path']
        if (args.config.resolve() != simulation.CONFIG.resolve()
                or (targets is not None and targets.resolve() != approved_targets.resolve())
                or (args.category_words is not None and args.category_words.resolve() != approved_categories.resolve())):
            raise ValueError('Simulation inputs must come from the approved payload')
        targets = approved_targets
    if not preview and explicit and targets is None:
        raise ValueError('Approved explicit runtime requires --runtime-targets')
    config_sha = validation.file_hash(args.config)
    target_sha = validation.file_hash(targets) if targets is not None else None
    config = simulation.load_runtime_config(args.config, profile, targets)
    if preview:
        campaign, words_path = args.candidate_preview, args.words
        familiarity_path = args.familiarity
        audit_args = SimpleNamespace(campaign=campaign, words=words_path, familiarity=familiarity_path,
                                     riddles=args.riddles, category_words=args.category_words)
        candidate, audit = validation.validate_explicit_runtime(audit_args, profile)
    else:
        package = args.approved_package
        campaign, words_path, manifest_path, levels_path, familiarity_path = (
            package / name for name in ('campaign.json', 'words.txt', 'manifest.json', 'levels.json', 'word_familiarity.txt'))
        if multi:
            campaign = item.campaign_path
        candidate, audit = validation.validate_installed(SimpleNamespace(
            profile=profile['id'], campaign=campaign, words=words_path, manifest=manifest_path,
            owned_hints_contract=args.owned_hints_contract, familiarity=familiarity_path,
            category_words=approved_categories if multi else getattr(args, 'category_words', None),
            riddles=item.riddles if multi else package / 'owned_riddles.json',
        ))
    passed_audit = audit['runtime_valid'] if preview else valid(audit)
    audit['status'] = 'valid' if passed_audit else 'invalid'
    atomic_json(args.output / 'validation_report.json', audit)
    if not passed_audit:
        raise ValueError('Runtime audit failed, see validation_report.json')
    if 'witnesses' in audit:
        atomic_json(args.output / 'witnesses.json', audit['witnesses'])

    words = words_path.read_text(encoding='utf-8').splitlines()
    familiarity = familiarity_path.read_text(encoding='utf-8')
    model_inputs = {}
    if not preview:
        manifest = (json.loads((package / PAYLOAD).read_text(encoding='utf-8'))['dictionary'] if multi
                    else json.loads(manifest_path.read_text(encoding='utf-8')))
        if not explicit:
            verify_familiarity(package, manifest, len(words))
    if explicit:
        expected_frequency = None if preview else manifest['selection']['frequency_source']['sha256']
        model_inputs['frequency'] = validate_frequency(args.frequency_list, expected_frequency)
        knowledge = calibrate_explicit_knowledge(words, familiarity, args.frequency_list, config)
    else:
        document = generation.selection.load_snapshot(args.profiles, words_path, levels_path)
        selection = manifest['selection']
        expected = dict(dump=manifest['source']['sha256_input'], frequency=selection['frequency_source']['sha256'])
        if 'editorial_layer' in selection:
            expected['editorial_layer'] = selection['editorial_layer']['sha256']
        if (validation.file_hash(levels_path) != manifest['sha256_levels_json']
                or any(document['inputs'].get(key) != value for key, value in expected.items())):
            raise ValueError('Измерения GEN-01 не соответствуют утверждённому пакету')
        knowledge = calibrate_knowledge(document, words, config)
        model_inputs.update(profiles=validation.file_hash(args.profiles), previous_levels=validation.file_hash(levels_path))
    config['max_stars'] = config['profile']['max_stars'] = sum(len(level['tasks']) for level in candidate['levels'])
    config['runtime_player'] = dict(
        policy='uniform search, authored riddle guess, then Kotlin letter ladder',
        riddle_guesses='one per unsolved authored T4 after search, using guess_success.DEFINITION; consumes input attempt only',
        hint_rules='core:HintRules/HintLadder/HintEconomy', random='Kotlin Random; independent knowledge and action streams',
        trial_scope='independent level trials; found words and hint history persist within each trial',
    )
    rows = simulate_runtime(args, candidate, words, familiarity, knowledge, config)
    if (validation.file_hash(args.config) != config_sha
            or (targets is not None and validation.file_hash(targets) != target_sha)
            or (explicit and (validation.file_hash(args.frequency_list) != model_inputs['frequency']
                              or validation.file_hash(campaign) != audit['inputs']['candidate']
                              or validation.file_hash(words_path) != audit['inputs']['words']
                              or validation.file_hash(familiarity_path) != audit['inputs']['familiarity']))):
        raise ValueError('Simulation inputs changed during the runtime audit')
    passed = all(not row['deviations'] for row in rows)
    status = ('measured' if config['targets'][0] is None else 'balanced' if passed else 'out_of_bounds')
    installable = not preview and passed
    report = dict(
        schema='campaign-simulation-report-v1', mode='candidate-preview' if preview else 'approved-runtime',
        status=status, runtime_valid=True, installable=installable,
        campaign=candidate, levels=rows, validation=audit, selected_attempt=0,
        attempts=[dict(attempt=0, change=dict(kind='candidate_preview' if preview else 'approved_candidate'),
                       gen04_valid=True, balance_gap=score(rows),
                       failing_levels=[row['level'] for row in rows if row['deviations']])], config=config,
        knowledge=dict(intercept=knowledge.intercept, mean=knowledge.mean, pool_size=knowledge.pool_size,
                       pool_sha256=knowledge.pool_sha256),
        inputs={**audit['inputs'], **model_inputs, 'campaign': audit['inputs']['candidate'],
                'config': config_sha, 'familiarity': validation.file_hash(familiarity_path),
                'campaign_profiles_sha256': campaign_profiles.profiles_file_sha256(),
                'processors': runtime_processors()},
    )
    if targets is not None:
        report['inputs']['runtime_targets'] = target_sha
    report_path = args.output / 'simulation_report.json'
    atomic_json(report_path, report)
    (args.output / 'CAMPAIGN_REPORT.md').write_text(markdown(report), encoding='utf-8')
    if installable:
        (args.output / 'balanced_campaign.json').write_bytes(campaign.read_bytes())
        campaign_sha = audit['inputs']['candidate']
        atomic_json(args.output / 'quality_report.json', dict(
            mode='approved-runtime', installable=True,
            campaign=dict(sha256=campaign_sha, levels=len(rows), master_stars=config['max_stars']),
            hashes={'campaign.json': campaign_sha, 'simulation_report.json': validation.file_hash(report_path)},
        ))
    return report


def run_approved(args):
    return run_runtime(args, preview=False)


def runtime_processors():
    core = ROOT / 'core/src'
    relative = Path(*JVM_PACKAGE.split('.'))
    runtime = core / 'main/kotlin' / relative
    audits = core / 'test/kotlin' / relative
    paths = [Path(__file__), Path(simulation.__file__), Path(validation.__file__),
             ROOT / 'tools/campaign_rules.py', ROOT / 'tools/build_owned_hints.py',
             audits / 'RuntimeCampaignSimulation.kt', audits / 'CampaignDatasetAudit.kt']
    paths += [runtime / name for name in ('HintRules.kt', 'HintLadder.kt', 'HintEconomy.kt', 'TaskRules.kt',
                                          'CampaignValidator.kt', 'CampaignRules.kt', 'AchievementRules.kt',
                                          'GameState.kt', 'WordIndex.kt', 'WordFamiliarity.kt', 'Campaign.kt')]
    return {path.name: validation.file_hash(path) for path in paths}


def run(args):
    args.output.mkdir(parents=True, exist_ok=True)
    (args.output / 'balanced_campaign.json').unlink(missing_ok=True)
    preview = getattr(args, 'candidate_preview', None) is not None
    if preview or getattr(args, 'approved_package', None) is not None:
        for name in ('quality_report.json', 'validation_report.json', 'CAMPAIGN_REPORT.md',
                     'witnesses.json', 'simulation_report.json'):
            (args.output / name).unlink(missing_ok=True)
        return run_runtime(args, preview=True) if preview else run_approved(args)
    profile = campaign_profiles.get(args.profile) if getattr(args, 'profile', None) else None
    all_stars = profile is not None and profile['id'] == campaign_profiles.ALL_STARS_PROFILE
    config = simulation.load_config(args.config, profile)
    candidate = json.loads(args.campaign.read_text(encoding='utf-8'))
    if all_stars:
        invalid = [level['number'] for level in candidate['levels'] if not campaign_profiles.has_all_stars(level)]
        if invalid:
            raise ValueError(f'R must equal task count (M) at levels {invalid}')
        config['max_stars'] = config['profile']['max_stars'] = sum(len(level['tasks']) for level in candidate['levels'])
    # Verify the same upstream artifacts as GEN-03, including local dump SHA-256.
    if args.profiles is None:
        args.profiles = Path(json.loads((ROOT / 'build/reports/level_profiles/summary.json').read_text())['cache_path'])
    document = generation.selection.load_snapshot(args.profiles, args.words, args.previous_levels)
    proposal = json.loads(args.proposal.read_text(encoding='utf-8'))
    generation.verify_inputs(args, document, proposal)
    builder = generation.CampaignBuilder(document['payload'], args.words.read_text().splitlines(),
                                         generation.load_config(), profile)
    # Pool is exactly the global recognizable target rule, not just words occurring in selected levels.
    knowledge = calibrate_knowledge(document, builder.words, config)
    hints = validation.load_hint_inputs(args.database, builder.words)
    categories = json.loads((ROOT / 'tools/categories.json').read_text())
    simulation_cache = {}

    def evaluate(current, attempt):
        directory = args.output / f'attempt-{attempt:02d}'
        directory.mkdir(parents=True, exist_ok=True)
        path = directory / 'campaign.json'
        atomic_json(path, current)
        _, audit = validation.run(SimpleNamespace(**{**vars(args), 'campaign': path}))
        audit['status'] = 'valid' if valid(audit) else 'invalid'
        atomic_json(directory / 'validation_report.json', audit)
        rows = []
        for model in models(current, builder, hints, categories):
            key = validation.digest(model.level)
            if key not in simulation_cache:
                simulation_cache[key] = simulation.simulate(model, knowledge, config)
            rows.append(simulation_cache[key])
        atomic_json(directory / 'simulation.json', rows)
        print(json.dumps(dict(attempt=attempt, gen04_valid=valid(audit), balance_gap=score(rows),
                              failing_levels=[r['level'] for r in rows if r['deviations']]), ensure_ascii=False), flush=True)
        return rows, audit

    def alternatives(current, rows, attempt):
        if all_stars:
            # Редакционный кандидат оценивается с фактическим составом.
            # Перебор использует исторический шаблон и может заменить задания или исходники.
            return
        failed = sorted((r for r in rows if r['deviations']), key=lambda r: (-sum(d['gap'] for d in r['deviations']), r['level']))
        # Also try source rebuilding for GEN-04 failures when balance alone passes.
        if not failed:
            failed = rows
        modes = [source_alternatives, assignment_alternatives] if attempt % 2 else [assignment_alternatives, source_alternatives]
        for mode in modes:
            for row in failed:
                limit = config['rebalance']['source_slots' if mode is source_alternatives else 'alternatives_per_level']
                yield from mode(current, row, builder, knowledge, limit, profile)

    report = search(candidate, config, evaluate, alternatives)
    report.update(schema='campaign-simulation-report-v1', mode='legacy-diagnostic', production_evidence=False, config=config,
                  knowledge=dict(intercept=knowledge.intercept, mean=knowledge.mean, pool_size=knowledge.pool_size, pool_sha256=knowledge.pool_sha256),
                  inputs={name: validation.file_hash(getattr(args, name)) for name in
                          ('campaign', 'config', 'profiles', 'words', 'database', 'manifest', 'dump', 'hints')})
    if profile is not None:
        report['profile'] = dict(id=profile['id'], digest=campaign_profiles.digest(profile),
                                 levels=profile['levels'], max_stars=config['max_stars'],
                                 alphabet_required=profile['alphabet_required'],
                                 thresholds=profile['thresholds'])
        report['inputs']['campaign_profiles_sha256'] = campaign_profiles.profiles_file_sha256()
    report['inputs']['processors'] = {name: validation.file_hash(Path(__file__).with_name(name)) for name in
                                     ('rebalance_campaign.py', 'simulate_campaign.py', 'validate_campaign.py', 'hint_text.py')}
    # Keep the historical generator API and selected copy. Its saved report
    # always excludes installation and production evidence.
    diagnostic = {**report, 'installable': False}
    atomic_json(args.output / 'simulation_report.json', diagnostic)
    (args.output / 'CAMPAIGN_REPORT.md').write_text(markdown(diagnostic), encoding='utf-8')
    if report['installable']:
        atomic_json(args.output / 'balanced_campaign.json', report['campaign'])
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--config', type=Path, default=simulation.CONFIG)
    parser.add_argument('--profile', choices=campaign_profiles.names(),
                        help='Профиль кампании; Python-диагностика поддерживает исторические профили')
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--approved-package', type=Path, help='Утверждённый пакет R=M, проверяемый игровыми правилами')
    mode.add_argument('--candidate-preview', type=Path, help='Явный кандидат до согласования; файл campaign JSON')
    parser.add_argument('--owned-hints-contract', type=Path, help='Контракт прав утверждённого пакета')
    parser.add_argument('--campaign', type=Path, default=ROOT / 'build/reports/campaign/campaign.json')
    parser.add_argument('--profiles', type=Path)
    parser.add_argument('--proposal', type=Path, default=ROOT / 'build/reports/level_words_proposal.json')
    parser.add_argument('--words', type=Path, default=ROOT / 'data/words.txt')
    parser.add_argument('--riddles', type=Path, help='Канонический T4 payload для preview')
    parser.add_argument('--familiarity', type=Path, help='Узнаваемость по строкам --words для preview')
    parser.add_argument('--category-words', type=Path, help='Полная локальная база категорий для T6')
    parser.add_argument('--runtime-targets', type=Path, help='Внешние минимумы P(R=M) по уровням явного профиля')
    parser.add_argument('--frequency-list', type=Path, help='Локальный FrequencyWords для модели узнавания явных профилей')
    parser.add_argument('--previous-levels', type=Path, default=ROOT / 'data/levels.json')
    parser.add_argument('--selection-config', type=Path, default=generation.selection.CONFIG)
    parser.add_argument('--database', type=Path, default=ROOT / 'data/lexical_data.json')
    parser.add_argument('--manifest', type=Path, default=ROOT / 'data/manifest.json')
    parser.add_argument('--dump', type=Path, default=ROOT / '.local/dictionary/raw-wiktextract-data-2026-11-01.jsonl.gz')
    parser.add_argument('--hints', type=Path, default=ROOT / 'build/reports/level_profiles/hints.jvm.jsonl')
    parser.add_argument('--output', type=Path, default=ROOT / 'build/reports/campaign_simulation')
    parser.add_argument('--jvm-classpath')
    parser.add_argument('--java', default='java')
    args = parser.parse_args()
    explicit = args.profile in campaign_profiles.EXPLICIT_LEVEL_COUNTS
    if args.approved_package is not None:
        if args.owned_hints_contract is None or (not explicit and args.profiles is None):
            parser.error('--approved-package требует --owned-hints-contract и --profiles для исторического профиля')
        if not explicit and args.profile not in (None, campaign_profiles.ALL_STARS_PROFILE):
            parser.error('--approved-package требует профиль R=M')
        if args.output.resolve().is_relative_to(args.approved_package.resolve()):
            parser.error('--output должен находиться вне утверждённого пакета')
    elif args.owned_hints_contract is not None:
        parser.error('--owned-hints-contract требует --approved-package')
    if args.candidate_preview is not None and (not explicit or args.familiarity is None or args.riddles is None):
        parser.error('--candidate-preview требует явный --profile, --familiarity и --riddles')
    if explicit and args.frequency_list is None:
        parser.error('Явный профиль требует локальный --frequency-list')
    if explicit and args.candidate_preview is None and args.approved_package is None:
        parser.error('Явный профиль требует --candidate-preview или --approved-package')
    if args.runtime_targets is not None and not explicit:
        parser.error('--runtime-targets требует явный профиль')
    try:
        report = run(args)
    except (OSError, ValueError, KeyError, TypeError, IndexError, AttributeError) as error:
        args.output.mkdir(parents=True, exist_ok=True)
        (args.output / 'balanced_campaign.json').unlink(missing_ok=True)
        mode = ('candidate-preview' if args.candidate_preview is not None else
                'approved-runtime' if args.approved_package is not None else 'legacy-diagnostic')
        atomic_json(args.output / 'simulation_report.json',
                    dict(mode=mode, status='input_error', installable=False, reason=str(error)))
        parser.exit(2, str(error) + '\n')
    print(json.dumps(dict(mode=report['mode'], status=report['status'], selected_attempt=report['selected_attempt'],
                          installable=report['installable'] and report['mode'] != 'legacy-diagnostic'),
                     ensure_ascii=False))
    return 0 if report['installable'] or (args.candidate_preview is not None and report['runtime_valid']) else 2


if __name__ == '__main__':
    raise SystemExit(main())

"""Recount the fixed NC-05 proposal against the installed BAL-P02 dictionary."""
import argparse
import json
from pathlib import Path

from campaign_rules import normalize, task_coverage
from research_new_campaigns import (
    ROOT, assigned_words, check_baseline, check_candidates, load_categories, load_scores,
    read_json, reservations, source_bounds,
)
from validate_campaign import answers_for, first_introductions
from recount import alternate, first_hint_words, require, validate_riddles

HERE = Path(__file__).resolve().parent
REVIEW = HERE.parent


def validate_variant(slot, campaign):
    levels = campaign['levels']
    total = {'themes10': 10, 'trials9': 9}[slot]
    require(campaign['version'] == 2 and campaign['countMinLength'] == 4 and
            campaign['stages'] == [] and campaign['maxStars'] == len(levels) == total and
            [level['number'] for level in levels] == list(range(1, total + 1)) and
            campaign['introductions'] == first_introductions(campaign), f'{slot}: неверная структура')
    require(all(len(level['tasks']) == level['requiredStars'] == 1 and
                3 <= level['initialHintBudget'] <= 5 for level in levels), f'{slot}: задания, R или бюджет')
    tasks = [level['tasks'][0] for level in levels]
    expected = ['T6'] * 10 if slot == 'themes10' else [f'T{i}' for i in range(1, 10)]
    require(sorted(task['type'] for task in tasks) == expected, f'{slot}: набор типов')
    return tasks


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jvm-inputs', type=Path)
    parser.add_argument('--jvm-results', type=Path)
    args = parser.parse_args()
    check_baseline(ROOT)
    data = ROOT / 'data'
    scores = load_scores(data)
    registry = reservations(data)
    folders = {'themes10': REVIEW / 'nc03', 'trials9': REVIEW / 'nc04'}
    campaigns = {slot: read_json(folder / f'{slot}.json') for slot, folder in folders.items()}
    theme_dir, trial_dir = folders.values()
    reserves = {
        'themes10': read_json(theme_dir / 'reserves.json'),
        'trials9': read_json(trial_dir / 'alternatives.json'),
    }
    categories = {}
    for folder in folders.values():
        members = load_categories(folder / 'audited-categories.json', scores)
        require(not categories.keys() & members.keys(), 'Повтор ключа категории')
        categories.update(members)
    theme_pools = read_json(theme_dir / 'pools.json')
    routes = {row['source']: row['witness'] for row in theme_pools}
    routes.update({row['source']: row['words'] for row in read_json(trial_dir / 'witnesses.json')})
    routes.update({row['level']['word']: row['witness'] for row in reserves['trials9']})

    variants = {'main': campaigns, 'all_replacements': {}}
    roles = {}
    for slot, campaign in campaigns.items():
        changes = reserves[slot]
        positions = [row['replaceLevel'] for row in changes]
        require(len(positions) == len(set(positions)) == {'themes10': 4, 'trials9': 9}[slot]
                and all(1 <= i <= len(campaign['levels']) for i in positions), f'{slot}: позиции замен')
        for change in changes:
            position, replacement = change['replaceLevel'], change['level']
            require(replacement['number'] == position and
                    replacement['tasks'][0]['type'] == campaign['levels'][position - 1]['tasks'][0]['type'],
                    f'{slot}/L{position}: неверный тип или номер замены')
        variants['all_replacements'][slot] = alternate(campaign, changes)
        for level in campaign['levels'] + [change['level'] for change in changes]:
            position = (slot, level['number'])
            task, = level['tasks']
            expected_id = f'{slot}-{task["type"].lower()}'
            if slot == 'themes10':
                expected_id += f'-{task["category"]}'
            require(task['id'] == expected_id, f'{position}: идентификатор задания')
            keys = [('word', normalize(word)) for word in [level['word'], *assigned_words(task)]]
            keys.append(('id', task['id']))
            if task['type'] == 'T6':
                keys.append(('category', task['category']))
            for key in keys:
                require(roles.setdefault(key, position) == position,
                        f'{position}: конфликт {key[1]} с {roles[key]}')

    draft = read_json(trial_dir / 'riddles-cc0-draft.json')
    report = dict(dictionary_words=len(scores), reserved_words=len(registry), variants={})
    if args.jvm_inputs:
        args.jvm_inputs.mkdir(parents=True, exist_ok=True)
    for name, pair in variants.items():
        pools = check_candidates(pair, scores, registry, source_bounds(), categories)
        summary = {}
        for slot, campaign in pair.items():
            tasks = validate_variant(slot, campaign)
            targets = [word for task in tasks if task['type'] == 'T4' for word in task['targets']]
            if targets:
                validate_riddles(draft, targets)
            bundle_name = f'{name}-{slot}'
            jvm = read_json(args.jvm_results / f'{bundle_name}.json') if args.jvm_results else None
            if jvm is not None:
                total = campaign['maxStars']
                require(not jvm['errors'] and jvm['finale_reached'] and
                        jvm['witness_stars'] == jvm['all_answer_stars'] == jvm['r_combinations_checked'] == total and
                        len(jvm['levels']) == total and jvm['hints'] == {word: draft['riddles'][word] for word in targets},
                        f'{bundle_name}: расходятся финал или точные тексты T4')
            rows = []
            witnesses = []
            for task, row in zip(tasks, pools['campaigns'][slot], strict=True):
                source, number = row['source'], row['number']
                pool = row['tasks'][0]
                accepted, hints = set(pool['accepted']), pool['hint_words']
                needed = pool['needed']
                witness = routes[source]
                require(set(row['answers']) == answers_for(source, scores), f'{source}: расходится словарный пул')
                require(len(witness) == len(set(witness)) == needed and set(witness) <= accepted and
                        task_coverage(task, witness) == needed, f'{source}: неверный маршрут')
                kind = task['type']
                familiar = pool['familiar_hint_coverage']
                if kind == 'T6':
                    require(2 <= needed <= 4 and len(hints) >= max(5, 2 * needed), f'{source}: резерв T6')
                    theme = categories[task['category']]
                    require(accepted == theme.intersection(row['answers']) == set(hints),
                            f'{source}: пропущенный или исключённый тематический ответ')
                elif kind == 'T5':
                    require(needed == 2 and pool['coverage'] >= 6 and familiar >= 4, f'{source}: резерв T5')
                elif kind == 'T9':
                    require(pool['hint_coverage'] >= (27 * needed + 19) // 20 and familiar >= needed,
                            f'{source}: резерв начал T9')
                if jvm is not None:
                    jvm_row = jvm['levels'][number - 1]
                    jvm_task, = jvm_row['tasks']
                    require(jvm_row['number'] == number and jvm_row['answers'] == row['answers'] and
                            jvm_task['id'] == task['id'] and jvm_task['accepted'] == pool['accepted'] and
                            jvm_task['coverage'] == pool['coverage'] and jvm_task['target'] == needed and
                            jvm_row['witness_stars'] == 1 and jvm_row['witness_no_hints'],
                            f'{bundle_name}/L{number}: расходятся пулы, порог или маршрут')
                witnesses.append(dict(number=number, source=source, words=witness))
                rows.append(dict(number=number, source=source, task=task['id'], needed=needed,
                                 dictionary=len(row['answers']), coverage=pool['coverage'],
                                 familiar=familiar, first_hint_words=first_hint_words(kind, hints, scores)))
            summary[slot] = rows
            if args.jvm_inputs:
                bundle = dict(production=False, campaign=campaign, dictionary=list(scores), witnesses=witnesses,
                              hintInputs={word: dict(definitions=[draft['riddles'][word]], forms=[], related=[])
                                          for word in targets})
                path = args.jvm_inputs / f'{bundle_name}.json'
                path.write_text(json.dumps(bundle, ensure_ascii=False) + '\n', encoding='utf-8')
        report['variants'][name] = dict(assigned_count=len(pools['assigned_registry']), campaigns=summary)
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()

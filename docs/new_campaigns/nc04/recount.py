"""Recount the NC-04 research snapshot and optionally prepare JVM audit inputs."""
import argparse
from collections import Counter
import json
from pathlib import Path
import re

from research_new_campaigns import (
    ROOT, assigned_words, check_baseline, check_candidates, load_categories, load_scores, read_json,
    reservations, source_bounds,
)
from validate_campaign import answers_for, first_introductions, task_coverage

HERE = Path(__file__).resolve().parent
DATA = ROOT / 'data'
NC03 = HERE.parent / 'nc03'


def require(condition, message):
    if not condition:
        raise ValueError(message)


def role_words(level):
    return {level['word'], *(word for task in level['tasks'] for word in assigned_words(task))}


def alternate(campaign, changes):
    by_number = {change['replaceLevel']: change['level'] for change in changes}
    return dict(campaign, levels=[by_number.get(level['number'], level) for level in campaign['levels']])


def first_hint_words(kind, words, scores):
    if kind == 'T4':
        return words

    def priority(word):
        return (scores[word] < 2, max(0, 6 - len(word), len(word) - 8))

    best = min(map(priority, words))
    return [word for word in words if priority(word) == best]


def validate_riddles(draft, targets):
    def canonical_text(text):
        return ' '.join(re.findall('[а-я]+', text.lower().replace('ё', 'е')))

    older = set()
    for path in sorted(DATA.glob('owned_riddles*.json')):
        older.update(map(canonical_text, read_json(path)['riddles'].values()))
    for name in ('owned_hints.json', 'dictionary_campaign_review/bal-04-owned-hints-v2.json',
                 'dictionary_campaign_review/int-02-sources/owned-hints-candidate.json'):
        older.update(canonical_text(entry['hint']) for entry in read_json(ROOT / 'docs' / name)['entries'])
    riddles = draft['riddles']
    require(set(riddles) == set(targets), 'T4: цели и тексты не совпадают')
    require(draft['proposedLicense'] == 'CC0-1.0' and
            draft['status'] == 'pending-owner-approval-and-human-audit', 'T4: требуется проект прав')
    stems = {'роза': ('роз',), 'народ': ('народ',), 'вода': ('вод', 'подвод', 'безвод')}
    texts = {target: canonical_text(text) for target, text in riddles.items()}
    require(len(set(texts.values())) == 3 and not (set(texts.values()) & older), 'T4: повтор текста')
    for target, text in texts.items():
        require(text and not any(token.startswith(stems[target]) for token in text.split()),
                f'T4: ответ или однокоренная подсказка в загадке {target}')


def validate_and_report(campaign, routes, registry, categories, scores):
    levels = campaign['levels']
    require([level['number'] for level in levels] == list(range(1, 10)) and
            len(routes) == campaign['maxStars'] == 9 and campaign['stages'] == [],
            'Требуются девять последовательных уровней без этапов')
    require(all(len(level['tasks']) == level['requiredStars'] == 1 and
                3 <= level['initialHintBudget'] <= 5 for level in levels), 'Неверные задачи, R или бюджет')
    tasks = [level['tasks'][0] for level in levels]
    require(sorted(task['type'] for task in tasks) == [f'T{i}' for i in range(1, 10)] and
            len({task['id'] for task in tasks}) == 9 and
            campaign['introductions'] == first_introductions(campaign), 'Неверный состав T1–T9')
    checked = check_candidates({'trials9': campaign}, scores, registry, source_bounds(), categories)
    rows = []
    for level, route, row, task in zip(levels, routes, checked['campaigns']['trials9'], tasks):
        source, result, kind = level['word'], row['tasks'][0], task['type']
        accepted = set(result['accepted'])
        words = route['words']
        require(set(row['answers']) == answers_for(source, scores), f'{source}: расходится общий пул')
        require(route['number'] == level['number'] and route['source'] == source and
                len(words) == len(set(words)) == result['needed'] and set(words) <= accepted and
                task_coverage(task, words) == result['needed'] and all(scores[w] >= 2 for w in words),
                f'{source}: неверный маршрут')
        if kind == 'T5':
            require(task['n'] == 2 and 2 <= len(task['ending']) <= 3 and result['coverage'] >= 6 and
                    result['familiar_hint_coverage'] >= 4, f'{source}: резерв T5 ниже 6/4')
        if kind == 'T9':
            require(result['hint_coverage'] >= (27 * task['n'] + 19) // 20 and
                    result['familiar_hint_coverage'] >= task['n'], f'{source}: резерв начал T9')
            result['by_initial'] = {
                initial: {score: count for score, count in sorted(Counter(
                    scores[word] for word in result['hint_words'] if word.startswith(initial)).items())}
                for initial in result['initials']
            }
        result['answer_familiarity_counts'] = dict(sorted(Counter(scores[w] for w in accepted).items()))
        result['first_hint_words'] = first_hint_words(kind, result['hint_words'], scores)
        result['excluded_from_hints'] = sorted(accepted - set(result.pop('hint_words')))
        result.pop('familiar_hint_words')
        row['excluded_from_general_hints'] = sorted(set(row['answers']) - set(row.pop('hint_words')))
        row['witness'] = words
        rows.append(row)
    return rows, checked['assigned_registry']


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jvm-inputs', type=Path, help='optional directory for generated audit bundles')
    args = parser.parse_args()
    check_baseline(ROOT)
    scores = load_scores(DATA)
    campaign = read_json(HERE / 'trials9.json')
    routes = read_json(HERE / 'witnesses.json')
    changes = read_json(HERE / 'alternatives.json')
    categories = load_categories(HERE / 'audited-categories.json', scores)
    nc03 = read_json(NC03 / 'themes10.json')
    nc03_registry = read_json(NC03 / 'assigned-registry.json')
    nc03_reserves = read_json(NC03 / 'reserves.json')
    require(set(nc03_registry['main']) == set().union(*(role_words(row) for row in nc03['levels'])) and
            len(nc03_reserves) == len(nc03_registry['reserve']) and
            all(role_words(row['level']) == set(nc03_registry['reserve'][row['level']['tasks'][0]['category']])
                for row in nc03_reserves), 'NC-03: реестр расходится с кандидатами')
    registry = reservations(DATA)
    for word, address in nc03_registry['main'].items():
        require(word not in registry, f'NC-03: повтор {word}')
        registry[word] = [address]
    for reserve, assignments in nc03_registry['reserve'].items():
        for word, address in assignments.items():
            registry.setdefault(word, []).append(f'NC-03 резерв {reserve}: {address}')

    t4 = next(task for level in campaign['levels'] for task in level['tasks'] if task['type'] == 'T4')
    draft = read_json(HERE / 'riddles-cc0-draft.json')
    validate_riddles(draft, t4['targets'])
    require([row['replaceLevel'] for row in changes] == list(range(1, 10)) and
            changes[2]['level']['tasks'][0]['targets'] == t4['targets'], 'Неверные подстановки')
    # Across substitutions, role words may repeat only in alternatives for the same position.
    roles = {}
    for level in campaign['levels'] + [change['level'] for change in changes]:
        for word in role_words(level):
            require(roles.setdefault(word, level['number']) == level['number'],
                    f'Повтор назначенного слова в разных позициях: {word}')

    configurations = [('main', (), routes)]
    for change in changes:
        replacement = dict(number=change['replaceLevel'], source=change['level']['word'], words=change['witness'])
        configurations.append((f"alt-{replacement['number']}", (change,), [
            replacement if route['number'] == replacement['number'] else route for route in routes
        ]))
    snapshot = {}
    if args.jvm_inputs:
        args.jvm_inputs.mkdir(parents=True, exist_ok=True)
    for name, substitutions, witnesses in configurations:
        variant = alternate(campaign, substitutions)
        rows, assigned = validate_and_report(variant, witnesses, registry, categories, scores)
        snapshot[name] = dict(levels=rows, assigned_registry=assigned) if not substitutions else rows[substitutions[0]['replaceLevel'] - 1]
        if args.jvm_inputs:
            bundle = dict(production=False, campaign=variant, dictionary=list(scores), witnesses=witnesses,
                          hintInputs={word: dict(definitions=[text], forms=[], related=[])
                                      for word, text in draft['riddles'].items()})
            (args.jvm_inputs / f'{name}.json').write_text(json.dumps(bundle, ensure_ascii=False) + '\n',
                                                         encoding='utf-8')
    print(json.dumps(snapshot, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()

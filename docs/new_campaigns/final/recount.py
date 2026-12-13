#!/usr/bin/env python3
"""Independent multiset and task recount, checked against the preview's JVM-backed audit."""
import argparse
from collections import Counter
from itertools import combinations
import gzip
import json
from pathlib import Path


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
DATA = ROOT / 'data'


def read(path):
    if path.suffix == '.gz':
        with gzip.open(path, 'rt', encoding='utf-8') as stream:
            return json.load(stream)
    return json.loads(path.read_text(encoding='utf-8'))


def require(condition, detail):
    if not condition:
        raise ValueError(detail)


def task_accepts(task, word, count_min):
    if len(word) < 3:
        return False
    match task['type']:
        case 'T1':
            return len(word) >= count_min
        case 'T2':
            return len(word) >= count_min and word.startswith(task['letter'])
        case 'T3':
            return len(word) >= task['minLength'] and word not in task.get('excludedWords', ())
        case 'T4':
            return word in task['targets']
        case 'T5':
            return len(word) >= task['minLength'] and word.endswith(task['ending'])
        case 'T6':
            return word in task['words']
        case 'T7':
            return task['letter'] in word
        case 'T8':
            return len(word) >= task['minLength']
        case 'T9':
            return True
    raise ValueError(task['type'])


def coverage(kind, words):
    return len({word[0] for word in words}) if kind == 'T9' else len(words)


def first_hints(kind, words, scores):
    if kind == 'T4':
        return sorted(words)

    def priority(word):
        return scores[word] < 2, max(6 - len(word), len(word) - 8, 0)

    best = min(map(priority, words))
    return sorted(word for word in words if priority(word) == best)


def normalized(value):
    return value.lower().replace('ё', 'е')


def recount(reports):
    words = (DATA / 'words.txt').read_text(encoding='utf-8').splitlines()
    scores = dict(zip(words, map(int, (DATA / 'word_familiarity.txt').read_text().splitlines()), strict=True))
    bags = {word: Counter(word) for word in words}
    profile_file = read(HERE / 'profiles.json')
    require(profile_file == read(ROOT / 'tools/new_campaign_preview_profiles.json'), 'Preview profile mismatch')
    witnesses = read(HERE / 'witnesses.json')
    candidate = read(HERE / 'candidate.json')
    results = {}
    for plan, preview in zip(candidate['campaigns'], reports, strict=True):
        slot = plan['slot']
        campaign = read(HERE / plan['campaign'])
        profile = profile_file['profiles'][plan['profile']]
        preview = read(preview)
        checked = preview['validation']
        require(preview['profile'] == profile and checked['jvm_checked'] and not checked['parity_deviations'],
                f'{slot}: no clean preview parity')
        categories = read(HERE / plan['categories'])
        results[slot] = rows = []
        for level, route, official in zip(campaign['levels'], witnesses[slot], checked['levels'], strict=True):
            source, number = level['word'], level['number']
            task, = level['tasks']
            kind = task['type']
            require((route['number'], route['source'], official['number']) == (number, source, number), source)
            answers = {word for word, bag in bags.items() if word != source and bag <= bags[source]}
            accepted = {word for word in answers if task_accepts(task, word, campaign['countMinLength'])}
            hints = accepted - {'прелюбодейка', 'брудершафт', 'праймериз'} - set(level.get('excludedHintTargets', ()))
            familiar = {word for word in hints if scores[word] >= 2}
            target = 1 if kind == 'T3' else len(task['targets']) if kind == 'T4' else task['n']
            official_task, = official['tasks']
            for field, value in dict(id=task['id'], accepted=sorted(accepted), coverage=coverage(kind, accepted),
                                     needed=target, hint_coverage=coverage(kind, hints),
                                     familiar_hint_coverage=coverage(kind, familiar)).items():
                require(official_task[field] == value, f'{slot}/L{number}: {field} parity')
            require(official['answers'] == sorted(answers), f'{slot}/L{number}: all answers parity')
            route_words = route['words']
            require(len(route_words) == target and len(set(route_words)) == target
                    and set(route_words) <= accepted and coverage(kind, route_words) == target,
                    f'{slot}/L{number}: invalid operator witness')
            if kind == 'T6':
                members = set(categories[task['category']])
                require(members & answers == accepted == hints and len(accepted) >= max(5, 2 * target), source)
            if kind == 'T5':
                require(target == 2 and len(accepted) >= 6 and len(familiar) >= 4, source)
            if kind == 'T9':
                require(coverage(kind, hints) >= (27 * target + 19) // 20 and coverage(kind, familiar) >= target, source)
            selected = first_hints(kind, hints, scores)
            known = 1 if kind in {'T2', 'T4'} else len(task['ending']) if kind == 'T5' else 0
            budget = level['initialHintBudget']
            costs = {word: len(word) - known for word in selected}
            row = dict(number=number, source=source, source_familiarity=scores[source], task=task,
                       budget=budget, target=target, coverage=coverage(kind, accepted),
                       familiar_coverage=coverage(kind, familiar), witness=route_words,
                       witness_progress=[min(target, coverage(kind, route_words[:i])) for i in range(1, target + 1)],
                       all_answers=sorted(answers), accepted=sorted(accepted), hintable=sorted(hints),
                       familiar=sorted(familiar), first_hints_paid_price=costs,
                       first_hints_missing_units={word: max(0, cost - budget) for word, cost in costs.items()})
            if kind == 'T9':
                row['initials'] = {letter: dict(accepted=sum(word.startswith(letter) for word in accepted),
                                              hintable=sum(word.startswith(letter) for word in hints),
                                              familiar=sum(word.startswith(letter) for word in familiar))
                                   for letter in sorted({word[0] for word in accepted})}
            rows.append(row)
    all_levels = [(f'{slot}/L{row["number"]}', set(row['all_answers']))
                  for slot, levels in results.items() for row in levels]
    pairs = sorted((dict(left=place_a, right=place_b, common=len(a & b), union=len(a | b),
                         jaccard=len(a & b) / len(a | b))
                    for (place_a, a), (place_b, b) in combinations(all_levels, 2)),
                   key=lambda row: -row['jaccard'])
    return dict(dictionary_words=len(words), levels=results, pairwise_answer_overlap=pairs)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('themes_preview', type=Path)
    parser.add_argument('trials_preview', type=Path)
    args = parser.parse_args()
    print(json.dumps(recount((args.themes_preview, args.trials_preview)), ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()

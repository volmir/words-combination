#!/usr/bin/env python3
"""Read-only selection and pool reports for the two proposed campaigns."""
import argparse
from collections import defaultdict
import json
from pathlib import Path
import sys

import campaign_profiles
from campaign_rules import (COUNT_MIN_LENGTH, MAX_WORD_LENGTH, MIN_HINT_TARGET_LENGTH,
                            MIN_INPUT_LENGTH, normalize, task_coverage, task_needed)
from check_new_campaigns import ROOT, check_baseline, read_json
from multi_campaign_owned_hints import CAMPAIGN_FILES
from pick_level_words import MultisetIndex
from select_level_words import stable_seed
from validate_campaign import BANNED, check_exclusions, task_answers

OLD_SLOTS = ('short10', 'normal15', 'long20')
SOURCE_BANS = BANNED | {'голубизна'}


def assigned_words(task):
    if task['type'] == 'T3':
        return [task['hintTarget']]
    if task['type'] == 'T4':
        return task['targets']
    if task['type'] == 'T6':
        return task['words']
    return []


def reservations(data):
    """Use only the original slots even when the catalog contains the new ones."""
    registry = defaultdict(set)

    def reserve(words, role, origin):
        for word in words:
            registry[normalize(word)].add(f'{origin}/{role}')

    for slot in OLD_SLOTS:
        campaign, riddles = CAMPAIGN_FILES[slot]
        for level in read_json(data / campaign)['levels']:
            origin = f'{campaign}/L{level["number"]}'
            reserve([level['word']], 'source', origin)
            reserve(level.get('excludedHintTargets', []), 'excludedHintTargets', origin)
            for task in level['tasks']:
                address = f'{origin}/{task["id"]}'
                reserve(assigned_words(task), task['type'], address)
                if task['type'] == 'T3':
                    reserve(task.get('excludedWords', []), 'excludedWords', address)
        categories = f'categories_{slot}.json'
        for theme, words in read_json(data / categories).items():
            reserve(words, theme, categories)
        reserve(read_json(data / riddles)['riddles'], 'T4', riddles)
    for level in read_json(data / 'levels.json'):
        reserve([level['word']], 'source', f'levels.json/L{level["index"]}')
    return {word: sorted(origins) for word, origins in sorted(registry.items())}


def load_scores(data):
    words = (data / 'words.txt').read_text(encoding='utf-8').splitlines()
    scores = (data / 'word_familiarity.txt').read_text(encoding='utf-8').splitlines()
    if (len(words) != len(scores) or set(scores) - {'0', '1', '2', '3'}
            or words != sorted(set(words)) or any(
                word != normalize(word) or not MIN_INPUT_LENGTH <= len(word) <= MAX_WORD_LENGTH
                for word in words)):
        raise ValueError('Некорректный словарь или частотные оценки')
    return dict(zip(words, map(int, scores)))


def source_bounds():
    profile = campaign_profiles.get(campaign_profiles.ORDINARY_EXPLICIT_PROFILE)
    limits = profile['thresholds']
    return limits['source_min_length'], limits['source_max_length']


def eligible_source(word, low, high):
    return low <= len(word) <= high and word not in SOURCE_BANS


def select_sources(scores, registry, bounds, seed, size, specified):
    low, high = bounds
    eligible = {word for word in scores if eligible_source(word, low, high) and word not in registry}
    selected = list(dict.fromkeys(map(normalize, specified)))
    for word in selected:
        if word not in eligible:
            raise ValueError(f'Недоступный исходник {word!r}: {registry.get(word, "словарь, длина или запрет")}')
    ranked = sorted(eligible.difference(selected), key=lambda word: (stable_seed(seed, word), word))
    return selected + ranked[:size], len(eligible)


def load_categories(path, scores):
    if path is None:
        return None
    categories = read_json(path)
    taxonomy = read_json(campaign_profiles.CATEGORIES)
    if not isinstance(categories, dict) or not categories:
        raise ValueError('Ожидался непустой объект со списками слов по категориям')
    result = {}
    for theme, words in sorted(categories.items()):
        if (theme not in taxonomy or theme == 'other' or not isinstance(words, list)
                or not all(isinstance(word, str) and word in scores for word in words)
                or len(words) != len(set(words))):
            raise ValueError(f'Некорректный словарный список темы {theme}')
        result[theme] = set(words)
    return result


def hint_words(answers):
    return {word for word in answers if len(word) >= MIN_HINT_TARGET_LENGTH and word not in BANNED}


def sample_pools(index, scores, sources, registry, categories):
    result = []
    for source in sources:
        answers = index.search(source)
        hintable = hint_words(answers)
        themes = {}
        for theme, members in (categories or {}).items():
            pool = hintable & members
            themes[theme] = {
                'words': sorted(pool),
                'familiar_count': sum(scores[word] >= 2 for word in pool),
                'reserved_targets': sorted(pool & registry.keys()),
            }
        result.append(dict(source=source, source_familiarity=scores[source],
                           answers=answers, hint_words=sorted(hintable),
                           familiar_hint_words=sorted(word for word in hintable if scores[word] >= 2),
                           categories=themes))
    return result


def check_candidates(campaigns, scores, registry, bounds, categories=None):
    """Check role conflicts across every supplied candidate and recount all their pools."""
    index = MultisetIndex(scores)
    claimed = {}

    def claim(word, address):
        if not isinstance(word, str) or not word:
            raise ValueError(f'{address}: ожидалось непустое слово')
        key = normalize(word)
        if key in registry:
            raise ValueError(f'{address}: {key} зарезервировано ({", ".join(registry[key])})')
        if key in claimed:
            raise ValueError(f'{address}: повтор {key} ({claimed[key]})')
        if word != key:
            raise ValueError(f'{address}: требуется нормализованное слово {key}')
        claimed[key] = address

    reports = {}
    for name, campaign in campaigns.items():
        rows = []
        reports[name] = rows
        if not campaign['levels']:
            raise ValueError(f'{name}: список уровней пуст')
        count_min = campaign.get('countMinLength', COUNT_MIN_LENGTH)
        for level in campaign['levels']:
            address = f'{name}/L{level["number"]}'
            if not level['tasks']:
                raise ValueError(f'{address}: список заданий пуст')
            source = level['word']
            claim(source, address)
            if source not in scores or not eligible_source(source, *bounds):
                raise ValueError(f'{address}: исходник отсутствует в словаре, запрещён или имеет неверную длину')
            answers = set(index.search(source))
            exclusions = {'unreachable': []}
            check_exclusions(exclusions, level, answers)
            if exclusions['unreachable']:
                details = '; '.join(item['reason'] for item in exclusions['unreachable'])
                raise ValueError(f'{address}: {details}')
            hint_pool = hint_words(answers).difference(level.get('excludedHintTargets', []))
            tasks = []
            for task in level['tasks']:
                task_at = f'{address}/{task["id"]}'
                assigned = assigned_words(task)
                if task['type'] in {'T3', 'T4', 'T6'} and not assigned:
                    raise ValueError(f'{task_at}: требуется назначенная цель')
                accepted = task_answers(task, answers, count_min_length=count_min)
                hints = accepted & hint_pool
                if task['type'] == 'T4':
                    hints -= campaign_profiles.T4_STOPWORDS
                for word in assigned:
                    claim(word, task_at)
                    if word not in hints:
                        raise ValueError(f'{task_at}: недопустимая цель {word}')
                if task['type'] == 'T6' and categories is not None:
                    theme = task['category']
                    if theme not in categories or set(assigned) != hint_pool & categories[theme]:
                        raise ValueError(f'{task_at}: требуется полный допустимый список темы {theme}')
                coverage, needed = task_coverage(task, accepted), task_needed(task)
                if coverage < needed:
                    raise ValueError(f'{task_at}: пул {coverage} меньше порога {needed}')
                familiar = {word for word in hints if scores[word] >= 2}
                task_report = dict(id=task['id'], type=task['type'], accepted=sorted(accepted),
                                   hint_words=sorted(hints), familiar_hint_words=sorted(familiar),
                                   assigned=sorted(assigned), coverage=coverage, needed=needed,
                                   hint_coverage=task_coverage(task, hints),
                                   familiar_hint_coverage=task_coverage(task, familiar))
                if task['type'] == 'T9':
                    task_report['initials'] = sorted({word[0] for word in accepted})
                    task_report['hint_initials'] = sorted({word[0] for word in hints})
                tasks.append(task_report)
            rows.append(dict(number=level['number'], source=source, source_familiarity=scores[source],
                             answers=sorted(answers), hint_words=sorted(hint_pool), tasks=tasks))
    return dict(campaigns=reports, assigned_registry=dict(sorted(claimed.items())))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_subparsers(dest='mode', required=True)
    modes.add_parser('registry', help='print BAL-P02 reservations with provenance')
    sample = modes.add_parser('sample', help='recount selected or reproducibly sampled sources')
    sample.add_argument('--seed', type=int, default=0)
    sample.add_argument('--size', type=int, default=0, help='number of additional sources')
    sample.add_argument('--source', action='append', default=[])
    check = modes.add_parser('check', help='validate role uniqueness and print candidate pools')
    check.add_argument('campaign', type=Path, nargs='+')
    for mode in (sample, check):
        mode.add_argument('--categories', type=Path)
    args = parser.parse_args()
    if args.mode == 'sample' and (args.size < 0 or not (args.size or args.source)):
        parser.error('sample requires --source or positive --size')

    try:
        check_baseline(ROOT)
        data = ROOT / 'data'
        registry = reservations(data)
        if args.mode == 'registry':
            report = registry
        else:
            scores = load_scores(data)
            bounds = source_bounds()
            categories = load_categories(args.categories, scores)
            if args.mode == 'sample':
                sources, total = select_sources(scores, registry, bounds, args.seed, args.size, args.source)
                report = dict(seed=args.seed, requested_size=args.size, eligible_sources=total,
                              pools=sample_pools(MultisetIndex(scores), scores, sources, registry, categories))
            else:
                campaigns = {path.stem: read_json(path) for path in args.campaign}
                if len(campaigns) != len(args.campaign):
                    raise ValueError('Имена файлов кампаний должны различаться')
                report = check_candidates(campaigns, scores, registry, bounds, categories)
        print(json.dumps(report, ensure_ascii=False, indent=2))
    except (OSError, ValueError, KeyError, TypeError) as error:
        print(f'FAIL {error}', file=sys.stderr)
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())

"""Версионированный реестр профилей кампании — единый источник чисел для GEN-02..05.

Все генераторы, валидация, симуляция и перебалансировка обязаны получать числа
профиля отсюда, а не из собственных копий констант. Поведение без профиля
(release-30, 30 уровней / 100 звёзд) остаётся в действующих конфигах и не
затрагивается этим модулем.
"""
import argparse
from copy import deepcopy
import hashlib
import json
from pathlib import Path

from game_data_providers import json_digest

ROOT = Path(__file__).resolve().parents[1]
CONFIG = ROOT / 'tools/campaign_profiles.json'
PREVIEW_CONFIG = ROOT / 'tools/new_campaign_preview_profiles.json'
APPROVED_SPECIALIZED_PROFILES = ROOT / 'docs/new_campaigns/final/profiles.json'
LEVEL_PROFILE_CONFIG = ROOT / 'tools/level_profile_config.json'
CATEGORIES = ROOT / 'tools/categories.json'

# Служебные и подозрительные слова, которые нельзя назначать загадками T4.
# Список не заменяет частотный/тематический фильтр, а закрывает известные
# ложные «существительные» очищенного словаря (местоимения, формы, шум).
T4_STOPWORDS = frozenset('''
есть они она оно така так том рад вид дело раз три два один это все всё как что кто где когда там тут уже еще ещё
или но да нет не ни же ли бы мы вы я он его ее её их нас вас себя свой своя свое своё этот тот та то те весь вся
какой такой чей который которые потому поэтому также тоже только даже ведь вот вон ну уж мол де ага ого под пот лет
эта эти этих тех этого эту этой этом этим ими нам вами нами мной тобой кем чем кого чего кому чему перед через между
над без для при про около после до от по из у к о об во на за с со а и абы дабы либо нежели чем
'''.split())


def sha256_file(path):
    h = hashlib.sha256()
    with Path(path).open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()


def load(path=CONFIG):
    document = json.loads(Path(path).read_text(encoding='utf-8'))
    if document.get('schema') != 'campaign-profiles-v1':
        raise ValueError('Неизвестная схема реестра профилей')
    if not isinstance(document.get('profiles'), dict) or not document['profiles']:
        raise ValueError('Реестр профилей пуст')
    for section in ('profiles', 'explicit_profiles'):
        entries = document.get(section, {})
        if not isinstance(entries, dict):
            raise ValueError('Ожидался объект ' + section)
        for key, profile in entries.items():
            if not isinstance(profile, dict) or profile.get('id') != key:
                raise ValueError('Профиль не совпадает с ключом реестра: ' + str(key))
    return document


ALL_STARS_PROFILE = 'short15-all-stars-v1'
ORDINARY_EXPLICIT_PROFILE = 'normal15-all-stars-v1'
STANDARD_LEVEL_COUNTS = {
    'short10-all-stars-v1': 10,
    ORDINARY_EXPLICIT_PROFILE: 15,
    'long20-all-stars-v1': 20,
}
PREVIEW_LEVEL_COUNTS = {'themes10-all-stars-v1': 10, 'trials9-all-stars-v1': 9}
EXPLICIT_LEVEL_COUNTS = STANDARD_LEVEL_COUNTS | PREVIEW_LEVEL_COUNTS


def is_explicit(profile):
    return profile['id'] in EXPLICIT_LEVEL_COUNTS


def legacy_only(profile):
    if profile is not None and (is_explicit(profile) or profile['id'] in PREVIEW_LEVEL_COUNTS):
        raise ValueError('Исторический конвейер 30/short15. Для нового профиля используйте '
                         'campaign_review_import.py --candidate.')


def has_all_stars(level):
    required = level.get('requiredStars')
    tasks = level.get('tasks')
    return isinstance(tasks, list) and type(required) is int and required == len(tasks) and required > 0


def get(name, path=CONFIG):
    """Проверенный профиль по ID; возвращает независимую копию."""
    if name in PREVIEW_LEVEL_COUNTS:
        return get_preview(name, APPROVED_SPECIALIZED_PROFILES)
    document = load(path)
    if name in EXPLICIT_LEVEL_COUNTS:
        profile = document.get('explicit_profiles', {}).get(name)
        if profile is None:
            raise ValueError('Явный профиль отсутствует в реестре: ' + name)
        validate_profile(profile)
        return profile
    base_name = 'short15-release-v1' if name == ALL_STARS_PROFILE else name
    if base_name not in document['profiles']:
        raise ValueError('Неизвестный профиль кампании: ' + str(name))
    profile = deepcopy(document['profiles'][base_name])
    if name == ALL_STARS_PROFILE:
        # Штатный генератор сохраняет шаблон заданий. Редакционный кандидат
        # может иметь другой состав, его R проверяется по фактическим заданиям.
        profile['id'] = name
        for row in profile['schedule']:
            row['required'] = len(row['types'])
    validate_profile(profile)
    return profile


def names(path=CONFIG):
    return [*legacy_names(path), *load(path).get('explicit_profiles', {}), *PREVIEW_LEVEL_COUNTS]


def get_preview(name, path=PREVIEW_CONFIG):
    """Resolve a candidate profile without registering it in the installed catalog."""
    if name not in PREVIEW_LEVEL_COUNTS:
        raise ValueError('Unknown preview profile: ' + str(name))
    document = json.loads(path.read_text(encoding='utf-8'))
    if document['schema'] != 'new-campaign-preview-profiles-v1':
        raise ValueError('Unknown preview profile schema')
    profile = document['profiles'][name]
    if profile.get('id') != name:
        raise ValueError('Preview profile ID does not match the registry key')
    validate_profile(profile)
    return profile


def legacy_names(path=CONFIG):
    return [*load(path)['profiles'], ALL_STARS_PROFILE]


def profiles_file_sha256(path=CONFIG):
    return sha256_file(path)


def _stages_cover(stages, levels):
    return ([s['first'] for s in stages] == [1, 4, 6, 9, 11, 14] and
            [s['last'] for s in stages] == [3, 5, 8, 10, 13, levels] and
            [s['number'] for s in stages] == list(range(1, 7)))


def _bands_cover(bands, levels):
    return ([b['first'] for b in bands] == [1, 4, 6, 9, 11, 14] and
            [b['last'] for b in bands] == [3, 5, 8, 10, 13, levels])


def expanded_stages(stages):
    result = []
    for stage in stages:
        result.extend((number, stage['number']) for number in
                      range(stage['first'], stage['last'] + 1))
    return result


def validate_profile(profile):
    """Проверить структуру явного или исторического профиля."""
    if is_explicit(profile):
        levels = EXPLICIT_LEVEL_COUNTS[profile['id']]
        if type(profile.get('levels')) is not int or profile['levels'] != levels:
            raise ValueError(f'Профиль {profile["id"]} требует {levels} уровней')
        expected = {'source_min_length': 8, 'source_max_length': 13}
        if profile.get('thresholds') != expected or any(
                type(value) is not int for value in profile['thresholds'].values()):
            raise ValueError('Новые профили требуют длину исходника 8–13 букв')
        require_t1_progression = profile['id'] in STANDARD_LEVEL_COUNTS and profile['id'] != ORDINARY_EXPLICIT_PROFILE
        if profile.get('require_t1_progression') is not require_t1_progression:
            raise ValueError(f'Профиль {profile["id"]}: правило T1 должно быть '
                             f'{require_t1_progression}')
        return True
    levels = profile['levels']
    if type(levels) is not int or levels != 15:
        raise ValueError('Профиль поддерживает ровно 15 уровней')
    if type(profile.get('max_stars')) is not int or profile['max_stars'] <= 0:
        raise ValueError('max_stars должен быть положительным целым')
    stages = profile['stages']
    if (len(stages) != 6 or [s['number'] for s in stages] != list(range(1, 7)) or
            [s['last'] - s['first'] + 1 for s in stages] != [3, 2, 3, 2, 3, 2] or
            not _stages_cover(stages, levels)):
        raise ValueError('Нужны 6 этапов с длинами [3,2,3,2,3,2], покрывающие 1..15')
    for stage in stages:
        for key in ('number', 'first', 'last'):
            if type(stage[key]) is not int:
                raise ValueError('Неверная граница этапа: ' + key)
    bands = profile['bands']
    expected_bands = [(40, 60), (70, 85), (100, 120), (130, 160), (160, 200), (200, 260)]
    if (len(bands) != 6 or not _bands_cover(bands, levels) or
            [(b['min'], b['max']) for b in bands] != expected_bands):
        raise ValueError('Полосы узнаваемых ответов должны быть 40-60/70-85/100-120/130-160/160-200/200-260')
    for band in bands:
        if any(type(band[k]) is not int for k in ('first', 'last', 'min', 'max')) or not 0 < band['min'] <= band['max']:
            raise ValueError('Неверная полоса')
    rows = profile['schedule']
    if not rows:
        raise ValueError('Расписание пусто')
    covered = []
    total = 0
    for row in rows:
        if any(type(row.get(k)) is not int for k in ('first', 'last', 'required')):
            raise ValueError('Неверная строка расписания')
        if not 1 <= row['first'] <= row['last'] <= levels:
            raise ValueError('Нарушен порядок уровней расписания')
        covered.extend(range(row['first'], row['last'] + 1))
        types = row['types']
        if not types or len(types) > 5 or len(set(types)) != len(types):
            raise ValueError('M должен быть 1..5 без повторений типов')
        if not set(types) <= {f'T{i}' for i in range(1, 8)}:
            raise ValueError('Неизвестный тип задания')
        if not 1 <= row['required'] <= len(types):
            raise ValueError('R должен быть 1..M')
        if profile['id'] == ALL_STARS_PROFILE and row['required'] != len(types):
            raise ValueError('Для строгого профиля расписания требуется R=M')
        total += len(types) * (row['last'] - row['first'] + 1)
    if sorted(covered) != list(range(1, levels + 1)):
        raise ValueError('Расписание должно покрывать уровни 1..15 без пропусков')
    if total != profile['max_stars']:
        raise ValueError('Число заданий не равно числу звёзд')
    t4 = profile.get('t4') or {}
    if (t4.get('min_length') != 4 or t4.get('max_frequency_rank') != 5000 or
            t4.get('min_hint_length') != 20):
        raise ValueError('Неверные пороги качества T4')
    allowed = t4.get('allowed_targets') or []
    if any(not isinstance(w, str) or w != w.strip().lower() or not w for w in allowed):
        raise ValueError('T4 allowed_targets должны быть каноническими непустыми строками')
    if len(set(allowed)) != len(allowed):
        raise ValueError('T4 allowed_targets не должны повторяться')
    t6 = profile.get('t6') or {}
    if not isinstance(t6.get('category'), str) or not t6['category'].strip():
        raise ValueError('T6 требует реальную тему')
    categories = json.loads(CATEGORIES.read_text(encoding='utf-8'))
    if t6['category'] not in categories:
        raise ValueError('Тема T6 отсутствует в tools/categories.json: ' + t6['category'])
    jaccard = profile.get('jaccard') or {}
    if jaccard.get('pairs') != 105:
        raise ValueError('Для 15 уровней ожидается 105 пар Jaccard')
    if profile.get('alphabet_required') is not False:
        raise ValueError('Покрытие алфавита отчётное, без требования 32/32')
    if profile.get('count_min_length') != 4 or profile.get('category_global_min') != 40:
        raise ValueError('Правила ввода и темы без изменений: count_min_length=4, category_global_min=40')
    reserve = profile.get('reserve_bands') or []
    if [(b['first'], b['last']) for b in reserve] != [(1, 5), (6, 10), (11, 15)] or \
            [(b['numerator'], b['denominator']) for b in reserve] != [(27, 20), (27, 20), (27, 20)]:
        raise ValueError('Неверные резервные доли 15K')
    overrides = profile.get('reserve_type_overrides') or {}
    if overrides != {'T5': {'numerator': 1, 'denominator': 1},
                     'T6': {'numerator': 1, 'denominator': 1}}:
        raise ValueError('T5/T6 должны иметь резерв ровно n')
    thresholds = profile.get('thresholds') or {}
    reference = json.loads(LEVEL_PROFILE_CONFIG.read_text(encoding='utf-8'))
    for key in ('source_min_length', 'source_max_length', 'answer_min_length', 'counted_min_length',
                'min_observed_occurrences', 'semantic_common_min_occurrences', 'semantic_common_max_rank'):
        if thresholds.get(key) != reference[key]['value']:
            raise ValueError('Порог профиля расходится с level_profile_config.json: ' + key)
    targets = profile.get('simulation_targets') or []
    if [t['level'] for t in targets] != list(range(1, levels + 1)):
        raise ValueError('Нужны явные цели симуляции для всех 15 уровней')
    for t in targets:
        if not 0 <= t.get('master_min', -1) <= t.get('master_max', -1) <= 1 or not 0 <= t.get('required_min', -1) <= 1:
            raise ValueError('Неверная целевая вероятность')
    return True


def stage_of(profile, level):
    for stage in profile['stages']:
        if stage['first'] <= level <= stage['last']:
            return stage['number']
    raise ValueError('Уровень вне профиля: ' + str(level))


def row_of(profile, level):
    for row in profile['schedule']:
        if row['first'] <= level <= row['last']:
            return row
    raise ValueError('Уровень вне расписания: ' + str(level))


def types_of(profile, level):
    return row_of(profile, level)['types']


def required_of(profile, level):
    return row_of(profile, level)['required']


def band_of(profile, level):
    for band in profile['bands']:
        if band['first'] <= level <= band['last']:
            return band['min'], band['max']
    raise ValueError('Уровень вне полос: ' + str(level))


def t2_minimum(profile, level):
    minimum = profile['t2_minimum']
    index = level - minimum['first']
    if index < 0 or index >= len(minimum['values']):
        raise ValueError('T2 minimum определён только для уровней 4..15')
    return minimum['values'][index]


def reserve_fraction(profile, level, task_type=None):
    overrides = profile.get('reserve_type_overrides') or {}
    if task_type in overrides:
        item = overrides[task_type]
        return item['numerator'], item['denominator']
    for band in profile['reserve_bands']:
        if band['first'] <= level <= band['last']:
            return band['numerator'], band['denominator']
    raise ValueError('Уровень вне резервных полос: ' + str(level))


def reserve_size(profile, level, needed, task_type=None):
    numerator, denominator = reserve_fraction(profile, level, task_type)
    return (needed * numerator + denominator - 1) // denominator


def t3_length(profile, appearance_zero_based):
    return profile['t3_min_lengths'][appearance_zero_based]


def t5_length(profile, appearance_zero_based):
    return profile['t5_min_lengths'][appearance_zero_based]


def t5_endings(profile):
    return list(profile.get('t5_endings') or [])


def t4_policy(profile):
    return deepcopy(profile.get('t4') or {})


def t6_reserve(profile):
    return int((profile.get('t6') or {}).get('reserve_min', profile['t6']['n']))


def expected_stages(profile):
    return [dict(number=s['number'], firstLevel=s['first'], lastLevel=s['last'])
            for s in profile['stages']]


def expected_required(profile):
    return [required_of(profile, number) for number in range(1, profile['levels'] + 1)]


def digest(profile):
    return json_digest(profile)


def selection_config_for(name, base, path=CONFIG):
    """Эффективный конфиг GEN-02 из профиля + неизменные лимиты поиска/планирования.

    Возвращает копию; базовый конфиг (tools/level_selection_config.json) не меняется.
    Числа заданий (T1/T2/T3/T5/T6/T7) вкладываются в конфиг, чтобы сгенерированное
    предложение GEN-02 оставалось воспроизводимым вместе с профилем.
    """
    profile = get(name, path)
    legacy_only(profile)
    config = deepcopy(base)
    config['profile_id'] = profile['id']
    config['profile_sha256'] = digest(profile)
    config['profile_thresholds'] = deepcopy(profile['thresholds'])
    config['profile_citations'] = dict(
        t6_category=profile['t6']['category'], t6_reserve_min=profile['t6'].get('reserve_min'),
        t7_n=profile['t7']['n'], t1_minimum=profile['t1_minimum'],
        t2_minimum=profile['t2_minimum'], t3_min_lengths=profile['t3_min_lengths'],
        t5_min_lengths=profile['t5_min_lengths'], t5_endings=profile.get('t5_endings'),
        t4_riddles_by_stage=profile['t4_riddles_by_stage'],
        t4_allowed_targets=(profile.get('t4') or {}).get('allowed_targets'))
    config['levels'] = 15
    config['bands'] = [dict(first=b['first'], last=b['last'], min=b['min'], max=b['max'])
                       for b in profile['bands']]
    config['retain_min'] = profile['retain']['min']
    config['retain_max'] = profile['retain']['max']
    config['mean_jaccard_max'] = profile['jaccard']['mean_max']
    config['max_jaccard_max'] = profile['jaccard']['max_max']
    config['master_types'] = [deepcopy(row['types']) for row in profile['schedule'][-2:]]
    config['level_types'] = [deepcopy(types_of(profile, number))
                             for number in range(1, profile['levels'] + 1)]
    config['alphabet_required'] = profile['alphabet_required']
    # GEN-02 планирует T3/T5 заранее. Берём самые длинные требования профиля:
    # исходник, прошедший планирование, выдержит и ранние, и поздние появления.
    if 'planning' not in config or 'search' not in config:
        raise ValueError('Базовый конфиг подбора неполный')
    config['planning'] = deepcopy(config['planning'])
    config['planning']['long_min_length'] = max(profile['t3_min_lengths'])
    config['planning']['suffix_min_length'] = max(profile['t5_min_lengths'])
    config['planning']['profile_rule'] = ('T3/T5 планируются по максимальной длине профиля; '
                                         'сами задания получают точные длины из schedule.')
    return config


def simulation_config_for(name, base, path=CONFIG):
    """Эффективный конфиг GEN-04/05: общая модель и бюджеты, цели из профиля."""
    profile = get(name, path)
    legacy_only(profile)
    config = deepcopy(base)
    config['profile'] = dict(id=profile['id'], digest=digest(profile),
                             levels=profile['levels'], max_stars=profile['max_stars'],
                             alphabet_required=profile['alphabet_required'],
                             thresholds=deepcopy(profile['thresholds']))
    config['targets'] = deepcopy(profile['simulation_targets'])
    config['levels'] = profile['levels']
    config['max_stars'] = profile['max_stars']
    return config


def source_hashes(path=CONFIG, words=None, levels=None, manifest=None, lexical_data=None):
    """SHA-256 входов, от которых зависит профиль и его проверки.

    Пути можно переопределить для staged-словаря; по умолчанию остаются data/.
    """
    paths = {
        'campaign_profiles': Path(path),
        'level_profile_config': LEVEL_PROFILE_CONFIG,
        'level_selection_config': ROOT / 'tools/level_selection_config.json',
        'campaign_config': ROOT / 'tools/campaign_config.json',
        'campaign_simulation_config': ROOT / 'tools/campaign_simulation_config.json',
        'categories': CATEGORIES,
        'words': Path(words) if words is not None else ROOT / 'data/words.txt',
        'levels': Path(levels) if levels is not None else ROOT / 'data/levels.json',
        'manifest': Path(manifest) if manifest is not None else ROOT / 'data/manifest.json',
        'lexical_data': (Path(lexical_data) if lexical_data is not None
                           else ROOT / 'data/lexical_data.json'),
    }
    return {key: sha256_file(file) for key, file in paths.items() if Path(file).exists()}


def diagnostics(name, path=CONFIG):
    """Воспроизводимый JSON готовности профиля: ID, digest, SHA входов и пороги."""
    profile = get(name, path)
    thresholds = profile['thresholds']
    if is_explicit(profile):
        from campaign_rules import (COUNT_MIN_LENGTH, MIN_ACHIEVEMENT_SHARE_LENGTH,
                                    MIN_HINT_EARNING_LENGTH, MIN_HINT_TARGET_LENGTH,
                                    MIN_INPUT_LENGTH, MIN_TASK_LENGTH)
        return {
            'schema': 'campaign-profile-diagnostic-v1',
            'profile': {**profile, 'digest': digest(profile)},
            'source_sha256': {'campaign_profiles': profiles_file_sha256(path)},
            'thresholds': dict(input=MIN_INPUT_LENGTH, task=MIN_TASK_LENGTH, count=COUNT_MIN_LENGTH,
                               hint_target=MIN_HINT_TARGET_LENGTH, hint_earning=MIN_HINT_EARNING_LENGTH,
                               achievement_share=MIN_ACHIEVEMENT_SHARE_LENGTH),
            'assembly': 'campaign_review_import.py --candidate',
        }
    return {
        'schema': 'campaign-profile-diagnostic-v1',
        'profile': {
            'id': profile['id'],
            'digest': digest(profile),
            'levels': profile['levels'],
            'max_stars': profile['max_stars'],
            'stages': [dict(first=s['first'], last=s['last'], length=s['last'] - s['first'] + 1)
                       for s in profile['stages']],
        },
        'source_sha256': source_hashes(path),
        'thresholds': {
            'source': {
                'min_length': thresholds['source_min_length'],
                'max_length': thresholds['source_max_length'],
            },
            'target': {
                'answer_min_length': thresholds['answer_min_length'],
                'counted_min_length': thresholds['counted_min_length'],
                'min_observed_occurrences': thresholds['min_observed_occurrences'],
            },
        },
        'schedule': [dict(first=row['first'], last=row['last'], types=row['types'],
                          required=row['required']) for row in profile['schedule']],
        'official_gen02': {
            'status': 'profile_ready_for_official_gen02',
            'candidate_installed': False,
            'campaign_validated': False,
            'next_task': 'SHORT15-02',
            'note': 'Профиль проверен; официальный прогон GEN-02 на закреплённом словаре — SHORT15-02. '
                    'Кампания не выпущена и не установлена.',
        },
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--diagnostics', metavar='PROFILE', choices=names())
    args = parser.parse_args()
    if args.diagnostics:
        print(json.dumps(diagnostics(args.diagnostics), ensure_ascii=False, indent=2, sort_keys=True))
    else:
        print(json.dumps(load(), ensure_ascii=False, indent=2, sort_keys=True))


if __name__ == '__main__':
    main()

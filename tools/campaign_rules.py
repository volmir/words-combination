"""Shared predicates for the campaign fields used by the game and offline tools."""

ALPHABET = 'абвгдежзийклмнопрстуфхцчшщъыьэюя'
MIN_INPUT_LENGTH = 2
MIN_TASK_LENGTH = 3
MIN_HINT_TARGET_LENGTH = 3
MIN_HINT_EARNING_LENGTH = 3
MIN_ACHIEVEMENT_SHARE_LENGTH = 3
COUNT_MIN_LENGTH = 4
T8_DEFAULT_MIN_LENGTH = 5
MAX_WORD_LENGTH = 30
TASK_TYPES = frozenset(f'T{i}' for i in range(1, 10))


def normalize(word):
    return ''.join(c for c in word.lower().replace('ё', 'е') if c in ALPHABET)


def t3_accepts(task, word):
    return len(word) >= task['minLength'] and word not in task.get('excludedWords', ())


def task_predicate(task, count_min_length=COUNT_MIN_LENGTH):
    """Test a canonical answer, assuming it already passed dictionary and letter checks."""
    kind = task['type']
    if kind == 'T1':
        matches = lambda word: len(word) >= count_min_length
    elif kind == 'T2':
        matches = lambda word: len(word) >= count_min_length and word.startswith(task['letter'])
    elif kind == 'T3':
        matches = lambda word: t3_accepts(task, word)
    elif kind in ('T4', 'T6'):
        matches = set(task['targets' if kind == 'T4' else 'words']).__contains__
    elif kind == 'T5':
        matches = lambda word: (len(word) >= task['minLength'] and word.endswith(task['ending'])
                                and word not in task.get('excludedWords', ()))
    elif kind == 'T7':
        matches = lambda word: task['letter'] in word
    elif kind == 'T8':
        matches = lambda word: len(word) >= task.get('minLength', T8_DEFAULT_MIN_LENGTH)
    elif kind == 'T9':
        matches = lambda word: True
    else:
        raise ValueError('Unknown task type: ' + str(kind))
    return lambda word: len(word) >= MIN_TASK_LENGTH and matches(word)


def task_accepted(task, answers, count_min_length=COUNT_MIN_LENGTH):
    return set(filter(task_predicate(task, count_min_length), answers))


def task_needed(task):
    kind = task['type']
    if kind == 'T3':
        return 1
    if kind == 'T4':
        return len(task['targets'])
    if kind == 'T5':
        return task.get('n', 1)
    return task['n']


def task_coverage(task, accepted):
    """Count qualifying answers, using one unit per initial for T9."""
    if task['type'] == 'T9':
        return len({word[0] for word in accepted if len(word) >= MIN_TASK_LENGTH})
    return len(set(accepted))


def task_witness(task, accepted):
    pool = sorted(set(accepted))
    if task['type'] == 'T9':
        by_initial = {}
        for word in pool:
            if len(word) >= MIN_TASK_LENGTH:
                by_initial.setdefault(word[0], word)
        pool = list(by_initial.values())
    return pool[:task_needed(task)]


def valid_exclusions(values, answers):
    """Answers are canonical, buildable dictionary words other than the source."""
    return (isinstance(values, list)
            and all(isinstance(word, str) and len(word) >= MIN_HINT_TARGET_LENGTH and word in answers
                    for word in values)
            and len(set(values)) == len(values))

"""BAL editorial profile for intersections. Runtime continues to credit every matching task."""
from collections import Counter
import hashlib
from itertools import combinations

from campaign_joint_witness import bounds
from campaign_rules import T8_DEFAULT_MIN_LENGTH, task_accepted, task_coverage, task_needed
from validate_campaign import BANNED, digest

PROFILE = 'bal-overlap-v1'
REPORT_SCHEMA = 'campaign-overlap-v1'
DECISION_SCHEMA = 'campaign-overlap-owner-decision-v1'
JVM_SCHEMA = 'campaign-overlap-jvm-v1'
VISIBLE_FIXED = {'T2', 'T5', 'T6', 'T7'}
BACKGROUND = {'T1', 'T9'}


def initials(words):
    return sorted({word[0] for word in words})


def minimum_length(task, count_min_length):
    kind = task['type']
    if kind == 'T2':
        return count_min_length
    if kind in {'T3', 'T5'}:
        return task['minLength']
    if kind == 'T8':
        return task.get('minLength', T8_DEFAULT_MIN_LENGTH)
    return None


def visible_implication(left, right, count_min_length):
    """Only implications readable from the task conditions themselves."""
    if right['type'] == 'T7':
        return ((left['type'] == 'T2' and left['letter'] == right['letter'])
                or (left['type'] == 'T5' and right['letter'] in left['ending']))
    if right['type'] in {'T3', 'T8'}:
        left_min = minimum_length(left, count_min_length)
        return left_min is not None and left_min >= minimum_length(right, count_min_length)
    return False


def intersection(tasks, pools, familiar):
    shared = set.intersection(*pools)
    common_familiar = shared & familiar
    union = set.union(*pools)
    smallest = min(map(len, pools))
    contributions = []
    for task, pool in zip(tasks, pools):
        need = task_needed(task)
        available = task_coverage(task, pool)
        inside = task_coverage(task, shared)
        outside = task_coverage(task, pool - shared)
        contributions.append(dict(
            task_id=task['id'], needed=need, unit='initial' if task['type'] == 'T9' else 'word',
            coverage=inside, familiar_coverage=task_coverage(task, common_familiar), outside_coverage=outside,
            possible_towards_threshold=min(inside, need), threshold_fraction=min(inside, need) / need,
            forced_towards_threshold=max(0, need - outside) if available >= need else None))
    kinds = {task['type'] for task in tasks}
    return dict(task_ids=[task['id'] for task in tasks], types=[task['type'] for task in tasks],
                words=sorted(shared), word_count=len(shared), familiar_words=sorted(common_familiar),
                containment=len(shared) / smallest if smallest else None,
                containment_reason=None if smallest else 'empty_pool',
                jaccard=len(shared) / len(union) if union else None,
                jaccard_reason=None if union else 'empty_pool',
                contributions=contributions, special_only=not kinds & BACKGROUND,
                shared_initials=initials(shared) if 'T9' in kinds else None)


def level_report(level, audit, scores, count_min_length, texts, slot):
    tasks = level['tasks']
    familiar = {word for word in audit['answers'] if scores[word] >= 2}
    pools = [task_accepted(task, audit['answers'], count_min_length) for task in tasks]
    excluded = BANNED | set(level.get('excludedHintTargets', []))
    hint_pools = [pool - excluded for pool in pools]
    task_rows = []
    for task, pool, hint_pool, validated in zip(tasks, pools, hint_pools, audit['tasks'], strict=True):
        need = task_needed(task)
        total = task_coverage(task, pool)
        known = task_coverage(task, pool & familiar)
        hint = task_coverage(task, hint_pool)
        known_hint = task_coverage(task, hint_pool & familiar)
        if (task['id'], sorted(pool), need, total, hint, known_hint) != (
                validated['id'], validated['accepted'], validated['needed'], validated['coverage'],
                validated['hint_coverage'], validated['familiar_hint_coverage']):
            raise ValueError(f"{slot} L{level['number']}/{task['id']}: validated pool or coverage differs")
        task_rows.append(dict(task=task, needed=need, unit='initial' if task['type'] == 'T9' else 'word',
                              accepted=sorted(pool), accepted_size=len(pool), coverage=total, reserve=total - need,
                              familiar_coverage=known, familiar_reserve=known - need,
                              hint_targets=sorted(hint_pool), hint_target_size=len(hint_pool), hint_coverage=hint,
                              familiar_hint_coverage=known_hint))

    joint = bounds(tasks, pools, audit['witness'], familiar)
    positions = {task['id']: i for i, task in enumerate(tasks)}
    fixed_roles, findings = [], []
    address = dict(slot=slot, source=level['word'], level=level['number'])

    def finding(code, priority, indices, words, **evidence):
        item = dict(**address, code=code, priority=priority, tasks=[tasks[i] for i in indices],
                    words=sorted(words), **evidence)
        findings.append(dict(item, id=digest(item)))

    for i, task in enumerate(tasks):
        kind = task['type']
        assigned = task['targets'] if kind == 'T4' else [task['hintTarget']] if kind == 'T3' else []
        for word in assigned:
            if word not in pools[i]:
                continue
            others = [other for other, pool in enumerate(pools) if other != i and word in pool]
            role = 'fixed_t4' if kind == 'T4' else 'anchor_t3'
            fixed = dict(word=word, role=role, task_id=task['id'], familiarity=scores[word],
                         other_task_ids=[tasks[j]['id'] for j in others])
            if kind == 'T4':
                fixed['text_sha256'] = hashlib.sha256(texts[word].encode('utf-8')).hexdigest()
            fixed_roles.append(fixed)
            for j in others:
                other_kind = tasks[j]['type']
                if other_kind in BACKGROUND:
                    continue
                priority = 'blocking' if kind == 'T4' and other_kind in VISIBLE_FIXED else 'investigate'
                finding(role, priority, (i, j), [word])

    pairs, triples = ([
        intersection([tasks[i] for i in group], [pools[i] for i in group], familiar)
        for group in combinations(range(len(tasks)), size)] for size in (2, 3))
    for pair in pairs:
        if not pair['special_only'] or not pair['words']:
            continue
        indices = tuple(positions[key] for key in pair['task_ids'])
        for i, j in (indices, indices[::-1]):
            left, right = tasks[i], tasks[j]
            guarantee = task_needed(left) - len(pools[i] - pools[j])
            if (task_coverage(left, pools[i]) >= task_needed(left) and guarantee >= task_needed(right)
                    and visible_implication(left, right, count_min_length)):
                finding('visible_implication', 'blocking', (i, j), pair['words'], guaranteed=guarantee)
        kinds = set(pair['types'])
        if kinds & {'T6'} and kinds & {'T5', 'T7'}:
            finding('theme_letter_or_ending', 'investigate', indices, pair['words'])
        if 'T4' not in kinds and pair['containment'] >= 0.75:
            finding('near_containment', 'investigate', indices, pair['words'])
    for triple in triples:
        if triple['special_only'] and triple['words']:
            finding('special_triple', 'investigate',
                    tuple(positions[key] for key in triple['task_ids']), triple['words'])

    t9 = None
    if any(task['type'] == 'T9' for task in tasks):
        i = next(i for i, task in enumerate(tasks) if task['type'] == 'T9')
        pool, hints = pools[i], hint_pools[i]
        counts = [Counter(word[0] for word in group) for group in (pool, pool & familiar, hints, hints & familiar)]
        covered = set(joint['witness'] or ()) & pool
        fixed = {role['word'] for role in fixed_roles if role['role'] == 'fixed_t4'} & pool
        t9 = dict(task_id=tasks[i]['id'], needed=task_needed(tasks[i]),
                  coverage=task_coverage(tasks[i], pool),
                  by_initial={key: dict(zip(('accepted', 'familiar', 'hint', 'familiar_hint'),
                                             (count[key] for count in counts))) for key in initials(pool)},
                  other_task_initials={task['id']: initials(other & pool) for j, (task, other)
                                       in enumerate(zip(tasks, pools)) if i != j},
                  fixed_initials=initials(fixed), witness_initials=initials(covered),
                  missing_witness_initials=sorted(set(initials(pool)) - set(initials(covered))),
                  remaining_after_fixed=max(0, task_needed(tasks[i]) - task_coverage(tasks[i], fixed)),
                  remaining_after_witness=max(0, task_needed(tasks[i]) - task_coverage(tasks[i], covered)))

    return dict(**address, count_min_length=count_min_length, excluded_hint_targets=level.get('excludedHintTargets', []),
                tasks=task_rows, pairs=pairs, triples=triples,
                fixed_roles=fixed_roles, t9_initial_coverage=t9, joint=joint, findings=findings)


def apply_policy(rows, inputs, *, baseline, decision):
    from tools.multi_campaign_owned_hints import require_keys
    from tools.owned_hints_rights import calendar_date, exact

    scope = dict(profile=PROFILE, inputs=inputs)
    findings = [item for level in rows for item in level['findings']]
    blocking = {item['id'] for item in findings if item['priority'] == 'blocking'}
    accepted = set()
    if decision is not None:
        if baseline:
            raise ValueError('Historical audit does not use BAL overlap exceptions')
        require_keys(decision, ('schema', 'decision', 'approved_on', 'scope', 'exceptions'), 'Overlap owner decision')
        if (decision['schema'] != DECISION_SCHEMA or decision['decision'] != 'approved'
                or not exact(decision['scope'], scope)):
            raise ValueError('Overlap owner decision differs from the exact profile or input SHA-256')
        calendar_date(decision['approved_on'])
        items = decision['exceptions']
        if not isinstance(items, dict) or not items or not set(items) <= blocking:
            raise ValueError('Unknown, empty or stale overlap exception set')
        for key, entry in items.items():
            require_keys(entry, ('reason', 'alternatives', 'decision_ref'), f'Overlap exception {key}')
            if not all(isinstance(value, str) and value.strip() for value in entry.values()):
                raise ValueError(f'Overlap exception {key} needs a reason, alternatives and owner decision reference')
        accepted = set(items)
        rows = [dict(level, findings=[
            dict(finding, owner_exception=items[finding['id']]) if finding['id'] in accepted else finding
            for finding in level['findings']]) for level in rows]
    remaining = sorted(blocking - accepted)
    status = 'clear'
    if remaining:
        status = 'investigate' if baseline else 'blocked'
    elif any(item['priority'] == 'investigate' for item in findings):
        status = 'investigate'
    elif accepted:
        status = 'accepted'
    return dict(schema=REPORT_SCHEMA, profile=PROFILE, slot=inputs['slot'], scope=scope, installable=False,
                enforcement='historical_audit' if baseline else 'candidate',
                diagnostic_status=status, unaccepted_blocking=remaining, accepted_exceptions=sorted(accepted),
                counts=dict(Counter(item['priority'] for item in findings)), levels=rows)


def compare_jvm(report, runtime_rows):
    """Check clean hint eligibility and replay both improved joint witnesses."""
    if len(runtime_rows) != len(report['levels']):
        raise ValueError('Overlap JVM level count mismatch')
    for row, runtime in zip(report['levels'], runtime_rows, strict=True):
        expected = {item['task']['id']: item['hint_targets'] for item in row['tasks']}
        if (runtime['level'] != row['level'] or runtime['source'] != row['source']
                or runtime['hint_targets'] != expected
                or runtime['witness_stars'] != [len(expected), len(expected)]):
            raise ValueError(f"Overlap JVM hint eligibility or joint witness mismatch: {row['slot']} L{row['level']}")

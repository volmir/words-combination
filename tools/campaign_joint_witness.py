"""Joint all-star bounds and the grouped subset solver from BAL-A01."""
from collections import defaultdict

from campaign_rules import task_coverage, task_needed

MAX_TRANSITIONS = 1_000_000


def coverage(tasks, pools, route):
    selected = set(route)
    return tuple(task_coverage(task, pool & selected) for task, pool in zip(tasks, pools))


def minimum(tasks, pools, fixed, familiar, *, rare_first, limit):
    """Keep the cheapest path to each clipped state, grouped by the T9 initial."""
    needed = tuple(map(task_needed, tasks))
    t9 = next((i for i, task in enumerate(tasks) if task['type'] == 'T9'), None)
    fixed_initials = {word[0] for word in fixed}
    start = tuple(min(have, need) for have, need in zip(coverage(tasks, pools, fixed), needed))
    buckets = defaultdict(list)
    for word in sorted(set().union(*pools) - fixed):
        initial = word[0] if t9 is not None and word[0] not in fixed_initials else ''
        mask = tuple(i for i, pool in enumerate(pools) if i != t9 and word in pool)
        if mask or initial:
            buckets[initial].append((word, mask))

    def cost(size, rare):
        return (rare, size) if rare_first else (size, rare)

    def update(states, key, path):
        if key not in states or path[0] < states[key][0]:
            states[key] = path

    dp = {start: (cost(len(fixed), len(fixed - familiar)), tuple(sorted(fixed)))}
    transitions = 0
    for initial, candidates in sorted(buckets.items()):
        group = {(state, False): path for state, path in dp.items()}
        for word, mask in candidates:
            transitions += len(group)
            if transitions > limit:
                return None
            delta = cost(1, int(word not in familiar))
            for (state, used), (price, route) in list(group.items()):
                advanced = list(state)
                for i in mask:
                    advanced[i] = min(needed[i], state[i] + 1)
                key = (tuple(advanced), used or bool(initial))
                if key != (state, used):
                    update(group, key, ((price[0] + delta[0], price[1] + delta[1]), route + (word,)))
        dp = {}
        for (state, used), path in group.items():
            advanced = list(state)
            if initial and used:
                advanced[t9] = min(needed[t9], state[t9] + 1)
            update(dp, tuple(advanced), path)
    return sorted(dp[needed][1])


def bounds(tasks, pools, witness, familiar, *, limit=MAX_TRANSITIONS):
    needed = tuple(map(task_needed, tasks))
    totals = coverage(tasks, pools, set().union(*pools))
    if any(have < need for have, need in zip(totals, needed)):
        return dict(status='unreachable', lower=None, upper=None, exact=None, witness=None)
    if len(set(witness)) != len(witness) or not set(witness) <= set().union(*pools) or any(
            have < need for have, need in zip(coverage(tasks, pools, witness), needed)):
        raise ValueError('Invalid all-star witness from campaign validation')

    fixed = {word for task in tasks if task['type'] == 'T4' for word in task['targets']}
    lower = len(fixed) + max(max(0, need - have)
                             for need, have in zip(needed, coverage(tasks, pools, fixed)))
    shortest = minimum(tasks, pools, fixed, familiar, rare_first=False, limit=limit)
    upper_witness = shortest if shortest is not None else witness
    upper = len(upper_witness)
    rare = len(set(upper_witness) - familiar)
    rare_lower = max(len(fixed - familiar), *(need - have for need, have in
                     zip(needed, coverage(tasks, pools, familiar))))
    rare_route = upper_witness
    if rare != rare_lower:
        rare_route = minimum(tasks, pools, fixed, familiar, rare_first=True, limit=limit)
    rare_upper = len(set(rare_route if rare_route is not None else upper_witness) - familiar)
    rare_exact = rare_upper if rare_route is not None else None
    if shortest is not None:
        lower = upper
    return dict(status='exact' if lower == upper else 'bounded', lower=lower, upper=upper,
                exact=upper if lower == upper else None, witness=upper_witness,
                method='grouped_subset_dp' if shortest is not None else 'fixed_targets_and_validated_witness',
                search_limit=limit, search_limited=shortest is None or rare_route is None,
                min_unfamiliar=dict(lower=rare_exact if rare_exact is not None else rare_lower,
                                    upper=rare_upper, exact=rare_exact,
                                    witness=rare_route if rare_route is not None else upper_witness),
                min_unfamiliar_at_shortest=(rare if shortest is not None or
                                            (lower == upper and rare == rare_lower) else None))

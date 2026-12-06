"""Statistics and seed parity for the versioned BAL JVM player."""
from bisect import bisect_left
from collections import Counter
import hashlib
from itertools import accumulate
import math
import random

from simulate_campaign import estimate

SEED_VERSION = 'sha256-keyed-splitmix64-v1'
MASK = 2**64 - 1
JVM_SCHEMA = 'campaign-balance-jvm-v1'
STOPS = ('WON', 'INPUT_LIMIT', 'SHOW_LIMIT', 'SEARCH_LIMIT', 'BUDGET', 'NO_HINT', 'SEARCH_EXHAUSTED')
METRICS = (
    'stop', 'views', 'attempts', 'first_star_attempt', 'stars', 'found_2plus', 'found_3plus',
    'riddle_probes', 'hint_requests', 'free_shows', 'paid_shows', 'paid_units', 'earned', 'reveals',
    'balance_empty', 'refused_hints', 'view_limit', 'show_limit', 'deficits', 'last_star',
    'task_free', 'task_paid', 'task_reveals',
)
COLUMN = {name: index for index, name in enumerate(METRICS)}


def board_key(slot, source):
    return int.from_bytes(hashlib.sha256(f'{slot}\0{source}'.encode()).digest()[:8], 'big')


def trial_seed(root, key, iteration):
    if (type(root) is not int or type(iteration) is not int
            or not 0 <= root < 2**32 or not 0 <= iteration < 2**31):
        raise ValueError('Invalid root or session index')
    value = (root << 32) ^ iteration ^ key
    value = ((value ^ (value >> 30)) * 0xbf58476d1ce4e5b9) & MASK
    value = ((value ^ (value >> 27)) * 0x94d049bb133111eb) & MASK
    return value ^ (value >> 31)


def seed_fingerprint(slot, source, root, runs, used):
    key = board_key(slot, source)
    digest = hashlib.sha256()
    for iteration in range(runs):
        seed = trial_seed(root, key, iteration)
        if seed in used:
            raise ValueError(f'Effective seed collision at {slot}/{source}/{root}/{iteration}')
        used.add(seed)
        digest.update(seed.to_bytes(8, 'big'))
    return digest.hexdigest()


def probability(successes, runs):
    result = estimate(successes, runs)
    # Exact endpoints of the interval at the extremes.
    if successes == 0:
        result['wilson95'][0] = 0.0
    if successes == runs:
        result['wilson95'][1] = 1.0
    return result


def distribution(values):
    if not values:
        return dict(n=0, mean=None, p50=None, p90=None, histogram=[])
    histogram = sorted(Counter(values).items())
    n = len(values)
    ranks = ((n + 1) // 2, (9*n + 9) // 10)
    totals = list(accumulate(count for _, count in histogram))
    return dict(n=n, mean=sum(values)/n,
                p50=histogram[bisect_left(totals, ranks[0])][0],
                p90=histogram[bisect_left(totals, ranks[1])][0],
                histogram=histogram)


def session_metrics(sessions, task_ids):
    wins = [row for row in sessions if row[0] == 0]
    losses = [row for row in sessions if row[0] != 0]
    size = len(sessions)
    p = lambda name: probability(sum(row[COLUMN[name]] > 0 for row in sessions), size)
    distributions = {}
    for name in ('all', 'wins', 'losses'):
        rows = {'all': sessions, 'wins': wins, 'losses': losses}[name]
        distributions[name] = {field: distribution([row[COLUMN[field]] for row in rows
                                                   if row[COLUMN[field]] >= 0])
                               for field in METRICS[1:14] + ('refused_hints',)}
    per_task = []
    for index, task in enumerate([*task_ids, None]):
        output = dict(id=task)
        if task is not None:
            output.update(deficit=distribution([row[COLUMN['deficits']][index] for row in sessions]),
                          only_unfinished=sum(row[COLUMN['deficits']][index] > 0
                                              and sum(value > 0 for value in row[COLUMN['deficits']]) == 1
                                              for row in losses),
                          last_star=sum(row[COLUMN['last_star']] == index for row in wins))
        output.update({field: distribution([row[COLUMN[field]][index] for row in sessions])
                       for field in ('task_free', 'task_paid', 'task_reveals')})
        per_task.append(output)
    stops = Counter(STOPS[row[0]] for row in sessions)
    censored = sum(row[0] == STOPS.index('INPUT_LIMIT') or row[COLUMN['view_limit']]
                   or row[COLUMN['show_limit']] for row in losses)
    no_paid = sum(row[COLUMN['paid_shows']] == 0 for row in wins)
    return dict(p_win=probability(len(wins), size), p_no_hints=probability(no_paid, size),
                p_purchased=p('paid_shows'), p_revealed=p('reveals'), p_balance_empty=p('balance_empty'),
                p_view_limit=p('view_limit'), p_show_limit=p('show_limit'),
                stops={name: stops[name] for name in STOPS}, censored=censored,
                actions=distributions, tasks=per_task)


def signal(result, direction, threshold):
    p, (lo, hi) = result['probability'], result['wilson95']
    if direction == 'too_hard' and p < threshold:
        return dict(rule=direction, threshold=threshold, entire_interval=hi < threshold)
    if direction == 'too_easy' and p > threshold:
        return dict(rule=direction, threshold=threshold, entire_interval=lo > threshold)
    return None


def independent_delta(before, after):
    """Newcombe interval from two independent Wilson score intervals."""
    p, q = before['probability'], after['probability']
    a, b = before['wilson95']
    c, d = after['wilson95']
    delta = q - p
    return dict(delta=delta, interval95=[max(-1., delta-math.hypot(q-c, b-p)),
                                        min(1., delta+math.hypot(d-q, p-a))],
                method='independent-newcombe-wilson95')


def _binomial_cdf(n, p):
    # Anchor at the mode to avoid underflow in the tails.
    mode = min(n, math.floor((n + 1)*p))
    weights = [0.] * (n + 1)
    weights[mode] = 1.
    for i in range(mode, 0, -1):
        weights[i-1] = weights[i] * i * (1-p) / ((n-i+1)*p)
    for i in range(mode, n):
        weights[i+1] = weights[i] * (n-i)*p / ((i+1)*(1-p))
    cdf = list(accumulate(weights))
    total = cdf[-1]
    return [value/total for value in cdf]


def paired_delta(strata, repeats, seed):
    """Bootstrap on pairs within each root using the equivalent multinomial draws."""
    rng = random.Random(seed)
    sampled = [0] * repeats
    total, net = 0, 0
    for changes in strata:
        n = len(changes)
        gains, losses = changes.count(1), changes.count(-1)
        total += n
        net += gains - losses
        if gains + losses in (0, n) and (gains == 0 or losses == 0):
            sampled = [value + gains - losses for value in sampled]
            continue
        positive = _binomial_cdf(n, gains/n)
        negative = {}
        for i in range(repeats):
            up = bisect_left(positive, rng.random())
            if losses and n > up:
                if up not in negative:
                    negative[up] = _binomial_cdf(n-up, losses/(n-gains))
                down = bisect_left(negative[up], rng.random())
            else:
                down = 0
            sampled[i] += up-down
    sampled.sort()
    endpoints = [sampled[max(0, math.ceil(q * repeats) - 1)]/total for q in (.025, .975)]
    return dict(delta=net/total, interval95=endpoints, pairs=total,
                method='paired-root-stratified-percentile-bootstrap95', seed=seed, repeats=repeats)

#!/usr/bin/env python3
"""Replay the operator routes and compare changed levels on the BAL comparison roots."""
import argparse
import json
from pathlib import Path
import tempfile

import evaluate_campaign as balance
from recount import DATA, HERE, coverage, read, require
from validate_campaign import run_jvm_audit


def operator_routes(words):
    proposed = read(HERE / 'riddles-cc0-draft.json')['riddles']
    results = {}
    for slot, routes in read(HERE / 'witnesses.json').items():
        campaign = read(HERE / f'{slot}.json')
        texts = {word: proposed[word] for level in campaign['levels'] for task in level['tasks']
                 if task['type'] == 'T4' for word in task['targets']}
        bundle = dict(campaign=campaign, dictionary=words, profile='normal15-all-stars-v1',
                      production=False, witnesses=routes,
                      hintInputs={word: dict(definitions=[text], forms=[word], related=[])
                                  for word, text in texts.items()})
        audit, exit_code, detail = run_jvm_audit(bundle)
        require(exit_code == 0 and audit is not None, f'{slot}: JVM audit failed: {audit or detail}')
        total = len(routes)
        require(not audit['errors'] and audit['finale_reached'] and audit['hints'] == texts and
                audit['witness_stars'] == audit['all_answer_stars'] == audit['r_combinations_checked'] == total,
                f'{slot}: witness chain, finale, all stars or exact riddles differ')
        rows = []
        for level, route, actual in zip(campaign['levels'], routes, audit['levels'], strict=True):
            kind = level['tasks'][0]['type']
            progress = [[coverage(kind, route['words'][:i])] for i in range(1, len(route['words']) + 1)]
            require(actual['witness_progress'] == progress and actual['witness_stars'] == 1 and
                    actual['witness_no_hints'], route['source'])
            rows.append(dict(number=route['number'], source=route['source'], progress=progress, stars=1,
                             no_hints=True))
        results[slot] = dict(levels=rows, finale_reached=True, stars=total, all_answer_stars=total)
    return results


def compare(words, frequency):
    metrics = balance.metrics
    config = balance.load_config(balance.CONFIG)
    plan = config['seed_plan']
    roots = plan['comparison']
    runs = plan['runs_per_root']
    cells = [cell for cell in balance.scenarios(config) if cell['id'] in
             {'middle/targeted/economy', 'middle/targeted/free_t4'}]
    balance.validate_frequency(frequency)
    familiarity = (DATA / 'word_familiarity.txt').read_text(encoding='utf-8')
    knowledge, _ = balance.calibrate(words, familiarity, frequency, config)
    slot = 'themes10'
    results = []
    for path in (HERE.parent / 'nc03/themes10.json', HERE / 'themes10.json'):
        campaign = read(path)
        # The comparator evaluates boards independently. Preserve slot, source and position.
        campaign['levels'] = [level for level in campaign['levels'] if level['number'] in {4, 10}]
        bundle = dict(schema=metrics.JVM_SCHEMA, seed_version=metrics.SEED_VERSION,
                      slot=slot, profile=f'{slot}-all-stars-v1', newCampaignPreview=True, campaign=campaign,
                      dictionary=words, familiarity=familiarity, knowledge=knowledge, riddle_probabilities={},
                      roots=roots, runs=runs, scenarios=cells)
        with tempfile.TemporaryDirectory(prefix='nc08-compare-') as name:
            with balance.launch_jvm(bundle, Path(name)).open(encoding='utf-8') as stream:
                gathered = dict(balance.verify_trace(stream, campaign['levels'], cells, roots, runs,
                                                     slot, roots + plan['verification']))
        results.append(gathered)
    before, after = results
    comparisons = []
    for number, old, new in ((4, 'полуфабрикат', 'полустанок'), (10, 'опрокидывание', 'опрокидывание')):
        for cell in cells:
            item = dict(number=number, before=old, after=new, scenario=cell['id'])
            old_rows, new_rows = before[old][cell['id']], after[new][cell['id']]
            for name in ('p_win', 'p_no_hints'):
                paid = metrics.COLUMN['paid_shows']
                def success(row):
                    return int(row[0] == 0 and (name == 'p_win' or row[paid] == 0))
                earlier = [[success(row) for row in old_rows[root]] for root in roots]
                later = [[success(row) for row in new_rows[root]] for root in roots]
                first, second = (metrics.probability(sum(map(sum, data)), runs * len(roots))
                                 for data in (earlier, later))
                if old == new:
                    pairs = [[b - a for a, b in zip(left, right, strict=True)]
                             for left, right in zip(earlier, later, strict=True)]
                    delta = metrics.paired_delta(pairs, plan['bootstrap_repeats'], plan['bootstrap_seed'])
                else:
                    delta = metrics.independent_delta(first, second)
                item[name] = dict(before=first, after=second, difference=delta)
            comparisons.append(item)
    return dict(roots=roots, runs_per_root=runs, results=comparisons)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('frequency', type=Path)
    args = parser.parse_args()
    words = (DATA / 'words.txt').read_text(encoding='utf-8').splitlines()
    report = dict(operator_routes=operator_routes(words), theme_comparison=compare(words, args.frequency))
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()

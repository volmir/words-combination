#!/usr/bin/env python3
"""Recount and simulate the two new campaign profiles without generating installable evidence."""
import argparse
from collections import Counter
import json
from pathlib import Path
import sys
import tempfile

import campaign_profiles as profiles
import evaluate_campaign as balance
from campaign_rules import TASK_TYPES
from game_data_providers import atomic_json
import validate_campaign as validation
from tools.owned_hints_rights import read_json

ROOT = validation.ROOT
DECODER_PROFILE = profiles.ORDINARY_EXPLICIT_PROFILE


def validate_structure(campaign, profile):
    total = validation.validate_explicit_structure(campaign, profile)
    if any(len(level['tasks']) != 1 for level in campaign['levels']):
        raise ValueError('Preview requires exactly one task per level (R=M=1)')
    task_types = Counter(level['tasks'][0]['type'] for level in campaign['levels'])
    if profile['id'] == 'themes10-all-stars-v1':
        expected = {'T6': profile['levels']}
    else:
        expected = dict.fromkeys(TASK_TYPES, 1)
    if task_types != expected:
        raise ValueError(f"{profile['id']}: expected task counts {dict(sorted(expected.items()))}")
    return total


def diagnostic_bands(profile):
    if profile['id'] == 'themes10-all-stars-v1':
        table = {}
        for band in profile['diagnostic_bands_by_level']:
            first, last = band['first'], band['last']
            if type(first) is not int or first != len(table) + 1 or not balance.integer(
                    last, first, profile['levels']):
                raise ValueError('Theme bands must cover contiguous levels')
            for number in range(first, last + 1):
                table[number] = [band['economy_min'], band['free_t4_max']]
        expected = set(range(1, profile['levels'] + 1))
    else:
        table = profile['diagnostic_bands_by_type']
        expected = TASK_TYPES
    if set(table) != expected or any(len(band) != 2 or not all(map(balance.number, band))
                                    or band[0] > band[1] for band in table.values()):
        raise ValueError('Expected correctly bounded diagnostic ranges for the entire profile')
    return table


def audit_runtime(campaign, profile, words, categories, familiar, texts):
    validate_structure(campaign, profile)
    targets = {word for level in campaign['levels'] for task in level['tasks']
               if task['type'] == 'T4' for word in task['targets']}
    if (not isinstance(texts, dict) or set(texts) != targets
            or any(not isinstance(text, str) or not text.strip() for text in texts.values())):
        raise ValueError('Expected exactly one nonblank preview text per T4 target')
    hints = {word: dict(forms=[word], related=[], definitions=[text]) for word, text in texts.items()}
    if any(validation.prepared_hint(word, hints[word]) != text for word, text in texts.items()):
        raise ValueError('T4 preview texts must pass runtime masking and formatting')
    audit = validation.validate_editorial_campaign(campaign, profile, words, categories, familiar)
    witnesses = [dict(number=row['number'], source=level['word'], words=row['witness'])
                 for level, row in zip(campaign['levels'], audit['levels'], strict=True)]
    # Select strict JSON decoding, then run the common JVM validator without the ordinary campaign's size rule.
    bundle = dict(campaign=campaign, dictionary=words, profile=DECODER_PROFILE, production=False,
                  hintInputs=hints, witnesses=witnesses)
    jvm, code, detail = validation.run_jvm_audit(bundle)
    if code or jvm is None:
        raise ValueError(f'JVM audit failed: {jvm["errors"] if jvm else detail}')
    audit['parity_deviations'] = []
    validation.compare_jvm(audit, jvm, hints)
    if audit['parity_deviations']:
        raise ValueError(f"Python/JVM parity failed: {audit['parity_deviations']}")
    if jvm.get('witness_stars') != audit['max_stars']:
        raise ValueError('JVM did not reproduce all witness stars')
    for row, other in zip(audit['levels'], jvm['levels'], strict=True):
        if (other.get('witness_stars') != 1 or other.get('witness_no_hints') is not True
                or other.get('witness_progress') != row['witness_progress']
                or other['tasks'][0].get('coverage') != row['tasks'][0]['coverage']):
            raise ValueError(f"L{row['number']}: JVM/Python witness or coverage differs")
    audit['jvm']['witness_stars'] = jvm['witness_stars']
    return audit


def simulate(args, profile, campaign, audit, words, familiarity, familiar, texts):
    slot = profile['id'].removesuffix('-all-stars-v1')
    config = balance.load_config(balance.CONFIG)
    plan = config['seed_plan']
    phases = ('comparison', 'verification') if args.phase == 'all' else (args.phase,)
    root_sets = {phase: plan[phase] for phase in phases}
    roots = [root for group in root_sets.values() for root in group]
    all_roots = plan['comparison'] + plan['verification']
    cells = list(balance.scenarios(config))
    bands = diagnostic_bands(profile)
    balance.validate_frequency(args.frequency_list)
    knowledge, calibration = balance.calibrate(words, familiarity, args.frequency_list, config)
    riddles, rubric = balance.riddle_probabilities(texts, args.riddle_ratings, config)
    bundle = dict(schema=balance.metrics.JVM_SCHEMA, seed_version=balance.metrics.SEED_VERSION,
                  slot=slot, profile=profile['id'], newCampaignPreview=True, campaign=campaign,
                  dictionary=words, familiarity=familiarity, knowledge=knowledge,
                  riddle_probabilities=riddles, roots=roots, runs=plan['runs_per_root'], scenarios=cells)
    by_source = {level['word']: (level, row) for level, row in zip(campaign['levels'], audit['levels'], strict=True)}
    levels = []
    with tempfile.TemporaryDirectory(prefix='new-campaign-preview-') as temporary:
        trace = balance.launch_jvm(bundle, Path(temporary))
        with trace.open(encoding='utf-8') as stream:
            for source, gathered in balance.verify_trace(stream, campaign['levels'], cells, roots, plan['runs_per_root'],
                                                        slot, all_roots):
                level, row = by_source[source]
                task, = level['tasks']
                number = level['number']
                thresholds = bands[number if slot == 'themes10' else task['type']]
                levels.append(dict(
                    level=dict(number=number, source=source, zone=balance.zone(number, len(by_source)), R=1, M=1),
                    reserves=balance.reserves(level, row, familiar), diagnostic_bounds=thresholds,
                    model=balance.run_aggregate(gathered, [task['id']], root_sets, cells, thresholds, None, plan)))
    levels.sort(key=lambda row: row['level']['number'])
    return dict(model_revision=config['revision'], knowledge=calibration, riddle_rubric=rubric, root_sets=root_sets,
                scenarios=cells, runs_per_root=plan['runs_per_root'], seed_stream_parity='pass',
                sessions=len(levels) * len(cells) * len(roots) * plan['runs_per_root'],
                levels=levels, summary=balance.campaign_summary(levels, phases, config['diagnostics']['neighbor_delta']))


def run(args):
    output = args.output.resolve()
    if output.exists() or any(output.is_relative_to(ROOT / path) for path in
                              ('data', 'app', 'core', 'orchestrator', '.git', 'docs', 'tools', 'legal')):
        raise ValueError('Choose a new preview report path in build/ or outside the source tree')
    paths = dict(campaign=args.campaign, words=args.words, familiarity=args.familiarity,
                 preview_registry=profiles.PREVIEW_CONFIG, category_registry=profiles.CATEGORIES)
    paths.update({key: path for key, path in dict(
        category_words=args.category_words, riddles=args.riddle_draft, frequency=args.frequency_list,
        riddle_ratings=args.riddle_ratings, balance_config=None if args.validate_only else balance.CONFIG).items()
                  if path is not None})
    hashes = {key: validation.file_hash(path) for key, path in paths.items()}
    if args.expect_campaign_sha256 is not None and args.expect_campaign_sha256 != hashes['campaign']:
        raise ValueError('Campaign SHA differs from the frozen candidate')
    profile = profiles.get_preview(args.profile)
    campaign = read_json(args.campaign)
    words = args.words.read_text(encoding='utf-8').splitlines()
    if not words or words != sorted(set(words)):
        raise ValueError('Expected a nonempty sorted dictionary without duplicates')
    familiarity = args.familiarity.read_text(encoding='utf-8')
    scores = familiarity.splitlines()
    if len(scores) != len(words) or set(scores) - {'0', '1', '2', '3'}:
        raise ValueError('Familiarity scores 0–3 must align with the dictionary')
    familiar = {word for word, score in zip(words, scores, strict=True) if score in {'2', '3'}}
    categories = read_json(args.category_words)
    texts = read_json(args.riddle_draft)['riddles'] if args.riddle_draft is not None else {}
    audit = audit_runtime(campaign, profile, words, categories, familiar, texts)
    report = dict(schema='new-campaign-preview-v1', installable=False, rights='not_checked',
                  inputs=hashes, profile=profile, groups=len(campaign['stages']), validation=audit)
    processors = balance.legacy.runtime_processors()
    sources = [Path(__file__), Path(profiles.__file__), ROOT / 'core/build.gradle.kts']
    if not args.validate_only:
        audits = ROOT / 'core/src/test/kotlin/com/example/sostavslova/core'
        sources.extend((Path(balance.__file__), Path(balance.metrics.__file__),
                        audits / 'CampaignBalanceAudit.kt', audits / 'CampaignBalancePlayer.kt'))
        report['simulation'] = simulate(args, profile, campaign, audit, words, familiarity, familiar, texts)
    report['processors'] = processors | {path.name: validation.file_hash(path) for path in sources}
    if any(validation.file_hash(path) != hashes[key] for key, path in paths.items()):
        raise ValueError('Preview inputs changed during processing')
    output.parent.mkdir(parents=True, exist_ok=True)
    atomic_json(output, report)
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--profile', required=True, choices=profiles.PREVIEW_LEVEL_COUNTS)
    for key in ('campaign', 'words', 'familiarity', 'category-words', 'output'):
        parser.add_argument(f'--{key}', required=True, type=Path)
    for key in ('riddle-draft', 'riddle-ratings', 'frequency-list'):
        parser.add_argument(f'--{key}', type=Path)
    parser.add_argument('--validate-only', action='store_true')
    parser.add_argument('--phase', choices=('comparison', 'verification', 'all'), default='comparison')
    parser.add_argument('--expect-campaign-sha256')
    args = parser.parse_args()
    if not args.validate_only and args.frequency_list is None:
        parser.error('Simulation requires --frequency-list')
    if args.phase != 'comparison' and args.expect_campaign_sha256 is None:
        parser.error('Verification requires --expect-campaign-sha256 for a frozen candidate')
    try:
        report = run(args)
    except (OSError, ValueError, KeyError, TypeError, IndexError, AttributeError) as error:
        parser.exit(2, f'Preview: {error}\n')
    print(json.dumps(dict(profile=args.profile, installable=False, groups=report['groups'],
                          witness_stars=report['validation']['jvm']['witness_stars'],
                          sessions=report.get('simulation', {}).get('sessions', 0))))


if __name__ == '__main__':
    sys.exit(main())

#!/usr/bin/env python3
"""Extend the audited BAL-P02 package with the exact NC-09 decisions."""
import argparse
import gzip
import hashlib
import json
from pathlib import Path
import shutil
import sys
from types import SimpleNamespace

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

import campaign_profiles as profiles
import preview_new_campaigns as preview
import research_new_campaigns as research
from check_new_campaigns import check_approval
from tools import multi_campaign_package as package
from tools.build_owned_hints import coverage, riddle_payload, targets
from tools.install_short15_package import install

REVIEW = ROOT / 'docs/new_campaigns'
FINAL_APPROVAL = REVIEW / 'approval_final.json'
APPROVED_MANIFESTS = {
    'preliminary': '706540af8ca4e5341936f67ad202bab1983dbc719a1b0def5646ef9cebded02c',
    'final': '4b6fab856e78ad83da79ccb0d05825b90582f27700974754c2faafd6f43b6823',
}
EXTENSION = 'new_campaigns'
SHARED_INDEXES = {package.PAYLOAD, 'manifest.json', 'SHA256SUMS'}
BAL_REPORTS = {
    'themes10': {'comparison': 'themes10-comparison', 'verification': 'themes10-verification'},
    'trials9': {'all': 'trials9-simulation'},
}


def digest(raw):
    return hashlib.sha256(raw).hexdigest()


def checksums(hashes):
    return ''.join(f'{value}  {name}\n' for name, value in sorted(hashes.items())).encode()


def base_payload(payload):
    if EXTENSION not in payload:
        return payload
    result = {key: value for key, value in payload.items() if key != EXTENSION}
    result['campaigns'] = [row for row in payload['campaigns'] if row['id'] in package.IDS]
    return result


def approved_inputs(directory, baseline):
    """Project approved editorial inputs to canonical runtime bytes and their payload."""
    for phase, expected in APPROVED_MANIFESTS.items():
        if check_approval(ROOT, phase) != expected:
            raise ValueError(f'Unexpected approved NC manifest: {phase}')
    approval = package.read_json(FINAL_APPROVAL)
    package.calendar_date(approval['date'])
    if any(not isinstance(approval.get(key), str) or not approval[key].strip()
           for key in ('playtest', 'riddle_rights')):
        raise ValueError('Final owner decision must include playtest and riddle rights')
    review = REVIEW / 'final'
    candidate = package.read_json(review / 'candidate.json')
    order = candidate['order']
    if (candidate['basedOnPreliminaryManifestSha256'] != APPROVED_MANIFESTS['preliminary']
            or candidate['activePackage'] != 'BAL-P02'
            or order != [*package.IDS, *(row['slot'] for row in candidate['campaigns'])]
            or set(order) != set(package.rights.CAMPAIGN_FILES)):
        raise ValueError('Approved order or campaign baseline differs')
    bindings = {
        phase: {'manifest_sha256': expected, 'approval_sha256': package.sha(REVIEW / f'approval_{phase}.json')}
        for phase, expected in APPROVED_MANIFESTS.items()
    }
    inputs = {}
    entries = {row['id']: row for row in baseline['campaigns']}
    rights = {}
    campaigns, categories = {}, {}
    scores = research.load_scores(directory)
    for row in candidate['campaigns']:
        key, profile_id = row['slot'], row['profile']
        profile = profiles.get(profile_id)
        campaign = package.read_json(review / row['campaign'])
        approved_campaign = campaign.copy()
        campaign['introductions'] = package.validation.first_introductions(campaign)
        if not package.exact(campaign, approved_campaign):
            raise ValueError(f'Generated introductions differ from approved first appearances: {key}')
        if campaign['stages']:
            raise ValueError(f'Expected the approved ungrouped map: {key}')
        total = preview.validate_structure(campaign, profile)
        bands = preview.diagnostic_bands(profile)
        levels = campaign['levels']
        runtime_targets = []
        for level in levels:
            band = level['number'] if 'diagnostic_bands_by_level' in profile else level['tasks'][0]['type']
            lower, upper = bands[band]
            runtime_targets.append(dict(level=level['number'], economy_min=lower, free_t4_max=upper))
        category_path = review / row['categories']
        local_categories = package.read_json(category_path)
        if categories.keys() & local_categories.keys():
            raise ValueError('Repeated specialized theme')
        categories.update(research.load_categories(category_path, scores))
        campaigns[key] = campaign

        riddle_path = review / row['riddleSource'] if row['riddleSource'] else None
        texts = {}
        if riddle_path is not None:
            source = package.read_json(riddle_path)
            if source['proposedLicense'] != 'CC0-1.0':
                raise ValueError('Expected the approved CC0-1.0 riddle source')
            texts = source['riddles']
        roles = targets(campaign)
        riddle_keys = sorted(word for word, items in roles.items() if any(item['type'] == 'T4' for item in items))
        riddle_candidate = {'entries': [dict(word=word, roles=items, hint=texts.get(word))
                                        for word, items in roles.items()]}
        if set(riddle_keys) != texts.keys():
            raise ValueError('Approved riddle texts must cover exactly the T4 assignments')
        campaign_name, riddle_name = package.rights.CAMPAIGN_FILES[key]
        profile_name, category_name, target_name = (package.evidence_name(key, kind) for kind in package.INPUTS)
        documents = {
            campaign_name: campaign, riddle_name: riddle_payload(riddle_candidate, campaign, riddle_keys),
            profile_name: profile, category_name: local_categories, target_name: runtime_targets,
        }
        inputs.update({name: package.encoded(value) for name, value in documents.items()})

        def reference(name):
            return dict(path=name, sha256=digest(inputs[name]))

        entries[key] = dict(id=key, profile=profile_id, title_key=f'campaign_{key}', levels=len(levels),
                            max_stars=total, campaign=reference(campaign_name), profile_input=reference(profile_name),
                            category_words=reference(category_name), runtime_targets=reference(target_name))
        rights[key] = dict(reference(riddle_name), count=len(texts), own_license='CC0-1.0',
                           coverage=coverage(riddle_candidate, campaign), publication_status='approved',
                           campaign_sha256=entries[key]['campaign']['sha256'], profile=profile_id,
                           dictionary_words_sha256=baseline['dictionary']['sha256_words_txt'],
                           rights_review=dict(bindings['final'], approved_on=approval['date'],
                                              source_sha256=package.sha(riddle_path) if riddle_path else None))

    research.check_candidates(campaigns, scores, research.reservations(directory), research.source_bounds(), categories)
    return inputs, rights, dict(baseline, new_campaigns=bindings, campaigns=[entries[key] for key in order])


def owner_inputs(directory, contract_path=None):
    if contract_path is not None and contract_path.resolve() != FINAL_APPROVAL:
        raise ValueError('The five-campaign package requires the configured NC-09 approval')
    raw = package.regular(directory, package.PAYLOAD).read_bytes()
    payload = package.decode_json(raw, package.PAYLOAD)
    inherited = base_payload(payload)
    inherited_raw = package.encoded(inherited)
    if digest(inherited_raw) != package.BAL_PAYLOAD_SHA256:
        raise ValueError('The specialized campaigns must extend the exact BAL-P02 payload')
    baseline = package.owner_inputs(directory, package.BAL_CONTRACT, production=True, baseline_bytes=inherited_raw)
    inputs, rights, expected = approved_inputs(directory, inherited)
    if raw != package.encoded(expected):
        raise ValueError('The payload differs from the approved campaigns or order')
    for name, value in inputs.items():
        if package.regular(directory, name).read_bytes() != value:
            raise ValueError(f'Runtime input differs from approved content: {name}')
    approval_sha = expected[EXTENSION]['final']['approval_sha256']
    return SimpleNamespace(directory=directory, baseline=baseline, words=baseline.words, payload=expected,
                           approved=dict(campaigns=rights, source_contract_sha256=approval_sha),
                           decision=dict(payload_sha256=digest(raw), quality_diagnostics={}),
                           decision_sha256=approval_sha)


def quality_report(context, key, item, audit, replay_frequency=None):
    """Project the exact NC-09 BAL reports onto the installed campaign and runtime audit."""
    targets_path = context.directory / item.entry['runtime_targets']['path']
    targets = package.read_json(targets_path)
    review = REVIEW / 'final'
    source = review / f'{key}.json'
    category_source = review / f'categories_{key}.json'
    riddle_source = review / 'riddles-cc0-draft.json' if key == 'trials9' else None
    expected_inputs = dict(
        campaign=package.sha(source), category_words=package.sha(category_source),
        words=item.inputs['words'], familiarity=item.inputs['familiarity'],
        category_registry=package.sha(profiles.CATEGORIES), balance_config=package.sha(preview.balance.CONFIG),
        frequency=context.payload['dictionary']['selection']['frequency_source']['sha256'],
    )
    if riddle_source is not None:
        expected_inputs.update(riddles=package.sha(riddle_source), riddle_ratings=package.sha(review / 'riddle-ratings.json'))
    phases, references = {}, {}
    for phase, report_name in BAL_REPORTS[key].items():
        path = review / f'{report_name}.json.gz'
        report = package.decode_json(gzip.decompress(path.read_bytes()), path.name)
        simulation = report['simulation']
        approved_audit = report['validation']
        expected_phases = {'comparison', 'verification'} if phase == 'all' else {phase}
        if (not package.exact(report['profile'], item.profile)
                or any(report['inputs'].get(name) != value for name, value in expected_inputs.items())
                or simulation['seed_stream_parity'] != 'pass'
                or simulation['root_sets'].keys() != expected_phases):
            raise ValueError(f'{key}: BAL report does not match the approved inputs')
        if (any(not package.exact(value, audit[field]) for field, value in approved_audit.items() if field != 'jvm')
                or any(not package.exact(value, audit['jvm'][field])
                       for field, value in approved_audit['jvm'].items() if field != 'runtime')):
            raise ValueError(f'{key}: installed validation differs from the accepted BAL audit')
        if replay_frequency is not None:
            familiarity = (context.directory / 'word_familiarity.txt').read_text(encoding='utf-8')
            familiar = {word for word, score in zip(context.words, familiarity.splitlines(), strict=True)
                        if score in {'2', '3'}}
            texts = package.read_json(item.riddles)['riddles']
            args = SimpleNamespace(phase=phase, frequency_list=replay_frequency,
                                   riddle_ratings=review / 'riddle-ratings.json' if texts else None)
            replay = preview.simulate(args, item.profile, item.campaign, audit,
                                      context.words, familiarity, familiar, texts)
            if not package.exact(replay, simulation):
                raise ValueError(f'{key}: BAL replay differs from the exact approved report ({phase})')
        references[phase] = dict(path=str(path.relative_to(ROOT)), sha256=package.sha(path))
        for current in sorted(expected_phases):
            rows = []
            findings = dict(too_easy=[], too_hard=[])
            runs = simulation['runs_per_root'] * len(simulation['root_sets'][current])
            for level, bounds, measured in zip(item.campaign['levels'], targets, simulation['levels'], strict=True):
                if (measured['level']['number'] != level['number'] or measured['level']['source'] != level['word']
                        or not package.exact(measured['diagnostic_bounds'], [bounds['economy_min'], bounds['free_t4_max']])):
                    raise ValueError(f'{key}: BAL level or diagnostic boundaries differ')
                cases = {case['id']: case['by_phase'][current] for case in measured['model']}
                row = dict(level=level['number'])
                for mode, bound, direction in (('economy', 'economy_min', 'too_hard'),
                                               ('free_t4', 'free_t4_max', 'too_easy')):
                    result = cases['middle/targeted/' + mode]['p_win']
                    successes = result['successes']
                    if (type(successes) is not int or not 0 <= successes <= runs
                            or not package.exact(result, preview.balance.metrics.probability(successes, runs))):
                        raise ValueError(f'{key}: inconsistent BAL simulation counters')
                    if preview.balance.metrics.signal(result, direction, bounds[bound]):
                        findings[direction].append(level['number'])
                    row[mode] = result
                rows.append(row)
            if not package.exact(findings, simulation['summary'][current]['findings']):
                raise ValueError(f'{key}: BAL diagnostic flags do not match the approved bounds')
            phases[current] = dict(levels=rows, findings=findings)
    return dict(schema='specialized-campaign-quality-v1', mode='approved-runtime', installable=True,
                runtime_valid=audit['runtime_valid'], validation_sha256=digest(package.encoded(audit)),
                inputs=dict(item.inputs, runtime_targets=item.entry['runtime_targets']['sha256']),
                reports=references, phases=phases)


def derived_manifest(context):
    inherited = package.derived_manifest(context.baseline)
    inherited['payload']['sha256'] = package.BAL_PAYLOAD_SHA256
    base_hashes = {name: package.sha(package.regular(context.directory, name))
                   for name in package.package_files(inherited) - SHARED_INDEXES}
    base_hashes.update({package.PAYLOAD: package.BAL_PAYLOAD_SHA256,
                        'manifest.json': digest(package.encoded(inherited))})
    if digest(checksums(base_hashes)) != package.BAL_CHECKSUMS_SHA256:
        raise ValueError('Original BAL-P02 campaign evidence or shared dictionary has changed')

    entries = {row['id']: row for row in inherited['campaigns']}
    for key in context.approved['campaigns']:
        entries[key] = package.derived_entry(context, key, package.campaign_input(context, key))
    owned_hints = inherited['owned_hints']
    return dict(inherited, new_campaigns=context.payload[EXTENSION],
                campaigns=[entries[row['id']] for row in context.payload['campaigns']],
                payload=package.reference(context.directory, package.PAYLOAD),
                package_decision_sha256=context.decision_sha256,
                owned_hints=dict(owned_hints, campaigns=owned_hints['campaigns'] | context.approved['campaigns']))


def build(baseline_dir, staging, frequency, *, replay_quality=False):
    # Also supports reproducible regeneration from the installed extension.
    package.verify(baseline_dir, production=True)
    baseline = base_payload(package.read_json(baseline_dir / package.PAYLOAD))
    inputs, rights, payload = approved_inputs(baseline_dir, baseline)
    original = dict(campaigns=baseline['campaigns'])
    for name in package.package_files(original) - SHARED_INDEXES:
        shutil.copyfile(baseline_dir / name, staging / name)
    for name, raw in inputs.items():
        (staging / name).write_bytes(raw)
    (staging / package.PAYLOAD).write_bytes(package.encoded(payload))
    preview.balance.validate_frequency(frequency, baseline['dictionary']['selection']['frequency_source']['sha256'])
    context = owner_inputs(staging)
    for key, metadata in rights.items():
        item = package.campaign_input(context, key)
        _, audit = package.validation.validate_installed(SimpleNamespace(
            profile=item.profile['id'], campaign=item.campaign_path, words=staging / 'words.txt',
            manifest=staging / 'manifest.json', owned_hints_contract=FINAL_APPROVAL,
            familiarity=staging / 'word_familiarity.txt', riddles=item.riddles,
            category_words=staging / item.entry['category_words']['path'],
        ))
        if not audit['installable']:
            raise ValueError(f"{key}: runtime audit failed: {audit['parity_deviations']}")
        audit['status'] = 'valid'
        reports = dict(rights=metadata, validation=audit, witness=audit['witnesses'],
                       quality=quality_report(context, key, item, audit, frequency if replay_quality else None))
        for kind, report in reports.items():
            (staging / package.evidence_name(key, kind)).write_bytes(package.encoded(report))
    manifest = derived_manifest(context)
    (staging / 'manifest.json').write_bytes(package.encoded(manifest))
    names = package.package_files(manifest) - {'SHA256SUMS'}
    (staging / 'SHA256SUMS').write_bytes(checksums({name: package.sha(staging / name) for name in names}))
    package.verify(staging, production=True)
    return manifest


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--frequency-list', type=Path, required=True)
    parser.add_argument('--staging', type=Path, required=True)
    parser.add_argument('--install-backup', type=Path)
    parser.add_argument('--replay-quality', action='store_true', help='Repeat the approved BAL simulations on JVM')
    args = parser.parse_args()
    data = ROOT / 'data'
    try:
        staging = args.staging.resolve()
        if staging.is_relative_to(data):
            raise ValueError('Staging must be outside the installed package')
        staging.mkdir(parents=True)
        manifest = build(data, staging, args.frequency_list, replay_quality=args.replay_quality)
        if args.install_backup is not None:
            install(staging, data, args.install_backup)
        print(json.dumps({'campaigns': [row['id'] for row in manifest['campaigns']],
                          'payload': manifest['payload']['sha256']}, ensure_ascii=False))
    except (OSError, ValueError, KeyError) as error:
        parser.exit(2, f'{error}\n')


if __name__ == '__main__':
    main()

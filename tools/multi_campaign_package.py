"""Verify immutable campaign payloads and derive the installed manifest."""
from __future__ import annotations

import gzip
import hashlib
import math
from pathlib import Path
import re
import sys
from types import SimpleNamespace
import xml.etree.ElementTree as ET

sys.path.insert(0, str(Path(__file__).resolve().parent))

import build_dictionary as dictionary
import campaign_profiles
import simulate_campaign as simulation
from tools import multi_campaign_owned_hints as rights
from tools.build_owned_hints import encoded
from tools.owned_hints import sha
from tools.owned_hints_rights import calendar_date, decode_json, exact, read_json
import validate_campaign as validation

PAYLOAD = 'payload_manifest.json'
DECISION = 'PACKAGE_DECISION.json'
PRODUCTION_RIGHTS = 'PACKAGE_RIGHTS.json'
REVIEW = rights.ROOT / 'docs/multi_campaign'
BAL_REVIEW = rights.ROOT / 'docs/campaign_balance'
BAL_CONTRACT = BAL_REVIEW / 'bal-p01-evidence' / PRODUCTION_RIGHTS
BAL_DECISION = BAL_REVIEW / 'BAL-P02.quality-decision.json'
BAL_PAYLOAD_SHA256 = 'e9e7d49e7c9a0e8b280b3d5294a801eab6439dd8982556410f3dd9856680cfdd'
BAL_DECISION_SHA256 = 'b10923fb321f4922229126377fc4e3aa7913ba674eae54d0845b5816f5285020'
BAL_CHECKSUMS_SHA256 = 'da59f1786493024c6773b1724af283bbd31adc252b2359baa6068fa4a714e323'
BAL_WORD_INDEX_SHA256 = '148e2228a9ff658244a77663e8084515dd6bc1dfa06f147ee5ce0ad0dc61898a'
TECH_04_WORD_INDEX_SHA256 = '9fbdb6b1be13fadeadbcd4d8c102bb47d554b643ab78d08dddcfeadff1530b90'
MC_I02_MANIFEST_SHA256 = 'b8fd02f0bad525f83a9cad620eed7843c488ab686503d9d5a5cd5733f7b37882'
MC_I02_CHECKSUMS_SHA256 = '4baf653c3c4b9395f540781b58263e61040ea98b7ab6695b4c7ecc2088023814'
IDS = tuple(rights.BASE_CAMPAIGN_FILES)
INPUTS = ('profile', 'categories', 'targets')
DERIVED = ('validation', 'quality', 'witness', 'rights')
RESERVED = {'campaigns', 'campaign_source', 'owned_riddles', 'owned_hints', 'definitions',
            'payload', 'package_decision_sha256', 'installable', 'new_campaigns'}
CHECKS = {
    'words.txt': 'sha256_words_txt',
    'word_sources.jsonl.gz': 'sha256_word_sources',
    'levels.json': 'sha256_levels_json',
    'golden_search.json': 'sha256_golden_search',
}
PREVIEW_MODES = {'candidate-preview', 'runtime-preview', 'editorial-candidate', 'legacy-diagnostic'}


def evidence_name(campaign_id, kind):
    return f'{kind}_{campaign_id}.json'


def package_files(manifest=None):
    ids = [row['id'] for row in manifest['campaigns']] if manifest else rights.CAMPAIGN_FILES
    return {
        *rights.DICTIONARY_FILES, PAYLOAD, 'manifest.json', 'SHA256SUMS',
        *(name for key in ids for name in rights.CAMPAIGN_FILES[key]),
        *(evidence_name(key, kind) for key in ids for kind in (*INPUTS, *DERIVED)),
    }


def is_multi(directory, manifest):
    # A missing marker or a second legacy manifest cannot hide a partial package.
    return (any(key in manifest for key in ('campaigns', 'payload', 'owned_hints', 'package_decision_sha256'))
            or any((directory / name).exists() or (directory / name).is_symlink()
                   for name in package_files() - {
                       *rights.DICTIONARY_FILES, 'manifest.json', 'SHA256SUMS',
                       *rights.CAMPAIGN_FILES['normal15'],
                   }))


def sha_string(value):
    return isinstance(value, str) and re.fullmatch('[0-9a-f]{64}', value) is not None


def reference(directory, name):
    return dict(path=name, sha256=sha(regular(directory, name)))


def regular(directory, name):
    path = rights.package_file(directory, name)
    if not path.is_file():
        raise ValueError(f'Missing package file: {name}')
    return path


def verify_reference(directory, value, name):
    if not exact(value, reference(directory, name)):
        raise ValueError(f'Invalid path or stale SHA-256: {name}')
    return directory / name


def verify_word_sources(directory, words):
    source_words = []
    url_count = 0
    with gzip.open(regular(directory, 'word_sources.jsonl.gz'), 'rt', encoding='utf-8') as stream:
        for line in stream:
            row = decode_json(line, 'word_sources.jsonl.gz')
            rights.require_keys(row, ('word', 'sources'), 'word provenance')
            source_words.append(row['word'])
            if not isinstance(row['sources'], list) or not row['sources']:
                raise ValueError('Missing word provenance')
            for source in row['sources']:
                rights.require_keys(source, ('title', 'line', 'source'), 'word source')
                if (not isinstance(source['title'], str) or not source['title'].strip()
                        or type(source['line']) is not int or source['line'] <= 0
                        or not source['source'].startswith('https://ru.wiktionary.org/wiki/')):
                    raise ValueError('Invalid source or foreign prose in word provenance')
                url_count += 1
    if source_words != words:
        raise ValueError('Provenance must cover each dictionary word once in dictionary order')
    return url_count


def verify_dictionary(directory, manifest):
    from tools.install_short15_package import verify_familiarity

    if (RESERVED.intersection(manifest) or manifest['schema'] != 'dictionary-provenance-v1'
            or manifest['source']['license'] != 'CC-BY-SA-4.0'
            or not sha_string(manifest['source']['sha256_input'])
            or manifest['levels_source']['license'] != 'MIT'
            or manifest['levels_source'].get('url') is not None
            or manifest['levels_source']['snapshot_sha256'] != manifest['sha256_levels_json']
            or not exact(manifest['minLen'], 2) or not exact(manifest['maxLen'], dictionary.MAX_LEN)
            or manifest['alphabet'] != dictionary.ALPHABET
            or not sha_string(manifest['selection']['frequency_source']['sha256'])):
        raise ValueError('Invalid shared dictionary provenance')
    for name, field in CHECKS.items():
        verify_reference(directory, dict(path=name, sha256=manifest[field]), name)
    words_raw = (directory / 'words.txt').read_bytes()
    words = words_raw.decode().splitlines()
    if (not words or words != sorted(set(words)) or not exact(manifest['words'], len(words))
            or words_raw != ('\n'.join(words) + '\n').encode()
            or any(not dictionary.valid(word, 2) for word in words)):
        raise ValueError('Expected canonical sorted shared dictionary')
    verify_familiarity(directory, manifest, len(words))

    verify_word_sources(directory, words)
    golden = {}
    for source in dictionary.GOLDEN_WORDS:
        found = sorted(dictionary.search(words, source), key=lambda word: (len(word), word))
        golden[source] = dict(count=len(found), words=found)
    if not exact(read_json(directory / 'golden_search.json'), golden):
        raise ValueError('Golden search differs from the shared dictionary')
    levels = read_json(directory / 'levels.json')
    if not isinstance(levels, list) or not levels or not exact(
            [row['index'] for row in levels], list(range(1, len(levels) + 1))):
        raise ValueError('Invalid legacy level snapshot')
    return words


def payload_document(directory, dictionary_manifest, rights_payload_sha256):
    """Describe the exact pre-approval files, with no references to derived outputs."""
    entries = []
    for key, (name, _) in rights.BASE_CAMPAIGN_FILES.items():
        campaign = read_json(regular(directory, name))
        entries.append(dict(
            id=key, profile=f'{key}-all-stars-v1', title_key=f'campaign_{key}',
            levels=len(campaign['levels']), max_stars=sum(len(row['tasks']) for row in campaign['levels']),
            campaign=reference(directory, name),
            **{slot: reference(directory, evidence_name(key, kind))
               for slot, kind in zip(('profile_input', 'category_words', 'runtime_targets'), INPUTS)},
        ))
    return dict(schema='multi-campaign-payload-v1', dictionary=dictionary_manifest,
                owned_hints_payload_sha256=rights_payload_sha256,
                simulation_config_sha256=sha(simulation.CONFIG), campaigns=entries)


def owner_inputs(directory, contract_path, *, production=False, baseline_bytes=None):
    """Verify the payload against independently approved bytes and rights evidence."""
    payload_bytes = baseline_bytes if baseline_bytes is not None else regular(directory, PAYLOAD).read_bytes()
    payload_sha256 = hashlib.sha256(payload_bytes).hexdigest()
    if production:
        configured = BAL_CONTRACT if payload_sha256 == BAL_PAYLOAD_SHA256 else REVIEW / PRODUCTION_RIGHTS
        if contract_path is not None and contract_path.resolve() != configured.resolve():
            raise ValueError('Production requires the configured multi-campaign rights contract')
        contract_path = configured
    elif contract_path is None:
        raise ValueError('Strict multi-campaign verification requires a trusted --owned-hints-contract')
    contract_path = Path(contract_path).resolve()
    bal = contract_path == BAL_CONTRACT.resolve()
    decision_path = BAL_DECISION if bal else contract_path.parent / DECISION
    if not decision_path.is_file():
        raise ValueError('Missing MC-I01 owner approval: ' + str(decision_path))
    decision_bytes = decision_path.read_bytes()
    decision_sha256 = hashlib.sha256(decision_bytes).hexdigest()
    if bal and decision_sha256 != BAL_DECISION_SHA256:
        raise ValueError('BAL-P02 owner decision differs from the approved SHA-256')
    decision = decode_json(decision_bytes, decision_path.name)
    rights.require_keys(decision, ('schema', 'decision', 'approved_on', 'payload_sha256',
                                  'rights_contract_sha256', 'quality_diagnostics'), 'MC-I01 owner decision')
    if (decision['schema'] != 'multi-campaign-package-decision-v1' or decision['decision'] != 'approved'
            or not isinstance(decision['quality_diagnostics'], dict)
            or not set(decision['quality_diagnostics']) <= set(IDS)
            or decision['rights_contract_sha256'] != sha(contract_path)):
        raise ValueError('MC-I01 owner approval differs from the exact rights contract')
    calendar_date(decision['approved_on'])

    payload = decode_json(payload_bytes, PAYLOAD)
    if (decision['payload_sha256'] != payload_sha256
            or payload_bytes != encoded(payload)):
        raise ValueError('MC-I01 owner approval differs from the canonical payload SHA-256')
    words = verify_dictionary(directory, payload['dictionary'])
    assets, approved = rights.approved_assets(directory, contract_path)
    if approved['source_contract_sha256'] != decision['rights_contract_sha256']:
        raise ValueError('Rights contract changed during verification')
    expected = payload_document(directory, payload['dictionary'], approved['payload_inputs_sha256'])
    if not exact(payload, expected):
        raise ValueError('Payload differs from verified inputs, stable IDs or paths')
    dump = read_json(contract_path)['source_dump_sha256']
    if payload['dictionary']['source']['sha256_input'] != dump:
        raise ValueError('Dictionary dump differs from the approved rights contract')
    for name, raw in assets.items():
        if regular(directory, name).read_bytes() != raw:
            raise ValueError('Riddle asset differs from the exact approved texts: ' + name)
    return SimpleNamespace(directory=directory, decision=decision, payload=payload, words=words,
                           decision_sha256=decision_sha256,
                           approved=approved, contract_path=contract_path)


def campaign_input(context, key):
    directory = context.directory
    entry = next(row for row in context.payload['campaigns'] if row['id'] == key)
    campaign_path = directory / entry['campaign']['path']
    campaign = read_json(campaign_path)
    profile = campaign_profiles.get(entry['profile'])
    profile_path = directory / entry['profile_input']['path']
    if not exact(read_json(profile_path), profile):
        raise ValueError('Profile differs from the checked registry: ' + key)
    validation.validate_explicit_structure(campaign, profile)
    _, riddle_name = rights.CAMPAIGN_FILES[key]
    config = (simulation.load_runtime_config(simulation.CONFIG, profile, directory / entry['runtime_targets']['path'])
              if key in IDS else None)
    inputs = dict(candidate=entry['campaign']['sha256'], words=context.payload['dictionary']['sha256_words_txt'],
                  familiarity=context.payload['dictionary']['word_familiarity']['sha256'],
                  riddles=context.approved['campaigns'][key]['sha256'],
                  category_words=entry['category_words']['sha256'],
                  payload_sha256=getattr(context, 'prior_payloads', {}).get(key, context.decision['payload_sha256']),
                  owned_hints_contract=context.approved['source_contract_sha256'])
    return SimpleNamespace(entry=entry, campaign=campaign, campaign_path=campaign_path, profile=profile,
                           config=config, inputs=inputs, riddles=directory / riddle_name)


def strict_runtime(directory, contract_path, profile):
    """Approved inputs for MC-E11 report generation, before the final manifest exists."""
    if profile not in campaign_profiles.EXPLICIT_LEVEL_COUNTS:
        raise ValueError('Expected an explicit production profile')
    key = profile.removesuffix('-all-stars-v1')
    if 'new_campaigns' in read_json(regular(directory, PAYLOAD)):
        from tools.dictionary_additions import FIELD, approved_baseline
        from tools.new_campaign_package import owner_inputs as extension_inputs
        manifest_path = directory / 'manifest.json'
        manifest = read_json(manifest_path) if manifest_path.exists() else {}
        with approved_baseline(directory, manifest) as original:
            context = extension_inputs(original, contract_path)
            context = context.baseline if key in IDS else context
            context.directory = directory
            item = campaign_input(context, key)
        if FIELD in manifest:
            item.inputs.update(words=manifest['sha256_words_txt'],
                               familiarity=manifest['word_familiarity']['sha256'])
        return item
    context = owner_inputs(directory, contract_path, production=directory.resolve() == rights.ROOT / 'data')
    if key not in IDS:
        raise ValueError('Campaign is absent from the approved payload: ' + key)
    return campaign_input(context, key)


def verify_protected_normal(directory, manifest):
    baseline = read_json(REVIEW / 'normal-baseline.json')
    expected = baseline['campaign']
    actual = read_json(directory / 'campaign.json')
    resources = ET.parse(rights.ROOT / 'app/src/main/res/values/strings.xml')
    labels = {row.attrib['name']: row.text for row in resources.findall('string')}
    for stage in actual['stages']:
        stage['name'] = labels[stage.pop('titleKey')]
    for level in actual['levels']:
        number = level['number']
        level['stage'], = (stage['number'] for stage in actual['stages']
                           if stage['firstLevel'] <= number <= stage['lastLevel'])
        level['maxStars'] = len(level['tasks'])
    if 'maxStars' in actual:
        actual.pop('maxStars')
    # Apply the two T6 changes approved in MC-I01 to the historical snapshot.
    approved_t6_changes = {
        10: ({'кит', 'кот', 'рак', 'ротан'}, set()),
        14: ({'артистка'}, {'баритон'}),
    }
    for level in expected['levels']:
        del level['achievementBaseline']
        if level['number'] in approved_t6_changes:
            removed, added = approved_t6_changes[level['number']]
            task, = (task for task in level['tasks'] if task['type'] == 'T6')
            task['words'] = sorted((set(task['words']) - removed) | added)
            level['excludedHintTargets'] = sorted(set(level['excludedHintTargets']) | removed)
    if (not exact(actual, expected)
            or not exact(read_json(directory / 'owned_riddles.json'), baseline['ownedRiddles'])):
        raise ValueError('Ordinary campaign differs from the accepted content and budgets')
    if manifest['sha256_levels_json'] != read_json(REVIEW / 'hashes.json')['data']['data/levels.json']:
        raise ValueError('Legacy levels differ from the accepted snapshot')


def verify_production_baseline(directory):
    expected = read_json(REVIEW / 'hashes.json')['data']
    for path, digest in expected.items():
        name = Path(path).name
        verify_reference(directory, dict(path=name, sha256=digest), name)


def verify_production_transition(directory, current, candidate):
    """Require the exact audited migration source before replacing a production package."""
    if 'new_campaigns' in candidate:
        from tools.dictionary_additions import BASE_MANIFEST, FIELD
        from tools.new_campaign_package import RIDDLE_REVISION, TRIALS_REVISION, is_trials_baseline

        verify(directory, production=True)
        if exact(current, candidate):
            return
        if FIELD in candidate:
            if FIELD in current:
                if not set(current[FIELD]['words']) < set(candidate[FIELD]['words']):
                    raise ValueError('A dictionary update must preserve previously reviewed additions')
            elif sha(regular(directory, 'manifest.json')) != BASE_MANIFEST:
                raise ValueError('Dictionary additions require the exact TRIALS-03 baseline')
        elif RIDDLE_REVISION in candidate['new_campaigns']:
            if not is_trials_baseline(directory, RIDDLE_REVISION):
                raise ValueError('TRIALS-03 requires the exact TRIALS-02 migration baseline')
        elif TRIALS_REVISION in candidate['new_campaigns']:
            if not is_trials_baseline(directory, TRIALS_REVISION):
                raise ValueError('TRIALS-02 requires the exact NC-10 migration baseline')
        elif (current.get('payload', {}).get('sha256') != BAL_PAYLOAD_SHA256
              or sha(regular(directory, 'SHA256SUMS')) != BAL_CHECKSUMS_SHA256):
            raise ValueError('The specialized campaigns require the exact BAL-P02 baseline')
    elif 'new_campaigns' in current:
        raise ValueError('Cannot downgrade the installed five-campaign package')
    elif candidate['payload']['sha256'] == BAL_PAYLOAD_SHA256:
        verify(directory, production=True)
        if not exact(current, candidate) and (
                sha(regular(directory, 'manifest.json')) != MC_I02_MANIFEST_SHA256
                or sha(regular(directory, 'SHA256SUMS')) != MC_I02_CHECKSUMS_SHA256):
            raise ValueError('BAL-P02 requires the exact MC-I02 installation as its migration baseline')
    elif current.get('payload', {}).get('sha256') == BAL_PAYLOAD_SHA256:
        raise ValueError('Cannot downgrade the installed BAL-P02 package')
    elif not is_multi(directory, current):
        verify_production_baseline(directory)


def verify_runtime_audit(context, key, item, reports):
    directory, entry = context.directory, item.entry
    campaign, profile, inputs = item.campaign, item.profile, item.inputs
    audit = reports['validation']
    if (audit['schema'] != 'campaign-validation-v1' or audit['mode'] != 'installed-runtime'
            or audit['status'] != 'valid' or audit['installable'] is not True
            or audit['runtime_valid'] is not True or not validation.runtime_valid(audit)
            or audit['jvm_checked'] is not True or not exact(audit['inputs'], inputs)
            or any(not exact(audit[bucket], []) for bucket in ('unreachable', 'balance_deviations', 'parity_deviations'))
            or audit['profile_sha256'] != campaign_profiles.digest(profile)
            or audit['jvm']['finale_reached'] is not True
            or not exact(audit['jvm']['all_answer_stars'], entry['max_stars'])
            or not exact(audit['jvm']['witness_stars'], entry['max_stars'])
            or not exact(audit['jvm']['r_combinations_checked'], entry['levels'])):
        raise ValueError('Strict JVM validation does not match the approved payload: ' + key)

    scores = (directory / 'word_familiarity.txt').read_text(encoding='utf-8').splitlines()
    familiar = {word for word, score in zip(context.words, scores) if score in {'2', '3'}}
    categories = read_json(directory / entry['category_words']['path'])
    expected = validation.validate_editorial_campaign(campaign, profile, context.words, categories, familiar)
    witnesses = [dict(number=row['number'], source=level['word'], words=row['witness'])
                 for level, row in zip(campaign['levels'], expected['levels'])]
    if (any(not exact(audit[field], value) for field, value in expected.items())
            or not exact(audit['witnesses'], witnesses) or not exact(reports['witness'], witnesses)):
        raise ValueError('Dictionary pools or JVM witnesses do not match exact campaign inputs: ' + key)
    if not exact(reports['rights'], context.approved['campaigns'][key]):
        raise ValueError('Rights evidence differs from the verified approval and audit: ' + key)


def verify_reports(context, key, item):
    directory, entry = context.directory, item.entry
    campaign, config, inputs = item.campaign, item.config, item.inputs
    reports = {kind: read_json(regular(directory, evidence_name(key, kind))) for kind in DERIVED}
    audit, quality = reports['validation'], reports['quality']
    if any(report.get('mode') in PREVIEW_MODES or report.get('status') in PREVIEW_MODES
           for report in (audit, quality)):
        raise ValueError('Preview reports cannot be installed: ' + key)
    verify_runtime_audit(context, key, item, reports)
    if key not in IDS:
        from tools.new_campaign_package import quality_report
        if not exact(reports['quality'], quality_report(context, key, item, reports['validation'])):
            raise ValueError('Quality evidence differs from the approved BAL diagnostics: ' + key)
        return

    from rebalance_campaign import runtime_processors

    if quality.get('schema') != 'campaign-simulation-report-v1' or quality.get('mode') != 'approved-runtime':
        raise ValueError('Expected strict JVM simulation, without a historical GEN-05 exception: ' + key)

    model_inputs = dict(
        inputs, campaign=inputs['candidate'], config=context.payload['simulation_config_sha256'],
        frequency=context.payload['dictionary']['selection']['frequency_source']['sha256'],
        runtime_targets=entry['runtime_targets']['sha256'],
        campaign_profiles_sha256=campaign_profiles.profiles_file_sha256(),
    )
    actual_inputs = quality['inputs'].copy()
    processors = actual_inputs.pop('processors', None)
    expected_processors = runtime_processors()
    # TECH-04 changed only the WordIndex comment. The BAL-P02 decision pins the original reports.
    if (context.decision_sha256 == BAL_DECISION_SHA256
            and expected_processors['WordIndex.kt'] == TECH_04_WORD_INDEX_SHA256
            and isinstance(processors, dict) and processors.get('WordIndex.kt') == BAL_WORD_INDEX_SHA256):
        expected_processors['WordIndex.kt'] = BAL_WORD_INDEX_SHA256
    # NC-10 registers two more profiles in the existing all-stars validator.
    if (context.decision_sha256 == BAL_DECISION_SHA256
            and expected_processors['CampaignValidator.kt'] ==
            '10af6b6ad8c8b0ad6c450543bb89a8edef05a51abafbe5f0c91cf8e6e895e993'
            and isinstance(processors, dict) and processors.get('CampaignValidator.kt') ==
            'e84d4f4811fa39ed44a706d563a8c053747c8cf2199f954ed10f299d15b8c36b'):
        expected_processors['CampaignValidator.kt'] = 'e84d4f4811fa39ed44a706d563a8c053747c8cf2199f954ed10f299d15b8c36b'
    # TRIALS-02 adds an optional T5 field absent from the archived BAL-P02 inputs.
    if context.decision_sha256 == BAL_DECISION_SHA256 and isinstance(processors, dict):
        for name, (current, archived) in {
            'Campaign.kt': (
                '7fef960867d13a4778efc60096323418157da78b23db0a288eca00461557b760',
                '23d48a719516991ab29a468d9a828f76d6f771398787beeff9f5ce3ae244ffa6',
            ),
            'CampaignValidator.kt': (
                '2128527f5dbe65c5e361d3c3cfae3def8dce5e1b6406b2703623ee95acfb5c70',
                'e84d4f4811fa39ed44a706d563a8c053747c8cf2199f954ed10f299d15b8c36b',
            ),
            'CampaignDatasetAudit.kt': (
                'cc148403e8aa4420302050402bb59f8600fd916b9f8b18dfa4cc6000800de0cc',
                'd98a7748cab4589ef37a9d7b704312b8877dda161af71193c31613e5c4f3f8bb',
            ),
            'campaign_rules.py': (
                'c5bd527bc84035005f44538f4dd0663a905b11c34a9c91490d6119f9362ccce6',
                'b359bf0882d0e2775df59fb5112deb5293123d1777a94e684a0c945d59868bf9',
            ),
            'validate_campaign.py': (
                '613d9e77b1b8e61af9c2ae75e1db0ac78feddf6100612de5ff86b2f04b6d505a',
                '6bd93de174f1fd715eefd7734344590b4df8473ca0c82622882d829dff5f5704',
            ),
        }.items():
            if expected_processors[name] == current and processors.get(name) == archived:
                expected_processors[name] = archived
    model = quality['config']
    expected_config = dict(config, max_stars=entry['max_stars'],
                           profile=dict(config['profile'], max_stars=entry['max_stars']),
                           knowledge=dict(config['knowledge'], pool='familiar_dictionary_headwords_3plus'))
    if (quality['runtime_valid'] is not True or not exact(quality['validation'], audit)
            or not exact(actual_inputs, model_inputs) or not exact(processors, expected_processors)
            or not exact(quality['campaign'], campaign)
            or not exact({field: value for field, value in model.items() if field != 'runtime_player'},
                         expected_config)):
        raise ValueError('Strict JVM quality evidence does not match the approved payload: ' + key)
    rows = quality['levels']
    if len(rows) != entry['levels']:
        raise ValueError('Simulation must cover all levels: ' + key)
    failing = []
    for level, row in zip(campaign['levels'], rows):
        histogram = row['stars_histogram']
        if (len(histogram) != len(level['tasks']) + 1 or any(type(n) is not int or n < 0 for n in histogram)
                or sum(histogram) != config['runs']):
            raise ValueError('Invalid simulation histogram: ' + key)
        expected_row = simulation.summarize(level, histogram, {}, config)
        expected_row.pop('mean_actions')
        no_hints = row['p_no_hints']['successes']
        actions = row['mean_actions']
        if (any(not exact(row[field], value) for field, value in expected_row.items())
                or type(no_hints) is not int or not 0 <= no_hints <= histogram[-1]
                or not exact(row['p_no_hints'], simulation.estimate(no_hints, config['runs']))
                or set(actions) != {'attempts', 'search_words', 'hint_requests', 'paid', 'earned',
                                    'answer_shown', 'riddle_attempts'}
                or any(type(value) not in (int, float) or not math.isfinite(value) or value < 0
                       for value in actions.values())):
            raise ValueError('Invalid probabilities, thresholds or deviations: ' + key)
        if expected_row['deviations']:
            failing.append(level['number'])
    diagnostic = context.decision['quality_diagnostics'].get(key)
    if failing:
        expected_decision = dict(decision='accept-probability-deviation',
                                 report_sha256=sha(directory / evidence_name(key, 'quality')),
                                 levels=failing)
        if (quality['status'] != 'out_of_bounds' or quality['installable'] is not False
                or not exact(diagnostic, expected_decision)):
            raise ValueError('Out-of-bounds simulation needs an exact new owner decision: ' + key)
    elif (quality['status'] != 'balanced' or quality['installable'] is not True
          or key in context.decision['quality_diagnostics']):
        raise ValueError('Invalid balanced simulation or stale diagnostic approval: ' + key)


def derived_entry(context, key, item):
    verify_reports(context, key, item)
    fields = {field: item.entry[field] for field in ('id', 'profile', 'title_key', 'levels', 'max_stars', 'campaign')}
    riddles = context.approved['campaigns'][key]
    fields['riddles'] = {field: riddles[field] for field in ('path', 'sha256', 'count')}
    fields['evidence'] = {
        'profile': item.entry['profile_input'],
        **{kind: reference(context.directory, evidence_name(key, kind)) for kind in DERIVED},
    }
    return fields


def derived_manifest(context):
    """Derive the original multi-campaign manifest, including all evidence references."""
    entries = []
    sources = set()
    for key in IDS:
        item = campaign_input(context, key)
        unique = {level['word'] for level in item.campaign['levels']}
        if sources & unique:
            raise ValueError('Duplicate source across campaigns: ' + ', '.join(sorted(sources & unique)))
        sources.update(unique)
        entries.append(derived_entry(context, key, item))
    return dict(context.payload['dictionary'], campaigns=entries, owned_hints=context.approved,
                payload=reference(context.directory, PAYLOAD), package_decision_sha256=context.decision_sha256)


def runtime_catalog(manifest):
    if 'campaigns' in manifest:
        entries = manifest['campaigns']
        default_key = 'short10'
    else:
        default_key = 'normal15'
        campaign, riddles = manifest['campaign_source'], manifest['owned_riddles']
        campaign_path, riddles_path = rights.CAMPAIGN_FILES['normal15']
        entries = [dict(id='normal15', title_key='campaign_normal15', profile=campaign['profile'],
                        levels=campaign['levels'], max_stars=campaign['max_stars'],
                        campaign=dict(path=campaign_path, sha256=campaign['sha256']),
                        riddles=dict(path=riddles_path, sha256=riddles['sha256'], count=riddles['count']))]
    fields = ('id', 'profile', 'title_key', 'levels', 'max_stars', 'campaign', 'riddles')
    return dict(version=1, defaultKey=default_key,
                campaigns=[{field: entry[field] for field in fields} for entry in entries])


def verify(directory, contract_path=None, *, production=False):
    from tools.install_short15_package import read_checksums

    payload = read_json(regular(directory, PAYLOAD))
    extended = 'new_campaigns' in payload
    if extended:
        from tools import new_campaign_package as extension
    expected = package_files(payload) if extended else package_files(dict(campaigns=payload['campaigns']))
    actual = {path.name for path in directory.iterdir()}
    if actual != expected:
        raise ValueError(f'Unexpected package file set: missing {sorted(expected - actual)}, extra {sorted(actual - expected)}')
    sums = read_checksums(regular(directory, 'SHA256SUMS'))
    if set(sums) != expected - {'SHA256SUMS'}:
        raise ValueError('SHA256SUMS must cover precisely the package, except itself')
    for name, digest in sums.items():
        verify_reference(directory, dict(path=name, sha256=digest), name)
    manifest = read_json(directory / 'manifest.json')
    if extended:
        from tools.dictionary_additions import FIELD, approved_baseline

        with approved_baseline(directory, manifest) as original:
            context = extension.owner_inputs(original, contract_path)
            original_manifest = read_json(original / 'manifest.json')
            if not exact(original_manifest, extension.derived_manifest(context)):
                raise ValueError('Final five-campaign manifest differs from its canonical projection')
            if FIELD in manifest:
                words = (directory / 'words.txt').read_text(encoding='utf-8').splitlines()
                scores = (directory / 'word_familiarity.txt').read_text(encoding='utf-8').splitlines()
                familiar = {word for word, score in zip(words, scores, strict=True) if score in {'2', '3'}}
                for entry in manifest['campaigns']:
                    campaign = read_json(directory / entry['campaign']['path'])
                    name = evidence_name(entry['id'], 'categories')
                    validation.validate_editorial_campaign(campaign, campaign_profiles.get(entry['profile']),
                                                           words, read_json(directory / name), familiar)
        return manifest
    context = owner_inputs(directory, contract_path, production=production)
    if not exact(manifest, derived_manifest(context)):
        raise ValueError('Final manifest differs from its canonical projection (legacy aliases are unsupported)')
    if production:
        if context.decision['payload_sha256'] == BAL_PAYLOAD_SHA256:
            if sha(directory / 'SHA256SUMS') != BAL_CHECKSUMS_SHA256:
                raise ValueError('BAL-P02 SHA256SUMS differs from the approved package')
        else:
            verify_protected_normal(directory, manifest)
    return manifest

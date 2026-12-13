"""Rights and T4 asset verification for the three staged campaigns."""
import hashlib
from pathlib import PurePosixPath
import re

from tools.build_owned_hints import (
    ROOT, coverage, encoded, installed_metadata, riddle_payload, t4_tasks, validate_inputs,
)
from tools.owned_hints import SCREENING_THRESHOLD, sha
from tools.owned_hints_rights import exact, owner_decision, publication_fields, read_json

SCHEMA = 'multi-campaign-owned-hints-v1'
BASE_CAMPAIGN_FILES = {
    'short10': ('campaign_short10.json', 'owned_riddles_short10.json'),
    'normal15': ('campaign.json', 'owned_riddles.json'),
    'long20': ('campaign_long20.json', 'owned_riddles_long20.json'),
}
CAMPAIGN_FILES = BASE_CAMPAIGN_FILES | {
    key: (f'campaign_{key}.json', f'owned_riddles_{key}.json')
    for key in ('themes10', 'trials9')
}
DICTIONARY_FILES = ('words.txt', 'word_sources.jsonl.gz', 'word_familiarity.txt',
                    'golden_search.json', 'levels.json')
POLICY_FILES = {'profiles_sha256': ROOT / 'tools/campaign_profiles.json',
                'categories_sha256': ROOT / 'tools/categories.json'}


def require_keys(value, expected, label):
    if not isinstance(value, dict) or set(value) != set(expected):
        raise ValueError(f'Unexpected or missing fields in {label}')


def pinned_file(path, expected_sha):
    if not path.is_file() or sha(path) != expected_sha:
        raise ValueError(f'Missing file or SHA-256 mismatch: {path.name}')
    return path


def package_file(data, name):
    path = data / name
    if path.is_symlink():
        raise ValueError(f'Expected a regular package file: {name}')
    return path


def evidence_file(base, ref, used_paths):
    require_keys(ref, ('path', 'sha256'), 'evidence reference')
    name = ref['path']
    if not isinstance(name, str) or '\\' in name:
        raise ValueError('Expected a relative evidence JSON path')
    relative = PurePosixPath(name)
    if (relative.is_absolute() or '..' in relative.parts or relative.suffix != '.json'
            or relative.as_posix() != name):
        raise ValueError(f'Invalid evidence path: {name}')
    path = (base / name).resolve()
    if not path.is_relative_to(base) or path in used_paths:
        raise ValueError(f'Conflicting evidence path: {name}')
    used_paths.add(path)
    return pinned_file(path, ref['sha256'])


def prepare(data, contract_path, *, strict):
    contract = read_json(contract_path)
    require_keys(contract, {'schema', 'dictionary', 'source_dump_sha256', 'campaigns', *POLICY_FILES},
                 'multi-campaign rights contract')
    if contract['schema'] != SCHEMA:
        raise ValueError('Invalid multi-campaign rights contract schema')
    dump_sha = contract['source_dump_sha256']
    if not isinstance(dump_sha, str) or not re.fullmatch('[0-9a-f]{64}', dump_sha):
        raise ValueError('Expected source dump SHA-256')
    require_keys(contract['dictionary'], DICTIONARY_FILES, 'dictionary inputs')
    for name in DICTIONARY_FILES:
        pinned_file(package_file(data, name), contract['dictionary'][name])
    for key, path in POLICY_FILES.items():
        pinned_file(path, contract[key])
    require_keys(contract['campaigns'], BASE_CAMPAIGN_FILES, 'campaign descriptors')
    words_path = data / 'words.txt'
    dictionary = dict(words=len(words_path.read_text(encoding='utf-8').splitlines()),
                      sha256_words_txt=contract['dictionary']['words.txt'],
                      source=dict(sha256_input=dump_sha, license='CC-BY-SA-4.0'))
    projection = {key: value for key, value in contract.items() if key != 'campaigns'}
    projection['campaigns'] = {}
    base = contract_path.resolve().parent
    used_paths = {(data / name).resolve() for name in (*DICTIONARY_FILES, 'manifest.json')}
    used_paths.update((data / name).resolve() for names in BASE_CAMPAIGN_FILES.values() for name in names)
    used_paths.add(contract_path.resolve())
    prepared = {}
    for campaign_id, (campaign_name, asset_name) in BASE_CAMPAIGN_FILES.items():
        descriptor = contract['campaigns'][campaign_id]
        fields = {'profile', 'campaign_sha256', 'candidate', 'index', 't4_keys'}
        rights_fields = {'approval', 'audit'}
        if not strict and isinstance(descriptor, dict) and not rights_fields.intersection(descriptor):
            rights_fields = set()
        require_keys(descriptor, fields | rights_fields, f'{campaign_id} descriptor')
        profile = descriptor['profile']
        if profile != f'{campaign_id}-all-stars-v1':
            raise ValueError(f'Unexpected profile for {campaign_id}')
        campaign_path = pinned_file(package_file(data, campaign_name), descriptor['campaign_sha256'])
        paths = {key: evidence_file(base, descriptor[key], used_paths) for key in ('candidate', 'index')}
        if strict:
            paths.update({key: evidence_file(base, descriptor[key], used_paths) for key in ('approval', 'audit')})
        campaign = read_json(campaign_path)
        source = dict(profile=profile, sha256=descriptor['campaign_sha256'], levels=len(campaign['levels']),
                      max_stars=sum(len(level['tasks']) for level in campaign['levels']))
        try:
            candidate, index, _, _ = validate_inputs(
                data, paths['candidate'], paths['index'], dict(dictionary, campaign_source=source),
                strict=True, campaign_path=campaign_path)
            if not isinstance(index['source_database_sha256'], str) or not re.fullmatch(
                    '[0-9a-f]{64}', index['source_database_sha256']):
                raise ValueError('Expected source database SHA-256')
            screening = index['screening']
            require_keys(screening, ('old_rows_checked', 'threshold', 'suspicious_matches'), 'screening')
            if (type(screening['old_rows_checked']) is not int or screening['old_rows_checked'] <= 0
                    or screening['threshold'] != SCREENING_THRESHOLD
                    or not exact(screening['suspicious_matches'], [])):
                raise ValueError('Expected complete screening without suspicious matches')
            payload = riddle_payload(candidate, campaign, descriptor['t4_keys'])
        except (ValueError, KeyError, TypeError, AttributeError) as error:
            raise ValueError(f'{campaign_id}: {error}') from error
        projection['campaigns'][campaign_id] = {key: descriptor[key] for key in fields}
        runtime_bytes = encoded(payload)
        prepared[campaign_id] = dict(
            campaign_path=campaign_path, paths=paths, source_database_sha256=index['source_database_sha256'],
            payload=runtime_bytes,
            metadata=dict(profile=profile, campaign_sha256=source['sha256'],
                          dictionary_words_sha256=dictionary['sha256_words_txt'],
                          candidate_sha256=descriptor['candidate']['sha256'],
                          category_index_sha256=descriptor['index']['sha256'],
                          coverage=coverage(candidate, campaign), tasks=len(t4_tasks(campaign)),
                          path=asset_name, count=len(payload['riddles']),
                          sha256=hashlib.sha256(runtime_bytes).hexdigest()))
    return hashlib.sha256(encoded(projection)).hexdigest(), contract, prepared


def preview(data, contract_path):
    """Validate draft bytes and report coverage without writing a runtime asset."""
    digest, _, prepared = prepare(data, contract_path, strict=False)
    return dict(schema=SCHEMA, payload_inputs_sha256=digest, publication_status='draft-not-for-public-release',
                installable=False, campaigns={
                    key: {'coverage': row['metadata']['coverage'], 'tasks': row['metadata']['tasks']}
                    for key, row in prepared.items()})


def approved_assets(data, contract_path):
    """Return canonical asset bytes and their rights metadata after exact human evidence checks."""
    digest, contract, prepared = prepare(data, contract_path, strict=True)
    assets, campaigns = {}, {}
    for campaign_id, row in prepared.items():
        descriptor = contract['campaigns'][campaign_id]
        paths, metadata = row['paths'], row['metadata']
        bindings = dict(campaign_id=campaign_id, payload_inputs_sha256=digest,
                        dictionary_words_sha256=metadata['dictionary_words_sha256'],
                        category_index_sha256=metadata['category_index_sha256'])
        try:
            decision = owner_decision(paths['candidate'], row['campaign_path'],
                                      approval_path=paths['approval'], candidate_name=descriptor['candidate']['path'],
                                      bindings=bindings)
            rights = publication_fields(paths['candidate'], row['campaign_path'], decision, audit_path=paths['audit'],
                                        bindings=bindings, database_sha=row['source_database_sha256'])
            if (rights['publication_status'] != 'approved'
                    or rights['rights_review']['approval_sha256'] != descriptor['approval']['sha256']
                    or rights['audit']['report_sha256'] != descriptor['audit']['sha256']):
                raise ValueError('Owner approval and full human audit are required; no waiver')
        except ValueError as error:
            raise ValueError(f'{campaign_id}: {error}') from error
        campaigns[campaign_id] = installed_metadata(dict(metadata, **rights))
        assets[metadata['path']] = row['payload']
    evidence = dict(schema=SCHEMA, payload_inputs_sha256=digest, source_contract_sha256=sha(contract_path),
                    publication_status='approved', campaigns=campaigns)
    return assets, evidence


def verify(data, contract_path):
    """Check all staged T4 assets and the final manifest's rights evidence."""
    assets, evidence = approved_assets(data, contract_path)
    actual = {path.name for path in data.glob('owned_riddles*.json')}
    if actual != set(assets):
        raise ValueError(f'Unexpected riddle asset set: missing {sorted(set(assets) - actual)}, '
                         f'extra {sorted(actual - set(assets))}')
    for name, payload in assets.items():
        if package_file(data, name).read_bytes() != payload:
            raise ValueError(f'{name}: riddles differ from exact deterministic approved subset')
    manifest = read_json(package_file(data, 'manifest.json'))
    words = data / 'words.txt'
    contract = read_json(contract_path)
    if ('definitions' in manifest or 'owned_riddles' in manifest
            or not exact(manifest.get('owned_hints'), evidence)
            or manifest.get('sha256_words_txt') != sha(words)
            or not exact(manifest.get('words'), len(words.read_text(encoding='utf-8').splitlines()))
            or manifest['source']['sha256_input'] != contract['source_dump_sha256']
            or manifest['source']['license'] != 'CC-BY-SA-4.0'):
        raise ValueError('Multi-campaign manifest differs from verified owned-hints evidence')
    return evidence

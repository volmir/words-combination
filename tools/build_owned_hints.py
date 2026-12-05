#!/usr/bin/env python3
"""Deterministic offline runtime subset of the owner's approved CC0 texts."""
import argparse
from collections import Counter
import json
import hashlib
import re
from pathlib import Path
import shutil
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
sys.path.insert(0, str(ROOT))
from tools.check_text_storage import check as check_text_storage
from tools.owned_hints import validate, sha, targets
from tools.owned_hints_rights import owner_decision, publication_fields, exact, read_json
from build_game_data import publish
from campaign_profiles import ALL_STARS_PROFILE, EXPLICIT_LEVEL_COUNTS, get as campaign_profile
from game_data_providers import atomic_json

INDEX = ROOT / 'tools/owned_hint_index.json'
CANDIDATE = ROOT / 'docs/owned_hints.json'
CONTRACT = ROOT / 'tools/owned_riddles_contract.json'
HISTORICAL_PROFILE = 'short15-release-v1'
HISTORICAL_CAMPAIGN_SHA = '995e8c8d454dfe1c50a7c68b8c6d3308716263d41183e4bf6b06fd73990451e4'
STRICT_CONTRACT = ROOT / 'docs/dictionary_campaign_review/INT-02-source-contract.json'
ASSET = 'owned_riddles.json'


def coverage(candidate, campaign):
    expected = targets(campaign)
    entries = candidate['entries']
    if len(entries) != len(expected) or not exact({e['word']: e['roles'] for e in entries}, expected):
        raise ValueError('Missing, extra, duplicate or incorrect semantic roles')
    roles = Counter(role['type'] for bindings in expected.values() for role in bindings)
    return dict(unique_targets=len(expected), assignments=sum(roles.values()),
                **{kind: roles[kind] for kind in ('T3', 'T4', 'T6')})


def t4_tasks(campaign):
    return [task for level in campaign['levels'] for task in level['tasks'] if task['type'] == 'T4']


def production_contract(contract_path):
    if contract_path is not None and contract_path.resolve() != STRICT_CONTRACT:
        raise ValueError('Production data requires the configured owned-riddles contract')
    return STRICT_CONTRACT


def source_contract(manifest, contract_path, profile):
    actual = manifest.get('campaign_source', {}).get('profile')
    if actual not in {HISTORICAL_PROFILE, ALL_STARS_PROFILE, *EXPLICIT_LEVEL_COUNTS} or (
            profile is not None and actual != profile):
        raise ValueError('Unexpected campaign profile for owned riddles')
    if actual == HISTORICAL_PROFILE:
        if contract_path is not None:
            raise ValueError('An explicit source contract requires the all-stars profile')
        return read_json(CONTRACT), None
    if actual in EXPLICIT_LEVEL_COUNTS and contract_path is None:
        raise ValueError('Explicit profile requires its own approved source contract')
    path = (contract_path or STRICT_CONTRACT).resolve()
    contract = read_json(path)
    if (not isinstance(contract, dict) or contract.get('schema') != 'owned-riddles-source-contract-v2'
            or set(contract) != {
            'schema', 'candidate_path', 'index_path', 'approval_path', 'audit_path',
            'candidate_sha256', 'index_sha256', 'approval_sha256', 'audit_sha256',
            'campaign_sha256', 't4_keys'}):
        raise ValueError('Invalid all-stars source contract')
    return contract, path.parent


def strict_sources(contract, base, contract_path):
    approved_path = (base / contract['candidate_path']).resolve()
    candidate_name = approved_path.relative_to(ROOT).as_posix() if approved_path.is_relative_to(ROOT) else contract['candidate_path']
    if (contract_path or STRICT_CONTRACT).resolve() == STRICT_CONTRACT:
        # The approval keeps the original staging name. Release reads exact
        # tracked copies so checking the act does not require the staging tree.
        archive = base / 'int-02-sources'
        return archive / approved_path.name, archive / Path(contract['index_path']).name, candidate_name
    return approved_path, base / contract['index_path'], candidate_name


def dictionary_matches_index(index_sha, words, manifest):
    """Keep the approved index immutable across exact owner-approved deltas.

    Reconstruct the exact original dictionary bytes and verify their approved
    hash. Only the six DICT-03B additions are reversible here; any other addition,
    undeclared deletion or changed provenance still fails.
    Target presence is checked separately for every indexed and assigned word.
    """
    current = hashlib.sha256(("\n".join(sorted(words)) + "\n").encode('utf-8')).hexdigest()
    if current == index_sha:
        return True
    delta = manifest.get('selection', {}).get('independent_words')
    if delta is not None:
        # This fixed list is the owner's DICT-03B decision, not arbitrary manifest input.
        approved = {'дедушка', 'грядка', 'книжка', 'дочка', 'полка', 'головка'}
        added = delta.get('added') if isinstance(delta, dict) else None
        if (not isinstance(added, list) or any(not isinstance(w, str) for w in added)
                or len(added) != len(approved) or set(added) != approved or not approved <= words
                or delta.get('task') != 'DICT-03B' or delta.get('reason') != 'owner-confirmed-independent'):
            return False
        words = words - approved
    removed = manifest.get('selection', {}).get('word_cleanup', {}).get('excluded', [])
    if (not isinstance(removed, list) or not removed or
            any(not isinstance(w, str) or not re.fullmatch(r'[а-я]{3,30}', w) for w in removed) or
            len(removed) != len(set(removed)) or set(removed) & words):
        return False
    original = "\n".join(sorted(words | set(removed))) + "\n"
    return hashlib.sha256(original.encode('utf-8')).hexdigest() == index_sha


def inputs(data, candidate_path=None, index_path=None, *, contract_path=None):
    manifest = read_json(data / 'manifest.json')
    contract, base = source_contract(manifest, contract_path, None)
    if base is not None:
        if candidate_path is not None or index_path is not None:
            raise ValueError('All-stars source paths must come from the contract')
        candidate_path, index_path, _ = strict_sources(contract, base, contract_path)
    return validate_inputs(data, candidate_path or CANDIDATE, index_path or INDEX, manifest, base is not None)


def validate_inputs(data, candidate_path, index_path, manifest, strict, *, campaign_path=None):
    multi_campaign = campaign_path is not None
    campaign_path = campaign_path or data / 'campaign.json'
    campaign = read_json(campaign_path)
    campaign_sha = sha(campaign_path)
    source = manifest['campaign_source']
    explicit = source['profile'] in EXPLICIT_LEVEL_COUNTS
    if strict:
        if explicit:
            from validate_campaign import validate_explicit_structure
            validate_explicit_structure(campaign, campaign_profile(source['profile']))
        else:
            from tools.install_short15_package import verify_campaign
            verify_campaign(campaign, profile=ALL_STARS_PROFILE)
        levels = campaign['levels']
        if not exact(source.get('levels'), len(levels)) or not exact(
                source.get('max_stars'), sum(len(level['tasks']) for level in levels)):
            raise ValueError('Campaign levels or stars differ from manifest')
    elif campaign_sha != HISTORICAL_CAMPAIGN_SHA:
        raise ValueError('Historical profile requires the pinned installed campaign')
    candidate = read_json(candidate_path)
    index = read_json(index_path)
    words_file = data / 'words.txt'
    word_rows = words_file.read_text(encoding='utf-8').splitlines()
    words = set(word_rows)
    words_sha = sha(words_file)
    if set(index) != {'schema', 'words_sha256', 'source_database_sha256', 'source_dump_sha256',
                      'license', 'source', 'candidate_sha256', 'screening', 'word_metadata'}:
        raise ValueError('Unexpected lexical index fields; no hidden prose permitted')
    if (manifest.get('sha256_words_txt') != words_sha or not exact(manifest.get('words'), len(words)) or
            word_rows != sorted(words) or (strict and any(
                not re.fullmatch(r'[а-я]{2,30}' if explicit else r'[а-я]{3,30}', w) for w in words)) or
            source.get('sha256') != campaign_sha or
            index['schema'] != 'owned-hint-category-index-v1' or index['license'] != 'CC-BY-SA-4.0' or
            not (index['words_sha256'] == words_sha if strict else
                 dictionary_matches_index(index['words_sha256'], words, manifest)) or
            index['source_dump_sha256'] != manifest['source']['sha256_input'] or
            index['candidate_sha256'] != sha(candidate_path) or index['screening']['suspicious_matches']):
        raise ValueError('Stale/invalid lexical index or candidate screening')
    index_words = words if strict else words | set(
        manifest.get('selection', {}).get('word_cleanup', {}).get('excluded', []))
    compact = index['word_metadata']
    taxonomy = json.loads((ROOT / 'tools/categories.json').read_text())
    category_source = (r'(?:sense\.categories:[а-я]+|leading_label:[а-я]+|gloss_head:[a-z_]+|'
                       r'unknown:[a-z_]+|ai:[a-z0-9_:/\.\-#]+|owner:SHORT15-05:2026-11-16)'
                       r'(?:;(?:sense\.categories:[а-я]+|leading_label:[а-я]+|gloss_head:[a-z_]+))*')
    if multi_campaign:
        category_source += r'|editorial:[a-z0-9][a-z0-9_-]*'
    for word, info in compact.items():
        if (word not in index_words or set(info) != {'category', 'category_source', 'forms', 'related'} or
                info['category'] not in taxonomy or
                not re.fullmatch(category_source, info['category_source']) or
                not all(isinstance(v, str) and v == v.lower().replace('ё', 'е') and v.isalpha()
                        for v in info['forms'] + info['related']) or
                (info['category'] != 'other' and info['category_source'].startswith('unknown:'))):
            raise ValueError('Invalid category/lexical metadata: ' + word)
    metadata = {word: compact.get(word, dict(category='other', category_source='unknown:no_thematic_evidence',
                                            forms=[], related=[])) for word in sorted(words)}
    roles = validate(candidate, campaign, campaign_sha, words, metadata)
    if strict and any(sum(role['type'] in ('T3', 'T4') for role in bindings) > 1 for bindings in roles.values()):
        raise ValueError('Assigned T3/T4 target repeats')
    categories = set()
    for level in campaign['levels']:
        for task in level['tasks']:
            if task['type'] == 'T6':
                if task['category'] in categories:
                    raise ValueError('T6 category repeats')
                categories.add(task['category'])
                pool = {w for w in words if w != level['word'] and not (Counter(w) - Counter(level['word']))
                        and metadata[w]['category'] == task['category']
                        and w not in level.get('excludedHintTargets', ())}
                if explicit:
                    from validate_campaign import BANNED, MIN_HINT_TARGET_LENGTH
                    pool = {w for w in pool - BANNED if len(w) >= MIN_HINT_TARGET_LENGTH}
                if pool != set(task['words']):
                    raise ValueError('T6 pool differs from full category')
    return candidate, index, metadata, manifest


def approved_inputs(data, candidate_path=None, index_path=None, *, contract_path=None, profile=None):
    manifest = read_json(data / 'manifest.json')
    contract, base = source_contract(manifest, contract_path, profile)
    if base is None:
        if contract['schema'] != 'owned-riddles-source-contract-v1':
            raise ValueError('Invalid historical source contract')
        candidate_path, index_path = candidate_path or CANDIDATE, index_path or INDEX
    else:
        if candidate_path is not None or index_path is not None:
            raise ValueError('All-stars source paths must come from the contract')
        candidate_path, index_path, candidate_name = strict_sources(contract, base, contract_path)
    campaign_path = data / 'campaign.json'
    if (sha(candidate_path) != contract['candidate_sha256'] or sha(index_path) != contract['index_sha256'] or
            sha(campaign_path) != (contract['campaign_sha256'] if base is not None else HISTORICAL_CAMPAIGN_SHA)):
        raise ValueError('Authored source, index or campaign differ from approved contract')
    candidate, index, _, _ = validate_inputs(data, candidate_path, index_path, manifest, base is not None)
    if base is None:
        decision = owner_decision(candidate_path, campaign_path)
        rights = publication_fields(candidate_path, campaign_path, decision)
    else:
        bindings = dict(dictionary_words_sha256=index['words_sha256'], category_index_sha256=sha(index_path))
        decision = owner_decision(candidate_path, campaign_path, approval_path=base / contract['approval_path'],
                                  candidate_name=candidate_name, bindings=bindings)
        rights = publication_fields(candidate_path, campaign_path, decision, audit_path=base / contract['audit_path'],
                                    bindings=bindings, database_sha=index['source_database_sha256'])
    if (rights['publication_status'] != 'approved' or
            rights['rights_review']['approval_sha256'] != contract['approval_sha256'] or
            rights['audit']['report_sha256'] != contract['audit_sha256']):
        raise ValueError('Owner approval and full human audit are required; no waiver')
    campaign = read_json(campaign_path)
    payload = riddle_payload(candidate, campaign, contract['t4_keys'])
    hashes = dict(candidate_sha256=contract['candidate_sha256'], category_index_sha256=contract['index_sha256'])
    block = dict(schema='owned-riddles', version=1, sha256=hashlib.sha256(encoded(payload)).hexdigest(),
                 count=len(payload['riddles']), tasks=len(t4_tasks(campaign)), license='CC0-1.0',
                 provenance='newly-authored-for-game',
                 campaign_sha256=sha(campaign_path), dictionary_words_sha256=sha(data / 'words.txt'), **hashes, **rights)
    if base is not None:
        block['coverage'] = coverage(candidate, campaign)
        if manifest['campaign_source'].get('validation_report_sha256'):
            block = installed_metadata(block)
    return payload, manifest, block


def riddle_payload(candidate, campaign, expected_keys):
    keys = {word for task in t4_tasks(campaign) for word in task['targets']}
    if not exact(sorted(keys), expected_keys):
        raise ValueError('T4 targets differ from the approved contract')
    return dict(schema='owned-riddles', version=1, license='CC0-1.0',
                riddles={e['word']: e['hint'] for e in candidate['entries'] if e['word'] in keys})


def installed_metadata(block):
    """Keep the reference to the exact named audit in public package metadata."""
    return dict(block, audit={key: value for key, value in block['audit'].items() if key != 'reviewer'})


def encoded(payload):
    return (json.dumps(payload, ensure_ascii=False, sort_keys=True, separators=(',', ':')) + '\n').encode('utf-8')


def generate(data, output, candidate_path=None, index_path=None, *, contract_path=None):
    payload, _, _ = approved_inputs(data, candidate_path, index_path, contract_path=contract_path)
    output.write_bytes(encoded(payload))
    return payload


def verify(data, candidate_path=None, index_path=None, *, contract_path=None, profile=None):
    payload, manifest, block = approved_inputs(data, candidate_path, index_path,
                                               contract_path=contract_path, profile=profile)
    output = data / ASSET
    if not output.is_file():
        raise ValueError('Missing required owned_riddles.json')
    if output.read_bytes() != encoded(payload):
        raise ValueError('Riddles differ from exact deterministic approved subset')
    if 'definitions' in manifest or not exact(manifest.get('owned_riddles'), block):
        raise ValueError('Riddles manifest differs from verified evidence/state')
    return dict(own=block['count'], wiktionary=0, t4=block['count'], tasks=block['tasks'],
                sha256=block['sha256'], publication_status='approved')


def install(data, candidate_path=None, index_path=None, *, contract_path=None, profile=None):
    payload, manifest, block = approved_inputs(data, candidate_path, index_path,
                                               contract_path=contract_path, profile=profile)
    with tempfile.TemporaryDirectory() as temp:
        staging = Path(temp)
        (staging / ASSET).write_bytes(encoded(payload))
        manifest.pop('definitions', None)
        manifest['owned_riddles'] = block
        for name in ('words.txt', 'campaign.json'):
            shutil.copyfile(data / name, staging / name)
        atomic_json(staging / 'manifest.json', manifest)
        verify(staging, candidate_path, index_path, contract_path=contract_path, profile=profile)
        publish(staging, data, (ASSET, 'manifest.json'), owned_hints_contract=contract_path)
    return verify(data, candidate_path, index_path, contract_path=contract_path, profile=profile)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--data', type=Path, default=ROOT / 'data')
    parser.add_argument('--check', action='store_true')
    parser.add_argument('--profile', choices=(HISTORICAL_PROFILE, ALL_STARS_PROFILE))
    parser.add_argument('--owned-hints-contract', type=Path, help='Trusted all-stars evidence contract for staging')
    parser.add_argument('--multi-contract', type=Path, help='Three-campaign evidence contract for staging')
    parser.add_argument('--preview', action='store_true', help='Validate multi-campaign authoring inputs without emitting assets')
    args = parser.parse_args()
    try:
        if args.multi_contract is not None:
            if (args.data.resolve() == ROOT / 'data' or args.profile or args.owned_hints_contract
                    or args.check == args.preview):
                parser.error('--multi-contract requires staging --data and exactly one of --check or --preview')
            from tools.multi_campaign_owned_hints import preview, verify as verify_multi
            check_text_storage(ROOT)
            operation = preview if args.preview else verify_multi
            print(json.dumps(operation(args.data, args.multi_contract), ensure_ascii=False))
            return
        if args.preview:
            parser.error('--preview requires --multi-contract')
        from tools import multi_campaign_package as package
        manifest = read_json(args.data / 'manifest.json')
        if package.is_multi(args.data, manifest):
            if not args.check:
                raise ValueError('Three-campaign assets can only be installed as one verified package')
            check_text_storage(ROOT)
            verified = package.verify(args.data, args.owned_hints_contract,
                                      production=args.data.resolve() == ROOT / 'data')
            if args.profile not in (None, verified['campaigns'][package.IDS.index('normal15')]['profile']):
                raise ValueError('Profile differs from verified Normal campaign')
            print(json.dumps(verified['owned_hints'], ensure_ascii=False))
            return
        if args.data.resolve() == ROOT / 'data':
            if args.profile not in (None, ALL_STARS_PROFILE):
                raise ValueError('Production data requires the all-stars profile')
            args.profile = ALL_STARS_PROFILE
            args.owned_hints_contract = production_contract(args.owned_hints_contract)
        check_text_storage(ROOT)
        operation = verify if args.check else install
        print(json.dumps(operation(args.data, contract_path=args.owned_hints_contract, profile=args.profile),
                         ensure_ascii=False))
    except (ValueError, OSError, KeyError, TypeError, AttributeError) as error:
        parser.exit(2, str(error) + '\n')


if __name__ == '__main__':
    main()

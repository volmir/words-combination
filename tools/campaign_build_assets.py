#!/usr/bin/env python3
"""Generate Gradle's catalog and asset inventory from an approved package."""
import argparse
import hashlib
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from tools import multi_campaign_package as package
from tools.build_owned_hints import ALL_STARS_PROFILE, encoded, production_contract
from tools.check_text_storage import check as check_text_storage
from tools.install_short15_package import ARTIFACTS, verify_installed
from tools.owned_hints import sha

CATALOG = 'campaign_catalog.json'
SHARED_ASSETS = ('words.txt', 'word_sources.jsonl.gz', 'word_familiarity.txt', 'levels.json')
LEGAL_ASSETS = ('THIRD_PARTY_NOTICES.txt', 'Apache-2.0.txt', 'CC-BY-SA-4.0.txt',
                'LIBRARY_NOTICES.txt', 'RUNTIME_LIBRARIES.json')


def campaign_assets(catalog):
    return {entry[kind]['path']: entry[kind]['sha256']
            for entry in catalog['campaigns'] for kind in ('campaign', 'riddles')}


def legal_assets(root):
    return {**{name: root / 'legal' / name for name in LEGAL_ASSETS}, 'LICENSE': root / 'LICENSE'}


def verified_inventory(data, contract_path=None):
    manifest = package.read_json(package.regular(data, 'manifest.json'))
    if package.is_multi(data, manifest):
        manifest = verify_installed(data, manifest, contract_path=contract_path)
    else:
        present = {path.name for path in data.iterdir()}
        if mismatch := present.symmetric_difference(ARTIFACTS):
            raise ValueError(f'Unexpected single package file set: {sorted(mismatch)}')
        if data.resolve() == ROOT / 'data':
            contract_path = production_contract(contract_path)
            if manifest['campaign_source']['profile'] != ALL_STARS_PROFILE:
                raise ValueError('Production requires the installed all-stars profile')
        manifest = verify_installed(data, manifest, contract_path=contract_path)
        words = package.regular(data, 'words.txt').read_text(encoding='utf-8').splitlines()
        source = manifest['campaign_source']
        campaign = package.read_json(package.regular(data, 'campaign.json'))
        levels = campaign['levels']
        if (manifest['schema'] != 'dictionary-provenance-v1'
                or manifest['source']['license'] != 'CC-BY-SA-4.0'
                or manifest['levels_source']['license'] != 'MIT'
                or not package.exact(manifest['words'], len(words))
                or not package.exact(source['levels'], len(levels))
                or not package.exact(source['max_stars'], sum(len(level['tasks']) for level in levels))):
            raise ValueError('Dictionary or campaign metadata differs from the verified single package')
        package.verify_word_sources(data, words)

    catalog = package.runtime_catalog(manifest)
    catalog_bytes = encoded(catalog)
    hashes = campaign_assets(catalog)
    hashes.update({name: manifest[package.CHECKS[name]] for name in SHARED_ASSETS
                   if name in package.CHECKS})
    hashes['word_familiarity.txt'] = manifest['word_familiarity']['sha256']
    for name in hashes:
        package.verify_reference(data, dict(path=name, sha256=hashes[name]), name)
    hashes.update({name: sha(path) for name, path in legal_assets(ROOT).items()})
    hashes[CATALOG] = hashlib.sha256(catalog_bytes).hexdigest()
    return catalog_bytes, hashes


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--data', required=True, type=Path)
    parser.add_argument('--owned-hints-contract', type=Path)
    parser.add_argument('--output', required=True, type=Path)
    args = parser.parse_args()
    try:
        check_text_storage(ROOT)
        catalog, hashes = verified_inventory(args.data, args.owned_hints_contract)
        args.output.mkdir(parents=True, exist_ok=True)
        (args.output / CATALOG).write_bytes(catalog)
        (args.output / 'asset-sha256.json').write_bytes(encoded(hashes))
    except (ValueError, OSError, KeyError, TypeError, AttributeError) as error:
        parser.exit(2, str(error) + '\n')


if __name__ == '__main__':
    main()

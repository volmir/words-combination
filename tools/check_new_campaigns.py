#!/usr/bin/env python3
"""Read-only integrity checks for the new-campaign review and BAL-P02 baseline."""
import argparse
from contextlib import nullcontext
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
import sys

from lexical_json import unique
from validate_campaign import file_hash

ROOT = Path(__file__).resolve().parents[1]
REVIEW_DIR = PurePosixPath('docs/new_campaigns')
PHASES = ('preliminary', 'final')
REVIEW_FILES = {str(REVIEW_DIR / name) for phase in PHASES
                for name in (f'{phase}_manifest.json', f'approval_{phase}.json')}
PACKAGE_INDEXES = {'data/SHA256SUMS', 'data/manifest.json', 'data/payload_manifest.json'}


def read_json(path):
    return json.loads(path.read_bytes(), object_pairs_hook=unique)


def repository_file(root, name):
    """Read only regular files at canonical, repository-relative paths."""
    if not isinstance(name, str) or not name or '\\' in name or any(ord(c) < 32 for c in name):
        raise ValueError(f'Некорректный путь: {name!r}')
    relative = PurePosixPath(name)
    if relative.is_absolute() or '..' in relative.parts or name == '.' or relative.as_posix() != name:
        raise ValueError(f'Некорректный относительный путь: {name}')
    path = root / relative
    if path.resolve() != path or not path.is_file():
        raise ValueError(f'Требуется обычный файл в репозитории: {name}')
    return path


def verify_hash(root, name, expected):
    if not isinstance(expected, str) or re.fullmatch(r'[0-9a-f]{64}', expected) is None:
        raise ValueError(f'Некорректный SHA-256: {name}')
    if file_hash(repository_file(root, name)) != expected:
        raise ValueError(f'SHA-256 изменился: {name}')


def check_baseline(root):
    from tools.dictionary_additions import DICTIONARY_FILES, baseline_dictionary

    snapshot = root / REVIEW_DIR / 'NC-01-data.sha256'
    expected_sources = read_json(root / REVIEW_DIR / 'NC-02-sources.json')
    manifest = read_json(root / 'data/manifest.json')
    actual_sources = {
        'kaikki': manifest['source']['sha256_input'],
        'frequency_words': manifest['word_familiarity']['frequency_source']['sha256'],
    }
    if actual_sources != expected_sources:
        raise ValueError('Изменились SHA-256 первичных словарных источников')
    with baseline_dictionary(root / 'data', manifest) as original:
        for line in snapshot.read_text(encoding='utf-8').splitlines():
            expected, name = line.split('  ', 1)
            if name in PACKAGE_INDEXES:
                continue
            if name.startswith('data/') and name.removeprefix('data/') in DICTIONARY_FILES:
                verify_hash(original, name.removeprefix('data/'), expected)
            else:
                verify_hash(root, name, expected)


def check_inventory(phase, paths):
    if not all(isinstance(name, str) for name in paths) or paths != sorted(set(paths)):
        raise ValueError('Пути манифеста должны быть уникальны и отсортированы')
    if REVIEW_FILES.intersection(paths):
        raise ValueError('Манифест не может включать манифесты этапов и файлы согласования')
    report = str(REVIEW_DIR / f'{phase.upper()}.md')
    if report not in paths or len(paths) < 2:
        raise ValueError(f'Манифест должен включать {report} и машинные артефакты')


def build_manifest(root, phase, paths):
    ordered = sorted(paths)
    check_inventory(phase, ordered)
    return {
        'phase': phase,
        'files': [{'path': name, 'sha256': file_hash(repository_file(root, name))}
                  for name in ordered],
    }


def check_approval(root, phase, *, data=None):
    manifest_path = repository_file(root, str(REVIEW_DIR / f'{phase}_manifest.json'))
    manifest_bytes = manifest_path.read_bytes()
    manifest = json.loads(manifest_bytes, object_pairs_hook=unique)
    if not isinstance(manifest, dict) or set(manifest) != {'phase', 'files'} or manifest['phase'] != phase:
        raise ValueError('Манифест относится к другому этапу или имеет неверный формат')
    files = manifest['files']
    if not isinstance(files, list) or not all(isinstance(row, dict) and set(row) == {'path', 'sha256'}
                                              for row in files):
        raise ValueError('Ожидался массив файлов с полями path и sha256')
    check_inventory(phase, [row['path'] for row in files])
    data_manifest = root / 'data/manifest.json'
    if data is None and data_manifest.is_file() and any(row['path'].startswith('data/') for row in files):
        from tools.dictionary_additions import approved_baseline

        review_data = approved_baseline(data_manifest.parent, read_json(data_manifest))
    else:
        review_data = nullcontext(data.resolve() if data is not None else None)
    with review_data as original:
        for row in files:
            path = row['path']
            if original is not None and path.startswith('data/'):
                verify_hash(original, path.removeprefix('data/'), row['sha256'])
            else:
                verify_hash(root, path, row['sha256'])
    approval = read_json(repository_file(root, str(REVIEW_DIR / f'approval_{phase}.json')))
    manifest_sha256 = hashlib.sha256(manifest_bytes).hexdigest()
    if (not isinstance(approval, dict) or approval.get('decision') != 'approved'
            or approval.get('phase') != phase or approval.get('manifest_sha256') != manifest_sha256
            or any(not isinstance(approval.get(key), str) or not approval[key].strip()
                   for key in ('reviewer', 'date'))):
        raise ValueError(f'Некорректное согласование этапа {phase} для манифеста {manifest_sha256}')
    return manifest_sha256


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_mutually_exclusive_group(required=True)
    modes.add_argument('--approval', choices=PHASES, help='verify the manifest and owner decision')
    modes.add_argument('--manifest', choices=PHASES, help='print a manifest for the listed input paths')
    modes.add_argument('--baseline', action='store_true', help='verify unchanged BAL-P02 files and sources')
    parser.add_argument('paths', nargs='*', help='repository-relative paths for --manifest')
    args = parser.parse_args()
    if args.paths and not args.manifest:
        parser.error('paths require --manifest')
    try:
        if args.approval:
            digest = check_approval(ROOT, args.approval)
            print(f'PASS {args.approval} {digest}')
        elif args.baseline:
            check_baseline(ROOT)
            print('PASS BAL-P02 baseline')
        else:
            print(json.dumps(build_manifest(ROOT, args.manifest, args.paths), ensure_ascii=False, indent=2))
    except (OSError, ValueError, KeyError) as error:
        print(f'FAIL {error}', file=sys.stderr)
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())

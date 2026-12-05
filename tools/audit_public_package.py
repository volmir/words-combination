#!/usr/bin/env python3
"""LCH-04 mechanical evidence, never a legal/publication PASS.

Checks every APK asset against its source, every runtime JSON byte against a fresh
approved-only build, all provenance rows, runtime version markers and ZIP members.
Produces hashes rather than copying dictionary prose into reports.
"""
import argparse
import gzip
import hashlib
import io
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import zipfile
import zlib

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from tools import lexical_json
from tools.build_owned_hints import verify, inputs, coverage, encoded
from tools import multi_campaign_package as multi
from tools.build_library_notices import generate
from tools.owned_hints import tokens


# ART profile containers written by AGP. These are the only build-generated
# assets allowed in release APKs, never in debug APKs. Format headers and the
# compressed payload layout come from AndroidX ProfileTranscoder.
ART_PROFILE_FORMATS = {
    'assets/dexopt/baseline.prof': {b'pro\x00010\x00': 1},
    'assets/dexopt/baseline.profm': {b'prm\x00001\x00': 1, b'prm\x00002\x00': 2},
}
MAX_ART_PROFILE_SIZE = 1_500_000


def check_art_profile(name, raw):
    """Validate a narrowly allowlisted, compressed Android ART profile."""
    prefix_size = 8  # four magic bytes followed by four format-version bytes
    count_size = ART_PROFILE_FORMATS[name].get(raw[:prefix_size])
    if count_size is None or not (prefix_size + count_size + 8 <= len(raw) <= MAX_ART_PROFILE_SIZE):
        raise ValueError('Invalid Android ART profile header/size: ' + name)
    offset = prefix_size + count_size
    inflated_size = int.from_bytes(raw[offset:offset + 4], 'little')
    compressed_size = int.from_bytes(raw[offset + 4:offset + 8], 'little')
    compressed = raw[offset + 8:]
    if inflated_size > MAX_ART_PROFILE_SIZE or compressed_size != len(compressed):
        raise ValueError('Invalid Android ART profile payload size: ' + name)
    try:
        decoder = zlib.decompressobj()
        inflated = decoder.decompress(compressed, MAX_ART_PROFILE_SIZE + 1)
    except zlib.error as exc:
        raise ValueError('Invalid Android ART profile compressed data: ' + name) from exc
    if (len(inflated) != inflated_size or not decoder.eof or
            decoder.unconsumed_tail or decoder.unused_data):
        raise ValueError('Invalid Android ART profile compressed data: ' + name)


def sha(raw):
    return hashlib.sha256(raw).hexdigest()


def version_markers(raw):
    result = {}
    with zipfile.ZipFile(io.BytesIO(raw)) as archive:
        for name in archive.namelist():
            if name.endswith('.version'):
                result[name] = archive.read(name).decode().strip()
            elif name.endswith('.jar'):
                result.update(version_markers(archive.read(name)))
    return result


def check_assets(archive, expected, profile='debug'):
    """Exact runtime assets; allow verified AGP ART profiles in release only."""
    if profile not in ('debug', 'release'):
        raise ValueError('Unknown APK build profile: ' + profile)
    asset_names = [name for name in archive.namelist()
                   if name.startswith('assets/') and not name.endswith('/')]
    actual = set(asset_names)
    if len(actual) != len(asset_names):
        raise ValueError('Duplicate APK asset entries are not allowed')
    expected = {'assets/' + name: raw for name, raw in expected.items()}
    # AGP transparently uncompresses .gz assets on some versions.
    compressed = 'assets/word_sources.jsonl.gz'
    if compressed in expected and compressed not in actual:
        expected['assets/word_sources.jsonl'] = gzip.decompress(expected.pop(compressed))
    allowed_art = set(ART_PROFILE_FORMATS) if profile == 'release' else set()
    unexpected = actual - set(expected) - allowed_art
    missing = set(expected) - actual
    if unexpected or missing:
        raise ValueError('Unexpected/missing APK assets: ' + repr(sorted(unexpected | missing)))
    for name, raw in expected.items():
        if archive.read(name) != raw:
            raise ValueError('APK/source mismatch: ' + name)
    for name in sorted((actual - set(expected)) & allowed_art):
        check_art_profile(name, archive.read(name))


def screen_legacy(root, apk, source_files, database, expected_sha, resource_strings):
    """Screen every public source/ZIP payload for shared >=5-word prose runs.

    This is additional screening, not proof of authorship or a detector of all
    possible foreign paraphrases. Never exports old text, only matching words.
    """
    if sha(database.read_bytes()) != expected_sha:
        raise ValueError('Comparison JSON hash mismatch')
    grams = {}
    document = lexical_json.read(database)
    rows = [(r['word'],r['text']) for r in document['definitions'] if r['origin']=='wiktionary']
    for word, text in rows:
        ts = tokens(text)
        for i in range(len(ts) - 4):
            grams.setdefault(tuple(ts[i:i + 5]), set()).add(word)
    hits = []
    scanned = 0

    def scan(name, raw):
        nonlocal scanned
        scanned += 1
        found = set()
        # Russian in DEX uses UTF-8; Android resource strings may use UTF-16LE.
        for encoding, content in [('utf-8', raw), ('utf-16le', raw[:len(raw)//2*2])]:
            ts = tokens(content.decode(encoding, errors='replace'))
            for i in range(len(ts) - 4):
                found.update(grams.get(tuple(ts[i:i + 5]), ()))
        if found:
            hits.append(dict(path=name, old_words=sorted(found)))

    for row in source_files:
        path = root / row['path']
        raw = path.read_bytes()
        if path.suffix == '.gz':
            raw = gzip.decompress(raw)
        scan(row['path'], raw)
        if path.suffix == '.json':
            # Also check escaped JSON strings after decoding.
            scan(row['path'] + '#decoded-json', json.dumps(json.loads(raw), ensure_ascii=False).encode())
    with zipfile.ZipFile(apk) as archive:
        for name in archive.namelist():
            if not name.endswith('/'):
                scan('APK:' + name, archive.read(name))
    if resource_strings:
        scan('aapt2:resource-strings', resource_strings.read_bytes())
    return dict(database_sha256=expected_sha, old_rows=len(rows), scanned_payloads=scanned,
                rule='shared consecutive >=5 Russian tokens, UTF-8 and UTF-16LE; decoded JSON; not rights proof',
                matches=hits)


def audit(root, apk, profile, runtime_inputs):
    data = root / 'data'
    manifest = multi.read_json(data / 'manifest.json')
    expected = {name: (data / name).read_bytes() for name in
                ('words.txt', 'word_familiarity.txt', 'word_sources.jsonl.gz', 'levels.json')}
    explicit = multi.is_multi(data, manifest)
    if explicit:
        manifest = multi.verify(data, production=True)
        minimal = manifest['owned_hints']
        riddle_assets = [(row['id'], row['riddles']['path']) for row in manifest['campaigns']]
        for row in manifest['campaigns']:
            for key in ('campaign', 'riddles'):
                name = row[key]['path']
                expected[name] = (data / name).read_bytes()
        expected['campaign_catalog.json'] = encoded(multi.runtime_catalog(manifest))
        rights_rows = minimal['campaigns']
        role_coverage = {key: block['coverage'] for key, block in rights_rows.items()}
    else:
        minimal = verify(data)
        candidate, _, _, manifest = inputs(data)
        for name in ('campaign.json', 'owned_riddles.json'):
            expected[name] = (data / name).read_bytes()
        riddle_assets = [('normal15', 'owned_riddles.json')]
        rights_rows = {'normal15': manifest['owned_riddles']}
        role_coverage = coverage(candidate, json.loads(expected['campaign.json']))
    for name in ('THIRD_PARTY_NOTICES.txt', 'Apache-2.0.txt', 'CC-BY-SA-4.0.txt',
                 'LIBRARY_NOTICES.txt', 'RUNTIME_LIBRARIES.json'):
        expected[name] = (root / 'legal' / name).read_bytes()
    expected['LICENSE'] = (root / 'LICENSE').read_bytes()
    sources = [json.loads(line) for line in gzip.decompress(expected['word_sources.jsonl.gz']).decode().splitlines()]
    words = set(expected['words.txt'].decode().splitlines())
    if len(sources) != len(words) or {r['word'] for r in sources} != words:
        raise ValueError('Provenance must cover every word exactly once')
    url_count = 0
    for row in sources:
        if set(row) != {'word', 'sources'} or not row['sources']:
            raise ValueError('Invalid provenance schema')
        for source in row['sources']:
            if (set(source) != {'title', 'line', 'source'} or
                    not source['source'].startswith('https://ru.wiktionary.org/wiki/')):
                raise ValueError('Foreign text/invalid source in word_sources')
            url_count += 1
    profiles = json.loads(runtime_inputs.read_text())
    cache = Path.home() / '.gradle/caches/modules-2/files-2.1'
    for name, content in generate(runtime_inputs, cache, root / 'legal').items():
        if (root / 'legal' / name).read_text() != content:
            raise ValueError('Stale notice ' + name)
    markers = {}
    native_sources = {}
    for row in profiles[profile]:
        markers.update(version_markers(Path(row['file']).read_bytes()))
        with zipfile.ZipFile(row['file']) as artifact:
            for name in artifact.namelist():
                if name.startswith('jni/') and name.endswith('.so'):
                    path = 'lib/' + name.removeprefix('jni/')
                    native_sources[(path, sha(artifact.read(name)))] = row['artifact']
    with zipfile.ZipFile(apk) as archive:
        if len(archive.namelist()) != len(set(archive.namelist())):
            raise ValueError('Duplicate ZIP member')
        for entry in archive.infolist():
            if (re.search(r'\.(?:db|sqlite[^/]*|deb)$|libsqlite', entry.filename, re.I) or
                    archive.read(entry).startswith(b'SQLite format 3\x00')):
                raise ValueError('Forbidden binary storage payload: ' + entry.filename)
        check_assets(archive, expected, profile)
        actual_markers = {n: archive.read(n).decode().strip() for n in archive.namelist() if n.endswith('.version')}
        for name, value in actual_markers.items():
            if markers.get(name) != value:
                raise ValueError('Unknown/stale dependency version marker: ' + name)
        riddle_details = {}
        text_rows = {}
        for key, name in riddle_assets:
            riddles = json.loads(archive.read('assets/' + name))['riddles']
            text_rows[key] = [dict(word=word, text_sha256=sha(text.encode('utf8')), characters=len(text))
                              for word, text in sorted(riddles.items())]
            riddle_details[key] = dict(count=len(riddles), license="CC0-1.0", sha256=sha(expected[name]))
        members = [dict(path=i.filename, bytes=i.file_size, sha256=sha(archive.read(i.filename)))
                   for i in sorted(archive.infolist(), key=lambda i: i.filename) if not i.is_dir()]
        for member in members:
            if member['path'].endswith('.so'):
                coordinate = native_sources.get((member['path'], member['sha256']))
                if coordinate is None:
                    raise ValueError('Unverified native library bytes: ' + member['path'])
                member['artifact'] = coordinate
    tracked = subprocess.check_output(['git', 'ls-files', '--cached', '--others', '--exclude-standard', '-z'], cwd=root)
    source_files = []
    for name in sorted(set(tracked.decode().strip('\0').split('\0'))):
        if (not name or name.startswith(('orchestrator/', 'docs/audits/')) or
                name == 'docs/OWN_HINTS_LICENSE_RELEASE_AUDIT.md'):
            continue
        path = root / name
        if path.is_file():
            source_files.append(dict(path=name, bytes=path.stat().st_size, sha256=sha(path.read_bytes())))
    verified_rights = {key: dict(audit_passed=block['audit']['passed'],
                                 rights_review_passed=block['rights_review']['passed'],
                                 license=block.get('own_license', 'CC0-1.0'),
                                 status='BLOCKED_FOR_PUBLIC_RELEASE')
                       for key, block in rights_rows.items()}
    return dict(status='MECHANICAL_CHECKS_PASS_PUBLIC_RELEASE_BLOCKED',
                head=subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=root).decode().strip(),
                tree_note='Working tree; source_files hashes define this candidate. No clean-clone claim.',
                profile=profile, apk=dict(path=str(apk.relative_to(root)), bytes=apk.stat().st_size, sha256=sha(apk.read_bytes())),
                words=len(words), provenance_rows=len(sources), provenance_urls=url_count,
                coverage=role_coverage,
                riddles=riddle_details if explicit else riddle_details['normal15'],
                own_rows=text_rows if explicit else text_rows['normal15'],
                reproducibility=minimal, version_markers=actual_markers,
                apk_members=members, source_files=source_files,
                rights=verified_rights if explicit else verified_rights['normal15'])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk', type=Path, required=True)
    parser.add_argument('--profile', choices=('debug', 'release'), required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--comparison-json', type=Path)
    parser.add_argument('--resource-strings', type=Path)
    args = parser.parse_args()
    result = audit(ROOT, args.apk.resolve(), args.profile, ROOT / 'app/build/reports/licenses/runtime-inputs.json')
    if args.comparison_json:
        index = json.loads((ROOT / 'tools/owned_hint_index.json').read_text())
        result['legacy_screening'] = screen_legacy(ROOT, args.apk, result['source_files'], args.comparison_json,
                                                   sha(args.comparison_json.read_bytes()), args.resource_strings)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(json.dumps({key: result[key] for key in ('status', 'apk', 'coverage', 'riddles')}, ensure_ascii=False))


if __name__ == '__main__':
    main()

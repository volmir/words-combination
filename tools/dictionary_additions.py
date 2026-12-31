#!/usr/bin/env python3
"""Reproduce the reviewed dictionary additions to the approved TRIALS-03 package."""
import argparse
from contextlib import contextmanager
import gzip
from pathlib import Path
import shutil
import sys
import tempfile
from urllib.parse import quote

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from tools import multi_campaign_package as package
from tools.build_word_familiarity import familiarity_values
from tools.new_campaign_package import checksums, digest

FIELD = 'dictionary_additions'
BASE_MANIFEST = '48402748609e47403e142ac93fbed502125621c5805afc254e24eb68ffa175ef'
DICTIONARY_FILES = {'words.txt', 'word_familiarity.txt', 'word_sources.jsonl.gz', 'golden_search.json'}
# Verified noun headwords, Kaikki line numbers and FrequencyWords scores.
FIRST_ADDITIONS = {'вертолет': ('вертолёт', 198107, '2'), 'хлеб': ('хлеб', 12001, '3')}
REVIEWED = {
    **FIRST_ADDITIONS,
    'волшебник': ('волшебник', 260181, '2'),
    'воспаление': ('воспаление', 19748, '2'),
    'ноутбук': ('ноутбук', 249773, '2'),
    'озеро': ('озеро', 11102, '2'),
    'переговоры': ('переговоры', 196453, '3'),
    'пиар': ('пиар', 31289, '1'),
    'прокурор': ('прокурор', 176867, '3'),
    'риф': ('риф', 253549, '1'),
    'советник': ('советник', 158926, '2'),
    'файл': ('файл', 218291, '2'),
    'шампанское': ('шампанское', 23109, '3'),
}


def reviewed_entries(manifest):
    words = manifest[FIELD]['words']
    for entries in (FIRST_ADDITIONS, REVIEWED):
        if words == sorted(entries):
            return entries
    raise ValueError('Dictionary additions differ from a reviewed word list')


def sources_for(title, line):
    return [dict(title=title, line=line, source='https://ru.wiktionary.org/wiki/' + quote(title, safe=''))]


def read_dictionary(directory):
    words = package.regular(directory, 'words.txt').read_text(encoding='utf-8').splitlines()
    scores = package.regular(directory, 'word_familiarity.txt').read_text(encoding='utf-8').splitlines()
    with gzip.open(package.regular(directory, 'word_sources.jsonl.gz'), 'rt', encoding='utf-8') as stream:
        sources = {}
        for line in stream:
            row = package.decode_json(line, 'word sources')
            sources[row['word']] = row['sources']
    return dict(zip(words, scores, strict=True)), sources


def write_dictionary(directory, scores, sources):
    words = sorted(scores)
    (directory / 'words.txt').write_text(''.join(f'{word}\n' for word in words), encoding='utf-8')
    (directory / 'word_familiarity.txt').write_text(''.join(f'{scores[word]}\n' for word in words), encoding='ascii')
    package.dictionary.write_word_sources(directory / 'word_sources.jsonl.gz', sources)
    package.dictionary.write_golden_search(directory / 'golden_search.json', words)


def manifest_with_additions(directory, baseline, reviewed):
    manifest = dict(baseline, words=baseline['words'] + len(reviewed))
    for name in ('words.txt', 'word_sources.jsonl.gz', 'golden_search.json'):
        manifest[package.CHECKS[name]] = package.sha(package.regular(directory, name))
    manifest['word_familiarity'] = dict(
        baseline['word_familiarity'], sha256=package.sha(package.regular(directory, 'word_familiarity.txt')),
        words_sha256=manifest['sha256_words_txt'], word_count=manifest['words'],
    )
    manifest[FIELD] = dict(baseline_manifest_sha256=BASE_MANIFEST, words=sorted(reviewed))
    return manifest


def write_indexes(directory, manifest):
    (directory / 'manifest.json').write_bytes(package.encoded(manifest))
    names = package.package_files(manifest) - {'SHA256SUMS'}
    (directory / 'SHA256SUMS').write_bytes(checksums({name: package.sha(directory / name) for name in names}))


@contextmanager
def baseline_dictionary(directory, manifest):
    """Recover the previous dictionary files independently of the package indexes."""
    if FIELD not in manifest:
        yield directory
        return
    package.verify_dictionary(directory, {key: value for key, value in manifest.items()
                                          if key not in package.RESERVED and key != FIELD})
    scores, sources = read_dictionary(directory)
    for word, (title, line, score) in reviewed_entries(manifest).items():
        if scores.pop(word, None) != score or not package.exact(sources.pop(word, None), sources_for(title, line)):
            raise ValueError(f'Dictionary addition differs from reviewed entry: {word}')
    with tempfile.TemporaryDirectory(prefix='approved-dictionary-') as temporary:
        original = Path(temporary)
        write_dictionary(original, scores, sources)
        yield original


@contextmanager
def approved_baseline(directory, manifest):
    """Recover the exact audited package by reversing the dictionary additions."""
    if FIELD not in manifest:
        yield directory
        return
    dictionary = package.read_json(directory / package.PAYLOAD)['dictionary']
    baseline = {**manifest, **dictionary}
    del baseline[FIELD]
    if digest(package.encoded(baseline)) != BASE_MANIFEST:
        raise ValueError('Dictionary additions require the exact TRIALS-03 baseline manifest')
    with baseline_dictionary(directory, manifest) as original:
        if not package.exact(manifest, manifest_with_additions(directory, baseline, reviewed_entries(manifest))):
            raise ValueError('Dictionary additions differ from the canonical manifest')
        regenerated = DICTIONARY_FILES | {'manifest.json', 'SHA256SUMS'}
        for name in package.package_files(baseline) - regenerated:
            shutil.copyfile(package.regular(directory, name), original / name)
        write_indexes(original, baseline)
        yield original


def build(baseline_dir, staging, dump, frequency):
    baseline = package.verify(baseline_dir, production=True)
    if package.sha(baseline_dir / 'manifest.json') != BASE_MANIFEST:
        raise ValueError('Dictionary additions require the exact TRIALS-03 baseline manifest')
    if package.sha(dump) != baseline['source']['sha256_input']:
        raise ValueError('Kaikki dump checksum differs from the baseline')
    if package.sha(frequency) != baseline['word_familiarity']['frequency_source']['sha256']:
        raise ValueError('FrequencyWords checksum differs from the baseline')
    expected = {line: title for title, line, _ in REVIEWED.values()}
    with gzip.open(dump, 'rt', encoding='utf-8') as stream:
        for line, raw in enumerate(stream, 1):
            if line in expected:
                row = package.decode_json(raw, 'Kaikki dump')
                if (row['word'] != expected.pop(line) or row['lang_code'] != 'ru' or row['pos'] != 'noun'
                        or not any(not sense.get('form_of') and 'form-of' not in sense.get('tags', [])
                                   for sense in row['senses'])):
                    raise ValueError(f'Kaikki line {line} does not match the reviewed noun')
            if not expected:
                break
    if expected:
        raise ValueError('Reviewed nouns are missing from the dump')
    values = familiarity_values(REVIEWED, frequency, baseline['word_familiarity']['thresholds'])
    scores, sources = read_dictionary(baseline_dir)
    for (word, (title, line, score)), value in zip(REVIEWED.items(), values, strict=True):
        if word in scores or package.dictionary.fold(title) != word or score != str(value):
            raise ValueError(f'Cannot add reviewed entry: {word}')
        scores[word] = score
        sources[word] = sources_for(title, line)
    shutil.copytree(baseline_dir, staging)
    write_dictionary(staging, scores, sources)
    write_indexes(staging, manifest_with_additions(staging, baseline, REVIEWED))
    return package.verify(staging, production=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    for argument in ('baseline', 'staging', 'dump', 'frequency-list'):
        parser.add_argument('--' + argument, required=True, type=Path)
    args = parser.parse_args()
    try:
        build(args.baseline, args.staging, args.dump, args.frequency_list)
    except (OSError, ValueError, KeyError) as error:
        parser.exit(2, f'{error}\n')

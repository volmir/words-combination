"""Synthetic three-campaign installation, corruption and rollback."""
from copy import deepcopy
import hashlib
import json
import os
from pathlib import Path
import shutil
from tempfile import TemporaryDirectory
from unittest import TestCase
from unittest.mock import patch

from tools.tests.test_multi_campaign_owned_hints import MultiCampaignOwnedHintsFixture, write
from tools import install_short15_package as installer
from tools import multi_campaign_package as package
from tools.campaign_build_assets import CATALOG, LEGAL_ASSETS, SHARED_ASSETS, verified_inventory
from tools.owned_hints import sha
from tools.owned_hints_rights import read_json
import build_dictionary as dictionary
from build_word_familiarity import thresholds_from
import campaign_profiles
from rebalance_campaign import runtime_processors
import simulate_campaign as simulation
import validate_campaign as validation


def simulated_row(level, config, *, succeeds=True):
    histogram = [0] * (len(level['tasks']) + 1)
    histogram[-1 if succeeds else 0] = config['runs']
    actions = dict.fromkeys(('attempts', 'search_words', 'hint_requests', 'paid', 'earned',
                             'answer_shown', 'riddle_attempts'), 0)
    return dict(simulation.summarize(level, histogram, actions, config),
                p_no_hints=simulation.estimate(0, config['runs']))


class ProtectedNormalTest(TestCase):
    def test_only_approved_t6_changes_pass_the_production_check(self):
        stage = dict(number=1, firstLevel=10, lastLevel=14)
        ten = dict(number=10, word='пуэрториканец', requiredStars=1, initialHintBudget=4,
                   excludedHintTargets=[],
                   tasks=[dict(type='T6', n=2, words=['енот', 'кит', 'кот', 'крот', 'рак', 'ротан'])])
        fourteen = dict(number=14, word='контрабандист', requiredStars=1, initialHintBudget=3,
                        excludedHintTargets=['кантор'],
                        tasks=[dict(type='T6', n=4, words=['акробат', 'артистка', 'бариста', 'бортник'])])
        original = dict(stages=[dict(stage, name='Разминка')], levels=[
            dict(level, stage=1, maxStars=1, achievementBaseline={}) for level in (ten, fourteen)
        ])
        approved = dict(stages=[dict(stage, titleKey='stage_warmup')], levels=deepcopy([ten, fourteen]))
        approved['levels'][0]['tasks'][0]['words'] = ['енот', 'крот']
        approved['levels'][0]['excludedHintTargets'] = ['кит', 'кот', 'рак', 'ротан']
        approved['levels'][1]['tasks'][0]['words'] = ['акробат', 'бариста', 'баритон', 'бортник']
        approved['levels'][1]['excludedHintTargets'] = ['артистка', 'кантор']
        riddles = {'утро': 'Пример текста'}
        legacy = '0' * 64
        manifest = dict(sha256_levels_json=legacy)

        with TemporaryDirectory() as temp:
            review = Path(temp)
            candidate = review / 'campaign.json'
            riddle_asset = review / 'owned_riddles.json'
            write(review / 'normal-baseline.json', dict(campaign=original, ownedRiddles=riddles))
            write(review / 'hashes.json', {'data': {'data/levels.json': legacy}})
            write(candidate, approved)
            write(riddle_asset, riddles)
            with patch.object(package, 'REVIEW', review):
                package.verify_protected_normal(review, manifest)
                for index, field, value in ((0, 'tasks', ten['tasks']),
                                            (1, 'excludedHintTargets', fourteen['excludedHintTargets']),
                                            (1, 'initialHintBudget', 4)):
                    with self.subTest(field=field):
                        changed = deepcopy(approved)
                        changed['levels'][index][field] = value
                        write(candidate, changed)
                        with self.assertRaisesRegex(ValueError, 'Ordinary campaign differs'):
                            package.verify_protected_normal(review, manifest)
                write(candidate, approved)
                with self.assertRaisesRegex(ValueError, 'Legacy levels differ'):
                    package.verify_protected_normal(review, dict(sha256_levels_json='1' * 64))
                write(riddle_asset, {'утро': 'Другой текст'})
                with self.assertRaisesRegex(ValueError, 'Ordinary campaign differs'):
                    package.verify_protected_normal(review, manifest)


class PackageFixture(MultiCampaignOwnedHintsFixture):
    def prepare_payload(self):
        # Every synthetic level has a four-letter answer for its T1.
        words = sorted(set((self.data / 'words.txt').read_text().splitlines()) | {'абвг'})
        (self.data / 'words.txt').write_text('\n'.join(words) + '\n', encoding='utf-8')
        (self.data / 'word_familiarity.txt').write_bytes(b'2\n' * len(words))
        dictionary.write_word_sources(self.data / 'word_sources.jsonl.gz', {
            word: [dict(title=word, line=number, source='https://ru.wiktionary.org/wiki/' + word)]
            for number, word in enumerate(words, 1)
        })
        dictionary.write_golden_search(self.data / 'golden_search.json', words)
        write(self.data / 'levels.json', [dict(index=1, word='абвгдежаб', answers=1, words=1, letter='а',
                                             letterCount=1, available=1)])
        self.contract['dictionary'] = {name: sha(self.data / name) for name in package.rights.DICTIONARY_FILES}
        self.manifest.update(words=len(words), sha256_words_txt=sha(self.data / 'words.txt'))
        for key in package.IDS:
            self.pin(key, 'index', dict(self.get(key, 'index'), words_sha256=self.manifest['sha256_words_txt']))
            write(self.data / package.evidence_name(key, 'profile'), campaign_profiles.get(f'{key}-all-stars-v1'))
            write(self.data / package.evidence_name(key, 'categories'), dict(animals=['кот', 'крот']))
            write(self.data / package.evidence_name(key, 'targets'), [
                dict(level=row['number'], required_min=0.25) for row in self.campaigns[key]['levels']
            ])
        self.save_contract()
        self.frequency = self.root / 'frequency.txt'
        self.frequency.write_text(''.join(f'{word} 1000\n' for word in words), encoding='utf-8')
        config = installer.TOOLS / 'selection_config.json'
        frequency = dict(sha256=sha(self.frequency), license='CC-BY-SA-3.0')
        self.manifest.update({
            field: self.contract['dictionary'][name] for name, field in package.CHECKS.items()
        })
        self.manifest.update(
            schema='dictionary-provenance-v1', minLen=2, maxLen=dictionary.MAX_LEN, alphabet=dictionary.ALPHABET,
            levels_source=dict(license='MIT', snapshot_sha256=self.manifest['sha256_levels_json']),
            selection=dict(frequency_source=frequency),
            word_familiarity=dict(file='word_familiarity.txt', sha256=sha(self.data / 'word_familiarity.txt'),
                                  words_sha256=self.manifest['sha256_words_txt'], word_count=len(words),
                                  config_file_sha256=sha(config), thresholds=thresholds_from(read_json(config)),
                                  frequency_source=frequency, license='CC-BY-SA-3.0'),
        )
        _, self.approved = self.prepare_approved_fixture()
        write(self.data / package.PAYLOAD, package.payload_document(
            self.data, self.manifest, self.approved['payload_inputs_sha256']))
        self.decision = self.root / package.DECISION
        write(self.decision, dict(schema='multi-campaign-package-decision-v1', decision='approved',
                                  approved_on='2026-12-01', payload_sha256=sha(self.data / package.PAYLOAD),
                                  rights_contract_sha256=sha(self.contract_path), quality_diagnostics={}))

    def seal(self):
        manifest = package.derived_manifest(package.owner_inputs(self.data, self.contract_path))
        write(self.manifest_path, manifest)
        self.checksum()

    def checksum(self):
        names = {path.name for path in self.data.iterdir()} - {'SHA256SUMS'}
        (self.data / 'SHA256SUMS').write_text(''.join(f'{sha(self.data / n)}  {n}\n' for n in sorted(names)))

    def write_reports(self):
        context = package.owner_inputs(self.data, self.contract_path)
        for key in package.IDS:
            item = package.campaign_input(context, key)
            config = item.config
            audit = validation.validate_editorial_campaign(item.campaign, item.profile, context.words,
                                                          dict(animals=['кот', 'крот']), context.words)
            samples = [dict(number=row['number'], source=level['word'], words=row['witness'])
                       for level, row in zip(item.campaign['levels'], audit['levels'])]
            stars = item.entry['max_stars']
            audit.update(schema='campaign-validation-v1', mode='installed-runtime', status='valid', installable=True,
                         jvm_checked=True, runtime_valid=True, unreachable=[], balance_deviations=[],
                         parity_deviations=[], inputs=item.inputs, witnesses=samples,
                         profile_sha256=campaign_profiles.digest(item.profile),
                         jvm=dict(finale_reached=True, all_answer_stars=stars, witness_stars=stars,
                                  r_combinations_checked=item.entry['levels']))
            config['profile']['max_stars'] = stars
            config['max_stars'] = stars
            config['knowledge']['pool'] = 'familiar_dictionary_headwords_3plus'
            quality = dict(
                schema='campaign-simulation-report-v1', mode='approved-runtime', status='balanced',
                runtime_valid=True, installable=True, campaign=item.campaign, config=config, validation=audit,
                inputs=dict(item.inputs, campaign=item.inputs['candidate'], config=sha(simulation.CONFIG),
                            frequency=sha(self.frequency), runtime_targets=item.entry['runtime_targets']['sha256'],
                            campaign_profiles_sha256=campaign_profiles.profiles_file_sha256(),
                            processors=runtime_processors()),
                levels=[simulated_row(level, config) for level in item.campaign['levels']],
            )
            for kind, document in dict(validation=audit, quality=quality, witness=samples,
                                       rights=self.approved['campaigns'][key]).items():
                write(self.data / package.evidence_name(key, kind), document)


class MultiCampaignPackageTest(PackageFixture):
    def setUp(self):
        super().setUp()
        self.prepare_payload()
        self.write_reports()
        self.seal()
        self.output = self.root / 'data'
        self.backup = self.root / 'backup'
        self.output.mkdir()
        (self.output / 'manifest.json').write_bytes(b'{}\n')
        (self.output / 'words.txt').write_bytes(b'old dictionary')
        self.before = self.snapshot(self.output)

    @staticmethod
    def snapshot(directory):
        return {p.name: p.read_bytes() for p in directory.iterdir()}

    def install(self, **kwargs):
        return installer.install(self.data, self.output, self.backup, contract_path=self.contract_path, **kwargs)

    def rejected(self, pattern):
        with self.assertRaisesRegex(ValueError, pattern):
            self.install()
        self.assertEqual(self.before, self.snapshot(self.output))
        self.assertFalse(self.backup.exists())

    def test_exact_package_dry_run_install_release_and_repeat(self):
        before = self.snapshot(self.root / 'package')
        self.assertEqual('dry-run', self.install(dry_run=True)['status'])
        self.assertEqual(self.before, self.snapshot(self.output))
        self.assertFalse(self.backup.exists())
        self.assertFalse((self.root / '.data.publish.lock').exists())
        self.assertEqual('installed', self.install()['status'])
        self.assertEqual(before, self.snapshot(self.output))
        self.assertEqual(self.before, {name: (self.backup / name).read_bytes() for name in self.before})
        self.assertTrue(self.install(dry_run=True)['already_installed'])
        installer.game.require_release_audit(self.output, contract_path=self.contract_path,
                                             profile='normal15-all-stars-v1')
        with self.assertRaisesRegex(ValueError, 'profile'):
            installer.game.require_release_audit(self.output, contract_path=self.contract_path, profile=installer.PROFILE)
        self.assertEqual('installed', self.install()['status'])

    def test_build_inventory_projects_only_runtime_files_from_verified_package(self):
        raw, hashes = verified_inventory(self.data, self.contract_path)
        catalog = json.loads(raw)
        self.assertEqual({'version', 'defaultKey', 'campaigns'}, catalog.keys())
        self.assertEqual('short10', catalog['defaultKey'])
        self.assertEqual(hashlib.sha256(raw).hexdigest(), hashes[CATALOG])
        self.assertEqual([(key, count, count + 3) for key, count in zip(package.IDS, (10, 15, 20))],
                         [(entry['id'], entry['levels'], entry['max_stars']) for entry in catalog['campaigns']])
        expected = {*SHARED_ASSETS, *LEGAL_ASSETS, 'LICENSE', CATALOG}
        for entry in catalog['campaigns']:
            self.assertEqual({'id', 'profile', 'title_key', 'levels', 'max_stars', 'campaign', 'riddles'}, entry.keys())
            for kind in ('campaign', 'riddles'):
                reference = entry[kind]
                expected.add(reference['path'])
                self.assertEqual(sha(self.data / reference['path']), hashes[reference['path']])
                self.assertEqual(reference['sha256'], hashes[reference['path']])
        self.assertEqual(expected, hashes.keys())
        with self.assertRaisesRegex(ValueError, 'trusted'):
            verified_inventory(self.data)

    def test_historical_catalog_defaults_to_its_only_campaign(self):
        manifest = {
            'campaign_source': dict(profile='short15-all-stars-v1', levels=15, max_stars=49, sha256='a' * 64),
            'owned_riddles': dict(sha256='b' * 64, count=11),
        }
        catalog = package.runtime_catalog(manifest)
        self.assertEqual('normal15', catalog['defaultKey'])
        self.assertEqual(['normal15'], [entry['id'] for entry in catalog['campaigns']])

    def test_missing_extra_and_corrupt_assets(self):
        asset = self.data / 'owned_riddles_long20.json'
        original = asset.read_bytes()
        asset.unlink()
        self.rejected('missing.*owned_riddles_long20')
        asset.write_bytes(original)
        extra = self.data / 'extra.json'
        extra.write_bytes(b'{}')
        self.checksum()
        self.rejected('extra.*extra.json')
        extra.unlink()
        self.checksum()
        asset.write_bytes(b'bad')
        self.rejected('stale SHA-256.*owned_riddles_long20')
        self.checksum()
        self.rejected('exact approved texts')

    def test_duplicate_id_path_or_legacy_alias(self):
        original = read_json(self.manifest_path)
        for field in ('id', 'campaign'):
            with self.subTest(field=field):
                manifest = read_json(self.manifest_path)
                manifest['campaigns'][2][field] = manifest['campaigns'][0][field]
                write(self.manifest_path, manifest)
                self.checksum()
                self.rejected('canonical projection')
                write(self.manifest_path, original)
        write(self.manifest_path, dict(original, campaign_source=original['campaigns'][1]['campaign']))
        self.checksum()
        self.rejected('legacy aliases')

    def test_refuses_missing_or_stale_owner_approval_before_write(self):
        decision = read_json(self.decision)
        self.decision.unlink()
        self.rejected('Missing MC-I01')
        write(self.decision, dict(decision, payload_sha256='0' * 64))
        self.rejected('canonical payload SHA-256')
        write(self.decision, decision)
        write(self.contract_path, dict(read_json(self.contract_path), profiles_sha256='0' * 64))
        self.rejected('exact rights contract')

    def test_refuses_preview_and_rehashed_stale_evidence(self):
        path = self.data / 'validation_short10.json'
        original = read_json(path)
        write(path, dict(original, mode='candidate-preview', installable=False))
        self.checksum()
        self.rejected('Preview')
        write(path, dict(original, inputs=dict(original['inputs'], payload_sha256='0' * 64)))
        self.checksum()
        self.rejected('Strict JVM validation')

    def test_refuses_historical_diagnostic_and_forged_profile(self):
        quality = self.data / 'quality_short10.json'
        original = quality.read_bytes()
        write(quality, dict(mode='gen05-diagnostic-owner-approved'))
        self.checksum()
        self.rejected('historical GEN-05')
        quality.write_bytes(original)
        profile = self.data / 'profile_short10.json'
        write(profile, campaign_profiles.get('normal15-all-stars-v1'))
        payload = read_json(self.data / package.PAYLOAD)
        payload['campaigns'][0]['profile_input']['sha256'] = sha(profile)
        write(self.data / package.PAYLOAD, payload)
        write(self.decision, dict(read_json(self.decision), payload_sha256=sha(self.data / package.PAYLOAD)))
        self.checksum()
        self.rejected('checked registry')

    def test_only_bal_p02_accepts_the_exact_word_index_comment_revision(self):
        context = package.owner_inputs(self.data, self.contract_path)
        key = 'short10'
        item = package.campaign_input(context, key)
        path = self.data / package.evidence_name(key, 'quality')
        quality = read_json(path)
        original = quality['inputs']['processors'].copy()
        original['WordIndex.kt'] = '148e2228a9ff658244a77663e8084515dd6bc1dfa06f147ee5ce0ad0dc61898a'
        current = original.copy()
        current['WordIndex.kt'] = '9fbdb6b1be13fadeadbcd4d8c102bb47d554b643ab78d08dddcfeadff1530b90'
        quality['inputs']['processors'] = original
        write(path, quality)

        with patch('rebalance_campaign.runtime_processors', return_value=current.copy()):
            with self.assertRaisesRegex(ValueError, 'Strict JVM quality evidence'):
                package.verify_reports(context, key, item)

        with patch.object(package, 'BAL_DECISION_SHA256', context.decision_sha256):
            with patch('rebalance_campaign.runtime_processors', return_value=current.copy()):
                package.verify_reports(context, key, item)
            for name in ('WordIndex.kt', 'TaskRules.kt'):
                with self.subTest(changed_processor=name):
                    changed = current.copy()
                    changed[name] = '0' * 64
                    with patch('rebalance_campaign.runtime_processors', return_value=changed):
                        with self.assertRaisesRegex(ValueError, 'Strict JVM quality evidence'):
                            package.verify_reports(context, key, item)

            quality['inputs']['processors']['WordIndex.kt'] = '0' * 64
            write(path, quality)
            with patch('rebalance_campaign.runtime_processors', return_value=current.copy()):
                with self.assertRaisesRegex(ValueError, 'Strict JVM quality evidence'):
                    package.verify_reports(context, key, item)

    def test_out_of_bounds_requires_new_exact_decision(self):
        path = self.data / 'quality_short10.json'
        quality = read_json(path)
        level = self.campaigns['short10']['levels'][0]
        quality['levels'][0] = simulated_row(level, quality['config'], succeeds=False)
        quality.update(status='out_of_bounds', installable=False)
        write(path, quality)
        self.checksum()
        self.rejected('exact new owner decision')
        decision = read_json(self.decision)
        decision['quality_diagnostics']['short10'] = dict(decision='accept-probability-deviation',
                                                         report_sha256=sha(path), levels=[1])
        write(self.decision, decision)
        self.seal()
        self.assertEqual('installed', self.install()['status'])
        path = self.output / path.name
        path.write_bytes(path.read_bytes() + b'\n')
        with self.assertRaisesRegex(ValueError, 'stale SHA-256'):
            installer.verify_installed(self.output, contract_path=self.contract_path)

    def test_partial_failure_restores_old_bytes_and_removes_new_assets(self):
        replace = os.replace
        replacements = []

        def fail(source, target):
            if Path(target).parent == self.output and Path(source).name != 'restore.tmp':
                replacements.append(Path(target).name)
                if Path(target).name == 'manifest.json':
                    raise OSError('injected')
            return replace(source, target)

        with patch.object(installer.game.os, 'replace', side_effect=fail):
            with self.assertRaisesRegex(OSError, 'injected'):
                self.install()
        self.assertIn('owned_riddles_long20.json', replacements)
        self.assertEqual(self.before, self.snapshot(self.output))
        self.assertFalse(installer.game.publication_stage(self.output).exists())
        self.assertEqual(self.before, {name: (self.backup / name).read_bytes() for name in self.before})
        self.assertEqual('installed', self.install()['status'])

    def test_production_upgrade_uses_distinct_decisions_and_restores_verified_baseline(self):
        baseline = self.snapshot(self.data)
        shutil.rmtree(self.output)
        shutil.copytree(self.data, self.output)
        mc_review = self.root / 'mc-review'
        mc_review.mkdir()
        for path in self.root.iterdir():
            if path.is_file():
                shutil.copyfile(path, mc_review / path.name)
        shutil.copyfile(self.contract_path, mc_review / package.PRODUCTION_RIGHTS)

        targets = self.data / 'targets_short10.json'
        write(targets, [dict(row, required_min=0.3) for row in read_json(targets)])
        write(self.data / package.PAYLOAD, package.payload_document(
            self.data, self.manifest, self.approved['payload_inputs_sha256']))
        payload_sha = sha(self.data / package.PAYLOAD)
        write(self.decision, dict(read_json(self.decision), payload_sha256=payload_sha))
        self.write_reports()
        self.seal()
        params = dict(REVIEW=mc_review, BAL_CONTRACT=self.contract_path, BAL_DECISION=self.decision,
                      BAL_PAYLOAD_SHA256=payload_sha, BAL_DECISION_SHA256=sha(self.decision),
                      BAL_CHECKSUMS_SHA256=sha(self.data / 'SHA256SUMS'),
                      MC_I02_MANIFEST_SHA256=sha(self.output / 'manifest.json'),
                      MC_I02_CHECKSUMS_SHA256=sha(self.output / 'SHA256SUMS'))

        replace = os.replace

        def fail(source, target):
            if Path(target) == self.output / 'manifest.json' and Path(source).name != 'restore.tmp':
                raise OSError('injected')
            return replace(source, target)

        with (patch.multiple(package, **params),
              patch.object(package, 'verify_protected_normal') as protected,
              patch.object(installer, 'ROOT', self.root),
              patch.object(installer.game, 'ROOT', self.root)):
            self.assertEqual('dry-run', self.install(dry_run=True)['status'])
            protected.assert_called()
            self.assertFalse(self.backup.exists())
            checksums = self.output / 'SHA256SUMS'
            checksums.write_bytes(b'')
            with self.assertRaisesRegex(ValueError, 'precisely the package'):
                self.install(dry_run=True)
            checksums.write_bytes(baseline['SHA256SUMS'])
            with patch.object(package, 'MC_I02_MANIFEST_SHA256', '0' * 64):
                with self.assertRaisesRegex(ValueError, 'exact MC-I02'):
                    self.install()
            with self.assertRaisesRegex(ValueError, 'configured multi-campaign rights contract'):
                installer.install(self.data, self.output, self.backup,
                                  contract_path=mc_review / package.PRODUCTION_RIGHTS)
            with patch.object(installer.game.os, 'replace', side_effect=fail):
                with self.assertRaisesRegex(OSError, 'injected'):
                    self.install()
            self.assertEqual(baseline, self.snapshot(self.output))
            self.assertEqual(baseline, {name: (self.backup / name).read_bytes() for name in baseline})
            self.assertFalse(installer.game.publication_stage(self.output).exists())
            self.assertEqual('installed', self.install()['status'])
            self.assertEqual(self.snapshot(self.data), self.snapshot(self.output))
            self.assertTrue(self.install(dry_run=True)['already_installed'])

            old_package = self.root / 'old-package'
            old_package.mkdir()
            for name in baseline:
                shutil.copyfile(self.backup / name, old_package / name)
            with self.assertRaisesRegex(ValueError, 'Cannot downgrade'):
                installer.install(old_package, self.output, self.root / 'new-backup', dry_run=True)
            self.assertEqual(self.snapshot(self.data), self.snapshot(self.output))

            with patch.object(package, 'BAL_CHECKSUMS_SHA256', '0' * 64):
                with self.assertRaisesRegex(ValueError, 'SHA256SUMS differs from the approved package'):
                    installer.verify_installed(self.output)
            self.decision.write_bytes(self.decision.read_bytes() + b'\n')
            with self.assertRaisesRegex(ValueError, 'decision differs from the approved SHA-256'):
                installer.verify_installed(self.output)

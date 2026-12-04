"""Synthetic all-stars evidence and staging tests. No owner records are created."""
from copy import deepcopy
import hashlib
from pathlib import Path
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch

from tools import build_owned_hints as owned
from tools import install_short15_package as installer
from tools.build_game_data import require_release_audit
from tools.owned_hints import targets
from tools.owned_hints_rights import read_json
from tools.tests.test_short15_install import campaign_json, write_package
import validate_campaign as validator


def write(path, value):
    path.write_bytes(owned.encoded(value))


class StrictOwnedHintsTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.package = self.root / 'package'
        self.package.mkdir()
        self.contract_path = self.root / 'contract.json'
        self.campaign_path = self.package / 'campaign.json'
        self.candidate_path = self.root / 'authoring.json'
        self.index_path = self.root / 'index.json'
        self.approval_path = self.root / 'approval.json'
        self.audit_path = self.root / 'audit.json'
        self.manifest_path = self.package / 'manifest.json'
        self.riddles_path = self.package / owned.ASSET

        self.campaign = campaign_json()
        for level in self.campaign['levels']:
            level.update(tasks=[dict(id=f"l{level['number']}-count", type='T1', n=1)], requiredStars=1)
        level2, level3 = self.campaign['levels'][1:3]
        level2.update(word='картотека', requiredStars=2)
        level2['tasks'].append(dict(id='riddles', type='T4', targets=['катер', 'крот']))
        level3.update(word='контрпира', requiredStars=2)
        level3['tasks'].append(dict(id='theme', type='T6', category='animals', n=2, words=['кит', 'кот', 'крот']))
        write(self.campaign_path, self.campaign)
        explanations = {
            'катер': 'Небольшое моторное судно для прогулок по воде.',
            'кит': 'Крупное морское млекопитающее, дышащее воздухом.',
            'кот': 'Домашний зверь, который любит мурлыкать.',
            'крот': 'Зверек, который роет ходы под землей.',
        }
        candidate = dict(
            schema='owned-game-hints', version=1, campaign_sha256=owned.sha(self.campaign_path),
            status='candidate-not-installed', provenance='newly-authored-for-game',
            license_review='pending-owner-approval', proposed_license='CC0-1.0',
            authoring_inputs=['word', 'part_of_speech=noun', 'task_type', 'general-linguistic-knowledge'],
            entries=[dict(word=word, normalized=word, part_of_speech='noun', hint=explanations[word],
                          roles=roles, provenance='newly-authored-for-game', review_note='Тестовый пример.',
                          license_review='pending-owner-approval', owner_text_approval='pending',
                          owner_license_approval='pending') for word, roles in targets(self.campaign).items()])
        write(self.candidate_path, candidate)
        words = sorted(explanations.keys() | {'картотека', 'контрпира'})
        (self.package / 'words.txt').write_text('\n'.join(words) + '\n', encoding='utf-8')
        (self.package / 'word_sources.jsonl.gz').write_bytes(b'synthetic provenance fixture')
        (self.package / 'word_familiarity.txt').write_bytes(b'2\n' * len(words))
        for filename, value in (('levels.json', []), ('golden_search.json', {})):
            write(self.package / filename, value)
        words_sha = owned.sha(self.package / 'words.txt')
        campaign_sha = owned.sha(self.campaign_path)
        freq = dict(license='CC-BY-SA-3.0', sha256='3' * 64)
        config = installer.TOOLS / 'selection_config.json'
        manifest = dict(
            schema='dictionary-provenance-v1', words=len(words), sha256_words_txt=words_sha,
            sha256_word_sources=owned.sha(self.package / 'word_sources.jsonl.gz'),
            sha256_levels_json=owned.sha(self.package / 'levels.json'),
            sha256_golden_search=owned.sha(self.package / 'golden_search.json'),
            campaign_source=dict(profile=installer.ALL_STARS_PROFILE, sha256=campaign_sha, levels=15, max_stars=17),
            source=dict(sha256_input='4' * 64, license='CC-BY-SA-4.0'),
            selection=dict(frequency_source=freq),
            word_familiarity=dict(file='word_familiarity.txt', sha256=owned.sha(self.package / 'word_familiarity.txt'),
                                  words_sha256=words_sha, word_count=len(words), license=freq['license'],
                                  frequency_source=freq, config_file_sha256=owned.sha(config),
                                  thresholds=read_json(config)['familiarity']))
        write(self.manifest_path, manifest)
        self.index = dict(
            schema='owned-hint-category-index-v1', words_sha256=words_sha, source_database_sha256='5' * 64,
            source_dump_sha256=manifest['source']['sha256_input'], license='CC-BY-SA-4.0', source='synthetic',
            screening=dict(suspicious_matches=[]), candidate_sha256=owned.sha(self.candidate_path),
            word_metadata={word: dict(category='animals', category_source='ai:codex:fixture', forms=[], related=[])
                           for word in ('кит', 'кот', 'крот')})
        write(self.index_path, self.index)
        bindings = dict(candidate_sha256=owned.sha(self.candidate_path), campaign_sha256=campaign_sha,
                        dictionary_words_sha256=words_sha, category_index_sha256=owned.sha(self.index_path))
        approval = dict(schema='owned-hints-owner-approval', version=2, candidate_path=self.candidate_path.name,
                        expected_unique_hints=4, expected_role_bindings=5, license='CC0-1.0',
                        approved_on='2026-11-30', decision='approved', owner_reviewed_all_texts=True,
                        owner_confirms_rights=True, owner_approves_exact_texts=True,
                        owner_approves_cc0_dedication=True, **bindings)
        write(self.approval_path, approval)
        audit_rows = [
            dict(word=row['word'], hint_sha256=hashlib.sha256(row['hint'].encode()).hexdigest(), quality='pass',
                 originality='pass', correctness='pass', no_answer_leak='pass') for row in candidate['entries']
        ]
        write(self.audit_path, dict(
            schema='owned-hints-human-audit', version=2, reviewer='Synthetic fixture', reviewed_on='2026-12-01',
            owner_approval_sha256=owned.sha(self.approval_path), database_sha256=self.index['source_database_sha256'],
            checked=4, bad=0, entries=audit_rows, **bindings))
        self.contract = dict(
            schema='owned-riddles-source-contract-v2', candidate_path=self.candidate_path.name,
            index_path=self.index_path.name, approval_path=self.approval_path.name, audit_path=self.audit_path.name,
            candidate_sha256=owned.sha(self.candidate_path), index_sha256=owned.sha(self.index_path),
            campaign_sha256=campaign_sha, approval_sha256=owned.sha(self.approval_path),
            audit_sha256=owned.sha(self.audit_path), t4_keys=['катер', 'крот'])
        write(self.contract_path, self.contract)
        owned.install(self.package, contract_path=self.contract_path)

    def verify(self):
        return owned.verify(self.package, contract_path=self.contract_path)

    def test_strict_contract_derives_unique_riddles_and_role_counts(self):
        result = self.verify()
        self.assertEqual((2, 1), (result['t4'], result['tasks']))
        block = read_json(self.manifest_path)['owned_riddles']
        self.assertEqual(dict(unique_targets=4, assignments=5, T3=0, T4=2, T6=3), block['coverage'])
        self.assertEqual({'катер', 'крот'}, read_json(self.riddles_path)['riddles'].keys())
        self.assertTrue(require_release_audit(self.package, contract_path=self.contract_path,
                                             profile=installer.ALL_STARS_PROFILE)['publishable'])

    def test_strict_campaign_cannot_pass_with_an_optional_star_even_if_contract_pins_it(self):
        self.campaign['levels'][1]['requiredStars'] = 1
        write(self.campaign_path, self.campaign)
        write(self.contract_path, dict(self.contract, campaign_sha256=owned.sha(self.campaign_path)))
        with self.assertRaisesRegex(ValueError, 'R=M'):
            self.verify()

    def test_authoring_requires_exact_coverage_even_with_source_and_index_rebound(self):
        original = read_json(self.candidate_path)
        for mutation, error in (
                (lambda rows: rows.pop(), 'Missing or extra'),
                (lambda rows: rows.insert(0, dict(rows[0], word='абзац')), 'Missing or extra'),
                (lambda rows: rows.insert(0, rows[0]), 'Duplicate'),
                (lambda rows: rows[-1]['roles'].pop(), 'Roles differ')):
            with self.subTest(error=error):
                candidate = deepcopy(original)
                mutation(candidate['entries'])
                write(self.candidate_path, candidate)
                write(self.index_path, dict(self.index, candidate_sha256=owned.sha(self.candidate_path)))
                write(self.contract_path, dict(self.contract, candidate_sha256=owned.sha(self.candidate_path),
                                               index_sha256=owned.sha(self.index_path)))
                with self.assertRaisesRegex(ValueError, error):
                    self.verify()

    def test_changed_text_or_evidence_hash_is_rejected(self):
        original = self.candidate_path.read_bytes()
        document = read_json(self.candidate_path)
        document['entries'][0]['hint'] += '!'
        write(self.candidate_path, document)
        with self.assertRaisesRegex(ValueError, 'differ from approved contract'):
            self.verify()
        self.candidate_path.write_bytes(original)
        for field in ('approval_sha256', 'audit_sha256'):
            with self.subTest(field=field):
                write(self.contract_path, dict(self.contract, **{field: '0' * 64}))
                with self.assertRaisesRegex(ValueError, 'approval and full human audit'):
                    self.verify()

    def test_wrong_rights_are_rejected_even_with_matching_contract_hash(self):
        approval = read_json(self.approval_path)
        write(self.approval_path, dict(approval, owner_confirms_rights=False))
        write(self.contract_path, dict(self.contract, approval_sha256=owned.sha(self.approval_path)))
        with self.assertRaisesRegex(ValueError, 'Owner approval does not match'):
            self.verify()

    def stage_explicit_package(self):
        explicit = 'short10-all-stars-v1'
        campaign = self.campaign
        campaign['stages'] = []
        campaign['levels'] = campaign['levels'][:10]
        for level, suffix in zip(campaign['levels'], 'бвгджзийлм'):
            level.pop('stage')
            level['initialHintBudget'] = 3
            if level['number'] not in (2, 3):
                level['word'] = 'каротека' + suffix
        campaign['introductions'] = validator.first_introductions(campaign)
        write(self.campaign_path, campaign)
        words_path = self.package / 'words.txt'
        familiarity = self.package / 'word_familiarity.txt'
        words = sorted(set(words_path.read_text().splitlines()) |
                       {level['word'] for level in campaign['levels']} | {'ка'})
        words_path.write_text('\n'.join(words) + '\n')
        familiarity.write_bytes(b'2\n' * len(words))
        manifest = read_json(self.manifest_path)
        manifest.update(words=len(words), sha256_words_txt=owned.sha(words_path))
        manifest['campaign_source'].update(profile=explicit, sha256=owned.sha(self.campaign_path),
                                           levels=10, max_stars=12)
        manifest['word_familiarity'].update(sha256=owned.sha(familiarity), words_sha256=owned.sha(words_path),
                                            word_count=len(words))
        write(self.manifest_path, manifest)
        write(self.candidate_path, dict(read_json(self.candidate_path), campaign_sha256=owned.sha(self.campaign_path)))
        write(self.index_path, dict(self.index, words_sha256=owned.sha(words_path),
                                    candidate_sha256=owned.sha(self.candidate_path)))
        bindings = dict(candidate_sha256=owned.sha(self.candidate_path), campaign_sha256=owned.sha(self.campaign_path),
                        dictionary_words_sha256=owned.sha(words_path), category_index_sha256=owned.sha(self.index_path))
        write(self.approval_path, dict(read_json(self.approval_path), **bindings))
        write(self.audit_path, dict(read_json(self.audit_path), owner_approval_sha256=owned.sha(self.approval_path),
                                    **bindings))
        self.contract.update(candidate_sha256=owned.sha(self.candidate_path), index_sha256=owned.sha(self.index_path),
                             campaign_sha256=owned.sha(self.campaign_path), approval_sha256=owned.sha(self.approval_path),
                             audit_sha256=owned.sha(self.audit_path))
        write(self.contract_path, self.contract)
        owned.install(self.package, contract_path=self.contract_path, profile=explicit)
        return SimpleNamespace(profile=explicit, campaign=self.campaign_path, words=words_path,
            manifest=self.manifest_path, familiarity=familiarity, riddles=self.riddles_path,
            owned_hints_contract=self.contract_path, category_words=None)

    def test_explicit_runtime_checks_actual_owner_act_before_jvm(self):
        args = self.stage_explicit_package()
        self.assertEqual('approved', self.verify()['publication_status'])
        write(self.approval_path, dict(read_json(self.approval_path), owner_confirms_rights=False))
        write(self.contract_path, dict(self.contract, approval_sha256=owned.sha(self.approval_path)))
        with patch.object(validator.subprocess, 'run') as jvm:
            with self.assertRaisesRegex(ValueError, 'Owner approval does not match'):
                validator.validate_installed(args)
            jvm.assert_not_called()

    def test_runtime_and_manifest_are_compared_to_verified_data(self):
        original = read_json(self.riddles_path)
        for riddles in ({'катер': original['riddles']['катер']}, dict(original['riddles'], кот='Лишняя цель')):
            write(self.riddles_path, dict(original, riddles=riddles))
            with self.assertRaisesRegex(ValueError, 'exact deterministic approved subset'):
                self.verify()
        write(self.riddles_path, original)
        manifest = read_json(self.manifest_path)
        for change in (dict(count=11), dict(tasks=6), dict(coverage=dict(unique_targets=4))):
            write(self.manifest_path, dict(manifest, owned_riddles=dict(manifest['owned_riddles'], **change)))
            with self.assertRaisesRegex(ValueError, 'manifest differs'):
                self.verify()

    def write_reports(self, *, bind_contract=True):
        report = dict(
            schema='campaign-validation-v1', mode='installed-runtime', installable=True, jvm_checked=True,
            levels=[dict(number=i) for i in range(1, 16)], unreachable=[], balance_deviations=[],
            parity_deviations=[], jvm=dict(finale_reached=True, all_answer_stars=17),
            inputs=dict(words=owned.sha(self.package / 'words.txt'), candidate=owned.sha(self.campaign_path),
                        manifest=owned.sha(self.manifest_path), riddles=owned.sha(self.riddles_path)))
        if bind_contract:
            report['inputs']['owned_hints_contract'] = owned.sha(self.contract_path)
        write(self.package / 'validation_report.json', report)
        campaign_sha = owned.sha(self.campaign_path)
        write(self.package / 'quality_report.json',
              dict(campaign=dict(sha256=campaign_sha, levels=15, master_stars=17), hashes={'campaign.json': campaign_sha}))
        self.write_checksums()

    def write_checksums(self, *extra):
        names = (*installer.ARTIFACTS, 'validation_report.json', 'quality_report.json', *extra)
        (self.package / 'SHA256SUMS').write_text(
            ''.join(f'{owned.sha(self.package / name)}  {name}\n' for name in names), encoding='utf-8')

    def test_installer_accepts_only_the_pinned_diagnostic_report_for_the_approved_package(self):
        self.write_reports()
        quality_path = self.package / 'quality_report.json'
        original_quality = read_json(quality_path)
        simulation_name = 'simulation_report.json'
        simulation_path = self.package / simulation_name
        validation = read_json(self.package / 'validation_report.json')
        inputs = dict(validation['inputs'], familiarity=owned.sha(self.package / 'word_familiarity.txt'))
        simulation = dict(schema='campaign-simulation-report-v1', mode='approved-runtime',
                          status='out_of_bounds', installable=False, inputs=inputs,
                          levels=[dict(level=i, deviations=[{}] if i == 8 else []) for i in range(1, 16)])
        write(simulation_path, simulation)
        decision_path = self.root / 'decision.json'
        decision = dict(original_quality, mode='gen05-diagnostic-owner-approved',
                        hashes={**original_quality['hashes'], simulation_name: owned.sha(simulation_path)},
                        gen05=dict(status='out_of_bounds', failed_levels=[8]), manual_qa='INT-05')
        write(decision_path, decision)
        with patch.object(installer, 'GEN05_DIAGNOSTIC_DECISION', decision_path):
            with self.assertRaisesRegex(ValueError, 'решение владельца'):
                installer.verify_package(self.package, contract_path=self.contract_path)
            quality_path.write_bytes(decision_path.read_bytes())
            self.write_checksums(simulation_name)
            self.assertEqual(17, installer.verify_package(self.package, contract_path=self.contract_path)['stars'])
            write(simulation_path, dict(simulation, installable=True))
            self.write_checksums(simulation_name)
            with self.assertRaisesRegex(ValueError, 'SHA-256 отчёта GEN-05'):
                installer.verify_package(self.package, contract_path=self.contract_path)

    def test_installer_preserves_profile_familiarity_and_historical_rollback(self):
        self.write_reports()
        output = write_package(self.root / 'installed')
        backup = self.root / 'backup'
        old_familiarity = (output / 'word_familiarity.txt').read_bytes()
        args = (self.package, output, backup)
        self.assertEqual('dry-run', installer.install(*args, dry_run=True, contract_path=self.contract_path)['status'])
        self.assertFalse(backup.exists())
        self.assertEqual('installed', installer.install(*args, contract_path=self.contract_path)['status'])
        manifest = installer.verify_installed(output, contract_path=self.contract_path)
        self.assertEqual(installer.ALL_STARS_PROFILE, manifest['campaign_source']['profile'])
        self.assertNotIn('reviewer', manifest['owned_riddles']['audit'])
        self.assertEqual(owned.sha(self.audit_path), manifest['owned_riddles']['audit']['report_sha256'])
        self.assertEqual(old_familiarity, (backup / 'word_familiarity.txt').read_bytes())
        self.assertEqual((self.package / 'word_familiarity.txt').read_bytes(),
                         (output / 'word_familiarity.txt').read_bytes())
        with self.assertRaisesRegex(ValueError, 'нельзя заменить историческим'):
            installer.install(write_package(self.root / 'old-package'), output, self.root / 'second-backup', dry_run=True)

    def test_installer_rejects_preview_report_and_wrong_or_missing_familiarity(self):
        self.write_reports(bind_contract=False)
        with self.assertRaisesRegex(ValueError, 'GEN-04'):
            installer.verify_package(self.package, contract_path=self.contract_path)
        familiarity = self.package / 'word_familiarity.txt'
        familiarity.write_bytes(b'9\n' * 6)
        self.write_reports()
        with self.assertRaisesRegex(ValueError, 'Узнаваемость'):
            installer.verify_package(self.package, contract_path=self.contract_path)
        familiarity.unlink()
        with self.assertRaisesRegex(ValueError, 'word_familiarity.txt'):
            installer.verify_package(self.package, contract_path=self.contract_path)

    def test_preview_mode_is_rejected_even_with_strict_hashes_and_installable_flag(self):
        self.write_reports()
        report_path = self.package / 'validation_report.json'
        report = read_json(report_path)
        write(report_path, dict(report, mode='candidate-preview'))
        self.write_checksums()
        with self.assertRaisesRegex(ValueError, 'GEN-04'):
            installer.verify_package(self.package, contract_path=self.contract_path)

        self.write_reports()
        write(self.package / 'simulation_report.json', dict(mode='candidate-preview', installable=False))
        self.write_checksums('simulation_report.json')
        with self.assertRaisesRegex(ValueError, 'preview'):
            installer.verify_package(self.package, contract_path=self.contract_path)

"""Synthetic evidence for the three staged campaigns."""
import hashlib
from itertools import product
from pathlib import Path
import tempfile
import unittest

from tools import multi_campaign_owned_hints as multi
from tools.build_owned_hints import encoded
from tools.campaign_profiles import EXPLICIT_LEVEL_COUNTS
from tools.owned_hints import SCREENING_THRESHOLD, sha, targets
from tools.owned_hints_rights import read_json
from tools.validate_campaign import first_introductions


def write(path, value):
    path.write_bytes(encoded(value))


class MultiCampaignOwnedHintsFixture(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.data = self.root / 'package'
        self.data.mkdir()
        self.contract_path = self.root / 'owned-hints-contract.json'
        self.campaigns = {}
        self.manifest_path = self.data / 'manifest.json'
        source_dump_sha = 'd' * 64
        self.manifest = dict(source=dict(license='CC-BY-SA-4.0', sha256_input=source_dump_sha))
        self.contract = dict(schema=multi.SCHEMA, source_dump_sha256=source_dump_sha, campaigns={},
                             **{key: sha(path) for key, path in multi.POLICY_FILES.items()})

        words = {'карта', 'катер', 'кот', 'крот', 'еж'}
        synthetic_sources = iter('абвгдеж' + a + b for a, b in product('абвгдежз', repeat=2))
        riddle_words = dict(short10=['катер', 'крот'], normal15=['катер', 'крот'], long20=['катер'])
        for campaign_id, source in zip(multi.BASE_CAMPAIGN_FILES, ('картотека', 'каратекот', 'кортатека')):
            profile = f'{campaign_id}-all-stars-v1'
            levels = [
                dict(number=n, word=next(synthetic_sources), requiredStars=1, initialHintBudget=4,
                     tasks=[dict(id=f'{campaign_id}-l{n}-count', type='T1', n=1)])
                for n in range(1, EXPLICIT_LEVEL_COUNTS[profile] + 1)
            ]
            levels[1].update(word=source, requiredStars=4)
            levels[1]['tasks'].extend([
                dict(id=f'{campaign_id}-long', type='T3', minLength=5, hintTarget='карта'),
                dict(id=f'{campaign_id}-riddle', type='T4', targets=riddle_words[campaign_id]),
                dict(id=f'{campaign_id}-theme', type='T6', category='animals', n=1, words=['кот', 'крот']),
            ])
            campaign_path = self.data / multi.CAMPAIGN_FILES[campaign_id][0]
            campaign = dict(version=2, countMinLength=4, stages=[], levels=levels)
            campaign['introductions'] = first_introductions(campaign)
            write(campaign_path, campaign)
            words.update(level['word'] for level in levels)
            self.campaigns[campaign_id] = campaign
            self.contract['campaigns'][campaign_id] = dict(
                profile=profile, campaign_sha256=sha(campaign_path), t4_keys=riddle_words[campaign_id])
        (self.data / 'words.txt').write_text('\n'.join(sorted(words)) + '\n', encoding='utf-8')
        (self.data / 'word_sources.jsonl.gz').write_bytes(b'synthetic sources')
        (self.data / 'word_familiarity.txt').write_bytes(b'2\n' * len(words))
        write(self.data / 'golden_search.json', {})
        write(self.data / 'levels.json', [])
        self.contract['dictionary'] = {name: sha(self.data / name) for name in multi.DICTIONARY_FILES}
        self.manifest.update(words=len(words), sha256_words_txt=self.contract['dictionary']['words.txt'])

        riddles = ['Небольшое моторное судно для прогулок по воде.',
                   'Лодка с двигателем для быстрой поездки по реке.',
                   'Судно с мотором для поездок вдоль берега.']
        for campaign_id, riddle in zip(self.campaigns, riddles):
            descriptor = self.contract['campaigns'][campaign_id]
            texts = dict(катер=riddle, карта='Схема местности, помогающая найти дорогу.',
                         кот='Домашний зверь, который любит мурлыкать.',
                         крот='Зверек, который роет ходы под землей.')
            candidate = dict(
                schema='owned-game-hints', version=1, campaign_sha256=descriptor['campaign_sha256'],
                status='candidate-not-installed', provenance='newly-authored-for-game',
                license_review='pending-owner-approval', proposed_license='CC0-1.0',
                authoring_inputs=['word', 'part_of_speech=noun', 'task_type', 'general-linguistic-knowledge'],
                entries=[dict(word=word, normalized=word, part_of_speech='noun', hint=texts[word],
                              roles=roles, provenance='newly-authored-for-game', review_note='Тестовый пример.',
                              license_review='pending-owner-approval', owner_text_approval='pending',
                              owner_license_approval='pending')
                         for word, roles in targets(self.campaigns[campaign_id]).items()])
            self.pin(campaign_id, 'candidate', candidate)
            index = dict(
                schema='owned-hint-category-index-v1', words_sha256=self.manifest['sha256_words_txt'],
                source_database_sha256='5' * 64, source_dump_sha256=source_dump_sha,
                license='CC-BY-SA-4.0', source='synthetic',
                screening=dict(old_rows_checked=1, threshold=SCREENING_THRESHOLD, suspicious_matches=[]),
                candidate_sha256=descriptor['candidate']['sha256'],
                word_metadata={word: dict(category='animals', category_source='editorial:synthetic',
                                         forms=[], related=[]) for word in ('кот', 'крот')})
            self.pin(campaign_id, 'index', index)
        self.save_contract()

    def pin(self, campaign_id, field, value):
        path = self.root / f'{campaign_id}-{field}.json'
        write(path, value)
        self.contract['campaigns'][campaign_id][field] = dict(path=path.name, sha256=sha(path))

    def get(self, campaign_id, field):
        return read_json(self.root / self.contract['campaigns'][campaign_id][field]['path'])

    def save_contract(self):
        write(self.contract_path, self.contract)

    def prepare_approved_fixture(self):
        digest = multi.preview(self.data, self.contract_path)['payload_inputs_sha256']
        for campaign_id, descriptor in self.contract['campaigns'].items():
            candidate = self.get(campaign_id, 'candidate')
            bindings = dict(campaign_id=campaign_id, payload_inputs_sha256=digest,
                            candidate_sha256=descriptor['candidate']['sha256'],
                            campaign_sha256=descriptor['campaign_sha256'],
                            dictionary_words_sha256=self.manifest['sha256_words_txt'],
                            category_index_sha256=descriptor['index']['sha256'])
            entries = candidate['entries']
            self.pin(campaign_id, 'approval', dict(
                schema='owned-hints-owner-approval', version=3, candidate_path=descriptor['candidate']['path'],
                expected_unique_hints=len(entries), expected_role_bindings=sum(len(row['roles']) for row in entries),
                license='CC0-1.0', approved_on='2026-11-30', decision='approved',
                owner_reviewed_all_texts=True, owner_confirms_rights=True, owner_approves_exact_texts=True,
                owner_approves_cc0_dedication=True, **bindings))
            audit_rows = [
                dict(word=row['word'], hint_sha256=hashlib.sha256(row['hint'].encode()).hexdigest(),
                     quality='pass', originality='pass', correctness='pass', no_answer_leak='pass')
                for row in entries
            ]
            self.pin(campaign_id, 'audit', dict(
                schema='owned-hints-human-audit', version=3, reviewer='Synthetic fixture', reviewed_on='2026-12-01',
                owner_approval_sha256=descriptor['approval']['sha256'],
                database_sha256=self.get(campaign_id, 'index')['source_database_sha256'],
                checked=len(entries), bad=0, entries=audit_rows, **bindings))
        self.save_contract()
        assets, evidence = multi.approved_assets(self.data, self.contract_path)
        for name, payload in assets.items():
            (self.data / name).write_bytes(payload)
        write(self.manifest_path, dict(self.manifest, owned_hints=evidence))
        return assets, evidence


class MultiCampaignOwnedHintsTest(MultiCampaignOwnedHintsFixture):
    def test_preview_has_no_publication_rights_or_assets(self):
        draft = multi.preview(self.data, self.contract_path)
        self.assertIs(draft['installable'], False)
        self.assertEqual('draft-not-for-public-release', draft['publication_status'])
        self.assertEqual(dict(T3=1, T4=2, T6=2, assignments=5, unique_targets=4),
                         draft['campaigns']['short10']['coverage'])
        self.assertEqual([], list(self.data.glob('owned_riddles*.json')))
        self.assertFalse(self.manifest_path.exists())
        with self.assertRaisesRegex(ValueError, 'short10 descriptor'):
            multi.approved_assets(self.data, self.contract_path)
        _, evidence = self.prepare_approved_fixture()
        self.assertEqual(draft['payload_inputs_sha256'], evidence['payload_inputs_sha256'])

    def test_strict_verifies_all_assets_with_independent_text_and_coverage(self):
        assets, evidence = self.prepare_approved_fixture()
        self.assertEqual(evidence, multi.verify(self.data, self.contract_path))
        self.assertEqual((assets, evidence), multi.approved_assets(self.data, self.contract_path))
        self.assertEqual(sha(self.contract_path), evidence['source_contract_sha256'])
        katers = set()
        for campaign_id, (_, asset_name) in multi.BASE_CAMPAIGN_FILES.items():
            with self.subTest(campaign=campaign_id):
                riddles = read_json(self.data / asset_name)
                self.assertEqual('CC0-1.0', riddles['license'])
                self.assertEqual(self.contract['campaigns'][campaign_id]['t4_keys'], sorted(riddles['riddles']))
                katers.add(riddles['riddles']['катер'])
                self.assertNotIn('reviewer', evidence['campaigns'][campaign_id]['audit'])
                self.assertEqual(sha(self.data / asset_name), evidence['campaigns'][campaign_id]['sha256'])
        self.assertEqual(3, len(katers))

    def test_strict_rejects_foreign_campaign_sha_and_foreign_role_with_updated_pins(self):
        self.prepare_approved_fixture()
        descriptor = self.contract['campaigns']['short10']
        original_sha = descriptor['campaign_sha256']
        descriptor['campaign_sha256'] = self.contract['campaigns']['long20']['campaign_sha256']
        self.save_contract()
        with self.assertRaisesRegex(ValueError, 'SHA-256 mismatch: campaign_short10.json'):
            multi.verify(self.data, self.contract_path)
        descriptor['campaign_sha256'] = original_sha
        candidate = self.get('short10', 'candidate')
        candidate['entries'][0]['roles'] = self.get('long20', 'candidate')['entries'][0]['roles']
        self.pin('short10', 'candidate', candidate)
        self.pin('short10', 'index', dict(self.get('short10', 'index'),
                                        candidate_sha256=descriptor['candidate']['sha256']))
        self.save_contract()
        with self.assertRaisesRegex(ValueError, 'short10: Roles differ'):
            multi.verify(self.data, self.contract_path)

    def test_strict_rejects_wrong_dictionary_hash_in_a_campaign_index(self):
        self.prepare_approved_fixture()
        index = self.get('long20', 'index')
        self.pin('long20', 'index', dict(index, words_sha256='0' * 64))
        self.save_contract()
        with self.assertRaisesRegex(ValueError, 'long20: Stale/invalid lexical index'):
            multi.verify(self.data, self.contract_path)

    def test_strict_rejects_extra_missing_or_changed_t4(self):
        assets, _ = self.prepare_approved_fixture()
        path = self.data / 'owned_riddles_short10.json'
        original = read_json(path)
        for riddles in (dict(катер=original['riddles']['катер']), dict(original['riddles'], кот='Лишняя цель'),
                        dict(original['riddles'], катер='Измененный текст загадки')):
            with self.subTest(riddles=riddles):
                write(path, dict(original, riddles=riddles))
                with self.assertRaisesRegex(ValueError, 'exact deterministic approved subset'):
                    multi.verify(self.data, self.contract_path)
        path.write_bytes(assets[path.name])
        for keys in (['катер'], ['катер', 'кот', 'крот']):
            with self.subTest(keys=keys):
                self.contract['campaigns']['short10']['t4_keys'] = keys
                self.save_contract()
                with self.assertRaisesRegex(ValueError, 'short10: T4 targets differ'):
                    multi.verify(self.data, self.contract_path)

    def test_strict_rejects_extra_or_missing_asset(self):
        assets, _ = self.prepare_approved_fixture()
        path = self.data / 'owned_riddles_long20.json'
        path.unlink()
        with self.assertRaisesRegex(ValueError, 'missing.*owned_riddles_long20'):
            multi.verify(self.data, self.contract_path)
        path.write_bytes(assets[path.name])
        (self.data / 'owned_riddles_other.json').write_bytes(assets[path.name])
        with self.assertRaisesRegex(ValueError, 'extra.*owned_riddles_other'):
            multi.verify(self.data, self.contract_path)

    def test_stale_approval_cannot_survive_a_changed_payload_input(self):
        self.prepare_approved_fixture()
        changed = self.data / 'word_familiarity.txt'
        changed.write_bytes(changed.read_bytes().replace(b'2', b'3', 1))
        self.contract['dictionary'][changed.name] = sha(changed)
        self.save_contract()
        with self.assertRaisesRegex(ValueError, 'Owner approval does not match'):
            multi.verify(self.data, self.contract_path)

    def test_strict_rejects_changed_authoring_with_updated_source_pins(self):
        self.prepare_approved_fixture()
        candidate = self.get('short10', 'candidate')
        next(row for row in candidate['entries'] if row['word'] == 'катер')['hint'] = (
            'На таком моторном судне можно быстро добраться до острова.')
        self.pin('short10', 'candidate', candidate)
        candidate_sha = self.contract['campaigns']['short10']['candidate']['sha256']
        self.pin('short10', 'index', dict(self.get('short10', 'index'), candidate_sha256=candidate_sha))
        self.save_contract()
        with self.assertRaisesRegex(ValueError, 'short10: Owner approval does not match'):
            multi.verify(self.data, self.contract_path)

    def test_strict_requires_confirmed_rights_and_complete_human_audit(self):
        self.prepare_approved_fixture()
        approval = self.get('normal15', 'approval')
        self.pin('normal15', 'approval', dict(approval, owner_confirms_rights=False))
        self.save_contract()
        with self.assertRaisesRegex(ValueError, 'normal15: Owner approval'):
            multi.verify(self.data, self.contract_path)
        self.pin('normal15', 'approval', approval)
        audit = self.get('normal15', 'audit')
        self.pin('normal15', 'audit', dict(audit, entries=audit['entries'][:-1]))
        self.save_contract()
        with self.assertRaisesRegex(ValueError, 'normal15: Human audit must cover exact package'):
            multi.verify(self.data, self.contract_path)
        (self.root / self.contract['campaigns']['normal15']['audit']['path']).unlink()
        with self.assertRaisesRegex(ValueError, 'Missing file.*normal15-audit.json'):
            multi.verify(self.data, self.contract_path)

    def test_manifest_binds_verified_evidence_one_way(self):
        _, evidence = self.prepare_approved_fixture()
        changed = dict(evidence, source_contract_sha256='0' * 64)
        write(self.manifest_path, dict(self.manifest, owned_hints=changed))
        with self.assertRaisesRegex(ValueError, 'manifest differs'):
            multi.verify(self.data, self.contract_path)
        write(self.manifest_path, dict(self.manifest, owned_hints=evidence, validation_report_sha256='8' * 64))
        self.assertEqual(evidence, multi.verify(self.data, self.contract_path))

    def test_descriptors_cannot_alias_evidence_or_escape_the_contract_directory(self):
        self.contract['campaigns']['long20']['candidate'] = self.contract['campaigns']['short10']['candidate']
        self.save_contract()
        with self.assertRaisesRegex(ValueError, 'Conflicting evidence path'):
            multi.preview(self.data, self.contract_path)
        self.contract['campaigns']['long20']['candidate']['path'] = '../other.json'
        self.save_contract()
        with self.assertRaisesRegex(ValueError, 'Invalid evidence path'):
            multi.preview(self.data, self.contract_path)

"""Verify the installed specialized campaigns and reject rehashed changes to them."""
from pathlib import Path
import shutil
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from tools import multi_campaign_package as package
from tools import new_campaign_package as extension
from tools import dictionary_additions


class NewCampaignPackageTest(unittest.TestCase):
    def test_installed_projection_rejects_changes_to_quality_and_gameplay(self):
        data = extension.ROOT / 'data'
        with tempfile.TemporaryDirectory() as temporary:
            copy = Path(temporary) / 'data'
            with dictionary_additions.approved_baseline(data, package.read_json(data / 'manifest.json')) as original:
                shutil.copytree(original, copy)
            context = extension.owner_inputs(copy)
            manifest = extension.derived_manifest(context)
            self.assertEqual(package.read_json(copy / 'manifest.json'), manifest)
            self.assertEqual((5, 64, 157), (len(manifest['campaigns']),
                             sum(row['levels'] for row in manifest['campaigns']),
                             sum(row['max_stars'] for row in manifest['campaigns'])))
            _, previous_decision = extension.trials_approval()
            self.assertEqual(previous_decision, manifest['new_campaigns'][extension.TRIALS_REVISION])
            candidate, approval, decision = extension.riddle_approval()
            self.assertEqual(decision, manifest['new_campaigns'][extension.RIDDLE_REVISION])
            self.assertEqual(decision['approval_sha256'], manifest['package_decision_sha256'])
            item = package.campaign_input(context, 'trials9')
            self.assertEqual(candidate['campaign']['sha256'], package.sha(item.campaign_path))
            self.assertEqual(['положение'], item.campaign['levels'][5]['tasks'][0]['excludedWords'])
            self.assertEqual(['роза', 'народ', 'вода', 'парад'], item.campaign['levels'][2]['tasks'][0]['targets'])
            riddles = package.read_json(item.riddles)['riddles']
            original = package.read_json(extension.REVIEW / 'final/riddles-cc0-draft.json')['riddles']
            self.assertEqual(original, {word: riddles[word] for word in original})
            self.assertEqual(approval['riddle_text_sha256'], extension.digest(riddles['парад'].encode()))
            self.assertEqual(37, sum(row['riddles']['count'] for row in manifest['campaigns']))
            quality_path = copy / 'quality_trials9.json'
            quality = package.read_json(quality_path)
            self.assertEqual([7], quality['phases']['comparison']['findings']['too_easy'])
            self.assertEqual([], quality['phases']['verification']['findings']['too_easy'])
            quality['phases']['comparison']['findings']['too_easy'] = []
            quality_path.write_bytes(package.encoded(quality))
            with self.assertRaisesRegex(ValueError, 'Quality evidence differs'):
                package.derived_entry(context, 'trials9', item)

            riddle_asset = package.read_json(item.riddles)
            riddle_asset['riddles']['парад'] += '!'
            item.riddles.write_bytes(package.encoded(riddle_asset))
            with self.assertRaisesRegex(ValueError, 'Runtime input differs from approved content: owned_riddles_trials9'):
                extension.owner_inputs(copy)
            shutil.copyfile(data / item.riddles.name, item.riddles)

            campaign_path = item.campaign_path
            campaign = package.read_json(campaign_path)
            campaign['levels'][0]['initialHintBudget'] = 5
            campaign_path.write_bytes(package.encoded(campaign))
            with self.assertRaisesRegex(ValueError, 'Runtime input differs from approved content'):
                extension.owner_inputs(copy)

    def test_dictionary_revision_rejects_rehashed_familiarity_changes(self):
        data = extension.ROOT / 'data'
        with tempfile.TemporaryDirectory() as temporary:
            copy = Path(temporary) / 'data'
            shutil.copytree(data, copy)
            manifest = package.verify(copy, production=True)
            words = (copy / 'words.txt').read_text(encoding='utf-8').splitlines()
            scores_path = copy / 'word_familiarity.txt'
            scores = scores_path.read_text(encoding='utf-8').splitlines()
            scores[words.index('хлеб')] = '0'
            scores_path.write_text('\n'.join(scores) + '\n', encoding='utf-8')
            manifest['word_familiarity']['sha256'] = package.sha(scores_path)
            dictionary_additions.write_indexes(copy, manifest)
            with self.assertRaisesRegex(ValueError, 'reviewed entry: хлеб'):
                package.verify(copy, production=True)

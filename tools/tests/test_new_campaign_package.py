"""Verify the installed specialized campaigns and reject rehashed changes to them."""
from pathlib import Path
import shutil
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from tools import multi_campaign_package as package
from tools import new_campaign_package as extension


class NewCampaignPackageTest(unittest.TestCase):
    def test_installed_projection_rejects_changes_to_quality_and_gameplay(self):
        data = extension.ROOT / 'data'
        with tempfile.TemporaryDirectory() as temporary:
            copy = Path(temporary) / 'data'
            shutil.copytree(data, copy)
            context = extension.owner_inputs(copy)
            manifest = extension.derived_manifest(context)
            self.assertEqual(package.read_json(copy / 'manifest.json'), manifest)
            self.assertEqual((5, 64, 157), (len(manifest['campaigns']),
                             sum(row['levels'] for row in manifest['campaigns']),
                             sum(row['max_stars'] for row in manifest['campaigns'])))
            candidate, decision = extension.trials_approval()
            self.assertEqual(decision, manifest['new_campaigns'][extension.TRIALS_REVISION])
            self.assertEqual(decision['approval_sha256'], manifest['package_decision_sha256'])
            item = package.campaign_input(context, 'trials9')
            self.assertEqual(candidate['campaign']['sha256'], package.sha(item.campaign_path))
            self.assertEqual(['положение'], item.campaign['levels'][5]['tasks'][0]['excludedWords'])
            quality_path = copy / 'quality_trials9.json'
            quality = package.read_json(quality_path)
            self.assertEqual([7], quality['phases']['comparison']['findings']['too_easy'])
            self.assertEqual([], quality['phases']['verification']['findings']['too_easy'])
            quality['phases']['comparison']['findings']['too_easy'] = []
            quality_path.write_bytes(package.encoded(quality))
            with self.assertRaisesRegex(ValueError, 'Quality evidence differs'):
                package.derived_entry(context, 'trials9', item)

            campaign_path = item.campaign_path
            campaign = package.read_json(campaign_path)
            campaign['levels'][0]['initialHintBudget'] = 5
            campaign_path.write_bytes(package.encoded(campaign))
            with self.assertRaisesRegex(ValueError, 'Runtime input differs from approved content'):
                extension.owner_inputs(copy)

"""Verify the installed NC-09 projection and reject rehashed changes to it."""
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
            quality_path = copy / 'quality_trials9.json'
            quality = package.read_json(quality_path)
            self.assertEqual([7], quality['phases']['comparison']['findings']['too_easy'])
            self.assertEqual([], quality['phases']['verification']['findings']['too_easy'])
            quality['phases']['comparison']['findings']['too_easy'] = []
            quality_path.write_bytes(package.encoded(quality))
            item = package.campaign_input(context, 'trials9')
            with self.assertRaisesRegex(ValueError, 'Quality evidence differs'):
                package.derived_entry(context, 'trials9', item)

            campaign_path = item.campaign_path
            campaign = package.read_json(campaign_path)
            campaign['levels'][0]['initialHintBudget'] = 5
            campaign_path.write_bytes(package.encoded(campaign))
            with self.assertRaisesRegex(ValueError, 'Runtime input differs from approved content'):
                extension.owner_inputs(copy)

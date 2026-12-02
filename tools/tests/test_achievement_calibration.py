"""Synthetic checks for the ACH-01 achievement calibration tool.

The tests use only artificial words and never read the installed dictionary,
campaign or FrequencyWords files.
"""
from collections import Counter
import json
from pathlib import Path
import sys
import tempfile
import unittest

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
import achievement_calibration as calibration


class AchievementCalibrationTest(unittest.TestCase):
    def counts(self, words):
        return {word: Counter(word) for word in words}

    def test_normalize_folds_yo_case_and_foreign_characters(self):
        self.assertEqual("еж", calibration.normalize("ЁЖ!"))
        self.assertEqual("елка", calibration.normalize("Ёлка 2"))
        self.assertEqual("", calibration.normalize("abc"))

    def test_admissible_words_use_multiset_source_exclusion_and_min_length(self):
        words = ["кот", "ток", "крот", "ко", "коса"]
        self.assertEqual(["ток"], calibration.admissible_words(
            "кот", words, self.counts(words)))

        words = ["топ", "тот", "опт", "потоп"]
        self.assertEqual(["топ", "тот", "опт"], calibration.admissible_words(
            "топот", words, self.counts(words)))

        words = ["елка", "ела", "лес", "кал"]
        self.assertEqual(["ела", "кал"], calibration.admissible_words(
            "елка", words, self.counts(words)))

    def test_share_threshold_is_ceil_and_rejects_bad_arguments(self):
        self.assertEqual(34, calibration.share_threshold(100, 1, 3))
        self.assertEqual(33, calibration.share_threshold(99, 1, 3))
        self.assertEqual(67, calibration.share_threshold(100, 2, 3))
        self.assertEqual(1, calibration.share_threshold(1, 1, 1))
        self.assertEqual(0, calibration.share_threshold(0, 1, 3))
        for args in ((-1, 1, 3), (10, 0, 0), (10, 2, 1), (10, -1, 3)):
            with self.assertRaises(ValueError):
                calibration.share_threshold(*args)

    def test_ratio_cell_marks_zero_familiar_and_threshold_above_familiar(self):
        self.assertEqual("5 (н/д)", calibration.ratio_cell(5, 0))
        self.assertEqual("5 (50.0%)", calibration.ratio_cell(5, 10))
        self.assertEqual("12 (120.0%!)", calibration.ratio_cell(12, 10))

    def test_familiarity_requires_one_value_per_word_and_only_zero_to_three(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "word_familiarity.txt"
            path.write_text("3\n2\n", encoding="utf-8")
            with self.assertRaises(calibration.CalibrationError):
                calibration.load_familiarity(path, ["кот", "ток", "крот"])
            path.write_text("3\n4\n2\n", encoding="utf-8")
            with self.assertRaises(calibration.CalibrationError):
                calibration.load_familiarity(path, ["кот", "ток", "крот"])
            path.write_text("3\n2\n1\n", encoding="utf-8")
            values, _ = calibration.load_familiarity(path, ["кот", "ток", "крот"])
            self.assertEqual([3, 2, 1], values)

    def test_dictionary_rejects_duplicates_and_noncanonical_words(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "words.txt"
            path.write_text("кот\nкот\n", encoding="utf-8")
            with self.assertRaises(calibration.CalibrationError):
                calibration.load_dictionary(path)
            path.write_text("кот\nёж\n", encoding="utf-8")
            with self.assertRaises(calibration.CalibrationError):
                calibration.load_dictionary(path)
            path.write_text("кот\nкрот\n", encoding="utf-8")
            words, _ = calibration.load_dictionary(path)
            self.assertEqual(["кот", "крот"], words)

    def test_campaign_requires_strict_rm(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "campaign.json"
            campaign = dict(version=2, countMinLength=4, levels=[dict(
                number=1, word="кот", requiredStars=1, stage=1,
                tasks=[dict(id="t1", type="T1", n=1), dict(id="t2", type="T2", letter="к", n=1)])])
            path.write_text(json.dumps(campaign, ensure_ascii=False), encoding="utf-8")
            with self.assertRaises(calibration.CalibrationError):
                calibration.load_campaign(path, ["кот", "ток"])

    def test_analyze_level_counts_availability_and_empty_pool(self):
        source = "абвгдежзиклмнопрст"
        words = ["абв", "абвг", "абвгдеж", "абвгдежз", "абвгдежзи", "абвгдежзик"]
        familiar = {word: (2 if word in {"абвгдеж", "абвгдежзи"} else 1)
                    for word in words}
        level = dict(number=1, word=source, requiredStars=1,
                     tasks=[dict(id="t1", type="T1", n=1)])
        row = calibration.analyze_level(
            level, words, familiar, self.counts(words))
        self.assertEqual(6, row["total"])
        self.assertEqual(5, row["total4"])
        self.assertEqual(2, row["familiar"])
        self.assertEqual(4, row["long7"])
        self.assertEqual(2, row["long7Familiar"])
        self.assertEqual(2, row["long9"])
        self.assertEqual(1, row["long9Familiar"])
        self.assertEqual(1, row["thresholds"]["1/8"])
        self.assertEqual(2, row["thresholds"]["1/3"])
        self.assertFalse(row["targetAvailable"]["LONG_WORD_MASTER"])
        self.assertTrue(row["currentAvailable"]["LONG_WORD_MASTER"])
        self.assertTrue(row["targetAvailable"]["GIANT"])

        with self.assertRaises(calibration.CalibrationError):
            calibration.analyze_level(
                dict(number=1, word="кот", requiredStars=1,
                     tasks=[dict(id="t1", type="T1", n=1)]),
                ["кот"], {"кот": 3}, self.counts(["кот"]))

    def test_manifest_hashes_and_counts_are_checked(self):
        words = "кот\nток\n"
        familiarity = "3\n2\n"
        campaign = '{"levels": []}'
        words_sha = calibration.sha256_text(words)
        manifest = {
            "words": 2,
            "sha256_words_txt": words_sha,
            "campaign_source": {"sha256": calibration.sha256_text(campaign)},
            "word_familiarity": {
                "sha256": calibration.sha256_text(familiarity),
                "word_count": 2,
                "words_sha256": words_sha,
            },
        }
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "manifest.json"
            path.write_text(json.dumps(manifest), encoding="utf-8")
            calibration.verify_manifest(path, words, familiarity, campaign)

            broken = dict(manifest)
            broken["words"] = 3
            path.write_text(json.dumps(broken), encoding="utf-8")
            with self.assertRaises(calibration.CalibrationError):
                calibration.verify_manifest(path, words, familiarity, campaign)

            broken = json.loads(json.dumps(manifest))
            broken["word_familiarity"]["word_count"] = 3
            path.write_text(json.dumps(broken), encoding="utf-8")
            with self.assertRaises(calibration.CalibrationError):
                calibration.verify_manifest(path, words, familiarity, campaign)


if __name__ == "__main__":
    unittest.main()

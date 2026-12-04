"""Synthetic checks for the ACH-01 achievement calibration tool.

The tests use only artificial words and never read the installed dictionary,
campaign or FrequencyWords files.
"""
from collections import Counter
from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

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


class CatalogCalibrationTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.directory = Path(directory.name)
        self.report = self.directory / "report.json"

    def write_json(self, filename, data):
        path = self.directory / filename
        path.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
        return path

    def write_dictionary(self, words):
        words_path = self.directory / "words.txt"
        familiarity_path = self.directory / "word_familiarity.txt"
        words_path.write_text("".join(word + "\n" for word in sorted(words)), encoding="utf-8")
        familiarity_path.write_text("3\n" * len(words), encoding="utf-8")
        return words_path, familiarity_path

    def write_campaign(self, filename, sources):
        return self.write_json(filename, {"version": 2, "maxStars": len(sources), "levels": [
            {"number": index, "word": word, "requiredStars": 1,
             "tasks": [{"type": "T1", "id": f"t1_{index}", "n": 1}]}
            for index, word in enumerate(sources, 1)
        ]})

    def run_cli(self, *args):
        output, error = StringIO(), StringIO()
        with redirect_stdout(output), redirect_stderr(error):
            status = calibration.main([*map(str, args), "--json", str(self.report)])
        return status, output.getvalue(), error.getvalue()

    def test_loose_staging_keeps_input_and_share_pools_separate(self):
        words, familiarity = self.write_dictionary(
            ["аб", "абв", "абг", "абвг", "абвгд", "кл", "клмн"])
        short = self.write_campaign("short.json", ["абвгд"])
        long = self.write_campaign("long.json", ["клмн"])
        args = ("--words", words, "--familiarity", familiarity,
                "--staging-campaign", "short10", short, "--staging-campaign", "long20", long)
        status, markdown, error = self.run_cli(*args)
        self.assertEqual(0, status, error)
        self.assertIn("**staging**", markdown)
        self.assertNotIn("**installed**", markdown)
        data = json.loads(self.report.read_text(encoding="utf-8"))
        self.assertIs(data["installable"], False)
        self.assertEqual(["short10", "long20"], list(data["campaigns"]))
        first = data["campaigns"]["short10"]["levels"][0]
        self.assertEqual((4, 3, 1, 4, 3), tuple(first[k] for k in (
            "total2", "total", "total4", "familiar2", "familiar")))
        self.assertEqual(1, first["shareThresholds"]["EXPLORER"])
        self.assertEqual({"achievement": "EXPERT", "remainingWords": 1}, first["nextShareGoal"])
        self.assertEqual(4, first["availableCount"])
        self.assertEqual(list(calibration.ACTIVE_ACHIEVEMENTS), list(first["targetAvailable"]))
        second = data["campaigns"]["long20"]["levels"][0]
        self.assertEqual((1, 0, 0), (second["total2"], second["total"], second["availableCount"]))
        self.assertTrue(all(goal is None for goal in second["shareThresholds"].values()))
        self.assertIsNone(second["nextShareGoal"])
        self.assertIsNone(data["normalDiff"])
        self.assertEqual(calibration.sha256_bytes(short.read_bytes()),
                         data["campaigns"]["short10"]["input"]["sha256"])
        self.assertEqual(2, self.run_cli(*args, "--write", calibration.ACTIVE_REPORT)[0])

    def test_next_goal_waits_at_threshold_and_counts_only_unique_pool_words(self):
        pool = ["аб", "абв", "абг", "авг", "бвг", "абвг", "абвд", "агд", "бгд", "вгд"]
        found = ["аб", "гд", " АБВ! ", "абв", "чужое"]
        self.assertEqual({"achievement": "EXPERT", "remainingWords": 1},
                         calibration.next_share_goal(pool, found))
        found.append("абг")
        self.assertIsNone(calibration.next_share_goal(pool, found))
        self.assertEqual({"achievement": "EXPLORER", "remainingWords": 1},
                         calibration.next_share_goal(pool, found, {"EXPERT", "COLLECTOR"}))
        self.assertIsNone(calibration.next_share_goal(["ёж"], ["еж"]))
        self.assertIsNone(calibration.next_share_goal(pool, (), calibration.SHARE_AWARDS))

    def catalog_fixture(self):
        sources = [letter * 8 for letter in "абвгдежзик"]
        words, familiarity = self.write_dictionary(sources)
        campaign = self.write_campaign("campaign_short10.json", sources)
        digest = lambda path: calibration.sha256_bytes(path.read_bytes())
        manifest = {
            "words": len(sources),
            "sha256_words_txt": digest(words),
            "word_familiarity": {"sha256": digest(familiarity), "word_count": len(sources),
                                 "words_sha256": digest(words)},
            "campaigns": [{"id": "short10", "profile": "short10-all-stars-v1",
                           "title_key": "campaign_short", "levels": 10, "max_stars": 10,
                           "campaign": {"path": campaign.name, "sha256": digest(campaign)}}],
        }
        return manifest, campaign

    def test_catalog_verifies_hashes_of_exact_bytes_and_counts(self):
        manifest, campaign = self.catalog_fixture()
        path = self.write_json("manifest.json", manifest)
        status, report, error = self.run_cli("--manifest", path)
        self.assertEqual(0, status, error)
        self.assertIn("**staging**", report)
        self.assertIn(calibration.sha256_bytes(path.read_bytes()), report)
        manifest["campaigns"][0]["max_stars"] += 1
        self.write_json(path.name, manifest)
        self.assertIn("max_stars", self.run_cli("--manifest", path)[2])
        manifest["campaigns"][0]["max_stars"] -= 1
        self.write_json(path.name, manifest)
        with campaign.open("ab") as stream:
            stream.write(b"\r\n")
        self.assertIn("SHA-256 кампании", self.run_cli("--manifest", path)[2])
        campaign.write_bytes(campaign.read_bytes()[:-2])
        words = self.directory / "words.txt"
        words.write_bytes(words.read_bytes().replace(b"\n", b"\r\n"))
        self.assertIn("SHA-256 words.txt", self.run_cli("--manifest", path)[2])

    def test_installed_catalog_uses_all_descriptors_in_manifest_order(self):
        manifest, short = self.catalog_fixture()
        short_sources = [row["word"] for row in json.loads(short.read_text())["levels"]]
        normal_sources = [letter * 8 for letter in "лмнопрстуфхцчшщ"]
        words, familiarity = self.write_dictionary(short_sources + normal_sources)
        normal = self.write_campaign("campaign.json", normal_sources)
        normal_entry = {"id": "normal15", "profile": "normal15-all-stars-v1",
                        "title_key": "campaign_normal", "levels": 15, "max_stars": 15,
                        "campaign": {"path": normal.name,
                                     "sha256": calibration.sha256_bytes(normal.read_bytes())}}
        manifest["campaigns"].append(normal_entry)
        manifest["words"] = 25
        manifest["sha256_words_txt"] = calibration.sha256_bytes(words.read_bytes())
        manifest["word_familiarity"] = {"word_count": 25, "words_sha256": manifest["sha256_words_txt"],
                                        "sha256": calibration.sha256_bytes(familiarity.read_bytes())}
        manifest["campaign_source"] = {key: normal_entry[key] for key in ("profile", "levels", "max_stars")}
        manifest["campaign_source"]["sha256"] = normal_entry["campaign"]["sha256"]
        self.write_json("manifest.json", manifest)
        baseline = self.write_json("baseline.json", {"campaign": {"levels": [
            {"word": word, "achievementBaseline": {
                "admissibleWordCount": 0, "candidatesAtLeast7Letters": 0, "candidatesAtLeast9Letters": 0,
                "available": [], "shareThresholds": dict.fromkeys(calibration.SHARE_AWARDS),
            }}
            for word in normal_sources
        ]}})
        output = self.directory.parent / f"{self.directory.name}-calibration.json"
        self.addCleanup(output.unlink, missing_ok=True)
        self.report = output
        with patch.object(calibration, "DATA", self.directory), patch.object(calibration, "NORMAL_BASELINE", baseline):
            status, markdown, error = self.run_cli()
            self.assertEqual(0, status, error)
            self.assertIn("**installed**", markdown)
            self.assertIn("## Изменения Обычной", markdown)
            data = json.loads(output.read_text(encoding="utf-8"))
            self.assertEqual(["short10", "normal15"], list(data["campaigns"]))
            self.assertEqual(15, len(data["normalDiff"]["levels"]))
            manifest["campaign_source"]["sha256"] = "0" * 64
            self.write_json("manifest.json", manifest)
            self.assertIn("алиас Обычной расходится", self.run_cli()[2])

    def test_catalog_rejects_bad_descriptor_and_duplicates(self):
        manifest, _ = self.catalog_fixture()
        descriptor = manifest["campaigns"][0]
        for bad in (
            dict(descriptor, levels=True), dict(descriptor, id=[]),
            dict(descriptor, profile="unknown"), dict(descriptor, titleKey="extra"),
            {key: value for key, value in descriptor.items() if key != "campaign"},
            dict(descriptor, campaign=dict(descriptor["campaign"], path="../campaign_short10.json")),
            dict(descriptor, campaign=dict(descriptor["campaign"], sha256="wrong")),
            dict(descriptor, campaign=dict(descriptor["campaign"], extra=True)),
        ):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                calibration.campaign_catalog({"campaigns": [bad]}, self.directory)
        for entries in ([], [descriptor, descriptor], [descriptor, dict(descriptor, id="copy")]):
            with self.subTest(entries=entries), self.assertRaises(calibration.CalibrationError):
                calibration.campaign_catalog({"campaigns": entries}, self.directory)
        path = self.directory / "duplicate.json"
        path.write_text('{"campaigns": [], "campaigns": []}', encoding="utf-8")
        self.assertIn("повторяющееся поле", self.run_cli("--manifest", path)[2])

    def test_normal_diff_uses_frozen_snapshot_and_reports_award_changes(self):
        path = self.write_json("baseline.json", {"campaign": {"levels": [{
            "word": "абвгдежзик", "achievementBaseline": {
                "admissibleWordCount": 4, "candidatesAtLeast7Letters": 3,
                "candidatesAtLeast9Letters": 1, "available": ["NO_HINTS", *calibration.SHARE_AWARDS,
                                                              "LONG_WORD"],
                "shareThresholds": {"EXPERT": 1, "COLLECTOR": 1, "EXPLORER": 2},
            },
        }]}})
        words = ["аб", "абв", "абвгдеж", "абвгдежз", "абвгдежзи", "абвгдежк", "абвгдежзк", "бвгдежзик"]
        level = {"number": 1, "word": "абвгдежзик", "requiredStars": 1, "tasks": [{}]}
        row = calibration.analyze_level(level, words, dict.fromkeys(words, 0),
                                        {word: Counter(word) for word in words}, historical=False)
        with patch.object(calibration, "NORMAL_BASELINE", path):
            delta = calibration.normal_diff([row])["levels"][0]
            with self.assertRaises(calibration.CalibrationError):
                calibration.normal_diff([])
        self.assertEqual({"total2": 4, "total3": 3, "long7": 3, "long9": 2, "availableCount": 2},
                         delta["delta"])
        self.assertEqual(["LONG_WORD_MASTER", "GIANT"], delta["addedAwards"])
        self.assertEqual({"before": 2, "after": 3}, delta["shareThresholds"]["EXPLORER"])


if __name__ == "__main__":
    unittest.main()

"""Compare all active campaigns in SPEC with the installed manifest and JSON."""
import json
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]
SPEC = ROOT / "docs" / "SPEC.md"
DATA = ROOT / "data"

CAMPAIGN_ROW = re.compile(r"^\|\s*([^|]+?)\s*\|\s*`(\w+)`\s*\|"
                          r"(?:\s*\d+\s*\|){6}$")
WORD_COUNT = re.compile(r"\*\*(\d[\d ]*) слов(?:о|а)?\*\*")
LEVEL_ROW = re.compile(r"^\|\s*(\d+)\s*\|\s*(\d+)\s*\|\s*(\d+)\s*\|\s*(\d+)\s*\|\s*([^|]+?)\s*\|$")
STAGE_ROW = re.compile(r"^\|\s*(\d+)\s*\|\s*(\d+)[–-](\d+)\s*\|$")
TOTAL = re.compile(r"Итого:.*?R\b.*?=\s*(\d+).*?M\b.*?=\s*(\d+)")
FINALE = re.compile(r"уровень\s*(\d+).*?при\s*(\d+)\s*из\s*(\d+).*?\(R=(\d+),\s*M=(\d+)\)")
MASTER = re.compile(r"собраны все\s*(\d+)\s*из\s*(\d+)\s*звёзд")


class SpecCampaignNumbersTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.manifest = json.loads((DATA / "manifest.json").read_text(encoding="utf-8"))
        cls.catalog = cls.manifest["campaigns"]
        cls.campaigns = {
            entry["id"]: json.loads((DATA / entry["campaign"]["path"]).read_text(encoding="utf-8"))
            for entry in cls.catalog
        }
        cls.campaign = cls.campaigns["normal15"]
        cls.spec = SPEC.read_text(encoding="utf-8")

    def rows(self, pattern):
        return [m for line in self.spec.splitlines() if (m := pattern.match(line))]

    def test_all_campaigns_match_manifest_and_spec(self):
        names = {"short10": "Короткая", "normal15": "Обычная", "long20": "Длинная",
                 "themes10": "Путешествие по темам", "trials9": "Девять испытаний"}
        self.assertEqual(list(names), [entry["id"] for entry in self.catalog])
        rows = self.rows(CAMPAIGN_ROW)
        self.assertEqual([(name, key) for key, name in names.items()], [row.groups() for row in rows])
        for row, entry in zip(rows, self.catalog):
            with self.subTest(campaign=entry["id"]):
                campaign = self.campaigns[entry["id"]]
                levels = campaign["levels"]
                required = sum(level["requiredStars"] for level in levels)
                maximum = sum(len(level["tasks"]) for level in levels)
                self.assertEqual((len(levels), maximum), (entry["levels"], entry["max_stars"]))
                self.assertTrue(all(1 <= len(level["tasks"]) == level["requiredStars"] <= 5
                                    for level in levels))
                riddles = sum(len(task["targets"]) for level in levels
                              for task in level["tasks"] if task["type"] == "T4")
                self.assertEqual(entry["riddles"]["count"], riddles)
                numbers = tuple(int(cell) for cell in row[0].split("|")[3:-1])
                self.assertEqual((len(levels), len(campaign["stages"]), required, maximum,
                                  riddles, levels[-1]["requiredStars"]), numbers)

    def test_dictionary_count_matches_spec(self):
        count = self.manifest["words"]
        self.assertEqual(count, len((DATA / "words.txt").read_bytes().splitlines()))
        self.assertEqual([count, count], [int(row[1].replace(" ", "")) for row in self.rows_in_text()])

    def rows_in_text(self):
        return WORD_COUNT.finditer(self.spec)

    def test_level_table_matches_campaign(self):
        rows = self.rows(LEVEL_ROW)
        levels = self.campaign["levels"]
        self.assertEqual(len(levels), len(rows), "SPEC level count differs from campaign.json")
        self.assertEqual(15, len(rows), "SPEC must list exactly the 15 Ordinary levels")
        stage_by_level = {
            number: stage["number"]
            for stage in self.campaign["stages"]
            for number in range(stage["firstLevel"], stage["lastLevel"] + 1)
        }
        for row, level in zip(rows, levels):
            number, stage, required, maximum, word = row.groups()
            self.assertEqual((number, stage, word),
                             (str(level["number"]), str(stage_by_level[level["number"]]), level["word"]))
            self.assertEqual(str(level["requiredStars"]), required)
            self.assertEqual(str(len(level["tasks"])), maximum, "M must equal the task count")
        self.assertEqual(49, sum(int(r.group(3)) for r in rows), "SPEC R sum differs from campaign.json")
        self.assertEqual(49, sum(int(r.group(4)) for r in rows), "SPEC M sum differs from campaign.json")

    def test_stages_match_campaign(self):
        rows = self.rows(STAGE_ROW)
        stages = self.campaign["stages"]
        self.assertEqual(len(stages), len(rows), "SPEC stage count differs from campaign.json")
        self.assertEqual(6, len(rows), "SPEC must list exactly the 6 Ordinary visual groups")
        for row, stage in zip(rows, stages):
            self.assertEqual(tuple(int(g) for g in row.groups()),
                             (stage["number"], stage["firstLevel"], stage["lastLevel"]))

    def test_summary_numbers_match_campaign(self):
        total = TOTAL.search(self.spec)
        self.assertIsNotNone(total, "SPEC must state the R and M totals")
        self.assertEqual((49, 49), (int(total.group(1)), int(total.group(2))))

        finale = FINALE.search(self.spec)
        self.assertIsNotNone(finale, "SPEC must state the finale level and threshold")
        last = self.campaign["levels"][-1]
        self.assertEqual((str(last["number"]), str(last["requiredStars"]), str(len(last["tasks"]))),
                         (finale.group(1), finale.group(2), finale.group(3)))
        self.assertEqual((finale.group(2), finale.group(3)), (finale.group(4), finale.group(5)))

        master = MASTER.search(self.spec)
        self.assertIsNotNone(master, "SPEC must state the Master threshold")
        self.assertEqual((49, 49), (int(master.group(1)), int(master.group(2))))


if __name__ == "__main__":
    unittest.main()

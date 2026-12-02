#!/usr/bin/env python3
"""ACH-01: воспроизводимая калибровка достижений на установленных данных.

Скрипт читает только `data/words.txt`, `data/campaign.json`,
`data/word_familiarity.txt` и `data/manifest.json`. Он не меняет словарь,
кампанию, пороги, сохранения или production-код. Множество допустимых слов
повторяет `AchievementRules.admissibleWords`/`WordIndex.findBuildable`:
уникальные нормализованные слова от трёх букв, каждая буква не чаще, чем в
исходном слове, само исходное слово исключено. Ограничения T1/T2/T3/T4 не
применяются: это общий пул ответов уровня.

Узнаваемость 2–3 — частотный сигнал FrequencyWords, а не доказательство
знания игроком. Скрипт печатает Markdown-отчёт либо записывает его через
`--write`. Сеть, сторонние библиотеки и Android SDK не нужны.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ALPHABET = "абвгдежзийклмнопрстуфхцчшщъыьэюя"
MIN_WORD_LENGTH = 3
MAX_WORD_LENGTH = 30
FAMILIAR_MIN = 2

# Порядок и названия соответствуют LevelAchievement.active в :core.
ACTIVE_ACHIEVEMENTS = (
    "NO_HINTS",
    "EXPERT",
    "COLLECTOR",
    "EXPLORER",
    "LONG_WORD",
    "LONG_WORD_MASTER",
    "GIANT",
)

# Старые действующие, альтернативные и утверждённые для ACH-02 доли.
OLD_SHARES = ((1, 3), (1, 2), (2, 3))
ALTERNATIVE_SHARES = ((1, 5), (1, 4), (1, 3))
TARGET_SHARES = ((1, 8), (1, 5), (1, 3))
ALL_SHARES = tuple(dict.fromkeys(OLD_SHARES + ALTERNATIVE_SHARES + TARGET_SHARES))


class CalibrationError(ValueError):
    """Входные данные не позволяют построить достоверный отчёт."""


def normalize(raw: str) -> str:
    """Как Alphabet.normalize: нижний регистр, ё→е, только русские буквы."""
    return "".join(ch for ch in raw.lower().replace("ё", "е") if ch in ALPHABET)


def sha256_bytes(body: bytes) -> str:
    return hashlib.sha256(body).hexdigest()


def sha256_text(text: str) -> str:
    return sha256_bytes(text.encode("utf-8"))


def read_text(path: Path) -> str:
    try:
        return path.read_text(encoding="utf-8")
    except OSError as error:
        raise CalibrationError(f"не удалось прочитать {path}: {error}") from error
    except UnicodeDecodeError as error:
        raise CalibrationError(f"{path}: файл не в кодировке UTF-8") from error


def load_dictionary(path: Path) -> tuple[list[str], str]:
    text = read_text(path)
    words = text.splitlines()
    if not words:
        raise CalibrationError(f"{path}: пустой словарь")
    if any(not word for word in words):
        raise CalibrationError(f"{path}: пустая строка внутри словаря")
    if len(set(words)) != len(words):
        raise CalibrationError(f"{path}: повторяющиеся слова")
    bad = next((word for word in words if word != normalize(word)), None)
    if bad is not None:
        raise CalibrationError(f"{path}: неканоническое слово {bad!r}")
    bad = next((word for word in words
                if not MIN_WORD_LENGTH <= len(word) <= MAX_WORD_LENGTH), None)
    if bad is not None:
        raise CalibrationError(f"{path}: недопустимая длина слова {bad!r}")
    if words != sorted(words):
        raise CalibrationError(f"{path}: словарь не отсортирован")
    return words, text


def load_familiarity(path: Path, words: list[str]) -> tuple[list[int], str]:
    text = read_text(path)
    lines = text.splitlines()
    if len(lines) != len(words):
        raise CalibrationError(
            f"{path}: {len(lines)} строк узнаваемости для {len(words)} слов")
    values: list[int] = []
    for number, line in enumerate(lines, 1):
        if line not in {"0", "1", "2", "3"}:
            raise CalibrationError(
                f"{path}:{number}: ожидалась цифра 0–3, получено {line!r}")
        values.append(int(line))
    return values, text


def load_campaign(path: Path, words: list[str]) -> tuple[dict, str]:
    text = read_text(path)
    try:
        campaign = json.loads(text)
    except json.JSONDecodeError as error:
        raise CalibrationError(f"{path}: некорректный JSON: {error}") from error
    levels = campaign.get("levels")
    if not isinstance(levels, list) or not levels:
        raise CalibrationError(f"{path}: нет уровней")
    word_set = set(words)
    numbers: list[int] = []
    for level in levels:
        if not isinstance(level, dict):
            raise CalibrationError(f"{path}: уровень не является объектом")
        number = level.get("number")
        if type(number) is not int or number <= 0:
            raise CalibrationError(f"{path}: неверный номер уровня {number!r}")
        numbers.append(number)
        word = level.get("word")
        if not isinstance(word, str) or not word:
            raise CalibrationError(f"L{number}: нет исходного слова")
        if word != normalize(word):
            raise CalibrationError(f"L{number}: исходное слово не нормализовано")
        if word not in word_set:
            raise CalibrationError(f"L{number}: исходного слова {word!r} нет в словаре")
        tasks = level.get("tasks")
        if not isinstance(tasks, list) or not tasks:
            raise CalibrationError(f"L{number}: нет заданий")
        required = level.get("requiredStars")
        if type(required) is not int or required != len(tasks):
            raise CalibrationError(
                f"L{number}: строгий инвариант R=M нарушен "
                f"(R={required!r}, M={len(tasks)})")
    if len(set(numbers)) != len(numbers):
        raise CalibrationError(f"{path}: повторяющиеся номера уровней")
    if numbers != list(range(1, len(numbers) + 1)):
        raise CalibrationError(f"{path}: уровни должны идти подряд с 1")
    if campaign.get("version") != 2:
        raise CalibrationError(f"{path}: ожидается версия кампании 2")
    return campaign, text


def verify_manifest(manifest_path: Path, words_text: str, familiarity_text: str,
                    campaign_text: str) -> dict:
    text = read_text(manifest_path)
    try:
        manifest = json.loads(text)
    except json.JSONDecodeError as error:
        raise CalibrationError(f"{manifest_path}: некорректный JSON: {error}") from error
    words_sha = sha256_text(words_text)
    if manifest.get("sha256_words_txt") != words_sha:
        raise CalibrationError("manifest: SHA-256 words.txt не совпадает")
    word_count = len(words_text.splitlines())
    if manifest.get("words") != word_count:
        raise CalibrationError("manifest: число слов не совпадает с words.txt")
    campaign_sha = sha256_text(campaign_text)
    source = manifest.get("campaign_source")
    if not isinstance(source, dict) or source.get("sha256") != campaign_sha:
        raise CalibrationError("manifest: SHA-256 campaign.json не совпадает")
    familiarity = manifest.get("word_familiarity")
    if not isinstance(familiarity, dict):
        raise CalibrationError("manifest: нет метаданных word_familiarity")
    if familiarity.get("sha256") != sha256_text(familiarity_text):
        raise CalibrationError("manifest: SHA-256 word_familiarity.txt не совпадает")
    if familiarity.get("word_count") != word_count:
        raise CalibrationError("manifest: число слов узнаваемости не совпадает")
    if familiarity.get("words_sha256") != words_sha:
        raise CalibrationError("manifest: words_sha256 узнаваемости не совпадает")
    return manifest


def share_threshold(total: int, numerator: int, denominator: int) -> int:
    """ceil(total * numerator / denominator) без плавающей точки."""
    if type(total) is not int or total < 0:
        raise ValueError("total должен быть неотрицательным целым")
    if type(numerator) is not int or type(denominator) is not int:
        raise ValueError("числитель и знаменатель должны быть целыми")
    if numerator < 0 or denominator <= 0 or numerator > denominator:
        raise ValueError("доля должна удовлетворять 0 <= numerator <= denominator")
    return (total * numerator + denominator - 1) // denominator


def admissible_words(source: str, words: list[str],
                     counts: dict[str, Counter]) -> list[str]:
    source_counts = Counter(source)
    return [word for word in words
            if word != source and len(word) >= MIN_WORD_LENGTH
            and not (counts[word] - source_counts)]


def analyze_level(level: dict, words: list[str], familiar: dict[str, int],
                  counts: dict[str, Counter]) -> dict:
    source = level["word"]
    all_words = admissible_words(source, words, counts)
    total = len(all_words)
    if total == 0:
        raise CalibrationError(f"L{level['number']}: нет ни одного допустимого слова")
    familiar_words = [word for word in all_words if familiar[word] >= FAMILIAR_MIN]
    long7 = [word for word in all_words if len(word) >= 7]
    long7_familiar = [word for word in long7 if familiar[word] >= FAMILIAR_MIN]
    long9 = [word for word in all_words if len(word) >= 9]
    long9_familiar = [word for word in long9 if familiar[word] >= FAMILIAR_MIN]
    required = level["requiredStars"]
    maximum = len(level["tasks"])
    thresholds = {(n, d): share_threshold(total, n, d) for n, d in ALL_SHARES}
    target = {
        "NO_HINTS": total > 0 and required > 0,
        "EXPERT": total > 0,
        "COLLECTOR": total > 0,
        "EXPLORER": total > 0,
        "LONG_WORD": len(long7) >= 1,
        "LONG_WORD_MASTER": len(long7) >= 6,
        "GIANT": len(long9) >= 2,
    }
    current = {
        "NO_HINTS": total > 0 and required > 0,
        "EXPERT": total > 0,
        "COLLECTOR": total > 0,
        "EXPLORER": total > 0,
        "LONG_WORD": len(long7) >= 1,
        "LONG_WORD_MASTER": len(long7) >= 3,
        "GIANT": len(long9) >= 1,
    }
    return {
        "number": level["number"],
        "word": source,
        "requiredStars": required,
        "maxStars": maximum,
        "total": total,
        "total4": sum(len(word) >= 4 for word in all_words),
        "familiar": len(familiar_words),
        "long7": len(long7),
        "long7Familiar": len(long7_familiar),
        "long9": len(long9),
        "long9Familiar": len(long9_familiar),
        "thresholds": {f"{n}/{d}": value for (n, d), value in thresholds.items()},
        "targetAvailable": target,
        "currentAvailable": current,
        "long7Words": long7,
        "long7FamiliarWords": long7_familiar,
        "long9Words": long9,
        "long9FamiliarWords": long9_familiar,
        "admissible": all_words,
    }


def analyze(words: list[str], familiarity: list[int], campaign: dict,
            manifest: dict, inputs: dict) -> dict:
    familiar = dict(zip(words, familiarity))
    counts = {word: Counter(word) for word in words}
    levels = [analyze_level(level, words, familiar, counts)
              for level in campaign["levels"]]
    union = set().union(*(set(level["admissible"]) for level in levels))
    total = sum(level["total"] for level in levels)
    familiar_total = sum(level["familiar"] for level in levels)
    threshold_sums = {}
    campaign_ceil = {}
    for n, d in TARGET_SHARES:
        threshold_sums[f"{n}/{d}"] = sum(level["thresholds"][f"{n}/{d}"]
                                        for level in levels)
        campaign_ceil[f"{n}/{d}"] = share_threshold(total, n, d)
    return {
        "levels": levels,
        "campaign": {
            "levels": len(levels),
            "requiredStars": sum(level["requiredStars"] for level in levels),
            "maxStars": sum(level["maxStars"] for level in levels),
            "total": total,
            "total4": sum(level["total4"] for level in levels),
            "familiar": familiar_total,
            "unique": len(union),
            "long7": sum(level["long7"] for level in levels),
            "long7Familiar": sum(level["long7Familiar"] for level in levels),
            "long9": sum(level["long9"] for level in levels),
            "long9Familiar": sum(level["long9Familiar"] for level in levels),
            "targetThresholdSums": threshold_sums,
            "targetCampaignCeil": campaign_ceil,
        },
        "inputs": inputs,
        "manifest": {
            "words": manifest.get("words"),
            "campaignSha256": manifest.get("campaign_source", {}).get("sha256"),
        },
    }


def load_analysis(words_path: Path = ROOT / "data/words.txt",
                  campaign_path: Path = ROOT / "data/campaign.json",
                  familiarity_path: Path = ROOT / "data/word_familiarity.txt",
                  manifest_path: Path = ROOT / "data/manifest.json") -> dict:
    words, words_text = load_dictionary(words_path)
    familiarity, familiarity_text = load_familiarity(familiarity_path, words)
    campaign, campaign_text = load_campaign(campaign_path, words)
    manifest = verify_manifest(manifest_path, words_text, familiarity_text, campaign_text)
    inputs = {
        "words": {"path": "data/words.txt", "sha256": sha256_text(words_text),
                  "count": len(words)},
        "campaign": {"path": "data/campaign.json", "sha256": sha256_text(campaign_text),
                     "count": len(campaign["levels"])},
        "familiarity": {"path": "data/word_familiarity.txt",
                        "sha256": sha256_text(familiarity_text),
                        "count": len(familiarity)},
        "manifest": {"path": "data/manifest.json",
                     "sha256": sha256_bytes(manifest_path.read_bytes())},
    }
    return analyze(words, familiarity, campaign, manifest, inputs)


def fmt_int(value: int) -> str:
    return f"{value:,}".replace(",", " ")


def ratio_cell(threshold: int, familiar: int) -> str:
    if familiar == 0:
        return f"{threshold} (н/д)"
    ratio = threshold / familiar * 100
    mark = "!" if threshold > familiar else ""
    return f"{threshold} ({ratio:.1f}%{mark})"


def availability_mark(available: bool, count: int | None = None) -> str:
    value = "да" if available else "—"
    return f"{value} ({count})" if count is not None else value


def level_list(levels: list[dict], predicate) -> str:
    values = [f"L{level['number']}" for level in levels if predicate(level)]
    return ", ".join(values) if values else "нет"


def words_by_level(levels: list[dict], field: str) -> str:
    rows = [f"L{level['number']}: {', '.join(level[field])}"
            for level in levels if level[field]]
    return "; ".join(rows) if rows else "нет"


def render_threshold_table(levels: list[dict], shares: tuple[tuple[int, int], ...],
                           title: str) -> list[str]:
    lines = [f"### {title}", ""]
    header = "| L | Слово | " + " | ".join(
        f"{n}/{d}: порог (доля знакомых)" for n, d in shares) + " |"
    separator = "|---:|---|---:|" + "---:|" * len(shares)
    lines.extend([header, separator])
    for level in levels:
        cells = [ratio_cell(level["thresholds"][f"{n}/{d}"], level["familiar"])
                 for n, d in shares]
        lines.append(
            f"| {level['number']} | {level['word']} | "
            + " | ".join(cells) + " |")
    lines.append("")
    return lines


def render_report(data: dict) -> str:
    levels = data["levels"]
    campaign = data["campaign"]
    inputs = data["inputs"]
    lines: list[str] = []
    add = lines.append

    add("# Калибровка достижений на окончательном словаре и кампании (ACH-01)")
    add("")
    add("Отчёт сформирован `tools/achievement_calibration.py` из установленных "
        "`data/words.txt`, `data/campaign.json`, `data/word_familiarity.txt` и "
        "`data/manifest.json`. Числа не заданы вручную и не взяты из прежних "
        "снимков. Это **расчёт целевой калибровки** для ACH-02/03; пороги и "
        "правило бесплатной первой буквы T4 ещё не внедрены.")
    add("")
    add("## Входы и предусловия")
    add("")
    add("| Вход | SHA-256 | Объём |")
    add("|---|---|---:|")
    for key, label in (("words", "`data/words.txt`"),
                       ("campaign", "`data/campaign.json`"),
                       ("familiarity", "`data/word_familiarity.txt`"),
                       ("manifest", "`data/manifest.json`")):
        item = inputs[key]
        amount = f"{fmt_int(item['count'])}" if "count" in item else "—"
        add(f"| {label} | `{item['sha256']}` | {amount} |")
    add("")
    add(f"- Уровней: **{campaign['levels']}**; сумма R/M: "
        f"**{campaign['requiredStars']}/{campaign['maxStars']}**.")
    add("- На каждом уровне проверен строгий инвариант `requiredStars == len(tasks)` "
        "(R=M). Нарушение останавливает расчёт; установленную кампанию дополнительно "
        "проверяет `Short15ProductionCampaignTest.installedCampaignHasFifteenLevelsSixStagesAndEveryTaskType`.")
    add("- `STRAIGHT_A` не входит в семь активных видов: `LevelAchievement.active` "
        "строится по `isActive`, а `STRAIGHT_A` исключён из выдачи, `available`, "
        "счётчиков и интерфейса. Это подтверждает "
        "`AchievementRulesTest.straightAIsNeverGrantedAvailableOrCounted`.")
    add("- Совпадение пулов Python и Kotlin на установленных данных проверяет "
        "`Short15ProductionCampaignTest.achievementCalibrationTotalsMatchInstalledDictionary`.")
    add("- SHA-256 словаря, кампании и узнаваемости сверены с `data/manifest.json`; "
        "число строк узнаваемости равно числу слов, значения только 0–3.")
    add("")
    add("## Метод")
    add("")
    add("- Слова нормализуются как в игре: нижний регистр, ё→е, только русские буквы.")
    add("- Допустимые слова уровня — уникальные слова словаря от 3 букв, каждая буква "
        "не чаще, чем в исходном слове; исходное слово исключено. Это общий пул "
        "`GameState.allWords`/`AchievementRules.admissibleWords`, без ограничений "
        "T1/T2/T3/T4 и без отдельных списков заданий.")
    add("- Узнаваемость: 0 — словоформы нет в FrequencyWords, 1 — редкое, 2 — обычное, "
        "3 — частое. «Знакомые» ниже — только категории 2–3. Это приближение по "
        "частотному списку, а не доказательство знания игроком.")
    add("- Порог доли — `ceil(total * numerator / denominator)`, целочисленно, без "
        "плавающей точки. В скобках — отношение порога к числу знакомых слов; "
        "`!` означает, что порог больше знакомых, `н/д` — знакомых ноль.")
    add("- Целевая доступность ACH-02: `EXPERT` 1/8, `COLLECTOR` 1/5, `EXPLORER` 1/3; "
        "`LONG_WORD` при ≥1 слове от 7 букв, `LONG_WORD_MASTER` при ≥6 словах от "
        "7 букв (получение за 3), `GIANT` при ≥2 словах от 9 букв (получение за 1). "
        "Целевое `NO_HINTS` ACH-03 разрешает бесплатную первую букву T4; блокирует "
        "только оплаченная подсказка. Это ещё не реализовано.")
    add("")
    add("## Пул ответов и длинные слова")
    add("")
    add("| L | Исходное слово | R/M | Всего ≥3 | ≥4 | Знакомых 2–3 | ≥7 | ≥7 знакомых | ≥9 | ≥9 знакомых |")
    add("|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|")
    for level in levels:
        add(f"| {level['number']} | {level['word']} | "
            f"{level['requiredStars']}/{level['maxStars']} | "
            f"{fmt_int(level['total'])} | {fmt_int(level['total4'])} | "
            f"{fmt_int(level['familiar'])} | {fmt_int(level['long7'])} | "
            f"{fmt_int(level['long7Familiar'])} | {fmt_int(level['long9'])} | "
            f"{fmt_int(level['long9Familiar'])} |")
    add("")
    add("Суммы по уровням не являются уникальными словами кампании: пулы "
        "пересекаются. Уникальных слов в объединении — "
        f"**{fmt_int(campaign['unique'])}**.")
    add("")
    lines.extend(render_threshold_table(levels, OLD_SHARES,
                                        "Старые доли (1/3, 1/2, 2/3)"))
    lines.extend(render_threshold_table(levels, ALTERNATIVE_SHARES,
                                        "Альтернативные доли (1/5, 1/4, 1/3)"))
    lines.extend(render_threshold_table(levels, TARGET_SHARES,
                                        "Утверждённые целевые доли ACH-02 (1/8, 1/5, 1/3)"))
    add("## Доступность семи активных видов (цель ACH-02/03)")
    add("")
    add("| L | NO_HINTS* | EXPERT | COLLECTOR | EXPLORER | LONG_WORD | LONG_WORD_MASTER | GIANT |")
    add("|---:|---|---|---|---|---|---|---|")
    for level in levels:
        available = level["targetAvailable"]
        add(f"| {level['number']} | {availability_mark(available['NO_HINTS'])} | "
            f"{availability_mark(available['EXPERT'])} | "
            f"{availability_mark(available['COLLECTOR'])} | "
            f"{availability_mark(available['EXPLORER'])} | "
            f"{availability_mark(available['LONG_WORD'], level['long7'])} | "
            f"{availability_mark(available['LONG_WORD_MASTER'], level['long7'])} | "
            f"{availability_mark(available['GIANT'], level['long9'])} |")
    add("")
    add("`*` Целевое `NO_HINTS` ACH-03: уровень пройден без оплаченных подсказок; "
        "бесплатная первая буква T4 разрешена. Сейчас в коде условие иное "
        "(`hints.shownSteps > 0 || hints.paidUnits > 0`), поэтому таблица показывает "
        "целевую доступность, а не уже внедрённую. Доступность долевых видов "
        "означает непустой пул; длинных — выполнение целевого минимума кандидатов.")
    add("")
    add("### Длинные достижения: цель и фактическая реализация до ACH-02")
    add("")
    add("| L | ≥7 | Мастер: цель ≥6 | Мастер: сейчас ≥3 | ≥9 | Гигант: цель ≥2 | Гигант: сейчас ≥1 |")
    add("|---:|---:|---|---:|---|---|")
    for level in levels:
        target = level["targetAvailable"]
        current = level["currentAvailable"]
        add(f"| {level['number']} | {level['long7']} | "
            f"{availability_mark(target['LONG_WORD_MASTER'])} | "
            f"{availability_mark(current['LONG_WORD_MASTER'])} | "
            f"{level['long9']} | {availability_mark(target['GIANT'])} | "
            f"{availability_mark(current['GIANT'])} |")
    add("")
    add("## Диагностика")
    add("")
    master_unavailable = level_list(
        levels, lambda level: not level["targetAvailable"]["LONG_WORD_MASTER"])
    giant_unavailable = level_list(
        levels, lambda level: not level["targetAvailable"]["GIANT"])
    add(f"- `LONG_WORD_MASTER` недоступен по целевому минимуму ≥6 кандидатов: "
        f"**{master_unavailable}**. `LONG_WORD` доступен на всех уровнях: "
        f"минимум кандидатов — {min(level['long7'] for level in levels)}.")
    giant_min = min((level["long9"] for level in levels
                     if level["targetAvailable"]["GIANT"]), default=0)
    add(f"- `GIANT` недоступен по целевому минимуму ≥2 кандидатов: "
        f"**{giant_unavailable}**. На остальных уровнях минимум — {giant_min}.")
    add("")
    rare_long = [level for level in levels if level["long7"] <= 3]
    if rare_long:
        add("- Редкие цели `LONG_WORD`/`LONG_WORD_MASTER` (≤3 слова от 7 букв): "
            + words_by_level(rare_long, "long7Words") + ".")
    rare_giant = [level for level in levels
                  if level["targetAvailable"]["GIANT"] and level["long9"] <= 2]
    if rare_giant:
        add("- Редкие доступные цели `GIANT` (ровно 2 слова от 9 букв): "
            + words_by_level(rare_giant, "long9Words") + ".")
    add("")
    master_short = [level for level in levels if level["long7Familiar"] < 3]
    giant_short = [level for level in levels if level["long9Familiar"] < 1]
    if master_short:
        detail = ", ".join(
            f"L{level['number']} ({level['long7Familiar']} знакомых"
            f"{'; цель доступна' if level['targetAvailable']['LONG_WORD_MASTER'] else '; цель недоступна'})"
            for level in master_short)
        add(f"- Для `LONG_WORD_MASTER` меньше 3 знакомых слов от 7 букв: {detail}. "
            "Это диагностика: игрок может найти и незнакомые слова, скрытого "
            "правила выдачи нет.")
    if giant_short:
        detail = ", ".join(
            f"L{level['number']} ({level['long9Familiar']} знакомых"
            f"{'; цель доступна' if level['targetAvailable']['GIANT'] else '; цель недоступна'})"
            for level in giant_short)
        add(f"- Для `GIANT` нет знакомых слов от 9 букв: {detail}.")
    add("")
    shortfalls = []
    for level in levels:
        for n, d in TARGET_SHARES:
            threshold = level["thresholds"][f"{n}/{d}"]
            if level["familiar"] and threshold > level["familiar"]:
                shortfalls.append(
                    f"L{level['number']} {n}/{d}: {threshold} > "
                    f"{level['familiar']} знакомых")
    if shortfalls:
        add("- Целевой порог доли превышает число знакомых слов: "
            + "; ".join(shortfalls) + ". Это риск узнаваемости, а не "
            "техническая недостижимость: порог всё равно не больше всего пула.")
    else:
        add("- Все целевые пороги долей не превышают число знакомых слов.")
    add("")
    add("### Явно несбалансированные случаи")
    add("")
    master_detail = ", ".join(
        f"L{level['number']} (≥7: {level['long7']})"
        for level in levels if not level["targetAvailable"]["LONG_WORD_MASTER"])
    giant_detail = ", ".join(
        f"L{level['number']} (≥9: {level['long9']})"
        for level in levels if not level["targetAvailable"]["GIANT"])
    add(f"- `LONG_WORD_MASTER` недоступен при малом числе длинных слов: "
        f"{master_detail or 'нет'}. Цель требует ≥6 кандидатов, поэтому награда "
        "не показывается, хотя отдельные длинные слова на уровне есть.")
    add(f"- `GIANT` недоступен при менее чем двух словах от 9 букв: "
        f"{giant_detail or 'нет'}. Награда не показывается, даже если одно "
        "слово технически можно найти.")
    if rare_giant:
        rare_giant_detail = "; ".join(
            f"L{level['number']}: {', '.join(level['long9Words'])}"
            for level in rare_giant)
        add(f"- `GIANT` доступен при минимальных двух кандидатах: "
            f"{rare_giant_detail}. Это узкие, но допустимые цели.")
    add("- Уровни с доступным длинным достижением, но без знакомых кандидатов "
        "указаны выше: награда может требовать незнакомого слова. Это не "
        "меняет выдачу и не является скрытым фильтром.")
    add("")
    add("## Итоговые знаменатели кампании")
    add("")
    add("| Показатель | Значение |")
    add("|---|---:|")
    add(f"| Уровней | {campaign['levels']} |")
    add(f"| R / M | {campaign['requiredStars']} / {campaign['maxStars']} |")
    add(f"| Сумма допустимых слов по уровням (≥3) | {fmt_int(campaign['total'])} |")
    add(f"| Сумма слов ≥4 | {fmt_int(campaign['total4'])} |")
    add(f"| Уникальных слов в объединении | {fmt_int(campaign['unique'])} |")
    add(f"| Сумма знакомых 2–3 | {fmt_int(campaign['familiar'])} |")
    add(f"| Сумма ≥7 / знакомых ≥7 | {fmt_int(campaign['long7'])} / {fmt_int(campaign['long7Familiar'])} |")
    add(f"| Сумма ≥9 / знакомых ≥9 | {fmt_int(campaign['long9'])} / {fmt_int(campaign['long9Familiar'])} |")
    add("")
    add("| Целевая доля | Сумма порогов по уровням | ceil по сумме слов | Доля от знакомых по сумме порогов |")
    add("|---|---:|---:|---:|")
    for n, d in TARGET_SHARES:
        key = f"{n}/{d}"
        total_threshold = campaign["targetThresholdSums"][key]
        familiar = campaign["familiar"]
        ratio = "н/д" if familiar == 0 else f"{total_threshold / familiar * 100:.1f}%"
        add(f"| {key} | {fmt_int(total_threshold)} | "
            f"{fmt_int(campaign['targetCampaignCeil'][key])} | {ratio} |")
    add("")
    add("Сумма порогов по уровням — сколько слов нужно найти за кампанию при "
        "поуровневом округлении вверх. `ceil` по сумме слов меньше из-за "
        "округления и не является правилом игры: достижения выдаются на каждом "
        "уровне отдельно.")
    add("")
    add("## Выводы")
    add("")
    add(f"- Все {campaign['levels']} уровней имеют непустой пул допустимых слов; "
        "технически недостижимых уровней по этому критерию нет.")
    add(f"- Долевые цели 1/8, 1/5, 1/3 технически выполнимы на всех уровнях: "
        "порог не больше полного пула. Риск узнаваемости — в уровнях, где порог "
        "близок к числу знакомых или превышает его (см. диагностику).")
    add(f"- `LONG_WORD_MASTER` по целевому минимуму недоступен на уровнях "
        f"{master_unavailable}; это не ошибка данных, а следствие малого числа "
        f"длинных слов. `GIANT` недоступен на уровнях {giant_unavailable} по той "
        "же причине.")
    add("- На уровнях с доступным `LONG_WORD_MASTER`, но менее чем тремя знакомыми "
        "длинными словами, награда может требовать незнакомого слова; это "
        "диагностический риск, пороги не меняются.")
    add("- `NO_HINTS` по целевому правилу ACH-03 доступен на всех уровнях с "
        "непустым пулом; фактическая реализация до ACH-03 всё ещё блокирует "
        "бесплатную ступень T4 и здесь не считается внедрённой.")
    add("- `STRAIGHT_A` не входит в активное множество ни на одном уровне и не "
        "участвует в суммах; семь активных видов сохраняются.")
    add("")
    add("## Ограничения метода")
    add("")
    add("- Узнаваемость — частотный сигнал FrequencyWords, а не проверка знания: "
        "категории 2–3 могут включать незнакомые игроку слова и пропускать "
        "известные редкие. Все выводы о «знакомых» — приближение.")
    add("- Учитывается только общий ввод: ограничения T1/T2/T3/T4, списки T6, "
        "исключения T3 и бесплатная ступень T4 не моделируются.")
    add("- Суммы по уровням не уникальны; для кампании приведено и объединение "
        "пулов. Числа зависят от SHA-256 входов и должны пересчитываться после "
        "любого изменения словаря или кампании.")
    add("- Расчёт не проверяет игровое время, бюджет подсказок, субъективную "
        "сложность и фактическое прохождение игроком. Пороги в этой задаче не "
        "меняются.")
    add("")
    add("## Синтетические проверки")
    add("")
    add("`tools/tests/test_achievement_calibration.py` проверяет на синтетических "
        "данных: кратность букв, ё→е, исключение исходного слова, минимальную "
        "длину, округление вверх, пустой пул, неверную длину метаданных "
        "узнаваемости, недопустимые значения и нарушение R=M. Тесты не читают "
        "рабочий словарь и не создают отдельную тестовую инфраструктуру.")
    add("")
    add("## Воспроизведение")
    add("")
    add("```bash")
    add("python3 tools/achievement_calibration.py")
    add("python3 tools/achievement_calibration.py --write docs/ACHIEVEMENT_CALIBRATION.md")
    add("python3 -m unittest discover -s tools/tests -p test_achievement_calibration.py")
    add("bash ./gradlew :core:test --tests "
        "'com.example.sostavslova.core.AchievementRulesTest' --tests "
        "'com.example.sostavslova.core.Short15ProductionCampaignTest' --console=plain")
    add("bash orchestrator/run.sh --check docs")
    add("```")
    add("")
    add("`--json PATH` сохраняет те же данные в машинно-читаемом виде. Скрипт "
        "работает офлайн, не использует сторонние библиотеки и не пишет в `data/`.")
    add("")
    return "\n".join(lines)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--words", type=Path, default=ROOT / "data/words.txt")
    parser.add_argument("--campaign", type=Path, default=ROOT / "data/campaign.json")
    parser.add_argument("--familiarity", type=Path,
                        default=ROOT / "data/word_familiarity.txt")
    parser.add_argument("--manifest", type=Path, default=ROOT / "data/manifest.json")
    parser.add_argument("--write", type=Path,
                        help="записать Markdown-отчёт в указанный файл")
    parser.add_argument("--json", type=Path,
                        help="записать машинно-читаемые данные в указанный файл")
    args = parser.parse_args(argv)
    try:
        data = load_analysis(args.words, args.campaign, args.familiarity, args.manifest)
        report = render_report(data)
        if args.json is not None:
            args.json.parent.mkdir(parents=True, exist_ok=True)
            args.json.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n",
                                 encoding="utf-8")
        if args.write is not None:
            args.write.parent.mkdir(parents=True, exist_ok=True)
            args.write.write_text(report, encoding="utf-8")
        else:
            sys.stdout.write(report)
        return 0
    except (OSError, ValueError) as error:
        print(f"BLOCKED: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())

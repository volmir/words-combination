"""Approved MC-C05 inputs for the shared dictionary staging build."""

import csv
from collections import Counter
import gzip
import json
from urllib.parse import quote

import build_dictionary as dictionary
import campaign_profiles
from achievement_calibration import FAMILIAR_MIN, LONG_AWARDS, SHARE_AWARDS, share_threshold
from campaign_rules import MIN_INPUT_LENGTH, MIN_TASK_LENGTH, task_accepted, task_needed
from game_data_providers import atomic_json, json_digest


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def read_approval(path, approval, manifest_path, manifest, config_path):
    owner = approval["ownerApproval"]
    if (approval["schemaVersion"] != 1 or approval["approved"] is not True
            or owner["candidateVersion"] != approval["candidateVersion"]
            or json_digest({k: v for k, v in approval.items() if k != "packageSha256"})
            != approval["packageSha256"]):
        raise ValueError("Нужен утверждённый пакет MC-C05 с совпадающим SHA-256")

    inputs = approval["inputSha256"]
    for name, digest in inputs.items():
        if dictionary.sha256_file(path.parent / name) != digest:
            raise ValueError(f"Вход MC-C05 не совпадает с утверждённым SHA-256: {name}")
    if "amendment" in owner:
        check_exclusion_amendment(approval, read_json(path.parent / "LEX_DECISION.json"))
    elif owner["statement"] != f'Утверждаю {approval["candidateVersion"]}':
        raise ValueError("В пакете MC-C05 нет подтверждения версии владельцем")
    if (dictionary.sha256_file(manifest_path) != inputs["../../data/manifest.json"]
            or dictionary.sha256_file(config_path) != inputs["../../tools/selection_config.json"]):
        raise ValueError("MC-C05 требует принятый базис LEX-05 и его конфигурацию")
    legacy = read_json(path.parent / "../../tools/dictionary_editorial_lex05.json")
    previous = manifest["selection"]["editorial_layer"]
    if (previous["task"] != "LEX-05"
            or previous["sha256"] != inputs["../../tools/dictionary_editorial_lex05.json"]
            or any(previous[key] != legacy[key] for key in
                   ("baseline_manifest_sha256", "decision_sha256", "packet_sha256"))):
        raise ValueError("Манифест не подтверждает принятый слой LEX-05")
    return legacy


def check_exclusion_amendment(approval, previous):
    """Apply an explicit owner exclusion to the exact previously approved decision."""
    owner = approval["ownerApproval"]
    amendment = owner["amendment"]
    exclusions = amendment["excludeFromAdditions"]
    prior = previous["decision"]
    expected = dict(prior,
                    add3plus=[word for word in prior["add3plus"] if word not in exclusions],
                    excludeFromAdditions=sorted(set(prior["excludeFromAdditions"]) | set(exclusions)))
    payload = {key: value for key, value in approval.items() if key not in ("ownerApproval", "packageSha256")}
    if (not owner["statement"].strip() or not exclusions
            or not set(exclusions) <= set(prior["add3plus"])
            or amendment["previousPackageSha256"] != previous["packageSha256"]
            or approval["decision"] != expected
            or approval["projectedDictionaryWords"] != previous["projectedDictionaryWords"] - len(set(exclusions))
            or approval["inputSha256"].keys() != previous["inputSha256"].keys() | {"LEX_DECISION.json"}
            or any(approval["inputSha256"][key] != digest for key, digest in previous["inputSha256"].items())
            or owner["candidatePackageSha256"] != json_digest(payload)):
        raise ValueError("Поправка MC-C05 выходит за рамки утверждённых исключений")


def approved_provenance(path, dump, add3, add2):
    """Verify the exact selected noun sense in each approved source row."""
    expected = {}
    for table, additions in (("LEX_ADDITIONS.tsv", add3), ("TWO_LETTER_CANDIDATE.tsv", add2)):
        with (path.parent / table).open(encoding="utf-8", newline="") as source:
            rows = {row["word"]: row for row in csv.DictReader(source, delimiter="\t")
                    if row["status"] == "ADD"}
        for word in sorted(additions):
            row = rows.get(word)
            if not row or row["source_license"] != "CC-BY-SA-4.0":
                raise ValueError(f"Нет утверждённого источника Kaikki для {word}")
            line, sense = map(int, row["evidence_sense"].split("#"))
            if line < 1 or sense < 1 or line in expected:
                raise ValueError(f"Некорректная ссылка на строку или значение Kaikki для {word}")
            expected[line] = (word, sense, row["kaikki_title_line"].split(";"), row["source_url"])

    sources = {}
    opener = gzip.open if str(dump).endswith(".gz") else open
    with opener(dump, "rt", encoding="utf-8") as source:
        for line, raw in enumerate(source, 1):
            if line not in expected:
                continue
            word, sense, titles, url = expected[line]
            entry = json.loads(raw)
            title = entry.get("word", "")
            senses = entry.get("senses", [])
            canonical_url = "https://ru.wiktionary.org/wiki/" + quote(title, safe="")
            if (entry.get("lang_code") != "ru" or entry.get("lang") != "Русский"
                    or entry.get("pos") != "noun" or title != title.lower()
                    or dictionary.fold(title) != word or f"{title}@{line}:noun" not in titles
                    or url != canonical_url or sense > len(senses)
                    or "form-of" in senses[sense - 1].get("tags", ()) or senses[sense - 1].get("form_of")):
                raise ValueError(f"Строка Kaikki {line}, значение {sense}, не подтверждает {word}")
            sources[word] = [{"title": title, "line": line, "source": url}]
            if len(sources) == len(expected):
                break
    if missing := (add3 | add2) - sources.keys():
        raise ValueError("В дампе не найдены утверждённые строки: " + ", ".join(sorted(missing)))
    return sources


def stage_metadata(stage, notices_path, manifest, baseline_manifest, decision_path, approval,
                   add3, add2, removals):
    """Keep installed campaign rights attached exclusively to the original dictionary."""
    manifest.pop("campaign_source")
    manifest.pop("owned_riddles")
    manifest.update(minLen=MIN_INPUT_LENGTH, installable=False)
    notices = stage / notices_path.name
    notices.write_bytes(notices_path.read_bytes() + (
        "\nОбщий словарь-кандидат MC-D01. Поверх принятого слоя LEX-05 применено\n"
        f"решение {approval['candidateVersion']}: добавлено {len(add3)} заголовков 3+\n"
        f"и {len(add2)} двухбуквенных существительных, удалено {len(removals)} слов.\n"
        "Точные строки Kaikki для добавлений указаны в word_sources.jsonl.gz.\n"
        "Лицензии словарных данных и сигнала узнаваемости указаны выше.\n"
    ).encode("utf-8"))
    manifest["selection"]["multi_campaign_editorial_layer"] = {
        "task": "MC-D01",
        "baseline_manifest_sha256": dictionary.sha256_file(baseline_manifest),
        "decision_file_sha256": dictionary.sha256_file(decision_path),
        "approved_candidate_sha256": approval["ownerApproval"]["candidatePackageSha256"],
        "decision_package_sha256": approval["packageSha256"],
        "added_3plus": len(add3),
        "added_two_letter_nouns": len(add2),
        "removed": len(removals),
        "notices_sha256": dictionary.sha256_file(notices),
    }


def audit_pools(stage, baseline, source_decision, campaign, profile_id, before, after):
    """Recount the accepted 45 source pools and check every installed Ordinary task."""
    profile = campaign_profiles.get(profile_id)
    if source_decision["ordinary_unchanged_check"]["words"] != [row["word"] for row in campaign["levels"]]:
        raise ValueError("Исходники Обычной не совпадают с решением MC-C02")
    levels = [("normal15", row["number"], row["word"], row) for row in campaign["levels"]]
    new_levels = source_decision["candidate_sources"]
    expected_order = [("short10", i) for i in range(1, 11)] + [("long20", i) for i in range(1, 21)]
    if ([row["source"] for row in new_levels] != source_decision["approved_sources"]
            or [(row["campaign"], int(row["position"])) for row in new_levels] != expected_order):
        raise ValueError("Порядок новых исходников не совпадает с решением MC-C02")
    levels.extend((row["campaign"], int(row["position"]), row["source"], None) for row in new_levels)
    counts = {word: Counter(word) for word in before | after}
    old_scores = (baseline / "word_familiarity.txt").read_text(encoding="utf-8").splitlines()
    new_scores = (stage / "word_familiarity.txt").read_text(encoding="utf-8").splitlines()
    before_familiar = {word for word, score in zip(sorted(before), old_scores) if int(score) >= FAMILIAR_MIN}
    after_familiar = {word for word, score in zip(sorted(after), new_scores) if int(score) >= FAMILIAR_MIN}
    rows = []
    for campaign_id, number, source, level in levels:
        letters = counts[source]
        pool = {word for word, needed in counts.items() if word != source and not needed - letters}
        old, new = pool & before, pool & after
        old_tasks = {word for word in old if len(word) >= MIN_TASK_LENGTH}
        new_tasks = {word for word in new if len(word) >= MIN_TASK_LENGTH}
        row = dict(campaign=campaign_id, number=number, source=source,
                   added=sorted(new - old), removed=sorted(old - new),
                   lengths={str(limit): [sum(len(word) >= limit for word in current)
                                         for current in (old, new)] for limit in range(2, 10)},
                   familiar_3plus=[len(old_tasks & before_familiar), len(new_tasks & after_familiar)],
                   initials_3plus=[len({word[0] for word in current}) for current in (old_tasks, new_tasks)],
                   share_thresholds={award: [share_threshold(len(current), *ratio)
                                             for current in (old_tasks, new_tasks)]
                                     for award, ratio in SHARE_AWARDS.items()},
                   long_achievements={award: [sum(len(word) >= length for word in current) >= needed
                                              for current in (old_tasks, new_tasks)]
                                      for award, (length, needed, _) in LONG_AWARDS.items()})
        if level is not None:
            row["tasks"] = []
            if level["requiredStars"] != len(level["tasks"]) or not set(level.get("excludedHintTargets", ())) <= new_tasks:
                raise ValueError(f"Дефект Обычной O{number:02}: звёзды или исключения")
            for task in level["tasks"]:
                kind = task["type"]
                prior = task_accepted(task, old, campaign["countMinLength"])
                current = task_accepted(task, new, campaign["countMinLength"])
                needed = task_needed(task)
                num, den = campaign_profiles.reserve_fraction(profile, number, kind)
                reserve = (needed * num + den - 1) // den
                if kind == "T4":
                    reserve = needed
                elif kind == "T6":
                    reserve = campaign_profiles.t6_reserve(profile)
                elif kind == "T3" and (task["hintTarget"] not in current
                                       or task["hintTarget"] in level.get("excludedHintTargets", ())):
                    raise ValueError(f"Дефект Обычной O{number:02}: цель {task['id']}")
                if prior - current or len(current) < max(needed, reserve):
                    raise ValueError(f"Дефект Обычной O{number:02}: пул {task['id']}")
                row["tasks"].append(dict(id=task["id"], type=kind, before=len(prior), after=len(current),
                                         added=sorted(current - prior), needed=needed, reserve=reserve))
        rows.append(row)
    atomic_json(stage / "pool_impact.json", {"installable": False, "levels": rows})

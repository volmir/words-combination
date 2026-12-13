#!/usr/bin/env python3
"""Проверить и транзакционно установить staged-пакет кампаний с резервной копией."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import sys
import tempfile
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
ROOT = TOOLS.parent
sys.path.insert(0, str(TOOLS))
sys.path.insert(0, str(ROOT))

import build_game_data as game  # noqa: E402
from game_data_providers import atomic_json  # noqa: E402
from campaign_profiles import ALL_STARS_PROFILE, has_all_stars  # noqa: E402
from build_word_familiarity import thresholds_from  # noqa: E402

PROFILE = "short15-release-v1"
REQUIRED_LEVELS = 15
ARTIFACTS = (
    "words.txt",
    "word_sources.jsonl.gz",
    "word_familiarity.txt",
    "levels.json",
    "golden_search.json",
    "owned_riddles.json",
    "campaign.json",
    "manifest.json",
)
EVIDENCE = ("validation_report.json", "quality_report.json", "SHA256SUMS")
GEN05_DIAGNOSTIC_DECISION = ROOT / "docs/dictionary_campaign_review/INT-03-gen-05-owner-decision.json"
STAGE_NAMES = (
    (1, 1, 3),
    (2, 4, 5),
    (3, 6, 8),
    (4, 9, 10),
    (5, 11, 13),
    (6, 14, 15),
)


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with Path(path).open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def read_json(path: Path):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def read_checksums(path: Path) -> dict[str, str]:
    values: dict[str, str] = {}
    for number, line in enumerate(Path(path).read_text(encoding="utf-8").splitlines(), 1):
        line = line.strip()
        if not line:
            continue
        parts = line.split()
        if len(parts) != 2 or len(parts[0]) != 64 or any(c not in "0123456789abcdef" for c in parts[0]):
            raise ValueError(f"Некорректная строка SHA256SUMS {number}")
        digest, name = parts
        if Path(name).name != name or name in values:
            raise ValueError(f"Повтор или недопустимое имя в SHA256SUMS: {name}")
        values[name] = digest
    return values


def verify_campaign(campaign: dict, *, profile: str = PROFILE) -> None:
    levels = campaign.get("levels")
    stages = campaign.get("stages")
    if campaign.get("version") != 2 or campaign.get("countMinLength") != 4:
        raise ValueError("campaign.json не является короткой кампанией v2")
    if not isinstance(levels, list) or len(levels) != REQUIRED_LEVELS:
        raise ValueError(f"Ожидалось {REQUIRED_LEVELS} уровней")
    if [level.get("number") for level in levels] != list(range(1, REQUIRED_LEVELS + 1)):
        raise ValueError("Уровни должны идти подряд с 1")
    actual_stages = [(s.get("number"), s.get("firstLevel"), s.get("lastLevel")) for s in stages or []]
    if actual_stages != list(STAGE_NAMES):
        raise ValueError("Ожидались шесть этапов [3,2,3,2,3,2]")
    stars = 0
    task_ids = set()
    for level in levels:
        number = level["number"]
        expected_stage = next(stage for stage, first, last in STAGE_NAMES if first <= number <= last)
        if level.get("stage") != expected_stage:
            raise ValueError(f"Уровень {number}: неверный этап")
        tasks = level.get("tasks")
        if not isinstance(tasks, list) or not 1 <= len(tasks) <= 5:
            raise ValueError(f"Уровень {number}: неверное число заданий")
        required = level.get("requiredStars")
        if type(required) is not int or not 1 <= required <= len(tasks):
            raise ValueError(f"Уровень {number}: неверный порог R")
        if profile == ALL_STARS_PROFILE and not has_all_stars(level):
            raise ValueError(f"Уровень {number}: требуется R=M")
        seen = set()
        for task in tasks:
            task_type = task.get("type")
            if task_type not in {f"T{i}" for i in range(1, 8)}:
                raise ValueError(f"Уровень {number}: неизвестный тип задания")
            if task_type in seen:
                raise ValueError(f"Уровень {number}: тип задания повторяется")
            seen.add(task_type)
            task_id = task.get("id")
            if not isinstance(task_id, str) or not task_id or task_id != task_id.strip() or task_id in task_ids:
                raise ValueError(f"Уровень {number}: недопустимый или повторный ID задания")
            task_ids.add(task_id)
        stars += len(tasks)
    max_stars = campaign.get("maxStars")
    if max_stars not in (None, stars):
        raise ValueError("maxStars в кампании не совпадает с числом заданий")
    if stars <= 0:
        raise ValueError("Кампания должна содержать хотя бы одну звезду")


def verify_familiarity(directory: Path, manifest: dict, word_count: int) -> None:
    name = "word_familiarity.txt"
    body = (directory / name).read_bytes()
    block = manifest.get("word_familiarity") or {}
    config = TOOLS / "selection_config.json"
    frequency = (manifest.get("selection") or {}).get("frequency_source") or {}
    if (len(body) != 2 * word_count or any(value not in b"0123" for value in body[::2]) or
            body[1::2] != b"\n" * word_count or block.get("file") != name or
            block.get("sha256") != hashlib.sha256(body).hexdigest() or
            block.get("words_sha256") != manifest["sha256_words_txt"] or
            type(block.get("word_count")) is not int or block["word_count"] != word_count or
            block.get("config_file_sha256") != sha256(config) or
            block.get("thresholds") != thresholds_from(read_json(config)) or
            block.get("frequency_source") != frequency or
            block.get("license") != "CC-BY-SA-3.0" or frequency.get("license") != block["license"]):
        raise ValueError("Узнаваемость отсутствует или не соответствует словарю и manifest")


def verify_gen05_diagnostic(package, quality, sums, validation_inputs):
    decision = read_json(GEN05_DIAGNOSTIC_DECISION)
    mode = "gen05-diagnostic-owner-approved"
    if quality.get("mode") != mode and validation_inputs["candidate"] != decision["campaign"]["sha256"]:
        return
    if (decision.get("mode") != mode or decision.get("manual_qa") != "INT-05" or
            sums["quality_report.json"] != sha256(GEN05_DIAGNOSTIC_DECISION)):
        raise ValueError("Отчёт качества должен воспроизводить решение владельца для пакета INT-02")
    name = "simulation_report.json"
    if sums.get(name) != decision["hashes"][name]:
        raise ValueError("SHA-256 отчёта GEN-05 не совпадает с решением владельца")
    report = read_json(package / name)
    expected = dict(validation_inputs, familiarity=sums["word_familiarity.txt"])
    levels = report.get("levels", [])
    if (report.get("schema") != "campaign-simulation-report-v1" or report.get("mode") != "approved-runtime" or
            report.get("status") != "out_of_bounds" or report.get("installable") is not False or
            report["status"] != decision["gen05"]["status"] or
            any(report.get("inputs", {}).get(key) != value for key, value in expected.items()) or
            [level.get("level") for level in levels] != list(range(1, REQUIRED_LEVELS + 1)) or
            [level["level"] for level in levels if level.get("deviations")] != decision["gen05"]["failed_levels"]):
        raise ValueError("Диагностика GEN-05 не соответствует проверенному пакету INT-02")


def verify_package(package: Path, *, contract_path: Path | None = None, production=False) -> dict:
    """Проверить staged-пакет до любой записи. Возвращает сведения для manifest."""
    package = Path(package).resolve()
    if not package.is_dir():
        raise ValueError("Каталог пакета не найден")
    from tools import multi_campaign_package as multi
    manifest = multi.read_json(multi.regular(package, "manifest.json"))
    if multi.is_multi(package, manifest):
        checksums_sha = sha256(multi.regular(package, "SHA256SUMS"))
        manifest = multi.verify(package, contract_path, production=production)
        if sha256(package / "SHA256SUMS") != checksums_sha:
            raise ValueError("SHA256SUMS изменился во время проверки пакета")
        normal = next(row for row in manifest["campaigns"] if row["id"] == "normal15")
        return dict(package=package, manifest=manifest, multi=True, words=manifest["words"],
                    checksums_sha256=checksums_sha,
                    campaign_sha256=normal["campaign"]["sha256"])
    if production:
        from tools.build_owned_hints import production_contract
        contract_path = production_contract(contract_path)
    for name in (*ARTIFACTS, *EVIDENCE):
        if not (package / name).is_file():
            raise ValueError(f"В пакете нет обязательного файла: {name}")
    sums = read_checksums(package / "SHA256SUMS")
    for name in (*ARTIFACTS, "validation_report.json", "quality_report.json"):
        if name not in sums:
            raise ValueError(f"SHA256SUMS не содержит {name}")
    for name, expected in sums.items():
        if sha256(package / name) != expected:
            raise ValueError(f"SHA-256 не совпал: {name}")

    campaign = read_json(package / "campaign.json")
    profile = (manifest.get("campaign_source") or {}).get("profile")
    if profile not in (PROFILE, ALL_STARS_PROFILE) or (production and profile != ALL_STARS_PROFILE):
        raise ValueError("Неизвестный либо неподходящий production-профиль однокампанийного пакета")
    verify_campaign(campaign, profile=profile)
    campaign_sha = sha256(package / "campaign.json")
    words = [line for line in (package / "words.txt").read_text(encoding="utf-8").splitlines() if line]
    if manifest.get("schema") != "dictionary-provenance-v1":
        raise ValueError("Неизвестная схема manifest")
    if manifest.get("words") != len(words):
        raise ValueError("Число слов в manifest не совпадает с words.txt")
    checks = {
        "words.txt": "sha256_words_txt",
        "word_sources.jsonl.gz": "sha256_word_sources",
        "levels.json": "sha256_levels_json",
        "golden_search.json": "sha256_golden_search",
    }
    for name, key in checks.items():
        if manifest.get(key) != sha256(package / name):
            raise ValueError(f"manifest.{key} не совпадает с {name}")
    definitions = manifest.get("owned_riddles") or {}
    if (definitions.get("sha256") != sha256(package / "owned_riddles.json") or
            definitions.get("dictionary_words_sha256") != manifest.get("sha256_words_txt")):
        raise ValueError("owned_riddles.json не связан с итоговым словарём")
    if (manifest.get("source") or {}).get("license") != "CC-BY-SA-4.0":
        raise ValueError("Нет подтверждённой лицензии словаря")

    from tools.build_owned_hints import STRICT_CONTRACT, verify
    verify_familiarity(package, manifest, len(words))
    verify(package, contract_path=contract_path)
    validation = read_json(package / "validation_report.json")
    preview_modes = {"candidate-preview", "runtime-preview", "editorial-candidate", "legacy-diagnostic"}
    if (validation.get("schema") != "campaign-validation-v1" or validation.get("installable") is not True or
            validation.get("mode") in preview_modes or validation.get("status") in preview_modes or
            validation.get("unreachable") or validation.get("balance_deviations") or
            validation.get("parity_deviations")):
        raise ValueError("GEN-04 не подтвердил установку пакета")
    if len(validation.get("levels") or []) != REQUIRED_LEVELS:
        raise ValueError("validation_report.json описывает не 15 уровней")

    quality = read_json(package / "quality_report.json")
    simulation_path = package / "simulation_report.json"
    if (quality.get("mode") in preview_modes or quality.get("status") in preview_modes or
            quality.get("installable") is False or
            (simulation_path.is_file() and read_json(simulation_path).get("mode") != "approved-runtime")):
        raise ValueError("Отчёты preview и историческая симуляция не являются доказательством установки")
    campaign_block = quality.get("campaign") or {}
    if campaign_block.get("sha256") not in (None, campaign_sha):
        raise ValueError("quality_report.json относится к другой кампании")
    if campaign_block.get("levels") not in (None, REQUIRED_LEVELS):
        raise ValueError("quality_report.json описывает не 15 уровней")
    actual_stars = sum(len(level.get("tasks") or []) for level in campaign.get("levels") or [])
    if campaign_block.get("master_stars") not in (None, actual_stars):
        raise ValueError("quality_report.json содержит неверное число звёзд")
    hashes = quality.get("hashes") or {}
    if hashes.get("campaign.json") not in (None, campaign_sha):
        raise ValueError("quality_report.hashes не совпадает с campaign.json")
    if profile == ALL_STARS_PROFILE:
        inputs = dict(words=sums["words.txt"], candidate=campaign_sha, manifest=sums["manifest.json"],
                      riddles=sums["owned_riddles.json"], owned_hints_contract=sha256(contract_path or STRICT_CONTRACT))
        if (validation.get("mode") != "installed-runtime" or validation.get("jvm_checked") is not True or
                validation.get("inputs") != inputs or
                any(validation.get(name) != [] for name in ("unreachable", "balance_deviations", "parity_deviations")) or
                [level.get("number") for level in validation["levels"]] != list(range(1, REQUIRED_LEVELS + 1)) or
                validation.get("jvm", {}).get("finale_reached") is not True or
                validation.get("jvm", {}).get("all_answer_stars") != actual_stars):
            raise ValueError("GEN-04 не подтверждает строгий пакет с утверждёнными загадками и JVM-проверкой")
        if (campaign_block.get("sha256") != campaign_sha or campaign_block.get("levels") != REQUIRED_LEVELS or
                campaign_block.get("master_stars") != actual_stars or hashes.get("campaign.json") != campaign_sha):
            raise ValueError("Отчёт качества должен подтверждать точный строгий кандидат")
        verify_gen05_diagnostic(package, quality, sums, inputs)

    existing = (manifest.get("campaign_source") or {}).get("sha256")
    if existing is not None and existing != campaign_sha:
        raise ValueError("manifest.campaign_source указывает на другую кампанию")
    return dict(
        package=package,
        profile=profile,
        manifest=manifest,
        campaign_sha256=campaign_sha,
        validation_sha256=sha256(package / "validation_report.json"),
        quality_sha256=sha256(package / "quality_report.json"),
        words=len(words),
        stars=actual_stars,
    )


def installed_manifest(info: dict) -> dict:
    if info.get("multi"):
        return info["manifest"]
    manifest = json.loads(json.dumps(info["manifest"]))
    manifest["campaign_source"] = {
        "generator": "tools/install_short15_package.py",
        "contract": "docs/SPEC.md" if info["profile"] == ALL_STARS_PROFILE else "docs/CAMPAIGN.md",
        "profile": info["profile"],
        "previous_levels_role": "historical comparison only; not v2 task source",
        "sha256": info["campaign_sha256"],
        "levels": REQUIRED_LEVELS,
        "max_stars": info["stars"],
        "validation_report_sha256": info["validation_sha256"],
        "quality_report_sha256": info["quality_sha256"],
    }
    if info["profile"] == ALL_STARS_PROFILE:
        from tools.build_owned_hints import installed_metadata
        manifest["owned_riddles"] = installed_metadata(manifest["owned_riddles"])
    return manifest


def verify_installed(directory: Path, manifest: dict | None = None, *, contract_path: Path | None = None) -> dict:
    directory = Path(directory)
    from tools import multi_campaign_package as multi
    manifest = manifest or multi.read_json(multi.regular(directory, "manifest.json"))
    if multi.is_multi(directory, manifest):
        result = multi.verify(directory, contract_path, production=directory.resolve() == ROOT / "data")
        if not multi.exact(result, manifest):
            raise ValueError("Установленный манифест не совпадает с заданным")
        return result
    campaign_source = manifest.get("campaign_source") or {}
    profile = campaign_source.get("profile")
    if profile not in (PROFILE, ALL_STARS_PROFILE):
        raise ValueError("Установленный manifest не описывает short15")
    if campaign_source.get("sha256") != sha256(directory / "campaign.json"):
        raise ValueError("SHA-256 установленной кампании не совпадает с manifest")
    for name, key in (
        ("words.txt", "sha256_words_txt"),
        ("word_sources.jsonl.gz", "sha256_word_sources"),
        ("levels.json", "sha256_levels_json"),
        ("golden_search.json", "sha256_golden_search"),
    ):
        if manifest.get(key) != sha256(directory / name):
            raise ValueError(f"Установленный {name} не совпадает с manifest")
    definitions = manifest.get("owned_riddles") or {}
    if (definitions.get("sha256") != sha256(directory / "owned_riddles.json") or
            definitions.get("dictionary_words_sha256") != manifest.get("sha256_words_txt")):
        raise ValueError("Установленный owned_riddles.json не совпадает с manifest")
    from tools.build_owned_hints import verify
    verify_familiarity(directory, manifest, len((directory / "words.txt").read_bytes().splitlines()))
    verify(directory, contract_path=contract_path, profile=profile)
    verify_campaign(read_json(directory / "campaign.json"), profile=profile)
    return manifest


def _backup_matches(directory: Path, files: dict[str, str]) -> bool:
    checksum_file = directory / "SHA256SUMS.rollback"
    if not checksum_file.is_file():
        return False
    if read_checksums(checksum_file) != files:
        return False
    return all((directory / name).is_file() and sha256(directory / name) == digest
               for name, digest in files.items())


def backup_current(output: Path, backup: Path, *, contract_path=None, dry_run=False) -> dict | None:
    """Сохранить текущий data/ до замены; повтор с теми же байтами безопасен."""
    output, backup = Path(output), Path(backup)
    from tools import multi_campaign_package as multi
    if not any((output / name).exists() or (output / name).is_symlink() for name in multi.package_files()):
        return None
    if not (output / "manifest.json").is_file():
        raise ValueError("Текущий data/ без manifest.json нельзя считать точкой отката")
    current = multi.read_json(multi.regular(output, "manifest.json"))
    explicit = multi.is_multi(output, current)
    if explicit or (output / "campaign.json").is_file():
        verify_installed(output, current, contract_path=contract_path)
    artifacts = sorted(multi.package_files(current)) if explicit else ARTIFACTS
    files = {name: sha256(output / name) for name in artifacts if (output / name).is_file()}
    if backup.exists():
        if _backup_matches(backup, files):
            return dict(status="existing", path=str(backup))
        raise ValueError("Каталог отката уже содержит другие файлы; укажите другой --backup")
    if dry_run:
        return dict(status="planned", path=str(backup), files=files)
    backup.parent.mkdir(parents=True, exist_ok=True)
    checksum_text = "".join(f"{digest}  {name}\n" for name, digest in sorted(files.items()))
    with tempfile.TemporaryDirectory(prefix=".campaign-backup-", dir=backup.parent) as temp:
        staged = Path(temp) / "backup"
        staged.mkdir()
        for name in files:
            game.durable_copy(output / name, staged / name)
        (staged / "SHA256SUMS.rollback").write_text(checksum_text, encoding="utf-8")
        atomic_json(staged / "INSTALL_STATE.json", dict(
            schema="multi-campaign-rollback-v1" if explicit else "short15-rollback-v1",
            source=str(output), manifest_sha256=files.get("manifest.json"),
            campaign_present=(output / "campaign.json").exists(), files=files))
        (staged / "RESTORE.md").write_text(
            "# Откат пакета кампаний\n\n"
            "Проверьте копию командой `sha256sum -c SHA256SUMS.rollback` в этом каталоге.\n"
            "Восстановите точный набор из INSTALL_STATE.json вместе с кодом и документами\n"
            "соответствующей версии. Затем штатно пересоберите assets через Gradle.\n",
            encoding="utf-8")
        if not _backup_matches(staged, files):
            raise ValueError("Резервная копия не совпадает с установленными файлами")
        for name in ("SHA256SUMS.rollback", "INSTALL_STATE.json", "RESTORE.md"):
            with (staged / name).open("rb") as stream:
                os.fsync(stream.fileno())
        game.sync_directory(staged)
        staged.rename(backup)
        game.sync_directory(backup.parent)
    return dict(status="created", path=str(backup), files=files)


def install(package: Path, output: Path, backup: Path, *, dry_run: bool = False,
            contract_path: Path | None = None) -> dict:
    output, backup = Path(output).resolve(), Path(backup).resolve()
    from tools import multi_campaign_package as multi
    production = output == ROOT / "data"
    info = verify_package(package, contract_path=contract_path, production=production)
    package = info["package"]
    if any(left.is_relative_to(right) or right.is_relative_to(left)
           for left, right in ((output, backup), (output, package), (package, backup))):
        raise ValueError("--package, --out и --backup должны находиться в отдельных каталогах")
    if backup in {game.publication_stage(output), output.parent / f".{output.name}.publish.lock"}:
        raise ValueError("--backup не может совпадать со служебным путём транзакции")
    explicit = info.get("multi", False)
    target_manifest = installed_manifest(info)
    artifacts = tuple(sorted(multi.package_files(target_manifest))) if explicit else ARTIFACTS

    def preflight(*, readonly):
        current_path = output / "manifest.json"
        current = multi.read_json(multi.regular(output, "manifest.json")) if current_path.exists() else {}
        current_multi = multi.is_multi(output, current)
        current_profile = current.get("campaign_source", {}).get("profile")
        if (current_multi and not explicit) or (
                current_profile == ALL_STARS_PROFILE and not (explicit or info["profile"] == ALL_STARS_PROFILE)):
            raise ValueError("Строгий пакет нельзя заменить историческим или однокампанийным")
        if explicit and output.exists() and {path.name for path in output.iterdir()} - set(artifacts):
            raise ValueError("В каталоге установки присутствуют файлы вне нового пакета")
        if explicit and production:
            multi.verify_production_transition(output, current, target_manifest)
        if multi.exact(current, target_manifest):
            if explicit:
                multi.verify(output, contract_path, production=production)
            else:
                verify_installed(output, current, contract_path=contract_path)
            return True, None
        old_contract = contract_path if current_multi or (not explicit and current_profile != PROFILE) else None
        if production and current_multi:
            old_contract = None  # Resolve the current package with its own configured contract.
        return False, backup_current(output, backup, contract_path=old_contract, dry_run=readonly)

    result = dict(package=str(package), output=str(output), campaign_sha256=info["campaign_sha256"],
                  words=info["words"])
    if explicit:
        result["checksums_sha256"] = info["checksums_sha256"]
    if dry_run:
        if game.publication_stage(output).exists():
            raise ValueError("Каталог установки содержит незавершённую транзакцию")
        already, _ = preflight(readonly=True)
        return dict(result, status="dry-run", already_installed=already)

    backup_result = None

    def before_replace():
        nonlocal backup_result
        already, backup_result = preflight(readonly=False)
        return not already

    with tempfile.TemporaryDirectory(prefix="campaign-install-", dir=output.parent) as temporary:
        staging = Path(temporary)
        for name in artifacts:
            if explicit or name != "manifest.json":
                shutil.copyfile(package / name, staging / name)
        if explicit:
            if sha256(staging / "SHA256SUMS") != info["checksums_sha256"]:
                raise ValueError("SHA256SUMS изменился после проверки пакета")
        else:
            atomic_json(staging / "manifest.json", target_manifest)
            verify_installed(staging, contract_path=contract_path)
        game.publish(staging, output, artifacts, owned_hints_contract=contract_path, before_replace=before_replace)
    return dict(result, status="installed", backup=backup_result)


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--package", type=Path, required=True)
    parser.add_argument("--out", type=Path, default=ROOT / "data")
    parser.add_argument("--backup", type=Path, default=ROOT / ".local/short15-rollback-v1-data")
    parser.add_argument("--dry-run", action="store_true")
    parser.add_argument("--owned-hints-contract", type=Path, help="Доверенный контракт строгого staging-пакета")
    args = parser.parse_args(argv)
    try:
        result = install(args.package, args.out, args.backup, dry_run=args.dry_run,
                         contract_path=args.owned_hints_contract)
    except (OSError, ValueError, KeyError, TypeError, AttributeError) as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 2
    print(json.dumps(result, ensure_ascii=False, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

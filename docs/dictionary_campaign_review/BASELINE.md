# LEX-01. Базис словаря и кампании

Исходный HEAD — `5cbee6c8add818724a1125452d218cd5cd04cd86`.
В установленном пакете **20 103 слова, 15 уровней, 6 этапов, 49 заданий,
42 обязательные звезды и 11 загадок для 6 заданий T4**. Число заданий по
типам T1–T7 — 15 / 12 / 9 / 6 / 5 / 1 / 1. Источники игровой семантики —
[действующая спецификация](../SPEC.md) и [установленная кампания](../../data/campaign.json).
Целевая таблица из контракта очереди относится к будущему кандидату.

Получено **2 974 уникальных слова U0** и **5 386 пар «уровень, слово»**.
Ориентир 2 974 совпал. Все 15 исходников присутствуют в словаре, их порядок и
этапы записаны ниже. Собственное исходное слово исключается из множества
ответов уровня. В U0 попадают только ответы хотя бы одного уровня.

## Файлы выборки

- [u0.jsonl](u0.jsonl) — одна строка на каноническое слово. Поля `word`,
  `length` и `category` задают написание, длину и категорию FrequencyWords.
  Категории 0 / 1 / 2 / 3 встретились у 52 / 1 944 / 714 / 264 слов U0.
  Категория 0 означает отсутствие словоформы в частотном списке, 1 — ранг
  после 30 000, 2 — ранги 5 001–30 000, 3 — верхние 5 000. Это частотный сигнал.
- В `levels` перечислены все уровни, где слово составимо. `tasks` — типы
  заданий, в которых оно засчитывается. `assigned` — явно заданные роли T4,
  T6 и `T3.hintTarget`. Последняя роль служебная, а динамический выбор T3
  пользуется всем подходящим пулом. `hint_candidate` отмечает возможность
  общего fallback до учёта состояния игры. `fragment` отмечает точную
  непрерывную подстроку исходника. `source_levels` предназначено для ролей
  исходника, если такой исходник составим на другом уровне.
- `decisions` содержит только уже закреплённые записи
  `[KEEP/REMOVE, роль, основание]`. Пустой список означает отсутствие
  отдельного закреплённого решения по слову. Здесь `answer` — общий ввод,
  `source` — исходник, `target` — назначаемая цель, `all` — все роли.
  `sources` содержит заголовок, номер строки в распакованном Kaikki и URL
  страницы. Для U0 и исходников указатели проверены непосредственно по
  заголовкам дампа. Тексты статей в выборку не включены.
- [task_pools.tsv](task_pools.tsv) — одна строка на каждое из 49 заданий.
  `rule_json` сохраняет параметры установленной кампании, `needed` —
  число требуемых слов, `pool_size` и `accepted` — размер и полный список
  зачётного пула. Резерв T3 проверен на принадлежность пулу, T4 сопоставлен
  со всеми установленными текстами, T6 использует список `words` из
  кампании. Пулы получены через `audit_game_vocabulary.task_accepted` и
  сверены с ролями экспорта и `:core:auditCampaign`.

## Уровни, доступность и фрагменты

В колонке T3 указаны размер пула, минимальная длина и резервная цель.
Колонка «Очевидные части» фиксирует составимые буквальные части для
редакторского рассмотрения. Сомнительные совпадения доступны по
`fragment=true` в U0. Например, «контра» совпадает с началом
«контрабандист», «суд» входит в «безрассудство» буквами, а «под» совпадает с приставкой
«подстрекатель». Ни один флаг
в этом снимке сам по себе не задаёт новое исключение.

| L | Этап | Исходник | R/M | Ответы | T3 | T4 с текстом | T6 | Очевидные части |
|---:|---:|---|:---:|---:|---|---|---|---|
| 1 | 1 | чемпионство | 1/1 | 111 | — | — | — | чемпион |
| 2 | 1 | вегетарианец | 1/1 | 145 | — | — | — | — |
| 3 | 1 | аккумулятор | 1/1 | 150 | — | — | — | — |
| 4 | 2 | благословение | 2/2 | 197 | — | — | — | благо |
| 5 | 2 | благоразумие | 2/2 | 275 | — | — | — | благо, разум |
| 6 | 3 | безрассудство | 3/3 | 254 | 31, ≥6, абсурд | — | — | — |
| 7 | 3 | журналистика | 3/3 | 325 | 68, ≥6, астрал | — | — | журнал, журналист |
| 8 | 3 | поздравление | 3/3 | 334 | 85, ≥6, верзила | — | — | — |
| 9 | 4 | благодарность | 3/4 | 366 | 29, ≥7, астролог | работа | — | благо, дар |
| 10 | 4 | пуэрториканец | 3/4 | 444 | 32, ≥7, акционер | утро | — | — |
| 11 | 5 | подстрекатель | 4/5 | 527 | 65, ≥7, постель | отель, десерт | — | — |
| 12 | 5 | проблематика | 4/5 | 544 | 8, ≥8, километр | проблема, билет | — | проблема |
| 13 | 5 | складирование | 4/5 | 557 | 20, ≥8, ровесник | ковер, весна | — | склад |
| 14 | 6 | контрабандист | 4/5 | 526 | — | стадион, банк, артист | 4 из 20 профессий | — |
| 15 | 6 | документалист | 4/5 | 631 | 24, ≥8, антитело | — | — | документ |

- **L12 «проблема»** — 8 букв. Сейчас засчитывается в общем вводе,
  T1 и T3, служит фиксированной целью T4 с утверждённым текстом и доступна
  общему fallback. Утверждённое для кандидата исключение из T3 и всех
  назначений оставляет 7 из 8 текущих ответов T3, если остальной пул
  сохранится. Общий ввод и T1 сохраняются по контракту очереди.
- **L15 «документ»** — 8 букв. Сейчас засчитывается в общем вводе,
  T1, T3 и T7, доступен общему fallback. Резерв T3 — «антитело».
  Утверждённое для кандидата исключение из T3 и всех назначений оставляет
  23 из 24 текущих ответов T3 при том же пороге ≥8 и неизменном пуле остальных
  слов. Общий ввод и T1 сохраняются по контракту очереди.
- Проверены наличие шести слов DICT-03B, семь отдельных решений о
  местоимениях и омонимах и отсутствие явно исключённых слов, включая 17
  уменьшительных, «корзинка», «адресок», «менталист». Ограничения ролей
  «прелюбодейка», «брудершафт», «праймериз» отражены отдельно от исключений
  общего ввода. Принятые ранее решения по лексике остаются в силе.
  [SPEC](../SPEC.md), [DICT-03B](../DICT_03B_REPORT.md)

## Исходные материалы и контрольные суммы

- Kaikki / Wiktextract, Русский Викисловарь, 2026-11-01, CC BY-SA 4.0.
  Локальный путь и SHA-256 сверены с `manifest.source`.
- Широкий вход из 113 413 слов найден в архивном снимке перед очисткой.
  Архивный манифест указывает те же дату, SHA дампа и выходной SHA списка,
  который действующий манифест фиксирует как `selection.input_words_sha256`.
  Кэш `tools/cache/cleanup/source-vocabulary-*.json` дал побайтно тот же
  список после канонической записи в UTF-8 по одному слову на строку с LF.
  [Контракт очистки](../DICTIONARY_CLEANUP.md)
- FrequencyWords, OpenSubtitles 2018, ревизия
  `f8a65e6ddc17e0baa2e366a909986798d8dbe55b`, CC BY-SA 3.0.
  Проверены байты списка, формат строк и локальный `source.json`
  по обеим ссылкам манифеста. Воспроизведены значения familiarity по всем
  20 103 позициям словаря с порогами из действующей конфигурации.
- Для установленного пакета штатная проверка прав подтвердила 39
  авторских текстов в договорном входе и 11 поставляемых загадок CC0-1.0.
  `selection.config_file_sha256` в манифесте относится к исторической
  редакции конфига `0d592010bd8e1a9e12bad68cc6ce1181448517c5`.
  Её SHA-256 сверена через `git show`. Текущие параметры `cleanup`
  совпадают с `selection.parameters`, текущий SHA файла указан в
  `word_familiarity.config_file_sha256`. [Контракт прав](../OWN_HINTS_TOOLCHAIN.md)

Обязательные входы проверены. Блокеров нет. Историческая БД толкований
для проверки установленной кампании не требуется.

| Файл | SHA-256 |
|---|---|
| `data/campaign.json` | `995e8c8d454dfe1c50a7c68b8c6d3308716263d41183e4bf6b06fd73990451e4` |
| `data/golden_search.json` | `b62d779285bddfe4c7edf5e4a357b0e70dd7f921898efdc88aece8e21e0d9780` |
| `data/levels.json` | `e4ded7a9bdfc5855c69bd167abb03c25d5291652a1504956d3a0e99e4742e73a` |
| `data/manifest.json` | `114c5551c9f1c6d3976efdb9b9c88a7bc1ca003a1b88f6360d232589768d96f7` |
| `data/owned_riddles.json` | `05e3c05099fe38648834a6b9f70f458cf51238edc7bacdc85d8af3932ad11f63` |
| `data/word_familiarity.txt` | `231860102840721b0c3c3b130b433647258c7653f7fa13e10f77305d13708c69` |
| `data/word_sources.jsonl.gz` | `bbb9392fb53d7652da2ecfb1965e0ac4140d1e73b713ed1ca62320dca6206d0d` |
| `data/words.txt` | `a8964442ca99334cf3c1ae198fc5a61e476c52ac250992abd3002d75f4f960f5` |
| `docs/SPEC.md` | `6e404f6029791abad3ccc68ff9194f953602364613b401c70e797df38aa9cfc8` |
| `docs/CAMPAIGN.md` | `49323aee72d9de3c13c7ea4cefad8f7e542ab0a9e292b2f0d726b403bd116acc` |
| `docs/DICTIONARY_CLEANUP.md` | `851fb68b58895ca813be92eeb0211e3fb6f6e08509440456da8ea3befa1a78ea` |
| `docs/DICT_03B_REPORT.md` | `240c7bc85456a54cf8b0ac5937a0649f7f01618fcdef2ce2633bb09095b3dc2e` |
| `docs/DICT_03B_REPORT.json` | `5737f71444665bc691fd63017a36303b12b411ca63a006c56a4a7c0d88c62242` |
| `docs/owned_hints.json` | `214a14ca721cc33d7abc1933e5ecdd605e722441910dbecf4a137b4bd70e784d` |
| `docs/OWN_HINTS_OWNER_APPROVAL.json` | `2856445f4405c5f3b7fb6b1865f4629795c8a4f1fac5451237210da191fda63d` |
| `docs/OWN_HINTS_MANUAL_AUDIT.json` | `00f49e4fae3dd39f32987ba065de6741c538532d8a7eee7801ad0a5c2a97d3c4` |
| `docs/OWN_HINTS_TOOLCHAIN.md` | `aa52415ff403d215cfbd2e550f6d188c1b2e3e4b74c5f6f6a6610da2adb2500a` |
| `docs/RELEASE_RIGHTS_DECISION.md` | `cb1fe7eb2e089f14b37a3246abccd860a3d028000c98392ae38e35c2d392872f` |
| `docs/RIGHTS_RELEASE_AUDIT.md` | `9ded8633f4ea2273f30ed44e941441cb16701de4c94b1b08cf4a5901fbadd639` |
| `docs/OWN_HINTS_LICENSE_RELEASE_AUDIT.md` | `743b0b904801ddb11e7c6e899279c0afb43676db0f87f6372bc1a8c771d59673` |
| `legal/CC-BY-SA-4.0.txt` | `28a9529c7d0bb4dc51f4bf5c116a3d16ef247a052f7591466768ddf563fd1cf5` |
| `legal/THIRD_PARTY_NOTICES.txt` | `bacbab92636c2e0baffb6c8c56e494559dd90f3f22dc3ee27d6ec9b14c193a96` |
| `tools/selection_config.json` | `d9c2b57ce151d1e985568ebe308b4f506017e7eddc1678558aaec123cda7f50a` |
| `tools/vocabulary_audit_config.json` | `5347f19a21c8a244bcabd10a3f65e0216d0ce3beb03520dc4281f2104d8930d1` |
| `tools/level_selection_config.json` | `730e5b4824c7313a159f0956a78e264ba84ca912f08e6d8ed83fdaacb3ebb685` |
| `tools/categories.json` | `3645c58714ec8e90dd72bdd39f67e8994e4b69691d36a13e37992f8bc0bdf044` |
| `tools/campaign_config.json` | `15c533a0d8e5a089f55c0c147b894920a27fd3e8f2d7532d8bd1e66b2c154623` |
| `tools/campaign_profiles.json` | `448fa897295a09f42dae5707fb6fbd3449f9d91e7cda872e8265afc62d2cfcdd` |
| `tools/owned_hint_index.json` | `cc81d46456985374f05f874ff5dd680f97d7e1aa5c3ee5e555b067e6d1938058` |
| `tools/owned_riddles_contract.json` | `6cf71eddbc61d9ea6ad5636209766756f523ad102959657f29880a39a5549c99` |
| `tools/campaign_review_export.py` | `58d9708ff5371498299b2066c82ff99d61ed6607ef79db7969c43c0280647de0` |
| `tools/audit_game_vocabulary.py` | `8fb224aebbad4b8d69053a7933c1775ecd091099880166741704d42902474ffe` |
| `tools/build_word_familiarity.py` | `d511f016f01d6b80d1e1f217221a9e4c9456098136fc74e3a3f9c56f9d5b5dfc` |
| `.local/dictionary/raw-wiktextract-data-2026-11-01.jsonl.gz` | `98bebfb8013064d23bc6f0981b64cd097f64e098c9e434ebb97684c9606cc2da` |
| `.local/dictionary/before-cleanup/61de91d06a01996372ee1e5dca5f3b8be279436aba05a16154843835b0cfe4ce/words.txt` | `c419c65f916799955584130390527b60642ec6f26c6228bdd7058a95986d6415` |
| `.local/dictionary/before-cleanup/61de91d06a01996372ee1e5dca5f3b8be279436aba05a16154843835b0cfe4ce/manifest.json` | `61de91d06a01996372ee1e5dca5f3b8be279436aba05a16154843835b0cfe4ce` |
| `tools/cache/cleanup/source-vocabulary-98bebfb8013064d23bc6f0981b64cd097f64e098c9e434ebb97684c9606cc2da.json` | `bba8b2e7b210f88552f34f7d8d1ddb0423b1c748af066ddd3255865001cb0f75` |
| `.local/frequency/frequencywords-2018-ru/ru_full.txt` | `32dfd94138aea2667ec455dcc8512029e39bd4b8ea70b09410d569b69d511a30` |
| `.local/frequency/frequencywords-2018-ru/source.json` | `36531f89322709fbaf6f00012deac5f1e6d5cce4286316c73a57695395a9ec96` |
| `.local/frequency/frequencywords-2018-ru/UPSTREAM_README.md` | `0e5ce5676d5bee8af01a8c39633a3b5957b9d946bcaa7d86bf57164f8d1989bf` |
| `docs/dictionary_campaign_review/u0.jsonl` | `ff0d85749980b69ced2ff7ef088461f05b4e33ab2e420ce5f5a72ddc479eddb7` |
| `docs/dictionary_campaign_review/task_pools.tsv` | `7144c819c1c40041cf7a76f5976067b1ca1606cc49dd297b29cae96d70286dba` |
| `build/dictionary-campaign-review/lex-01/prefilter_words.txt` | `c419c65f916799955584130390527b60642ec6f26c6228bdd7058a95986d6415` |

## Повторение из корня репозитория

Локальный staging — `build/dictionary-campaign-review/lex-01/`. Правило
`build/` в `.gitignore` подтверждено командой `git check-ignore -v`.
В настроенных проверках очереди и штатном переходе между задачами очистки
этого каталога нет. Там лежат проверенная каноническая копия широкого входа
`prefilter_words.txt` и технический отчёт JVM. Команды записи используют
корневой staging. Для независимого прогона используйте пустой подкаталог.

```bash
set -euo pipefail
lex_docs=docs/dictionary_campaign_review
lex_stage=build/dictionary-campaign-review/lex-01
lex_run="$lex_stage/replay"
mkdir -p "$lex_run"
awk '/^```python$/{code=1; next} code && /^```$/{exit} code' \
  "$lex_docs/BASELINE.md" > "$lex_run/reproduce.py"
PYTHONPATH=tools python3 "$lex_run/reproduce.py" "$lex_run"
cmp "$lex_docs/u0.jsonl" "$lex_run/u0.jsonl"
cmp "$lex_docs/task_pools.tsv" "$lex_run/task_pools.tsv"
if [[ ! -e "$lex_stage/prefilter_words.txt" ]]; then
  cp "$lex_run/prefilter_words.txt" "$lex_stage/prefilter_words.txt"
fi
cmp "$lex_stage/prefilter_words.txt" "$lex_run/prefilter_words.txt"
# Полная сверка снимка на машине аудита. Для восстановления U0 достаточно
# одного из двух проверенных представлений широкого входа, как указано в Python.
awk -F '\x60' '/^\| `.*` \| `[a-f0-9]+` \|$/{print $4 "  " $2}' \
  "$lex_docs/BASELINE.md" | sha256sum -c
git show 0d592010bd8e1a9e12bad68cc6ce1181448517c5:tools/selection_config.json \
  > "$lex_run/selection_config_historical.json"
printf '%s  %s\n' e09c9a43cef056f20db5891d725f390fb34a4b24b51d6404c5f65865410a44a2 \
  "$lex_run/selection_config_historical.json" | sha256sum -c
python3 tools/build_owned_hints.py --check
PYTHONPATH=tools python3 -m unittest discover tools/tests -p test_campaign_review_export.py
python3 tools/validate_campaign.py --installed-data --profile short15-release-v1 \
  --campaign data/campaign.json --output "$lex_run/jvm"
```

В проверке `validate_campaign.py` получены `jvm_checked=true` и пустые
списки недостижимости, отклонений баланса и расхождений JVM/Python. Восемь
тестов экспортёра прошли. Код воспроизведения повторно строит выборку и
пулы с нуля, проверяет их уникальность, полноту и номера строк источников.
Отдельный прогон из этого блока сверяет байты итоговых файлов.

```python
import csv
import gzip
import json
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path
from urllib.parse import quote

from audit_game_vocabulary import task_accepted, task_needed
from build_dictionary import fold
from build_word_familiarity import familiarity_values, thresholds_from
from campaign_review_export import digest, export
from clean_dictionary import frequency_provenance
from prepare_frequency import expected_digest, validate

out = Path(sys.argv[1])
out.mkdir(parents=True, exist_ok=True)

def read_json(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))

manifest = read_json("data/manifest.json")
selection = manifest["selection"]
rights = manifest["owned_riddles"]
pinned = {
    "data/campaign.json": manifest["campaign_source"]["sha256"],
    "data/words.txt": manifest["sha256_words_txt"],
    "data/word_sources.jsonl.gz": manifest["sha256_word_sources"],
    "data/word_familiarity.txt": manifest["word_familiarity"]["sha256"],
    "data/levels.json": manifest["sha256_levels_json"],
    "data/golden_search.json": manifest["sha256_golden_search"],
    "data/owned_riddles.json": rights["sha256"],
    "docs/owned_hints.json": rights["candidate_sha256"],
    "docs/OWN_HINTS_OWNER_APPROVAL.json": rights["rights_review"]["approval_sha256"],
    "docs/OWN_HINTS_MANUAL_AUDIT.json": rights["audit"]["report_sha256"],
    "tools/owned_hint_index.json": rights["category_index_sha256"],
    "tools/selection_config.json": manifest["word_familiarity"]["config_file_sha256"],
}
dump_sha = manifest["source"]["sha256_input"]
assert manifest["source"]["dump_date"] == "2026-11-01"
dump = ".local/dictionary/raw-wiktextract-data-2026-11-01.jsonl.gz"
frequency = Path(".local/frequency/frequencywords-2018-ru/ru_full.txt")
frequency_source = selection["frequency_source"]
archive = Path(".local/dictionary/before-cleanup/61de91d06a01996372ee1e5dca5f3b8be279436aba05a16154843835b0cfe4ce")
base_sha = selection["input_words_sha256"]
pinned.update({dump: dump_sha, str(frequency): frequency_source["sha256"]})
for path, expected in pinned.items():
    assert digest(path) == expected, path

base_cache = Path("tools/cache/cleanup") / f"source-vocabulary-{dump_sha}.json"
if (archive / "words.txt").is_file() and (archive / "manifest.json").is_file():
    archive_manifest = read_json(archive / "manifest.json")
    base_bytes = (archive / "words.txt").read_bytes()
    assert archive_manifest["words"] == selection["input_words"]
    assert archive_manifest["sha256_words_txt"] == base_sha
    for key in ("project", "extractor", "url", "license", "dump_date", "sha256_input"):
        assert archive_manifest["source"][key] == manifest["source"][key], key
else:
    base_bytes = None
if base_cache.is_file():
    cached = read_json(base_cache)
    cache_bytes = ("\n".join(cached["words"]) + "\n").encode()
    assert cached["sha256"] == base_sha
    assert base_bytes is None or base_bytes == cache_bytes
    base_bytes = cache_bytes
assert base_bytes is not None, "Нет зафиксированного широкого входа"
base_path = out / "prefilter_words.txt"
base_path.write_bytes(base_bytes)
base_words = base_bytes.decode().splitlines()
assert digest(base_path) == base_sha
assert len(base_words) == selection["input_words"] and base_words == sorted(set(base_words))
assert frequency_provenance(frequency, digest(frequency)) == frequency_source
assert manifest["word_familiarity"]["frequency_source"] == frequency_source
validate(frequency, expected_digest(Path("data/manifest.json")))

words = Path("data/words.txt").read_text(encoding="utf-8").splitlines()
categories = Path("data/word_familiarity.txt").read_text(encoding="ascii").splitlines()
assert words == sorted(set(words)) and len(words) == manifest["words"]
assert all(re.fullmatch(r"[а-я]{3,30}", word) for word in words)
assert len(words) == len(categories) and set(categories) <= set("0123")
config = read_json("tools/selection_config.json")
thresholds = thresholds_from(config)
familiarity = manifest["word_familiarity"]
assert familiarity["thresholds"] == thresholds and familiarity["word_count"] == len(words)
assert familiarity["words_sha256"] == manifest["sha256_words_txt"]
assert familiarity_values(words, frequency, thresholds) == list(map(int, categories))
category = dict(zip(words, map(int, categories), strict=True))
with gzip.open("data/word_sources.jsonl.gz", "rt", encoding="utf-8") as stream:
    source_rows = [json.loads(line) for line in stream]
assert [row["word"] for row in source_rows] == words
sources = {row["word"]: row["sources"] for row in source_rows}
for records in sources.values():
    assert records
    for record in records:
        assert set(record) == {"title", "line", "source"}
        assert record["line"] > 0 and record["source"].startswith("https://ru.wiktionary.org/wiki/")

campaign = read_json("data/campaign.json")
riddles = read_json("data/owned_riddles.json")["riddles"]
extracted = export(Path.cwd())
by_level = defaultdict(dict)
for row in extracted["answers"]:
    assert row["word"] not in by_level[row["level"]]
    by_level[row["level"]][row["word"]] = row["roles"].split(", ") if row["roles"] else []

params = selection["parameters"]
assert params == config["cleanup"]
decisions = defaultdict(set)
for field in ("word_keep", "lexicalized_abbreviations", "lexicalized_diminutives", "reviewed_nouns"):
    for word, entry in params[field].items():
        reason = entry["reason"] if isinstance(entry, dict) else entry
        decisions[word].add(("KEEP", "answer", reason))
for word, reason in params["word_exclusions"].items():
    decisions[word].add(("REMOVE", "all", reason))
for word in selection["word_cleanup"]["excluded"]:
    if word not in params["word_exclusions"]:
        decisions[word].add(("REMOVE", "all", "DATA-03"))
for word, reason in selection["word_cleanup"]["kept"].items():
    decisions[word].add(("KEEP", "answer", reason))
for word in selection["independent_words"]["added"]:
    decisions[word].add(("KEEP", "answer", "DICT-03B"))
decisions["корзинка"].add(("REMOVE", "all", "DICT_03B_REPORT.md"))
for word, reason in params["role_exclusions"].items():
    for role in ("source", "target"):
        decisions[word].add(("REMOVE", role, reason))
for item in selection["reference_checks"]["role_exceptions"]:
    decision = {"keep": "KEEP", "exclude": "REMOVE"}[item["decision"]]
    decisions[item["word"]].add((decision, item["role"], item["reason"]))
assert set(selection["independent_words"]["added"]) <= category.keys()
assert params["word_keep"].keys() <= category.keys()
for word, entries in decisions.items():
    if any(result == "REMOVE" and role == "all" for result, role, _ in entries):
        assert word not in category, word

membership = defaultdict(list)
origin_levels = defaultdict(list)
fixed_riddles = []
task_counts = Counter()
with (out / "task_pools.tsv").open("w", encoding="utf-8", newline="") as stream:
    table = csv.writer(stream, delimiter="\t", lineterminator="\n")
    table.writerow(("level", "task_id", "type", "rule_json", "needed", "pool_size", "accepted"))
    for level in campaign["levels"]:
        number, origin = level["number"], level["word"]
        origin_levels[origin].append(number)
        assert origin in category and origin not in params["role_exclusions"]
        available = Counter(origin)
        # Независимый пересчёт мультимножества по отдельным буквам.
        expected = {word for word in words if word != origin
                    and all(word.count(letter) <= available[letter] for letter in set(word))}
        assert by_level[number].keys() == expected
        assigned = defaultdict(list)
        for task in level["tasks"]:
            kind = task["type"]
            task_counts[kind] += 1
            accepted = task_accepted(task, expected, campaign["countMinLength"])
            needed = task_needed(task)
            assert len(accepted) >= needed
            assert accepted == {word for word, roles in by_level[number].items() if kind in roles}
            if kind == "T4":
                fixed_riddles.extend(task["targets"])
            key = {"T3": "hintTarget", "T4": "targets", "T6": "words"}.get(kind)
            if key:
                targets = [task[key]] if kind == "T3" else task[key]
                assert set(targets) <= accepted and not set(targets) & params["role_exclusions"].keys()
                for word in targets:
                    assigned[word].append("T3.hintTarget" if kind == "T3" else kind)
            rule = {k: v for k, v in task.items() if k not in ("id", "type")}
            if kind in ("T1", "T2"):
                rule["countMinLength"] = campaign["countMinLength"]
            table.writerow((number, task["id"], kind, json.dumps(rule, ensure_ascii=False, sort_keys=True),
                            needed, len(accepted), " ".join(sorted(accepted))))
        for word, roles in by_level[number].items():
            membership[word].append({
                "level": number, "tasks": roles, "assigned": assigned[word],
                "hint_candidate": word not in params["role_exclusions"], "fragment": word in origin,
            })

assert sorted(by_level) == list(range(1, 16)) and len(origin_levels) == 15
assert set(fixed_riddles) == riddles.keys() and len(fixed_riddles) == rights["count"]
with (out / "u0.jsonl").open("w", encoding="utf-8") as stream:
    for word, levels in sorted(membership.items()):
        entries = decisions[word].copy()
        if word in origin_levels:
            entries.add(("KEEP", "source", "исходное слово действующей кампании"))
        record = dict(word=word, length=len(word), category=category[word], levels=levels,
                      source_levels=origin_levels.get(word, []), decisions=sorted(entries),
                      sources=sources[word])
        stream.write(json.dumps(record, ensure_ascii=False, separators=(",", ":")) + "\n")
with (out / "u0.jsonl").open(encoding="utf-8") as stream:
    exported = [json.loads(line) for line in stream]
assert [row["word"] for row in exported] == sorted(set().union(*(set(rows) for rows in by_level.values())))
assert set(origin_levels) <= set(words)
pointers = {}
for word in set(membership) | set(origin_levels):
    for record in sources[word]:
        title = record["title"]
        assert fold(title) == word
        assert record["source"] == "https://ru.wiktionary.org/wiki/" + quote(title, safe="")
        assert record["line"] not in pointers
        pointers[record["line"]] = title
with gzip.open(dump, "rt", encoding="utf-8") as stream:
    for number, line in enumerate(stream, 1):
        if number in pointers:
            entry = json.loads(line)
            assert entry["lang_code"] == "ru" and entry["word"] == pointers.pop(number), number
            if not pointers:
                break
assert not pointers
for number, word, tasks, assigned in (
    (12, "проблема", {"T1", "T3", "T4"}, ["T4"]),
    (15, "документ", {"T1", "T3", "T7"}, []),
):
    row = next(item for item in membership[word] if item["level"] == number)
    assert set(row["tasks"]) == tasks and row["assigned"] == assigned
    assert row["hint_candidate"] and row["fragment"]
    assert len(word) == 8
for number, rows in by_level.items():
    assert {row["word"] for row in exported if any(level["level"] == number for level in row["levels"])} == rows.keys()
print(len(words), len(by_level), len(campaign["stages"]), sum(task_counts.values()),
      sum(level["requiredStars"] for level in campaign["levels"]), len(riddles),
      len(exported), sum(map(len, by_level.values())), sorted(task_counts.items()))
print("Категории U0", sorted(Counter(row["category"] for row in exported).items()))
```

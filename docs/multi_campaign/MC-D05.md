# MC-D05. Авторский пакет для трёх кампаний

Подготовлены 18 новых загадок T4 и точная новая привязка всех 68 текстов
Обычной, включая 17 неизменённых загадок. Редакционно проверены десять
тем T6, в Длинной добавлены «дал», «соте» и «топ». Весь состав
authoring и результаты проверки закреплены по SHA-256. Пакет находится
в staging со статусом `draft-not-for-public-release` и `installable=false`.
[Разбор текстов и тем](AUTHORING_REVIEW.md) · [Контрольные суммы](AUTHORING_CANDIDATE.sha256)

## Входы и результат

Входной HEAD `8f92284f0e70cd89e80c4d587edd4c59c668dcd4` завершает MC-P01.
Журнал подтвердил успешный gate для MC-D02, MC-D03, MC-D04 и MC-P01.
Прочитаны глобальный контракт, AGENTS.md, концепция и аудит. Проверены
описи SHA трёх кампаний, восемь файлов MC-D01 v3, точные входы и
канонические SHA решений MC-C02 и MC-C05 v3, локальный дамп и база
для скрининга. Использован список 45 утверждённых исходников, включая
«комиссар» на третьем уровне Короткой.
[Журнал](../../orchestrator/PROGRESS.md) · [Короткая](MC-D02.md) ·
[Длинная](MC-D03.md) · [Обычная](MC-D04.md) · [Контракт](MC-P01.md)

Рабочий каталог `.local/multi-campaign-review/mc-d05/` находится вне
Gradle `build/` и игнорируется Git. В `draft/` лежат:

- `candidate/` с пятью общими словарными файлами и тремя JSON кампаний.
  Короткая и Обычная идентичны входам MC-D02 и MC-D04. В Длинной
  изменились только массивы `words` в двух T6, пороги и 61 обязательная
  звезда сохранены. `editorial/` содержит входы тем и повторный импорт Длинной.
- `multi-contract.json`, три `*-entries.json` и три `*-index.json`
  по MC-P01. Роли получены через `tools.owned_hints.targets`.
  Перепривязка Обычной сохранила все 68 текстов и 69 назначений.
- `preview-riddles/` с тремя наборами T4 для последующей игровой
  проверки. Это отдельные входы предпросмотра. Правовых документов
  для нового пакета в дескрипторе нет.
- `fixed-targets.tsv` с 47 неповторяющимися T3/T4, `t6-membership.tsv`
  с 2 623 решениями по парам уровня и слова, `normal-dictionary-delta.json`
  с изменениями пулов и `authoring-preview.json` с результатом MC-P01.

| Кампания | SHA-256 JSON кампании | Назначения T3 / T4 / T6 | Текстов |
|---|---|---:|---:|
| Короткая | `90df2ff6128feceb400903afa4a1b7eaf26f9fa0e07ca76fb4de14e453921a84` | 1 / 4 / 25 | 30 |
| Обычная | `4b3dc963adb58a507fb9fc64a4c120d5a9e6da356824dec96c0c383473a907f5` | 9 / 17 / 43 | 68 |
| Длинная | `814345e065f19d0928b81eb5a563be14c7fecf51d0a4a0d57ca23904926356fa` | 2 / 14 / 58 | 74 |

SHA-256 `words.txt` —
`af09f66a2022cd4731779bbde57de26d766e3c9f5d932c8dd30284c6f06fd5f7`.
SHA-256 чернового дескриптора —
`f6fc3351f54cb7adb43ebf57620d46eabece88eb33224bb4f07255ad6bfdab2c`.
`payload_inputs_sha256` по MC-P01 —
`f54060bfb00d1f1125c6c327ead6d6a6b58777ea01d11db2023986f3c4ee443b`.
Хэш-привязка индексов включает историческую БД
`406d127a444b02d9eaddb30e820dd7cadc200b967338554a552f81468ee6c097`.
`compare_imported` сопоставил каждый из трёх снимков с 31 369
строками при нуле подозрительных совпадений. База открывалась только
на чтение, импортированные тексты не выводились и не сохранялись в пакете.

## Воспроизведение и проверки

Команды выполнялись из корня проекта. Для повторной сборки требуется
новый каталог. Локальный `prepare.py` использует два TSV с оригинальными
текстами, проверенный архив Обычной и штатный редакционный импорт.

```bash
base=.local/multi-campaign-review/mc-d05
for variant in draft repeat; do
  PYTHONPATH=. python3 "$base/prepare.py" "$base/$variant"
done
diff -r "$base/draft" "$base/repeat"
stage="$base/draft"
python3 tools/build_owned_hints.py --data "$stage/candidate" \
  --multi-contract "$stage/multi-contract.json" --preview
python3 tools/build_owned_hints.py --data "$stage/candidate" \
  --multi-contract "$stage/multi-contract.json" --check
python3 tools/achievement_calibration.py --staging-campaign long20 \
  "$stage/candidate/campaign_long20.json" --words "$stage/candidate/words.txt" \
  --familiarity "$stage/candidate/word_familiarity.txt" \
  --json "$stage/long20-calibration.json" --write "$stage/LONG_ACHIEVEMENT_CALIBRATION.md"
sha256sum --strict -c docs/multi_campaign/AUTHORING_CANDIDATE.sha256
```

- Две сборки до добавления отчётов CLI побайтово совпали. Прошли
  проверка структуры и зачёта Python на 45 уровнях, точных ролей,
  маскирования, составимости, исключений, T6 и скрининг совпадений.
- `--preview` принял все три снимка. `--check` отклонил этот
  черновик с кодом 2 из-за отсутствующих approval и audit. Штатный
  `python3 tools/build_owned_hints.py --check` для установленного
  INT-02 подтвердил 17 утверждённых загадок.
- Побайтовая сверка подтвердила 17 прежних текстов. Повторный расчёт
  пулов Обычной дал +85 двухбуквенных и +39 пар 3+, без потери слов
  или новых конкурентов T4. Калибровка Длинной подтвердила те же
  результаты для всех 20 уровней и 114 доступных наград.
- Прошли 40 тестов `test_owned*.py`, 11 тестов
  `test_multi_campaign_owned_hints`, 3 теста `test_spec_campaign_numbers`,
  `python3 tools/check_docs.py` и `git diff --check`. Сверка с ACH-09
  и входным HEAD подтвердила целостность production, исторических
  доказательств и защищённых путей.

Ручная игра без знания ответов и новый аудит прав ещё не выполнены.
MC-D06 использует именно эти staging-кампании, категории и наборы T4.
MC-I01 подтверждает пакет по точным SHA. Официальный gate текущего
задания выполняет оркестратор.

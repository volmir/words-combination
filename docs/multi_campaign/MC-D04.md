# MC-D04. Эталон Обычной кампании

Staging-кандидат подготовлен и проверен. Канонический diff содержания
пуст. Сравнение словарей подтвердило достижимость, прежние роли целей и
отсутствие новых конкурирующих ответов T4/T6. [Сравнение](NORMAL_DIFF.md)

## Входы и выходы

На входном HEAD `d6e834efb5191fbbe2d8304add83242443c6960e` журнал
подтвердил `gate=passed` для MC-A01, MC-D01, MC-E01, MC-E02, MC-E09 и
непосредственного предшественника MC-D03. Сверены SHA снимка, восьми
production-файлов, восьми файлов словаря MC-D01 v3 и контрольный список
MC-D03. Проверены бюджет из MC-E01, ресурсы групп MC-E02 и профиль MC-E09
по действующим моделям и валидаторам.
[Базис и хэши](hashes.json) · [MC-D01](DICTIONARY_CANDIDATE.md) ·
[MC-E01](MC-E01.md) · [MC-E02](MC-E02.md) · [MC-E09](MC-E09.md) ·
[Контрольный список MC-D03](LONG_CANDIDATE.sha256)

В `.local/multi-campaign-review/mc-d04/candidate/` сохранены `campaign.json`,
`owned_riddles.json`, `normal_categories.json` и `manifest.json`.
Эталон и результаты проверки закреплены в [NORMAL_CANDIDATE.sha256](NORMAL_CANDIDATE.sha256).
Пакет предварительный. Кандидатные файлы используются из staging, production
`data/`, контентные assets и защищённые пути совпадают с входным состоянием.

## Воспроизведение и проверки

Выполнены две сборки, рекурсивное сравнение четырёх файлов, две проверки
preview с JVM, сравнение канонических JSON и пулов и калибровка по
стейджинговому манифесту. Команды запускаются из корня проекта.

```bash
stage=.local/multi-campaign-review/mc-d04
dict=.local/multi-campaign-review/mc-d01/dictionary-v3
PYTHONPATH=. python3 "$stage/prepare_normal.py" "$stage/candidate"
PYTHONPATH=. python3 "$stage/prepare_normal.py" "$stage/repeat"
diff -r "$stage/candidate" "$stage/repeat"

for variant in new old; do
  input="$dict"
  if [ "$variant" = old ]; then input=data; fi
  python3 tools/validate_campaign.py --candidate-preview --profile normal15-all-stars-v1 \
    --campaign "$stage/candidate/campaign.json" --riddles "$stage/candidate/owned_riddles.json" \
    --category-words "$stage/candidate/normal_categories.json" --words "$input/words.txt" \
    --familiarity "$input/word_familiarity.txt" --output "$stage/preview-$variant" || exit
done
python3 tools/achievement_calibration.py --manifest "$stage/candidate/manifest.json" \
  --words "$dict/words.txt" --familiarity "$dict/word_familiarity.txt" \
  --json "$stage/achievement_calibration.json" --write "$stage/ACHIEVEMENT_CALIBRATION.md"
python3 "$stage/compare_normal.py"
sha256sum -c docs/multi_campaign/NORMAL_CANDIDATE.sha256
```

Сверка SHA-256, `python3 tools/check_docs.py` и `git diff --check`
прошли. Гейт запускает оркестратор. Строгая проверка новых привязок прав,
установка и ручное прохождение на Android относятся к следующим
этапам очереди. [Сравнение и зависимости](NORMAL_DIFF.md)

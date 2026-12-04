# MC-E10. Python-правила и явные профили кампаний

## Входы

Входной HEAD `14209d7` соответствует MC-E09. Журнал подтверждает
`gate=passed` для MC-A04, MC-E03 и MC-E09. SHA старых векторов совпал
со снимком MC-E09. Утверждены T9, расширение T5, отдельные пороги длины
и явный начальный бюджет. [Журнал](../../orchestrator/PROGRESS.md) ·
[MC-A04](MC-A04.md) · [MC-E03](MC-E03.md) · [MC-E09](MC-E09.md)

| Вход | SHA-256 |
| --- | --- |
| [Решение владельца](MECHANICS_DECISION.json) | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |
| [Отчёт MC-E03](MC-E03.md) | `b1114662c0063a656adbbedf14f23c51c003f0df341541894da478c410ab62a6` |
| [Отчёт MC-E09](MC-E09.md) | `367dae35efb88181cfa3cbf811acdd5a68644ea0695fefb0ec1ad2312c13751f` |
| [Исторические векторы](../../tools/campaign_validation_vectors.json) | `ac977119a0e882ad79fbb164c284cbf725a953dac0e577003da4494651cec506` |

## Что сделано

- Реестр содержит `short10-all-stars-v1`, `normal15-all-stars-v1` и
  `long20-all-stars-v1` с размерами из Kotlin. Исходники проверяются
  отдельно на длину 8–13 букв и словарность. Уровень содержит 1–5 заданий,
  R=M и целый `initialHintBudget` от 3 до 5. Визуальные группы необязательны.
  При наличии проверяется полное непрерывное покрытие. В Короткой и Длинной
  T1 есть на каждом уровне, а первый уровень содержит только T1.
  Порог каждого задания и состав уровня поступают из редакционного JSON.
  [Реестр](../../tools/campaign_profiles.json) ·
  [Валидация](../../tools/validate_campaign.py)
- Общий модуль вычисляет зачёт, порог и покрытие. Поиск учитывает слова 2+,
  задания и цели подсказок начинаются с 3, T1/T2 с 4. Для начисления подсказок
  и долевых достижений заданы отдельные минимумы 3. T8 принимает слова от
  5 или 6 букв. T9 считает разные первые буквы, свидетель содержит по
  одному слову на букву. T5 по умолчанию требует один ответ. При двух
  ответах действуют окончание в 2–3 буквы, пул 6+ и минимум 4 знакомых.
  [Правила](../../tools/campaign_rules.py)
- Сборка проверяет первые появления типов, ограничения назначения
  для T3/T4/T6 и полный локальный список T6 по переданному тематическому
  перечню. Отчёт включает пулы, размер покрытия, свидетель каждой задачи,
  общий свидетель уровня и SHA входов. [Импорт](../../tools/campaign_review_import.py)
- `build_campaign.py`, `select_level_words.py`, `rebalance_campaign.py`
  и книга `CAMPAIGN_REVIEW_15.xlsx` работают с прежними входами.
  Ограничения режимов указаны в справке. Production-данные и старые
  фикстуры побайтово совпадают с входным HEAD, данные также совпадают
  с базисом ACH-09.

## Сборка кандидата

```bash
python3 tools/campaign_review_import.py \
  --candidate path/to/editorial.json --profile short10-all-stars-v1 \
  --words path/to/words.txt --category-words path/to/categories.json \
  --familiarity path/to/word_familiarity.txt \
  --output build/multi-campaign-review/short10
```

Редакционный JSON содержит `version: 2`, `countMinLength: 4`, `levels`
и опциональные `stages`. Для групп используются `titleKey` из
[StageNames](../../app/src/main/kotlin/com/example/sostavslova/data/StageNames.kt).
Сборка добавляет отсутствующие `introductions` и `maxStars` и проверяет
их при явной передаче. `--category-words` требуется при наличии T6. Это
JSON вида `{"animals": ["кот", "крот"]}` с проверенным составом каждой
используемой категории в словаре. Локальный список строится пересечением
с составимыми словами 3+ с учётом исключений целей. Для T5 на два ответа
обязателен `--familiarity`, метки 2 и 3 считаются знакомыми.
`--profiles` позволяет передать файл реестра той же схемы.

Результат включает `campaign.candidate.json` и `campaign_validation.json`
со статусом `editorial-candidate` и `installable=false`. Для повторной
структурной проверки Python и Kotlin используется `python3 tools/validate_campaign.py
--candidate-structure --profile short10-all-stars-v1 --campaign <campaign.candidate.json>`.
Симуляция экономики и режимы проверки прав относятся к MC-E11. Фактическое
наполнение и пороги новых кампаний поступают из редакционных кандидатов
MC-D02–MC-D04.

## Проверки

Общие синтетические векторы покрывают длины 2/3/4/5/6, все девять типов,
явный бюджет, R=M, назначение коротких слов в T4/T6 и случай T9, где 13 слов
покрывают пять букв. [Векторы](../../tools/campaign_explicit_vectors.json) ·
[Python](../../tools/tests/test_explicit_campaign_profiles.py) ·
[Kotlin](../../core/src/test/kotlin/com/example/sostavslova/core/ExplicitCampaignParityTest.kt)

SHA-256 новых векторов
`2753aa94f6d66bcc70f10254e644c98df06dd5b799ebda50e717601581a2405e`,
реестра
`d9cda1106a0549168b42976169cfe0be5cf736e109c9f9001468a50a5726eedf`.

| Проверка | Результат |
| --- | --- |
| `python3 -m unittest discover tools/tests` | PASS, 648 тестов |
| `python3 -m unittest discover tools/tests -p 'test_campaign*.py'` | PASS, 125 исторических тестов повторно после сведения предикатов |
| `python3 -m unittest discover tools/tests -p 'test_explicit_campaign_profiles.py'` | PASS, 6 тестов повторно после уточнения отчёта импорта |
| `bash gradlew :core:test --tests '*ExplicitCampaignParityTest' --tests '*CampaignDatasetAuditTest' --tests '*Short15ProductionCampaignTest' --console=plain` | PASS |
| `validate_campaign.py --candidate-structure` с синтетическим short10 | PASS, Python и JVM подтвердили 10 уровней и 20 обязательных звёзд |
| `python3 tools/check_docs.py`, проверка чисел SPEC и `git diff --check` | PASS |
| Сверка с HEAD и базисом ACH-09 | PASS, содержимое production совпало побайтово |

Штатный gate выполняет оркестратор. Android-сборку и инструментальные
тесты в рамках MC-E10 не запускали.

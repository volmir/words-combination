# MC-E01. Начальный запас подсказок уровня

## Входы

На HEAD `542d4a346833ab1a42ed090d2702d61ef230b16d` подтверждены записи
`gate=passed` для MC-A04 и MC-C05. Пересчитаны SHA-256 входов обоих
решений и канонического утверждённого пакета MC-C05. Данные и
производственные assets совпадают с принятым базисом ACH-09
`39829a41df0b9c1b5049cc05fe4f19daf9cacb04`.
[MC-A04](MC-A04.md) · [MC-C05](MC-C05.md) · [Журнал](../../orchestrator/PROGRESS.md)

| Вход | SHA-256 файла |
|---|---|
| [MECHANICS_DECISION.json](MECHANICS_DECISION.json) | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |
| [LEX_DECISION.json](LEX_DECISION.json) | `9ec15fde2c56f236c4b47fd2bfe8682764d893d7d0f2ac6a5962c8da84572a75` |
| [normal-baseline.json](normal-baseline.json) | `46f0b84d010e910e0ad728cc3f81e4350bf0417a51f478d0482e0cdf8524c7a5` |
| [Установленная кампания](../../data/campaign.json) | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |
| [CAMPAIGN_SKETCH.md](CAMPAIGN_SKETCH.md) | `7952e5fdeed1de67882e0a3c10c9599b2b14d97ceb3515ed78dd9b2333bc63b7` |

У всех 15 уровней Обычной совпали исходник, этап и начальный запас
по снимку. L1–5 получают 5 подсказок, L6–10 получают 4, L11–15 получают 3.
Все 30 бюджетов в эскизе Короткой и Длинной входят в утверждённый диапазон 3–5.
Данные и эскиз остались в исходном виде.

## Реализация

- `CampaignLevel.initialHintBudget` хранит начальный запас. `HintRules.budget`
  читает его напрямую. `HintEconomy.legacyInitialBudget` применяется
  при создании старых фикстур и чтении старых данных без поля.
  Начисление каждые четыре слова, списание, бесплатная первая буква T4
  и восстановление лестницы используют прежние правила.
  [Модель](../../core/src/main/kotlin/com/example/sostavslova/core/Campaign.kt)
  · [Правила](../../core/src/main/kotlin/com/example/sostavslova/core/HintRules.kt)
  · [Экономика](../../core/src/main/kotlin/com/example/sostavslova/core/HintEconomy.kt)
- `CampaignJson.decode` требует целое поле на каждом уровне в строгом
  режиме `requireInitialHintBudget` и для профилей вне списка исторических.
  Совместимое чтение использует прежнее значение только при отсутствии поля.
  `CampaignValidator` принимает 3, 4 или 5.
  [Декодер](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignJson.kt)
  · [Валидатор](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignValidator.kt)

## Зависимости

`tools/simulate_campaign.py` по-прежнему берёт бюджет из `stage`.
MC-E11 должен использовать явное значение в активной проверке новых
пакетов и учесть его при чтении уровней в JVM-аудите. Исторический
симулятор сохранён для прежней диагностики.
[Python-симулятор](../../tools/simulate_campaign.py#L224)
· [JVM-аудит](../../core/src/test/kotlin/com/example/sostavslova/core/CampaignDatasetAudit.kt)

## Проверки и статус

| Проверка | Результат |
|---|---|
| `bash gradlew :core:test --tests 'com.example.sostavslova.core.HintRulesTest' --console=plain` | Перед правкой тест не компилировался из-за отсутствия поля. После правки PASS. |
| `bash gradlew :core:test :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin --console=plain` | PASS, 292 теста ядра, компиляция приложения и Android-тестов, проверка лицензий словаря. |
| `bash gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.sostavslova.data.CampaignJsonUpgradeTest --console=plain` | PASS, 2 теста на API 36. Проверены старый установленный профиль, строгий JSON и восстановление сохранённой лестницы. |
| `python3 tools/check_docs.py`, `python3 -m unittest discover -s tools/tests -p test_spec_campaign_numbers.py`, `git diff --check` | PASS. |

[Тесты ядра](../../core/src/test/kotlin/com/example/sostavslova/core/HintRulesTest.kt)
· [Android-тесты](../../app/src/androidTest/kotlin/com/example/sostavslova/data/CampaignJsonUpgradeTest.kt)

Локальная реализация MC-E01 проверена. Штатный gate остаётся за
оркестратором. Инструментальный запуск охватывал `CampaignJsonUpgradeTest`.

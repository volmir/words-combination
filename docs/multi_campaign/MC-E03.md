# MC-E03. Минимумы длины в ядре

## Входы

Входной HEAD — `20b7a8ed1c60a359159123caf688cec1e1b8f12b`.
В журнале подтверждён `gate=passed` для MC-A04, MC-E01 и предыдущей
задачи MC-E02. Сверены глобальный контракт, §8 концепции и §4 аудита.
[Журнал](../../orchestrator/PROGRESS.md) · [MC-A04](MC-A04.md) ·
[MC-E01](MC-E01.md) · [MC-E02](MC-E02.md) ·
[Концепция](../MULTI_CAMPAIGN_CONCEPT.md) · [Аудит](../MULTI_CAMPAIGN_AUDIT.md)

| Вход | SHA-256 |
| --- | --- |
| [Решение владельца](MECHANICS_DECISION.json) | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |
| [Снимок Обычной](normal-baseline.json) | `46f0b84d010e910e0ad728cc3f81e4350bf0417a51f478d0482e0cdf8524c7a5` |
| [Установленная кампания](../../data/campaign.json) | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |
| [Установленный словарь](../../data/words.txt) | `abea4d01108759ba9582cebf60ac8eafbeb739624248d4f96de8e46d87dc776a` |

Пересчитанные SHA-256 аналитики, расчётов и техпроекта совпали с
`inputSha256` решения владельца. Байты `data/` и существующих
производственных assets совпадают с принятым ACH-09
`39829a41df0b9c1b5049cc05fe4f19daf9cacb04`.

## Реализация

- `parseWordInput`, поиск через `WordIndex` и `GameState.submit` используют
  минимум 2. Принятые ответы попадают в `found`, сохраняются и входят
  в общую статистику. Сохранены нормализация ё→е, проверка кратности,
  точного словаря, повтора и исключение исходника.
  [Alphabet.kt](../../core/src/main/kotlin/com/example/sostavslova/core/Alphabet.kt) ·
  [WordIndex.kt](../../core/src/main/kotlin/com/example/sostavslova/core/WordIndex.kt) ·
  [GameState.kt](../../core/src/main/kotlin/com/example/sostavslova/core/GameState.kt)
- `TaskRules.evaluate` использует уникальные нормализованные слова от 3
  букв. T1/T2 применяют порог кампании 4, T3/T5 — собственные параметры.
  T7 сохраняет условие наличия буквы. Фиксированные цели T3/T4 и список
  T6 проверяются на минимум 3 в валидаторе.
  [TaskRules.kt](../../core/src/main/kotlin/com/example/sostavslova/core/TaskRules.kt) ·
  [CampaignValidator.kt](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignValidator.kt)
- `HintRules` проверяет минимум цели 3 при отборе кандидатов и
  восстановлении. Фильтр действует для выбора задания, автоматической
  и резервной цели, списка заданий и предварительной цены.
  Согласование при необходимости сбрасывает лестницу двухбуквенной цели
  с сохранением счётчиков. Начальный запас берётся из
  `CampaignLevel.initialHintBudget`. Одна единица начисляется за каждые
  четыре уникальных нормализованных ответа от 3 букв.
  [HintRules.kt](../../core/src/main/kotlin/com/example/sostavslova/core/HintRules.kt) ·
  [HintEconomy.kt](../../core/src/main/kotlin/com/example/sostavslova/core/HintEconomy.kt) ·
  [CampaignProgressReconciler.kt](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignProgressReconciler.kt)
- `AchievementRules` использует общее множество допустимых слов от 3
  букв для числителя, знаменателя и ближайшей долевой цели. Бесплатная
  первая буква T4 совместима с «Без подсказок». Существующий сборщик
  статистики получает общий пул из `GameState` и отдельный долевой пул из
  `AchievementRules`.
  [AchievementRules.kt](../../core/src/main/kotlin/com/example/sostavslova/core/AchievementRules.kt) ·
  [CampaignStatisticsAssembler.kt](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignStatisticsAssembler.kt)

В существующих тестах ядра и Android проверку «слишком коротко»
перенесли на однобуквенный ввод. Поисковый тест для «ёж» теперь проверяет
каноническое исходное слово и пустую выдачу. Проверка установленного
словаря по-прежнему требует минимум 3. Синтетические регрессии проверяют
пороги 1/2/3/4, обе стороны долей, зачёт T4/T6/T7, выбор подсказок,
начисление, сохранение ответов и купленной лестницы.
[WordLengthRulesTest.kt](../../core/src/test/kotlin/com/example/sostavslova/core/WordLengthRulesTest.kt)

## Проверки и зависимости

| Проверка | Результат |
| --- | --- |
| `bash gradlew :core:test --tests 'com.example.sostavslova.core.WordLengthRulesTest' --console=plain` | До изменения кода упали 6 из 7 новых тестов. После правок прошли все 7. |
| `bash gradlew :core:test :app:compileDebugAndroidTestKotlin --console=plain` | PASS. Ядро прошло 303 теста, включая 8 синтетических регрессий. Android-тесты скомпилированы. Сборка выполнила проверку лицензий словаря. |
| `python3 tools/check_docs.py`, проверка чисел SPEC и `git diff --check` | PASS. |
| Сверка production и защищённых путей | `git diff --exit-code` подтвердил совпадение production с ACH-09 и отсутствие изменений в `orchestrator/`. |

Штатный gate выполняет оркестратор. Android-тесты не запускались,
поскольку `adb devices -l` не показал подключённых устройств.
Обновление Android-интерфейса и формулировок относится к MC-E04.
Разделение порогов в Python, включая симуляцию и калибровку, относится
к MC-E10–E12. Формат сохранений и установленный контент сохранены.

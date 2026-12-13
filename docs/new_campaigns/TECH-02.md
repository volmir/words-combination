# TECH-02. Совместимость сохранений с STRAIGHT_A

TECH-01 завершён, его gate прошёл по журналу очереди. Ветка `main`
на момент начала проверки была чистой. В штатных путях старого сохранения
ветки `error` недостижимы. Рабочий код оставлен без правок.

## Хранение и отображение

| Путь | Что происходит с `STRAIGHT_A` |
|---|---|
| Чтение и запись | `CampaignLevelProgressDto.toCore()` сопоставляет строку с именем enum, а `fromCore()` записывает имя обратно. При согласовании и обновлении прогресса `AchievementRules.stored()` сохраняет прежнюю запись. При архивировании `ProgressRepository` сохраняет исходный JSON. |
| Выдача и цели | `AchievementRules` ограничивает выдачу и доступность активными видами. Ближайшая цель использует только долевые виды. |
| Игровая строка и диалог достижений | `GameViewModel` строит `earnedAchievements` через `active()`, а `visibleAchievements` через `visible()`. Из этих наборов строятся счётчик и список. |
| Карта, статистика и справка | `LevelsViewModel` и `CampaignStatisticsAssembler` фильтруют полученные и доступные виды до вычисления счётчиков. `AchievementStrip` также фильтрует наборы перед созданием значков. Справка перебирает `LevelAchievement.active`. В истории редакции показываются звёзды, уровни и статус «Мастер». |
| Диалог прохождения и финал | `LevelCompleteSummary.build()` фильтрует полученные, доступные и новые награды. `CampaignVictory` суммирует только активные. |
| Карточка новой награды | При открытии сохранения карточка не создаётся. После ответа `GameViewModel` добавляет карточку только при непустом наборе новых активных наград текущего уровня. Этот набор используется для одиночной карточки и размера группы. |

Три ветки `error` в `Achievements.kt` находятся в `achievementNameRes` (78),
`achievementCondition` (97) и отрисовке `AchievementGlyph` (383).
Одиночные `AchievementIcon` и `AchievementDialog` проверяют `isActive` до
вычисления текста и создания значка или диалога. Список достижений уровня
и карточка новой награды вызывают функции текста с уже отфильтрованными
данными. Прямой вызов этих функций с сырым ID был бы ошибкой вызывающего
кода. Все действующие вызовы проверены по исходникам.

Расширенный `GameViewModelTest` загружает старый JSON из DataStore с
`STRAIGHT_A` и `GIANT`, принимает новый ответ и проверяет состав карточки,
сохранённую запись, счётчик статистики и повторное открытие уровня.

## Контроль входов

SHA-256 файла `data/SHA256SUMS`
`da59f1786493024c6773b1724af283bbd31adc252b2359baa6068fa4a714e323`.
Это снимок хэшей 34 входных файлов, включая кампании, загадки, словарь,
частотность, источники и исторический `levels.json`. Проверка выполняется
из каталога `data` командой `sha256sum --quiet -c SHA256SUMS`.

## Результаты проверок

- **PASS** — 68 тестов ядра в четырёх целевых классах.

  ```bash
  bash gradlew :core:test --tests '*AchievementRulesTest' \
    --tests '*CampaignProgressReconcilerTest' --tests '*CampaignStatisticsAssemblerTest' \
    --tests '*LevelCompleteSummaryTest' --console=plain
  ```

- **PASS** — `bash gradlew :app:compileDebugAndroidTestKotlin --console=plain`.
- **PASS** — `bash gradlew :app:connectedDebugAndroidTest --console=plain` с
  `-Pandroid.testInstrumentationRunnerArguments.class`. На эмуляторе API 36
  прошли семь тестов. Фильтр включал:
  - `GameViewModelTest#legacyAchievementStaysInSavedProgressButNeverInActiveRewards`
  - `GameViewModelTest#fifteenthLevelShowsOnlyFinaleWithoutCompletionDialogOrDuplicateAwards`
  - `CampaignProgressDtoTest#unknownAchievementNamesAreIgnoredWithoutFailingRead`
  - `AchievementComponentsTest#historicalStraightANeverRendersIconOrDialog`
  - `CampaignMapUiTest#levelAchievementCounterIsInformationalAndWholeCardOpensLevel`
  - `GameAchievementsUiTest#compactRowShowsCounterProgressAndOpensTheLevelDialog`
  - `AchievementNoticeUiTest`
- **PASS** — `python3 tools/check_docs.py` и
  `python3 -m unittest discover -s tools/tests -p test_spec_campaign_numbers.py`.
- **PASS** — контроль всех файлов из `data/SHA256SUMS` до и после работы,
  `git diff --check`.
- **NOT RUN** — весь комплект инструментальных тестов. Запуск был целевым.
  Gate очереди выполняет оркестратор.

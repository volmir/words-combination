# REL2-UI03 — достижения на игровом экране

## Вход

Исходное дерево `f16a8f847ccb10a22df35f35c1c0a12e66b3ed6c` включает
завершённую REL2-QA01 (`e8ecc6c`) и постановку REL2-UI03. SHA-256
`data/manifest.json` установленного BAL-P02 —
`6069d176465629081eefc25c5a49f95139e071172eb039e40317fdcb35728e79`.
Сверены 19 856 слов, 7 активных видов наград, 45 уровней, 138 заданий
и 33 загадки T4. [Статус проекта](../PROJECT_STATUS.md)

## Изменения

- Открытие полного списка достижений перенесено с карточки карты на игровой
  экран. В `LevelButton` остался только информативный счётчик
  `level_achievements_${index}`. Нажатие на текст или любую другую часть
  разблокированной карточки открывает уровень. Нажатие на закрытый уровень
  по-прежнему показывает условие открытия.
- Содержимое окна вынесено в `LevelAchievementsDialog` в
  `ui/components/Achievements.kt`. Сохранены `WordsDialog`, заголовок с номером
  уровня, порядок `AchievementRules.visible`, неинтерактивные пиктограммы,
  реальные пороги, статусы «Получено»/«Не получено», кнопка закрытия,
  семантика и `testTag level_achievements_dialog`.
- `GameUiState` получил единый снимок текущего уровня: активные полученные
  награды, видимое объединение и `admissibleWordCount`. Он вычисляется в
  `publishSession` внутри существующей секции `computationDispatcher` и
  обновляется вместе с наблюдаемым сохранённым прогрессом. `STRAIGHT_A`
  исключён через `AchievementRules.active`/`visible`; ранее полученные
  активные награды остаются видимыми при изменившейся доступности.
- На `GameScreen` сразу после блока подсказок и перед найденными словами
  добавлена компактная строка: векторный кубок, счётчик
  `level_achievements_compact`, непрерывная полоса `earned/visible` и шеврон.
  Вся строка — одна кнопка с `Role.Button`, описанием «Достижения: N из M» и
  целью не меньше 48 dp. При нехватке ширины или крупном шрифте полоса
  переносится на вторую строку. При пустом объединении доступных и полученных
  активных видов строка скрыта.
- Окно привязано к слоту, идентичности кампании и номеру уровня. Оно закрывается
  кнопкой, Back и при появлении финала, диалога прохождения, выбора задачи
  подсказки, пояснений, перехода или внешней блокировки. При открытии
  используется тот же обработчик уведомлений, что и у выбора задачи подсказки.
  Закрытие сохраняет ввод, режим, прокрутку, подсказки и прогресс.
- Новый вход указан в правилах, README, спецификации и текущем статусе проекта.
  [Спецификация](../SPEC.md#9-достижения-за-уровень)

## Проверки

- **PASS** — `bash gradlew :app:compileDebugKotlin --console=plain` и
  `bash gradlew :app:compileDebugAndroidTestKotlin --console=plain`.
- **PASS** — `bash gradlew :app:lintDebug --console=plain`, 0 ошибок,
  15 предупреждений вне изменённых строк. Проверки графики, лицензий,
  загадок, notices и приватности также прошли при подготовке сборки.
- **PASS** — `python3 tools/check_docs.py`, `git diff --check` и
  `sha256sum --quiet --strict -c SHA256SUMS` из `data/`.
- **FAIL стенда, 118/120** — `bash gradlew :app:connectedDebugAndroidTest
  -Pandroid.testInstrumentationRunnerArguments.class=<список> --console=plain`
  на эмуляторе Android 16 (API 36, 1080×2340, 440 dpi, системная локаль en-US).
  В список вошли `GameAchievementsUiTest`, `GameViewModelTest`,
  `CampaignMapUiTest`, `LevelsLayoutTest`, `LevelsNavigationTest`,
  `AchievementComponentsTest`, `AchievementNoticeUiTest`, `LevelCompleteUiTest`,
  `CampaignGameUiTest`, `GameNavigationTest` и `RulesScreenTest`.
  В том числе прошли семь тестов нового блока. Они проверили порядок и пороги
  наград, динамику счётчика, сохранение введённых букв, конфликты окон,
  смену уровня и слота, ширину 320 dp и шрифт 200% в обеих темах.
  `LevelsLayoutTest.levelsWrapKeep48DpTargetsShowSavedStarsAndUseAdaptiveGrid`
  не дождался активного Android-дерева доступности, а `LevelsNavigationTest`
  остановился на Back из-за отсутствия фокуса окна. `adb shell dumpsys window`
  показал открытое окно ANR `com.android.systemui`. Перед повтором оно закрыто
  кнопкой Close app на эмуляторе, после чего System UI перезапустился.
- **PASS, 4/4** — повтор `:app:connectedDebugAndroidTest` с фильтром
  `com.example.sostavslova.ui.levels.LevelsLayoutTest,com.example.sostavslova.ui.levels.LevelsNavigationTest`.
  Прошли обе проверки, прерванные на первом запуске. Подтверждены открытие
  реального уровня касанием счётчика карты, закрытие списка через Back,
  исходное поведение закрытых уровней и одиночный вызов действия карточки
  при нажатии на счётчик с масштабом шрифта 200%.

## Не проверено

- Полный instrumentation-прогон и gate очереди. Результат REL2-QA01 по
  известному расхождению размеров буквенных слотов при 320 dp сохранён в
  [отчёте готовности к выпуску](RELEASE_READINESS_1_2_0.md).
- Интерфейс использует русские ресурсы приложения. Английского перевода
  интерфейса в проекте нет.

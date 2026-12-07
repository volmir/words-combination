# UI-FIN-01. Салют перед итоговым диалогом кампании

- [GameScreen.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/game/GameScreen.kt) показывает салют отдельным слоем поверх области игры. Пока идёт салют, итоговый диалог, баннеры и диалоги игры скрыты.
- [VictoryFireworks.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/game/VictoryFireworks.kt) сообщает о завершении `Animatable`. Пять залпов по 1200 мс с интервалом 440 мс дают 2960 мс при масштабе 1. При масштабе 0 или отсутствии одноразового события диалог открывается сразу.
- [WordsNavHost.kt](../../app/src/main/kotlin/com/example/sostavslova/nav/WordsNavHost.kt) передаёт актуальность игрового маршрута. При уходе посещение завершается и слой отменяется. При остановке экрана в фоне анимация прерывается, а итог остаётся доступен в том же посещении.
- [GameInput.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/game/GameInput.kt) и [GameViewModel.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/game/GameViewModel.kt) блокируют редактирование ответа до закрытия финала. Для показа используются существующие события и флаги сохранения.
- [CampaignGameUiTest.kt](../../app/src/androidTest/kotlin/com/example/sostavslova/ui/game/CampaignGameUiTest.kt) и [CampaignSessionUiTest.kt](../../app/src/androidTest/kotlin/com/example/sostavslova/ui/CampaignSessionUiTest.kt) проверяют порядок показа и жизненный цикл. Последовательность закреплена в [SPEC §1](../SPEC.md#1-кампании).

## Проверки

- До правки новый тест последовательности воспроизвёл дефект на эмуляторе. Во время салюта уже существовал узел `level_finale_dialog`.
- `bash ./gradlew :app:connectedDebugAndroidTest` с фильтром `android.testInstrumentationRunnerArguments.class` выполнил 77 тестов на эмуляторе Android 16 (API 36). Прошли 24 теста `CampaignGameUiTest`, 44 теста `GameViewModelTest` и 9 тестов `CampaignSessionUiTest`.
- Проверены порядок после подтверждённого сохранения, блокировка ввода и баннеров, нулевой масштаб, отсутствие события салюта, рекомпозиция, восстановление, возврат из фона, уход с уровня, смена кампании, повторный вход, новая победа после сброса, обычное прохождение уровня и потребление финала при закрытии.
- Профили `bash orchestrator/run.sh --check android`, `--check core` и `--check docs` прошли. Для `:core:test` Gradle подтвердил актуальность результата (`UP-TO-DATE`). Проверка `git diff --check` прошла.

## Ограничения проверки

Масштаб 0 проверен через `MotionDurationScale`, уход в фон и возврат через управляемый `Lifecycle`, восстановление через `StateRestorationTester`. Ручной прогон на физическом телефоне и отдельный прогон на других версиях Android не проводились.

# MC-S03. Навигация и ViewModel кампанийной сессии

## Входы

Входной HEAD `93ffb39f8dbecb0e0cad5482537061429bd16a50` соответствует MC-S02.
В журнале у MC-S02 и MC-P04 указан `gate=passed`. SHA технического дизайна
совпадает с решением MC-A04, SHA каталога и действующих игровых данных
совпадают с отчётами предшественников.
[Журнал](../../orchestrator/PROGRESS.md) · [Решение MC-A04](MECHANICS_DECISION.json) ·
[Технический дизайн](TECH_DESIGN.md)

| Вход | SHA-256 |
|---|---|
| [MC-S02.md](MC-S02.md) | `dc579fa999ad24d9a8a2c1ffc26aea7904ad2c77c7dc03ff667ed10496cbc59a` |
| [MC-P04.md](MC-P04.md) | `de375dd4e9aa2aceae0e48b6b9c3e8b234338b78a8c05ae54c308e1c39bca701` |
| `TECH_DESIGN.md` | `c0853d8223f333535d44b9784c03a5bd1808bad4ae945834b272216541a1dc8c` |
| Сгенерированный `campaign_catalog.json` | `b10b71550f047ba10af633342771305f2e59676643738b95f8999ffbc0f28f53` |
| `data/campaign.json` | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |
| `data/owned_riddles.json` | `5fa7b190eb212ab0f8c9ee30f4ff139904a8ce1bc92b41d8620e6c41b9421929` |

## Реализация

- `WordsApp` поднимает навигацию после восстановления сессии. Ключ
  `activeCampaignNavigationIdV1` записывается вместе с выбором в
  `progress.json` и меняется при каждом переходе в другую кампанию,
  включая A→B→A. Прежние сохранения используют ключ кампании как исходное
  значение. Смена открывает новый стек с картой и прокручивает её к уровню
  продолжения. Восстановление экрана, позиции карты и диалога выхода
  относится к той же сессии. Смена отменяет ожидающий выход из старой сессии.
  Ошибка оставляет экран текущей сессии и предлагает повтор.
  [WordsApp.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/WordsApp.kt) ·
  [ExitViewModel.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/ExitViewModel.kt) ·
  [ProgressRepository.kt](../../app/src/main/kotlin/com/example/sostavslova/data/ProgressRepository.kt)
- `level/{campaignKey}/{index}` проверяет принадлежность кампании до
  создания игровой ViewModel. Номер и доступ проверяются через
  `LevelRouteRules`. Прямые ссылки прежнего формата адресуют Обычную.
  Эффекты карты, игры и статистики выполняют переход только из текущего
  маршрута действующей сессии.
  [Destination.kt](../../app/src/main/kotlin/com/example/sostavslova/nav/Destination.kt) ·
  [WordsNavHost.kt](../../app/src/main/kotlin/com/example/sostavslova/nav/WordsNavHost.kt)
- Три ViewModel используют `CampaignScreenContext` с неизменяемым
  экземпляром сессии. Ответы, подсказки, посещения, пояснения,
  статистика, сброс и подтверждение финала адресуют её слот. Общий способ
  ввода проходит через тот же барьер операций. Сброс ждёт предшествующие
  сохранения, смена кампании ждёт сброс. Салют выдаётся только в сессии
  первой сохранённой победы. При возврате ожидающий диалог читается
  из слота и открывается без повторного салюта.
  [CampaignScreenContext.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/CampaignScreenContext.kt) ·
  [CampaignSelectionCoordinator.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignSelectionCoordinator.kt) ·
  [GameViewModel.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/game/GameViewModel.kt) ·
  [LevelsViewModel.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/levels/LevelsViewModel.kt) ·
  [StatsViewModel.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/stats/StatsViewModel.kt)

## Проверки

- `bash gradlew :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin
  --console=plain` прошла.
- `bash gradlew :app:connectedDebugAndroidTest --console=plain` с фильтром
  по `CampaignSessionUiTest`, `CampaignSelectionCoordinatorTest`,
  `CampaignProgressSlotsTest`, `ExitNavigationTest`, `ExitViewModelTest`,
  `GameNavigationTest`, `GameViewModelTest`, `LevelRouteAccessTest`,
  `LevelsNavigationTest`, `LevelsViewModelTest`, `StatsNavigationTest` и
  `CampaignJourneyUiTest` прошла. На эмуляторе API 36 выполнен 91 тест
  без сбоев и пропусков. Проверены быстрые переключения, ошибка и повтор,
  чужой и закрытый маршруты, восстановление карты и игры, изоляция
  прогресса, статистики и позднего финала, Back и игровой ввод.
  [CampaignSessionUiTest.kt](../../app/src/androidTest/kotlin/com/example/sostavslova/ui/CampaignSessionUiTest.kt) ·
  [LevelRouteAccessTest.kt](../../app/src/androidTest/kotlin/com/example/sostavslova/ui/levels/LevelRouteAccessTest.kt) ·
  [CampaignSelectionCoordinatorTest.kt](../../app/src/androidTest/kotlin/com/example/sostavslova/data/CampaignSelectionCoordinatorTest.kt)
- На debug APK с Обычной через `adb` открыт уровень 1. После поворота
  в альбомную ориентацию и обратно игра осталась на этом уровне. После
  HOME и `am kill` запуск из той же задачи восстановил уровень в новом
  процессе (PID 3038 → 3272). Системный Back вернул на карту.
- Каталог, кампания, загадки и словарь в debug APK совпали с исходными
  файлами побайтово.
- `python3 tools/check_docs.py`, `python3 -m unittest discover -s tools/tests
  -p test_spec_campaign_numbers.py` и `git diff --check` прошли.

## Границы и зависимости

Установленный пакет содержит только Обычную. Новые кампании проверяются
на синтетических данных. Сверка `data/`, контентных assets, `docs/SPEC.md`
и защищённых путей с входным HEAD прошла. Для MC-S04 доступны состояние
координатора и переход на карту после подтверждённого выбора. Для MC-S05
доступны сброс и финал в слоте сессии. Штатный gate выполняет оркестратор.

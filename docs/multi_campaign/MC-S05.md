# MC-S05. Статистика, сброс и финал кампании

## Входы

Входной HEAD `a3d9099bbf5bafb98483c24b49a28cfa5cb8786b` соответствует MC-S04. В журнале у MC-S01, MC-S03
и MC-S04 указан `gate=passed`. Сверены входы из их отчётов, решение MC-A04
и технический дизайн. [Журнал](../../orchestrator/PROGRESS.md) ·
[Решение MC-A04](MECHANICS_DECISION.json) · [Технический дизайн](TECH_DESIGN.md)

| Вход | SHA-256 |
| --- | --- |
| [MC-S01.md](MC-S01.md) | `f2a80ee9bf4422483e04381d2b1804f5150ac5a0c7b67c9f550953a71a69788f` |
| [MC-S03.md](MC-S03.md) | `8d8a2f2ac7a8d74cb9d6dcd1cd1575b4b99ba681df58d722491d81d475f50fb0` |
| [MC-S04.md](MC-S04.md) | `b2930dae8ae3690561c519e290279adabbca0751d0ed5072b04fb0a5257e78b5` |
| Каталог в `app/build/generated/verified-campaign-assets/` | `b10b71550f047ba10af633342771305f2e59676643738b95f8999ffbc0f28f53` |
| `data/campaign.json` | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |
| `data/words.txt` | `abea4d01108759ba9582cebf60ac8eafbeb739624248d4f96de8e46d87dc776a` |

## Результат

- `StatsViewModel` строит базу для кампании своей сессии из индекса поставляемого
  словаря и принимает прогресс того же слота с совпадающим `CampaignIdentity`.
  `CampaignStatisticsAssembler` сверяет номера и исходные слова в базе,
  считает допустимые находки и показывает объединение доступных и полученных
  активных наград. `StatsScreen` показывает все строки, включая группы без
  заголовков. Тест трёх слотов проверяет отдельные количества уровней, звёзд,
  находок и наград. [Статистика](../../app/src/main/kotlin/com/example/sostavslova/ui/stats/StatsViewModel.kt) ·
  [Сборщик](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignStatisticsAssembler.kt)
- Кнопка и подтверждение сброса называют кампанию этой сессии. Существующий
  барьер дожидается сохранения предыдущих операций, затем
  `resetCampaignProgress(slot)` очищает её снимок и архив. Смена кампании
  ждёт уже принятого сброса. Устаревший диалог не может сбросить новый слот.
  [Экран](../../app/src/main/kotlin/com/example/sostavslova/ui/stats/StatsScreen.kt) ·
  [Проверка сессий](../../app/src/androidTest/kotlin/com/example/sostavslova/ui/CampaignSessionUiTest.kt)
- `submitCampaignAnswerWithTransitions` возвращает `CampaignVictory` вместе
  с результатом сохранения первой полной победы R=M. Итоги и активные
  достижения берутся из того же снимка. `GameViewModel` открывает именованный
  диалог и выдаёт один запуск `VictoryFireworks` для актуального экрана.
  Уход с экрана, восстановление и смена сессии не запускают событие повторно,
  даже если диалог ещё не закрыли. Поле `finaleShown` используется для отметки
  закрытия и совместимости сохранений. Сброс слота снова разрешает победное событие. Исторический порог R<M
  сохраняет прежний зачёт уровня и карты. Уровневые награды, включая
  `NO_HINTS`, используют `AchievementRules`. `STRAIGHT_A` исключён из выдачи
  и отображения. [Транзакция](../../app/src/main/kotlin/com/example/sostavslova/data/ProgressRepository.kt) ·
  [Игровая модель](../../app/src/main/kotlin/com/example/sostavslova/ui/game/GameViewModel.kt)
- Проверка копии `progress.json` повторно открывает все три слота и архивы,
  настройки ввода и приветствия, активный выбор. Системная тема общая и
  управляется Android. Правила переноса по-прежнему разрешают только этот
  файл между устройствами на Android 12+. [Проверка файла](../../app/src/androidTest/kotlin/com/example/sostavslova/data/CampaignProgressSlotsTest.kt) ·
  [Правила Android](../../app/src/main/res/xml/data_extraction_rules.xml)

## Проверки

- PASS — `bash gradlew :core:test` с фильтрами
  `CampaignStatisticsAssemblerTest`, `CampaignRulesTest`,
  `LevelCompleteSummaryTest`, `AchievementRulesTest`. Прошли 57 тестов.
- PASS — `bash gradlew :app:compileDebugAndroidTestKotlin --console=plain`
  и `bash gradlew :app:lintDebug --console=plain`.
- PASS — `python3 tools/check_docs.py`, `python3 -m unittest discover
  -s tools/tests -p test_spec_campaign_numbers.py`, `git diff --check`.
  Данные, контентные assets и защищённые пути совпадают с входным HEAD.

- PASS — `bash gradlew :app:connectedDebugAndroidTest --console=plain`
  c фильтром `android.testInstrumentationRunnerArguments.class` на эмуляторе API 36.
  В итоговых результатах 102 разных теста прошли без пропусков. Из них 88
  прошли в общем запуске (`CampaignSessionUiTest`, `GameViewModelTest`,
  `CampaignGameUiTest`, `CampaignJourneyUiTest`, `StatsPresentationTest`,
  `CampaignProgressSlotsTest`). Все 14 тестов `StatsScreenTest` прошли
  отдельным повтором после исправления поиска строки в дереве семантики Compose.
  После первого запуска восстановлено прежнее уведомление о звезде и исправлена
  финальная фикстура с R<M. Поворот смоделирован восстановлением Compose.
  Перезапуск проверен повторным открытием файла новым DataStore.
- NOT RUN — перенос между физическими телефонами. Для текущей версии проверены
  чтение копии файла и правила Android. Штатный gate выполняет оркестратор.

Результат MC-S05 готов для проверки оркестратором и используется как вход MC-I01.

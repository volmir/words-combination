# MC-S01. Изоляция слотов прогресса

## Входы

Входной HEAD — `5903542b5548ca9251990402a53543eca2db41a3` (MC-P04).
Для MC-A04 и MC-P04 в журнале указан `gate=passed`. Сверены пункты 8–9
MC-A04, контрольные суммы его входных документов и текущий каталог Обычной.
[Журнал](../../orchestrator/PROGRESS.md) · [Решение MC-A04](MECHANICS_DECISION.json) · [Отчёт MC-P04](MC-P04.md)

| Вход | SHA-256 |
| --- | --- |
| `MECHANICS_DECISION.json` | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |
| `MC-P04.md` | `de375dd4e9aa2aceae0e48b6b9c3e8b234338b78a8c05ae54c308e1c39bca701` |
| Сгенерированный `campaign_catalog.json` | `b10b71550f047ba10af633342771305f2e59676643738b95f8999ffbc0f28f53` |
| `data/manifest.json` | `1c1e573b10063438eea18c2c6532ff9bfa542bb174da6d7c3d99b28522170b94` |
| `data/campaign.json` | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |
| `data/owned_riddles.json` | `5fa7b190eb212ab0f8c9ee30f4ff139904a8ce1bc92b41d8620e6c41b9421929` |

## Реализация

| `CampaignProgressSlot.campaignKey` | Прогресс | Архив и его числовые суффиксы |
| --- | --- | --- |
| `normal15` | `campaignProgressV2` | `campaignProgressV2Archive` |
| `short10` | `campaignProgressV2.short10` | `campaignProgressV2Archive.short10` |
| `long20` | `campaignProgressV2.long20` | `campaignProgressV2Archive.long20` |

- `CampaignContext.progressSlot` связывает дескриптор с постоянным слотом.
  `ProgressRepository` принимает этот слот явно и использует его для чтения,
  записи, согласования с текущей кампанией, кэша и архивов. Действующие
  вызовы по умолчанию используют Обычную. Снимок сохраняет прежний DTO и
  `CampaignIdentity`, рассчитанную по словам уровней.
  [CampaignProgressSlot.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignProgressSlot.kt) ·
  [CampaignRegistry.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignRegistry.kt) ·
  [ProgressRepository.kt](../../app/src/main/kotlin/com/example/sostavslova/data/ProgressRepository.kt)
- Одна очередь и один барьер `awaitSaved` обслуживают все слоты. Повтор
  игрового события и `onCampaignCommitted` получают исходный слот.
  Публикация происходит после завершения записи DataStore. Ошибки
  подготовки слота, выбора и сброса возвращаются вызывающему коду для
  явного повтора.
- Слот Обычной обслуживает существующие ключи v1 и прежний protobuf.
  При обнаружении старого файла хранилище фиксирует наличие источника.
  Его содержимое читается при обращении к Обычной, поэтому повреждение
  protobuf не мешает чтению и записи других слотов. Если зарегистрированный
  источник исчез или повреждён, Обычная получает ошибку, а отметка
  об ожидающем восстановлении остаётся в хранилище. Исходный файл сохраняется.
  [AppContainer.kt](../../app/src/main/kotlin/com/example/sostavslova/di/AppContainer.kt) ·
  [LegacyPreferencesMigration.kt](../../app/src/main/kotlin/com/example/sostavslova/data/jsonstore/LegacyPreferencesMigration.kt) ·
  [Preferences.kt](../../app/src/main/kotlin/com/example/sostavslova/data/jsonstore/Preferences.kt)
- `resetCampaignProgress(slot)` удаляет снимок, архивы, кэш и отложенные
  повторы этого слота. `clearAll` очищает поддерживаемые слоты и настройки.
  Приветствие, способ ввода и `activeCampaignKeyV1` общие и хранятся в
  `files/datastore/progress.json`. Правила переноса Android и содержимое
  текущего пакета сверены с входным HEAD.

## Проверки

- `bash gradlew :app:compileDebugKotlin --console=plain` прошла.
- На эмуляторе API 36 выполнен `bash gradlew :app:connectedDebugAndroidTest`
  с фильтром классов прогресса, восстановления, совместимости, реестра,
  контейнера, игры и навигации. Прошли 167 тестов, без ошибок и пропусков.
  Синтетические слоты проверены на одинаковых
  словах и identity. Проверены запись после смены выбора, повтор после
  ошибки, сброс и сохранение чужих архивов, чтение после копирования файла
  и перезапуска, отложенное чтение прежнего protobuf.
  Регрессия с исчезнувшим protobuf воспроизвелась до исправления и прошла
  после него. Лог итогового запуска — `build/mc-s01-instrumentation-recheck.log`.
  [Тесты слотов](../../app/src/androidTest/kotlin/com/example/sostavslova/data/CampaignProgressSlotsTest.kt) ·
  [Тесты прежнего формата](../../app/src/androidTest/kotlin/com/example/sostavslova/data/JsonPreferencesMigrationTest.kt)
- `python3 tools/check_docs.py`, `python3 -m unittest discover -s tools/tests -p test_spec_campaign_numbers.py`,
  `python3 -m unittest discover -s tools/tests -p test_backup_rules.py` и `git diff --check` прошли.
  Сверка `git diff --exit-code HEAD -- data app/src/main/assets app/src/main/res/xml app/src/main/AndroidManifest.xml docs/SPEC.md orchestrator` прошла.

## Границы и зависимости

Перенос проверен копированием разрешённого файла и повторным открытием
хранилища. Системный перенос между физическими телефонами не запускался.
Прежний protobuf остаётся локальным источником. Его прогресс попадает в
переносимый JSON при восстановлении Обычной.
Штатный gate выполняет оркестратор. API выбора и `progressSlot` доступны
для MC-S02 и MC-S03.

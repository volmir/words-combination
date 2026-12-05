# MC-P03. Каталог кампаний и assets в Gradle

## Входы

Работа началась на `eeed37c85692fa1a50e839626318372f0df39c96`.
Журнал подтвердил `gate=passed` для MC-P02. SHA-256 отчёта MC-P02
`e2dc79c3f454f6a0522d59bef6ca3482cfba617c10f63684e7018c4821b09c42`.
Проверены `BALANCE.sha256` и оба SHA синтетической установки MC-P02.
`payload_manifest.json` имеет
`de85f87860f88bd662c560d6775a8e706b241fadcd0dcf2f167b47790ab73ba2`,
`SHA256SUMS` имеет
`6c685eac93f16aba6379a8e9f9f8a8fa186bc27494c93b5b2f9ce6b47d94405b`.
[MC-P02](MC-P02.md) · [Журнал](../../orchestrator/PROGRESS.md) ·
[SHA входов баланса](BALANCE.sha256)

## Реализация

- `verifyOwnedHints` использует `campaign_build_assets.py` и верификатор
  MC-P02. Для прежнего пакета Обычной сохранён контракт прав short15.
  Для трёх кампаний проверяется канонический манифест с точными входами,
  правами, отчётами и `SHA256SUMS`. `verifyDictionaryLicenses` также запускает
  действующие проверки графики и библиотечных notices. `verifyDefinitionsAudit`
  сохраняет строгую проверку допуска к release для обоих форматов.
- `campaign_catalog.json` версии 1 содержит `defaultKey`, упорядоченные ID,
  профили, ключи названий, счётчики и ссылки на файлы кампаний и загадок с SHA.
  Инвентарь SHA остаётся в `app/build/generated/verified-campaign-assets/`.
  `CAMPAIGN_CATALOG_SHA256` берётся из этого инвентаря. Совместимые
  `CAMPAIGN_SHA256`, `CAMPAIGN_PROFILE` и `RIDDLES_SHA256` выводятся из
  записи `normal15` того же каталога. SHA однокампанийного каталога
  `b10b71550f047ba10af633342771305f2e59676643738b95f8999ffbc0f28f53`.
- `syncDictionaryAssets` проверяет лишние файлы перед копированием. После
  копирования он сверяет точный перечень и SHA всех файлов, включая источники
  слов и notices. Проверка выполняется и при повторной сборке с теми же входами.
  APK-аудит использует ту же проекцию и побайтово сверяет assets архива.
- `InstalledCampaignDatasetTest` выполняет `CampaignDatasetAudit` на каждой
  установке из манифеста и воспроизводит сохранённый маршрут до финала.
  Профиль, число уровней, звёзд и загадок берутся из записи кампании. JVM
  сверяет хэши, набор целей T4 и достижение всех звёзд. Android test assets
  содержат `golden_search.json` и `witness_<id>.json` для каждой кампании.
  Исторический `bal-05-witnesses.json` служит источником для single normal.

[Gradle](../../app/build.gradle.kts) · [Верификация и проекция](../../tools/campaign_build_assets.py) ·
[Проверка APK](../../tools/audit_public_package.py) ·
[Тест JVM](../../core/src/test/kotlin/com/example/sostavslova/core/InstalledCampaignDatasetTest.kt)

## Проверки

- На действующем single normal JVM воспроизвела 15 уровней и 52 звезды,
  проверила 17 загадок. Запускались `:core:test`, `:app:verifyDictionaryLicenses`,
  `:app:assembleDebug`, `:app:compileDebugAndroidTestKotlin`, `:app:lintDebug` и
  `tools/audit_public_package.py --profile debug`.
- В изолированной копии Gradle с синтетическим пакетом MC-P02 проверены
  `:core:test --tests '*InstalledCampaignDatasetTest'`, `:app:verifyDefinitionsAudit`,
  `:app:assembleDebug` и `:app:syncAndroidTestDictionary`. JVM воспроизвела
  маршруты на 10/15/20 уровнях с 13/18/23 синтетическими звёздами. В APK
  сверены 17 assets, SHA каталога
  `2e57f8d6afeafabca22ca24458d98308c807274c0082a7f16aa79f2895480efa`
  совпал с BuildConfig. Для staging использовался явный тестовый контракт
  прав MC-P02. Штатный Gradle берёт production-контракт по правилу MC-P02.
- В staging Gradle отклонил устаревший SHA в манифесте даже после пересчёта
  `SHA256SUMS`, лишний, отсутствующий и повреждённый файл входного пакета,
  а также лишний, пропущенный при копировании и изменённый при копировании
  asset. Логи сохранены в `.local/multi-campaign-review/mc-p03/gradle-ekid4pl9/`.
- `:app:assembleRelease` прошёл в отдельной копии без конфигурации ключа.
  Проверка `tools/audit_public_package.py --profile release` приняла
  содержимое неподписанного APK. `:core:test` прошёл 325 тестов, запуск
  `unittest` по модулям `tools/tests` прошёл 665 тестов. Выполнены
  `tools/check_docs.py`, `test_spec_campaign_numbers` и `git diff --check`.

## Непроверенное

Android-инструментальные тесты скомпилированы. Устройства и эмулятора для
исполнения не было. Два Python-модуля подготовки и публикации релиза
используют запрещённые в этой задаче Git-операции и пропущены при локальном
прогоне. Штатный gate запускает оркестратор.

## Дальше

MC-P04 использует `campaign_catalog.json` и `CAMPAIGN_CATALOG_SHA256` для
загрузки реестра. Действующие `data/`, прежние контентные assets и числа
в `SPEC.md` сверены побайтово. Сборка использовала прежние зависимости,
настройки подписи и release. Git HEAD и защищённые пути остались прежними.

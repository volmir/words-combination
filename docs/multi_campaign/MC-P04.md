# MC-P04. Реестр кампаний и изоляция данных

## Входы

Входной HEAD — `b74334bb76760e9ec8235392c4cebfd39fd1ee89`.
Журнал подтверждает `gate=passed` для MC-P03 и MC-E09. Сверены отчёты,
решение MC-A04, SHA каталога Обычной и SHA действующих данных.
[MC-P03](MC-P03.md) · [MC-E09](MC-E09.md) · [Журнал](../../orchestrator/PROGRESS.md) ·
[Решение MC-A04](MECHANICS_DECISION.json)

| Вход | SHA-256 |
| --- | --- |
| Отчёт MC-P03 | `00f67778bf1b0fc950dc96a11b9d85f479b701ca74d645e6be2dd16a16a18b6f` |
| Отчёт MC-E09 | `367dae35efb88181cfa3cbf811acdd5a68644ea0695fefb0ec1ad2312c13751f` |
| Решение MC-A04 | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |
| Действующий `campaign_catalog.json` | `b10b71550f047ba10af633342771305f2e59676643738b95f8999ffbc0f28f53` |
| `data/campaign.json` | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |
| `data/owned_riddles.json` | `5fa7b190eb212ab0f8c9ee30f4ff139904a8ce1bc92b41d8620e6c41b9421929` |

## Реализация

- `CampaignCatalog` проверяет SHA по `BuildConfig.CAMPAIGN_CATALOG_SHA256`,
  канонический JSON, схему, ключ по умолчанию, уникальность ключей,
  соответствие профилей, ключей названий и точных имён файлов. Порядок
  берётся из каталога. Однокампанийный пакет даёт одну запись `normal15`
  с историческим профилем `short15-all-stars-v1` и прежними путями
  `campaign.json` и `owned_riddles.json`. Установленный комплект из трёх
  кампаний использует `short10`, `normal15` и `long20` с новыми профилями.
- `CampaignRegistry.context(key)` проверяет SHA байтов кампании, использует
  валидатор профиля MC-E09 и сверяет число уровней и звёзд. Связанный
  `JsonRiddlesRepository` проверяет SHA, точное множество целей T4 и число
  текстов до выдачи контекста. Контекст кэшируется по дескриптору. Ошибка
  загрузки или запрос отсутствующей кампании возвращаются вызывающему коду.
  Повтор после ошибки заново проверяет ресурсы запрошенного дескриптора.
- `AppContainer` подключает действующие экраны к контексту по умолчанию.
  Все контексты получают один `WordRepository` с общим индексом
  и метаданными узнаваемости. Для MC-S01 доступен стабильный ключ
  `context.descriptor.key`. Слоты сохранений входят в MC-S01.

[CampaignCatalog.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignCatalog.kt) ·
[CampaignRegistry.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignRegistry.kt) ·
[LevelsRepository.kt](../../app/src/main/kotlin/com/example/sostavslova/data/LevelsRepository.kt) ·
[RiddlesRepository.kt](../../app/src/main/kotlin/com/example/sostavslova/data/RiddlesRepository.kt) ·
[AppContainer.kt](../../app/src/main/kotlin/com/example/sostavslova/di/AppContainer.kt)

## Проверки

- `bash gradlew :app:compileDebugKotlin --console=plain` прошла.
- `bash gradlew :app:lintDebug :core:test --console=plain` прошла.
  Лицензионная проверка выполнилась как зависимость. Отдельный свежий
  запуск `bash gradlew :core:test --rerun --console=plain` прошёл.
- `bash gradlew :app:connectedDebugAndroidTest` с фильтром по
  `CampaignRegistryTest`, `LevelsRepositoryTest`, `JsonRiddlesRepositoryTest`,
  `AppContainerTest` и `InstalledCampaignProgressTest` прошла на эмуляторе API 36.
  Выполнены 17 тестов. Проверены кэш и повторы, раздельные тексты для одинаковой
  цели T4, отсутствие чужого текста, общий индекс и узнаваемость, ошибки SHA
  каталога и обоих видов assets, отсутствие каталога, assets и выбранной
  кампании, чужой набор T4, профиль, путь, ключ названия, счётчики и дубликат
  ключа. Проверен действующий пакет Обычной, включая чтение загадок через
  прежний вход из `AppContainer`.
- `python3 tools/audit_public_package.py --apk app/build/outputs/apk/debug/app-debug.apk
  --profile debug --output build/mc-p04-apk-audit.json` подтвердила соответствие
  упакованных assets исходным файлам, включая все 17 загадок Обычной.
- `python3 tools/check_docs.py`, `python3 -m unittest discover -s tools/tests
  -p test_spec_campaign_numbers.py` и `git diff --check` прошли.

[CampaignRegistryTest.kt](../../app/src/androidTest/kotlin/com/example/sostavslova/data/CampaignRegistryTest.kt) ·
[AppContainerTest.kt](../../app/src/androidTest/kotlin/com/example/sostavslova/di/AppContainerTest.kt)

## Границы проверки

Реестр трёх кампаний проверен на синтетических assets. На эмуляторе исполнен
указанный набор Android-тестов. Штатный gate выполняет оркестратор.
Действующие `data/`, контентные assets и `docs/SPEC.md` сверены с входным HEAD.

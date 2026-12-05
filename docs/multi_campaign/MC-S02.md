# MC-S02. Безопасное переключение кампаний

## Входы

Входной HEAD `6dc01d1b340a36198f5e520ae7502e32a250604b` соответствует MC-S01.
В журнале у MC-S01 указан `gate=passed`. SHA технического дизайна совпадает
с утверждённым MC-A04, а SHA каталога, манифеста, Обычной и её загадок
совпадают с отчётом MC-S01. [Журнал](../../orchestrator/PROGRESS.md) ·
[Отчёт MC-S01](MC-S01.md) · [Решение MC-A04](MECHANICS_DECISION.json) ·
[Технический дизайн](TECH_DESIGN.md)

| Вход | SHA-256 |
| --- | --- |
| `MC-S01.md` | `f2a80ee9bf4422483e04381d2b1804f5150ac5a0c7b67c9f550953a71a69788f` |
| `TECH_DESIGN.md` | `c0853d8223f333535d44b9784c03a5bd1808bad4ae945834b272216541a1dc8c` |
| Сгенерированный `campaign_catalog.json` | `b10b71550f047ba10af633342771305f2e59676643738b95f8999ffbc0f28f53` |

## Реализация

- `AppContainer.campaignSelection` создаёт один координатор поверх реестра
  и существующего `ProgressRepository`. Ключ `activeCampaignKeyV1` находится
  в общем `progress.json`. Отсутствие значения открывает Обычную. Список
  доступных кампаний берётся из проверенного каталога. В текущем пакете он
  содержит только Обычную. [AppContainer.kt](../../app/src/main/kotlin/com/example/sostavslova/di/AppContainer.kt)
- `CampaignSelectionCoordinator.state` публикует сессию, каталог, занятость
  и локализуемую ошибку. Запросы обрабатываются в порядке поступления.
  `tryStartOperation` атомарно проверяет экземпляр сессии и регистрирует
  операцию в `trackOperation`. Приём действий закрыт сразу после запроса
  и до обработки всей очереди. Даже после возврата в кампанию операции
  прежнего экземпляра сессии отклоняются.
  [CampaignSelectionCoordinator.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignSelectionCoordinator.kt)
- Переключение ждёт `awaitSaved`, проверяет дескриптор, контент и прогресс
  целевого слота, сохраняет выбор в DataStore и публикует новую сессию.
  Повтор текущего выбора сохраняет экземпляр сессии. Ошибка при переключении
  оставляет прежнюю сессию, а `retry()` повторяет весь запрос. Сохранение
  выбора исключено из повторов общего барьера.
- При запуске читается записанный выбор. Неизвестный или отсутствующий в
  каталоге сохранённый ключ оставляет все слоты и сам ключ на месте и
  предлагает явно выбрать установленную кампанию. Способ ввода и приветствие
  общие, отметки о просмотренных пояснениях остаются в своих слотах.
  [Строки состояния](../../app/src/main/res/values/strings.xml)

## Проверки

- `bash gradlew :app:compileDebugKotlin --console=plain` и
  `bash gradlew :app:lintDebug --console=plain` прошли.
- `bash gradlew :app:connectedDebugAndroidTest` с фильтром классов
  `CampaignSelectionCoordinatorTest`, `CampaignProgressSlotsTest`,
  `CampaignRegistryTest`, `ExitSaveBarrierTest`. На эмуляторе API 36 прошли
  все 17 тестов. Проверены задержанная запись старой сессии, A→B→C, сбои
  записи и повтор, неизвестный ключ, изоляция пояснений и состав каталога.
  Восстановление проверено новым экземпляром DataStore на том же файле
  и на копии файла после записи выбора до публикации сессии.
  [CampaignSelectionCoordinatorTest.kt](../../app/src/androidTest/kotlin/com/example/sostavslova/data/CampaignSelectionCoordinatorTest.kt)
- `python3 tools/check_docs.py`,
  `python3 -m unittest discover -s tools/tests -p test_spec_campaign_numbers.py`,
  `git diff --check` и сверка защищённых путей прошли.

## Границы и зависимости

Данные, контентные assets, SPEC и защищённые пути побайтово совпадают с HEAD.
MC-S03 использует экземпляр сессии и приём операций для навигации и
ViewModel. MC-S04 отображает выбор и сообщения из состояния координатора.
Системное завершение Android-процесса отдельно не проверялось. Штатный gate
выполняет оркестратор.

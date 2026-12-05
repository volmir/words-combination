# MC-S04. Выбор кампании и индикация прогресса

## Входы

Входной HEAD `a61da51b9c55983b080ac960240504dd39aa3784` соответствует MC-S03.
В [журнале](../../orchestrator/PROGRESS.md) у MC-S03 указан `gate=passed`.
Хэши отчётов MC-S02 и MC-P04, технического дизайна, каталога и данных
совпали с [отчётом MC-S03](MC-S03.md). Хэш технического дизайна также
совпал с [решением MC-A04](MECHANICS_DECISION.json).

| Вход | SHA-256 |
|---|---|
| `MC-S03.md` | `8d8a2f2ac7a8d74cb9d6dcd1cd1575b4b99ba681df58d722491d81d475f50fb0` |
| `MECHANICS_DECISION.json` | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |
| `app/build/generated/verified-campaign-assets/campaign_catalog.json` | `b10b71550f047ba10af633342771305f2e59676643738b95f8999ffbc0f28f53` |
| `data/campaign.json` | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |
| `data/owned_riddles.json` | `5fa7b190eb212ab0f8c9ee30f4ff139904a8ce1bc92b41d8620e6c41b9421929` |

## Реализация

- `WordsDrawer` показывает установленные кампании по числу уровней. Название
  берётся из ресурсов по `titleKey`, число уровней и максимум звёзд из
  проверенного дескриптора. `CampaignSelectionCoordinator.observeStars`
  читает снимки соответствующих слотов и считает звёзды через `CampaignRules.stars`
  по заданиям проверенного контекста. Меню подписывается на счётчики при
  открытии, неизвестное значение показывает прочерком. В поставляемой
  сборке есть только строка Обычной.
  [Меню](../../app/src/main/kotlin/com/example/sostavslova/ui/components/WordsDrawer.kt) ·
  [Координатор](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignSelectionCoordinator.kt)
- `WordsApp` отправляет выбор напрямую координатору. Отмеченная строка
  меняется после сохранения выбора, пункты блокируются на время операции.
  Ошибка и повтор доступны в открытом меню и через сообщение при закрытом
  меню. При недоступном сохранённом ключе окно восстановления предлагает
  установленные кампании. После смены используется переход MC-S03 на карту
  с уровнем продолжения. `WordsTopBar` показывает активное название на карте,
  в игре и в статистике. В игре название занимает место заголовка.
  [WordsApp](../../app/src/main/kotlin/com/example/sostavslova/ui/WordsApp.kt) ·
  [Шапка](../../app/src/main/kotlin/com/example/sostavslova/ui/components/WordsTopBar.kt)
- `WordsNavHost` передаёт каталог на существующий экран `RulesScreen`.
  Правила описывают самостоятельный прогресс, длину и сложность, назначение
  этапов, обязательные звёзды, утверждённые механики и учёт двухбуквенных
  существительных. Исправлено устаревшее ожидание маршрута игры в
  `ComponentInteractionTest`: проверяется точный формат MC-S03
  `level/{campaignKey}/{index}`.
  [Правила](../../app/src/main/kotlin/com/example/sostavslova/ui/screens/Screens.kt) ·
  [Строки](../../app/src/main/res/values/strings.xml)

## Проверки

- PASS — `bash gradlew :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin
  :app:lintDebug :app:connectedDebugAndroidTest --console=plain` с фильтром
  `android.testInstrumentationRunnerArguments.class` по
  `CampaignSessionUiTest`, `MainScenariosUiTest`, `RulesScreenTest`,
  `ComponentLayoutTest` и `ComponentInteractionTest`. На эмуляторе API 36
  прошли 34 теста без пропусков. Проверены вариант с одной установленной
  кампанией, три синтетические кампании, звёзды разных слотов, семантика
  выбора и блокировки, ошибка и повтор, возврат к карте, активное название,
  правила, светлая тема и тёмная тема при 320 × 480 dp и масштабе шрифта 200%.
- PASS — `python3 tools/check_docs.py`, `python3 -m unittest discover
  -s tools/tests -p test_spec_campaign_numbers.py` и `git diff --check`.
- PASS — побайтовая сверка установленного каталога, кампании, загадок и
  словаря в debug APK. `data/`, контентные assets, `docs/SPEC.md`
  и защищённые пути совпадают с входным HEAD.
- NOT RUN — ручное прослушивание TalkBack. Служба отсутствует на эмуляторе.

## Границы и зависимости

Для MC-S05 доступна индикация активной кампании на экране статистики.
Пакет трёх кампаний проверяется на синтетических данных. Публикация
и установка нового контента в задачу не входят. Штатный gate выполняет
оркестратор.

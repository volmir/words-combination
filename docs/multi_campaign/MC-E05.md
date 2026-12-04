# MC-E05. Задание на количество длинных слов

## Входы

Входной HEAD — `f379287cff9a8deccbeb856bea3561e8d7a1e1b2`.
В журнале у MC-A04, MC-E03 и MC-E04 записан `gate=passed`.
Параметры T8 и границы задачи сверены с глобальным контрактом, §7 и §8
концепции, §4 и §5 аудита.
[Контракт](../../orchestrator/TASKS.md) · [Журнал](../../orchestrator/PROGRESS.md) ·
[Концепция](../MULTI_CAMPAIGN_CONCEPT.md) · [Аудит](../MULTI_CAMPAIGN_AUDIT.md)

| Вход | SHA-256 |
| --- | --- |
| [Решение владельца](MECHANICS_DECISION.json) | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |
| [MC-E03](MC-E03.md) | `b1114662c0063a656adbbedf14f23c51c003f0df341541894da478c410ab62a6` |
| [MC-E04](MC-E04.md) | `df5afbe7dbc56358c9119a20655b284af4d9dc3d929fd96dc5c10852eb1beb6e` |
| [Установленная кампания](../../data/campaign.json) | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |
| [Установленный словарь](../../data/words.txt) | `abea4d01108759ba9582cebf60ac8eafbeb739624248d4f96de8e46d87dc776a` |

SHA-256 аналитики, расчётов и техпроекта совпали с `inputSha256`
решения MC-A04. Хэши установленных входов совпали со снимком MC-E03/04.

## Реализация

- `CampaignTask.T8(id, n, minLength)` требует положительного `n` и
  допускает минимум 5 или 6 букв. При отсутствии `minLength` в JSON
  используется 5. Валидатор проверяет границы длины исходника. Проверены
  уровни с группировкой и без неё, а также копия профиля Обычной в памяти.
  [Campaign.kt](../../core/src/main/kotlin/com/example/sostavslova/core/Campaign.kt) ·
  [CampaignValidator.kt](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignValidator.kt) ·
  [CampaignJson.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignJson.kt)
- `TaskRules.wordPredicate` используется в зачёте и подборе цели
  подсказки. T8 считает уникальные нормализованные слова от заданной
  длины. Одна находка может продвинуть T1, T3 и T8. Исключения T3
  применяются только к T3. Запреты целей уровня действуют при выборе,
  резервном подборе и восстановлении подсказок.
  [TaskRules.kt](../../core/src/main/kotlin/com/example/sostavslova/core/TaskRules.kt) ·
  [HintRules.kt](../../core/src/main/kotlin/com/example/sostavslova/core/HintRules.kt)
- T8 использует стандартные буквенные ступени и подпись минимальной
  длины. Хранилище продолжает записывать имена типов через имеющийся
  `CampaignProgressDto`. При согласовании сравниваются оба параметра T8.
  Лестница неподходящей цели сбрасывается с сохранением счётчиков.
  [HintLadder.kt](../../core/src/main/kotlin/com/example/sostavslova/core/HintLadder.kt) ·
  [HintPanelModel.kt](../../core/src/main/kotlin/com/example/sostavslova/core/HintPanelModel.kt) ·
  [CampaignProgressDto.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignProgressDto.kt) ·
  [CampaignProgressReconciler.kt](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignProgressReconciler.kt)
- Карточка Android показывает требуемое число слов, минимальную длину
  и текущий счёт. Добавлены пояснение первого показа и описание в
  правилах. Синтетические проверки охватывают границы счёта и длины,
  повторы, пересечение T1/T3/T8, выбор и восстановление подсказки,
  чтение JSON, цикл записи и чтения DTO и тексты Android.
  [CampaignTasks.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/game/CampaignTasks.kt) ·
  [Screens.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/screens/Screens.kt) ·
  [strings.xml](../../app/src/main/res/values/strings.xml)

## Проверки и зависимости

| Проверка | Результат |
| --- | --- |
| `bash gradlew :core:test --tests 'com.example.sostavslova.core.TaskRulesTest' --tests 'com.example.sostavslova.core.CampaignTest' --tests 'com.example.sostavslova.core.CampaignProgressReconcilerTest' --console=plain` | PASS после реализации. До появления T8 регрессии остановились на компиляции. |
| `bash gradlew :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin --console=plain` | PASS, включая проверку лицензий словаря как зависимость сборки. |
| `bash gradlew :core:test :app:compileDebugAndroidTestKotlin :app:lintDebug --console=plain` | PASS, 308 тестов ядра, компиляция Android-тестов и lint. |
| `python3 tools/check_docs.py`, проверка чисел SPEC и `git diff --check` | PASS, включая три теста чисел SPEC. |
| Сверка production и защищённых путей | `git diff --exit-code 39829a4 -- data app/src/main/assets` и `git diff --exit-code HEAD -- orchestrator` прошли. |

`adb devices -l` показал пустой список. Android-тесты скомпилированы,
их выполнение на устройстве или эмуляторе не проверено. Штатный gate
выполняет оркестратор. Python-паритет относится к MC-E10.
T8 доступен движку и синтетическим кампаниям. Установленная Обычная
кампания сохраняет 15 уровней, 52 обязательные звезды и задания T1–T7.

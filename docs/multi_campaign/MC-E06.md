# MC-E06. Разные первые буквы

## Входы

Входной HEAD — `3efe1fad63624e7d8829116f11a8f8f55e58f126`.
MC-A04 и непосредственно предшествующая задача MC-E05 имеют `gate=passed`.
Пункт 2 MC-A04 утверждает T9 с минимумом в три буквы и порядок замены
купленной подсказки после покрытия буквы. Хэши трёх файлов из
`inputSha256` совпали с решением владельца.
[Контракт](../../orchestrator/TASKS.md) · [Журнал](../../orchestrator/PROGRESS.md) ·
[Концепция](../MULTI_CAMPAIGN_CONCEPT.md) · [Аудит](../MULTI_CAMPAIGN_AUDIT.md)

| Вход | SHA-256 |
| --- | --- |
| [Решение владельца](MECHANICS_DECISION.json) | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |
| [Отчёт MC-A04](MC-A04.md) | `4739f8e27df7b853a29ce33b4fd62ea7d01e594b7b77acff076ea7ab3c6a2f09` |
| [Отчёт MC-E05](MC-E05.md) | `4643c02ece4a19aab89405d6a6496d71edaa1a0f972a6428837b33d953b1d48d` |
| [Установленная кампания](../../data/campaign.json) | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |
| [Установленный словарь](../../data/words.txt) | `abea4d01108759ba9582cebf60ac8eafbeb739624248d4f96de8e46d87dc776a` |

## Реализация

- `CampaignTask.T9(id, n)` считает разные первые буквы нормализованных слов
  длиной от трёх букв. Валидатор требует положительный `n` в пределах числа
  разных букв исходника. Словарную достижимость проверяет JVM-аудит, выбирая
  по одному слову на каждую нужную букву. Установленная кампания
  побайтово совпадает с базисом ACH-09.
  [Campaign.kt](../../core/src/main/kotlin/com/example/sostavslova/core/Campaign.kt) ·
  [TaskRules.kt](../../core/src/main/kotlin/com/example/sostavslova/core/TaskRules.kt) ·
  [CampaignValidator.kt](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignValidator.kt) ·
  [CampaignDatasetAudit.kt](../../core/src/test/kotlin/com/example/sostavslova/core/CampaignDatasetAudit.kt)
- `HintRules` проверяет покрытие при автоматическом и явном выборе,
  в списке задач и при расчёте цены. Для незавершённого T9 общий резерв
  также исключает покрытые начала. Покрытие буквы или завершение T9
  останавливает продажу ступеней старой цели. Открытый шаблон остаётся
  виден, можно сменить предпочтительное задание. Успешная покупка
  сохраняет замену, новый шаг и расход в одной записи DataStore.
  При отсутствии цели, средств или при сбое записи открытый шаблон
  и расход сохраняются. Повтор того же запроса обрабатывает существующая
  проверка `expectedShownSteps`.
  [HintRules.kt](../../core/src/main/kotlin/com/example/sostavslova/core/HintRules.kt) ·
  [ProgressRepository.kt](../../app/src/main/kotlin/com/example/sostavslova/data/ProgressRepository.kt)
- `CampaignJson` читает порог T9. DTO сохраняет тип, лестницу и историю
  через существующие поля. Согласование распознаёт суффикс `-t9` и
  сравнивает параметры задания. Карточка, пояснение первого показа,
  правила и панель подсказок показывают механику T9. ViewModel берёт
  доступность переключения из модели панели.
  [CampaignJson.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignJson.kt) ·
  [CampaignProgressDto.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignProgressDto.kt) ·
  [CampaignProgressReconciler.kt](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignProgressReconciler.kt) ·
  [HintPanelModel.kt](../../core/src/main/kotlin/com/example/sostavslova/core/HintPanelModel.kt) ·
  [CampaignTasks.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/game/CampaignTasks.kt) ·
  [GameScreen.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/game/GameScreen.kt) ·
  [GameViewModel.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/game/GameViewModel.kt) ·
  [Screens.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/screens/Screens.kt) ·
  [strings.xml](../../app/src/main/res/values/strings.xml)

## Проверки

| Проверка | Результат |
| --- | --- |
| `bash gradlew :core:test --tests '*TaskRulesTest' --tests '*CampaignDatasetAuditTest' --console=plain` | PASS после реализации. До добавления T9 тесты останавливались на компиляции. |
| `bash gradlew :core:test :app:compileDebugAndroidTestKotlin :app:lintDebug --console=plain` | PASS. 312 тестов ядра, компиляция Android-тестов, lint, проверка лицензий словаря как зависимость сборки. |
| JUnitCore для `CampaignProgressRepositoryTest` и `CampaignProgressDtoTest` на JVM | PASS, 34 теста. Замена T9 проверена с файловым DataStore, перезапуском, внедрённым сбоем записи и повтором запроса. |
| `bash gradlew :core:auditCampaign` на временной выборке заданий T9 из эскиза | PASS. JVM и Python `validate_campaign.answers_for` дали одинаковые наборы слов из действующего словаря для всех семи исходников. Доступные буквы к порогу — комиссар 7/6, спокойствие 8/7, демократия 10/8, инспектор 9/7, представление 11/8, криминалист 9/8, профессионал 9/6. |
| `python3 tools/check_docs.py`, проверка чисел SPEC и `git diff --check` | PASS. |
| `git diff --exit-code 39829a4 -- data app/src/main/assets` и `git diff --exit-code HEAD -- orchestrator` | PASS. |

`adb devices -l` показал пустой список. Compose-тест и тест ViewModel на
устройстве или эмуляторе не выполнялись. Штатный gate выполняет оркестратор.
Python-правила и конфигурируемые профили относятся к MC-E10, симуляция и
проверка полного набора заданий — к MC-E11. Сверка семи порогов касается
только T9 на установленном словаре.

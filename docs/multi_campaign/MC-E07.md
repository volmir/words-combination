# MC-E07. Два ответа с заданным окончанием

## Входы

Входной HEAD — `3a1a01c6f860a11c34ca076b7158bdb6232be176`.
В журнале MC-A04, MC-E05 и MC-E06 имеют `gate=passed`. Пункт 3
MC-A04 утверждает `n=1` по умолчанию и `n=2` для окончаний в 2–3 буквы.
Сверены три хэша `inputSha256` и ссылки на предыдущие результаты в MC-E06.
[Контракт](../../orchestrator/TASKS.md) · [Журнал](../../orchestrator/PROGRESS.md) ·
[Концепция](../MULTI_CAMPAIGN_CONCEPT.md) · [Аудит](../MULTI_CAMPAIGN_AUDIT.md)

| Вход | SHA-256 |
| --- | --- |
| [Решение владельца](MECHANICS_DECISION.json) | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |
| [MC-A04](MC-A04.md) | `4739f8e27df7b853a29ce33b4fd62ea7d01e594b7b77acff076ea7ab3c6a2f09` |
| [MC-E05](MC-E05.md) | `4643c02ece4a19aab89405d6a6496d71edaa1a0f972a6428837b33d953b1d48d` |
| [MC-E06](MC-E06.md) | `dd375c6adb1cbab57983a8e842823e5c159b10393799cfa4a817120e0d44a8da` |
| [Установленная кампания](../../data/campaign.json) | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |
| [Установленный словарь](../../data/words.txt) | `abea4d01108759ba9582cebf60ac8eafbeb739624248d4f96de8e46d87dc776a` |

## Реализация

- `CampaignTask.T5`, Android-декодер и JVM-аудит читают `n` со значением
  1 при отсутствии поля. Валидатор принимает только 1 и 2. Для двух
  ответов он требует окончание в 2–3 буквы. Счётчик использует прежние
  условия окончания и длины для каждого уникального нормализованного
  ответа. Всё задание даёт одну звезду при достижении порога.
  [Campaign.kt](../../core/src/main/kotlin/com/example/sostavslova/core/Campaign.kt) ·
  [TaskRules.kt](../../core/src/main/kotlin/com/example/sostavslova/core/TaskRules.kt) ·
  [CampaignValidator.kt](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignValidator.kt) ·
  [CampaignJson.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignJson.kt) ·
  [CampaignDatasetAudit.kt](../../core/src/test/kotlin/com/example/sostavslova/core/CampaignDatasetAudit.kt)
- Новая подсказка к T5 выбирает ненайденный ответ по тому же предикату.
  Лестница отмечает позиции окончания как известные. При восстановлении
  неподходящая цель сбрасывается с сохранением счётчиков. DTO хранит ответы,
  ID звезды и лестницу в существующих полях. Согласование при наличии
  прежней конфигурации учитывает `n` через сравнение модели и пересчитывает
  звезду из найденных слов при изменении порога.
  [HintRules.kt](../../core/src/main/kotlin/com/example/sostavslova/core/HintRules.kt) ·
  [HintLadder.kt](../../core/src/main/kotlin/com/example/sostavslova/core/HintLadder.kt) ·
  [CampaignProgressDto.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignProgressDto.kt) ·
  [CampaignProgressReconciler.kt](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignProgressReconciler.kt)
- Android показывает «2 слова», счёт и пояснение для двух ответов.
  Для одного ответа используются прежние заголовок и пояснение.
  [CampaignTasks.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/game/CampaignTasks.kt) ·
  [GameScreen.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/game/GameScreen.kt) ·
  [strings.xml](../../app/src/main/res/values/strings.xml)

## Проверки

| Проверка | Результат |
| --- | --- |
| `bash gradlew :core:test --tests '*TaskRulesTest' --tests '*CampaignTest' --tests '*CampaignProgressReconcilerTest' --console=plain` | PASS после реализации. До добавления поля `n` новые тесты останавливались на компиляции. |
| `bash gradlew :core:test :app:lintDebug --console=plain` | PASS. 315 тестов ядра, включая сравнение старого условия для каждого доступного слова на всех пяти уровнях Обычной с T5, и Android lint. |
| `bash gradlew :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin --console=plain` | PASS, включая проверку лицензий словаря как зависимость. |
| JVM-запуск `CampaignProgressDtoTest` через JUnitCore и метода `t5DefaultsToOneAndAcceptsOnlyAnExplicitIntegerOneOrTwo` с Android `R.jar` | PASS. Семь DTO-тестов и регрессия JSON. |
| `python3 tools/check_docs.py` и `python3 -m unittest discover -s tools/tests -p test_spec_campaign_numbers.py` | PASS. |
| `git diff --exit-code 39829a4 -- data app/src/main/assets`, `git diff --exit-code HEAD -- orchestrator`, `git diff --check` | PASS. |

Реализация и локальные проверки завершены. `adb devices -l` показал
пустой список, поэтому Compose-тест не выполнялся на устройстве или
эмуляторе. Штатный gate выполняет оркестратор. Python-паритет относится
к MC-E10. Запас из шести допустимых ответов, включая четыре знакомых,
проверяется при подготовке контента.

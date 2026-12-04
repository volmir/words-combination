# MC-E08. Тематические задания T6

## Входы

Входной HEAD — `9a8e69d0803b0279bcb8a73726f95b7276b1f552`. В журнале
MC-A04, MC-C02 и MC-E07 имеют `gate=passed`. Сверены входные SHA-256
обоих решений, опись MC-C02 и порядок утверждённых исходников, включая
замену S03 на «комиссар». [Контракт](../../orchestrator/TASKS.md) ·
[Журнал](../../orchestrator/PROGRESS.md) · [Концепция](../MULTI_CAMPAIGN_CONCEPT.md) ·
[Аудит](../MULTI_CAMPAIGN_AUDIT.md)

| Вход | SHA-256 |
| --- | --- |
| [MC-A04, решение о механиках](MECHANICS_DECISION.json) | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |
| [MC-C02, утверждённые исходники и концепции](SOURCES_DECISION.json) | `9eaff9cdf859a75be01c1c40b5d8284db7d9c1c5fa9d6da64fbf5a846de1edb2` |
| Пакет MC-C02 v2, канонический JSON без `package_sha256` | `a959685cbe360bc0aea205663ecdcf5484649fbc3f0c3069240eda8980dabbe6` |
| [MC-E07](MC-E07.md) | `3971db63520cea6ce670ecc353b606d1aa8e7bdc716147634e0ae5003464a506` |
| [Таксономия](../../tools/categories.json) | `3645c58714ec8e90dd72bdd39f67e8994e4b69691d36a13e37992f8bc0bdf044` |
| [Кампания Обычная](../../data/campaign.json) | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |
| [Словарь](../../data/words.txt) | `abea4d01108759ba9582cebf60ac8eafbeb739624248d4f96de8e46d87dc776a` |
| [Индекс INT-02](../dictionary_campaign_review/int-02-sources/owned_hint_index.json) | `0c18fbab1f330773c435195366793020dd7cfc36c8892aa8679886c776d33e5a` |

## Категории

Все семь используемых ключей уже сопоставлены русским подписям Android.
Пороги и размеры пулов Короткой и Длинной приведены по предварительным
`tasks` и `t6_probe` рубежа MC-C02. Проверены уникальность примеров,
принадлежность текущему словарю, составимость и `0 < n ≤ pool`.

| Кампания и позиция | Ключ | Подпись | Порог / размер списка |
| --- | --- | --- | --- |
| Обычная L10 | `animals` | Животные | 2 / 25 |
| Обычная L14 | `professions` | Профессии и занятия | 4 / 18 |
| Короткая S06 | `food` | Еда и продукты | 1 / 2 |
| Короткая S10 | `animals` | Животные | 3 / 14 |
| Длинная L05 | `animals` | Животные | 3 / 11 |
| Длинная L09 | `body` | Тело | 2 / 5 |
| Длинная L11 | `food` | Еда и продукты | 3 / 8 |
| Длинная L15 | `clothing` | Одежда и обувь | 2 / 3 |
| Длинная L19 | `family` | Семья и отношения | 2 / 7 |
| Длинная L20 | `music` | Музыка | 2 / 5 |

Другие тематические ключи справочника — `birds`, `fish`, `insects`, `plants`,
`fruits`, `vegetables`, `drinks`, `cooking`, `home`, `furniture`, `utensils`,
`tools`, `technology`, `transport`, `buildings`, `places`, `nature`, `weather`,
`materials`, `health`, `people`, `society`, `education`, `science`, `language`,
`literature`, `art`, `sport`, `work`, `time`, `feelings`, `actions`.
Служебный `other` имеет перевод, а Python-валидатор отклоняет его как тему T6.
[Таксономия](../../tools/categories.json) ·
[CategoryNames.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CategoryNames.kt) ·
[strings.xml](../../app/src/main/res/values/strings.xml)

## Поведение

- Карточка задания и лестница подсказок используют общий `categoryName`.
  Для неизвестного ключа он показывает «Неизвестная тема». Новый Compose-тест
  проверяет все семь подписей и это сообщение.
  [CampaignTasks.kt](../../app/src/main/kotlin/com/example/sostavslova/ui/game/CampaignTasks.kt) ·
  [GameSubmissionUiTest.kt](../../app/src/androidTest/kotlin/com/example/sostavslova/ui/game/GameSubmissionUiTest.kt)
- `CampaignValidator` проверяет уникальность темы в пределах одного вызова
  для кампании, уникальность локальных ответов и `0 < n ≤ pool`. Это даёт
  использовать `animals` в трёх кампаниях и `food` в двух. Ядро засчитывает
  допустимые слова от трёх букв из `T6.words`. Подсказка к `animals` среди
  новых целей по-прежнему предпочитает слова от четырёх букв. Регрессия для
  остальных тем проверяет выбор знакомого слова и исключение внешнего слова.
  [CampaignValidator.kt](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignValidator.kt) ·
  [HintRulesTest.kt](../../core/src/test/kotlin/com/example/sostavslova/core/HintRulesTest.kt)
- Python сверяет тему с таксономией и пересчитывает локальный список по
  категориальным свидетельствам. `owned_hints` проверяет назначение каждого
  слова T6, а `build_owned_hints` сверяет полноту и уникальность категории
  в пределах кампании. Пересчёт по индексу INT-02 подтвердил оба действующих
  списка Обычной. [validate_campaign.py](../../tools/validate_campaign.py) ·
  [owned_hints.py](../../tools/owned_hints.py) ·
  [build_owned_hints.py](../../tools/build_owned_hints.py) ·
  [Индекс INT-02](../dictionary_campaign_review/int-02-sources/owned_hint_index.json)

## Проверки

| Проверка | Результат |
| --- | --- |
| Сверка SHA-256, ключей и подписей Python-скриптом, `sha256sum -c docs/multi_campaign/SOURCES_CANDIDATE.sha256` | Совпали все 40 ключей и подписей, оба действующих списка Обычной и хэши утверждённых входов. |
| `:core:test --tests '*HintRulesTest'` и полный `:core:test` | 316 тестов в полном прогоне, включая обе темы Обычной, ограничения T6 и приоритет животных. |
| `bash gradlew :app:lintDebug :app:assembleDebug :app:compileDebugAndroidTestKotlin --console=plain` в одном запуске с полным `:core:test` и целевым Android-тестом | PASS, включая проверку прав на загадки и лицензий словаря как зависимости сборки. |
| `:app:connectedDebugAndroidTest` с фильтром `GameSubmissionUiTest#t6CategoryNamesUseExistingThemesAndIdentifyUnknownKeys` | До изменения подтверждён сбой для неизвестного ключа. После правки на `emulator-5580` прошла проверка восьми подписей. |
| `python3 -m unittest discover tools/tests` | 642 теста, PASS. |
| `python3 tools/check_docs.py` и `python3 -m unittest discover -s tools/tests -p test_spec_campaign_numbers.py` | PASS. |
| `git diff --exit-code 39829a4 -- data app/src/main/assets`, `git diff --exit-code HEAD -- orchestrator`, `git diff --check` | PASS. |

Редакционная полнота, границы тематик и окончательный выбор ответов новых
кампаний относятся к MC-D02/03/05. Из Android-тестов на эмуляторе выполнен
целевой тест T6. Штатный gate выполняет оркестратор.

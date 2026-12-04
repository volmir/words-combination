# MC-E02. Визуальные группы кампании

## Входы

На входном HEAD `39bad1d6e29e4197b5086755d3457bdaee97568d` в журнале
подтверждены MC-A02 и предыдущая задача MC-E01 с `gate=passed`.
Сверены контракт очереди, концепция, аудит и решение владельца.
[Журнал](../../orchestrator/PROGRESS.md) · [MC-A02](MC-A02.md) ·
[MC-E01](MC-E01.md) · [MC-A04](MC-A04.md)

| Вход | SHA-256 |
| --- | --- |
| [Техпроект](TECH_DESIGN.md) | `c0853d8223f333535d44b9784c03a5bd1808bad4ae945834b272216541a1dc8c` |
| [Решение владельца](MECHANICS_DECISION.json) | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |
| [Снимок Обычной](normal-baseline.json) | `46f0b84d010e910e0ad728cc3f81e4350bf0417a51f478d0482e0cdf8524c7a5` |
| [Установленная кампания](../../data/campaign.json) | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |

## Реализация

- `CampaignLevel.stage: Int?` хранит вычисленную ссылку либо `null`.
  Валидатор принимает пустой список групп, а при наличии групп требует
  положительные уникальные ID и полное покрытие 1…N диапазонами в порядке
  уровней. Проверки расписаний исторических профилей сохранены.
  [Модель](../../core/src/main/kotlin/com/example/sostavslova/core/Campaign.kt)
  · [Валидатор](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignValidator.kt)
- `CampaignJson.decode` определяет группу по диапазону, сверяет переданную
  ссылку и разрешает `titleKey` через реестр Android-ресурсов. Шесть прежних
  ключей и начальный бюджет выводятся из номера только при чтении
  совместимого старого JSON без этих полей. Новый JSON задаёт бюджет в
  каждом уровне и ключ названия в каждой группе. Обычная сохраняет
  15 уровней, шесть прежних групп, 52 звезды, 17 загадок и бюджеты 5/4/3.
  [Декодер](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignJson.kt)
  · [Ключи](../../app/src/main/kotlin/com/example/sostavslova/data/StageNames.kt)
- `CampaignRules.recordLevel` сверяет параметры открытого уровня без
  визуальной ссылки. Регрессия сравнивает запись и согласование сохранений
  при перегруппировке и снятии групп, включая ответы, задания и ID,
  достижения, бюджет, identity и открытие ровно следующего уровня.
  [Правила](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignRules.kt)
  · [Тест](../../core/src/test/kotlin/com/example/sostavslova/core/CampaignRulesTest.kt)
- Карта вставляет разделители по началу диапазонов и сохраняет позицию
  рекомендуемого уровня. Тап по закрытой карточке передаётся существующей
  проверке ViewModel, чтобы показать условие доступа и на карте без групп.
  Статистика собирает полный список строк и при наличии групп выводит
  разделители. Игровая шапка выводит название из ключа группы или только
  номер уровня. Все подписи групп используют прежние ресурсы.
  [Карта](../../app/src/main/kotlin/com/example/sostavslova/ui/levels/LevelsScreen.kt)
  · [Сборка статистики](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignStatisticsAssembler.kt)
  · [Статистика](../../app/src/main/kotlin/com/example/sostavslova/ui/stats/StatsScreen.kt)
  · [Игровая шапка](../../app/src/main/kotlin/com/example/sostavslova/ui/game/GameScreen.kt)

Байты production сверены с принятым ACH-09
`39829a41df0b9c1b5049cc05fe4f19daf9cacb04`. Регистрация новых профилей,
проверки генераторов и активная симуляция остаются в MC-E09–E11.
Согласованные названия новых групп потребуются при подготовке контента.

## Проверки

| Проверка | Результат |
| --- | --- |
| Узкий `:core:test` с фильтрами `CampaignTest`, `CampaignRulesTest`, `CampaignStatisticsAssemblerTest` | Новые тесты до изменения модели не компилировались. После правок PASS. Прежнее ожидание ошибки для пустого списка групп заменено по новому контракту. |
| `bash gradlew :core:test :app:assembleDebug :app:compileDebugAndroidTestKotlin :app:lintDebug --console=plain` | PASS. Ядро прошло 295 тестов. Выполнены сборка, компиляция Android-тестов, lint и проверка лицензий словаря. |
| `bash gradlew :app:connectedDebugAndroidTest` с фильтром классов и методов | PASS, 20 тестов на эмуляторе API 36. Запущены `CampaignJsonUpgradeTest`, `LevelsRepositoryTest`, `InstalledCampaignProgressTest`, `StatsPresentationTest` и сценарии карты, игры и статистики с группами и без них. |
| `python3 tools/check_docs.py`, `python3 -m unittest discover -s tools/tests -p test_spec_campaign_numbers.py`, `git diff --check` | PASS. |
| Сверка production | `git diff --exit-code` подтвердил совпадение `data/` с ACH-09. Содержимое пяти соответствующих assets в debug APK совпало с файлами `data/` побайтово. |

Выполнены локальные проверки MC-E02. Полный набор Android-сценариев
и штатный gate в рамках этой сессии не запускались.

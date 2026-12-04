# MC-E09. Структурная валидация и производственные профили Kotlin

## Входы и статус

Входной HEAD — `6a43e5007d893927e3eda670be7025cf455f4f3d` (MC-E08).
В журнале завершены MC-E01, MC-E02, MC-E05–MC-E08; MC-E03 и MC-E04
дополнительно задают раздельные пороги длины и приём двухбуквенных находок.
Отчёты всех входов присутствуют, противоречий с контрактом не найдено.
[Контракт](../../orchestrator/TASKS.md) ·
[Журнал](../../orchestrator/PROGRESS.md) ·
[Концепция](../MULTI_CAMPAIGN_CONCEPT.md) ·
[Аудит](../MULTI_CAMPAIGN_AUDIT.md) ·
[Технический дизайн](TECH_DESIGN.md)

| Вход | SHA-256 |
| --- | --- |
| [MC-A04, решение о механиках](MECHANICS_DECISION.json) | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |
| [MC-E01](MC-E01.md) | `7a6af3323b0bf697b272f6b17674d4635af040a466dc8722d4b495d9c1c573c3` |
| [MC-E02](MC-E02.md) | `9e6225b3351cf83447a978c79bfc13dc5875f0554e5ec85413d8e75949a90315` |
| [MC-E05](MC-E05.md) | `4643c02ece4a19aab89405d6a6496d71edaa1a0f972a6428837b33d953b1d48d` |
| [MC-E06](MC-E06.md) | `dd375c6adb1cbab57983a8e842823e5c159b10393799cfa4a817120e0d44a8da` |
| [MC-E07](MC-E07.md) | `3971db63520cea6ce670ecc353b606d1aa8e7bdc716147634e0ae5003464a506` |
| [MC-E08](MC-E08.md) | `88685894ff94c04826a1d2e80d15a734ab9a5fe7dcced2feef5bc564374db4d3` |
| [Кампания Обычная](../../data/campaign.json) | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |
| [Словарь](../../data/words.txt) | `abea4d01108759ba9582cebf60ac8eafbeb739624248d4f96de8e46d87dc776a` |
| [Манифест](../../data/manifest.json) | `1c1e573b10063438eea18c2c6532ff9bfa542bb174da6d7c3d99b28522170b94` |
| [Векторы валидации](../../tools/campaign_validation_vectors.json) | `ac977119a0e882ad79fbb164c284cbf725a953dac0e577003da4494651cec506` |

## Что сделано

`CampaignValidator` остаётся единственным источником общих инвариантов v2:
канонические и уникальные исходные слова, последовательные номера, непустые
уникальные ID заданий, один экземпляр типа на уровень, M/R в 1–5, цели и роли
T3–T7, исключения, диапазоны и покрытие визуальных групп. Производственные
ограничения вынесены в `ProductionCampaignValidator` и исторические
`Release30CampaignValidator` / `Short15CampaignValidator`.
[CampaignValidator.kt](../../core/src/main/kotlin/com/example/sostavslova/core/CampaignValidator.kt)

`ProductionCampaignProfile` теперь явно перечисляет шесть поддерживаемых ID.
Исторические `release-30`, `short15-release-v1` и `short15-all-stars-v1`
сохраняют прежнюю строгость, включая 30/100, фиксированные 6 групп,
допустимый R<M в release-профиле и R=M в all-stars. Для новых
`short10-all-stars-v1`, `normal15-all-stars-v1`, `long20-all-stars-v1`
проверяются точное число уровней 10/15/20, R=M, исходник 8–13 букв и явный
целый `initialHintBudget` в декодерах. Число визуальных групп новыми
профилями не фиксируется: допускаются ноль, произвольные ID и любые
непересекающиеся диапазоны, покрывающие все уровни. Все поддерживаемые типы
T1–T9 разрешены в любой кампании; комбинации остаются контентом.

Неизвестный profile отклоняется `ProductionCampaignProfile.fromId`,
`ProductionCampaignValidator.validate(campaign, profileId)`,
`CampaignJson.decode` и `CampaignDatasetAudit`. Историческое 30/100-расписание
больше не зависит от порядка `TaskType.entries`: типы этапов заданы явным
списком T1–T5, а мастер-этап по-прежнему требует T6 и T7.
[CampaignJson.kt](../../app/src/main/kotlin/com/example/sostavslova/data/CampaignJson.kt) ·
[CampaignDatasetAudit.kt](../../core/src/test/kotlin/com/example/sostavslova/core/CampaignDatasetAudit.kt)

Декодер аудита обновлён под новые профили: обязательные целые поля, обязательный
`titleKey` у явных групп, вывод группы из диапазона при отсутствии ссылки уровня,
явный бюджет вместо исторического fallback. Для старых фикстур и профилей
сохранён прежний путь чтения `stage`/`initialHintBudget`.

Обычная кампания проверяется отдельной регрессией: 15 уровней, 52 звезды,
6 этапов, явный бюджет 5/4/3 по диапазонам, 17 целей T4 и полный набор T1–T7.
Снимок `data/` не изменён; действующий профиль `short15-all-stars-v1` в
`app/build.gradle.kts` до MC-I02 не переключался.
[Short15ProductionCampaignTest.kt](../../core/src/test/kotlin/com/example/sostavslova/core/Short15ProductionCampaignTest.kt)

## Проверки

| Проверка | Результат |
| --- | --- |
| `bash gradlew :core:test --tests '*CampaignTest' --tests '*CampaignDatasetAuditTest' --tests '*Short15ProductionCampaignTest' --console=plain` | PASS |
| `bash gradlew :core:test --console=plain` | PASS |
| `bash gradlew :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin --console=plain` | PASS, включая проверки лицензий словаря и прав на загадки как зависимости |
| `bash orchestrator/run.sh --check android` | PASS: compileDebugKotlin, lintDebug, compileDebugAndroidTestKotlin |
| `bash orchestrator/run.sh --check data` | PASS: verifyDictionaryLicenses и `:core:test` |
| `python3 tools/check_docs.py` | PASS |

Instrumentation не исполнялась: `android`-профиль её только компилирует, эмулятор
в этой сессии не запускался. Python-проверки `tools/` не запускались: Kotlin-код
менялся, синхронизация Python — предмет MC-E10. Исторические fixtures
`release-30`/`short15-release-v1` прошли без ослабления.

## Дальше

MC-E10 синхронизирует те же профили и предикаты в Python и на общих векторах.
Установка данных, каталог кампаний, переключение default и слоты сохранений
остаются за MC-I02/MC-P/MC-S.

# REL2-DOC01 — справка, документация и описания игры

## Входы

Работа начата с `c0f64070b85918f51ab94695ac97dfb1357125a0`. У REL2-UI01
и REL2-UI02 в журнале статус gate passed. В дереве каталог по умолчанию
выбирает Короткую на новой установке, а таблица правил читает дескрипторы.
[REL2-UI01](REL2-UI01.md) · [REL2-UI02](REL2-UI02.md) ·
[BAL-Q01](../campaign_balance/BAL-Q01.md)

| Вход | SHA-256 |
|---|---|
| `data/manifest.json` | `6069d176465629081eefc25c5a49f95139e071172eb039e40317fdcb35728e79` |
| `data/payload_manifest.json` | `e9e7d49e7c9a0e8b280b3d5294a801eab6439dd8982556410f3dd9856680cfdd` |
| `data/words.txt` | `af09f66a2022cd4731779bbde57de26d766e3c9f5d932c8dd30284c6f06fd5f7` |

| Кампания | Уровней | Визуальных групп | Заданий и звёзд | Загадок T4 |
|---|---:|---:|---:|---:|
| Короткая | 10 | 3 | 28 | 4 |
| Обычная | 15 | 6 | 49 | 16 |
| Длинная | 20 | 5 | 61 | 13 |
| Всего | 45 | 14 | 138 | 33 |

В словаре 19 856 слов, включая 29 двухбуквенных существительных. R=M для
каждого уровня. В `:core` семь активных видов достижений и доли 1/8, 1/5
и 1/3. «Отличник» читается как исторический идентификатор. Поведение T1–T9
сверено по `TaskRules` и экранным текстам, история звёзд по политике
миграции, финал по SPEC и приёмке UI-FIN-01. [SPEC](../SPEC.md) ·
[Миграция](../campaign_balance/BAL-D04-MIGRATION.md)

## Изменения

- «Об игре» использует установленный каталог для числа кампаний и уровней,
  репозиторий словаря для числа слов и `BuildConfig` для версии. Текст
  лицензий сохраняет атрибуцию русского Викисловаря и Kaikki/Wiktextract,
  CC BY-SA 4.0 для словарных данных и CC0-1.0 для собственных загадок без
  фиксированного числа. Толкования Викисловаря в APK не поставляются.
  [Уведомления](../../legal/THIRD_PARTY_NOTICES.txt)
- В правилах уточнены зачёт от трёх букв, условия заданий, история
  прежней редакции, салют и доступность «Гиганта мысли». Условия зачёта,
  начисления звёзд, подсказок и наград остались в существующей логике.
- README, AGENTS, SPEC, PROJECT_STATUS, INDEX, QA_CHECKLIST и RELEASE_PROCESS
  сверены с BAL-P02. Данные прежней редакции INT-03 и прежний протокол QA-01
  явно помечены как исторические. 15/6/49 у Обычной и сведения о техническом
  выпуске 1.1.1 оставлены в их контексте.
- Русские и английские Fastlane описания обновлены для трёх кампаний и
  русскоязычной игры. Политика конфиденциальности сверена с манифестом и
  двумя XML правил Android. Сетевых разрешений нет, облачное копирование
  отключено. Android 12+ допускает только системный перенос
  `files/datastore/progress.json` между телефонами. На Android 7–11 перенос
  отключён. [Политика](../PRIVACY_POLICY.md)
- Данные, notices, утверждения владельца, исторические отчёты, существующие
  changelog, версия и релизные артефакты сохранены.

## Проверки

- **PASS** — `python3 tools/check_docs.py`,
  `python3 -m unittest discover -s tools/tests -p test_spec_campaign_numbers.py`
  (5 тестов), `git diff --check`.
- **PASS** — `sha256sum --strict -c SHA256SUMS --quiet` в `data/`. Скрипт
  на Python пересчитал уровни, группы, задания и загадки по JSON, слова по
  строкам словаря и сверил SHA-256 с манифестом. Через `zipfile` сверены
  каталог, словарь и все шесть assets
  кампаний и загадок в APK. В каталоге `defaultKey=short10`, его SHA-256
  `46e0d78842c755c4a5d2b5fb833600c9d9ee3178683a2a1825dc309f5417d65d`.
- **PASS** — скрипт на Python проверил формат и длину файлов Fastlane
  (краткий/полный, RU 68/1392, EN 73/1409 при лимитах 80/4000).
  [Формат F-Droid](https://f-droid.org/en/docs/All_About_Descriptions_Graphics_and_Screenshots/#fastlane-structure) ·
  [Лимиты Google Play](https://support.google.com/googleplay/android-developer/answer/9859152?hl=en)
- **PASS** — `bash gradlew --offline :app:compileDebugAndroidTestKotlin
  :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
  :app:verifyPrivacyPublication --console=plain`. При сборке выполнены
  проверки словаря, загадок, notices и графики. Скрипт на Python также
  сверил фактические правила переноса, а `aapt dump permissions
  app/build/outputs/apk/debug/app-debug.apk` подтвердил отсутствие
  разрешений в debug APK.
- **FAIL в первом запуске Android-тестов** — один из семи тестов выявил,
  что сокращённое вступление к достижениям перестало напрямую объяснять
  условие «Без подсказок». Формулировка про прохождение уровня без платных
  подсказок и бесплатную первую букву уточнена, проверки сохранены.
- **PASS после уточнения текста** — 7 тестов на эмуляторе `pf36` (Android 16,
  API 36). После установки обоих debug APK через `adb install` выполнена
  команда `adb shell am instrument -w -e class …
  io.github.volmir.wordscombination.test/com.example.sostavslova.WordsTestRunner`
  с классом `RulesScreenTest` и методом
  `ComponentInteractionTest#aboutShowsAttributionLicenseAndChangesAtNativeFont`.
- **NOT RUN** — весь connected-набор и физический перенос между телефонами.
  Здесь проверяются тексты и настройки переноса, отдельная публикационная
  приёмка остаётся вне REL2-DOC01. Gate очереди выполняет оркестратор.

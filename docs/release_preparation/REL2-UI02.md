# REL2-UI02 — таблица кампаний в правилах игры

## Входы

REL2-UI01 прошла gate и присутствует в исходном дереве на коммите
`f6da4701457d509a6a306ba7670edd38631e0969`. Входные данные относятся к установленному
BAL-P02 после приёмки BAL-Q01. [REL2-UI01](REL2-UI01.md) ·
[BAL-P02](../campaign_balance/BAL-P02.md) · [BAL-Q01](../campaign_balance/BAL-Q01.md)

| Вход | SHA-256 |
|---|---|
| `data/manifest.json` | `6069d176465629081eefc25c5a49f95139e071172eb039e40317fdcb35728e79` |
| `data/payload_manifest.json` | `e9e7d49e7c9a0e8b280b3d5294a801eab6439dd8982556410f3dd9856680cfdd` |

| Кампания | Уровней | Групп | Заданий и звёзд | Загадок T4 |
|---|---:|---:|---:|---:|
| Короткая | 10 | 3 | 28 | 4 |
| Обычная | 15 | 6 | 49 | 16 |
| Длинная | 20 | 5 | 61 | 13 |

Всего 45 уровней, 138 заданий и 33 загадки T4. Словарь содержит 19 856 слов.
В `:core` семь активных видов достижений, а `CampaignLevel.maxStars` равен
числу заданий. В файлах установленного пакета для каждого уровня R=M.
[Спецификация](../SPEC.md)

## Изменения

- `Screens.kt` показывает таблицу в существующем блоке «Кампании».
  Название берётся из ресурса дескриптора, числа из `levelCount` и `maxStars`.
  Сортировка идёт по числу уровней. Одиночный каталог даёт одну строку.
  У заголовков столбцов есть семантика заголовка. Числа выровнены по правому
  краю; используются цвета таблиц действующей темы и разделители строк.
- В `strings.xml` появились три заголовка. Пояснение о длине, сложности
  и отдельном прогрессе показывается при наличии нескольких кампаний.
- `RulesScreenTest.kt` проверяет заголовки, порядок, значения, одиночный
  каталог и компоновку в обеих темах при ширине 320 dp и масштабе шрифта 2.0.
  `CampaignSessionUiTest.kt` проверяет таблицу после перехода в правила из меню.

## Проверки

- **PASS** — `sha256sum --strict -c SHA256SUMS` в `data/`. Скрипт на Python
  сверил файлы кампаний с манифестом, пересчитал группы, уровни, задания,
  загадки и строки словаря, проверил R=M на каждом уровне.
- **PASS** — проверка каталога в debug APK через Python `zipfile` и `hashlib`.
  Каталог совпал с выводом Gradle, `defaultKey` равен `short10`, SHA-256 всех
  шести assets кампаний и загадок совпали со ссылками каталога. SHA-256
  каталога — `46e0d78842c755c4a5d2b5fb833600c9d9ee3178683a2a1825dc309f5417d65d`.
- **PASS** — `python3 tools/check_docs.py`, `python3 -m unittest discover -s tools/tests -p test_spec_campaign_numbers.py`
  (5 тестов) и `git diff --check`.
- **PASS** — `bash gradlew :app:compileDebugAndroidTestKotlin :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --console=plain`.
  Первоначальный прямой вызов `./gradlew` был отклонён из-за прав запуска
  на стенде. Сборка и lint прошли при вызове через `bash`.
- **PASS** — экран открыт из меню в debug APK на эмуляторе `pf36`
  (Android 16, API 36), запущенном с чистыми данными. Через `adb shell
  uiautomator dump` сверены заголовки и порядок всех 12 ячеек. Снимки
  `adb exec-out screencap -p` проверены при обычных настройках и при ширине
  320 dp со шрифтом 200% в светлой и тёмной темах. На узком экране подписи
  переносятся на две строки, в ячейках видны все буквы и числа.
- **PASS** — `adb shell am instrument -w -e class …
  io.github.volmir.wordscombination.test/com.example.sostavslova.WordsTestRunner`
  на том же эмуляторе. Прошли все 6 тестов `RulesScreenTest` и
  `CampaignSessionUiTest#drawerSelectsInstalledCampaignAndKeepsSelectionUntilRetryCommits`.

Проверка экрана выполнена на эмуляторе. Полный gate запускает оркестратор.

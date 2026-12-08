# REL2-VER01 — подготовка функционального выпуска 1.2.0

## Входы и версия

Исходный коммит задачи — `8a9a3d8c6a867b21c14bb3445a10287b0fcf04a1`.
Рабочее дерево было чистым перед первой попыткой. Повторная попытка
сохранила подготовленные изменения.
В журнале REL2-DOC01 и BAL-Q01 имеют статус gate passed. В дереве есть
обновлённые справка и описания RU/EN, каталог BAL-P02, миграция и финал.
[REL2-DOC01](REL2-DOC01.md) · [BAL-Q01](../campaign_balance/BAL-Q01.md) ·
[Политика миграции](../campaign_balance/BAL-D04-MIGRATION.md)

| Вход | SHA-256 |
|---|---|
| `data/manifest.json` | `6069d176465629081eefc25c5a49f95139e071172eb039e40317fdcb35728e79` |
| `data/payload_manifest.json` | `e9e7d49e7c9a0e8b280b3d5294a801eab6439dd8982556410f3dd9856680cfdd` |
| `data/words.txt` | `af09f66a2022cd4731779bbde57de26d766e3c9f5d932c8dd30284c6f06fd5f7` |

`git tag --list`, `git ls-remote --tags origin` и запрос к списку выпусков
GitHub API (`GET /repos/{owner}/{repo}/releases?per_page=100` для `origin`)
показали семь тегов и семь публичных релизов. `git show <тег>:app/build.gradle.kts`
подтвердил последовательность кодов 1–7. Функциональный 1.1.0 (6) указывает
на `7e9241f883870ebc96f5f9839bb000acf8c62bbe`, технический 1.1.1 (7) —
на `bfeec0e6d67a2972622416d75abb3cd066562318`. Имя 1.2.0 и код 8 свободны
в проверенной истории выпусков, до правки обоих `changelogs/8.txt` не было.
1.1.1 — предок рабочего дерева.
[Свидетельства опубликованного выпуска 1.1.1](../fdroiddata/FDROID_RELEASE_111_REPORT.md)

## Изменения

- `app/build.gradle.kts` задаёт 1.2.0 (8). «Об игре», APK и Gradle-задача
  сверки свидетельства GitHub получают версию от Gradle. Привязка F-Droid
  продолжает указывать на опубликованный 1.1.1 (7).
- Два Fastlane changelog и [заметки GitHub RU/EN](RELEASE_NOTES_1_2_0.md)
  описывают изменения относительно тега 1.1.1. У тега одна кампания из 15
  уровней, 49 заданий и 42 обязательных звёзд, типы T1–T7 и ввод от трёх букв.
  В BAL-P02 три кампании, 45 уровней, 138 заданий и обязательных звёзд,
  T1–T9 и ввод 29 двухбуквенных существительных. Порядок финала, подсказки,
  достижения и сохранение истории сверены с diff `1.1.1..HEAD` в app/core,
  кампанией и спецификацией. [SPEC](../SPEC.md)
- Тексты Fastlane и общая иконка проверены в структуре
  `metadata/android/{ru-RU,en-US}`. Описания игры и название из REL2-DOC01,
  существующие 7.txt и графика сохранены.

## Проверки

- **PASS** — `bash gradlew --offline :app:assembleDebug :app:assembleRelease
  :app:assembleDebugAndroidTest :app:lintDebug :app:verifyDictionaryLicenses
  :app:verifyPrivacyPublication :core:test --console=plain`. При сборке
  прошли также проверки загадок, графики, лицензионных уведомлений,
  release-подписи и release lint. Gradle сообщил, что оставил две нативные
  библиотеки AndroidX без strip. Debug lint завершился с 0 ошибок и
  15 предупреждениями.
- **PASS** — отдельный `bash gradlew --offline :core:cleanTest :core:test
  --console=plain`. Выполнено 337 тестов, 0 ошибок и пропусков.
- **PASS** — `aapt dump badging`, `aapt dump permissions`, `aapt dump xmltree`,
  файлы `output-metadata.json` и отфильтрованные merged manifests обоих
  вариантов. APK содержат 1.2.0 (8), `io.github.volmir.wordscombination`,
  minSdk 24 и targetSdk 36, прежние название и главный экран запуска.
  Разрешений нет. Правила переноса сохранили только
  `files/datastore/progress.json` для переноса между телефонами на Android 12+.
- **PASS** — `sha256sum --strict -c SHA256SUMS --quiet` в `data/`. Скрипт
  на Python через `zipfile` сверил 17 игровых и лицензионных assets каждого
  APK с инвентарём Gradle, включая распакованный AAPT provenance. В release
  есть также два файла baseline profile. В каталоге `defaultKey=short10` и
  SHA-256 `46e0d78842c755c4a5d2b5fb833600c9d9ee3178683a2a1825dc309f5417d65d`.
  Для Короткой, Обычной и Длинной подтверждены соответственно
  10/3/28/4, 15/6/49/16 и 20/5/61/13 (уровни, группы, задания, загадки).
  На каждом уровне заданий столько же, сколько обязательных звёзд.
  Подтверждены 19 856 слов, из них 29 двухбуквенных, и семь активных видов
  достижений по `LevelAchievement`.
- **PASS** — `apksigner verify --print-certs` для публичного 1.1.1 и
  обоих локальных APK. Release 1.2.0 подписан тем же сертификатом, что 1.1.1,
  SHA-256 `a10cdd4ff4000673f14db9fe4a814f8bbd63b6e2007f5f38b1fe5cfb7310f353`.
  SHA-256 обычных проверочных APK:
  debug `bfa508b4bf63623beb433619672d88fbf407ec6936713759baf046ebf509bf09`,
  release `685aecfe9a8e4ae704ff8ee7fa96d3982e53dba69a1055e2a7dbc931d489eca5`.
- **PASS** — на отдельном эмуляторе API 36 установлен публичный APK 1.1.1
  с SHA-256 `43fac7440386d0c8362e3c6e0b934451a2e453c1d89f1b9a8277d3c0c80af593`.
  В игре пройден уровень 1 Обычной (девять слов и одна звезда).
  После `adb install -r app/build/outputs/apk/release/app-release.apk`
  и `adb shell am start -W` при отсутствии явного выбора открылась
  Обычная с доступным уровнем 2 и 1/49 звёзд. Сравнение `progress.json`
  до и после подтвердило сохранность девяти слов, текущей и исторической
  звезды, исходного снимка побайтно в архиве и состояния приветствия.
  На экране «Об игре» отображались 1.2.0, три кампании и 45 уровней.
  После ещё одного запуска сохранились маршрут и байты `progress.json`.
  [Свидетельства опубликованного выпуска 1.1.1](../fdroiddata/FDROID_RELEASE_111_REPORT.md)
- **PASS** — `adb shell am instrument -w -e class …` на том же API 36
  со сборкой debug. Прошли 26 тестов из `CampaignSelectionCoordinatorTest`,
  `CampaignProgressSlotsTest`, `CampaignJsonUpgradeTest` и
  `JsonPreferencesMigrationTest`. Покрыты выбор кампании, изоляция слотов,
  восстановление исторических снимков и миграция форматов сохранения.
- **PASS** — Python подтвердил UTF-8, обычный текст, завершающую новую
  строку и длины Fastlane. RU: 13/68/1392/383, EN: 13/73/1409/387
  (название, краткое и полное описание, changelog 8). Лимиты 30/80/4000/500.
  Оба `7.txt` и общая PNG-иконка 512×512 из `en-US` совпадают с HEAD.
  [Структура F-Droid](https://f-droid.org/en/docs/All_About_Descriptions_Graphics_and_Screenshots/#fastlane-structure) ·
  [Лимиты описаний](https://support.google.com/googleplay/android-developer/answer/9859152?hl=en) ·
  [Лимит changelog](https://support.google.com/googleplay/android-developer/answer/9859348?hl=en)
- **PASS** — `python3 tools/check_docs.py`, `git diff --check`. Сверка diff с
  HEAD подтвердила сохранность данных, лицензий и штатных release-скриптов.

### Повторная проверка

- **FAIL в первой попытке** — проверка приватности в составе gate
  обнаружила персональный маркер в этом отчёте. Прямые адреса GitHub
  заменены ссылкой на свидетельства 1.1.1 и шаблоном пути для API.
- **PASS** — `python3 -m unittest discover -s tools/tests -p test_privacy_publication.py`
  (8 тестов), `python3 tools/check_docs.py` и `git diff --check`.
- **PASS** — `bash gradlew --offline :app:assembleDebug :app:assembleRelease
  :app:lintDebug :app:verifyDictionaryLicenses :app:verifyPrivacyPublication
  --console=plain`. Gradle переиспользовал APK. Повторная проверка APK, манифестов,
  ресурсов, assets и сертификатов подтвердила прежние SHA-256 обоих APK.
- **PASS** — повторный `bash gradlew --offline :core:cleanTest :core:test
  --console=plain` (337 тестов). Сохранённые снимки обновления на API 36
  повторно сверены. Установка и Android-тесты в этой попытке не повторялись.

## Граница подготовки

Verified export будет подготовлен штатным `prepare_verified_release.py`
из окончательного аннотированного тега после завершения всех задач и решения
владельца. Обычная сборка служит для проверки APK. У `publish_verified_release.py`
сейчас зашит текст технического обновления 1.1.1. На этапе отдельной
публикации требуется подать подготовленные заметки в штатный процесс с
сохранением всех проверок тега, байтов и подписи.
[Процесс выпуска](../RELEASE_PROCESS.md) · [Подпись](../RELEASE_SIGNING.md)

- **NOT RUN** — verified export, публикация, проверка публичного скачивания
  1.2.0 и независимая проверка F-Droid. Тег отсутствует. У системного
  `gh 2.4.0` в справке нет `--verify-tag`; при публикации потребуется CLI
  с поддержкой этого флага.
- **NOT RUN** — полный connected-набор и физический перенос между
  телефонами. Gate задачи выполняет оркестратор.

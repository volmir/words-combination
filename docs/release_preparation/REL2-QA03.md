# REL2-QA03 — приёмка компактных заданий в 1.2.0 (8)

## Версия и входы

9 декабря 2026 года проверено дерево
`c0d5721ee9e4164753ba2311d71e72018d7521a5`. REL2-QA02 и REL2-UI04 прошли
gate. Изменения приложения после REL2-QA02
(`906d35ce5e8fe526a63e272ea67a8cc97b3faa14`) ограничены строками
заданий, ресурсом формата X/Y и UI-тестами. `git diff` подтвердил отсутствие
изменений в `data/`, `:core`, коде прогресса и подсказок, экране правил,
`docs/SPEC.md`, Gradle и Android-манифесте.
[REL2-UI04](REL2-UI04.md) · [REL2-QA02](REL2-QA02.md)

**PASS** — локальные теги, `git ls-remote --tags origin`, `gh release list`
и GitHub Releases API подтвердили, что 1.2.0 ещё не опубликована.
Последний тег и выпуск — 1.1.1 (7). Страница пакета в F-Droid вернула 404.
Read-only GET подтвердил открытый MR !58000 с SHA
`41d671864b66d11895313a7f4316a657e81ba4f0` и pipeline 3112340029 для 1.1.1.
Реальный YAML совпал с внутренней копией. Валидатор
`tools/check_fdroid_submission_candidate.py --metadata <реальный YAML>`
вернул `FDROID_STATIC_CANDIDATE_PASS_EXTERNAL_BUILD_NOT_VERIFIED` для 1.1.1 (7).
[План F-Droid](FDROID_UPDATE_1_2_0.md)

| Вход | SHA-256 |
|---|---|
| `data/manifest.json` | `6069d176465629081eefc25c5a49f95139e071172eb039e40317fdcb35728e79` |
| `data/SHA256SUMS` | `da59f1786493024c6773b1724af283bbd31adc252b2359baa6068fa4a714e323` |
| `data/payload_manifest.json` | `e9e7d49e7c9a0e8b280b3d5294a801eab6439dd8982556410f3dd9856680cfdd` |
| `docs/SPEC.md` | `34786f49daa067becb3ee6641a27a72cdf1a31b164491964c61b8f32ff33ab47` |
| Каталог кампаний в APK | `46e0d78842c755c4a5d2b5fb833600c9d9ee3178683a2a1825dc309f5417d65d` |
| Локальный release APK | `2e7b0ba74fb880d9148855020ff09c4dc453ee4339e5668d11f18ba0590011c9` |
| Публичный APK 1.1.1 (7) | `43fac7440386d0c8362e3c6e0b934451a2e453c1d89f1b9a8277d3c0c80af593` |
| Реальный YAML MR !58000 | `0abe538ac3fb03b28860f6129391dc1e321b6733b09f4113fe28344dd7a62cfb` |

**PASS** — `sha256sum --strict -c SHA256SUMS --quiet` из `data/`.
Сверены хэши и байты трёх кампаний и трёх наборов загадок в APK,
словарь и распакованный provenance. В BAL-P02 Короткая 10/3/28/4,
Обычная 15/6/49/16, Длинная 20/5/61/13 (уровни / группы / задания-звёзды /
загадки). Всего 45 уникальных исходников, 138 заданий и 33 загадки.
R=M на каждом уровне. В словаре 19 856 слов, включая 29 двухбуквенных.
В `LevelAchievement` семь активных видов. Каталог APK открывает
`short10` на новой установке.
[Спецификация](../SPEC.md) · [BAL-P02](../campaign_balance/BAL-P02.md)

## Сборка и обновление

**PASS** — `bash gradlew --offline :app:assembleRelease :app:assembleDebug
:app:assembleDebugAndroidTest :core:test --console=plain`. В этом запуске
`:core:test` переиспользовал предыдущий результат. Проверки лицензий,
графики, прав и приватности из сборки прошли.
`aapt dump badging`, `aapt dump permissions`, `apksigner verify --verbose
--print-certs` и revision из APK подтвердили пакет
`io.github.volmir.wordscombination`, версию 1.2.0 (8), SHA дерева,
отсутствие разрешений и действительную подпись v2.
`python3 tools/build_owned_hints.py --check` подтвердил права на 33 текста CC0-1.0.
`python3 tools/audit_public_package.py --apk <release.apk> --profile release
--output <отчёт>` вернул `MECHANICAL_CHECKS_PASS_PUBLIC_RELEASE_BLOCKED`.

Стенд `rel2-qa03` (`emulator-5564`) — Android 16, API 36, x86_64.
Скопирован только `config.ini` профиля Pixel 5. AVD в отдельном временном
каталоге запущен с новым разделом данных и без snapshots. Подтверждено
ноль аккаунтов, включён режим полёта.

**PASS** — подписанная репетиция на локальной release-сборке. Старый APK
заново скачан из GitHub Releases. `apksigner` подтвердил v2 и совпадающий
сертификат
`a10cdd4ff4000673f14db9fe4a814f8bbd63b6e2007f5f38b1fe5cfb7310f353`.
На 1.1.1 введены «вино», «енот», «пост», «мост», «место», «темп», «совет»,
«свет», «пиво». После звезды выполнен `adb install -r` APK 1.2.0.
Открылась Обычная с доступным L2. На карте было 1/49 и одна звезда в
истории прежней редакции. На L1 остались девять слов, задание 9/9 и
достижения 1/5. После остановки процесса и запуска снова открылась Обычная.

**NOT RUN** — подписанное обновление до APK из verified export. Для него
нужны финальный коммит, разрешение владельца на тег и готовый экспорт.
[Готовность к выпуску](RELEASE_READINESS_1_2_0.md)

## Fastlane и тексты

Кадр 2 снят командой `adb -s emulator-5564 exec-out screencap -p` с
локального release APK. Светлая тема, шрифт 100%, 1080×2400, 400 dpi
(432 dp по ширине). Режим демонстрации System UI показывает 10:00 и скрывает
уведомления. После чистой установки и приветствия открылась Короткая.
На L1 «Грузовик» введены «взор», «визг», «визор», «груз».
На L2 «Доброволец» введены «бедро», «боец», «ведро», «древо», «болеро»,
«лев». Видны одна звезда из двух, компактные счётчики 5/8 и 4/4, запас
подсказок 5, строка достижений 1/4 с полосой и счётчик шести найденных слов.

| Кадр | Сценарий | SHA-256 в обеих локалях |
|---|---|---|
| `1.png` | Карта Короткой, кадр REL2-QA02 | `d42a033e62036b4646415f17ca3b6c19b7b9b8ce0fee8fabe48ad2f4d0ab2b8a` |
| `2.png` | «Доброволец», новый вид задач и достижений | `331371e3d53ea5dc3887c027aa899b77b7c71ea99ebffda49e6b3d0cfeddbf21` |
| `3.png` | Меню кампаний, кадр REL2-MEDIA01 | `b724f0d318116160d410c89eb25ad421729cc4478eeda0188d01e3ed28505d83` |
| `4.png` | Таблица в правилах, кадр REL2-MEDIA01 | `d83f84df269f7a31f30b8fad6a93064bbed2d0d0d615a0f509ace3a6ff9f0ab2` |
| `5.png` | Статистика, кадр REL2-MEDIA01 | `b3bfa69b9dc245c3d613caa9cd350b899aa0af2b069b5b45a6de40430df2d384` |

**PASS** — новый кадр визуально проверен. Python/Pillow подтвердил
формат всех десяти кадров (непрозрачный PNG RGBA 8 бит, 1080×2400,
без чересстрочности), нумерацию и побайтовое совпадение обоих файлов 2
с прямым захватом. Остальные кадры совпадают с HEAD. Русский интерфейс
игры показан в одинаковом порядке в обеих локалях магазина.
[ru-RU](../../fastlane/metadata/android/ru-RU/images/phoneScreenshots) ·
[en-US](../../fastlane/metadata/android/en-US/images/phoneScreenshots)

В обоих `changelogs/8.txt` и заметках добавлено компактное отображение X/Y.
Changelog проверен как UTF-8 и укладывается в 500 знаков (по 484 знака
без конечного перевода строки). Иконка и changelog 7 сохранены.
[Заметки RU/EN](RELEASE_NOTES_1_2_0.md)

## Целевая приёмка на release APK

| Сценарий | Результат |
|---|---|
| Обычный экран, светлая тема, шрифт 100% | **PASS.** На «Добровольце» X/Y стоит справа на высоте первой строки формулировки. Видны заполненная и контурная звёзды. UI Automator видит «Выполнено: 5 из 8» и «Выполнено: 4 из 4» как доступные описания счётчиков, а также оба статуса звезды. Прежних видимых строк статуса нет. |
| Компактный экран 320 dp, светлая тема при 100% и 200%, тёмная при 200% | **PASS.** При 800×1600 и 400 dpi оба счётчика целиком видны под своими формулировками и выровнены по одному правому краю. При 200% полные формулировки и звёзды читаются в обеих темах. Заголовок приложения в шапке сокращается. |
| Достижения | **PASS.** Касание счётчика на карте открыло L1. На L2 шестое слово «лев» показало карточку «Знаток» и изменило полосу на 1/4. Из строки под подсказками открывается список со статусом «Получено» и условием «Найти 6 слов из 42». В обеих темах при 320 dp и 200% строка и открытие окна доступны, Back возвращает в игру. |
| Подсказки, слова и восстановление | **PASS.** Из меню выбрано задание «Слова от 4 букв». Платная подсказка открыла первую букву и уменьшила запас с 5 до 4. После остановки процесса счётчик карты 1/4 открыл L2, где сохранились 5/8 и 4/4, шесть найденных слов, выбранное задание, открытая буква и запас 4. |
| Задания и загадки | **PASS.** После прохождения L2 и L3 на L4 «Фантастика» отображается исходный текст загадки под заданием T4. Ответ «стакан» изменил статус на «Разгадана», счётчик с 0/1 на 1/1 и дал звезду. Формулировка загадки сохранилась. |

## Автоматические проверки

- **PASS** — `bash gradlew --offline :core:cleanTest :core:test :app:lintDebug
  --console=plain`. Заново выполнено 337 тестов ядра. Lint без ошибок,
  17 предупреждений, включая два неиспользуемых прежних текста статуса задания.
- **PASS** — `python3 -m unittest discover -s tools/tests` (703 теста),
  `python3 -m unittest discover -s tools/tests -p test_spec_campaign_numbers.py`
  (5 тестов), `python3 tools/check_docs.py`,
  `python3 tools/check_privacy_publication.py --root . --require-generated`,
  `git diff --check`.
- Целевой прогон на том же API 36 после переустановки debug APK:
  `ANDROID_SERIAL=emulator-5564 bash gradlew --offline
  :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<классы>
  --console=plain`. Первая попытка завершилась до запуска тестов с
  `No connected devices!`. После перезапуска изолированного AVD прогон
  начался при 1080×2400, 420 dpi, шрифте 100% и светлой теме.
  Фильтр REL2-QA02 дополнен `OwnedRiddlesUiTest` и `ProgressRestoreTest`.
  В фильтре также `GameAchievementsUiTest`, `GameViewModelTest`,
  `CampaignMapUiTest`, `LevelsLayoutTest`, `LevelsNavigationTest`,
  `AchievementComponentsTest`, `AchievementNoticeUiTest`,
  `LevelCompleteUiTest`, `CampaignGameUiTest`, `GameNavigationTest`,
  `RulesScreenTest`, `GameLayoutTest`, `WordsTopBarLayoutTest` и
  `LevelRouteAccessTest`.

**FAIL — 129 из 138 прошли, пропусков нет.** Прошли все семь тестов
`GameAchievementsUiTest`, проверка выравнивания X/Y при 320/400 dp и
шрифте 100/200%, а также профильные проверки загадок, восстановления,
подсказок, списка слов, финала и таблицы правил. В XML зафиксировано
девять падений:

| Тест | Результат |
|---|---|
| `LevelsLayoutTest.levelsWrapKeep48DpTargetsShowSavedStarsAndUseAdaptiveGrid` | Таймаут ожидания Android accessibility tree при открытом окне ANR System UI. |
| `LevelsNavigationTest.drawerOpensLevelsScrollSurvivesRecreationAndSelectionOpensRealGame` | Окно ANR System UI перехватило фокус. |
| `AchievementComponentsTest.everyIconOpensNamedDialogWithConditionStateAndCloses` | Compose-иерархия недоступна во время перезапуска System UI после закрытия окна ANR. |
| `CampaignGameUiTest.allSevenTasksRiddlesGroupsAndLengthTotalsAtNativeSize` | Селектор REL2-UI04 ожидал один статус звезды на весь экран, хотя шесть заданий ещё открыты. |
| `GameLayoutTest.letterSlotsStayVisibleAtNarrowWidthsAndLargeFontScale` | Восьмой буквенный слот 70×75 px при 320 dp, 420 dpi, шрифте 100%, ниже минимальной ширины 28 dp. |
| `WordsTopBarLayoutTest.barKeepsOriginalSingleLineHeight` | Область семантики шапки 126 px при ожидании 304 px. |
| `LevelRouteAccessTest.linkForAnotherCampaignCannotOpenOrVisitSameNumberInNormal` | Таймаут ожидания сообщения для старой ссылки Обычной. |
| `LevelRouteAccessTest.backFromLinkedLevelReturnsToMap` | Таймаут ожидания входа по старой ссылке. |
| `LevelRouteAccessTest.closedDeepLinkReturnsToMapAndAvailableLinkOpensGame` | Таймаут ожидания сообщения карты для старого маршрута. |

Последние пять падений совпадают с REL2-QA01 и REL2-QA02.
В `CampaignGameUiTest.kt` уточнена проверка звезды, добавленная REL2-UI04.
Теперь тест требует ровно один статус звезды внутри каждой проверяемой
строки и сравнивает его с ожидаемым. Проверки текста X/Y, полного описания
прогресса, загадок и найденных слов сохранены. SHA-256 тестового файла
`0baab86395f159e9e7e0597158e77185a676aaac8a227b88225f0388e39fce9e`.

**PASS — все пять тестов повторного прогона.** После перезапуска System UI
повторены три сценария, затронутые окном ANR, исправленный тест семи заданий
и проверка выравнивания счётчиков. Вызов `bash gradlew --offline
:app:compileDebugAndroidTestKotlin :app:lintDebug :app:connectedDebugAndroidTest
-Pandroid.testInstrumentationRunnerArguments.class=<пять методов>
--console=plain` прошёл. SHA-256 тестового APK до правки
`e91868fa4a01ff8f66136e30c65cc52b1cfa36c767ab0a214fc83855cfaa42cd`,
после правки
`0b19ccd222ef57599ffab13511118cfe5b49ee3b92b9095b4953134ea4684434`.
Байты release APK для кадров и ручного QA совпали с хэшем из таблицы.

## Ограничения выпуска

- Пять воспроизведённых падений REL2-QA01/02 остаются открытыми.
  Полный комплект instrumentation и проверки на физических устройствах
  с TalkBack и переносом между телефонами — **NOT RUN**.
- Verified export, обновление на APK из экспорта и проверки нового CI
  F-Droid — **NOT RUN**. Публикация остаётся заблокированной до отдельной
  приёмки прав, проверки финального тега и разрешения владельца.
- Gate `docs → android → full → release` для результата REL2-QA03
  выполняет оркестратор. В отчёте приведены локально запущенные команды.
  [Готовность к выпуску](RELEASE_READINESS_1_2_0.md)

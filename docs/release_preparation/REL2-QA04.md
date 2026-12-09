# REL2-QA04 — приёмка интерфейса и материалы выпуска 1.2.0 (8)

## Версия и входы

9 декабря 2026 года проверен вход `b7a596cb2fdb11d05ab1dc888e4a689844431479`.
По дереву и журналу прошли gate REL2-QA03 и REL2-UI05–UI10.
[REL2-QA03](REL2-QA03.md) · [REL2-UI05](REL2-UI05.md) ·
[REL2-UI06](REL2-UI06.md) · [REL2-UI07](REL2-UI07.md) ·
[REL2-UI08](REL2-UI08.md) · [REL2-UI09](REL2-UI09.md)

REL2-UI10 сверена по коммиту и журналу. Отдельного отчёта UI10 во входном
дереве нет.

**PASS** — `git tag --list`, `git ls-remote --tags origin` и
`gh release list --limit 30` показали
последний выпуск и тег 1.1.1 (7). Тег и выпуск 1.2.0 отсутствуют.
Страница пакета F-Droid вернула HTTP 404. Read-only GET GitLab API
показал открытый MR !58000, SHA `41d671864b66d11895313a7f4316a657e81ba4f0`
и pipeline 3112340029 для 1.1.1. Рабочий YAML побайтно совпал с копией
в проекте. `python3 tools/check_fdroid_submission_candidate.py --metadata <реальный YAML>`
вернул `FDROID_STATIC_CANDIDATE_PASS_EXTERNAL_BUILD_NOT_VERIFIED` для 1.1.1,
Inclusion Policy — `NOT_CONFIRMED`.
[План F-Droid](FDROID_UPDATE_1_2_0.md)

**PASS** — diff от REL2-QA03 (`2de8d38`) подтвердил неизменность
`data/`, `:core`, загрузки и хранения прогресса, Gradle и манифеста
Android. Изменение [SPEC](../SPEC.md) ограничено описанием представления
панели подсказок. `sha256sum --strict -c SHA256SUMS --quiet` из `data/`
прошёл. Побайтно сверены словарь, три кампании, три набора загадок и
распакованный provenance в APK. Каталог открывает `short10` на чистой
установке. Подтверждены 45 уникальных исходников, R=M на каждом уровне,
138 заданий и 33 загадки, 19 856 слов, включая 29 двухбуквенных, и семь
активных видов достижений.

| Вход | SHA-256 |
|---|---|
| `data/manifest.json` | `6069d176465629081eefc25c5a49f95139e071172eb039e40317fdcb35728e79` |
| `data/SHA256SUMS` | `da59f1786493024c6773b1724af283bbd31adc252b2359baa6068fa4a714e323` |
| `data/payload_manifest.json` | `e9e7d49e7c9a0e8b280b3d5294a801eab6439dd8982556410f3dd9856680cfdd` |
| `docs/SPEC.md` | `f53587f75e15506d18c8469cfb9e96b62ccf24859a8093e09cd575668669dbce` |
| Release APK проверенной правки | `752b6dd6f3803e4e4da103f3944ab4620964782e453e4d4358c34a2d4992c874` |
| Публичный APK 1.1.1 (7) | `43fac7440386d0c8362e3c6e0b934451a2e453c1d89f1b9a8277d3c0c80af593` |
| Каталог кампаний в APK | `46e0d78842c755c4a5d2b5fb833600c9d9ee3178683a2a1825dc309f5417d65d` |
| Реальный YAML MR !58000 | `0abe538ac3fb03b28860f6129391dc1e321b6733b09f4113fe28344dd7a62cfb` |

## Стенд

Созданы два отдельных AVD профиля Pixel 5 с чистыми разделами данных
без snapshots. Оба используют Android 16, API 36, x86_64. Release
проверялся на `emulator-5564`, debug instrumentation на `emulator-5566`.
При запуске release после загрузки AVD окно ANR System UI перехватывало
фокус. Перед контрольными прогонами окно закрыто, приложение очищено
через `pm clear`, режим демонстрации включён заново. Приветствие
проверено отдельно. На стенде release включён режим полёта, аккаунтов нет.

## Правки по результатам приёмки

- Диалог зачёта в `GameScreen.kt` открывается и при пустом списке достижений.
  При блокирующем диалоге справка закрывается. Для кнопки использован
  существующий ресурс подписи «Правила зачёта слов». Подпись счётчика для
  скринридера уточняет, к каким заданиям относится порог.
- Колонка X/Y в группе может занять больше прежнего минимума 64 dp, если
  этого требует длина счётчика. Контейнер выравнивает счётчик по общему
  правому краю. Пустая
  строка объединяет текст и число в семантике и остаётся без действия.
- Связанные тесты проверяют новые видимые X/Y, прежние доступные статусы,
  выбор и разворачивание групп. Фикстура частичного финала явно задаёт
  порог 1 из 2. Для самого большого уровня проверена однострочность
  заголовков и счётчиков при 320 dp и масштабе 200%.

SHA-256 вывода `git diff --binary HEAD -- app/src/main` для проверенной
правки `b93821883236b27ea12a26e8e5229b884060fe3307723ed247fe84ccdc559565`.
Код и данные привязаны к входному HEAD и этой рабочей правке.

## Сборка и быстрые проверки

- **PASS** — `bash gradlew --offline :core:cleanTest :core:test :app:assembleRelease
  :app:assembleDebug :app:lintDebug :app:assembleDebugAndroidTest --console=plain`.
  Свежий прогон ядра — 337 тестов. Lint — 0 ошибок, 20 предупреждений.
  Сборка выполнила проверки лицензий, графики и загадок.
- **PASS** — после исправлений отдельно прошёл `bash gradlew --offline
  --max-workers=2 :app:assembleRelease --console=plain`. Предыдущая попытка
  объединённой сборки остановилась с кодом 143 на R8. Release повторён
  после временной остановки release-эмулятора и с двумя Gradle workers.
- **PASS** — итоговый `bash gradlew --offline --max-workers=2
  :app:compileDebugKotlin :app:lintDebug :app:compileDebugAndroidTestKotlin
  :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease
  --console=plain`. Аудит упакованных ресурсов `python3 tools/verify_graphics.py
  --apk <release.apk> --profile release --aapt2 <aapt2>` прошёл.
- **PASS** — `aapt dump badging`, `aapt dump permissions`, `apksigner verify
  --verbose --print-certs` и чтение `META-INF/version-control-info.textproto`.
  Пакет `io.github.volmir.wordscombination` 1.2.0 (8), разрешений нет.
  Подпись v2 с сертификатом SHA-256
  `a10cdd4ff4000673f14db9fe4a814f8bbd63b6e2007f5f38b1fe5cfb7310f353`.
- **PASS** — `python3 tools/build_owned_hints.py --check` (33 текста CC0-1.0),
  `python3 tools/audit_public_package.py --apk app/build/outputs/apk/release/app-release.apk
  --profile release --output <отчёт>` (`MECHANICAL_CHECKS_PASS_PUBLIC_RELEASE_BLOCKED`)
  и `python3 tools/check_privacy_publication.py --root . --require-generated`.
  Первый вызов аудита с копией APK вне корня отклонил путь. Повтор с
  побайтно совпадающим APK из каталога сборки прошёл.
- **PASS** — `python3 -m unittest discover -s tools/tests` (703 теста),
  `python3 -m unittest discover -s orchestrator/tests` (99 тестов после
  появления файла отчёта, на который ссылается индекс).
- **PASS** — `python3 tools/check_docs.py`,
  `python3 -m unittest discover -s tools/tests -p test_spec_campaign_numbers.py`
  (5 тестов), `git diff --check`.
- Первый запуск оркестратора остановился до gate: прямой запуск Python-тестов
  создал `__pycache__` в защищённом каталоге `orchestrator/`. При сверке
  с контрольной точкой отличались только эти кэши. Их убрали из защищённого
  каталога, после чего приёмку продолжили штатной командой
  `bash orchestrator/run.sh --mark-done REL2-QA04 --no-push`.
  Результат gate `docs → android → full → release` записывает оркестратор.

## Fastlane и релизные тексты

Кадры получены через `adb -s emulator-5564 exec-out screencap -p`
с локального release APK 1.2.0 (8). Светлая тема, шрифт 100%, 1080×2400,
400 dpi (432 dp). Режим демонстрации System UI показывает 10:00 и скрывает
уведомления. Кадр 1 снят после приветствия с нулевым прогрессом.
На «Грузовике» введены «взор», «визг», «визор», «груз». На «Добровольце»
введены «бедро», «боец», «ведро», «древо», «болеро», «лев». Кадр 2 снят
на восстановленном L2 после остановки процесса, до покупки подсказки.

| Кадр | Сценарий | SHA-256 в обеих локалях |
|---|---|---|
| `1.png` | Карта Короткой с кнопкой «Начать игру» и прогрессом 0/28 | `f7e4298562491135a986868757add93eea2470272c9849e7665063c058e3724b` |
| `2.png` | Задания 5/8 и 4/4, запас 5, достижения 1/4, найденные слова 6/44 и группы | `c6210f8d0eaae1fbf23f0cf440ba15fd8b66ae2a47e09d34767f176f5816de59` |
| `3.png` | Меню кампаний | `b724f0d318116160d410c89eb25ad421729cc4478eeda0188d01e3ed28505d83` |
| `4.png` | Таблица в правилах | `d83f84df269f7a31f30b8fad6a93064bbed2d0d0d615a0f509ace3a6ff9f0ab2` |
| `5.png` | Статистика | `b3bfa69b9dc245c3d613caa9cd350b899aa0af2b069b5b45a6de40430df2d384` |

**PASS** — визуальный просмотр кадров 1–5, проверка всех десяти файлов
Pillow (непрозрачные PNG RGBA 8 бит, 1080×2400, без чересстрочности),
сравнение с прямым захватом и между локалями. Кадры 3–5 побайтно совпадают
с входным деревом. Русский интерфейс показан в одинаковом порядке в обеих
локалях магазина. Иконка и changelog 7 сохранены.
[ru-RU](../../fastlane/metadata/android/ru-RU/images/phoneScreenshots) ·
[en-US](../../fastlane/metadata/android/en-US/images/phoneScreenshots)

**PASS** — changelog 8 в UTF-8 укладывается в 500 знаков, включая завершающий
перевод строки (493 RU, 477 EN). Обновлены заметки RU/EN и ссылки в плане
F-Droid. [Релизные заметки](RELEASE_NOTES_1_2_0.md) ·
[План F-Droid](FDROID_UPDATE_1_2_0.md)

## Сценарии приёмки

| Сценарий | Результат |
|---|---|
| Чистая установка и продолжение | **PASS.** Приветствие, карта Короткой, «Начать игру», открытие L1, переход на L2 после четырёх ответов. После остановки процесса на карте «Продолжить», на L2 сохранились шесть слов, звезда и счётчики 5/8 и 4/4. |
| Переключение кампаний | **PASS.** На release открыты Короткая, Длинная и Обычная. После остановки процесса восстановилась выбранная Длинная. На L1 Обычной видны полный заголовок и все 11 букв «Чемпионство». |
| Ввод | **PASS.** На release показаны оба режима. В режиме касания введены слова, в режиме клавиатуры доступно описание «Ваш ответ:». Видимой подписи в обоих режимах нет. Инструментальные сценарии проверяют заполнение, проверку ответа, перемешивание, стирание, очистку и восстановление. |
| Финал и продолжение поиска | **PASS.** `CampaignJourneyUiTest.newInstallToFinaleRestartAndAllStars` прошёл полный сценарий тестовой кампании с последней звездой, диалогом и перезапуском. `CampaignMapUiTest.summaryStageContinueLockedExplanationFinaleAndMaster` подтвердил три подписи кнопки, пороги и «Мастера». Прохождение всех десяти уровней Короткой в release APK — **NOT RUN**. |
| Подсказки | **PASS.** На release видны начальный запас и строка «Задание». Открыт выбор, куплена буква. Запас уменьшился с 5 до 4, появились шаблон, открытая буква и пояснение блокировки. В instrumentation проверены бесплатность T4, следующая цена, полный ответ, исчерпание, отсутствие цели, T9, загрузка, сохранение и снятие блокировки. |
| Найденные слова и диалоги | **PASS.** На L2 видны «Найденные слова · 6/44» и «Слов от 4 букв: 5». Круглая иконка справки открывает пояснение зачёта. Пустая группа 0/2 без стрелки. Непустую группу 1/13 можно раскрыть. На 320 dp и 200% в обеих темах счётчики этого уровня помещаются в строку. |
| Достижения и уведомления | **PASS.** «Лев» вызвал карточку «Знаток». Строка под подсказками показывает 1/4 и открывает список, в котором награда имеет статус «Получено». Полоса и маршрут сохранены. |
| Вёрстка и доступность | **PASS** для проверенной матрицы UI. На release просмотрены L2 и блоки ввода, заданий, подсказок и найденных слов в светлой и тёмной темах при 320/432 dp, шрифте 100/200%. Заголовки переносятся, X/Y заданий уходит вправо под формулировку. Видимый заголовок приложения в шапке по-прежнему сокращается при нехватке ширины. Размеры областей нажатия и читаемость по матрице 320/360/411 dp проверены также в Compose. |
| TalkBack | **PASS** для семантики и визуального фокуса. На отдельном release-стенде с TalkBack 370044210 открыт диалог зачёта, рамка фокуса видна на его заголовке. UI Automator и Compose проверили доступные названия, статусы прогресса, выбранную задачу, действие раскрытия и состояния групп. Слуховая проверка — **NOT RUN**. |

## Репетиция подписанного обновления

**PASS** — на release-стенде установлен публичный APK 1.1.1 (7) с
SHA-256 из таблицы. Введены «вино», «енот», «пост», «мост», «место»,
«темп», «совет», «свет», «пиво». После диалога прохождения L1 выполнен
`adb -s emulator-5564 install -r <локальный release APK 1.2.0>`.
Открылась Обычная с прогрессом 1/49, доступным L2 и звёздой в истории.
На L1 сохранились строка истории, задание 9/9, найденные слова 9/104
и достижения 1/5. После остановки процесса снова открылась Обычная.
Обновление на APK из verified export — **NOT RUN**.

## Instrumentation

Команда на отдельном debug AVD при 1080×2400, 420 dpi, шрифте 100% и
светлой теме:

```bash
adb -s emulator-5566 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5566 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5566 shell am instrument -w -r -e class "$classes" \
  io.github.volmir.wordscombination.test/com.example.sostavslova.WordsTestRunner
```

**FAIL** — входной прогон. Из 187 тестов прошли 173, 14 упали, пропусков
нет. SHA-256 debug APK
`69c3c66bfabba0175330fa35a9f9b105dcf9cda3d50d81676a1c9a6862c967`,
тестового APK
`d97c4aeb6cc7eaa720569f43bab6fddc801300ec126e6e4b209168cfd4176249`.

Фильтр включал `CampaignGameUiTest`, `GameLayoutTest`,
`FoundWordsSectionTest`, `GameTouchInputTest`, `GameSubmissionUiTest`,
`GameNavigationTest`, `GameViewModelTest`, `GameAchievementsUiTest`,
`AchievementNoticeUiTest`, `AchievementComponentsTest`, `LevelCompleteUiTest`,
`OwnedRiddlesUiTest`, `CampaignMapUiTest`, `LevelsLayoutTest`,
`LevelsNavigationTest`, `LevelsViewModelTest`, `WelcomeDialogUiTest`,
`WordsTopBarLayoutTest`, `LevelRouteAccessTest`, `RulesScreenTest`,
`ProgressRestoreTest`, `CampaignSessionUiTest`, `MainScenariosUiTest`
и `CampaignJourneyUiTest`.

Помимо пяти прежних падений зафиксировано девять связанных с текущим UI
и его тестами. Старый формат групп ожидали один тест семи заданий и
два теста навигации. В тесте частичного финала порог фикстуры равнялся
двум из двух. Наследованный шаблон склонения «4 буквы» использовали
два теста уровня с 588 словами. Два теста не смогли открыть правила
зачёта при пустых достижениях. В одном тесте заголовок пустой группы
проверялся как единый доступный узел, а надпись и счётчик были дочерними.

**FAIL, воспроизведение** — те же команды с входным debug APK и
уточнёнными проверками `GameLayoutTest.largestInstalledLevelFitsNarrowScreenAtDoubleFontScale`
и `FoundWordsSectionTest.emptyStateShowsEveryLengthAndKeepsEmptyGroupsCollapsed`.
Первый тест зафиксировал две строки у `10/10` при ширине 320 dp и шрифте
200%. Второй не нашёл открытый диалог после действия по справке.

**FAIL, промежуточный повтор** — 25 из 30 прошли. В пяти тестах
Compose проверка границ текста выявила, что после замены фиксированной
ширины на минимальную часть счётчиков выходила за измеренный правый
край. Выравнивание перенесено на контейнер с минимальной шириной.
Проверки границ и однострочности сохранены.

**PASS, итоговый повтор** — 30 из 30, пропусков нет. Команда и стенд те
же. Фильтр включал все тесты `FoundWordsSectionTest`,
`GameAchievementsUiTest`, `MainScenariosUiTest`, `LevelsNavigationTest`,
а также затронутые методы `GameLayoutTest`, `CampaignGameUiTest`,
`GameNavigationTest`, `CampaignMapUiTest`, `LevelsViewModelTest`
и `CampaignJourneyUiTest`. На уровне с 588 словами при 320 dp и шрифте
200% проверены все группы, однострочность и отсутствие обрезания. На release
повторно открыты правила зачёта и просмотрены группы при 320 dp и 200%
в обеих темах. SHA-256 итоговых APK:

| APK | SHA-256 |
|---|---|
| Debug | `e452a4f7bfb0db8ec1dd504e78cce3ec04bcd621ec02ea483b73728fb1ceb1ba` |
| Debug androidTest | `05c4ee86f1cc2d32b8f1947b09f64b86669d3e973c61dd1c63080cf0a1b08dd4` |

## Известные падения REL2-QA03

Эти пять тестов воспроизвели прежние падения в целевом прогоне REL2-QA04.
Их диагностика остаётся отдельной задачей.

| Статус | Тест | Наблюдение |
|---|---|---|
| **FAIL** | `GameLayoutTest.letterSlotsStayVisibleAtNarrowWidthsAndLargeFontScale` | При 320 dp, 420 dpi и масштабе 100% восьмой слот 70×75 px. |
| **FAIL** | `WordsTopBarLayoutTest.barKeepsOriginalSingleLineHeight` | Измерение области семантики шапки 126 px при ожидании 304 px. |
| **FAIL** | `LevelRouteAccessTest.linkForAnotherCampaignCannotOpenOrVisitSameNumberInNormal` | Таймаут ожидания сообщения для старой ссылки Обычной. |
| **FAIL** | `LevelRouteAccessTest.backFromLinkedLevelReturnsToMap` | Таймаут ожидания входа по старой ссылке. |
| **FAIL** | `LevelRouteAccessTest.closedDeepLinkReturnsToMapAndAvailableLinkOpensGame` | Таймаут ожидания сообщения карты для старого маршрута. |

## Ограничения выпуска

- **NOT RUN** — весь набор instrumentation вне выбранных классов, физические
  устройства, слуховая проверка TalkBack и перенос прогресса между телефонами.
- **NOT RUN** — verified export, подписанное обновление до APK из экспорта,
  внешний build F-Droid, scanner, проверка APK и CI/Reports для 1.2.0.
  Сверка текущего рецепта относится к 1.1.1 (7).
- **BLOCKED** — публикация, пока отсутствуют отдельная приёмка прав и
  разрешение владельца на финальный тег и выпуск. Для публикации нужны
  итоговый коммит, чистое дерево, проверенный экспорт и обновление с
  публичного APK 1.1.1 на APK из экспорта.
  [Готовность к выпуску](RELEASE_READINESS_1_2_0.md)

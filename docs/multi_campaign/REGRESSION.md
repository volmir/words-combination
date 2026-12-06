# MC-I04. Регрессионный аудит трёх кампаний

**PASS.** Утверждённый пакет воспроизвёлся побайтово. Ниже зафиксированы первичный
прогон, диагностика и повторная проверка после устранения блокеров.

## Входы и воспроизведение

Проверен HEAD `720721a`, принятый базис `39829a4` (ACH-09), установка
`c3b3077` и записи `gate=passed` для MC-I02/MC-I03. Из `git archive` базиса
извлечены восемь файлов `data/`. Опись `SHA256SUMS.rollback` и `cmp`
подтвердили байты резервной копии MC-I02. Совпали контрольные суммы MC-D06
из `BALANCE.sha256`, действующий `data/SHA256SUMS` и входы калибровки MC-I03.
[Установка](INSTALLED.md) · [Калибровка](MC-I03.md) · [Журнал](../../orchestrator/PROGRESS.md)

Локальный каталог аудита `R=.local/multi-campaign-review/mc-i04.ID5yds`.
Дамп Kaikki `98bebfb8013064d23bc6f0981b64cd097f64e098c9e434ebb97684c9606cc2da`
и частотный список прошли сверку со штатными метаданными. Скрипты аудита
и полные логи лежат в `R`.

| Проверка | Статус | Фактический результат |
| --- | --- | --- |
| Кандидат словаря | PASS | Все восемь файлов совпали с MC-D01 v3. Точная дельта к ACH-09: 58 добавлений длиной 3+, 29 двухбуквенных, одно удаление (`сноси`). `кеа` отсутствует. Сверены сортировка, происхождение, узнаваемость, поисковый эталон и legacy levels. |
| Редакционные входы MC-I01 | PASS | Три кампании и их тематические списки заново собраны из кандидата MC-D05 с 10 согласованными правками T6 (2/2/6). Результат побайтово совпал с утверждёнными входами. Все три файла порогов симуляции совпали с MC-D06. |
| Обычная к ACH-09 | PASS | Только утверждённые правки T6. На L10 убраны `кит`, `кот`, `рак`, `ротан`. На L14 убрана `артистка`, добавлен `баритон`. Пять убранных целей исключены из подсказок. Пороги T6 остались 2 и 4. Исходники, порядок, ID, остальные задания, явные бюджеты, границы и названия групп, 17 текстов T4 и legacy levels совпали. В новой схеме у семи T3 пропущенное поле представлено пустым списком исключений. |
| Профили, роли и права | PASS | Три сериализованных профиля заново получены из реестра. Авторские ресурсы и три файла прав сгенерированы через `approved_assets`. Точные SHA совпали. Аудит по 22/64/57 уникальным целям пройден, в APK 4/17/14 загадок CC0-1.0. |
| Достижимость и parity | PASS | 45 уникальных исходников, R=M на каждом уровне, 141 звезда. JVM проверила все 45 свидетелей, все ответы и три финала. В трёх строгих отчётах пусты `unreachable`, `balance_deviations`, `parity_deviations`. |
| Строгая симуляция | PASS по утверждённой диагностике | 500 прогонов на уровень, seed `20261111`. Код 2 во всех трёх вызовах соответствует `out_of_bounds` и `installable=false` диагностических отчётов. Воспроизведены точные SHA и все 21 отклонение (4/8/9), принятые владельцем. |
| Перегруппировка | PASS | Для каждого из трёх наборов проверены исходный вариант, вариант без групп и вариант с одной группой № 71. Совпали 45 пулов, совместные свидетели, пороги и JVM-итоги 28/52/61. Тесты ядра дополнительно проверяют бюджет, frontier, восстановление, identity и награды после смены групп. |
| Полный пакет и dry-run | PASS | В `R/stage` собраны 35 файлов. SHA-256 всех 34 файлов из описи и самой описи совпали с MC-P05 и `data/`. Установщик вернул `status=dry-run`, `already_installed=true`. |
| Калибровка MC-I03 | PASS | Markdown и JSON воспроизведены побайтово. Проверены 45 уровней и доступность 52/96/114 наград по кампаниям. |

SHA-256 `SHA256SUMS` — `4baf653c3c4b9395f540781b58263e61040ea98b7ab6695b4c7ecc2088023814`.
SHA-256 `manifest.json` — `b8fd02f0bad525f83a9cad620eed7843c488ab686503d9d5a5cd5733f7b37882`.
SHA-256 `payload_manifest.json` — `60fc89f8d67acaf8d61c493a641ce0c0bbce88e0e9604d114099a563ef51c992`.
SHA-256 решения владельца — `e7aa16bd82f05ffec6c7347e7ac3e7c9f68111f5862a9eee49189851ec90858d`.
SHA-256 контракта прав — `caf04486ba7f96a1a3ba6c3375fadd07447892b03d6cc2621b7a56d0d9523d14`.
[Решение владельца](PACKAGE_DECISION.json) · [Строгие хэши по кампаниям](STRICT_PACKAGE.md)

Команды воспроизведения приведены относительно корня проекта.

```bash
R=.local/multi-campaign-review/mc-i04.ID5yds
C=docs/multi_campaign/PACKAGE_RIGHTS.json
F=.local/frequency/frequencywords-2018-ru/ru_full.txt
python3 tools/build_game_data.py --manifest "$R/baseline/data/manifest.json" \
  --editorial-layer "$R/baseline/docs/multi_campaign/LEX_DECISION_V3.json" \
  --dump .local/dictionary/raw-wiktextract-data-2026-11-01.jsonl.gz \
  --frequency-list "$F" --out "$R/dictionary"
diff -qr "$R/dictionary" .local/multi-campaign-review/mc-d01/dictionary-v3
PYTHONPATH=. python3 "$R/prepare-stage.py" "$R"
PYTHONPATH=. python3 "$R/replay-campaign-inputs.py" "$R"
python3 "$R/semantic-diff.py" "$R"
# Для id=short10, normal15, long20. Код 2 проверяется вместе с отчётом.
python3 tools/rebalance_campaign.py --approved-package "$R/stage" \
  --profile "$id-all-stars-v1" --owned-hints-contract "$C" --frequency-list "$F" \
  --runtime-targets "$R/stage/targets_$id.json" --category-words "$R/stage/categories_$id.json" \
  --output "$R/$id"
PYTHONPATH=. python3 "$R/finish-stage.py" "$R"
(cd "$R/stage" && sha256sum --quiet --strict -c SHA256SUMS)
(cd data && sha256sum --quiet --strict -c SHA256SUMS)
sha256sum --quiet --strict -c docs/multi_campaign/BALANCE.sha256
diff -qr "$R/stage" .local/multi-campaign-review/mc-p05/stage
diff -qr "$R/stage" data
python3 tools/install_short15_package.py --package "$R/stage" --out data \
  --backup "$R/dry-run-backup" --owned-hints-contract "$C" --dry-run
python3 tools/achievement_calibration.py --write "$R/calibration.md" --json "$R/calibration.json"
cmp docs/ACHIEVEMENT_CALIBRATION.md "$R/calibration.md"
cmp .local/multi-campaign-review/mc-i03/calibration.json "$R/calibration.json"
# Для каждого id и variant=ungrouped, regrouped. Суффикс загадок пуст у normal15.
python3 tools/validate_campaign.py --candidate-preview --campaign "$R/$id-$variant.json" \
  --profile "$id-all-stars-v1" --words "$R/stage/words.txt" \
  --riddles "$R/stage/owned_riddles$suffix.json" --familiarity "$R/stage/word_familiarity.txt" \
  --category-words "$R/stage/categories_$id.json" --output "$R/$id-$variant"
python3 "$R/compare-stages.py" "$R"
```

Редакционный слой сверяет SHA относительно своего расположения. Первый
запуск с файлом решения из рабочего дерева увидел текущий `data/manifest.json`
и закономерно отклонил его вместо ACH-09. Для успешного повтора документы
скопированы рядом с извлечённым базисом и копия получила ссылку на текущий
`tools/`. В каноническую проекцию пакета вошли словарные метаданные без
чернового поля `installable=false`. Байты кампаний, полных тематических
списков и целевых порогов в первом прогоне взяты из MC-I01 v3 и сверены
по SHA из `rights-v3/payload_manifest.json`. Независимый повтор собрал
те же девять файлов из MC-D05, MC-D06 и редакционного diff MC-I01. У
«торса» на L9 Длинной снята тематическая роль вместе с темой «Тело».

## Проверки сборки и APK

| Команда | Статус | Результат |
| --- | --- | --- |
| `bash orchestrator/run.sh --check full` | PASS | 683 теста `tools`, 99 тестов оркестратора, `:core:test` был `UP-TO-DATE`, debug APK собран. |
| `bash orchestrator/run.sh --check data` | PASS | Gradle проверил происхождение словаря, права, лицензии, графику и актуальность `:core:test`. |
| `bash orchestrator/run.sh --check docs` | PASS | Проверка документов и 5 сверок чисел SPEC. |
| `bash orchestrator/run.sh --check android` | PASS | Компиляция приложения, lint и компиляция instrumentation. |
| `bash ./gradlew :core:test --rerun --console=plain` | PASS | Заново выполнены 325 тестов, без ошибок и пропусков. `InstalledCampaignDatasetTest` вывел итоги 10/28/4, 15/52/17, 20/61/14 (уровни, звёзды, загадки). |
| `bash orchestrator/run.sh --check release` | PASS | Из `git archive HEAD` в `R/release`, с локальным путём к SDK. В копии отсутствовал `keystore.properties`, четыре `SOSTAVSLOVA_RELEASE_*` были удалены из окружения процесса через `env -u`. Сработали строгая проверка данных, privacy, R8, shrink и release lint. Получен `app-release-unsigned.apk`; `apksigner verify --verbose` подтвердил отсутствие подписи. |
| `python3 tools/build_game_data.py --check-release --out data` | PASS | Строгая проверка пакета и прав трёх кампаний. |
| `python3 tools/audit_public_package.py --apk <APK> --profile <debug или release> --output <JSON>` | PASS | Оба APK прошли точный каталог и побайтовую сверку assets, право и лицензии, версии зависимостей, происхождение нативных библиотек, запрет SQLite и незаявленных payload. AAPT `dump permissions` не показал разрешений. `word_sources.jsonl` сопоставлен с распакованным источником. |
| `python3 tools/check_fdroid_submission_candidate.py --metadata /var/www/fdroiddata-words-combination-mr58000/metadata/io.github.volmir.wordscombination.yml` | PASS | Статическая проверка существующего рецепта и исторического тега `1.1.1`. |
| Двойная воспроизводимая сборка APK из релизного тега, подпись, экспорт, внешние проверки F-Droid, публикация | NOT RUN | Требуются отдельное разрешение и проверка конкретного релиза. Выполнена одна непубликуемая release-сборка для аудита APK. |

Хэши проверенных APK в `debug-apk-audit.json` и `release-apk-audit.json`.
Первый — `9809179aed091fe6c3db6738b34c87334c19319961a7f28b559def28c467dc03`,
второй — `54608be77108c2e761f50939002c3fffbaff5246f2c2584992a074a86c567dfb`.
Каталог содержит `normal15` по умолчанию и три дескриптора. В каждом APK 17
канонических runtime-assets. Допустимые профили ART отдельно проверены в release.

## Покрытие тестов

**FAIL на первичном прогоне.** Полный Android-прогон на выделенном API 36 выполнил 408 тестов.
Прошли 396, 12 завершились ошибкой. Исходный экран эмулятора имел 320×640
при 160 dpi. После полного прогона для повторения всех 12 упавших методов
заданы `wm size 1080x2340` и `wm density 400`. Эмулятор фактически выставил
1080×1920 при 400 dpi, что позволяет проверить ширины до 411 dp. Повтор дал
6 PASS и 6 FAIL. Логи сохранены в `R/instrumentation.log` и
`R/instrumentation-retry.log`.

```bash
bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
adb -s emulator-5562 install app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5562 install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5562 shell am instrument -w -r \
  io.github.volmir.wordscombination.test/com.example.sostavslova.WordsTestRunner
adb -s emulator-5562 shell wm size 1080x2340
adb -s emulator-5562 shell wm density 400
adb -s emulator-5562 shell am instrument -w -r \
  -e class "$(cat "$R/instrumentation-retry.selection")" \
  io.github.volmir.wordscombination.test/com.example.sostavslova.WordsTestRunner
```

- Общие правила T1–T9, две буквы, подсказки, награды, переразбиение групп
  и восстановление проверяют `ExplicitCampaignParityTest`, `WordLengthRulesTest`,
  `HintRulesTest`, `AchievementRulesTest`, `CampaignRulesTest`,
  `CampaignProgressReconcilerTest` и Python-векторы.
- `InstalledCampaignDatasetTest` читает реальный манифест и для каждой из трёх
  кампаний проверяет точный набор T4, словарь, каждый witness, получение всех
  звёзд и финал.
- `MainScenariosUiTest` проверяет установленную Обычную на вводе, повторах,
  закрытом втором уровне, подсказках и навигации. `opensEachInstalledCampaignFromTheDrawer`
  открывает карты трёх кампаний и сверяет имена и счётчики. Подробный полный
  сценарий Compose до финала в `CampaignJourneyUiTest` использует синтетический
  пакет. Установленную Обычную до финала проходит `InstalledCampaignProgressTest`
  через реальный репозиторий с повторным открытием хранилища. Все 7, 6 и 1 тест
  этих классов соответственно прошли на эмуляторе.
- `CampaignSelectionCoordinatorTest`, `CampaignProgressSlotsTest` и
  `CampaignSessionUiTest` покрывают отложенные записи, смену сессии, ошибку и
  явный повтор, сброс одного слота, восстановление, статистику и однократное
  финальное событие. Все 7, 3 и 9 тестов этих классов соответственно прошли.
  Дополнительно прошли 4 теста `CampaignRegistryTest`, 28 тестов
  `CampaignProgressRepositoryTest` и 2 теста `ProgressRestoreTest`.
- **NOT RUN.** Ручные прохождения, TalkBack, физический перенос и проверка
  обновления подписанного APK относятся к отдельной приёмке.

## Очистка временных средств

Удалены локальные `.local/multi-campaign-review/mc-c03/flags.py` (печать
пометок по готовому редакционному входу) и `mc-i02/run-smoke.sh` (обёртка
одноразового прогона). `rg` по трекаемым исходникам, документации и локальным
сценариям не нашёл вызовов по именам, `git check-ignore -v` подтвердил
область `.local/`. Сценарий smoke уже описан в MC-I02. Специализированных
тестов этих двух обёрток нет. Итоги и исторические доказательства сохранены.

Сохранены словарный генератор, `multi_campaign_package`, `multi_campaign_owned_hints`,
установщик, Gradle-проекция, калибровка, Python/JVM проверки и штатные тесты
слотов. Средства MC-P05 и MC-I03 оставлены для воспроизведения и проверки
доказательств, включая их хэши и машинные входы. Прежние DEFER из
[TEST_CLEANUP.md](../TEST_CLEANUP.md) оставлены как есть. Объединения и
изменения тестового discovery отсутствуют. Исторические архивы
`short15-release-v1.tar.gz`, `short15-all-stars-v1.tar.gz` сохранены.

## Диагностика первичного прогона

Два Android-теста прервались на проверке `571` до проверки UI.
`largestInstalledLevelShowsEveryLengthTotalWithAllGroupsExpanded` и
`largestInstalledLevelFitsNarrowScreenAtDoubleFontScale` читают Обычную из
`assets/campaign.json` и сравнивают число ответов с числом из ACH-09.
Независимый перебор через `Counter` подтвердил максимум Обычной на L15
«документалист». Пул вырос с 571 до 588, включая 10 двухбуквенных и 7 новых
ответов длиной 3+.
Максимумы Короткой и Длинной равны 211 и 385.

Кроме двух сравнений с `571`, на первичном повторе сохранились четыре ошибки.

| Тест | Ошибка на первичном повторе |
| --- | --- |
| `ExitNavigationTest.systemBackDismissesDialogAndActivityIsFoundThroughWrappers`, `drawerBackClosesDrawerAndDialogSurvivesRecreationWithCancel` | На `Espresso.pressBack()` у приложения отсутствовал фокус окна (`RootViewWithoutFocusException`). |
| `GameTouchInputTest.touchTypingEraseLongPressShuffleAndKeyboardSwitchUseRealViewModel` | `кот` принят и сохранён. Прокрутка к короткому заголовку заданий оставила у нижнего края слишком мало видимой области для карточки награды. |
| `LevelsLayoutTest.levelsWrapKeep48DpTargetsShowSavedStarsAndUseAdaptiveGrid` | Семантика Compose содержала ожидаемое описание звёзд. В активном дереве доступности Android совпадающий видимый `stateDescription` за 5 секунд не найден. |

В повторе прошли три проверки `GameLayoutTest` (буквенные ячейки и два
сценария размещения действий), `GameNavigationTest` (карточка после
пересоздания), `LevelsLayoutTest` (счётчик рядом со звёздами) и семантика
диалога сброса в `StatsScreenTest`.

На исходном HEAD в `tools/campaign_profiles.py` общий блок `validate_profile`
связывает `require_t1_progression` с `levels != 15` (введено MC-E10).
Скан добавленных строк от ACH-09 не нашёл переноса счётчиков 6/52/17 Обычной
в общий runtime. Число 15 в объявлении `normal15-all-stars-v1` соответствует
самому профилю. Сравнение `levels != 15` использует прежний размер как признак
политики кампании, хотя политика задана профилем. Для трёх установленных
профилей эффект совпадал с утверждённой конфигурацией.

## Устранение блокеров

- Для двух тестов установлено точное ожидание 588 слов по утверждённому пакету.
  Тест раскрытия групп проверяет позицию примечания относительно первой группы,
  теперь двухбуквенной. Сценарии раскрытия групп и шрифта 200% сохранены.
  [Раскрытие групп](../../app/src/androidTest/kotlin/com/example/sostavslova/ui/game/FoundWordsSectionTest.kt) · [Компоновка](../../app/src/androidTest/kotlin/com/example/sostavslova/ui/game/GameLayoutTest.kt)
- Сценарий ввода прокручивает экран к первому заданию, чтобы в видимой области
  хватило места для карточки. Проверки видимости, перекрытия элементов ввода,
  переключения клавиатуры и закрытия карточки сохранены.
  [Тест ввода](../../app/src/androidTest/kotlin/com/example/sostavslova/ui/game/GameTouchInputTest.kt)
- При воспроизведении на API 36 системный `ActivityManager` зарегистрировал
  ANR при старте `com.android.systemui`. `dumpsys window` и `uiautomator dump`
  показали, что фокус и активное дерево принадлежали диалогу ANR. После
  закрытия диалога процесс запустился заново. Исходные тесты Back и дерева
  доступности повторены с полным набором проверок. Диагностика в
  `R/activity-manager-baseline.log`, `R/window-focus-baseline.log` и
  `R/window-focus-baseline.xml`.
- Проверка флага T1 использует ID явного профиля. Обычная сохраняет своё
  исключение, Короткая и Длинная требуют T1 в каждом уровне и только T1 на
  первом. Новый тест переставляет допустимые размеры двух профилей и проверяет,
  что противоположный флаг, числа и `None` отвергаются. Он упал на исходном
  коде и прошёл после исправления. Байты `tools/campaign_profiles.json`,
  `data/` и SHA пакета прежние.
  [Валидатор](../../tools/campaign_profiles.py) · [Тест профиля](../../tools/tests/test_campaign_profiles.py)

После исправлений `:app:assembleDebug :app:assembleDebugAndroidTest` прошли.
На API 36 с экраном 1080×1920 при 400 dpi прошли все 12 сценариев из
`instrumentation-retry.selection`, включая шесть блокировавших. Полный
набор прошёл одним запуском, `OK (408 tests)`. Логи повторов сохранены
в `R/instrumentation-followup-targeted.log` и `R/instrumentation-followup-full.log`.

```bash
python3 -m unittest tools.tests.test_campaign_profiles
bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
adb -s emulator-5562 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5562 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5562 shell am instrument -w -r \
  -e class "$(cat "$R/instrumentation-retry.selection")" \
  io.github.volmir.wordscombination.test/com.example.sostavslova.WordsTestRunner
adb -s emulator-5562 shell am instrument -w -r \
  io.github.volmir.wordscombination.test/com.example.sostavslova.WordsTestRunner
(cd data && sha256sum --quiet --strict -c SHA256SUMS)
diff -qr "$R/stage" data
python3 tools/build_game_data.py --check-release --out data
```

Повторная строгая проверка данных прошла. Хэши двух APK совпадают с хэшами
из аудита выше.

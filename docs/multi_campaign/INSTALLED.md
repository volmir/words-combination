# MC-I02. Установка утверждённого пакета

> **Историческая установка MC-I02.** Состав и проверки рабочей сборки
> приведены в [BAL-P02](../campaign_balance/BAL-P02.md).

На базисе `5774bb0a024f94d3ed826ab874ba0b0c69c19e3d` штатный
`tools/install_short15_package.py` установил 35 файлов в `data/` одной
транзакцией. В журнале для MC-I01 и MC-P05 стоит `gate=passed`.
Продолжение MC-I02 сохранило результат установщика и сверило весь каталог
со staging. Повторный строгий dry-run вернул `already_installed=true`.
[MC-I01](MC-I01.md) · [MC-P05](STRICT_PACKAGE.md) · [Манифест](../../data/manifest.json)

| Кампания | Профиль | Уровни | Группы | R=M | Загадки T4 |
| --- | --- | ---: | ---: | ---: | ---: |
| Короткая | `short10-all-stars-v1` | 10 | 3 | 28 | 4 |
| Обычная | `normal15-all-stars-v1` | 15 | 6 | 52 | 17 |
| Длинная | `long20-all-stars-v1` | 20 | 5 | 61 | 14 |

Общий словарь содержит 19 856 слов, включая 29 утверждённых двухбуквенных
существительных. 45 исходников уникальны. Владелец принял 21 диагностическое
отклонение вероятностей по трём точным SHA строгих отчётов. Проверка
достижимости и допуск данных выполнены отдельно от вероятностной диагностики.
[Решение владельца](PACKAGE_DECISION.json) · [Контракт прав](PACKAGE_RIGHTS.json)

## Целостность и сравнение

| Вход или результат | SHA-256 |
| --- | --- |
| `data/SHA256SUMS`, точная опись остальных 34 файлов | `4baf653c3c4b9395f540781b58263e61040ea98b7ab6695b4c7ecc2088023814` |
| `data/manifest.json` | `b8fd02f0bad525f83a9cad620eed7843c488ab686503d9d5a5cd5733f7b37882` |
| `data/payload_manifest.json` | `60fc89f8d67acaf8d61c493a641ce0c0bbce88e0e9604d114099a563ef51c992` |
| `PACKAGE_DECISION.json` | `e7aa16bd82f05ffec6c7347e7ac3e7c9f68111f5862a9eee49189851ec90858d` |
| `PACKAGE_RIGHTS.json` | `caf04486ba7f96a1a3ba6c3375fadd07447892b03d6cc2621b7a56d0d9523d14` |
| `STRICT_PACKAGE.md`, совпадает с базисом | `41cecf2d5e3a052745b402736a4b70e26795caa615de1c62eb01dfc02716eb51` |
| `data/words.txt` | `af09f66a2022cd4731779bbde57de26d766e3c9f5d932c8dd30284c6f06fd5f7` |
| Каталог в debug APK и SHA в BuildConfig | `f53eb59c768addb9947fa3d346186ba1409f40c10914f2eb5ba38dc7f4d9e813` |
| `docs/ACHIEVEMENT_CALIBRATION.md` | `8e1aea35a0607190da5f6dfe37bbf9963063d60e810b0875b5223fab998d6f05` |

`verify_protected_normal` сравнил Обычную с принятым снимком с учётом
метаданных новой схемы и ровно двух утверждённых правок T6. На L10 из
списка животных и целей подсказок исключены «кит», «кот», «рак», «ротан».
На L14 из списка профессий и целей подсказок исключена «артистка», в
профессии добавлен «баритон». Пулы содержат 21 и 18 целей, пороги 2 и 4
соответственно. Исходники, порядок, пороги, бюджеты и 17 загадок T4
совпадают с эталоном. SHA Обычной и её T4 —
`a177158d0d7891cd7d0d05e54428b50961d6a66bd18b8ff0f942ae1b1dd6a57e` и
`5fa7b190eb212ab0f8c9ee30f4ff139904a8ce1bc92b41d8620e6c41b9421929`.
[Эталон](normal-baseline.json) · [Полная опись](../../data/SHA256SUMS)

## Активация

Gradle прочитал три профиля из проверенного манифеста, сгенерировал каталог
с `normal15` по умолчанию и синхронизировал assets. Проверены точный
инвентарь 17 runtime assets, их SHA и четыре тестовых файла (golden search
и три маршрута). В APK AAPT хранит распакованный `word_sources.jsonl`,
его содержимое сверено с распакованным источником из `data/`.

SPEC, AGENTS, README, PROJECT_STATUS, индекс и руководство по загадкам
указывают на действующий пакет. Тест чисел SPEC сверяет все три строки
с манифестом и кампаниями и сохраняет точные таблицы 15 уровней и шести
групп Обычной. Зависимые тесты сверяют утверждённый словарь, T6, профили,
калибровку и результаты нового маршрута Обычной. Регрессии старых
инструментов экспорта, прав и офлайн-воспроизведения используют побайтовый
снимок четырёх входов `short15-all-stars-v1.tar.gz` из предыдущего HEAD.
Базис для этого снимка сверялся с резервной копией по SHA-256.
[Спецификация](../SPEC.md) · [Калибровка MC-E12/MC-I02](../ACHIEVEMENT_CALIBRATION.md)

## Команды и результаты

`P=.local/multi-campaign-review/mc-p05/stage`
`R=.local/multi-campaign-review/mc-i02`
`C=docs/multi_campaign/PACKAGE_RIGHTS.json`.

| Команда | Результат |
| --- | --- |
| `sha256sum --quiet --strict -c docs/multi_campaign/BALANCE.sha256`, затем `sha256sum --quiet --strict -c SHA256SUMS` в staging и в `data/` | PASS. Совпали входы MC-D06 и все 34 суммы MC-P05 в обоих каталогах. |
| `diff -qr data "$P"`, `cmp docs/multi_campaign/STRICT_PACKAGE.md <(git show HEAD:docs/multi_campaign/STRICT_PACKAGE.md)` | PASS. Совпали инвентарь, байты и отчёт MC-P05. |
| `python3 tools/install_short15_package.py --package "$P" --out data --backup "$R/data-backup" --owned-hints-contract "$C"` | Первая попытка MC-I02 записала `status=installed` и `backup.status=created`. Повтор с `--dry-run` подтвердил установленный пакет и строгую проверку всех доказательств. |
| Тот же установщик с `--out "$R/clean-data" --backup "$R/clean-data-backup"`, затем `diff -qr "$R/clean-data" data` | PASS. Чистая установка в отдельный каталог совпала побайтово. |
| `python3 tools/build_game_data.py --check-release --out data` | PASS. Строгий аудит данных и прав. |
| `python3 tools/achievement_calibration.py --write "$R/calibration-reproduced.md" --json "$R/calibration-reproduced.json"`, затем `cmp` с действующим отчётом | PASS. Калибровка 45 уровней воспроизвелась побайтово. |
| `python3 -m unittest discover -s tools/tests` и `python3 -m unittest discover -s orchestrator/tests` | PASS, 683 и 99 тестов. |
| `bash gradlew :core:test :app:verifyDictionaryLicenses :app:compileDebugKotlin :app:lintDebug :app:compileDebugAndroidTestKotlin :app:assembleDebug :app:assembleDebugAndroidTest --console=plain` | PASS. 325 JVM-тестов, маршруты до 28/28, 52/52 и 61/61, права, лицензии, sync, privacy, lint и debug-сборки. |
| Повтор `bash gradlew :app:compileDebugAndroidTestKotlin :app:lintDebug :app:assembleDebugAndroidTest --console=plain`. Чистая установка двух debug APK через `adb -s emulator-5560 install`, затем `adb -s emulator-5560 shell am instrument -w -r -e class <список ниже> io.github.volmir.wordscombination.test/com.example.sostavslova.WordsTestRunner` | PASS, Android 16 (API 36), 7 тестов. |
| `python3 tools/check_docs.py`, `python3 -m unittest discover -s tools/tests -p test_spec_campaign_numbers.py`, `git diff --check` | PASS. Пять тестов чисел SPEC. |

Android-прогон включал `MainScenariosUiTest#scenario5_levelsLevel2IsLockedOnCleanData`,
`MainScenariosUiTest#opensEachInstalledCampaignFromTheDrawer`,
`InstalledCampaignProgressTest` и четыре теста `LevelRouteAccessTest`.
Проверены порядок открытия уровней, карты трёх кампаний и их счётчики,
прохождение Обычной до финала, восстановление прогресса и однократное
потребление финального события. В первом Android-прогоне 6 тестов прошли,
а проверка наград всё ещё ожидала 34 награды исторического маршрута BAL-05.
Для установленного маршрута сверены 37 полученных и 96 доступных наград,
повторный чистый прогон — 7 из 7.

Полный connected-набор, физический перенос и ручная приёмка всех кампаний
в этот прогон не входили. Проверка данных `--check-release` выполнена.
Выпуск, подпись, публикация и F-Droid MR остались за рамками проверки.
Gate оркестратора запускается внешним процессом.

## Резервная копия и откат

`$R/data-backup/INSTALL_STATE.json` перечисляет восемь файлов прежнего
пакета. `sha256sum --strict -c SHA256SUMS.rollback` и
`verify_production_baseline` подтвердили все старые байты. SHA прежнего
манифеста — `1c1e573b10063438eea18c2c6532ff9bfa542bb174da6d7c3d99b28522170b94`.
Сохранены `$R/activation-baseline.tar` (SHA-256
`2427474c78c815038bca35ffe130e2ab2fc110ad0d5b0c9d3783fadfd418e13f`) и
`$R/assets-baseline.tar` (SHA-256
`5b6b637692405c6dabd2f53d1be1beef75f107945fb60f4d3930492d77ee81a4`).
Исходники и документация затронутых путей в архиве сверены с HEAD.

При необходимости отката остановить сборки, отложить текущий `data/`,
восстановить отдельный каталог из восьми файлов `INSTALL_STATE.json`
и подставить его целиком. Восстановить затронутые исходники, тесты и
документацию из `activation-baseline.tar`, убрать добавленные MC-I02
файлы тестового снимка и отчётов. Отложить сгенерированные assets текущей
сборки и выполнить штатный Gradle sync для восстановленного пакета.

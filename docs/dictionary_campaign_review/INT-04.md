# INT-04. Воспроизводимость, регрессии и уборка временных средств

Проверен пакет INT-03 на базисе `1f67d5e`. Два прогона сборки в
игнорируемом Git staging `build/dictionary-campaign-review/int-04/`
побайтно воспроизвели все восемь файлов `data/`. В пакете 19 770 слов,
15 уровней, 6 этапов, 52 задания, 52 обязательные звезды и 17 загадок T4.
На Android 16 пройдены все 15 наборов BAL-05. Сохранение и восстановление
актуальной версии проверены на данных из установленного debug APK.
[Установка INT-03](INT-03.md) · [Спецификация](../SPEC.md)

## Данные и игровое поведение

- Сравнение множеств слов с базисом LEX-04 подтвердило ровно 145 ADD и
  478 REMOVE по утверждённому слою. Каждое изменение лежит в объединении
  составимых ответов 15 уровней. Все исходники, их порядок и границы этапов
  совпали. Проверены нормализация, сортировка, уникальность и сохранение
  явных исключений владельца, включая шесть сохраняемых слов и 17
  исключённых уменьшительных. [Редакционный слой](../../tools/dictionary_editorial_lex05.json) · [Решение владельца](LEX-04-owner-decision.md)
- Порядок записей provenance и строк familiarity соответствует словарю.
  Для 19 625 общих слов совпали распакованные записи источников и категории
  узнаваемости. Для ADD проверены заголовки, URL и номера строк русских
  существительных в закреплённом дампе. Независимый пересчёт по FrequencyWords
  подтвердил каждую строку familiarity. Категории 0/1/2/3 содержат
  292/15 276/3 349/853 слова соответственно.
- Состав T1/T2/T3/T4/T5/T6/T7 в порядке типов равен 15/9/9/10/5/2/2.
  Фактические первые уровни и ID заданий совпадают с `introductions`,
  уровни первых появлений равны 1/3/2/5/11/10/12. Проверены все 69
  назначений T3/T4/T6, включая 43 позиции T6. Список загадок совпал с
  целями T4 и утверждённым поднабором авторских текстов.
- На L12 «проблема», на L15 «документ» принимаются обычным вводом и
  засчитываются в T1. Порог T3 обоих уровней равен восьми буквам,
  слова исключены из зачёта T3, статических и динамических целей подсказок,
  включая общий fallback. T4 на L12 требует «ракета» и «билет».
- У всех уровней R=M. В 15 временных копиях по одному уменьшению R
  отклонил строгий валидатор. Для L1 это недопустимое R=0, для L2–L15
  нарушен R=M. Ветка production функции `build_game_data.publish` в
  изолированном staging также отвергла все копии по закреплённому SHA
  контракта, прежде чем записать артефакты. На Android существующий тест
  `LevelsRepositoryTest.loadsInstalledShort15CampaignAndMatchesBuildHash`
  загрузил оригинальный asset с SHA из BuildConfig и отклонил копию с R<M
  по production-профилю, изолировав проверку правила от проверки хэша.
- Независимая сверка всех условий заданий по 241 ответу из 15
  свидетель-наборов BAL-05 подтвердила 52/52. Инструментальный тест прошёл
  эти уровни через реальный репозиторий игры, включая N−1/N звёзд, открытие
  уровней и этапов, 51/52 до финала и совместное достижение финала и
  «Мастера» при 52/52. При повторном открытии DataStore сохранены ответы,
  звёзды, открытые уровни, награды, подсказки, расход и лестница. Событие
  финала после потребления и повторного открытия не повторилось.
  [Свидетель-наборы BAL-05](bal-05-witnesses.json) · [Android-тест](../../app/src/androidTest/kotlin/com/example/sostavslova/data/InstalledCampaignProgressTest.kt)

## Воспроизведение и контрольные суммы

Запуски сделаны из корня проекта. Базис извлечён через
`git archive 0783afcc4ac538ef83cf4665a8043a37fca183ae data/ tools/selection_config.json`.
Дамп и частотный список проверены штатными генераторами по
закреплённым SHA-256. Сборка словаря выполнена обоими входами LEX-05.

```bash
stage=build/dictionary-campaign-review/int-04
layer=tools/dictionary_editorial_lex05.json
dump=.local/dictionary/raw-wiktextract-data-2026-11-01.jsonl.gz
frequency=.local/frequency/frequencywords-2018-ru/ru_full.txt
contract=docs/dictionary_campaign_review/INT-02-source-contract.json
python3 tools/clean_dictionary.py --editorial-layer "$layer" \
  --dump "$dump" --frequency-list "$frequency" \
  --manifest "$stage/baseline/data/manifest.json" \
  --config "$stage/baseline/tools/selection_config.json" --out "$stage/lex-a"
python3 tools/build_game_data.py --editorial-layer "$layer" \
  --dump "$dump" --frequency-list "$frequency" \
  --manifest "$stage/baseline/data/manifest.json" \
  --config "$stage/baseline/tools/selection_config.json" --out "$stage/lex-b"
diff -qr "$stage/lex-a" "$stage/lex-b"
```

Команда `PYTHONPATH=. python3 "$stage/rebuild-inputs.py"` в staging
применила редакционные JSON BAL-03 и INT-02 к базовой кампании. SHA
промежуточной кампании совпал с входом INT-02, финальный SHA совпал с
контрактом прав. В каждом пакете заново построен блок `campaign_source` из
измеренных параметров. Временный независимый контроль запущен командой
`python3 "$stage/audit.py"`. Эти проходы использовали закреплённые
входы и описанные редакционные операции.
[Рецепт BAL-03](BAL-03.md) · [Рецепт INT-02](INT-02-owner-packet.md)

Для каждого из `package-a` и `package-b` выполнены команды ниже.
Перед установкой SHA `validation_report.json` и staging-манифеста
сравнены с INT-03. В пакет скопированы закреплённые свидетельства
`quality_report.json`, `simulation_report.json` и `SHA256SUMS` из
`int-03-installable`. `sha256sum -c SHA256SUMS` подтвердил все 11 записей.
Установщик писал в отдельные `installed-a` и `installed-b`.

```bash
package="$stage/package-a"
python3 tools/build_owned_hints.py --data "$package" --owned-hints-contract "$contract"
python3 tools/build_owned_hints.py --check --data "$package" --owned-hints-contract "$contract"
python3 tools/validate_campaign.py --installed-data --profile short15-all-stars-v1 \
  --campaign "$package/campaign.json" --words "$package/words.txt" \
  --manifest "$package/manifest.json" --output "$package" --owned-hints-contract "$contract"
python3 tools/install_short15_package.py --package "$package" --out "$stage/installed-a" \
  --backup "$stage/backup-a" --owned-hints-contract "$contract"
diff -qr data "$stage/installed-a"
python3 tools/validate_campaign.py --installed-data --profile short15-all-stars-v1 \
  --campaign data/campaign.json --output "$stage/installed-validation"
```

GEN-04 прошёл в обоих staging-каталогах и на `data/`. JVM-проверка
выполнена, расхождений Python/JVM, недостижимых заданий и отклонений
резервов нет.

GEN-05 повторён на заново собранном staging-пакете. Текущие инструменты
отклонили исторический кэш GEN-01 по изменившимся SHA кода. Для точного
повтора в отдельный каталог извлечён снимок `0edb50a` через `git archive`,
а `tools/install_short15_package.py` взят из `d92309b` по SHA во входах
GEN-01. Авторские источники скопированы из утверждённого архива в прежние
пути этого временного снимка. Команда
`python3 "$archive/tools/rebalance_campaign.py" --approved-package "$stage/package-a" --profiles "$profiles" --owned-hints-contract "$archive/$contract" --output "$stage/gen-05-pinned"`
на точном кэше GEN-01 с SHA
`a51a8aa34ece8f30897abfb953c3366d951c44c4697f221bddd554e1f59690c7`
вернула код 2 и статус `out_of_bounds` с `installable=false`.
Отчёт повторился побайтно, SHA-256
`7e8b98f8510304cf75c64168e577d4d49a9adec91c9678c04454233b70e0d22c`.
Пороговые отклонения на девяти уровнях остаются для ручной приёмки
сложности. [Решение по GEN-05](INT-03-gen-05-owner-decision.json)

| Артефакт | SHA-256 |
|---|---|
| `words.txt` | `abea4d01108759ba9582cebf60ac8eafbeb739624248d4f96de8e46d87dc776a` |
| `word_sources.jsonl.gz` | `bf5b67e56fd93b6879c41e334b3a38084ed1c374df6f66d56b1300b3d28cd643` |
| `word_familiarity.txt` | `1c4e84e89d85e4b261b22a7852a8515324258975b4c68e4c9aa6f0a2d95f3b86` |
| `campaign.json` | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |
| `owned_riddles.json` | `5fa7b190eb212ab0f8c9ee30f4ff139904a8ce1bc92b41d8620e6c41b9421929` |
| `levels.json` | `e4ded7a9bdfc5855c69bd167abb03c25d5291652a1504956d3a0e99e4742e73a` |
| `golden_search.json` | `b58a77692fab70c5564fa62c81efd355f048c228406ffe5aa50446c2f8a20a50` |
| Установленный `manifest.json` | `1c1e573b10063438eea18c2c6532ff9bfa542bb174da6d7c3d99b28522170b94` |
| Staging `manifest.json` до установки | `4e8fa2cff83e44248110a8949d28b2c2098c735be386f03fa0e983c13233c8ea` |
| Staging GEN-04 | `d1685c1bb0f8152ea982832ff35de45d8437ed498b6dc419196d403529726600` |
| GEN-04 для `data/` | `2bb40628612addcc1db3294f6822fed4b037cb6f10ac2209f955a99c6fe88077` |

## Тесты, сборка и ограничения

| Реальная команда | Результат |
|---|---|
| `python3 -m unittest discover tools/tests` | 633 теста, OK. |
| `bash gradlew :core:test --rerun --console=plain` | 279 тестов, 0 отказов и пропусков. |
| `bash gradlew :core:test :app:verifyDictionaryLicenses :app:verifyDefinitionsAudit :app:verifyPrivacyPublication :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain` | Успех. Проверены также графика, runtime notices и точный утверждённый поднабор загадок. |
| `bash gradlew --offline :app:assembleRelease --console=plain` | В снимке `1f67d5e` из `git archive`, без `keystore.properties` и переменных `SOSTAVSLOVA_RELEASE_*`. Выполнены 58 задач, включая release gates, R8 и lintVitalRelease. |
| `adb install --no-streaming` для debug и test APK, затем `adb shell am instrument -w -r -e class … io.github.volmir.wordscombination.test/com.example.sostavslova.WordsTestRunner` | Android 16, 13 тестов, OK. Запускались `InstalledCampaignProgressTest`, `LevelsRepositoryTest`, `ProgressRestoreTest` и `CampaignProgressDtoTest`. |
| `adb shell input tap`, `adb shell am force-stop`, `adb shell am start -W`, `adb exec-out run-as io.github.volmir.wordscombination cat files/datastore/progress.json`, `cmp` | На L1 введено «мост». PID сменился при холодном запуске, файл прогресса совпал побайтно, на экране после возврата на L1 сохранился счёт 1 из 9. |
| `python3 tools/check_fdroid_submission_candidate.py` и повтор с `--metadata /var/www/fdroiddata-words-combination-mr58000/metadata/io.github.volmir.wordscombination.yml` | Обе статические проверки закреплённого рецепта 1.1.1 (7) прошли. |
| `python3 tools/check_docs.py`, `python3 -m unittest discover -s tools/tests -p test_spec_campaign_numbers.py`, `git diff --check` | Проверки документации и 3 теста чисел SPEC. Дополнительно проверены 10 Markdown-ссылок на Python и 5 путей к файлам из манифеста. |

Debug APK имеет SHA-256
`ca914d98b47be6892435141f520a57f4095e07abed9c0fcbf702d952edd7dd8d`.
Побайтно сверены 12 assets, включая распакованное происхождение, notices
словаря, частотного сигнала, графики и библиотек. Текстовый игровой asset
содержит 17 собственных загадок CC0-1.0. Справочник толкований, базы
определений, лексический индекс и редакционные материалы в APK отсутствуют.
[Лицензионные уведомления](../../legal/THIRD_PARTY_NOTICES.txt)

Неподписанный release APK имеет SHA-256
`699f9899f9058edd9aa731ac2bb7c5d1cd2acc5e72290025677a520e1b3d0d07`.
Те же 12 assets совпали с debug побайтно. В release также присутствуют
два бинарных профиля dexopt. `apksigner verify` подтвердил отсутствие
подписи, `aapt2 dump permissions` показал пустой список разрешений.

Для Android использован отдельный AVD API 36 в локальном контейнере с
`/dev/kvm`. Программный AVD не завершил загрузку в отведённый период.
Первый вызов инструментации с общим именем runner завершился ошибкой
поиска компонента. Повтор с объявленным в APK `WordsTestRunner` прошёл.

Подписанная сборка, публикация, F-Droid buildserver, приёмка обновления со
старой APK и ручная оценка сложности не выполнялись. Полный gate запускает
оркестратор.

## Очистка и состояние документации

По истории от CLEANUP-02 до INT-03 проверены все добавленные инструменты,
фикстуры и тесты. Временные проекты согласования INT-02 уже удалены.
Редакционный слой LEX-05, общие правила кампании, проверка JVM, историческая
фикстура и регрессии нужны для повторной сборки и проверок. Дополнительных
удалений нет. Решения по DEFER и зависимым проверкам ACH, BAL-08, UXTXT и FIN
зафиксированы отдельно. Числа базиса и технического выпуска 1.1.1 относятся
к их историческим снимкам. [Повторная оценка кандидатов](../TEST_CLEANUP.md#повторная-оценка-int-04)

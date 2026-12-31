# Воспроизводимая сборка загадок T4

Основа BAL-P02 содержит три отдельных UTF-8 ресурса схемы
`owned-riddles` версии 1: `owned_riddles_short10.json`, `owned_riddles.json`,
`owned_riddles_long20.json`. Они содержат 4/16/13 загадок T4 под CC0-1.0.
[Контракт прав BAL-P01](campaign_balance/bal-p01-evidence/PACKAGE_RIGHTS.json) и
[манифест](../data/manifest.json) связывают SHA кампаний, источников,
лексических индексов, решений владельца и ручных аудитов.
Установленный комплект дополнен тремя загадками «Девяти испытаний».
Для «Путешествия по темам» генератор создаёт канонический пустой файл загадок.
Точные тексты, согласование и команды воспроизведения приведены в [NC-10](new_campaigns/NC-10.md).
Историческая процедура BAL-P02 описана в разделе «Единый пакет трёх кампаний».

[Контракт INT-02](dictionary_campaign_review/INT-02-source-contract.json)
сохраняет прежний аудит 68/68. Авторский снимок и индекс хранятся в
`docs/dictionary_campaign_review/int-02-sources/`. Исторический пакет
из 39 текстов проверяется по `tools/owned_riddles_contract.json`.

## Чистая локальная среда

Нужен Python 3.10+ и стандартная библиотека; собственный генератор не требует
сети, Git-истории, нативного worker, локального toolchain или дампа словаря.
Из полного исходного дерева:

```sh
python3 tools/build_owned_hints.py --check
python3 tools/build_game_data.py --check-release --out data
bash ./gradlew --offline :core:test :app:assembleDebug :app:assembleDebugAndroidTest
```

Проверки читают установленный пакет. Отсутствующий или изменённый файл
приводит к ошибке. Установку всех данных выполняет штатный установщик
пакета. Gradle генерирует каталог и синхронизирует assets.

Для сборки нужны JDK 21, Android SDK Platform 36 и инструменты SDK.
Для работы без сети в кэше уже должны быть дистрибутив Gradle для Wrapper,
плагины и зависимости проекта. Генератор загадок от этих кэшей не зависит.
Действующий рецепт F-Droid и правила его обновления описаны в
[RELEASE_PROCESS.md](RELEASE_PROCESS.md); этот раздел описывает сборщик загадок
и не задаёт шаблон metadata или настройки Java для buildserver.
Подпись — [RELEASE_SIGNING.md](RELEASE_SIGNING.md).

## Детерминизм и строгие отказы

Сериализация: UTF-8 без BOM, ключи отсортированы, `ensure_ascii=False`,
разделители `,`/`:`, один завершающий LF. Схема содержит только `schema`,
`version`, `license`, `riddles`; последний объект — нормализованный ключ →
дословный текст. Хэш проверяется в manifest, Gradle, APK и runtime.
Дубли ключей, пустой/изменённый текст, лишняя цель, недостающая цель,
неполные/устаревшие approval или audit дают FAIL. Waiver отсутствует.

`verifyOwnedHints`, `verifyDefinitionsAudit` (историческое имя строгого
release gate), `verifyDictionaryLicenses`, `verifyRuntimeNotices` и
`verifyPrivacyPublication` сохраняют проверки содержимого, происхождения,
прав и упаковки. Последние два независимо проверяют библиотеки и приватность.
Права на wordlist и графику, подпись и заявку F-Droid проверяют отдельно.
В [текущем инвентаре](../legal/RUNTIME_LIBRARIES.json) Protobuf не указан.
Историческое уведомление сохранено.

Восстановление сохранений не зависит от формата загадок. Действующий контракт
`CampaignIdentity` описан в [SPEC.md](SPEC.md) §5; SHA байтов `campaign.json`
используется для контроля целостности, а не как текущий идентификатор кампании.
Полная инвентаризация и результаты — [SQLITE_REMOVAL.md](SQLITE_REMOVAL.md).

## Исторический строгий пакет short15-all-stars-v1

Сборщик сверяет R=M на каждом уровне. Все роли T3/T4/T6 берутся из
кампании, включая полный список каждой категории T6. Из этих ролей
вычисляются множество T4-ключей, `count`, `tasks` и `coverage`.
Исторический профиль проверяется в отдельном снимке по прежнему
контракту и закреплённому SHA кампании. Формат JSON загадок одинаков
для обоих профилей.

Для строгого пакета подготовьте доверенный контракт со схемой
`owned-riddles-source-contract-v2`. Он содержит следующие поля.

- `candidate_path`, `index_path`, `approval_path`, `audit_path` указывают
  на авторский снимок, лексический индекс, решение владельца и ручной аудит.
  Относительные пути вычисляются от каталога контракта.
- `candidate_sha256`, `index_sha256`, `approval_sha256`, `audit_sha256` и
  `campaign_sha256` закрепляют точные байты доказательств и кампании.
- `t4_keys` содержит отсортированные уникальные ответы T4. Сборщик
  сверяет этот список с кампанией.

Версии 2 решения и аудита используют поля из проектов
[решения владельца](dictionary_campaign_review/bal-04-owner-approval-v2.template.json)
и [ручного аудита](dictionary_campaign_review/bal-04-manual-audit-v2.template.json).
Поле `candidate_path` в решении владельца задаётся от корня репозитория
для файла внутри проекта. Для внешнего staging оно совпадает с полем
контракта. Решение привязано также к точным SHA словаря и индекса.
Аудит проверяется по каждому тексту и связывается с решением и SHA
исторической базы из индекса. Примеры BAL-04 описывают схему подготовки до согласования INT-02.

После подтверждения доказательств положите в staging словарный комплект,
включая `word_familiarity.txt`, и `campaign.json`. В `manifest.campaign_source`
укажите строгий профиль, SHA кампании, число уровней и число звёзд.
Сборщик обновит `owned_riddles.json` и блок `manifest.owned_riddles`.

```sh
python3 tools/build_owned_hints.py --data "$stage" --owned-hints-contract "$contract"
python3 tools/validate_campaign.py --installed-data --profile short15-all-stars-v1 \
  --campaign "$stage/campaign.json" --words "$stage/words.txt" \
  --manifest "$stage/manifest.json" --output "$stage" --owned-hints-contract "$contract"
python3 tools/install_short15_package.py --package "$stage" --dry-run \
  --owned-hints-contract "$contract"
```

Перед dry-run добавьте подлинный `quality_report.json` и `SHA256SUMS`
для всех файлов из `ARTIFACTS` установщика и обоих отчётов. Для точного
пакета INT-02 решение владельца служит `quality_report.json`, а
`SHA256SUMS` включает также исходный `simulation_report.json`.
Для этого пакета результат GEN-05 `out_of_bounds` принят как диагностика.
Владелец подтвердил ручную приёмку кампании на Android.
[Отчёт INT-05](dictionary_campaign_review/INT-05.md)
Для строгого
пакета установщик сверяет хэши входов отчёта достижимости, включая контракт,
и требует проверку JVM с достижением финала на всех звёздах. Технический
прогон с `--runtime-preview` сообщает о достижимости с `installable=false`.
Команды сборки и проверки Gradle используют текущий профиль проекта.
Доверенный контракт берётся из
[dictionary_campaign_review/INT-02-source-contract.json](dictionary_campaign_review/INT-02-source-contract.json).

## Единый пакет трёх кампаний

Проверка и установка идут через тот же `tools/install_short15_package.py`.
Формат с `manifest.campaigns` требует Обычную, Короткую и Длинную
в одном комплекте. Старый однокампанийный формат и его команды проверки
действуют на прежнем наборе данных.

### Файлы и порядок формирования

При подготовке редакции BAL после сборки черновика запускайте
`tools/evaluate_campaign.py --candidate-preview`. Для быстрой проверки
добавьте `--overlap-only`. Профиль `bal-overlap-v1` проверяет пересечения
до запуска модели сложности. Код выхода 2 и статус `blocked` в
`overlap_report.json` требуют исправления конфликта или точного решения
владельца. Команды, формат исключений и режим аудита MC-I02 приведены
в [BAL-E02](campaign_balance/BAL-E02.md#штатный-запуск).

1. В staging поместите общий комплект `words.txt`,
   `word_familiarity.txt`, `word_sources.jsonl.gz`, `golden_search.json`,
   `levels.json` и три JSON кампаний под утверждёнными именами.
   Для каждого ID подготовьте `profile_<id>.json` с точной записью из
   реестра, `categories_<id>.json` со списками T6 и
   `targets_<id>.json` с поуровневыми минимумами вероятности R=M.
2. Создайте `payload_manifest.json` функцией
   `multi_campaign_package.payload_document(stage, dictionary_manifest, rights_payload_sha256)`
   и сериализуйте его через `build_owned_hints.encoded`. Передавайте
   словарный манифест без полей кампаний, загадок, прав, `definitions` и
   служебного `installable`. Последний аргумент берётся из
   `multi_campaign_owned_hints.preview(...)["payload_inputs_sha256"]`.
   Проекция закрепляет точные общие файлы, реестр, локальные категории,
   цели симуляции, SHA конфигурации модели, авторские источники и индексы.
3. Владелец закрепляет SHA канонических байтов `payload_manifest.json` и
   SHA контракта прав. Для отдельного staging рядом с контрактом
   находится `PACKAGE_DECISION.json` со схемой
   `multi-campaign-package-decision-v1` и полями `decision: "approved"`,
   `approved_on` (дата ISO), `payload_sha256`, `rights_contract_sha256`,
   `quality_diagnostics` (объект по ID кампаний, пустой при отсутствии
   точных диагностических решений). Для BAL-P02 production выбирает контракт
   `docs/campaign_balance/bal-p01-evidence/PACKAGE_RIGHTS.json` по SHA payload.
   Этот же путь при явном указании использует окончательное решение
   `BAL-P02.quality-decision.json` с закреплённым SHA. Исторический MC-I02
   проверяется по прежнему контракту и решению в `docs/multi_campaign/`.
   Согласованные авторские файлы, индексы, акты и ручные аудиты должны быть
   доступны по путям контракта при последующих проверках. Установщик
   читает эти документы из доверенного каталога за пределами пакета.
4. После согласования получите три канонических файла T4 и метаданные
   прав функцией `multi_campaign_owned_hints.approved_assets`.
   Затем для каждого профиля запустите строгий аудит и симуляцию.
   Каталог отчётов держите рядом со staging.

   ```bash
   python3 tools/rebalance_campaign.py --approved-package "$stage" \
     --profile "$profile" --owned-hints-contract "$contract" \
     --frequency-list "$frequency" --output "$report_dir"
   ```

   Поместите `validation_report.json`, `simulation_report.json` и
   `witnesses.json` в пакет под именами `validation_<id>.json`,
   `quality_<id>.json` и `witness_<id>.json` соответственно.
   Запишите точную запись `evidence["campaigns"][id]` из проверенных
   метаданных прав в `rights_<id>.json`.
   Отчёт `out_of_bounds` допускается после отдельного решения владельца
   именно по этим байтам. Запись `quality_diagnostics[id]` должна
   содержать `decision: "accept-probability-deviation"`,
   `report_sha256` строгого отчёта и `levels` с точными номерами
   уровней с отклонением. Сам отчёт сохраняет `out_of_bounds` и
   `installable=false`. Правило INT-02 для прежнего GEN-05 применяется
   только исторической веткой установщика.
5. Сформируйте `manifest.json` функцией
   `derived_manifest(owner_inputs(stage, contract))`. Её результат
   содержит `campaigns` в порядке `short10`, `normal15`, `long20`,
   с путями, SHA, профилями, счётчиками и проверенными доказательствами.
   В новом формате верхнеуровневые `campaign_source` и `owned_riddles`
   запрещены. Сформируйте `SHA256SUMS` от всего комплекта, включая
   `manifest.json` и `payload_manifest.json`, без самого `SHA256SUMS`.
   Точный набор имён выдаёт `multi_campaign_package.package_files()`.
   Отчёты ссылаются на SHA payload и прав, итоговый манифест указывает
   на SHA отчётов и решения владельца. Зафиксируйте SHA файла `SHA256SUMS`
   в отчёте об установке.

### Dry-run и чтение установленного пакета

```bash
python3 tools/install_short15_package.py --package "$stage" --out "$target" \
  --backup "$backup" --owned-hints-contract "$contract" --dry-run
python3 tools/build_game_data.py --check-release --out "$target" \
  --campaign-profile normal15-all-stars-v1 --owned-hints-contract "$contract"
```

Для staging укажите контракт явно. Для production используются закреплённые
права и SHA описи. Dry-run проверяет пакет, действующий снимок и каталог
отката без создания файлов. Сверьте `checksums_sha256` с утверждённой
описью, затем снимите `--dry-run` вне параллельной Android-сборки.
Для перехода на BAL-P02 требуется точный манифест MC-I02 и полная
проверка MC-I02 с исходными правами. [Прогон BAL-P02](campaign_balance/BAL-P02.md)
Установщик проверяет прежний production-снимок, сохраняет старые байты
в backup и заменяет файлы общей транзакцией с манифестом последним.
При частичном отказе журнал восстанавливает прежние байты и удаляет
файлы, созданные транзакцией. Повторный запуск с тем же корректным пакетом
восстанавливает прерванную транзакцию до сверки текущего состояния.

Установленные файлы содержат точные байты пакета, включая `SHA256SUMS`.
`--check-release` повторно проверяет решение, права, входы, отчёты и
производный манифест. В APK допускаются только общие runtime-файлы,
кампании и соответствующие JSON загадок из проверенного каталога, сам каталог и предусмотренные
релизной проверкой служебные файлы и notices. Эта проверка пакета не
является разрешением на публикацию.

### Обновление общего словаря после TRIALS-03

`tools/dictionary_additions.py` добавляет 13 проверенных слов к точному
снимку TRIALS-03. Установщик поддерживает обновление со снимка TRIALS-03
и с первой редакции словаря, в которую добавили «вертолёт» и «хлеб».
Скрипту нужны локальные Kaikki и FrequencyWords с SHA
из манифеста. Для исходного пакета извлеките каталог `data/`
из коммита `6f27720`.

```bash
python3 tools/dictionary_additions.py --baseline "$baseline" --staging "$stage" \
  --dump "$dump" --frequency-list "$frequency"
python3 tools/install_short15_package.py --package "$stage" --out data --backup "$backup"
```

Проверка пакета восстанавливает исходный словарь и сверяет
доказательства кампаний с теми входами, на которых они были получены.
Проверка достижимости заданий также выполняется на обновлённом словаре.

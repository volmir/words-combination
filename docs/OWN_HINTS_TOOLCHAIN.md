# Воспроизводимая сборка загадок T4

Действующий контракт INT-02: отдельный UTF-8 asset `data/owned_riddles.json`,
схема `owned-riddles`, версия 1. В нём 17 утверждённых загадок T4 CC0-1.0.

[Контракт INT-02](dictionary_campaign_review/INT-02-source-contract.json)
связывает точные SHA кампании, источника 68 текстов, лексического индекса,
решения владельца и отдельного ручного аудита 68/68. Установленный manifest
указывает SHA и результат аудита. Имя проверяющего хранится в самом аудите.
Авторский снимок и индекс
хранятся в `docs/dictionary_campaign_review/int-02-sources/`. Записанные в
решении пути первоначального staging сохраняются как часть доказательства.
Исторический пакет из 39 текстов проверяется отдельно по
`tools/owned_riddles_contract.json`.

## Чистая локальная среда

Нужен Python 3.10+ и стандартная библиотека; собственный генератор не требует
сети, Git-истории, нативного worker, локального toolchain или дампа словаря.
Из полного исходного дерева:

```sh
python3 tools/build_owned_hints.py
python3 tools/build_owned_hints.py --check
python3 tools/build_game_data.py --check-release --out data
bash ./gradlew --offline :core:test :app:assembleDebug :app:assembleDebugAndroidTest
```

Первая команда воспроизводит только JSON и соответствующий блок manifest.
`campaign.json`, словарь, уровни и правовые документы не записываются.
Если JSON поставляется в checkout, достаточно `--check`. Отсутствующий или
изменённый файл в режиме проверки приводит к ошибке; скачиваний нет.

Для Gradle нужны JDK 21, Android SDK и обычные кэши зависимостей. Отсутствие
этих кэшей — отдельное ограничение offline-сборки, оно не относится к генератору.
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
Удаление старого формата не решает оставшиеся правовые вопросы wordlist,
графики, Protobuf, подписанного релиза и F-Droid.

Восстановление сохранений не зависит от формата загадок. Действующий контракт
`CampaignIdentity` описан в [SPEC.md](SPEC.md) §5; SHA байтов `campaign.json`
используется для контроля целостности, а не как текущий идентификатор кампании.
Полная инвентаризация и результаты — [SQLITE_REMOVAL.md](SQLITE_REMOVAL.md).

## Строгий пакет short15-all-stars-v1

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

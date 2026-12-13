# MC-P05. Строгие доказательства для пакета трёх кампаний

Пакет прошёл строгую проверку и штатный dry-run для `data/`.
Владелец принял риск 21 отклонения по трём строгим отчётам.
Установщик сверил Обычную с историческим эталоном с учётом двух
утверждённых правок T6. Пакет подготовлен для MC-I02.

| Файл | SHA-256 |
| --- | --- |
| SHA256SUMS (локальный артефакт: `.local/multi-campaign-review/mc-p05/stage/SHA256SUMS`) | `4baf653c3c4b9395f540781b58263e61040ea98b7ab6695b4c7ecc2088023814` |
| Производный манифест (локальный артефакт: `.local/multi-campaign-review/mc-p05/stage/manifest.json`) | `b8fd02f0bad525f83a9cad620eed7843c488ab686503d9d5a5cd5733f7b37882` |
| [Решение владельца с диагностикой](PACKAGE_DECISION.json) | `e7aa16bd82f05ffec6c7347e7ac3e7c9f68111f5862a9eee49189851ec90858d` |

Staging (локальный артефакт: `.local/multi-campaign-review/mc-p05/stage/`) содержит 35
файлов. `SHA256SUMS` покрывает остальные 34. Производный манифест
закрепляет SHA решения и канонического payload, а также пути и SHA
отчётов. Штатный dry-run вернул `status=dry-run`,
`already_installed=false` и 19 856 слов. Production-данные и assets
совпали с исходным HEAD. Резервная копия не создавалась.

## Входы и привязка

Входной HEAD `77c4064a643f6705b66b775239ce366325cdeeef`.
[Журнал](../../orchestrator/PROGRESS.md) подтверждает `gate=passed`
для [MC-I01](MC-I01.md), [MC-D06](MC-D06.md), [MC-E11](MC-E11.md),
[MC-P01](MC-P01.md), [MC-P02](MC-P02.md) и [MC-P03](MC-P03.md).
MC-I01 завершён вручную. Все записи [BALANCE.sha256](BALANCE.sha256)
совпали с локальными файлами.

| Вход | SHA-256 |
| --- | --- |
| [Канонический payload MC-I01](rights-v3/payload_manifest.json) | `60fc89f8d67acaf8d61c493a641ce0c0bbce88e0e9604d114099a563ef51c992` |
| Исходное решение владельца из MC-I01 | `9943a182ce524aa6e1a14c863c442aa0a0ad4d1cac2e29147afbf70a61830c3f` |
| [Контракт прав](PACKAGE_RIGHTS.json) | `caf04486ba7f96a1a3ba6c3375fadd07447892b03d6cc2621b7a56d0d9523d14` |
| Проекция authoring/index | `cc25d1e2318274adeb4e295b163fd9364aec5afc3564883d76bce1ed3ce26234` |
| [Решение по словарю](LEX_DECISION_V3.json) | `41b85c70cecc3948c5f2a948bfd6bb75bb60ed685b3d9c19deeee62d76f6c95e` |
| Локальный дамп Kaikki | `98bebfb8013064d23bc6f0981b64cd097f64e098c9e434ebb97684c9606cc2da` |
| [Сводка MC-I01 по preview](rights-v3/quality-decision-input.json) | `781017b2268cd0776475a098d85204ebc2ad729d4e8b5bd4a44a2259177a1cf6` |

`approved_assets` и `owner_inputs` сверили канонические байты,
словарный манифест, authoring/index, акты владельца и ручной аудит
22/64/57 текстов. Воспроизведены ресурсы T4 из утверждённых текстов
и метаданные `rights_<id>.json` по MC-P01. Ресурсы содержат 4/17/14
загадок, все 35 совпали побайтово с MC-D06. Словарь, source rows,
узнаваемость, golden search и legacy levels совпали с MC-D01.
Проверены точные прибавления и исключения из решения MC-C05.
В словаре 19 856 слов, включая 29 утверждённых двухбуквенных
существительных. SHA локального дампа совпал.

Первоначальная опись `evidence.sha256` закрепила 33 файла staging,
исходный `PACKAGE_DECISION.json` и `PACKAGE_RIGHTS.json`. Её SHA-256 —
`3f5f5c47e318885f059b8036a028071be992cfc0da1fc935fb81e3ccb6cfbd23`.
После записи решения проверка полного пакета использует `SHA256SUMS`.
Каждый строгий отчёт содержит SHA payload и прав. Строгий отчёт
качества включает свой отчёт валидации.
Первоначальная опись (локальный артефакт: `.local/multi-campaign-review/mc-p05/evidence.sha256`)

## Строгие прогоны

На Java `21.0.13+9-LTS` строгая валидация всех трёх профилей
выдала `installed-runtime`, `valid`, `jvm_checked=true`.
Пустые списки недостижимостей, отклонений жёстких порогов и
расхождений Python/JVM. JVM прошла все уровни и достигла финала
по совместным свидетелям.

| Профиль | Уровни | Звёзды JVM | SHA-256 строгой валидации |
| --- | ---: | ---: | --- |
| `short10-all-stars-v1` | 10 | 28/28 | `f22f4d6530698744178cc53ee59c65bc5c02200d9ba2959a5346decfea062c54` |
| `normal15-all-stars-v1` | 15 | 52/52 | `8126bfc20af6c614b5a7d2462cb0c768147c2b13c62115117904d3a77aa66264` |
| `long20-all-stars-v1` | 20 | 61/61 | `6c4800df66bd87618b7bd55811684369c6a5b1353531a6bd021b394199ccd1fa` |

На всех 45 уровнях совпали с MC-I01 гистограммы, P(R), P(M),
P(NO_HINTS), интервалы Уилсона, средние счётчики действий и отклонения.
С MC-D06 совпали словарь, узнаваемость, T4, FrequencyWords, пороги,
конфигурация, калибровка, seed `20261111` и 500 прогонов на уровень.
Различия метрик ограничены утверждёнными правками T6 на уровнях
Короткой 6 и 10, Обычной 10 и 14, Длинной 5, 9, 11, 15, 19 и 20.
Новое относительно MC-D06 отклонение на Длинной 9 уже присутствовало
в preview MC-I01. Оценка P(R=M) изменилась с 92,6% до 86,2%
при пороге 90,8621%.
Сравнение всех уровней (локальный артефакт: `.local/multi-campaign-review/mc-p05/metric-comparison.tsv`)

5 декабря 2026 года владелец рассмотрел таблицу с тремя SHA-256 и
точными списками уровней и ответил «Принимаю риск по всем трём строгим
отчётам». В `quality_diagnostics` записано решение
`accept-probability-deviation` по каждой строке. Все три отчёта сохранены
побайтово с `mode=approved-runtime`, `status=out_of_bounds` и
`installable=false`. [Машиночитаемое решение](PACKAGE_DECISION.json)

| ID | Точные номера уровней | SHA-256 строгого отчёта качества |
| --- | --- | --- |
| `short10` | 1, 2, 5, 10 | `7e00875aba3f0888675abedad9f52ac1b2b3828e0dd987781e6d393d8d78fc00` |
| `normal15` | 5, 9, 10, 11, 12, 13, 14, 15 | `e2b54777b8e2d604cfb9f05eb517c25a11d0f6b22666b95725781a4a462367d7` |
| `long20` | 1, 3, 4, 5, 9, 11, 13, 15, 20 | `75c0838adca6a58862add4441914fc9d519cc8ecf410941b94609c941c310636` |

Первый вызов `verify_protected_normal` отклонил утверждённую Обычную
из-за исторического эталона. Теперь проверка применяет к копии эталона
точные изменения MC-I01. На уровне 10 «кит», «кот», «рак» и «ротан»
исключаются из T6 и целей подсказок. На уровне 14 «артистка» исключается
из T6 и целей подсказок, а «баритон» добавляется в T6. После этого
проверяются вся кампания, включая бюджеты, загадки T4 и SHA legacy levels.
Регрессионный тест воспроизвёл прежний отказ и подтвердил приём согласованных
правок и отклонение изменений бюджета, T6, исключений, T4 и legacy levels.
[Решение MC-I01 и полный редакционный diff](MC-I01.md) ·
[Проверка эталона](../../tools/multi_campaign_package.py)

## Команды и результаты

Команды выполнялись из корня проекта. `R=.local/multi-campaign-review/mc-p05`.

| Команда | Фактический результат |
| --- | --- |
| `sha256sum --quiet --strict -c docs/multi_campaign/BALANCE.sha256` | Код 0. Все входы и выходы MC-D06 совпали. |
| `PYTHONPATH=. python3 "$R/prepare.py"` | Код 0. Проверены три профиля, утверждённый payload, права и исходный каталог production. Сгенерированы три ресурса T4 и три файла прав. |
| `bash "$R/run-strict.sh"` | Каждый из трёх вызовов `rebalance_campaign.py` завершился кодом 2 по вероятностным порогам после успешной строгой валидации и JVM-симуляции. |
| `PYTHONPATH=. python3 "$R/verify.py"` | Код 0 в исходном прогоне. Сверены все метрики, свидетели, режимы, SHA и инвентарь staging. `verify_reports` подтвердил требование отдельного решения, `verify_protected_normal` выявил конфликт эталона. |
| `PYTHONPATH=. python3 "$R/verify-dictionary.py"` | Код 0. Словарь соответствует точному редакционному решению. Копия payload с одним добавленным пробелом отклонена по SHA. |
| `python3 tools/install_short15_package.py --package "$R/stage" --out data --backup "$R/backup" --owned-hints-contract docs/multi_campaign/PACKAGE_RIGHTS.json --dry-run` | Код 0 после записи решения, сборки и исправления эталона. До сборки команда завершалась кодом 2 из-за отсутствия `manifest.json`. |
| `sha256sum --quiet --strict -c "$R/evidence.sha256"` | Код 0 до записи решения. Суммы 33 файлов staging, исходного решения и прав совпали. |
| `(cd "$R/stage" && sha256sum --quiet --strict -c SHA256SUMS)` | Код 0. Все 34 суммы финального пакета совпали. |
| `python3 -m unittest tools.tests.test_multi_campaign_package` | 10 тестов прошли. |
| `bash ./gradlew :core:test :app:assembleDebug --console=plain` | `BUILD SUCCESSFUL` на действующих данных. Gradle проверил лицензии и синхронизировал assets. |

После записи решения `owner_inputs(..., production=True)` проверила
утверждённые входы, `derived_manifest` проверила все строгие отчёты
и построила манифест. Контрольные суммы сформированы для точного
набора `package_files()`. В изолированной копии `verify(..., production=True)`
отклонила лишний файл, замену строгого отчёта предварительным и
изменение одного байта строгого отчёта как со старыми, так и с
пересчитанными суммами `SHA256SUMS`.

Команда строгого прогона, выполненная для `id=short10 normal15 long20`:

```bash
python3 tools/rebalance_campaign.py --approved-package "$R/stage" \
  --profile "$id-all-stars-v1" \
  --owned-hints-contract docs/multi_campaign/PACKAGE_RIGHTS.json \
  --frequency-list .local/frequency/frequencywords-2018-ru/ru_full.txt \
  --runtime-targets "$R/stage/targets_$id.json" \
  --category-words "$R/stage/categories_$id.json" \
  --output "$R/$id"
```

Скрипты и логи staging (локальный артефакт: `.local/multi-campaign-review/mc-p05/`)

Оркестратор фиксирует результаты gate в журнале. Установка относится
к MC-I02, проверка установленной сборки на устройстве относится к MC-I05.

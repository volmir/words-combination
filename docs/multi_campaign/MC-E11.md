# MC-E11. Достижимость, свидетель-наборы и симуляция

## Входы и контракт

Входной HEAD `f557a9a51a2b68918a0250b94d6e5983778b66e1`.
Журнал подтверждает `gate=passed` для MC-E10. Входы сверены с
отчётом MC-E10. [Журнал](../../orchestrator/PROGRESS.md)

| Вход | SHA-256 |
|---|---|
| [Отчёт MC-E10](MC-E10.md) | `e8cf24cfeab6ff0af75dbb0642bfd41683273a8a96b502223aa0832e9059018f` |
| [Профили](../../tools/campaign_profiles.json) | `d9cda1106a0549168b42976169cfe0be5cf736e109c9f9001468a50a5726eedf` |
| [Тестовые векторы](../../tools/campaign_explicit_vectors.json) | `2753aa94f6d66bcc70f10254e644c98df06dd5b799ebda50e717601581a2405e` |
| [Решение MC-A04](MECHANICS_DECISION.json) | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |

- Python пересчитывает допустимые ответы, пороги, покрытие и знакомый
  резерв. T9 считает разные начальные буквы в каждом из этих пулов. Kotlin
  сверяет пулы и зачёт каждого префикса общего маршрута, вводит ответы через
  `TaskRules.submit`, проверяет открытие уровней, финал, все звёзды и
  `NO_HINTS`. Для уровня берётся объединение свидетелей всех заданий.
  Нижняя граница — наибольший порог одного задания, так как один ответ
  вносит не более одной единицы в каждое задание. Верхняя — длина
  проверенного маршрута. Поле `exact` заполняется при равенстве границ.
  [Python-проверка](../../tools/validate_campaign.py) ·
  [JVM-аудит](../../core/src/test/kotlin/com/example/sostavslova/core/CampaignDatasetAudit.kt)
- JVM-симуляция использует явный запас уровня, текущий выбор целей и
  лестницу из `HintRules`. Первая буква T4 бесплатна. Модель отдельно
  пробует разгадать открытую загадку, с одной попыткой на цель.
  Двухбуквенный ввод может занять попытку, звёзды, цели подсказок,
  начисление запаса и долевые достижения опираются на отдельные пороги.
  В пределах прогона накапливаются находки, показанные цели и покупки.
  Прогоны независимы для каждого уровня. Seed смешивается с номером уровня
  и индексом прогона, потоки случайности знания и действий разделены.
  [Симулятор](../../core/src/test/kotlin/com/example/sostavslova/core/RuntimeCampaignSimulation.kt) ·
  [Регрессии](../../core/src/test/kotlin/com/example/sostavslova/core/RuntimeCampaignSimulationTest.kt)
- Python-модель со старым запасом по этапам и ступенями THEME, DEFINITION
  и LENGTH сохранена для исторических проверок. Её отчёт имеет
  `mode=legacy-diagnostic`, `production_evidence=false` и
  `installable=false`. Исторический генератор сохраняет прежний статус
  выхода и рабочую копию для своего конвейера. Установщик отвергает
  отчёты preview и исторической симуляции.
  [GEN-05](../../tools/rebalance_campaign.py) · [Установщик](../../tools/install_short15_package.py)

## MC-D06. Предварительная проверка

Для каждой кампании запустить команду с её профилем, JSON из редакционной
сборки, каноническим T4-ресурсом и категориями из staging. Словарь,
узнаваемость и локальный FrequencyWords общие для всех трёх запусков.
`--category-words` требуется для T6. Для кампании без T4 подаётся
канонический ресурс с пустым `riddles`. Поле `license` соответствует
схеме ресурса, подтверждение прав проверяется на строгом этапе.

```bash
python3 tools/rebalance_campaign.py \
  --candidate-preview "$candidate" --profile short10-all-stars-v1 \
  --words "$words" --familiarity "$familiarity" --frequency-list "$frequency" \
  --riddles "$riddles" --category-words "$categories" \
  --output build/multi-campaign-review/short10/preview
```

Для явных профилей модель использует частоту словарной формы из того же
локального FrequencyWords. Кривая и средняя вероятность калибровки (0,45)
сохранены. Калибровочный пул состоит из слов 3+ с оценками узнаваемости
2–3 и наблюдаемой частотой, с учётом исключений целей словаря. Так
редакционный режим использует словарь и частотный список MC-D01; старый
запуск GEN-05 по-прежнему читает свой GEN-01 cache.

`validation_report.json` содержит SHA входов, результаты Python и
JVM, свидетель, его границы и зачёт каждого префикса в порядке задач.
`witnesses.json` — массив BAL-05 с полями `number`, `source`, `words`.
`simulation_report.json` и `CAMPAIGN_REPORT.md` содержат гистограммы
звёзд, P(R), P(M), P(NO_HINTS) в JSON, интервалы Уилсона и средние
счётчики действий. При R=M вероятности P(R) и P(M) совпадают.
[Образец BAL-05](../dictionary_campaign_review/bal-05-witnesses.json)

Опциональный `--runtime-targets` принимает JSON-массив строк
`{"level": 1, "required_min": 0.9}` в порядке уровней профиля, со всеми
номерами и порогами от 0 до 1. Число приведено как пример формата.
С целями симуляция сообщает `balanced` или `out_of_bounds`, без них
выдаёт измерения со статусом `measured`. Код 0 и `runtime_valid=true`
в preview подтверждают проверку игрового контракта и запуск симуляции.
Ошибки игровых проверок дают код 2. Оба JSON-отчёта имеют
`mode=candidate-preview` и `installable=false` при любом результате.

## MC-P05. Строгий повтор после MC-I01

Вызвать для каждой кампании на нормализованном представлении staging,
которое содержит её `campaign.json`, `owned_riddles.json`, общий
`words.txt`, `word_familiarity.txt` и `manifest.json` с блоками этого
профиля. Контракт прав связывает точные SHA кампании, авторского файла,
словарного индекса, акта владельца и ручного аудита. Требуются тот же
частотный файл, категории, конфиг и seeds, что в предварительной проверке,
и зафиксированный набор вероятностных порогов.

```bash
python3 tools/rebalance_campaign.py \
  --approved-package "$staged_campaign" --profile short10-all-stars-v1 \
  --owned-hints-contract "$approved_rights" --frequency-list "$frequency" \
  --category-words "$categories" --runtime-targets "$approved_targets" \
  --output build/multi-campaign-review/short10/strict
```

Верификатор прав с точными привязками запускается перед JVM. Отчёт
`installed-runtime` фиксирует SHA контракта, контента и манифеста.
`approved-runtime` повторяет симуляцию, фиксирует SHA частотного файла,
настроек, порогов и исходников вычислений. При прохождении порогов он
сохраняет точную копию JSON и `quality_report.json` с хэшем отчёта
симуляции. Вероятностное отклонение даёт `out_of_bounds`, код 2 и
`installable=false`. Отдельное решение владельца для конкретного
отклонения и сборка общего пакета относятся к MC-P05.
[Проверка прав](../../tools/build_owned_hints.py)

## Проверки и статус

Проверены синтетические сценарии T5/T8/T9, повтор начальной буквы,
двухбуквенный ввод, смена купленной цели, явный запас, бесплатная буква
T4, отказ при изменённом акте владельца и отклонение preview установщиком.

| Проверка | Результат |
|---|---|
| `python3 -m unittest discover tools/tests` | PASS, 651 тест |
| `bash gradlew --offline :core:test --console=plain` | PASS, 324 теста |
| `python3 tools/check_docs.py`, проверка чисел SPEC, `git diff --check` | PASS |
| `validate_campaign.py --installed-data` на `data/`, `build_owned_hints.py --check --data data` | PASS, строгие права, 17 текстов, 15 уровней и финал 52/52 |
| `validate_campaign.py --candidate-preview` | PASS, 20/20 JVM; повтор без обязательной загадки отклонён, старый свидетель удалён |
| Два одинаковых `rebalance_campaign.py --candidate-preview` на синтетическом short10 | PASS, по 500 прогонов на уровень; validation, simulation и witnesses совпали побайтово |
| `rebalance_campaign.py --candidate-preview` на трёх синтетических профилях | PASS, 45 уровней по 500 прогонов, свидетели 20/20, 25/25, 30/30 |
| `rebalance_campaign.py --approved-package` на синтетическом short10 с тестовым актом | PASS, 12/12 JVM и 500 прогонов на уровень; повтор с изменённым частотным SHA отклонён, прежняя копия и отчёт качества удалены |
| Восемь SHA-256 `data/` из [базиса](hashes.json), diff к входному HEAD | PASS, данные, assets и файлы оркестратора совпали, HEAD прежний |

Штатный gate выполняет оркестратор. Реальные пакеты новых кампаний,
Android-сборка и инструментальные тесты в MC-E11 не проверялись.

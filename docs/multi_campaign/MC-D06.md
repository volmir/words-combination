# MC-D06. Предварительная проверка трёх кампаний

Входной HEAD `5686db28a1fd49b26d0503f47e7a8716a9343d6b`, MC-D05.
В журнале у MC-D01–D05, MC-E11 и MC-E12 стоит `gate=passed`.
Проверены четыре описи SHA предшественников, восемь файлов MC-D01 v3,
решения MC-A04 и MC-C02 с входными хэшами, словарный слой MC-C05 v3,
частотный список и базис ACH-09. Все три staging-кампании соответствуют
MC-D05. Для Короткой и Обычной совпали исходные байты MC-D02 и MC-D04.
Длинная отличается от MC-D03 только расширением тем на «дал», «соте»,
«топ», уже зафиксированным MC-D05. Сверка production выполнена с ACH-09 и
для шести данных, копии которых присутствуют в assets.
[Журнал](../../orchestrator/PROGRESS.md) · [Базис](BASELINE.md) · [MC-D01](MC-D01.md) · [MC-D02](MC-D02.md) · [MC-D03](MC-D03.md) · [MC-D04](MC-D04.md) · [MC-D05](MC-D05.md) · [MC-E11](MC-E11.md) · [MC-E12](MC-E12.md)

## Доказательства

| Выход | Что содержит |
|---|---|
| [BALANCE.md](BALANCE.md) | Предлагаемые числа, редакционная оценка, 45 уровней, причины для ручной проверки, дельта Обычной и разбор вероятностей |
| [BALANCE_POOLS.md](BALANCE_POOLS.md) | 141 строка заданий с порогами, резервами, реальными ответами и рисками. Пересечения заданий, длины T8, разные начала T9 |
| [balance-witnesses.json](balance-witnesses.json) | Два маршрута на каждый уровень с доказанными границами минимума. Дополнительные маршруты с недобором T8 |
| Validation Короткой (локальный артефакт: `.local/multi-campaign-review/mc-d06/short10/validation_report.json`) · Обычной (локальный артефакт: `.local/multi-campaign-review/mc-d06/normal15/validation_report.json`) · Длинной (локальный артефакт: `.local/multi-campaign-review/mc-d06/long20/validation_report.json`) | Штатные отчёты MC-E11 о совпадении Python и Kotlin с принятыми ответами и прогрессом по префиксам штатного свидетеля |
| Дополнительная JVM-проверка (локальный артефакт: `.local/multi-campaign-review/mc-d06/supplemental-jvm.json`) | 90 маршрутов, 141 проверка `n−1`, 45 проверок `R−1`, 547 удалений по одному слову, 207 двухбуквенных пар, 92 локальных исключения и подсказка по каждому заданию. Девять маршрутов берут все звёзды кроме T8 |
| Отчёт качества (локальный артефакт: `.local/multi-campaign-review/mc-d06/quality_report.json`) · Симуляции Короткой (локальный артефакт: `.local/multi-campaign-review/mc-d06/short10/simulation_report.json`) · Обычной (локальный артефакт: `.local/multi-campaign-review/mc-d06/normal15/simulation_report.json`) · Длинной (локальный артефакт: `.local/multi-campaign-review/mc-d06/long20/simulation_report.json`) | Пороги, интервалы, гистограммы и подсказки. 500 прогонов × 45 уровней, 20 отклонений. Сравнение Обычной на прежнем словаре использует дополнительные 7 500 сессий |
| [Калибровка MC-E12](BALANCE_ACHIEVEMENTS.md) · JSON (локальный артефакт: `.local/multi-campaign-review/mc-d06/achievement-calibration.json`) · Normal diff (локальный артефакт: `.local/multi-campaign-review/mc-d06/normal-diff.json`) | 52/96/114 доступных наград, полный поуровневый расчёт и сравнение Обычной с каноном, старыми пулами и старым словарём |
| [SHA-256](BALANCE.sha256) | Точные входы, исполняемые вспомогательные файлы, validation/quality, маршруты и сопутствующие отчёты |

Юридический preview MC-P01 воспроизвёл прежний отчёт побайтово.
Проверены 47 фиксированных целей T3/T4 и 2 623 решения по T6.
Новых правок порогов, авторских текстов или назначений по результатам
этой задачи не внесено. Все игровые отчёты имеют `installable=false`.
`runtime_valid=true` относится к игровым правилам. `out_of_bounds`
относится к вероятностной модели.

## Воспроизведение

Из корня проекта, с теми же локальными входами и Java 21.

```bash
review=.local/multi-campaign-review
out="$review/mc-d06"
bash "$out/run-preview.sh"
sha256sum --strict -c docs/multi_campaign/BALANCE.sha256
```

Сценарий воспроизведения (локальный артефакт: `.local/multi-campaign-review/mc-d06/run-preview.sh`)
проверяет четыре входные описи и частотный список. Затем он запускает
`rebalance_campaign.py --candidate-preview` через штатный Gradle JVM-аудит
для трёх актуальных профилей и Обычной на прежнем словаре. Далее
выполняются `achievement_calibration.py --staging-campaign` для трёх
кандидатов, `build_owned_hints.py --preview`, расчёт таблиц на Python,
проигрывание расширенных маршрутов на JVM и формирование отчёта
качества. В каждом каталоге лежит точный `runtime-targets.json`.
В воспроизведении совпали SHA всех 22 сравниваемых файлов.
Вспомогательные сценарии находятся в игнорируемом staging.

## Проверки и ограничения

| Проверка | Результат |
|---|---|
| `run-preview.sh` и повторное сравнение SHA | PASS для целостности, паритета, игрового контракта и воспроизводимости. Диагностика модели `out_of_bounds` |
| `bash gradlew --offline :core:test --tests '*HintRulesTest' --tests '*ExplicitCampaignParityTest' --tests '*RuntimeCampaignSimulationTest' --tests '*AchievementRulesTest' --console=plain` | PASS, 64 теста |
| `python3 -m unittest discover tools/tests -p` для `test_achievement_calibration.py`, `test_campaign_simulation.py` и `test_explicit_campaign_profiles.py` | PASS, 15 + 32 + 7 тестов |
| `python3 tools/check_docs.py`, `python3 -m unittest discover tools/tests -p test_spec_campaign_numbers.py`, `git diff --check` | PASS |
| SHA входов/выходов, SHA production, канонический diff Обычной и сравнение с входным HEAD | PASS |

Редакторская оценка была открытой, со знанием ответов. Android,
игра вслепую и оценка реальными игроками в рамках MC-D06 не
проводились. MC-I01 должен связать предлагаемую матрицу и результаты
ручной оценки с точными входами, включая решение по диагностическим
отклонениям. MC-P05 после MC-I01 повторит проверки в строгом режиме
с подтверждёнными правами и теми же входами, порогами и seed.
Штатный gate запускает оркестратор.

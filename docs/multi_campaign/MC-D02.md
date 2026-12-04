# MC-D02. Короткая кампания

## Входы

Входной HEAD `9199a4995bd4ba71c8d180612ef228f25115368a` завершает MC-D01.
Журнал фиксирует успешный gate для MC-C02, MC-C05, MC-E10, MC-E11 и MC-D01.
Прочитаны глобальный контракт, AGENTS.md, концепция и аудит. Проверены
SHA входов трёх решений и всех восьми файлов словаря MC-D01 v3.
Сверены 45 уникальных исходников, включая 15 исходников Обычной и
«комиссар» на L3 Короткой. [Журнал](../../orchestrator/PROGRESS.md) ·
[MC-C02](MC-C02.md) · [MC-D01](MC-D01.md) · [MC-E10](MC-E10.md) ·
[MC-E11](MC-E11.md)

В таблице входов `DICTIONARY_CANDIDATE.md` ошибочно напечатан SHA отчёта
MC-E10. Фактический SHA
`e8cf24cfeab6ff0af75dbb0642bfd41683273a8a96b502223aa0832e9059018f`
совпал с MC-E11 и файлом из входного для MC-D01 коммита `3833cb5`.
Хэши профилей, утверждённых решений и словарных данных совпали.
[Таблица MC-D01](DICTIONARY_CANDIDATE.md) · [Входы MC-E11](MC-E11.md)

## Результат

`campaign_review_import.py --candidate` собрал
`.local/multi-campaign-review/mc-d02/candidate/campaign_short10.json`
из редакционного источника по профилю `short10-all-stars-v1`.
На 10 утверждённых исходниках получились 28 обязательных звёзд и 28
уникальных идентификаторов `short10-lNN-tN`. Состав задач, локальные
исключения, запасы, визуальные группы, тематические списки и причины
выбора порогов зафиксированы в отчёте. [Пулы и воспроизведение](SHORT_CANDIDATE.md) ·
[Источник](short10_editorial.json) · [Темы](short10_categories.json) ·
[Маршруты](short10_witnesses.json) · [SHA-256](SHORT_CANDIDATE.sha256)

## Проверки и границы

| Проверка | Результат |
|---|---|
| Два запуска `campaign_review_import.py --candidate`, `diff -r` | PASS, одинаковые JSON кампании и отчёта импорта |
| `validate_campaign.py --candidate-structure` | PASS, Python и JVM подтвердили 10 уровней и 28/28 |
| `validate_campaign.py --candidate-preview` | PASS, 10 комбинаций R=M, финал 28/28, без расхождений Python/JVM, `installable=false` |
| `:core:auditCampaign` с редакционным набором ответов | PASS, 10 маршрутов без подсказок и совпадение зачёта каждого префикса |
| `achievement_calibration.py --staging-campaign short10` | PASS, только локальный отчёт для 10 уровней и 7 видов наград |
| Отдельная сверка состава и ролей по JSON, `sha256sum --strict -c` | PASS, резерв T5/T8/T9, локальные исключения T3, полные темы, 28 ID, 15 контрольных сумм |
| `python3 tools/check_docs.py`, `git diff --check` | PASS |
| Сверка production-файлов с ACH-09, рабочего дерева с входным HEAD | PASS, `data/`, `legal/`, существующие assets и защищённые пути совпали |

Тексты T4 предварительно представлены только целями. JVM проверял
механику T4 со служебным текстом. Авторские формулировки и повторная
редактура тем относятся к MC-D05, симуляция баланса к MC-D06,
согласование payload и прав к MC-I01. Установки и Android-проверки
в MC-D02 не было. Штатный gate выполняет оркестратор.

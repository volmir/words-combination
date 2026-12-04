# MC-E12. Калибровка достижений по кампаниям

## Входы

Входной HEAD `87cd86765ba0282dc93fff78fe6e859c366ff4e5` соответствует MC-E11.
В журнале у MC-A04, MC-E03, MC-E10 и MC-E11 записан `gate=passed`.
Хэши решения владельца, связанных с ним входов, профилей и векторов
совпали с зафиксированными значениями. Правила сверены с
`AchievementRules.admissibleWords`, `admissibleFound`, `shareThreshold`,
`nextShareGoal` и `levelAvailability`.
[Журнал](../../orchestrator/PROGRESS.md) · [MC-A04](MC-A04.md) ·
[MC-E03](MC-E03.md) · [MC-E10](MC-E10.md) · [MC-E11](MC-E11.md)

| Вход | SHA-256 |
|---|---|
| [Решение владельца](MECHANICS_DECISION.json) | `c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a` |
| [Профили MC-E10](../../tools/campaign_profiles.json) | `d9cda1106a0549168b42976169cfe0be5cf736e109c9f9001468a50a5726eedf` |
| [Базис Обычной](normal-baseline.json) | `46f0b84d010e910e0ad728cc3f81e4350bf0417a51f478d0482e0cdf8524c7a5` |
| [Действующий манифест](../../data/manifest.json) | `1c1e573b10063438eea18c2c6532ff9bfa542bb174da6d7c3d99b28522170b94` |

## Расчёт

- Общий пул начинается с двух букв, долевой пул с трёх. Числитель
  считается по уникальным нормализованным находкам из того же пула 3+,
  который определяет знаменатель. Пороги 1/8, 1/5, 1/3 округляются вверх.
  При пустом пуле пороги и ближайшая цель отсутствуют. На достигнутом
  пороге `next_share_goal` ждёт сохранения награды перед переходом к следующей.
- Показаны семь активных видов. Для длинных наград отдельно указаны
  границы доступности и выдачи. «Без подсказок» доступно при непустом
  пуле 3+. Выдача требует прохождения без платных подсказок и допускает
  бесплатную первую букву T4. Расчёт оценивает доступность по словарю,
  а прохождение и экономику подтверждают проверки MC-E11.
- Markdown и JSON содержат SHA-256 точных байтов расчётных входов,
  отдельные секции кампаний и поуровневые показатели. Секция Обычной
  показывает изменения пулов 2+/3+, длинных кандидатов, долевых порогов
  и доступных наград относительно замороженного базиса ACH-09. В базисе
  пулы 2+ и 3+ совпадают. Для сравнения требуется исходный порядок слов.
  [Инструмент](../../tools/achievement_calibration.py) ·
  [Тесты](../../tools/tests/test_achievement_calibration.py)

## Запуск до установки и при установке

**MC-D06.** Передать общий словарь, узнаваемость и сформированные кандидаты.
Для одного кандидата достаточно одной опции `--staging-campaign ID PATH`.
При наличии кандидата Обычной использовать ключ `normal15`, чтобы получить
сравнение с базисом. Приведённые пути кандидатов условны.

```bash
review=.local/multi-campaign-review
python3 tools/achievement_calibration.py \
  --words "$review/words.txt" --familiarity "$review/word_familiarity.txt" \
  --staging-campaign short10 "$review/short10/campaign.candidate.json" \
  --staging-campaign normal15 "$review/normal15/campaign.candidate.json" \
  --staging-campaign long20 "$review/long20/campaign.candidate.json" \
  --write "$review/achievement-calibration.md" \
  --json "$review/achievement-calibration.json"
```

Для staging с готовым манифестом подходит `--manifest "$review/manifest.json"`.
Инструмент читает `manifest.campaigns` в заданном порядке. Дескриптор
содержит `id`, `profile`, `title_key`, `levels`, `max_stars` и
`campaign: {path, sha256}`. Проверяются известность профиля, счётчики,
уникальность ключей и путей, SHA кампаний и общих файлов. Имена кампаний
разрешаются относительно каталога манифеста. Метаданные загадок и
доказательств проверяет упаковочный конвейер. В обоих вариантах
staging маркируется `installable=false`, а запись в действующий отчёт
отклоняется.

**MC-I02.** Сразу после транзакционной установки выполнить команду ниже.
Каталог из `data/manifest.json` автоматически включает многокампанийный
отчёт. До установки тот же вызов воспроизводит исторический отчёт ACH-01.
**MC-I03** повторяет расчёт в отдельный файл, сверяет входные SHA и
сравнивает результат с отчётом, полученным при MC-I02.

```bash
python3 tools/achievement_calibration.py --write docs/ACHIEVEMENT_CALIBRATION.md
```

## Проверки

| Проверка | Результат |
|---|---|
| `python3 -m unittest discover tools/tests -p test_achievement_calibration.py` | 15 тестов прошли. Проверены исторические случаи, отдельные пулы, пустые цели, округление, границы длинных наград, дескрипторы, хэши и сравнение Обычной. |
| `python3 -m unittest discover tools/tests` | 657 тестов прошли. |
| `bash gradlew :core:test --tests '*AchievementRulesTest' --tests '*WordLengthRulesTest' --tests '*Short15ProductionCampaignTest' --console=plain` и `bash gradlew :core:test --console=plain` | Обе команды прошли. Во всём наборе ядра 324 теста. |
| Запуск CLI с текущими входами | Исторический Markdown совпал побайтово, JSON структурно совпал с входным HEAD. В режиме staging Обычная дала 15 уровней, 52 звезды, по 4 630 слов в суммах пулов 2+ и 3+, 96 доступных наград. Все поуровневые изменения к базису нулевые. |
| `python3 tools/check_docs.py`, проверка чисел SPEC и `git diff --check` | Прошли. |

Действующий отчёт, `data/`, контентные assets и защищённые пути
сохранили исходные байты. Каталог проверен на синтетических данных.
Калибровка будущих кандидатов относится к MC-D06. Штатный gate
выполняет оркестратор.

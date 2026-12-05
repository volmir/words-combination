# Калибровка достижений по кампаниям

Статус — **staging**, `installable=false`.

Ввод и общая статистика используют пул 2+. Обе стороны доли используют уникальные допустимые слова 3+. Порог округляется вверх, у пустого пула цели нет.
«Без подсказок» доступно при непустом пуле 3+. Для выдачи требуется пройти уровень без платных подсказок. Бесплатная первая буква T4 разрешена.
Узнаваемость 2–3 используется для диагностики. Восклицательный знак у доли отмечает порог выше знакомого пула.

| Длинная награда | Длина | Кандидатов для доступности | Находок для выдачи |
|---|---:|---:|---:|
| LONG_WORD | 7+ | 1 | 1 |
| LONG_WORD_MASTER | 7+ | 6 | 3 |
| GIANT | 9+ | 2 | 1 |

## Общие входы

- `.local/multi-campaign-review/mc-d05/draft/candidate/words.txt` — `af09f66a2022cd4731779bbde57de26d766e3c9f5d932c8dd30284c6f06fd5f7`
- `.local/multi-campaign-review/mc-d05/draft/candidate/word_familiarity.txt` — `e29adb131c6d8bde0696badc2fd1e55b8bfd0e1ea3a89479c1fcc5b6af85b501`

## short10

`.local/multi-campaign-review/mc-d05/draft/candidate/campaign_short10.json` — `90df2ff6128feceb400903afa4a1b7eaf26f9fa0e07ca76fb4de14e453921a84`

Уровней **10**, звёзд R/M **28/28**, доступных наград **52**.

| L | Слово | R/M | 2+ | 3+ | 4+ | Знакомых 2+/3+ | 7+ (знакомых) | 9+ (знакомых) | 1/8 | 1/5 | 1/3 | Первая цель | Доступно |
|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|---|
| 1 | грузовик | 1/1 | 29 | 28 | 15 | 14/13 | 0 (0) | 0 (0) | 4 (30.8%) | 6 (46.2%) | 10 (76.9%) | EXPERT (4) | 4 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER |
| 2 | доброволец | 2/2 | 44 | 42 | 28 | 24/22 | 0 (0) | 0 (0) | 6 (27.3%) | 9 (40.9%) | 14 (63.6%) | EXPERT (6) | 4 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER |
| 3 | комиссар | 2/2 | 83 | 78 | 58 | 35/31 | 0 (0) | 0 (0) | 10 (32.3%) | 16 (51.6%) | 26 (83.9%) | EXPERT (10) | 4 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER |
| 4 | фантастика | 3/3 | 86 | 83 | 63 | 23/21 | 7 (1) | 0 (0) | 11 (52.4%) | 17 (81.0%) | 28 (133.3%!) | EXPERT (11) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 5 | заголовок | 2/2 | 44 | 43 | 26 | 18/17 | 2 (1) | 0 (0) | 6 (35.3%) | 9 (52.9%) | 15 (88.2%) | EXPERT (6) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 6 | комплимент | 3/3 | 108 | 105 | 69 | 53/50 | 3 (0) | 0 (0) | 14 (28.0%) | 21 (42.0%) | 35 (70.0%) | EXPERT (14) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 7 | фотоаппарат | 3/3 | 60 | 56 | 41 | 25/24 | 1 (1) | 0 (0) | 7 (29.2%) | 12 (50.0%) | 19 (79.2%) | EXPERT (7) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 8 | спокойствие | 4/4 | 118 | 117 | 86 | 52/51 | 3 (1) | 0 (0) | 15 (29.4%) | 24 (47.1%) | 39 (76.5%) | EXPERT (15) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 9 | альтернатива | 4/4 | 138 | 135 | 114 | 41/39 | 13 (3) | 2 (0) | 17 (43.6%) | 27 (69.2%) | 45 (115.4%!) | EXPERT (17) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 10 | библиотекарь | 4/4 | 211 | 208 | 163 | 81/79 | 10 (3) | 2 (1) | 26 (32.9%) | 42 (53.2%) | 70 (88.6%) | EXPERT (26) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |

Доступные длинные цели с нехваткой знакомых кандидатов — L4 LONG_WORD_MASTER (1/3), L6 LONG_WORD (0/1), L9 GIANT (0/1).

## normal15

`.local/multi-campaign-review/mc-d05/draft/candidate/campaign.json` — `4b3dc963adb58a507fb9fc64a4c120d5a9e6da356824dec96c0c383473a907f5`

Уровней **15**, звёзд R/M **52/52**, доступных наград **96**.

| L | Слово | R/M | 2+ | 3+ | 4+ | Знакомых 2+/3+ | 7+ (знакомых) | 9+ (знакомых) | 1/8 | 1/5 | 1/3 | Первая цель | Доступно |
|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|---|
| 1 | чемпионство | 1/1 | 104 | 101 | 70 | 43/40 | 4 (2) | 0 (0) | 13 (32.5%) | 21 (52.5%) | 34 (85.0%) | EXPERT (13) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 2 | вегетарианец | 2/2 | 112 | 110 | 96 | 37/36 | 12 (3) | 0 (0) | 14 (38.9%) | 22 (61.1%) | 37 (102.8%!) | EXPERT (14) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 3 | аккумулятор | 2/2 | 130 | 123 | 84 | 61/58 | 3 (0) | 0 (0) | 16 (27.6%) | 25 (43.1%) | 41 (70.7%) | EXPERT (16) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 4 | благословение | 2/2 | 173 | 169 | 128 | 71/67 | 14 (0) | 4 (0) | 22 (32.8%) | 34 (50.7%) | 57 (85.1%) | EXPERT (22) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 5 | благоразумие | 3/3 | 242 | 235 | 180 | 87/81 | 11 (0) | 0 (0) | 30 (37.0%) | 47 (58.0%) | 79 (97.5%) | EXPERT (30) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 6 | безрассудство | 3/3 | 228 | 221 | 170 | 99/94 | 10 (7) | 0 (0) | 28 (29.8%) | 45 (47.9%) | 74 (78.7%) | EXPERT (28) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 7 | журналистика | 3/3 | 272 | 265 | 217 | 104/99 | 25 (10) | 2 (2) | 34 (34.3%) | 53 (53.5%) | 89 (89.9%) | EXPERT (34) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 8 | поздравление | 3/3 | 302 | 296 | 244 | 141/136 | 41 (8) | 5 (1) | 37 (27.2%) | 60 (44.1%) | 99 (72.8%) | EXPERT (37) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 9 | благодарность | 4/4 | 324 | 319 | 261 | 138/134 | 30 (10) | 2 (1) | 40 (29.9%) | 64 (47.8%) | 107 (79.9%) | EXPERT (40) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 10 | пуэрториканец | 4/4 | 383 | 380 | 326 | 142/140 | 34 (9) | 1 (0) | 48 (34.3%) | 76 (54.3%) | 127 (90.7%) | EXPERT (48) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 11 | подстрекатель | 5/5 | 479 | 473 | 417 | 194/189 | 70 (16) | 4 (1) | 60 (31.7%) | 95 (50.3%) | 158 (83.6%) | EXPERT (60) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 12 | проблематика | 5/5 | 477 | 471 | 396 | 187/182 | 37 (8) | 1 (0) | 59 (32.4%) | 95 (52.2%) | 157 (86.3%) | EXPERT (59) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 13 | складирование | 5/5 | 476 | 469 | 399 | 172/166 | 65 (15) | 4 (0) | 59 (35.5%) | 94 (56.6%) | 157 (94.6%) | EXPERT (59) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 14 | контрабандист | 5/5 | 464 | 459 | 390 | 158/154 | 76 (17) | 4 (0) | 58 (37.7%) | 92 (59.7%) | 153 (99.4%) | EXPERT (58) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 15 | документалист | 5/5 | 588 | 578 | 495 | 211/202 | 77 (18) | 10 (1) | 73 (36.1%) | 116 (57.4%) | 193 (95.5%) | EXPERT (73) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |

Доступные длинные цели с нехваткой знакомых кандидатов — L3 LONG_WORD (0/1), L4 LONG_WORD (0/1), L4 LONG_WORD_MASTER (0/3), L4 GIANT (0/1), L5 LONG_WORD (0/1), L5 LONG_WORD_MASTER (0/3), L13 GIANT (0/1), L14 GIANT (0/1).

## long20

`.local/multi-campaign-review/mc-d05/draft/candidate/campaign_long20.json` — `814345e065f19d0928b81eb5a563be14c7fecf51d0a4a0d57ca23904926356fa`

Уровней **20**, звёзд R/M **61/61**, доступных наград **114**.

| L | Слово | R/M | 2+ | 3+ | 4+ | Знакомых 2+/3+ | 7+ (знакомых) | 9+ (знакомых) | 1/8 | 1/5 | 1/3 | Первая цель | Доступно |
|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|---|
| 1 | компания | 1/1 | 57 | 53 | 37 | 25/22 | 0 (0) | 0 (0) | 7 (31.8%) | 11 (50.0%) | 18 (81.8%) | EXPERT (7) | 4 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER |
| 2 | переводчик | 2/2 | 82 | 80 | 56 | 42/40 | 6 (2) | 1 (0) | 10 (25.0%) | 16 (40.0%) | 27 (67.5%) | EXPERT (10) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 3 | автомобиль | 2/2 | 77 | 74 | 51 | 28/25 | 1 (1) | 0 (0) | 10 (40.0%) | 15 (60.0%) | 25 (100.0%) | EXPERT (10) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 4 | исследование | 3/3 | 142 | 137 | 103 | 67/62 | 20 (8) | 4 (0) | 18 (29.0%) | 28 (45.2%) | 46 (74.2%) | EXPERT (18) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 5 | реальность | 3/3 | 122 | 119 | 97 | 59/57 | 5 (2) | 1 (0) | 15 (26.3%) | 24 (42.1%) | 40 (70.2%) | EXPERT (15) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 6 | принцесса | 2/2 | 67 | 62 | 46 | 28/24 | 3 (0) | 0 (0) | 8 (33.3%) | 13 (54.2%) | 21 (87.5%) | EXPERT (8) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 7 | демократия | 3/3 | 182 | 173 | 135 | 93/87 | 12 (2) | 0 (0) | 22 (25.3%) | 35 (40.2%) | 58 (66.7%) | EXPERT (22) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 8 | фестиваль | 3/3 | 73 | 69 | 47 | 28/25 | 0 (0) | 0 (0) | 9 (36.0%) | 14 (56.0%) | 23 (92.0%) | EXPERT (9) | 4 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER |
| 9 | инспектор | 4/4 | 178 | 176 | 140 | 74/72 | 7 (2) | 0 (0) | 22 (30.6%) | 36 (50.0%) | 59 (81.9%) | EXPERT (22) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 10 | университет | 2/2 | 66 | 62 | 48 | 24/21 | 4 (3) | 0 (0) | 8 (38.1%) | 13 (61.9%) | 21 (100.0%) | EXPERT (8) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 11 | аплодисменты | 4/4 | 342 | 334 | 266 | 145/137 | 28 (6) | 1 (0) | 42 (30.7%) | 67 (48.9%) | 112 (81.8%) | EXPERT (42) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 12 | чертовщина | 2/2 | 102 | 99 | 72 | 46/44 | 6 (3) | 0 (0) | 13 (29.5%) | 20 (45.5%) | 33 (75.0%) | EXPERT (13) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 13 | представление | 4/4 | 330 | 323 | 270 | 119/113 | 51 (12) | 8 (1) | 41 (36.3%) | 65 (57.5%) | 108 (95.6%) | EXPERT (41) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 14 | инопланетянин | 3/3 | 108 | 104 | 78 | 50/47 | 11 (3) | 1 (0) | 13 (27.7%) | 21 (44.7%) | 35 (74.5%) | EXPERT (13) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 15 | правительство | 5/5 | 385 | 379 | 327 | 149/144 | 47 (10) | 8 (1) | 48 (33.3%) | 76 (52.8%) | 127 (88.2%) | EXPERT (48) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 16 | криминалист | 3/3 | 150 | 145 | 110 | 59/55 | 7 (2) | 0 (0) | 19 (34.5%) | 29 (52.7%) | 49 (89.1%) | EXPERT (19) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 17 | переключатель | 4/4 | 128 | 124 | 96 | 44/41 | 5 (1) | 0 (0) | 16 (39.0%) | 25 (61.0%) | 42 (102.4%!) | EXPERT (16) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 18 | синхронизация | 2/2 | 80 | 76 | 52 | 24/22 | 3 (0) | 1 (0) | 10 (45.5%) | 16 (72.7%) | 26 (118.2%!) | EXPERT (10) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 19 | родственница | 4/4 | 265 | 259 | 219 | 109/104 | 24 (5) | 3 (1) | 33 (31.7%) | 52 (50.0%) | 87 (83.7%) | EXPERT (33) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 20 | профессионал | 5/5 | 212 | 204 | 164 | 90/85 | 9 (5) | 0 (0) | 26 (30.6%) | 41 (48.2%) | 68 (80.0%) | EXPERT (26) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |

Доступные длинные цели с нехваткой знакомых кандидатов — L2 LONG_WORD_MASTER (2/3), L4 GIANT (0/1), L6 LONG_WORD (0/1), L7 LONG_WORD_MASTER (2/3), L9 LONG_WORD_MASTER (2/3), L16 LONG_WORD_MASTER (2/3), L18 LONG_WORD (0/1).

## Изменения Обычной относительно базиса ACH-09

`docs/multi_campaign/normal-baseline.json` — `46f0b84d010e910e0ad728cc3f81e4350bf0417a51f478d0482e0cdf8524c7a5`

| L | Слово | Δ 2+ | Δ 3+ | Δ 7+ | Δ 9+ | 1/8 | 1/5 | 1/3 | Δ наград | Изменения доступности |
|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---|
| 1 | чемпионство | +5 | +2 | +1 | +0 | 13 → 13 | 20 → 21 | 33 → 34 | +0 | — |
| 2 | вегетарианец | +2 | +0 | +0 | +0 | 14 → 14 | 22 → 22 | 37 → 37 | +0 | — |
| 3 | аккумулятор | +7 | +0 | +0 | +0 | 16 → 16 | 25 → 25 | 41 → 41 | +0 | — |
| 4 | благословение | +4 | +0 | +0 | +0 | 22 → 22 | 34 → 34 | 57 → 57 | +0 | — |
| 5 | благоразумие | +8 | +1 | +0 | +0 | 30 → 30 | 47 → 47 | 78 → 79 | +0 | — |
| 6 | безрассудство | +8 | +1 | +0 | +0 | 28 → 28 | 44 → 45 | 74 → 74 | +0 | — |
| 7 | журналистика | +8 | +1 | +0 | +0 | 33 → 34 | 53 → 53 | 88 → 89 | +0 | — |
| 8 | поздравление | +10 | +4 | +0 | +0 | 37 → 37 | 59 → 60 | 98 → 99 | +0 | — |
| 9 | благодарность | +9 | +4 | +1 | +0 | 40 → 40 | 63 → 64 | 105 → 107 | +0 | — |
| 10 | пуэрториканец | +6 | +3 | +2 | +0 | 48 → 48 | 76 → 76 | 126 → 127 | +0 | — |
| 11 | подстрекатель | +11 | +5 | +2 | +0 | 59 → 60 | 94 → 95 | 156 → 158 | +0 | — |
| 12 | проблематика | +10 | +4 | +0 | +0 | 59 → 59 | 94 → 95 | 156 → 157 | +0 | — |
| 13 | складирование | +11 | +4 | +0 | +0 | 59 → 59 | 93 → 94 | 155 → 157 | +0 | — |
| 14 | контрабандист | +8 | +3 | +0 | +0 | 57 → 58 | 92 → 92 | 152 → 153 | +0 | — |
| 15 | документалист | +17 | +7 | +0 | +0 | 72 → 73 | 115 → 116 | 191 → 193 | +0 | — |

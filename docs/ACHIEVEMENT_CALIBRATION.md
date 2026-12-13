# Калибровка достижений по кампаниям

Статус — **installed**. SHA входов сверены с установленным манифестом.

Ввод и общая статистика используют пул 2+. Обе стороны доли используют уникальные допустимые слова 3+. Порог округляется вверх, у пустого пула цели нет.
«Без подсказок» доступно при непустом пуле 3+. Для выдачи требуется пройти уровень без платных подсказок. Бесплатная первая буква T4 разрешена.
Узнаваемость 2–3 используется для диагностики. Восклицательный знак у доли отмечает порог выше знакомого пула.

| Длинная награда | Длина | Кандидатов для доступности | Находок для выдачи |
|---|---:|---:|---:|
| LONG_WORD | 7+ | 1 | 1 |
| LONG_WORD_MASTER | 7+ | 6 | 3 |
| GIANT | 9+ | 2 | 1 |

## Общие входы

- `data/words.txt` — `af09f66a2022cd4731779bbde57de26d766e3c9f5d932c8dd30284c6f06fd5f7`
- `data/word_familiarity.txt` — `e29adb131c6d8bde0696badc2fd1e55b8bfd0e1ea3a89479c1fcc5b6af85b501`
- `data/manifest.json` — `118764a6df6cd77d96c443a9611b390a3e76ec1f0f3a9ff29a43fa5839425960`
- `tools/campaign_profiles.json` — `d9cda1106a0549168b42976169cfe0be5cf736e109c9f9001468a50a5726eedf`
- `docs/new_campaigns/final/profiles.json` — `c4bf56ae298a3ce950f59b605052b7dc78214c5b9dbad3c5c4ef0528fb5b19a2`

## short10

`data/campaign_short10.json` — `1b9efd2aa1a380732540c375bce84ec6637315924b7d2cc9cc0a21b89f98ce6b`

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

`data/campaign.json` — `d23abe0b098beadfff24d0795144c02474c5be5a0fd31da1740d8cc2d02970fb`

Уровней **15**, звёзд R/M **49/49**, доступных наград **96**.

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
| 10 | пуэрториканец | 3/3 | 383 | 380 | 326 | 142/140 | 34 (9) | 1 (0) | 48 (34.3%) | 76 (54.3%) | 127 (90.7%) | EXPERT (48) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 11 | подстрекатель | 4/4 | 479 | 473 | 417 | 194/189 | 70 (16) | 4 (1) | 60 (31.7%) | 95 (50.3%) | 158 (83.6%) | EXPERT (60) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 12 | проблематика | 5/5 | 477 | 471 | 396 | 187/182 | 37 (8) | 1 (0) | 59 (32.4%) | 95 (52.2%) | 157 (86.3%) | EXPERT (59) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 13 | складирование | 5/5 | 476 | 469 | 399 | 172/166 | 65 (15) | 4 (0) | 59 (35.5%) | 94 (56.6%) | 157 (94.6%) | EXPERT (59) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 14 | контрабандист | 4/4 | 464 | 459 | 390 | 158/154 | 76 (17) | 4 (0) | 58 (37.7%) | 92 (59.7%) | 153 (99.4%) | EXPERT (58) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 15 | документалист | 5/5 | 588 | 578 | 495 | 211/202 | 77 (18) | 10 (1) | 73 (36.1%) | 116 (57.4%) | 193 (95.5%) | EXPERT (73) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |

Доступные длинные цели с нехваткой знакомых кандидатов — L3 LONG_WORD (0/1), L4 LONG_WORD (0/1), L4 LONG_WORD_MASTER (0/3), L4 GIANT (0/1), L5 LONG_WORD (0/1), L5 LONG_WORD_MASTER (0/3), L13 GIANT (0/1), L14 GIANT (0/1).

## long20

`data/campaign_long20.json` — `1c5f0c21cd2a14c039e98063db8262bd838a81a4c637f90f00ccf7cc6bd296c9`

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
| 12 | чертовщина | 3/3 | 102 | 99 | 72 | 46/44 | 6 (3) | 0 (0) | 13 (29.5%) | 20 (45.5%) | 33 (75.0%) | EXPERT (13) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 13 | представление | 4/4 | 330 | 323 | 270 | 119/113 | 51 (12) | 8 (1) | 41 (36.3%) | 65 (57.5%) | 108 (95.6%) | EXPERT (41) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 14 | инопланетянин | 3/3 | 108 | 104 | 78 | 50/47 | 11 (3) | 1 (0) | 13 (27.7%) | 21 (44.7%) | 35 (74.5%) | EXPERT (13) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 15 | правительство | 4/4 | 385 | 379 | 327 | 149/144 | 47 (10) | 8 (1) | 48 (33.3%) | 76 (52.8%) | 127 (88.2%) | EXPERT (48) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 16 | криминалист | 3/3 | 150 | 145 | 110 | 59/55 | 7 (2) | 0 (0) | 19 (34.5%) | 29 (52.7%) | 49 (89.1%) | EXPERT (19) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 17 | переключатель | 4/4 | 128 | 124 | 96 | 44/41 | 5 (1) | 0 (0) | 16 (39.0%) | 25 (61.0%) | 42 (102.4%!) | EXPERT (16) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 18 | синхронизация | 3/3 | 80 | 76 | 52 | 24/22 | 3 (0) | 1 (0) | 10 (45.5%) | 16 (72.7%) | 26 (118.2%!) | EXPERT (10) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 19 | родственница | 4/4 | 265 | 259 | 219 | 109/104 | 24 (5) | 3 (1) | 33 (31.7%) | 52 (50.0%) | 87 (83.7%) | EXPERT (33) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 20 | профессионал | 4/4 | 212 | 204 | 164 | 90/85 | 9 (5) | 0 (0) | 26 (30.6%) | 41 (48.2%) | 68 (80.0%) | EXPERT (26) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |

Доступные длинные цели с нехваткой знакомых кандидатов — L2 LONG_WORD_MASTER (2/3), L4 GIANT (0/1), L6 LONG_WORD (0/1), L7 LONG_WORD_MASTER (2/3), L9 LONG_WORD_MASTER (2/3), L16 LONG_WORD_MASTER (2/3), L18 LONG_WORD (0/1).

## themes10

`data/campaign_themes10.json` — `376cb526efb28c517d8f911bd0f813bb5fec51d1bd06708312f2874c3f0a8976`

Уровней **10**, звёзд R/M **10/10**, доступных наград **60**.

| L | Слово | R/M | 2+ | 3+ | 4+ | Знакомых 2+/3+ | 7+ (знакомых) | 9+ (знакомых) | 1/8 | 1/5 | 1/3 | Первая цель | Доступно |
|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|---|
| 1 | хлебопечка | 1/1 | 65 | 63 | 38 | 32/30 | 2 (0) | 0 (0) | 8 (26.7%) | 13 (43.3%) | 21 (70.0%) | EXPERT (8) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 2 | кинофестиваль | 1/1 | 463 | 458 | 395 | 148/145 | 50 (8) | 3 (1) | 58 (40.0%) | 92 (63.4%) | 153 (105.5%!) | EXPERT (58) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 3 | благородство | 1/1 | 198 | 193 | 146 | 87/83 | 13 (5) | 0 (0) | 25 (30.1%) | 39 (47.0%) | 65 (78.3%) | EXPERT (25) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 4 | полустанок | 1/1 | 199 | 195 | 150 | 87/84 | 9 (0) | 0 (0) | 25 (29.8%) | 39 (46.4%) | 65 (77.4%) | EXPERT (25) | 6 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER |
| 5 | марионетка | 1/1 | 264 | 260 | 226 | 106/103 | 23 (4) | 3 (1) | 33 (32.0%) | 52 (50.5%) | 87 (84.5%) | EXPERT (33) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 6 | саундтрек | 1/1 | 141 | 135 | 110 | 61/57 | 2 (1) | 0 (0) | 17 (29.8%) | 27 (47.4%) | 45 (78.9%) | EXPERT (17) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 7 | мультсериал | 1/1 | 156 | 147 | 121 | 61/54 | 3 (0) | 0 (0) | 19 (35.2%) | 30 (55.6%) | 49 (90.7%) | EXPERT (19) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 8 | сопротивление | 1/1 | 278 | 275 | 235 | 110/107 | 43 (9) | 5 (1) | 35 (32.7%) | 55 (51.4%) | 92 (86.0%) | EXPERT (35) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 9 | республика | 1/1 | 203 | 195 | 141 | 74/68 | 4 (2) | 0 (0) | 25 (36.8%) | 39 (57.4%) | 65 (95.6%) | EXPERT (25) | 5 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD |
| 10 | опрокидывание | 1/1 | 287 | 282 | 237 | 116/112 | 32 (4) | 8 (1) | 36 (32.1%) | 57 (50.9%) | 94 (83.9%) | EXPERT (36) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |

Доступные длинные цели с нехваткой знакомых кандидатов — L1 LONG_WORD (0/1), L4 LONG_WORD (0/1), L4 LONG_WORD_MASTER (0/3), L7 LONG_WORD (0/1).

## trials9

`data/campaign_trials9.json` — `377f5cf21cc20d7c06fa18dea13f677dc1da1e1d819bb38eee2d7eba2e44b596`

Уровней **9**, звёзд R/M **9/9**, доступных наград **63**.

| L | Слово | R/M | 2+ | 3+ | 4+ | Знакомых 2+/3+ | 7+ (знакомых) | 9+ (знакомых) | 1/8 | 1/5 | 1/3 | Первая цель | Доступно |
|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|---|
| 1 | пространство | 1/1 | 150 | 147 | 122 | 77/75 | 16 (5) | 3 (1) | 19 (25.3%) | 30 (40.0%) | 49 (65.3%) | EXPERT (19) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 2 | специальность | 1/1 | 272 | 268 | 228 | 116/112 | 35 (11) | 5 (3) | 34 (30.4%) | 54 (48.2%) | 90 (80.4%) | EXPERT (34) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 3 | празднование | 1/1 | 209 | 204 | 168 | 107/103 | 18 (5) | 2 (1) | 26 (25.2%) | 41 (39.8%) | 68 (66.0%) | EXPERT (26) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 4 | неисправность | 1/1 | 349 | 344 | 297 | 141/137 | 45 (11) | 9 (3) | 43 (31.4%) | 69 (50.4%) | 115 (83.9%) | EXPERT (43) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 5 | агрессивность | 1/1 | 271 | 266 | 229 | 112/108 | 29 (9) | 2 (2) | 34 (31.5%) | 54 (50.0%) | 89 (82.4%) | EXPERT (34) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 6 | расположение | 1/1 | 195 | 188 | 149 | 89/84 | 22 (11) | 4 (3) | 24 (28.6%) | 38 (45.2%) | 63 (75.0%) | EXPERT (24) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 7 | прослушивание | 1/1 | 302 | 294 | 237 | 119/113 | 27 (11) | 6 (0) | 37 (32.7%) | 59 (52.2%) | 98 (86.7%) | EXPERT (37) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 8 | преследование | 1/1 | 359 | 351 | 291 | 154/147 | 62 (17) | 13 (5) | 44 (29.9%) | 71 (48.3%) | 117 (79.6%) | EXPERT (44) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |
| 9 | предательство | 1/1 | 360 | 354 | 306 | 164/159 | 46 (12) | 4 (1) | 45 (28.3%) | 71 (44.7%) | 118 (74.2%) | EXPERT (45) | 7 · NO_HINTS, EXPERT, COLLECTOR, EXPLORER, LONG_WORD, LONG_WORD_MASTER, GIANT |

Доступные длинные цели с нехваткой знакомых кандидатов — L7 GIANT (0/1).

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

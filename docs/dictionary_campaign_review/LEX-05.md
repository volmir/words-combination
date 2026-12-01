# LEX-05. Воспроизводимый кандидат словаря

Кандидат в `build/dictionary-campaign-review/lex-05/candidate/` содержит
**19 770 слов**. Разница с установленным набором из 20 103 слов составляет
ровно 145 ADD и 478 REMOVE. Из REVIEW удалено 371 существующее слово,
21 отвергнутый новый кандидат остаётся вне словаря. Остальные REVIEW
сохранили исходный статус. [Решение владельца](LEX-04-owner-decision.md) ·
[Таблица решений](LEX-04-owner-packet.tsv)

Явный [редакционный слой](../../tools/dictionary_editorial_lex05.json)
закрепляет базовый манифест, хэши решения и таблицы, списки ADD/REMOVE.
Режим [очистки словаря](../../tools/clean_dictionary.py) применяет этот
слой к точному снимку установленного пакета. В обычной сборке действует
прежняя конфигурация отбора. Согласованное исключение «меланист» относится
к одному слову из REVIEW, ранее отмеченному в `reviewed_nouns`. Общие
правила по аббревиатурам, регистру и формам сохраняются.

Для новых слов генератор извлекает строчные русские заголовки существительных
из закреплённого дампа Kaikki и записывает заголовок, номер строки и URL
Викисловаря. Категории узнаваемости рассчитаны штатным генератором по
FrequencyWords. У десяти добавленных слов нет частотного сигнала, им
присвоена категория 0. Для 19 625 общих слов совпали байты распакованных
записей происхождения и значения узнаваемости. Используются прежние лицензии
CC BY-SA 4.0 для словника и происхождения и CC BY-SA 3.0 для частотного
источника. [Данные LEX-03](lex-03-handoff.tsv) ·
[Уведомления о происхождении и лицензиях](../../legal/THIRD_PARTY_NOTICES.txt)

Пересчитан поисковый эталон `golden_search.json`. `levels.json` сохраняет
исторический снимок v1. Файлы текущей кампании и загадок скопированы в staging
побайтно для сверки с базисом. Права на эти тексты сохраняются, а новый
манифест помечает проверку кампании как `pending`. Достижимость действующих
заданий и пригодность кандидата кампании требуют отдельной проверки. В
`data/`, assets и юридических уведомлениях остался установленный пакет.

## Воспроизведение

Из корня проекта с локальными входами, закреплёнными в базовом манифесте.
Каталоги вывода игнорируются правилом `build/`. Профили проверок data и docs
не очищают эти каталоги.

```bash
lex_stage=build/dictionary-campaign-review/lex-05
dump=.local/dictionary/raw-wiktextract-data-2026-11-01.jsonl.gz
frequency=.local/frequency/frequencywords-2018-ru/ru_full.txt
layer=tools/dictionary_editorial_lex05.json
python3 tools/clean_dictionary.py --editorial-layer "$layer" \
  --dump "$dump" --frequency-list "$frequency" --out "$lex_stage/candidate"
python3 tools/build_game_data.py --editorial-layer "$layer" \
  --dump "$dump" --frequency-list "$frequency" --out "$lex_stage/repeat"
diff -qr "$lex_stage/candidate" "$lex_stage/repeat"
```

Если установленный пакет впоследствии сменится, точный базовый снимок
для повторного прогона доступен в Git. Извлечение не затрагивает рабочие
`data/` и `tools/selection_config.json`.

```bash
snapshot="$lex_stage/baseline"
mkdir -p "$snapshot"
git archive 0783afcc4ac538ef83cf4665a8043a37fca183ae data/ tools/selection_config.json \
  | tar -x -C "$snapshot"
python3 tools/clean_dictionary.py --editorial-layer "$layer" \
  --dump "$dump" --frequency-list "$frequency" --manifest "$snapshot/data/manifest.json" \
  --config "$snapshot/tools/selection_config.json" --out "$lex_stage/recovered"
diff -qr "$lex_stage/candidate" "$lex_stage/recovered"
```

## Проверки и SHA-256

Три сборки в отдельных каталогах, включая сборку из базового снимка в Git,
дали побайтно одинаковые восемь файлов. Сверены точная разница с решением
владельца, нормализация, сортировка,
уникальность, составимость всех изменений, 15 исходников, защищённые решения,
происхождение всех ADD по LEX-03, категории узнаваемости, шесть поисковых
эталонов и хэши файлов в манифесте.

`python3 -m unittest discover tools/tests` — 614 тестов прошли.
`python3 tools/check_docs.py` — проверка документации прошла.

| Файл | SHA-256 |
|---|---|
| Базовый `manifest.json` | `114c5551c9f1c6d3976efdb9b9c88a7bc1ca003a1b88f6360d232589768d96f7` |
| `dictionary_editorial_lex05.json` | `ef9206240c41d0cf89aef2db9c1e88f1737e56ae2ad419075835e5087a703796` |
| `words.txt` | `abea4d01108759ba9582cebf60ac8eafbeb739624248d4f96de8e46d87dc776a` |
| `word_familiarity.txt` | `1c4e84e89d85e4b261b22a7852a8515324258975b4c68e4c9aa6f0a2d95f3b86` |
| `word_sources.jsonl.gz` | `bf5b67e56fd93b6879c41e334b3a38084ed1c374df6f66d56b1300b3d28cd643` |
| `golden_search.json` | `b58a77692fab70c5564fa62c81efd355f048c228406ffe5aa50446c2f8a20a50` |
| Манифест кандидата | `acff7cc03310f9deebc5bf1b716a9b3c8f2b5b0412927eea78e48d5fe8285803` |

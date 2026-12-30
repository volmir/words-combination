# Индекс документов

[AGENTS.md](../AGENTS.md) задаёт порядок работы, [SPEC.md](SPEC.md) — правила
игры. Состав установленного пакета сверяется по [манифесту](../data/manifest.json)
и указанным в нём файлам кампаний, фактическое поведение — по коду. Сводка
сборки и проверок находится в [PROJECT_STATUS.md](PROJECT_STATUS.md).

Статусы: **действует** — используется сейчас; **история** — архив завершённой
задачи или период до текущей сборки; **юридический** — разрешение, аудит или
уведомление правового характера (действует, пока не заменено владельцем).
Колонка «заменён чем» указывает текущий документ для исторических материалов,
когда он есть. Формулировки «действующий» и «установленный» в архивных
отчётах относятся к описанному в них снимку.

| Документ | Статус | Заменён чем |
|---|---|---|
| `SPEC.md` | действует | — |
| `INDEX.md` | действует | — |
| `fdroiddata/FDROID_REVIEW_2026_11_25.md` | действует | — |
| `PROJECT_STATUS.md` | действует | — |
| `TODO.md` | предложения для будущих доработок | — |
| `new_campaigns/TECH-02.md` | проверка совместимости сохранений с `STRAIGHT_A` | — |
| `new_campaigns/TECH-05.md` | отчёт о сверке действующих и исторических требований | — |
| `new_campaigns/NC-01.md` | проверка одиночных заданий, карта интеграции и сверка доказательств BAL-P02 | — |
| `new_campaigns/NC-02.md` | действует, исследование кампаний, контроль BAL-P02 и проверка согласований | — |
| `new_campaigns/NC-03.md` | предложение десяти тематических уровней, четыре замены и реестр для NC-04 | — |
| `new_campaigns/NC-04.md` | предложение девяти самостоятельных испытаний T1–T9, замены, пулы и проект прав на загадки | — |
| `new_campaigns/PRELIMINARY.md` | предварительный комплект 19 уровней и 13 замен для решения владельца | — |
| `new_campaigns/NC-07.md` | изолированные профили, запуск preview и диагностические ориентиры симуляции | — |
| `new_campaigns/FINAL.md` | окончательный кандидат двух кампаний, проверки NC-08 и инструкция согласования | — |
| `new_campaigns/NC-10.md` | действует, интеграция двух кампаний из согласования NC-09 | — |
| `new_campaigns/NC-11.md` | регрессия пяти кампаний, Android и совместимость сохранений | — |
| `new_campaigns/NC-12.md` | функциональная приёмка пяти кампаний и ссылки на черновики описаний следующего выпуска ru-RU/en-US | — |
| `new_campaigns/TRIALS-02.md` | действует, редакция T5 в «Девяти испытаниях» и перенос прогресса | — |
| `new_campaigns/TRIALS-03.md` | действует, четвёртая загадка в «Девяти испытаниях» и перенос прогресса | — |
| `new_campaigns/TECH-06.md` | сверка L02/L03, MR !58000 и обязательные действия для будущего выпуска пяти кампаний | — |
| `new_campaigns/final/PLAYTEST.md` | карточки девятнадцати уровней для ручной пробы | — |
| `new_campaigns/LOCAL_CHECKS.md` | краткая инструкция локальных проверок и ручной приёмки кампаний | — |
| `release_preparation/REL2-UI01.md` | проверка первого запуска и восстановления кампании | — |
| `release_preparation/REL2-UI02.md` | таблица кампаний в правилах и проверка на Android | — |
| `release_preparation/REL2-UI03.md` | достижения на игровом экране и проверка на Android | — |
| `release_preparation/REL2-DOC01.md` | сверка справки, документации и Fastlane с BAL-P02 | — |
| `release_preparation/REL2-VER01.md` | проверка версии 1.2.0 и релизных текстов | — |
| `release_preparation/REL2-QA04.md` | история (приёмка 1.2.0 (8) после REL2-UI05–UI10 и кадры Fastlane 1–2) | `new_campaigns/NC-12.md` (рабочая сборка) |
| `release_preparation/REL2-UI11.md` | справка зачёта слов и точность пояснений | — |
| `release_preparation/REL2-UI12.md` | акцент на вводимом слове в обоих режимах поля | — |
| `release_preparation/REL2-UI13.md` | типографика и приглушённый цвет пустых групп найденных слов | — |
| `release_preparation/REL2-UI14.md` | сохранение раскрытия групп найденных слов по уровням | — |
| `release_preparation/REL2-UI15.md` | единый полужирный стиль названий и счётчиков групп найденных слов | — |
| `release_preparation/REL2-QA03.md` | история приёмки компактных задач и подписанной репетиции обновления на API 36 | `release_preparation/REL2-QA04.md` |
| `release_preparation/REL2-UI05.md` | удаление дублирующей строки звёзд на игровом экране и проверки сохранённых элементов уровня | — |
| `release_preparation/REL2-UI06.md` | удаление видимой подписи поля ответа в обоих игровых режимах ввода | — |
| `release_preparation/REL2-UI07.md` | компактная панель подсказок и проверки её состояний | — |
| `release_preparation/REL2-UI08.md` | заголовок найденных слов, счётчик по порогу и диалог правил зачёта | — |
| `release_preparation/REL2-UI09.md` | однострочные адаптивные заголовки групп найденных слов и доступность управления | — |
| `release_preparation/REL2-QA02.md` | история приёмки достижений и репетиции обновления на API 36 | `release_preparation/REL2-QA04.md` (текущая приёмка и кадры 1–2) |
| `release_preparation/REL2-MEDIA01.md` | история (первая съёмка Fastlane для 1.2.0, кадры 3–5 действуют) | `release_preparation/REL2-QA04.md` (кадры 1–2) |
| `release_preparation/FDROID_UPDATE_1_2_0.md` | проверка MR !58000 и черновик обновления до 1.2.0 | — |
| `release_preparation/RELEASE_NOTES_1_2_0.md` | история (заметки к выпуску 1.2.0) | — |
| `release_preparation/RELEASE_READINESS_1_2_0.md` | история (итоговая регрессия и условия публикации 1.2.0) | — |
| `campaign_balance/BAL-P02.md` | действует (неизменная основа трёх кампаний в пакете NC-10) | — |
| `multi_campaign/INSTALLED.md` | история (установка MC-I02) | `campaign_balance/BAL-P02.md` |
| `campaign_balance/BAL-A01.md` | аудит установленного базиса 45 уровней, таблица и SHA | — |
| `campaign_balance/BAL-A02.md` | воспроизводимость и пределы модели сложности, диагностика чувствительности | — |
| `campaign_balance/BAL-A03.md` | отчёт о фиксации методики и проверках | — |
| `campaign_balance/BAL-E01.md` | запуск диагностики BAL и сравнение моделей на всех 45 уровнях | — |
| `campaign_balance/BAL-E02.md` | проверка пересечений в профиле BAL, точные исключения и сверка всех 45 уровней | — |
| `campaign_balance/BAL-D01.md` | кандидат Короткой, сравнение MC-I02 и независимая проверка | — |
| `campaign_balance/BAL-D01.short10.json` | редакционный исходник кандидата Короткой для staging | — |
| `campaign_balance/BAL-D02.md` | кандидат Обычной, сравнение MC-I02 и независимая проверка | — |
| `campaign_balance/BAL-D02.normal15.json` | редакционный исходник кандидата Обычной для staging | — |
| `campaign_balance/BAL-D03.md` | кандидат Длинной, сравнение MC-I02 и независимая проверка | — |
| `campaign_balance/BAL-D03.long20.json` | редакционный исходник кандидата Длинной для staging | — |
| `campaign_balance/BAL-D04.md` | сравнение 45 уровней, проверка совместимости и блокировка установки | — |
| `campaign_balance/BAL-D04.levels.tsv` | сводная машинная таблица сравнения уровней | — |
| `campaign_balance/BAL-D04.preview.json` | SHA точного preview и опись файлов | — |
| `campaign_balance/BAL-D04.semantic-diff.json` | точный diff уровней, целей и формулировок | — |
| `campaign_balance/BAL-D04.rights-draft.json` | проект контракта прав на точный preview | — |
| `campaign_balance/BAL-D04-MIGRATION.md` | утверждённая политика миграции прогресса | — |
| `campaign_balance/BAL-MIG-01.md` | реализация и проверки миграции прогресса для preview BAL-D04 | — |
| `campaign_balance/BAL-P01.md` | запрос решения владельца по точному preview, отклонениям, правам и ручному аудиту | — |
| `campaign_balance/BAL-P02-DECISION.md` | решение владельца по трём строгим отчётам и входы установки BAL | — |
| `campaign_balance/BAL-Q01.md` | независимая регрессионная приёмка BAL-P02 и итоговое сравнение с MC-I02 | — |
| `campaign_balance/EVALUATION.md` | действует для оценки новых редакций кампаний | — |
| `campaign_balance/FORMATS.md` | контракт конфигурации и отчётов оценки BAL | — |
| `multi_campaign/STRICT_PACKAGE.md` | история (проверенный пакет MC-P05 и подписи входов) | `campaign_balance/BAL-P02.md` |
| `multi_campaign/PACKAGE_RIGHTS.json` | юридический (права и аудит MC-I02) | — |
| `campaign_balance/bal-p01-evidence/PACKAGE_RIGHTS.json` | юридический (права и аудит BAL-P02) | — |
| `ACHIEVEMENT_ACCEPTANCE.md` | итоговая приёмка предыдущей очереди ACH-09 | — |
| `MULTI_CAMPAIGN_CONCEPT.md` | история (исходный контракт расширения до трёх кампаний) | `SPEC.md` |
| `MULTI_CAMPAIGN_AUDIT.md`, `multi_campaign/TECH_DESIGN.md` | история (аудит и проект до внедрения трёх кампаний) | `SPEC.md`, `PROJECT_STATUS.md` |
| `multi_campaign/MECHANICS_OPTIONS.md` | аналитика механик T1–T9 и пул исходников MC-A03 | — |
| `multi_campaign/MC-E10.md` | редакционная сборка кампаний по явным профилям | — |
| `multi_campaign/MC-E11.md` | предварительная и строгая проверка достижимости и симуляции | — |
| `multi_campaign/MC-D01.md` | словарь-кандидат, влияние на 45 уровней и открытый вопрос MC-C05 | — |
| `multi_campaign/SHORT_CANDIDATE.md` | 10 уровней Короткой, пороги, пулы и воспроизводимый staging | — |
| `multi_campaign/LONG_CANDIDATE.md` | 20 уровней Длинной, тематические пулы, сравнение кампаний и воспроизводимый staging | — |
| `multi_campaign/NORMAL_DIFF.md` | Обычная в явной схеме, сверка с принятым снимком и влияние общего словаря | — |
| `multi_campaign/MC-P01.md` | staging-контракт авторских текстов и прав для трёх кампаний | — |
| `multi_campaign/AUTHORING_REVIEW.md` | MC-D05, редакционный разбор загадок, локальных тем и целевых слов | — |
| `multi_campaign/MC-D06.md` | проверка достижимости и симуляция 45 уровней в staging | — |
| `multi_campaign/BALANCE.md` | сравнение нагрузки, свидетель-наборов и диагностических отклонений трёх кампаний | — |
| `multi_campaign/MC-P03.md` | проверенный каталог и синхронизация assets в Gradle | — |
| `multi_campaign/MC-S05.md` | статистика, локальный сброс, финал и перенос прогресса | `SPEC.md` |
| `dictionary_campaign_review/INT-03.md` | история (установка прежней кампании) | `campaign_balance/BAL-P02.md` |
| `dictionary_campaign_review/BAL-08.md` | история (маршрут до 52/52 на INT-03) | `PROJECT_STATUS.md` |
| `dictionary_campaign_review/INT-04.md` | история (воспроизводимость прежней кампании) | — |
| `ACHIEVEMENT_CALIBRATION.md` | действует (воспроизводимая калибровка BAL-P02; узнаваемость — диагностика) | `SPEC.md` §12 задаёт текущие правила |
| `dictionary_campaign_review/INT-02-source-contract.json` | юридический (68 текстов CC0, решение и аудит) | — |
| `RELEASE_PROCESS.md` | действует (подготовка, публикация, F-Droid MR) | — |
| `release_preparation/RELEASE_1_2_1.md` | отчёт о публикации пяти кампаний и проверках F-Droid | — |
| `release_preparation/REL2-UI04.md` | отчёт (компактный прогресс заданий на игровом экране) | — |
| `FDROID_MAIN_INTEGRATION.md` | отчёт переноса проверенного процесса в main | — |
| `fdroiddata/FDROID_RELEASE_111_REPORT.md`, `fdroiddata/RELEASE_111_EVIDENCE.json` | отчёт FDROID-RELEASE-111 | — |
| `FDROID_FIX_110_REPORT.md` | история (диагностика 1.1.0) | `fdroiddata/FDROID_RELEASE_111_REPORT.md` |
| `RELEASE_CHECKLIST_1_1.md` | история (ручной чек-лист 1.1.0) | `QA_CHECKLIST.md` |
| `RELEASE_1_1_TEST_EVIDENCE.md` | действует (instrumented-проверки STAB-06 на API 24/36, история падений и внешний gate) | — |
| `GOLD_03A_REPORT.md` | история (удаление контрольного списка GOLD-03A) | `SPEC.md` |
| `DATA_03_REPORT.md` | история (чистка словаря DATA-03) | `SPEC.md` |
| `DICT_03B_REPORT.md`, `DICT_03B_REPORT.json` | история (шесть самостоятельных слов DICT-03B) | `SPEC.md` |
| `UX_12_REPORT.md` | история (компактная панель подсказки) | `SPEC.md` §4 |
| `SAVE_16_REPORT.md` | действует (правила переноса прогресса) | — |
| `CLEAN_21_REPORT.md` | действует (основания удаления кода и сохранения аудитов) | — |
| `FAM_14_REPORT.md` | действует (генерация данных узнаваемости FAM-14) | — |
| `DIMINUTIVE_CANDIDATES.md`, `DIMINUTIVE_CANDIDATES.json` | действует (кандидаты, к словарю не применяются) | — |
| `CAMPAIGN.md` | история | `SPEC.md` (заметка в начале файла) |
| `OWN_HINTS_TOOLCHAIN.md` | действует | — |
| `RELEASE_SIGNING.md` | действует | — |
| `FDROID_REPRO_02.md` | история (процесс 1.0.2) | `RELEASE_PROCESS.md` |
| `KNOWN_WORDS.md` | действует | — |
| `CAMPAIGN_VALIDATION.md` | действует (gate GEN-04) | — |
| `PLAY_TIME_QA.md` | история (учёт времени удалён) | `SPEC.md` §6 |
| `QA_CHECKLIST.md` | действует (BAL-P02; протокол QA-01 сохранён как история) | — |
| `PRIVACY_POLICY.md` | юридический | — |
| `PRIVACY_PUBLICATION_AUDIT.md` | юридический | — |
| `PRIVACY_GIT_PUBLICATION.md` | юридический | — |
| `LEGAL_RELEASE_AUDIT.md` | юридический | — |
| `GRAPHICS_PROVENANCE_AUDIT.md` | юридический | — |
| `LEGAL_GRAPHICS_02_REPORT.md` | юридический | — |
| `VOCABULARY_AUDIT.md`, `VOCABULARY_AUDIT.json` | юридический | — |
| `owned_hints.json` | юридический (39 текстов CC0) | — |
| `OWN_HINTS_OWNER_APPROVAL.json` | юридический | — |
| `OWN_HINTS_MANUAL_AUDIT.json` | юридический (аудит 39/39) | — |
| `RASTER_GRAPHICS_OWNER_APPROVAL.json` | юридический | — |
| `OWN_HINTS_OWNER_REVIEW.md` | юридический (RIGHTS-01) | — |
| `OWN_HINTS_REVIEW.md` | юридический (LCH-02) | — |
| `LEX11_01_OWNER_REVIEW.md`, `LEX13_01_OWNER_REVIEW.md` | юридический | — |
| `ANDROID_UI_HANG_DIAGNOSIS.md` | история | `SPEC.md` |
| `ARCH_01_REPORT.md` | история | `SPEC.md` §5 |
| `CAMPAIGN_GENERATION.md`, `CAMPAIGN_LOADING.md` | история | `SPEC.md` §§1–5 |
| `CAMPAIGN_REPORT.md`, `CAMPAIGN_REVIEW.md`, `CAMPAIGN_SIMULATION.md` | история | `SPEC.md` |
| `CORE_CAMPAIGN.md` | история | `SPEC.md` §4 |
| `SELECTIVE_CAMPAIGN.md` | история | `SPEC.md` |
| `DATA_PIPELINE_V2.md` | история | `SPEC.md` §7 |
| `DATASTORE_JSON_MIGRATION.md` | история | `SPEC.md` §5 |
| `SQLITE_REMOVAL.md`, `SQLITE_REPRODUCIBILITY_AUDIT.md` | история | `SPEC.md` §5 |
| `DEFINITIONS_POLICY.md`, `LOCAL_DEFINITIONS.md` | история | `SPEC.md` §8 |
| `DICTIONARY_CLEANUP.md`, `WORD_SUITABILITY.md`, `CATEGORIES.md` | история | `SPEC.md` §8 |
| `LEVEL_PROFILES.md`, `LEVEL_SELECTION.md`, `FINISHING_CAMPAIGN.md` | история | `SPEC.md` §1 |
| `LEVEL_HINTS.md`, `LEVEL_ROUTE.md`, `LEVEL_CARD_COLORS.md` | история | `SPEC.md` §§1, 4 |
| `OWN_HINTS_LICENSE_RELEASE_AUDIT.md` | история | `LEGAL_RELEASE_AUDIT.md` |
| `OWN_HINTS_MANUAL_AUDIT.md` | история | `OWN_HINTS_MANUAL_AUDIT.json` |
| `OWN_HINTS_SCOPE.md`, `OWN_HINTS_VERIFICATION.md` | история | `SPEC.md` §8 |
| `RIGHTS02_REPORT.md`, `RIGHTS03_REPORT.md`, `RIGHTS_RELEASE_AUDIT.md` | история | `LEGAL_RELEASE_AUDIT.md` |
| `RELEASE_RIGHTS_DECISION.md`, `RELEASE_APPLICATION_ID.md` | история | ожидает решения владельца |
| `RELEASE_SIGNING_REPORT.md` | история | `RELEASE_SIGNING.md` |
| `FDROID_01_REPORT.md`, `FDROID_REPRO_01.md`, `FDROID_SUBMISSION_01.md` | история | `FDROID_REPRO_02.md` |
| `SHORT15_05_REPORT.md`, `SHORT15_INSTALL.md`, `SHORT15_RELEASE_GATE.md`, `SHORT15_USABILITY_RELEASE_GATE.md` | история | `SPEC.md`, `PROJECT_STATUS.md` |
| `CUR03_ACCEPTANCE.md`, `CRITICAL_UX_SCREEN_QA.md`, `PRE_RELEASE_ANDROID_QA.md` | история | `QA_CHECKLIST.md` |
| `LCH01_REPORT.md`, `LCH02_REPORT.md`, `LCH03_REPORT.md` | история | `OWN_HINTS_TOOLCHAIN.md` |
| `TIME01_REPORT.md` … `TIME04_REPORT.md` | история | `SPEC.md` §6 |
| `UXR01_REPORT.md` … `UXR04_REPORT.md` | история | `SPEC.md`, `QA_CHECKLIST.md` |
| `PRE04_DRAFT_DECISION.md`, `PRE04_FAILURE_TRIAGE.md`, `PRE04_NATIVE_TEST_MATRIX.md` | история | `QA_CHECKLIST.md` |
| `PRE04_FIX_G01_HEADERS.md`, `PRE04_FIX_G01_LETTERS.md`, `PRE04_FIX_G01_NATIVE.md`, `PRE04_FIX_G02.md` … `PRE04_FIX_G15.md` | история | `QA_CHECKLIST.md` |
| `OWN_HINTS_OWNER_APPROVAL.template.json` | история | `OWN_HINTS_OWNER_APPROVAL.json` |
| `decisions/2026-11-06-clean-game-vocabulary.md` | история | `SPEC.md` §8 |
| `decisions/2026-11-06-provisional-definitions.md` | история | `SPEC.md` §8 |
| `fdroiddata/FDROID-01-remove-updatecheckdata.patch` | история | заявка F-Droid !58000 |
| `fdroiddata/metadata/io.github.volmir.wordscombination.yml` | действует (копия YAML существующего MR !58000) | источник: локальный fdroiddata |
| `uiux/SHORT15_BASELINE.md`, `uiux/SHORT15_FINAL_REPORT.md`, `uiux/SHORT15_MANUAL_QA.md`, `uiux/SHORT15_REGRESSION.md` | история | `SPEC.md`, `QA_CHECKLIST.md` |
| `qa/pre04-17/*` (артефакты прогона) | история | — (архив) |
| `snapshots/data01/*` (снимки решений) | история | — (архив) |
| `audits/` (инвентарь и происхождение, JSON) | юридический | — |

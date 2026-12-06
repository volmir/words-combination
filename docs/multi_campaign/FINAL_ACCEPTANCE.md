# MC-I05. Приёмка трёх кампаний

## Подтверждение владельца и сборка

Владелец 06.12.2026 подтвердил ручную приёмку в рабочем чате: «ручную
приемку подтверждаю». Подтверждение относится к трём кампаниям пакета
MC-I02 после регрессионного аудита MC-I04. Оценку различий кампаний,
сложности, обязательной лексики и формулировок загадок фиксируем по этому
подтверждению. Конфигурацию устройства владелец не указал.
[Установка пакета](INSTALLED.md) · [Регрессионный аудит](REGRESSION.md)

Проверяемый базис `3ff1a21`. Журнал MC-I04 содержит `gate=passed`. Debug
APK собран штатным Gradle wrapper, его путь от корня проекта
`app/build/outputs/apk/debug/app-debug.apk`. Стенд приёмки — отдельный
эмулятор `emulator-5562`, Android 16 (API 36), 1080×1920 при 400 dpi.
Логи, тестовые сохранения и снимки интерфейса лежат в локальном
`Q=.local/multi-campaign-review/mc-i05`.
Системный диалог ANR `com.android.systemui` при первом запуске эмулятора
закрыт до контрольных действий в приложении.

| Проверенный файл | SHA-256 |
| --- | --- |
| Debug APK | `9809179aed091fe6c3db6738b34c87334c19319961a7f28b559def28c467dc03` |
| `data/manifest.json` | `b8fd02f0bad525f83a9cad620eed7843c488ab686503d9d5a5cd5733f7b37882` |
| `data/SHA256SUMS` | `4baf653c3c4b9395f540781b58263e61040ea98b7ab6695b4c7ecc2088023814` |

**PASS.** `audit_public_package.py` проверил точный состав, хэши ресурсов,
каталог, происхождение слов, лицензии и 35 загадок CC0-1.0 в debug APK.
При сборке также прошёл `verifyPrivacyPublication`. `aapt2 dump xmltree`
подтвердил привязку правил в манифесте APK. Правила Android 12+ разрешают
для переноса устройств только `files/datastore/progress.json`.
Проверяемый APK предназначен для приёмки debug. [Правила переноса](../../app/src/main/res/xml/data_extraction_rules.xml)

## Достижимость и прямой smoke

**PASS.** `InstalledCampaignDatasetTest` заново прогнал утверждённые
свидетель-наборы через ядро. Все 45 уровней при R=M пройдены, финалы
достигнуты с 28/28, 52/52 и 61/61 звездой. Загадки совпали с наборами
целей T4 и их правами. XML результата — `Q/witnesses.xml`.
Свидетели покрывают T8, T9, три задания T5 на два ответа и десять T6
в семи темах. Среди тем животных, еды и профессий также проверены спорт,
одежда, семья и музыка.

**PASS.** На штатных экранах Android проверены карты и селектор
Обычная → Короткая → Длинная → Обычная с разным прогрессом. На L1 Обычной
двухбуквенное «ми» появилось в найденных без звезды, задания, платной
подсказки или достижения. Из тех же букв исходника можно набрать «вч», но
словарь его отклонил, и файл состояния совпал побайтово. На L1 Короткой
шесть слов от четырёх букв открыли L2 и дали «Без подсказок». На L2 слово
«бедро» принято в задачу на длину. На L1 Длинной слово «кино» сохранилось
при повороте в альбомную ориентацию и обратно.

**PASS.** После `am force-stop` и холодного запуска сохранились выбранная
Длинная, карта и все три слота. Затем на выделенном эмуляторе сохранение
скопировано через ADB, тестовое хранилище приложения очищено и в чистое
хранилище возвращён только `files/datastore/progress.json`. После запуска
Длинная снова открылась с правильным счётчиком. Файл со всеми тремя
слотами, включая контрольные слова «ми», «бедро», «кино», совпал до и после
копирования. SHA-256 `525252f7bdde7c86c6339d07ac8fb0a8a55bb3d594ece030c426c6e95daba3f8`.
Снимки интерфейса и оба файла сохранены в `Q`.

## Инструментальный прогон на эмуляторе

**PASS.** Контрольный прогон на `emulator-5562` завершился `OK (126 tests)`
за 173.175 с без ошибок: 15 классов, из них 53 теста сохранений и 73 UI.
Лог `Q/instrumentation.log`, состав выборки `Q/instrumentation.selection`.
Полный набор из 408 Android-тестов проходил на MC-I04; для приёмки
выбраны классы сохранений, кампанийного journey и представления.

Покрытие пунктов чек-листа фактическими тестами прогона:

- **L12/L15:** `InstalledCampaignProgressTest.installedAssetsAndProgressSurviveReopeningTheSameVersion`
  — «проблема» и «документ» не назначаются целями T3, обычный ввод
  принимается без зачёта T3, T4 L12 требует «ракета» и «билет»,
  толкование исключённого слова в комплект не входит.
- **Две буквы:** `GameSubmissionUiTest.twoLetterAnswersCountOnlyInGeneralStatisticsAndSurviveReload`.
- **NO_HINTS и награды:** `CampaignProgressRepositoryTest.twoFreeT4HintsAllowNoHintsAfterRestartAndReconciliation`,
  `achievementsAreGrantedInAnswerTransactionAndNeverRepeated`,
  `achievementsSurviveFileReopenAndSourceReplacementIndependentlyPerLevel`.
- **Ожидаемая и неудачная запись:** `CampaignProgressRepositoryTest.writeFailureDoesNotPublishAnswerStarsUnlockOrHintCostAndRetrySucceeds`,
  `cancellationWhileAnswerWaitsForCommitCannotLoseAcceptedWrite`,
  `explanationAndFinaleFlagsAreCommittedOnceAndFailureAllowsRetry`;
  `CampaignSelectionCoordinatorTest.badDescriptorAndBrokenProgressLeaveTheCurrentSessionAndPreserveTargetBytes`;
  `CampaignProgressSlotsTest.delayedAndRetriedWritesKeepTheirSlotAfterSelectionChanges`;
  `StatsScreenTest.loadingReadErrorAndUnavailableCampaignDoNotPretendToBeZero`.
- **Смена кампаний и карта:** `CampaignSessionUiTest.switchOpensRecommendedMapAndRestoresItsPositionAndGame`,
  `victoryIsNamedAndDoesNotReplayAfterRestorationOrSwitch`;
  `CampaignSelectionCoordinatorTest.rapidRequestsWaitForOldOperationAndPublishOnlyAfterDurableSelection`,
  `failureOfGameSavePreventsSwitchUntilExplicitRetry`; прокрутка —
  `StatsScreenTest.togglingOneCardKeepsNeighborExpansionAcrossScrolling`,
  положения карт зафиксированы в дампах `Q/*-map*.xml`.
- **Настройки:** `ProgressRepositoryTest.inputModeDefaultsToTouchAndSurvivesReopenReconciliationAndCampaignReset`,
  `CampaignProgressSlotsTest.progressArchivesAndSharedSettingsTravelInOneFileAndResetOnlyTheirSlot`.
- **Обе темы, крупный шрифт и узкий экран:** `PaletteApplicationTest` (4 теста),
  `CampaignSessionUiTest.campaignsRemainReachableInDarkThemeAtLargeFontAndSmallSize`,
  `StatsScreenTest.fifteenLevelsKeepStageNamesAndLayoutAt320DpWithDoubleFont`,
  `CampaignGameUiTest.hintTaskChoicesWrapAt320To411DpAndBothFontScales`,
  `LevelsLayoutTest.achievementCountMovesBelowStarsAtLargeFontOnNarrowCard`.

## Финалы на установленном пакете

**PASS.** Для проверки UI подготовлены три тестовых сохранения из
утверждённых свидетель-наборов. В каждом отложен один ответ последнего
уровня, поэтому до ввода не хватало ровно одной звезды. Реальный ввод
через буквенные плитки открыл три именованных финала.

| Кампания | Последний уровень | Контрольное слово | Звёзды до и после |
| --- | --- | --- | --- |
| Короткая | 10, «библиотекарь» | корабль | 27 → 28 |
| Обычная | 15, «документалист» | монета | 51 → 52 |
| Длинная | 20, «профессионал» | пила | 60 → 61 |

Снимки `Q/*-frame-*.png` фиксируют салюты. После закрытия, перезапуска
процесса и повторного входа в последний уровень ни диалог, ни салют не
повторились. Флаги закрытия подтверждены в соответствующих слотах.

**PASS.** В «Статистике» подтверждён именованный сброс Короткой. На её карте
после сброса 0/28, прогресс удалён только из её слота. Записи Обычной и
Длинной побайтово совпали до и после. Для проверки повторного финала
предфинальный тестовый снимок возвращён только в Короткую. «Корабль» снова
вызвал финал 28/28 с салютом. После подтверждения и перезапуска финал
снова не повторился. [Регрессии сброса и файла прогресса](../../app/src/androidTest/kotlin/com/example/sostavslova/data/CampaignProgressSlotsTest.kt)

## Воспроизведение

```bash
Q=.local/multi-campaign-review/mc-i05
bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :core:test \
  --tests '*InstalledCampaignDatasetTest' --rerun --console=plain
(cd data && sha256sum --quiet --strict -c SHA256SUMS)
python3 tools/audit_public_package.py --apk app/build/outputs/apk/debug/app-debug.apk \
  --profile debug --output "$Q/debug-apk-audit.json"
adb -s emulator-5562 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5562 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5562 shell am instrument -w -r \
  -e class "$(cat "$Q/instrumentation.selection")" \
  io.github.volmir.wordscombination.test/com.example.sostavslova.WordsTestRunner
```

Для smoke использованы обычные экраны debug APK. Действия через `adb shell
input`, результаты через `uiautomator dump` и `screencap`. Подготовленный
предфинальный прогресс и перенос исходного сохранения обслуживались через
`adb run-as` на выделенном эмуляторе. Результат переноса проверен по байтам
и по карте приложения.

## Пределы приёмки

**NOT RUN.** Системный перенос между двумя физическими телефонами и
проверка конкретного OEM-транспорта. На API 36 воссоздано восстановление
после копирования разрешённого файла, а правила включения подтверждены в
скомпилированном APK. Доступность проверена через семантику и системное
дерево Android. Отдельный сеанс с TalkBack на стенде не проводился.

**NOT RUN.** Ручной обход экрана «Настройки», ручное переключение обеих
тем и ручная проверка малого экрана на стенде: по решению эти пункты
закрываются только автоматическим покрытием прогона (список в разделе
«Инструментальный прогон»), ручной сценарий не выполнялся.

Релизная подпись, публикация, теги и магазины относятся к отдельному этапу.

## Повторная проверка при возобновлении

Задача возобновлена после сбоя оркестратора. Код, данные и тесты не менялись:
`git status` содержит только два отчёта MC-I05, HEAD `3ff1a21`, запись MC-I04
в журнале — `gate=passed`. Артефакты первичного прогона сохранены; ниже —
независимо повторённые проверки.

- `(cd data && sha256sum --quiet --strict -c SHA256SUMS)` — OK; SHA-256 APK,
  `data/manifest.json` и `data/SHA256SUMS` совпали с таблицей выше.
- `python3 tools/audit_public_package.py --profile debug` — exit 0,
  `MECHANICAL_CHECKS_PASS_PUBLIC_RELEASE_BLOCKED`, те же хэши, покрытие
  T3/T4/T6 и 35 загадок CC0-1.0.
- `:core:test --tests '*InstalledCampaignDatasetTest' --rerun` — BUILD
  SUCCESSFUL, 1 тест, 0 падений; 45 уровней, 28/52/61 звезда.
- Instrumentation повторена на заново поднятом `emulator-5562`
  (AVD `pf36`, API 36, та же выборка `Q/instrumentation.selection`):
  `OK (126 tests)` за 282.896 с, exit 0. Длительность отличается от
  первичных 173.175 с из-за другого AVD и разрешения; состав и результат
  выборки совпали.
- Живой smoke debug APK: приложение запускается, меню «Кампании» показывает
  Короткую `0/28`, Обычную `0/52` и Длинную `0/61`.

Ручные сценарии, снимки и оценка владельца относятся к первичному прогону
и подтверждению, зафиксированным выше; при возобновлении они не
переигрывались. Пределы приёмки не изменились.

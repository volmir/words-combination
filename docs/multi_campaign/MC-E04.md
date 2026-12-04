# MC-E04. Двухбуквенные находки в Android

## Входы

Рабочий HEAD `22fc5767564e87d0dc03237ed6a0456f94738eff`. В журнале у
MC-E03 записан `gate=passed`. SHA-256 отчёта MC-E03
`b1114662c0063a656adbbedf14f23c51c003f0df341541894da478c410ab62a6`.
Рабочее дерево на входе было чистым.
[MC-E03](MC-E03.md) · [Журнал](../../orchestrator/PROGRESS.md)

Двухбуквенная политика сверена с глобальным контрактом, §8 концепции,
§4 аудита и решением владельца. SHA-256 решения
`c7db434ab86cfcb5db8e4e443d958ddb3546ab2c212727184a7a3232f817dc2a`.
[Контракт](../../orchestrator/TASKS.md) · [Концепция](../MULTI_CAMPAIGN_CONCEPT.md) ·
[Аудит](../MULTI_CAMPAIGN_AUDIT.md) · [Решение владельца](MECHANICS_DECISION.json)

| Установленный вход | SHA-256 |
| --- | --- |
| [Словарь](../../data/words.txt), 19 770 слов, минимум 3 буквы | `abea4d01108759ba9582cebf60ac8eafbeb739624248d4f96de8e46d87dc776a` |
| [Кампания](../../data/campaign.json) | `18b41d80c8a113ff59e7992d9b333dd131ccabc2143e3f8e08e9b88ed4ef6a5e` |

## Изменения

- После принятия двухбуквенного слова Android подтверждает запись в найденные
  и поясняет, что такая находка не продвигает задания. Плитки и клавиатура
  используют общий путь отправки через `GameViewModel` и `WordRepository`.
  Для сообщения используется тот же нижний порог, что и при зачёте в ядре.
  [GameViewModel](../../app/src/main/kotlin/com/example/sostavslova/ui/game/GameViewModel.kt) ·
  [TaskRules](../../core/src/main/kotlin/com/example/sostavslova/core/TaskRules.kt)
- Подпись счётчика слов от четырёх букв относится к заданиям на число слов
  и на первую букву. Общие итоги, карточки заданий и ближайшая долевая
  цель используют уже раздельные расчёты ядра. «Статистика» поясняет состав
  общего итога. В правилах указан минимум ввода в две буквы и минимальная
  длина слова для начисления запаса подсказок в три буквы.
  [Строки](../../app/src/main/res/values/strings.xml)
- Синтетический сценарий проверяет начальное состояние, плитки, нормализацию
  регистра и ё→е с клавиатуры, плохое слово и повтор, живую область баннера,
  неизменный прогресс заданий и долевой цели, запас подсказок на границе
  начисления, список находок после повторного открытия DataStore и общий итог.
  [GameSubmissionUiTest](../../app/src/androidTest/kotlin/com/example/sostavslova/ui/game/GameSubmissionUiTest.kt)

Формат сохранений прежний. `data/` и установленные производственные assets
побайтово совпадают с ACH-09. Результат доступен следующим задачам движка
и итоговой приёмке, общий словарь устанавливается в MC-I02.

## Проверки

| Проверка | Результат |
| --- | --- |
| `bash gradlew :core:test --tests 'com.example.sostavslova.core.WordLengthRulesTest' --console=plain` | PASS, 8 тестов, включая отбор и восстановление целей подсказок |
| `bash gradlew :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin :app:lintDebug :core:test :app:assembleDebug :app:assembleDebugAndroidTest --console=plain` | PASS, 303 теста ядра, обе сборки и проверка лицензий. Lint — 0 ошибок, 15 предупреждений по существующим ресурсам. |
| `adb shell am instrument`, эмулятор API 36 в светлой теме | PASS, 52 теста из `GameSubmissionUiTest`, `FoundWordsSectionTest`, `GameLayoutTest`, `GameTouchInputTest`, `StatsScreenTest`, `StatsLayoutTest`, `RulesScreenTest` и `WordRepositoryTest` |
| `adb shell am instrument`, синтетический сценарий MC-E04 в тёмной теме, эмулятор API 36 | PASS, 1 тест |
| `python3 tools/check_docs.py`, проверка чисел SPEC и `git diff --check` | PASS |

Первый запуск Android-сборки остановился на проверке лицензий из-за
недостающих POM в локальном Gradle-кэше. В кэш восстановлены
`androidx.tracing:tracing:1.0.0` и
`org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.7.3` из Maven
после проверки SHA-256 по `legal/RUNTIME_LIBRARIES.json`. Повторная
проверка лицензий прошла. Штатный gate выполняет оркестратор.

Полный набор Android-инструментальных тестов и ручной обход с TalkBack
не запускались. Автоматический сценарий проверил содержание live region
и описание плиточного поля. Восстановление проверено новой ViewModel и
новым экземпляром DataStore на том же файле после закрытия старых экземпляров.

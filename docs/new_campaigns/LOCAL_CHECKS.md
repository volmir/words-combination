# Локальные проверки проекта

Запускайте команды из корня репозитория. Профили `--check` — существующие
команды из `orchestrator/config.json`; их состав можно сверить командой
`bash orchestrator/run.sh --check --help`.

## Автоматические проверки

```bash
bash orchestrator/run.sh --check core          # весь набор тестов :core
bash orchestrator/run.sh --check tools         # unittest для tools/tests
bash orchestrator/run.sh --check android       # Kotlin app, lint, компиляция androidTest
bash orchestrator/run.sh --check data          # лицензии данных и :core:test
bash orchestrator/run.sh --check docs          # проверка документов и чисел кампаний
bash orchestrator/run.sh --check orchestrator  # тесты самого оркестратора
bash orchestrator/run.sh --check full          # tools, orchestrator, :core:test, assembleDebug
bash orchestrator/run.sh --check release       # assembleRelease
```

Для Android нужен JDK 21, Android SDK с платформой 36 и Build Tools 36.0.0;
Gradle Wrapper сам загружает Gradle. Если SDK установлен не по пути из
`local.properties`, задайте `ANDROID_HOME` или `ANDROID_SDK_ROOT` для своего
SDK. Python-проверки требуют Python 3.10+ и работают без сторонних пакетов.

Профиль `android` компилирует `androidTest`, но не запускает его. Исполнение
проверяется отдельно на подключённом устройстве или запущенном эмуляторе:

```bash
adb devices -l
bash ./gradlew :app:connectedDebugAndroidTest --console=plain
```

В списке ADB должен быть доступный `device`, а не `offline` или пустой список.
Без такого стенда instrumentation считается **не проверенным**, даже если
`compileDebugAndroidTestKotlin` прошёл. Компиляцию можно выполнить отдельно:
`bash ./gradlew :app:compileDebugAndroidTestKotlin --console=plain`.

## Ручная проверка кампаний

Проводите на отдельной тестовой установке по [QA-чек-листу](../QA_CHECKLIST.md),
сверяя кампании с [установленным пакетом BAL-P02](../campaign_balance/BAL-P02.md).
Обязательный минимум:

- чистый запуск открывает Короткую; старый профиль одной кампании и сохранённый
  выбор восстанавливают Обычную или выбранную кампанию;
- открыть карту каждой из пяти кампаний и начать уровень; сверить порядок и
  размеры (уровни/задания): Короткая 10/28, Обычная 15/49, Длинная 20/61,
  «Путешествие по темам» 10/10, «Девять испытаний» 9/9;
- заработать слово, звезду и шаг платной подсказки, переключить кампанию,
  перезапустить приложение и убедиться, что прогресс, статистика и подсказки
  остались в своём слоте; проверить сброс только выбранной кампании;
- пройти кампанию до всех звёзд: проверить открытие «Мастера», однократный
  финал, повторный вход и возможность продолжить поиск слов;
- проверить правила и экран «Об игре», офлайн-работу, обе темы, ширину 320 dp
  и масштаб шрифта 200%.

Эти сценарии являются ручной приёмкой и не заменяются зелёными JVM-, lint-,
compile- или instrumentation-тестами. Фиксируйте отдельно командные результаты,
устройство/API и непроверенные пункты.

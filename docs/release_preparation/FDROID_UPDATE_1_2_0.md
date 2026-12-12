# REL2-FD01 — подготовка обновления F-Droid MR !58000 до 1.2.0 (8)

## Результат обновления от 2026-12-12

[MR !58000](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/58000) указывает
на единственную сборку 1.2.0 (8), исходный коммит `c2fd1e61e7e930956b1245837314b5f91d4aaaca`.
[Коммит рецепта](https://gitlab.com/volmir561/fdroiddata/-/commit/50194df48946fd519a5a6c9b086e46eb194768b9)
меняет один YAML. Внутренняя копия совпадает с файлом в MR.

Локально прошли `rewritemeta`, `lint`, `checkupdates`, scanner и тестовая
сборка F-Droid на fdroidserver `4fec67d28e7a2517f1ee594181ec5635bd809273`,
ruamel.yaml 0.18.10 и JDK 21. [CI](https://gitlab.com/volmir561/fdroiddata/-/pipelines/3190528905)
прошёл 9 из 9 задач. Все пять Reports содержат только 6 информационных записей.
Локальный и [независимый CI APK](https://gitlab.com/volmir561/fdroiddata/-/jobs/18916050622)
совпали с неподписанным APK релиза по SHA-256
`642c20bd7f8d957c98798c875016ac017d446fb713c5e385242bf1d763ae59c9`.
Перенос подписи с публичного APK и сверка словарного provenance прошли.

Заявка открыта для решения сопровождающих F-Droid. Пункт Inclusion Policy
оставлен открытым, остальные 27 пунктов проверены.

## Подготовительный снимок от 2026-12-08

На момент снимка был опубликован GitHub APK 1.1.1 (7), и открытая заявка
указывала на него. Были подготовлены порядок действий, diff рецепта и черновик
описания. Действующий процесс описан в
[RELEASE_PROCESS.md](../RELEASE_PROCESS.md).

## Проверенные входы

| Результат | Проверка |
|---|---|
| PASS | В журнале REL2-VER01 и REL2-MEDIA01 прошли gate. В исходниках на `31bba732d3f0946e4d0ee9588a417b86dc0e4925` Gradle задаёт `1.2.0`, код `8`, ID `io.github.volmir.wordscombination`. В Fastlane есть описания, `changelogs/8.txt` и по пять скриншотов в `en-US` и `ru-RU`. Иконка в `en-US`. Источники проверены по дереву и [отчёту о версии](REL2-VER01.md) и [отчёту о медиа](REL2-MEDIA01.md). |
| PASS | BAL-P02 по [манифесту](../../data/manifest.json) и [спецификации](../SPEC.md). Короткая 10/3/28/4, Обычная 15/6/49/16, Длинная 20/5/61/13 (уровни / визуальные группы / задания-звёзды / загадки T4). Всего 45 уровней, 138 заданий, 33 загадки, 19 856 слов. В `AchievementRules.kt` семь активных видов. SHA-256 манифеста `6069d176465629081eefc25c5a49f95139e071172eb039e40317fdcb35728e79`. |
| PASS | `git tag --list 1.2.0`, `git ls-remote --tags origin 'refs/tags/1.2.0*' 'refs/tags/1.1.1*'`, `gh release list` и `gh release view 1.1.1`. Тега 1.2.0 локально и в origin нет, последний опубликованный GitHub Release — 1.1.1, commit `bfeec0e6d67a2972622416d75abb3cd066562318`. |
| PASS | `curl -fsSL`, `sha256sum`, `aapt dump badging`, `apksigner verify --verbose --print-certs` и чтение `META-INF/version-control-info.textproto` для публичного APK 1.1.1 по `Binaries` из [текущего рецепта](../fdroiddata/metadata/io.github.volmir.wordscombination.yml). SHA-256 `43fac7440386d0c8362e3c6e0b934451a2e453c1d89f1b9a8277d3c0c80af593`. Revision совпадает с тегом, пакет и версия 1.1.1 (7) подтверждены, строк `uses-permission` нет. Один подписант и v2, сертификат совпадает с `AllowedAPKSigningKeys`. |
| PASS | В реальной копии fdroiddata `git status --short --branch`, `git branch -vv`, `git remote -v`, `git rev-parse HEAD`. Чистая ветка `new-app-wordscombination`, HEAD `41d671864b66d11895313a7f4316a657e81ba4f0`. Origin — `https://gitlab.com/volmir561/fdroiddata.git`, upstream — `https://gitlab.com/fdroid/fdroiddata.git`. `cmp` подтвердил побайтовое совпадение YAML с [внутренней копией](../fdroiddata/metadata/io.github.volmir.wordscombination.yml), SHA-256 `0abe538ac3fb03b28860f6129391dc1e321b6733b09f4113fe28344dd7a62cfb`. |
| PASS | `python3 tools/check_fdroid_submission_candidate.py --metadata /var/www/fdroiddata-words-combination-mr58000/metadata/io.github.volmir.wordscombination.yml` вернул `FDROID_STATIC_CANDIDATE_PASS_EXTERNAL_BUILD_NOT_VERIFIED` для 1.1.1 (7), пригодность по Inclusion Policy `NOT_CONFIRMED`. `python3 -m unittest tools.tests.test_fdroid_submission_candidate` — 20 тестов. |

### GitLab на момент проверки

- GET проекта `36528`, MR `58000`, его `diffs` и `discussions`, ветки
  проекта `88705714` и текущего шаблона через REST API. MR открыт из публичного
  форка `volmir561/fdroiddata:new-app-wordscombination` в `fdroid/fdroiddata:master`.
  Ветка не защищена. GitLab подтверждает тот же HEAD и байты YAML, что и
  локально. Changes
  содержит только `metadata/io.github.volmir.wordscombination.yml`. В описании
  28 пунктов, из них 27 отмечены, Inclusion Policy открыт. API использован как
  источник свежих данных, поскольку кэш страницы Changes показывал старую редакцию.
  [MR](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/58000) ·
  [Шаблон включения](https://gitlab.com/fdroid/fdroiddata/-/blob/master/.gitlab/merge_request_templates/Default.md)
- В обсуждениях ревьювер просит обновлять эту заявку при появлении новой версии,
  убрать дублирующий summary и MaintainerNotes, использовать JDK 21 buildserver.
  Более ранние замечания требуют автоматического обновления, отсутствия
  `WebSite`, `output` и `DependencyInfoBlock`. Отзыв о первом уровне на
  Redmi Note 14 Pro+ относится к старому APK.
  [Просьба обновлять MR](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/58000#note_4275830213) ·
  [Отчёт по замечаниям](../fdroiddata/FDROID_REVIEW_2026_11_25.md)
- GET jobs через авторизованный `glab api` подтвердил **9/9 success** для
  pipeline **3112340029** и текущего SHA fdroiddata. В свежеполученном trace
  job 18349285873 есть сборка из `bfeec0e6d67a2972622416d75abb3cd066562318`,
  исключение одного provenance gzip, удаление четырёх конкретных QA ZIP и
  успешное сравнение с reference APK. APK из артефакта job и уже лежавший
  локально `tmp/io.github.volmir.wordscombination_7.apk` оба имеют SHA-256
  `91d8b2f812ba1a533ae8dc4f0b0d337b63845e5173af249a5abe093b472b7b15`.
  `apksigcopier compare --unsigned` повторён для обоих относительно заново
  скачанного публичного APK 1.1.1, оба сравнения прошли.
  [Pipeline](https://gitlab.com/volmir561/fdroiddata/-/pipelines/3112340029) ·
  [Build job](https://gitlab.com/volmir561/fdroiddata/-/jobs/18349285873)
- **NOT RUN** — повторная оценка содержимого пяти codequality Reports 1.1.1.
  API jobs подтверждает пять записей с типом `codequality`. Попытки скачать
  обычные архивы jobs только с Reports вернули HTTP 404. Содержимое прежних
  Reports описано в историческом [отчёте ревью](../fdroiddata/FDROID_REVIEW_2026_11_25.md).
  Для проверки через авторизованный интерфейс открыть Reports MR и ссылки jobs
  своего pipeline, например
  [check apk](https://gitlab.com/volmir561/fdroiddata/-/jobs/18349285881).
- **NOT RUN** — свежие локальные команды fdroidserver для 1.1.1. `fdroid`
  в PATH отсутствует, проверка выполнялась read-only. Команды для владельца
  приведены ниже, для повтора 1.1.1 использовать чистую отдельную копию
  проверенного HEAD fdroiddata, `ReleaseCode=7` и публичный APK 1.1.1.
  **NOT RUN** для 1.2.0 — verified export, публикация, валидация реального YAML,
  сборка и CI/Reports. Новый релизный тег и публичный APK ещё отсутствуют.

**PASS** — `python3 tools/check_docs.py`, `git diff --check`,
`python3 tools/check_privacy_publication.py` и 28 тестов модулей
`tools.tests.test_privacy_publication` и `tools.tests.test_fdroid_submission_candidate`.

Сверены формат рецепта и обновлений, схема локализованных материалов,
проверка воспроизводимости переносом подписи и требования к исходникам,
правам и сопровождению. Quality §6 требует три месяца публичной активной
разработки либо подтверждённое исключение. Android-реализация прослеживается
от 2026-11-04, более ранняя история относится к веб-приложению. Решение
сопровождающего и основания для исключения пока не подтверждены.
[Inclusion Policy](https://f-droid.org/docs/Inclusion_Policy/) ·
[Quick Start](https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/) ·
[Build Metadata](https://f-droid.org/docs/Build_Metadata_Reference/) ·
[Reproducible Builds](https://f-droid.org/docs/Reproducible_Builds/) ·
[Contribution guide](https://gitlab.com/fdroid/fdroiddata/-/blob/master/CONTRIBUTING.md) ·
[Шаблоны YAML](https://gitlab.com/fdroid/fdroiddata/-/tree/master/templates)

## 1. Выпуск приложения после разрешения владельца

1. Завершить релизную приёмку конкретного дерева, включая права, актуальные
   gates и QA обновления поверх подписанного 1.1.1 с непустым сохранением.
   Сверить состав выпуска с [релизными заметками](RELEASE_NOTES_1_2_0.md)
   и актуальной подборкой Fastlane из [REL2-QA04](REL2-QA04.md).
   Кадр 1 показывает карту чистой установки с кнопкой «Начать игру».
   Кадр 2 показывает игровой экран с компактными подсказками, заданиями
   и счётчиками X/Y.
   Доказательства готовности сверить по
   [текущему отчёту](RELEASE_READINESS_1_2_0.md).
   Записать фактические результаты, включая непроверенные устройства и сценарии.
   Владелец фиксирует финальный коммит, проверяет чистое дерево и повторно
   сверяет, что тег и выпуск 1.2.0 свободны локально и на GitHub.
2. После разрешения на создание тега выполнить в репозитории приложения:

   ```bash
   set -euo pipefail
   test -z "$(git status --porcelain)"
   git tag -a 1.2.0 -m 'Words Combination 1.2.0'
   test "$(git cat-file -t refs/tags/1.2.0)" = tag
   ReleaseCommit=$(git rev-parse 'refs/tags/1.2.0^{commit}')
   test "$ReleaseCommit" = "$(git rev-parse HEAD)"
   ```

   Ожидается объект `tag`. Для рецепта и свидетельств нужен полный SHA
   коммита, на который он указывает. Сверить на этом SHA ID, версию и Fastlane.
3. Подготовить новый абсолютный путь `VerifiedDir` вне checkout и настроить
   четыре переменные подписи в окружении владельца по
   [инструкции подписи](../RELEASE_SIGNING.md). Задать `RELEASE_REPOSITORY`
   в формате `owner/repo` по полю `SourceCode` действующего рецепта и сверить
   его с целевым GitHub-репозиторием публикации. Выполнить локально:

   ```bash
   python3 tools/prepare_verified_release.py --tag 1.2.0 \
     --expected-version-code 8 --output-dir "$VerifiedDir"
   python3 tools/publish_verified_release.py --verified-dir "$VerifiedDir" \
     --github-repo "$RELEASE_REPOSITORY"
   ```

   Штатный экспорт собирает два независимых полных клона тега по разным
   абсолютным путям, offline, без build cache, daemon, локального
   `keystore.properties` и секретов в Gradle. Сверить фактическую JVM Gradle
   (JDK 21), два unsigned SHA-256, revision и версию. Один из этих APK
   подписывается прежним ключом владельца. Проверить совпадение сертификата
   с рецептом, наличие v2 и перенос подписи на второй unsigned APK
   через `apksigcopier`. Использовать только экспорт со
   `SHA256SUMS.txt` и `reproducibility-evidence.json`. Ключ остаётся у владельца.
4. После отдельного разрешения на публикацию отправить согласованный коммит
   и тег без force-push. Проверить `git ls-remote` для
   `refs/tags/1.2.0^{}`, совпадение с `ReleaseCommit` и поддержку
   `gh release create --verify-tag`. Затем выполнить:

   ```bash
   python3 tools/publish_verified_release.py --verified-dir "$VerifiedDir" \
     --github-repo "$RELEASE_REPOSITORY" --publish
   ```

   Требуется `publication-verification.json` со статусом
   `PUBLIC_DOWNLOAD_VERIFIED`. Скрипт сам скачивает публичный APK и
   перепроверяет подпись и SHA. Дополнительно скачайте его для проверок F-Droid
   тем же публичным URL без авторизации в новый абсолютный каталог
   `EvidenceDir` вне репозиториев и проверьте байты:

   ```bash
   PublicApk="$EvidenceDir/WordsCombination-v1.2.0.apk"
   PublicApkUrl="https://github.com/$RELEASE_REPOSITORY/releases/download/1.2.0/WordsCombination-v1.2.0.apk"
   curl -fsSL "$PublicApkUrl" -o "$PublicApk"
   cmp "$PublicApk" "$VerifiedDir/WordsCombination-v1.2.0.apk"
   sha256sum "$PublicApk"
   python3 tools/verify_reproducible_release.py --signed "$PublicApk" \
     --unsigned "$VerifiedDir/unsigned-2.apk" --sha256sums "$VerifiedDir/SHA256SUMS.txt"
   ```

   Сравнить SHA с локальным экспортом и публикационным свидетельством. При
   расхождении, ошибке загрузки или проверки остановиться до изменения рецепта
   и MR. Существующий тег, релиз и APK сохраняются для разбора.

## 2. Рецепт и проверки в существующей ветке

После успешной проверки публичного APK и разрешения на обновление MR сверить
GET MR, Changes, discussions и `git ls-remote origin refs/heads/new-app-wordscombination`.
Убедиться, что проверяемая ветка соответствует MR и чиста. Внести изменения
в её реальный YAML. Ниже diff по смыслу, метка `<RELEASE_COMMIT>` заменяется
фактическим 40-символьным значением `ReleaseCommit` из опубликованного тега.

```diff
 Builds:
-  - versionName: 1.1.1
-    versionCode: 7
-    commit: bfeec0e6d67a2972622416d75abb3cd066562318
+  - versionName: 1.2.0
+    versionCode: 8
+    commit: <RELEASE_COMMIT>
     subdir: app
     gradle:
       - yes
@@
-CurrentVersion: 1.1.1
-CurrentVersionCode: 7
+CurrentVersion: 1.2.0
+CurrentVersionCode: 8
```

До merge остаётся одна актуальная запись Builds без `disable`. Путь YAML
и application ID `io.github.volmir.wordscombination` прежние.
`Binaries` сохраняет точное значение из реального YAML с шаблоном
`/releases/download/%v/WordsCombination-v%v.apk`.
`AllowedAPKSigningKeys` —
`a10cdd4ff4000673f14db9fe4a814f8bbd63b6e2007f5f38b1fe5cfb7310f353`.
Сохранить `AutoUpdateMode: Version`, `UpdateCheckMode: Tags` и
`scanignore` только для `data/word_sources.jsonl.gz`. SHA-256 provenance
BAL-P02 `2006383bddf57fcaa55ea52559d7fdf56561712956d661ae10ad0f80540c12a5`
сверен с манифестом и файлом. При выпуске повторить сверку на теге и в APK.
Provenance требуется проверкам лицензий и синхронизации assets.

Четыре пути `scandelete` в `docs/qa/pre04-17/` —
`gradle-report.zip`, `manual-witness.zip`, `remote-manual-witness.zip`,
`verification-logs.zip`. Удаление каждого scanner зафиксировано в trace
1.1.1, архивы в дереве 1.2.0 по сравнению с 1.1.1 не менялись.
Перед отправкой сверить наличие файлов в теге, отсутствие зависимости сборки
от них и сообщения актуального scanner для каждого пути. Для тега 1.2.0 scanner
также требует удалить два архива из `tools/tests/fixtures/` —
`short15-all-stars-v1.tar.gz` и `short15-release-v1.tar.gz`. Их читает набор
Python-тестов. Рецепт перечисляет оба файла целиком, а валидатор сверяет их
наличие с деревом тега. Локальная пересборка и сравнение с публичным APK
подтверждают, что эти архивы не нужны сборке. Оставить scanner и проверки
лицензий включёнными.
Сохранить Fastlane источником текстов, без `Name`, `Summary`, `Description`,
локальных `summary.txt` и `MaintainerNotes`. JDK 21 даёт buildserver.
`sudo` и Java `prebuild` в рецепте отсутствуют.

### Последовательная локальная проверка

Запускать по очереди с `set -euo pipefail` и сохранять реальные журналы вне
репозиториев. Для локального запуска задать `JAVA_HOME` на установленный
JDK 21 и добавить `$JAVA_HOME/bin` в `PATH`. Записать `fdroid --version`,
ревизию fdroidserver из окружения запуска, версию ruamel.yaml из Python этого
же окружения, `java -version`, версии Gradle, AGP, Kotlin, SDK/build tools,
`apksigner version` и `apksigcopier --version`. Сверить инструментальные
версии с конфигурацией и trace актуального CI. Прежний CI использовал trixie,
fdroidserver `fc2c86473e66a44fc641f403c338a8b2cccfad88` и ruamel.yaml 0.18.10.
Фактическую JVM Gradle сверить по журналу Gradle/daemon.

```bash
set -euo pipefail
AppRepo=/var/www/words-combination
FdroidRepo=/var/www/fdroiddata-words-combination-mr58000
AppId=io.github.volmir.wordscombination
ReleaseCode=8
Recipe="metadata/$AppId.yml"

cd "$AppRepo"
python3 tools/check_fdroid_submission_candidate.py --metadata "$FdroidRepo/$Recipe" \
  | tee "$EvidenceDir/static-candidate.json"
cd "$FdroidRepo"
fdroid rewritemeta "$AppId" 2>&1 | tee "$EvidenceDir/rewritemeta.log"
sha256sum "$Recipe" > "$EvidenceDir/recipe.sha256"
fdroid rewritemeta "$AppId"
sha256sum -c "$EvidenceDir/recipe.sha256"
fdroid lint "$AppId" 2>&1 | tee "$EvidenceDir/lint.log"
fdroid checkupdates --auto --allow-dirty "$AppId" 2>&1 | tee "$EvidenceDir/checkupdates.log"
sha256sum -c "$EvidenceDir/recipe.sha256"
fdroid scanner --exit-code "$AppId:$ReleaseCode" 2>&1 | tee "$EvidenceDir/scanner.log"
fdroid build -v -l --test "$AppId:$ReleaseCode" 2>&1 | tee "$EvidenceDir/build.log"
```

Перед сборкой проверить, что в `tmp` нет старого вывода для этого versionCode.
Если остался от предыдущей попытки, сохранить его с логами вне рабочей копии
и повторить в чистом build-окружении. По выводу `checkupdates` подтвердить
выбор 1.2.0 (8) и полный SHA, по scanner — точные исключения и отсутствие
неразобранных находок. По логу сборки подтвердить успех для этого SHA и версии,
а также успешное сравнение со скачанным reference APK. Взять свежий unsigned
APK из пути, указанного в логе, обычно `tmp/${AppId}_${ReleaseCode}.apk`.

```bash
FdroidApk="$FdroidRepo/tmp/${AppId}_${ReleaseCode}.apk"
aapt dump badging "$FdroidApk"
aapt dump permissions "$FdroidApk"
aapt dump badging "$PublicApk"
aapt dump permissions "$PublicApk"
unzip -p "$FdroidApk" META-INF/version-control-info.textproto
unzip -p "$PublicApk" META-INF/version-control-info.textproto
for CheckedApk in "$FdroidApk" "$PublicApk"; do
  unzip -p "$CheckedApk" assets/word_sources.jsonl | sha256sum
done
git -C "$AppRepo" show "$ReleaseCommit:data/word_sources.jsonl.gz" | gzip -dc | sha256sum
sha256sum "$FdroidApk" "$VerifiedDir/unsigned-2.apk" "$PublicApk"
apksigner verify --verbose --print-certs "$PublicApk"
apksigcopier compare --unsigned "$PublicApk" "$FdroidApk"
python3 "$AppRepo/tools/verify_reproducible_release.py" --signed "$PublicApk" \
  --unsigned "$FdroidApk" --sha256sums "$VerifiedDir/SHA256SUMS.txt"
```

Сверить application ID, версию, revision, разрешения, provenance в assets,
размеры APK/ABI, отсутствие DependencyInfoBlock по APK scanner, v2 и
сертификат владельца. При отличии unsigned SHA или неудаче сравнения
разобрать фактические входы, версии и логи до отправки. Сам по себе код
возврата F-Droid не подтверждает наличие свежего APK.

### Отправка и независимая проверка

- Просмотреть `git status --short --branch`, `git diff --check`,
  `git diff --name-only` и `git diff -- "$Recipe"`. После повторной проверки
  реального YAML сделать один коммит только этого файла в
  `new-app-wordscombination`. На чистом дереве повторить
  `fdroid checkupdates --auto "$AppId"` без `--allow-dirty` и убедиться,
  что SHA YAML и дерево не меняются. Проверить содержимое коммита через
  `git show --stat HEAD` и убедиться, что удалённая ветка осталась на
  ранее проверенном родителе этого коммита.
- Отправить обычным push в `origin` существующей ветки. При non-fast-forward
  сверить изменения с владельцем. Force-push и rebase без необходимости
  исключены. MR остаётся !58000, merge выполняет сопровождающий. Синхронизировать
  [внутреннюю копию](../fdroiddata/metadata/io.github.volmir.wordscombination.yml)
  только после фактического изменения real YAML и сверки его с Changes
  обновлённого MR. Проверить `cmp` и статическим валидатором оба файла.
- Получить новый HEAD MR и `head_pipeline` через GET. Подтвердить совпадение
  SHA, собрать список jobs и проверить все обязательные jobs, их логи и
  реальные Reports. Скачать unsigned APK именно из нового build job,
  проверить те же поля и сравнить с публичным APK через
  `apksigcopier compare --unsigned`. При недоступности job или Reports
  оставить соответствующий пункт открытым и записать причину. Pipeline
  3112340029 и его Reports относятся к 1.1.1.

## 3. Описание и чекбоксы через GitLab API после разрешения

Заголовок остаётся `New app: Words Combination`. Сохранить свежее описание
перед редактированием. Перенести все пункты актуального шаблона, включая N/A
с обоснованием. При первом обновлении текста отметить только подтверждённое.
Пока новый CI идёт, два пункта о pipeline и Reports открыты. После получения
доказательств обновить текст вторым PUT. Checkbox GitLab хранится в Markdown
поля `description`. Изменение его состояния отправляется вместе с текстом.
Сверить HEAD, описание и замечания перед каждым PUT. При чужом изменении
перенести его в новую редакцию и проверить diff перед отправкой.
[GitLab Merge Requests API](https://docs.gitlab.com/api/merge_requests/)

Пример последовательности с авторизованным `glab`. `MrBody` — абсолютный
путь к согласованному файлу Markdown вне репозиториев, подготовленному на
основе черновика ниже. `EvidenceDir` берётся из шага публикации. Токен
передаётся через штатную конфигурацию CLI без вывода в журналы.

```bash
set -euo pipefail
MrEndpoint=projects/36528/merge_requests/58000
FdroidHead=$(git -C "$FdroidRepo" rev-parse HEAD)
glab api --hostname gitlab.com "$MrEndpoint" > "$EvidenceDir/mr-before.json"
jq -e --arg sha "$FdroidHead" '
  .state == "opened" and .title == "New app: Words Combination"
  and .source_project_id == 88705714 and .target_project_id == 36528
  and .source_branch == "new-app-wordscombination" and .target_branch == "master"
  and .sha == $sha
' "$EvidenceDir/mr-before.json"
glab api --hostname gitlab.com --paginate "$MrEndpoint/diffs" \
  | jq -se --arg recipe "$Recipe" '
      (add // []) | length == 1 and
      .[0].old_path == $recipe and .[0].new_path == $recipe
    '
glab api --hostname gitlab.com --paginate "$MrEndpoint/discussions" > "$EvidenceDir/discussions.json"
jq -r '.description' "$EvidenceDir/mr-before.json" > "$EvidenceDir/description-before.md"
diff -u "$EvidenceDir/description-before.md" "$MrBody" || test "$?" -eq 1
```

Просмотреть diff отдельно. Код 1 от `diff` означает наличие ожидаемых
изменений. После проверки текста и разрешения на отправку:

```bash
glab api --hostname gitlab.com "$MrEndpoint" > "$EvidenceDir/mr-preflight.json"
diff -u <(jq -S '{id,state,title,sha,description}' "$EvidenceDir/mr-before.json") \
        <(jq -S '{id,state,title,sha,description}' "$EvidenceDir/mr-preflight.json")
jq -n --rawfile description "$MrBody" '{description:$description}' |
  glab api --hostname gitlab.com --method PUT "$MrEndpoint" --input - >/dev/null
glab api --hostname gitlab.com "$MrEndpoint" > "$EvidenceDir/mr-after.json"
jq -e --arg sha "$FdroidHead" --rawfile description "$MrBody" '
  .title == "New app: Words Combination" and .state == "opened"
  and .sha == $sha and .description == $description
' "$EvidenceDir/mr-after.json"
jq -r '.description | split("\n")[] | select(test("^[-*] \\[([ xX])\\]"))' \
  "$EvidenceDir/mr-after.json"
```

Повторно проверить отображение текста и чекбоксов в Overview и единственный
YAML в Changes. Для проверки CI и подготовки второго PUT:

```bash
glab api --hostname gitlab.com "$MrEndpoint" > "$EvidenceDir/mr-ci.json"
jq -e --arg sha "$FdroidHead" '.sha == $sha and .head_pipeline.sha == $sha' \
  "$EvidenceDir/mr-ci.json"
PipelinePath=$(jq -er '.head_pipeline | "projects/\(.project_id)/pipelines/\(.id)"' \
  "$EvidenceDir/mr-ci.json")
glab api --hostname gitlab.com --paginate "$PipelinePath/jobs" > "$EvidenceDir/jobs.json"
jq -sr 'add[] | [.id,.name,.status,.commit.id,
  ([.artifacts[].file_type] | join(","))] | @tsv' "$EvidenceDir/jobs.json"
```

Для каждого нужного job получить `glab api --hostname gitlab.com
"projects/$PipelineProject/jobs/$JobId/trace"` и сохранить лог. Для build job
скачать `glab api --hostname gitlab.com "projects/$PipelineProject/jobs/$JobId/artifacts"`,
посмотреть `unzip -Z1` и извлечь только подтверждённый unsigned APK. Значения
`PipelineProject` и `JobId` берутся из текущих GET.
Открыть реальные отчёты [Reports MR](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/58000#reports)
и артефакты каждого codequality job в авторизованном GitLab. Сверить scanner,
check apk, результат переноса подписи, новые предупреждения и фактические
размеры APK/ABI. При повторном PUT начинать со свежего GET и проверить текст
и чекбоксы теми же командами.

### Черновик описания MR на английском

Черновик сохраняет 28 пунктов [шаблона включения](https://gitlab.com/fdroid/fdroiddata/-/blob/master/.gitlab/merge_request_templates/Default.md)
в том же порядке. Перепроверить текущий шаблон и поиск связанных issues перед
отправкой. Ссылки на тег, GitHub Release и реальные скриншоты добавить после
публикации, используя Fastlane на теге. В разделе Evidence заменить Pending
только полученными результатами. Текущий статус чекбоксов отражает стадию
подготовки. Пункт Inclusion Policy остаётся открытым до решения сопровождающего.

```markdown
## Abstract for new app inclusion

Words Combination («Составь слова») is an offline Russian word game. Players
form words from the letters of a longer word, complete challenges and earn
stars. Version 1.2.0 adds three campaigns with different pacing and difficulty,
45 levels, 138 challenges, 33 riddles and seven active achievement types.
New installs open the Short campaign. On upgrade, earlier stars and Master
status are kept in Normal campaign history, while its current stars are
recalculated against the revised challenges.

The campaign format gives players goals beyond finding a certain number of
words. Campaigns combine letter constraints and riddles with a level-specific
hint budget. Progress stays on the device, with Android 12+ device-to-device
transfer and no cloud backup. The app has no accounts, ads, analytics or
play-time tracking. Release APK permissions will be checked against the
publicly downloaded binary.

This is the existing inclusion request for the same application ID. The
proposed diff replaces the sole 1.1.1 (7) build with 1.2.0 (8).
Localized descriptions, changelogs and screenshots come from upstream Fastlane.

## Checklist

### Policy

- [ ] [Inclusion Policy](https://f-droid.org/docs/Inclusion_Policy/) — Quality §6 remains open for maintainer review.
- [ ] Upstream author supports inclusion — the submitter is the upstream author. Confirm authorization for this version and MR update before submitting.
- [ ] Upstream Fastlane or Triple-T metadata — verify English and Russian descriptions, version 8 changelogs and five screenshots per locale on the release tag. The upstream icon is in en-US.

### Docs

- [x] Reviewed the [contribution guide](https://gitlab.com/fdroid/fdroiddata/-/blob/master/CONTRIBUTING.md).
- [ ] Review the final YAML against the [general and Gradle templates](https://gitlab.com/fdroid/fdroiddata/-/tree/master/templates).
- [ ] Verify the YAML against the [Build Metadata Reference](https://f-droid.org/docs/Build_Metadata_Reference/) and attach the current metadata checks.
- [x] Reviewed the [Quick Start Guide](https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/).

### Merge Request Setup

- [x] The title follows the new-app convention, New app: Words Combination.
- [x] The source fork is public and the source branch is unprotected. Reconfirm before pushing.
- [ ] Review the [Git guide](https://gitlab.com/fdroid/wiki/-/wikis/Tips-for-fdroiddata-contributors/Git-Usage). Keep the existing branch and avoid rebasing absent a conflict.
- [ ] Link any related fdroiddata or RFP issues, or record N/A after checking by app ID.
- [x] The MR concerns a single application.

### Metadata

- [x] Use metadata/io.github.volmir.wordscombination.yml.
- [ ] Validate YAML after applying the version change.
- [ ] Confirm LF line endings in the final YAML.
- [ ] Check that Changes contains only the YAML. All store text and media are upstream.
- [ ] Verify the public annotated 1.2.0 tag and automatic updates through Version/Tags.
- [x] The recipe includes the upstream project and issue tracker. The upstream author can be reached through GitHub.
- [x] The recipe includes the upstream author name in `AuthorName`.
- [ ] Confirm external Git repositories use submodules where applicable. Expected N/A for the release source, which uses internal app/core modules and Maven dependencies.
- [ ] Rebuild and compare with the developer-signed public APK. The recipe retains Binaries and AllowedAPKSigningKeys.
- [ ] Inspect APK and per-ABI sizes to determine whether ABI splits apply.
- [ ] Verify the recipe contains only the 1.2.0 (8) build before inclusion.
- [ ] Verify there are no disabled build entries.
- [ ] Verify the build pins the full application commit resolved from the public tag.

### Pipeline

- [ ] Verify all required jobs for the new MR head.
- [ ] Review the current Reports and resolve or explain each warning and error.
- [x] F-Droid CI uses its FOSS runners. Raise runner access issues in the MR.

## Version and evidence

- Application ID — io.github.volmir.wordscombination
- Version — 1.2.0 (8)
- Annotated tag and source commit — pending publication.
- Public APK link, SHA-256 and verified owner certificate — pending public download and verification.
- Upstream reproducibility — pending two independent unsigned builds, their SHA-256 values and signature comparison.
- Local F-Droid checks — pending metadata, update detection, scanner, build, APK inspection and comparison with the public APK.
- Independent F-Droid CI — pending evidence for the new fdroiddata commit, including job links, logs, Reports and independent APK comparison.
- Device coverage, current Fastlane screenshots and the local signed upgrade rehearsal from 1.1.1 — see REL2-QA04. Upgrade to the APK from the final verified export is pending.

The reviewed recipe uses the buildserver JDK 21 and upstream Fastlane. The
dictionary provenance archive remains the only scanignore path, with
individual scanner removals restricted to verified QA archives.

## Policy review

The Android implementation starts on 2026-11-04. The older web history
does not establish three months of public development of the Android app.
No exception under Quality §6 has been confirmed. Please leave the policy
checklist item open for maintainer review.

## Screenshots

Pending links to the English and Russian upstream Fastlane screenshots on
the public 1.2.0 tag.
```

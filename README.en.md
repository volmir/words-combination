# Words Combination (Составь слова)

[Русская документация](README.md)

An offline Android word game built with Kotlin and Jetpack Compose. The interface
and the 19,856-word dictionary are in Russian. Players tap letter tiles or use
the keyboard to form new words from a level's source word.

## What counts as a solution?

The [first Short level](data/campaign_short10.json) gives you **грузовик**
(truck). Its single challenge, T1, asks for four distinct words of at least
four letters each.

| Answer | Result |
| --- | --- |
| груз (cargo) | Advances T1 by one. |
| зов (call) | Counts as a found word but falls short of T1's length threshold. |
| круг (circle) | Rejected because it needs two copies of к and the source has only one. |

The source word itself is excluded. The game treats ё and е as equivalent.
Two-letter dictionary words count toward overall statistics. Challenges
require at least three letters and can impose stricter conditions.

## Campaigns and progression

The [campaign catalog](data/manifest.json) contains 64 levels and 157 challenges.
All five campaigns are available from the start, with Short selected by default
on a fresh install.

| Campaign | Levels | Stars |
| --- | ---: | ---: |
| Short | 10 | 28 |
| Normal | 15 | 49 |
| Long | 20 | 61 |
| Journey Through Themes | 10 | 10 |
| Nine Trials | 9 | 9 |

One answer can advance several challenges. Each completed challenge earns one
star, and every star on the level is required to unlock the next level.
Collecting all campaign stars unlocks the finale and Master status.
Achievements are optional.

The three classic campaigns combine challenges across levels. Journey Through
Themes assigns one category per level. [Nine Trials](data/campaign_trials9.json)
introduces each of the nine challenge types once, including riddles and
constraints on word length, starting letters and endings.

## Engineering walkthrough

- **Word search.** The pure Kotlin/JVM module `:core` precomputes a 32-bit
  letter mask and letter counts for each dictionary entry in
  [WordIndex](core/src/main/kotlin/com/example/sostavslova/core/WordIndex.kt).
  A linear scan discards entries with unavailable letters before checking
  multiplicities. This avoids generating permutations of the source word.
- **Scoring.** [TaskRules](core/src/main/kotlin/com/example/sostavslova/core/TaskRules.kt)
  evaluates the found words against the level's challenge definitions.
  Keeping this separate from word validation explains the result for зов
  above and lets JVM tests exercise scoring without Android.
- **UI and saves.** In `:app`, [GameViewModel](app/src/main/kotlin/com/example/sostavslova/ui/game/GameViewModel.kt)
  exposes screen state through `StateFlow` to Compose.
  [ProgressRepository](app/src/main/kotlin/com/example/sostavslova/data/ProgressRepository.kt)
  stores progress in DataStore. Each campaign has its own save slot, with
  levels keyed by source word so reordering levels preserves their identity.
- **Content.** [Python tools](tools/) prepare the dictionary and campaign data.
  The [Android build](app/build.gradle.kts) copies the checked-in assets with
  `syncDictionaryAssets`. A local debug build uses the existing data.

## Local build and tests

Use JDK 21, Android SDK Platform 36 and Python 3.10+. Run these commands from
the repository root with the Gradle distribution and dependencies cached
for offline use.

```sh
bash ./gradlew --offline :core:test
bash ./gradlew --offline :app:assembleDebug :app:lintDebug
python3 -m unittest discover tools/tests
```

The commands run the JVM tests, build the debug APK, run Android lint and
test the Python tools. For Android UI tests, use
`bash ./gradlew --offline :app:connectedDebugAndroidTest` with a connected
device or running emulator. The [full checklist](README.md#сборка-и-проверки)
also covers dictionary licenses, riddles and runtime notices.

## Game history

On January 30, 2018, volmir published [an article on Habr](https://habr.com/ru/articles/347852/)
in Russian about an early web version of the game. It covers the PHP and Yii2
architecture, the REST API, and how the author optimized the algorithms for
finding letter combinations. The [engineering walkthrough](#engineering-walkthrough)
describes the current Android app.

The link to the archival [Words API](https://github.com/volmir/words-api)
project may be unavailable until a cleaned-up version of the repository is published.

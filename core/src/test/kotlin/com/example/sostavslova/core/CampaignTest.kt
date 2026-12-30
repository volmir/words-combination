package com.example.sostavslova.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CampaignTest {
    private val first = CampaignLevel(1, "электростанция", 1, 2, listOf(
        CampaignTask.T1("l1-count", 3),
        CampaignTask.T2("l1-initial", 'т', 1),
        CampaignTask.T3("l1-length", 4, "торт"),
        CampaignTask.T4("l1-riddles", listOf("кот", "крот")),
    ))
    private val second = CampaignLevel(2, "растительность", 1, 2, listOf(
        CampaignTask.T5("l2-ending", "ть", 4),
        CampaignTask.T6("l2-theme", "animals", 1, listOf("лось", "линь")),
        CampaignTask.T7("l2-letter", 'р', 2),
    ))
    private fun mini() = Campaign(stages = listOf(Stage(1, 1, 2)), levels = listOf(first, second))

    private fun error(campaign: Campaign, field: String, level: Int? = null, task: String? = null) {
        val errors = CampaignValidator.validate(campaign)
        assertTrue(errors.any { it.field == field && it.levelNumber == level && it.taskId == task },
            "Expected $level/$task/$field, got $errors")
        if (task != null) {
            val diagnostic = errors.first { it.field == field && it.taskId == task }.toString()
            assertTrue(diagnostic.contains("level=$level"))
            assertTrue(diagnostic.contains("task=$task"))
        }
    }

    private fun withTask(task: CampaignTask) = mini().copy(levels = listOf(first.copy(tasks = listOf(task), requiredStars = 1)))

    @Test fun allSevenTypesAndCurrentLevelData() {
        assertEquals(emptyList(), CampaignValidator.validate(mini()))
        assertEquals(4, first.maxStars)
        assertEquals(TaskType.entries.take(7).toSet(), mini().levels.flatMap { it.tasks }.map { it.type }.toSet())
        val current = CurrentCampaignLevel(first, GameState("электростанция", listOf("кот")))
        assertEquals(emptySet(), current.completedTaskIds)
        assertEquals(first.word, current.game.word)
    }

    @Test fun t8ValidationSupportsOnlyApprovedMinimumsAndAnyVisualGrouping() {
        val task = CampaignTask.T8("long-count", 2)
        assertEquals(5, task.minLength)
        for (minimum in 5..6) {
            val campaign = Campaign(listOf(Stage(12, 1, 1)),
                listOf(first.copy(stage = 12, tasks = listOf(task.copy(minLength = minimum)), requiredStars = 1)))
            assertEquals(emptyList(), CampaignValidator.validate(campaign))
            assertEquals(emptyList(), CampaignValidator.validate(campaign.copy(stages = emptyList(),
                levels = campaign.levels.map { it.copy(stage = null) })))
        }
        fun candidate(task: CampaignTask.T8) = Campaign(emptyList(),
            listOf(first.copy(stage = null, tasks = listOf(task), requiredStars = 1)))
        for (minimum in listOf(4, 7)) error(candidate(task.copy(minLength = minimum)), "minLength", 1, task.id)
        for (n in listOf(-1, 0)) error(candidate(task.copy(n = n)), "n", 1, task.id)
        val short = candidate(task.copy(minLength = 6))
        error(short.copy(levels = short.levels.map { it.copy(word = "колея") }), "minLength", 1, task.id)
    }

    @Test fun versionAndCountingLengthAreFixed() {
        error(mini().copy(version = 1), "version")
        error(mini().copy(countMinLength = 3), "countMinLength")
    }

    @Test fun emptyCollectionsAndStageReferences() {
        error(mini().copy(levels = emptyList()), "levels")
        error(mini().copy(stages = listOf(Stage(1, 2, 1))), "stages.range")
        error(mini().copy(stages = listOf(Stage(1, 1, 2), Stage(1, 1, 2))), "stages.number")
        error(mini().copy(levels = listOf(first.copy(stage = 7))), "stage", 1)
        error(mini().copy(levels = listOf(first.copy(number = 3))), "stage", 3)
    }

    @Test fun visualStagesMayBeAbsentOrUseArbitraryIdsInRangeOrder() {
        val noStages = mini().copy(stages = emptyList(),
            levels = listOf(first.copy(stage = null), second.copy(stage = null)))
        assertEquals(emptyList(), CampaignValidator.validate(noStages))

        val grouped = mini().copy(
            stages = listOf(Stage(40, 1, 1, "stage_long"), Stage(12, 2, 2, "stage_warmup")),
            levels = listOf(first.copy(stage = 40), second.copy(stage = 12)),
        )
        assertEquals(emptyList(), CampaignValidator.validate(grouped))
        error(grouped.copy(stages = grouped.stages.reversed()), "stages.range")
        error(grouped.copy(stages = grouped.stages.drop(1)), "stages.range")
        error(grouped.copy(stages = grouped.stages.take(1)), "stages.range")
        error(grouped.copy(stages = listOf(Stage(40, 1, 1), Stage(12, 3, 3))), "stages.range")
        error(grouped.copy(stages = listOf(Stage(40, 1, 2), Stage(12, 2, 2))), "stages.range")
        error(grouped.copy(stages = listOf(Stage(40, 1, 1), Stage(12, 2, 3))), "stages.range")
        error(grouped.copy(levels = listOf(first.copy(stage = null), second.copy(stage = 12))), "stage", 1)
    }

    @Test fun levelKeysNumbersAndOrder() {
        error(mini().copy(levels = listOf(first, second.copy(number = 1))), "number", 1)
        error(mini().copy(levels = listOf(first, second.copy(word = first.word))), "word", 2)
        error(mini().copy(levels = listOf(second, first)), "number", 1)
        for (word in listOf("", "Кот", "ёлка", "кот!", "abс", "я".repeat(31))) {
            error(mini().copy(levels = listOf(first.copy(word = word))), "word", 1)
        }
    }

    @Test fun taskCountsThresholdsIdsAndTypes() {
        error(mini().copy(levels = listOf(first.copy(tasks = emptyList()))), "tasks", 1)
        error(mini().copy(levels = listOf(first.copy(tasks = first.tasks + second.tasks))), "tasks", 1)
        for (r in listOf(0, 5)) error(mini().copy(levels = listOf(first.copy(requiredStars = r))), "requiredStars", 1)
        error(withTask(CampaignTask.T1("", 1)), "id", 1, "")
        error(mini().copy(levels = listOf(first, second.copy(tasks = listOf(CampaignTask.T7("l1-count", 'р', 1))))), "id", 2, "l1-count")
        error(mini().copy(levels = listOf(first.copy(tasks = listOf(CampaignTask.T1("a", 1), CampaignTask.T1("b", 2))))), "type", 1, "b")
    }

    @Test fun invalidParametersHaveLevelAndTaskAddress() {
        val cases = listOf(
            CampaignTask.T1("bad", 0) to "n",
            CampaignTask.T2("bad", 'ё', 1) to "letter",
            CampaignTask.T2("bad", 'т', -1) to "n",
            CampaignTask.T3("bad", 2, "кот") to "minLength",
            CampaignTask.T3("bad", 5, "кот") to "hintTarget",
            CampaignTask.T3("bad", 3, "Кот") to "hintTarget",
            CampaignTask.T3("bad", 3, "тттт") to "hintTarget",
            CampaignTask.T3("bad", 3, first.word) to "hintTarget",
            CampaignTask.T4("bad", emptyList()) to "targets",
            CampaignTask.T4("bad", listOf("кот", "кот")) to "targets",
            CampaignTask.T4("bad", listOf("ёж")) to "targets",
            CampaignTask.T5("bad", "", 3) to "ending",
            CampaignTask.T5("bad", "Ё", 3) to "ending",
            CampaignTask.T5("bad", "а", 31) to "minLength",
            CampaignTask.T5("bad", "от", 3, n = 0) to "n",
            CampaignTask.T5("bad", "от", 3, n = 4) to "n",
            CampaignTask.T5("bad", "от", 3, excludedWords = listOf("кот", "кот")) to "excludedWords",
            CampaignTask.T5("bad", "т", 3, n = 2) to "ending",
            CampaignTask.T5("bad", "крот", 4, n = 2) to "ending",
            CampaignTask.T6("bad", "", 1, listOf("кот")) to "category",
            CampaignTask.T6("bad", "animals", 0, listOf("кот")) to "n",
            CampaignTask.T6("bad", "animals", 1, emptyList()) to "words",
            CampaignTask.T6("bad", "animals", 2, listOf("кот")) to "n",
            CampaignTask.T6("bad", "animals", 1, listOf("кот", "кот")) to "words",
            CampaignTask.T6("bad", "animals", 1, listOf("слонн")) to "words",
            CampaignTask.T7("bad", 'A', 1) to "letter",
            CampaignTask.T7("bad", 'т', 0) to "n",
        )
        for ((task, field) in cases) error(withTask(task), field, 1, "bad")
    }

    @Test fun assignmentsAreUniqueAcrossCampaignButLettersAndAnswersMayRepeat() {
        val other = first.copy(number = 2, word = "картотека", tasks = listOf(CampaignTask.T4("duplicate", listOf("торт"))))
        error(mini().copy(levels = listOf(first, other)), "targets", 2, "duplicate")
        for ((original, duplicate, field) in listOf(
            Triple(CampaignTask.T5("a", "а", 3), CampaignTask.T5("b", "а", 4), "ending"),
            Triple(CampaignTask.T6("a", "animals", 1, listOf("кот")), CampaignTask.T6("b", "animals", 1, listOf("кот")), "category"),
        )) {
            error(mini().copy(levels = listOf(first.copy(tasks = listOf(original), requiredStars = 1),
                other.copy(tasks = listOf(duplicate), requiredStars = 1))), field, 2, "b")
        }
        val repeatedLetters = mini().copy(levels = listOf(
            first.copy(tasks = listOf(CampaignTask.T7("a", 'т', 1)), requiredStars = 1),
            other.copy(tasks = listOf(CampaignTask.T7("b", 'т', 1)), requiredStars = 1),
        ))
        assertEquals(emptyList(), CampaignValidator.validate(repeatedLetters))
    }

    @Test fun productionValidationIsSeparate() {
        assertEquals(emptyList(), CampaignValidator.validate(mini()))
        val fields = ProductionCampaignValidator.validate(mini()).map { it.field }
        assertTrue("levels.size" in fields)
        assertTrue("maxStars" in fields)
        assertTrue("stages.size" in fields)
    }

    @Test fun multiCampaignProfilesUseExplicitSizesAndAllowAllTaskTypesWithOrWithoutGroups() {
        val tasks = listOf(
            CampaignTask.T1("t1", 1), CampaignTask.T2("t2", 'а', 1),
            CampaignTask.T3("t3", 3, "аба"), CampaignTask.T4("t4", listOf("баа")),
            CampaignTask.T5("t5", "аб", 3, 2), CampaignTask.T6("t6", "animals", 1, listOf("баб")),
            CampaignTask.T7("t7", 'а', 1), CampaignTask.T8("t8", 1, 6), CampaignTask.T9("t9", 2),
        )
        val profiles = mapOf("short10-all-stars-v1" to 10, "normal15-all-stars-v1" to 15,
            "long20-all-stars-v1" to 20)
        for ((profile, size) in profiles) {
            val levels = (1..size).map { number ->
                val levelTasks = when (number) {
                    1 -> tasks.takeLast(5)
                    2 -> tasks.take(4)
                    else -> listOf(CampaignTask.T1("count-$number", 1))
                }
                CampaignLevel(number, "ааабббв" + Alphabet.LETTERS[number - 1], null,
                    levelTasks.size, levelTasks, initialHintBudget = 3 + number % 3)
            }
            val ungrouped = Campaign(emptyList(), levels)
            assertEquals(emptyList(), ProductionCampaignValidator.validate(ungrouped, profile), profile)
            assertTrue(ProductionCampaignValidator.validate(ungrouped).any { it.field == "levels.size" })
            for (other in profiles.keys - profile) {
                assertTrue(ProductionCampaignValidator.validate(ungrouped, other).any { it.field == "levels.size" })
            }
            val grouped = Campaign(
                listOf(Stage(12, 1, 2, "stage_warmup"), Stage(4, 3, size, "stage_master")),
                levels.map { it.copy(stage = if (it.number <= 2) 12 else 4) },
            )
            assertEquals(emptyList(), ProductionCampaignValidator.validate(grouped, profile), profile)
            assertTrue(ProductionCampaignValidator.validate(
                grouped.copy(stages = grouped.stages.dropLast(1)), profile
            ).any { it.field == "stages.range" })

            val first = levels.first()
            val invalid = listOf(
                first.copy(requiredStars = 4) to "requiredStars",
                first.copy(initialHintBudget = 2) to "initialHintBudget",
                first.copy(word = "ааабббв") to "word",
                first.copy(word = "ааабббвввггггг") to "word",
                first.copy(tasks = first.tasks.dropLast(1) + CampaignTask.T8("t8", 1, 7)) to "id",
                first.copy(tasks = first.tasks.dropLast(1) + CampaignTask.T8("second-t8", 1)) to "type",
                first.copy(tasks = first.tasks.dropLast(1) + CampaignTask.T9("t9", 30)) to "n",
            )
            for ((level, field) in invalid) {
                val candidate = ungrouped.copy(levels = listOf(level) + levels.drop(1))
                val errors = ProductionCampaignValidator.validate(candidate, profile)
                assertTrue(errors.any { it.field == field && it.levelNumber == 1 }, "$profile: $field: $errors")
            }
        }
    }

    /** Синтетические слова проверяют структуру, не заменяя аудит словаря генератором. */
    private fun production(): Campaign {
        val source = "электростанция"
        val candidates = source.flatMap { a -> source.map { b -> "а$a$b" } }.distinct()
        val targets = WordIndex(candidates).findBuildable(source).iterator()
        val stages = (1..6).map { Stage(it, (it - 1) * 5 + 1, it * 5) }
        val levels = (1..30).map { number ->
            val stage = (number - 1) / 5 + 1
            val types = when (number) {
                26 -> listOf(TaskType.T1, TaskType.T2, TaskType.T3, TaskType.T4, TaskType.T6)
                27 -> listOf(TaskType.T1, TaskType.T2, TaskType.T3, TaskType.T5, TaskType.T7)
                else -> TaskType.entries.take(minOf(stage, 5))
            }
            val tasks = types.map { type ->
                val id = "$number-$type"
                when (type) {
                    TaskType.T1 -> CampaignTask.T1(id, 1)
                    TaskType.T2 -> CampaignTask.T2(id, 'т', 1)
                    TaskType.T3 -> CampaignTask.T3(id, 3, targets.next())
                    TaskType.T4 -> CampaignTask.T4(id, listOf(targets.next()))
                    TaskType.T5 -> CampaignTask.T5(id, "а${Alphabet.LETTERS[number - 1]}", 3)
                    TaskType.T6 -> CampaignTask.T6(id, "animals", 1, listOf("кот"))
                    TaskType.T7 -> CampaignTask.T7(id, 'т', 1)
                    TaskType.T8, TaskType.T9 -> error("Unexpected task type in historical fixture")
                }
            }
            CampaignLevel(number, source + Alphabet.LETTERS[number - 1], stage,
                if (number == 30) 4 else listOf(1, 1, 2, 2, 3, 3)[stage - 1], tasks)
        }
        return Campaign(stages, levels)
    }

    /** Синтетический short15: числа зеркалят tools/campaign_profiles.json, словарь не нужен. */
    private fun short15(): Campaign {
        val base = "картотека"
        val sources = Alphabet.LETTERS.take(15).map { base + it }
        val t1 = listOf(9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 24)
        val t2 = listOf(3, 3, 4, 4, 5, 5, 5, 6, 6, 6, 7, 7)
        val t3 = listOf(6, 6, 6, 7, 7, 7, 8, 8, 8)
        val t5 = listOf(5, 5, 6, 7, 7)
        val t3Targets = listOf("картет", "ракета", "карета", "картека", "артотек", "картоет",
            "картотек", "артотека", "картоетка")
        val t4Targets = listOf("кот", "ток", "рак", "карта", "катер", "тетка",
            "тара", "тора", "кара", "крот", "актер", "кора")
        val t6Words = listOf("рот", "рок", "кот", "ток", "рак")
        val endings = listOf("ка", "та", "ра", "ок", "ет")
        val rows = listOf(
            (1..3) to (listOf(TaskType.T1) to 1),
            (4..5) to (listOf(TaskType.T1, TaskType.T2) to 2),
            (6..8) to (listOf(TaskType.T1, TaskType.T2, TaskType.T3) to 3),
            (9..10) to (listOf(TaskType.T1, TaskType.T2, TaskType.T3, TaskType.T4) to 3),
            (11..13) to (listOf(TaskType.T1, TaskType.T2, TaskType.T3, TaskType.T4, TaskType.T5) to 4),
            (14..14) to (listOf(TaskType.T1, TaskType.T2, TaskType.T4, TaskType.T5, TaskType.T6) to 4),
            (15..15) to (listOf(TaskType.T1, TaskType.T2, TaskType.T3, TaskType.T5, TaskType.T7) to 4),
        )
        var t3Index = 0
        var t4Index = 0
        var t5Index = 0
        val levels = (1..15).map { number ->
            val row = rows.single { number in it.first }
            val stage = listOf(1..3, 4..5, 6..8, 9..10, 11..13, 14..15)
                .indexOfFirst { number in it } + 1
            val tasks = row.second.first.map { type ->
                val id = "$number-$type"
                when (type) {
                    TaskType.T1 -> CampaignTask.T1(id, t1[number - 1])
                    TaskType.T2 -> CampaignTask.T2(id, 'к', t2[number - 4])
                    TaskType.T3 -> CampaignTask.T3(id, t3[t3Index], t3Targets[t3Index++])
                    TaskType.T4 -> {
                        val count = when (stage) { 4 -> 1; 5 -> 2; else -> 3 }
                        CampaignTask.T4(id, (0 until count).map { t4Targets[t4Index++] })
                    }
                    TaskType.T5 -> CampaignTask.T5(id, endings[t5Index], t5[t5Index++])
                    TaskType.T6 -> CampaignTask.T6(id, "professions", 4, t6Words)
                    TaskType.T7 -> CampaignTask.T7(id, 'к', 8)
                    TaskType.T8, TaskType.T9 -> error("Unexpected task type in historical fixture")
                }
            }
            CampaignLevel(number, sources[number - 1], stage, row.second.second, tasks)
        }
        val stages = listOf(1..3, 4..5, 6..8, 9..10, 11..13, 14..15)
            .mapIndexed { index, range -> Stage(index + 1, range.first, range.last) }
        return Campaign(stages, levels)
    }

    @Test fun short15ProfileIsExplicitAndRequiresAllSixStagesAndTypes() {
        val campaign = short15()
        assertEquals(emptyList(), ProductionCampaignValidator.validate(
            campaign, ProductionCampaignProfile.SHORT15_RELEASE_V1))
        assertEquals(15, campaign.levels.size)
        assertEquals(49, campaign.maxStars)
        assertEquals(listOf(3, 2, 3, 2, 3, 2), campaign.stages.map { it.lastLevel - it.firstLevel + 1 })
        assertEquals(TaskType.entries.take(7).toSet(), campaign.levels.flatMap { it.tasks }.map { it.type }.toSet())
        assertTrue(campaign.levels[13].tasks.any { it.type == TaskType.T6 })
        assertTrue(campaign.levels[14].tasks.any { it.type == TaskType.T7 })
        assertEquals(5, campaign.levels[14].maxStars)
        assertEquals(4, campaign.levels[14].requiredStars)
        assertEquals("short15-release-v1", ProductionCampaignProfile.SHORT15_RELEASE_V1.id)
        assertEquals("release-30", ProductionCampaignProfile.RELEASE_30.id)
    }

    @Test fun short15AllowsFlexibleTaskParametersAndCombinations() {
        val campaign = short15()
        val mixed = campaign.copy(levels = campaign.levels.map { level ->
            val tasks = when (level.number) {
                1 -> listOf(CampaignTask.T7("flex-1", 'к', 2))
                14 -> listOf(CampaignTask.T3("flex-14", 3, "рот"))
                15 -> listOf(
                    CampaignTask.T6("flex-15", "professions", 1, listOf("кот")),
                    CampaignTask.T1("flex-15b", 1),
                )
                else -> level.tasks
            }
            level.copy(tasks = tasks, requiredStars = 1)
        })
        assertEquals(emptyList(), ProductionCampaignValidator.validate(
            mixed, ProductionCampaignProfile.SHORT15_RELEASE_V1))
        assertTrue(mixed.maxStars != 49)
    }

    @Test fun short15RejectsInvalidOrInconsistentTaskParameters() {
        val campaign = short15()
        val badCases = listOf(
            CampaignTask.T1("bad", 0) to "n",
            CampaignTask.T2("bad", 'ё', 1) to "letter",
            CampaignTask.T3("bad", 2, "кот") to "minLength",
            CampaignTask.T4("bad", emptyList()) to "targets",
            CampaignTask.T5("bad", "", 3) to "ending",
            CampaignTask.T6("bad", "", 1, listOf("кот")) to "category",
            CampaignTask.T7("bad", 'т', 0) to "n",
        )
        for ((task, field) in badCases) {
            val changed = campaign.copy(levels = campaign.levels.map { level ->
                if (level.number != 1) level else level.copy(tasks = listOf(task), requiredStars = 1)
            })
            assertTrue(CampaignValidator.validate(changed).any { it.field == field && it.taskId == "bad" },
                "Invalid parameter accepted: $field")
        }
    }

    @Test fun allStarsProfileCountsActualTasksAndRejectsAnOptionalTask() {
        val historical = short15()
        val strict = historical.copy(levels = historical.levels.map { level ->
            val tasks = if (level.number == 15) level.tasks.dropLast(1) else level.tasks
            level.copy(tasks = tasks, requiredStars = tasks.size)
        })
        val profile = "short15-all-stars-v1"
        assertEquals(48, strict.maxStars)
        assertEquals(emptyList(), ProductionCampaignValidator.validate(strict, profile))
        val errors = ProductionCampaignValidator.validate(historical, profile)
        assertEquals((9..15).toList(), errors.filter { it.field == "requiredStars" }.map { it.levelNumber })
    }

    @Test fun short15AndLegacy30ProfilesRejectEachOther() {
        assertTrue(ProductionCampaignValidator.validate(short15(),
            ProductionCampaignProfile.RELEASE_30).any { it.field == "levels.size" })
        assertTrue(ProductionCampaignValidator.validate(production(),
            ProductionCampaignProfile.SHORT15_RELEASE_V1).any { it.field == "levels.size" })
        val flexibleFinale = short15().copy(levels = short15().levels.dropLast(1) +
            short15().levels.last().copy(requiredStars = 3))
        assertEquals(emptyList(), ProductionCampaignValidator.validate(flexibleFinale,
            ProductionCampaignProfile.SHORT15_RELEASE_V1))
        val unknown = ProductionCampaignValidator.validate(short15(), "unknown-profile")
        assertTrue(unknown.any { it.field == "profile" })
    }

    @Test fun short15AnyRUnlocksNextAndMasterNeedsAllFortyNine() {
        val campaign = short15()
        val emptyIndex = WordIndex(emptyList())
        fun earn(progress: CampaignProgress, level: CampaignLevel, stars: Int): CampaignProgress =
            CampaignRules.recordLevel(campaign, progress, CurrentCampaignLevel(level,
                GameState.start(level.word, emptyIndex),
                level.tasks.take(stars).map { it.id }.toSet()))

        val passed = campaign.levels.fold(CampaignProgress()) { state, level ->
            earn(state, level, level.requiredStars)
        }
        assertTrue(passed.finaleReached)
        assertEquals(15, passed.highestUnlockedLevel)
        val requiredOnly = CampaignRules.summary(campaign, passed)
        assertEquals(42, requiredOnly.stars)
        assertEquals(49, requiredOnly.maxStars)
        assertTrue(!requiredOnly.isMaster)
        assertEquals(9, CampaignRules.continueLevel(campaign, passed).number)

        val full = campaign.levels.fold(passed) { state, level -> earn(state, level, level.maxStars) }
        val master = CampaignRules.summary(campaign, full)
        assertEquals(49, master.stars)
        assertTrue(master.isMaster)
        assertEquals(15, CampaignRules.continueLevel(campaign, full).number)

        // Любой набор из R=4 заданий уровня 15 завершает финал; пятая звезда — только добор.
        val beforeFinal = campaign.levels.dropLast(1).fold(CampaignProgress()) { state, level ->
            earn(state, level, level.requiredStars)
        }
        val final = campaign.levels.last()
        for (chosen in final.tasks.indices.toList().combinations(4)) {
            val ids = chosen.map { final.tasks[it].id }.toSet()
            val state = CampaignRules.recordLevel(campaign, beforeFinal, CurrentCampaignLevel(
                final, GameState.start(final.word, emptyIndex), ids))
            assertTrue(state.finaleReached)
            assertFalse(CampaignRules.summary(campaign, state).isMaster)
        }
    }

    private fun <T> List<T>.combinations(count: Int): List<List<T>> {
        if (count == 0) return listOf(emptyList())
        if (size < count) return emptyList()
        return drop(1).combinations(count - 1).map { listOf(first()) + it } + drop(1).combinations(count)
    }

    @Test fun productionScheduleAndItsViolations() {
        val campaign = production()
        assertEquals(emptyList(), ProductionCampaignValidator.validate(campaign))
        assertEquals(100, campaign.maxStars)
        val last = campaign.levels.last()
        val errors = ProductionCampaignValidator.validate(campaign.copy(levels = campaign.levels.dropLast(1) + last.copy(requiredStars = 3)))
        assertTrue(errors.any { it.levelNumber == 30 && it.field == "requiredStars" })
        val noThemes = campaign.copy(levels = campaign.levels.map { level ->
            if (level.number == 26) level.copy(tasks = level.tasks.dropLast(1) + CampaignTask.T5("replacement", "яя", 3)) else level
        })
        assertTrue(ProductionCampaignValidator.validate(noThemes).any { it.field == "tasks.types" })
        val wrongType = campaign.copy(levels = listOf(campaign.levels.first().copy(tasks = listOf(CampaignTask.T7("wrong", 'т', 1)))) + campaign.levels.drop(1))
        assertTrue(ProductionCampaignValidator.validate(wrongType).any { it.levelNumber == 1 && it.taskId == "wrong" && it.field == "type" })
    }
}

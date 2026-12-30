package com.example.sostavslova.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CampaignProgressReconcilerTest {
    private val index = WordIndex(listOf(
        "река", "каре", "перец", "пир", "перо", "клоп", "пункт", "рекуперация", "опровержение", "хлопкопункт",
    ))

    private fun campaign(vararg words: String) = Campaign(
        listOf(Stage(1, 1, words.size)),
        words.mapIndexed { i, word ->
            CampaignLevel(i + 1, word, 1, 1, listOf(CampaignTask.T1("l${i + 1}-t1", 1)))
        },
    )

    private fun levelProgress(found: List<String>, tasks: Set<String>, hints: HintState = HintState()) =
        CampaignLevelProgress(found, tasks, hints)

    @Test fun revisionKeepsPriorVictoryWithoutCreditingAChangedTask() {
        val source = "рекуперация"
        val oldTask = CampaignTask.T2("initial", 'р', 1)
        val level = CampaignLevel(1, source, null, 1, listOf(oldTask))
        val old = Campaign(emptyList(), listOf(level), contentSha256 = "old")
        val revised = old.copy(levels = listOf(level.copy(tasks = listOf(oldTask.copy(letter = 'к')))),
            contentSha256 = "new")
        val saved = CampaignProgress(levels = mapOf(source to levelProgress(listOf("река"), setOf(oldTask.id))),
            finaleReached = true, finaleShown = true)
        val result = CampaignRevisionMigration(listOf(old)).reconcile(saved, revised, index)
        val next = result.reconciliation.state

        assertEquals("new", result.revision.sha256)
        assertEquals(setOf(oldTask.id), result.revision.history?.levels?.get(source)?.taskIds)
        assertTrue(result.revision.history?.isMaster == true)
        assertFalse(CampaignRules.summary(revised, next).isMaster)
        assertTrue(next.finaleShown)
        assertNull(result.revision.finaleSummary(revised, next))
    }

    @Test fun revisionSchedulesANewFinaleOnceWhenPriorAnswersCoverTheNewRules() {
        val source = "рекуперация"
        val t1 = CampaignTask.T1("count", 1)
        val level = CampaignLevel(1, source, null, 2, listOf(t1, CampaignTask.T2("initial", 'к', 1)))
        val old = Campaign(emptyList(), listOf(level), contentSha256 = "old")
        val revised = old.copy(levels = listOf(level.copy(requiredStars = 1, tasks = listOf(t1))),
            contentSha256 = "new")
        val saved = CampaignProgress(levels = mapOf(source to levelProgress(listOf("река"), setOf(t1.id))))
        val migration = CampaignRevisionMigration(listOf(old))
        val result = migration.reconcile(saved, revised, index)
        val next = result.reconciliation.state
        assertEquals(1, result.revision.finaleSummary(revised, next)?.stars)
        assertTrue(next.finaleReached)
        assertFalse(result.revision.history?.isMaster == true)
        val shown = CampaignRules.consumeFinaleDialog(next)
        assertTrue(shown.showDialog)
        assertNull(result.revision.finaleSummary(revised, shown.state))
    }

    @Test fun successiveRevisionKeepsStarsFromBothPriorSnapshots() {
        val first = "рекуперация"
        val second = "хлопкопункт"
        val oldest = campaign(first, second).copy(contentSha256 = "oldest")
        val old = oldest.copy(levels = listOf(
            oldest.levels[0].copy(tasks = listOf(CampaignTask.T1("l1-t1", 2))),
            oldest.levels[1],
        ), contentSha256 = "old")
        val revised = old.copy(levels = listOf(
            old.levels[0], old.levels[1].copy(tasks = listOf(CampaignTask.T1("l2-t1", 2))),
        ), contentSha256 = "new")
        val saved = CampaignProgress(campaignId = CampaignIdentity.of(old), levels = mapOf(
            second to levelProgress(listOf("клоп"), setOf("l2-t1")),
        ))
        val previous = CampaignRevision("old", CampaignHistory(
            sourceSha256 = "oldest",
            levels = mapOf(first to HistoricalLevelResult(setOf("l1-t1"), 1, passed = true)),
            isMaster = false,
            finaleReached = false,
        ))

        val result = CampaignRevisionMigration(listOf(oldest, old)).reconcile(saved, revised, index, previous)
        val history = requireNotNull(result.revision.history)
        assertEquals(2, history.stars)
        assertEquals(2, history.passedLevels)
        assertFalse(history.isMaster)
        assertEquals(0, CampaignRules.summary(revised, result.reconciliation.state).stars)
    }

    @Test fun revisionDoesNotGuessPriorThresholdOrStarSemanticsForAnAmbiguousSnapshot() {
        val source = "рекуперация"
        val t1 = CampaignTask.T1("count", 1)
        val t2 = CampaignTask.T2("initial", 'р', 1)
        val level = CampaignLevel(1, source, null, 1, listOf(t1, t2))
        val public = Campaign(emptyList(), listOf(level), countMinLength = 4, contentSha256 = "public")
        val installed = public.copy(levels = listOf(level.copy(requiredStars = 2)), countMinLength = 3,
            contentSha256 = "installed")
        val revised = installed.copy(contentSha256 = "new")
        val saved = CampaignProgress(levels = mapOf(source to levelProgress(emptyList(), setOf(t1.id))))
        val migration = CampaignRevisionMigration(listOf(public, installed))

        val result = migration.reconcile(saved, revised, index)
        val history = requireNotNull(result.revision.history)
        assertNull(history.sourceSha256)
        assertEquals(1, history.stars)
        assertEquals(0, history.passedLevels)
        assertEquals(0, CampaignRules.summary(revised, result.reconciliation.state).stars)

        val known = migration.reconcile(saved.copy(campaignId = public.contentSha256), revised, index)
        assertEquals(1, known.revision.history?.passedLevels)
        assertEquals(0, CampaignRules.summary(revised, known.reconciliation.state).stars)
    }

    @Test fun revisionKeepsFreeAndPaidRiddleStepsWithTheNewBudget() {
        val source = "рекуперация"
        val task = CampaignTask.T4("riddle", listOf("перец"))
        val level = CampaignLevel(1, source, null, 1, listOf(task), initialHintBudget = 6)
        val old = Campaign(emptyList(), listOf(level), contentSha256 = "old")
        val revised = old.copy(levels = listOf(level.copy(initialHintBudget = 1)), contentSha256 = "new")
        val playing = HintRules.selectTask(CurrentCampaignLevel(level, GameState.start(source, index)), task.id)
        val free = HintRules.next(playing, emptyMap()).state
        val bought = HintRules.next(free, emptyMap()).state
        assertEquals(0, free.hints.paidUnits)
        assertEquals(1, bought.hints.paidUnits)
        val saved = CampaignProgress(levels = mapOf(source to levelProgress(emptyList(), emptySet(), bought.hints)),
            hintedWords = setOf("перец"))

        val next = CampaignRevisionMigration(listOf(old)).reconcile(saved, revised, index).reconciliation.state
        val progress = next.levels.getValue(source)
        assertEquals(bought.hints, progress.hints)
        assertTrue(progress.hasPaidHints)
        assertEquals(setOf("перец"), next.hintedWords)
        assertEquals(0, HintRules.budget(requireNotNull(CampaignRules.openLevel(revised, next, 1, index))).remaining)
    }

    @Test fun changingOnlyT3HintAnchorKeepsItsStarAndPreviouslyPurchasedTarget() {
        val source = "рекуперация"
        val task = CampaignTask.T3("l1-t3", 4, "перец")
        val level = CampaignLevel(1, source, null, 2, listOf(CampaignTask.T1("l1-t1", 3), task))
        val old = Campaign(emptyList(), listOf(level))
        val revised = old.copy(levels = listOf(level.copy(tasks =
            listOf(level.tasks.first(), task.copy(hintTarget = "перо")))))
        val open = HintRules.selectTask(CurrentCampaignLevel(level, GameState.start(source, index)), task.id)
        val purchase = HintRules.next(open, mapOf("перец" to HintWordData(familiar = true))).state.hints
        assertEquals(HintTarget("перец", task.id, TaskType.T3), purchase.ladder.target)
        val saved = CampaignProgress(
            levels = mapOf(source to levelProgress(listOf("река"), setOf(task.id), purchase)),
            campaignId = CampaignIdentity.of(old),
            hintedWords = setOf("перец"),
        )

        val result = CampaignProgressReconciler.reconcile(saved, revised, index, previousCampaign = old)
        assertEquals(saved.campaignId, result.state.campaignId)
        assertEquals(setOf(task.id), result.state.levels.getValue(source).completedTaskIds)
        assertEquals(purchase, result.state.levels.getValue(source).hints)
        assertEquals(saved.hintedWords, result.state.hintedWords)
        assertTrue(result.state.levels.getValue(source).hasPaidHints)
        assertTrue(result.changes.none { it.kind == ReconciliationChangeKind.TASK_SEMANTICS_CHANGED })
    }

    @Test fun retiredFinalTaskCanMakeCurrentStarsCompleteWithoutReconcilingFinalEvent() {
        val source = "рекуперация"
        val t1 = CampaignTask.T1("l1-t1", 1)
        val t2 = CampaignTask.T2("l1-t2", 'к', 1)
        val level = CampaignLevel(1, source, null, 2, listOf(t1, t2))
        val old = Campaign(emptyList(), listOf(level))
        val revised = old.copy(levels = listOf(level.copy(requiredStars = 1, tasks = listOf(t1))))
        val saved = CampaignProgress(
            levels = mapOf(source to levelProgress(listOf("река"), setOf(t1.id))),
            campaignId = CampaignIdentity.of(old),
        )
        val result = CampaignProgressReconciler.reconcile(saved, revised, index)
        assertFalse(CampaignRules.summary(old, saved).isMaster)
        assertTrue(CampaignRules.summary(revised, result.state).isMaster)
        assertFalse(result.state.finaleReached)
        assertFalse(CampaignRules.consumeFinaleDialog(result.state).showDialog)
    }

    @Test fun t8ReconciliationRechecksPurchasedTargetAndStarWhenTaskChanges() {
        val source = "рекуперация"
        val task = CampaignTask.T8("l1-t8", 2)
        val level = CampaignLevel(1, source, null, 1, listOf(task))
        val campaign = Campaign(emptyList(), listOf(level))
        val current = CurrentCampaignLevel(level, GameState.start(source, index))
        val purchased = HintRules.next(current).state.hints
        assertEquals(HintTarget("перец", task.id, TaskType.T8), purchased.ladder.target)
        val saved = CampaignProgress(levels = mapOf(source to levelProgress(
            listOf("река"), setOf(task.id), purchased)), campaignId = CampaignIdentity.of(campaign))

        val restored = CampaignProgressReconciler.reconcile(saved, campaign, index).state.levels.getValue(source)
        assertEquals(setOf(task.id), restored.completedTaskIds)
        assertEquals(purchased, restored.hints)

        val stricter = campaign.copy(levels = listOf(level.copy(tasks = listOf(task.copy(minLength = 6)))))
        val result = CampaignProgressReconciler.reconcile(saved, stricter, index, previousCampaign = campaign)
        val changed = result.state.levels.getValue(source)
        assertEquals(listOf("река"), changed.found)
        assertTrue(changed.completedTaskIds.isEmpty())
        assertNull(changed.hints.ladder.target)
        assertEquals(purchased.paidUnits, changed.hints.paidUnits)
        assertEquals(purchased.shownSteps, changed.hints.shownSteps)
        assertTrue(result.changes.any { it.kind == ReconciliationChangeKind.HINT_LADDER_RESET })

        val retyped = campaign.copy(levels = listOf(level.copy(tasks = listOf(CampaignTask.T1(task.id, 2)))))
        val retypedSave = CampaignProgressReconciler.reconcile(saved, retyped, index).state
        assertTrue(retypedSave.levels.getValue(source).completedTaskIds.isEmpty())
    }

    @Test fun t5RestoresPartialProgressAndReevaluatesStarWhenCountChanges() {
        val source = "рекуперация"
        val index = WordIndex(listOf("река", "рука", "каре", "рак"))
        val task = CampaignTask.T5("l1-t5", "ка", 4, n = 2)
        val level = CampaignLevel(1, source, null, 1, listOf(task))
        val campaign = Campaign(emptyList(), listOf(level))
        val current = CurrentCampaignLevel(level, GameState.start(source, index, listOf("река", "РЁКА")))
        val purchased = HintRules.next(current).state.hints
        assertEquals(HintTarget("рука", task.id, TaskType.T5), purchased.ladder.target)
        assertTrue(purchased.ladder.revealedPositions.containsAll(setOf(2, 3)))

        val saved = CampaignProgress(levels = mapOf(source to levelProgress(
            current.game.found, emptySet(), purchased)), campaignId = CampaignIdentity.of(campaign))
        val restored = CampaignProgressReconciler.reconcile(saved, campaign, index).state
        val reopened = requireNotNull(CampaignRules.openLevel(campaign, restored, 1, index))
        assertEquals(TaskProgress(task.id, 1, 2, false), TaskRules.evaluate(reopened, 4).progress.single())
        assertEquals(purchased, reopened.hints)
        val finished = TaskRules.submit(reopened, "рука", 4).evaluation
        assertEquals(setOf(task.id), finished.newlyCompletedTaskIds)

        val legacy = campaign.copy(levels = listOf(level.copy(tasks = listOf(task.copy(n = 1)))))
        val oldSave = saved.copy(levels = mapOf(source to levelProgress(listOf("река"), setOf(task.id), purchased)))
        val upgraded = CampaignProgressReconciler.reconcile(oldSave, campaign, index, previousCampaign = legacy)
        assertTrue(upgraded.state.levels.getValue(source).completedTaskIds.isEmpty())
        assertEquals(purchased, upgraded.state.levels.getValue(source).hints)

        val differentEnding = campaign.copy(levels = listOf(level.copy(tasks = listOf(task.copy(ending = "ре")))))
        val reset = CampaignProgressReconciler.reconcile(saved, differentEnding, index).state.levels.getValue(source)
        assertNull(reset.hints.ladder.target)
        assertEquals(purchased.paidUnits, reset.hints.paidUnits)
        assertEquals(purchased.shownSteps, reset.hints.shownSteps)
    }

    @Test fun hintedWordsAreNormalizedAndFilteredEvenWithoutSavedLevels() {
        for (levels in listOf(emptyMap(), mapOf("рекуперация" to CampaignLevelProgress()),
            mapOf("прежний" to CampaignLevelProgress()))) {
            val saved = CampaignProgress(levels = levels, hintedWords = setOf("РЕКА", "перёц", "удалено"))
            val reconciled = CampaignProgressReconciler.reconcile(saved, campaign("рекуперация"), index).state
            assertEquals(setOf("река", "перец"), reconciled.hintedWords)
            assertEquals(reconciled, CampaignProgressReconciler.reconcile(reconciled, campaign("рекуперация"), index).state)
        }
        assertTrue(CampaignRules.reset().hintedWords.isEmpty())
    }

    @Test fun sameWordsKeepFoundStarsFrontierAndFinale() {
        val campaign = campaign("рекуперация", "опровержение")
        val saved = CampaignProgress(
            levels = mapOf("рекуперация" to levelProgress(listOf("каре", "река"), setOf("l1-t1"))),
            highestUnlockedLevel = 2,
            finaleReached = true,
            finaleShown = true,
            campaignId = CampaignIdentity.LEGACY_SHORT15_SHA,
        )
        val result = CampaignProgressReconciler.reconcile(saved, campaign, index)
        assertTrue(result.isCompatible)
        assertEquals(CampaignIdentity.of(campaign), result.state.campaignId)
        assertEquals(listOf("каре", "река"), result.state.levels.getValue("рекуперация").found)
        assertTrue("l1-t1" in result.state.levels.getValue("рекуперация").completedTaskIds)
        assertEquals(2, result.state.highestUnlockedLevel)
        assertTrue(result.state.finaleReached)
        assertTrue(result.state.finaleShown)
        assertTrue(result.changes.any { it.kind == ReconciliationChangeKind.CAMPAIGN_ID_UPDATED })
    }

    @Test fun changedThresholdKeepsAlreadyEarnedStar() {
        val old = campaign("рекуперация")
        val new = Campaign(
            listOf(Stage(1, 1, 1)),
            listOf(CampaignLevel(1, "рекуперация", 1, 2, listOf(CampaignTask.T1("l1-t1", 3)))),
        )
        val saved = CampaignProgress(
            levels = mapOf("рекуперация" to levelProgress(listOf("каре"), setOf("l1-t1"))),
            campaignId = CampaignIdentity.of(old),
        )
        val result = CampaignProgressReconciler.reconcile(saved, new, index)
        assertEquals(setOf("l1-t1"), result.state.levels.getValue("рекуперация").completedTaskIds)
        assertTrue(result.changes.any { it.kind == ReconciliationChangeKind.TASK_STARS_PRESERVED })
    }

    @Test fun changedTaskListKeepsStarsAndAddsTasksSatisfiedByFound() {
        val old = Campaign(
            listOf(Stage(1, 1, 1)),
            listOf(CampaignLevel(1, "рекуперация", 1, 1, listOf(
                CampaignTask.T1("l1-t1", 1),
                CampaignTask.T6("l1-t6", "cat", 2, listOf("каре", "река")),
            ))),
        )
        val new = Campaign(
            listOf(Stage(1, 1, 1)),
            listOf(CampaignLevel(1, "рекуперация", 1, 1, listOf(
                CampaignTask.T1("l1-t1", 1),
                CampaignTask.T6("l1-t6", "cat", 2, listOf("каре")),
                CampaignTask.T2("l1-t2", 'к', 1),
            ))),
        )
        val saved = CampaignProgress(
            levels = mapOf("рекуперация" to levelProgress(listOf("каре", "река"), setOf("l1-t1", "l1-t6"))),
            campaignId = CampaignIdentity.of(old),
        )
        val result = CampaignProgressReconciler.reconcile(saved, new, index)
        assertEquals(setOf("l1-t1", "l1-t6", "l1-t2"),
            result.state.levels.getValue("рекуперация").completedTaskIds)
        assertTrue(result.changes.any {
            it.kind == ReconciliationChangeKind.TASK_COMPLETED_FROM_FOUND && it.detail == "l1-t2"
        })
    }

    @Test fun removedTaskLosesItsStarAndIsNotTransferred() {
        val old = campaign("рекуперация")
        val new = Campaign(
            listOf(Stage(1, 1, 1)),
            listOf(CampaignLevel(1, "рекуперация", 1, 1, listOf(CampaignTask.T1("l1-t1", 1)))),
        )
        val saved = CampaignProgress(
            levels = mapOf("рекуперация" to levelProgress(listOf("каре"), setOf("l1-t1", "removed"))),
            campaignId = CampaignIdentity.of(old),
        )
        val result = CampaignProgressReconciler.reconcile(saved, new, index)
        assertEquals(setOf("l1-t1"), result.state.levels.getValue("рекуперация").completedTaskIds)
        assertTrue(result.changes.any { it.kind == ReconciliationChangeKind.TASK_REMOVED && it.detail == "removed" })
    }

    @Test fun changedLevelWordResetsOnlyThatLevel() {
        val old = campaign("рекуперация", "опровержение")
        val new = campaign("рекуперация", "хлопкопункт")
        val saved = CampaignProgress(
            levels = mapOf(
                "рекуперация" to levelProgress(listOf("каре"), setOf("l1-t1")),
                "опровержение" to levelProgress(listOf("перо"), setOf("l2-t1")),
            ),
            highestUnlockedLevel = 2,
            campaignId = CampaignIdentity.of(old),
        )
        val result = CampaignProgressReconciler.reconcile(saved, new, index)
        assertTrue(result.isCompatible)
        assertEquals(setOf("l1-t1"), result.state.levels.getValue("рекуперация").completedTaskIds)
        assertNull(result.state.levels["опровержение"])
        assertEquals(listOf("опровержение"), result.resetLevels.map { it.word })
        assertEquals(2, result.state.highestUnlockedLevel)
    }

    @Test fun swappedLevelsKeepProgressByWord() {
        fun withWordTasks(first: String, second: String) = Campaign(
            listOf(Stage(1, 1, 2)),
            listOf(
                CampaignLevel(1, first, 1, 1, listOf(CampaignTask.T1("task-$first", 1))),
                CampaignLevel(2, second, 1, 1, listOf(CampaignTask.T1("task-$second", 1))),
            ),
        )
        val old = withWordTasks("рекуперация", "опровержение")
        val new = withWordTasks("опровержение", "рекуперация")
        assertEquals(CampaignIdentity.of(old), CampaignIdentity.of(new))
        val saved = CampaignProgress(
            levels = mapOf(
                "рекуперация" to levelProgress(listOf("каре"), setOf("task-рекуперация")),
                "опровержение" to levelProgress(listOf("перо"), setOf("task-опровержение")),
            ),
            highestUnlockedLevel = 2,
            campaignId = CampaignIdentity.of(old),
        )
        val result = CampaignProgressReconciler.reconcile(saved, new, index)
        assertEquals(setOf("task-рекуперация"),
            result.state.levels.getValue("рекуперация").completedTaskIds)
        assertEquals(setOf("task-опровержение"),
            result.state.levels.getValue("опровержение").completedTaskIds)
        assertEquals(2, result.state.highestUnlockedLevel)
    }

    @Test fun frontierNeverDecreases() {
        val campaign = campaign("рекуперация", "опровержение", "хлопкопункт")
        val saved = CampaignProgress(highestUnlockedLevel = 3, campaignId = "old")
        val result = CampaignProgressReconciler.reconcile(saved, campaign, index)
        assertEquals(3, result.state.highestUnlockedLevel)
    }

    @Test fun completelyDifferentWordsAreIncompatibleAndNotGuessed() {
        val campaign = campaign("рекуперация")
        val saved = CampaignProgress(
            levels = mapOf("чужое" to levelProgress(listOf("кот"), setOf("old"))),
            highestUnlockedLevel = 5,
            finaleReached = true,
            campaignId = "old-30",
        )
        val result = CampaignProgressReconciler.reconcile(saved, campaign, index)
        assertFalse(result.isCompatible)
        assertEquals("no-matching-level-words", result.incompatibleReason)
        assertTrue(result.state.levels.isEmpty())
        assertEquals(1, result.state.highestUnlockedLevel)
    }

    @Test fun reusedTaskIdWithDifferentSemanticsDoesNotKeepOldStar() {
        val old = campaign("рекуперация")
        val new = Campaign(
            listOf(Stage(1, 1, 1)),
            listOf(CampaignLevel(1, "рекуперация", 1, 1, listOf(CampaignTask.T1("l1-t1", 5)))),
        )
        val saved = CampaignProgress(
            levels = mapOf("рекуперация" to levelProgress(listOf("каре"), setOf("l1-t1"))),
            campaignId = CampaignIdentity.of(old),
        )
        val withoutHistory = CampaignProgressReconciler.reconcile(saved, new, index)
        assertTrue("l1-t1" in withoutHistory.state.levels.getValue("рекуперация").completedTaskIds)

        val withHistory = CampaignProgressReconciler.reconcile(saved, new, index, previousCampaign = old)
        assertFalse("l1-t1" in withHistory.state.levels.getValue("рекуперация").completedTaskIds)
        assertTrue(withHistory.changes.any { it.kind == ReconciliationChangeKind.TASK_SEMANTICS_CHANGED })
    }

    @Test fun reusedIdWithAnotherTaskTypeIsRejectedEvenWithoutPreviousCampaign() {
        val old = campaign("рекуперация")
        // ID l1-t2 раньше принадлежал T2, теперь это T1 с другим условием.
        val new = Campaign(
            listOf(Stage(1, 1, 1)),
            listOf(CampaignLevel(1, "рекуперация", 1, 1, listOf(CampaignTask.T1("l1-t2", 1)))),
        )
        val saved = CampaignProgress(
            levels = mapOf("рекуперация" to levelProgress(emptyList(), setOf("l1-t2"))),
            campaignId = CampaignIdentity.of(old),
        )
        val result = CampaignProgressReconciler.reconcile(saved, new, index)
        assertFalse("l1-t2" in result.state.levels.getValue("рекуперация").completedTaskIds)
        assertTrue(result.changes.any {
            it.kind == ReconciliationChangeKind.TASK_SEMANTICS_CHANGED && it.detail == "l1-t2:T1"
        })
    }

    @Test fun hintLadderForMissingTargetResetsButPurchasesStay() {
        val old = campaign("рекуперация")
        val hints = HintState(HintLadder(HintTarget("исчезнувшее", "l1-t1", TaskType.T1)), shownSteps = 4, paidUnits = 2)
        val saved = CampaignProgress(
            levels = mapOf("рекуперация" to levelProgress(listOf("каре"), setOf("l1-t1"), hints)),
            campaignId = CampaignIdentity.of(old),
        )
        val result = CampaignProgressReconciler.reconcile(saved, old, index)
        val restored = result.state.levels.getValue("рекуперация").hints
        assertNull(restored.ladder.target)
        assertEquals(4, restored.shownSteps)
        assertEquals(2, restored.paidUnits)
        assertTrue(result.changes.any { it.kind == ReconciliationChangeKind.HINT_LADDER_RESET })
    }

    @Test fun invalidFoundWordsAreDroppedButValidOnesStay() {
        val campaign = campaign("рекуперация")
        val saved = CampaignProgress(
            levels = mapOf("рекуперация" to levelProgress(listOf("каре", "чужое"), setOf("l1-t1"))),
            campaignId = CampaignIdentity.of(campaign),
        )
        val result = CampaignProgressReconciler.reconcile(saved, campaign, index)
        assertEquals(listOf("каре"), result.state.levels.getValue("рекуперация").found)
        assertTrue(result.changes.any { it.kind == ReconciliationChangeKind.FOUND_WORDS_FILTERED })
    }

    @Test fun excludedDictionaryWordsAreRemovedButStarsStay() {
        // Both excluded words were formable and accepted in the previous dictionary.
        val source = "печенькаибо"
        val campaign = campaign(source)
        val oldIndex = WordIndex(TestData.index.words + listOf("печенька", "ибо"))
        var oldGame = GameState.start(source, oldIndex)
        for (word in listOf("печенька", "ибо")) {
            val submission = oldGame.submit(word, oldIndex)
            assertEquals(AnswerResult.CORRECT, submission.result)
            oldGame = submission.state
        }
        val saved = CampaignProgress(
            levels = mapOf(source to levelProgress(oldGame.found, setOf("l1-t1"))),
            campaignId = CampaignIdentity.of(campaign),
        )
        val result = CampaignProgressReconciler.reconcile(saved, campaign, TestData.index)
        assertTrue(result.isCompatible)
        assertEquals(emptyList(), result.state.levels.getValue(source).found)
        assertEquals(setOf("l1-t1"), result.state.levels.getValue(source).completedTaskIds)
        assertTrue(result.changes.any { it.kind == ReconciliationChangeKind.FOUND_WORDS_FILTERED })
    }

    @Test fun retroactiveAchievementsAreGrantedByFoundWordsAndStarsDuringReconciliation() {
        val source = "абвгдежзий"
        val richWords = listOf("абвгд", "бвгд", "абвгдеж", "бвгдежзи", "вгдежзий", "абвгдежзи",
            "абвгдежз", "бвгдежзий")
        val richIndex = WordIndex(richWords)
        val campaignWithOptionalTasks = Campaign(
            listOf(Stage(1, 1, 1)),
            listOf(CampaignLevel(1, source, 1, 1, listOf(
                CampaignTask.T1("l1-t1", 1), CampaignTask.T1("l1-t2", 1)))),
        )
        val saved = CampaignProgress(
            levels = mapOf(source to levelProgress(richWords, setOf("l1-t1", "l1-t2"))),
            campaignId = "old",
        )
        val result = CampaignProgressReconciler.reconcile(saved, campaignWithOptionalTasks, richIndex)
        val savedLevel = result.state.levels.getValue(source)
        assertTrue(savedLevel.achievements.containsAll(LevelAchievement.active))
        assertFalse(LevelAchievement.STRAIGHT_A in savedLevel.achievements)
        assertTrue(result.changes.any {
            it.kind == ReconciliationChangeKind.ACHIEVEMENTS_GRANTED && it.levelWord == source &&
                it.detail?.contains(LevelAchievement.GIANT.name) == true
        })
        // Решение Дано: достижение не меняет звёзды, границу и счётчики подсказок.
        assertEquals(2, CampaignRules.stars(campaignWithOptionalTasks.levels.first(), result.state))
        assertEquals(1, result.state.highestUnlockedLevel)
        assertEquals(0, savedLevel.hints.shownSteps)
    }

    @Test fun retroactiveGrantIsIdempotentAndSilentOnRepeat() {
        val source = "рекуперация"
        val campaign = Campaign(
            listOf(Stage(1, 1, 1)),
            listOf(CampaignLevel(1, source, 1, 1, listOf(CampaignTask.T1("l1-t1", 1)))),
        )
        val saved = CampaignProgress(levels = mapOf(source to levelProgress(
            listOf("каре", "река"), setOf("l1-t1"))), campaignId = "old")
        val first = CampaignProgressReconciler.reconcile(saved, campaign, index)
        assertTrue(first.changes.any { it.kind == ReconciliationChangeKind.ACHIEVEMENTS_GRANTED })
        val second = CampaignProgressReconciler.reconcile(first.state, campaign, index)
        assertEquals(first.state, second.state)
        assertFalse(second.changes.any { it.kind == ReconciliationChangeKind.ACHIEVEMENTS_GRANTED })
    }

    @Test fun retiredStraightAInOldSaveIsReadSafelyAndSilent() {
        val source = "рекуперация"
        val campaign = campaign(source)
        val saved = CampaignProgress(levels = mapOf(source to CampaignLevelProgress(
            found = listOf("каре", "река"),
            completedTaskIds = setOf("l1-t1"),
            achievements = setOf(LevelAchievement.EXPERT, LevelAchievement.STRAIGHT_A),
            hintsUsed = true,
        )), campaignId = "old")
        val result = CampaignProgressReconciler.reconcile(saved, campaign, index)
        assertTrue(result.isCompatible)
        val level = result.state.levels.getValue(source)
        // Другие награды не сбрасываются; устаревшая запись не выдаётся и не считается активной.
        assertTrue(LevelAchievement.EXPERT in level.achievements)
        assertFalse(LevelAchievement.STRAIGHT_A in AchievementRules.active(level.achievements))
        assertFalse(result.changes.any {
            it.kind == ReconciliationChangeKind.ACHIEVEMENTS_GRANTED &&
                it.detail?.contains(LevelAchievement.STRAIGHT_A.name) == true
        })
    }

    @Test fun earnedAchievementsSurviveThresholdDictionaryAndOtherLevelWordChanges() {
        val firstWord = "рекуперация"
        val secondWord = "опровержение"
        val old = campaign(firstWord, secondWord)
        val new = Campaign(
            listOf(Stage(1, 1, 2)),
            listOf(
                CampaignLevel(1, firstWord, 1, 1, listOf(CampaignTask.T1("l1-t1", 4))),
                CampaignLevel(2, "хлопкопункт", 1, 1, listOf(CampaignTask.T1("l2-t1", 1))),
            ),
        )
        val saved = CampaignProgress(levels = mapOf(
            firstWord to levelProgress(listOf("каре"), setOf("l1-t1")).copy(
                achievements = setOf(LevelAchievement.EXPERT, LevelAchievement.GIANT, LevelAchievement.NO_HINTS),
                hintsUsed = true,
            ),
            secondWord to levelProgress(listOf("перо"), setOf("l2-t1")).copy(
                achievements = setOf(LevelAchievement.COLLECTOR),
            ),
        ), highestUnlockedLevel = 2, campaignId = CampaignIdentity.of(old))
        val result = CampaignProgressReconciler.reconcile(saved, new, index, previousCampaign = old)
        val firstLevel = result.state.levels.getValue(firstWord)
        assertEquals(setOf(LevelAchievement.EXPERT, LevelAchievement.GIANT, LevelAchievement.NO_HINTS,
            LevelAchievement.COLLECTOR),
            firstLevel.achievements)
        assertTrue(firstLevel.hintsUsed)
        assertFalse(result.changes.any {
            it.kind == ReconciliationChangeKind.ACHIEVEMENTS_GRANTED && it.levelWord == firstWord &&
                it.detail?.contains(LevelAchievement.GIANT.name) == true
        })
        // Смена исходного слова другого уровня архивирует только его прогресс.
        assertEquals(listOf(secondWord), result.resetLevels.map { it.word })
        assertNull(result.state.levels[secondWord])
        assertEquals(setOf(LevelAchievement.COLLECTOR), result.state.levels.getValue("хлопкопункт").achievements)
    }

    @Test fun hintsUsedIsDerivedForOldSavesWithoutTheField() {
        val source = "рекуперация"
        val campaign = campaign(source)
        fun reconciled(hints: HintState) = CampaignProgressReconciler.reconcile(
            CampaignProgress(levels = mapOf(source to levelProgress(listOf("каре"), emptySet(), hints))),
            campaign, index,
        ).state.levels.getValue(source)
        val shown = reconciled(HintState(shownSteps = 2))
        assertTrue(shown.hintsUsed)
        assertEquals(true, shown.paidHintsUsed)
        val paid = reconciled(HintState(paidUnits = 1))
        assertTrue(paid.hintsUsed)
        assertEquals(true, paid.paidHintsUsed)
        val unused = reconciled(HintState())
        assertFalse(unused.hintsUsed)
        assertEquals(false, unused.paidHintsUsed)
    }

    @Test fun achievementsSurviveSourceReplacementAndRestartWithNoPreviousCampaign() {
        val old = campaign("рекуперация", "опровержение")
        val earned = setOf(LevelAchievement.EXPERT, LevelAchievement.GIANT)
        val seed = CampaignProgress(levels = mapOf(
            "рекуперация" to CampaignLevelProgress(achievements = earned, hintsUsed = true, paidHintsUsed = true),
            "опровержение" to CampaignLevelProgress(
                achievements = setOf(LevelAchievement.COLLECTOR), hintsUsed = true, paidHintsUsed = false,
            ),
        ), highestUnlockedLevel = 2)
        val saved = CampaignProgressReconciler.reconcile(seed, old, index).state
        val changed = campaign("хлопкопункт", "опровержение")
        val first = CampaignProgressReconciler.reconcile(saved, changed, index)
        assertTrue(first.isCompatible)
        val replacement = first.state.levels.getValue("хлопкопункт")
        assertEquals(earned, replacement.achievements)
        assertTrue(replacement.hintsUsed)
        assertEquals(true, replacement.paidHintsUsed)
        assertTrue(replacement.found.isEmpty())
        assertTrue(replacement.completedTaskIds.isEmpty())
        assertEquals(saved.levels.getValue("опровержение"), first.state.levels.getValue("опровержение"))
        assertFalse(first.changes.any { it.kind == ReconciliationChangeKind.ACHIEVEMENTS_GRANTED })
        assertEquals(first.state, CampaignProgressReconciler.reconcile(first.state, changed, index).state)

        // Даже полная замена слов не отнимает достижения и не восстанавливает звёзды.
        val replacedAll = campaign("хлопкопункт", "селитроварня")
        val fullReplacement = CampaignProgressReconciler.reconcile(saved, replacedAll, index)
        assertTrue(fullReplacement.isCompatible)
        assertEquals(earned, fullReplacement.state.levels.getValue("хлопкопункт").achievements)
        assertEquals(setOf(LevelAchievement.COLLECTOR),
            fullReplacement.state.levels.getValue("селитроварня").achievements)
        assertEquals(false, fullReplacement.state.levels.getValue("селитроварня").paidHintsUsed)
    }

    @Test fun sourceReplacementWithKnownHistoryRetainsAchievementsButNotAnswers() {
        val old = campaign("рекуперация")
        val saved = CampaignProgress(levels = mapOf("рекуперация" to levelProgress(
            listOf("каре"), setOf("l1-t1")).copy(achievements = setOf(LevelAchievement.EXPERT))))
        val result = CampaignProgressReconciler.reconcile(saved, campaign("хлопкопункт"), index,
            previousCampaign = old)
        assertTrue(result.isCompatible)
        val replacement = result.state.levels.getValue("хлопкопункт")
        assertEquals(setOf(LevelAchievement.EXPERT), replacement.achievements)
        assertTrue(replacement.found.isEmpty())
        assertTrue(replacement.completedTaskIds.isEmpty())
    }

    @Test fun unaddressableAchievementsRemainStoredWithoutAffectingOtherLevels() {
        val target = campaign("рекуперация")
        val orphan = CampaignLevelProgress(
            achievements = setOf(LevelAchievement.GIANT), hintsUsed = true, paidHintsUsed = true,
        )
        val result = CampaignProgressReconciler.reconcile(
            CampaignProgress(levels = mapOf("прежнее" to orphan.copy(found = listOf("кот")))), target, index)
        assertEquals(listOf("прежнее"), result.resetLevels.map { it.word })
        assertEquals(orphan, result.state.levels.getValue("прежнее"))
        assertNull(result.state.levels["рекуперация"])
        assertEquals(0, CampaignRules.summary(target, result.state).stars)
        val again = CampaignProgressReconciler.reconcile(result.state, target, index)
        assertEquals(result.state, again.state)
        assertTrue(again.resetLevels.isEmpty())
    }

    @Test fun numberAddressedLevelWithoutHistoryIsArchivedNotGuessed() {
        val campaign = campaign("рекуперация")
        val saved = CampaignProgress(
            levels = mapOf(
                "1" to levelProgress(listOf("каре"), setOf("l1-t1")),
                "рекуперация" to levelProgress(listOf("река"), setOf("l1-t1")),
            ),
            campaignId = "old",
        )
        val result = CampaignProgressReconciler.reconcile(saved, campaign, index)
        assertTrue(result.resetLevels.any { it.word == "1" && it.reason == "number-addressed-level-without-history" })
        assertEquals(listOf("река"), result.state.levels.getValue("рекуперация").found)
    }

    @Test fun numberAddressedLevelUsesOnlyExplicitHistoricalMapping() {
        val campaign = campaign("рекуперация")
        val saved = CampaignProgress(
            levels = mapOf("1" to levelProgress(listOf("каре"), setOf("l1-t1"))),
            campaignId = "old",
        )
        val result = CampaignProgressReconciler.reconcile(
            saved, campaign, index, historicalLevelWords = mapOf(1 to "рекуперация"),
        )
        assertEquals(setOf("l1-t1"), result.state.levels.getValue("рекуперация").completedTaskIds)
    }
}

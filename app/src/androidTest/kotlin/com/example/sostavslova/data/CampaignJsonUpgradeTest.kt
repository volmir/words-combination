package com.example.sostavslova.data

import com.example.sostavslova.data.jsonstore.PreferenceDataStoreFactory
import com.example.sostavslova.data.jsonstore.edit
import com.example.sostavslova.data.jsonstore.stringPreferencesKey
import androidx.test.platform.app.InstrumentationRegistry
import com.example.sostavslova.BuildConfig
import com.example.sostavslova.core.Alphabet
import com.example.sostavslova.core.CampaignIdentity
import com.example.sostavslova.core.CampaignRules

import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.HintRules
import com.example.sostavslova.core.HintStage
import com.example.sostavslova.core.LevelAchievement
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CampaignJsonUpgradeTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun t5DefaultsToOneAndAcceptsTwoAndAnOptionalExclusion() {
        fun withCount(n: Any, excluded: org.json.JSONArray? = null): String {
            val root = JSONObject(miniCampaignJson)
            val tasks = root.getJSONArray("levels").getJSONObject(0).getJSONArray("tasks")
            val task = tasks.getJSONObject(tasks.length() - 1).put("n", n)
            if (excluded != null) task.put("excludedWords", excluded)
            return root.toString()
        }

        val legacy = CampaignJson.decode(miniCampaignJson)
        assertEquals(legacy, CampaignJson.decode(withCount(1)))
        assertEquals(CampaignTask.T5("ending", "ка", 3, n = 2),
            CampaignJson.decode(withCount(2)).levels.first().tasks.last())
        val revised = withCount(2, org.json.JSONArray(listOf("река")))
        assertEquals(CampaignTask.T5("ending", "ка", 3, n = 2, excludedWords = listOf("река")),
            CampaignJson.decode(revised).levels.first().tasks.last())
        for (invalid in listOf(JSONObject.NULL, "2", 2.5, 0, -1, 3)) {
            assertThrows(IllegalArgumentException::class.java) { CampaignJson.decode(withCount(invalid)) }
        }
    }

    @Test fun t8DecodesDefaultAndExplicitMinimumWithoutChangingLegacyTasks() {
        fun withT8(n: Any, minimum: Any?): String {
            val root = JSONObject(miniCampaignJson)
            val tasks = root.getJSONArray("levels").getJSONObject(1).getJSONArray("tasks")
            val t8 = JSONObject().put("id", "l2-t8").put("type", "T8").put("n", n)
            if (minimum != null) t8.put("minLength", minimum)
            tasks.put(t8)
            return root.toString()
        }

        val legacy = CampaignJson.decode(miniCampaignJson)
        val default = CampaignJson.decode(withT8(2, null))
        assertEquals(legacy.levels.first(), default.levels.first())
        assertEquals(legacy.levels.last().tasks + CampaignTask.T8("l2-t8", 2, 5), default.levels.last().tasks)
        assertEquals(CampaignTask.T8("l2-t8", 2, 6), CampaignJson.decode(withT8(2, 6)).levels.last().tasks.last())
        for (invalid in listOf(JSONObject.NULL, "5", 5.5, 4, 7)) {
            assertThrows(IllegalArgumentException::class.java) { CampaignJson.decode(withT8(2, invalid)) }
        }
        for (invalid in listOf("2", 2.5, 0, -1)) {
            assertThrows(IllegalArgumentException::class.java) { CampaignJson.decode(withT8(invalid, 5)) }
        }
    }

    @Test fun t9ReadsPositiveIntegerThresholdWithoutChangingExistingLevels() {
        fun withT9(n: Any?): String {
            val root = JSONObject(miniCampaignJson)
            val tasks = root.getJSONArray("levels").getJSONObject(1).getJSONArray("tasks")
            tasks.put(JSONObject().put("id", "l2-t9").put("type", "T9").put("n", n))
            return root.toString()
        }

        val legacy = CampaignJson.decode(miniCampaignJson)
        val decoded = CampaignJson.decode(withT9(2))
        assertEquals(legacy.levels.first(), decoded.levels.first())
        assertEquals(legacy.levels.last().tasks + CampaignTask.T9("l2-t9", 2), decoded.levels.last().tasks)
        for (invalid in listOf(null, "2", 2.5, 0, -1, 33)) {
            assertThrows(IllegalArgumentException::class.java) { CampaignJson.decode(withT9(invalid)) }
        }
    }

    @Test fun explicitBudgetIsRequiredForEveryLevelInNewPackages() {
        fun withBudgets(first: Any, second: Any?): String {
            val root = JSONObject(miniCampaignJson)
            val levels = root.getJSONArray("levels")
            levels.getJSONObject(0).put("initialHintBudget", first)
            if (second != null) levels.getJSONObject(1).put("initialHintBudget", second)
            return root.toString()
        }

        fun decodeExplicit(text: String) = CampaignJson.decode(text, requireInitialHintBudget = true)

        assertEquals(listOf(3, 4), decodeExplicit(withBudgets(3, 4)).levels.map { it.initialHintBudget })
        assertEquals(listOf(3, 5), CampaignJson.decode(withBudgets(3, null)).levels.map { it.initialHintBudget })
        for (invalid in listOf(null, JSONObject.NULL, "3", 3.5, 2, 6)) {
            val failure = runCatching { decodeExplicit(withBudgets(3, invalid)) }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException && failure.message.orEmpty().contains("initialHintBudget"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CampaignJson.decode(withBudgets(3, 2))
        }
    }

    @Test fun explicitVisualStagesDeriveMembershipAndCanBeRemoved() {
        val words = listOf("картотека", "трактор", "камера", "подставка", "колесо", "телефон", "погода")
        val numbers = listOf(70, 8, 61, 58, 42, 31, 16)
        val levels = JSONArray()
        val stages = JSONArray()
        words.forEachIndexed { index, word ->
            val number = index + 1
            val task = JSONObject().put("id", "count-$number").put("type", "T1").put("n", 1)
            levels.put(JSONObject().put("number", number).put("word", word)
                .put("initialHintBudget", 3 + index % 3).put("requiredStars", 1)
                .put("tasks", JSONArray().put(task)))
            stages.put(JSONObject().put("number", numbers[index])
                .put("firstLevel", number).put("lastLevel", number).put("titleKey", "stage_riddles"))
        }
        val root = JSONObject().put("version", 2).put("countMinLength", 4)
            .put("levels", levels).put("stages", stages)
        val grouped = CampaignJson.decode(root.toString())
        assertEquals(numbers, grouped.levels.map { it.stage })
        assertEquals(List(7) { "stage_riddles" }, grouped.stages.map { it.titleKey })

        val firstLevel = levels.getJSONObject(0)
        firstLevel.put("stage", numbers.first())
        assertEquals(grouped, CampaignJson.decode(root.toString()))
        firstLevel.put("stage", numbers.last())
        assertThrows(IllegalArgumentException::class.java) { CampaignJson.decode(root.toString()) }
        firstLevel.remove("stage")

        stages.getJSONObject(0).put("titleKey", "unknown")
        assertThrows(IllegalArgumentException::class.java) { CampaignJson.decode(root.toString()) }
        stages.getJSONObject(0).remove("titleKey")
        assertThrows(IllegalArgumentException::class.java) { CampaignJson.decode(root.toString()) }

        root.put("stages", JSONArray())
        val ungrouped = CampaignJson.decode(root.toString())
        assertTrue(ungrouped.stages.isEmpty())
        assertEquals(grouped.levels.map { it.copy(stage = null) }, ungrouped.levels)
        assertEquals(CampaignIdentity.of(grouped), CampaignIdentity.of(ungrouped))
        firstLevel.remove("initialHintBudget")
        val failure = assertThrows(IllegalArgumentException::class.java) { CampaignJson.decode(root.toString()) }
        assertTrue(failure.message.orEmpty().contains("initialHintBudget"))
    }

    @Test fun newProductionProfileRequiresBudgetEvenWithLegacyStageReferences() {
        val profile = "short10-all-stars-v1"
        val levels = JSONArray()
        for (number in 1..10) {
            val tasks = JSONArray().put(JSONObject().put("id", "task-$number").put("type", "T9").put("n", 2))
            levels.put(JSONObject().put("number", number).put("word", "ааабббв" + Alphabet.LETTERS[number - 1])
                .put("tasks", tasks).put("requiredStars", 1).put("initialHintBudget", 3))
        }
        val root = JSONObject().put("version", 2).put("countMinLength", 4)
            .put("stages", JSONArray()).put("levels", levels)
        val ungrouped = CampaignJson.decode(root.toString(), profile)
        assertTrue(ungrouped.levels.all { it.stage == null && it.initialHintBudget == 3 })

        val group = JSONObject().put("number", 1).put("firstLevel", 1).put("lastLevel", 10)
        root.put("stages", JSONArray().put(group))
        for (index in 0 until levels.length()) levels.getJSONObject(index).put("stage", 1)
        val missingTitle = assertThrows(IllegalArgumentException::class.java) {
            CampaignJson.decode(root.toString(), profile)
        }
        assertTrue(missingTitle.message.orEmpty().contains("titleKey"))
        group.put("titleKey", "stage_riddles")
        val grouped = CampaignJson.decode(root.toString(), profile)
        assertEquals(ungrouped.levels.map { it.copy(stage = 1) }, grouped.levels)

        levels.getJSONObject(0).remove("initialHintBudget")
        val missingBudget = assertThrows(IllegalArgumentException::class.java) {
            CampaignJson.decode(root.toString(), profile)
        }
        assertTrue(missingBudget.message.orEmpty().contains("initialHintBudget"))
        val unknownProfile = assertThrows(IllegalArgumentException::class.java) {
            CampaignJson.decode(root.toString(), "unknown")
        }
        assertTrue(unknownProfile.message.orEmpty().contains("Unknown production profile"))
    }

    @Test fun installedCampaignV2KeepsIdentityFrontierStarsWordsAndPurchasedLadderAcrossNewStore() = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }
        val levels = LevelsRepository(readCampaign = { asset("campaign.json") },
            productionProfile = BuildConfig.CAMPAIGN_PROFILE)
        val campaign = requireNotNull(levels.getCampaign())
        assertEquals(List(5) { 5 } + List(5) { 4 } + List(4) { 3 } + 4,
            campaign.levels.map { it.initialHintBudget })
        assertEquals(listOf("stage_warmup", "stage_initial", "stage_long", "stage_riddles", "stage_endings",
            "stage_master"), campaign.stages.map { it.titleKey })
        val words = WordRepository({ asset("words.txt") }).requireIndex()
        assertEquals(BuildConfig.CAMPAIGN_SHA256, campaign.contentSha256)
        val entries = JSONObject()
        campaign.levels.filter { it.number < 12 }.forEach { level ->
            entries.put(level.word, JSONObject().put("completedTaskIds", JSONArray(level.tasks.map { it.id })))
        }
        val target = campaign.levels.single { it.number == 12 }
        val longWord = target.tasks.filterIsInstance<CampaignTask.T3>().single()
        val task = target.tasks.filterIsInstance<CampaignTask.T4>().single()
        // Реальный v2-снимок всегда содержит производное поле solvedRiddleTargets:
        // «билет» найден и является целью T4, поэтому оно не может быть пустым.
        val json = JSONObject("""{"found":["билет","километр"],"completedTaskIds":["${longWord.id}"],"solvedRiddleTargets":["билет"],"hints":{
            "ownedContentVersion":1,"letterLadderVersion":1,"shownSteps":7,"paidUnits":2,
            "target":{"word":"ракета","taskId":"${task.id}","taskType":"T4"},
            "steps":[{"stage":"FIRST_LETTER","text":"р_____","revealedPositions":[0]},
            {"stage":"PATTERN","text":"р_к___","revealedPositions":[0,2]},
            {"stage":"ANSWER","text":"ракета","revealedPositions":[0,1,2,3,4,5]}],
            "nextStepIndex":2,"revealedPositions":[0,2]}}""")
        entries.put(target.word, json)
        val seed = JSONObject().put("version",2).put("campaignId",CampaignIdentity.of(campaign))
            .put("highestUnlockedLevel",12).put("levels",entries).toString()
        val file = temporary.newFolder().resolve("upgrade.json")
        val key = stringPreferencesKey("campaignProgressV2")
        var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        var store = PreferenceDataStoreFactory.create(scope = scope) { file }
        try {
            store.edit { it[key] = seed }
            var repository = ProgressRepository(store)
            val before = repository.observeCampaignProgress().first()
            val upgraded = repository.migrateCampaign(campaign, words)
            assertTrue(before.levels.values.all { it.achievements.isEmpty() })
            // Старые инварианты сохраняются; миграция добавляет только достижения.
            assertEquals(before.levels.mapValues { it.value.found }, upgraded.levels.mapValues { it.value.found })
            assertEquals(before.levels.mapValues { it.value.completedTaskIds }, upgraded.levels.mapValues { it.value.completedTaskIds })
            assertEquals(before.levels.mapValues { it.value.hints }, upgraded.levels.mapValues { it.value.hints })
            assertEquals(before.campaignId, upgraded.campaignId)
            assertEquals(before.highestUnlockedLevel, upgraded.highestUnlockedLevel)
            assertNull(upgraded.resetReason)
            val expectedAchievements = campaign.levels.filter { it.word in before.levels }.associate { level ->
                level.word to if (level.word == target.word) setOf(LevelAchievement.LONG_WORD)
                else setOf(LevelAchievement.NO_HINTS)
            }
            assertEquals(expectedAchievements, upgraded.levels.mapValues { it.value.achievements })
            // Полный набор звёзд уровня не выдаёт устаревший STRAIGHT_A.
            assertTrue(upgraded.levels.values.none { LevelAchievement.STRAIGHT_A in it.achievements })
            assertEquals(12, CampaignRules.frontier(campaign, upgraded))
            val current = requireNotNull(CampaignRules.openLevel(campaign, upgraded,12,words))
            assertEquals(listOf("билет", "километр"), current.game.found)
            assertEquals(listOf("р_____", "р_к___"), current.hints.ladder.shown.map { it.text })
            assertEquals(2,current.hints.paidUnits)
            assertEquals(1,HintRules.nextCost(current))
            repeat(2) { assertEquals(current, CampaignRules.openLevel(campaign, upgraded,12,words)) }
            val persisted = requireNotNull(store.data.first()[key])
            assertNotEquals(seed, persisted)
            val storedAchievements = JSONObject(persisted).getJSONObject("levels").let { storedLevels ->
                campaign.levels.filter { it.word in before.levels }.associate { level ->
                    val array = storedLevels.getJSONObject(level.word).getJSONArray("achievements")
                    level.word to (0 until array.length()).map { array.getString(it) }.toSet()
                }
            }
            assertEquals(
                expectedAchievements.mapValues { (_, achievements) -> achievements.map { it.name }.toSet() },
                storedAchievements,
            )
            scope.cancel();scope.coroutineContext.job.join()
            scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
            store=PreferenceDataStoreFactory.create(scope=scope) { file }
            repository=ProgressRepository(store)
            assertEquals(upgraded, repository.migrateCampaign(campaign,words))
            assertNull(repository.requestCampaignHint(campaign,12,6,words))
            assertEquals(upgraded,repository.observeCampaignProgress().first())
            val paid=requireNotNull(repository.requestCampaignHint(campaign,12,7,words))
            assertEquals(HintStage.ANSWER,paid.step?.stage)
            assertEquals(3,paid.state.hints.paidUnits)
            assertNull(repository.requestCampaignHint(campaign,12,7,words))
            val after=repository.observeCampaignProgress().first()
            assertEquals(upgraded.levels.mapValues { it.value.found },after.levels.mapValues { it.value.found })
            assertEquals(upgraded.levels.mapValues { it.value.completedTaskIds },after.levels.mapValues { it.value.completedTaskIds })
            assertEquals(upgraded.campaignId,after.campaignId)
            assertNull(after.resetReason)
        } finally { scope.cancel();scope.coroutineContext.job.join() }
    }
}

package com.example.sostavslova.data

import com.example.sostavslova.core.Campaign
import com.example.sostavslova.core.CampaignLevel
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.CampaignValidator
import com.example.sostavslova.core.HintEconomy
import com.example.sostavslova.core.ProductionCampaignProfile
import com.example.sostavslova.core.ProductionCampaignValidator
import com.example.sostavslova.core.Stage
import com.example.sostavslova.core.TaskType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** Wire decoding only. Domain structure and task parameter validation belong to :core. */
internal object CampaignJson {
    private val legacyProfiles = setOf(
        null, "", // Historical synthetic fixtures and the old default production profile.
        ProductionCampaignProfile.RELEASE_30.id,
        ProductionCampaignProfile.SHORT15_RELEASE_V1.id,
        ProductionCampaignProfile.SHORT15_ALL_STARS_V1.id,
    )

    private val legacyTitleKeys = listOf(
        "stage_warmup", "stage_initial", "stage_long", "stage_riddles", "stage_endings", "stage_master",
    )

    fun decode(
        text: String,
        productionProfile: String? = null,
        requireInitialHintBudget: Boolean = false,
    ): Campaign {
        val root = Json.parseToJsonElement(text) as? JsonObject
            ?: throw IllegalArgumentException("Expected campaign object")
        val stageRows = root.objects("stages")
        val levelRows = root.objects("levels")
        val legacyStageFormat = productionProfile in legacyProfiles && stageRows.none { "titleKey" in it } &&
            levelRows.all { "stage" in it }
        val stages = stageRows.map { row ->
            val number = row.integer("number")
            val titleKey = if (legacyStageFormat) legacyTitleKeys.getOrNull(number - 1) else row.string("titleKey")
            require(titleKey != null && StageNames.resource(titleKey) != null) {
                "Unknown titleKey for stage $number: $titleKey"
            }
            Stage(number, row.integer("firstLevel"), row.integer("lastLevel"), titleKey)
        }
        val campaign = Campaign(
            version = root.integer("version"),
            countMinLength = root.integer("countMinLength"),
            stages = stages,
            levels = levelRows.map { level ->
                val number = level.integer("number")
                val stage = stages.singleOrNull { number in it }?.number
                val stageReference = if ("stage" in level) level.integer("stage") else null
                require(stageReference == null || stageReference == stage) { "Inconsistent stage reference for level $number" }
                val initialHintBudget = if (!requireInitialHintBudget && legacyStageFormat &&
                    stageReference != null && "initialHintBudget" !in level
                ) {
                    HintEconomy.legacyInitialBudget(stageReference)
                } else {
                    level.integer("initialHintBudget")
                }
                CampaignLevel(
                    number = number,
                    word = level.string("word"),
                    stage = stage,
                    requiredStars = level.integer("requiredStars"),
                    tasks = level.objects("tasks").map(::task),
                    excludedHintTargets = level.optionalStrings("excludedHintTargets"),
                    initialHintBudget = initialHintBudget,
                )
            },
        )
        val errors = if (productionProfile == null) CampaignValidator.validate(campaign)
            else ProductionCampaignValidator.validate(campaign, productionProfile)
        require(errors.isEmpty()) { errors.joinToString("\n") }
        return campaign
    }

    private fun task(task: JsonObject): CampaignTask {
        val id = task.string("id")
        return when (TaskType.valueOf(task.string("type"))) {
            TaskType.T1 -> CampaignTask.T1(id, task.integer("n"))
            TaskType.T2 -> CampaignTask.T2(id, task.string("letter").single(), task.integer("n"))
            TaskType.T3 -> CampaignTask.T3(id, task.integer("minLength"), task.string("hintTarget"),
                task.optionalStrings("excludedWords"))
            TaskType.T4 -> CampaignTask.T4(id, task.strings("targets"))
            TaskType.T5 -> CampaignTask.T5(id, task.string("ending"), task.integer("minLength"),
                if ("n" in task) task.integer("n") else CampaignTask.T5.DEFAULT_COUNT)
            TaskType.T6 -> CampaignTask.T6(id, task.string("category"), task.integer("n"), task.strings("words"))
            TaskType.T7 -> CampaignTask.T7(id, task.string("letter").single(), task.integer("n"))
            TaskType.T8 -> CampaignTask.T8(id, task.integer("n"),
                if ("minLength" in task) task.integer("minLength") else CampaignTask.T8.DEFAULT_MIN_LENGTH)
            TaskType.T9 -> CampaignTask.T9(id, task.integer("n"))
        }
    }

    private fun JsonObject.integer(key: String): Int {
        val value = (get(key) as? JsonPrimitive)?.takeUnless { it.isString }
        return requireNotNull(value?.intOrNull) { "Expected integer: $key" }
    }

    private fun JsonObject.string(key: String): String = stringValue(get(key), key)

    private fun stringValue(value: Any?, key: String): String {
        require(value is JsonPrimitive && value.isString) { "Expected string: $key" }
        return value.content
    }

    private fun JsonObject.array(key: String): JsonArray = get(key) as? JsonArray
        ?: throw IllegalArgumentException("Expected array: $key")

    private fun JsonObject.objects(key: String): List<JsonObject> = array(key).map {
        it as? JsonObject ?: throw IllegalArgumentException("Expected object in $key")
    }

    private fun JsonObject.strings(key: String): List<String> = array(key).map { stringValue(it, key) }

    private fun JsonObject.optionalStrings(key: String): List<String> =
        if (key in this) strings(key) else emptyList()
}

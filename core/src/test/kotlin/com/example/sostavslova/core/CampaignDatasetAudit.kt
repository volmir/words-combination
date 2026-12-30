package com.example.sostavslova.core

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random
import kotlin.system.exitProcess

/** GEN-04 offline entry point. Uses the very same WordIndex/TaskRules/CampaignRules as Android. */
object CampaignDatasetAudit {
    private val forbidden = setOf("прелюбодейка", "брудершафт", "праймериз")
    private fun JSONArray.strings() = (0 until length()).map { getString(it) }
    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    private fun JSONObject.optionalStrings(key: String) = if (has(key)) getJSONArray(key).strings() else emptyList()

    private fun JSONObject.strictInt(key: String) = opt(key) as? Int
        ?: throw IllegalArgumentException("Expected integer: $key")

    internal fun decode(json: JSONObject, profile: ProductionCampaignProfile? = null): Campaign {
        val explicitBudget = profile?.requiresExplicitInitialHintBudget == true
        fun JSONObject.integer(key: String) = if (explicitBudget) strictInt(key) else getInt(key)

        val stages = json.getJSONArray("stages").objects().map { row ->
            val titleKey = if (explicitBudget || row.has("titleKey")) row.getString("titleKey") else null
            require(titleKey == null || titleKey.isNotBlank()) { "Expected nonblank titleKey" }
            Stage(row.integer("number"), row.integer("firstLevel"), row.integer("lastLevel"), titleKey)
        }
        return Campaign(
            version = json.integer("version"),
            countMinLength = json.integer("countMinLength"),
            stages = stages,
            levels = json.getJSONArray("levels").objects().map { level ->
                val number = level.integer("number")
                val reference = if (level.has("stage")) level.integer("stage") else null
                val stage = reference ?: stages.singleOrNull { number in it }?.number
                val budget = if (explicitBudget || level.has("initialHintBudget") || reference == null) {
                    level.strictInt("initialHintBudget")
                } else {
                    HintEconomy.legacyInitialBudget(reference)
                }
                CampaignLevel(
                    number = number,
                    word = level.getString("word"),
                    stage = stage,
                    requiredStars = level.integer("requiredStars"),
                    tasks = level.getJSONArray("tasks").objects().map { task ->
                        val id = task.getString("id")
                        try {
                            when (TaskType.valueOf(task.getString("type"))) {
                                TaskType.T1 -> CampaignTask.T1(id, task.integer("n"))
                                TaskType.T2 -> CampaignTask.T2(id, task.getString("letter").single(), task.integer("n"))
                                TaskType.T3 -> CampaignTask.T3(id, task.integer("minLength"), task.getString("hintTarget"),
                                    task.optionalStrings("excludedWords"))
                                TaskType.T4 -> CampaignTask.T4(id, task.getJSONArray("targets").strings())
                                TaskType.T5 -> {
                                    val n = if (task.has("n")) task.strictInt("n")
                                        else CampaignTask.T5.DEFAULT_COUNT
                                    CampaignTask.T5(id, task.getString("ending"), task.integer("minLength"), n,
                                        task.optionalStrings("excludedWords"))
                                }
                                TaskType.T6 -> CampaignTask.T6(id, task.getString("category"), task.integer("n"), task.getJSONArray("words").strings())
                                TaskType.T7 -> CampaignTask.T7(id, task.getString("letter").single(), task.integer("n"))
                                TaskType.T8 -> CampaignTask.T8(id, task.integer("n"),
                                    if (task.has("minLength")) task.integer("minLength") else CampaignTask.T8.DEFAULT_MIN_LENGTH)
                                TaskType.T9 -> CampaignTask.T9(id, task.strictInt("n"))
                            }
                        } catch (error: RuntimeException) {
                            throw IllegalArgumentException("level=$number task=$id: ${error.message}", error)
                        }
                    },
                    excludedHintTargets = level.optionalStrings("excludedHintTargets"),
                    initialHintBudget = budget,
                )
            },
        )
    }

    private fun <T> combinations(items: List<T>, count: Int): List<List<T>> {
        if (count == 0) return listOf(emptyList())
        if (count < 0 || items.size < count) return emptyList()
        return combinations(items.drop(1), count - 1).map { listOf(items.first()) + it } +
            combinations(items.drop(1), count)
    }

    fun audit(input: JSONObject): JSONObject {
        val errors = JSONArray()
        val levels = JSONArray()
        val outputHints = JSONObject()
        val output = JSONObject().put("errors", errors).put("levels", levels).put("hints", outputHints)
            .put("alphabet", Alphabet.LETTERS).put("runtime", System.getProperty("java.runtime.version"))
        fun error(reason: String, level: CampaignLevel? = null, task: CampaignTask? = null) {
            errors.put(JSONObject().put("level", level?.number ?: JSONObject.NULL)
                .put("task", task?.id ?: JSONObject.NULL).put("reason", reason))
        }
        val profileId = input.optJSONObject("profile")?.optString("id")?.takeIf { it.isNotBlank() }
            ?: input.optString("profile", "").takeIf { it.isNotBlank() }
        val profile = ProductionCampaignProfile.fromId(profileId)
        if (profile == null) {
            error("profile: Unknown production profile: $profileId")
            return output
        }
        val campaign = try {
            decode(input.getJSONObject("campaign"), profile)
        } catch (e: RuntimeException) {
            error(e.message ?: "Invalid campaign JSON")
            return output
        }
        val structural = if (input.optBoolean("production", true)) ProductionCampaignValidator.validate(campaign, profile)
            else CampaignValidator.validate(campaign)
        for (problem in structural) {
            errors.put(JSONObject().put("level", problem.levelNumber ?: JSONObject.NULL)
                .put("task", problem.taskId ?: JSONObject.NULL).put("reason", "${problem.field}: ${problem.reason}"))
        }
        if (input.optBoolean("structureOnly")) return output
        val index = WordIndex(input.getJSONArray("dictionary").strings())
        val hints = input.getJSONObject("hintInputs")
        val wordData = hints.keySet().associateWith { word ->
            val row = hints.getJSONObject(word)
            val forms = row.getJSONArray("forms").strings().toSet()
            val related = row.getJSONArray("related").strings().toSet()
            val definition = row.getJSONArray("definitions").strings().firstOrNull {
                DefinitionHint.prepare(word, it, forms, related) != null
            }
            val prepared = definition?.let { DefinitionHint.prepare(word, it, forms, related) }
            outputHints.put(word, prepared ?: JSONObject.NULL)
            HintWordData(definition = definition, forms = forms, related = related, familiar = true)
        }
        var checked = 0
        var chain = CampaignProgress()
        var fullChain = CampaignProgress()
        val submittedWitnesses = input.optJSONArray("witnesses")?.objects()
        if (submittedWitnesses != null && (submittedWitnesses.map { it.getInt("number") } !=
                campaign.levels.map { it.number } || campaign.levels.any { it.requiredStars != it.maxStars })) {
            error("Submitted witnesses must cover the ordered R=M campaign")
            return output
        }
        for (level in campaign.levels) {
            if (level.word in forbidden) error("Prohibited source", level)
            for (word in level.excludedHintTargets) {
                if (!index.contains(word)) error("excludedHintTargets: missing from dictionary: $word", level)
            }
            val game = GameState.start(level.word, index)
            val initial = CurrentCampaignLevel(level, game)
            if (level.word in game.allWords) error("Source appears among answers", level)
            if (game.submit(level.word).result != AnswerResult.SAME_AS_SOURCE) error("Source accepted", level)
            val all = game.allWords.fold(initial) { state, word ->
                val submission = TaskRules.submit(state, word, campaign.countMinLength, index)
                if (submission.result != AnswerResult.CORRECT) error("Legal answer rejected: $word", level)
                submission.evaluation.state
            }
            if (all.completedTaskIds.size != level.maxStars) error("All legal answers do not give M", level)
            val taskRows = JSONArray()
            val witnesses = mutableMapOf<String, List<String>>()
            for (task in level.tasks) {
                val single = initial.copy(level = level.copy(tasks = listOf(task), requiredStars = 1))
                // A positive progress change for a singleton answer defines its accepted set.
                val singletonProgress = game.allWords.associateWith { word ->
                    TaskRules.submit(single, word, campaign.countMinLength, index).evaluation.progress.single().current
                }.filterValues { it > 0 }.toSortedMap()
                val accepted = singletonProgress.keys.toList()
                val target = TaskRules.evaluate(single, campaign.countMinLength).progress.single().target
                val witnessPool = if (task is CampaignTask.T9) accepted.distinctBy { it.first() } else accepted
                val witness = witnessPool.take(target)
                witnesses[task.id] = witness
                val alone = witness.fold(single) { state, word ->
                    TaskRules.submit(state, word, campaign.countMinLength, index).evaluation.state
                }
                if (task.id !in alone.completedTaskIds) error("Task individually unreachable", level, task)
                val assigned = when (task) {
                    is CampaignTask.T3 -> {
                        for (word in task.excludedWords) {
                            if (!index.contains(word)) error("excludedWords: missing from dictionary: $word", level, task)
                        }
                        listOf(task.hintTarget)
                    }
                    is CampaignTask.T4 -> task.targets
                    else -> emptyList()
                }
                for (word in assigned) {
                    if (word in forbidden || word !in game.allWords) error("Illegal assigned target: $word", level, task)
                    if (task is CampaignTask.T4) {
                        val data = wordData[word]
                        val text = outputHints.opt(word)
                        if (data == null || text == null || text == JSONObject.NULL) {
                            error("T4 has no useful masked hint: $word", level, task)
                        } else {
                            val oneRiddle = CampaignTask.T4(task.id, listOf(word))
                            val state = single.copy(level = single.level.copy(tasks = listOf(oneRiddle)))
                            val ladder = HintLadder.build(HintTarget(word, task.id, task.type), oneRiddle, data, Random(0))
                            if (DefinitionHint.prepare(word, data.definition.orEmpty(), data.forms, data.related) != text) {
                                error("T4 riddle differs from prepared hint: $word", level, task)
                            }
                            if (ladder.steps.any { it.stage in setOf(HintStage.THEME, HintStage.DEFINITION, HintStage.LENGTH) }) {
                                error("T4 ladder contains metadata: $word", level, task)
                            }
                            // Only the first informative letter step is free.
                            val hint = HintRules.next(state, mapOf(word to data), campaign.countMinLength, Random(0))
                            if (hint.status != HintStatus.SHOWN || hint.step?.stage != HintStage.FIRST_LETTER ||
                                hint.state.hints.paidUnits != 0) {
                                error("T4 free hint unavailable: $word", level, task)
                            }
                        }
                    }
                }
                taskRows.put(JSONObject().put("id", task.id).put("accepted", accepted)
                    .put("coverage", witnessPool.size).put("target", target)
                    .put("singleton_progress", singletonProgress))
            }
            val row = JSONObject().put("number", level.number).put("answers", game.allWords.sorted()).put("tasks", taskRows)
            levels.put(row)
            if (structural.isNotEmpty()) continue
            val submitted = submittedWitnesses?.get(level.number - 1)
            val route = submitted?.getJSONArray("words")?.strings()
            if (submitted != null && (submitted.getString("source") != level.word ||
                    route.orEmpty().distinct().size != route.orEmpty().size)) {
                error("Submitted witness source or uniqueness mismatch", level)
            }
            fun replay(words: List<String>, trace: JSONArray? = null): CurrentCampaignLevel = words.fold(initial) { state, word ->
                val submission = TaskRules.submit(state, word, campaign.countMinLength, index)
                if (submission.result != AnswerResult.CORRECT || !TaskRules.acceptsWordLength(word.length)) {
                    error("Invalid witness answer: $word", level)
                }
                trace?.put(submission.evaluation.progress.map { it.current })
                submission.evaluation.state
            }
            val witnessTrace = JSONArray()
            val submittedState = route?.let { replay(it, witnessTrace) }
            if (submittedState != null) row.put("witness_progress", witnessTrace)
            // Each branch starts at the same reachable frontier. Only local words/IDs affect it;
            // thus all branches can be composed across 30 levels without a Cartesian explosion.
            for (chosen in combinations(level.tasks, level.requiredStars)) {
                checked++
                val current = submittedState ?: replay(chosen.flatMap { witnesses.getValue(it.id) }.distinct())
                val recorded = CampaignRules.recordLevel(campaign, chain, current)
                if (current.completedTaskIds.size < level.requiredStars ||
                    (level.number == campaign.levels.size && !recorded.finaleReached) ||
                    (level.number < campaign.levels.size && !CampaignRules.isUnlocked(campaign, recorded, level.number + 1))) {
                    error("R branch fails to reach next level/finale: ${chosen.map { it.id }}", level)
                }
            }
            val current = submittedState ?: replay(level.tasks.take(level.requiredStars)
                .flatMap { witnesses.getValue(it.id) }.distinct())
            chain = CampaignRules.recordLevel(campaign, chain, current)
            val saved = chain.levels.getValue(level.word)
            val noHints = LevelAchievement.NO_HINTS in AchievementRules.evaluate(level, current.game, saved)
            row.put("witness_stars", current.completedTaskIds.size).put("witness_no_hints", noHints)
            if (route != null && !noHints) error("Submitted witness did not earn NO_HINTS", level)
            fullChain = CampaignRules.recordLevel(campaign, fullChain, all)
            if (!CampaignRules.isPassed(level, chain)) break
        }
        if (structural.isEmpty() && (!chain.finaleReached || !CampaignRules.summary(campaign, fullChain).isMaster)) {
            error("R chain/finale or all-answers master failed")
        }
        return output.put("r_combinations_checked", checked).put("finale_reached", chain.finaleReached)
            .put("witness_stars", CampaignRules.summary(campaign, chain).stars)
            .put("all_answer_stars", CampaignRules.summary(campaign, fullChain).stars)
    }

    @JvmStatic fun main(args: Array<String>) {
        require(args.size == 2) { "Expected input bundle and output JSON paths" }
        val input = JSONObject(File(args[0]).readText())
        if (input.optBoolean("simulateRuntime")) {
            File(args[1]).writeText(RuntimeCampaignSimulation.simulate(input).toString(2) + "\n")
            return
        }
        val result = audit(input)
        File(args[1]).writeText(result.toString(2) + "\n")
        if (result.getJSONArray("errors").length() != 0) exitProcess(2)
    }
}

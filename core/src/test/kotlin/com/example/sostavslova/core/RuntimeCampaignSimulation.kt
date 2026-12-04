package com.example.sostavslova.core

import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

/** Offline player model. The game itself supplies answers, tasks, target selection and hint prices. */
internal object RuntimeCampaignSimulation {
    data class PlayerPolicy(
        val searchWords: Int,
        val inputAttempts: Int,
        val hintRequests: Int,
        val riddleGuess: Double,
        val letterGuesses: Map<HintStage, Double>,
    )

    data class Trial(
        val state: CurrentCampaignLevel,
        val attempts: Int,
        val inspected: Int,
        val requests: Int,
        val reveals: Int,
        val riddleAttempts: Int,
    ) {
        val noHints: Boolean
            get() {
                val progress = CampaignLevelProgress(
                    found = state.game.found, completedTaskIds = state.completedTaskIds, hints = state.hints,
                    paidHintsUsed = state.hints.paidUnits > 0,
                )
                return LevelAchievement.NO_HINTS in AchievementRules.evaluate(state.level, state.game, progress)
            }
    }

    fun trial(
        initial: CurrentCampaignLevel,
        countMinLength: Int,
        probabilities: Map<String, Double>,
        wordData: Map<String, HintWordData>,
        policy: PlayerPolicy,
        seed: Long,
    ): Trial {
        val knowledge = Random(seed)
        val actions = Random(seed xor Long.MIN_VALUE)
        val answers = initial.game.allWords.sorted()
        val known = answers.filterTo(mutableSetOf()) { knowledge.nextDouble() < probabilities.getValue(it) }
        val hinted = mutableSetOf<String>()
        var current = initial
        var attempts = 0
        var inspected = 0
        var requests = 0
        var reveals = 0
        var riddleAttempts = 0

        fun canSubmit() = attempts < policy.inputAttempts && current.completedTaskIds.size < initial.level.maxStars
        fun guess(word: String, probability: Double) {
            attempts++
            if (word in known || actions.nextDouble() < probability) {
                val submission = TaskRules.submit(current, word, countMinLength)
                check(submission.result == AnswerResult.CORRECT)
                current = submission.evaluation.state
            }
        }

        for (word in answers.shuffled(actions).take(policy.searchWords)) {
            if (!canSubmit()) break
            inspected++
            if (word in known) guess(word, 0.0)
        }
        // The text is visible on the task card. Model one guess per unsolved riddle,
        // independently of the letter ladder and its request/budget limits.
        for (word in initial.level.tasks.filterIsInstance<CampaignTask.T4>().flatMap { it.targets }) {
            if (!canSubmit()) break
            if (word in current.game.found) continue
            riddleAttempts++
            guess(word, policy.riddleGuess)
        }
        while (canSubmit() && requests < policy.hintRequests) {
            val hint = HintRules.next(current, wordData, countMinLength, actions, hinted)
            current = hint.state
            if (hint.status != HintStatus.SHOWN) break
            requests++
            val word = checkNotNull(current.hints.ladder.target).word
            val stage = checkNotNull(hint.step).stage
            hinted += word
            if (stage == HintStage.ANSWER) reveals++
            guess(word, policy.letterGuesses.getValue(stage))
        }
        return Trial(current, attempts, inspected, requests, reveals, riddleAttempts)
    }

    fun simulate(input: JSONObject): JSONObject {
        val profile = requireNotNull(ProductionCampaignProfile.fromId(
            input.optString("profile").takeIf { it.isNotBlank() },
        )) { "Unknown runtime simulation profile" }
        val campaign = CampaignDatasetAudit.decode(input.getJSONObject("campaign"), profile)
        val dictionary = input.getJSONArray("dictionary").let { words -> List(words.length(), words::getString) }
        val index = WordIndex(dictionary)
        val familiarity = WordFamiliarity.fromText(dictionary, input.getString("familiarity"))
        val wordData = dictionary.associateWith { HintWordData(familiar = checkNotNull(familiarity.tier(it)) >= 2) }
        val probabilities = input.getJSONObject("knowledge").let { values ->
            dictionary.associateWith(values::getDouble)
        }
        val player = input.getJSONObject("player")
        val guesses = player.getJSONObject("guess_success")
        val letterStages = listOf(HintStage.FIRST_LETTER, HintStage.PATTERN, HintStage.ANSWER)
        val policy = PlayerPolicy(player.getInt("search_words"), player.getInt("input_attempts"),
            player.getInt("hint_requests"), guesses.getDouble("DEFINITION"),
            letterStages.associateWith { guesses.getDouble(it.name) })
        val runs = input.getInt("runs")
        val seed = input.getLong("seed")
        val levels = JSONArray()
        for (level in campaign.levels) {
            val initial = CurrentCampaignLevel(level, GameState.start(level.word, index))
            val histogram = LongArray(level.maxStars + 1)
            val actions = linkedMapOf("attempts" to 0L, "search_words" to 0L, "hint_requests" to 0L,
                "paid" to 0L, "earned" to 0L, "answer_shown" to 0L, "riddle_attempts" to 0L)
            var noHints = 0
            fun add(key: String, amount: Int) { actions[key] = actions.getValue(key) + amount }
            repeat(runs) { iteration ->
                val trialSeed = seed xor (level.number.toLong() shl 32) xor iteration.toLong()
                val result = trial(initial, campaign.countMinLength, probabilities, wordData, policy, trialSeed)
                histogram[result.state.completedTaskIds.size]++
                val budget = HintRules.budget(result.state)
                add("attempts", result.attempts)
                add("search_words", result.inspected)
                add("hint_requests", result.requests)
                add("paid", budget.spent)
                add("earned", budget.earned)
                add("answer_shown", result.reveals)
                add("riddle_attempts", result.riddleAttempts)
                if (result.noHints) noHints++
            }
            levels.put(JSONObject().put("level", level.number).put("histogram", JSONArray(histogram))
                .put("actions", JSONObject(actions)).put("no_hints", noHints))
        }
        return JSONObject().put("levels", levels)
    }
}

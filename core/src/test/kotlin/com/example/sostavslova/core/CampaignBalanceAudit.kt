package com.example.sostavslova.core

import java.io.File
import java.io.Writer
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.HexFormat
import org.json.JSONArray
import org.json.JSONObject

/** Streaming JVM adapter for the versioned BAL player policy. */
object CampaignBalanceAudit {
    private const val schema = "campaign-balance-jvm-v1"
    private const val overlapSchema = "campaign-overlap-jvm-v1"
    private val metrics = listOf("stop", "views", "attempts", "first_star_attempt", "stars", "found_2plus",
        "found_3plus", "riddle_probes", "hint_requests", "free_shows", "paid_shows", "paid_units",
        "earned", "reveals", "balance_empty", "refused_hints", "view_limit", "show_limit", "deficits",
        "last_star", "task_free", "task_paid", "task_reveals")

    private fun JSONObject.int(name: String): Int =
        opt(name) as? Int ?: throw IllegalArgumentException("Expected integer: $name")

    private fun JSONObject.string(name: String): String = getString(name).also { require(it.isNotBlank()) }

    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
    private fun JSONArray.strings() = (0 until length()).map(::getString)
    private fun JSONObject.probability(key: String) = (get(key) as Number).toDouble().also {
        require(it in 0.0..1.0) { "Invalid probability: $key" }
    }

    private data class Scenario(val id: String, val cohort: String, val strategy: String, val mode: String,
                                val policy: CampaignBalancePlayer.Policy)

    private fun scenario(row: JSONObject): Scenario {
        val policy = row.getJSONObject("policy")
        return Scenario(row.string("id"), row.string("cohort"), row.string("strategy"), row.string("hint_mode"),
            CampaignBalancePlayer.Policy(policy.int("views"), policy.int("inputs"), policy.int("shows"),
                policy.int("focus_every"), policy.int("riddle_retries"),
                policy.getNumber("riddle_scale").toDouble(), policy.probability("mask_boost")))
    }

    private fun encode(trial: CampaignBalancePlayer.Trial) = JSONArray(listOf(
        trial.stop.ordinal, trial.views, trial.attempts, trial.firstStarAttempt ?: -1, trial.stars, trial.found2,
        trial.found3, trial.riddleProbes, trial.hintRequests, trial.freeShows, trial.paidShows, trial.paidUnits,
        trial.earned, trial.reveals, if (trial.balanceEmpty) 1 else 0, trial.refused, if (trial.viewLimit) 1 else 0,
        if (trial.showLimit) 1 else 0, JSONArray(trial.deficits), trial.lastStar ?: -1, JSONArray(trial.taskFree),
        JSONArray(trial.taskPaid), JSONArray(trial.taskReveals),
    ))

    internal fun evaluate(input: JSONObject, output: Writer) {
        require(input.string("schema") == schema && input.string("seed_version") == CampaignBalancePlayer.seedVersion)
        val profileId = input.string("profile")
        val slot = input.string("slot")
        val preview = input.optBoolean("newCampaignPreview")
        val allowedSlots = if (preview) setOf("themes10", "trials9") else setOf("short10", "normal15", "long20")
        require(slot in allowedSlots && profileId == "$slot-all-stars-v1")
        // The ordinary profile selects the strict JSON decoder. Candidate structure is audited separately.
        val decoderProfile = if (preview) ProductionCampaignProfile.NORMAL15_ALL_STARS_V1
            else requireNotNull(ProductionCampaignProfile.fromId(profileId))
        val campaign = CampaignDatasetAudit.decode(input.getJSONObject("campaign"), decoderProfile)
        require(campaign.levels.isNotEmpty() && campaign.levels.map { it.word }.distinct().size == campaign.levels.size)
        val dictionary = input.getJSONArray("dictionary").strings()
        require(dictionary.isNotEmpty() && dictionary == dictionary.distinct().sorted())
        val index = WordIndex(dictionary)
        val familiarity = WordFamiliarity.fromText(dictionary, input.getString("familiarity"))
        val wordData = dictionary.associateWith { HintWordData(familiar = checkNotNull(familiarity.tier(it)) >= 2) }
        val scenarios = input.getJSONArray("scenarios").objects().map(::scenario)
        require(scenarios.isNotEmpty() && scenarios.map { it.id }.distinct().size == scenarios.size)
        require(scenarios.all { it.strategy in CampaignBalancePlayer.strategies && it.mode in CampaignBalancePlayer.modes })
        val knowledge = input.getJSONObject("knowledge")
        val probabilities = scenarios.map { it.cohort }.distinct().associateWith { key ->
            val values = knowledge.getJSONObject(key)
            require(values.length() == dictionary.size)
            dictionary.associateWith { values.probability(it) }
        }
        val riddleValues = input.getJSONObject("riddle_probabilities")
        val riddleAnswers = campaign.levels.flatMap { it.tasks.filterIsInstance<CampaignTask.T4>() }
            .flatMap { it.targets }.toSet()
        require(riddleValues.keySet() == riddleAnswers)
        val riddles = riddleAnswers.associateWith { riddleValues.probability(it) }
        val roots = input.getJSONArray("roots").let { values ->
            List(values.length()) { i ->
                val root = values.get(i)
                require(root is Int || root is Long)
                (root as Number).toLong().also { require(it in 0..0xffffffffL) }
            }
        }
        val runs = input.int("runs")
        require(roots.isNotEmpty() && roots == roots.distinct() && runs > 0)

        fun write(row: JSONObject) {
            output.write(row.toString())
            output.write("\n")
        }
        write(JSONObject().put("schema", schema).put("seed_version", CampaignBalancePlayer.seedVersion)
            .put("metrics", JSONArray(metrics)).put("stops", JSONArray(CampaignBalancePlayer.Stop.entries.map { it.name })))
        for (level in campaign.levels.sortedBy { it.word }) {
            val initial = CurrentCampaignLevel(level, GameState.start(level.word, index))
            val board = CampaignBalancePlayer.Board(initial, campaign.countMinLength, wordData, riddles)
            val aligned = probabilities.mapValues { (_, values) -> board.alignedProbabilities(values) }
            val key = CampaignBalancePlayer.boardKey(slot, level.word)
            for (root in roots) {
                val digest = MessageDigest.getInstance("SHA-256")
                val seedBytes = ByteBuffer.allocate(Long.SIZE_BYTES)
                val orders = List(runs) { iteration ->
                    val seed = CampaignBalancePlayer.seed(root, key, iteration)
                    digest.update(seedBytes.putLong(0, seed).array())
                    board.order(seed)
                }
                val fingerprint = HexFormat.of().formatHex(digest.digest())
                for (scenario in scenarios) {
                    val p = aligned.getValue(scenario.cohort)
                    val block = JSONArray()
                    for (order in orders) {
                        block.put(encode(board.play(p, scenario.policy, scenario.strategy, scenario.mode, order)))
                    }
                    write(JSONObject().put("level", level.number).put("source", level.word).put("root", root)
                        .put("scenario", scenario.id).put("seed_sha256", fingerprint).put("sessions", block))
                }
            }
        }
    }

    internal fun auditOverlap(input: JSONObject, output: Writer) {
        require(input.string("schema") == overlapSchema)
        val profile = requireNotNull(ProductionCampaignProfile.fromId(input.string("profile")))
        val campaign = CampaignDatasetAudit.decode(input.getJSONObject("campaign"), profile)
        val index = WordIndex(input.getJSONArray("dictionary").strings())
        val witnesses = input.getJSONArray("witnesses").objects()
        require(witnesses.map { it.int("level") } == campaign.levels.map { it.number })
        for ((level, evidence) in campaign.levels.zip(witnesses)) {
            require(level.word == evidence.string("source"))
            val game = GameState.start(level.word, index)
            val targets = level.tasks.associate { task ->
                val accepts = TaskRules.wordPredicate(task, campaign.countMinLength)
                task.id to game.allWords.filter { word ->
                    TaskRules.acceptsWordLength(word.length) && accepts(word) &&
                        HintRules.canRestoreTarget(level, HintTarget(word, task.id, task.type), task)
                }.sorted()
            }
            val stars = evidence.getJSONArray("routes").let { routes ->
                (0 until routes.length()).map { position ->
                    val route = routes.getJSONArray(position).strings()
                    require(route.size == route.distinct().size)
                    val final = route.fold(CurrentCampaignLevel(level, game)) { current, word ->
                        val submission = TaskRules.submit(current, word, campaign.countMinLength, index)
                        require(submission.result == AnswerResult.CORRECT) { "Invalid overlap witness: ${level.number}/$word" }
                        submission.evaluation.state
                    }
                    final.completedTaskIds.size
                }
            }
            output.write(JSONObject().put("level", level.number).put("source", level.word)
                .put("hint_targets", targets).put("witness_stars", stars).toString())
            output.write("\n")
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        require(args.size == 2) { "Expected input bundle and output JSONL paths" }
        val input = JSONObject(File(args[0]).readText())
        File(args[1]).bufferedWriter().use {
            if (input.string("schema") == overlapSchema) auditOverlap(input, it)
            else evaluate(input, it)
        }
    }
}

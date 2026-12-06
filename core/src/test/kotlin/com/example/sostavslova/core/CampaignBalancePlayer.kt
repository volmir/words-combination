package com.example.sostavslova.core

import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.random.Random

/** Player policy for BAL, executed against normal core state transitions. */
internal object CampaignBalancePlayer {
    val strategies = setOf("uniform", "targeted")
    val modes = setOf("no_letters", "free_t4", "economy")
    const val seedVersion = "sha256-keyed-splitmix64-v1"

    data class Policy(
        val views: Int,
        val inputs: Int,
        val shows: Int,
        val focusEvery: Int,
        val riddleRetries: Int,
        val riddleScale: Double,
        val maskBoost: Double,
    ) {
        init {
            require(views >= 0 && inputs >= 0 && shows >= 0 && focusEvery > 0 && riddleRetries >= 0)
            require(riddleScale.isFinite() && riddleScale >= 0 && maskBoost in 0.0..1.0)
        }
    }

    enum class Stop { WON, INPUT_LIMIT, SHOW_LIMIT, SEARCH_LIMIT, BUDGET, NO_HINT, SEARCH_EXHAUSTED }

    data class Trial(
        val found: List<String>,
        val won: Boolean,
        val stop: Stop,
        val views: Int,
        val attempts: Int,
        val firstStarAttempt: Int?,
        val stars: Int,
        val found2: Int,
        val found3: Int,
        val riddleProbes: Int,
        val hintRequests: Int,
        val freeShows: Int,
        val paidShows: Int,
        val paidUnits: Int,
        val earned: Int,
        val reveals: Int,
        val balanceEmpty: Boolean,
        val refused: Int,
        val viewLimit: Boolean,
        val showLimit: Boolean,
        val deficits: List<Int>,
        val lastStar: Int?,
        val taskFree: List<Int>,
        val taskPaid: List<Int>,
        val taskReveals: List<Int>,
    )

    // Each root owns the high 32 bits and the run index owns the low 32 bits.
    // SHA-256 supplies stable keys; the SplitMix64 finalizer is bijective.
    private fun key(text: String): Long = ByteBuffer.wrap(
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)),
    ).long

    private fun mix(input: Long): Long {
        val first = (input xor (input ushr 30)) * 0xbf58476d1ce4e5b9UL.toLong()
        val second = (first xor (first ushr 27)) * 0x94d049bb133111ebUL.toLong()
        return second xor (second ushr 31)
    }

    fun boardKey(slot: String, source: String): Long = key("$slot\u0000$source")

    fun seed(root: Long, boardKey: Long, iteration: Int): Long {
        require(root in 0..0xffffffffL && iteration >= 0)
        return mix((root shl 32) xor iteration.toLong() xor boardKey)
    }

    fun seed(root: Long, slot: String, source: String, iteration: Int): Long =
        seed(root, boardKey(slot, source), iteration)

    private val knowledgeKey = key("knowledge")
    private val orderKey = key("search-order")
    private val riddleKey = key("riddle")
    private val hintKey = key("hint")
    private const val unit53 = 9007199254740992.0

    private fun draw(value: Long): Double = (mix(value) ushr 11) / unit53

    // A separate stream per request. A rejected or extra action does not advance other domains.
    private class HintRandom(private var state: Long) : Random() {
        override fun nextBits(bitCount: Int): Int {
            state += 0x9e3779b97f4a7c15UL.toLong()
            return if (bitCount == 0) 0 else (mix(state) ushr (64 - bitCount)).toInt()
        }
    }

    private data class Word(val text: String, val key: Long, val index: Int)
    private data class Card(val answer: String, val probability: Double, val key: Long)
    private data class Focus(val id: String, val matches: (String, Set<Char>) -> Boolean)

    // Only parameters printed on the task card can focus lexical recall.
    // T6 falls back to general recall without an independent association source.
    private fun focus(task: CampaignTask, countMinLength: Int): Focus? {
        val matches: (String, Set<Char>) -> Boolean = when (task) {
            is CampaignTask.T2 -> { word, _ -> word.length >= countMinLength && word.first() == task.letter }
            is CampaignTask.T3 -> { word, _ -> word.length >= task.minLength }
            is CampaignTask.T5 -> { word, _ -> task.accepts(word) }
            is CampaignTask.T7 -> { word, _ -> task.letter in word }
            is CampaignTask.T8 -> { word, _ -> task.accepts(word) }
            is CampaignTask.T9 -> { word, initials ->
                word.length >= CampaignTask.T9.MIN_LENGTH && word.first() !in initials
            }
            else -> return null
        }
        return Focus(task.id, matches)
    }

    internal class Board(
        private val initial: CurrentCampaignLevel,
        private val countMinLength: Int,
        private val wordData: Map<String, HintWordData>,
        riddleProbabilities: Map<String, Double>,
    ) {
        private val tasks = initial.level.tasks
        private val cards = tasks.filterIsInstance<CampaignTask.T4>().flatMap { task ->
            task.targets.map { answer ->
                val probability = riddleProbabilities.getValue(answer)
                require(probability in 0.0..1.0)
                Card(answer, probability, key(answer))
            }
        }
        private val cardIndices = cards.mapIndexed { index, card -> card.answer to index }.toMap()
        private val taskIndices = tasks.mapIndexed { index, task -> task.id to index }.toMap()
        private val focus = tasks.mapNotNull { focus(it, countMinLength) }
        private val answers = initial.game.allWords.sorted().mapIndexed { index, word -> Word(word, key(word), index) }

        init {
            require(tasks.isNotEmpty() && tasks.size == initial.level.requiredStars)
            require(initial.game.found.isEmpty() && initial.completedTaskIds.isEmpty())
        }

        internal class Order(val seed: Long, val indices: List<Int>)

        fun order(seed: Long): Order = Order(seed, answers.map { word ->
            word.index to mix(seed xor orderKey xor word.key)
        }.sortedBy { it.second }.map { it.first })

        fun play(probabilities: Map<String, Double>, policy: Policy, strategy: String, mode: String, seed: Long): Trial =
            play(answers.map { probabilities.getValue(it.text) }.toDoubleArray(), policy, strategy, mode, order(seed))

        fun alignedProbabilities(probabilities: Map<String, Double>): DoubleArray =
            answers.map { probabilities.getValue(it.text) }.toDoubleArray()

        fun play(probabilities: DoubleArray, policy: Policy, strategy: String, mode: String, order: Order): Trial {
            require(strategy in strategies && mode in modes)
            return Session(probabilities, policy, strategy, mode, order).play()
        }

        private inner class Session(
            private val probabilities: DoubleArray,
            private val policy: Policy,
            private val strategy: String,
            private val mode: String,
            private val order: Order,
        ) {
            private var current = initial
            private val found = mutableSetOf<String>()
            private val initials = mutableSetOf<Char>()
            private val inspected = BooleanArray(answers.size)
            private val hinted = mutableSetOf<String>()
            private val probes = IntArray(cards.size)
            private val taskFree = IntArray(tasks.size + 1)
            private val taskPaid = IntArray(tasks.size + 1)
            private val taskReveals = IntArray(tasks.size + 1)
            private var firstStarAttempt: Int? = null
            private var lastStar: Int? = null
            private var attempts = 0
            private var views = 0
            private var cursor = 0
            private var focusCursor = 0
            private var requests = 0
            private var shows = 0
            private var paidShows = 0
            private var reveals = 0
            private var refused = 0
            private var emptyBalance = HintRules.budget(initial).remaining == 0
            private var hintStop = Stop.NO_HINT

            private fun won() = current.completedTaskIds.size == initial.level.requiredStars
            private fun canSubmit() = !won() && attempts < policy.inputs

            private fun knows(word: Word): Boolean =
                draw(order.seed xor knowledgeKey xor word.key) < probabilities[word.index]

            private fun submit(word: String) {
                if (!canSubmit() || word in found) return
                attempts++
                val result = TaskRules.submit(current, word, countMinLength)
                check(result.result == AnswerResult.CORRECT)
                current = result.evaluation.state
                found += word
                if (TaskRules.acceptsWordLength(word.length)) initials += word.first()
                if (result.evaluation.newlyCompletedTaskIds.isNotEmpty()) {
                    if (firstStarAttempt == null) firstStarAttempt = attempts
                    val lastId = result.evaluation.newlyCompletedTaskIds.singleOrNull()
                    lastStar = lastId?.let(taskIndices::getValue)
                }
            }

            // Black-box semantic inference on a visible card. It never consults lexical
            // knowledge of the hidden target. Only a successful modeled inference submits it.
            private fun readCard(index: Int, event: Int, pattern: String? = null) {
                val card = cards[index]
                if (!canSubmit() || card.answer in found) return
                val count = probes[index]
                if (count > policy.riddleRetries) return
                probes[index]++
                val base = (card.probability * policy.riddleScale).coerceAtMost(1.0)
                val visibleFraction = pattern?.let { text -> text.count { it != '_' }.toDouble() / text.length } ?: 0.0
                val probability = base + (1 - base) * policy.maskBoost * visibleFraction
                if (draw(order.seed xor riddleKey xor card.key xor mix(event.toLong())) < probability) submit(card.answer)
            }

            private fun focusedWord(): Word? {
                for (offset in focus.indices) {
                    val clue = focus[(focusCursor + offset) % focus.size]
                    if (clue.id in current.completedTaskIds) continue
                    val index = order.indices.firstOrNull {
                        val word = answers[it].text
                        !inspected[it] && word !in found && TaskRules.acceptsWordLength(word.length) &&
                            clue.matches(word, initials)
                    } ?: continue
                    focusCursor = (focusCursor + offset + 1) % focus.size
                    return answers[index]
                }
                return null
            }

            private fun generalWord(): Word? {
                while (cursor < order.indices.size) {
                    val index = order.indices[cursor++]
                    if (!inspected[index] && answers[index].text !in found) return answers[index]
                }
                return null
            }

            private fun search() {
                var revisited = false
                while (canSubmit() && views < policy.views) {
                    val targeted = strategy == "targeted" && views % policy.focusEvery == 0
                    val word = (if (targeted) focusedWord() else null) ?: generalWord() ?: return
                    views++
                    inspected[word.index] = true
                    if (knows(word)) submit(word.text)
                    if (!revisited && word.text in found && TaskRules.acceptsWordLength(word.text.length)
                        && policy.riddleRetries >= 2) {
                        revisited = true
                        cards.indices.forEach { readCard(it, event = 1) }
                    }
                }
            }

            private fun riddleHintIndex(taskIndex: Int, word: String): Int? =
                if (tasks.getOrNull(taskIndex) is CampaignTask.T4) cardIndices[word] else null

            private fun useHints() {
                if (mode == "no_letters") return
                while (canSubmit() && shows < policy.shows) {
                    if (mode == "free_t4") {
                        val firstUnfinished = tasks.firstOrNull { it is CampaignTask.T4 && it.id !in current.completedTaskIds }
                            ?: return
                        current = HintRules.selectTask(current, firstUnfinished.id, countMinLength)
                        if (current.hints.preferredTaskId != firstUnfinished.id) return
                        val ladder = current.hints.ladder
                        if (ladder.nextStepIndex > 0 && ladder.target?.word !in found) return
                    }
                    val result = HintRules.next(current, wordData, countMinLength,
                        HintRandom(mix(order.seed xor hintKey xor requests.toLong())), hinted)
                    val cost = result.state.hints.paidUnits - current.hints.paidUnits
                    // A preview of a forbidden purchase is discarded before exposing any text.
                    if (mode == "free_t4" && (result.status != HintStatus.SHOWN || cost != 0)) return
                    requests++
                    current = result.state
                    if (result.status != HintStatus.SHOWN) {
                        refused++
                        if (result.status == HintStatus.BUDGET_EXHAUSTED) {
                            hintStop = Stop.BUDGET
                            emptyBalance = true
                        }
                        return
                    }
                    emptyBalance = emptyBalance || HintRules.budget(current).remaining == 0
                    shows++
                    val step = checkNotNull(result.step)
                    val target = checkNotNull(current.hints.ladder.target)
                    val taskIndex = target.taskId?.let(taskIndices::getValue) ?: tasks.size
                    if (cost == 0) taskFree[taskIndex]++ else {
                        taskPaid[taskIndex]++
                        paidShows++
                    }
                    hinted += target.word // Runtime target history, never a source of player guesses.
                    val visible = checkNotNull(step.text)
                    if (step.stage == HintStage.ANSWER) {
                        reveals++
                        taskReveals[taskIndex]++
                        submit(visible)
                    } else {
                        // Recall one word consistent with the mask. There is no test that it
                        // equals the hidden target before submitting it through the normal rules.
                        val guess = order.indices.asSequence().map(answers::get).firstOrNull {
                            it.text !in found && matchesMask(it.text, visible) && knows(it)
                        }
                        if (guess != null) submit(guess.text)
                        riddleHintIndex(taskIndex, target.word)?.let { card ->
                            // Visible riddle number links the letter mask to the card.
                            readCard(card, event = shows + 1, pattern = visible)
                        }
                    }
                }
            }

            fun play(): Trial {
                cards.indices.forEach { readCard(it, event = 0) }
                search()
                useHints()
                val viewLimit = views == policy.views && answers.any { !inspected[it.index] && it.text !in found }
                val showLimit = mode != "no_letters" && shows == policy.shows
                val stop = when {
                    won() -> Stop.WON
                    attempts == policy.inputs -> Stop.INPUT_LIMIT
                    hintStop == Stop.BUDGET -> Stop.BUDGET
                    showLimit -> Stop.SHOW_LIMIT
                    viewLimit -> Stop.SEARCH_LIMIT
                    mode != "no_letters" -> Stop.NO_HINT
                    else -> Stop.SEARCH_EXHAUSTED
                }
                val budget = HintRules.budget(current)
                val progress = TaskRules.evaluate(current, countMinLength).progress
                return Trial(current.game.found, won(), stop, views, attempts, firstStarAttempt, current.completedTaskIds.size,
                    found.size, found.count { TaskRules.acceptsWordLength(it.length) }, probes.sum(), requests, shows - paidShows,
                    paidShows, budget.spent, budget.earned, reveals, emptyBalance, refused, viewLimit, showLimit,
                    progress.map { it.target - it.current }, lastStar, taskFree.toList(), taskPaid.toList(), taskReveals.toList())
            }
        }
    }

    private fun matchesMask(word: String, mask: String): Boolean =
        word.length == mask.length && mask.indices.all { mask[it] == '_' || mask[it] == word[it] }
}

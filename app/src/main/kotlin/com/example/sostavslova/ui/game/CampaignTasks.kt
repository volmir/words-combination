package com.example.sostavslova.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.sostavslova.R
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.RussianPlural
import com.example.sostavslova.core.TaskType

@Composable
internal fun CampaignTasks(state: GameUiState) {
    val current = state.campaignLevel ?: return
    Column(Modifier.fillMaxWidth().testTag("game_tasks"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.game_tasks_summary,
            current.level.tasks.count { it.id in current.completedTaskIds }, current.level.tasks.size),
            Modifier.testTag("game_tasks_summary").semantics { heading() },
            style = MaterialTheme.typography.titleMedium)
        for (task in current.level.tasks) {
            val progress = state.taskProgress.firstOrNull { it.id == task.id }
            val done = task.id in current.completedTaskIds
            HorizontalDivider()
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)
                .testTag("level_task_${task.type.name.lowercase()}"),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskRow(taskTitle(task, state.countMinLength), done)
                if (task is CampaignTask.T3 && task.excludedWords.isNotEmpty()) {
                    Text(stringResource(R.string.game_task_t3_exclusions),
                        style = MaterialTheme.typography.bodyMedium)
                }
                Text(stringResource(R.string.game_task_progress, progress?.current ?: 0, progress?.target ?: 1),
                    style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(if (done) R.string.game_task_done else R.string.game_task_pending),
                    style = MaterialTheme.typography.bodyMedium)
                if (task is CampaignTask.T4) {
                    state.riddles[task.id].orEmpty().forEachIndexed { index, riddle ->
                        Column(Modifier.fillMaxWidth().padding(start = 12.dp)
                            .testTag("level_riddle_${index + 1}"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.game_riddle_number, index + 1), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(if (riddle.solved) R.string.game_riddle_solved else R.string.game_riddle_pending),
                                style = MaterialTheme.typography.bodyMedium)
                            RiddleText(riddle)
                        }
                    }
                }
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun RiddleText(riddle: RiddleUiState) {
    Text(riddle.text, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun taskTitle(task: CampaignTask, countMinLength: Int): String = when (task) {
    is CampaignTask.T1 -> stringResource(R.string.game_task_t1, task.n, RussianPlural.words(task.n),
        countMinLength, letterForm(countMinLength))
    is CampaignTask.T2 -> stringResource(R.string.game_task_t2, task.n, RussianPlural.words(task.n),
        task.letter.toString(), countMinLength, letterForm(countMinLength))
    is CampaignTask.T3 -> stringResource(R.string.game_task_t3, task.minLength, letterForm(task.minLength))
    is CampaignTask.T4 -> stringResource(R.string.game_task_t4)
    is CampaignTask.T5 -> if (task.n == CampaignTask.T5.DEFAULT_COUNT) {
        stringResource(R.string.game_task_t5, task.ending, task.minLength, letterForm(task.minLength))
    } else {
        stringResource(R.string.game_task_t5_multiple, task.n, RussianPlural.words(task.n),
            task.ending, task.minLength, letterForm(task.minLength))
    }
    is CampaignTask.T6 -> stringResource(R.string.game_task_t6, task.n, RussianPlural.words(task.n), categoryName(task.category))
    is CampaignTask.T7 -> stringResource(R.string.game_task_t7, task.n, RussianPlural.words(task.n), task.letter.toString())
    is CampaignTask.T8 -> stringResource(R.string.game_task_t1, task.n, RussianPlural.words(task.n),
        task.minLength, letterForm(task.minLength))
    is CampaignTask.T9 -> stringResource(R.string.game_task_t9, task.n, RussianPlural.words(task.n),
        CampaignTask.T9.MIN_LENGTH, letterForm(CampaignTask.T9.MIN_LENGTH))
}

@Composable
internal fun letterForm(n: Int) = RussianPlural.form(n, stringResource(R.string.hint_letter_genitive_one),
    stringResource(R.string.hint_letter_genitive_many), stringResource(R.string.hint_letter_genitive_many))

@Composable
internal fun explanationText(
    type: TaskType,
    countMinLength: Int,
    task: CampaignTask?,
): String = when (type) {
    TaskType.T1 -> stringResource(R.string.game_explain_t1, countMinLength, letterForm(countMinLength))
    TaskType.T2 -> stringResource(R.string.game_explain_t2, countMinLength, letterForm(countMinLength))
    TaskType.T3 -> stringResource(
        if (task is CampaignTask.T3 && task.excludedWords.isNotEmpty())
            R.string.game_task_t3_exclusions else R.string.game_explain_t3)
    TaskType.T4 -> stringResource(R.string.game_explain_t4)
    TaskType.T5 -> stringResource(
        if (task is CampaignTask.T5 && task.n > CampaignTask.T5.DEFAULT_COUNT)
            R.string.game_explain_t5_multiple else R.string.game_explain_t5)
    TaskType.T6 -> stringResource(R.string.game_explain_t6)
    TaskType.T7 -> stringResource(R.string.game_explain_t7)
    TaskType.T8 -> stringResource(R.string.game_explain_t8)
    TaskType.T9 -> stringResource(R.string.game_explain_t9, CampaignTask.T9.MIN_LENGTH,
        letterForm(CampaignTask.T9.MIN_LENGTH))
}

@Composable
internal fun categoryName(key: String): String = stringResource(
    com.example.sostavslova.data.CategoryNames.resource(key) ?: R.string.game_category_unknown)

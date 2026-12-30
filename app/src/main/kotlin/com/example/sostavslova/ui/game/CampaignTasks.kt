package com.example.sostavslova.ui.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.sostavslova.R
import com.example.sostavslova.core.CampaignTask
import com.example.sostavslova.core.RussianPlural
import com.example.sostavslova.core.TaskType
import com.example.sostavslova.ui.theme.LocalWordsPalette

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
                TaskRow(taskTitle(task, state.countMinLength), done,
                    progress?.current ?: 0, progress?.target ?: 1, task.id)
                if (task is CampaignTask.T3 && task.excludedWords.isNotEmpty()) {
                    Text(stringResource(R.string.game_task_t3_exclusions),
                        style = MaterialTheme.typography.bodyMedium)
                }
                if (task is CampaignTask.T5 && task.excludedWords.isNotEmpty()) {
                    Text(stringResource(R.string.game_task_t5_exclusions),
                        style = MaterialTheme.typography.bodyMedium)
                }
                if (task is CampaignTask.T4) {
                    RiddleList(state.riddles[task.id].orEmpty())
                }
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun RiddleList(riddles: List<RiddleUiState>) {
    val palette = LocalWordsPalette.current
    Column(Modifier.fillMaxWidth().padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        riddles.forEachIndexed { index, riddle ->
            val number = index + 1
            if (index > 0) {
                HorizontalDivider(Modifier.testTag("game_riddle_divider_$number"), color = palette.wellBorder)
            }
            val label = stringResource(R.string.game_riddle_number, number)
            val status = stringResource(if (riddle.solved) R.string.game_riddle_solved else R.string.game_riddle_pending)
            val spokenLabel = stringResource(R.string.game_riddle_number_with_status, label, status)
            Column(
                Modifier.fillMaxWidth().testTag("level_riddle_$number"),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    Modifier.testTag("game_riddle_label_$number").clearAndSetSemantics {
                        contentDescription = spokenLabel
                    },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tint = if (riddle.solved) palette.alertSuccessText else palette.text
                    Canvas(Modifier.size(20.dp).testTag("game_riddle_icon_$number")) {
                        val strokeWidth = 1.5.dp.toPx()
                        drawCircle(tint, radius = (size.minDimension - strokeWidth) / 2, style = Stroke(strokeWidth))
                        if (riddle.solved) {
                            val check = Path().apply {
                                moveTo(size.width * 0.26f, size.height * 0.51f)
                                lineTo(size.width * 0.43f, size.height * 0.68f)
                                lineTo(size.width * 0.74f, size.height * 0.36f)
                            }
                            drawPath(check, tint, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }
                    Text(label, style = MaterialTheme.typography.bodyLarge)
                }
                Text(riddle.text, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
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

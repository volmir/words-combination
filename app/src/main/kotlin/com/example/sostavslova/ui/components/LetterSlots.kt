package com.example.sostavslova.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.sostavslova.R
import com.example.sostavslova.core.HintText
import com.example.sostavslova.core.RussianPlural
import com.example.sostavslova.core.balancedRows
import com.example.sostavslova.ui.theme.LocalWordsPalette

/** Геометрия ряда слотов; переиспользуется плитками исходного слова в UX-13. */
internal data class LetterSlotsLayout(val rows: List<Int>, val cell: Dp, val spacing: Dp)

internal fun Density.letterSlotsLayout(
    maxWidthPx: Int,
    count: Int,
    spacing: Dp = 4.dp,
    minCell: Dp = 28.dp,
    maxCell: Dp = 36.dp,
): LetterSlotsLayout {
    require(count > 0) { "count must be positive" }
    // Row measures each gap and cell in whole pixels, so budget that same width here.
    val spacingPx = spacing.roundToPx()
    val minCellPx = minCell.roundToPx()
    val maxCellPx = maxCell.roundToPx()
    val maxPerRow = ((maxWidthPx.toLong() + spacingPx) / (minCellPx + spacingPx))
        .coerceIn(1L, count.toLong()).toInt()
    val rows = balancedRows(count, maxPerRow)
    val widestRow = rows.max()
    val cellPx = ((maxWidthPx - spacingPx * (widestRow - 1)) / widestRow)
        .coerceIn(minCellPx, maxCellPx)
    return LetterSlotsLayout(rows, cellPx.toDp(), spacing)
}

/**
 * Ряд слотов по числу букв шаблона: открытая буква видна в ячейке, скрытая —
 * пустая рамка без «_». Размер ячейки подстраивается под ширину (28–36 dp),
 * строки распределяются равномерно, а шрифт остаётся пропорционален ячейке.
 */
@Composable
fun LetterSlots(
    pattern: String,
    modifier: Modifier = Modifier,
    slotTagPrefix: String = "game_hint_slot",
) {
    if (pattern.isEmpty()) return
    val info = HintText.slotsInfo(pattern)
    val letterForm = RussianPlural.form(info.length,
        stringResource(R.string.hint_letter_genitive_one),
        stringResource(R.string.hint_letter_genitive_many),
        stringResource(R.string.hint_letter_genitive_many))
    val lengthDescription = stringResource(R.string.hint_word_length, info.length, letterForm)
    val openedDescription = if (info.opened.isEmpty()) {
        stringResource(R.string.hint_slots_none)
    } else {
        val positions = info.opened.map { slot ->
            stringResource(R.string.hint_slot_open, slot.position, slot.letter.toString())
        }
        stringResource(R.string.hint_slots_opened_list, positions.joinToString(", "))
    }
    val description = "$lengthDescription $openedDescription"
    val palette = LocalWordsPalette.current
    BoxWithConstraints(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        val layout = with(LocalDensity.current) { letterSlotsLayout(constraints.maxWidth, pattern.length) }
        val cell = layout.cell
        // Клетка ограничена 28–36 dp, поэтому буква растёт вместе с ней, но не
        // выходит за рамку даже при системном fontScale 2.0.
        val fontSize = with(LocalDensity.current) { (cell * 0.5f).toSp() }
        val corner = RoundedCornerShape(cell * 0.14f)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(layout.spacing)) {
            var index = 0
            for (rowCount in layout.rows) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(layout.spacing, Alignment.CenterHorizontally),
                ) {
                    repeat(rowCount) {
                        val cellIndex = index++
                        val letter = pattern[cellIndex].takeUnless { it == '_' }?.uppercaseChar()?.toString()
                        val open = letter != null
                        Box(
                            Modifier.size(cell)
                                .background(
                                    if (open) palette.primary.copy(alpha = 0.12f) else palette.background,
                                    corner,
                                )
                                .border(2.dp, if (open) palette.primary else palette.slotEmptyBorder, corner)
                                .testTag("${slotTagPrefix}_${cellIndex + 1}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (letter != null) {
                                Text(
                                    letter,
                                    modifier = Modifier.fillMaxWidth(),
                                    color = palette.slotOpenText,
                                    fontSize = fontSize,
                                    lineHeight = fontSize,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

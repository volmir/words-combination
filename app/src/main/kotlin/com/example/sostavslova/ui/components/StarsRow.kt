package com.example.sostavslova.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.sostavslova.R
import com.example.sostavslova.ui.theme.LocalWordsPalette
import com.example.sostavslova.ui.theme.WordsPalette

/** Цвет звезды задаётся состоянием и активной палитрой, а не drawable. */
internal fun starTint(palette: WordsPalette, done: Boolean): Color =
    if (done) palette.starDone else palette.starEmpty

@Composable
internal fun starsStateDescription(stars: Int, maxStars: Int): String =
    pluralStringResource(R.plurals.level_stars_progress, maxStars, stars, maxStars)

@Composable
fun StarsRow(
    stars: Int,
    maxStars: Int,
    modifier: Modifier = Modifier,
    announceProgress: Boolean = true,
) {
    val progressSemantics = if (announceProgress) {
        val title = stringResource(R.string.level_stars_label)
        val description = starsStateDescription(stars, maxStars)
        Modifier.semantics(mergeDescendants = true) {
            contentDescription = title
            stateDescription = description
        }
    } else Modifier
    Row(
        modifier.then(progressSemantics),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(maxStars) { index ->
            val done = index < stars
            Icon(
                painterResource(if (done) R.drawable.ic_star_filled else R.drawable.ic_star_outline),
                contentDescription = null,
                modifier = Modifier.size(24.dp).testTag("stars_position_$index"),
                tint = starTint(LocalWordsPalette.current, done),
            )
        }
    }
}

package com.example.sostavslova.ui.game

import com.example.sostavslova.R
import com.example.sostavslova.ui.components.AlertType
import org.junit.Assert.*
import org.junit.Test

/** Pure resource-model tests: no Context, Compose or ViewModel needed. */
class AwardMessageTest {
    private fun star(count: Int) = GameMessage(R.string.star_received,
        type = AlertType.Success, pluralText = R.plurals.stars_received, count = count)
    private val opened = GameMessage(R.string.game_next_opened, type = AlertType.Success)

    @Test fun onlyStars() {
        assertEquals(star(2).copy(animateReward = true), awardMessage(2, false))
    }

    @Test fun starsAndOpenedLevelStayInOneAnimatedBanner() {
        assertEquals(star(2).copy(animateReward = true, additionalLines = listOf(opened)),
            awardMessage(2, true))
    }

    @Test fun openedLevelWithoutStars() {
        assertEquals(opened.copy(animateReward = true), awardMessage(0, true))
    }

    @Test fun emptyAwardsDoNotShowBanner() {
        assertNull(awardMessage(0, false))
    }
}

package com.safa.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class HiddenTrackRulesTest {
    @Test fun hiddenSongsStayInPlaylistButNotVisible() {
        val playlist = listOf(101L, 102L, 103L)
        val hidden = setOf(102L)
        assertEquals(listOf(101L, 103L), HiddenTrackRules.visibleIds(playlist, hidden))
        assertEquals(listOf(101L, 102L, 103L), playlist)
    }

    @Test fun bulkHideAndRestoreKeepUnselectedSongsUntouched() {
        val original = setOf(4L, 8L)
        val selected = setOf(2L, 4L)
        val afterHide = HiddenTrackRules.toggleSelected(original, selected)
        assertEquals(setOf(2L, 4L, 8L), afterHide)
        assertEquals(setOf(8L), HiddenTrackRules.toggleSelected(afterHide, selected))
        assertEquals(afterHide, HiddenTrackRules.toggleSelected(afterHide, emptySet()))
    }
}

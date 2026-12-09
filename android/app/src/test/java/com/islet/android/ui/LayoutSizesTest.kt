package com.islet.android.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Home layout on small phones, big phones and tablets. */
class LayoutSizesTest {
    @Test fun aPhoneColumnLeavesRoomForTheNextOneToPeekIn() {
        listOf(320, 360, 412, 480, 599).forEach { width ->
            val column = recentColumnWidth(width.dp)
            assertTrue("column on a $width dp screen", column < width.dp)
            assertTrue("the next column peeks in on a $width dp screen", width.dp - column > 16.dp)
        }
        assertEquals(309.6f, recentColumnWidth(360.dp).value, 0.01f)
    }

    @Test fun aTabletColumnHasAFixedWidth() {
        assertEquals(380f, recentColumnWidth(600.dp).value, 0.01f)
        assertEquals(380f, recentColumnWidth(1000.dp).value, 0.01f)
    }

    @Test fun cardsStayInASensibleRangeOnEveryWidth() {
        listOf(280, 320, 360, 412, 600, 840, 1280).forEach { width ->
            val size = cardSize(width.dp)
            assertTrue("card on a $width dp screen is ${size.value}", size >= 124.dp && size <= 180.dp)
        }
        assertEquals(124f, cardSize(300.dp).value, 0.01f)
        assertEquals(180f, cardSize(1000.dp).value, 0.01f)
    }

    @Test fun twoCardsAndAPeekFitOnASmallPhone() {
        val width = 320.dp
        val size = cardSize(width)
        // two full cards plus the gaps and side padding, with some of a third showing
        assertTrue(size * 2 + 14.dp + 16.dp < width)
    }
}
